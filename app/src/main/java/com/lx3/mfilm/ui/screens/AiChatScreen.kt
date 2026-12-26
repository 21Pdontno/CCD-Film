package com.lx3.mfilm.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.StopCircle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.lx3.mfilm.ai.AgentMode
import com.lx3.mfilm.ai.AiConfig
import com.lx3.mfilm.ai.BatchPlanProposal
import com.lx3.mfilm.ai.ChatProjectSession
import com.lx3.mfilm.ai.DarkroomChatMessage
import com.lx3.mfilm.ai.DarkroomCommit
import com.lx3.mfilm.ai.DarkroomJobRecord
import com.lx3.mfilm.ai.DarkroomVersionUtils
import com.lx3.mfilm.ai.DarkroomWidgetType
import com.lx3.mfilm.ai.ExportProposal
import com.lx3.mfilm.ai.LookProposal
import com.lx3.mfilm.ai.ParamDiffChip
import com.lx3.mfilm.ai.ProjectMemoryBrief
import com.lx3.mfilm.model.BuiltinFilmStocks
import com.lx3.mfilm.model.FilmStock
import com.lx3.mfilm.model.CameraPhotoItem
import com.lx3.mfilm.model.DevelopSettings
import com.lx3.mfilm.model.FaceRegion
import com.lx3.mfilm.model.FilmFrameStyle
import com.lx3.mfilm.platform.*
import com.lx3.mfilm.settings.photoCatalogKey
import com.mikepenz.markdown.m3.Markdown
import com.mikepenz.markdown.m3.markdownColor
import com.mikepenz.markdown.m3.markdownTypography
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// V2 Achromatic Leica LUX / Halide Darkroom Palette (Zero mud-amber, zero boxy developer chrome)
private object V2Darkroom {
    val OledBlack = Color(0xFF000000)
    val SheetBg = Color(0xFF101012)
    val SheetRaised = Color(0xFF18181B)
    val PillFrost = Color(0x14FFFFFF)
    val PillFrostStrong = Color(0x22FFFFFF)
    val GlassBar = Color(0x96101012)
    val Hairline = Color(0x17FFFFFF)
    val InkPrimary = Color(0xFFF5F4F0)
    val InkSecondary = Color(0xFF9C9CA3)
    val InkMuted = Color(0xFF636369)
    val WhiteCta = Color(0xFFF5F4F0)
    val WhiteCtaInk = Color(0xFF0A0A0B)
    val LeicaRed = Color(0xFFE5392E)
    val SafeMint = Color(0xFF52C48A)
}

data class AiChatUiState(
    val sessions: List<ChatProjectSession> = emptyList(),
    val activeSessionId: String? = null,
    val isSending: Boolean = false,
    val statusText: String? = null,
    val streamingText: String? = null,
    val streamingReasoning: String? = null,
    val backgroundJobs: List<DarkroomJobRecord> = emptyList(),
    val manualWidgets: List<DarkroomWidgetType> = emptyList(),
    val lastAiTouchedDomains: Set<String> = emptySet(),
    val lastAiTouchedLabel: String? = null,
    val lastAiTouchedMs: Long = 0L
) {
    val activeSession: ChatProjectSession?
        get() = sessions.firstOrNull { it.id == activeSessionId } ?: sessions.firstOrNull()
}

private val SINGLE_QUICK_INTENTS = listOf(
    "出 3 套风格挑挑" to "这张我拿不准风格，帮我出 3 套差异明显的胶片试印方案给我挑",
    "暖金复古" to "先帮我看一下画面状态，调一个温暖复古的 Kodak Gold 200，加一点细腻银盐颗粒",
    "日系清透" to "调成清透空气感富士 Pro 400H，压稳高光、收一点橙色饱和度",
    "拍立得边框" to "给当前照片套上拍立得 600 边框，顺便加一点柔和夕阳漏光"
)

private val BATCH_QUICK_INTENTS = listOf(
    "整组智能分类修" to "先离线扫描图片夹里全部照片，按过曝、人像、风景分桶给出智能批处理计划单给我审阅",
    "拉齐曝光色温" to "帮我把当前图片夹里的整组照片离线拉齐曝光和色温基准",
    "生成酒红拼图" to "把当前这组照片生成一张深酒红亚麻底的拍立得拼图画报",
    "导出二次确认" to "帮我准备批量导出当前这组照片，弹出确认单让我核对"
)

