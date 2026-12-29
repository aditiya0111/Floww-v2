package com.example.ai

import android.graphics.Bitmap
import android.util.Log
import com.example.data.CameraMotion
import com.example.data.FlowAspectRatio
import com.example.data.FlowModel
import com.example.data.StoryboardSuggestion
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.AspectRatio
import com.google.firebase.ai.type.ImageConfig
import com.google.firebase.ai.type.ImagePart
import com.google.firebase.ai.type.ImageSize
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ResponseModality
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import org.json.JSONObject

private const val TAG = "FlowAiEngine"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L
private const val IMAGE_TIMEOUT_MS = 60_000L

private val TRANSIENT_HTTP_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
)

private const val DIRECTOR_SYSTEM_PROMPT =
    "Kamu adalah Flow Agent, sutradara kreatif & penulis sinematografi AI di Flow Studio. " +
        "Bantu pengguna menyusun prompt adegan visual yang detail (pencahayaan, lensa, komposisi, gerakan kamera, suasana). " +
        "Selalu jawab dalam Bahasa Indonesia yang ringkas, inspiratif, dan siap pakai."

class FlowAiEngine {

    private fun createTextModel(
        modelName: String,
        level: ThinkingLevel,
        systemText: String = DIRECTOR_SYSTEM_PROMPT,
    ): GenerativeModel = Firebase.ai.generativeModel(
        modelName = modelName,
        systemInstruction = content { text(systemText) },
        generationConfig = generationConfig {
            thinkingConfig = thinkingConfig {
                thinkingLevel = level
            }
        }
    )

    private val primaryTextModel by lazy {
        createTextModel("gemini-4-hydrogen", ThinkingLevel.LOW)
    }

    private val fallbackTextModel by lazy {
        createTextModel("gemini-3.5-flash-lite", ThinkingLevel.MINIMAL)
    }

    private val storyboardSchema by lazy {
        Schema.obj(
            properties = mapOf(
                "shots" to Schema.array(
                    items = Schema.obj(
                        properties = mapOf(
                            "title" to Schema.string(description = "Judul singkat shot dalam Bahasa Indonesia"),
                            "prompt" to Schema.string(description = "Prompt visual sinematik mendetail"),
                            "cameraMotion" to Schema.enumeration(
                                values = CameraMotion.entries.map { it.wire },
                                description = "Jenis gerakan kamera"
                            ),
                            "durationSec" to Schema.integer(description = "Durasi klip 3 sampai 8 detik"),
                        )
                    ),
                    description = "Daftar 3 shot sinematik berurutan"
                )
            )
        )
    }

