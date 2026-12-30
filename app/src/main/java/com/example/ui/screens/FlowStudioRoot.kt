package com.example.ui.screens

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.outlined.AdminPanelSettings
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Collections
import androidx.compose.material.icons.outlined.MovieFilter
import androidx.compose.material.icons.outlined.Timeline
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Campaign
import androidx.compose.material.icons.rounded.Collections
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Login
import androidx.compose.material.icons.rounded.MovieFilter
import androidx.compose.material.icons.rounded.PersonOutline
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Timeline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.auth.onGoogleSignInClicked
import com.example.auth.signOut
import com.example.data.AppReleaseInfo
import com.example.data.AppUpdateChecker
import com.example.data.PlanStatus
import com.example.data.Project
import com.example.data.UiState
import com.example.data.UpdateCheckResult
import com.example.ui.components.FlowBrandMark
import com.example.ui.components.GenerationSettingsSheet
import com.example.ui.components.UpdateAvailableDialog
import com.example.ui.components.UpgradePlansDialog
import com.example.viewmodel.FlowStudioViewModel
import com.example.viewmodel.FlowTab
import kotlinx.coroutines.launch

@Composable
fun FlowStudioRoot(
    viewModel: FlowStudioViewModel,
    currentUserUid: String,
    userEmail: String?,
    isGuestMode: Boolean = false,
    onGoogleSignInSuccess: () -> Unit = {},
    onSignedOut: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember { CredentialManager.create(context) }

    val activeTab by viewModel.activeTab.collectAsStateWithLifecycle()
    val projectsState by viewModel.projectsState.collectAsStateWithLifecycle()
    val shotsState by viewModel.shotsState.collectAsStateWithLifecycle()
    val ingredientsState by viewModel.ingredientsState.collectAsStateWithLifecycle()
    val agentState by viewModel.agentMessagesState.collectAsStateWithLifecycle()

    val selectedProjectId by viewModel.selectedProjectId.collectAsStateWithLifecycle()
    val promptText by viewModel.promptText.collectAsStateWithLifecycle()
    val mode by viewModel.generationMode.collectAsStateWithLifecycle()
    val model by viewModel.selectedModel.collectAsStateWithLifecycle()
    val aspectRatio by viewModel.selectedAspectRatio.collectAsStateWithLifecycle()
    val stylePreset by viewModel.selectedStylePreset.collectAsStateWithLifecycle()
    val motion by viewModel.selectedMotion.collectAsStateWithLifecycle()
    val anchorShotId by viewModel.anchorShotId.collectAsStateWithLifecycle()
    val activeShotId by viewModel.activeShotId.collectAsStateWithLifecycle()
    val bannerState by viewModel.generationState.collectAsStateWithLifecycle()
    val streamingReply by viewModel.streamingReply.collectAsStateWithLifecycle()
    val storyboardSuggestions by viewModel.storyboardSuggestions.collectAsStateWithLifecycle()
    val isAgentBusy by viewModel.isAgentBusy.collectAsStateWithLifecycle()
    val isAdmin by viewModel.isAdmin.collectAsStateWithLifecycle()
    val studioConfig by viewModel.studioConfigState.collectAsStateWithLifecycle()
    val currentUserProfile by viewModel.currentUserProfile.collectAsStateWithLifecycle()
    val showUpgradeDialog by viewModel.showUpgradeDialog.collectAsStateWithLifecycle()
    val agentPanelMode by viewModel.agentPanelMode.collectAsStateWithLifecycle()
    val productImageUri by viewModel.productImageUri.collectAsStateWithLifecycle()
    val productNote by viewModel.productNote.collectAsStateWithLifecycle()
    val productAnalysisState by viewModel.productAnalysisState.collectAsStateWithLifecycle()
    val demoVideoState by viewModel.demoVideoState.collectAsStateWithLifecycle()
    val demoIncludeVoiceover by viewModel.demoIncludeVoiceover.collectAsStateWithLifecycle()
    val adminUsersState by viewModel.adminUsersState.collectAsStateWithLifecycle()
    val adminEntriesState by viewModel.adminEntriesState.collectAsStateWithLifecycle()
    val myPaymentRequests by viewModel.myPaymentRequestsState.collectAsStateWithLifecycle()
    val adminPaymentRequestsState by viewModel.adminPaymentRequestsState.collectAsStateWithLifecycle()
    val isSubmittingPayment by viewModel.isSubmittingPayment.collectAsStateWithLifecycle()
    val paymentFeedback by viewModel.paymentFeedback.collectAsStateWithLifecycle()

    val projects = (projectsState as? UiState.Success)?.data.orEmpty()
    val shots = (shotsState as? UiState.Success)?.data.orEmpty()
    val ingredients = (ingredientsState as? UiState.Success)?.data.orEmpty()
    val messages = (agentState as? UiState.Success)?.data.orEmpty()
    val adminUsers = (adminUsersState as? UiState.Success)?.data.orEmpty()
    val adminEntries = (adminEntriesState as? UiState.Success)?.data.orEmpty()
    val adminPaymentRequests = (adminPaymentRequestsState as? UiState.Success)?.data.orEmpty()
    val visibleTabs = remember(isAdmin) {
        if (isAdmin) FlowTab.entries else FlowTab.entries.filter { it != FlowTab.ADMIN }
    }
    val activeProject = projects.firstOrNull { it.id == selectedProjectId }

    var showSettingsSheet by remember { mutableStateOf(false) }
    var showProjectDialog by remember { mutableStateOf(false) }
    var showCreateProjectDialog by remember { mutableStateOf(false) }
    var showAccountMenu by remember { mutableStateOf(false) }
    var isGuestSigningIn by remember { mutableStateOf(false) }
    var guestSignInError by remember { mutableStateOf<String?>(null) }
    var availableUpdate by remember { mutableStateOf<AppReleaseInfo?>(null) }
    var isCheckingUpdate by remember { mutableStateOf(false) }

    // Silent background update check against GitHub Releases latest-apk
    LaunchedEffect(Unit) {
        when (val result = AppUpdateChecker.checkForUpdate(context, ignoreDismissed = false)) {
            is UpdateCheckResult.Available -> availableUpdate = result.info
            else -> Unit
        }
    }

    val startGuestGoogleSignIn: () -> Unit = {
        isGuestSigningIn = true
        guestSignInError = null
        onGoogleSignInClicked(
            context = context,
            credentialManager = credentialManager,
            scope = scope,
            onAuthSuccess = {
                isGuestSigningIn = false
                viewModel.dismissUpgradeDialog()
                onGoogleSignInSuccess()
            },
            onAuthError = { msg ->
                isGuestSigningIn = false
                guestSignInError = msg
            },
            onAuthCancelled = {
                isGuestSigningIn = false
            },
        )
    }

    if (activeTab != FlowTab.AGENT) {
        BackHandler { viewModel.selectTab(FlowTab.AGENT) }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        val isWideWebLayout = maxWidth >= 720.dp

        val topBar: @Composable () -> Unit = {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .statusBarsPadding()
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        FlowBrandMark()

                        if (activeTab == FlowTab.STUDIO || activeTab == FlowTab.SCENEBUILDER || activeTab == FlowTab.INGREDIENTS) {
                            // Project Switcher Pill
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.surfaceContainer,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                                modifier = Modifier
                                    .weight(1f, fill = false)
                                    .padding(horizontal = 10.dp)
                                    .height(48.dp)
                                    .clickable { showProjectDialog = true }
                                    .testTag("project_switcher_button"),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    modifier = Modifier.padding(horizontal = 10.dp),
                                ) {
                                    Icon(
                                        Icons.Rounded.FolderOpen,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Text(
                                        text = activeProject?.title ?: "Proyek Baru",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false),
                                    )
                                    Icon(
                                        Icons.Rounded.KeyboardArrowDown,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                        } else {
                            Spacer(Modifier.weight(1f))
                        }

                        // Account menu
                        Box {
                            IconButton(
                                onClick = { showAccountMenu = true },
                                modifier = Modifier.testTag("account_menu_button"),
                            ) {
                                Icon(
                                    if (isGuestMode) Icons.Rounded.PersonOutline else Icons.AutoMirrored.Rounded.Logout,
                                    contentDescription = if (isGuestMode) "Menu akun tamu & login Google" else "Menu akun & keluar",
                                    tint = if (isGuestMode) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            DropdownMenu(
                                expanded = showAccountMenu,
                                onDismissRequest = { showAccountMenu = false },
                            ) {
                                if (isGuestMode) {
                                    DropdownMenuItem(
                                        text = { Text("Akun Tamu (Lokal · GRATIS)", style = MaterialTheme.typography.bodySmall) },
                                        onClick = {},
                                        enabled = false,
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Login Google (Berlangganan)") },
                                        leadingIcon = { Icon(Icons.Rounded.Login, contentDescription = null) },
                                        onClick = {
                                            showAccountMenu = false
                                            startGuestGoogleSignIn()
                                        },
                                    )
                                } else if (!userEmail.isNullOrBlank()) {
                                    DropdownMenuItem(
                                        text = { Text(userEmail, style = MaterialTheme.typography.bodySmall) },
                                        onClick = {},
                                        enabled = false,
                                    )
                                }
                                DropdownMenuItem(
                                    text = { Text("Buat Proyek Baru") },
                                    leadingIcon = { Icon(Icons.Rounded.Add, contentDescription = null) },
                                    onClick = {
                                        showAccountMenu = false
                                        showCreateProjectDialog = true
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text(if (isCheckingUpdate) "Memeriksa pembaruan..." else "Cek Pembaruan APK") },
                                    leadingIcon = { Icon(Icons.Rounded.SystemUpdate, contentDescription = null) },
                                    enabled = !isCheckingUpdate,
                                    onClick = {
                                        showAccountMenu = false
                                        isCheckingUpdate = true
                                        scope.launch {
                                            when (val res = AppUpdateChecker.checkForUpdate(context, ignoreDismissed = true)) {
                                                is UpdateCheckResult.Available -> availableUpdate = res.info
                                                is UpdateCheckResult.UpToDate -> {
                                                    Toast.makeText(context, "Aplikasi sudah versi terbaru.", Toast.LENGTH_SHORT).show()
                                                }
                                                is UpdateCheckResult.Error -> {
                                                    Toast.makeText(context, res.message, Toast.LENGTH_LONG).show()
                                                }
                                            }
                                            isCheckingUpdate = false
                                        }
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text(if (isGuestMode) "Kembali ke Layar Masuk" else "Keluar dari Akun") },
                                    leadingIcon = { Icon(Icons.AutoMirrored.Rounded.Logout, contentDescription = null) },
                                    onClick = {
                                        showAccountMenu = false
                                        if (isGuestMode) {
                                            onSignedOut()
                                        } else {
                                            signOut(credentialManager, scope, onSignedOut)
                                        }
                                    },
                                )
                            }
                        }
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    if (isGuestMode) {
                        Surface(
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 4.dp),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Icon(
                                        Icons.Rounded.PersonOutline,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Text(
                                        text = "Mode Tamu (GRATIS) · Login Google untuk berlangganan.",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                TextButton(
                                    onClick = startGuestGoogleSignIn,
                                    enabled = !isGuestSigningIn,
                                    modifier = Modifier.testTag("guest_banner_login_button"),
                                ) {
                                    Text(if (isGuestSigningIn) "..." else "Login")
                                }
                            }
                        }
                    }
                    if (studioConfig.maintenanceEnabled || studioConfig.announcement.isNotBlank()) {
                        Surface(
                            color = if (studioConfig.maintenanceEnabled) MaterialTheme.colorScheme.errorContainer
                            else MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.65f),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                            ) {
                                Icon(
                                    Icons.Rounded.Campaign,
                                    contentDescription = null,
                                    tint = if (studioConfig.maintenanceEnabled) MaterialTheme.colorScheme.error
                                    else MaterialTheme.colorScheme.tertiary,
                                    modifier = Modifier.size(16.dp),
                                )
                                Text(
                                    text = if (studioConfig.maintenanceEnabled && studioConfig.announcement.isBlank())
                                        "Mode pemeliharaan sedang aktif."
                                    else studioConfig.announcement,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }
        }

        val activeContent: @Composable (Modifier) -> Unit = { contentMod ->
            when (activeTab) {
                FlowTab.STUDIO -> StudioCanvasTab(
                    mediaStore = viewModel.mediaStore,
                    shots = shots,
                    ingredients = ingredients,
                    activeShotId = activeShotId,
                    anchorShotId = anchorShotId,
                    promptText = promptText,
                    mode = mode,
                    model = model,
                    aspectRatio = aspectRatio,
                    stylePreset = stylePreset,
                    userProfile = currentUserProfile,
                    bannerState = bannerState,
                    onPromptChange = viewModel::updatePrompt,
                    onModeChange = viewModel::setMode,
                    onSelectShot = viewModel::selectActiveShot,
                    onUseAsAnchorFrame = viewModel::setAnchorFrame,
                    onClearAnchorFrame = viewModel::clearAnchorFrame,
                    onInjectIngredient = viewModel::injectIngredientHandle,
                    onOpenSettings = { showSettingsSheet = true },
                    onOpenUpgrade = viewModel::openUpgradeDialog,
                    onEnhancePrompt = viewModel::enhanceCurrentPrompt,
                    onGenerateFrame = viewModel::generateSceneFrame,
                    onDeleteShot = viewModel::deleteShot,
                    onToggleTimeline = viewModel::toggleShotOnTimeline,
                    onSeedTemplate = viewModel::seedTemplateIntoCurrentProject,
                    onOpenScenebuilder = { viewModel.selectTab(FlowTab.SCENEBUILDER) },
                    onDismissBanner = viewModel::dismissBanner,
                    modifier = contentMod,
                )
                FlowTab.SCENEBUILDER -> ScenebuilderTab(
                    mediaStore = viewModel.mediaStore,
                    shots = shots,
                    onToggleTimeline = viewModel::toggleShotOnTimeline,
                    onUpdateMotion = viewModel::updateShotMotion,
                    onUpdateTrim = viewModel::updateShotTrim,
                    onMoveOrder = viewModel::moveShotOrder,
                    onSeedTemplate = viewModel::seedTemplateIntoCurrentProject,
                    modifier = contentMod,
                )
                FlowTab.INGREDIENTS -> IngredientsTab(
                    mediaStore = viewModel.mediaStore,
                    ingredients = ingredients,
                    onInjectHandle = viewModel::injectIngredientHandle,
                    onAddIngredient = viewModel::addIngredient,
                    onDeleteIngredient = viewModel::deleteIngredient,
                    modifier = contentMod,
                )
                FlowTab.AGENT -> FlowAgentTab(
                    messages = messages,
                    streamingReply = streamingReply,
                    storyboardSuggestions = storyboardSuggestions,
                    isBusy = isAgentBusy,
                    panelMode = agentPanelMode,
                    productImageUri = productImageUri,
                    productNote = productNote,
                    productAnalysisState = productAnalysisState,
                    demoVideoState = demoVideoState,
                    demoIncludeVoiceover = demoIncludeVoiceover,
                    onSelectPanelMode = viewModel::selectAgentPanelMode,
                    onSelectProductPhoto = viewModel::selectProductPhoto,
                    onProductNoteChange = viewModel::updateProductNote,
                    onAnalyzeProduct = viewModel::analyzeSelectedProductPhoto,
                    onSendProductPromptToStudio = viewModel::applyProductPromptToStudio,
                    onToggleDemoVoiceover = viewModel::setDemoIncludeVoiceover,
                    onGenerateDemoVideo = viewModel::generateDemoVideo,
                    isVeoConfigured = remember { viewModel.isVeoBackendConfigured() },
                    onGenerateVeoVideo = viewModel::generateVeoProductVideo,
                    onShowDemoVideoPreview = viewModel::showDemoVideoPreview,
                    onDismissDemoVideoPreview = viewModel::dismissDemoVideoPreview,
                    onSaveDemoVideo = viewModel::saveDemoVideoToGallery,
                    onSendMessage = viewModel::sendAgentMessage,
                    onRequestStoryboard = viewModel::requestStoryboardBreakdown,
                    onApplySuggestion = viewModel::applySuggestionToPrompt,
                    onClearHistory = viewModel::clearAgentHistory,
                    modifier = contentMod,
                )
                FlowTab.ADMIN -> if (isAdmin) {
                    AdminPanelTab(
                        currentUserUid = currentUserUid,
                        currentUserEmail = userEmail,
                        studioConfig = studioConfig,
                        users = adminUsers,
                        admins = adminEntries,
                        paymentRequests = adminPaymentRequests,
                        bannerState = bannerState,
                        onSaveStudioConfig = viewModel::saveStudioConfig,
                        onGrantAdmin = viewModel::grantAdminAccess,
                        onRevokeAdmin = viewModel::revokeAdminAccess,
                        onUpdateUserPlan = viewModel::updateUserPlan,
                        onResolvePaymentRequest = viewModel::resolvePaymentRequest,
                        onDismissBanner = viewModel::dismissBanner,
                        modifier = contentMod,
                    )
                } else {
                    Box(modifier = contentMod)
                }
            }
        }

        if (isWideWebLayout) {
            // Desktop / Web-Studio Canonical Layout: Top Bar + Left Rail + Central Stage + Right Supporting Agent Panel
            Column(modifier = Modifier.fillMaxSize()) {
                topBar()
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .windowInsetsPadding(WindowInsets.navigationBars)
                ) {
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surface,
                        modifier = Modifier.fillMaxHeight(),
                    ) {
                        visibleTabs.forEach { tab ->
                            val selected = activeTab == tab
                            NavigationRailItem(
                                selected = selected,
                                onClick = { viewModel.selectTab(tab) },
                                icon = {
                                    Icon(
                                        imageVector = tabIcon(tab, selected),
                                        contentDescription = tab.label,
                                    )
                                },
                                label = { Text(tab.label, maxLines = 1) },
                                colors = NavigationRailItemDefaults.colors(
                                    selectedIconColor = MaterialTheme.colorScheme.primary,
                                    selectedTextColor = MaterialTheme.colorScheme.primary,
                                    indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                ),
                            )
                        }
                    }

                    // Primary Canvas / Tab
                    Box(modifier = Modifier.weight(1.3f).fillMaxHeight()) {
                        activeContent(Modifier.fillMaxSize())
                    }

                    // Supporting Side Pane (shows Flow Agent alongside Studio/Scenebuilder on wide screens)
                    if (activeTab != FlowTab.AGENT) {
                        Box(
                            modifier = Modifier
                                .width(320.dp)
                                .fillMaxHeight()
                                .background(MaterialTheme.colorScheme.surface)
                        ) {
                            FlowAgentTab(
                                messages = messages,
                                streamingReply = streamingReply,
                                storyboardSuggestions = storyboardSuggestions,
                                isBusy = isAgentBusy,
                                panelMode = agentPanelMode,
                                productImageUri = productImageUri,
                                productNote = productNote,
                                productAnalysisState = productAnalysisState,
                                demoVideoState = demoVideoState,
                                demoIncludeVoiceover = demoIncludeVoiceover,
                                onSelectPanelMode = viewModel::selectAgentPanelMode,
                                onSelectProductPhoto = viewModel::selectProductPhoto,
                                onProductNoteChange = viewModel::updateProductNote,
                                onAnalyzeProduct = viewModel::analyzeSelectedProductPhoto,
                                onSendProductPromptToStudio = viewModel::applyProductPromptToStudio,
                                onToggleDemoVoiceover = viewModel::setDemoIncludeVoiceover,
                                onGenerateDemoVideo = viewModel::generateDemoVideo,
                                isVeoConfigured = remember { viewModel.isVeoBackendConfigured() },
                                onGenerateVeoVideo = viewModel::generateVeoProductVideo,
                                onShowDemoVideoPreview = viewModel::showDemoVideoPreview,
                                onDismissDemoVideoPreview = viewModel::dismissDemoVideoPreview,
                                onSaveDemoVideo = viewModel::saveDemoVideoToGallery,
                                onSendMessage = viewModel::sendAgentMessage,
                                onRequestStoryboard = viewModel::requestStoryboardBreakdown,
                                onApplySuggestion = viewModel::applySuggestionToPrompt,
                                onClearHistory = viewModel::clearAgentHistory,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                    }
                }
            }
        } else {
            // Compact Portrait Phone Layout
            Scaffold(
                containerColor = MaterialTheme.colorScheme.background,
                contentWindowInsets = WindowInsets.safeDrawing,
                topBar = topBar,
                bottomBar = {
                    NavigationBar(
                        containerColor = MaterialTheme.colorScheme.surface,
                        tonalElevation = 0.dp,
                    ) {
                        visibleTabs.forEach { tab ->
                            val selected = activeTab == tab
                            NavigationBarItem(
                                selected = selected,
                                onClick = { viewModel.selectTab(tab) },
                                icon = {
                                    Icon(
                                        imageVector = tabIcon(tab, selected),
                                        contentDescription = tab.label,
                                    )
                                },
                                label = { Text(tab.label, maxLines = 1) },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = MaterialTheme.colorScheme.primary,
                                    selectedTextColor = MaterialTheme.colorScheme.primary,
                                    indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                ),
                                modifier = Modifier.testTag("nav_${tab.name.lowercase()}"),
                            )
                        }
                    }
                },
            ) { innerPadding ->
                activeContent(Modifier.padding(innerPadding))
            }
        }
    }

    if (showSettingsSheet) {
        GenerationSettingsSheet(
            selectedModel = model,
            selectedAspectRatio = aspectRatio,
            selectedStyle = stylePreset,
            selectedMotion = motion,
            onSelectModel = viewModel::setModel,
            onSelectRatio = viewModel::setAspectRatio,
            onSelectStyle = viewModel::setStylePreset,
            onSelectMotion = viewModel::setCameraMotion,
            onDismiss = { showSettingsSheet = false },
        )
    }

    if (showProjectDialog) {
        ProjectSwitcherDialog(
            projects = projects,
            activeProjectId = selectedProjectId,
            onSelect = { proj ->
                viewModel.selectProject(proj)
                showProjectDialog = false
            },
            onCreateNew = {
                showProjectDialog = false
                showCreateProjectDialog = true
            },
            onDeleteCurrent = {
                viewModel.deleteCurrentProject()
                showProjectDialog = false
            },
            onDismiss = { showProjectDialog = false },
        )
    }

    if (showCreateProjectDialog) {
        CreateProjectDialog(
            onCreate = { title, seedDemo ->
                viewModel.createProject(title, seedDemo)
                showCreateProjectDialog = false
            },
            onDismiss = { showCreateProjectDialog = false },
        )
    }

    if (showUpgradeDialog) {
        UpgradePlansDialog(
            currentPlan = PlanStatus.fromWire(currentUserProfile.planStatus),
            currentUserUid = currentUserUid,
            userEmail = userEmail,
            isGuestMode = isGuestMode,
            isSigningIn = isGuestSigningIn,
            signInError = guestSignInError,
            paymentRequests = myPaymentRequests,
            isSubmittingPayment = isSubmittingPayment,
            paymentFeedback = paymentFeedback,
            onSubmitPayment = viewModel::submitPaymentConfirmation,
            onClearPaymentFeedback = viewModel::clearPaymentFeedback,
            onGoogleSignIn = startGuestGoogleSignIn,
            onDismiss = {
                guestSignInError = null
                viewModel.clearPaymentFeedback()
                viewModel.dismissUpgradeDialog()
            },
        )
    }

    availableUpdate?.let { updateInfo ->
        UpdateAvailableDialog(
            releaseInfo = updateInfo,
            onDismiss = { availableUpdate = null },
            onSkipVersion = {
                AppUpdateChecker.dismissRelease(context, updateInfo.releaseKey)
                availableUpdate = null
            },
        )
    }
}

private fun tabIcon(tab: FlowTab, selected: Boolean) = when (tab) {
    FlowTab.STUDIO -> if (selected) Icons.Rounded.MovieFilter else Icons.Outlined.MovieFilter
    FlowTab.SCENEBUILDER -> if (selected) Icons.Rounded.Timeline else Icons.Outlined.Timeline
    FlowTab.INGREDIENTS -> if (selected) Icons.Rounded.Collections else Icons.Outlined.Collections
    FlowTab.AGENT -> if (selected) Icons.Rounded.AutoAwesome else Icons.Outlined.AutoAwesome
    FlowTab.ADMIN -> if (selected) Icons.Rounded.AdminPanelSettings else Icons.Outlined.AdminPanelSettings
}

@Composable
private fun ProjectSwitcherDialog(
    projects: List<Project>,
    activeProjectId: String?,
    onSelect: (Project) -> Unit,
    onCreateNew: () -> Unit,
    onDeleteCurrent: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        title = { Text("Proyek Flow Studio") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (projects.isEmpty()) {
                    Text(
                        "Belum ada proyek tersimpan. Buat proyek pertama Anda untuk mulai.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.fillMaxWidth().height(200.dp),
                    ) {
                        items(projects, key = { it.id }) { proj ->
                            val selected = proj.id == activeProjectId
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = if (selected) MaterialTheme.colorScheme.primaryContainer
                                else MaterialTheme.colorScheme.surfaceContainer,
                                border = BorderStroke(
                                    1.dp,
                                    if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onSelect(proj) },
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(proj.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text("${proj.aspectRatio} · ${proj.stylePreset}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    if (selected) {
                                        IconButton(onClick = onDeleteCurrent) {
                                            Icon(Icons.Rounded.DeleteOutline, contentDescription = "Hapus proyek aktif", tint = MaterialTheme.colorScheme.error)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = onCreateNew) {
                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Proyek Baru")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Tutup") }
        },
    )
}

@Composable
private fun CreateProjectDialog(
    onCreate: (String, Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    var title by remember { mutableStateOf("") }
    var seedDemo by remember { mutableStateOf(true) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        title = { Text("Buat Proyek Baru") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Judul Proyek") },
                    placeholder = { Text("mis. Iklan Kopi Malam") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("new_project_title_input"),
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.clickable { seedDemo = !seedDemo },
                ) {
                    Checkbox(checked = seedDemo, onCheckedChange = { seedDemo = it })
                    Text(
                        "Sertakan template 3 shot & @Ingredients contoh",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onCreate(title, seedDemo) },
                enabled = title.isNotBlank(),
                modifier = Modifier.testTag("confirm_create_project_button"),
            ) {
                Text("Buat")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Batal") }
        },
    )
}
