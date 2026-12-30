package com.example.data

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class FlowAspectRatio(val wire: String, val label: String, val ratio: Float) {
    LANDSCAPE_16_9("16:9", "16:9", 16f / 9f),
    PORTRAIT_9_16("9:16", "9:16", 9f / 16f),
    SQUARE_1_1("1:1", "1:1", 1f);

    companion object {
        fun fromWire(value: String): FlowAspectRatio =
            entries.firstOrNull { it.wire == value } ?: LANDSCAPE_16_9
    }
}

enum class FlowModel(val wire: String, val shortLabel: String, val badge: String) {
    NANO_BANANA_2_1("gemini-nano-banana-2.1", "Nano Banana 2.1", "Cepat"),
    PRO_IMAGE("gemini-3-pro-image", "Nano Banana Pro", "Studio"),
    FLASH_LITE_IMAGE("gemini-3.1-flash-lite-image", "Nano Banana Lite", "Ringan");

    companion object {
        fun fromWire(value: String): FlowModel =
            entries.firstOrNull { it.wire == value } ?: NANO_BANANA_2_1
    }
}

enum class GenerationMode(val wire: String, val label: String, val hint: String) {
    TEXT_TO_SCENE(
        "TEXT_TO_SCENE",
        "Text to Scene",
        "Deskripsikan adegan sinematik, pencahayaan, dan sudut kamera..."
    ),
    FRAMES_TO_VIDEO(
        "FRAMES_TO_VIDEO",
        "Frames to Video",
        "Arahkan gerakan kamera & animasi dari frame acuan terpilih..."
    ),
    INGREDIENTS_TO_VIDEO(
        "INGREDIENTS_TO_VIDEO",
        "Ingredients to Video",
        "Sebut @karakter atau @objek agar konsisten di adegan baru..."
    );

    companion object {
        fun fromWire(value: String): GenerationMode =
            entries.firstOrNull { it.wire == value } ?: TEXT_TO_SCENE
    }
}

enum class CameraMotion(val wire: String, val label: String) {
    SLOW_ZOOM_IN("SLOW_ZOOM_IN", "Zoom In"),
    SLOW_ZOOM_OUT("SLOW_ZOOM_OUT", "Zoom Out"),
    PAN_LEFT("PAN_LEFT", "Pan Kiri"),
    PAN_RIGHT("PAN_RIGHT", "Pan Kanan"),
    ORBIT("ORBIT", "Orbit"),
    STATIC("STATIC", "Statis");

    companion object {
        fun fromWire(value: String): CameraMotion =
            entries.firstOrNull { it.wire == value } ?: SLOW_ZOOM_IN
    }
}

enum class IngredientCategory(val wire: String, val label: String) {
    CHARACTER("CHARACTER", "Karakter"),
    OBJECT("OBJECT", "Objek"),
    LOCATION("LOCATION", "Lokasi"),
    STYLE("STYLE", "Gaya");

    companion object {
        fun fromWire(value: String): IngredientCategory =
            entries.firstOrNull { it.wire == value } ?: CHARACTER
    }
}

val STYLE_PRESETS = listOf(
    "Anamorphic 35mm",
    "Cyber Noir",
    "Golden Hour",
    "Studio Macro",
    "Dokumenter",
    "Animasi 3D",
)

@Keep
@IgnoreExtraProperties
data class Project(
    @DocumentId val id: String = "",
    val userId: String = "",
    val title: String = "",
    val aspectRatio: String = FlowAspectRatio.LANDSCAPE_16_9.wire,
    val defaultModel: String = FlowModel.NANO_BANANA_2_1.wire,
    val stylePreset: String = STYLE_PRESETS.first(),
    val notes: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    fun toCreateMap(uid: String): Map<String, Any> = mapOf(
        "userId" to uid,
        "title" to title.trim().take(80),
        "aspectRatio" to FlowAspectRatio.fromWire(aspectRatio).wire,
        "defaultModel" to FlowModel.fromWire(defaultModel).wire,
        "stylePreset" to stylePreset.trim().ifBlank { STYLE_PRESETS.first() }.take(40),
        "notes" to notes.trim().take(500),
        "createdAt" to FieldValue.serverTimestamp(),
        "updatedAt" to FieldValue.serverTimestamp(),
    )
}

