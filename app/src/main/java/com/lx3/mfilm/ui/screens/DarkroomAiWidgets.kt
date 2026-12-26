package com.lx3.mfilm.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lx3.mfilm.ai.AgentMode
import com.lx3.mfilm.ai.DarkroomJobRecord
import com.lx3.mfilm.ai.DarkroomLockDomain
import com.lx3.mfilm.ai.DarkroomWidgetType
import com.lx3.mfilm.ai.HistogramData
import com.lx3.mfilm.ai.PhotoAnalyzer
import com.lx3.mfilm.ai.ProjectMemoryBrief
import com.lx3.mfilm.model.BuiltinFilmStocks
import com.lx3.mfilm.model.DevelopSettings
import com.lx3.mfilm.model.FilmFrameStyle
import com.lx3.mfilm.model.FilmStock
import com.lx3.mfilm.model.HslBand
import com.lx3.mfilm.model.HslChannel
import com.lx3.mfilm.model.LightLeakStyle
import com.lx3.mfilm.model.PrintPaperProfile
import com.lx3.mfilm.platform.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.abs

/** Shared CompositionLocal broadcasting domains just adjusted by AI so live sliders pulse smoothly. */
val LocalAiGlowDomains = compositionLocalOf<Set<String>> { emptySet() }

private object WidgetColors {
    val BgCard = Color(0xFF141417)
    val BgRaised = Color(0xFF1E1E22)
    val Frost = Color(0x14FFFFFF)
    val FrostStrong = Color(0x26FFFFFF)
    val Hairline = Color(0x1AFFFFFF)
    val Ink = Color(0xFFF5F4F0)
    val Sub = Color(0xFFA0A0A8)
    val Muted = Color(0xFF6B6B72)
    val LeicaRed = Color(0xFFE5392E)
    val Mint = Color(0xFF52C48A)
    val Amber = Color(0xFFF0B44C)
}