/**
 * V2 Photo-First Flagship Darkroom AI Tab:
 * - Top: Full-bleed OLED live photo stage, Press & Hold "按住对比原片", long-press center pan when framed,
 *        floating glass header, and seamless filmstrip version rail.
 * - Bottom: Airy borderless DeepSeek Darkroom workbench with interactive parameter chips,
 *        Leica optical tick ruler dial, A/B/C proofing lightbox, circular multi-face selectors,
 *        3-column Contact Sheet batch review, Photo Clip tray, and 2-step export gate.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AiChatTabScreen(
    chatState: AiChatUiState,
    aiConfig: AiConfig,
    activePhotoName: String?,
    activePhotoPreview: Bitmap?,
    originalPreview: Bitmap? = null,
    filmStocks: List<FilmStock> = BuiltinFilmStocks,
    activeSettings: DevelopSettings = DevelopSettings(),
    activeFace: FaceRegion? = null,
    isComparingOriginal: Boolean = false,
    projectPhotos: List<CameraPhotoItem> = emptyList(),
    thumbnails: Map<String, Bitmap> = emptyMap(),
    onRequestThumb: (CameraPhotoItem) -> Unit = {},
    onSendMessage: (String) -> Unit,
    onStopGenerating: () -> Unit,
    onSelectSession: (String) -> Unit,
    onCreateSession: (String) -> Unit,
    onRenameSession: (String, String) -> Unit,
    onClearSession: (String) -> Unit,
    onDeleteSession: (String) -> Unit,
    onRestoreSettings: (DevelopSettings) -> Unit,
    onCheckoutCommit: (String) -> Unit = {},
    onRevertLastCommit: () -> Unit = {},
    onTweakParam: (String, Float) -> Unit = { _, _ -> },
    onStripParam: (String) -> Unit = {},
    onUpdateSettings: ((DevelopSettings) -> DevelopSettings) -> Unit = {},
    onPreviewLook: (LookProposal) -> Unit = {},
    onAdoptLook: (LookProposal) -> Unit = {},
    onToggleFaceRetouch: (Int) -> Unit = {},
    onToggleBatchItem: (String, String) -> Unit = { _, _ -> },
    onConfirmBatchPlan: (String) -> Unit = {},
    onRevertBatchCommit: (String) -> Unit = {},
    onConfirmExportProposal: (String) -> Unit = {},
    onConfirmExport: () -> Unit,
    onCompareOriginal: (Boolean) -> Unit = {},
    onPanFrameCrop: (Float, Float) -> Unit = { _, _ -> },
    onToggleClipPhoto: (String) -> Unit = {},
    onClipAllPhotos: () -> Unit = {},
    onToggleStyleRefPhoto: (String) -> Unit = {},
    onSetAgentMode: (AgentMode) -> Unit = {},
    onToggleDeepThinking: () -> Unit = {},
    onToggleLockDomain: (String) -> Unit = {},
    onSaveProjectMemory: (ProjectMemoryBrief) -> Unit = {},
    onToggleManualWidget: (DarkroomWidgetType) -> Unit = {},
    onCancelJob: (String) -> Unit = {},
    onPickPhoto: () -> Unit,
    onOpenActivePhotoEditor: () -> Unit,
    onUpdateAiConfig: ((AiConfig) -> AiConfig) -> Unit,
    onTestAiConnection: suspend (AiConfig) -> Result<String>
) {
    var showProjectSheet by remember { mutableStateOf(false) }
    var showClipSheet by remember { mutableStateOf(false) }
    var showApiSettings by remember { mutableStateOf(false) }
    val session = chatState.activeSession
    val commits = session?.safeCommits.orEmpty()
    val hasFrame = activeSettings.frameStyle != FilmFrameStyle.NONE
    val haptic = LocalHapticFeedback.current
    var isPanningFrame by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(V2Darkroom.OledBlack)
            .imePadding()
    ) {
        // 1. TOP HALF: Full-Bleed OLED Photo Stage (Photo is King!)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(if (activePhotoPreview != null) 0.44f else 0.16f)
                .background(V2Darkroom.OledBlack)
        ) {
            if (activePhotoPreview != null) {
                // Live photo canvas: when a frame is active, long-press center & drag pans photo inside the frame!
                DisposableEffect(activePhotoName, hasFrame) {
                    onDispose {
                        isPanningFrame = false
                        onCompareOriginal(false)
                    }
                }
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(activePhotoName, hasFrame) {
                            if (!hasFrame) return@pointerInput
                            detectDragGesturesAfterLongPress(
                                onDragStart = { offset ->
                                    val nx = offset.x / size.width.coerceAtLeast(1)
                                    val ny = offset.y / size.height.coerceAtLeast(1)
                                    if (nx in 0.15f..0.85f && ny in 0.15f..0.85f) {
                                        isPanningFrame = true
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    }
                                },
                                onDragEnd = { isPanningFrame = false },
                                onDragCancel = { isPanningFrame = false },
                                onDrag = { change, dragAmount ->
                                    if (isPanningFrame) {
                                        change.consume()
                                        val dx = 2f * dragAmount.x / size.width.coerceAtLeast(1)
                                        val dy = 2f * dragAmount.y / size.height.coerceAtLeast(1)
                                        onPanFrameCrop(dx, dy)
                                    }
                                }
                            )
                        }
                ) {
                    Image(
                        bitmap = activePhotoPreview.displayImage(),
                        contentDescription = activePhotoName,
                        contentScale = if (hasFrame) ContentScale.Fit else ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(
                                top = if (hasFrame) 46.dp else 0.dp,
                                bottom = if (commits.isNotEmpty()) 58.dp else 8.dp
                            )
                    )
                }

                // Bottom soft gradient into matte sheet
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(86.dp)
                        .align(Alignment.BottomCenter)
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Transparent, Color(0xDD000000), V2Darkroom.SheetBg)
                            )
                        )
                )

                // Subtle frame pan feedback badge
                if (isPanningFrame) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = V2Darkroom.WhiteCta,
                        modifier = Modifier.align(Alignment.Center)
                    ) {
                        Text(
                            "拖动调整框内构图 · 松手锁定",
                            color = V2Darkroom.WhiteCtaInk,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                        )
                    }
                } else if (hasFrame) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = Color(0x78000000),
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = 52.dp)
                    ) {
                        Text(
                            "长按画面居中可拖动框内构图",
                            color = Color(0xCCFFFFFF),
                            fontSize = 10.sp,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
                        )
                    }
                }

                // Press & Hold Original Compare Pill (NO split-slider per CC's rule!)
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = if (isComparingOriginal) V2Darkroom.WhiteCta else V2Darkroom.GlassBar,
                    border = BorderStroke(0.6.dp, V2Darkroom.Hairline),
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = 12.dp, bottom = if (commits.isNotEmpty()) 64.dp else 14.dp)
                        .pointerInput(Unit) {
                            detectTapGestures(
                                onPress = {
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
                    Text(
                        text = if (isComparingOriginal) "原片" else "按住对比原片",
                        color = if (isComparingOriginal) V2Darkroom.WhiteCtaInk else V2Darkroom.InkPrimary,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp)
                    )
                }

                // Filmstrip Version Rail (Seamless Git Checkout & Branching)
                if (commits.isNotEmpty()) {
                    FilmstripVersionRail(
                        commits = commits,
                        headCommitId = session?.headCommitId,
                        onCheckout = onCheckoutCommit,
                        onRevert = onRevertLastCommit,
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                    )
                }
            } else {
                // Empty photo stage invitation
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(top = 48.dp)
                        .clickable { onPickPhoto() },
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Outlined.PhotoLibrary, null, tint = V2Darkroom.InkSecondary, modifier = Modifier.size(18.dp))
                        Text("点此载入照片进入暗房画布", color = V2Darkroom.InkSecondary, fontSize = 12.5.sp)
                    }
                }
            }

            // Floating Frosted Top Header (Project pill + Version count + Settings)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopCenter)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = V2Darkroom.GlassBar,
                    border = BorderStroke(0.6.dp, V2Darkroom.Hairline),
                    modifier = Modifier.clickable { showProjectSheet = true }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(7.dp)
                    ) {
                        Box(
                            Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(if (aiConfig.isConfigured) V2Darkroom.LeicaRed else V2Darkroom.InkMuted)
                        )
                        Text(
                            text = session?.title ?: "默认暗房项目",
                            color = V2Darkroom.InkPrimary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.width(128.dp)
                        )
                        Text("▾", color = V2Darkroom.InkSecondary, fontSize = 11.sp)
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (activePhotoPreview != null) {
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = V2Darkroom.GlassBar,
                            border = BorderStroke(0.6.dp, V2Darkroom.Hairline),
                            modifier = Modifier.clickable { onOpenActivePhotoEditor() }
                        ) {
                            Text(
                                text = if (commits.isNotEmpty()) "版本 ${commits.size} · 原片只读" else "精修画布",
                                color = V2Darkroom.InkPrimary.copy(alpha = 0.9f),
                                fontSize = 10.5.sp,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                            )
                        }
                    }
                    Surface(
                        shape = CircleShape,
                        color = V2Darkroom.GlassBar,
                        border = BorderStroke(0.6.dp, V2Darkroom.Hairline),
                        modifier = Modifier
                            .size(30.dp)
                            .clickable { showApiSettings = true }
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                Icons.Outlined.Settings,
                                contentDescription = "DeepSeek API 设置",
                                tint = if (aiConfig.isConfigured) V2Darkroom.InkPrimary else V2Darkroom.LeicaRed,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                    }
                }
            }
        }

        // Unconfigured gentle callout
        if (!aiConfig.isConfigured) {
            Surface(
                color = Color(0xFF1C1312),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { showApiSettings = true }
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        "填入 DeepSeek API Key（仅存本机）即可开启对话暗房",
                        color = V2Darkroom.InkPrimary,
                        fontSize = 11.5.sp,
                        modifier = Modifier.weight(1f)
                    )
                    Text("配置 →", color = V2Darkroom.LeicaRed, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }

        // 2. BOTTOM HALF: Airy Borderless Darkroom Workbench Sheet
        DarkroomChatConversationBody(
            session = session,
            isSending = chatState.isSending,
            statusText = chatState.statusText,
            streamingText = chatState.streamingText,
            streamingReasoning = chatState.streamingReasoning,
            backgroundJobs = chatState.backgroundJobs,
            manualWidgets = chatState.manualWidgets,
            activePhotoName = activePhotoName,
            activeFace = activeFace,
            activeSettings = activeSettings,
            activePreview = activePhotoPreview,
            originalPreview = originalPreview,
            filmStocks = filmStocks,
            projectPhotos = projectPhotos,
            thumbnails = thumbnails,
            onRequestThumb = onRequestThumb,
            compact = false,
            onSendMessage = { if (!aiConfig.isConfigured) showApiSettings = true else onSendMessage(it) },
            onStopGenerating = onStopGenerating,
            onRestoreSettings = onRestoreSettings,
            onTweakParam = onTweakParam,
            onStripParam = onStripParam,
            onUpdateSettings = onUpdateSettings,
            onPreviewLook = onPreviewLook,
            onAdoptLook = onAdoptLook,
            onToggleFaceRetouch = onToggleFaceRetouch,
            onToggleBatchItem = onToggleBatchItem,
            onConfirmBatchPlan = onConfirmBatchPlan,
            onRevertBatchCommit = onRevertBatchCommit,
            onConfirmExportProposal = onConfirmExportProposal,
            onConfirmExport = onConfirmExport,
            onOpenClipSheet = { showClipSheet = true },
            onToggleStyleRefPhoto = onToggleStyleRefPhoto,
            onSetAgentMode = onSetAgentMode,
            onToggleDeepThinking = onToggleDeepThinking,
            onToggleLockDomain = onToggleLockDomain,
            onSaveProjectMemory = onSaveProjectMemory,
            onToggleManualWidget = onToggleManualWidget,
            onCancelJob = onCancelJob,
            modifier = Modifier
                .weight(if (activePhotoPreview != null) 0.56f else 0.84f)
                .background(V2Darkroom.SheetBg)
        )
    }

    if (showProjectSheet) {
        ProjectSessionsSheet(
            sessions = chatState.sessions,
            activeId = session?.id,
            onSelect = { id -> onSelectSession(id); showProjectSheet = false },
            onCreate = { title -> onCreateSession(title); showProjectSheet = false },
            onRename = onRenameSession,
            onClear = onClearSession,
            onDelete = onDeleteSession,
            onDismiss = { showProjectSheet = false }
        )
    }

    if (showClipSheet) {
        PhotoClipPickerSheet(
            photos = projectPhotos,
            thumbnails = thumbnails,
            clippedKeys = session?.safeClippedPhotoKeys.orEmpty().toSet(),
            styleRefKey = session?.styleRefPhotoKey,
            onRequestThumb = onRequestThumb,
            onToggleClip = onToggleClipPhoto,
            onClipAll = onClipAllPhotos,
            onToggleStyleRef = onToggleStyleRefPhoto,
            onDismiss = { showClipSheet = false }
        )
    }

    if (showApiSettings) {
        DeepSeekConfigDialog(
            config = aiConfig,
            onSave = { cfg -> onUpdateAiConfig { cfg }; showApiSettings = false },
            onTest = onTestAiConnection,
            onDismiss = { showApiSettings = false }
        )
    }
}

/**
 * Floating Half-Screen Editor Chat Sheet (also upgraded to V2 aesthetic + Dial + A/B + Export Gate).
 */
enum class EditorAiDockState { COLLAPSED, HALF, FULL }

