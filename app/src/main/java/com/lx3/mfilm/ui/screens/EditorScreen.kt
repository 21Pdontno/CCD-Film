package com.lx3.mfilm.ui.screens

import com.lx3.mfilm.platform.*
import com.lx3.mfilm.model.LiquifyStroke
import com.lx3.mfilm.model.PhotoAdjustments
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.Redo
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.RestoreFromTrash
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.ViewCarousel
import androidx.compose.material.icons.outlined.Compare
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lx3.mfilm.model.AppPreferences
import com.lx3.mfilm.settings.FilmRecipe
import kotlinx.coroutines.launch
import com.lx3.mfilm.model.BwColorFilter
import com.lx3.mfilm.model.CcdBrandFilters
import com.lx3.mfilm.model.DevelopSettings
import com.lx3.mfilm.model.FilmCategory
import com.lx3.mfilm.model.FilmFrameStyle
import com.lx3.mfilm.model.FilmSceneTags
import com.lx3.mfilm.model.FilmStock
import com.lx3.mfilm.model.HslBand
import com.lx3.mfilm.model.LightLeakStyle
import com.lx3.mfilm.model.PrintPaperProfile
import com.lx3.mfilm.ui.EditorPanelMode
import com.lx3.mfilm.ui.EditorUiState
import com.lx3.mfilm.ui.components.SkeuomorphicFilmWheel
import com.lx3.mfilm.ui.components.springBounceClick
import com.lx3.mfilm.ui.theme.DarkroomColors
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
fun EditorScreen(
    state: EditorUiState,
    filmStocks: List<FilmStock>,
    filmPreviewThumbs: Map<Int, Bitmap>,
    preferences: AppPreferences,
    recipes: List<FilmRecipe> = emptyList(),
    hasCopiedSettings: Boolean = false,
    activeRating: Int = 0,
    activeExcluded: Boolean = false,
    onBack: () -> Unit,
    onNavigatePhoto: (Int) -> Unit,
    onSelectCategory: (FilmCategory) -> Unit,
    onSelectSceneTag: (String?) -> Unit,
    onToggleMatrixMode: () -> Unit,
    onSelectFilm: (Int) -> Unit,
    onToggleFavoriteFilm: (String) -> Unit,
    onToggleFavoritePaper: (PrintPaperProfile) -> Unit,
    onSetPanelMode: (EditorPanelMode) -> Unit,
    onToggleImmersive: () -> Unit,
    onUpdateSettings: ((DevelopSettings) -> DevelopSettings) -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onReset: () -> Unit,
    onCompareOriginal: (Boolean) -> Unit,
    onEmbeddedPreview: () -> Unit,
    onSaveRecipe: suspend (String) -> String?,
    onApplyRecipe: (FilmRecipe) -> Unit = {},
    onRenameRecipe: suspend (String, String) -> String? = { _, _ -> null },
    onDeleteRecipe: (String) -> Unit = {},
    onCopySettings: () -> Unit = {},
    onPasteSettings: () -> Unit = {},
    onShareRecipe: (FilmRecipe) -> Unit = {},
    onGetRecipeShareCode: (FilmRecipe) -> String = { "" },
    onImportRecipeText: suspend (String) -> String? = { null },
    onImportRecipeFile: () -> Unit = {},
    onSetRating: (Int) -> Unit = {},
    onToggleExcluded: () -> Unit = {},
    onOpenAiOptimize: () -> Unit = {},
    onOpenAiChat: () -> Unit = {},
    aiPulseLabel: String? = null,
    aiIsWorking: Boolean = false,
    aiActiveDomains: Set<String> = emptySet(),
    onApplyCameraRescue: () -> Unit = {},
    onExportExposureStrip: () -> Unit = {},
    onExportFilmStrip: () -> Unit = {},
    onExportRecipeCard: (FilmRecipe) -> Unit = {},
    onRecommendLocalFilms: suspend () -> Result<List<com.lx3.mfilm.ai.PhotoAnalyzer.LocalFilmRecommendation>> = { Result.success(emptyList()) },
    onExport: () -> Unit
) {
    var naming by remember { mutableStateOf(false) }
    var showRecipeSheet by remember { mutableStateOf(false) }
    var showFilmQuickMenu by remember { mutableStateOf(false) }
    var showImportDialog by remember { mutableStateOf(false) }
    var renamingRecipe by remember { mutableStateOf<FilmRecipe?>(null) }
    var localRecs by remember { mutableStateOf<List<com.lx3.mfilm.ai.PhotoAnalyzer.LocalFilmRecommendation>?>(null) }
    val editorScope = rememberCoroutineScope()
    localRecs?.let { recs ->
        AlertDialog(
            onDismissRequest = { localRecs = null },
            title = { Text("本地智能配卷推荐（离线零费用）") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    recs.forEach { rec ->
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = DarkroomColors.BgRaised,
                            border = BorderStroke(0.8.dp, DarkroomColors.AmberAccent.copy(alpha = 0.45f)),
                            modifier = Modifier.fillMaxWidth().clickable {
                                onUpdateSettings { cur ->
                                    cur.copy(
                                        filmIndex = rec.stock.index,
                                        exposureEv = (cur.exposureEv + rec.suggestedEv).coerceIn(-4f, 4f),
                                        warmth = (cur.warmth + rec.suggestedWarmth).coerceIn(-1f, 1f)
                                    )
                                }
                                localRecs = null
                            }
                        ) {
                            Column(Modifier.padding(10.dp)) {
                                Text(rec.stock.displayName, color = DarkroomColors.AmberAccent, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                Text(rec.reason, color = DarkroomColors.TextSecondary, fontSize = 11.sp)
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { localRecs = null }) { Text("关闭") } }
        )
    }
    if (naming) RecipeNameDialog("保存为配方", "", onSaveRecipe) { naming = false }
    renamingRecipe?.let { r ->
        RecipeNameDialog("重命名配方", r.name, { onRenameRecipe(r.id, it) }) { renamingRecipe = null }
    }
    if (showImportDialog) {
        RecipeImportDialog(
            onImportText = onImportRecipeText,
            onPickFile = {
                showImportDialog = false
                onImportRecipeFile()
            },
            onDismiss = { showImportDialog = false }
        )
    }
    val activeStock = filmStocks.firstOrNull { it.index == state.settings.filmIndex } ?: filmStocks.first()
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    var zoomScale by remember(state.activePhoto?.id) { mutableFloatStateOf(1f) }
    var panX by remember(state.activePhoto?.id) { mutableFloatStateOf(0f) }
    var panY by remember(state.activePhoto?.id) { mutableFloatStateOf(0f) }
    var swipeDragX by remember(state.activePhoto?.id) { mutableFloatStateOf(0f) }
    var dockHeightDp by remember { mutableStateOf(336.dp) }
    var section by remember { mutableStateOf("影调") }
    var liquifyActive by remember(state.activePhoto?.id) { mutableStateOf(false) }
    var liquifyRadius by remember { mutableFloatStateOf(0.12f) }
    var liquifyStrength by remember { mutableFloatStateOf(0.65f) }
    var liquifyDragStart by remember { mutableStateOf<Offset?>(null) }
    var liquifyDragCur by remember { mutableStateOf<Offset?>(null) }
    val framed = state.settings.frameStyle != FilmFrameStyle.NONE
    val composingCrop = state.panelMode == EditorPanelMode.ADJUST && section == "构图"
    val inLiquifyMode = liquifyActive && state.panelMode == EditorPanelMode.ADJUST && section == "人像" && !state.isImmersiveMode
    val showWaistAnchor = state.panelMode == EditorPanelMode.ADJUST && section == "人像" && state.settings.adjustments.waist > 0.005f && !state.isImmersiveMode
    val showFaceOverlay = state.panelMode == EditorPanelMode.ADJUST && section == "人像" && state.face != null && !state.isImmersiveMode && !inLiquifyMode
    val swipeThresholdPx = with(density) { 56.dp.toPx() }
    androidx.compose.runtime.LaunchedEffect(composingCrop, inLiquifyMode) { if (composingCrop || inLiquifyMode) { zoomScale=1f; panX=0f; panY=0f } }
    val animatedSwipeX by animateFloatAsState(
        targetValue = swipeDragX,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "swipe_drag_x"
    )

    androidx.compose.runtime.CompositionLocalProvider(LocalAiGlowDomains provides aiActiveDomains) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF070706))
    ) {
        // 1. Center Interactive Canvas:
        //    Unified multi-touch & single-finger gesture handler:
        //    - 2 fingers: smooth pinch-zoom & pan
        //    - 1 finger when zoomed: pan around detail
        //    - 1 finger when unzoomed: rubber-band horizontal swipe to next/prev photo!
        Box(
            modifier = Modifier
                .fillMaxSize()
                .wheelZoom { factor ->
                    if(composingCrop) onUpdateSettings { settings ->
                        val a=settings.adjustments
                        settings.copy(adjustments=if(framed) a.copy(frameZoom=(a.frameZoom*factor).coerceIn(1f,2.5f))
                            else a.copy(zoom=(a.zoom*factor).coerceIn(1f,3f)))
                    } else {
                        zoomScale=(zoomScale*factor).coerceIn(1f,4f)
                        if(zoomScale==1f) { panX=0f; panY=0f }
                    }
                }
                .pointerInput(state.activePhoto?.id, state.activePhotoIndex, state.totalCameraPhotos, composingCrop, framed, inLiquifyMode) {
                    if (inLiquifyMode) return@pointerInput
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val downTime = down.uptimeMillis
                        val nx = down.position.x / size.width.coerceAtLeast(1)
                        val ny = down.position.y / size.height.coerceAtLeast(1)
                        val isCenterDown = nx in 0.15f..0.85f && ny in 0.15f..0.85f
                        var dragAccumX = 0f
                        var totalMove = 0f
                        var didMultiTouch = false
                        var isFramePanning = false
                        do {
                            val event = awaitPointerEvent()
                            val pressedCount = event.changes.count { it.pressed }
                            if (composingCrop && pressedCount > 0) {
                                val pan=event.calculatePan()
                                val zoom=event.calculateZoom()
                                if (pan.x!=0f || pan.y!=0f || zoom!=1f) {
                                    val dx=2*pan.x/size.width.coerceAtLeast(1)
                                    val dy=2*pan.y/size.height.coerceAtLeast(1)
                                    onUpdateSettings { settings ->
                                        val a=settings.adjustments
                                        settings.copy(adjustments=if(framed) a.copy(frameX=(a.frameX+dx).coerceIn(-1f,1f),frameY=(a.frameY+dy).coerceIn(-1f,1f),frameZoom=(a.frameZoom*zoom).coerceIn(1f,2.5f))
                                            else a.copy(x=(a.x+dx).coerceIn(-1f,1f), y=(a.y+dy).coerceIn(-1f,1f),zoom=(a.zoom*zoom).coerceIn(1f,3f)))
                                    }
                                    event.changes.forEach { it.consume() }
                                }
                            } else if (pressedCount >= 2) {
                                didMultiTouch = true
                                isFramePanning = false
                                val zoomChange = event.calculateZoom()
                                val panChange = event.calculatePan()
                                val nextScale = (zoomScale * zoomChange).coerceIn(1f, 4f)
                                zoomScale = nextScale
                                if (nextScale > 1.02f) {
                                    val maxPanX = size.width * (nextScale - 1f) * 0.5f
                                    val maxPanY = size.height * (nextScale - 1f) * 0.5f
                                    panX = (panX + panChange.x).coerceIn(-maxPanX, maxPanX)
                                    panY = (panY + panChange.y).coerceIn(-maxPanY, maxPanY)
                                } else {
                                    panX = 0f; panY = 0f
                                }
                                swipeDragX = 0f
                                event.changes.forEach { it.consume() }
                            } else if (pressedCount == 1 && !didMultiTouch) {
                                val change = event.changes.firstOrNull { it.pressed }
                                val panChange = event.calculatePan()
                                val stepDist = kotlin.math.hypot(panChange.x, panChange.y)
                                if (framed && isCenterDown && zoomScale <= 1.02f && !isFramePanning && change != null) {
                                    val heldMs = change.uptimeMillis - downTime
                                    if (totalMove < viewConfiguration.touchSlop && heldMs >= viewConfiguration.longPressTimeoutMillis) {
                                        isFramePanning = true
                                        swipeDragX = 0f
                                        dragAccumX = 0f
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    }
                                }
                                totalMove += stepDist
                                if (isFramePanning) {
                                    val dx = 2f * panChange.x / size.width.coerceAtLeast(1)
                                    val dy = 2f * panChange.y / size.height.coerceAtLeast(1)
                                    if (dx != 0f || dy != 0f) {
                                        onUpdateSettings { settings ->
                                            val a = settings.adjustments
                                            settings.copy(
                                                adjustments = a.copy(
                                                    frameX = (a.frameX + dx).coerceIn(-1f, 1f),
                                                    frameY = (a.frameY + dy).coerceIn(-1f, 1f)
                                                )
                                            )
                                        }
                                    }
                                    event.changes.forEach { it.consume() }
                                } else if (zoomScale > 1.02f) {
                                    val maxPanX = size.width * (zoomScale - 1f) * 0.5f
                                    val maxPanY = size.height * (zoomScale - 1f) * 0.5f
                                    panX = (panX + panChange.x).coerceIn(-maxPanX, maxPanX)
                                    panY = (panY + panChange.y).coerceIn(-maxPanY, maxPanY)
                                    event.changes.forEach { it.consume() }
                                } else if (state.totalCameraPhotos > 1 && abs(panChange.x) > abs(panChange.y) * 0.7f) {
                                    dragAccumX += panChange.x
                                    val atStart = state.activePhotoIndex <= 0 && dragAccumX > 0f
                                    val atEnd = state.activePhotoIndex >= state.totalCameraPhotos - 1 && dragAccumX < 0f
                                    swipeDragX = if (atStart || atEnd) dragAccumX * 0.25f else dragAccumX.coerceIn(-240f, 240f)
                                    if (abs(dragAccumX) > 12f) {
                                        event.changes.forEach { it.consume() }
                                    }
                                }
                            }
                        } while (event.changes.any { it.pressed })

                        if (!didMultiTouch && !isFramePanning && zoomScale <= 1.02f && state.totalCameraPhotos > 1) {
                            if (dragAccumX < -swipeThresholdPx && state.activePhotoIndex < state.totalCameraPhotos - 1) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onNavigatePhoto(1)
                            } else if (dragAccumX > swipeThresholdPx && state.activePhotoIndex > 0) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onNavigatePhoto(-1)
                            }
                        }
                        swipeDragX = 0f
                    }
                }
                .pointerInput(state.activePhoto?.id, composingCrop, inLiquifyMode) {
                    if (inLiquifyMode) return@pointerInput
                    detectTapGestures(
                        onTap = { onToggleImmersive() },
                        onDoubleTap = {
                            if (composingCrop) return@detectTapGestures
                            if (zoomScale > 1.05f) {
                                zoomScale = 1f; panX = 0f; panY = 0f
                            } else {
                                zoomScale = 2.2f
                            }
                        }
                    )
                },
            contentAlignment = Alignment.Center
        ) {
            if (state.previewBitmap != null) {
                val bmp = state.previewBitmap
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(
                            top = if (state.isImmersiveMode) 0.dp else 78.dp,
                            bottom = if (state.isImmersiveMode) 0.dp else dockHeightDp + 6.dp
                        )
                        .graphicsLayer(
                            scaleX = zoomScale,
                            scaleY = zoomScale,
                            translationX = panX + animatedSwipeX,
                            translationY = panY
                        )
                ) {
                    Image(
                        bitmap = bmp.displayImage(),
                        contentDescription = "暗房预览",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize()
                    )
                    if (inLiquifyMode || showWaistAnchor || showFaceOverlay) {
                        val allFaces = state.face?.allFaces().orEmpty()
                        val skippedFaces = state.settings.adjustments.safeSkippedFaceIndices
                        Canvas(
                            modifier = Modifier
                                .fillMaxSize()
                                .then(
                                    if (inLiquifyMode) {
                                        Modifier.pointerInput(bmp.width, bmp.height, liquifyRadius, liquifyStrength) {
                                            val boxW = size.width.toFloat().coerceAtLeast(1f)
                                            val boxH = size.height.toFloat().coerceAtLeast(1f)
                                            val scale = minOf(boxW / bmp.width, boxH / bmp.height)
                                            val imgW = bmp.width * scale
                                            val imgH = bmp.height * scale
                                            val offX = (boxW - imgW) * 0.5f
                                            val offY = (boxH - imgH) * 0.5f
                                            detectDragGestures(
                                                onDragStart = { pos ->
                                                    liquifyDragStart = pos
                                                    liquifyDragCur = pos
                                                },
                                                onDrag = { change, _ ->
                                                    change.consume()
                                                    liquifyDragCur = change.position
                                                },
                                                onDragCancel = {
                                                    liquifyDragStart = null
                                                    liquifyDragCur = null
                                                },
                                                onDragEnd = {
                                                    val s0 = liquifyDragStart
                                                    val s1 = liquifyDragCur
                                                    liquifyDragStart = null
                                                    liquifyDragCur = null
                                                    if (s0 != null && s1 != null && imgW > 1f && imgH > 1f) {
                                                        val nx0 = ((s0.x - offX) / imgW).coerceIn(0f, 1f)
                                                        val ny0 = ((s0.y - offY) / imgH).coerceIn(0f, 1f)
                                                        val nx1 = ((s1.x - offX) / imgW).coerceIn(0f, 1f)
                                                        val ny1 = ((s1.y - offY) / imgH).coerceIn(0f, 1f)
                                                        if (kotlin.math.hypot(nx1 - nx0, ny1 - ny0) > 0.004f) {
                                                            onUpdateSettings { cur ->
                                                                val next = (cur.adjustments.safeLiquifyStrokes + LiquifyStroke(nx0, ny0, nx1, ny1, liquifyRadius, liquifyStrength)).takeLast(64)
                                                                cur.copy(adjustments = cur.adjustments.copy(liquifyStrokes = next))
                                                            }
                                                        }
                                                    }
                                                }
                                            )
                                        }
                                    } else if (showFaceOverlay && allFaces.size >= 1) {
                                        Modifier.pointerInput(bmp.width, bmp.height, allFaces, skippedFaces) {
                                            val boxW = size.width.toFloat().coerceAtLeast(1f)
                                            val boxH = size.height.toFloat().coerceAtLeast(1f)
                                            val scale = minOf(boxW / bmp.width, boxH / bmp.height)
                                            val imgW = bmp.width * scale
                                            val imgH = bmp.height * scale
                                            val offX = (boxW - imgW) * 0.5f
                                            val offY = (boxH - imgH) * 0.5f
                                            detectTapGestures { tap ->
                                                val hitIdx = allFaces.indexOfFirst { f ->
                                                    val cx = offX + f.x * imgW
                                                    val cy = offY + (f.y + f.eyeSpan * 0.35f) * imgH
                                                    val hw = maxOf(f.eyeSpan * imgW * 1.15f, 26f)
                                                    val hh = maxOf(f.eyeSpan * imgW * 1.45f, 32f)
                                                    tap.x in (cx - hw)..(cx + hw) && tap.y in (cy - hh)..(cy + hh)
                                                }
                                                if (hitIdx >= 0) {
                                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                    onUpdateSettings { cur ->
                                                        val curSkip = cur.adjustments.safeSkippedFaceIndices
                                                        val next = if (hitIdx in curSkip) curSkip - hitIdx else curSkip + hitIdx
                                                        cur.copy(adjustments = cur.adjustments.copy(skippedFaceIndices = next))
                                                    }
                                                }
                                            }
                                        }
                                    } else Modifier
                                )
                        ) {
                            val boxW = size.width.coerceAtLeast(1f)
                            val boxH = size.height.coerceAtLeast(1f)
                            val scale = minOf(boxW / bmp.width, boxH / bmp.height)
                            val imgW = bmp.width * scale
                            val imgH = bmp.height * scale
                            val offX = (boxW - imgW) * 0.5f
                            val offY = (boxH - imgH) * 0.5f
                            if (showFaceOverlay) {
                                allFaces.forEachIndexed { idx, f ->
                                    val isSkipped = idx in skippedFaces
                                    val cx = offX + f.x * imgW
                                    val cy = offY + (f.y + f.eyeSpan * 0.32f) * imgH
                                    val hw = maxOf(f.eyeSpan * imgW * 1.05f, 18f)
                                    val hh = maxOf(f.eyeSpan * imgW * 1.32f, 22f)
                                    val stroke = if (isSkipped) {
                                        Stroke(2.2f, pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(8f, 6f)))
                                    } else Stroke(2.6f)
                                    drawRoundRect(
                                        color = if (isSkipped) Color.White.copy(alpha = 0.72f) else Color(0xFF35C47C),
                                        topLeft = Offset(cx - hw, cy - hh),
                                        size = androidx.compose.ui.geometry.Size(hw * 2f, hh * 2f),
                                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(10f, 10f),
                                        style = stroke
                                    )
                                }
                            }
                            if (showWaistAnchor) {
                                val wx = offX + state.settings.adjustments.waistX * imgW
                                val wy = offY + state.settings.adjustments.waistY * imgH
                                val r = minOf(imgW, imgH) * 0.06f
                                drawCircle(DarkroomColors.AmberAccent.copy(alpha = 0.85f), r, Offset(wx, wy), style = Stroke(2f))
                                drawLine(DarkroomColors.AmberAccent, Offset(wx - r * 1.4f, wy), Offset(wx + r * 1.4f, wy), strokeWidth = 1.5f)
                                drawLine(DarkroomColors.AmberAccent, Offset(wx, wy - r * 1.4f), Offset(wx, wy + r * 1.4f), strokeWidth = 1.5f)
                            }
                            val ds = liquifyDragStart
                            val dc = liquifyDragCur
                            if (inLiquifyMode && ds != null && dc != null) {
                                val rPx = liquifyRadius * minOf(imgW, imgH)
                                drawCircle(DarkroomColors.AmberAccent.copy(alpha = 0.85f), rPx, dc, style = Stroke(2.2f))
                                drawLine(DarkroomColors.AmberAccent, ds, dc, strokeWidth = 2.5f)
                                drawCircle(DarkroomColors.AmberAccent, 5f, dc)
                            }
                        }
                    }
                }
            }
            if (!state.isLoadingPhoto && state.previewBitmap==null && state.activePhoto?.hasRaw==true) {
                Column(horizontalAlignment=Alignment.CenterHorizontally,modifier=Modifier.padding(bottom=130.dp)) {
                    Text("无法显影这张 RAW", color=DarkroomColors.TextPrimary,fontSize=15.sp)
                    Text("可尝试内嵌 JPEG，导出尺寸取决于机内预览。",color=DarkroomColors.TextSecondary,fontSize=12.sp)
                    androidx.compose.material3.TextButton(onClick=onEmbeddedPreview) {
                        Text("尝试内嵌 JPEG",color=DarkroomColors.AmberAccent)
                    }
                }
            }
            if (state.isLoadingPhoto) {
                CircularProgressIndicator(
                    color = DarkroomColors.AmberAccent,
                    strokeWidth = 2.dp,
                    modifier = Modifier.size(30.dp)
                )
            }
            if (!aiPulseLabel.isNullOrBlank()) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = Color(0xCC101012),
                    border = BorderStroke(0.8.dp, if (aiIsWorking) Color(0xFFE5392E) else Color(0xFF52C48A)),
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .statusBarsPadding()
                        .padding(top = 62.dp, start = 14.dp)
                        .clickable { onOpenAiChat() }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (aiIsWorking) {
                            CircularProgressIndicator(color = Color(0xFFE5392E), strokeWidth = 1.6.dp, modifier = Modifier.size(11.dp))
                        } else {
                            Box(Modifier.size(7.dp).clip(CircleShape).background(Color(0xFF52C48A)))
                        }
                        Text(aiPulseLabel, color = Color(0xFFF5F4F0), fontSize = 11.sp, fontWeight = FontWeight.Medium)
                    }
                }
            }
            if (state.isComparingOriginal) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = Color.Black.copy(alpha = 0.72f),
                    border = BorderStroke(0.6.dp, DarkroomColors.AmberAccent.copy(alpha = 0.45f)),
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .statusBarsPadding()
                        .padding(top = 62.dp)
                ) {
                    Text(
                        text = "原图",
                        color = DarkroomColors.AmberAccent,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 5.dp)
                    )
                }
            }
        }

        // 2. Top Toolbar (Clean: Back, Photo Name + Camera Meta, Film Frame Counter, Save)
        AnimatedVisibility(
            visible = !state.isImmersiveMode,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.TopCenter)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xD90B0B0A))
                    .statusBarsPadding()
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack, modifier = Modifier.size(44.dp)) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                        contentDescription = "返回",
                        tint = DarkroomColors.TextPrimary
                    )
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = state.activePhoto?.baseName ?: "",
                        color = DarkroomColors.TextPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val metaLine = buildString {
                        if (state.cameraModelLabel.isNotBlank()) append(state.cameraModelLabel)
                        if (state.embeddedPreview) append("内嵌 JPEG")
                        if (state.isRawPipeline) {
                            if (isNotEmpty()) append(" · ")
                            append("RAW")
                        }
                        if (state.sourceDimensions.isNotBlank()) {
                            if (isNotEmpty()) append(" · ")
                            append(state.sourceDimensions)
                        }
                    }
                    if (metaLine.isNotEmpty()) {
                        Text(
                            text = metaLine,
                            color = DarkroomColors.TextMuted,
                            fontSize = 10.sp,
                            fontFamily = FontFamily.Monospace,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                // Interactive quick film picker pill (switch rolls without leaving Adjust/Darkroom!)
                Box {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = DarkroomColors.BgRaised,
                        border = BorderStroke(0.8.dp, DarkroomColors.AmberAccent.copy(alpha = 0.45f)),
                        modifier = Modifier.springBounceClick { showFilmQuickMenu = true }
                    ) {
                        Text(
                            text = activeStock.shortName.take(10) + " ▾",
                            color = DarkroomColors.AmberAccent,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
                        )
                    }
                    DropdownMenu(
                        expanded = showFilmQuickMenu,
                        onDismissRequest = { showFilmQuickMenu = false },
                        modifier = Modifier
                            .width(236.dp)
                            .background(DarkroomColors.BgSurface)
                    ) {
                        var quickFilter by remember { mutableStateOf("收藏") }
                        val shown = remember(filmStocks, quickFilter, preferences.favoriteFilmKeys) {
                            when (quickFilter) {
                                "收藏" -> filmStocks.filter { it.key in preferences.favoriteFilmKeys }.ifEmpty { filmStocks }
                                "黑白" -> filmStocks.filter { it.isMono }
                                "电影" -> filmStocks.filter { it.matchesCategory(FilmCategory.CINEMA, preferences.favoriteFilmKeys) }
                                else -> filmStocks
                            }
                        }
                        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                listOf("收藏", "全部", "黑白", "电影").forEach { lbl ->
                                    val act = quickFilter == lbl
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = if (act) DarkroomColors.AmberDim else DarkroomColors.BgRaised,
                                        modifier = Modifier.clickable { quickFilter = lbl }
                                    ) {
                                        Text(
                                            lbl,
                                            color = if (act) DarkroomColors.AmberAccent else DarkroomColors.TextSecondary,
                                            fontSize = 10.sp,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                        )
                                    }
                                }
                            }
                            Spacer(Modifier.height(6.dp))
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(210.dp)
                                    .verticalScroll(rememberScrollState()),
                                verticalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                shown.forEach { st ->
                                    val isSel = st.index == state.settings.filmIndex
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(if (isSel) DarkroomColors.AmberDim else Color.Transparent)
                                            .clickable {
                                                onSelectFilm(st.index)
                                                showFilmQuickMenu = false
                                            }
                                            .padding(horizontal = 8.dp, vertical = 7.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(8.dp)
                                                .clip(CircleShape)
                                                .background(st.accentColor)
                                        )
                                        Spacer(Modifier.width(8.dp))
                                        Text(
                                            st.displayName,
                                            color = if (isSel) DarkroomColors.AmberAccent else DarkroomColors.TextPrimary,
                                            fontSize = 12.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Text(
                                            st.isoLabel,
                                            color = DarkroomColors.TextMuted,
                                            fontSize = 9.sp,
                                            fontFamily = FontFamily.Monospace
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.width(4.dp))
                IconButton(
                    onClick = onOpenAiChat,
                    enabled = state.previewBitmap != null && !state.isLoadingPhoto,
                    modifier = Modifier.size(34.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.AutoAwesome,
                        contentDescription = "AI 暗房对话",
                        tint = if (state.previewBitmap != null) DarkroomColors.AmberAccent else DarkroomColors.TextMuted,
                        modifier = Modifier.size(18.dp)
                    )
                }
                TextButton(
                    onClick = { showRecipeSheet = true },
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                    modifier = Modifier.height(34.dp)
                ) {
                    Text("配方", color = DarkroomColors.TextPrimary, fontSize = 11.sp)
                }
                Spacer(Modifier.width(2.dp))
                Button(
                    onClick = onExport,
                    enabled = !state.isExporting && state.previewBitmap != null,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = DarkroomColors.AmberAccent,
                        contentColor = Color(0xFF14120F)
                    ),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier.height(34.dp)
                ) {
                    if (state.isExporting) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(14.dp),
                            strokeWidth = 2.dp,
                            color = Color(0xFF14120F)
                        )
                    } else {
                        Text("保存", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }

        // 3. Thumb-Zone Semi-Transparent Original/Film Compare Pill
        //    Dynamically tracks real dockHeightDp (already includes navigationBarsPadding) so it is NEVER occluded!
        AnimatedVisibility(
            visible = !state.isImmersiveMode && state.previewBitmap != null,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 16.dp, bottom = dockHeightDp + 10.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = if (state.isComparingOriginal) {
                    DarkroomColors.AmberAccent.copy(alpha = 0.88f)
                } else {
                    Color(0x8A1A1917)
                },
                border = BorderStroke(
                    0.8.dp,
                    if (state.isComparingOriginal) DarkroomColors.AmberAccent else Color.White.copy(alpha = 0.16f)
                ),
                modifier = Modifier.pointerInput(Unit) {
                    detectTapGestures(
                        onPress = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onCompareOriginal(true)
                            try {
                                tryAwaitRelease()
                            } finally {
                                onCompareOriginal(false)
                            }
                        }
                    )
                }
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Compare,
                        contentDescription = "按住对比原图",
                        tint = if (state.isComparingOriginal) Color(0xFF14120F) else DarkroomColors.TextPrimary.copy(alpha = 0.9f),
                        modifier = Modifier.size(15.dp)
                    )
                    Text(
                        text = "对比",
                        color = if (state.isComparingOriginal) Color(0xFF14120F) else DarkroomColors.TextPrimary.copy(alpha = 0.9f),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        }

        // 4. Bottom Progressive 3-Tier Darkroom Dock
        AnimatedVisibility(
            visible = !state.isImmersiveMode,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            Surface(
                color = DarkroomColors.BgSurface,
                shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
                border = BorderStroke(0.5.dp, DarkroomColors.BorderHairline),
                modifier = Modifier
                    .fillMaxWidth()
                    .onGloballyPositioned { coords ->
                        val h = with(density) { coords.size.height.toDp() }
                        if (h > 40.dp && kotlin.math.abs(h.value - dockHeightDp.value) > 0.5f) {
                            dockHeightDp = h
                        }
                    }
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(top = 6.dp, bottom = 10.dp)
                ) {
                    // Compact Triage Strip (prev/next + 1..4 star rating + excluded toggle)
                    if (state.totalCameraPhotos > 0 && state.activePhotoIndex >= 0) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                (1..4).forEach { star ->
                                    val filled = star <= activeRating
                                    Box(
                                        modifier = Modifier
                                            .size(28.dp)
                                            .clip(CircleShape)
                                            .clickable {
                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                onSetRating(star)
                                            },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = if (filled) Icons.Filled.Star else Icons.Outlined.StarBorder,
                                            contentDescription = "${star}星",
                                            tint = if (filled) DarkroomColors.AmberAccent else DarkroomColors.TextMuted,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                                Spacer(Modifier.width(4.dp))
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = if (activeExcluded) Color(0x33FF5252) else DarkroomColors.BgRaised,
                                    modifier = Modifier.clickable {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onToggleExcluded()
                                    }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                                    ) {
                                        Icon(
                                            imageVector = if (activeExcluded) Icons.Outlined.RestoreFromTrash else Icons.Outlined.Block,
                                            contentDescription = if (activeExcluded) "恢复" else "待删",
                                            tint = if (activeExcluded) Color(0xFFFF9284) else DarkroomColors.TextMuted,
                                            modifier = Modifier.size(12.dp)
                                        )
                                        Text(
                                            text = if (activeExcluded) "恢复" else "待删",
                                            color = if (activeExcluded) Color(0xFFFF9284) else DarkroomColors.TextSecondary,
                                            fontSize = 10.sp
                                        )
                                    }
                                }
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                IconButton(
                                    onClick = { onNavigatePhoto(-1) },
                                    enabled = state.activePhotoIndex > 0,
                                    modifier = Modifier.size(28.dp)
                                ) {
                                    Icon(
                                        Icons.AutoMirrored.Outlined.KeyboardArrowLeft,
                                        contentDescription = "上一张",
                                        tint = if (state.activePhotoIndex > 0) DarkroomColors.TextPrimary else DarkroomColors.TextMuted.copy(alpha = 0.35f),
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                Text(
                                    text = "${state.activePhotoIndex + 1}/${state.totalCameraPhotos}",
                                    color = DarkroomColors.TextSecondary,
                                    fontSize = 10.sp,
                                    fontFamily = FontFamily.Monospace
                                )
                                IconButton(
                                    onClick = { onNavigatePhoto(1) },
                                    enabled = state.activePhotoIndex < state.totalCameraPhotos - 1,
                                    modifier = Modifier.size(28.dp)
                                ) {
                                    Icon(
                                        Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                                        contentDescription = "下一张",
                                        tint = if (state.activePhotoIndex < state.totalCameraPhotos - 1) DarkroomColors.TextPrimary else DarkroomColors.TextMuted.copy(alpha = 0.35f),
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.height(4.dp))
                    }
                    when (state.panelMode) {
                        EditorPanelMode.ADJUST -> AdjustmentPanel(
                            state = state,
                            update = onUpdateSettings,
                            section = section,
                            select = { section = it },
                            liquifyActive = liquifyActive,
                            onToggleLiquify = { liquifyActive = !liquifyActive },
                            liquifyRadius = liquifyRadius,
                            onLiquifyRadiusChange = { liquifyRadius = it },
                            liquifyStrength = liquifyStrength,
                            onLiquifyStrengthChange = { liquifyStrength = it }
                        )
                        EditorPanelMode.FILM -> {
                            FilmRollDockPanel(
                                state = state,
                                filmStocks = filmStocks,
                                filmPreviewThumbs = filmPreviewThumbs,
                                favoriteFilmKeys = preferences.favoriteFilmKeys,
                                onSelectCategory = onSelectCategory,
                                onSelectSceneTag = onSelectSceneTag,
                                onToggleMatrixMode = onToggleMatrixMode,
                                onSelectFilm = onSelectFilm,
                                onToggleFavoriteFilm = onToggleFavoriteFilm
                            )
                        }
                        EditorPanelMode.DARKROOM -> {
                            DarkroomAdjustPanel(
                                settings = state.settings,
                                isMonoFilm = activeStock.isMono,
                                onUpdateSettings = onUpdateSettings,
                                onOpenBasicAdjust = {
                                    section = "影调"
                                    onSetPanelMode(EditorPanelMode.ADJUST)
                                }
                            )
                        }
                        EditorPanelMode.PHYSICS -> {
                            OpticsAndPaperPanel(
                                settings = state.settings,
                                isCcd = activeStock.isCcd,
                                favoritePapers = preferences.favoritePaperNames,
                                onUpdateSettings = onUpdateSettings,
                                onToggleFavoritePaper = onToggleFavoritePaper
                            )
                        }
                    }

                    Spacer(Modifier.height(8.dp))

                    // Bottom 3-Tier Switcher + Reset
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            listOf(
                                EditorPanelMode.FILM to "胶卷",
                                EditorPanelMode.ADJUST to "调节",
                                EditorPanelMode.DARKROOM to "暗房",
                                EditorPanelMode.PHYSICS to "光学"
                            ).forEach { (mode, label) ->
                                val active = state.panelMode == mode
                                Surface(
                                    shape = RoundedCornerShape(16.dp),
                                    color = if (active) DarkroomColors.BgRaised else Color.Transparent,
                                    border = if (active) BorderStroke(1.dp, DarkroomColors.AmberAccent) else null,
                                    modifier = Modifier.springBounceClick { onSetPanelMode(mode) }
                                ) {
                                    Text(
                                        text = label,
                                        color = if (active) DarkroomColors.AmberAccent else DarkroomColors.TextSecondary,
                                        fontSize = 12.sp,
                                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 7.dp)
                                    )
                                }
                            }
                        }

                        if (state.canUndo || state.canRedo) {
                            IconButton(
                                onClick = onUndo,
                                enabled = state.canUndo,
                                modifier = Modifier.size(36.dp)
                            ) {
                                Icon(
                                    Icons.AutoMirrored.Outlined.Undo,
                                    contentDescription = "撤销",
                                    tint = if (state.canUndo) DarkroomColors.TextPrimary else DarkroomColors.TextMuted.copy(alpha = 0.4f),
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            IconButton(
                                onClick = onRedo,
                                enabled = state.canRedo,
                                modifier = Modifier.size(36.dp)
                            ) {
                                Icon(
                                    Icons.AutoMirrored.Outlined.Redo,
                                    contentDescription = "重做",
                                    tint = if (state.canRedo) DarkroomColors.TextPrimary else DarkroomColors.TextMuted.copy(alpha = 0.4f),
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }

                        if (state.settings.isModified) {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = DarkroomColors.BgRaised,
                                modifier = Modifier.springBounceClick(onClick = onReset)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        Icons.Outlined.RestartAlt,
                                        contentDescription = "重置",
                                        tint = DarkroomColors.TextSecondary,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Text("重置", color = DarkroomColors.TextSecondary, fontSize = 11.sp)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showRecipeSheet) {
        EditorRecipeSheet(
            recipes = recipes,
            filmStocks = filmStocks,
            canSave = state.previewBitmap != null && !state.isLoadingPhoto,
            hasCopied = hasCopiedSettings,
            onSaveNew = {
                showRecipeSheet = false
                naming = true
            },
            onCopyCurrent = onCopySettings,
            onPasteCurrent = {
                onPasteSettings()
                showRecipeSheet = false
            },
            onImport = {
                showRecipeSheet = false
                showImportDialog = true
            },
            onApply = { r ->
                onApplyRecipe(r)
                showRecipeSheet = false
            },
            onRename = { r -> renamingRecipe = r },
            onShare = onShareRecipe,
            onGetShareCode = onGetRecipeShareCode,
            onExportRecipeCard = onExportRecipeCard,
            onApplyCameraRescue = onApplyCameraRescue,
            onExportExposureStrip = onExportExposureStrip,
            onExportFilmStrip = onExportFilmStrip,
            onRecommendLocal = {
                showRecipeSheet = false
                editorScope.launch {
                    onRecommendLocalFilms().onSuccess { if (it.isNotEmpty()) localRecs = it }
                }
            },
            onDelete = onDeleteRecipe,
            onDismiss = { showRecipeSheet = false }
        )
    }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EditorRecipeSheet(
    recipes: List<FilmRecipe>,
    filmStocks: List<FilmStock>,
    canSave: Boolean,
    hasCopied: Boolean,
    onSaveNew: () -> Unit,
    onCopyCurrent: () -> Unit,
    onPasteCurrent: () -> Unit,
    onImport: () -> Unit,
    onApply: (FilmRecipe) -> Unit,
    onRename: (FilmRecipe) -> Unit,
    onShare: (FilmRecipe) -> Unit,
    onGetShareCode: (FilmRecipe) -> String,
    onExportRecipeCard: (FilmRecipe) -> Unit,
    onApplyCameraRescue: () -> Unit,
    onExportExposureStrip: () -> Unit,
    onExportFilmStrip: () -> Unit,
    onRecommendLocal: () -> Unit = {},
    onDelete: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val clipboard = LocalClipboardManager.current
    var copiedNotice by remember { mutableStateOf<String?>(null) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = DarkroomColors.BgSurface,
        dragHandle = null
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 18.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Text("配方与参数同步", color = DarkroomColors.TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                IconButton(onClick = onDismiss, modifier = Modifier.size(36.dp)) {
                    Icon(Icons.Filled.Close, contentDescription = "关闭", tint = DarkroomColors.TextSecondary)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(
                    onClick = onCopyCurrent,
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)
                ) {
                    Icon(Icons.Outlined.ContentCopy, null, Modifier.size(14.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("复制参数", fontSize = 12.sp)
                }
                OutlinedButton(
                    onClick = onPasteCurrent,
                    enabled = hasCopied,
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)
                ) {
                    Icon(Icons.Outlined.ContentPaste, null, Modifier.size(14.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("粘贴", fontSize = 12.sp)
                }
                Button(
                    onClick = onSaveNew,
                    enabled = canSave,
                    colors = ButtonDefaults.buttonColors(containerColor = DarkroomColors.AmberAccent, contentColor = Color(0xFF14120F)),
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)
                ) {
                    Text("+ 存配方", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(
                    onClick = { onRecommendLocal(); onDismiss() },
                    enabled = canSave,
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 5.dp)
                ) { Text("离线配卷", color = DarkroomColors.AmberAccent, fontSize = 10.5.sp) }
                OutlinedButton(
                    onClick = { onApplyCameraRescue(); onDismiss() },
                    enabled = canSave,
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 5.dp)
                ) { Text("CCD 救赎", color = DarkroomColors.TextPrimary, fontSize = 10.5.sp) }
                OutlinedButton(
                    onClick = { onExportExposureStrip(); onDismiss() },
                    enabled = canSave,
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 5.dp)
                ) { Text("曝光条", color = DarkroomColors.TextPrimary, fontSize = 10.5.sp) }
                OutlinedButton(
                    onClick = { onExportFilmStrip(); onDismiss() },
                    enabled = canSave,
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 5.dp)
                ) { Text("胶卷条", color = DarkroomColors.TextPrimary, fontSize = 10.5.sp) }
            }
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "已保存配方 (${recipes.size})",
                    color = DarkroomColors.TextSecondary,
                    fontSize = 12.sp,
                    modifier = Modifier.weight(1f)
                )
                TextButton(onClick = onImport, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)) {
                    Text("导入分享码 / 文件", color = DarkroomColors.AmberAccent, fontSize = 12.sp)
                }
            }
            copiedNotice?.let {
                Text(it, color = DarkroomColors.AmberAccent, fontSize = 11.sp)
            }
            if (recipes.isEmpty()) {
                Text(
                    "暂无配方。调好参数点「+ 存配方」后，可一键应用到其他照片，或生成分享码发给朋友/电脑端。",
                    color = DarkroomColors.TextMuted,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(vertical = 12.dp)
                )
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(260.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    recipes.forEach { recipe ->
                        val filmLabel = recipe.filmName
                            ?: filmStocks.firstOrNull { it.index == recipe.settings.filmIndex }?.shortName
                            ?: "胶卷"
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = DarkroomColors.BgRaised,
                            border = BorderStroke(0.8.dp, DarkroomColors.BorderHairline),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .clickable { onApply(recipe) }
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(recipe.name, color = DarkroomColors.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text("$filmLabel · ${recipe.settings.printPaper.shortLabel}", color = DarkroomColors.TextMuted, fontSize = 10.sp)
                                }
                                TextButton(
                                    onClick = { onExportRecipeCard(recipe); onDismiss() },
                                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp)
                                ) {
                                    Text("卡", color = DarkroomColors.AmberAccent, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                                }
                                IconButton(
                                    onClick = {
                                        clipboard.setText(AnnotatedString(onGetShareCode(recipe)))
                                        copiedNotice = "已复制「${recipe.name}」口令，可直接发到微信或电脑端导入"
                                    },
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Icon(Icons.Outlined.ContentCopy, contentDescription = "复制口令", tint = DarkroomColors.TextSecondary, modifier = Modifier.size(16.dp))
                                }
                                IconButton(onClick = { onShare(recipe) }, modifier = Modifier.size(32.dp)) {
                                    Icon(Icons.Outlined.Share, contentDescription = "分享配方", tint = DarkroomColors.AmberAccent, modifier = Modifier.size(16.dp))
                                }
                                IconButton(onClick = { onRename(recipe) }, modifier = Modifier.size(32.dp)) {
                                    Icon(Icons.Outlined.Edit, contentDescription = "改名", tint = DarkroomColors.TextSecondary, modifier = Modifier.size(16.dp))
                                }
                                IconButton(onClick = { onDelete(recipe.id) }, modifier = Modifier.size(32.dp)) {
                                    Icon(Icons.Outlined.DeleteOutline, contentDescription = "删除", tint = Color(0xFFFF9284), modifier = Modifier.size(16.dp))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun RecipeImportDialog(
    onImportText: suspend (String) -> String?,
    onPickFile: () -> Unit,
    onDismiss: () -> Unit
) {
    var input by remember { mutableStateOf("") }
    var err by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("导入胶片配方") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("粘贴 CCDFILM1: 分享口令或 JSON 内容，也可直接选择 .json 配方文件。", fontSize = 12.sp, color = DarkroomColors.TextSecondary)
                OutlinedTextField(
                    value = input,
                    onValueChange = { input = it; err = null },
                    label = { Text("配方口令 / JSON") },
                    maxLines = 4,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = {
                        val pasted = clipboard.getText()?.text.orEmpty()
                        if (pasted.isNotBlank()) input = pasted
                    }) { Text("粘贴剪贴板", color = DarkroomColors.AmberAccent, fontSize = 12.sp) }
                    TextButton(onClick = onPickFile) { Text("选择文件", color = DarkroomColors.AmberAccent, fontSize = 12.sp) }
                }
                err?.let { Text(it, color = Color(0xFFFF9284), fontSize = 12.sp) }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !busy && input.isNotBlank(),
                onClick = {
                    busy = true
                    scope.launch {
                        val msg = onImportText(input)
                        busy = false
                        if (msg == null) onDismiss() else err = msg
                    }
                }
            ) { Text("导入", color = DarkroomColors.AmberAccent) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } }
    )
}

@Composable
private fun FilmRollDockPanel(
    state: EditorUiState,
    filmStocks: List<FilmStock>,
    filmPreviewThumbs: Map<Int, Bitmap>,
    favoriteFilmKeys: Set<String>,
    onSelectCategory: (FilmCategory) -> Unit,
    onSelectSceneTag: (String?) -> Unit,
    onToggleMatrixMode: () -> Unit,
    onSelectFilm: (Int) -> Unit,
    onToggleFavoriteFilm: (String) -> Unit
) {
    val isCcdMode = state.selectedCategory == FilmCategory.CCD
    var selectedCcdBrand by remember { mutableStateOf("ALL") }

    val visibleStocks = remember(filmStocks, state.selectedCategory, state.selectedSceneTag, selectedCcdBrand, favoriteFilmKeys) {
        if (isCcdMode) {
            val allCcd = filmStocks.filter { it.isCcd }
            if (selectedCcdBrand == "ALL") allCcd else allCcd.filter { it.brand == selectedCcdBrand }.ifEmpty { allCcd }
        } else {
            val byCat = filmStocks.filter { it.matchesCategory(state.selectedCategory, favoriteFilmKeys) }
                .ifEmpty { filmStocks.filter { !it.isCcd } }
            val tag = state.selectedSceneTag
            if (tag == null) byCat else byCat.filter { tag in it.tags }.ifEmpty { filmStocks.filter { !it.isCcd && tag in it.tags }.ifEmpty { byCat } }
        }
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            // [ 胶片 | CCD ] Sub-toggle inside Film panel
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = DarkroomColors.BgRaised,
                border = BorderStroke(0.8.dp, DarkroomColors.BorderHairline)
            ) {
                Row(
                    modifier = Modifier.padding(2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "胶片",
                        color = if (!isCcdMode) Color(0xFF141210) else DarkroomColors.TextMuted,
                        fontSize = 11.sp,
                        fontWeight = if (!isCcdMode) FontWeight.Bold else FontWeight.Medium,
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (!isCcdMode) DarkroomColors.AmberAccent else Color.Transparent)
                            .springBounceClick {
                                if (isCcdMode) {
                                    onSelectCategory(FilmCategory.ALL)
                                    val isCurrentlyCcd = filmStocks.firstOrNull { it.index == state.settings.filmIndex }?.isCcd == true
                                    if (isCurrentlyCcd) {
                                        filmStocks.firstOrNull { !it.isCcd }?.let { onSelectFilm(it.index) }
                                    }
                                }
                            }
                            .padding(horizontal = 9.dp, vertical = 3.dp)
                    )
                    Text(
                        text = "CCD",
                        color = if (isCcdMode) Color(0xFF141210) else DarkroomColors.TextMuted,
                        fontSize = 11.sp,
                        fontWeight = if (isCcdMode) FontWeight.Bold else FontWeight.Medium,
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (isCcdMode) DarkroomColors.AmberAccent else Color.Transparent)
                            .springBounceClick {
                                if (!isCcdMode) {
                                    onSelectCategory(FilmCategory.CCD)
                                    val isCurrentlyCcd = filmStocks.firstOrNull { it.index == state.settings.filmIndex }?.isCcd == true
                                    if (!isCurrentlyCcd) {
                                        filmStocks.firstOrNull { it.isCcd }?.let { onSelectFilm(it.index) }
                                    }
                                }
                            }
                            .padding(horizontal = 9.dp, vertical = 3.dp)
                    )
                }
            }

            LazyRow(
                contentPadding = PaddingValues(horizontal = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                modifier = Modifier.weight(1f)
            ) {
                if (isCcdMode) {
                    items(CcdBrandFilters) { (brandKey, label) ->
                        val active = selectedCcdBrand == brandKey
                        Text(
                            text = label,
                            color = if (active) DarkroomColors.AmberAccent else DarkroomColors.TextMuted,
                            fontSize = 11.sp,
                            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                            modifier = Modifier
                                .clip(RoundedCornerShape(14.dp))
                                .background(if (active) DarkroomColors.AmberDim else Color.Transparent)
                                .springBounceClick { selectedCcdBrand = brandKey }
                                .padding(horizontal = 9.dp, vertical = 4.dp)
                        )
                    }
                } else {
                    items(FilmCategory.entries.filter { it != FilmCategory.CCD }) { cat ->
                        val active = cat == state.selectedCategory
                        Text(
                            text = cat.label,
                            color = if (active) DarkroomColors.AmberAccent else DarkroomColors.TextMuted,
                            fontSize = 11.sp,
                            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                            modifier = Modifier
                                .clip(RoundedCornerShape(14.dp))
                                .background(if (active) DarkroomColors.AmberDim else Color.Transparent)
                                .springBounceClick { onSelectCategory(cat) }
                                .padding(horizontal = 9.dp, vertical = 4.dp)
                        )
                    }
                }
            }
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = if (state.isFilmMatrixMode) DarkroomColors.AmberDim else DarkroomColors.BgRaised,
                border = BorderStroke(0.8.dp, if (state.isFilmMatrixMode) DarkroomColors.AmberAccent else DarkroomColors.BorderHairline),
                modifier = Modifier.springBounceClick(onClick = onToggleMatrixMode)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = if (state.isFilmMatrixMode) Icons.Outlined.ViewCarousel else Icons.Outlined.GridView,
                        contentDescription = if (state.isFilmMatrixMode) "切换转盘" else "样图矩阵",
                        tint = if (state.isFilmMatrixMode) DarkroomColors.AmberAccent else DarkroomColors.TextSecondary,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = if (state.isFilmMatrixMode) "转盘" else "矩阵",
                        color = if (state.isFilmMatrixMode) DarkroomColors.AmberAccent else DarkroomColors.TextSecondary,
                        fontSize = 10.sp
                    )
                }
            }
        }

        Spacer(Modifier.height(4.dp))

        if (isCcdMode) {
            Text(
                text = "物理 CCD 传感器模拟 · 3×3 CCM 色彩矩阵 · 满阱溢出拖影 · 暗部电子彩噪",
                color = DarkroomColors.TextMuted,
                fontSize = 10.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 18.dp, vertical = 2.dp)
            )
        } else {
            // Scene tag filter strip (#人像 #日系 #复古 #街拍 #夜景 ...)
            LazyRow(
                contentPadding = PaddingValues(horizontal = 18.dp),
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                item {
                    val active = state.selectedSceneTag == null
                    Text(
                        text = "全部场景",
                        color = if (active) DarkroomColors.TextPrimary else DarkroomColors.TextMuted,
                        fontSize = 10.sp,
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (active) DarkroomColors.BgRaised else Color.Transparent)
                            .clickable { onSelectSceneTag(null) }
                            .padding(horizontal = 8.dp, vertical = 2.dp)
                    )
                }
                items(FilmSceneTags) { tag ->
                    val active = state.selectedSceneTag == tag
                    Text(
                        text = tag,
                        color = if (active) DarkroomColors.AmberAccent else DarkroomColors.TextMuted,
                        fontSize = 10.sp,
                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (active) DarkroomColors.AmberDim else Color.Transparent)
                            .clickable { onSelectSceneTag(tag) }
                            .padding(horizontal = 8.dp, vertical = 2.dp)
                    )
                }
            }
        }

        Spacer(Modifier.height(5.dp))

        if (state.isFilmMatrixMode) {
            LazyVerticalGrid(
                columns = GridCells.Fixed(3),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth().height(166.dp)
            ) {
                items(visibleStocks, key = { it.key }) { stock ->
                    val selected = stock.index == state.settings.filmIndex
                    val thumb = filmPreviewThumbs[stock.index]
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = DarkroomColors.BgRaised,
                        border = BorderStroke(
                            if (selected) 1.5.dp else 0.7.dp,
                            if (selected) DarkroomColors.AmberAccent else DarkroomColors.BorderHairline
                        ),
                        modifier = Modifier.springBounceClick { onSelectFilm(stock.index) }
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Box(
                                modifier = Modifier.fillMaxWidth().height(64.dp).background(Color(0xFF10100F)),
                                contentAlignment = Alignment.Center
                            ) {
                                if (thumb != null) {
                                    Image(
                                        bitmap = thumb.displayImage(),
                                        contentDescription = stock.shortName,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                } else {
                                    Box(
                                        modifier = Modifier.size(18.dp).clip(CircleShape).background(stock.accentColor.copy(alpha = 0.6f))
                                    )
                                }
                            }
                            Text(
                                text = stock.shortName,
                                color = if (selected) DarkroomColors.AmberAccent else DarkroomColors.TextPrimary,
                                fontSize = 10.sp,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
            }
        } else {
            SkeuomorphicFilmWheel(
                stocks = visibleStocks,
                selectedFilmIndex = state.settings.filmIndex,
                favoriteFilmKeys = favoriteFilmKeys,
                onSelectFilm = onSelectFilm,
                onToggleFavorite = onToggleFavoriteFilm,
                compact = false
            )
        }
    }
}

@Composable
private fun DarkroomAdjustPanel(
    settings: DevelopSettings,
    isMonoFilm: Boolean,
    onUpdateSettings: ((DevelopSettings) -> DevelopSettings) -> Unit,
    onOpenBasicAdjust: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .height(176.dp)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp)
    ) {
        if (isMonoFilm) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text("黑白滤镜", color = DarkroomColors.TextSecondary, fontSize = 11.sp)
                BwColorFilter.entries.forEach { f ->
                    val active = settings.bwFilter == f
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (active) DarkroomColors.AmberDim else DarkroomColors.BgRaised,
                        border = BorderStroke(
                            1.dp,
                            if (active) f.tintColor else DarkroomColors.BorderHairline
                        ),
                        modifier = Modifier.springBounceClick {
                            onUpdateSettings { it.copy(bwFilter = f) }
                        }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(f.tintColor)
                            )
                            Text(
                                text = f.label.removeSuffix("滤镜"),
                                color = if (active) DarkroomColors.TextPrimary else DarkroomColors.TextSecondary,
                                fontSize = 10.sp
                            )
                        }
                    }
                }
            }
        }

        CompactSliderRow(
            label = "胶片强度",
            valueText = "${(settings.intensity * 100).roundToInt()}%",
            value = settings.intensity,
            defaultValue = 1.0f,
            range = 0f..1f,
            onValueChange = { v -> onUpdateSettings { it.copy(intensity = v) } }
        )
        CompactSliderRow(
            label = "迫冲 Push",
            valueText = String.format("%+.1f 档", settings.pushStops),
            value = settings.pushStops,
            defaultValue = 0f,
            range = -2f..3f,
            onValueChange = { v -> onUpdateSettings { it.copy(pushStops = v) } }
        )
        CompactSliderRow(
            label = "镜头暗角",
            valueText = "${(settings.vignetteScale * 100).roundToInt()}%",
            value = settings.vignetteScale,
            defaultValue = 1.0f,
            range = 0f..3f,
            onValueChange = { v -> onUpdateSettings { it.copy(vignetteScale = v) } }
        )
        Spacer(Modifier.height(6.dp))
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = DarkroomColors.BgRaised,
            border = BorderStroke(0.8.dp, DarkroomColors.BorderHairline),
            modifier = Modifier.springBounceClick(onClick = onOpenBasicAdjust)
        ) {
            Text(
                text = "曝光 / 高光 / 阴影 / 对比度 / 色温 → 基础调节",
                color = DarkroomColors.AmberAccent,
                fontSize = 11.sp,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
            )
        }
    }
}

