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

// Extracted from DesktopStudio.kt: Library Sidebar, Edit Canvas & Grid View
@Composable
internal fun StudioLeftSidebar(
    controller: StudioController,
    allPhotos: List<CameraPhotoItem>,
    filtered: List<CameraPhotoItem>,
    thumbnails: Map<String, Bitmap>,
    activePhotoId: String?,
    countAll: Int,
    countUnrated: Int,
    countExcluded: Int,
    starCounts: Map<Int, Int>,
    groupCounts: Map<String, Int>,
    onRequestThumb: (CameraPhotoItem) -> Unit,
    onNewGroup: () -> Unit,
    onMoveToGroup: () -> Unit,
    onDeleteSelected: () -> Unit,
    onApplyCurrentToGroup: () -> Unit,
    onExportGroup: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier) {
        // ---- Top: Smart Rating Filters & Custom Groups ----
        Column(
            Modifier
                .fillMaxWidth()
                .background(StudioColors.PanelAlt)
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("星标与分组", color = StudioColors.TextSecondary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        "自动分组",
                        color = StudioColors.Accent,
                        fontSize = 10.5.sp,
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .clickable { controller.autoGroupCurrentLibrary() }
                            .padding(horizontal = 5.dp, vertical = 2.dp)
                    )
                    Text(
                        "+ 新建",
                        color = StudioColors.TextSecondary,
                        fontSize = 10.5.sp,
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .clickable(onClick = onNewGroup)
                            .padding(horizontal = 5.dp, vertical = 2.dp)
                    )
                }
            }

            FilterRow("全部照片", Icons.Outlined.PhotoLibrary, countAll, controller.activeFilter == LibraryFilter.All) {
                controller.activeFilter = LibraryFilter.All
            }
            FilterRow("未标星", Icons.Outlined.StarOutline, countUnrated, controller.activeFilter == LibraryFilter.Unrated) {
                controller.activeFilter = LibraryFilter.Unrated
            }
            for (star in 4 downTo 1) {
                FilterRow(
                    "${"★".repeat(star)}  ${star}星",
                    null,
                    starCounts[star] ?: 0,
                    controller.activeFilter == LibraryFilter.Star(star),
                    textColor = StudioColors.StarGold
                ) { controller.activeFilter = LibraryFilter.Star(star) }
            }
            FilterRow(
                "已排除 / 待删",
                Icons.Outlined.DeleteSweep,
                countExcluded,
                controller.activeFilter == LibraryFilter.Excluded,
                textColor = if (countExcluded > 0) StudioColors.Danger else StudioColors.TextSecondary
            ) { controller.activeFilter = LibraryFilter.Excluded }

            if (controller.catalog.customGroups.isNotEmpty()) {
                Spacer(Modifier.height(4.dp))
                Text(
                    "自定义分组",
                    color = StudioColors.TextMuted,
                    fontSize = 10.sp,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                )
                Column(
                    Modifier.heightIn(max = 132.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    controller.catalog.customGroups.forEach { gName ->
                        val active = controller.activeFilter == LibraryFilter.CustomGroup(gName)
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .height(25.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .background(if (active) StudioColors.AccentSoft else Color.Transparent)
                                .clickable { controller.activeFilter = LibraryFilter.CustomGroup(gName) }
                                .padding(horizontal = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Outlined.Folder, null, tint = if (active) StudioColors.Accent else StudioColors.TextMuted, modifier = Modifier.size(13.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(gName, color = if (active) StudioColors.Accent else StudioColors.TextPrimary, fontSize = 11.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                            Text("${groupCounts[gName] ?: 0}", color = StudioColors.TextMuted, fontSize = 10.5.sp)
                            Spacer(Modifier.width(4.dp))
                            Icon(
                                Icons.Rounded.Close,
                                contentDescription = "删除分组",
                                tint = StudioColors.TextMuted,
                                modifier = Modifier.size(12.dp).clickable { controller.deleteCustomGroup(gName) }
                            )
                        }
                    }
                }
            }
        }

        // ---- Group Batch Action Bar ----
        HorizontalDivider(color = StudioColors.Border)
        Row(
            Modifier
                .fillMaxWidth()
                .background(StudioColors.PanelBg)
                .padding(horizontal = 8.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                "${controller.activeFilter.displayName()} (${filtered.size})",
                color = StudioColors.TextSecondary,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                StudioToolbarButton(Icons.Rounded.SelectAll, null, enabled = filtered.isNotEmpty()) {
                    controller.selectedKeys = filtered.map(::photoStableKey).toSet()
                }
                StudioToolbarButton(Icons.AutoMirrored.Outlined.DriveFileMove, null, enabled = controller.selectedKeys.isNotEmpty() || activePhotoId != null, onClick = onMoveToGroup)
                StudioToolbarButton(Icons.Rounded.AutoFixHigh, null, enabled = filtered.isNotEmpty(), onClick = onApplyCurrentToGroup)
                StudioToolbarButton(Icons.Outlined.Delete, null, danger = true, enabled = controller.selectedKeys.isNotEmpty() || activePhotoId != null, onClick = onDeleteSelected)
            }
        }
        HorizontalDivider(color = StudioColors.Border)

        // ---- Scrollable Thumbnail Strip / List ----
        val listState = rememberLazyListState()
        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(6.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            items(filtered, key = { it.id }) { item ->
                val k = photoStableKey(item)
                val entry = controller.entryFor(item)
                val isActive = item.id == activePhotoId
                val isSelected = k in controller.selectedKeys
                val thumb = thumbnails[item.id]
                LaunchedEffect(item.id) { if (thumb == null) onRequestThumb(item) }

                var ctxOpen by remember { mutableStateOf(false) }
                Box {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .height(66.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(
                            when {
                                isActive -> StudioColors.AccentSoft
                                isSelected -> StudioColors.SurfaceHover
                                else -> StudioColors.PanelAlt
                            }
                        )
                        .border(
                            width = if (isActive) 1.5.dp else if (isSelected) 1.dp else 0.5.dp,
                            color = when {
                                isActive -> StudioColors.Accent
                                isSelected -> StudioColors.BorderStrong
                                else -> StudioColors.Border
                            },
                            shape = RoundedCornerShape(6.dp)
                        )
                        .pointerInput(item.id) {
                            awaitPointerEventScope {
                                while (true) {
                                    val ev = awaitPointerEvent()
                                    if (ev.type == PointerEventType.Press && ev.buttons.isSecondaryPressed) {
                                        if (k !in controller.selectedKeys) {
                                            controller.selectPhoto(item, filtered = filtered)
                                        }
                                        ctxOpen = true
                                    }
                                }
                            }
                        }
                        .clickable {
                            controller.selectPhoto(
                                item,
                                addToggle = controller.ctrlDown,
                                rangeTo = controller.shiftDown,
                                filtered = filtered
                            )
                        }
                        .padding(5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    // Thumbnail preview
                    Box(
                        Modifier
                            .size(width = 78.dp, height = 56.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(StudioColors.CanvasBg)
                    ) {
                        if (thumb != null) {
                            Image(
                                bitmap = thumb.displayImage(),
                                contentDescription = item.baseName,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Text(item.badgeText, color = StudioColors.TextMuted, fontSize = 9.sp)
                            }
                        }
                        // Top-left selection toggle box
                        Box(
                            Modifier
                                .align(Alignment.TopStart)
                                .padding(2.dp)
                                .size(14.dp)
                                .clip(RoundedCornerShape(3.dp))
                                .background(if (isSelected) StudioColors.Accent else Color(0x88000000))
                                .clickable { controller.selectPhoto(item, addToggle = true, filtered = filtered) },
                            contentAlignment = Alignment.Center
                        ) {
                            if (isSelected) Icon(Icons.Rounded.Check, null, tint = StudioColors.OnAccent, modifier = Modifier.size(10.dp))
                        }
                        // Top-right edited dot
                        if (entry.settings?.isModified == true || (entry.settings != null && entry.settings.filmIndex != 0)) {
                            Box(
                                Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(3.dp)
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(StudioColors.EditedDot)
                            )
                        }
                    }

                    // Filename + star rating + group badge
                    Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.SpaceBetween) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                item.baseName,
                                color = if (entry.excluded) StudioColors.Danger else StudioColors.TextPrimary,
                                fontSize = 11.5.sp,
                                fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Icon(
                                if (entry.excluded) Icons.Rounded.RestoreFromTrash else Icons.Outlined.Close,
                                contentDescription = if (entry.excluded) "恢复" else "标记待删",
                                tint = if (entry.excluded) StudioColors.Danger else StudioColors.TextMuted,
                                modifier = Modifier
                                    .size(13.dp)
                                    .clickable { controller.setExcluded(listOf(item), !entry.excluded) }
                            )
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                            StarRatingRow(entry.rating, starSize = 13.dp) { r -> controller.setRating(listOf(item), r) }
                            if (entry.group.isNotBlank()) {
                                Text(
                                    entry.group,
                                    color = StudioColors.TextMuted,
                                    fontSize = 9.5.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(start = 4.dp)
                                )
                            }
                        }
                        Text(
                            "${item.badgeText} · ${(item.sizeBytes / 1048576.0).let { "%.1f MB".format(it) }}",
                            color = StudioColors.TextMuted,
                            fontSize = 9.5.sp,
                            maxLines = 1
                        )
                    }
                }
                DropdownMenu(
                    expanded = ctxOpen,
                    onDismissRequest = { ctxOpen = false },
                    modifier = Modifier.background(StudioColors.PanelAlt).border(1.dp, StudioColors.BorderStrong, RoundedCornerShape(6.dp))
                ) {
                    val targets = if (k in controller.selectedKeys && controller.selectedKeys.size > 1) controller.targetItems() else listOf(item)
                    for (r in 4 downTo 1) {
                        DropdownMenuItem(
                            text = { Text("设为 ${"★".repeat(r)} ${r}星 ($r)", color = StudioColors.StarGold, fontSize = 12.sp) },
                            onClick = { controller.setRating(targets, r, toggleSame = false); ctxOpen = false }
                        )
                    }
                    DropdownMenuItem(
                        text = { Text("清除星标 (0)", color = StudioColors.TextSecondary, fontSize = 12.sp) },
                        onClick = { controller.setRating(targets, 0, toggleSame = false); ctxOpen = false }
                    )
                    HorizontalDivider(color = StudioColors.Border)
                    DropdownMenuItem(
                        text = { Text(if (entry.excluded) "恢复 (U)" else "标记待删 (X)", color = StudioColors.TextPrimary, fontSize = 12.sp) },
                        onClick = { controller.setExcluded(targets, !entry.excluded); ctxOpen = false }
                    )
                    DropdownMenuItem(
                        text = { Text("移动到分组...", color = StudioColors.TextPrimary, fontSize = 12.sp) },
                        onClick = { onMoveToGroup(); ctxOpen = false }
                    )
                    DropdownMenuItem(
                        text = { Text("复制参数 (Ctrl+C)", color = StudioColors.TextPrimary, fontSize = 12.sp) },
                        onClick = { controller.copyCurrentSettings(); ctxOpen = false }
                    )
                    DropdownMenuItem(
                        text = { Text("粘贴参数 (Ctrl+V)", color = StudioColors.TextPrimary, fontSize = 12.sp) },
                        enabled = controller.copiedSettings != null,
                        onClick = { controller.pasteSettingsToTargets(); ctxOpen = false }
                    )
                    HorizontalDivider(color = StudioColors.Border)
                    DropdownMenuItem(
                        text = { Text("在资源管理器中显示", color = StudioColors.TextPrimary, fontSize = 12.sp) },
                        onClick = { controller.revealInExplorer(item); ctxOpen = false }
                    )
                    DropdownMenuItem(
                        text = { Text("删除 / 移入回收站", color = StudioColors.Danger, fontSize = 12.sp) },
                        onClick = { controller.requestDelete(targets); ctxOpen = false }
                    )
                }
                }
            }
        }
        // Bottom quick export current group bar
        if (filtered.isNotEmpty() && controller.activeFilter != LibraryFilter.All) {
            HorizontalDivider(color = StudioColors.Border)
            Row(
                Modifier
                    .fillMaxWidth()
                    .background(StudioColors.PanelAlt)
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                OutlinedButton(
                    onClick = onApplyCurrentToGroup,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                    modifier = Modifier.weight(1f).height(26.dp),
                    shape = RoundedCornerShape(5.dp)
                ) { Text("同步本组", fontSize = 10.5.sp) }
                Button(
                    onClick = onExportGroup,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                    modifier = Modifier.weight(1f).height(26.dp),
                    shape = RoundedCornerShape(5.dp)
                ) { Text("导出本组", fontSize = 10.5.sp) }
            }
        }
    }
}

