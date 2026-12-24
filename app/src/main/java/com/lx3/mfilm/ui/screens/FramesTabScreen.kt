package com.lx3.mfilm.ui.screens

import com.lx3.mfilm.platform.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.FileUpload
import androidx.compose.material.icons.outlined.OpenWith
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material.icons.outlined.Style
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lx3.mfilm.model.CameraPhotoItem
import com.lx3.mfilm.model.DiyFrameAspect
import com.lx3.mfilm.model.DiyFrameBackdrop
import com.lx3.mfilm.model.DiyFrameConfig
import com.lx3.mfilm.model.FilmFrameStyle
import com.lx3.mfilm.model.FilmStock
import com.lx3.mfilm.ui.FrameStudioState
import com.lx3.mfilm.ui.components.FrameStyleMiniCard
import com.lx3.mfilm.ui.components.springBounceClick
import com.lx3.mfilm.ui.theme.DarkroomColors
import kotlin.math.abs

@Composable
fun FramesTabScreen(
    state: FrameStudioState,
    cameraPhotos: List<CameraPhotoItem>,
    filmStocks: List<FilmStock>,
    thumbnails: Map<String, Bitmap>,
    onRequestThumb: (CameraPhotoItem) -> Unit,
    onSelectCameraPhoto: (CameraPhotoItem) -> Unit,
    onPickLocalPhotoForFrame: () -> Unit,
    onSelectFilm: (Int) -> Unit,
    onSelectStyle: (FilmFrameStyle) -> Unit,
    onUpdateDiyFrame: ((DiyFrameConfig) -> DiyFrameConfig) -> Unit,
    onImportDiyPng: () -> Unit,
    onToggleWatermark: (Boolean) -> Unit,
    onPanZoomFrame: (Float, Float, Float) -> Unit,
    onResetFrameCrop: () -> Unit,
    onCaptionChange: (String) -> Unit,
    onExportFramed: () -> Unit
) {
    val isCropModified = abs(state.cropOffsetX) > 0.01f || abs(state.cropOffsetY) > 0.01f || state.cropZoom > 1.02f
    val supportsWatermark = state.selectedStyle !in setOf(
        FilmFrameStyle.NONE,
        FilmFrameStyle.FILM_35MM,
        FilmFrameStyle.DARKROOM_FILED
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(DarkroomColors.BgGround)
    ) {
        // Clean Top Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "边框",
                color = DarkroomColors.TextPrimary,
                fontSize = 21.sp,
                fontWeight = FontWeight.SemiBold,
                fontFamily = FontFamily.Serif,
                modifier = Modifier.weight(1f)
            )

            Surface(
                shape = RoundedCornerShape(18.dp),
                color = DarkroomColors.BgRaised,
                border = BorderStroke(1.dp, DarkroomColors.BorderHairline),
                modifier = Modifier.springBounceClick(onClick = onPickLocalPhotoForFrame)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.PhotoLibrary,
                        contentDescription = "选图",
                        tint = DarkroomColors.TextPrimary,
                        modifier = Modifier.size(15.dp)
                    )
                    Text("选图", color = DarkroomColors.TextPrimary, fontSize = 12.sp)
                }
            }

            Spacer(Modifier.width(8.dp))

            Button(
                onClick = onExportFramed,
                enabled = state.previewBitmap != null && !state.isExporting,
                colors = ButtonDefaults.buttonColors(
                    containerColor = DarkroomColors.AmberAccent,
                    contentColor = Color(0xFF14120F),
                    disabledContainerColor = DarkroomColors.BgRaised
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

        // Interactive Showcase Stage: drag & pinch to reposition photo inside the frame aperture!
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(horizontal = 18.dp, vertical = 6.dp)
                .wheelZoom { if(state.selectedStyle!=FilmFrameStyle.NONE) onPanZoomFrame(0f,0f,it) }
                .pointerInput(state.selectedStyle, state.sourceName) {
                    if (state.selectedStyle != FilmFrameStyle.NONE) {
                        detectTransformGestures { _, pan, zoom, _ ->
                            val normDx = pan.x / (size.width.coerceAtLeast(1) * 0.42f)
                            val normDy = pan.y / (size.height.coerceAtLeast(1) * 0.42f)
                            onPanZoomFrame(normDx, normDy, zoom)
                        }
                    }
                }
                .pointerInput(state.selectedStyle) {
                    if (state.selectedStyle != FilmFrameStyle.NONE) {
                        detectTapGestures(onDoubleTap = { onResetFrameCrop() })
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            when {
                state.isLoading -> {
                    CircularProgressIndicator(
                        color = DarkroomColors.AmberAccent,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(28.dp)
                    )
                }
                state.previewBitmap != null -> {
                    Image(
                        bitmap = state.previewBitmap.displayImage(),
                        contentDescription = state.selectedStyle.label,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize()
                    )

                    // Subtle framing hint or reset-crop chip at bottom-right of stage
                    if (state.selectedStyle != FilmFrameStyle.NONE) {
                        if (isCropModified) {
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = Color(0xB8181715),
                                border = BorderStroke(0.8.dp, DarkroomColors.AmberAccent.copy(alpha = 0.6f)),
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .padding(6.dp)
                                    .springBounceClick(onClick = onResetFrameCrop)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        Icons.Outlined.RestartAlt,
                                        contentDescription = "重置构图",
                                        tint = DarkroomColors.AmberAccent,
                                        modifier = Modifier.size(13.dp)
                                    )
                                    Text("重置构图", color = DarkroomColors.AmberAccent, fontSize = 10.sp)
                                }
                            }
                        } else {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = Color(0x7A141312),
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .padding(6.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        Icons.Outlined.OpenWith,
                                        contentDescription = null,
                                        tint = DarkroomColors.TextSecondary.copy(alpha = 0.8f),
                                        modifier = Modifier.size(11.dp)
                                    )
                                    Text(
                                        "可拖拽/缩放框内照片",
                                        color = DarkroomColors.TextSecondary.copy(alpha = 0.85f),
                                        fontSize = 10.sp
                                    )
                                }
                            }
                        }
                    }
                }
                else -> {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.clickable(onClick = onPickLocalPhotoForFrame)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Style,
                            contentDescription = null,
                            tint = DarkroomColors.TextMuted,
                            modifier = Modifier.size(40.dp)
                        )
                        Spacer(Modifier.height(12.dp))
                        Text(
                            text = "选择一张照片开始装裱",
                            color = DarkroomColors.TextSecondary,
                            fontSize = 14.sp
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "宝丽来 · 拍立得 · 反转片 · 蛋白纸托 · 35mm · 画廊白边",
                            color = DarkroomColors.TextMuted,
                            fontSize = 12.sp
                        )
                    }
                }
            }
        }

        // Quick camera photo switcher strip
        if (cameraPhotos.isNotEmpty()) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 18.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.padding(vertical = 6.dp)
            ) {
                items(cameraPhotos, key = { it.id }) { item ->
                    LaunchedEffect(item.id) { onRequestThumb(item) }
                    val bmp = thumbnails[item.id]
                    val isCur = item.baseName == state.sourceName
                    Box(
                        modifier = Modifier
                            .size(42.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(DarkroomColors.BgSurface)
                            .border(
                                width = if (isCur) 1.5.dp else 0.5.dp,
                                color = if (isCur) DarkroomColors.AmberAccent else DarkroomColors.BorderHairline,
                                shape = RoundedCornerShape(6.dp)
                            )
                            .clickable { onSelectCameraPhoto(item) }
                    ) {
                        if (bmp != null) {
                            Image(
                                bitmap = bmp.displayImage(),
                                contentDescription = item.baseName,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                    }
                }
            }
        }

        // Bottom Frame Picker Dock
        Surface(
            color = DarkroomColors.BgSurface,
            shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
            border = BorderStroke(0.5.dp, DarkroomColors.BorderHairline),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 14.dp, bottom = 12.dp)
            ) {
                val orderedStyles = listOf(
                    FilmFrameStyle.POLAROID_600,
                    FilmFrameStyle.POLAROID_BLACK,
                    FilmFrameStyle.INSTAX_MINI,
                    FilmFrameStyle.INSTAX_WIDE,
                    FilmFrameStyle.FILM_120_6X6,
                    FilmFrameStyle.FILM_35MM,
                    FilmFrameStyle.DARKROOM_FILED,
                    FilmFrameStyle.SLIDE_MOUNT,
                    FilmFrameStyle.ALBUMEN_CARD,
                    FilmFrameStyle.GALLERY_EXIF,
                    FilmFrameStyle.BLUR_GLASS,
                    FilmFrameStyle.DIY_CUSTOM,
                    FilmFrameStyle.NONE
                )
                // Quick film stock selector strip right inside Frame Studio
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.padding(bottom = 8.dp)
                ) {
                    item {
                        val active = state.selectedFilmIndex < 0
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (active) DarkroomColors.AmberDim else DarkroomColors.BgRaised,
                            border = BorderStroke(0.8.dp, if (active) DarkroomColors.AmberAccent else DarkroomColors.BorderHairline),
                            modifier = Modifier.springBounceClick { onSelectFilm(-99) }
                        ) {
                            Text(
                                text = "原片",
                                color = if (active) DarkroomColors.AmberAccent else DarkroomColors.TextSecondary,
                                fontSize = 11.sp,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    }
                    items(filmStocks, key = { it.key }) { stock ->
                        val active = state.selectedFilmIndex == stock.index
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (active) DarkroomColors.AmberDim else DarkroomColors.BgRaised,
                            border = BorderStroke(0.8.dp, if (active) DarkroomColors.AmberAccent else DarkroomColors.BorderHairline),
                            modifier = Modifier.springBounceClick { onSelectFilm(stock.index) }
                        ) {
                            Text(
                                text = stock.shortName,
                                color = if (active) DarkroomColors.AmberAccent else DarkroomColors.TextSecondary,
                                fontSize = 11.sp,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(orderedStyles) { style ->
                        FrameStyleMiniCard(
                            style = style,
                            isSelected = style == state.selectedStyle,
                            onClick = { onSelectStyle(style) }
                        )
                    }
                }

                // DIY Frame Workshop Controls when DIY_CUSTOM is selected
                if (state.selectedStyle == FilmFrameStyle.DIY_CUSTOM) {
                    Spacer(Modifier.height(8.dp))
                    DiyFrameWorkshopBar(
                        config = state.diyFrame,
                        onUpdate = onUpdateDiyFrame,
                        onImportPng = onImportDiyPng
                    )
                }

                Spacer(Modifier.height(10.dp))

                // Description + 1-Tap Watermark Toggle Pill (for pure clean Polaroid/Instax borders!)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${state.selectedStyle.label} · ${state.selectedStyle.desc}",
                        color = DarkroomColors.TextSecondary,
                        fontSize = 11.sp,
                        modifier = Modifier.weight(1f)
                    )
                    if (supportsWatermark) {
                        Spacer(Modifier.width(8.dp))
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = if (state.showWatermark) DarkroomColors.AmberDim else DarkroomColors.BgRaised,
                            border = BorderStroke(
                                0.8.dp,
                                if (state.showWatermark) DarkroomColors.AmberAccent else DarkroomColors.BorderHairline
                            ),
                            modifier = Modifier.springBounceClick {
                                onToggleWatermark(!state.showWatermark)
                            }
                        ) {
                            Text(
                                text = if (state.showWatermark) "印字：开" else "印字：关",
                                color = if (state.showWatermark) DarkroomColors.AmberAccent else DarkroomColors.TextMuted,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    }
                }

                // Caption input only shown when watermark is ON
                if (supportsWatermark && state.showWatermark) {
                    Spacer(Modifier.height(8.dp))
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = DarkroomColors.BgRaised,
                        border = BorderStroke(1.dp, DarkroomColors.BorderHairline),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
                            .height(42.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 12.dp),
                            contentAlignment = Alignment.CenterStart
                        ) {
                            if (state.customCaption.isEmpty()) {
                                Text(
                                    text = "相框落款（选填，留空自动排印胶卷与日期）",
                                    color = DarkroomColors.TextSecondary.copy(alpha = 0.72f),
                                    fontSize = 12.sp,
                                    maxLines = 1
                                )
                            }
                            BasicTextField(
                                value = state.customCaption,
                                onValueChange = onCaptionChange,
                                singleLine = true,
                                textStyle = TextStyle(
                                    color = DarkroomColors.TextPrimary,
                                    fontSize = 13.sp
                                ),
                                cursorBrush = SolidColor(DarkroomColors.AmberAccent),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DiyFrameWorkshopBar(
    config: DiyFrameConfig,
    onUpdate: ((DiyFrameConfig) -> DiyFrameConfig) -> Unit,
    onImportPng: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .height(136.dp)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        // Backdrop & PNG import
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.weight(1f)
            ) {
                items(DiyFrameBackdrop.entries) { bg ->
                    val active = config.customPngPath == null && config.backdrop == bg
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (active) DarkroomColors.AmberDim else DarkroomColors.BgRaised,
                        border = BorderStroke(0.8.dp, if (active) DarkroomColors.AmberAccent else DarkroomColors.BorderHairline),
                        modifier = Modifier.clickable { onUpdate { it.copy(backdrop = bg, customPngPath = null) } }
                    ) {
                        Text(
                            text = bg.label,
                            color = if (active) DarkroomColors.AmberAccent else DarkroomColors.TextSecondary,
                            fontSize = 10.sp,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
            }
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = if (config.customPngPath != null) DarkroomColors.AmberDim else DarkroomColors.BgRaised,
                border = BorderStroke(0.8.dp, if (config.customPngPath != null) DarkroomColors.AmberAccent else DarkroomColors.BorderHairline),
                modifier = Modifier.clickable(onClick = onImportPng)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Icon(Icons.Outlined.FileUpload, contentDescription = null, tint = DarkroomColors.AmberAccent, modifier = Modifier.size(12.dp))
                    Text(if (config.customPngPath != null) "换PNG框" else "导入PNG", color = DarkroomColors.AmberAccent, fontSize = 10.sp)
                }
            }
        }

        // Aspect ratio + EXIF building block toggles
        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(DiyFrameAspect.entries) { asp ->
                val active = config.aspect == asp
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (active) DarkroomColors.AmberDim else DarkroomColors.BgRaised,
                    border = BorderStroke(0.8.dp, if (active) DarkroomColors.AmberAccent else DarkroomColors.BorderHairline),
                    modifier = Modifier.clickable { onUpdate { it.copy(aspect = asp) } }
                ) {
                    Text(asp.label, color = if (active) DarkroomColors.AmberAccent else DarkroomColors.TextSecondary, fontSize = 10.sp, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
                }
            }
            item {
                DiyToggleChip("阴影", config.showShadow) { onUpdate { it.copy(showShadow = !it.showShadow) } }
            }
            item {
                DiyToggleChip("机型", config.showCamera) { onUpdate { it.copy(showCamera = !it.showCamera) } }
            }
            item {
                DiyToggleChip("胶卷", config.showFilm) { onUpdate { it.copy(showFilm = !it.showFilm) } }
            }
            item {
                DiyToggleChip("EXIF", config.showExif) { onUpdate { it.copy(showExif = !it.showExif) } }
            }
            item {
                DiyToggleChip("日期", config.showDate) { onUpdate { it.copy(showDate = !it.showDate) } }
            }
        }

        // Compact sliders for Padding & Corner Radius
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.height(28.dp)) {
            Text("留白", color = DarkroomColors.TextSecondary, fontSize = 10.sp, modifier = Modifier.width(34.dp))
            Slider(
                value = config.paddingFraction,
                onValueChange = { v -> onUpdate { it.copy(paddingFraction = v) } },
                valueRange = 0.02f..0.16f,
                colors = SliderDefaults.colors(thumbColor = DarkroomColors.AmberAccent, activeTrackColor = DarkroomColors.AmberAccent),
                modifier = Modifier.weight(1f)
            )
            Text("圆角", color = DarkroomColors.TextSecondary, fontSize = 10.sp, modifier = Modifier.width(34.dp))
            Slider(
                value = config.cornerRadiusFraction,
                onValueChange = { v -> onUpdate { it.copy(cornerRadiusFraction = v) } },
                valueRange = 0f..0.06f,
                colors = SliderDefaults.colors(thumbColor = DarkroomColors.AmberAccent, activeTrackColor = DarkroomColors.AmberAccent),
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun DiyToggleChip(label: String, active: Boolean, onClick: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = if (active) DarkroomColors.AmberDim else DarkroomColors.BgRaised,
        border = BorderStroke(0.8.dp, if (active) DarkroomColors.AmberAccent else DarkroomColors.BorderHairline),
        modifier = Modifier.clickable(onClick = onClick)
    ) {
        Text(
            text = label,
            color = if (active) DarkroomColors.AmberAccent else DarkroomColors.TextMuted,
            fontSize = 10.sp,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        )
    }
}
