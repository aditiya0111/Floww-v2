package com.example.data

import android.content.Context
import com.example.R
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class FlowRepository(private val db: FirebaseFirestore) : FlowStore {
    override val isGuestMode: Boolean = false

    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private val auth = Firebase.auth

    private fun requireUserId(): String =
        auth.currentUser?.uid
            ?: throw IllegalStateException("Silakan masuk dengan Google terlebih dahulu.")

    private fun projectsRef(uid: String) =
        db.collection("users").document(uid).collection("projects")

    private fun shotsRef(uid: String, projectId: String) =
        projectsRef(uid).document(projectId).collection("shots")

    private fun ingredientsRef(uid: String) =
        db.collection("users").document(uid).collection("ingredients")

    private fun agentMessagesRef(uid: String) =
        db.collection("users").document(uid).collection("agent_messages")

    // --- Real-time Observation Streams ---
    override fun observeProjects(): Flow<List<Project>> = flow {
        val uid = requireUserId()
        val path = "users/$uid/projects"
        emitAll(
            projectsRef(uid)
                .orderBy("updatedAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { snap ->
                    snap.toObjects(Project::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .catch { error -> logAndRethrow(error, OperationType.LIST, path, uid) }
        )
    }

    override fun observeShots(projectId: String): Flow<List<SceneShot>> = flow {
        val uid = requireUserId()
        val path = "users/$uid/projects/$projectId/shots"
        emitAll(
            shotsRef(uid, projectId)
                .orderBy("orderIndex", Query.Direction.ASCENDING)
                .snapshots()
                .map { snap ->
                    snap.toObjects(SceneShot::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .catch { error -> logAndRethrow(error, OperationType.LIST, path, uid) }
        )
    }

    override fun observeIngredients(): Flow<List<Ingredient>> = flow {
        val uid = requireUserId()
        val path = "users/$uid/ingredients"
        emitAll(
            ingredientsRef(uid)
                .orderBy("updatedAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { snap ->
                    snap.toObjects(Ingredient::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .catch { error -> logAndRethrow(error, OperationType.LIST, path, uid) }
        )
    }

    override fun observeAgentMessages(): Flow<List<AgentMessage>> = flow {
        val uid = requireUserId()
        val path = "users/$uid/agent_messages"
        emitAll(
            agentMessagesRef(uid)
                .orderBy("createdAt", Query.Direction.ASCENDING)
                .snapshots()
                .map { snap ->
                    snap.toObjects(AgentMessage::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .catch { error -> logAndRethrow(error, OperationType.LIST, path, uid) }
        )
    }

    private fun logAndRethrow(
        error: Throwable,
        op: OperationType,
        path: String,
        uid: String,
    ): Nothing {
        val fsError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (fsError == null && error is CancellationException) throw error
        val toLog = fsError ?: (error as? Exception)
        if (toLog != null && auth.currentUser?.uid == uid) {
            handleFirestoreError(toLog, op, path)
        }
        throw error
    }

    // --- Projects CRUD ---
    override suspend fun createProject(
        title: String,
        aspectRatio: FlowAspectRatio,
        defaultModel: FlowModel,
        stylePreset: String,
        notes: String,
    ): Result<String> {
        var path = "users/${auth.currentUser?.uid ?: "unauth"}/projects"
        return try {
            val uid = requireUserId()
            val cleanTitle = title.trim()
            require(cleanTitle.isNotEmpty()) { "Judul proyek tidak boleh kosong." }
            val docRef = projectsRef(uid).document()
            path = docRef.path
            val model = Project(
                title = cleanTitle.take(80),
                aspectRatio = aspectRatio.wire,
                defaultModel = defaultModel.wire,
                stylePreset = stylePreset.ifBlank { STYLE_PRESETS.first() }.take(40),
                notes = notes.take(500),
            )
            docRef.set(model.toCreateMap(uid)).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    override suspend fun updateProjectSettings(
        projectId: String,
        title: String?,
        aspectRatio: FlowAspectRatio?,
        defaultModel: FlowModel?,
        stylePreset: String?,
    ): Result<Unit> {
        var path = "users/${auth.currentUser?.uid ?: "unauth"}/projects/$projectId"
        return try {
            val uid = requireUserId()
            val docRef = projectsRef(uid).document(projectId)
            path = docRef.path
            val updates = buildMap<String, Any> {
                if (!title.isNullOrBlank()) put("title", title.trim().take(80))
                if (aspectRatio != null) put("aspectRatio", aspectRatio.wire)
                if (defaultModel != null) put("defaultModel", defaultModel.wire)
                if (!stylePreset.isNullOrBlank()) put("stylePreset", stylePreset.trim().take(40))
                put("updatedAt", FieldValue.serverTimestamp())
            }
            docRef.update(updates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    override suspend fun deleteProject(projectId: String): Result<Unit> {
        var path = "users/${auth.currentUser?.uid ?: "unauth"}/projects/$projectId"
        return try {
            val uid = requireUserId()
            val docRef = projectsRef(uid).document(projectId)
            path = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    // --- Shots CRUD ---
    override suspend fun addShot(projectId: String, shot: SceneShot): Result<String> {
        var path = "users/${auth.currentUser?.uid ?: "unauth"}/projects/$projectId/shots"
        return try {
            val uid = requireUserId()
            require(shot.prompt.isNotBlank()) { "Prompt adegan tidak boleh kosong." }
            val docRef = shotsRef(uid, projectId).document()
            path = docRef.path
            docRef.set(shot.toCreateMap(uid, projectId)).await()
            projectsRef(uid).document(projectId)
                .update("updatedAt", FieldValue.serverTimestamp())
                .await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    override suspend fun updateShot(
        projectId: String,
        shotId: String,
        updates: Map<String, Any>,
    ): Result<Unit> {
        var path = "users/${auth.currentUser?.uid ?: "unauth"}/projects/$projectId/shots/$shotId"
        return try {
            val uid = requireUserId()
            val docRef = shotsRef(uid, projectId).document(shotId)
            path = docRef.path
            val payload = updates.toMutableMap().apply {
                put("updatedAt", FieldValue.serverTimestamp())
            }
            docRef.update(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    override suspend fun deleteShot(projectId: String, shotId: String): Result<Unit> {
        var path = "users/${auth.currentUser?.uid ?: "unauth"}/projects/$projectId/shots/$shotId"
        return try {
            val uid = requireUserId()
            val docRef = shotsRef(uid, projectId).document(shotId)
            path = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    // --- Ingredients CRUD ---
    override suspend fun addIngredient(ingredient: Ingredient): Result<String> {
        var path = "users/${auth.currentUser?.uid ?: "unauth"}/ingredients"
        return try {
            val uid = requireUserId()
            require(ingredient.name.isNotBlank()) { "Nama aset tidak boleh kosong." }
            val docRef = ingredientsRef(uid).document()
            path = docRef.path
            docRef.set(ingredient.toCreateMap(uid)).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    override suspend fun deleteIngredient(ingredientId: String): Result<Unit> {
        var path = "users/${auth.currentUser?.uid ?: "unauth"}/ingredients/$ingredientId"
        return try {
            val uid = requireUserId()
            val docRef = ingredientsRef(uid).document(ingredientId)
            path = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    // --- Agent Messages CRUD ---
    override suspend fun addAgentMessage(role: String, text: String, projectId: String): Result<String> {
        var path = "users/${auth.currentUser?.uid ?: "unauth"}/agent_messages"
        return try {
            val uid = requireUserId()
            require(text.isNotBlank()) { "Pesan tidak boleh kosong." }
            val docRef = agentMessagesRef(uid).document()
            path = docRef.path
            val msg = AgentMessage(role = role, text = text, projectId = projectId)
            docRef.set(msg.toCreateMap(uid)).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    override suspend fun clearAgentMessages(ids: List<String>): Result<Unit> {
        var path = "users/${auth.currentUser?.uid ?: "unauth"}/agent_messages"
        return try {
            val uid = requireUserId()
            if (ids.isEmpty()) return Result.success(Unit)
            val batch = db.batch()
            ids.take(450).forEach { id ->
                batch.delete(agentMessagesRef(uid).document(id))
            }
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    // --- Starter Showcase Seeding (uses static bundled drawables only for demo template) ---
    override suspend fun seedStarterShowcase(projectId: String): Result<Unit> {
        var path = "users/${auth.currentUser?.uid ?: "unauth"}/projects/$projectId"
        return try {
            val uid = requireUserId()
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
            starterIngredients.forEach { ing ->
                val ref = ingredientsRef(uid).document()
                ref.set(ing.toCreateMap(uid)).await()
            }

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
            starterShots.forEach { shot ->
                val ref = shotsRef(uid, projectId).document()
                ref.set(shot.toCreateMap(uid, projectId)).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    // --- User Profile Sync, Quota Enforcement & Admin RBAC ---
    override suspend fun syncCurrentUserProfile(): Result<Unit> {
        val user = auth.currentUser ?: return Result.failure(IllegalStateException("Belum masuk."))
        val uid = user.uid
        val path = "user_profiles/$uid"
        return try {
            val docRef = db.collection("user_profiles").document(uid)
            val snap = docRef.get().await()
            val email = user.email.orEmpty().take(160)
            val name = user.displayName.orEmpty().ifBlank { email.substringBefore("@") }.take(80)
            val keys = QuotaPeriodKeys.current()
            if (snap.exists()) {
                val updates = mutableMapOf<String, Any>(
                    "email" to email,
                    "displayName" to name,
                    "lastLoginAt" to FieldValue.serverTimestamp(),
                )
                if (!snap.contains("planStatus")) {
                    // One-time migration for legacy profile documents missing quota fields
                    updates["planStatus"] = PlanStatus.GRATIS.wire
                    updates["totalVideoGratis"] = 0
                    updates["videoHariIni"] = 0
                    updates["videoMingguIni"] = 0
                    updates["videoBulanIni"] = 0
                    updates["lastDayKey"] = keys.dayKey
                    updates["lastWeekKey"] = keys.weekKey
                    updates["lastMonthKey"] = keys.monthKey
                }
                docRef.update(updates).await()
            } else {
                docRef.set(
                    mapOf(
                        "userId" to uid,
                        "email" to email,
                        "displayName" to name,
                        "planStatus" to PlanStatus.GRATIS.wire,
                        "totalVideoGratis" to 0,
                        "videoHariIni" to 0,
                        "videoMingguIni" to 0,
                        "videoBulanIni" to 0,
                        "lastDayKey" to keys.dayKey,
                        "lastWeekKey" to keys.weekKey,
                        "lastMonthKey" to keys.monthKey,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "lastLoginAt" to FieldValue.serverTimestamp(),
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    override fun observeCurrentUserProfile(): Flow<UserProfile?> = flow {
        val uid = requireUserId()
        val path = "user_profiles/$uid"
        emitAll(
            db.collection("user_profiles").document(uid)
                .snapshots()
                .map { snap ->
                    if (snap.exists()) {
                        snap.toObject(UserProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    } else {
                        null
                    }
                }
                .catch { error -> logAndRethrow(error, OperationType.GET, path, uid) }
        )
    }

    override suspend fun checkCurrentUserQuota(): QuotaCheckResult {
        val uid = auth.currentUser?.uid
            ?: return QuotaCheckResult.Denied("Silakan masuk dengan Google terlebih dahulu.")
        val docRef = db.collection("user_profiles").document(uid)
        return try {
            val snap = docRef.get().await()
            if (!snap.exists()) {
                syncCurrentUserProfile()
                return QuotaCheckResult.Allowed
            }
            val profile = snap.toObject(UserProfile::class.java)
                ?: UserProfile(userId = uid)
            QuotaPolicy.evaluate(profile, QuotaPeriodKeys.current())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, docRef.path)
            QuotaCheckResult.Denied(e.localizedMessage ?: "Gagal memeriksa kuota akun.")
        }
    }

    override suspend fun consumeGenerationQuota(): Result<QuotaCheckResult> {
        val uid = auth.currentUser?.uid
            ?: return Result.failure(IllegalStateException("Silakan masuk dengan Google terlebih dahulu."))
        val docRef = db.collection("user_profiles").document(uid)
        return try {
            val outcome = db.runTransaction { tx ->
                val snap = tx.get(docRef)
                val keys = QuotaPeriodKeys.current()
                val profile = if (snap.exists()) {
                    snap.toObject(UserProfile::class.java) ?: UserProfile(userId = uid)
                } else {
                    return@runTransaction QuotaCheckResult.Denied("Profil pengguna belum tersedia. Coba masuk ulang.")
                }
                val check = QuotaPolicy.evaluate(profile, keys)
                if (check is QuotaCheckResult.Denied) {
                    return@runTransaction check
                }
                tx.update(docRef, QuotaPolicy.buildIncrementUpdate(profile, keys))
                QuotaCheckResult.Allowed
            }.await()
            Result.success(outcome)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docRef.path)
            Result.failure(e)
        }
    }

    override suspend fun adminUpdateUserPlan(
        targetUid: String,
        plan: PlanStatus,
        resetCounters: Boolean,
    ): Result<Unit> {
        val cleanUid = targetUid.trim()
        val path = "user_profiles/$cleanUid"
        return try {
            requireUserId()
            require(cleanUid.matches(Regex("^[a-zA-Z0-9_\\-]{1,128}$"))) {
                "Format UID tidak valid."
            }
            val updates = mutableMapOf<String, Any>("planStatus" to plan.wire)
            if (resetCounters) {
                val keys = QuotaPeriodKeys.current()
                updates["totalVideoGratis"] = 0
                updates["videoHariIni"] = 0
                updates["videoMingguIni"] = 0
                updates["videoBulanIni"] = 0
                updates["lastDayKey"] = keys.dayKey
                updates["lastWeekKey"] = keys.weekKey
                updates["lastMonthKey"] = keys.monthKey
            }
            db.collection("user_profiles").document(cleanUid).update(updates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    override suspend fun checkIsCurrentUserAdmin(): Boolean {
        val user = auth.currentUser ?: return false
        if (user.email.equals(BOOTSTRAP_ADMIN_EMAIL, ignoreCase = true) && user.isEmailVerified) {
            return true
        }
        return try {
            db.collection("admins").document(user.uid).get().await().exists()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, "admins/${user.uid}")
            false
        }
    }

    override fun observeStudioConfig(): Flow<StudioConfig> = flow {
        val uid = requireUserId()
        val path = "studio_config/global"
        emitAll(
            db.collection("studio_config").document("global")
                .snapshots()
                .map { snap ->
                    if (snap.exists()) {
                        snap.toObject(StudioConfig::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                            ?: StudioConfig()
                    } else {
                        StudioConfig()
                    }
                }
                .catch { error -> logAndRethrow(error, OperationType.GET, path, uid) }
        )
    }

    override fun observeAllUserProfiles(): Flow<List<UserProfile>> = flow {
        val uid = requireUserId()
        val path = "user_profiles"
        emitAll(
            db.collection("user_profiles")
                .orderBy("lastLoginAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { snap ->
                    snap.toObjects(UserProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .catch { error -> logAndRethrow(error, OperationType.LIST, path, uid) }
        )
    }

    override fun observeAdmins(): Flow<List<AdminEntry>> = flow {
        val uid = requireUserId()
        val path = "admins"
        emitAll(
            db.collection("admins")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { snap ->
                    snap.toObjects(AdminEntry::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .catch { error -> logAndRethrow(error, OperationType.LIST, path, uid) }
        )
    }

    override suspend fun grantAdmin(targetUid: String, label: String): Result<Unit> {
        val cleanUid = targetUid.trim()
        val path = "admins/$cleanUid"
        return try {
            val actorUid = requireUserId()
            require(cleanUid.matches(Regex("^[a-zA-Z0-9_\\-]{1,128}$"))) {
                "Format UID tidak valid (hanya huruf, angka, _ atau -)."
            }
            val cleanLabel = label.trim().ifBlank { cleanUid.take(24) }.take(80)
            db.collection("admins").document(cleanUid).set(
                mapOf(
                    "uid" to cleanUid,
                    "label" to cleanLabel,
                    "addedBy" to actorUid,
                    "createdAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    override suspend fun revokeAdmin(targetUid: String): Result<Unit> {
        val cleanUid = targetUid.trim()
        val path = "admins/$cleanUid"
        return try {
            val actorUid = requireUserId()
            require(cleanUid != actorUid) { "Anda tidak dapat mencabut akses admin diri sendiri." }
            db.collection("admins").document(cleanUid).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    override suspend fun updateStudioConfig(
        defaultModel: FlowModel,
        defaultStylePreset: String,
        announcement: String,
        maintenanceEnabled: Boolean,
    ): Result<Unit> {
        val path = "studio_config/global"
        return try {
            val actorUid = requireUserId()
            db.collection("studio_config").document("global").set(
                mapOf(
                    "defaultModel" to defaultModel.wire,
                    "defaultStylePreset" to defaultStylePreset.trim().ifBlank { STYLE_PRESETS.first() }.take(40),
                    "announcement" to announcement.trim().take(300),
                    "maintenanceEnabled" to maintenanceEnabled,
                    "updatedBy" to actorUid,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    // --- Subscription Payment Confirmations ---
    override fun observeMyPaymentRequests(): Flow<List<PaymentRequest>> = flow {
        val uid = requireUserId()
        val path = "payment_requests"
        emitAll(
            db.collection("payment_requests")
                .whereEqualTo("userId", uid)
                .snapshots()
                .map { snap ->
                    snap.toObjects(PaymentRequest::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt?.seconds ?: Long.MAX_VALUE }
                }
                .catch { error -> logAndRethrow(error, OperationType.LIST, path, uid) }
        )
    }

    override fun observeAllPaymentRequests(): Flow<List<PaymentRequest>> = flow {
        val uid = requireUserId()
        val path = "payment_requests"
        emitAll(
            db.collection("payment_requests")
                .snapshots()
                .map { snap ->
                    snap.toObjects(PaymentRequest::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedWith(
                            compareBy<PaymentRequest> {
                                when (it.status) {
                                    "PENDING" -> 0
                                    "APPROVED" -> 1
                                    else -> 2
                                }
                            }.thenByDescending { it.createdAt?.seconds ?: Long.MAX_VALUE }
                        )
                }
                .catch { error -> logAndRethrow(error, OperationType.LIST, path, uid) }
        )
    }

    override suspend fun submitPaymentConfirmation(
        plan: PlanStatus,
        paymentMethod: String,
        senderInfo: String,
        amountIdr: Long,
        referenceNote: String,
    ): Result<String> {
        val path = "payment_requests"
        return try {
            val user = auth.currentUser
                ?: throw IllegalStateException("Silakan masuk dengan Google terlebih dahulu.")
            require(plan != PlanStatus.GRATIS) { "Pilih paket berbayar untuk dikonfirmasi." }
            val cleanSender = senderInfo.trim()
            require(cleanSender.length >= 3) { "Nama atau nomor pengirim minimal 3 karakter." }
            require(amountIdr in 1000L..10_000_000L) { "Masukkan nominal transfer yang valid (Rp 1.000 - Rp 10.000.000)." }

            val docRef = db.collection("payment_requests").document()
            val req = PaymentRequest(
                userId = user.uid,
                userEmail = user.email.orEmpty(),
                displayName = user.displayName.orEmpty().ifBlank { user.email.orEmpty().substringBefore("@") },
                requestedPlan = plan.wire,
                paymentMethod = paymentMethod,
                senderInfo = cleanSender,
                amountIdr = amountIdr,
                referenceNote = referenceNote.trim(),
                status = "PENDING",
            )
            docRef.set(req.toCreateMap(user.uid)).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    override suspend fun adminResolvePaymentRequest(
        request: PaymentRequest,
        approve: Boolean,
    ): Result<Unit> {
        val reqId = request.id.trim()
        val path = "payment_requests/$reqId"
        return try {
            val adminUser = auth.currentUser
                ?: throw IllegalStateException("Silakan masuk dengan Google terlebih dahulu.")
            require(reqId.isNotEmpty()) { "ID permintaan tidak valid." }

            val reqRef = db.collection("payment_requests").document(reqId)
            val profileRef = db.collection("user_profiles").document(request.userId)
            val keys = QuotaPeriodKeys.current()

            db.runTransaction { tx ->
                val snap = tx.get(reqRef)
                if (!snap.exists()) {
                    throw IllegalStateException("Permintaan pembayaran tidak ditemukan.")
                }
                val currentStatus = snap.getString("status").orEmpty()
                if (currentStatus != "PENDING") {
                    throw IllegalStateException("Permintaan sudah diproses ($currentStatus).")
                }
                val nextStatus = if (approve) "APPROVED" else "REJECTED"
                tx.update(
                    reqRef,
                    mapOf(
                        "status" to nextStatus,
                        "verifiedBy" to adminUser.uid,
                        "verifiedNote" to if (approve) {
                            "Disetujui Admin & paket otomatis diaktifkan."
                        } else {
                            "Ditolak Admin."
                        },
                        "updatedAt" to FieldValue.serverTimestamp(),
                    ),
                )
                if (approve) {
                    tx.update(
                        profileRef,
                        mapOf(
                            "planStatus" to request.requestedPlan,
                            "videoHariIni" to 0,
                            "videoMingguIni" to 0,
                            "videoBulanIni" to 0,
                            "lastDayKey" to keys.dayKey,
                            "lastWeekKey" to keys.weekKey,
                            "lastMonthKey" to keys.monthKey,
                        ),
                    )
                }
            }.await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    companion object {
        const val BOOTSTRAP_ADMIN_EMAIL = "bca167430@gmail.com"
    }
}