@Composable
private fun FilterRow(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector?,
    count: Int,
    selected: Boolean,
    textColor: Color = StudioColors.TextPrimary,
    onClick: () -> Unit
) {
    Row(
        Modifier
            .fillMaxWidth()
            .height(26.dp)
            .clip(RoundedCornerShape(4.dp))
            .background(if (selected) StudioColors.AccentSoft else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) {
            Icon(icon, null, tint = if (selected) StudioColors.Accent else textColor.copy(alpha = 0.8f), modifier = Modifier.size(14.dp))
            Spacer(Modifier.width(7.dp))
        }
        Text(
            label,
            color = if (selected) StudioColors.Accent else textColor,
            fontSize = 11.5.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1,
            modifier = Modifier.weight(1f)
        )
        Text(
            "$count",
            color = if (selected) StudioColors.Accent else StudioColors.TextMuted,
            fontSize = 10.5.sp
        )
    }
}

@Composable
internal fun StudioEditCanvas(
    controller: StudioController,
    editorState: com.lx3.mfilm.ui.EditorUiState,
    filtered: List<CameraPhotoItem>,
    thumbnails: Map<String, Bitmap>,
    filmStocks: List<FilmStock>,
    onRequestThumb: (CameraPhotoItem) -> Unit,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onCompare: (Boolean) -> Unit,
    onDeleteCurrent: () -> Unit
) {
    val active = editorState.activePhoto
    val entry = active?.let(controller::entryFor) ?: PhotoCatalogEntry()
    var zoom by remember(active?.id) { mutableStateOf(1f) }
    var panX by remember(active?.id) { mutableStateOf(0f) }
    var panY by remember(active?.id) { mutableStateOf(0f) }
    LaunchedEffect(controller.canvasZoom) {
        if (kotlin.math.abs(zoom - controller.canvasZoom) > 0.01f) {
            zoom = controller.canvasZoom.coerceIn(1f, 6f)
            if (zoom <= 1.01f) { panX = 0f; panY = 0f }
        }
    }
    LaunchedEffect(zoom) {
        controller.canvasZoom = zoom
    }
    var swipeDragX by remember(active?.id) { mutableStateOf(0f) }
    var quickBrandFilter by remember { mutableStateOf("全部") }
    var showNoteDialog by remember { mutableStateOf(false) }
    val stripState = rememberLazyListState()
    val stripScope = rememberCoroutineScope()

    val curIndex = remember(active?.id, filtered) {
        filtered.indexOfFirst { it.id == active?.id }
    }
    val canPrev = curIndex > 0
    val canNext = curIndex in 0 until filtered.lastIndex
    val currentOnPrev by rememberUpdatedState(onPrev)
    val currentOnNext by rememberUpdatedState(onNext)
    val currentCanPrev by rememberUpdatedState(canPrev)
    val currentCanNext by rememberUpdatedState(canNext)

    LaunchedEffect(showNoteDialog) {
        controller.setTextInputActive("note_dialog", showNoteDialog)
    }

    LaunchedEffect(active?.id, controller.rightTab) {
        if (controller.rightTab != RightInspectorTab.ADJUST) controller.liquifyActive = false
    }

    // Keep bottom filmstrip scrolled to the active photo
    LaunchedEffect(curIndex, controller.showFilmstrip) {
        if (controller.showFilmstrip && curIndex >= 0) {
            stripState.animateScrollToItem(curIndex)
        }
    }

    if (showNoteDialog && active != null) {
        SimpleTextDialog(
            title = "编辑照片标签 / 备注",
            initialValue = entry.note,
            placeholder = "例如：外景逆光 / 主婚纱照 / 客户精修",
            confirmText = "保存",
            onDismiss = { showNoteDialog = false },
            onConfirm = { controller.setNote(active, it); showNoteDialog = false }
        )
    }

    Column(Modifier.fillMaxSize()) {
        // Main image viewport
        Box(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .background(StudioColors.CanvasBg)
                .wheelZoom { factor -> zoom = (zoom * factor).coerceIn(1f, 6f); if (zoom <= 1.01f) { panX = 0f; panY = 0f } }
                .pointerInput(active?.id) {
                    detectTapGestures(onDoubleTap = { zoom = 1f; panX = 0f; panY = 0f })
                }
                .pointerInput(active?.id, zoom, filtered.size, controller.liquifyActive) {
                    if (controller.liquifyActive) return@pointerInput
                    detectDragGestures(
                        onDragEnd = {
                            if (zoom <= 1.01f) {
                                val threshold = 72.dp.toPx()
                                when {
                                    swipeDragX <= -threshold && currentCanNext -> currentOnNext()
                                    swipeDragX >= threshold && currentCanPrev -> currentOnPrev()
                                }
                                swipeDragX = 0f
                            }
                        },
                        onDragCancel = { swipeDragX = 0f }
                    ) { change, drag ->
                        change.consume()
                        if (zoom > 1.01f) {
                            panX += drag.x
                            panY += drag.y
                        } else {
                            // Horizontal swipe preview when at fit zoom
                            swipeDragX = (swipeDragX + drag.x).coerceIn(-180f, 180f)
                        }
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            val bmp = editorState.previewBitmap
            var liqStart by remember(active?.id) { mutableStateOf<androidx.compose.ui.geometry.Offset?>(null) }
            var liqCur by remember(active?.id) { mutableStateOf<androidx.compose.ui.geometry.Offset?>(null) }
            if (bmp != null) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(18.dp)
                        .graphicsLayer {
                            scaleX = zoom
                            scaleY = zoom
                            translationX = if (zoom > 1.01f) panX else swipeDragX
                            translationY = if (zoom > 1.01f) panY else 0f
                            alpha = if (zoom <= 1.01f) (1f - kotlin.math.abs(swipeDragX) / 650f).coerceIn(0.65f, 1f) else 1f
                        }
                ) {
                    Image(
                        bitmap = bmp.displayImage(),
                        contentDescription = active?.baseName,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize()
                    )
                    val showWaist = editorState.settings.adjustments.waist > 0.005f
                    val allFaces = editorState.face?.allFaces().orEmpty()
                    val skippedFaces = editorState.settings.adjustments.safeSkippedFaceIndices
                    val showFaceBoxes = !controller.liquifyActive && allFaces.isNotEmpty() &&
                        (editorState.settings.adjustments.smooth > 0.005f || editorState.settings.adjustments.slim > 0.005f || editorState.settings.adjustments.jawTrim > 0.005f || skippedFaces.isNotEmpty())
                    if (controller.liquifyActive || showWaist || showFaceBoxes) {
                        Canvas(
                            modifier = Modifier
                                .fillMaxSize()
                                .then(
                                    if (controller.liquifyActive) {
                                        Modifier.pointerInput(bmp.width, bmp.height, controller.liquifyRadius, controller.liquifyStrength) {
                                            val boxW = size.width.toFloat().coerceAtLeast(1f)
                                            val boxH = size.height.toFloat().coerceAtLeast(1f)
                                            val scale = minOf(boxW / bmp.width, boxH / bmp.height)
                                            val imgW = bmp.width * scale
                                            val imgH = bmp.height * scale
                                            val offX = (boxW - imgW) * 0.5f
                                            val offY = (boxH - imgH) * 0.5f
                                            detectDragGestures(
                                                onDragStart = { pos -> liqStart = pos; liqCur = pos },
                                                onDrag = { change, _ -> change.consume(); liqCur = change.position },
                                                onDragCancel = { liqStart = null; liqCur = null },
                                                onDragEnd = {
                                                    val s0 = liqStart; val s1 = liqCur
                                                    liqStart = null; liqCur = null
                                                    if (s0 != null && s1 != null && imgW > 1f && imgH > 1f) {
                                                        val nx0 = ((s0.x - offX) / imgW).coerceIn(0f, 1f)
                                                        val ny0 = ((s0.y - offY) / imgH).coerceIn(0f, 1f)
                                                        val nx1 = ((s1.x - offX) / imgW).coerceIn(0f, 1f)
                                                        val ny1 = ((s1.y - offY) / imgH).coerceIn(0f, 1f)
                                                        if (kotlin.math.hypot(nx1 - nx0, ny1 - ny0) > 0.004f) {
                                                            controller.vm.updateSettings { cur ->
                                                                val next = (cur.adjustments.safeLiquifyStrokes + LiquifyStroke(nx0, ny0, nx1, ny1, controller.liquifyRadius, controller.liquifyStrength)).takeLast(64)
                                                                cur.copy(adjustments = cur.adjustments.copy(liquifyStrokes = next))
                                                            }
                                                        }
                                                    }
                                                }
                                            )
                                        }
                                    } else if (showFaceBoxes) {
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
                                                    val hw = maxOf(f.eyeSpan * imgW * 1.15f, 20f)
                                                    val hh = maxOf(f.eyeSpan * imgW * 1.45f, 26f)
                                                    tap.x in (cx - hw)..(cx + hw) && tap.y in (cy - hh)..(cy + hh)
                                                }
                                                if (hitIdx >= 0) {
                                                    controller.vm.updateSettings { cur ->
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
                            if (showFaceBoxes) {
                                allFaces.forEachIndexed { idx, f ->
                                    val isSkipped = idx in skippedFaces
                                    val cx = offX + f.x * imgW
                                    val cy = offY + (f.y + f.eyeSpan * 0.32f) * imgH
                                    val hw = maxOf(f.eyeSpan * imgW * 1.05f, 16f)
                                    val hh = maxOf(f.eyeSpan * imgW * 1.32f, 20f)
                                    val stroke = if (isSkipped) {
                                        androidx.compose.ui.graphics.drawscope.Stroke(
                                            2f,
                                            pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(8f, 6f))
                                        )
                                    } else androidx.compose.ui.graphics.drawscope.Stroke(2.4f)
                                    drawRoundRect(
                                        color = if (isSkipped) Color.White.copy(alpha = 0.72f) else Color(0xFF35C47C),
                                        topLeft = androidx.compose.ui.geometry.Offset(cx - hw, cy - hh),
                                        size = androidx.compose.ui.geometry.Size(hw * 2f, hh * 2f),
                                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(8f, 8f),
                                        style = stroke
                                    )
                                }
                            }
                            if (showWaist) {
                                val wx = offX + editorState.settings.adjustments.waistX * imgW
                                val wy = offY + editorState.settings.adjustments.waistY * imgH
                                val r = minOf(imgW, imgH) * 0.055f
                                drawCircle(StudioColors.Accent.copy(alpha = 0.85f), r, androidx.compose.ui.geometry.Offset(wx, wy), style = androidx.compose.ui.graphics.drawscope.Stroke(2f))
                                drawLine(StudioColors.Accent, androidx.compose.ui.geometry.Offset(wx - r * 1.4f, wy), androidx.compose.ui.geometry.Offset(wx + r * 1.4f, wy), strokeWidth = 1.5f)
                                drawLine(StudioColors.Accent, androidx.compose.ui.geometry.Offset(wx, wy - r * 1.4f), androidx.compose.ui.geometry.Offset(wx, wy + r * 1.4f), strokeWidth = 1.5f)
                            }
                            val ds = liqStart; val dc = liqCur
                            if (controller.liquifyActive && ds != null && dc != null) {
                                val rPx = controller.liquifyRadius * minOf(imgW, imgH)
                                drawCircle(StudioColors.Accent.copy(alpha = 0.85f), rPx, dc, style = androidx.compose.ui.graphics.drawscope.Stroke(2.2f))
                                drawLine(StudioColors.Accent, ds, dc, strokeWidth = 2.5f)
                                drawCircle(StudioColors.Accent, 4.5f, dc)
                            }
                        }
                    }
                }
            }
            if (editorState.isLoadingPhoto) {
                CircularProgressIndicator(color = StudioColors.Accent, strokeWidth = 2.5.dp, modifier = Modifier.size(28.dp))
            }
            // Top-left custom photo note/tag chip (click to edit!)
            if (active != null) {
                Row(
                    Modifier
                        .align(Alignment.TopStart)
                        .padding(12.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color(0xD9141413))
                        .border(0.75.dp, if (entry.note.isNotBlank()) StudioColors.Accent.copy(alpha = 0.55f) else StudioColors.Border, RoundedCornerShape(6.dp))
                        .clickable { showNoteDialog = true }
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(Icons.AutoMirrored.Outlined.Label, null, tint = if (entry.note.isNotBlank()) StudioColors.Accent else StudioColors.TextMuted, modifier = Modifier.size(13.dp))
                    Text(
                        entry.note.ifBlank { "添加标签" },
                        color = if (entry.note.isNotBlank()) StudioColors.TextPrimary else StudioColors.TextMuted,
                        fontSize = 11.sp,
                        maxLines = 1
                    )
                }
            }
            // Top-right interactive film badge + quick film switcher dropdown!
            Row(
                Modifier.align(Alignment.TopEnd).padding(12.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (editorState.isComparingOriginal) {
                    Text(
                        "原图对比中",
                        color = Color.White,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(Color(0xD9141413))
                            .border(1.dp, StudioColors.StarGold, RoundedCornerShape(6.dp))
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                } else if (active != null) {
                    val activeStock = filmStocks.firstOrNull { it.index == editorState.settings.filmIndex }
                    Box {
                        Row(
                            Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(if (controller.showFilmQuickPicker) StudioColors.AccentDim else Color(0xE0141413))
                                .border(
                                    width = if (controller.showFilmQuickPicker) 1.dp else 0.75.dp,
                                    color = if (controller.showFilmQuickPicker) StudioColors.Accent else StudioColors.Accent.copy(alpha = 0.55f),
                                    shape = RoundedCornerShape(6.dp)
                                )
                                .clickable { controller.showFilmQuickPicker = true }
                                .padding(horizontal = 7.dp, vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            if (activeStock != null) {
                                FilmCanisterPhoto(activeStock, modifier = Modifier.size(18.dp))
                            }
                            Text(
                                summarizeSettings(editorState.settings, filmStocks),
                                color = StudioColors.Accent,
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.SemiBold
                            )
                            Icon(Icons.Rounded.ArrowDropDown, "切换胶片", tint = StudioColors.Accent, modifier = Modifier.size(16.dp))
                        }

                        DropdownMenu(
                            expanded = controller.showFilmQuickPicker,
                            onDismissRequest = { controller.showFilmQuickPicker = false },
                            modifier = Modifier
                                .width(276.dp)
                                .background(StudioColors.PanelAlt)
                                .border(1.dp, StudioColors.BorderStrong, RoundedCornerShape(6.dp))
                        ) {
                            Column(Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("快速切换胶片", color = StudioColors.TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                    Text(
                                        "打开右侧完整面板 →",
                                        color = StudioColors.Accent,
                                        fontSize = 10.5.sp,
                                        modifier = Modifier.clickable {
                                            controller.rightTab = RightInspectorTab.FILM
                                            controller.showFilmQuickPicker = false
                                        }
                                    )
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    listOf("全部", "CCD", "FUJI", "KODAK", "电影", "黑白").forEach { bf ->
                                        StudioPillButton(bf, quickBrandFilter == bf, Modifier.weight(1f), horizontalPadding = 2.dp) {
                                            quickBrandFilter = bf
                                        }
                                    }
                                }
                                val quickList = remember(filmStocks, quickBrandFilter) {
                                    when (quickBrandFilter) {
                                        "CCD" -> filmStocks.filter { it.isCcd }
                                        "FUJI" -> filmStocks.filter { !it.isCcd && it.brand.equals("FUJI", true) }
                                        "KODAK" -> filmStocks.filter { !it.isCcd && it.brand.equals("KODAK", true) }
                                        "电影" -> filmStocks.filter { it.category == FilmCategory.CINEMA }
                                        "黑白" -> filmStocks.filter { it.isMono }
                                        else -> filmStocks.filterNot { it.isCcd }
                                    }
                                }
                                Column(
                                    Modifier.heightIn(max = 280.dp).verticalScroll(rememberScrollState()),
                                    verticalArrangement = Arrangement.spacedBy(3.dp)
                                ) {
                                    quickList.forEach { stock ->
                                        val isCur = editorState.settings.filmIndex == stock.index
                                        Row(
                                            Modifier
                                                .fillMaxWidth()
                                                .height(36.dp)
                                                .clip(RoundedCornerShape(5.dp))
                                                .background(if (isCur) StudioColors.AccentDim else StudioColors.Surface)
                                                .border(0.5.dp, if (isCur) StudioColors.Accent else StudioColors.Border, RoundedCornerShape(5.dp))
                                                .clickable {
                                                    controller.vm.selectFilm(stock.index)
                                                    controller.rightTab = RightInspectorTab.FILM
                                                    controller.showFilmQuickPicker = false
                                                }
                                                .padding(horizontal = 6.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(7.dp)
                                        ) {
                                            FilmCanisterPhoto(stock, modifier = Modifier.size(24.dp))
                                            Text(
                                                stock.displayName,
                                                color = if (isCur) StudioColors.Accent else StudioColors.TextPrimary,
                                                fontSize = 11.5.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f)
                                            )
                                            Text(stock.isoLabel, color = StudioColors.TextMuted, fontSize = 9.5.sp, fontFamily = FontFamily.Monospace)
                                        }
                                    }
                                }
                                HorizontalDivider(color = StudioColors.Border)
                                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("想给本图加文字标签？", color = StudioColors.TextMuted, fontSize = 10.5.sp)
                                    Text(
                                        "编辑标签",
                                        color = StudioColors.Accent,
                                        fontSize = 10.5.sp,
                                        modifier = Modifier.clickable {
                                            controller.showFilmQuickPicker = false
                                            showNoteDialog = true
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
                if (editorState.sourceDimensions.isNotBlank()) {
                    Text(
                        editorState.sourceDimensions,
                        color = StudioColors.TextSecondary,
                        fontSize = 10.5.sp,
                        fontFamily = FontFamily.Monospace,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(Color(0xD9141413))
                            .border(0.75.dp, StudioColors.Border, RoundedCornerShape(6.dp))
                            .padding(horizontal = 7.dp, vertical = 4.dp)
                    )
                }
            }
            // Prev / Next floating edge buttons (always rendered clearly when >= 2 photos)
            if (filtered.size > 1) {
                IconButton(
                    onClick = onPrev,
                    enabled = canPrev,
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .padding(10.dp)
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(Color(if (canPrev) 0xBB1C1B19 else 0x55141413))
                        .border(1.dp, if (canPrev) StudioColors.BorderStrong else StudioColors.Border, CircleShape)
                ) {
                    Icon(Icons.Rounded.ChevronLeft, "上一张", tint = if (canPrev) StudioColors.TextPrimary else StudioColors.TextMuted, modifier = Modifier.size(24.dp))
                }
                IconButton(
                    onClick = onNext,
                    enabled = canNext,
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .padding(10.dp)
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(Color(if (canNext) 0xBB1C1B19 else 0x55141413))
                        .border(1.dp, if (canNext) StudioColors.BorderStrong else StudioColors.Border, CircleShape)
                ) {
                    Icon(Icons.Rounded.ChevronRight, "下一张", tint = if (canNext) StudioColors.TextPrimary else StudioColors.TextMuted, modifier = Modifier.size(24.dp))
                }
            }
        }

        // Compact rating + ALWAYS-VISIBLE prev/next photo switcher + quick action bar
        Row(
            Modifier
                .fillMaxWidth()
                .height(40.dp)
                .background(StudioColors.PanelAlt)
                .border(0.5.dp, StudioColors.Border)
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                StarRatingRow(entry.rating, starSize = 18.dp) { r ->
                    active?.let { controller.setRating(listOf(it), r) }
                }
                StudioToolbarButton(
                    if (entry.excluded) Icons.Rounded.RestoreFromTrash else Icons.Outlined.Block,
                    if (entry.excluded) "恢复" else "待删",
                    active = entry.excluded,
                    danger = entry.excluded
                ) { active?.let { controller.setExcluded(listOf(it), !entry.excluded) } }
                StudioToolbarButton(Icons.Outlined.Delete, "删除", danger = true, enabled = active != null, onClick = onDeleteCurrent)
            }

            // Center always-visible quick photo switcher
            Row(
                Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(StudioColors.CanvasBg)
                    .border(0.75.dp, StudioColors.Border, RoundedCornerShape(6.dp))
                    .padding(horizontal = 2.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                StudioToolbarButton(Icons.Rounded.ChevronLeft, "上一张", enabled = canPrev, onClick = onPrev)
                Text(
                    if (filtered.isEmpty()) "0 / 0" else "${(curIndex + 1).coerceAtLeast(1)} / ${filtered.size}",
                    color = StudioColors.TextPrimary,
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 6.dp)
                )
                StudioToolbarButton(Icons.Rounded.ChevronRight, "下一张", enabled = canNext, onClick = onNext)
            }

            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                StudioToolbarButton(Icons.Rounded.Compare, "原图", active = editorState.isComparingOriginal) {
                    onCompare(!editorState.isComparingOriginal)
                }
                Text(
                    "${(zoom * 100).roundToInt()}%",
                    color = StudioColors.TextSecondary,
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .clickable { zoom = 1f; panX = 0f; panY = 0f }
                        .padding(horizontal = 5.dp, vertical = 2.dp)
                )
                StudioToolbarButton(
                    if (controller.showFilmstrip) Icons.Rounded.KeyboardArrowDown else Icons.Rounded.KeyboardArrowUp,
                    "胶片条"
                ) { controller.showFilmstrip = !controller.showFilmstrip }
            }
        }

        // Collapsible bottom filmstrip with mouse-wheel horizontal scroll
        if (controller.showFilmstrip && filtered.isNotEmpty()) {
            LazyRow(
                state = stripState,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(74.dp)
                    .background(StudioColors.PanelBg)
                    .wheelStep { step ->
                        stripScope.launch {
                            val next = (stripState.firstVisibleItemIndex + step * 2).coerceIn(0, filtered.lastIndex)
                            stripState.animateScrollToItem(next)
                        }
                    }
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                itemsIndexed(filtered, key = { _, it -> "strip_${it.id}" }) { _, item ->
                    val isAct = item.id == active?.id
                    val ent = controller.entryFor(item)
                    val thumb = thumbnails[item.id]
                    LaunchedEffect(item.id) { if (thumb == null) onRequestThumb(item) }
                    Box(
                        Modifier
                            .size(width = 86.dp, height = 62.dp)
                            .clip(RoundedCornerShape(5.dp))
                            .background(StudioColors.CanvasBg)
                            .border(
                                width = if (isAct) 2.dp else 0.5.dp,
                                color = if (isAct) StudioColors.Accent else StudioColors.Border,
                                shape = RoundedCornerShape(5.dp)
                            )
                            .clickable { controller.selectPhoto(item, filtered = filtered) }
                    ) {
                        if (thumb != null) {
                            Image(thumb.displayImage(), item.baseName, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                        }
                        if (ent.rating > 0) {
                            Text(
                                "★${ent.rating}",
                                color = StudioColors.StarGold,
                                fontSize = 9.5.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .padding(2.dp)
                                    .clip(RoundedCornerShape(3.dp))
                                    .background(Color(0xBB000000))
                                    .padding(horizontal = 3.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun StudioGridView(
    controller: StudioController,
    allPhotos: List<CameraPhotoItem>,
    filtered: List<CameraPhotoItem>,
    thumbnails: Map<String, Bitmap>,
    activePhotoId: String?,
    onOpenFolder: () -> Unit,
    onOpenFile: () -> Unit,
    onRequestThumb: (CameraPhotoItem) -> Unit,
    onOpenInEditor: (CameraPhotoItem) -> Unit
) {
    if (allPhotos.isEmpty()) {
        Column(
            Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(Icons.Outlined.PhotoLibrary, null, tint = StudioColors.TextMuted, modifier = Modifier.size(56.dp))
            Spacer(Modifier.height(12.dp))
            Text("把照片文件夹拖到这里，或点击打开", color = StudioColors.TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(6.dp))
            Text("支持 RAW (RW2/ARW/CR2/CR3/NEF/DNG/RAF...)、JPG、PNG、TIFF、HEIC", color = StudioColors.TextMuted, fontSize = 12.sp)
            Spacer(Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(onClick = onOpenFolder) { Text("打开文件夹") }
                OutlinedButton(onClick = onOpenFile) { Text("导入单张照片") }
            }
        }
        return
    }

    Column(Modifier.fillMaxSize()) {
        // Grid toolbar with thumbnail size slider
        Row(
            Modifier
                .fillMaxWidth()
                .height(36.dp)
                .background(StudioColors.PanelAlt)
                .border(0.5.dp, StudioColors.Border)
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                "${controller.activeFilter.displayName()} · ${filtered.size} 张（双击进入精修，点星星直接分类）",
                color = StudioColors.TextSecondary, fontSize = 11.5.sp
            )
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("缩略图大小", color = StudioColors.TextMuted, fontSize = 11.sp)
                Slider(
                    value = controller.gridCellDp,
                    onValueChange = { controller.gridCellDp = it },
                    valueRange = 130f..300f,
                    modifier = Modifier.width(120.dp).height(20.dp)
                )
            }
        }

        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = controller.gridCellDp.dp),
            contentPadding = PaddingValues(12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.weight(1f).fillMaxWidth()
        ) {
            items(filtered, key = { "grid_${it.id}" }) { item ->
                val k = photoStableKey(item)
                val entry = controller.entryFor(item)
                val isSelected = k in controller.selectedKeys
                val isAct = item.id == activePhotoId
                val thumb = thumbnails[item.id]
                LaunchedEffect(item.id) { if (thumb == null) onRequestThumb(item) }

                Column(
                    Modifier
                        .clip(RoundedCornerShape(7.dp))
                        .background(if (isAct) StudioColors.AccentSoft else StudioColors.PanelAlt)
                        .border(
                            width = if (isAct || isSelected) 1.5.dp else 0.5.dp,
                            color = if (isAct) StudioColors.Accent else if (isSelected) StudioColors.BorderStrong else StudioColors.Border,
                            shape = RoundedCornerShape(7.dp)
                        )
                        .pointerInput(item.id) {
                            detectTapGestures(
                                onTap = {
                                    controller.selectPhoto(
                                        item,
                                        addToggle = controller.ctrlDown,
                                        rangeTo = controller.shiftDown,
                                        filtered = filtered
                                    )
                                },
                                onDoubleTap = { onOpenInEditor(item) }
                            )
                        }
                        .padding(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .aspectRatio(4f / 3f)
                            .clip(RoundedCornerShape(5.dp))
                            .background(StudioColors.CanvasBg)
                    ) {
                        if (thumb != null) {
                            Image(thumb.displayImage(), item.baseName, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                        }
                        Box(
                            Modifier
                                .align(Alignment.TopStart)
                                .padding(4.dp)
                                .size(18.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .background(if (isSelected) StudioColors.Accent else Color(0x99000000))
                                .clickable { controller.selectPhoto(item, addToggle = true, filtered = filtered) },
                            contentAlignment = Alignment.Center
                        ) {
                            if (isSelected) Icon(Icons.Rounded.Check, null, tint = StudioColors.OnAccent, modifier = Modifier.size(12.dp))
                        }
                        Text(
                            item.badgeText,
                            color = StudioColors.TextPrimary,
                            fontSize = 9.5.sp,
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(4.dp)
                                .clip(RoundedCornerShape(3.dp))
                                .background(Color(0x99000000))
                                .padding(horizontal = 4.dp, vertical = 1.dp)
                        )
                    }
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(item.baseName, color = StudioColors.TextPrimary, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        StarRatingRow(entry.rating, starSize = 14.dp) { r -> controller.setRating(listOf(item), r) }
                    }
                }
            }
        }
    }
}

