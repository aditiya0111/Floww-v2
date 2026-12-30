package com.example.data

import android.content.Context
import com.google.firebase.Timestamp
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/**
 * Local on-device store for Guest Mode ("Akun Tamu").
 * Never calls signInAnonymously() and never accesses Firestore without Google Sign-In.
 * Persists projects, shots, ingredients, agent chat, and GRATIS quota counters locally.
 */
class GuestLocalRepository(context: Context) : FlowStore {
    override val isGuestMode: Boolean = true

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val lock = Any()

    private val _projects = MutableStateFlow(loadProjects())
    private val _shots = MutableStateFlow(loadShots())
    private val _ingredients = MutableStateFlow(loadIngredients())
    private val _messages = MutableStateFlow(loadMessages())
    private val _profile = MutableStateFlow(loadProfile())

    override fun observeProjects(): Flow<List<Project>> = _projects.asStateFlow()

    override fun observeShots(projectId: String): Flow<List<SceneShot>> =
        _shots.map { list -> list.filter { it.projectId == projectId }.sortedBy { it.orderIndex } }

    override fun observeIngredients(): Flow<List<Ingredient>> = _ingredients.asStateFlow()

    override fun observeAgentMessages(): Flow<List<AgentMessage>> = _messages.asStateFlow()

    override fun observeStudioConfig(): Flow<StudioConfig> = flowOf(StudioConfig())

    override fun observeCurrentUserProfile(): Flow<UserProfile?> = _profile.asStateFlow()

    override fun observeAllUserProfiles(): Flow<List<UserProfile>> = flowOf(emptyList())

    override fun observeAdmins(): Flow<List<AdminEntry>> = flowOf(emptyList())

    override fun observeMyPaymentRequests(): Flow<List<PaymentRequest>> = flowOf(emptyList())

    override fun observeAllPaymentRequests(): Flow<List<PaymentRequest>> = flowOf(emptyList())

    override suspend fun createProject(
        title: String,
        aspectRatio: FlowAspectRatio,
        defaultModel: FlowModel,
        stylePreset: String,
        notes: String,
    ): Result<String> {
        val cleanTitle = title.trim()
        if (cleanTitle.isEmpty()) return Result.failure(IllegalArgumentException("Judul proyek tidak boleh kosong."))
        val id = "guest_proj_${UUID.randomUUID().toString().take(8)}"
        val now = Timestamp.now()
        val project = Project(
            id = id,
            userId = GUEST_UID,
            title = cleanTitle.take(80),
            aspectRatio = aspectRatio.wire,
            defaultModel = defaultModel.wire,
            stylePreset = stylePreset.ifBlank { STYLE_PRESETS.first() }.take(40),
            notes = notes.take(500),
            createdAt = now,
            updatedAt = now,
        )
        synchronized(lock) {
            val next = listOf(project) + _projects.value
            _projects.value = next
            saveProjects(next)
        }
        return Result.success(id)
    }

    override suspend fun updateProjectSettings(
        projectId: String,
        title: String?,
        aspectRatio: FlowAspectRatio?,
        defaultModel: FlowModel?,
        stylePreset: String?,
    ): Result<Unit> {
        synchronized(lock) {
            val next = _projects.value.map { proj ->
                if (proj.id == projectId) {
                    proj.copy(
                        title = if (!title.isNullOrBlank()) title.trim().take(80) else proj.title,
                        aspectRatio = aspectRatio?.wire ?: proj.aspectRatio,
                        defaultModel = defaultModel?.wire ?: proj.defaultModel,
                        stylePreset = if (!stylePreset.isNullOrBlank()) stylePreset.trim().take(40) else proj.stylePreset,
                        updatedAt = Timestamp.now(),
                    )
                } else {
                    proj
                }
            }
            _projects.value = next
            saveProjects(next)
        }
        return Result.success(Unit)
    }

    override suspend fun deleteProject(projectId: String): Result<Unit> {
        synchronized(lock) {
            val nextProj = _projects.value.filterNot { it.id == projectId }
            val nextShots = _shots.value.filterNot { it.projectId == projectId }
            _projects.value = nextProj
            _shots.value = nextShots
            saveProjects(nextProj)
            saveShots(nextShots)
        }
        return Result.success(Unit)
    }

