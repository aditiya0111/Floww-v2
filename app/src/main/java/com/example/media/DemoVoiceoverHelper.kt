package com.example.media

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale
import java.util.UUID
import kotlin.coroutines.resume

private const val TAG = "DemoVoiceover"

data class SynthesizedAudio(
    val wavFile: File,
    val sampleRate: Int,
    val channelCount: Int,
    val pcmOffset: Int,
    val pcmLength: Int,
    val durationMs: Long,
)

/**
 * Generates an optional Indonesian narration WAV file using on-device Android TextToSpeech.
 * Runs TTS initialization on Dispatchers.Main (Looper required) and parses WAV on Dispatchers.IO.
 * Returns null gracefully when TTS or an Indonesian voice pack is unavailable.
 */
object DemoVoiceoverHelper {

    suspend fun synthesizeIndonesian(
        context: Context,
        script: String,
        outputWav: File,
    ): SynthesizedAudio? {
        val cleanScript = normalizeForSpeech(script).take(520)
        if (cleanScript.isBlank()) return null

        val appCtx = context.applicationContext
        var ttsInstance: TextToSpeech? = null
        return try {
            val resultFile = withContext(Dispatchers.Main.immediate) {
                withTimeoutOrNull(14_000L) {
                    suspendCancellableCoroutine<File?> { cont ->
                        val utteranceId = "flow_demo_${UUID.randomUUID()}"
                        var settled = false
                        fun finish(file: File?) {
                            if (!settled && cont.isActive) {
                                settled = true
                                cont.resume(file)
                            }
                        }

                        ttsInstance = TextToSpeech(appCtx) { status ->
                            val engine = ttsInstance
                            if (status != TextToSpeech.SUCCESS || engine == null) {
                                Log.w(TAG, "TTS init failed with status=$status")
                                finish(null)
                                return@TextToSpeech
                            }
                            val targetLocale = Locale.forLanguageTag("id-ID")
                            val langResult = engine.setLanguage(targetLocale)
                            if (langResult == TextToSpeech.LANG_MISSING_DATA ||
                                langResult == TextToSpeech.LANG_NOT_SUPPORTED
                            ) {
                                Log.w(TAG, "Indonesian TTS language not available on device (code=$langResult)")
                                finish(null)
                                return@TextToSpeech
                            }

                            // Pick the highest-quality installed Indonesian voice available on the device
                            runCatching {
                                val bestVoice = engine.voices
                                    ?.filter { v ->
                                        val isIndonesian = v.locale.language.equals("id", ignoreCase = true) ||
                                            v.locale.language.equals("in", ignoreCase = true)
                                        val notInstalled = v.features?.contains(
                                            TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED
                                        ) == true
                                        isIndonesian && !notInstalled
                                    }
                                    ?.sortedWith(
                                        compareByDescending<android.speech.tts.Voice> {
                                            it.locale.country.equals("ID", ignoreCase = true)
                                        }.thenByDescending { !it.isNetworkConnectionRequired }
                                            .thenByDescending { it.quality }
                                            .thenBy { it.latency }
                                    )
                                    ?.firstOrNull()
                                if (bestVoice != null) {
                                    engine.voice = bestVoice
                                }
                            }

                            // Slightly relaxed pace and warm pitch for natural creator cadence
                            engine.setSpeechRate(0.98f)
                            engine.setPitch(1.02f)
                            engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                                override fun onStart(id: String?) = Unit
                                override fun onDone(id: String?) {
                                    if (id == utteranceId) {
                                        finish(if (outputWav.exists() && outputWav.length() > 44L) outputWav else null)
                                    }
                                }

                                @Deprecated("Deprecated in Java")
                                override fun onError(id: String?) {
                                    if (id == utteranceId) finish(null)
                                }

                                override fun onError(id: String?, errorCode: Int) {
                                    if (id == utteranceId) {
                                        Log.w(TAG, "TTS synthesis error code=$errorCode")
                                        finish(null)
                                    }
                                }
                            })

                            outputWav.parentFile?.mkdirs()
                            if (outputWav.exists()) outputWav.delete()
                            val synthResult = engine.synthesizeToFile(cleanScript, null, outputWav, utteranceId)
                            if (synthResult != TextToSpeech.SUCCESS) {
                                Log.w(TAG, "synthesizeToFile failed with code=$synthResult")
                                finish(null)
                            }
                        }

                        cont.invokeOnCancellation {
                            runCatching {
                                ttsInstance?.stop()
                                ttsInstance?.shutdown()
                            }
                        }
                    }
                }
            }

