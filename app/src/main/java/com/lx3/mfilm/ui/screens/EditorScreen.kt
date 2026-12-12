package com.lx3.mfilm.ui.screens

import com.lx3.mfilm.model.PhotoAdjustments
import android.graphics.Bitmap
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.Compare
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lx3.mfilm.model.AppPreferences
import com.lx3.mfilm.model.BwColorFilter
import com.lx3.mfilm.model.DevelopSettings
import com.lx3.mfilm.model.FilmCategory
import com.lx3.mfilm.model.FilmFrameStyle
import com.lx3.mfilm.model.FilmStock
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
    onBack: () -> Unit,
    onNavigatePhoto: (Int) -> Unit,
    onSelectCategory: (FilmCategory) -> Unit,
    onSelectFilm: (Int) -> Unit,
    onToggleFavoriteFilm: (String) -> Unit,
    onToggleFavoritePaper: (PrintPaperProfile) -> Unit,
    onSetPanelMode: (EditorPanelMode) -> Unit,
    onToggleImmersive: () -> Unit,
    onUpdateSettings: ((DevelopSettings) -> DevelopSettings) -> Unit,
    onReset: () -> Unit,
    onCompareOriginal: (Boolean) -> Unit,
    onSaveRecipe: suspend (String) -> String?,
    onExport: () -> Unit
) {
    var naming by remember { mutableStateOf(false) }
    if(naming) RecipeNameDialog("保存为配方","",onSaveRecipe) { naming=false }
    val activeStock = filmStocks.firstOrNull { it.index == state.settings.filmIndex } ?: filmStocks.first()
    val haptic = LocalHapticFeedback.current
    var zoomScale by remember(state.activePhoto?.id) { mutableFloatStateOf(1f) }
    var panX by remember(state.activePhoto?.id) { mutableFloatStateOf(0f) }
    var panY by remember(state.activePhoto?.id) { mutableFloatStateOf(0f) }
    var swipeDragX by remember(state.activePhoto?.id) { mutableFloatStateOf(0f) }
    var section by remember { mutableStateOf("构图") }
    val framed = state.settings.frameStyle != FilmFrameStyle.NONE
    val composingCrop = framed || (state.panelMode == EditorPanelMode.ADJUST && section == "构图")
    androidx.compose.runtime.LaunchedEffect(composingCrop) { zoomScale=1f; panX=0f; panY=0f }
    val animatedSwipeX by animateFloatAsState(
        targetValue = swipeDragX,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "swipe_drag_x"
    )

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
                .pointerInput(state.activePhoto?.id, state.activePhotoIndex, state.totalCameraPhotos, composingCrop, framed) {
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false)
                        var dragAccumX = 0f
                        var didMultiTouch = false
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
                                val panChange = event.calculatePan()
                                if (zoomScale > 1.02f) {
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

                        if (!didMultiTouch && zoomScale <= 1.02f && state.totalCameraPhotos > 1) {
                            if (dragAccumX < -95f && state.activePhotoIndex < state.totalCameraPhotos - 1) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onNavigatePhoto(1)
                            } else if (dragAccumX > 95f && state.activePhotoIndex > 0) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onNavigatePhoto(-1)
                            }
                        }
                        swipeDragX = 0f
                    }
                }
                .pointerInput(state.activePhoto?.id, composingCrop) {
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
                Image(
                    bitmap = state.previewBitmap.asImageBitmap(),
                    contentDescription = "暗房预览",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(
                            top = if (state.isImmersiveMode) 0.dp else 82.dp,
                            bottom = if (state.isImmersiveMode) 0.dp else 284.dp
                        )
                        .graphicsLayer(
                            scaleX = zoomScale,
                            scaleY = zoomScale,
                            translationX = panX + animatedSwipeX,
                            translationY = panY
                        )
                )
            }
            if (state.isLoadingPhoto) {
                CircularProgressIndicator(
                    color = DarkroomColors.AmberAccent,
                    strokeWidth = 2.dp,
                    modifier = Modifier.size(30.dp)
                )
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
                IconButton(onClick = onBack, modifier = Modifier.size(38.dp)) {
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

                // Mechanical Film-Back Frame Counter (e.g. 01 / 05) when swiping camera roll
                if (state.totalCameraPhotos > 1 && state.activePhotoIndex >= 0) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = DarkroomColors.BgRaised,
                        border = BorderStroke(0.6.dp, DarkroomColors.BorderHairline)
                    ) {
                        Text(
                            text = String.format("%02d / %02d", state.activePhotoIndex + 1, state.totalCameraPhotos),
                            color = DarkroomColors.TextSecondary,
                            fontSize = 10.sp,
                            fontFamily = FontFamily.Monospace,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                }

                androidx.compose.material3.TextButton(onClick={naming=true},enabled=state.previewBitmap!=null && !state.isLoadingPhoto) { Text("存配方",color=DarkroomColors.AmberAccent) }
                Button(
                    onClick = onExport,
                    enabled = !state.isExporting && state.previewBitmap != null,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = DarkroomColors.AmberAccent,
                        contentColor = Color(0xFF14120F)
                    ),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 0.dp),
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

        // 3. Thumb-Zone Semi-Transparent Original/Film Compare Pill (lower-right, right above film dock!)
        AnimatedVisibility(
            visible = !state.isImmersiveMode && state.previewBitmap != null,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .navigationBarsPadding()
                .padding(end = 16.dp, bottom = 292.dp)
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
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(top = 10.dp, bottom = 10.dp)
                ) {
                    when (state.panelMode) {
                        EditorPanelMode.ADJUST -> AdjustmentPanel(state,onUpdateSettings,section) { section=it }
                        EditorPanelMode.FILM -> {
                            FilmRollDockPanel(
                                state = state,
                                filmStocks = filmStocks,
                                favoriteFilmKeys = preferences.favoriteFilmKeys,
                                onSelectCategory = onSelectCategory,
                                onSelectFilm = onSelectFilm,
                                onToggleFavoriteFilm = onToggleFavoriteFilm
                            )
                        }
                        EditorPanelMode.DARKROOM -> {
                            DarkroomAdjustPanel(
                                settings = state.settings,
                                isMonoFilm = activeStock.isMono,
                                onUpdateSettings = onUpdateSettings
                            )
                        }
                        EditorPanelMode.PHYSICS -> {
                            OpticsAndPaperPanel(
                                settings = state.settings,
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
                                EditorPanelMode.DARKROOM to "暗房",
                                EditorPanelMode.PHYSICS to "光学",
                                EditorPanelMode.ADJUST to "调节"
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
}

@Composable
private fun FilmRollDockPanel(
    state: EditorUiState,
    filmStocks: List<FilmStock>,
    favoriteFilmKeys: Set<String>,
    onSelectCategory: (FilmCategory) -> Unit,
    onSelectFilm: (Int) -> Unit,
    onToggleFavoriteFilm: (String) -> Unit
) {
    val visibleStocks = remember(filmStocks, state.selectedCategory, favoriteFilmKeys) {
        when (state.selectedCategory) {
            FilmCategory.FAVORITES -> filmStocks.filter { it.key in favoriteFilmKeys }.ifEmpty { filmStocks }
            FilmCategory.ALL -> filmStocks
            else -> filmStocks.filter { it.category == state.selectedCategory }
        }
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        LazyRow(
            contentPadding = PaddingValues(horizontal = 18.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            items(FilmCategory.entries) { cat ->
                val active = cat == state.selectedCategory
                Text(
                    text = cat.label,
                    color = if (active) DarkroomColors.AmberAccent else DarkroomColors.TextMuted,
                    fontSize = 12.sp,
                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                    modifier = Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .background(if (active) DarkroomColors.AmberDim else Color.Transparent)
                        .springBounceClick { onSelectCategory(cat) }
                        .padding(horizontal = 11.dp, vertical = 4.dp)
                )
            }
        }

        Spacer(Modifier.height(6.dp))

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

@Composable
private fun DarkroomAdjustPanel(
    settings: DevelopSettings,
    isMonoFilm: Boolean,
    onUpdateSettings: ((DevelopSettings) -> DevelopSettings) -> Unit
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
            label = "曝光 EV",
            valueText = String.format("%+.1f", settings.exposureEv),
            value = settings.exposureEv,
            defaultValue = 0f,
            range = -2f..2f,
            onValueChange = { v -> onUpdateSettings { it.copy(exposureEv = v) } }
        )
        CompactSliderRow(
            label = "迫冲 Push",
            valueText = String.format("%+.1f 档", settings.pushStops),
            value = settings.pushStops,
            defaultValue = 0f,
            range = -1f..3f,
            onValueChange = { v -> onUpdateSettings { it.copy(pushStops = v) } }
        )
        CompactSliderRow(
            label = "色温",
            valueText = String.format("%+.0f", settings.warmth * 100f),
            value = settings.warmth,
            defaultValue = 0f,
            range = -1f..1f,
            onValueChange = { v -> onUpdateSettings { it.copy(warmth = v) } }
        )
        CompactSliderRow(
            label = "色调 青/品",
            valueText = String.format("%+.0f", settings.tint * 100f),
            value = settings.tint,
            defaultValue = 0f,
            range = -1f..1f,
            onValueChange = { v -> onUpdateSettings { it.copy(tint = v) } }
        )
        CompactSliderRow(
            label = "镜头暗角",
            valueText = "${(settings.vignetteScale * 100).roundToInt()}%",
            value = settings.vignetteScale,
            defaultValue = 1.0f,
            range = 0f..2f,
            onValueChange = { v -> onUpdateSettings { it.copy(vignetteScale = v) } }
        )
    }
}

@Composable
private fun OpticsAndPaperPanel(
    settings: DevelopSettings,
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
                            Icon(
                                imageVector = if (isFav) Icons.Filled.Star else Icons.Outlined.StarBorder,
                                contentDescription = "收藏相纸",
                                tint = if (isFav) DarkroomColors.AmberAccent else DarkroomColors.TextMuted,
                                modifier = Modifier
                                    .size(13.dp)
                                    .clickable { onToggleFavoritePaper(paper) }
                            )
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
            label = "高光红晕",
            valueText = "${(settings.halationScale * 100).roundToInt()}%",
            value = settings.halationScale,
            defaultValue = 1.0f,
            range = 0f..2.5f,
            onValueChange = { v -> onUpdateSettings { it.copy(halationScale = v) } }
        )
        CompactSliderRow(
            label = "光晕阈值",
            valueText = String.format("%+.0f", settings.halationThreshold * 100f),
            value = settings.halationThreshold,
            defaultValue = 0f,
            range = -0.35f..0.35f,
            onValueChange = { v -> onUpdateSettings { it.copy(halationThreshold = v) } }
        )
        CompactSliderRow(
            label = "高光柔光",
            valueText = "${(settings.bloomScale * 100).roundToInt()}%",
            value = settings.bloomScale,
            defaultValue = 0f,
            range = 0f..1.5f,
            onValueChange = { v -> onUpdateSettings { it.copy(bloomScale = v) } }
        )
        CompactSliderRow(
            label = "银盐颗粒",
            valueText = "${(settings.grainScale * 100).roundToInt()}%",
            value = settings.grainScale,
            defaultValue = 1.0f,
            range = 0f..2.2f,
            onValueChange = { v -> onUpdateSettings { it.copy(grainScale = v) } }
        )
        CompactSliderRow(
            label = "颗粒大小",
            valueText = String.format("%.1fx", settings.grainSize),
            value = settings.grainSize,
            defaultValue = 1.0f,
            range = 0.5f..2.0f,
            onValueChange = { v -> onUpdateSettings { it.copy(grainSize = v) } }
        )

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
    var wasAtDefault by remember { mutableStateOf(abs(value - defaultValue) < 0.02f) }
    val snapZone = (range.endInclusive - range.start) * 0.022f

    Row(
        modifier = Modifier.fillMaxWidth().height(34.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            color = if (abs(value - defaultValue) > 0.02f) DarkroomColors.AmberAccent else DarkroomColors.TextSecondary,
            fontSize = 11.sp,
            modifier = Modifier
                .width(68.dp)
                .pointerInput(defaultValue) {
                    detectTapGestures(
                        onDoubleTap = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onValueChange(defaultValue)
                        }
                    )
                }
        )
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
                thumbColor = DarkroomColors.AmberAccent,
                activeTrackColor = DarkroomColors.AmberAccent,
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
private fun AdjustmentPanel(state: EditorUiState, update: ((DevelopSettings) -> DevelopSettings) -> Unit, section: String, select: (String)->Unit) {
    val a = state.settings.adjustments
    fun change(edit: PhotoAdjustments.()->PhotoAdjustments) = update { it.copy(adjustments=it.adjustments.edit()) }
    Column(Modifier.fillMaxWidth().height(176.dp).padding(horizontal=16.dp)) {
        Row(horizontalArrangement=Arrangement.spacedBy(12.dp)) {
            listOf("构图","光色","细节","人像").forEach { label ->
                Text(label, Modifier.clickable { select(label) }.padding(vertical=8.dp), color=if(section==label) DarkroomColors.AmberAccent else Color.White)
            }
        }
        Column(Modifier.verticalScroll(rememberScrollState())) {
            when(section) {
                "构图" -> {
                    LazyRow(horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                        items(listOf("原幅" to 0f,"1:1" to 1f,"4:5" to .8f,"3:2" to 1.5f,"16:9" to 16f/9)) { (label,ratio) ->
                            Text(label, Modifier.clickable { change { copy(ratio=ratio) } }.padding(vertical=6.dp),color=if(a.ratio==ratio) DarkroomColors.AmberAccent else Color.White)
                        }
                    }
                    Text("拖动调整位置，双指缩放。已选边框时调整框内照片。",color=Color.LightGray,fontSize=11.sp)
                    CompactSliderRow("裁切缩放 %", (a.zoom*100).roundToInt().toString(), a.zoom, 1f, 1f..3f) { v -> change { copy(zoom=v) } }
                    Text("复位构图",Modifier.clickable { change { copy(ratio=0f,x=0f,y=0f,zoom=1f,frameX=0f,frameY=0f,frameZoom=1f) } }.padding(8.dp),color=DarkroomColors.AmberAccent)
                }
                "光色" -> {
                    CompactSliderRow("曝光 EV","%.1f".format(state.settings.exposureEv),state.settings.exposureEv,0f,-2f..2f) { v -> update { it.copy(exposureEv=v) } }
                    CompactSliderRow("亮度", (a.brightness*100).roundToInt().toString(), a.brightness, 0f, -1f..1f) { v -> change { copy(brightness=v) } }
                    CompactSliderRow("光感", (a.brilliance*100).roundToInt().toString(), a.brilliance, 0f, -1f..1f) { v -> change { copy(brilliance=v) } }
                    CompactSliderRow("对比度", (a.contrast*100).roundToInt().toString(), a.contrast, 0f, -1f..1f) { v -> change { copy(contrast=v) } }
                    CompactSliderRow("饱和度", (a.saturation*100).roundToInt().toString(), a.saturation, 0f, -1f..1f) { v -> change { copy(saturation=v) } }
                    CompactSliderRow("自然饱和度", (a.vibrance*100).roundToInt().toString(), a.vibrance, 0f, -1f..1f) { v -> change { copy(vibrance=v) } }
                    CompactSliderRow("高光", (a.highlights*100).roundToInt().toString(), a.highlights, 0f, -1f..1f) { v -> change { copy(highlights=v) } }
                    CompactSliderRow("阴影", (a.shadows*100).roundToInt().toString(), a.shadows, 0f, -1f..1f) { v -> change { copy(shadows=v) } }
                    CompactSliderRow("色温",(state.settings.warmth*100).roundToInt().toString(),state.settings.warmth,0f,-1f..1f) { v -> update { it.copy(warmth=v) } }
                    CompactSliderRow("色调",(state.settings.tint*100).roundToInt().toString(),state.settings.tint,0f,-1f..1f) { v -> update { it.copy(tint=v) } }
                }
                "细节" -> { CompactSliderRow("锐化", (a.sharpness*100).roundToInt().toString(), a.sharpness, 0f, 0f..1f) { v -> change { copy(sharpness=v) } } }
                "人像" -> {
                    if(state.face != null) {
                        CompactSliderRow("轻磨皮", (a.smooth*100).roundToInt().toString(), a.smooth, 0f, 0f..1f) { v -> change { copy(smooth=v) } }
                        CompactSliderRow("瘦脸", (a.slim*100).roundToInt().toString(), a.slim, 0f, 0f..1f) { v -> change { copy(slim=v) } }
                    } else Text("未检测到清晰人脸。可在下方手动调整腰部。",color=Color.LightGray,fontSize=12.sp)
                    CompactSliderRow("局部收腰", (a.waist*100).roundToInt().toString(), a.waist, 0f, 0f..1f) { v -> change { copy(waist=v) } }
                    CompactSliderRow("腰部横位置", (a.waistX*100).roundToInt().toString(), a.waistX, .5f, 0f..1f) { v -> change { copy(waistX=v) } }
                    CompactSliderRow("腰部纵位置", (a.waistY*100).roundToInt().toString(), a.waistY, .6f, 0f..1f) { v -> change { copy(waistY=v) } }
                }
            }
        }
    }
}