@Composable
fun EditorAiChatSheet(
    chatState: AiChatUiState,
    aiConfig: AiConfig,
    activePhotoName: String?,
    activeFace: FaceRegion? = null,
    activeSettings: DevelopSettings = DevelopSettings(),
    activePreview: Bitmap? = null,
    originalPreview: Bitmap? = null,
    filmStocks: List<FilmStock> = BuiltinFilmStocks,
    projectPhotos: List<CameraPhotoItem> = emptyList(),
    thumbnails: Map<String, Bitmap> = emptyMap(),
    dockState: EditorAiDockState = EditorAiDockState.HALF,
    onSetDockState: (EditorAiDockState) -> Unit = {},
    onRequestThumb: (CameraPhotoItem) -> Unit = {},
    onSendMessage: (String) -> Unit,
    onStopGenerating: () -> Unit,
    onRestoreSettings: (DevelopSettings) -> Unit,
    onCheckoutCommit: (String) -> Unit = {},
    onRevertLastCommit: () -> Unit = {},
    onRevertLastAiCommit: () -> Unit = {},
    onTweakParam: (String, Float) -> Unit = { _, _ -> },
    onStripParam: (String) -> Unit = {},
    onUpdateSettings: ((DevelopSettings) -> DevelopSettings) -> Unit = {},
    onPreviewLook: (LookProposal) -> Unit = {},
    onAdoptLook: (LookProposal) -> Unit = {},
    onToggleFaceRetouch: (Int) -> Unit = {},
    onToggleBatchItem: (String, String) -> Unit = { _, _ -> },
    onConfirmBatchPlan: (String) -> Unit = {},
    onRevertBatchCommit: (String) -> Unit = {},
    onConfirmExportProposal: (String) -> Unit = {},
    onConfirmExport: () -> Unit,
    onToggleClipPhoto: (String) -> Unit = {},
    onClipAllPhotos: () -> Unit = {},
    onToggleStyleRefPhoto: (String) -> Unit = {},
    onSetAgentMode: (AgentMode) -> Unit = {},
    onToggleDeepThinking: () -> Unit = {},
    onToggleLockDomain: (String) -> Unit = {},
    onSaveProjectMemory: (ProjectMemoryBrief) -> Unit = {},
    onToggleManualWidget: (DarkroomWidgetType) -> Unit = {},
    onCancelJob: (String) -> Unit = {},
    onUpdateAiConfig: ((AiConfig) -> AiConfig) -> Unit,
    onTestAiConnection: suspend (AiConfig) -> Result<String>,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showApiSettings by remember { mutableStateOf(false) }
    var showClipSheet by remember { mutableStateOf(false) }
    val session = chatState.activeSession

    // Non-modal dockable co-editing panel: zero scrim, top canvas stays 100% interactive at all times!
    if (dockState == EditorAiDockState.COLLAPSED) {
        val activeJob = chatState.backgroundJobs.firstOrNull { it.isActive }
        val pillText = when {
            chatState.isSending -> chatState.statusText ?: "AI 协作中…"
            activeJob != null -> "后台 ${activeJob.done}/${activeJob.total.coerceAtLeast(1)}"
            !chatState.lastAiTouchedLabel.isNullOrBlank() &&
                System.currentTimeMillis() - chatState.lastAiTouchedMs < 4000L -> "AI 刚调 · ${chatState.lastAiTouchedLabel}"
            else -> "AI 暗房 · ${if (session?.safeAgentMode == AgentMode.DISCUSS) "探讨" else "共改"}"
        }
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = Color(0xE6101012),
            border = BorderStroke(
                width = 0.8.dp,
                color = if (chatState.isSending) V2Darkroom.LeicaRed.copy(alpha = 0.75f) else Color(0x38FFFFFF)
            ),
            shadowElevation = 10.dp,
            modifier = modifier
                .padding(horizontal = 12.dp, vertical = 10.dp)
                .clickable { onSetDockState(EditorAiDockState.HALF) }
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                if (chatState.isSending) {
                    CircularProgressIndicator(
                        color = V2Darkroom.LeicaRed,
                        strokeWidth = 1.6.dp,
                        modifier = Modifier.size(12.dp)
                    )
                } else {
                    Box(Modifier.size(7.dp).clip(CircleShape).background(if (aiConfig.isConfigured) V2Darkroom.LeicaRed else V2Darkroom.InkMuted))
                }
                Text(
                    pillText,
                    color = V2Darkroom.InkPrimary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text("展开", color = V2Darkroom.SafeMint, fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    } else {
        val heightFrac = if (dockState == EditorAiDockState.FULL) 0.78f else 0.46f
        Surface(
            shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
            color = V2Darkroom.SheetBg.copy(alpha = 0.96f),
            border = BorderStroke(0.8.dp, Color(0x28FFFFFF)),
            shadowElevation = 16.dp,
            modifier = modifier
                .fillMaxWidth()
                .fillMaxHeight(heightFrac)
                .navigationBarsPadding()
                .imePadding()
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                Box(
                    Modifier
                        .padding(top = 7.dp, bottom = 3.dp)
                        .width(38.dp)
                        .height(4.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(Color(0x44FFFFFF))
                        .align(Alignment.CenterHorizontally)
                        .clickable {
                            onSetDockState(
                                if (dockState == EditorAiDockState.HALF) EditorAiDockState.FULL else EditorAiDockState.HALF
                            )
                        }
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(Modifier.size(7.dp).clip(CircleShape).background(V2Darkroom.LeicaRed))
                    Text(
                        "暗房协作 · ${session?.title ?: "当前项目"}",
                        color = V2Darkroom.InkPrimary,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    if (session?.safeCommits?.any { it.safeAuthor == "AI" && !it.isOriginal } == true) {
                        Text(
                            "仅撤AI",
                            color = V2Darkroom.InkSecondary,
                            fontSize = 10.sp,
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(V2Darkroom.PillFrost)
                                .clickable { onRevertLastAiCommit() }
                                .padding(horizontal = 7.dp, vertical = 3.5.dp)
                        )
                    }
                    Text(
                        if (dockState == EditorAiDockState.FULL) "半屏" else "放大",
                        color = V2Darkroom.InkSecondary,
                        fontSize = 10.sp,
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(V2Darkroom.PillFrost)
                            .clickable {
                                onSetDockState(if (dockState == EditorAiDockState.FULL) EditorAiDockState.HALF else EditorAiDockState.FULL)
                            }
                            .padding(horizontal = 7.dp, vertical = 3.5.dp)
                    )
                    Text(
                        "收起",
                        color = V2Darkroom.InkPrimary,
                        fontSize = 10.sp,
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(V2Darkroom.PillFrostStrong)
                            .clickable { onSetDockState(EditorAiDockState.COLLAPSED) }
                            .padding(horizontal = 7.dp, vertical = 3.5.dp)
                    )
                    IconButton(onClick = { showApiSettings = true }, modifier = Modifier.size(26.dp)) {
                        Icon(Icons.Outlined.Settings, "设置", tint = V2Darkroom.InkSecondary, modifier = Modifier.size(15.dp))
                    }
                    IconButton(onClick = onDismiss, modifier = Modifier.size(26.dp)) {
                        Icon(Icons.Filled.Close, "关闭", tint = V2Darkroom.InkSecondary, modifier = Modifier.size(15.dp))
                    }
                }

                if (session?.safeCommits?.isNotEmpty() == true) {
                    FilmstripVersionRail(
                        commits = session.safeCommits,
                        headCommitId = session.headCommitId,
                        onCheckout = onCheckoutCommit,
                        onRevert = onRevertLastCommit,
                        showRevertButton = false,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 3.dp)
                    )
                }

                DarkroomChatConversationBody(
                    session = session,
                    isSending = chatState.isSending,
                    statusText = chatState.statusText,
                    streamingText = chatState.streamingText,
                    streamingReasoning = chatState.streamingReasoning,
                    backgroundJobs = chatState.backgroundJobs,
                    manualWidgets = chatState.manualWidgets,
                    activePhotoName = activePhotoName,
                    activeFace = activeFace,
                    activeSettings = activeSettings,
                    activePreview = activePreview,
                    originalPreview = originalPreview,
                    filmStocks = filmStocks,
                    projectPhotos = projectPhotos,
                    thumbnails = thumbnails,
                    onRequestThumb = onRequestThumb,
                    compact = true,
                    onSendMessage = { if (!aiConfig.isConfigured) showApiSettings = true else onSendMessage(it) },
                    onStopGenerating = onStopGenerating,
                    onRestoreSettings = onRestoreSettings,
                    onTweakParam = onTweakParam,
                    onStripParam = onStripParam,
                    onUpdateSettings = onUpdateSettings,
                    onPreviewLook = onPreviewLook,
                    onAdoptLook = onAdoptLook,
                    onToggleFaceRetouch = onToggleFaceRetouch,
                    onToggleBatchItem = onToggleBatchItem,
                    onConfirmBatchPlan = onConfirmBatchPlan,
                    onRevertBatchCommit = onRevertBatchCommit,
                    onConfirmExportProposal = onConfirmExportProposal,
                    onConfirmExport = onConfirmExport,
                    onOpenClipSheet = { showClipSheet = true },
                    onToggleStyleRefPhoto = onToggleStyleRefPhoto,
                    onSetAgentMode = onSetAgentMode,
                    onToggleDeepThinking = onToggleDeepThinking,
                    onToggleLockDomain = onToggleLockDomain,
                    onSaveProjectMemory = onSaveProjectMemory,
                    onToggleManualWidget = onToggleManualWidget,
                    onCancelJob = onCancelJob,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }

    if (showClipSheet) {
        PhotoClipPickerSheet(
            photos = projectPhotos,
            thumbnails = thumbnails,
            clippedKeys = session?.safeClippedPhotoKeys.orEmpty().toSet(),
            styleRefKey = session?.styleRefPhotoKey,
            onRequestThumb = onRequestThumb,
            onToggleClip = onToggleClipPhoto,
            onClipAll = onClipAllPhotos,
            onToggleStyleRef = onToggleStyleRefPhoto,
            onDismiss = { showClipSheet = false }
        )
    }

    if (showApiSettings) {
        DeepSeekConfigDialog(
            config = aiConfig,
            onSave = { cfg -> onUpdateAiConfig { cfg }; showApiSettings = false },
            onTest = onTestAiConnection,
            onDismiss = { showApiSettings = false }
        )
    }
}

/**
 * Reusable V2 Darkroom AI Assistant Body — shared between Android Tab, Android Editor Sheet,
 * and Desktop Studio Tri-Pane Right Inspector!
 */
@Composable
fun DarkroomChatConversationBody(
    session: ChatProjectSession?,
    isSending: Boolean,
    statusText: String?,
    streamingText: String? = null,
    streamingReasoning: String? = null,
    backgroundJobs: List<DarkroomJobRecord> = emptyList(),
    manualWidgets: List<DarkroomWidgetType> = emptyList(),
    activePhotoName: String?,
    activeFace: FaceRegion? = null,
    activeSettings: DevelopSettings = DevelopSettings(),
    activePreview: Bitmap? = null,
    originalPreview: Bitmap? = null,
    filmStocks: List<FilmStock> = BuiltinFilmStocks,
    projectPhotos: List<CameraPhotoItem> = emptyList(),
    thumbnails: Map<String, Bitmap> = emptyMap(),
    onRequestThumb: (CameraPhotoItem) -> Unit = {},
    compact: Boolean,
    onSendMessage: (String) -> Unit,
    onStopGenerating: () -> Unit,
    onRestoreSettings: (DevelopSettings) -> Unit,
    onTweakParam: (String, Float) -> Unit,
    onStripParam: (String) -> Unit,
    onUpdateSettings: ((DevelopSettings) -> DevelopSettings) -> Unit = {},
    onPreviewLook: (LookProposal) -> Unit,
    onAdoptLook: (LookProposal) -> Unit,
    onToggleFaceRetouch: (Int) -> Unit,
    onToggleBatchItem: (String, String) -> Unit,
    onConfirmBatchPlan: (String) -> Unit,
    onRevertBatchCommit: (String) -> Unit,
    onConfirmExportProposal: (String) -> Unit,
    onConfirmExport: () -> Unit,
    onOpenClipSheet: () -> Unit,
    onToggleStyleRefPhoto: (String) -> Unit,
    onSetAgentMode: (AgentMode) -> Unit = {},
    onToggleDeepThinking: () -> Unit = {},
    onToggleLockDomain: (String) -> Unit = {},
    onSaveProjectMemory: (ProjectMemoryBrief) -> Unit = {},
    onToggleManualWidget: (DarkroomWidgetType) -> Unit = {},
    onCancelJob: (String) -> Unit = {},
    onTextInputFocusChanged: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val messages = session?.safeMessages.orEmpty()
    val clippedKeys = session?.safeClippedPhotoKeys.orEmpty()
    val styleRefKey = session?.styleRefPhotoKey
    var draft by remember { mutableStateOf("") }
    var showMemoryDialog by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()

    LaunchedEffect(messages.size, isSending, streamingText?.length ?: 0) {
        if (messages.isNotEmpty() || !streamingText.isNullOrBlank()) {
            val target = (messages.size + if (isSending) 1 else 0 - 1).coerceAtLeast(0)
            runCatching { listState.animateScrollToItem(target) }
        }
    }

    if (showMemoryDialog && session != null) {
        ProjectMemoryDialog(
            projectTitle = session.title,
            memory = session.safeMemory,
            onSave = onSaveProjectMemory,
            onDismiss = { showMemoryDialog = false }
        )
    }

    Column(modifier = modifier.fillMaxWidth()) {
        AiCoEditModeStrip(
            mode = session?.safeAgentMode ?: AgentMode.ACT,
            deepThinking = session?.deepThinking ?: false,
            lockedDomains = session?.safeLockedDomains.orEmpty(),
            memoryEmpty = session?.safeMemory?.isEmpty() ?: true,
            activeJobs = backgroundJobs,
            onSetMode = onSetAgentMode,
            onToggleDeepThinking = onToggleDeepThinking,
            onToggleLock = onToggleLockDomain,
            onOpenMemory = { showMemoryDialog = true },
            onCancelJob = onCancelJob,
            onRequestManualWidget = onToggleManualWidget
        )

        if (manualWidgets.isNotEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                manualWidgets.forEach { wt ->
                    DarkroomWidgetHost(
                        widget = wt,
                        activeSettings = activeSettings,
                        filmStocks = filmStocks,
                        activePreview = activePreview,
                        originalPreview = originalPreview,
                        onUpdateSettings = onUpdateSettings,
                        onDismiss = { onToggleManualWidget(wt) }
                    )
                }
            }
        }

        if (messages.isEmpty()) {
            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = if (compact) 8.dp else 14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                item {
                    Text(
                        text = if (activePhotoName != null) "直接说你想调的感觉，或让我出 3 套样片给你挑。" else "挑一张或夹入一整组照片，我来做你的暗房搭档。",
                        color = V2Darkroom.InkPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        lineHeight = 20.sp
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "每步改图自动留版本，随时回退分叉 · 原片永久只读禁删 · 导出必经你确认",
                        color = V2Darkroom.InkMuted,
                        fontSize = 11.sp
                    )
                }
                val starters = if (clippedKeys.size >= 2) BATCH_QUICK_INTENTS else SINGLE_QUICK_INTENTS
                items(starters) { (title, prompt) ->
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = V2Darkroom.PillFrost,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSendMessage(prompt) }
                    ) {
                        Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                            Text(title, color = V2Darkroom.InkPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                            Spacer(Modifier.height(2.dp))
                            Text(prompt, color = V2Darkroom.InkSecondary, fontSize = 11.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                items(messages, key = { it.id }) { msg ->
                    V2ChatMessageItem(
                        msg = msg,
                        isSending = isSending,
                        activeFace = activeFace,
                        activeSettings = activeSettings,
                        activePreview = activePreview,
                        originalPreview = originalPreview,
                        filmStocks = filmStocks,
                        projectPhotos = projectPhotos,
                        thumbnails = thumbnails,
                        onRequestThumb = onRequestThumb,
                        onRestoreSettings = onRestoreSettings,
                        onTweakParam = onTweakParam,
                        onStripParam = onStripParam,
                        onUpdateSettings = onUpdateSettings,
                        onPreviewLook = onPreviewLook,
                        onAdoptLook = onAdoptLook,
                        onToggleFaceRetouch = onToggleFaceRetouch,
                        onToggleBatchItem = { pk -> onToggleBatchItem(msg.id, pk) },
                        onConfirmBatchPlan = { onConfirmBatchPlan(msg.id) },
                        onRevertBatchCommit = onRevertBatchCommit,
                        onConfirmExportProposal = { onConfirmExportProposal(msg.id) },
                        onConfirmExport = onConfirmExport,
                        onSendMessage = onSendMessage
                    )
                }

                if (isSending) {
                    item(key = "typing") {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(vertical = 4.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                CircularProgressIndicator(
                                    color = V2Darkroom.InkPrimary,
                                    strokeWidth = 1.6.dp,
                                    modifier = Modifier.size(13.dp)
                                )
                                Text(
                                    text = statusText ?: "正在暗房显影…",
                                    color = V2Darkroom.InkSecondary,
                                    fontSize = 11.5.sp
                                )
                            }
                            if (!streamingReasoning.isNullOrBlank()) {
                                ReasoningCollapsibleBubble(streamingReasoning)
                            }
                            if (!streamingText.isNullOrBlank()) {
                                Markdown(
                                    content = streamingText,
                                    colors = markdownColor(text = Color(0xFFDFDDD7)),
                                    typography = markdownTypography(
                                        text = TextStyle(fontSize = 12.6.sp, lineHeight = 18.5.sp, color = Color(0xFFDFDDD7)),
                                        paragraph = TextStyle(fontSize = 12.6.sp, lineHeight = 18.5.sp, color = Color(0xFFDFDDD7))
                                    )
                                )
                            }
                        }
                    }
                }
            }
        }

        // Bottom Photo Clip Tray + Quick Intents + Ultra-Clean Capsule Composer
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(V2Darkroom.SheetBg)
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            // Photo Clip Strip
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                item {
                    Surface(
                        shape = CircleShape,
                        color = V2Darkroom.PillFrostStrong,
                        modifier = Modifier
                            .size(28.dp)
                            .clickable { onOpenClipSheet() }
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Outlined.Add, "图片夹", tint = V2Darkroom.InkPrimary, modifier = Modifier.size(15.dp))
                        }
                    }
                }
                if (clippedKeys.isNotEmpty()) {
                    item {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = V2Darkroom.PillFrost,
                            modifier = Modifier.clickable { onOpenClipSheet() }
                        ) {
                            Text(
                                "图片夹 · ${clippedKeys.size}张",
                                color = V2Darkroom.InkPrimary,
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                            )
                        }
                    }
                } else if (activePhotoName != null) {
                    item {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = V2Darkroom.PillFrost,
                            modifier = Modifier.clickable { onOpenClipSheet() }
                        ) {
                            Text(
                                "当前 · ${activePhotoName.take(10)}",
                                color = V2Darkroom.InkSecondary,
                                fontSize = 10.5.sp,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                            )
                        }
                    }
                }
                if (!styleRefKey.isNullOrBlank()) {
                    val refItem = projectPhotos.firstOrNull { photoCatalogKey(it) == styleRefKey }
                    item {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = V2Darkroom.PillFrostStrong,
                            modifier = Modifier.clickable { onToggleStyleRefPhoto(styleRefKey) }
                        ) {
                            Text(
                                "参考色调 · ${refItem?.baseName?.take(8) ?: "已定"} ×",
                                color = V2Darkroom.InkPrimary,
                                fontSize = 10.5.sp,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                            )
                        }
                    }
                }
                // Context-aware quick action chips
                val quickList = if (clippedKeys.size >= 2) BATCH_QUICK_INTENTS.take(3) else SINGLE_QUICK_INTENTS.take(3)
                items(quickList) { (label, prompt) ->
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = Color(0x0DFFFFFF),
                        modifier = Modifier.clickable(enabled = !isSending) { onSendMessage(prompt) }
                    ) {
                        Text(
                            label,
                            color = V2Darkroom.InkSecondary,
                            fontSize = 10.5.sp,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
                        )
                    }
                }
            }

            // Sleek Capsule Input
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(24.dp))
                    .background(V2Darkroom.SheetRaised)
                    .padding(start = 15.dp, end = 6.dp, top = 5.dp, bottom = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(modifier = Modifier.weight(1f).padding(vertical = 5.dp)) {
                    if (draft.isEmpty()) {
                        Text(
                            text = if (clippedKeys.size >= 2) "对这 ${clippedKeys.size} 张说批量想法，或聊方案…" else "继续改图、出 3 套挑挑，或聊想法…",
                            color = V2Darkroom.InkMuted,
                            fontSize = 12.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    BasicTextField(
                        value = draft,
                        onValueChange = { draft = it },
                        textStyle = TextStyle(color = V2Darkroom.InkPrimary, fontSize = 13.sp, lineHeight = 18.sp),
                        cursorBrush = SolidColor(V2Darkroom.InkPrimary),
                        maxLines = 3,
                        modifier = Modifier
                            .fillMaxWidth()
                            .onFocusChanged { onTextInputFocusChanged(it.isFocused) }
                    )
                }

                if (isSending) {
                    Surface(
                        shape = CircleShape,
                        color = V2Darkroom.PillFrostStrong,
                        modifier = Modifier
                            .size(32.dp)
                            .clickable { onStopGenerating() }
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Outlined.StopCircle, "停止", tint = V2Darkroom.LeicaRed, modifier = Modifier.size(18.dp))
                        }
                    }
                } else {
                    val canSend = draft.isNotBlank()
                    Surface(
                        shape = CircleShape,
                        color = if (canSend) V2Darkroom.WhiteCta else V2Darkroom.PillFrost,
                        modifier = Modifier
                            .size(32.dp)
                            .clickable(enabled = canSend) {
                                val t = draft.trim()
                                if (t.isNotEmpty()) {
                                    draft = ""
                                    onSendMessage(t)
                                }
                            }
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                Icons.Rounded.ArrowUpward,
                                contentDescription = "发送",
                                tint = if (canSend) V2Darkroom.WhiteCtaInk else V2Darkroom.InkMuted,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

/** Seamless Filmstrip Version Rail (Git commits rendered like analog film frames, zero CLI jargon). */
@Composable
fun FilmstripVersionRail(
    commits: List<DarkroomCommit>,
    headCommitId: String?,
    onCheckout: (String) -> Unit,
    onRevert: () -> Unit,
    showRevertButton: Boolean = true,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        LazyRow(
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            items(commits, key = { it.id }) { commit ->
                val active = commit.id == headCommitId
                val snapFile = remember(commit.snapshotPath) {
                    commit.snapshotPath?.takeIf { it.isNotBlank() }?.let(::File)?.takeIf { it.isFile }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (commit.isBranch) {
                        Text("⎇", color = Color(0x99FFFFFF), fontSize = 11.sp)
                    }
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { onCheckout(commit.id) }
                            .padding(horizontal = 2.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(RoundedCornerShape(9.dp))
                                .background(Color(0xFF1F1F22))
                                .border(
                                    width = if (active) 2.dp else 1.dp,
                                    color = if (active) Color.White else Color(0x38FFFFFF),
                                    shape = RoundedCornerShape(9.dp)
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            if (snapFile != null) {
                                AsyncImage(
                                    model = snapFile,
                                    contentDescription = commit.label,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            } else {
                                Text(
                                    text = if (commit.isBatch) "组" else commit.shortCode.take(3),
                                    color = Color.White,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                            if (!commit.isOriginal) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .padding(2.dp)
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(if (commit.safeAuthor == "HUMAN") V2Darkroom.SafeMint else V2Darkroom.LeicaRed)
                                        .padding(horizontal = 2.5.dp, vertical = 0.5.dp)
                                ) {
                                    Text(
                                        if (commit.safeAuthor == "HUMAN") "人" else "AI",
                                        color = Color.Black,
                                        fontSize = 6.5.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = commit.label.take(5),
                            color = if (active) Color.White else Color(0x9EFFFFFF),
                            fontSize = 9.5.sp,
                            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                            maxLines = 1
                        )
                    }
                }
            }
        }

        if (showRevertButton && commits.size > 1) {
            Spacer(Modifier.width(8.dp))
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = V2Darkroom.PillFrostStrong,
                modifier = Modifier.clickable { onRevert() }
            ) {
                Text(
                    "↩ 回退",
                    color = Color.White,
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                )
            }
        }
    }
}

@Composable
private fun V2ChatMessageItem(
    msg: DarkroomChatMessage,
    isSending: Boolean = false,
    activeFace: FaceRegion?,
    activeSettings: DevelopSettings,
    activePreview: Bitmap? = null,
    originalPreview: Bitmap? = null,
    filmStocks: List<FilmStock> = BuiltinFilmStocks,
    projectPhotos: List<CameraPhotoItem>,
    thumbnails: Map<String, Bitmap>,
    onRequestThumb: (CameraPhotoItem) -> Unit,
    onRestoreSettings: (DevelopSettings) -> Unit,
    onTweakParam: (String, Float) -> Unit,
    onStripParam: (String) -> Unit,
    onUpdateSettings: ((DevelopSettings) -> DevelopSettings) -> Unit = {},
    onPreviewLook: (LookProposal) -> Unit,
    onAdoptLook: (LookProposal) -> Unit,
    onToggleFaceRetouch: (Int) -> Unit,
    onToggleBatchItem: (String) -> Unit,
    onConfirmBatchPlan: () -> Unit,
    onRevertBatchCommit: (String) -> Unit,
    onConfirmExportProposal: () -> Unit,
    onConfirmExport: () -> Unit,
    onSendMessage: (String) -> Unit
) {
    val isUser = msg.role == "user"
    if (isUser) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            Surface(
                shape = RoundedCornerShape(18.dp, 18.dp, 4.dp, 18.dp),
                color = Color(0x17FFFFFF),
                modifier = Modifier.fillMaxWidth(0.86f)
            ) {
                Text(
                    text = msg.text,
                    color = V2Darkroom.InkPrimary,
                    fontSize = 12.5.sp,
                    lineHeight = 18.sp,
                    modifier = Modifier.padding(horizontal = 13.dp, vertical = 9.dp)
                )
            }
        }
        return
    }

    // Assistant: Borderless editorial typography + tactile human-in-the-loop widgets
    var selectedChipKey by remember(msg.id, msg.safeDiffChips.size) {
        mutableStateOf(msg.safeDiffChips.firstOrNull { it.editable }?.key)
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (!msg.reasoningText.isNullOrBlank()) {
            ReasoningCollapsibleBubble(msg.reasoningText)
        }
        Markdown(
            content = msg.text,
            colors = markdownColor(
                text = Color(0xFFDFDDD7),
                codeText = V2Darkroom.InkPrimary,
                codeBackground = V2Darkroom.SheetRaised,
                inlineCodeBackground = V2Darkroom.SheetRaised,
                dividerColor = V2Darkroom.Hairline
            ),
            typography = markdownTypography(
                text = TextStyle(fontSize = 12.8.sp, lineHeight = 19.sp, color = Color(0xFFDFDDD7)),
                paragraph = TextStyle(fontSize = 12.8.sp, lineHeight = 19.sp, color = Color(0xFFDFDDD7)),
                h3 = TextStyle(fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, color = V2Darkroom.InkPrimary)
            )
        )

        // 0. Declarative Native Darkroom Widgets (MCP-Apps-inspired live bi-directional controls)
        msg.safeWidgets.forEach { wt ->
            DarkroomWidgetHost(
                widget = wt,
                activeSettings = activeSettings,
                filmStocks = filmStocks,
                activePreview = activePreview,
                originalPreview = originalPreview,
                onUpdateSettings = onUpdateSettings
            )
        }

        // 1. Interactive Frosted Parameter Diff Pills + Leica Optical Tick Ruler Dial
        val chips = msg.safeDiffChips
        if (chips.isNotEmpty()) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(chips, key = { it.key }) { chip ->
                    val isSel = chip.editable && chip.key == selectedChipKey
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = if (isSel) V2Darkroom.WhiteCta else V2Darkroom.PillFrost,
                        modifier = Modifier.clickable {
                            if (chip.editable) selectedChipKey = if (isSel) null else chip.key
                        }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Text(
                                text = chip.label,
                                color = if (isSel) V2Darkroom.WhiteCtaInk else V2Darkroom.InkSecondary,
                                fontSize = 11.sp
                            )
                            Text(
                                text = chip.valueText,
                                color = if (isSel) V2Darkroom.WhiteCtaInk else V2Darkroom.InkPrimary,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            if (chip.removable) {
                                Text(
                                    text = "×",
                                    color = if (isSel) Color(0x88000000) else V2Darkroom.InkMuted,
                                    fontSize = 11.sp,
                                    modifier = Modifier
                                        .clickable { onStripParam(chip.key) }
                                        .padding(start = 2.dp)
                                )
                            }
                        }
                    }
                }
            }

            val activeChip = chips.firstOrNull { it.editable && it.key == selectedChipKey }
            if (activeChip != null) {
                LeicaOpticalTickDial(
                    label = "${activeChip.label} · 实时微调并同步给 AI",
                    value = activeChip.currentValue,
                    valueRange = activeChip.minValue..activeChip.maxValue,
                    valueText = DarkroomVersionUtils.formatChipValue(activeChip.key, activeChip.currentValue),
                    onValueChange = { v -> onTweakParam(activeChip.key, v) }
                )
            }
        }

        // 2. Human-Controlled Portrait Dial Card (AI NEVER warps faces — hands dials + face chips to human!)
        val faces = activeFace?.allFaces().orEmpty()
        if (msg.portraitControlsOpen || (faces.size >= 2 && (chips.any { it.key == "smooth" || it.key == "slim" } || msg.safeLookProposals.isNotEmpty()))) {
            val adj = activeSettings.adjustments
            var activePortraitKey by remember(msg.id) { mutableStateOf("slim") }
            val portraitParams = listOf(
                Triple("slim", "自然瘦脸", adj.slim),
                Triple("jawTrim", "收下颌", adj.jawTrim),
                Triple("smooth", "轻磨皮", adj.smooth),
                Triple("waist", "收腰", adj.waist)
            )
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(Color(0x0DFFFFFF))
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(9.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("人像手动微调（由你亲手控制 · 实时同步 AI）", color = V2Darkroom.InkPrimary, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                }
                if (faces.size >= 2) {
                    val skipped = adj.safeSkippedFaceIndices
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        val activeNums = faces.indices.filterNot { it in skipped }.map { it + 1 }
                        Text(
                            if (activeNums.isEmpty()) "点击编号选择要修的脸" else "生效人脸：${activeNums.joinToString("、")} 号",
                            color = V2Darkroom.InkSecondary,
                            fontSize = 10.5.sp
                        )
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(faces.indices.toList()) { idx ->
                                val enabled = idx !in skipped
                                Surface(
                                    shape = CircleShape,
                                    color = if (enabled) V2Darkroom.WhiteCta else V2Darkroom.PillFrost,
                                    modifier = Modifier
                                        .size(26.dp)
                                        .clickable { onToggleFaceRetouch(idx) }
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Text(
                                            "${idx + 1}",
                                            color = if (enabled) V2Darkroom.WhiteCtaInk else V2Darkroom.InkSecondary,
                                            fontSize = 10.5.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                if (msg.portraitControlsOpen) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(portraitParams) { (k, lbl, v) ->
                            val sel = k == activePortraitKey
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = if (sel) V2Darkroom.WhiteCta else V2Darkroom.PillFrost,
                                modifier = Modifier.clickable { activePortraitKey = k }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(lbl, color = if (sel) V2Darkroom.WhiteCtaInk else V2Darkroom.InkSecondary, fontSize = 11.sp)
                                    Text("${(v * 100).toInt()}%", color = if (sel) V2Darkroom.WhiteCtaInk else V2Darkroom.InkPrimary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                    }
                    val curTriple = portraitParams.firstOrNull { it.first == activePortraitKey } ?: portraitParams.first()
                    LeicaOpticalTickDial(
                        label = "${curTriple.second} · 亲手拖动（调完自动告知 AI）",
                        value = curTriple.third,
                        valueRange = 0f..0.8f,
                        valueText = "${(curTriple.third * 100).toInt()}%",
                        onValueChange = { v -> onTweakParam(curTriple.first, v) }
                    )
                }
            }
        }

        // 3. A/B/C Darkroom Proofing Lightbox
        val looks = msg.safeLookProposals
        if (looks.isNotEmpty()) {
            var pickedIdx by remember(msg.id) { mutableStateOf(0) }
            Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    looks.forEachIndexed { idx, look ->
                        val picked = idx == pickedIdx
                        val lookFile = remember(look.snapshotPath) {
                            look.snapshotPath?.takeIf { it.isNotBlank() }?.let(::File)?.takeIf { it.isFile }
                        }
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier
                                .weight(1f)
                                .clickable {
                                    pickedIdx = idx
                                    onPreviewLook(look)
                                }
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(104.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(Color(0xFF1A1A1D))
                                    .border(
                                        width = if (picked) 2.dp else 0.6.dp,
                                        color = if (picked) Color.White else V2Darkroom.Hairline,
                                        shape = RoundedCornerShape(14.dp)
                                    )
                            ) {
                                if (lookFile != null) {
                                    AsyncImage(
                                        model = lookFile,
                                        contentDescription = look.title,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                }
                                Surface(
                                    shape = CircleShape,
                                    color = if (picked) Color.White else Color(0x8A000000),
                                    modifier = Modifier
                                        .align(Alignment.TopStart)
                                        .padding(6.dp)
                                        .size(20.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Text(
                                            look.letter,
                                            color = if (picked) Color.Black else Color.White,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            }
                            Spacer(Modifier.height(4.dp))
                            Text(
                                look.title,
                                color = if (picked) Color.White else V2Darkroom.InkSecondary,
                                fontSize = 11.sp,
                                fontWeight = if (picked) FontWeight.SemiBold else FontWeight.Normal,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
                val chosen = looks.getOrNull(pickedIdx)
                if (chosen != null) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(22.dp),
                            color = V2Darkroom.PillFrostStrong,
                            modifier = Modifier.clickable(enabled = !isSending) {
                                val prevNames = looks.joinToString("、") {
                                    val fk = com.lx3.mfilm.model.BuiltinFilmStocks.firstOrNull { st -> st.index == it.settings.filmIndex }?.key
                                    if (fk != null) "${it.title}($fk)" else it.title
                                }
                                onSendMessage("这批 3 套方案（$prevNames）我想再多看看，请避开刚才的胶片再出 3 套全新方向的试印方案给我挑")
                            }
                        ) {
                            Text(
                                "换一批",
                                color = V2Darkroom.InkPrimary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                            )
                        }
                        Surface(
                            shape = RoundedCornerShape(22.dp),
                            color = V2Darkroom.WhiteCta,
                            modifier = Modifier
                                .weight(1f)
                                .clickable { onAdoptLook(chosen) }
                        ) {
                            Text(
                                "采纳方案 ${chosen.letter} · ${chosen.title}",
                                color = V2Darkroom.WhiteCtaInk,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(vertical = 10.dp)
                            )
                        }
                    }
                }
            }
        }

        // 4. Contact Sheet Human-in-the-Loop Batch Review Grid
        msg.batchProposal?.let { plan ->
            BatchContactSheetReviewCard(
                plan = plan,
                projectPhotos = projectPhotos,
                thumbnails = thumbnails,
                onRequestThumb = onRequestThumb,
                onToggleItem = onToggleBatchItem,
                onConfirmApply = onConfirmBatchPlan,
                onRevertBatch = { cid -> onRevertBatchCommit(cid) }
            )
        }

        // 5. Mandatory Two-Step Export Gate Card
        val exp = msg.exportProposal
        if (exp != null) {
            TwoStepExportGateCard(
                proposal = exp,
                onConfirm = onConfirmExportProposal
            )
        } else if (msg.exportReady) {
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = V2Darkroom.WhiteCta,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onConfirmExport() }
            ) {
                Text(
                    "确认导出当前成片到相册",
                    color = V2Darkroom.WhiteCtaInk,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(vertical = 10.dp)
                )
            }
        } else if (msg.settingsSnapshot != null && chips.isEmpty() && looks.isEmpty()) {
            // Compact rollback action for legacy messages without chips
            Text(
                "↩ 切回这一步版本",
                color = V2Darkroom.InkSecondary,
                fontSize = 11.sp,
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .background(V2Darkroom.PillFrost)
                    .clickable { onRestoreSettings(msg.settingsSnapshot) }
                    .padding(horizontal = 10.dp, vertical = 5.dp)
            )
        }
    }
}

/** Custom Canvas Leica Optical Tick Ruler Dial (tactile horizontal drag with red indicator needle). */
@Composable
private fun LeicaOpticalTickDial(
    label: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    valueText: String,
    onValueChange: (Float) -> Unit
) {
    var localVal by remember(label) { mutableFloatStateOf(value) }
    var isDragging by remember(label) { mutableStateOf(false) }
    val latestOnChange by rememberUpdatedState(onValueChange)
    LaunchedEffect(value) {
        if (!isDragging) localVal = value
    }
    val span = (valueRange.endInclusive - valueRange.start).coerceAtLeast(0.001f)
    val frac = ((localVal - valueRange.start) / span).coerceIn(0f, 1f)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(Color(0x0BFFFFFF))
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Bottom
        ) {
            Text(label, color = V2Darkroom.InkSecondary, fontSize = 11.sp)
            Text(
                valueText,
                color = V2Darkroom.InkPrimary,
                fontSize = 14.5.sp,
                fontWeight = FontWeight.SemiBold,
                fontFamily = FontFamily.Monospace
            )
        }
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(26.dp)
                .pointerInput(label, valueRange) {
                    detectDragGestures(
                        onDragStart = { isDragging = true },
                        onDragEnd = { isDragging = false },
                        onDragCancel = { isDragging = false },
                        onDrag = { change, dragAmount ->
                            change.consume()
                            val delta = (dragAmount.x / size.width.coerceAtLeast(1)) * span
                            val next = (localVal + delta).coerceIn(valueRange.start, valueRange.endInclusive)
                            localVal = next
                            latestOnChange(next)
                        }
                    )
                }
        ) {
            val ticks = 24
            val w = size.width
            val h = size.height
            for (i in 0..ticks) {
                val x = w * (i.toFloat() / ticks)
                val isCenter = i == ticks / 2
                val isMajor = i % 4 == 0
                val tickH = when {
                    isCenter -> h * 0.72f
                    isMajor -> h * 0.58f
                    else -> h * 0.34f
                }
                drawLine(
                    color = when {
                        isCenter -> Color(0x88FFFFFF)
                        isMajor -> Color(0x55FFFFFF)
                        else -> Color(0x2BFFFFFF)
                    },
                    start = Offset(x, h),
                    end = Offset(x, h - tickH),
                    strokeWidth = if (isCenter) 2.2f else 1.5f,
                    cap = StrokeCap.Round
                )
            }
            val needleX = (w * frac).coerceIn(2f, w - 2f)
            drawLine(
                color = V2Darkroom.LeicaRed,
                start = Offset(needleX, h),
                end = Offset(needleX, 2f),
                strokeWidth = 3.2f,
                cap = StrokeCap.Round
            )
        }
    }
}

/** 3-Column Contact Sheet Human-in-the-Loop Batch Review Grid. */
@Composable
private fun BatchContactSheetReviewCard(
    plan: BatchPlanProposal,
    projectPhotos: List<CameraPhotoItem>,
    thumbnails: Map<String, Bitmap>,
    onRequestThumb: (CameraPhotoItem) -> Unit,
    onToggleItem: (String) -> Unit,
    onConfirmApply: () -> Unit,
    onRevertBatch: (String) -> Unit
) {
    val allItems = plan.safeItems
    val buckets = remember(allItems) { listOf("全部") + allItems.map { it.bucket }.distinct() }
    var activeBucket by remember(plan.id) { mutableStateOf("全部") }
    val visibleItems = remember(allItems, activeBucket) {
        if (activeBucket == "全部") allItems else allItems.filter { it.bucket == activeBucket }
    }
    val selectedCount = allItems.count { it.included }
    val photoByKey = remember(projectPhotos) { projectPhotos.associateBy { photoCatalogKey(it) } }
    val applied = plan.appliedCommitId != null && !plan.reverted

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(Color(0xFF0A0A0B))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("${plan.title} · ${allItems.size} 张", color = V2Darkroom.InkPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
            Text(
                if (applied) "已生效 · 可回退" else if (plan.reverted) "已整组回退" else "点照片取消勾选",
                color = if (applied) V2Darkroom.SafeMint else V2Darkroom.InkSecondary,
                fontSize = 10.5.sp
            )
        }

        // Bucket filter tabs
        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(buckets) { b ->
                val count = if (b == "全部") allItems.size else allItems.count { it.bucket == b }
                val sel = b == activeBucket
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = if (sel) V2Darkroom.WhiteCta else V2Darkroom.PillFrost,
                    modifier = Modifier.clickable { activeBucket = b }
                ) {
                    Text(
                        "$b $count",
                        color = if (sel) V2Darkroom.WhiteCtaInk else V2Darkroom.InkSecondary,
                        fontSize = 10.5.sp,
                        fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Normal,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                    )
                }
            }
        }

        // 3-Column Contact Sheet Grid (default 9 shown inline, expandable to review every photo)
        var showAllItems by remember(plan.id) { mutableStateOf(false) }
        val displayedItems = if (showAllItems) visibleItems else visibleItems.take(9)
        val previewRows = displayedItems.chunked(3)
        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
            previewRows.forEach { rowItems ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    rowItems.forEach { item ->
                        val camItem = photoByKey[item.photoKey]
                        val bmp = camItem?.let { thumbnails[it.id] }
                        LaunchedEffect(camItem?.id) {
                            if (camItem != null && thumbnails[camItem.id] == null) {
                                onRequestThumb(camItem)
                            }
                        }
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .aspectRatio(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .background(V2Darkroom.SheetRaised)
                                .clickable(enabled = !applied) { onToggleItem(item.photoKey) }
                        ) {
                            if (bmp != null) {
                                Image(
                                    bitmap = bmp.displayImage(),
                                    contentDescription = item.baseName,
                                    contentScale = ContentScale.Crop,
                                    alpha = if (item.included) 1f else 0.32f,
                                    modifier = Modifier.fillMaxSize()
                                )
                            } else {
                                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                    Text(item.baseName.take(6), color = V2Darkroom.InkMuted, fontSize = 9.sp)
                                }
                            }
                            // Circular check indicator
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(5.dp)
                                    .size(18.dp)
                                    .clip(CircleShape)
                                    .background(if (item.included) Color.White else Color(0x88000000))
                                    .border(1.dp, if (item.included) Color.White else Color(0x88FFFFFF), CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                if (item.included) {
                                    Icon(Icons.Filled.Check, null, tint = Color.Black, modifier = Modifier.size(12.dp))
                                }
                            }
                            // Per-photo delta overlay
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = Color(0xA6000000),
                                modifier = Modifier
                                    .align(Alignment.BottomStart)
                                    .fillMaxWidth()
                                    .padding(4.dp)
                            ) {
                                Text(
                                    text = if (item.included) item.deltaSummary else "已排除 · 不改",
                                    color = V2Darkroom.InkPrimary,
                                    fontSize = 9.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                    repeat(3 - rowItems.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
        if (visibleItems.size > 9) {
            Text(
                text = if (showAllItems) "收起预览（显示前 9 张）" else "展开查看全部 ${visibleItems.size} 张以逐张勾选 ›",
                color = V2Darkroom.InkPrimary,
                fontSize = 10.5.sp,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable { showAllItems = !showAllItems }
                    .padding(horizontal = 4.dp, vertical = 2.dp)
            )
        }

        // Action row: Revert + Confirm
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            val appliedCommitId = plan.appliedCommitId
            if (appliedCommitId != null) {
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = V2Darkroom.PillFrostStrong,
                    modifier = Modifier
                        .weight(1f)
                        .clickable { onRevertBatch(appliedCommitId) }
                ) {
                    Text(
                        "↩ 一键整组回退",
                        color = V2Darkroom.InkPrimary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(vertical = 10.dp)
                    )
                }
            } else {
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = if (selectedCount > 0) V2Darkroom.WhiteCta else V2Darkroom.PillFrost,
                    modifier = Modifier
                        .weight(1f)
                        .clickable(enabled = selectedCount > 0) { onConfirmApply() }
                ) {
                    Text(
                        "应用到已选 $selectedCount 张",
                        color = if (selectedCount > 0) V2Darkroom.WhiteCtaInk else V2Darkroom.InkMuted,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(vertical = 10.dp)
                    )
                }
            }
        }
    }
}

