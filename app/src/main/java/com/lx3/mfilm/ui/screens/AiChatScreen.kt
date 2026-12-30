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
internal object V2Darkroom {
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
            val target = (messages.size + (if (isSending) 1 else 0) - 1).coerceAtLeast(0)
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
