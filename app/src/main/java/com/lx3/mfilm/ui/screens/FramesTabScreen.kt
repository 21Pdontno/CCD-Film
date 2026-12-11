package com.lx3.mfilm.ui.screens

import android.graphics.Bitmap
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.OpenWith
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material.icons.outlined.Style
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lx3.mfilm.model.CameraPhotoItem
import com.lx3.mfilm.model.FilmFrameStyle
import com.lx3.mfilm.ui.FrameStudioState
import com.lx3.mfilm.ui.components.FrameStyleMiniCard
import com.lx3.mfilm.ui.components.springBounceClick
import com.lx3.mfilm.ui.theme.DarkroomColors
import kotlin.math.abs

@Composable
fun FramesTabScreen(
    state: FrameStudioState,
    cameraPhotos: List<CameraPhotoItem>,
    thumbnails: Map<String, Bitmap>,
    onRequestThumb: (CameraPhotoItem) -> Unit,
    onSelectCameraPhoto: (CameraPhotoItem) -> Unit,
    onPickLocalPhotoForFrame: () -> Unit,
    onSelectStyle: (FilmFrameStyle) -> Unit,
    onToggleWatermark: (Boolean) -> Unit,
    onPanZoomFrame: (Float, Float, Float) -> Unit,
    onResetFrameCrop: () -> Unit,
    onCaptionChange: (String) -> Unit,
    onExportFramed: () -> Unit
) {
    val isCropModified = abs(state.cropOffsetX) > 0.01f || abs(state.cropOffsetY) > 0.01f || state.cropZoom > 1.02f
    val supportsWatermark = state.selectedStyle in setOf(
        FilmFrameStyle.POLAROID_600,
        FilmFrameStyle.INSTAX_MINI,
        FilmFrameStyle.SLIDE_MOUNT, FilmFrameStyle.ALBUMEN_CARD,
        FilmFrameStyle.GALLERY_EXIF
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
                        bitmap = state.previewBitmap.asImageBitmap(),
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
                            text = "宝丽来 · 拍立得 · 反转片 · 35mm · 画廊白边",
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
                items(cameraPhotos.take(20), key = { it.id }) { item ->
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
                                bitmap = bmp.asImageBitmap(),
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
                    FilmFrameStyle.INSTAX_MINI,
                    FilmFrameStyle.SLIDE_MOUNT, FilmFrameStyle.ALBUMEN_CARD,
                    FilmFrameStyle.FILM_35MM,
                    FilmFrameStyle.GALLERY_EXIF,
                    FilmFrameStyle.NONE
                )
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
