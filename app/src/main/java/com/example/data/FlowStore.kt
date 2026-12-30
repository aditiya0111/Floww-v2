package com.example.data

import kotlinx.coroutines.flow.Flow

interface FlowStore {
    val isGuestMode: Boolean

    fun observeProjects(): Flow<List<Project>>
    fun observeShots(projectId: String): Flow<List<SceneShot>>
    fun observeIngredients(): Flow<List<Ingredient>>
    fun observeAgentMessages(): Flow<List<AgentMessage>>
    fun observeStudioConfig(): Flow<StudioConfig>
    fun observeCurrentUserProfile(): Flow<UserProfile?>
    fun observeAllUserProfiles(): Flow<List<UserProfile>>
    fun observeAdmins(): Flow<List<AdminEntry>>
    fun observeMyPaymentRequests(): Flow<List<PaymentRequest>>
    fun observeAllPaymentRequests(): Flow<List<PaymentRequest>>

    suspend fun createProject(
        title: String,
        aspectRatio: FlowAspectRatio,
        defaultModel: FlowModel,
        stylePreset: String,
        notes: String = "",
    ): Result<String>

    suspend fun updateProjectSettings(
        projectId: String,
        title: String? = null,
        aspectRatio: FlowAspectRatio? = null,
        defaultModel: FlowModel? = null,
        stylePreset: String? = null,
    ): Result<Unit>

    suspend fun deleteProject(projectId: String): Result<Unit>

    suspend fun addShot(projectId: String, shot: SceneShot): Result<String>
    suspend fun updateShot(projectId: String, shotId: String, updates: Map<String, Any>): Result<Unit>
    suspend fun deleteShot(projectId: String, shotId: String): Result<Unit>

    suspend fun addIngredient(ingredient: Ingredient): Result<String>
    suspend fun deleteIngredient(ingredientId: String): Result<Unit>

    suspend fun addAgentMessage(role: String, text: String, projectId: String = ""): Result<String>
    suspend fun clearAgentMessages(ids: List<String>): Result<Unit>

    suspend fun seedStarterShowcase(projectId: String): Result<Unit>

    suspend fun syncCurrentUserProfile(): Result<Unit>
    suspend fun checkCurrentUserQuota(): QuotaCheckResult
    suspend fun consumeGenerationQuota(): Result<QuotaCheckResult>
    suspend fun adminUpdateUserPlan(
        targetUid: String,
        plan: PlanStatus,
        resetCounters: Boolean = false,
    ): Result<Unit>

    suspend fun checkIsCurrentUserAdmin(): Boolean
    suspend fun grantAdmin(targetUid: String, label: String): Result<Unit>
    suspend fun revokeAdmin(targetUid: String): Result<Unit>
    suspend fun updateStudioConfig(
        defaultModel: FlowModel,
        defaultStylePreset: String,
        announcement: String,
        maintenanceEnabled: Boolean,
    ): Result<Unit>

    suspend fun submitPaymentConfirmation(
        plan: PlanStatus,
        paymentMethod: String,
        senderInfo: String,
        amountIdr: Long,
        referenceNote: String,
    ): Result<String>

    suspend fun adminResolvePaymentRequest(
        request: PaymentRequest,
        approve: Boolean,
    ): Result<Unit>
}
