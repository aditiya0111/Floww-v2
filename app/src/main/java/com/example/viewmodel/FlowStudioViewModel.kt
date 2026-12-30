package com.example.viewmodel

import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.ai.FlowAiEngine
import com.example.data.AgentMessage
import com.example.data.CameraMotion
import com.example.data.FlowAspectRatio
import com.example.data.FlowMediaStore
import com.example.data.FlowModel
import com.example.data.FlowStore
import com.example.data.GenerationMode
import com.example.data.Ingredient
import com.example.data.IngredientCategory
import com.example.data.PaymentRequest
import com.example.data.PlanStatus
import com.example.data.ProductAnalysis
import com.example.data.Project
import com.example.data.QuotaCheckResult
import com.example.data.STYLE_PRESETS
import com.example.data.AdminEntry
import com.example.data.SceneShot
import com.example.data.StoryboardSuggestion
import com.example.data.StudioConfig
import com.example.data.UiState
import com.example.data.UserProfile
import com.example.media.DemoVideoRenderer
import com.example.media.DemoVideoStorage
import com.example.media.VeoBackendClient
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.firestore.FirebaseFirestoreException
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

private const val TAG = "FlowStudioVM"

enum class FlowTab(val label: String) {
    AGENT("Analisa"),
    STUDIO("Studio"),
    SCENEBUILDER("Timeline"),
    INGREDIENTS("Aset"),
    ADMIN("Admin"),
}

enum class AgentPanelMode(val label: String) {
    PRODUCT("Analisa Produk"),
    CHAT("Chat AI"),
}

sealed interface ProductAnalysisUiState {
    data object Idle : ProductAnalysisUiState
    data object Loading : ProductAnalysisUiState
    data class Success(val data: ProductAnalysis) : ProductAnalysisUiState
    data class Error(val message: String) : ProductAnalysisUiState
}

sealed interface DemoVideoUiState {
    data object Idle : DemoVideoUiState
    data class Rendering(val progress: Float, val statusLabel: String) : DemoVideoUiState
    data class Ready(
        val file: File,
        val hasAudio: Boolean,
        val durationSec: Int,
        val isSavedToGallery: Boolean = false,
        val fallbackNote: String? = null,
        val showPreview: Boolean = true,
    ) : DemoVideoUiState
    data class Error(val message: String) : DemoVideoUiState
}

sealed interface GenerationBannerState {
    data object Idle : GenerationBannerState
    data class Working(val label: String) : GenerationBannerState
    data class Error(val message: String) : GenerationBannerState
    data class Notice(val message: String) : GenerationBannerState
}