@Composable
private fun OpticsAndPaperPanel(
    settings: DevelopSettings,
    isCcd: Boolean = false,
    favoritePapers: Set<String>,
    onUpdateSettings: ((DevelopSettings) -> DevelopSettings) -> Unit,
    onToggleFavoritePaper: (PrintPaperProfile) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .height(176.dp)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp)
    ) {
        Text("暗房相纸", color = DarkroomColors.TextSecondary, fontSize = 11.sp)
        Spacer(Modifier.height(6.dp))
        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(PrintPaperProfile.entries) { paper ->
                val active = settings.printPaper == paper
                val isFav = paper.name in favoritePapers
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (active) DarkroomColors.AmberDim else DarkroomColors.BgRaised,
                    border = BorderStroke(
                        1.dp,
                        if (active) DarkroomColors.AmberAccent else DarkroomColors.BorderHairline
                    ),
                    modifier = Modifier.springBounceClick { onUpdateSettings { it.copy(printPaper = paper) } }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = paper.shortLabel,
                            color = if (active) DarkroomColors.AmberAccent else DarkroomColors.TextPrimary,
                            fontSize = 11.sp
                        )
                        if (paper != PrintPaperProfile.STANDARD) {
                            Box(
                                modifier = Modifier
                                    .size(28.dp)
                                    .clickable { onToggleFavoritePaper(paper) },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = if (isFav) Icons.Filled.Star else Icons.Outlined.StarBorder,
                                    contentDescription = "收藏相纸",
                                    tint = if (isFav) DarkroomColors.AmberAccent else DarkroomColors.TextMuted,
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(4.dp))
        Text(settings.printPaper.desc, color = DarkroomColors.TextMuted, fontSize = 10.sp)

        Spacer(Modifier.height(8.dp))

        Text("快捷边框", color = DarkroomColors.TextSecondary, fontSize = 11.sp)
        Spacer(Modifier.height(5.dp))
        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(FilmFrameStyle.entries) { style ->
                val active = settings.frameStyle == style
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (active) DarkroomColors.AmberDim else DarkroomColors.BgRaised,
                    border = BorderStroke(
                        1.dp,
                        if (active) DarkroomColors.AmberAccent else DarkroomColors.BorderHairline
                    ),
                    modifier = Modifier.springBounceClick { onUpdateSettings { it.copy(frameStyle = style) } }
                ) {
                    Text(
                        text = style.shortLabel,
                        color = if (active) DarkroomColors.AmberAccent else DarkroomColors.TextPrimary,
                        fontSize = 11.sp,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                    )
                }
            }
        }

        Spacer(Modifier.height(8.dp))

        CompactSliderRow(
            label = if (isCcd) "高光溢出" else "高光红晕",
            valueText = "${(settings.halationScale * 100).roundToInt()}%",
            value = settings.halationScale,
            defaultValue = 1.0f,
            range = 0f..3.0f,
            onValueChange = { v -> onUpdateSettings { it.copy(halationScale = v) } }
        )
        CompactSliderRow(
            label = if (isCcd) "满阱阈值" else "光晕阈值",
            valueText = String.format("%+.0f", settings.halationThreshold * 100f),
            value = settings.halationThreshold,
            defaultValue = 0f,
            range = -0.60f..0.60f,
            onValueChange = { v -> onUpdateSettings { it.copy(halationThreshold = v) } }
        )
        CompactSliderRow(
            label = "高光柔光",
            valueText = "${(settings.bloomScale * 100).roundToInt()}%",
            value = settings.bloomScale,
            defaultValue = 0f,
            range = 0f..3.0f,
            onValueChange = { v -> onUpdateSettings { it.copy(bloomScale = v) } }
        )
        CompactSliderRow(
            label = if (isCcd) "CCD 彩噪" else "银盐颗粒",
            valueText = "${(settings.grainScale * 100).roundToInt()}%",
            value = settings.grainScale,
            defaultValue = 1.0f,
            range = 0f..3.0f,
            onValueChange = { v -> onUpdateSettings { it.copy(grainScale = v) } }
        )
        CompactSliderRow(
            label = if (isCcd) "噪点粗细" else "颗粒大小",
            valueText = String.format("%.1fx", settings.grainSize),
            value = settings.grainSize,
            defaultValue = 1.0f,
            range = 0.5f..3.0f,
            onValueChange = { v -> onUpdateSettings { it.copy(grainSize = v) } }
        )

        Spacer(Modifier.height(6.dp))
        Text("物理漏光", color = DarkroomColors.TextSecondary, fontSize = 11.sp)
        Spacer(Modifier.height(5.dp))
        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(LightLeakStyle.entries) { leak ->
                val active = settings.safeLightLeakStyle == leak
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (active) DarkroomColors.AmberDim else DarkroomColors.BgRaised,
                    border = BorderStroke(
                        1.dp,
                        if (active) DarkroomColors.AmberAccent else DarkroomColors.BorderHairline
                    ),
                    modifier = Modifier.springBounceClick {
                        onUpdateSettings {
                            val nextStrength = if (leak == LightLeakStyle.NONE) 0f
                            else if (it.lightLeakStrength < 0.05f) 0.55f else it.lightLeakStrength
                            it.copy(lightLeakStyle = leak, lightLeakStrength = nextStrength)
                        }
                    }
                ) {
                    Text(
                        text = leak.label,
                        color = if (active) DarkroomColors.AmberAccent else DarkroomColors.TextPrimary,
                        fontSize = 11.sp,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                    )
                }
            }
        }
        if (settings.safeLightLeakStyle != LightLeakStyle.NONE) {
            CompactSliderRow(
                label = "漏光强度",
                valueText = "${(settings.lightLeakStrength * 100).roundToInt()}%",
                value = settings.lightLeakStrength,
                defaultValue = 0.55f,
                range = 0f..1f,
                onValueChange = { v -> onUpdateSettings { it.copy(lightLeakStrength = v) } }
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("石英日期印", color = DarkroomColors.TextPrimary, fontSize = 12.sp, modifier = Modifier.weight(1f))
            Switch(
                checked = settings.dateStampEnabled,
                onCheckedChange = { checked -> onUpdateSettings { it.copy(dateStampEnabled = checked) } },
                colors = SwitchDefaults.colors(
                    checkedThumbColor = Color(0xFF14120F),
                    checkedTrackColor = DarkroomColors.AmberAccent
                )
            )
        }
    }
}