@Keep
@IgnoreExtraProperties
data class SceneShot(
    @DocumentId val id: String = "",
    val userId: String = "",
    val projectId: String = "",
    val title: String = "",
    val prompt: String = "",
    val mode: String = GenerationMode.TEXT_TO_SCENE.wire,
    val modelName: String = FlowModel.NANO_BANANA_2_1.wire,
    val aspectRatio: String = FlowAspectRatio.LANDSCAPE_16_9.wire,
    val cameraMotion: String = CameraMotion.SLOW_ZOOM_IN.wire,
    val durationSec: Long = 5L,
    val trimStartMs: Long = 0L,
    val trimEndMs: Long = 5000L,
    val orderIndex: Long = 0L,
    val onTimeline: Boolean = true,
    val ingredientTags: List<String> = emptyList(),
    val thumbnailResKey: String = "",
    val localImagePath: String = "",
    val versionNumber: Long = 1L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    val activeDurationMs: Long
        get() = (trimEndMs - trimStartMs).coerceAtLeast(500L)

    fun toCreateMap(uid: String, pid: String): Map<String, Any> {
        val safeDur = durationSec.coerceIn(2L, 15L)
        val maxMs = safeDur * 1000L
        val safeStart = trimStartMs.coerceIn(0L, maxMs - 500L)
        val safeEnd = trimEndMs.coerceIn(safeStart + 500L, maxMs)
        return buildMap<String, Any?> {
            put("userId", uid)
            put("projectId", pid)
            put("title", title.trim().ifBlank { "Shot Baru" }.take(80))
            put("prompt", prompt.trim().take(1000))
            put("mode", GenerationMode.fromWire(mode).wire)
            put("modelName", FlowModel.fromWire(modelName).wire)
            put("aspectRatio", FlowAspectRatio.fromWire(aspectRatio).wire)
            put("cameraMotion", CameraMotion.fromWire(cameraMotion).wire)
            put("durationSec", safeDur.toInt())
            put("trimStartMs", safeStart.toInt())
            put("trimEndMs", safeEnd.toInt())
            put("orderIndex", orderIndex.coerceIn(0L, 500L).toInt())
            put("onTimeline", onTimeline)
            put("ingredientTags", ingredientTags.take(10))
            if (thumbnailResKey.isNotBlank()) put("thumbnailResKey", thumbnailResKey.take(60))
            if (localImagePath.isNotBlank()) put("localImagePath", localImagePath.take(300))
            put("versionNumber", versionNumber.coerceIn(1L, 999L).toInt())
            put("createdAt", FieldValue.serverTimestamp())
            put("updatedAt", FieldValue.serverTimestamp())
        }.filterValues { it != null }.mapValues { it.value!! }
    }
}

@Keep
@IgnoreExtraProperties
data class Ingredient(
    @DocumentId val id: String = "",
    val userId: String = "",
    val handle: String = "",
    val name: String = "",
    val category: String = IngredientCategory.CHARACTER.wire,
    val description: String = "",
    val sampleResKey: String = "",
    val localImagePath: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    fun toCreateMap(uid: String): Map<String, Any> {
        val cleanHandle = sanitizeHandle(handle.ifBlank { name })
        return buildMap<String, Any?> {
            put("userId", uid)
            put("handle", cleanHandle)
            put("name", name.trim().ifBlank { cleanHandle }.take(60))
            put("category", IngredientCategory.fromWire(category).wire)
            put("description", description.trim().ifBlank { name.trim() }.take(500))
            if (sampleResKey.isNotBlank()) put("sampleResKey", sampleResKey.take(60))
            if (localImagePath.isNotBlank()) put("localImagePath", localImagePath.take(300))
            put("createdAt", FieldValue.serverTimestamp())
            put("updatedAt", FieldValue.serverTimestamp())
        }.filterValues { it != null }.mapValues { it.value!! }
    }

    companion object {
        fun sanitizeHandle(raw: String): String {
            val cleaned = raw.lowercase()
                .replace(Regex("[^a-z0-9_]+"), "_")
                .trim('_')
                .take(30)
            return cleaned.ifBlank { "asset" }
        }
    }
}

@Keep
@IgnoreExtraProperties
data class AgentMessage(
    @DocumentId val id: String = "",
    val userId: String = "",
    val role: String = "user",
    val text: String = "",
    val projectId: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
) {
    fun toCreateMap(uid: String): Map<String, Any> = buildMap<String, Any?> {
        put("userId", uid)
        put("role", if (role == "model") "model" else "user")
        put("text", text.trim().take(6000))
        if (projectId.isNotBlank()) put("projectId", projectId.take(128))
        put("createdAt", FieldValue.serverTimestamp())
    }.filterValues { it != null }.mapValues { it.value!! }
}