            if (resultFile == null) {
                if (outputWav.exists()) outputWav.delete()
                return null
            }

            withContext(Dispatchers.IO) {
                parseWavMetadata(resultFile)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Voiceover generation skipped due to error", e)
            if (outputWav.exists()) outputWav.delete()
            null
        } finally {
            withContext(Dispatchers.Main.immediate) {
                runCatching {
                    ttsInstance?.stop()
                    ttsInstance?.shutdown()
                }
            }
        }
    }

    private fun normalizeForSpeech(raw: String): String {
        return raw
            .replace(Regex("#[\\p{L}\\p{N}_]+"), " ") // remove hashtags
            .replace(Regex("[\\u2022\\u25AA\\u25CF\\u2713\\u2714\\u2705\\u2757\\u2728]+"), " ")
            .replace(Regex("[^\\p{L}\\p{N}\\s.,!?':;\\-–]"), " ") // strip emojis & symbols
            .replace(Regex("\\s*[\\r\\n]+\\s*"), ". ") // turn line breaks into natural pauses
            .replace(Regex("!{2,}"), "!")
            .replace(Regex("\\.{2,}"), ". ")
            .replace(Regex("\\s+([.,!?;:])"), "$1")
            .replace(Regex("\\s{2,}"), " ")
            .trim()
    }

    private fun parseWavMetadata(wavFile: File): SynthesizedAudio? {
        val bytes = wavFile.readBytes()
        if (bytes.size < 44) return null
        val riff = String(bytes, 0, 4, Charsets.US_ASCII)
        val wave = String(bytes, 8, 4, Charsets.US_ASCII)
        if (riff != "RIFF" || wave != "WAVE") return null

        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        var pos = 12
        var sampleRate = 0
        var channels = 0
        var bitsPerSample = 0
        var dataOffset = -1
        var dataSize = 0

        while (pos + 8 <= bytes.size) {
            val chunkId = String(bytes, pos, 4, Charsets.US_ASCII)
            val chunkSize = buf.getInt(pos + 4)
            val payloadStart = pos + 8
            if (chunkSize < 0 || payloadStart > bytes.size) break

            when (chunkId) {
                "fmt " -> if (chunkSize >= 16 && payloadStart + 16 <= bytes.size) {
                    val audioFormat = buf.getShort(payloadStart).toInt() and 0xFFFF
                    if (audioFormat != 1) {
                        Log.w(TAG, "Unsupported WAV format=$audioFormat (expected PCM=1)")
                        return null
                    }
                    channels = buf.getShort(payloadStart + 2).toInt() and 0xFFFF
                    sampleRate = buf.getInt(payloadStart + 4)
                    bitsPerSample = buf.getShort(payloadStart + 14).toInt() and 0xFFFF
                }
                "data" -> {
                    dataOffset = payloadStart
                    dataSize = chunkSize.coerceAtMost(bytes.size - payloadStart)
                }
            }
            pos = payloadStart + chunkSize + (chunkSize and 1)
        }

        if (sampleRate <= 0 || channels <= 0 || bitsPerSample != 16 || dataOffset < 0 || dataSize <= 0) {
            Log.w(TAG, "Invalid WAV metadata: sr=$sampleRate ch=$channels bps=$bitsPerSample data=$dataSize")
            return null
        }

        val bytesPerSecond = sampleRate * channels * 2
        val durationMs = ((dataSize.toLong() * 1000L) / bytesPerSecond).coerceAtLeast(1000L)
        return SynthesizedAudio(
            wavFile = wavFile,
            sampleRate = sampleRate,
            channelCount = channels,
            pcmOffset = dataOffset,
            pcmLength = dataSize,
            durationMs = durationMs,
        )
    }
}