/** Compact header toolbar: Discuss/Act mode toggle, Deep Thinking toggle, Memory Brief button, and Lock indicator. */
@Composable
fun AiCoEditModeStrip(
    mode: AgentMode,
    deepThinking: Boolean,
    lockedDomains: Set<String>,
    memoryEmpty: Boolean,
    activeJobs: List<DarkroomJobRecord>,
    onSetMode: (AgentMode) -> Unit,
    onToggleDeepThinking: () -> Unit,
    onToggleLock: (String) -> Unit,
    onOpenMemory: () -> Unit,
    onCancelJob: (String) -> Unit,
    onRequestManualWidget: (DarkroomWidgetType) -> Unit,
    modifier: Modifier = Modifier
) {
    var showLocks by remember { mutableStateOf(false) }
    var showWidgetBar by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 3.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            item {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .background(WidgetColors.BgRaised)
                        .padding(2.dp)
                ) {
                    AgentMode.entries.forEach { m ->
                        val active = m == mode
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (active) {
                                if (m == AgentMode.DISCUSS) Color(0xFF2D4356) else WidgetColors.Ink
                            } else Color.Transparent,
                            modifier = Modifier.clickable { onSetMode(m) }
                        ) {
                            Text(
                                text = m.label,
                                color = if (active) {
                                    if (m == AgentMode.DISCUSS) Color(0xFFAED7FA) else Color(0xFF0B0B0C)
                                } else WidgetColors.Sub,
                                fontSize = 10.5.sp,
                                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.5.dp)
                            )
                        }
                    }
                }
            }
            item {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = if (deepThinking) Color(0x33E5392E) else WidgetColors.Frost,
                    border = if (deepThinking) BorderStroke(0.7.dp, WidgetColors.LeicaRed.copy(alpha = 0.7f)) else null,
                    modifier = Modifier.clickable { onToggleDeepThinking() }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Icon(
                            Icons.Outlined.Psychology, null,
                            tint = if (deepThinking) WidgetColors.LeicaRed else WidgetColors.Sub,
                            modifier = Modifier.size(13.dp)
                        )
                        Text(
                            if (deepThinking) "深度思考·开" else "深度思考",
                            color = if (deepThinking) WidgetColors.Ink else WidgetColors.Sub,
                            fontSize = 10.5.sp
                        )
                    }
                }
            }
            item {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = if (showLocks || lockedDomains.isNotEmpty()) Color(0x2CF0B44C) else WidgetColors.Frost,
                    modifier = Modifier.clickable { showLocks = !showLocks }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Icon(
                            if (lockedDomains.isEmpty()) Icons.Outlined.LockOpen else Icons.Filled.Lock,
                            null,
                            tint = if (lockedDomains.isEmpty()) WidgetColors.Sub else WidgetColors.Amber,
                            modifier = Modifier.size(12.dp)
                        )
                        Text(
                            if (lockedDomains.isEmpty()) "参数锁" else "已锁 ${lockedDomains.size}",
                            color = if (lockedDomains.isEmpty()) WidgetColors.Sub else WidgetColors.Amber,
                            fontSize = 10.5.sp
                        )
                    }
                }
            }
            item {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = if (!memoryEmpty) Color(0x2652C48A) else WidgetColors.Frost,
                    modifier = Modifier.clickable { onOpenMemory() }
                ) {
                    Text(
                        if (!memoryEmpty) "记忆档案 ●" else "记忆档案",
                        color = if (!memoryEmpty) WidgetColors.Mint else WidgetColors.Sub,
                        fontSize = 10.5.sp,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                    )
                }
            }
            item {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = if (showWidgetBar) WidgetColors.FrostStrong else WidgetColors.Frost,
                    modifier = Modifier.clickable { showWidgetBar = !showWidgetBar }
                ) {
                    Text(
                        if (showWidgetBar) "收起控件" else "＋控件",
                        color = WidgetColors.Ink,
                        fontSize = 10.5.sp,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                    )
                }
            }
        }

        AnimatedVisibility(visible = showLocks) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                items(DarkroomLockDomain.entries) { domain ->
                    val locked = domain.id in lockedDomains
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (locked) Color(0x33F0B44C) else WidgetColors.BgRaised,
                        border = BorderStroke(0.6.dp, if (locked) WidgetColors.Amber else WidgetColors.Hairline),
                        modifier = Modifier.clickable { onToggleLock(domain.id) }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            if (locked) Icon(Icons.Filled.Lock, null, tint = WidgetColors.Amber, modifier = Modifier.size(10.dp))
                            Text(domain.label, color = if (locked) WidgetColors.Amber else WidgetColors.Sub, fontSize = 10.sp)
                        }
                    }
                }
            }
        }

        AnimatedVisibility(visible = showWidgetBar) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                items(DarkroomWidgetType.entries) { wt ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = WidgetColors.BgRaised,
                        border = BorderStroke(0.6.dp, WidgetColors.Hairline),
                        modifier = Modifier.clickable { onRequestManualWidget(wt) }
                    ) {
                        Text(wt.label, color = WidgetColors.Ink, fontSize = 10.sp, modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp))
                    }
                }
            }
        }

        activeJobs.firstOrNull { it.isActive }?.let { job ->
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = WidgetColors.BgRaised,
                border = BorderStroke(0.6.dp, WidgetColors.Mint.copy(alpha = 0.4f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(Modifier.padding(horizontal = 10.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "${job.title} · ${job.done}/${job.total.coerceAtLeast(1)} · ${job.currentLabel}",
                            color = WidgetColors.Ink,
                            fontSize = 10.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            "取消",
                            color = WidgetColors.LeicaRed,
                            fontSize = 10.sp,
                            modifier = Modifier.clickable { onCancelJob(job.id) }.padding(start = 8.dp)
                        )
                    }
                    LinearProgressIndicator(
                        progress = { job.progress },
                        color = WidgetColors.Mint,
                        trackColor = WidgetColors.Frost,
                        modifier = Modifier.fillMaxWidth().height(2.5.dp).clip(RoundedCornerShape(2.dp))
                    )
                }
            }
        }
    }
}