data class StoryboardSuggestion(
    val title: String,
    val prompt: String,
    val cameraMotion: CameraMotion,
    val durationSec: Int,
)

data class ProductAnalysis(
    val productName: String,
    val category: String,
    val visualHighlight: String,
    val hooks: List<String>,
    val problem: String,
    val solution: String,
    val ctrScore: Int,
    val ctaText: String,
    val ctrTips: List<String>,
    val captionHeadline: String,
    val scenePromptIdea: String,
    val voiceoverScript: String = "",
    val complianceNote: String = "",
    val avoidWords: List<String> = emptyList(),
) {
    fun toCopyableText(): String = buildString {
        appendLine("Produk: $productName ($category)")
        appendLine("Daya Tarik Visual: $visualHighlight")
        appendLine()
        appendLine("HOOK (3 Detik Pertama):")
        hooks.forEachIndexed { idx, hook -> appendLine("${idx + 1}. $hook") }
        appendLine()
        appendLine("MASALAH:")
        appendLine(problem)
        appendLine()
        appendLine("SOLUSI:")
        appendLine(solution)
        if (voiceoverScript.isNotBlank()) {
            appendLine()
            appendLine("NASKAH VOICEOVER (GAYA NATURAL):")
            appendLine(voiceoverScript)
        }
        appendLine()
        appendLine("SKOR CTR: $ctrScore/100")
        appendLine("CTA: $ctaText")
        appendLine("Caption: $captionHeadline")
        appendLine("Tips Optimasi CTR:")
        ctrTips.forEachIndexed { idx, tip -> appendLine("${idx + 1}. $tip") }
        if (complianceNote.isNotBlank() || avoidWords.isNotEmpty()) {
            appendLine()
            appendLine("KEAMANAN AFFILIATE:")
            if (complianceNote.isNotBlank()) appendLine(complianceNote)
            if (avoidWords.isNotEmpty()) appendLine("Hindari klaim: ${avoidWords.joinToString(", ")}")
        }
    }.trim()
}

@Keep
@IgnoreExtraProperties
data class UserProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val email: String = "",
    val displayName: String = "",
    val planStatus: String = PlanStatus.GRATIS.wire,
    val totalVideoGratis: Long = 0L,
    val videoHariIni: Long = 0L,
    val videoMingguIni: Long = 0L,
    val videoBulanIni: Long = 0L,
    val lastDayKey: String = "",
    val lastWeekKey: String = "",
    val lastMonthKey: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val lastLoginAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class AdminEntry(
    @DocumentId val id: String = "",
    val uid: String = "",
    val label: String = "",
    val addedBy: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class StudioConfig(
    val defaultModel: String = FlowModel.NANO_BANANA_2_1.wire,
    val defaultStylePreset: String = STYLE_PRESETS.first(),
    val announcement: String = "",
    val maintenanceEnabled: Boolean = false,
    val updatedBy: String = "",
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class PaymentRequest(
    @DocumentId val id: String = "",
    val userId: String = "",
    val userEmail: String = "",
    val displayName: String = "",
    val requestedPlan: String = PlanStatus.BULANAN_PRO.wire,
    val paymentMethod: String = "DANA",
    val senderInfo: String = "",
    val amountIdr: Long = 0L,
    val referenceNote: String = "",
    val status: String = "PENDING",
    val verifiedBy: String = "",
    val verifiedNote: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    fun toCreateMap(uid: String): Map<String, Any> = buildMap {
        put("userId", uid)
        put("userEmail", userEmail.trim().take(160))
        put("displayName", displayName.trim().ifBlank { userEmail.substringBefore("@") }.take(80))
        put("requestedPlan", requestedPlan)
        put("paymentMethod", if (paymentMethod == "GOPAY") "GOPAY" else "DANA")
        put("senderInfo", senderInfo.trim().take(120))
        put("amountIdr", amountIdr.coerceIn(1000L, 10_000_000L).toInt())
        if (referenceNote.isNotBlank()) {
            put("referenceNote", referenceNote.trim().take(200))
        }
        put("status", "PENDING")
        put("createdAt", FieldValue.serverTimestamp())
        put("updatedAt", FieldValue.serverTimestamp())
    }
}

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}
