package com.lx3.mfilm.studio

import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.DriveFileMove
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import com.lx3.mfilm.ai.DarkroomToolCore
import androidx.compose.material.icons.automirrored.outlined.Label
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.lx3.mfilm.model.*
import com.lx3.mfilm.platform.*
import com.lx3.mfilm.settings.FilmRecipe
import com.lx3.mfilm.settings.PhotoCatalogEntry
import com.lx3.mfilm.ui.MainViewModel
import com.lx3.mfilm.ui.components.FilmCanisterPhoto
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.awt.Toolkit
import java.awt.datatransfer.StringSelection
import org.jetbrains.compose.splitpane.ExperimentalSplitPaneApi
import org.jetbrains.compose.splitpane.HorizontalSplitPane
import org.jetbrains.compose.splitpane.rememberSplitPaneState
import java.io.File
import javax.swing.JFileChooser
import kotlin.math.roundToInt

/**
 * Controller shared between Desktop.kt (global keyboard shortcuts) and DesktopStudio UI.
 */

// Extracted from DesktopStudio.kt: Right Inspector (Adjust / Film / Recipes / Frame / AI)
@Composable
internal fun StudioRightInspector(
    controller: StudioController,
    editorState: com.lx3.mfilm.ui.EditorUiState,
    filmStocks: List<FilmStock>,
    recipes: List<FilmRecipe>,
    prefs: AppPreferences,
    filteredCount: Int,
    selectedCount: Int,
    onUpdateSettings: ((DevelopSettings) -> DevelopSettings) -> Unit,
    onSelectFilm: (Int) -> Unit,
    onResetPhoto: () -> Unit,
    onImportLut: () -> Unit,
    onImportDiyFrame: () -> Unit,
    onToggleFavFilm: (String) -> Unit,
    onNewRecipe: () -> Unit,
    onRenameRecipe: (FilmRecipe) -> Unit,
    onDeleteRecipe: (FilmRecipe) -> Unit,
    onSyncToSelected: () -> Unit,
    onSyncToGroup: () -> Unit,
    onExportCurrent: () -> Unit,
    onExportBatch: () -> Unit,
    modifier: Modifier = Modifier
) {
    val s = editorState.settings
    val a = s.adjustments
    val vm = controller.vm
    val scope = rememberCoroutineScope()
    val allPhotos by vm.usbPhotos.collectAsState()
    val filtered = remember(allPhotos, controller.catalog.entries, controller.activeFilter) {
        controller.currentFilteredPhotos(allPhotos)
    }
    var expTone by remember { mutableStateOf(true) }
    var expColor by remember { mutableStateOf(true) }
    var expDetail by remember { mutableStateOf(false) }
    var expPortrait by remember { mutableStateOf(false) }
    var expCrop by remember { mutableStateOf(false) }
    var filmCat by remember { mutableStateOf(FilmCategory.ALL) }
    var showDesktopAiConfig by remember { mutableStateOf(false) }
    val chatState by vm.chatState.collectAsState()
    val aiConfig by vm.aiConfig.collectAsState()
    val desktopThumbs by vm.thumbnails.collectAsState()
    val splitOriginalPreview by produceState<Bitmap?>(initialValue = null, editorState.activePhoto?.id) {
        value = if (editorState.activePhoto == null) null else vm.renderOriginalMiniForSplit()
    }
    val aiActiveJob = chatState.backgroundJobs.firstOrNull { it.isActive }
    var aiGlowActive by remember(chatState.lastAiTouchedMs) {
        mutableStateOf(chatState.lastAiTouchedLabel != null && (System.currentTimeMillis() - chatState.lastAiTouchedMs < 4000L))
    }
    LaunchedEffect(chatState.lastAiTouchedMs) {
        if (aiGlowActive) {
            kotlinx.coroutines.delay(4000L)
            aiGlowActive = false
        }
    }
    val aiPulseActive = aiGlowActive
    val lockedCount = chatState.activeSession?.safeLockedDomains?.size ?: 0
    CompositionLocalProvider(
        com.lx3.mfilm.ui.screens.LocalAiGlowDomains provides (if (aiPulseActive) chatState.lastAiTouchedDomains else emptySet())
    ) {

    Column(modifier) {
        // Right Panel Tab Strip
        Row(
            Modifier
                .fillMaxWidth()
                .height(38.dp)
                .background(StudioColors.PanelAlt)
                .border(0.5.dp, StudioColors.Border)
                .padding(horizontal = 6.dp, vertical = 5.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            RightInspectorTab.entries.forEach { tab ->
                StudioPillButton(tab.label, controller.rightTab == tab, Modifier.weight(1f)) {
                    controller.rightTab = tab
                }
            }
        }

        // Persistent collapsible AI collaboration status rail (stays live even while editing in ADJUST/FILM/FRAMES!)
        if (controller.rightTab != RightInspectorTab.AI_CHAT &&
            (chatState.isSending || aiActiveJob != null || aiPulseActive || lockedCount > 0)
        ) {
            val statusLine = when {
                chatState.isSending -> chatState.statusText ?: "AI 协作中…"
                aiActiveJob != null -> "后台 ${aiActiveJob.done}/${aiActiveJob.total.coerceAtLeast(1)} · ${aiActiveJob.currentLabel}"
                aiPulseActive -> "AI 刚调 · ${chatState.lastAiTouchedLabel}"
                else -> "AI 参数锁已启用 · ${lockedCount}项"
            }
            Row(
                Modifier
                    .fillMaxWidth()
                    .background(Color(0xFF141417))
                    .border(0.5.dp, if (chatState.isSending) Color(0x88E5392E) else Color(0x28FFFFFF))
                    .clickable { controller.rightTab = RightInspectorTab.AI_CHAT }
                    .padding(horizontal = 10.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        Modifier.size(6.dp).clip(CircleShape).background(
                            when {
                                chatState.isSending -> Color(0xFFE5392E)
                                aiPulseActive || aiActiveJob != null -> Color(0xFF52C48A)
                                else -> Color(0xFFF0B44C)
                            }
                        )
                    )
                    Text(statusLine, color = Color(0xFFF5F4F0), fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Text("展开AI", color = Color(0xFF52C48A), fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
            }
        }

        if (controller.rightTab == RightInspectorTab.AI_CHAT) {
            val session = chatState.activeSession
            Column(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .background(Color(0xFF101012))
            ) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Box(Modifier.size(7.dp).clip(CircleShape).background(if (aiConfig.isConfigured) Color(0xFFE5392E) else Color(0xFF636369)))
                        Text(
                            session?.title ?: "暗房主理人",
                            color = Color(0xFFF5F4F0),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "原片只读",
                            color = Color(0xFF52C48A),
                            fontSize = 10.sp
                        )
                        Text(
                            "API设置",
                            color = Color(0xFF9C9CA3),
                            fontSize = 10.5.sp,
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color(0x16FFFFFF))
                                .clickable { showDesktopAiConfig = true }
                                .padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }
                if (session?.safeCommits?.isNotEmpty() == true) {
                    com.lx3.mfilm.ui.screens.FilmstripVersionRail(
                        commits = session.safeCommits,
                        headCommitId = session.headCommitId,
                        onCheckout = vm::checkoutAiCommit,
                        onRevert = vm::revertAiLastCommit,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
                com.lx3.mfilm.ui.screens.DarkroomChatConversationBody(
                    session = session,
                    isSending = chatState.isSending,
                    statusText = chatState.statusText,
                    streamingText = chatState.streamingText,
                    streamingReasoning = chatState.streamingReasoning,
                    backgroundJobs = chatState.backgroundJobs,
                    manualWidgets = chatState.manualWidgets,
                    activePhotoName = editorState.activePhoto?.baseName,
                    activeFace = editorState.face,
                    activeSettings = editorState.settings,
                    activePreview = editorState.previewBitmap,
                    originalPreview = splitOriginalPreview,
                    filmStocks = filmStocks,
                    projectPhotos = filtered,
                    thumbnails = desktopThumbs,
                    onRequestThumb = { vm.requestThumbnail(it) },
                    compact = true,
                    onSendMessage = { if (!aiConfig.isConfigured) showDesktopAiConfig = true else vm.sendChatMessage(it) },
                    onStopGenerating = vm::stopChatGeneration,
                    onRestoreSettings = vm::restoreChatSettingsSnapshot,
                    onTweakParam = vm::tweakAiParam,
                    onStripParam = vm::stripAiParam,
                    onUpdateSettings = vm::updateSettings,
                    onPreviewLook = vm::previewAiLookProposal,
                    onAdoptLook = vm::adoptAiLookProposal,
                    onToggleFaceRetouch = vm::toggleAiFaceRetouch,
                    onToggleBatchItem = vm::toggleAiBatchProposalItem,
                    onConfirmBatchPlan = vm::confirmAiBatchProposal,
                    onRevertBatchCommit = vm::revertAiBatchCommit,
                    onConfirmExportProposal = vm::confirmAiExportProposal,
                    onConfirmExport = onExportCurrent,
                    onOpenClipSheet = vm::clipAllVisiblePhotos,
                    onToggleStyleRefPhoto = vm::toggleAiStyleRefPhoto,
                    onSetAgentMode = vm::setChatAgentMode,
                    onToggleDeepThinking = vm::toggleChatDeepThinking,
                    onToggleLockDomain = vm::toggleChatLockDomain,
                    onSaveProjectMemory = vm::saveChatProjectMemory,
                    onToggleManualWidget = vm::toggleManualWidget,
                    onCancelJob = vm::cancelBackgroundJob,
                    onTextInputFocusChanged = { controller.setTextInputActive("ai_chat", it) },
                    modifier = Modifier.weight(1f)
                )
            }
            if (showDesktopAiConfig) {
                com.lx3.mfilm.ui.screens.DeepSeekConfigDialog(
                    config = aiConfig,
                    onSave = { cfg -> vm.updateAiConfig { cfg }; showDesktopAiConfig = false },
                    onTest = vm::testAiConnection,
                    onDismiss = { showDesktopAiConfig = false }
                )
            }
        } else {
        // Scrollable Tab Body
        Column(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
        ) {
            when (controller.rightTab) {
                RightInspectorTab.ADJUST -> {
                    StudioSection("基础影调", expTone, { expTone = !expTone },
                        trailing = {
                            Text(
                                "重置",
                                color = StudioColors.TextMuted, fontSize = 10.5.sp,
                                modifier = Modifier.clickable(onClick = onResetPhoto).padding(horizontal = 4.dp)
                            )
                        }
                    ) {
                        StudioSliderRow("曝光 EV", s.exposureEv, -4f..4f, 0f,
                            formatValue = { "%+.2f".format(it) }) { v -> onUpdateSettings { it.copy(exposureEv = v) } }
                        StudioSliderRow("高光", a.highlights, -1f..1f) { v -> onUpdateSettings { it.copy(adjustments = it.adjustments.copy(highlights = v)) } }
                        StudioSliderRow("阴影", a.shadows, -1f..1f) { v -> onUpdateSettings { it.copy(adjustments = it.adjustments.copy(shadows = v)) } }
                        StudioSliderRow("白色色阶", a.whites, -1f..1f) { v -> onUpdateSettings { it.copy(adjustments = it.adjustments.copy(whites = v)) } }
                        StudioSliderRow("黑色色阶", a.blacks, -1f..1f) { v -> onUpdateSettings { it.copy(adjustments = it.adjustments.copy(blacks = v)) } }
                        StudioSliderRow("对比度", a.contrast, -1f..1f) { v -> onUpdateSettings { it.copy(adjustments = it.adjustments.copy(contrast = v)) } }
                        StudioSliderRow("亮度", a.brightness, -1f..1f) { v -> onUpdateSettings { it.copy(adjustments = it.adjustments.copy(brightness = v)) } }
                        StudioSliderRow("光感", a.brilliance, -1f..1f) { v -> onUpdateSettings { it.copy(adjustments = it.adjustments.copy(brilliance = v)) } }
                    }
                    StudioSection("色彩与白平衡", expColor, { expColor = !expColor },
                        badge = if (!a.safeHsl.isNeutral()) "HSL" else null
                    ) {
                        var hslBand by remember { mutableStateOf(HslBand.ORANGE) }
                        StudioSliderRow("色温", s.warmth, -1f..1f) { v -> onUpdateSettings { it.copy(warmth = v) } }
                        StudioSliderRow("色调 (青/品)", s.tint, -1f..1f) { v -> onUpdateSettings { it.copy(tint = v) } }
                        StudioSliderRow("自然饱和度", a.vibrance, -1f..1f) { v -> onUpdateSettings { it.copy(adjustments = it.adjustments.copy(vibrance = v)) } }
                        StudioSliderRow("饱和度", a.saturation, -1f..1f) { v -> onUpdateSettings { it.copy(adjustments = it.adjustments.copy(saturation = v)) } }
                        HorizontalDivider(color = StudioColors.Border, modifier = Modifier.padding(vertical = 4.dp))
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text("6 色 HSL 分色微调", color = StudioColors.TextSecondary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                            if (!a.safeHsl.isNeutral()) {
                                Text(
                                    "重置",
                                    color = StudioColors.Accent, fontSize = 10.5.sp,
                                    modifier = Modifier.clickable {
                                        onUpdateSettings { it.copy(adjustments = it.adjustments.copy(hsl = HslAdjustments())) }
                                    }
                                )
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(3.dp), modifier = Modifier.fillMaxWidth()) {
                            HslBand.entries.forEach { band ->
                                val sel = hslBand == band
                                val mod = !a.safeHsl.channel(band).isNeutral()
                                Row(
                                    Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(5.dp))
                                        .background(if (sel) StudioColors.AccentDim else StudioColors.PanelAlt)
                                        .border(if (sel) 1.dp else 0.5.dp, if (sel) band.swatch else StudioColors.Border, RoundedCornerShape(5.dp))
                                        .clickable { hslBand = band }
                                        .padding(vertical = 4.dp),
                                    horizontalArrangement = Arrangement.Center,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(Modifier.size(6.dp).clip(CircleShape).background(band.swatch))
                                    Spacer(Modifier.width(3.dp))
                                    Text(band.label, color = if (sel || mod) StudioColors.TextPrimary else StudioColors.TextMuted, fontSize = 9.5.sp, maxLines = 1)
                                }
                            }
                        }
                        val curCh = a.safeHsl.channel(hslBand)
                        StudioSliderRow("${hslBand.label}·色相", curCh.hue, -1f..1f) { v ->
                            onUpdateSettings { it.copy(adjustments = it.adjustments.copy(hsl = it.adjustments.safeHsl.withChannel(hslBand, curCh.copy(hue = v)))) }
                        }
                        StudioSliderRow("${hslBand.label}·饱和", curCh.sat, -1f..1f) { v ->
                            onUpdateSettings { it.copy(adjustments = it.adjustments.copy(hsl = it.adjustments.safeHsl.withChannel(hslBand, curCh.copy(sat = v)))) }
                        }
                        StudioSliderRow("${hslBand.label}·明度", curCh.lum, -1f..1f) { v ->
                            onUpdateSettings { it.copy(adjustments = it.adjustments.copy(hsl = it.adjustments.safeHsl.withChannel(hslBand, curCh.copy(lum = v)))) }
                        }
                    }
                    StudioSection("细节与胶片质感", expDetail, { expDetail = !expDetail }) {
                        StudioSliderRow("清晰度", a.clarity, -1f..1f) { v -> onUpdateSettings { it.copy(adjustments = it.adjustments.copy(clarity = v)) } }
                        StudioSliderRow("褪色抬黑", a.fade, 0f..1f) { v -> onUpdateSettings { it.copy(adjustments = it.adjustments.copy(fade = v)) } }
                        StudioSliderRow("锐化", a.sharpness, 0f..1f) { v -> onUpdateSettings { it.copy(adjustments = it.adjustments.copy(sharpness = v)) } }
                        StudioSliderRow("彩色降噪", a.chromaNoise, 0f..1f) { v -> onUpdateSettings { it.copy(adjustments = it.adjustments.copy(chromaNoise = v)) } }
                    }
                    StudioSection("人像与手动修身", expPortrait, { expPortrait = !expPortrait },
                        badge = if (a.smooth > 0f || a.slim > 0f || a.jawTrim > 0f || a.waist > 0f || a.safeLiquifyStrokes.isNotEmpty()) "已开" else null
                    ) {
                        val allFaces = editorState.face?.allFaces().orEmpty()
                        val skipped = a.safeSkippedFaceIndices
                        if (allFaces.isNotEmpty()) {
                            Text("点击切换合照人像（也可直接点画布绿框）：", color = StudioColors.TextMuted, fontSize = 10.sp)
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxWidth()) {
                                items(allFaces.indices.toList()) { idx ->
                                    val on = idx !in skipped
                                    StudioPillButton(
                                        if (on) "人像 ${idx + 1} ✓" else "人像 ${idx + 1} 跳过",
                                        on,
                                        horizontalPadding = 7.dp
                                    ) {
                                        onUpdateSettings {
                                            val curSkip = it.adjustments.safeSkippedFaceIndices
                                            val next = if (idx in curSkip) curSkip - idx else curSkip + idx
                                            it.copy(adjustments = it.adjustments.copy(skippedFaceIndices = next))
                                        }
                                    }
                                }
                            }
                        }
                        StudioSliderRow("轻磨皮", a.smooth, 0f..1f) { v -> onUpdateSettings { it.copy(adjustments = it.adjustments.copy(smooth = v)) } }
                        StudioSliderRow("瘦脸", a.slim, 0f..1f) { v -> onUpdateSettings { it.copy(adjustments = it.adjustments.copy(slim = v)) } }
                        StudioSliderRow("收下颌", a.jawTrim, 0f..1f) { v -> onUpdateSettings { it.copy(adjustments = it.adjustments.copy(jawTrim = v)) } }
                        StudioSliderRow("局部收腰", a.waist, 0f..1f) { v -> onUpdateSettings { it.copy(adjustments = it.adjustments.copy(waist = v)) } }
                        if (a.waist > 0.005f) {
                            StudioSliderRow("腰部横位置", a.waistX, 0f..1f, 0.5f) { v -> onUpdateSettings { it.copy(adjustments = it.adjustments.copy(waistX = v)) } }
                            StudioSliderRow("腰部纵位置", a.waistY, 0f..1f, 0.6f) { v -> onUpdateSettings { it.copy(adjustments = it.adjustments.copy(waistY = v)) } }
                        }
                        Spacer(Modifier.height(4.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                            StudioPillButton(
                                if (controller.liquifyActive) "推拉中 · 拖动画面" else "手动推拉 (手臂/腰/脸)",
                                controller.liquifyActive,
                                Modifier.weight(1f)
                            ) { controller.liquifyActive = !controller.liquifyActive }
                            if (a.safeLiquifyStrokes.isNotEmpty()) {
                                StudioPillButton("撤销(${a.safeLiquifyStrokes.size})", false) {
                                    onUpdateSettings { it.copy(adjustments = it.adjustments.copy(liquifyStrokes = it.adjustments.safeLiquifyStrokes.dropLast(1))) }
                                }
                                StudioPillButton("清空", false) {
                                    onUpdateSettings { it.copy(adjustments = it.adjustments.copy(liquifyStrokes = emptyList())) }
                                }
                            }
                        }
                        if (controller.liquifyActive || a.safeLiquifyStrokes.isNotEmpty()) {
                            StudioSliderRow("推拉笔刷", controller.liquifyRadius, 0.04f..0.24f, 0.12f) { controller.liquifyRadius = it }
                            StudioSliderRow("推拉力度", controller.liquifyStrength, 0.15f..1.0f, 0.65f) { controller.liquifyStrength = it }
                        }
                    }
                    StudioSection("构图与裁切", expCrop, { expCrop = !expCrop }) {
                        val ratios = listOf("原幅" to 0f, "1:1" to 1f, "4:5" to 0.8f, "3:2" to 1.5f, "16:9" to 16f / 9f, "65:24" to 65f / 24f)
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            ratios.forEach { (lbl, r) ->
                                StudioPillButton(lbl, kotlin.math.abs(a.ratio - r) < 0.01f, Modifier.weight(1f)) {
                                    onUpdateSettings { it.copy(adjustments = it.adjustments.copy(ratio = r)) }
                                }
                            }
                        }
                        StudioSliderRow("画面缩放", a.zoom, 1f..3f, 1f, formatValue = { "%.2fx".format(it) }) { v ->
                            onUpdateSettings { it.copy(adjustments = it.adjustments.copy(zoom = v)) }
                        }
                    }
                }

                RightInspectorTab.FILM -> {
                    Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        // Active film canister hero card (signature CCD-Film visual identity)
                        val curFilm = filmStocks.firstOrNull { it.index == s.filmIndex }
                        if (curFilm != null) {
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(StudioColors.PanelAlt)
                                    .border(1.dp, StudioColors.Accent.copy(alpha = 0.45f), RoundedCornerShape(8.dp))
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                FilmCanisterPhoto(curFilm, modifier = Modifier.size(54.dp))
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        "${curFilm.brand} · ISO ${curFilm.isoLabel}",
                                        color = StudioColors.Accent,
                                        fontSize = 10.sp,
                                        fontFamily = FontFamily.Monospace,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        curFilm.displayName,
                                        color = StudioColors.TextPrimary,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1
                                    )
                                    Text(curFilm.subtitle, color = StudioColors.TextSecondary, fontSize = 10.5.sp, maxLines = 1)
                                }
                            }
                        }

                        // Primary Sub-Option Toggle: Film vs CCD (dynamic single-source-of-truth counts)
                        val isCcdMode = filmCat == FilmCategory.CCD
                        var ccdBrand by remember { mutableStateOf("ALL") }
                        val filmOnlyCats = remember { FilmCategory.entries.filter { it != FilmCategory.CCD } }
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxWidth()) {
                            StudioPillButton("胶片模拟 (${DarkroomToolCore.filmCount})", !isCcdMode, Modifier.weight(1f)) {
                                filmCat = FilmCategory.ALL
                                if (curFilm?.isCcd == true) filmStocks.firstOrNull { !it.isCcd }?.let { onSelectFilm(it.index) }
                            }
                            StudioPillButton("CCD 数码模拟 (${DarkroomToolCore.ccdCount})", isCcdMode, Modifier.weight(1f)) {
                                filmCat = FilmCategory.CCD
                                if (curFilm?.isCcd != true) filmStocks.firstOrNull { it.isCcd }?.let { onSelectFilm(it.index) }
                            }
                        }

                        if (isCcdMode) {
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxWidth()) {
                                items(CcdBrandFilters) { (code, label) ->
                                    StudioPillButton(label, ccdBrand == code, horizontalPadding = 7.dp) { ccdBrand = code }
                                }
                            }
                        } else {
                            // Category pills (tight padding so all 6 labels fit crisply on one line)
                            Row(horizontalArrangement = Arrangement.spacedBy(3.dp), modifier = Modifier.fillMaxWidth()) {
                                filmOnlyCats.forEach { cat ->
                                    StudioPillButton(cat.label, filmCat == cat, Modifier.weight(1f), horizontalPadding = 3.dp) { filmCat = cat }
                                }
                            }
                        }
                        val shownFilms = if (isCcdMode) {
                            val ccds = filmStocks.filter { it.isCcd }
                            if (ccdBrand == "ALL") ccds else ccds.filter { it.brand.equals(ccdBrand, true) }.ifEmpty { ccds }
                        } else {
                            filmStocks.filter { it.matchesCategory(filmCat, prefs.favoriteFilmKeys) }
                        }
                        Column(
                            Modifier.heightIn(max = 260.dp).verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            shownFilms.forEach { film ->
                                val active = s.filmIndex == film.index
                                val fav = film.key in prefs.favoriteFilmKeys
                                Row(
                                    Modifier
                                        .fillMaxWidth()
                                        .height(42.dp)
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(if (active) StudioColors.AccentDim else StudioColors.PanelAlt)
                                        .border(if (active) 1.dp else 0.5.dp, if (active) StudioColors.Accent else StudioColors.Border, RoundedCornerShape(6.dp))
                                        .clickable { onSelectFilm(film.index) }
                                        .padding(horizontal = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    FilmCanisterPhoto(film, modifier = Modifier.size(30.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text(film.displayName, color = if (active) StudioColors.Accent else StudioColors.TextPrimary, fontSize = 11.5.sp, fontWeight = FontWeight.Medium, maxLines = 1)
                                        Text("${film.codeLabel} · ${film.subtitle}", color = StudioColors.TextMuted, fontSize = 9.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                    Icon(
                                        if (fav) Icons.Rounded.Favorite else Icons.Outlined.FavoriteBorder,
                                        null, tint = if (fav) StudioColors.Danger else StudioColors.TextMuted,
                                        modifier = Modifier.size(14.dp).clickable { onToggleFavFilm(film.key) }
                                    )
                                }
                            }
                        }
                        OutlinedButton(onClick = onImportLut, modifier = Modifier.fillMaxWidth().height(30.dp), contentPadding = PaddingValues(0.dp)) {
                            Icon(Icons.Outlined.UploadFile, null, modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("导入自定义 .cube 3D-LUT", fontSize = 11.5.sp)
                        }
                        HorizontalDivider(color = StudioColors.Border)
                        val activeIsCcd = curFilm?.isCcd == true
                        StudioSliderRow(if (activeIsCcd) "CCD 强度" else "胶片强度", s.intensity, 0f..1f, 1f) { v -> onUpdateSettings { it.copy(intensity = v) } }
                        StudioSliderRow("迫冲 (Push)", s.pushStops, -2f..3f, 0f, formatValue = { "%+.1f".format(it) }) { v -> onUpdateSettings { it.copy(pushStops = v) } }
                        StudioSliderRow(if (activeIsCcd) "CCD 电子彩噪" else "银盐颗粒", s.grainScale, 0f..3.0f, 1f, formatValue = { "%.2f".format(it) }) { v -> onUpdateSettings { it.copy(grainScale = v) } }
                        StudioSliderRow(if (activeIsCcd) "噪点粗细" else "颗粒粗细", s.grainSize, 0.5f..3.0f, 1f, formatValue = { "%.2f".format(it) }) { v -> onUpdateSettings { it.copy(grainSize = v) } }
                        StudioSliderRow(if (activeIsCcd) "高光溢出·拖影" else "高光红晕", s.halationScale, 0f..3.0f, 1f, formatValue = { "%.2f".format(it) }) { v -> onUpdateSettings { it.copy(halationScale = v) } }
                        StudioSliderRow(if (activeIsCcd) "满阱阈值" else "光晕阈值", s.halationThreshold, -0.60f..0.60f, 0f, formatValue = { "%+.0f".format(it * 100f) }) { v -> onUpdateSettings { it.copy(halationThreshold = v) } }
                        StudioSliderRow("高光柔光", s.bloomScale, 0f..3.0f, 0f, formatValue = { "%.2f".format(it) }) { v -> onUpdateSettings { it.copy(bloomScale = v) } }
                        StudioSliderRow("镜头暗角", s.vignetteScale, 0f..3.0f, 1f, formatValue = { "%.2f".format(it) }) { v -> onUpdateSettings { it.copy(vignetteScale = v) } }

                        Text("物理胶片漏光", color = StudioColors.TextSecondary, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxWidth()) {
                            items(LightLeakStyle.entries) { leak ->
                                StudioPillButton(leak.label, s.safeLightLeakStyle == leak, horizontalPadding = 7.dp) {
                                    onUpdateSettings {
                                        val nextAmt = if (leak == LightLeakStyle.NONE) 0f
                                        else if (it.lightLeakStrength < 0.05f) 0.55f else it.lightLeakStrength
                                        it.copy(lightLeakStyle = leak, lightLeakStrength = nextAmt)
                                    }
                                }
                            }
                        }
                        if (s.safeLightLeakStyle != LightLeakStyle.NONE) {
                            StudioSliderRow("漏光强度", s.lightLeakStrength, 0f..1f, 0.55f) { v -> onUpdateSettings { it.copy(lightLeakStrength = v) } }
                        }

                        Text("暗房印放相纸", color = StudioColors.TextSecondary, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            PrintPaperProfile.entries.forEach { paper ->
                                val active = s.printPaper == paper
                                Row(
                                    Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(if (active) StudioColors.AccentSoft else StudioColors.PanelAlt)
                                        .border(if (active) 1.dp else 0.5.dp, if (active) StudioColors.Accent else StudioColors.Border, RoundedCornerShape(4.dp))
                                        .clickable { onUpdateSettings { it.copy(printPaper = paper) } }
                                        .padding(horizontal = 8.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(paper.shortLabel, color = if (active) StudioColors.Accent else StudioColors.TextPrimary, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                                    Spacer(Modifier.width(8.dp))
                                    Text(paper.desc, color = StudioColors.TextMuted, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                }

                RightInspectorTab.RECIPES -> {
                    Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            StudioPillButton("CCD 救赎", false, Modifier.weight(1f)) {
                                vm.applyCameraRescueProfile()
                                controller.lastStatus = "已应用机型专属救赎档案（Ctrl+Z 可撤销）"
                            }
                            StudioPillButton("曝光试纸条", false, Modifier.weight(1f)) {
                                vm.exportExposureTestStrip()
                                controller.lastStatus = "正在生成 5 档曝光试纸条 PNG → Pictures/CCD-Film"
                            }
                            StudioPillButton("胶卷试纸条", false, Modifier.weight(1f)) {
                                vm.exportFilmTestStrip()
                                controller.lastStatus = "正在生成 4 卷胶片对比试纸条 PNG → Pictures/CCD-Film"
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            StudioPillButton("印相表 (≤36)", false, Modifier.weight(1f)) {
                                val target = if (controller.selectedKeys.size > 1) {
                                    allPhotos.filter { photoStableKey(it) in controller.selectedKeys }
                                } else filtered
                                vm.exportContactSheetFor(target, controller.activeFilter.displayName())
                                controller.lastStatus = "正在印放接触印相表 PNG → Pictures/CCD-Film"
                            }
                            StudioPillButton("连拍选片", false, Modifier.weight(1f)) {
                                val target = if (controller.selectedKeys.size > 1) {
                                    allPhotos.filter { photoStableKey(it) in controller.selectedKeys }
                                } else filtered
                                val sharedExisting = controller.catalog.entries.mapValues { (_, e) ->
                                    com.lx3.mfilm.settings.PhotoCatalogEntry(e.rating, e.excluded, e.group, e.note, e.settings, e.cube)
                                }
                                scope.launch {
                                    controller.lastStatus = "正在用 OpenCV 感知哈希检测连拍..."
                                    val res = vm.runBurstPicker(target, sharedExisting) { updates ->
                                        val nextEntries = controller.catalog.entries.toMutableMap()
                                        for ((k, e) in updates) {
                                            nextEntries[k] = PhotoCatalogEntry(e.rating, e.excluded, e.group, e.note, e.settings, e.cube)
                                        }
                                        controller.catalog = controller.catalog.copy(entries = nextEntries)
                                        controller.persist()
                                    }
                                    controller.lastStatus = res.getOrElse { "连拍检测失败：${it.message}" }
                                }
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            StudioPillButton("拍立得拼图·棉纸", false, Modifier.weight(1f)) {
                                val target = if (controller.selectedKeys.size > 1) {
                                    allPhotos.filter { photoStableKey(it) in controller.selectedKeys }
                                } else filtered
                                val sharedExisting = controller.catalog.entries.mapValues { (_, e) ->
                                    com.lx3.mfilm.settings.PhotoCatalogEntry(e.rating, e.excluded, e.group, e.note, e.settings, e.cube)
                                }
                                vm.exportPolaroidCollageFor(target, controller.activeFilter.displayName(), false, sharedExisting)
                                controller.lastStatus = "正在生成暖棉纸拍立得拼图画报 PNG → Pictures/CCD-Film"
                            }
                            StudioPillButton("拍立得拼图·酒红", false, Modifier.weight(1f)) {
                                val target = if (controller.selectedKeys.size > 1) {
                                    allPhotos.filter { photoStableKey(it) in controller.selectedKeys }
                                } else filtered
                                val sharedExisting = controller.catalog.entries.mapValues { (_, e) ->
                                    com.lx3.mfilm.settings.PhotoCatalogEntry(e.rating, e.excluded, e.group, e.note, e.settings, e.cube)
                                }
                                vm.exportPolaroidCollageFor(target, controller.activeFilter.displayName(), true, sharedExisting)
                                controller.lastStatus = "正在生成深酒红拍立得拼图画报 PNG → Pictures/CCD-Film"
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            StudioPillButton("离线拉齐整组", false, Modifier.weight(1f)) {
                                val target = if (controller.selectedKeys.size > 1) {
                                    allPhotos.filter { photoStableKey(it) in controller.selectedKeys }
                                } else filtered
                                val sharedExisting = controller.catalog.entries.mapValues { (_, e) ->
                                    com.lx3.mfilm.settings.PhotoCatalogEntry(e.rating, e.excluded, e.group, e.note, e.settings, e.cube)
                                }
                                scope.launch {
                                    controller.lastStatus = "正在离线分析整组曝光与色温..."
                                    val res = vm.balanceGroupExposureAndWb(target, sharedExisting, s) { updates ->
                                        val nextEntries = controller.catalog.entries.toMutableMap()
                                        for ((k, e) in updates) {
                                            nextEntries[k] = PhotoCatalogEntry(e.rating, e.excluded, e.group, e.note, e.settings, e.cube)
                                        }
                                        controller.catalog = controller.catalog.copy(entries = nextEntries)
                                        controller.persist()
                                    }
                                    controller.lastStatus = res.getOrElse { "拉齐失败：${it.message}" }
                                }
                            }
                            StudioPillButton("离线配卷推荐", false, Modifier.weight(1f)) {
                                scope.launch {
                                    val res = vm.recommendLocalFilmsForActive()
                                    res.onSuccess { list ->
                                        val top = list.firstOrNull()
                                        if (top != null) {
                                            onUpdateSettings { cur ->
                                                cur.copy(
                                                    filmIndex = top.stock.index,
                                                    exposureEv = (cur.exposureEv + top.suggestedEv).coerceIn(-4f, 4f),
                                                    warmth = (cur.warmth + top.suggestedWarmth).coerceIn(-1f, 1f)
                                                )
                                            }
                                            val alt = list.drop(1).joinToString(" / ") { it.stock.shortName }
                                            controller.lastStatus = "已套用离线首选「${top.stock.displayName}」（${top.reason}）· 备选：$alt"
                                        }
                                    }.onFailure { controller.lastStatus = "推荐失败：${it.message}" }
                                }
                            }
                        }
                        // Quick copy / paste / sync controls
                        Text("参数同步与批处理", color = StudioColors.TextSecondary, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            StudioPillButton("复制参数 (Ctrl+C)", false, Modifier.weight(1f)) { controller.copyCurrentSettings() }
                            StudioPillButton("粘贴 (Ctrl+V)", controller.copiedSettings != null, Modifier.weight(1f)) { controller.pasteSettingsToTargets() }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            StudioPillButton("同步到所选 ($selectedCount)", false, Modifier.weight(1f), onClick = onSyncToSelected)
                            StudioPillButton("同步到当前组 ($filteredCount)", false, Modifier.weight(1f), onClick = onSyncToGroup)
                        }

                        HorizontalDivider(color = StudioColors.Border)
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("已保存配方 (${recipes.size})", color = StudioColors.TextSecondary, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                            Button(
                                onClick = onNewRecipe,
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                                modifier = Modifier.height(26.dp),
                                shape = RoundedCornerShape(5.dp)
                            ) { Text("+ 保存当前配方", fontSize = 11.sp) }
                        }
                        if (recipes.isEmpty()) {
                            Text(
                                "暂无保存配方。调好一张后点「+ 保存当前配方」，之后就可以一键应用到任意分组或批量照片。",
                                color = StudioColors.TextMuted, fontSize = 11.sp, lineHeight = 16.sp
                            )
                        } else {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                recipes.forEach { recipe ->
                                    Column(
                                        Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(StudioColors.PanelAlt)
                                            .border(0.5.dp, StudioColors.Border, RoundedCornerShape(6.dp))
                                            .padding(8.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Column(Modifier.weight(1f)) {
                                                Text(recipe.name, color = StudioColors.TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                Text(
                                                    recipe.filmName ?: summarizeSettings(recipe.settings, filmStocks),
                                                    color = StudioColors.TextMuted, fontSize = 10.sp
                                                )
                                            }
                                            Text(
                                                "配方卡",
                                                color = StudioColors.Accent,
                                                fontSize = 10.sp,
                                                modifier = Modifier
                                                    .clickable {
                                                        vm.exportRecipeCardPng(recipe)
                                                        controller.lastStatus = "已生成「${recipe.name}」QR 配方卡 PNG → Pictures/CCD-Film"
                                                    }
                                                    .padding(horizontal = 4.dp)
                                            )
                                            Spacer(Modifier.width(4.dp))
                                            Icon(Icons.Outlined.Edit, null, tint = StudioColors.TextMuted, modifier = Modifier.size(14.dp).clickable { onRenameRecipe(recipe) })
                                            Spacer(Modifier.width(8.dp))
                                            Icon(Icons.Outlined.Delete, null, tint = StudioColors.Danger.copy(alpha = 0.8f), modifier = Modifier.size(14.dp).clickable { onDeleteRecipe(recipe) })
                                        }
                                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                            StudioPillButton("当前图", false, Modifier.weight(1f)) { controller.applyRecipeToActive(recipe) }
                                            StudioPillButton("所选 ($selectedCount)", false, Modifier.weight(1f)) { controller.applyRecipeToSelected(recipe) }
                                            StudioPillButton("本组 ($filteredCount)", true, Modifier.weight(1f)) { controller.applyRecipeToGroup(recipe) }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                RightInspectorTab.FRAME -> {
                    Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            Modifier.fillMaxWidth().clickable { onUpdateSettings { it.copy(dateStampEnabled = !it.dateStampEnabled) } },
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("石英日期印", color = StudioColors.TextPrimary, fontSize = 12.sp)
                            Switch(checked = s.dateStampEnabled, onCheckedChange = { v -> onUpdateSettings { it.copy(dateStampEnabled = v) } })
                        }
                        Text("预设边框", color = StudioColors.TextSecondary, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            FilmFrameStyle.entries.forEach { st ->
                                val active = s.frameStyle == st
                                Row(
                                    Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(5.dp))
                                        .background(if (active) StudioColors.AccentSoft else StudioColors.PanelAlt)
                                        .border(if (active) 1.dp else 0.5.dp, if (active) StudioColors.Accent else StudioColors.Border, RoundedCornerShape(5.dp))
                                        .clickable { onUpdateSettings { it.copy(frameStyle = st) } }
                                        .padding(horizontal = 8.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(st.label, color = if (active) StudioColors.Accent else StudioColors.TextPrimary, fontSize = 11.5.sp, fontWeight = FontWeight.Medium)
                                    Spacer(Modifier.width(8.dp))
                                    Text(st.desc, color = StudioColors.TextMuted, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                        if (s.frameStyle == FilmFrameStyle.DIY_CUSTOM) {
                            OutlinedButton(onClick = onImportDiyFrame, modifier = Modifier.fillMaxWidth()) {
                                Text("导入透明 PNG 边框", fontSize = 11.5.sp)
                            }
                        }
                    }
                }
                RightInspectorTab.AI_CHAT -> Unit
            }
        }
        }

        // ---- Sticky Bottom Export Bar ----
        HorizontalDivider(color = StudioColors.Border)
        Row(
            Modifier
                .fillMaxWidth()
                .background(StudioColors.PanelAlt)
                .padding(10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedButton(
                onClick = onExportCurrent,
                enabled = editorState.activePhoto != null,
                modifier = Modifier.weight(1f).height(34.dp),
                shape = RoundedCornerShape(6.dp),
                contentPadding = PaddingValues(0.dp)
            ) { Text("导出当前 (Ctrl+S)", fontSize = 11.5.sp) }
            Button(
                onClick = onExportBatch,
                enabled = filteredCount > 0,
                modifier = Modifier.weight(1f).height(34.dp),
                shape = RoundedCornerShape(6.dp),
                contentPadding = PaddingValues(0.dp)
            ) { Text("批量导出 ($filteredCount)", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold) }
        }
    }
    }
}

