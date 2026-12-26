package com.lx3.mfilm.ui

import com.lx3.mfilm.platform.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.CropOriginal
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.CropOriginal
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material3.Icon
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import com.lx3.mfilm.ui.theme.DarkroomTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lx3.mfilm.model.MainTab
import com.lx3.mfilm.ui.components.DarkroomSplashOverlay
import com.lx3.mfilm.ui.screens.AiChatTabScreen
import com.lx3.mfilm.ui.screens.BatchExportBottomSheet
import com.lx3.mfilm.ui.screens.CameraTabScreen
import com.lx3.mfilm.ui.screens.EditorAiChatSheet
import com.lx3.mfilm.ui.screens.EditorScreen
import com.lx3.mfilm.ui.screens.FramesTabScreen
import com.lx3.mfilm.ui.screens.ProfileTabScreen
import com.lx3.mfilm.ui.screens.VideoTabScreen
import com.lx3.mfilm.ui.theme.DarkroomColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun DarkroomApp(
    viewModel: MainViewModel,
    onPickLocalPhoto: () -> Unit,
    onPickFramePhoto: () -> Unit,
    onImportDiyFramePng: () -> Unit = {},
    onPickVideo: () -> Unit = {},
    onPickCameraFolder: () -> Unit,
    onImportCubeLut: () -> Unit,
    onShareRecipeText: (String, String) -> Unit = { _, _ -> },
    onImportRecipeFile: () -> Unit = {},
    mcpConfigJson: String? = null
) {
    val activeTab by viewModel.activeTab.collectAsState()
    val connectionState by viewModel.connectionState.collectAsState()
    val photos by viewModel.usbPhotos.collectAsState()
    val thumbnails by viewModel.thumbnails.collectAsState()
    val filmStocks by viewModel.filmStocks.collectAsState()
    val editorState by viewModel.editorState.collectAsState()
    val frameStudio by viewModel.frameStudio.collectAsState()
    val videoStudio by viewModel.videoStudio.collectAsState()
    val filmPreviewThumbs by viewModel.filmPreviewThumbs.collectAsState()
    val batchSelectedIds by viewModel.batchSelectedIds.collectAsState()
    androidx.compose.runtime.LaunchedEffect(photos.firstOrNull()?.scanGeneration) {
        viewModel.clearBatchSelection()
    }
    val batchProgress by viewModel.batchProgress.collectAsState()
    val catalogEntries by viewModel.catalogEntries.collectAsState()
    val triageFilter by viewModel.triageFilter.collectAsState()
    val savedRecipes by viewModel.recipes.collectAsState()
    val copiedSettings by viewModel.copiedSettings.collectAsState()
    val aiConfig by viewModel.aiConfig.collectAsState()
    val chatState by viewModel.chatState.collectAsState()
    val preferences by viewModel.preferences.collectAsState()
    var showAiOptimizeSheet by remember { mutableStateOf(false) }
    var showEditorChatSheet by remember { mutableStateOf(false) }
    var editorChatDockState by remember { mutableStateOf(com.lx3.mfilm.ui.screens.EditorAiDockState.HALF) }
    var showAiCommandSheet by remember { mutableStateOf(false) }
    val splitOriginalPreview by androidx.compose.runtime.produceState<Bitmap?>(initialValue = null, editorState.activePhoto?.id) {
        value = if (editorState.activePhoto == null) null else viewModel.renderOriginalMiniForSplit()
    }
    var aiPulseActive by remember(chatState.lastAiTouchedMs) {
        mutableStateOf(chatState.lastAiTouchedLabel != null && (System.currentTimeMillis() - chatState.lastAiTouchedMs < 3500L))
    }
    LaunchedEffect(chatState.lastAiTouchedMs) {
        if (aiPulseActive) {
            delay(3500L)
            aiPulseActive = false
        }
    }
    val cacheSizeBytes by viewModel.cacheSizeBytes.collectAsState()
    val showBatchExportSheet by viewModel.showBatchExportSheet.collectAsState()
    val batchSamplePhoto by viewModel.batchSamplePhoto.collectAsState()
    val batchPreviewBitmap by viewModel.batchPreviewBitmap.collectAsState()
    val isLoadingBatchPreview by viewModel.isLoadingBatchPreview.collectAsState()
    val lastExportedUri by viewModel.lastExportedUri.collectAsState()

    val context = platformContext()
    val uiScope = androidx.compose.runtime.rememberCoroutineScope()
    var showSplash by remember { mutableStateOf(true) }
    val isEditorOpen = editorState.activePhoto != null && activeTab != MainTab.CHAT

    // Hierarchical BackHandler for Android full-screen gesture navigation:
    // 1. Batch export sheet -> dismiss
    // 2. Editor immersive mode -> reveal controls
    // 3. Editor open -> return to Camera tab
    // 4. Multi-select active -> clear selection
    // 5. Non-Camera tab (FRAMES / PROFILE) -> return to Camera tab
    PlatformBack(
        enabled = showBatchExportSheet ||
            showEditorChatSheet ||
            showAiOptimizeSheet ||
            showAiCommandSheet ||
            isEditorOpen ||
            batchSelectedIds.isNotEmpty() ||
            activeTab != MainTab.CAMERA
    ) {
        when {
            showEditorChatSheet -> showEditorChatSheet = false
            showAiOptimizeSheet -> showAiOptimizeSheet = false
            showAiCommandSheet -> showAiCommandSheet = false
            showBatchExportSheet -> viewModel.closeBatchExportSheet()
            isEditorOpen && editorState.isImmersiveMode -> viewModel.toggleImmersiveMode()
            isEditorOpen -> viewModel.closeEditor()
            batchSelectedIds.isNotEmpty() -> viewModel.clearBatchSelection()
            activeTab != MainTab.CAMERA -> viewModel.selectTab(MainTab.CAMERA)
        }
    }

    val snackbarHostState = remember { SnackbarHostState() }

    // Official Material 3 SnackbarHost driving status feedback + optional 1-Tap "查看" Gallery shortcut
    LaunchedEffect(editorState.statusToast, lastExportedUri) {
        val toast = editorState.statusToast ?: return@LaunchedEffect
        val uriSnapshot = lastExportedUri
        val result = snackbarHostState.showSnackbar(
            message = toast,
            actionLabel = if (uriSnapshot != null) "查看" else null,
            duration = if (uriSnapshot != null) SnackbarDuration.Long else SnackbarDuration.Short
        )
        if (result == SnackbarResult.ActionPerformed && uriSnapshot != null) {
            runCatching { context.showPhoto(uriSnapshot) }
        }
        viewModel.clearToast()
    }

    DarkroomTheme {
    Box(modifier = Modifier.fillMaxSize().background(DarkroomColors.BgGround)) {
        if (isEditorOpen) {
            val activeEntry = editorState.activePhoto?.let { catalogEntries[com.lx3.mfilm.settings.photoCatalogKey(it)] }
            EditorScreen(
                state = editorState,
                filmStocks = filmStocks,
                filmPreviewThumbs = filmPreviewThumbs,
                preferences = preferences,
                recipes = savedRecipes,
                hasCopiedSettings = copiedSettings != null,
                activeRating = activeEntry?.rating ?: 0,
                activeExcluded = activeEntry?.excluded ?: false,
                onBack = { viewModel.closeEditor() },
                onNavigatePhoto = { delta -> viewModel.navigatePhoto(delta) },
                onSelectCategory = { cat -> viewModel.selectCategory(cat) },
                onSelectSceneTag = { tag -> viewModel.selectSceneTag(tag) },
                onToggleMatrixMode = { viewModel.toggleFilmMatrixMode() },
                onSelectFilm = { idx -> viewModel.selectFilm(idx) },
                onToggleFavoriteFilm = { key -> viewModel.toggleFavoriteFilm(key) },
                onToggleFavoritePaper = { paper -> viewModel.toggleFavoritePaper(paper) },
                onSetPanelMode = { mode -> viewModel.setPanelMode(mode) },
                onToggleImmersive = { viewModel.toggleImmersiveMode() },
                onUpdateSettings = { transform -> viewModel.updateSettings(transform) },
                onUndo = { viewModel.undo() },
                onRedo = { viewModel.redo() },
                onReset = { viewModel.resetAdjustments() },
                onCompareOriginal = { cmp -> viewModel.setCompareOriginal(cmp) },
                onEmbeddedPreview = viewModel::useEmbeddedPreview,
                onSaveRecipe = viewModel::saveRecipe,
                onApplyRecipe = viewModel::applyRecipeToActive,
                onRenameRecipe = viewModel::renameRecipe,
                onDeleteRecipe = viewModel::deleteRecipe,
                onCopySettings = viewModel::copyCurrentSettings,
                onPasteSettings = viewModel::pasteSettingsToActive,
                onShareRecipe = { r -> onShareRecipeText(r.name, viewModel.exportRecipeShareCode(r)) },
                onGetRecipeShareCode = viewModel::exportRecipeShareCode,
                onImportRecipeText = viewModel::importRecipeText,
                onImportRecipeFile = onImportRecipeFile,
                onSetRating = { r ->
                    editorState.activePhoto?.let {
                        viewModel.setPhotosRating(listOf(it), r, autoAdvance = preferences.autoAdvanceOnRate)
                    }
                },
                onToggleExcluded = {
                    editorState.activePhoto?.let { item ->
                        val curEx = activeEntry?.excluded ?: false
                        viewModel.setPhotosExcluded(listOf(item), !curEx)
                    }
                },
                onOpenAiOptimize = { showAiOptimizeSheet = true },
                onOpenAiChat = {
                    viewModel.syncChatProjectForCurrentSource()
                    showEditorChatSheet = true
                    editorChatDockState = com.lx3.mfilm.ui.screens.EditorAiDockState.HALF
                },
                aiPulseLabel = if (chatState.isSending) (chatState.statusText ?: "AI 协作中…") else if (aiPulseActive) "AI 刚调 · ${chatState.lastAiTouchedLabel}" else null,
                aiIsWorking = chatState.isSending,
                aiActiveDomains = if (aiPulseActive) chatState.lastAiTouchedDomains else emptySet(),
                onApplyCameraRescue = viewModel::applyCameraRescueProfile,
                onExportExposureStrip = viewModel::exportExposureTestStrip,
                onExportFilmStrip = viewModel::exportFilmTestStrip,
                onExportRecipeCard = viewModel::exportRecipeCardPng,
                onRecommendLocalFilms = viewModel::recommendLocalFilmsForActive,
                onExport = { viewModel.exportCurrentPhoto() }
            )
        } else {
            Scaffold(
                containerColor = DarkroomColors.BgGround,
                bottomBar = {
                    CcdFilmBottomBar(
                        activeTab = activeTab,
                        onSelectTab = { viewModel.selectTab(it) }
                    )
                }
            ) { innerPadding ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                        .padding(bottom = innerPadding.calculateBottomPadding())
                ) {
                    when (activeTab) {
                        MainTab.CAMERA -> {
                            CameraTabScreen(
                                connectionState = connectionState,
                                photos = photos,
                                thumbnails = thumbnails,
                                batchSelectedIds = batchSelectedIds,
                                batchProgress = batchProgress,
                                catalogEntries = catalogEntries,
                                triageFilter = triageFilter,
                                recipes = savedRecipes,
                                onSetTriageFilter = { viewModel.setTriageFilter(it) },
                                onRatePhotos = { items, r -> viewModel.setPhotosRating(items, r) },
                                onExcludePhotos = { items, ex -> viewModel.setPhotosExcluded(items, ex) },
                                onApplyRecipeToPhotos = { items, r -> viewModel.applyRecipeToPhotos(items, r) },
                                onRequestThumb = { viewModel.requestThumbnail(it) },
                                onOpenPhoto = { viewModel.openCameraPhoto(it) },
                                onToggleBatchSelect = { viewModel.toggleBatchSelect(it) },
                                onSelectAllBatch = { viewModel.selectAllBatch() },
                                onClearBatchSelection = { viewModel.clearBatchSelection() },
                                onDeletePhotos=viewModel::deleteSelected,
                                onOpenBatchExport = { viewModel.openBatchExportSheet() },
                                onCancelBatchExport = { viewModel.cancelBatchExport() },
                                onPickCameraFolder = onPickCameraFolder,
                                onPickLocalPhoto = onPickLocalPhoto,
                                onRefreshUsb = { viewModel.scanUsbCamera() },
                                onOpenAiCommand = { showAiCommandSheet = true },
                                onExportContactSheet = { target -> viewModel.exportContactSheetFor(target) },
                                onExportPolaroidCollage = { target, burgundy ->
                                    viewModel.exportPolaroidCollageFor(target, "CCD-FILM JOURNAL", burgundy)
                                },
                                onBalanceGroup = { target ->
                                    uiScope.launch {
                                        val res = viewModel.balanceGroupExposureAndWb(target)
                                        viewModel.showToast(res.getOrElse { "拉齐失败：${it.message}" })
                                    }
                                },
                                onPushLanRelay = { target, host, pin, onProg ->
                                    viewModel.pushPhotosViaLanRelay(target, host, pin, onProg)
                                },
                                onRunBurstPicker = { target ->
                                    uiScope.launch {
                                        val res = viewModel.runBurstPicker(target)
                                        viewModel.showToast(res.getOrElse { "连拍检测失败：${it.message}" })
                                    }
                                }
                            )
                        }
                        MainTab.VIDEO -> {
                            VideoTabScreen(
                                state = videoStudio,
                                filmStocks = filmStocks,
                                preferences = preferences,
                                onPickVideo = onPickVideo,
                                onSelectCategory = { viewModel.setVideoCategory(it) },
                                onSelectFilm = { viewModel.selectVideoFilm(it) },
                                onToggleFavoriteFilm = { viewModel.toggleFavoriteFilm(it) },
                                onUpdateSettings = { viewModel.updateVideoSettings(it) },
                                onSeekMs = { viewModel.seekVideoMs(it) },
                                onTogglePlay = { viewModel.toggleVideoPlay() },
                                onCompareOriginal = { viewModel.setVideoCompareOriginal(it) },
                                onToggleMute = { viewModel.toggleVideoMute() },
                                onToggle24fps = { viewModel.toggleVideo24fps() },
                                onSetTrimStart = { viewModel.setVideoTrimStart(it) },
                                onSetTrimEnd = { viewModel.setVideoTrimEnd(it) },
                                onSetCoverMs = { viewModel.setVideoCoverMs(it) },
                                onExportLivePhoto = { viewModel.exportLivePhoto() },
                                onExportVideo = { viewModel.exportVideo() },
                                onCancelExport = { viewModel.cancelVideoExport() }
                            )
                        }
                        MainTab.CHAT -> {
                            AiChatTabScreen(
                                chatState = chatState,
                                aiConfig = aiConfig,
                                activePhotoName = editorState.activePhoto?.baseName,
                                activePhotoPreview = editorState.previewBitmap,
                                originalPreview = splitOriginalPreview,
                                filmStocks = filmStocks,
                                activeSettings = editorState.settings,
                                activeFace = editorState.face,
                                isComparingOriginal = editorState.isComparingOriginal,
                                projectPhotos = photos,
                                thumbnails = thumbnails,
                                onRequestThumb = { viewModel.requestThumbnail(it) },
                                onSendMessage = viewModel::sendChatMessage,
                                onStopGenerating = viewModel::stopChatGeneration,
                                onSelectSession = viewModel::selectChatSession,
                                onCreateSession = viewModel::createChatSession,
                                onRenameSession = viewModel::renameChatSession,
                                onClearSession = viewModel::clearChatSession,
                                onDeleteSession = viewModel::deleteChatSession,
                                onRestoreSettings = viewModel::restoreChatSettingsSnapshot,
                                onCheckoutCommit = viewModel::checkoutAiCommit,
                                onRevertLastCommit = viewModel::revertAiLastCommit,
                                onTweakParam = viewModel::tweakAiParam,
                                onStripParam = viewModel::stripAiParam,
                                onUpdateSettings = viewModel::updateSettings,
                                onPreviewLook = viewModel::previewAiLookProposal,
                                onAdoptLook = viewModel::adoptAiLookProposal,
                                onToggleFaceRetouch = viewModel::toggleAiFaceRetouch,
                                onToggleBatchItem = viewModel::toggleAiBatchProposalItem,
                                onConfirmBatchPlan = viewModel::confirmAiBatchProposal,
                                onRevertBatchCommit = viewModel::revertAiBatchCommit,
                                onConfirmExportProposal = viewModel::confirmAiExportProposal,
                                onConfirmExport = { viewModel.exportCurrentPhoto() },
                                onCompareOriginal = viewModel::setCompareOriginal,
                                onPanFrameCrop = { dx, dy -> viewModel.panActiveFrameCrop(dx, dy) },
                                onToggleClipPhoto = viewModel::toggleAiClipPhoto,
                                onClipAllPhotos = viewModel::clipAllVisiblePhotos,
                                onToggleStyleRefPhoto = viewModel::toggleAiStyleRefPhoto,
                                onSetAgentMode = viewModel::setChatAgentMode,
                                onToggleDeepThinking = viewModel::toggleChatDeepThinking,
                                onToggleLockDomain = viewModel::toggleChatLockDomain,
                                onSaveProjectMemory = viewModel::saveChatProjectMemory,
                                onToggleManualWidget = viewModel::toggleManualWidget,
                                onCancelJob = viewModel::cancelBackgroundJob,
                                onPickPhoto = onPickLocalPhoto,
                                onOpenActivePhotoEditor = {
                                    viewModel.selectTab(MainTab.CAMERA)
                                    editorState.activePhoto?.let { viewModel.openCameraPhoto(it) }
                                },
                                onUpdateAiConfig = viewModel::updateAiConfig,
                                onTestAiConnection = viewModel::testAiConnection
                            )
                        }
                        MainTab.FRAMES -> {
                            FramesTabScreen(
                                state = frameStudio,
                                cameraPhotos = photos,
                                filmStocks = filmStocks,
                                thumbnails = thumbnails,
                                onRequestThumb = { viewModel.requestThumbnail(it) },
                                onSelectCameraPhoto = { viewModel.loadFrameSourceFromCamera(it) },
                                onPickLocalPhotoForFrame = onPickFramePhoto,
                                onSelectFilm = { viewModel.setFrameStudioFilmIndex(it) },
                                onSelectStyle = { viewModel.setFrameStudioStyle(it) },
                                onUpdateDiyFrame = { viewModel.updateFrameStudioDiy(it) },
                                onImportDiyPng = onImportDiyFramePng,
                                onToggleWatermark = { viewModel.setFrameWatermark(it) },
                                onPanZoomFrame = { dx, dy, z -> viewModel.panZoomFrameStudio(dx, dy, z) },
                                onResetFrameCrop = { viewModel.resetFrameStudioCrop() },
                                onCaptionChange = { viewModel.setFrameStudioCaption(it) },
                                onExportFramed = { viewModel.exportFrameStudioPhoto() }
                            )
                        }
                        MainTab.PROFILE -> {
                            ProfileTabScreen(
                                preferences = preferences,
                                filmStocks = filmStocks,
                                recipes = savedRecipes,
                                cacheSizeBytes = cacheSizeBytes,
                                onToggleFavoriteFilm = { viewModel.toggleFavoriteFilm(it) },
                                onToggleFavoritePaper = { viewModel.toggleFavoritePaper(it) },
                                onDeleteRecipe = { viewModel.deleteRecipe(it) },
                                onShareRecipe = { r -> onShareRecipeText(r.name, viewModel.exportRecipeShareCode(r)) },
                                onGetRecipeShareCode = viewModel::exportRecipeShareCode,
                                onImportRecipeText = viewModel::importRecipeText,
                                onImportRecipeFile = onImportRecipeFile,
                                onImportCubeLut = onImportCubeLut,
                                onUpdatePreferences = { viewModel.updatePreferences(it) },
                                onClearCache = { viewModel.clearLocalCache() },
                                aiConfig = aiConfig,
                                onUpdateAiConfig = viewModel::updateAiConfig,
                                onTestAiConnection = viewModel::testAiConnection,
                                mcpConfigJson = mcpConfigJson
                            )
                        }
                    }
                }
            }
        }

        if (showEditorChatSheet && isEditorOpen) {
            EditorAiChatSheet(
                chatState = chatState,
                aiConfig = aiConfig,
                activePhotoName = editorState.activePhoto?.baseName,
                activeFace = editorState.face,
                activeSettings = editorState.settings,
                activePreview = editorState.previewBitmap,
                originalPreview = splitOriginalPreview,
                filmStocks = filmStocks,
                projectPhotos = photos,
                thumbnails = thumbnails,
                dockState = editorChatDockState,
                onSetDockState = { editorChatDockState = it },
                onRequestThumb = { viewModel.requestThumbnail(it) },
                onSendMessage = viewModel::sendChatMessage,
                onStopGenerating = viewModel::stopChatGeneration,
                onRestoreSettings = viewModel::restoreChatSettingsSnapshot,
                onCheckoutCommit = viewModel::checkoutAiCommit,
                onRevertLastCommit = viewModel::revertAiLastCommit,
                onRevertLastAiCommit = viewModel::revertLastAiOnlyCommit,
                onTweakParam = viewModel::tweakAiParam,
                onStripParam = viewModel::stripAiParam,
                onUpdateSettings = viewModel::updateSettings,
                onPreviewLook = viewModel::previewAiLookProposal,
                onAdoptLook = viewModel::adoptAiLookProposal,
                onToggleFaceRetouch = viewModel::toggleAiFaceRetouch,
                onToggleBatchItem = viewModel::toggleAiBatchProposalItem,
                onConfirmBatchPlan = viewModel::confirmAiBatchProposal,
                onRevertBatchCommit = viewModel::revertAiBatchCommit,
                onConfirmExportProposal = viewModel::confirmAiExportProposal,
                onConfirmExport = { viewModel.exportCurrentPhoto() },
                onToggleClipPhoto = viewModel::toggleAiClipPhoto,
                onClipAllPhotos = viewModel::clipAllVisiblePhotos,
                onToggleStyleRefPhoto = viewModel::toggleAiStyleRefPhoto,
                onSetAgentMode = viewModel::setChatAgentMode,
                onToggleDeepThinking = viewModel::toggleChatDeepThinking,
                onToggleLockDomain = viewModel::toggleChatLockDomain,
                onSaveProjectMemory = viewModel::saveChatProjectMemory,
                onToggleManualWidget = viewModel::toggleManualWidget,
                onCancelJob = viewModel::cancelBackgroundJob,
                onUpdateAiConfig = viewModel::updateAiConfig,
                onTestAiConnection = viewModel::testAiConnection,
                onDismiss = { showEditorChatSheet = false },
                modifier = Modifier.align(Alignment.BottomCenter)
            )
        }

        if (showAiOptimizeSheet && isEditorOpen) {
            com.lx3.mfilm.ui.components.AiOptimizeBottomSheet(
                isConfigured = aiConfig.isConfigured,
                filmStocks = filmStocks,
                onRunOptimize = { hint -> viewModel.runAiOptimizeActive(hint) },
                onApplyPlan = { plan -> viewModel.applyAiOptimizePlan(plan) },
                onOpenSettings = {
                    viewModel.closeEditor()
                    viewModel.selectTab(MainTab.PROFILE)
                },
                onDismiss = { showAiOptimizeSheet = false }
            )
        }

        if (showAiCommandSheet) {
            val filtered = photos.filter { triageFilter.matches(catalogEntries[com.lx3.mfilm.settings.photoCatalogKey(it)]) }
            val targetList = if (batchSelectedIds.isNotEmpty()) photos.filter { it.id in batchSelectedIds } else filtered
            com.lx3.mfilm.ui.components.AiCommandBottomSheet(
                isConfigured = aiConfig.isConfigured,
                photoCount = targetList.size,
                onPlanCommand = { cmd, progress -> viewModel.planSpokenBatchCommand(cmd, targetList, onProgress = progress) },
                onCommitPlan = { prev -> viewModel.commitBatchPlanPreview(prev) },
                onOpenSettings = { viewModel.selectTab(MainTab.PROFILE) },
                onDismiss = { showAiCommandSheet = false }
            )
        }

        // Batch Export Bottom Sheet
        if (showBatchExportSheet) {
            val filtered = photos.filter { triageFilter.matches(catalogEntries[com.lx3.mfilm.settings.photoCatalogKey(it)]) }
            val targetList = if (batchSelectedIds.isNotEmpty()) photos.filter { it.id in batchSelectedIds } else filtered
            val hasOwn = targetList.any { catalogEntries[com.lx3.mfilm.settings.photoCatalogKey(it)]?.settings != null }
            BatchExportBottomSheet(
                recipes = savedRecipes,
                onRecipe = viewModel::chooseBatchRecipe,
                onRename = viewModel::renameRecipe,
                photoCount = targetList.size,
                filmStocks = filmStocks,
                preferences = preferences,
                samplePhoto = batchSamplePhoto,
                previewBitmap = batchPreviewBitmap,
                isLoadingPreview = isLoadingBatchPreview,
                initialFilmIndex = editorState.settings.filmIndex,
                initialPaper = editorState.settings.printPaper,
                onPickRandomSample = { f, p, d -> viewModel.pickRandomBatchSample(f, p, d) },
                onRenderSample = { f, p, d -> viewModel.renderBatchSamplePreview(f, p, d) },
                onToggleFavoriteFilm = { viewModel.toggleFavoriteFilm(it) },
                onToggleFavoritePaper = { viewModel.toggleFavoritePaper(it) },
                hasSavedPhotoSettings = hasOwn,
                onConfirmExport = { f, p, d, folder, own, byStar ->
                    viewModel.exportBatchWithFilm(
                        f, p, d,
                        subFolder = folder,
                        useOwnSettings = own,
                        groupByStarFolder = byStar
                    )
                },
                onDismiss = { viewModel.closeBatchExportSheet() }
            )
        }

        // Material 3 SnackbarHost with Darkroom styling
        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = 52.dp, start = 20.dp, end = 20.dp)
        ) { data ->
            Snackbar(
                snackbarData = data,
                containerColor = Color(0xEC1C1B19),
                contentColor = DarkroomColors.TextPrimary,
                actionColor = DarkroomColors.AmberAccent,
                shape = RoundedCornerShape(22.dp)
            )
        }

        // Refined Optical Aperture Launch Splash Overlay
        if (showSplash) {
            DarkroomSplashOverlay(onFinished = { showSplash = false })
        }
    }
    }
}