/** Mandatory Two-Step Safe Export Gate (AI can never silently overwrite or delete files). */
@Composable
private fun TwoStepExportGateCard(
    proposal: ExportProposal,
    onConfirm: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(Color(0xFF141416))
            .border(0.7.dp, V2Darkroom.Hairline, RoundedCornerShape(20.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                Box(Modifier.size(7.dp).clip(CircleShape).background(if (proposal.confirmed) V2Darkroom.SafeMint else V2Darkroom.LeicaRed))
                Text("导出二次确认", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            }
            Text(
                if (proposal.confirmed) "已确认导出" else "AI 不可跳过",
                color = if (proposal.confirmed) V2Darkroom.SafeMint else V2Darkroom.LeicaRed,
                fontSize = 10.5.sp,
                fontWeight = FontWeight.SemiBold
            )
        }

        if (proposal.blurryReviewCount > 0) {
            Text(
                "已检测到 ${proposal.blurryReviewCount} 张轻微脱焦，仅标为「建议复查」未做删除。",
                color = V2Darkroom.InkSecondary,
                fontSize = 11.sp
            )
        }

        Column {
            ExportKvRow("导出范围", "${proposal.photoCount} 张" + if (proposal.includesCollage) " + 拍立得画报 ×1" else "")
            ExportKvRow("当前版本", proposal.versionLabel.ifBlank { "当前暗房参数" })
            ExportKvRow("输出规格", proposal.formatSummary)
            ExportKvRow("保存目录", proposal.targetFolder)
            ExportKvRow("原片安全", "只读原卡 · 0 文件被删除或覆盖", valueColor = V2Darkroom.SafeMint)
        }

        Surface(
            shape = RoundedCornerShape(22.dp),
            color = if (proposal.confirmed) V2Darkroom.PillFrost else V2Darkroom.WhiteCta,
            modifier = Modifier
                .fillMaxWidth()
                .clickable(enabled = !proposal.confirmed) { onConfirm() }
        ) {
            Text(
                text = if (proposal.confirmed) "✓ 已触发导出" else "确认导出 ${proposal.photoCount} 张",
                color = if (proposal.confirmed) V2Darkroom.SafeMint else V2Darkroom.WhiteCtaInk,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(vertical = 10.dp)
            )
        }
    }
}

