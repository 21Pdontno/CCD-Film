package com.lx3.mfilm.ui

import android.content.Intent
import androidx.activity.compose.BackHandler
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
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.CropOriginal
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.CropOriginal
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material3.Icon
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lx3.mfilm.model.MainTab
import com.lx3.mfilm.ui.components.DarkroomSplashOverlay
import com.lx3.mfilm.ui.screens.BatchExportBottomSheet
import com.lx3.mfilm.ui.screens.CameraTabScreen
import com.lx3.mfilm.ui.screens.EditorScreen
import com.lx3.mfilm.ui.screens.FramesTabScreen
import com.lx3.mfilm.ui.screens.ProfileTabScreen
import com.lx3.mfilm.ui.theme.DarkroomColors
import kotlinx.coroutines.delay

@Composable
fun DarkroomApp(
    viewModel: MainViewModel,
    onPickLocalPhoto: () -> Unit,
    onPickFramePhoto: () -> Unit,
    onPickCameraFolder: () -> Unit,
    onImportCubeLut: () -> Unit
) {
    val activeTab by viewModel.activeTab.collectAsState()
    val connectionState by viewModel.connectionState.collectAsState()
    val photos by viewModel.usbPhotos.collectAsState()
    val thumbnails by viewModel.thumbnails.collectAsState()
    val filmStocks by viewModel.filmStocks.collectAsState()
    val editorState by viewModel.editorState.collectAsState()
    val frameStudio by viewModel.frameStudio.collectAsState()
    val filmPreviewThumbs by viewModel.filmPreviewThumbs.collectAsState()
    val batchSelectedIds by viewModel.batchSelectedIds.collectAsState()
    androidx.compose.runtime.LaunchedEffect(photos.firstOrNull()?.scanGeneration) {
        viewModel.clearBatchSelection()
    }
    val batchProgress by viewModel.batchProgress.collectAsState()
    val preferences by viewModel.preferences.collectAsState()
    val cacheSizeBytes by viewModel.cacheSizeBytes.collectAsState()
    val showBatchExportSheet by viewModel.showBatchExportSheet.collectAsState()
    val batchSamplePhoto by viewModel.batchSamplePhoto.collectAsState()
    val batchPreviewBitmap by viewModel.batchPreviewBitmap.collectAsState()
    val isLoadingBatchPreview by viewModel.isLoadingBatchPreview.collectAsState()
    val lastExportedUri by viewModel.lastExportedUri.collectAsState()

    val context = LocalContext.current
    var showSplash by remember { mutableStateOf(true) }
    val isEditorOpen = editorState.activePhoto != null

    // Hierarchical BackHandler for Android full-screen gesture navigation:
    // 1. Batch export sheet -> dismiss
    // 2. Editor immersive mode -> reveal controls
    // 3. Editor open -> return to Camera tab
    // 4. Multi-select active -> clear selection
    // 5. Non-Camera tab (FRAMES / PROFILE) -> return to Camera tab
    BackHandler(
        enabled = showBatchExportSheet ||
            isEditorOpen ||
            batchSelectedIds.isNotEmpty() ||
            activeTab != MainTab.CAMERA
    ) {
        when {
            showBatchExportSheet -> viewModel.closeBatchExportSheet()
            isEditorOpen && editorState.isImmersiveMode -> viewModel.toggleImmersiveMode()
            isEditorOpen -> viewModel.closeEditor()
            batchSelectedIds.isNotEmpty() -> viewModel.clearBatchSelection()
            activeTab != MainTab.CAMERA -> viewModel.selectTab(MainTab.CAMERA)
        }
    }

    // Auto-clear toast after 3.2 seconds (longer when "查看" action is present)
    LaunchedEffect(editorState.statusToast) {
        if (editorState.statusToast != null) {
            delay(if (lastExportedUri != null) 3400 else 2500)
            viewModel.clearToast()
        }
    }

    Box(modifier = Modifier.fillMaxSize().background(DarkroomColors.BgGround)) {
        if (isEditorOpen) {
            EditorScreen(
                state = editorState,
                filmStocks = filmStocks,
                filmPreviewThumbs = filmPreviewThumbs,
                preferences = preferences,
                onBack = { viewModel.closeEditor() },
                onNavigatePhoto = { delta -> viewModel.navigatePhoto(delta) },
                onSelectCategory = { cat -> viewModel.selectCategory(cat) },
                onSelectFilm = { idx -> viewModel.selectFilm(idx) },
                onToggleFavoriteFilm = { key -> viewModel.toggleFavoriteFilm(key) },
                onToggleFavoritePaper = { paper -> viewModel.toggleFavoritePaper(paper) },
                onSetPanelMode = { mode -> viewModel.setPanelMode(mode) },
                onToggleImmersive = { viewModel.toggleImmersiveMode() },
                onUpdateSettings = { transform -> viewModel.updateSettings(transform) },
                onReset = { viewModel.resetAdjustments() },
                onCompareOriginal = { cmp -> viewModel.setCompareOriginal(cmp) },
                onSaveRecipe=viewModel::saveRecipe,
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
                                onRequestThumb = { viewModel.requestThumbnail(it) },
                                onOpenPhoto = { viewModel.openCameraPhoto(it) },
                                onToggleBatchSelect = { viewModel.toggleBatchSelect(it) },
                                onSelectAllBatch = { viewModel.selectAllBatch() },
                                onClearBatchSelection = { viewModel.clearBatchSelection() },
                                onDeletePhotos=viewModel::deleteSelected,
                                onOpenBatchExport = { viewModel.openBatchExportSheet() },
                                onPickCameraFolder = onPickCameraFolder,
                                onPickLocalPhoto = onPickLocalPhoto,
                                onRefreshUsb = { viewModel.scanUsbCamera() }
                            )
                        }
                        MainTab.FRAMES -> {
                            FramesTabScreen(
                                state = frameStudio,
                                cameraPhotos = photos,
                                thumbnails = thumbnails,
                                onRequestThumb = { viewModel.requestThumbnail(it) },
                                onSelectCameraPhoto = { viewModel.loadFrameSourceFromCamera(it) },
                                onPickLocalPhotoForFrame = onPickFramePhoto,
                                onSelectStyle = { viewModel.setFrameStudioStyle(it) },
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
                                cacheSizeBytes = cacheSizeBytes,
                                onToggleFavoriteFilm = { viewModel.toggleFavoriteFilm(it) },
                                onToggleFavoritePaper = { viewModel.toggleFavoritePaper(it) },
                                onImportCubeLut = onImportCubeLut,
                                onUpdatePreferences = { viewModel.updatePreferences(it) },
                                onClearCache = { viewModel.clearLocalCache() }
                            )
                        }
                    }
                }
            }
        }

        // Batch Export Bottom Sheet
        if (showBatchExportSheet) {
            val exportCount = if (batchSelectedIds.isNotEmpty()) batchSelectedIds.size else photos.size
            BatchExportBottomSheet(
                recipes=viewModel.recipes.collectAsState().value,
                onRecipe=viewModel::chooseBatchRecipe,onRename=viewModel::renameRecipe,
                photoCount = exportCount,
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
                onConfirmExport = { f, p, d, folder -> viewModel.exportBatchWithFilm(f, p, d, subFolder = folder) },
                onDismiss = { viewModel.closeBatchExportSheet() }
            )
        }

        // Subtle Floating Toast Banner with optional 1-Tap "查看" Gallery shortcut
        editorState.statusToast?.let { toast ->
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = Color(0xEC1C1B19),
                border = BorderStroke(1.dp, DarkroomColors.BorderHairline),
                shadowElevation = 8.dp,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .padding(top = 56.dp, start = 24.dp, end = 24.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = toast,
                        color = DarkroomColors.TextPrimary,
                        fontSize = 12.sp
                    )
                    if (lastExportedUri != null) {
                        Spacer(Modifier.width(12.dp))
                        Text(
                            text = "查看",
                            color = DarkroomColors.AmberAccent,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.clickable {
                                val uri = lastExportedUri
                                if (uri != null) {
                                    runCatching {
                                        val intent = Intent(Intent.ACTION_VIEW).apply {
                                            setDataAndType(uri, "image/jpeg")
                                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                        }
                                        context.startActivity(intent)
                                    }
                                }
                                viewModel.clearToast()
                            }
                        )
                    }
                }
            }
        }

        // Refined Optical Aperture Launch Splash Overlay
        if (showSplash) {
            DarkroomSplashOverlay(onFinished = { showSplash = false })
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