@Composable
private fun CcdFilmBottomBar(
    activeTab: MainTab,
    onSelectTab: (MainTab) -> Unit
) {
    Surface(
        color = DarkroomColors.BgSurface,
        border = BorderStroke(0.5.dp, DarkroomColors.BorderHairline),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .height(60.dp)
                .padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            MainTab.entries.forEach { tab ->
                val selected = tab == activeTab
                val icon = when (tab) {
                    MainTab.CAMERA -> if (selected) Icons.Filled.CameraAlt else Icons.Outlined.CameraAlt
                    MainTab.VIDEO -> if (selected) Icons.Filled.Movie else Icons.Outlined.Movie
                    MainTab.CHAT -> if (selected) Icons.Filled.AutoAwesome else Icons.Outlined.AutoAwesome
                    MainTab.FRAMES -> if (selected) Icons.Filled.CropOriginal else Icons.Outlined.CropOriginal
                    MainTab.PROFILE -> if (selected) Icons.Filled.Person else Icons.Outlined.Person
                }
                val tint = if (selected) DarkroomColors.AmberAccent else DarkroomColors.TextMuted

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clickable { onSelectTab(tab) }
                        .padding(vertical = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = tab.label,
                        tint = tint,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = tab.label,
                        color = tint,
                        fontSize = 11.sp,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                    )
                }
            }
        }
    }
}