    override suspend fun addShot(projectId: String, shot: SceneShot): Result<String> {
        if (shot.prompt.isBlank()) return Result.failure(IllegalArgumentException("Prompt adegan tidak boleh kosong."))
        val id = "guest_shot_${UUID.randomUUID().toString().take(8)}"
        val safeDur = shot.durationSec.coerceIn(2L, 15L)
        val maxMs = safeDur * 1000L
        val safeStart = shot.trimStartMs.coerceIn(0L, maxMs - 500L)
        val safeEnd = shot.trimEndMs.coerceIn(safeStart + 500L, maxMs)
        val now = Timestamp.now()
        val saved = shot.copy(
            id = id,
            userId = GUEST_UID,
            projectId = projectId,
            title = shot.title.trim().ifBlank { "Shot Baru" }.take(80),
            prompt = shot.prompt.trim().take(1000),
            durationSec = safeDur,
            trimStartMs = safeStart,
            trimEndMs = safeEnd,
            createdAt = now,
            updatedAt = now,
        )
        synchronized(lock) {
            val next = _shots.value + saved
            _shots.value = next
            saveShots(next)
        }
        return Result.success(id)
    }

    override suspend fun updateShot(
        projectId: String,
        shotId: String,
        updates: Map<String, Any>,
    ): Result<Unit> {
        synchronized(lock) {
            val next = _shots.value.map { shot ->
                if (shot.id == shotId && shot.projectId == projectId) {
                    shot.copy(
                        onTimeline = (updates["onTimeline"] as? Boolean) ?: shot.onTimeline,
                        cameraMotion = (updates["cameraMotion"] as? String) ?: shot.cameraMotion,
                        trimStartMs = (updates["trimStartMs"] as? Number)?.toLong() ?: shot.trimStartMs,
                        trimEndMs = (updates["trimEndMs"] as? Number)?.toLong() ?: shot.trimEndMs,
                        orderIndex = (updates["orderIndex"] as? Number)?.toLong() ?: shot.orderIndex,
                        updatedAt = Timestamp.now(),
                    )
                } else {
                    shot
                }
            }
            _shots.value = next
            saveShots(next)
        }
        return Result.success(Unit)
    }

    override suspend fun deleteShot(projectId: String, shotId: String): Result<Unit> {
        synchronized(lock) {
            val next = _shots.value.filterNot { it.id == shotId && it.projectId == projectId }
            _shots.value = next
            saveShots(next)
        }
        return Result.success(Unit)
    }

    override suspend fun addIngredient(ingredient: Ingredient): Result<String> {
        if (ingredient.name.isBlank()) return Result.failure(IllegalArgumentException("Nama aset tidak boleh kosong."))
        val id = "guest_ing_${UUID.randomUUID().toString().take(8)}"
        val cleanHandle = Ingredient.sanitizeHandle(ingredient.handle.ifBlank { ingredient.name })
        val now = Timestamp.now()
        val saved = ingredient.copy(
            id = id,
            userId = GUEST_UID,
            handle = cleanHandle,
            name = ingredient.name.trim().take(60),
            description = ingredient.description.trim().ifBlank { ingredient.name.trim() }.take(500),
            createdAt = now,
            updatedAt = now,
        )
        synchronized(lock) {
            val next = listOf(saved) + _ingredients.value
            _ingredients.value = next
            saveIngredients(next)
        }
        return Result.success(id)
    }

    override suspend fun deleteIngredient(ingredientId: String): Result<Unit> {
        synchronized(lock) {
            val next = _ingredients.value.filterNot { it.id == ingredientId }
            _ingredients.value = next
            saveIngredients(next)
        }
        return Result.success(Unit)
    }

    override suspend fun addAgentMessage(role: String, text: String, projectId: String): Result<String> {
        if (text.isBlank()) return Result.failure(IllegalArgumentException("Pesan tidak boleh kosong."))
        val id = "guest_msg_${UUID.randomUUID().toString().take(8)}"
        val saved = AgentMessage(
            id = id,
            userId = GUEST_UID,
            role = if (role == "model") "model" else "user",
            text = text.trim().take(6000),
            projectId = projectId,
            createdAt = Timestamp.now(),
        )
        synchronized(lock) {
            val next = _messages.value + saved
            _messages.value = next
            saveMessages(next)
        }
        return Result.success(id)
    }