/** Collapsible Deep-Thinking Reasoning Chain accordion shown above AI responses. */
@Composable
fun ReasoningCollapsibleBubble(reasoningText: String) {
    var expanded by remember(reasoningText.length > 0) { mutableStateOf(false) }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0x0DFFFFFF))
            .border(0.6.dp, WidgetColors.Hairline, RoundedCornerShape(12.dp))
            .clickable { expanded = !expanded }
            .padding(horizontal = 10.dp, vertical = 6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                Icon(Icons.Outlined.Psychology, null, tint = WidgetColors.Sub, modifier = Modifier.size(13.dp))
                Text("深度思考过程 · ${reasoningText.length} 字", color = WidgetColors.Sub, fontSize = 10.5.sp)
            }
            Icon(
                if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                null, tint = WidgetColors.Muted, modifier = Modifier.size(15.dp)
            )
        }
        AnimatedVisibility(visible = expanded) {
            Text(
                text = reasoningText,
                color = Color(0xFFB5B5BD),
                fontSize = 11.sp,
                lineHeight = 16.sp,
                modifier = Modifier.padding(top = 6.dp)
            )
        }
    }
}

/** Renders any declarative native darkroom widget requested by the AI or toggled by the user. */
@Composable
fun DarkroomWidgetHost(
    widget: DarkroomWidgetType,
    activeSettings: DevelopSettings,
    filmStocks: List<FilmStock> = BuiltinFilmStocks,
    activePreview: Bitmap? = null,
    originalPreview: Bitmap? = null,
    onUpdateSettings: ((DevelopSettings) -> DevelopSettings) -> Unit,
    onDismiss: (() -> Unit)? = null
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = WidgetColors.BgCard,
        border = BorderStroke(0.7.dp, WidgetColors.Hairline),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(widget.label, color = WidgetColors.Ink, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                if (onDismiss != null) {
                    Icon(
                        Icons.Outlined.Close, "收起", tint = WidgetColors.Muted,
                        modifier = Modifier.size(15.dp).clickable { onDismiss() }
                    )
                }
            }
            when (widget) {
                DarkroomWidgetType.FILM_STRIP -> FilmStripWidget(activeSettings, filmStocks, onUpdateSettings)
                DarkroomWidgetType.HSL_WHEEL -> HslMiniWheelWidget(activeSettings, onUpdateSettings)
                DarkroomWidgetType.FRAME_PAPER -> FramePaperWidget(activeSettings, onUpdateSettings)
                DarkroomWidgetType.LIGHT_LEAK -> LightLeakWidget(activeSettings, onUpdateSettings)
                DarkroomWidgetType.CROP_RATIO -> CropRatioWidget(activeSettings, onUpdateSettings)
                DarkroomWidgetType.HISTOGRAM -> HistogramDiagnosticWidget(activePreview)
                DarkroomWidgetType.SPLIT_COMPARE -> SplitCompareWidget(activePreview, originalPreview)
            }
        }
    }
}

