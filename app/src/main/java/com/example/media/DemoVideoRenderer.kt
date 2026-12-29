package com.example.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.util.Log
import com.example.data.ProductAnalysis
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.nio.ByteBuffer
import kotlin.coroutines.coroutineContext
import kotlin.math.max
import kotlin.math.min

private const val TAG = "DemoVideoRenderer"
private const val VIDEO_WIDTH = 720
private const val VIDEO_HEIGHT = 1280
private const val VIDEO_FPS = 24
private const val VIDEO_BITRATE = 2_800_000
private const val DEFAULT_DURATION_MS = 12_000L
private const val MAX_DURATION_MS = 22_000L
private const val CODEC_TIMEOUT_US = 10_000L

data class DemoVideoResult(
    val file: File,
    val hasAudio: Boolean,
    val durationSec: Int,
    val voiceoverFallbackMessage: String? = null,
)

/**
 * Renders a vertical 9:16 H.264 MP4 product demonstration video on-device
 * using MediaCodec + Surface Canvas + MediaMuxer (no server, no API key).
 * Optionally synthesizes & muxes an Indonesian TextToSpeech narration track.
 */
object DemoVideoRenderer {

    suspend fun render(
        context: Context,
        productBitmap: Bitmap,
        analysis: ProductAnalysis,
        includeVoiceover: Boolean,
        onProgress: (progress: Float, label: String) -> Unit,
    ): DemoVideoResult = withContext(Dispatchers.Default) {
        val cacheDir = DemoVideoStorage.getVideoCacheDir(context)
        // Remove stale temp videos to keep cache small
        cacheDir.listFiles()?.sortedByDescending { it.lastModified() }?.drop(3)?.forEach { it.delete() }

        val stamp = System.currentTimeMillis()
        val tempWav = File(cacheDir, "tts_$stamp.wav")
        val tempVideoOnly = File(cacheDir, "vid_$stamp.mp4")
        val tempAudioOnly = File(cacheDir, "aud_$stamp.m4a")
        val finalOutput = File(cacheDir, "flow_demo_$stamp.mp4")

        var synthAudio: SynthesizedAudio? = null
        var fallbackNote: String? = null

        try {
            if (includeVoiceover) {
                onProgress(0.05f, "Menyiapkan suara narasi (ID)...")
                val script = buildVoiceoverScript(analysis)
                synthAudio = DemoVoiceoverHelper.synthesizeIndonesian(context, script, tempWav)
                if (synthAudio == null) {
                    fallbackNote = "Video dibuat tanpa suara (paket suara Indonesia tidak tersedia)."
                }
            }

            val totalDurationMs = if (synthAudio != null) {
                (synthAudio.durationMs + 800L).coerceIn(10_000L, MAX_DURATION_MS)
            } else {
                DEFAULT_DURATION_MS
            }

            coroutineContext.ensureActive()
            onProgress(0.12f, "Merender animasi video...")

            val preparedHero = scaleToCover(productBitmap, VIDEO_WIDTH, VIDEO_HEIGHT)
            val squareCardPhoto = scaleToFitCenter(productBitmap, 520, 520)

            try {
                encodeVideoTrack(
                    outputFile = tempVideoOnly,
                    heroBitmap = preparedHero,
                    cardBitmap = squareCardPhoto,
                    analysis = analysis,
                    totalDurationMs = totalDurationMs,
                    onFrameProgress = { f ->
                        val mapped = 0.12f + (f * 0.72f)
                        onProgress(mapped, "Merender video ${(mapped * 100).toInt()}%...")
                    },
                )
            } finally {
                if (preparedHero !== productBitmap) preparedHero.recycle()
                if (squareCardPhoto !== productBitmap) squareCardPhoto.recycle()
            }

            coroutineContext.ensureActive()

            var hasAudio = false
            if (synthAudio != null && tempVideoOnly.exists() && tempVideoOnly.length() > 0L) {
                onProgress(0.88f, "Menggabungkan audio narasi...")
                val muxed = runCatching {
                    encodeAacAudioTrack(synthAudio, tempAudioOnly)
                    remuxVideoAndAudio(tempVideoOnly, tempAudioOnly, finalOutput)
                    true
                }.onFailure { e ->
                    Log.w(TAG, "Audio mux failed; falling back to silent MP4", e)
                }.getOrDefault(false)

                if (muxed && finalOutput.exists() && finalOutput.length() > 0L) {
                    hasAudio = true
                } else {
                    tempVideoOnly.copyTo(finalOutput, overwrite = true)
                    fallbackNote = "Audio gagal digabung; video disimpan tanpa suara."
                }
            } else {
                tempVideoOnly.copyTo(finalOutput, overwrite = true)
            }

            onProgress(1f, "Video demo siap!")
            DemoVideoResult(
                file = finalOutput,
                hasAudio = hasAudio,
                durationSec = (totalDurationMs / 1000L).toInt().coerceAtLeast(1),
                voiceoverFallbackMessage = fallbackNote,
            )
        } finally {
            tempWav.delete()
            tempVideoOnly.delete()
            tempAudioOnly.delete()
        }
    }