    override suspend fun clearAgentMessages(ids: List<String>): Result<Unit> {
        synchronized(lock) {
            val idSet = ids.toSet()
            val next = _messages.value.filterNot { it.id in idSet }
            _messages.value = next
            saveMessages(next)
        }
        return Result.success(Unit)
    }

    override suspend fun seedStarterShowcase(projectId: String): Result<Unit> {
        val starterIngredients = listOf(
            Ingredient(
                handle = "nara",
                name = "Nara (Penjelajah)",
                category = IngredientCategory.CHARACTER.wire,
                description = "Penjelajah sci-fi Asia Tenggara mengenakan jaket matte arang dengan aksen kerah cyan.",
                sampleResKey = "character",
            ),
            Ingredient(
                handle = "parfum_kaca",
                name = "Botol Kristal",
                category = IngredientCategory.OBJECT.wire,
                description = "Botol parfum kaca faset mewah di atas batu basalt vulkanik dengan kabut tipis.",
                sampleResKey = "product",
            ),
            Ingredient(
                handle = "mercusuar",
                name = "Mercusuar Senja",
                category = IngredientCategory.LOCATION.wire,
                description = "Tebing laut berkabut saat senja keemasan dengan sorotan lampu hangat menembus kabut.",
                sampleResKey = "lighthouse",
            ),
        )
        starterIngredients.forEach { addIngredient(it) }

        val starterShots = listOf(
            SceneShot(
                title = "Shot 01 · Establishing",
                prompt = "Establishing shot sinematik jalanan malam hujan bergaya Jakarta-Tokyo, refleksi neon cyan dan amber di aspal basah, 35mm anamorphic.",
                mode = GenerationMode.TEXT_TO_SCENE.wire,
                modelName = FlowModel.NANO_BANANA_2_1.wire,
                aspectRatio = FlowAspectRatio.LANDSCAPE_16_9.wire,
                cameraMotion = CameraMotion.SLOW_ZOOM_IN.wire,
                durationSec = 5L,
                trimStartMs = 0L,
                trimEndMs = 5000L,
                orderIndex = 0L,
                onTimeline = true,
                ingredientTags = listOf("nara"),
                thumbnailResKey = "hero",
                versionNumber = 1L,
            ),
            SceneShot(
                title = "Shot 02 · Macro Reveal",
                prompt = "Close-up @parfum_kaca di atas batu basalt basah dengan kabut halus berputar, pencahayaan rim amber dan cyan.",
                mode = GenerationMode.INGREDIENTS_TO_VIDEO.wire,
                modelName = FlowModel.NANO_BANANA_2_1.wire,
                aspectRatio = FlowAspectRatio.LANDSCAPE_16_9.wire,
                cameraMotion = CameraMotion.ORBIT.wire,
                durationSec = 4L,
                trimStartMs = 0L,
                trimEndMs = 4000L,
                orderIndex = 1L,
                onTimeline = true,
                ingredientTags = listOf("parfum_kaca"),
                thumbnailResKey = "product",
                versionNumber = 1L,
            ),
            SceneShot(
                title = "Shot 03 · Finale Horizon",
                prompt = "Pemandangan luas @mercusuar saat senja berkabut, ombak samudra menghantam tebing, sorotan lampu keemasan.",
                mode = GenerationMode.FRAMES_TO_VIDEO.wire,
                modelName = FlowModel.NANO_BANANA_2_1.wire,
                aspectRatio = FlowAspectRatio.LANDSCAPE_16_9.wire,
                cameraMotion = CameraMotion.PAN_RIGHT.wire,
                durationSec = 6L,
                trimStartMs = 0L,
                trimEndMs = 6000L,
                orderIndex = 2L,
                onTimeline = true,
                ingredientTags = listOf("mercusuar"),
                thumbnailResKey = "lighthouse",
                versionNumber = 1L,
            ),
        )
        starterShots.forEach { addShot(projectId, it) }
        return Result.success(Unit)
    }