@Composable
private fun FilmStripWidget(
    settings: DevelopSettings,
    filmStocks: List<FilmStock>,
    onUpdateSettings: ((DevelopSettings) -> DevelopSettings) -> Unit
) {
    var showCcdOnly by remember { mutableStateOf(false) }
    val shown = remember(filmStocks, showCcdOnly) {
        filmStocks.filter { if (showCcdOnly) it.isCcd else !it.isCcd && !it.isCustom }
    }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(false to "胶片 (${filmStocks.count { !it.isCcd && !it.isCustom }})", true to "老CCD (${filmStocks.count { it.isCcd }})").forEach { (isCcd, lbl) ->
                val sel = showCcdOnly == isCcd
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (sel) WidgetColors.Ink else WidgetColors.Frost,
                    modifier = Modifier.clickable { showCcdOnly = isCcd }
                ) {
                    Text(
                        lbl,
                        color = if (sel) Color(0xFF0A0A0C) else WidgetColors.Sub,
                        fontSize = 10.sp,
                        fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Normal,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
                    )
                }
            }
        }
        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(shown, key = { it.key }) { stock ->
                val sel = stock.index == settings.filmIndex
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .width(66.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (sel) WidgetColors.FrostStrong else WidgetColors.BgRaised)
                        .border(if (sel) 1.2.dp else 0.5.dp, if (sel) stock.accentColor else WidgetColors.Hairline, RoundedCornerShape(10.dp))
                        .clickable { onUpdateSettings { it.copy(filmIndex = stock.index) } }
                        .padding(6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(22.dp)
                            .clip(RoundedCornerShape(5.dp))
                            .background(stock.canisterBg),
                        contentAlignment = Alignment.BottomStart
                    ) {
                        Box(Modifier.fillMaxWidth().height(5.dp).background(stock.canisterStripe))
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        stock.shortName,
                        color = if (sel) WidgetColors.Ink else WidgetColors.Sub,
                        fontSize = 9.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun HslMiniWheelWidget(
    settings: DevelopSettings,
    onUpdateSettings: ((DevelopSettings) -> DevelopSettings) -> Unit
) {
    var band by remember { mutableStateOf(HslBand.ORANGE) }
    val ch = settings.adjustments.safeHsl.channel(band)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(5.dp), modifier = Modifier.weight(1f)) {
                items(HslBand.entries) { b ->
                    val sel = b == band
                    val modified = !settings.adjustments.safeHsl.channel(b).isNeutral()
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (sel) WidgetColors.FrostStrong else WidgetColors.BgRaised,
                        border = BorderStroke(if (sel) 1.dp else 0.5.dp, if (sel) b.swatch else WidgetColors.Hairline),
                        modifier = Modifier.clickable { band = b }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Box(Modifier.size(8.dp).clip(CircleShape).background(b.swatch))
                            Text(b.label + if (modified) "·" else "", color = WidgetColors.Ink, fontSize = 10.sp)
                        }
                    }
                }
            }
            Text(
                "还原",
                color = WidgetColors.Muted,
                fontSize = 10.sp,
                modifier = Modifier
                    .clickable {
                        onUpdateSettings { s ->
                            s.copy(adjustments = s.adjustments.copy(hsl = s.adjustments.safeHsl.withChannel(band, HslChannel())))
                        }
                    }
                    .padding(start = 6.dp)
            )
        }
        MiniWidgetSlider("色相", ch.hue, -1f..1f, band.swatch) { v ->
            onUpdateSettings { s ->
                val cur = s.adjustments.safeHsl.channel(band)
                s.copy(adjustments = s.adjustments.copy(hsl = s.adjustments.safeHsl.withChannel(band, cur.copy(hue = v))))
            }
        }
        MiniWidgetSlider("饱和", ch.sat, -1f..1f, band.swatch) { v ->
            onUpdateSettings { s ->
                val cur = s.adjustments.safeHsl.channel(band)
                s.copy(adjustments = s.adjustments.copy(hsl = s.adjustments.safeHsl.withChannel(band, cur.copy(sat = v))))
            }
        }
        MiniWidgetSlider("明度", ch.lum, -1f..1f, band.swatch) { v ->
            onUpdateSettings { s ->
                val cur = s.adjustments.safeHsl.channel(band)
                s.copy(adjustments = s.adjustments.copy(hsl = s.adjustments.safeHsl.withChannel(band, cur.copy(lum = v))))
            }
        }
    }
}

@Composable
private fun FramePaperWidget(
    settings: DevelopSettings,
    onUpdateSettings: ((DevelopSettings) -> DevelopSettings) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
        Text("暗房相纸", color = WidgetColors.Sub, fontSize = 10.sp)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            items(PrintPaperProfile.entries) { paper ->
                val sel = paper == settings.printPaper
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (sel) WidgetColors.Ink else WidgetColors.BgRaised,
                    modifier = Modifier.clickable { onUpdateSettings { it.copy(printPaper = paper) } }
                ) {
                    Text(
                        paper.shortLabel,
                        color = if (sel) Color(0xFF0A0A0C) else WidgetColors.Sub,
                        fontSize = 10.sp,
                        fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Normal,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                    )
                }
            }
        }
        Text("相框与边码", color = WidgetColors.Sub, fontSize = 10.sp)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            items(FilmFrameStyle.entries) { frame ->
                val sel = frame == settings.frameStyle
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (sel) WidgetColors.Ink else WidgetColors.BgRaised,
                    modifier = Modifier.clickable { onUpdateSettings { it.copy(frameStyle = frame) } }
                ) {
                    Text(
                        frame.shortLabel,
                        color = if (sel) Color(0xFF0A0A0C) else WidgetColors.Sub,
                        fontSize = 10.sp,
                        fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Normal,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                    )
                }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("复古橙色日期印", color = WidgetColors.Ink, fontSize = 11.sp)
            Switch(
                checked = settings.dateStampEnabled,
                onCheckedChange = { v -> onUpdateSettings { it.copy(dateStampEnabled = v) } },
                colors = SwitchDefaults.colors(checkedTrackColor = WidgetColors.LeicaRed)
            )
        }
    }
}

