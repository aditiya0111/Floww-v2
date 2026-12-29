package com.example.ai

import android.graphics.Bitmap
import android.util.Log
import com.example.data.CameraMotion
import com.example.data.FlowAspectRatio
import com.example.data.FlowModel
import com.example.data.ProductAnalysis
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

    private val productAnalysisSchema by lazy {
        Schema.obj(
            properties = mapOf(
                "productName" to Schema.string(description = "Nama atau jenis produk yang terlihat di foto"),
                "category" to Schema.string(description = "Kategori singkat produk, mis. Skincare, Minuman, Fashion, Gadget"),
                "visualHighlight" to Schema.string(description = "Daya tarik visual utama produk yang benar-benar terlihat di foto"),
                "hooks" to Schema.array(
                    items = Schema.string(),
                    description = "Tepat 3 kalimat Hook 3 detik pertama bergaya ngobrol santai seperti kreator manusia asli, pendek, jujur, dan aman aturan affiliate"
                ),
                "problem" to Schema.string(description = "Masalah harian yang relatable dengan gaya bahasa obrolan wajar, tanpa menakut-nakuti atau mengklaim kondisi medis"),
                "solution" to Schema.string(description = "Cara produk ini membantu secara wajar berdasarkan detail yang terlihat, pakai kata aman seperti membantu/mendukung/cocok buat, tanpa janji instan"),
                "voiceoverScript" to Schema.string(description = "Naskah voiceover 12-20 detik gaya ngobrol santai manusia asli Indonesia (kalimat pendek, jeda koma/titik natural, tanpa emoji, tanpa hashtag, tanpa klaim berlebihan)"),
                "ctrScore" to Schema.integer(description = "Prediksi skor potensi CTR foto produk dari 1 sampai 100"),
                "ctaText" to Schema.string(description = "Call-to-Action singkat, ramah, dan patuh aturan platform (mis. Cek detail dan variannya di keranjang ya)"),
                "ctrTips" to Schema.array(
                    items = Schema.string(),
                    description = "3 saran konkret meningkatkan CTR thumbnail, pencahayaan, atau penyampaian yang tetap aman untuk akun affiliate"
                ),
                "captionHeadline" to Schema.string(description = "1 caption singkat natural siap pakai tanpa klaim berlebihan, tanpa klikbait bohong, tanpa nomor WA/link luar"),
                "scenePromptIdea" to Schema.string(description = "1 prompt visual iklan sinematik realistis siap pakai untuk Studio"),
                "complianceNote" to Schema.string(description = "1 kalimat singkat catatan kepatuhan TikTok Shop/Shopee Affiliate khusus produk ini (mis. sebutkan pengungkapan promosi bila perlu dan hindari klaim hasil instan)"),
                "avoidWords" to Schema.array(
                    items = Schema.string(),
                    description = "2 sampai 4 contoh kata atau klaim sensitif yang wajib dihindari khusus kategori produk ini agar tidak kena pelanggaran affiliate"
                ),
            )
        )
    }

    private val productSystemPrompt =
        "Kamu adalah kreator affiliate Indonesia berpengalaman yang dikenal jujur, santai, dan paham aturan TikTok Shop, Shopee Affiliate, Tokopedia, serta Reels/Shorts. " +
            "Analisa foto produk hanya berdasarkan hal yang benar-benar terlihat di foto (kemasan, warna, tekstur, pencahayaan, keterbacaan label) dan catatan penjual. " +
            "Gaya bahasa wajib terdengar seperti suara manusia asli sedang bercerita ke teman: " +
            "gunakan kalimat pendek dan ringan, alur bicara natural, serta jeda tanda baca yang enak dibaca lisan. " +
            "Hindari gaya kaku ala robot/AI atau brosur lawas seperti 'Memperkenalkan', 'Solusinya adalah', 'Apakah Anda sering', 'Nikmati pengalaman luar biasa', 'Tidak dapat dipungkiri', atau tanda seru berlebihan. " +
            "Aturan wajib keamanan affiliate (patuh TikTok Shop & marketplace): " +
            "1) Dilarang klaim medis atau kesehatan (menyembuhkan, mengobati, mencegah penyakit, melangsingkan drastis, atau menyebut sertifikasi BPOM/halal/uji lab kecuali jelas terlihat di foto). " +
            "2) Dilarang klaim absolut/instan (100% ampuh, permanen, langsung putih dalam sehari, pasti berhasil, terbaik nomor 1, paling murah se-Indonesia, anti gagal). " +
            "3) Dilarang urgensi/diskon palsu (stok tinggal 1, diskon 90% cuma hari ini) dan dilarang mengarahkan transaksi ke luar platform (DM/WA/transfer). " +
            "4) Dilarang menjatuhkan merek lain atau menjanjikan before-after yang tidak realistis. " +
            "5) Gunakan frasa aman dan objektif seperti 'membantu', 'mendukung', 'terlihat praktis', 'buat kamu yang butuh', 'opsi menarik'. " +
            "6) Hindari emoji dan hashtag di dalam voiceoverScript agar enak dibaca sebagai suara asli manusia atau TTS. " +
            "Semua output wajib dalam Bahasa Indonesia yang hangat, natural, dan aman untuk komisi affiliate."

    private fun productAnalysisConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = productAnalysisSchema
        maxOutputTokens = 4096
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private val primaryProductModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            systemInstruction = content { text(productSystemPrompt) },
            generationConfig = productAnalysisConfig(ThinkingLevel.LOW)
        )
    }

    private val fallbackProductModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            systemInstruction = content { text(productSystemPrompt) },
            generationConfig = productAnalysisConfig(ThinkingLevel.MINIMAL)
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

    suspend fun analyzeProductPhoto(
        bitmap: Bitmap,
        extraNote: String = "",
    ): ProductAnalysis {
        val promptContent = content {
            image(bitmap)
            text(
                buildString {
                    append("Analisa foto produk ini untuk konten affiliate video pendek (TikTok Shop, Shopee Affiliate, Tokopedia, Reels, Shorts). ")
                    append("Tulis semua teks dengan nada ngobrol santai seperti suara manusia asli (bukan bahasa iklan kaku atau robot AI), jujur sesuai visual foto, dan 100% aman dari pelanggaran kebijakan platform. ")
                    append("Buat 3 Hook 3 detik pertama, 1 Masalah harian yang wajar, 1 Solusi aman tanpa klaim berlebihan, 1 naskah voiceoverStyle ngobrol (voiceoverScript) tanpa emoji/hashtag, skor potensi CTR (1-100), 1 CTA ramah, 3 tips CTR, 1 caption natural, 1 prompt visual studio, 1 catatan kepatuhan (complianceNote), dan 2-4 kata/klaim yang wajib dihindari (avoidWords).")
                    if (extraNote.isNotBlank()) {
                        append("\nCatatan tambahan dari penjual (gunakan hanya jika sesuai & aman): ${extraNote.trim()}")
                    }
                }
            )
        }

        val jsonText = runWithFallback(primaryProductModel, fallbackProductModel) { model ->
            val buffer = StringBuilder()
            model.generateContentStream(promptContent).collect { chunk ->
                buffer.append(chunk.text.orEmpty())
            }
            buffer.toString()
        }

        if (jsonText.isBlank()) {
            throw IllegalStateException("Model AI mengembalikan hasil analisa kosong.")
        }

        val root = JSONObject(jsonText)
        val hooksArr = root.optJSONArray("hooks")
        val hooks = buildList {
            if (hooksArr != null) {
                for (i in 0 until hooksArr.length()) {
                    val item = hooksArr.optString(i).trim()
                    if (item.isNotEmpty()) add(item)
                }
            }
        }
        val tipsArr = root.optJSONArray("ctrTips")
        val tips = buildList {
            if (tipsArr != null) {
                for (i in 0 until tipsArr.length()) {
                    val item = tipsArr.optString(i).trim()
                    if (item.isNotEmpty()) add(item)
                }
            }
        }

        val avoidArr = root.optJSONArray("avoidWords")
        val avoidWords = buildList {
            if (avoidArr != null) {
                for (i in 0 until avoidArr.length()) {
                    val item = avoidArr.optString(i).trim()
                    if (item.isNotEmpty()) add(item)
                }
            }
        }

        return ProductAnalysis(
            productName = root.optString("productName", "Produk"),
            category = root.optString("category", "Umum"),
            visualHighlight = root.optString("visualHighlight", ""),
            hooks = hooks,
            problem = root.optString("problem", ""),
            solution = root.optString("solution", ""),
            ctrScore = root.optInt("ctrScore", 70).coerceIn(1, 100),
            ctaText = root.optString("ctaText", ""),
            ctrTips = tips,
            captionHeadline = root.optString("captionHeadline", ""),
            scenePromptIdea = root.optString("scenePromptIdea", ""),
            voiceoverScript = root.optString("voiceoverScript", "").trim(),
            complianceNote = root.optString("complianceNote", "").trim(),
            avoidWords = avoidWords,
        )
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
