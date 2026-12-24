package com.lx3.mfilm.ui.screens

import com.lx3.mfilm.platform.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Compare
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material.icons.outlined.VolumeOff
import androidx.compose.material.icons.outlined.VolumeUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lx3.mfilm.model.AppPreferences
import com.lx3.mfilm.model.DevelopSettings
import com.lx3.mfilm.model.FilmCategory
import com.lx3.mfilm.model.FilmStock
import com.lx3.mfilm.model.PrintPaperProfile
import com.lx3.mfilm.ui.VideoStudioState
import com.lx3.mfilm.ui.components.SkeuomorphicFilmWheel
import com.lx3.mfilm.ui.components.springBounceClick
import com.lx3.mfilm.ui.theme.DarkroomColors

private fun formatVideoTime(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val m = totalSec / 60L
    val s = totalSec % 60L
    return String.format("%02d:%02d", m, s)
}

@Composable
fun VideoTabScreen(
    state: VideoStudioState,
    filmStocks: List<FilmStock>,
    preferences: AppPreferences,
    onPickVideo: () -> Unit,
    onSelectCategory: (FilmCategory) -> Unit,
    onSelectFilm: (Int) -> Unit,
    onToggleFavoriteFilm: (String) -> Unit,
    onUpdateSettings: ((DevelopSettings) -> DevelopSettings) -> Unit,
    onSeekMs: (Long) -> Unit,
    onTogglePlay: () -> Unit,
    onCompareOriginal: (Boolean) -> Unit,
    onToggleMute: () -> Unit,
    onToggle24fps: () -> Unit,
    onSetTrimStart: (Long) -> Unit,
    onSetTrimEnd: (Long) -> Unit,
    onExportVideo: () -> Unit,
    onCancelExport: () -> Unit
) {
    val visibleStocks = filmStocks.filter { it.matchesCategory(state.selectedCategory, preferences.favoriteFilmKeys) }
        .ifEmpty { filmStocks }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(DarkroomColors.BgGround)
    ) {
        // Top Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "视频暗房",
                    color = DarkroomColors.TextPrimary,
                    fontSize = 21.sp,
                    fontWeight = FontWeight.SemiBold,
                    fontFamily = FontFamily.Serif
                )
                if (state.sourceName.isNotBlank()) {
                    Text(
                        text = "${state.sourceName} · ${state.width}×${state.height} · ${String.format("%.0f", state.fps)}fps",
                        color = DarkroomColors.TextMuted,
                        fontSize = 10.sp,
                        fontFamily = FontFamily.Monospace,
                        maxLines = 1
                    )
                }
            }

            Surface(
                shape = RoundedCornerShape(18.dp),
                color = DarkroomColors.BgRaised,
                border = BorderStroke(1.dp, DarkroomColors.BorderHairline),
                modifier = Modifier.springBounceClick(onClick = onPickVideo)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(Icons.Outlined.VideoLibrary, contentDescription = "选视频", tint = DarkroomColors.AmberAccent, modifier = Modifier.size(15.dp))
                    Text("选视频", color = DarkroomColors.TextPrimary, fontSize = 12.sp)
                }
            }

            Spacer(Modifier.width(8.dp))

            Button(
                onClick = onExportVideo,
                enabled = state.sourcePath != null && state.exportProgress == null && !state.isLoading,
                colors = ButtonDefaults.buttonColors(
                    containerColor = DarkroomColors.AmberAccent,
                    contentColor = Color(0xFF14120F),
                    disabledContainerColor = DarkroomColors.BgRaised
                ),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 0.dp),
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.height(34.dp)
            ) {
                Text("导出", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            }
        }

        // Export progress bar
        if (state.exportProgress != null) {
            Surface(color = DarkroomColors.AmberDim, modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(horizontal = 18.dp, vertical = 8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = state.exportStatus ?: "正在渲染视频…",
                            color = DarkroomColors.TextPrimary,
                            fontSize = 12.sp,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = "取消",
                            color = DarkroomColors.AmberAccent,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.clickable(onClick = onCancelExport).padding(horizontal = 8.dp, vertical = 2.dp)
                        )
                    }
                    Spacer(Modifier.height(5.dp))
                    LinearProgressIndicator(
                        progress = { state.exportProgress.coerceIn(0f, 1f) },
                        color = DarkroomColors.AmberAccent,
                        trackColor = DarkroomColors.BgRaised,
                        modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp))
                    )
                }
            }
        }

        // Video Preview Stage
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(horizontal = 18.dp, vertical = 6.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(Color(0xFF0A0A09)),
            contentAlignment = Alignment.Center
        ) {
            when {
                state.isLoading -> {
                    CircularProgressIndicator(color = DarkroomColors.AmberAccent, strokeWidth = 2.dp, modifier = Modifier.size(28.dp))
                }
                state.previewBitmap != null -> {
                    Image(
                        bitmap = state.previewBitmap.displayImage(),
                        contentDescription = "视频胶片预览",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize()
                    )

                    if (state.isComparingOriginal) {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = Color.Black.copy(alpha = 0.72f),
                            modifier = Modifier.align(Alignment.TopCenter).padding(top = 10.dp)
                        ) {
                            Text("原片", color = DarkroomColors.AmberAccent, fontSize = 11.sp, modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp))
                        }
                    }

                    // Compare Original Pill
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = if (state.isComparingOriginal) DarkroomColors.AmberAccent else Color(0x99181715),
                        border = BorderStroke(0.8.dp, Color.White.copy(alpha = 0.18f)),
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(10.dp)
                            .pointerInput(Unit) {
                                detectTapGestures(
                                    onPress = {
                                        onCompareOriginal(true)
                                        try { tryAwaitRelease() } finally { onCompareOriginal(false) }
                                    }
                                )
                            }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                Icons.Outlined.Compare,
                                contentDescription = "按住对比原视频",
                                tint = if (state.isComparingOriginal) Color(0xFF14120F) else DarkroomColors.TextPrimary,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                "对比",
                                color = if (state.isComparingOriginal) Color(0xFF14120F) else DarkroomColors.TextPrimary,
                                fontSize = 11.sp
                            )
                        }
                    }
                }
                else -> {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.clickable(onClick = onPickVideo).padding(24.dp)
                    ) {
                        Icon(Icons.Outlined.Movie, contentDescription = null, tint = DarkroomColors.TextMuted, modifier = Modifier.size(44.dp))
                        Spacer(Modifier.height(12.dp))
                        Text("选择一段视频进入胶片暗房", color = DarkroomColors.TextSecondary, fontSize = 14.sp)
                        Spacer(Modifier.height(6.dp))
                        Text("支持 MP4 / MOV / 老 CCD 相机视频 · 动态银盐颗粒 · 原音保留", color = DarkroomColors.TextMuted, fontSize = 11.sp)
                    }
                }
            }
        }

        // Timeline Scrubber & Video Controls
        if (state.sourcePath != null && state.durationMs > 0L) {
            Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onTogglePlay, modifier = Modifier.size(36.dp)) {
                        Icon(
                            imageVector = if (state.isPlaying) Icons.Outlined.Pause else Icons.Outlined.PlayArrow,
                            contentDescription = if (state.isPlaying) "暂停" else "播放预览",
                            tint = DarkroomColors.AmberAccent
                        )
                    }
                    Text(
                        text = formatVideoTime(state.positionMs),
                        color = DarkroomColors.TextSecondary,
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace
                    )
                    Slider(
                        value = state.positionMs.toFloat().coerceIn(0f, state.durationMs.toFloat()),
                        onValueChange = { onSeekMs(it.toLong()) },
                        valueRange = 0f..state.durationMs.toFloat().coerceAtLeast(100f),
                        colors = SliderDefaults.colors(thumbColor = DarkroomColors.AmberAccent, activeTrackColor = DarkroomColors.AmberAccent),
                        modifier = Modifier.weight(1f).padding(horizontal = 6.dp)
                    )
                    Text(
                        text = formatVideoTime(state.durationMs),
                        color = DarkroomColors.TextMuted,
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace
                    )
                }

                // Quick Cinema Options: Mute, 24fps, Trim Start/End, Print Paper
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    item {
                        VideoChip(
                            label = if (state.muteAudio) "已静音" else "保留原声",
                            active = !state.muteAudio,
                            onClick = onToggleMute
                        )
                    }
                    item {
                        VideoChip(
                            label = "24fps 电影感",
                            active = state.cinema24fps,
                            onClick = onToggle24fps
                        )
                    }
                    item {
                        VideoChip(
                            label = "设为起点 (${formatVideoTime(state.trimStartMs)})",
                            active = state.trimStartMs > 0L,
                            onClick = { onSetTrimStart(state.positionMs) }
                        )
                    }
                    item {
                        val endVal = if (state.trimEndMs > 0L) state.trimEndMs else state.durationMs
                        VideoChip(
                            label = "设为终点 (${formatVideoTime(endVal)})",
                            active = state.trimEndMs in 1L until state.durationMs,
                            onClick = { onSetTrimEnd(state.positionMs) }
                        )
                    }
                    items(PrintPaperProfile.entries.take(7)) { paper ->
                        VideoChip(
                            label = paper.shortLabel,
                            active = state.settings.printPaper == paper,
                            onClick = { onUpdateSettings { it.copy(printPaper = paper) } }
                        )
                    }
                }
            }
        }

        // Bottom Film Stock Dock
        Surface(
            color = DarkroomColors.BgSurface,
            shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
            border = BorderStroke(0.5.dp, DarkroomColors.BorderHairline),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 10.dp)) {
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
                Spacer(Modifier.height(4.dp))
                SkeuomorphicFilmWheel(
                    stocks = visibleStocks,
                    selectedFilmIndex = state.settings.filmIndex,
                    favoriteFilmKeys = preferences.favoriteFilmKeys,
                    onSelectFilm = onSelectFilm,
                    onToggleFavorite = onToggleFavoriteFilm,
                    compact = true
                )
            }
        }
    }
}

@Composable
private fun VideoChip(label: String, active: Boolean, onClick: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (active) DarkroomColors.AmberDim else DarkroomColors.BgRaised,
        border = BorderStroke(0.8.dp, if (active) DarkroomColors.AmberAccent else DarkroomColors.BorderHairline),
        modifier = Modifier.springBounceClick(onClick = onClick)
    ) {
        Text(
            text = label,
            color = if (active) DarkroomColors.AmberAccent else DarkroomColors.TextSecondary,
            fontSize = 11.sp,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
        )
    }
}