@Composable
private fun LightLeakWidget(
    settings: DevelopSettings,
    onUpdateSettings: ((DevelopSettings) -> DevelopSettings) -> Unit
) {
    val activeStyle = settings.safeLightLeakStyle
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        LazyRow(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            items(LightLeakStyle.entries) { style ->
                val sel = style == activeStyle
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (sel) Color(0x33E55C2A) else WidgetColors.BgRaised,
                    border = BorderStroke(if (sel) 1.dp else 0.5.dp, if (sel) Color(0xFFE86A42) else WidgetColors.Hairline),
                    modifier = Modifier.clickable {
                        val nextAmt = if (style == LightLeakStyle.NONE) 0f else settings.lightLeakStrength.coerceAtLeast(0.45f)
                        onUpdateSettings { it.copy(lightLeakStyle = style, lightLeakStrength = nextAmt) }
                    }
                ) {
                    Text(
                        style.label,
                        color = if (sel) WidgetColors.Ink else WidgetColors.Sub,
                        fontSize = 10.sp,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                    )
                }
            }
        }
        if (activeStyle != LightLeakStyle.NONE) {
            MiniWidgetSlider("漏光强度", settings.lightLeakStrength, 0f..1f, Color(0xFFE86A42), isPercent = true) { v ->
                onUpdateSettings { it.copy(lightLeakStrength = v) }
            }
        }
    }
}

@Composable
private fun CropRatioWidget(
    settings: DevelopSettings,
    onUpdateSettings: ((DevelopSettings) -> DevelopSettings) -> Unit
) {
    val ratios = listOf(0f to "原幅", 1f to "1:1", 0.8f to "4:5", 1.5f to "3:2", 16f / 9f to "16:9")
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            ratios.forEach { (r, lbl) ->
                val sel = abs(settings.adjustments.ratio - r) < 0.03f
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (sel) WidgetColors.Ink else WidgetColors.BgRaised,
                    modifier = Modifier.clickable {
                        onUpdateSettings { s ->
                            s.copy(adjustments = s.adjustments.copy(ratio = r, x = 0f, y = 0f, zoom = if (r == 0f) 1f else s.adjustments.zoom))
                        }
                    }
                ) {
                    Text(
                        lbl,
                        color = if (sel) Color(0xFF0A0A0C) else WidgetColors.Sub,
                        fontSize = 10.5.sp,
                        fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Normal,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }
        }
        MiniWidgetSlider("构图放大", settings.adjustments.zoom, 1f..2.5f, WidgetColors.Ink, customFormat = { "%.2fx".format(Locale.US, it) }) { v ->
            onUpdateSettings { s -> s.copy(adjustments = s.adjustments.copy(zoom = v)) }
        }
    }
}