    override suspend fun syncCurrentUserProfile(): Result<Unit> {
        // Ensure a valid local GUEST profile exists with current period keys
        synchronized(lock) {
            val existing = _profile.value
            if (existing.lastDayKey.isBlank()) {
                val keys = QuotaPeriodKeys.current()
                val initialized = existing.copy(
                    lastDayKey = keys.dayKey,
                    lastWeekKey = keys.weekKey,
                    lastMonthKey = keys.monthKey,
                )
                _profile.value = initialized
                saveProfile(initialized)
            }
        }
        return Result.success(Unit)
    }

    override suspend fun checkCurrentUserQuota(): QuotaCheckResult {
        return QuotaPolicy.evaluate(_profile.value, QuotaPeriodKeys.current())
    }

    override suspend fun consumeGenerationQuota(): Result<QuotaCheckResult> {
        synchronized(lock) {
            val keys = QuotaPeriodKeys.current()
            val current = _profile.value
            val check = QuotaPolicy.evaluate(current, keys)
            if (check is QuotaCheckResult.Denied) {
                return Result.success(check)
            }
            val nextUpdate = QuotaPolicy.buildIncrementUpdate(current, keys)
            val updated = current.copy(
                planStatus = PlanStatus.GRATIS.wire,
                totalVideoGratis = (nextUpdate["totalVideoGratis"] as? Long) ?: current.totalVideoGratis,
                videoHariIni = (nextUpdate["videoHariIni"] as? Long) ?: current.videoHariIni,
                videoMingguIni = (nextUpdate["videoMingguIni"] as? Long) ?: current.videoMingguIni,
                videoBulanIni = (nextUpdate["videoBulanIni"] as? Long) ?: current.videoBulanIni,
                lastDayKey = (nextUpdate["lastDayKey"] as? String) ?: current.lastDayKey,
                lastWeekKey = (nextUpdate["lastWeekKey"] as? String) ?: current.lastWeekKey,
                lastMonthKey = (nextUpdate["lastMonthKey"] as? String) ?: current.lastMonthKey,
            )
            _profile.value = updated
            saveProfile(updated)
            return Result.success(QuotaCheckResult.Allowed)
        }
    }

    override suspend fun adminUpdateUserPlan(
        targetUid: String,
        plan: PlanStatus,
        resetCounters: Boolean,
    ): Result<Unit> = Result.failure(IllegalStateException("Login Google diperlukan untuk fitur ini."))

    override suspend fun checkIsCurrentUserAdmin(): Boolean = false

    override suspend fun grantAdmin(targetUid: String, label: String): Result<Unit> =
        Result.failure(IllegalStateException("Login Google diperlukan untuk fitur ini."))

    override suspend fun revokeAdmin(targetUid: String): Result<Unit> =
        Result.failure(IllegalStateException("Login Google diperlukan untuk fitur ini."))

    override suspend fun updateStudioConfig(
        defaultModel: FlowModel,
        defaultStylePreset: String,
        announcement: String,
        maintenanceEnabled: Boolean,
    ): Result<Unit> = Result.failure(IllegalStateException("Login Google diperlukan untuk fitur ini."))

    override suspend fun submitPaymentConfirmation(
        plan: PlanStatus,
        paymentMethod: String,
        senderInfo: String,
        amountIdr: Long,
        referenceNote: String,
    ): Result<String> = Result.failure(IllegalStateException("Login Google diperlukan untuk mengirim konfirmasi pembayaran."))

    override suspend fun adminResolvePaymentRequest(
        request: PaymentRequest,
        approve: Boolean,
    ): Result<Unit> = Result.failure(IllegalStateException("Login Google diperlukan untuk fitur ini."))