    private fun buildVoiceoverScript(a: ProductAnalysis): String {
        if (a.voiceoverScript.isNotBlank()) {
            return a.voiceoverScript.trim()
        }
        val hook = a.hooks.firstOrNull().orEmpty().ifBlank { a.productName }
        val problem = a.problem.take(120).trimEnd('.')
        val solution = a.solution.take(140).trimEnd('.')
        val cta = a.ctaText.ifBlank { "Cek detail produknya di keranjang ya." }
        return "$hook. $problem. Nah, $solution. $cta"
    }

    private suspend fun encodeVideoTrack(
        outputFile: File,
        heroBitmap: Bitmap,
        cardBitmap: Bitmap,
        analysis: ProductAnalysis,
        totalDurationMs: Long,
        onFrameProgress: (Float) -> Unit,
    ) {
        val totalFrames = ((totalDurationMs * VIDEO_FPS) / 1000L).toInt().coerceAtLeast(VIDEO_FPS * 6)
        val frameDurationUs = 1_000_000L / VIDEO_FPS
        val baseFormat = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, VIDEO_WIDTH, VIDEO_HEIGHT).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
            setInteger(MediaFormat.KEY_BIT_RATE, VIDEO_BITRATE)
            setInteger(MediaFormat.KEY_FRAME_RATE, VIDEO_FPS)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
        }
        val preferredFormat = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, VIDEO_WIDTH, VIDEO_HEIGHT).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
            setInteger(MediaFormat.KEY_BIT_RATE, VIDEO_BITRATE)
            setInteger(MediaFormat.KEY_FRAME_RATE, VIDEO_FPS)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
            setInteger(MediaFormat.KEY_PROFILE, MediaCodecInfo.CodecProfileLevel.AVCProfileBaseline)
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
                setInteger(MediaFormat.KEY_MAX_B_FRAMES, 0)
            }
        }

        val encoder = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
        val muxer = MediaMuxer(outputFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        var muxerStarted = false
        var trackIndex = -1
        var writtenFrames = 0L
        var lastPtsUs = -1L
        val bufferInfo = MediaCodec.BufferInfo()
        val inputSurface = try {
            try {
                encoder.configure(preferredFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            } catch (e: Exception) {
                Log.w(TAG, "Preferred AVC profile rejected; retrying base format", e)
                encoder.reset()
                encoder.configure(baseFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            }
            val surface = encoder.createInputSurface()
            encoder.start()
            surface
        } catch (e: Exception) {
            runCatching { encoder.release() }
            runCatching { muxer.release() }
            throw e
        }

        val renderer = SlideFramePainter(heroBitmap, cardBitmap, analysis)

        try {
            fun drain(endOfStream: Boolean) {
                if (endOfStream) {
                    runCatching { encoder.signalEndOfInputStream() }
                }
                var emptyTries = 0
                while (true) {
                    val outIdx = encoder.dequeueOutputBuffer(bufferInfo, CODEC_TIMEOUT_US)
                    when {
                        outIdx == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                            if (!endOfStream) break
                            emptyTries++
                            if (emptyTries > 80) {
                                Log.w(TAG, "Timed out waiting for video EOS buffer; finalizing muxer.")
                                break
                            }
                        }
                        outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                            if (muxerStarted) throw IllegalStateException("Format changed twice")
                            trackIndex = muxer.addTrack(encoder.outputFormat)
                            muxer.start()
                            muxerStarted = true
                        }
                        outIdx >= 0 -> {
                            emptyTries = 0
                            val outBuf = encoder.getOutputBuffer(outIdx)
                            if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0) {
                                bufferInfo.size = 0
                            }
                            if (outBuf != null && bufferInfo.size > 0 && muxerStarted) {
                                // Enforce exact constant-frame-rate timestamps so playback matches
                                // intended duration instead of fast-forwarding to wall-clock render speed.
                                val targetPts = writtenFrames * frameDurationUs
                                bufferInfo.presentationTimeUs = if (targetPts > lastPtsUs) targetPts else lastPtsUs + 1L
                                lastPtsUs = bufferInfo.presentationTimeUs
                                writtenFrames++

                                outBuf.position(bufferInfo.offset)
                                outBuf.limit(bufferInfo.offset + bufferInfo.size)
                                muxer.writeSampleData(trackIndex, outBuf, bufferInfo)
                            }
                            encoder.releaseOutputBuffer(outIdx, false)
                            if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                                break
                            }
                        }
                    }
                }
            }

            for (frame in 0 until totalFrames) {
                coroutineContext.ensureActive()
                val progress = frame.toFloat() / (totalFrames - 1).coerceAtLeast(1).toFloat()
                val canvas = inputSurface.lockCanvas(null)
                try {
                    renderer.drawFrame(canvas, progress)
                } finally {
                    inputSurface.unlockCanvasAndPost(canvas)
                }
                drain(endOfStream = false)
                if (frame % 6 == 0 || frame == totalFrames - 1) {
                    onFrameProgress(progress)
                }
            }
            drain(endOfStream = true)
            if (writtenFrames == 0L) {
                throw IllegalStateException("Encoder tidak menghasilkan frame video.")
            }
        } finally {
            runCatching { inputSurface.release() }
            runCatching { encoder.stop() }
            runCatching { encoder.release() }
            if (muxerStarted) runCatching { muxer.stop() }
            runCatching { muxer.release() }
        }
    }

    private fun encodeAacAudioTrack(audio: SynthesizedAudio, outputM4a: File) {
        val pcmBytes = FileInputStream(audio.wavFile).use { fis ->
            fis.skip(audio.pcmOffset.toLong())
            val data = ByteArray(audio.pcmLength)
            var readTotal = 0
            while (readTotal < data.size) {
                val n = fis.read(data, readTotal, data.size - readTotal)
                if (n <= 0) break
                readTotal += n
            }
            if (readTotal == data.size) data else data.copyOf(readTotal)
        }

        val format = MediaFormat.createAudioFormat(
            MediaFormat.MIMETYPE_AUDIO_AAC,
            audio.sampleRate,
            audio.channelCount,
        ).apply {
            setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
            setInteger(MediaFormat.KEY_BIT_RATE, 96_000)
            setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16 * 1024)
        }

        val encoder = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
        val muxer = MediaMuxer(outputM4a.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        var muxerStarted = false
        var trackIndex = -1
        val bufferInfo = MediaCodec.BufferInfo()
        val bytesPerFrame = (audio.channelCount * 2).coerceAtLeast(2)
        var offset = 0
        var inputDone = false
        var outputDone = false
        var totalSamplesFed = 0L
        var lastAudioPtsUs = -1L
        var idleTries = 0

        try {
            encoder.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            encoder.start()

            while (!outputDone) {
                if (!inputDone) {
                    val inIdx = encoder.dequeueInputBuffer(CODEC_TIMEOUT_US)
                    if (inIdx >= 0) {
                        val inBuf = encoder.getInputBuffer(inIdx)
                        if (inBuf == null) {
                            encoder.queueInputBuffer(
                                inIdx, 0, 0,
                                (totalSamplesFed * 1_000_000L) / audio.sampleRate,
                                MediaCodec.BUFFER_FLAG_END_OF_STREAM,
                            )
                            inputDone = true
                        } else {
                            inBuf.clear()
                            if (offset >= pcmBytes.size) {
                                val ptsUs = (totalSamplesFed * 1_000_000L) / audio.sampleRate
                                encoder.queueInputBuffer(
                                    inIdx, 0, 0, ptsUs, MediaCodec.BUFFER_FLAG_END_OF_STREAM
                                )
                                inputDone = true
                            } else {
                                val chunkSize = min(inBuf.remaining(), pcmBytes.size - offset)
                                val alignedSize = (chunkSize / bytesPerFrame) * bytesPerFrame
                                if (alignedSize <= 0) {
                                    val ptsUs = (totalSamplesFed * 1_000_000L) / audio.sampleRate
                                    encoder.queueInputBuffer(
                                        inIdx, 0, 0, ptsUs, MediaCodec.BUFFER_FLAG_END_OF_STREAM
                                    )
                                    inputDone = true
                                } else {
                                    inBuf.put(pcmBytes, offset, alignedSize)
                                    val ptsUs = (totalSamplesFed * 1_000_000L) / audio.sampleRate
                                    encoder.queueInputBuffer(inIdx, 0, alignedSize, ptsUs, 0)
                                    offset += alignedSize
                                    totalSamplesFed += alignedSize / bytesPerFrame
                                }
                            }
                        }
                    }
                }

                val outIdx = encoder.dequeueOutputBuffer(bufferInfo, CODEC_TIMEOUT_US)
                when {
                    outIdx == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                        if (inputDone) {
                            idleTries++
                            if (idleTries > 80) {
                                Log.w(TAG, "Timed out waiting for audio EOS buffer; finalizing audio.")
                                break
                            }
                        }
                    }
                    outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        idleTries = 0
                        if (!muxerStarted) {
                            trackIndex = muxer.addTrack(encoder.outputFormat)
                            muxer.start()
                            muxerStarted = true
                        }
                    }
                    outIdx >= 0 -> {
                        idleTries = 0
                        val outBuf = encoder.getOutputBuffer(outIdx)
                        if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0) {
                            bufferInfo.size = 0
                        }
                        if (outBuf != null && bufferInfo.size > 0 && muxerStarted) {
                            if (bufferInfo.presentationTimeUs <= lastAudioPtsUs) {
                                bufferInfo.presentationTimeUs = lastAudioPtsUs + 1L
                            }
                            lastAudioPtsUs = bufferInfo.presentationTimeUs
                            outBuf.position(bufferInfo.offset)
                            outBuf.limit(bufferInfo.offset + bufferInfo.size)
                            muxer.writeSampleData(trackIndex, outBuf, bufferInfo)
                        }
                        encoder.releaseOutputBuffer(outIdx, false)
                        if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                            outputDone = true
                        }
                    }
                }
            }
        } finally {
            runCatching { encoder.stop() }
            runCatching { encoder.release() }
            if (muxerStarted) runCatching { muxer.stop() }
            runCatching { muxer.release() }
        }
    }

    private fun remuxVideoAndAudio(videoFile: File, audioFile: File, outputFile: File) {
        val videoExtractor = MediaExtractor()
        val audioExtractor = MediaExtractor()
        val muxer = MediaMuxer(outputFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        var muxerStarted = false

        try {
            videoExtractor.setDataSource(videoFile.absolutePath)
            val vTrackSrc = findTrack(videoExtractor, "video/")
                ?: throw IllegalStateException("Video track missing")
            videoExtractor.selectTrack(vTrackSrc)
            val vFormat = videoExtractor.getTrackFormat(vTrackSrc)

            audioExtractor.setDataSource(audioFile.absolutePath)
            val aTrackSrc = findTrack(audioExtractor, "audio/")
                ?: throw IllegalStateException("Audio track missing")
            audioExtractor.selectTrack(aTrackSrc)
            val aFormat = audioExtractor.getTrackFormat(aTrackSrc)

            val vTrackDst = muxer.addTrack(vFormat)
            val aTrackDst = muxer.addTrack(aFormat)
            muxer.start()
            muxerStarted = true

            val buffer = ByteBuffer.allocate(512 * 1024)
            val info = MediaCodec.BufferInfo()

            copySamples(videoExtractor, muxer, vTrackDst, buffer, info)
            copySamples(audioExtractor, muxer, aTrackDst, buffer, info)
        } finally {
            runCatching { videoExtractor.release() }
            runCatching { audioExtractor.release() }
            if (muxerStarted) runCatching { muxer.stop() }
            runCatching { muxer.release() }
        }
    }

    private fun findTrack(extractor: MediaExtractor, mimePrefix: String): Int? {
        for (i in 0 until extractor.trackCount) {
            val mime = extractor.getTrackFormat(i).getString(MediaFormat.KEY_MIME).orEmpty()
            if (mime.startsWith(mimePrefix)) return i
        }
        return null
    }

    private fun copySamples(
        extractor: MediaExtractor,
        muxer: MediaMuxer,
        dstTrack: Int,
        buffer: ByteBuffer,
        info: MediaCodec.BufferInfo,
    ) {
        var lastPtsUs = -1L
        while (true) {
            buffer.clear()
            val sampleSize = extractor.readSampleData(buffer, 0)
            if (sampleSize < 0) break
            val rawPts = extractor.sampleTime.coerceAtLeast(0L)
            info.offset = 0
            info.size = sampleSize
            info.presentationTimeUs = if (rawPts > lastPtsUs) rawPts else lastPtsUs + 1L
            lastPtsUs = info.presentationTimeUs
            val flags = extractor.sampleFlags
            info.flags = if ((flags and MediaExtractor.SAMPLE_FLAG_SYNC) != 0) {
                MediaCodec.BUFFER_FLAG_KEY_FRAME
            } else {
                0
            }
            muxer.writeSampleData(dstTrack, buffer, info)
            extractor.advance()
        }
    }

    private fun scaleToCover(src: Bitmap, targetW: Int, targetH: Int): Bitmap {
        val scale = max(targetW.toFloat() / src.width, targetH.toFloat() / src.height)
        val scaledW = (src.width * scale).toInt().coerceAtLeast(targetW)
        val scaledH = (src.height * scale).toInt().coerceAtLeast(targetH)
        val scaled = Bitmap.createScaledBitmap(src, scaledW, scaledH, true)
        val x = (scaledW - targetW) / 2
        val y = (scaledH - targetH) / 2
        val cropped = Bitmap.createBitmap(scaled, x, y, targetW, targetH)
        if (scaled !== cropped && scaled !== src) scaled.recycle()
        return cropped
    }

    private fun scaleToFitCenter(src: Bitmap, maxW: Int, maxH: Int): Bitmap {
        val scale = min(maxW.toFloat() / src.width, maxH.toFloat() / src.height)
        val w = (src.width * scale).toInt().coerceAtLeast(1)
        val h = (src.height * scale).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(src, w, h, true)
    }
}