@Composable
private fun HistogramDiagnosticWidget(preview: Bitmap?) {
    val data by produceState(initialValue = HistogramData(valid = false), preview) {
        value = if (preview == null) HistogramData(valid = false) else withContext(Dispatchers.IO) {
            PhotoAnalyzer.computeHistogram(preview)
        }
    }
    if (!data.valid) {
        Text("打开一张照片后即可显示真实 OpenCV 亮度与 RGB 直方图", color = WidgetColors.Muted, fontSize = 10.5.sp)
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(74.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(Color(0xFF09090B))
                .padding(4.dp)
        ) {
            val w = size.width
            val h = size.height
            val peak = maxOf(
                data.lumaBins.maxOrNull() ?: 1,
                data.rBins.maxOrNull() ?: 1,
                data.gBins.maxOrNull() ?: 1,
                data.bBins.maxOrNull() ?: 1
            ).coerceAtLeast(1).toFloat()

            fun drawCurve(bins: IntArray, color: Color, fill: Boolean = false) {
                val path = Path()
                val step = w / (bins.size - 1).coerceAtLeast(1)
                if (fill) path.moveTo(0f, h)
                for (i in bins.indices) {
                    val x = i * step
                    val y = h - (bins[i] / peak).coerceIn(0f, 1f) * (h - 2f)
                    if (i == 0 && !fill) path.moveTo(x, y) else path.lineTo(x, y)
                }
                if (fill) {
                    path.lineTo(w, h)
                    path.close()
                    drawPath(path, color = color.copy(alpha = 0.20f))
                } else {
                    drawPath(path, color = color.copy(alpha = 0.85f), style = Stroke(width = 1.6f))
                }
            }
            drawCurve(data.lumaBins, Color.White, fill = true)
            drawCurve(data.rBins, Color(0xFFE85A4F))
            drawCurve(data.gBins, Color(0xFF56C27D))
            drawCurve(data.bBins, Color(0xFF53A3EB))
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            DiagPill("亮度", "${(data.avgLuma * 100).toInt()}%")
            DiagPill("高光溢出", "%.1f%%".format(data.overexposedRatio * 100), warn = data.overexposedRatio >= 0.08)
            DiagPill("暗部死黑", "%.1f%%".format(data.underexposedRatio * 100), warn = data.underexposedRatio >= 0.25)
            DiagPill("冷暖", "%+.0f".format(data.colorCastWarm * 100))
        }
    }
}

@Composable
private fun DiagPill(label: String, value: String, warn: Boolean = false) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, color = WidgetColors.Muted, fontSize = 9.sp)
        Text(
            value,
            color = if (warn) WidgetColors.LeicaRed else WidgetColors.Ink,
            fontSize = 10.5.sp,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
private fun SplitCompareWidget(graded: Bitmap?, original: Bitmap?) {
    if (graded == null) {
        Text("请先打开一张照片以对比原图与当前显影成片", color = WidgetColors.Muted, fontSize = 10.5.sp)
        return
    }
    var split by remember { mutableFloatStateOf(0.5f) }
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio((graded.width.toFloat() / graded.height.coerceAtLeast(1)).coerceIn(0.65f, 1.85f))
                .clip(RoundedCornerShape(10.dp))
                .background(Color.Black)
                .pointerInput(Unit) {
                    detectHorizontalDragGestures { change, _ ->
                        change.consume()
                        split = (change.position.x / size.width.coerceAtLeast(1)).coerceIn(0.05f, 0.95f)
                    }
                }
        ) {
            val fullW = maxWidth
            Image(
                bitmap = graded.displayImage(),
                contentDescription = "当前成片",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            if (original != null) {
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .fillMaxWidth(split)
                        .clipToBounds()
                ) {
                    Image(
                        bitmap = original.displayImage(),
                        contentDescription = "原图",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.width(fullW).fillMaxHeight()
                    )
                }
            }
            Canvas(Modifier.fillMaxSize()) {
                val x = size.width * split
                drawLine(Color.White, Offset(x, 0f), Offset(x, size.height), strokeWidth = 2.5f)
                drawCircle(Color.White, radius = 10f, center = Offset(x, size.height * 0.5f))
                drawCircle(Color.Black, radius = 4f, center = Offset(x, size.height * 0.5f))
            }
            Text("原图", color = Color.White, fontSize = 9.5.sp, modifier = Modifier.align(Alignment.TopStart).padding(6.dp).background(Color(0x88000000), RoundedCornerShape(6.dp)).padding(horizontal = 5.dp, vertical = 2.dp))
            Text("成片", color = Color.White, fontSize = 9.5.sp, modifier = Modifier.align(Alignment.TopEnd).padding(6.dp).background(Color(0x88000000), RoundedCornerShape(6.dp)).padding(horizontal = 5.dp, vertical = 2.dp))
        }
        Text(
            if (original != null) "左右拖动白线分屏对比（${(split * 100).toInt()}%）" else "当前正在展示成片（原图载入后可分屏对比）",
            color = WidgetColors.Muted,
            fontSize = 9.5.sp
        )
    }
}