    // --- SharedPreferences JSON Serialization ---
    private fun loadProfile(): UserProfile {
        val keys = QuotaPeriodKeys.current()
        val raw = prefs.getString(KEY_PROFILE, null) ?: return UserProfile(
            id = GUEST_UID,
            userId = GUEST_UID,
            email = "Tamu (Lokal)",
            displayName = "Akun Tamu",
            planStatus = PlanStatus.GRATIS.wire,
            totalVideoGratis = 0L,
            videoHariIni = 0L,
            videoMingguIni = 0L,
            videoBulanIni = 0L,
            lastDayKey = keys.dayKey,
            lastWeekKey = keys.weekKey,
            lastMonthKey = keys.monthKey,
        )
        return try {
            val obj = JSONObject(raw)
            UserProfile(
                id = GUEST_UID,
                userId = GUEST_UID,
                email = "Tamu (Lokal)",
                displayName = "Akun Tamu",
                planStatus = PlanStatus.GRATIS.wire, // Guest is strictly pinned to GRATIS
                totalVideoGratis = obj.optLong("totalVideoGratis", 0L),
                videoHariIni = obj.optLong("videoHariIni", 0L),
                videoMingguIni = obj.optLong("videoMingguIni", 0L),
                videoBulanIni = obj.optLong("videoBulanIni", 0L),
                lastDayKey = obj.optString("lastDayKey", keys.dayKey),
                lastWeekKey = obj.optString("lastWeekKey", keys.weekKey),
                lastMonthKey = obj.optString("lastMonthKey", keys.monthKey),
            )
        } catch (_: Exception) {
            UserProfile(
                id = GUEST_UID,
                userId = GUEST_UID,
                email = "Tamu (Lokal)",
                displayName = "Akun Tamu",
                planStatus = PlanStatus.GRATIS.wire,
                lastDayKey = keys.dayKey,
                lastWeekKey = keys.weekKey,
                lastMonthKey = keys.monthKey,
            )
        }
    }

    private fun saveProfile(profile: UserProfile) {
        val obj = JSONObject().apply {
            put("totalVideoGratis", profile.totalVideoGratis)
            put("videoHariIni", profile.videoHariIni)
            put("videoMingguIni", profile.videoMingguIni)
            put("videoBulanIni", profile.videoBulanIni)
            put("lastDayKey", profile.lastDayKey)
            put("lastWeekKey", profile.lastWeekKey)
            put("lastMonthKey", profile.lastMonthKey)
        }
        prefs.edit().putString(KEY_PROFILE, obj.toString()).apply()
    }