/**
 * Tactile darkroom slider with:
 * - Zero/default haptic detent when dragging across neutral value
 * - Double-tap (or tap when modified) on label to snap straight back to default!
 */
@Composable
private fun CompactSliderRow(
    label: String,
    valueText: String,
    value: Float,
    defaultValue: Float,
    range: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val glowDomains = LocalAiGlowDomains.current
    val isAiGlowing = com.lx3.mfilm.ai.DarkroomToolCore.domainForSliderLabel(label)?.id?.let { it in glowDomains } == true
    var wasAtDefault by remember { mutableStateOf(abs(value - defaultValue) < 0.02f) }
    val snapZone = (range.endInclusive - range.start) * 0.022f

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(36.dp)
            .then(
                if (isAiGlowing) Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color(0x1E52C48A))
                else Modifier
            )
            .padding(horizontal = if (isAiGlowing) 4.dp else 0.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            modifier = Modifier
                .width(72.dp)
                .pointerInput(defaultValue) {
                    detectTapGestures(
                        onDoubleTap = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onValueChange(defaultValue)
                        }
                    )
                },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Text(
                text = label,
                color = when {
                    isAiGlowing -> Color(0xFF52C48A)
                    abs(value - defaultValue) > 0.02f -> DarkroomColors.AmberAccent
                    else -> DarkroomColors.TextSecondary
                },
                fontSize = 11.sp,
                maxLines = 1
            )
            if (isAiGlowing) {
                Box(
                    Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .background(Color(0xFF52C48A))
                        .padding(horizontal = 3.dp, vertical = 0.5.dp)
                ) {
                    Text("AI", color = Color.Black, fontSize = 7.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = { raw ->
                val snapped = if (abs(raw - defaultValue) < snapZone) defaultValue else raw
                val nowAtDefault = abs(snapped - defaultValue) < 0.001f
                if (nowAtDefault && !wasAtDefault) {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                }
                wasAtDefault = nowAtDefault
                onValueChange(snapped)
            },
            valueRange = range,
            colors = SliderDefaults.colors(
                thumbColor = if (isAiGlowing) Color(0xFF52C48A) else DarkroomColors.AmberAccent,
                activeTrackColor = if (isAiGlowing) Color(0xFF52C48A) else DarkroomColors.AmberAccent,
                inactiveTrackColor = DarkroomColors.BorderHairline
            ),
            modifier = Modifier.weight(1f)
        )
        Text(
            text = valueText,
            color = DarkroomColors.TextPrimary,
            fontSize = 11.sp,
            fontFamily = FontFamily.Monospace,
            modifier = Modifier.width(48.dp),
            maxLines = 1
        )
    }
}
@Composable
private fun AdjustmentPanel(
    state: EditorUiState,
    update: ((DevelopSettings) -> DevelopSettings) -> Unit,
    section: String,
    select: (String) -> Unit,
    liquifyActive: Boolean = false,
    onToggleLiquify: () -> Unit = {},
    liquifyRadius: Float = 0.08f,
    onLiquifyRadiusChange: (Float) -> Unit = {},
    liquifyStrength: Float = 0.65f,
    onLiquifyStrengthChange: (Float) -> Unit = {}
) {
    val a = state.settings.adjustments
    fun change(edit: PhotoAdjustments.()->PhotoAdjustments) = update { it.copy(adjustments=it.adjustments.edit()) }
    Column(Modifier.fillMaxWidth().height(176.dp).padding(horizontal=16.dp)) {
        Row(horizontalArrangement=Arrangement.spacedBy(5.dp), modifier = Modifier.padding(bottom = 6.dp)) {
            listOf("影调","色彩","质感","构图","人像").forEach { label ->
                val active = section == label
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = if (active) DarkroomColors.AmberDim else Color.Transparent,
                    modifier = Modifier.springBounceClick { select(label) }
                ) {
                    Text(
                        text = label,
                        color = if (active) DarkroomColors.AmberAccent else DarkroomColors.TextSecondary,
                        fontSize = 12.sp,
                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                        modifier = Modifier.padding(horizontal = 11.dp, vertical = 5.dp)
                    )
                }
            }
        }
        Column(Modifier.verticalScroll(rememberScrollState())) {
            when(section) {
                "构图" -> {
                    val isFramed = state.settings.frameStyle != FilmFrameStyle.NONE
                    LazyRow(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                        items(listOf("原幅" to 0f,"1:1" to 1f,"4:5" to .8f,"3:2" to 1.5f,"16:9" to 16f/9,"XPAN 65:24" to 65f/24f)) { (label,ratio) ->
                            val active = a.ratio == ratio
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = if (active) DarkroomColors.AmberDim else DarkroomColors.BgRaised,
                                border = BorderStroke(1.dp, if (active) DarkroomColors.AmberAccent else DarkroomColors.BorderHairline),
                                modifier = Modifier.springBounceClick { change { copy(ratio = ratio) } }
                            ) {
                                Text(
                                    text = label,
                                    color = if (active) DarkroomColors.AmberAccent else DarkroomColors.TextPrimary,
                                    fontSize = 11.sp,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        if (isFramed) "已选边框：拖动/缩放正在调整框内照片（${zoomHint}）。" else "拖动调整画面位置，${zoomHint}。",
                        color = DarkroomColors.TextSecondary,
                        fontSize = 11.sp
                    )
                    if (isFramed) {
                        CompactSliderRow("框内缩放 %", "${(a.frameZoom*100).roundToInt()}%", a.frameZoom, 1f, 1f..2.5f) { v -> change { copy(frameZoom=v) } }
                    } else {
                        CompactSliderRow("裁切缩放 %", "${(a.zoom*100).roundToInt()}%", a.zoom, 1f, 1f..3f) { v -> change { copy(zoom=v) } }
                    }
                    Text("复位构图",Modifier.clickable { change { copy(ratio=0f,x=0f,y=0f,zoom=1f,frameX=0f,frameY=0f,frameZoom=1f) } }.padding(vertical=6.dp),color=DarkroomColors.AmberAccent,fontSize=12.sp)
                }
                "影调" -> {
                    CompactSliderRow("曝光 EV", String.format("%+.1f", state.settings.exposureEv), state.settings.exposureEv, 0f, -4f..4f) { v -> update { it.copy(exposureEv = v) } }
                    CompactSliderRow("高光", (a.highlights*100).roundToInt().toString(), a.highlights, 0f, -1f..1f) { v -> change { copy(highlights=v) } }
                    CompactSliderRow("阴影", (a.shadows*100).roundToInt().toString(), a.shadows, 0f, -1f..1f) { v -> change { copy(shadows=v) } }
                    CompactSliderRow("白色色阶", (a.whites*100).roundToInt().toString(), a.whites, 0f, -1f..1f) { v -> change { copy(whites=v) } }
                    CompactSliderRow("黑色色阶", (a.blacks*100).roundToInt().toString(), a.blacks, 0f, -1f..1f) { v -> change { copy(blacks=v) } }
                    CompactSliderRow("对比度", (a.contrast*100).roundToInt().toString(), a.contrast, 0f, -1f..1f) { v -> change { copy(contrast=v) } }
                    CompactSliderRow("亮度", (a.brightness*100).roundToInt().toString(), a.brightness, 0f, -1f..1f) { v -> change { copy(brightness=v) } }
                    CompactSliderRow("光感", (a.brilliance*100).roundToInt().toString(), a.brilliance, 0f, -1f..1f) { v -> change { copy(brilliance=v) } }
                }
                "色彩" -> {
                    var activeBand by remember { mutableStateOf(HslBand.ORANGE) }
                    CompactSliderRow("色温", String.format("%+.0f", state.settings.warmth * 100f), state.settings.warmth, 0f, -1f..1f) { v -> update { it.copy(warmth = v) } }
                    CompactSliderRow("色调 青/品", String.format("%+.0f", state.settings.tint * 100f), state.settings.tint, 0f, -1f..1f) { v -> update { it.copy(tint = v) } }
                    CompactSliderRow("自然饱和度", (a.vibrance*100).roundToInt().toString(), a.vibrance, 0f, -1f..1f) { v -> change { copy(vibrance=v) } }
                    CompactSliderRow("饱和度", (a.saturation*100).roundToInt().toString(), a.saturation, 0f, -1f..1f) { v -> change { copy(saturation=v) } }
                    Spacer(Modifier.height(6.dp))
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Text("HSL 分色", color = DarkroomColors.TextSecondary, fontSize = 11.sp, modifier = Modifier.weight(1f))
                        if (!a.safeHsl.isNeutral()) {
                            Text(
                                "重置分色",
                                color = DarkroomColors.AmberAccent,
                                fontSize = 10.sp,
                                modifier = Modifier.clickable { change { copy(hsl = com.lx3.mfilm.model.HslAdjustments()) } }
                            )
                        }
                    }
                    Spacer(Modifier.height(5.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(5.dp), modifier = Modifier.fillMaxWidth()) {
                        HslBand.entries.forEach { band ->
                            val sel = activeBand == band
                            val mod = !a.safeHsl.channel(band).isNeutral()
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = if (sel) DarkroomColors.AmberDim else DarkroomColors.BgRaised,
                                border = BorderStroke(if (sel) 1.dp else 0.7.dp, if (sel) band.swatch else DarkroomColors.BorderHairline),
                                modifier = Modifier.weight(1f).clickable { activeBand = band }
                            ) {
                                Row(
                                    modifier = Modifier.padding(vertical = 5.dp),
                                    horizontalArrangement = Arrangement.Center,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(Modifier.size(7.dp).clip(CircleShape).background(band.swatch))
                                    Spacer(Modifier.width(3.dp))
                                    Text(
                                        band.label,
                                        color = if (sel || mod) DarkroomColors.TextPrimary else DarkroomColors.TextMuted,
                                        fontSize = 10.sp,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                    val ch = a.safeHsl.channel(activeBand)
                    CompactSliderRow("色相", String.format("%+.0f", ch.hue * 100f), ch.hue, 0f, -1f..1f) { v ->
                        change { copy(hsl = safeHsl.withChannel(activeBand, ch.copy(hue = v))) }
                    }
                    CompactSliderRow("饱和度", String.format("%+.0f", ch.sat * 100f), ch.sat, 0f, -1f..1f) { v ->
                        change { copy(hsl = safeHsl.withChannel(activeBand, ch.copy(sat = v))) }
                    }
                    CompactSliderRow("明度", String.format("%+.0f", ch.lum * 100f), ch.lum, 0f, -1f..1f) { v ->
                        change { copy(hsl = safeHsl.withChannel(activeBand, ch.copy(lum = v))) }
                    }
                }
                "质感" -> {
                    CompactSliderRow("清晰度", (a.clarity*100).roundToInt().toString(), a.clarity, 0f, -1f..1f) { v -> change { copy(clarity=v) } }
                    CompactSliderRow("褪色抬黑", (a.fade*100).roundToInt().toString(), a.fade, 0f, 0f..1f) { v -> change { copy(fade=v) } }
                    CompactSliderRow("彩色降噪", (a.chromaNoise*100).roundToInt().toString(), a.chromaNoise, 0f, 0f..1f) { v -> change { copy(chromaNoise=v) } }
                    CompactSliderRow("锐化", (a.sharpness*100).roundToInt().toString(), a.sharpness, 0f, 0f..1f) { v -> change { copy(sharpness=v) } }
                }
                "人像" -> {
                    if(state.face != null) {
                        val allFaces = state.face.allFaces()
                        val skipped = a.safeSkippedFaceIndices
                        if (allFaces.isNotEmpty()) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text("选脸 (${allFaces.size - skipped.size}/${allFaces.size})", color = DarkroomColors.TextSecondary, fontSize = 11.sp)
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(5.dp), modifier = Modifier.weight(1f)) {
                                    items(allFaces.indices.toList()) { idx ->
                                        val isSkipped = idx in skipped
                                        Surface(
                                            shape = RoundedCornerShape(10.dp),
                                            color = if (!isSkipped) Color(0xFF1A3A2A) else DarkroomColors.BgRaised,
                                            border = BorderStroke(1.dp, if (!isSkipped) Color(0xFF35C47C) else DarkroomColors.BorderHairline),
                                            modifier = Modifier.clickable {
                                                change {
                                                    val next = if (idx in safeSkippedFaceIndices) safeSkippedFaceIndices - idx else safeSkippedFaceIndices + idx
                                                    copy(skippedFaceIndices = next)
                                                }
                                            }
                                        ) {
                                            Text(
                                                text = if (!isSkipped) "人像 ${idx + 1} ✓" else "人像 ${idx + 1} 跳过",
                                                color = if (!isSkipped) Color(0xFF6CE8A7) else DarkroomColors.TextMuted,
                                                fontSize = 10.sp,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        CompactSliderRow("轻磨皮", (a.smooth*100).roundToInt().toString(), a.smooth, 0f, 0f..1f) { v -> change { copy(smooth=v) } }
                        CompactSliderRow("瘦脸", (a.slim*100).roundToInt().toString(), a.slim, 0f, 0f..1f) { v -> change { copy(slim=v) } }
                        CompactSliderRow("收下颌", (a.jawTrim*100).roundToInt().toString(), a.jawTrim, 0f, 0f..1f) { v -> change { copy(jawTrim=v) } }
                    } else Text(if(state.detectingFace) "正在定位面部轮廓…" else "未检测到清晰人脸。可在下方手动调整腰部。",color=DarkroomColors.TextSecondary,fontSize=12.sp)
                    CompactSliderRow("局部收腰", (a.waist*100).roundToInt().toString(), a.waist, 0f, 0f..1f) { v -> change { copy(waist=v) } }
                    CompactSliderRow("腰部横位置", (a.waistX*100).roundToInt().toString(), a.waistX, .5f, 0f..1f) { v -> change { copy(waistX=v) } }
                    CompactSliderRow("腰部纵位置", (a.waistY*100).roundToInt().toString(), a.waistY, .6f, 0f..1f) { v -> change { copy(waistY=v) } }
                    Spacer(Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (liquifyActive) DarkroomColors.AmberAccent else DarkroomColors.BgRaised,
                            border = BorderStroke(1.dp, if (liquifyActive) DarkroomColors.AmberAccent else DarkroomColors.BorderHairline),
                            modifier = Modifier.springBounceClick(onClick = onToggleLiquify)
                        ) {
                            Text(
                                text = if (liquifyActive) "手动推拉中 · 直接在图上拖动" else "手动推拉 (手臂/腰/脸)",
                                color = if (liquifyActive) Color(0xFF141210) else DarkroomColors.AmberAccent,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                            )
                        }
                        if (a.safeLiquifyStrokes.isNotEmpty()) {
                            Text(
                                text = "撤销(${a.safeLiquifyStrokes.size})",
                                color = DarkroomColors.TextPrimary,
                                fontSize = 11.sp,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(DarkroomColors.BgRaised)
                                    .clickable { change { copy(liquifyStrokes = safeLiquifyStrokes.dropLast(1)) } }
                                    .padding(horizontal = 8.dp, vertical = 5.dp)
                            )
                            Text(
                                text = "清空",
                                color = DarkroomColors.TextMuted,
                                fontSize = 11.sp,
                                modifier = Modifier
                                    .clickable { change { copy(liquifyStrokes = emptyList()) } }
                                    .padding(horizontal = 4.dp, vertical = 5.dp)
                            )
                        }
                    }
                    if (liquifyActive || a.safeLiquifyStrokes.isNotEmpty()) {
                        CompactSliderRow("推拉笔刷", "${(liquifyRadius * 100).roundToInt()}%", liquifyRadius, 0.12f, 0.04f..0.24f, onValueChange = onLiquifyRadiusChange)
                        CompactSliderRow("推拉力度", "${(liquifyStrength * 100).roundToInt()}%", liquifyStrength, 0.65f, 0.15f..1.0f, onValueChange = onLiquifyStrengthChange)
                    }
                }
            }
        }
    }
}