    private fun storyboardConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = storyboardSchema
        maxOutputTokens = 4096
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private val primaryStoryboardModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            systemInstruction = content {
                text("Buat tepat 3 shot storyboard sinematik berurutan (establishing, fokus utama, finale) dalam Bahasa Indonesia.")
            },
            generationConfig = storyboardConfig(ThinkingLevel.LOW)
        )
    }

    private val fallbackStoryboardModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            systemInstruction = content {
                text("Buat tepat 3 shot storyboard sinematik berurutan (establishing, fokus utama, finale) dalam Bahasa Indonesia.")
            },
            generationConfig = storyboardConfig(ThinkingLevel.MINIMAL)
        )
    }

    private fun isTransientFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) return true
        if (e is ServerException) {
            val msg = e.message.orEmpty().lowercase()
            if ("app check" in msg || NON_TRANSIENT_HTTP_REGEX.containsMatchIn(msg)) return false
            return TRANSIENT_HTTP_REGEX.containsMatchIn(msg) ||
                TRANSIENT_PHRASES.any { it in msg }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        block: suspend (GenerativeModel) -> T,
    ): T {
        try {
            Log.d(TAG, "Calling primary Firebase AI model...")
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primary) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val msg = e.message.orEmpty()
            if (msg.contains("404") || msg.contains("NOT_FOUND", ignoreCase = true)) {
                Log.e(TAG, "HTTP 404 / NOT_FOUND from Firebase AI primary model (detail: $msg)", e)
                throw IllegalStateException("Endpoint/model AI tidak ditemukan (404). Detail: $msg", e)
            }
            if (!isTransientFailure(e)) {
                Log.e(TAG, "Non-transient failure from Firebase AI primary model: $msg", e)
                throw e
            }
            Log.w(TAG, "Primary model transient failure; falling back to gemini-3.5-flash-lite", e)
        }
        Log.d(TAG, "Calling fallback Firebase AI model: gemini-3.5-flash-lite")
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback) }
    }

    suspend fun streamAgentReply(
        historyPairs: List<Pair<String, String>>,
        userMessage: String,
        onPartial: (String) -> Unit,
    ): String {
        val history = historyPairs.takeLast(12).map { (role, text) ->
            content(role) { text(text) }
        }
        return runWithFallback(primaryTextModel, fallbackTextModel) { model ->
            val chat = model.startChat(history = history)
            val buffer = StringBuilder()
            chat.sendMessageStream(userMessage).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    buffer.append(delta)
                    onPartial(buffer.toString())
                }
            }
            buffer.toString()
        }
    }

    suspend fun enhancePrompt(
        rawPrompt: String,
        stylePreset: String,
        ingredientContext: String,
    ): String {
        val instruction = buildString {
            append("Perkuat dan sempurnakan prompt adegan berikut menjadi satu paragraf sinematik siap generate gambar/frame.\n")
            append("Gaya visual: $stylePreset.\n")
            if (ingredientContext.isNotBlank()) {
                append("Referensi aset aktif: $ingredientContext.\n")
            }
            append("Prompt awal: \"$rawPrompt\".\n")
            append("Balas HANYA dengan teks prompt hasil penyempurnaan tanpa tanda kutip dan tanpa penjelasan tambahan.")
        }
        return runWithFallback(primaryTextModel, fallbackTextModel) { model ->
            val buffer = StringBuilder()
            model.generateContentStream(instruction).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) buffer.append(delta)
            }
            buffer.toString().trim()
        }
    }

    suspend fun generateStoryboard(
        concept: String,
        stylePreset: String,
        ingredientContext: String,
    ): List<StoryboardSuggestion> {
        val prompt = buildString {
            append("Konsep cerita/iklan: $concept.\n")
            append("Gaya sinematografi: $stylePreset.\n")
            if (ingredientContext.isNotBlank()) {
                append("Aset Ingredients tersedia: $ingredientContext.\n")
            }
        }
        val jsonText = runWithFallback(primaryStoryboardModel, fallbackStoryboardModel) { model ->
            val buffer = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                buffer.append(chunk.text.orEmpty())
            }
            buffer.toString()
        }
        if (jsonText.isBlank()) {
            throw IllegalStateException("Model mengembalikan storyboard kosong.")
        }
        val root = JSONObject(jsonText)
        val arr = root.getJSONArray("shots")
        return buildList {
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                add(
                    StoryboardSuggestion(
                        title = obj.optString("title", "Shot ${i + 1}"),
                        prompt = obj.optString("prompt", ""),
                        cameraMotion = CameraMotion.fromWire(obj.optString("cameraMotion", "SLOW_ZOOM_IN")),
                        durationSec = obj.optInt("durationSec", 5).coerceIn(2, 15),
                    )
                )
            }
        }
    }

    suspend fun generateFrameImage(
        modelChoice: FlowModel,
        aspectRatio: FlowAspectRatio,
        promptText: String,
        referenceBitmaps: List<Bitmap> = emptyList(),
    ): Bitmap {
        val mappedRatio = when (aspectRatio) {
            FlowAspectRatio.LANDSCAPE_16_9 -> AspectRatio.LANDSCAPE_16x9
            FlowAspectRatio.PORTRAIT_9_16 -> AspectRatio.PORTRAIT_9x16
            FlowAspectRatio.SQUARE_1_1 -> AspectRatio.SQUARE_1x1
        }
        val config = generationConfig {
            responseModalities = listOf(ResponseModality.IMAGE)
            imageConfig = ImageConfig.builder()
                .setAspectRatio(mappedRatio)
                .setImageSize(ImageSize.SIZE_1K)
                .build()
        }
        val imageModel = Firebase.ai.generativeModel(
            modelName = modelChoice.wire,
            generationConfig = config,
        )

        Log.d(TAG, "Calling Firebase AI image model=${modelChoice.wire} ratio=${aspectRatio.wire}")
        val response = try {
            withTimeout(IMAGE_TIMEOUT_MS) {
                if (referenceBitmaps.isEmpty()) {
                    imageModel.generateContent(promptText)
                } else {
                    imageModel.generateContent(
                        content {
                            referenceBitmaps.take(3).forEach { bmp -> image(bmp) }
                            text(promptText)
                        }
                    )
                }
            }
        } catch (e: Exception) {
            val msg = e.message.orEmpty()
            if (msg.contains("404") || msg.contains("NOT_FOUND", ignoreCase = true)) {
                Log.e(TAG, "HTTP 404 / NOT_FOUND from image model=${modelChoice.wire}: $msg", e)
                throw IllegalStateException("Model gambar ${modelChoice.wire} tidak ditemukan (404).", e)
            }
            throw e
        }

        val imagePart = response.candidates.firstOrNull()
            ?.content?.parts?.filterIsInstance<ImagePart>()
            ?.firstOrNull()

        return imagePart?.image
            ?: throw IllegalStateException(
                "Model tidak mengembalikan gambar frame. Coba perjelas prompt Anda."
            )
    }
}