@Composable
private fun ExportKvRow(k: String, v: String, valueColor: Color = V2Darkroom.InkPrimary) {
    HorizontalDivider(color = V2Darkroom.Hairline, thickness = 0.5.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 7.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(k, color = V2Darkroom.InkSecondary, fontSize = 11.5.sp)
        Text(v, color = valueColor, fontSize = 11.5.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Photo Clip & Style Reference Picker Bottom Sheet. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PhotoClipPickerSheet(
    photos: List<CameraPhotoItem>,
    thumbnails: Map<String, Bitmap>,
    clippedKeys: Set<String>,
    styleRefKey: String?,
    onRequestThumb: (CameraPhotoItem) -> Unit,
    onToggleClip: (String) -> Unit,
    onClipAll: () -> Unit,
    onToggleStyleRef: (String) -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = V2Darkroom.SheetBg
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("图片夹 · 指定 AI 改图范围", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                    Text("点图加入/移出批量夹 · 长按任意图设为「风格参考」", color = V2Darkroom.InkSecondary, fontSize = 11.sp)
                }
                TextButton(onClick = onClipAll) {
                    Text("全选 (${photos.size})", color = V2Darkroom.InkPrimary, fontSize = 12.sp)
                }
            }

            if (photos.isEmpty()) {
                Text("当前项目还没有载入照片，请先在「相机」页连接或选择目录。", color = V2Darkroom.InkMuted, fontSize = 12.sp, modifier = Modifier.padding(vertical = 24.dp))
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(4),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.heightIn(max = 360.dp)
                ) {
                    items(photos, key = { it.id }) { item ->
                        val k = photoCatalogKey(item)
                        val inClip = k in clippedKeys
                        val isRef = k == styleRefKey
                        val bmp = thumbnails[item.id]
                        LaunchedEffect(item.id) {
                            if (thumbnails[item.id] == null) onRequestThumb(item)
                        }
                        Box(
                            modifier = Modifier
                                .aspectRatio(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .background(V2Darkroom.SheetRaised)
                                .border(
                                    width = if (isRef || inClip) 2.dp else 0.5.dp,
                                    color = if (isRef) V2Darkroom.LeicaRed else if (inClip) Color.White else V2Darkroom.Hairline,
                                    shape = RoundedCornerShape(10.dp)
                                )
                                .pointerInput(k) {
                                    detectTapGestures(
                                        onTap = { onToggleClip(k) },
                                        onLongPress = { onToggleStyleRef(k) }
                                    )
                                }
                        ) {
                            if (bmp != null) {
                                Image(
                                    bitmap = bmp.displayImage(),
                                    contentDescription = item.baseName,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                            if (isRef) {
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = V2Darkroom.LeicaRed,
                                    modifier = Modifier.align(Alignment.BottomStart).padding(4.dp)
                                ) {
                                    Text("参考", color = Color.White, fontSize = 9.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp))
                                }
                            }
                            if (inClip) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .padding(4.dp)
                                        .size(16.dp)
                                        .clip(CircleShape)
                                        .background(Color.White),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(Icons.Filled.Check, null, tint = Color.Black, modifier = Modifier.size(11.dp))
                                }
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ProjectSessionsSheet(
    sessions: List<ChatProjectSession>,
    activeId: String?,
    onSelect: (String) -> Unit,
    onCreate: (String) -> Unit,
    onRename: (String, String) -> Unit,
    onClear: (String) -> Unit,
    onDelete: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var creating by remember { mutableStateOf(false) }
    var renamingSession by remember { mutableStateOf<ChatProjectSession?>(null) }
    var deletingSession by remember { mutableStateOf<ChatProjectSession?>(null) }
    var nameInput by remember { mutableStateOf("") }
    val fmt = remember { SimpleDateFormat("MM/dd HH:mm", Locale.getDefault()) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = V2Darkroom.SheetBg
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("按项目隔离对话与版本树", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                    Text("全部历史与版本分支仅保存在本机", color = V2Darkroom.InkSecondary, fontSize = 11.sp)
                }
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = V2Darkroom.WhiteCta,
                    modifier = Modifier.clickable { nameInput = ""; creating = true }
                ) {
                    Text("新建项目", color = V2Darkroom.WhiteCtaInk, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp))
                }
            }

            LazyColumn(
                modifier = Modifier.heightIn(max = 360.dp),
                verticalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                items(sessions, key = { it.id }) { s ->
                    val sel = s.id == activeId
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = if (sel) V2Darkroom.PillFrostStrong else V2Darkroom.PillFrost,
                        border = BorderStroke(0.7.dp, if (sel) Color(0x55FFFFFF) else Color.Transparent),
                        modifier = Modifier.fillMaxWidth().clickable { onSelect(s.id) }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 13.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    s.title,
                                    color = Color.White,
                                    fontSize = 13.sp,
                                    fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Normal,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    "${s.safeMessages.size} 条对话 · ${s.safeCommits.size} 个版本 · ${fmt.format(Date(s.updatedAtMs))}",
                                    color = V2Darkroom.InkMuted,
                                    fontSize = 10.5.sp
                                )
                            }
                            IconButton(
                                onClick = { nameInput = s.title; renamingSession = s },
                                modifier = Modifier.size(30.dp)
                            ) {
                                Icon(Icons.Outlined.Edit, "重命名", tint = V2Darkroom.InkSecondary, modifier = Modifier.size(15.dp))
                            }
                            IconButton(
                                onClick = { deletingSession = s },
                                modifier = Modifier.size(30.dp)
                            ) {
                                Icon(Icons.Outlined.DeleteOutline, "删除", tint = V2Darkroom.InkMuted, modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
        }
    }

    if (creating) {
        AlertDialog(
            onDismissRequest = { creating = false },
            title = { Text("新建项目暗房对话") },
            text = {
                OutlinedTextField(
                    value = nameInput,
                    onValueChange = { nameInput = it },
                    placeholder = { Text("例如：京都旅拍 / 海边胶片卷") },
                    singleLine = true
                )
            },
            confirmButton = {
                TextButton(onClick = { onCreate(nameInput.ifBlank { "新暗房项目" }); creating = false }) { Text("创建") }
            },
            dismissButton = { TextButton(onClick = { creating = false }) { Text("取消") } }
        )
    }

    deletingSession?.let { target ->
        AlertDialog(
            onDismissRequest = { deletingSession = null },
            title = { Text(if (sessions.size > 1) "删除项目对话" else "清空项目对话") },
            text = { Text("确认${if (sessions.size > 1) "删除" else "清空"}「${target.title}」的对话记录与本地版本快照？不会影响相机原片。") },
            confirmButton = {
                TextButton(onClick = {
                    if (sessions.size > 1) onDelete(target.id) else onClear(target.id)
                    deletingSession = null
                }) { Text("确认", color = V2Darkroom.LeicaRed) }
            },
            dismissButton = { TextButton(onClick = { deletingSession = null }) { Text("取消") } }
        )
    }

    renamingSession?.let { target ->
        AlertDialog(
            onDismissRequest = { renamingSession = null },
            title = { Text("重命名项目") },
            text = { OutlinedTextField(value = nameInput, onValueChange = { nameInput = it }, singleLine = true) },
            confirmButton = {
                TextButton(onClick = { onRename(target.id, nameInput); renamingSession = null }) { Text("保存") }
            },
            dismissButton = { TextButton(onClick = { renamingSession = null }) { Text("取消") } }
        )
    }
}

@Composable
fun DeepSeekConfigDialog(
    config: AiConfig,
    onSave: (AiConfig) -> Unit,
    onTest: suspend (AiConfig) -> Result<String>,
    onDismiss: () -> Unit
) {
    var apiKey by remember(config) { mutableStateOf(config.apiKey) }
    var baseUrl by remember(config) { mutableStateOf(config.baseUrl.ifBlank { "https://api.deepseek.com" }) }
    var model by remember(config) { mutableStateOf(config.model.ifBlank { "deepseek-flash" }) }
    var showKey by remember { mutableStateOf(false) }
    var testing by remember { mutableStateOf(false) }
    var testMsg by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = V2Darkroom.SheetBg,
        title = { Text("DeepSeek 暗房接口配置", color = Color.White, fontSize = 15.5.sp, fontWeight = FontWeight.SemiBold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "Android 端使用系统 Keystore AES-GCM 加密保存在本机，电脑端存于本地用户数据目录（请勿填入不可信第三方地址）；默认通过 HTTPS 对接 DeepSeek 官方接口。",
                    color = V2Darkroom.InkSecondary,
                    fontSize = 11.5.sp
                )
                OutlinedTextField(
                    value = apiKey,
                    onValueChange = { apiKey = it },
                    label = { Text("API Key (sk-...)") },
                    singleLine = true,
                    visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        Text(
                            if (showKey) "隐" else "显",
                            color = V2Darkroom.InkPrimary,
                            fontSize = 11.sp,
                            modifier = Modifier.clickable { showKey = !showKey }.padding(6.dp)
                        )
                    },
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = baseUrl,
                    onValueChange = { baseUrl = it },
                    label = { Text("Base URL") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = model,
                    onValueChange = { model = it },
                    label = { Text("模型（推荐 deepseek-flash / deepseek-v4-pro）") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("deepseek-flash", "deepseek-v4-pro", "deepseek-chat").forEach { m ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (model == m) V2Darkroom.WhiteCta else V2Darkroom.PillFrost,
                            modifier = Modifier.clickable { model = m }
                        ) {
                            Text(
                                m,
                                color = if (model == m) V2Darkroom.WhiteCtaInk else V2Darkroom.InkSecondary,
                                fontSize = 10.sp,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
                testMsg?.let { msg ->
                    Text(
                        msg,
                        color = if (msg.startsWith("连接成功")) V2Darkroom.SafeMint else V2Darkroom.LeicaRed,
                        fontSize = 11.sp
                    )
                }
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    enabled = !testing && apiKey.isNotBlank(),
                    onClick = {
                        testing = true
                        testMsg = "正在测试连通性…"
                        scope.launch {
                            val res = onTest(AiConfig(baseUrl = baseUrl.trim(), model = model.trim(), apiKey = apiKey.trim()))
                            testMsg = res.fold(onSuccess = { it }, onFailure = { "连接失败：${it.message}" })
                            testing = false
                        }
                    }
                ) { Text(if (testing) "测试中…" else "测试连接", fontSize = 12.sp) }
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = V2Darkroom.WhiteCta, contentColor = V2Darkroom.WhiteCtaInk),
                    onClick = { onSave(AiConfig(baseUrl = baseUrl.trim(), model = model.trim(), apiKey = apiKey.trim())) }
                ) { Text("保存", fontSize = 12.sp, fontWeight = FontWeight.SemiBold) }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消", color = V2Darkroom.InkSecondary) } }
    )
}