    private fun loadProjects(): List<Project> {
        val raw = prefs.getString(KEY_PROJECTS, null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            List(arr.length()) { idx ->
                val obj = arr.getJSONObject(idx)
                Project(
                    id = obj.optString("id"),
                    userId = GUEST_UID,
                    title = obj.optString("title"),
                    aspectRatio = obj.optString("aspectRatio", FlowAspectRatio.LANDSCAPE_16_9.wire),
                    defaultModel = obj.optString("defaultModel", FlowModel.NANO_BANANA_2_1.wire),
                    stylePreset = obj.optString("stylePreset", STYLE_PRESETS.first()),
                    notes = obj.optString("notes", ""),
                )
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun saveProjects(list: List<Project>) {
        val arr = JSONArray()
        list.forEach { p ->
            arr.put(
                JSONObject().apply {
                    put("id", p.id)
                    put("title", p.title)
                    put("aspectRatio", p.aspectRatio)
                    put("defaultModel", p.defaultModel)
                    put("stylePreset", p.stylePreset)
                    put("notes", p.notes)
                }
            )
        }
        prefs.edit().putString(KEY_PROJECTS, arr.toString()).apply()
    }

    private fun loadShots(): List<SceneShot> {
        val raw = prefs.getString(KEY_SHOTS, null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            List(arr.length()) { idx ->
                val obj = arr.getJSONObject(idx)
                val tagsArr = obj.optJSONArray("ingredientTags") ?: JSONArray()
                val tags = List(tagsArr.length()) { t -> tagsArr.optString(t) }
                SceneShot(
                    id = obj.optString("id"),
                    userId = GUEST_UID,
                    projectId = obj.optString("projectId"),
                    title = obj.optString("title"),
                    prompt = obj.optString("prompt"),
                    mode = obj.optString("mode", GenerationMode.TEXT_TO_SCENE.wire),
                    modelName = obj.optString("modelName", FlowModel.NANO_BANANA_2_1.wire),
                    aspectRatio = obj.optString("aspectRatio", FlowAspectRatio.LANDSCAPE_16_9.wire),
                    cameraMotion = obj.optString("cameraMotion", CameraMotion.SLOW_ZOOM_IN.wire),
                    durationSec = obj.optLong("durationSec", 5L),
                    trimStartMs = obj.optLong("trimStartMs", 0L),
                    trimEndMs = obj.optLong("trimEndMs", 5000L),
                    orderIndex = obj.optLong("orderIndex", 0L),
                    onTimeline = obj.optBoolean("onTimeline", true),
                    ingredientTags = tags,
                    thumbnailResKey = obj.optString("thumbnailResKey", ""),
                    localImagePath = obj.optString("localImagePath", ""),
                    versionNumber = obj.optLong("versionNumber", 1L),
                )
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun saveShots(list: List<SceneShot>) {
        val arr = JSONArray()
        list.forEach { s ->
            arr.put(
                JSONObject().apply {
                    put("id", s.id)
                    put("projectId", s.projectId)
                    put("title", s.title)
                    put("prompt", s.prompt)
                    put("mode", s.mode)
                    put("modelName", s.modelName)
                    put("aspectRatio", s.aspectRatio)
                    put("cameraMotion", s.cameraMotion)
                    put("durationSec", s.durationSec)
                    put("trimStartMs", s.trimStartMs)
                    put("trimEndMs", s.trimEndMs)
                    put("orderIndex", s.orderIndex)
                    put("onTimeline", s.onTimeline)
                    put("ingredientTags", JSONArray(s.ingredientTags))
                    put("thumbnailResKey", s.thumbnailResKey)
                    put("localImagePath", s.localImagePath)
                    put("versionNumber", s.versionNumber)
                }
            )
        }
        prefs.edit().putString(KEY_SHOTS, arr.toString()).apply()
    }

    private fun loadIngredients(): List<Ingredient> {
        val raw = prefs.getString(KEY_INGREDIENTS, null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            List(arr.length()) { idx ->
                val obj = arr.getJSONObject(idx)
                Ingredient(
                    id = obj.optString("id"),
                    userId = GUEST_UID,
                    handle = obj.optString("handle"),
                    name = obj.optString("name"),
                    category = obj.optString("category", IngredientCategory.CHARACTER.wire),
                    description = obj.optString("description"),
                    sampleResKey = obj.optString("sampleResKey", ""),
                    localImagePath = obj.optString("localImagePath", ""),
                )
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun saveIngredients(list: List<Ingredient>) {
        val arr = JSONArray()
        list.forEach { i ->
            arr.put(
                JSONObject().apply {
                    put("id", i.id)
                    put("handle", i.handle)
                    put("name", i.name)
                    put("category", i.category)
                    put("description", i.description)
                    put("sampleResKey", i.sampleResKey)
                    put("localImagePath", i.localImagePath)
                }
            )
        }
        prefs.edit().putString(KEY_INGREDIENTS, arr.toString()).apply()
    }

    private fun loadMessages(): List<AgentMessage> {
        val raw = prefs.getString(KEY_MESSAGES, null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            List(arr.length()) { idx ->
                val obj = arr.getJSONObject(idx)
                AgentMessage(
                    id = obj.optString("id"),
                    userId = GUEST_UID,
                    role = obj.optString("role", "user"),
                    text = obj.optString("text"),
                    projectId = obj.optString("projectId", ""),
                )
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun saveMessages(list: List<AgentMessage>) {
        val arr = JSONArray()
        list.forEach { m ->
            arr.put(
                JSONObject().apply {
                    put("id", m.id)
                    put("role", m.role)
                    put("text", m.text)
                    put("projectId", m.projectId)
                }
            )
        }
        prefs.edit().putString(KEY_MESSAGES, arr.toString()).apply()
    }

    companion object {
        const val GUEST_UID = "guest_local_user"
        private const val PREFS_NAME = "flow_guest_store"
        private const val KEY_PROFILE = "guest_profile"
        private const val KEY_PROJECTS = "guest_projects"
        private const val KEY_SHOTS = "guest_shots"
        private const val KEY_INGREDIENTS = "guest_ingredients"
        private const val KEY_MESSAGES = "guest_messages"
        private const val KEY_GUEST_ACTIVE = "guest_mode_active"

        fun isGuestSessionActive(context: Context): Boolean =
            context.applicationContext
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getBoolean(KEY_GUEST_ACTIVE, false)

        fun setGuestSessionActive(context: Context, active: Boolean) {
            context.applicationContext
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_GUEST_ACTIVE, active)
                .apply()
        }
    }
}