@OptIn(ExperimentalCoroutinesApi::class)
class FlowStudioViewModel(
    private val repository: FlowStore,
    val mediaStore: FlowMediaStore,
    private val requestedAdminLogin: Boolean = false,
    private val aiEngine: FlowAiEngine = FlowAiEngine(),
) : ViewModel() {

    val isGuestMode: Boolean get() = repository.isGuestMode

    private val _isAdmin = MutableStateFlow(false)
    val isAdmin: StateFlow<Boolean> = _isAdmin.asStateFlow()

    private val _adminCheckDone = MutableStateFlow(false)
    val adminCheckDone: StateFlow<Boolean> = _adminCheckDone.asStateFlow()

    init {
        viewModelScope.launch {
            repository.syncCurrentUserProfile()
            val adminGranted = repository.checkIsCurrentUserAdmin()
            _isAdmin.value = adminGranted
            _adminCheckDone.value = true
            if (requestedAdminLogin) {
                if (adminGranted) {
                    _activeTab.value = FlowTab.ADMIN
                    _generationState.value = GenerationBannerState.Notice("Masuk sebagai Admin terverifikasi.")
                } else {
                    _generationState.value = GenerationBannerState.Error(
                        "Akun Google ini tidak memiliki akses Admin. Anda masuk sebagai pengguna standar."
                    )
                }
            }
        }
    }

    private val _selectedProjectId = MutableStateFlow<String?>(null)
    val selectedProjectId: StateFlow<String?> = _selectedProjectId.asStateFlow()

    private val _activeTab = MutableStateFlow(FlowTab.AGENT)
    val activeTab: StateFlow<FlowTab> = _activeTab.asStateFlow()

    private val _promptText = MutableStateFlow("")
    val promptText: StateFlow<String> = _promptText.asStateFlow()

    private val _generationMode = MutableStateFlow(GenerationMode.TEXT_TO_SCENE)
    val generationMode: StateFlow<GenerationMode> = _generationMode.asStateFlow()

    private val _selectedModel = MutableStateFlow(FlowModel.NANO_BANANA_2_1)
    val selectedModel: StateFlow<FlowModel> = _selectedModel.asStateFlow()

    private val _selectedAspectRatio = MutableStateFlow(FlowAspectRatio.LANDSCAPE_16_9)
    val selectedAspectRatio: StateFlow<FlowAspectRatio> = _selectedAspectRatio.asStateFlow()

    private val _selectedStylePreset = MutableStateFlow(STYLE_PRESETS.first())
    val selectedStylePreset: StateFlow<String> = _selectedStylePreset.asStateFlow()

    private val _selectedMotion = MutableStateFlow(CameraMotion.SLOW_ZOOM_IN)
    val selectedMotion: StateFlow<CameraMotion> = _selectedMotion.asStateFlow()

    private val _anchorShotId = MutableStateFlow<String?>(null)
    val anchorShotId: StateFlow<String?> = _anchorShotId.asStateFlow()

    private val _activeShotId = MutableStateFlow<String?>(null)
    val activeShotId: StateFlow<String?> = _activeShotId.asStateFlow()

    private val _generationState = MutableStateFlow<GenerationBannerState>(GenerationBannerState.Idle)
    val generationState: StateFlow<GenerationBannerState> = _generationState.asStateFlow()

    private val _streamingReply = MutableStateFlow<String?>(null)
    val streamingReply: StateFlow<String?> = _streamingReply.asStateFlow()

    private val _storyboardSuggestions = MutableStateFlow<List<StoryboardSuggestion>>(emptyList())
    val storyboardSuggestions: StateFlow<List<StoryboardSuggestion>> = _storyboardSuggestions.asStateFlow()

    private val _isAgentBusy = MutableStateFlow(false)
    val isAgentBusy: StateFlow<Boolean> = _isAgentBusy.asStateFlow()

    private val _showUpgradeDialog = MutableStateFlow(false)
    val showUpgradeDialog: StateFlow<Boolean> = _showUpgradeDialog.asStateFlow()

    private val _agentPanelMode = MutableStateFlow(AgentPanelMode.PRODUCT)
    val agentPanelMode: StateFlow<AgentPanelMode> = _agentPanelMode.asStateFlow()

    private val _productImageUri = MutableStateFlow<Uri?>(null)
    val productImageUri: StateFlow<Uri?> = _productImageUri.asStateFlow()

    private val _productNote = MutableStateFlow("")
    val productNote: StateFlow<String> = _productNote.asStateFlow()

    private val _productAnalysisState = MutableStateFlow<ProductAnalysisUiState>(ProductAnalysisUiState.Idle)
    val productAnalysisState: StateFlow<ProductAnalysisUiState> = _productAnalysisState.asStateFlow()

    private val _demoVideoState = MutableStateFlow<DemoVideoUiState>(DemoVideoUiState.Idle)
    val demoVideoState: StateFlow<DemoVideoUiState> = _demoVideoState.asStateFlow()

    private val _demoIncludeVoiceover = MutableStateFlow(true)
    val demoIncludeVoiceover: StateFlow<Boolean> = _demoIncludeVoiceover.asStateFlow()

    // --- Firestore Real-Time Streams with Two-Tier Unwrapping ---
    val projectsState: StateFlow<UiState<List<Project>>> = repository.observeProjects()
        .map<List<Project>, UiState<List<Project>>> { list ->
            if (_selectedProjectId.value == null && list.isNotEmpty()) {
                val first = list.first()
                _selectedProjectId.value = first.id
                _selectedAspectRatio.value = FlowAspectRatio.fromWire(first.aspectRatio)
                _selectedModel.value = FlowModel.fromWire(first.defaultModel)
                _selectedStylePreset.value = first.stylePreset
            } else if (_selectedProjectId.value != null && list.none { it.id == _selectedProjectId.value }) {
                _selectedProjectId.value = list.firstOrNull()?.id
            }
            UiState.Success(list)
        }
        .catch { error -> emit(unwrapToError(error, "Gagal memuat proyek.")) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    val shotsState: StateFlow<UiState<List<SceneShot>>> = _selectedProjectId
        .flatMapLatest { pid ->
            if (pid.isNullOrBlank()) flowOf(emptyList())
            else repository.observeShots(pid)
        }
        .map<List<SceneShot>, UiState<List<SceneShot>>> { list ->
            if (_activeShotId.value == null || list.none { it.id == _activeShotId.value }) {
                _activeShotId.value = list.firstOrNull()?.id
            }
            UiState.Success(list)
        }
        .catch { error -> emit(unwrapToError(error, "Gagal memuat daftar shot.")) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    val ingredientsState: StateFlow<UiState<List<Ingredient>>> = repository.observeIngredients()
        .map<List<Ingredient>, UiState<List<Ingredient>>> { UiState.Success(it) }
        .catch { error -> emit(unwrapToError(error, "Gagal memuat Ingredients.")) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    val agentMessagesState: StateFlow<UiState<List<AgentMessage>>> = repository.observeAgentMessages()
        .map<List<AgentMessage>, UiState<List<AgentMessage>>> { UiState.Success(it) }
        .catch { error -> emit(unwrapToError(error, "Gagal memuat riwayat Flow Agent.")) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    val studioConfigState: StateFlow<StudioConfig> = repository.observeStudioConfig()
        .catch { emit(StudioConfig()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), StudioConfig())

    val currentUserProfile: StateFlow<UserProfile> = repository.observeCurrentUserProfile()
        .map { it ?: UserProfile() }
        .catch { emit(UserProfile()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UserProfile())

    val adminUsersState: StateFlow<UiState<List<UserProfile>>> = _isAdmin
        .flatMapLatest { allowed ->
            if (!allowed) flowOf(emptyList())
            else repository.observeAllUserProfiles()
        }
        .map<List<UserProfile>, UiState<List<UserProfile>>> { UiState.Success(it) }
        .catch { error -> emit(unwrapToError(error, "Gagal memuat daftar pengguna.")) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    val adminEntriesState: StateFlow<UiState<List<AdminEntry>>> = _isAdmin
        .flatMapLatest { allowed ->
            if (!allowed) flowOf(emptyList())
            else repository.observeAdmins()
        }
        .map<List<AdminEntry>, UiState<List<AdminEntry>>> { UiState.Success(it) }
        .catch { error -> emit(unwrapToError(error, "Gagal memuat daftar admin.")) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    val myPaymentRequestsState: StateFlow<List<PaymentRequest>> = repository.observeMyPaymentRequests()
        .catch { emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val adminPaymentRequestsState: StateFlow<UiState<List<PaymentRequest>>> = _isAdmin
        .flatMapLatest { allowed ->
            if (!allowed) flowOf(emptyList())
            else repository.observeAllPaymentRequests()
        }
        .map<List<PaymentRequest>, UiState<List<PaymentRequest>>> { UiState.Success(it) }
        .catch { error -> emit(unwrapToError(error, "Gagal memuat konfirmasi pembayaran.")) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    private val _isSubmittingPayment = MutableStateFlow(false)
    val isSubmittingPayment: StateFlow<Boolean> = _isSubmittingPayment.asStateFlow()

    private val _paymentFeedback = MutableStateFlow<Pair<Boolean, String>?>(null)
    val paymentFeedback: StateFlow<Pair<Boolean, String>?> = _paymentFeedback.asStateFlow()

    private fun unwrapToError(error: Throwable, fallback: String): UiState.Error {
        val fsError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (fsError == null && error is CancellationException) throw error
        val root = fsError ?: error
        return UiState.Error(root.message ?: fallback)
    }

    // --- UI Controls ---
    fun selectTab(tab: FlowTab) {
        _activeTab.value = tab
    }

    fun updatePrompt(value: String) {
        _promptText.value = value.take(900)
    }

    fun setMode(mode: GenerationMode) {
        _generationMode.value = mode
    }

    fun setModel(model: FlowModel) {
        _selectedModel.value = model
        val pid = _selectedProjectId.value ?: return
        viewModelScope.launch {
            repository.updateProjectSettings(pid, defaultModel = model)
        }
    }

    fun setAspectRatio(ratio: FlowAspectRatio) {
        _selectedAspectRatio.value = ratio
        val pid = _selectedProjectId.value ?: return
        viewModelScope.launch {
            repository.updateProjectSettings(pid, aspectRatio = ratio)
        }
    }

    fun setStylePreset(style: String) {
        _selectedStylePreset.value = style
        val pid = _selectedProjectId.value ?: return
        viewModelScope.launch {
            repository.updateProjectSettings(pid, stylePreset = style)
        }
    }

    fun setCameraMotion(motion: CameraMotion) {
        _selectedMotion.value = motion
    }

    fun selectActiveShot(shotId: String) {
        _activeShotId.value = shotId
    }

    fun setAnchorFrame(shot: SceneShot) {
        _anchorShotId.value = shot.id
        _generationMode.value = GenerationMode.FRAMES_TO_VIDEO
        _activeTab.value = FlowTab.STUDIO
        _generationState.value = GenerationBannerState.Notice(
            "Frame \"${shot.title}\" dipilih sebagai acuan animasi."
        )
    }

    fun clearAnchorFrame() {
        _anchorShotId.value = null
    }

    fun injectIngredientHandle(handle: String) {
        val tag = "@$handle"
        val current = _promptText.value
        if (!current.contains(tag)) {
            _promptText.value = if (current.isBlank()) "$tag " else "$current $tag "
        }
        _generationMode.value = GenerationMode.INGREDIENTS_TO_VIDEO
        _activeTab.value = FlowTab.STUDIO
    }

    fun dismissBanner() {
        _generationState.value = GenerationBannerState.Idle
    }

    fun openUpgradeDialog() {
        _showUpgradeDialog.value = true
    }

    fun dismissUpgradeDialog() {
        _showUpgradeDialog.value = false
    }

    fun selectProject(project: Project) {
        _selectedProjectId.value = project.id
        _selectedAspectRatio.value = FlowAspectRatio.fromWire(project.aspectRatio)
        _selectedModel.value = FlowModel.fromWire(project.defaultModel)
        _selectedStylePreset.value = project.stylePreset
        _activeShotId.value = null
        _anchorShotId.value = null
    }

    // --- Project Operations ---
    fun createProject(title: String, seedDemo: Boolean) {
        viewModelScope.launch {
            val clean = title.trim().ifBlank { "Proyek Sinematik Baru" }
            val result = repository.createProject(
                title = clean,
                aspectRatio = _selectedAspectRatio.value,
                defaultModel = _selectedModel.value,
                stylePreset = _selectedStylePreset.value,
            )
            result.onSuccess { newId ->
                _selectedProjectId.value = newId
                if (seedDemo) {
                    repository.seedStarterShowcase(newId)
                }
                _generationState.value = GenerationBannerState.Notice("Proyek \"$clean\" dibuat.")
            }.onFailure { err ->
                _generationState.value = GenerationBannerState.Error(
                    err.localizedMessage ?: "Gagal membuat proyek."
                )
            }
        }
    }

    fun seedTemplateIntoCurrentProject() {
        val pid = _selectedProjectId.value
        viewModelScope.launch {
            if (pid == null) {
                createProject("Proyek Demo Flow", seedDemo = true)
                return@launch
            }
            _generationState.value = GenerationBannerState.Working("Memuat template adegan...")
            repository.seedStarterShowcase(pid)
                .onSuccess {
                    _generationState.value = GenerationBannerState.Notice("3 shot & 3 Ingredients contoh siap digunakan!")
                }
                .onFailure { err ->
                    _generationState.value = GenerationBannerState.Error(
                        err.localizedMessage ?: "Gagal memuat template."
                    )
                }
        }
    }

    fun deleteCurrentProject() {
        val pid = _selectedProjectId.value ?: return
        viewModelScope.launch {
            repository.deleteProject(pid)
                .onSuccess { _selectedProjectId.value = null }
                .onFailure { err ->
                    _generationState.value = GenerationBannerState.Error(
                        err.localizedMessage ?: "Gagal menghapus proyek."
                    )
                }
        }
    }

    // --- Real AI Prompt Enhancement ---
    fun enhanceCurrentPrompt() {
        val raw = _promptText.value.trim()
        if (raw.isEmpty()) {
            _generationState.value = GenerationBannerState.Error("Tulis ide prompt singkat terlebih dahulu.")
            return
        }
        viewModelScope.launch {
            _generationState.value = GenerationBannerState.Working("Flow Agent menyempurnakan prompt...")
            try {
                val ingredients = (ingredientsState.value as? UiState.Success)?.data.orEmpty()
                val ingContext = ingredients.filter { raw.contains("@${it.handle}", ignoreCase = true) }
                    .joinToString("; ") { "@${it.handle}: ${it.description}" }
                val enhanced = aiEngine.enhancePrompt(raw, _selectedStylePreset.value, ingContext)
                if (enhanced.isNotBlank()) {
                    _promptText.value = enhanced.take(900)
                    _generationState.value = GenerationBannerState.Notice("Prompt telah diperkaya oleh Flow Agent.")
                } else {
                    _generationState.value = GenerationBannerState.Error("Model tidak mengembalikan teks prompt.")
                }
            } catch (e: TimeoutCancellationException) {
                _generationState.value = GenerationBannerState.Error("Penyempurnaan prompt habis waktu. Coba lagi.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "enhanceCurrentPrompt failed", e)
                _generationState.value = GenerationBannerState.Error(
                    formatAiErrorMessage(e, "Gagal menyempurnakan prompt.")
                )
            }
        }
    }

    // --- Real AI Frame / Scene Generation (gemini-nano-banana-2.1 et al.) ---
    fun generateSceneFrame() {
        val rawPrompt = _promptText.value.trim()
        if (rawPrompt.isEmpty()) {
            _generationState.value = GenerationBannerState.Error("Masukkan deskripsi adegan sebelum generate.")
            return
        }
        viewModelScope.launch {
            // Check video generation quota before calling AI model
            when (val quotaResult = repository.checkCurrentUserQuota()) {
                is QuotaCheckResult.Denied -> {
                    _generationState.value = GenerationBannerState.Error(quotaResult.message)
                    if (quotaResult.suggestUpgrade) {
                        _showUpgradeDialog.value = true
                    }
                    return@launch
                }
                QuotaCheckResult.Allowed -> Unit
            }

            val pid = _selectedProjectId.value ?: run {
                val created = repository.createProject(
                    title = "Proyek Pertama",
                    aspectRatio = _selectedAspectRatio.value,
                    defaultModel = _selectedModel.value,
                    stylePreset = _selectedStylePreset.value,
                )
                created.getOrNull() ?: run {
                    _generationState.value = GenerationBannerState.Error("Gagal menyiapkan proyek di cloud.")
                    return@launch
                }
            }
            _selectedProjectId.value = pid

            val mode = _generationMode.value
            val model = _selectedModel.value
            val ratio = _selectedAspectRatio.value
            val style = _selectedStylePreset.value
            val currentShots = (shotsState.value as? UiState.Success)?.data.orEmpty()
            val allIngredients = (ingredientsState.value as? UiState.Success)?.data.orEmpty()

            val matchedIngredients = allIngredients.filter {
                rawPrompt.contains("@${it.handle}", ignoreCase = true)
            }
            val matchedTags = matchedIngredients.map { it.handle }.take(10)

            _generationState.value = GenerationBannerState.Working(
                "Membuat frame dengan ${model.shortLabel} (30–60 dtk)..."
            )

            try {
                // Collect multimodal reference bitmaps (anchor frame + tagged ingredients)
                val refs = mutableListOf<android.graphics.Bitmap>()
                if (mode == GenerationMode.FRAMES_TO_VIDEO) {
                    val anchor = currentShots.firstOrNull { it.id == _anchorShotId.value }
                    if (anchor != null) {
                        mediaStore.loadBitmapForAi(anchor.localImagePath, anchor.thumbnailResKey)
                            ?.let { refs.add(it) }
                    }
                }
                if (matchedIngredients.isNotEmpty()) {
                    matchedIngredients.take(2).forEach { ing ->
                        mediaStore.loadBitmapForAi(ing.localImagePath, ing.sampleResKey)
                            ?.let { refs.add(it) }
                    }
                }

                val enrichedPrompt = buildString {
                    append(rawPrompt)
                    append(". Visual style: $style. Cinematography lighting, crisp detail, no text or watermarks.")
                    if (matchedIngredients.isNotEmpty()) {
                        append(" Maintain visual consistency with referenced elements: ")
                        append(matchedIngredients.joinToString("; ") { "${it.name} (${it.description})" })
                        append(".")
                    }
                    if (mode == GenerationMode.FRAMES_TO_VIDEO && refs.isNotEmpty()) {
                        append(" Preserve composition and lighting continuity from the provided anchor frame.")
                    }
                }

                val bitmap = aiEngine.generateFrameImage(
                    modelChoice = model,
                    aspectRatio = ratio,
                    promptText = enrichedPrompt,
                    referenceBitmaps = refs,
                )

                val savedFileName = mediaStore.saveBitmap(bitmap, prefix = "shot")
                val nextIndex = (currentShots.maxOfOrNull { it.orderIndex } ?: -1L) + 1L
                val shortTitle = "Shot ${(nextIndex + 1).toString().padStart(2, '0')} · ${
                    rawPrompt.split(" ").take(3).joinToString(" ").take(26)
                }"
                val newShot = SceneShot(
                    title = shortTitle,
                    prompt = rawPrompt,
                    mode = mode.wire,
                    modelName = model.wire,
                    aspectRatio = ratio.wire,
                    cameraMotion = _selectedMotion.value.wire,
                    durationSec = 5L,
                    trimStartMs = 0L,
                    trimEndMs = 5000L,
                    orderIndex = nextIndex,
                    onTimeline = true,
                    ingredientTags = matchedTags,
                    localImagePath = savedFileName,
                    versionNumber = 1L,
                )
                val quotaConsume = repository.consumeGenerationQuota()
                quotaConsume.onFailure { err ->
                    _generationState.value = GenerationBannerState.Error(
                        err.localizedMessage ?: "Gagal mencatat pemakaian kuota video."
                    )
                    return@launch
                }
                if (quotaConsume.getOrNull() is QuotaCheckResult.Denied) {
                    val denied = quotaConsume.getOrNull() as QuotaCheckResult.Denied
                    _generationState.value = GenerationBannerState.Error(denied.message)
                    if (denied.suggestUpgrade) _showUpgradeDialog.value = true
                    return@launch
                }

                repository.addShot(pid, newShot)
                    .onSuccess { id ->
                        _activeShotId.value = id
                        _generationState.value = GenerationBannerState.Notice("Frame baru tersimpan di proyek & Scenebuilder!")
                    }
                    .onFailure { err ->
                        _generationState.value = GenerationBannerState.Error(
                            err.localizedMessage ?: "Frame berhasil dibuat tetapi gagal disimpan ke cloud."
                        )
                    }
            } catch (e: TimeoutCancellationException) {
                _generationState.value = GenerationBannerState.Error(
                    "Pembuatan frame melewati batas waktu 60 detik. Coba lagi."
                )
            } catch (e: QuotaExceededException) {
                _generationState.value = GenerationBannerState.Error(
                    "Kuota pembuatan gambar tercapai atau memerlukan paket Firebase Blaze."
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "generateSceneFrame failed", e)
                _generationState.value = GenerationBannerState.Error(
                    formatAiErrorMessage(e, "Gagal membuat gambar frame.")
                )
            }
        }
    }

    // --- Scenebuilder Timeline Mutations ---
    fun toggleShotOnTimeline(shot: SceneShot) {
        val pid = _selectedProjectId.value ?: return
        viewModelScope.launch {
            repository.updateShot(pid, shot.id, mapOf("onTimeline" to !shot.onTimeline))
        }
    }

    fun updateShotMotion(shot: SceneShot, motion: CameraMotion) {
        val pid = _selectedProjectId.value ?: return
        viewModelScope.launch {
            repository.updateShot(pid, shot.id, mapOf("cameraMotion" to motion.wire))
        }
    }

    fun updateShotTrim(shot: SceneShot, trimStartMs: Long, trimEndMs: Long) {
        val pid = _selectedProjectId.value ?: return
        val maxMs = shot.durationSec * 1000L
        val safeStart = trimStartMs.coerceIn(0L, maxMs - 500L)
        val safeEnd = trimEndMs.coerceIn(safeStart + 500L, maxMs)
        viewModelScope.launch {
            repository.updateShot(
                pid,
                shot.id,
                mapOf("trimStartMs" to safeStart.toInt(), "trimEndMs" to safeEnd.toInt())
            )
        }
    }

    fun moveShotOrder(shot: SceneShot, delta: Int, orderedShots: List<SceneShot>) {
        val pid = _selectedProjectId.value ?: return
        val idx = orderedShots.indexOfFirst { it.id == shot.id }
        val swapIdx = idx + delta
        if (idx < 0 || swapIdx !in orderedShots.indices) return
        val other = orderedShots[swapIdx]
        viewModelScope.launch {
            repository.updateShot(pid, shot.id, mapOf("orderIndex" to other.orderIndex.toInt()))
            repository.updateShot(pid, other.id, mapOf("orderIndex" to shot.orderIndex.toInt()))
        }
    }

    fun deleteShot(shot: SceneShot) {
        val pid = _selectedProjectId.value ?: return
        viewModelScope.launch {
            repository.deleteShot(pid, shot.id)
        }
    }

    // --- Ingredients Operations ---
    fun addIngredient(
        name: String,
        handle: String,
        category: IngredientCategory,
        description: String,
        pickedImageUri: Uri?,
    ) {
        viewModelScope.launch {
            val savedPath = if (pickedImageUri != null) {
                mediaStore.copyFromUri(pickedImageUri, prefix = "ing").orEmpty()
            } else {
                ""
            }
            val model = Ingredient(
                handle = Ingredient.sanitizeHandle(handle.ifBlank { name }),
                name = name.trim().ifBlank { "Aset Baru" },
                category = category.wire,
                description = description.trim().ifBlank { name.trim() },
                localImagePath = savedPath,
            )
            repository.addIngredient(model)
                .onSuccess {
                    _generationState.value = GenerationBannerState.Notice("Ingredient @${model.handle} ditambahkan.")
                }
                .onFailure { err ->
                    _generationState.value = GenerationBannerState.Error(
                        err.localizedMessage ?: "Gagal menambah Ingredient."
                    )
                }
        }
    }

    fun deleteIngredient(ingredient: Ingredient) {
        viewModelScope.launch {
            repository.deleteIngredient(ingredient.id)
        }
    }

    // --- Flow Agent Chat & Storyboard ---
    fun sendAgentMessage(text: String) {
        val clean = text.trim()
        if (clean.isEmpty() || _isAgentBusy.value) return
        viewModelScope.launch {
            _isAgentBusy.value = true
            _streamingReply.value = ""
            val pid = _selectedProjectId.value.orEmpty()
            val history = (agentMessagesState.value as? UiState.Success)?.data.orEmpty()
                .map { it.role to it.text }
            repository.addAgentMessage("user", clean, pid)
            try {
                val reply = aiEngine.streamAgentReply(history, clean) { partial ->
                    _streamingReply.value = partial
                }
                _streamingReply.value = null
                if (reply.isNotBlank()) {
                    repository.addAgentMessage("model", reply, pid)
                }
            } catch (e: TimeoutCancellationException) {
                _streamingReply.value = null
                _generationState.value = GenerationBannerState.Error("Flow Agent habis waktu. Coba kirim ulang.")
            } catch (e: CancellationException) {
                _streamingReply.value = null
                throw e
            } catch (e: Exception) {
                _streamingReply.value = null
                Log.e(TAG, "sendAgentMessage failed", e)
                _generationState.value = GenerationBannerState.Error(
                    formatAiErrorMessage(e, "Gagal menghubungi Flow Agent.")
                )
            } finally {
                _isAgentBusy.value = false
            }
        }
    }

    fun requestStoryboardBreakdown(concept: String) {
        val clean = concept.trim()
        if (clean.isEmpty() || _isAgentBusy.value) return
        viewModelScope.launch {
            _isAgentBusy.value = true
            _generationState.value = GenerationBannerState.Working("Flow Agent merancang 3 shot storyboard...")
            try {
                val ingredients = (ingredientsState.value as? UiState.Success)?.data.orEmpty()
                val ingCtx = ingredients.joinToString("; ") { "@${it.handle}: ${it.name}" }
                val shots = aiEngine.generateStoryboard(clean, _selectedStylePreset.value, ingCtx)
                _storyboardSuggestions.value = shots
                _generationState.value = GenerationBannerState.Notice("${shots.size} rekomendasi shot siap dipakai!")
            } catch (e: TimeoutCancellationException) {
                _generationState.value = GenerationBannerState.Error("Storyboard habis waktu. Coba lagi.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "requestStoryboardBreakdown failed", e)
                _generationState.value = GenerationBannerState.Error(
                    formatAiErrorMessage(e, "Gagal membuat storyboard.")
                )
            } finally {
                _isAgentBusy.value = false
            }
        }
    }

    fun applySuggestionToPrompt(suggestion: StoryboardSuggestion) {
        _promptText.value = suggestion.prompt.take(900)
        _selectedMotion.value = suggestion.cameraMotion
        _activeTab.value = FlowTab.STUDIO
    }

    // --- Product Photo Analyzer (Hook, Problem & Solusi, CTR) ---
    fun selectAgentPanelMode(mode: AgentPanelMode) {
        _agentPanelMode.value = mode
    }

    fun openProductAnalyzer() {
        _agentPanelMode.value = AgentPanelMode.PRODUCT
        _activeTab.value = FlowTab.AGENT
    }

    fun selectProductPhoto(uri: Uri?) {
        _productImageUri.value = uri
        _demoVideoState.value = DemoVideoUiState.Idle
        if (_productAnalysisState.value is ProductAnalysisUiState.Error) {
            _productAnalysisState.value = ProductAnalysisUiState.Idle
        }
    }

    fun updateProductNote(note: String) {
        _productNote.value = note.take(300)
    }

    fun analyzeSelectedProductPhoto() {
        val uri = _productImageUri.value ?: run {
            _productAnalysisState.value = ProductAnalysisUiState.Error("Pilih foto produk terlebih dahulu.")
            return
        }
        if (_productAnalysisState.value is ProductAnalysisUiState.Loading) return
        viewModelScope.launch {
            _productAnalysisState.value = ProductAnalysisUiState.Loading
            _demoVideoState.value = DemoVideoUiState.Idle
            try {
                val bitmap = mediaStore.loadBitmapFromUri(uri, maxEdge = 1024)
                    ?: throw IllegalStateException("Gagal membaca foto produk. Pilih gambar JPG/PNG lain.")
                val result = aiEngine.analyzeProductPhoto(bitmap, _productNote.value)
                _productAnalysisState.value = ProductAnalysisUiState.Success(result)
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "analyzeSelectedProductPhoto timed out", e)
                _productAnalysisState.value = ProductAnalysisUiState.Error(
                    "Analisa foto produk habis waktu. Coba lagi."
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "analyzeSelectedProductPhoto failed", e)
                _productAnalysisState.value = ProductAnalysisUiState.Error(
                    formatAiErrorMessage(e, "Gagal menganalisa foto produk.")
                )
            }
        }
    }

    private fun formatAiErrorMessage(e: Exception, fallback: String): String {
        val raw = e.localizedMessage.orEmpty().ifBlank { e.message.orEmpty() }
        return when {
            raw.contains("FirebaseApp", ignoreCase = true) && raw.contains("initialized", ignoreCase = true) ->
                "Firebase AI belum terkonfigurasi pada build ini (google-services.json belum tersedia)."
            raw.contains("App Check", ignoreCase = true) ->
                "Verifikasi App Check gagal ($raw). Pastikan koneksi internet & Google Play Services aktif, lalu gunakan APK versi terbaru."
            else -> raw.ifBlank { fallback }
        }
    }

    fun applyProductPromptToStudio(prompt: String) {
        _promptText.value = prompt.take(900)
        _activeTab.value = FlowTab.STUDIO
        _generationState.value = GenerationBannerState.Notice("Prompt iklan dari analisa produk dikirim ke Studio.")
    }

    // --- On-Device MP4 Demo Video from Product Analysis ---
    fun setDemoIncludeVoiceover(enabled: Boolean) {
        _demoIncludeVoiceover.value = enabled
    }

    fun generateDemoVideo() {
        val uri = _productImageUri.value ?: run {
            _demoVideoState.value = DemoVideoUiState.Error("Pilih foto produk terlebih dahulu.")
            return
        }
        val analysis = (_productAnalysisState.value as? ProductAnalysisUiState.Success)?.data ?: run {
            _demoVideoState.value = DemoVideoUiState.Error("Analisa foto produk terlebih dahulu.")
            return
        }
        if (_demoVideoState.value is DemoVideoUiState.Rendering) return

        val includeVoice = _demoIncludeVoiceover.value
        viewModelScope.launch {
            _demoVideoState.value = DemoVideoUiState.Rendering(0.02f, "Menyiapkan foto produk...")
            try {
                val bitmap = mediaStore.loadBitmapFromUri(uri, maxEdge = 1280)
                    ?: throw IllegalStateException("Gagal membaca foto produk untuk video.")
                val rendered = try {
                    DemoVideoRenderer.render(
                        context = mediaStore.applicationContext,
                        productBitmap = bitmap,
                        analysis = analysis,
                        includeVoiceover = includeVoice,
                        onProgress = { progress, label ->
                            _demoVideoState.value = DemoVideoUiState.Rendering(progress, label)
                        },
                    )
                } finally {
                    if (!bitmap.isRecycled) bitmap.recycle()
                }
                _demoVideoState.value = DemoVideoUiState.Ready(
                    file = rendered.file,
                    hasAudio = rendered.hasAudio,
                    durationSec = rendered.durationSec,
                    isSavedToGallery = false,
                    fallbackNote = rendered.voiceoverFallbackMessage,
                    showPreview = true,
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "generateDemoVideo failed", e)
                _demoVideoState.value = DemoVideoUiState.Error(
                    e.localizedMessage ?: "Gagal membuat video demo."
                )
            }
        }
    }

    fun isVeoBackendConfigured(): Boolean = VeoBackendClient.isConfigured()

    fun generateVeoProductVideo() {
        val uri = _productImageUri.value ?: run {
            _demoVideoState.value = DemoVideoUiState.Error("Pilih foto produk terlebih dahulu.")
            return
        }
        val analysis = (_productAnalysisState.value as? ProductAnalysisUiState.Success)?.data ?: run {
            _demoVideoState.value = DemoVideoUiState.Error("Analisa foto produk terlebih dahulu.")
            return
        }
        if (_demoVideoState.value is DemoVideoUiState.Rendering) return
        if (isGuestMode) {
            _demoVideoState.value = DemoVideoUiState.Error(
                "Login Google dengan paket berbayar (HARIAN / MINGGUAN / BULANAN PRO / PREMIUM Veo) atau Admin untuk memakai render Veo."
            )
            return
        }
        if (!VeoBackendClient.isConfigured()) {
            _demoVideoState.value = DemoVideoUiState.Error(
                "Backend Veo belum dihubungkan. Ikuti panduan docs/VEO_SETUP.md lalu isi VEO_BACKEND_URL."
            )
            return
        }

        val prompt = analysis.scenePromptIdea.ifBlank {
            buildString {
                append("Vertical 9:16 commercial product video for ${analysis.productName}. ")
                analysis.hooks.firstOrNull()?.takeIf { it.isNotBlank() }?.let { append("$it. ") }
                append(analysis.solution)
            }
        }

        viewModelScope.launch {
            _demoVideoState.value = DemoVideoUiState.Rendering(0.04f, "Menyiapkan foto untuk Veo...")
            try {
                val bitmap = mediaStore.loadBitmapFromUri(uri, maxEdge = 1024)
                val rendered = try {
                    VeoBackendClient.generateProductVideo(
                        context = mediaStore.applicationContext,
                        prompt = prompt,
                        referenceBitmap = bitmap,
                        aspectRatio = "9:16",
                        durationSeconds = 6,
                        onStatus = { progress, label ->
                            _demoVideoState.value = DemoVideoUiState.Rendering(progress, label)
                        },
                    )
                } finally {
                    if (bitmap != null && !bitmap.isRecycled) bitmap.recycle()
                }
                _demoVideoState.value = DemoVideoUiState.Ready(
                    file = rendered.file,
                    hasAudio = true,
                    durationSec = rendered.durationSec,
                    isSavedToGallery = false,
                    fallbackNote = "Video AI dibuat oleh ${rendered.model}.",
                    showPreview = true,
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "generateVeoProductVideo failed", e)
                _demoVideoState.value = DemoVideoUiState.Error(
                    e.localizedMessage ?: "Gagal merender video AI dengan Veo."
                )
            }
        }
    }

    fun showDemoVideoPreview() {
        val current = _demoVideoState.value as? DemoVideoUiState.Ready ?: return
        _demoVideoState.value = current.copy(showPreview = true)
    }

    fun dismissDemoVideoPreview() {
        val current = _demoVideoState.value as? DemoVideoUiState.Ready ?: return
        _demoVideoState.value = current.copy(showPreview = false)
    }

    fun saveDemoVideoToGallery(onResult: (Boolean, String) -> Unit) {
        val current = _demoVideoState.value as? DemoVideoUiState.Ready ?: return
        val productName = (_productAnalysisState.value as? ProductAnalysisUiState.Success)
            ?.data?.productName.orEmpty().ifBlank { "produk" }
        viewModelScope.launch {
            val res = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                DemoVideoStorage.saveVideoToGallery(
                    context = mediaStore.applicationContext,
                    sourceFile = current.file,
                    productName = productName,
                )
            }
            res.onSuccess {
                _demoVideoState.value = current.copy(isSavedToGallery = true)
                val savedMsg = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
                    "Video disimpan ke Galeri (Movies/FlowStudio)."
                } else {
                    "Video disimpan di folder Movies aplikasi."
                }
                onResult(true, savedMsg)
            }.onFailure { err ->
                onResult(false, err.localizedMessage ?: "Gagal menyimpan video.")
            }
        }
    }

    fun clearAgentHistory() {
        val ids = (agentMessagesState.value as? UiState.Success)?.data.orEmpty().map { it.id }
        viewModelScope.launch {
            repository.clearAgentMessages(ids)
            _storyboardSuggestions.value = emptyList()
        }
    }

    // --- Admin Panel Operations ---
    fun grantAdminAccess(targetUid: String, label: String) {
        if (!_isAdmin.value) return
        viewModelScope.launch {
            repository.grantAdmin(targetUid, label)
                .onSuccess {
                    _generationState.value = GenerationBannerState.Notice("Akses admin diberikan kepada $label.")
                }
                .onFailure { err ->
                    _generationState.value = GenerationBannerState.Error(
                        err.localizedMessage ?: "Gagal menambahkan admin."
                    )
                }
        }
    }

    fun revokeAdminAccess(targetUid: String) {
        if (!_isAdmin.value) return
        viewModelScope.launch {
            repository.revokeAdmin(targetUid)
                .onSuccess {
                    _generationState.value = GenerationBannerState.Notice("Akses admin telah dicabut.")
                }
                .onFailure { err ->
                    _generationState.value = GenerationBannerState.Error(
                        err.localizedMessage ?: "Gagal mencabut akses admin."
                    )
                }
        }
    }

    fun saveStudioConfig(
        defaultModel: FlowModel,
        defaultStylePreset: String,
        announcement: String,
        maintenanceEnabled: Boolean,
    ) {
        if (!_isAdmin.value) return
        viewModelScope.launch {
            repository.updateStudioConfig(
                defaultModel = defaultModel,
                defaultStylePreset = defaultStylePreset,
                announcement = announcement,
                maintenanceEnabled = maintenanceEnabled,
            ).onSuccess {
                _generationState.value = GenerationBannerState.Notice("Pengaturan studio global tersimpan.")
            }.onFailure { err ->
                _generationState.value = GenerationBannerState.Error(
                    err.localizedMessage ?: "Gagal menyimpan pengaturan studio."
                )
            }
        }
    }

    fun updateUserPlan(targetUid: String, plan: PlanStatus, resetCounters: Boolean = false) {
        if (!_isAdmin.value) return
        viewModelScope.launch {
            repository.adminUpdateUserPlan(targetUid, plan, resetCounters)
                .onSuccess {
                    val msg = if (resetCounters) {
                        "Paket ${plan.label} & kuota pengguna telah direset."
                    } else {
                        "Paket pengguna diperbarui ke ${plan.label}."
                    }
                    _generationState.value = GenerationBannerState.Notice(msg)
                }
                .onFailure { err ->
                    _generationState.value = GenerationBannerState.Error(
                        err.localizedMessage ?: "Gagal memperbarui paket pengguna."
                    )
                }
        }
    }

    fun clearPaymentFeedback() {
        _paymentFeedback.value = null
    }

    fun submitPaymentConfirmation(
        plan: PlanStatus,
        paymentMethod: String,
        senderInfo: String,
        amountText: String,
        referenceNote: String,
    ) {
        if (_isSubmittingPayment.value) return
        val digitsOnly = amountText.filter { it.isDigit() }
        val amountIdr = digitsOnly.toLongOrNull() ?: 0L
        if (senderInfo.trim().length < 3) {
            _paymentFeedback.value = false to "Isi nama atau nomor DANA pengirim (min. 3 karakter)."
            return
        }
        if (amountIdr < 1000L) {
            _paymentFeedback.value = false to "Masukkan nominal transfer yang valid (min. Rp 1.000)."
            return
        }
        viewModelScope.launch {
            _isSubmittingPayment.value = true
            _paymentFeedback.value = null
            repository.submitPaymentConfirmation(
                plan = plan,
                paymentMethod = paymentMethod,
                senderInfo = senderInfo,
                amountIdr = amountIdr,
                referenceNote = referenceNote,
            ).onSuccess {
                _paymentFeedback.value = true to "Konfirmasi terkirim & notifikasi dikirim ke Gmail Admin. Paket otomatis aktif setelah diverifikasi!"
            }.onFailure { err ->
                _paymentFeedback.value = false to (err.localizedMessage ?: "Gagal mengirim konfirmasi pembayaran.")
            }
            _isSubmittingPayment.value = false
        }
    }

    fun resolvePaymentRequest(request: PaymentRequest, approve: Boolean) {
        if (!_isAdmin.value) return
        viewModelScope.launch {
            repository.adminResolvePaymentRequest(request, approve)
                .onSuccess {
                    val msg = if (approve) {
                        "Pembayaran disetujui! Akun ${request.userEmail.ifBlank { request.displayName }} otomatis di-upgrade ke ${request.requestedPlan}."
                    } else {
                        "Konfirmasi pembayaran dari ${request.userEmail.ifBlank { request.displayName }} ditolak."
                    }
                    _generationState.value = GenerationBannerState.Notice(msg)
                }
                .onFailure { err ->
                    _generationState.value = GenerationBannerState.Error(
                        err.localizedMessage ?: "Gagal memproses konfirmasi pembayaran."
                    )
                }
        }
    }

    companion object {
        fun provideFactory(
            repository: FlowStore,
            mediaStore: FlowMediaStore,
            requestedAdminLogin: Boolean = false,
        ): ViewModelProvider.Factory = viewModelFactory {
            initializer { FlowStudioViewModel(repository, mediaStore, requestedAdminLogin) }
        }
    }
}