/**
 * Draws each animated 720x1280 frame:
 * 0.00 - 0.29: HOOK (0-3s)
 * 0.29 - 0.54: PROBLEM
 * 0.54 - 0.79: SOLUSI
 * 0.79 - 1.00: CTA & CTR Score
 */
private class SlideFramePainter(
    private val heroBitmap: Bitmap,
    private val cardBitmap: Bitmap,
    private val analysis: ProductAnalysis,
) {
    private val w = VIDEO_WIDTH.toFloat()
    private val h = VIDEO_HEIGHT.toFloat()

    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val overlayPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val cardPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2.5f
    }
    private val badgePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val barPaint = Paint(Paint.ANTI_ALIAS_FLAG)

    private val brandPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(215, 255, 255, 255)
        textSize = 24f
        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
    }
    private val badgeTextPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = 24f
        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
    }
    private val productNamePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(230, 215, 224, 240)
        textSize = 28f
        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
    }
    private val headlinePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = 48f
        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
    }
    private val bodyPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(242, 242, 245, 252)
        textSize = 36f
        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
    }
    private val subPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(215, 210, 220, 236)
        textSize = 26f
        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
    }
    private val ctaTextPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(10, 14, 24)
        textSize = 32f
        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        textAlign = Paint.Align.CENTER
    }

    private val darkScrimShader = LinearGradient(
        0f, 0f, 0f, h,
        intArrayOf(
            Color.argb(135, 7, 10, 18),
            Color.argb(55, 7, 10, 18),
            Color.argb(185, 7, 10, 18),
            Color.argb(242, 7, 10, 18),
        ),
        floatArrayOf(0f, 0.34f, 0.65f, 1f),
        Shader.TileMode.CLAMP,
    )

    private val glowViolet = RadialGradient(
        w * 0.2f, h * 0.18f, w * 0.9f,
        Color.argb(115, 139, 92, 246),
        Color.TRANSPARENT,
        Shader.TileMode.CLAMP,
    )
    private val glowCoral = RadialGradient(
        w * 0.85f, h * 0.72f, w * 0.9f,
        Color.argb(105, 244, 63, 94),
        Color.TRANSPARENT,
        Shader.TileMode.CLAMP,
    )
    private val glowEmerald = RadialGradient(
        w * 0.2f, h * 0.72f, w * 0.9f,
        Color.argb(115, 20, 184, 166),
        Color.TRANSPARENT,
        Shader.TileMode.CLAMP,
    )
    private val glowGold = RadialGradient(
        w * 0.5f, h * 0.38f, w * 0.95f,
        Color.argb(120, 250, 204, 21),
        Color.TRANSPARENT,
        Shader.TileMode.CLAMP,
    )

    fun drawFrame(canvas: Canvas, progress: Float) {
        val p = progress.coerceIn(0f, 1f)
        canvas.drawColor(Color.rgb(9, 13, 22))

        val sceneIdx: Int
        val localT: Float
        when {
            p < 0.29f -> {
                sceneIdx = 0
                localT = p / 0.29f
            }
            p < 0.54f -> {
                sceneIdx = 1
                localT = (p - 0.29f) / 0.25f
            }
            p < 0.79f -> {
                sceneIdx = 2
                localT = (p - 0.54f) / 0.25f
            }
            else -> {
                sceneIdx = 3
                localT = (p - 0.79f) / 0.21f
            }
        }

        // Smooth Ken Burns transform on hero photo
        val scale = when (sceneIdx) {
            0 -> 1.02f + localT * 0.10f
            1 -> 1.12f - localT * 0.05f
            2 -> 1.05f + localT * 0.08f
            else -> 1.16f
        }
        val panX = when (sceneIdx) {
            0 -> 0f
            1 -> -26f + localT * 52f
            2 -> 24f - localT * 48f
            else -> 0f
        }
        val panY = when (sceneIdx) {
            0 -> -18f * localT
            1 -> -12f
            2 -> 10f * localT
            else -> 0f
        }

        canvas.save()
        canvas.translate(w / 2f + panX, h / 2f + panY)
        canvas.scale(scale, scale)
        bitmapPaint.alpha = if (sceneIdx == 3) 95 else 255
        canvas.drawBitmap(heroBitmap, -w / 2f, -h / 2f, bitmapPaint)
        canvas.restore()

        // Dark gradient scrim for crisp text legibility
        overlayPaint.shader = darkScrimShader
        overlayPaint.alpha = if (sceneIdx == 3) 245 else 255
        canvas.drawRect(0f, 0f, w, h, overlayPaint)

        // Subtle scene-colored ambient glow
        bgPaint.shader = when (sceneIdx) {
            0 -> glowViolet
            1 -> glowCoral
            2 -> glowEmerald
            else -> glowGold
        }
        bgPaint.alpha = 210
        canvas.drawRect(0f, 0f, w, h, bgPaint)

        // Top timeline bar + brand mark
        drawTopChrome(canvas, p)

        // Scene text/card fade-in + subtle upward slide
        val enterEase = smoothStep(0f, 0.22f, localT)
        val exitEase = if (sceneIdx < 3) 1f - smoothStep(0.84f, 1.0f, localT) else 1f
        val alpha = (enterEase * exitEase * 255f).toInt().coerceIn(0, 255)
        val offsetY = (1f - enterEase) * 44f

        when (sceneIdx) {
            0 -> drawTextScene(
                canvas = canvas,
                badgeLabel = "HOOK · 0-3 DTK",
                badgeColor = Color.rgb(124, 58, 237),
                borderColor = Color.argb(145, 167, 139, 250),
                eyebrow = analysis.productName.ifBlank { analysis.category },
                mainText = analysis.hooks.firstOrNull().orEmpty().ifBlank { analysis.captionHeadline },
                subText = analysis.category,
                alpha = alpha,
                offsetY = offsetY,
                useLargeHeadline = true,
            )
            1 -> drawTextScene(
                canvas = canvas,
                badgeLabel = "MASALAH",
                badgeColor = Color.rgb(225, 29, 72),
                borderColor = Color.argb(145, 251, 113, 133),
                eyebrow = "Yang sering dialami pembeli",
                mainText = analysis.problem,
                subText = analysis.hooks.getOrNull(1).orEmpty(),
                alpha = alpha,
                offsetY = offsetY,
                useLargeHeadline = false,
            )
            2 -> drawTextScene(
                canvas = canvas,
                badgeLabel = "SOLUSI",
                badgeColor = Color.rgb(13, 148, 136),
                borderColor = Color.argb(145, 45, 212, 191),
                eyebrow = analysis.productName,
                mainText = analysis.solution,
                subText = analysis.visualHighlight,
                alpha = alpha,
                offsetY = offsetY,
                useLargeHeadline = false,
            )
            else -> drawCtaScene(canvas, localT, alpha, offsetY)
        }
    }

    private fun drawTopChrome(canvas: Canvas, progress: Float) {
        val marginX = 40f
        val barY = 58f
        val barW = w - marginX * 2f

        barPaint.color = Color.argb(80, 255, 255, 255)
        canvas.drawRoundRect(RectF(marginX, barY, marginX + barW, barY + 8f), 4f, 4f, barPaint)

        barPaint.color = Color.rgb(167, 139, 250)
        canvas.drawRoundRect(
            RectF(marginX, barY, marginX + barW * progress.coerceIn(0.02f, 1f), barY + 8f),
            4f,
            4f,
            barPaint,
        )

        canvas.drawText("Flow Studio", marginX, barY + 46f, brandPaint)
    }

    private fun drawTextScene(
        canvas: Canvas,
        badgeLabel: String,
        badgeColor: Int,
        borderColor: Int,
        eyebrow: String,
        mainText: String,
        subText: String,
        alpha: Int,
        offsetY: Float,
        useLargeHeadline: Boolean,
    ) {
        if (alpha <= 2) return
        val cardLeft = 40f
        val cardRight = w - 40f
        val cardWidth = (cardRight - cardLeft - 64f).toInt()

        val paintMain = if (useLargeHeadline) headlinePaint else bodyPaint
        paintMain.alpha = alpha
        productNamePaint.alpha = alpha
        subPaint.alpha = (alpha * 0.92f).toInt()
        badgeTextPaint.alpha = alpha

        val mainLayout = buildStaticLayout(mainText.take(180), paintMain, cardWidth, maxLines = 5)
        val subLayout = if (subText.isNotBlank()) {
            buildStaticLayout(subText.take(120), subPaint, cardWidth, maxLines = 2)
        } else null

        val contentHeight = 46f + 22f + 36f + 16f + mainLayout.height +
            (if (subLayout != null) 20f + subLayout.height else 0f) + 64f
        val cardBottom = h - 96f + offsetY
        val cardTop = (cardBottom - contentHeight).coerceAtLeast(156f)
        val rect = RectF(cardLeft, cardTop, cardRight, cardBottom)

        // Frosted dark card
        cardPaint.color = Color.argb((alpha * 0.78f).toInt().coerceIn(0, 220), 14, 19, 32)
        canvas.drawRoundRect(rect, 32f, 32f, cardPaint)
        strokePaint.color = Color.argb((alpha * 0.65f).toInt(), Color.red(borderColor), Color.green(borderColor), Color.blue(borderColor))
        canvas.drawRoundRect(rect, 32f, 32f, strokePaint)

        // Pill badge
        val badgeTextW = badgeTextPaint.measureText(badgeLabel)
        val badgeRect = RectF(cardLeft + 32f, cardTop + 32f, cardLeft + 32f + badgeTextW + 38f, cardTop + 32f + 46f)
        badgePaint.color = Color.argb(alpha, Color.red(badgeColor), Color.green(badgeColor), Color.blue(badgeColor))
        canvas.drawRoundRect(badgeRect, 23f, 23f, badgePaint)
        canvas.drawText(badgeLabel, badgeRect.left + 19f, badgeRect.top + 32f, badgeTextPaint)

        var cursorY = badgeRect.bottom + 24f
        if (eyebrow.isNotBlank()) {
            val eye = if (eyebrow.length > 34) eyebrow.take(33) + "…" else eyebrow
            canvas.drawText(eye, cardLeft + 32f, cursorY + 24f, productNamePaint)
            cursorY += 48f
        }

        canvas.save()
        canvas.translate(cardLeft + 32f, cursorY)
        mainLayout.draw(canvas)
        canvas.restore()
        cursorY += mainLayout.height + 18f

        if (subLayout != null) {
            canvas.save()
            canvas.translate(cardLeft + 32f, cursorY)
            subLayout.draw(canvas)
            canvas.restore()
        }
    }

    private fun drawCtaScene(canvas: Canvas, localT: Float, alpha: Int, offsetY: Float) {
        if (alpha <= 2) return

        // Hero rounded product card centered in upper half
        val frameSize = 480f
        val left = (w - frameSize) / 2f
        val top = 165f + offsetY * 0.5f
        val frameRect = RectF(left, top, left + frameSize, top + frameSize)

        cardPaint.color = Color.argb((alpha * 0.92f).toInt(), 255, 255, 255)
        canvas.drawRoundRect(frameRect, 36f, 36f, cardPaint)

        val clipPath = Path().apply {
            addRoundRect(frameRect, 36f, 36f, Path.Direction.CW)
        }
        canvas.save()
        canvas.clipPath(clipPath)
        bitmapPaint.alpha = alpha
        val drawX = frameRect.centerX() - cardBitmap.width / 2f
        val drawY = frameRect.centerY() - cardBitmap.height / 2f
        canvas.drawBitmap(cardBitmap, drawX, drawY, bitmapPaint)
        canvas.restore()

        strokePaint.color = Color.argb((alpha * 0.8f).toInt(), 250, 204, 21)
        strokePaint.strokeWidth = 4f
        canvas.drawRoundRect(frameRect, 36f, 36f, strokePaint)
        strokePaint.strokeWidth = 2.5f

        // CTR Score badge below photo
        val ctrText = "POTENSI CTR ${analysis.ctrScore}/100"
        badgeTextPaint.alpha = alpha
        val badgeW = badgeTextPaint.measureText(ctrText) + 48f
        val badgeTop = frameRect.bottom + 42f + offsetY
        val badgeRect = RectF((w - badgeW) / 2f, badgeTop, (w + badgeW) / 2f, badgeTop + 52f)
        badgePaint.color = Color.argb(alpha, 13, 148, 136)
        canvas.drawRoundRect(badgeRect, 26f, 26f, badgePaint)
        canvas.drawText(ctrText, badgeRect.left + 24f, badgeRect.top + 35f, badgeTextPaint)

        // Headline caption
        val headline = analysis.captionHeadline.ifBlank { analysis.productName }
        headlinePaint.alpha = alpha
        val headLayout = buildStaticLayout(headline.take(90), headlinePaint, (w - 96f).toInt(), maxLines = 2)
        val headY = badgeRect.bottom + 36f
        canvas.save()
        canvas.translate(48f, headY)
        headLayout.draw(canvas)
        canvas.restore()

        // Pulsing CTA Pill button with auto-sized label so it never clips
        val pulse = 1f + kotlin.math.sin(localT * Math.PI * 3.0).toFloat() * 0.03f
        val ctaLabel = analysis.ctaText.ifBlank { "Cek Sekarang!" }.take(38)
        val btnW = w - 120f
        val btnH = 96f
        val btnTop = (headY + headLayout.height + 44f).coerceAtMost(h - 210f)
        val btnCenterY = btnTop + btnH / 2f

        val maxTextW = btnW - 56f
        var ctaSize = 32f
        ctaTextPaint.textSize = ctaSize
        while (ctaSize > 20f && ctaTextPaint.measureText(ctaLabel) > maxTextW) {
            ctaSize -= 2f
            ctaTextPaint.textSize = ctaSize
        }

        canvas.save()
        canvas.translate(w / 2f, btnCenterY)
        canvas.scale(pulse, pulse)
        val btnRect = RectF(-btnW / 2f, -btnH / 2f, btnW / 2f, btnH / 2f)
        badgePaint.color = Color.argb(alpha, 250, 204, 21)
        canvas.drawRoundRect(btnRect, 48f, 48f, badgePaint)
        ctaTextPaint.alpha = alpha
        val textBaseline = -(ctaTextPaint.descent() + ctaTextPaint.ascent()) / 2f
        canvas.drawText(ctaLabel, 0f, textBaseline, ctaTextPaint)
        canvas.restore()

        // Small footer tip
        subPaint.alpha = (alpha * 0.8f).toInt()
        val footerText = analysis.productName.take(36)
        val fw = subPaint.measureText(footerText)
        canvas.drawText(footerText, (w - fw) / 2f, h - 72f, subPaint)
    }

    private fun buildStaticLayout(
        text: String,
        paint: TextPaint,
        width: Int,
        maxLines: Int,
    ): StaticLayout = StaticLayout.Builder
        .obtain(text, 0, text.length, paint, width.coerceAtLeast(100))
        .setAlignment(Layout.Alignment.ALIGN_NORMAL)
        .setLineSpacing(4f, 1.12f)
        .setIncludePad(false)
        .setMaxLines(maxLines)
        .build()

    private fun smoothStep(edge0: Float, edge1: Float, x: Float): Float {
        val t = ((x - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }
}