@Composable
private fun MiniWidgetSlider(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    tint: Color,
    isPercent: Boolean = false,
    customFormat: ((Float) -> String)? = null,
    onChange: (Float) -> Unit
) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Text(label, color = WidgetColors.Sub, fontSize = 10.sp, modifier = Modifier.width(44.dp))
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onChange,
            valueRange = range,
            colors = SliderDefaults.colors(
                thumbColor = WidgetColors.Ink,
                activeTrackColor = tint,
                inactiveTrackColor = WidgetColors.Frost
            ),
            modifier = Modifier.weight(1f).height(22.dp)
        )
        Text(
            text = customFormat?.invoke(value) ?: if (isPercent) "${(value * 100).toInt()}%" else "%+.0f".format(value * 100f),
            color = WidgetColors.Ink,
            fontSize = 10.sp,
            fontFamily = FontFamily.Monospace,
            modifier = Modifier.width(40.dp)
        )
    }
}

/** Editable Project Aesthetic Memory Dialog (persisted per shooting project across sessions). */
@Composable
fun ProjectMemoryDialog(
    projectTitle: String,
    memory: ProjectMemoryBrief,
    onSave: (ProjectMemoryBrief) -> Unit,
    onDismiss: () -> Unit
) {
    var theme by remember(memory) { mutableStateOf(memory.theme) }
    var films by remember(memory) { mutableStateOf(memory.safePreferredFilms.joinToString("、")) }
    var dislikes by remember(memory) { mutableStateOf(memory.safeDislikes.joinToString("、")) }
    var notes by remember(memory) { mutableStateOf(memory.notes) }
    var todos by remember(memory) { mutableStateOf(memory.safeTodoItems.joinToString("\n")) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = WidgetColors.BgCard,
        title = { Text("项目长期记忆 · $projectTitle", color = WidgetColors.Ink, fontSize = 15.sp, fontWeight = FontWeight.SemiBold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("AI 每轮都会读取此档案，超过 16 轮也会自动压缩保留关键共识。", color = WidgetColors.Sub, fontSize = 11.sp)
                OutlinedTextField(value = theme, onValueChange = { theme = it }, label = { Text("主题与基调", fontSize = 11.sp) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = films, onValueChange = { films = it }, label = { Text("偏好胶卷/CCD（顿号分隔）", fontSize = 11.sp) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = dislikes, onValueChange = { dislikes = it }, label = { Text("明确忌口（如 不要太黄、暗角别重）", fontSize = 11.sp) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = notes, onValueChange = { notes = it }, label = { Text("摄影师长期备忘", fontSize = 11.sp) }, maxLines = 3, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = todos, onValueChange = { todos = it }, label = { Text("待办（每行一条）", fontSize = 11.sp) }, maxLines = 3, modifier = Modifier.fillMaxWidth())
                if (memory.rollingSummary.isNotBlank()) {
                    Surface(shape = RoundedCornerShape(10.dp), color = WidgetColors.BgRaised, modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(8.dp)) {
                            Text("自动压缩的历史摘要（已压缩 ${memory.compactedMessageCount} 条）", color = WidgetColors.Mint, fontSize = 9.5.sp)
                            Text(memory.rollingSummary, color = WidgetColors.Sub, fontSize = 10.5.sp, lineHeight = 15.sp)
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    fun splitList(s: String) = s.split('、', ',', '，', ';', '；').map { it.trim() }.filter { it.isNotEmpty() }.distinct()
                    onSave(
                        memory.copy(
                            theme = theme.trim(),
                            preferredFilms = splitList(films),
                            dislikes = splitList(dislikes),
                            notes = notes.trim(),
                            todoItems = todos.lines().map { it.trim() }.filter { it.isNotEmpty() }.distinct()
                        )
                    )
                    onDismiss()
                },
                colors = ButtonDefaults.buttonColors(containerColor = WidgetColors.Ink, contentColor = Color.Black)
            ) { Text("保存档案") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消", color = WidgetColors.Sub) } }
    )
}
