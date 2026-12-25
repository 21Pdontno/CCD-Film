package com.lx3.mfilm.ui.screens

import com.lx3.mfilm.platform.*
import kotlinx.coroutines.launch
import com.lx3.mfilm.settings.FilmRecipe
import com.lx3.mfilm.settings.PhotoCatalogEntry
import com.lx3.mfilm.settings.TriageFilter
import com.lx3.mfilm.settings.photoCatalogKey
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.Casino
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.SdCard
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material.icons.outlined.Usb
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lx3.mfilm.model.AppPreferences
import com.lx3.mfilm.model.CameraConnectionState
import com.lx3.mfilm.model.CameraPhotoItem
import com.lx3.mfilm.model.FilmCategory
import com.lx3.mfilm.model.FilmStock
import com.lx3.mfilm.model.PrintPaperProfile
import com.lx3.mfilm.ui.components.SkeuomorphicFilmWheel
import com.lx3.mfilm.ui.components.springBounceClick
import com.lx3.mfilm.ui.theme.DarkroomColors

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun CameraTabScreen(
    connectionState: CameraConnectionState,
    photos: List<CameraPhotoItem>,
    thumbnails: Map<String, Bitmap>,
    batchSelectedIds: Set<String>,
    batchProgress: String?,
    catalogEntries: Map<String, PhotoCatalogEntry> = emptyMap(),
    triageFilter: TriageFilter = TriageFilter.ALL,
    recipes: List<FilmRecipe> = emptyList(),
    onSetTriageFilter: (TriageFilter) -> Unit = {},
    onRatePhotos: (List<CameraPhotoItem>, Int) -> Unit = { _, _ -> },
    onExcludePhotos: (List<CameraPhotoItem>, Boolean) -> Unit = { _, _ -> },
    onApplyRecipeToPhotos: (List<CameraPhotoItem>, FilmRecipe) -> Unit = { _, _ -> },
    onRequestThumb: (CameraPhotoItem) -> Unit,
    onOpenPhoto: (CameraPhotoItem) -> Unit,
    onToggleBatchSelect: (String) -> Unit,
    onSelectAllBatch: () -> Unit,
    onClearBatchSelection: () -> Unit,
    onDeletePhotos: (List<CameraPhotoItem>) -> Unit,
    onOpenBatchExport: () -> Unit,
    onCancelBatchExport: () -> Unit,
    onPickCameraFolder: () -> Unit,
    onPickLocalPhoto: () -> Unit,
    onRefreshUsb: () -> Unit,
    onOpenAiCommand: () -> Unit = {},
    onExportContactSheet: (List<CameraPhotoItem>) -> Unit = {},
    onExportPolaroidCollage: (List<CameraPhotoItem>, Boolean) -> Unit = { _, _ -> },
    onBalanceGroup: (List<CameraPhotoItem>) -> Unit = {},
    onPushLanRelay: suspend (List<CameraPhotoItem>, String, String, (Int, Int, String) -> Unit) -> Result<String> = { _, _, _, _ -> Result.failure(UnsupportedOperationException()) },
    onRunBurstPicker: (List<CameraPhotoItem>) -> Unit = {}
) {
    var deleting by remember { mutableStateOf<List<CameraPhotoItem>>(emptyList()) }
    var showBatchRecipeMenu by remember { mutableStateOf(false) }
    var showBatchRateMenu by remember { mutableStateOf(false) }
    var collageTargets by remember { mutableStateOf<List<CameraPhotoItem>?>(null) }
    var lanTargets by remember { mutableStateOf<List<CameraPhotoItem>?>(null) }
    val actionScope = androidx.compose.runtime.rememberCoroutineScope()
    val filteredPhotos = remember(photos, catalogEntries, triageFilter) {
        photos.filter { triageFilter.matches(catalogEntries[photoCatalogKey(it)]) }
    }
    val selectedPhotos = remember(photos, batchSelectedIds) {
        photos.filter { it.id in batchSelectedIds }
    }
    if(deleting.isNotEmpty()){
        val count=deleting.sumOf { listOfNotNull(it.rawPath,it.jpgPath).size }
        androidx.compose.material3.AlertDialog(onDismissRequest={deleting=emptyList()},
            title={Text("从相机或存储卡删除原片？")},
            text={Text("已选 ${deleting.size} 张，共 $count 个文件。成对的 RAW 和 JPEG 将一起删除，此操作无法撤销。")},
            confirmButton={ androidx.compose.material3.TextButton(onClick={val confirmed=deleting; deleting=emptyList(); onDeletePhotos(confirmed)}) { Text("确认删除",color=Color.Red) } },
            dismissButton={ androidx.compose.material3.TextButton(onClick={deleting=emptyList()}) { Text("取消") } })
    }
    collageTargets?.let { targets ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { collageTargets = null },
            title = { Text("生成拍立得拼图画报 (${minOf(targets.size, 9)} 张)") },
            text = { Text("选择背景纸基风格，将自动套用各张照片已调胶片色并无损导出 PNG：") },
            confirmButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    androidx.compose.material3.TextButton(onClick = {
                        val t = targets; collageTargets = null; onExportPolaroidCollage(t, false)
                    }) { Text("暖棉纸底", color = DarkroomColors.AmberAccent) }
                    androidx.compose.material3.TextButton(onClick = {
                        val t = targets; collageTargets = null; onExportPolaroidCollage(t, true)
                    }) { Text("深酒红底", color = Color(0xFFFF9284)) }
                }
            },
            dismissButton = { androidx.compose.material3.TextButton(onClick = { collageTargets = null }) { Text("取消") } }
        )
    }
    lanTargets?.let { targets ->
        var hostInput by remember { mutableStateOf("") }
        var pinInput by remember { mutableStateOf("") }
        var busy by remember { mutableStateOf(false) }
        var statusMsg by remember { mutableStateOf<String?>(null) }
        val clip = androidx.compose.ui.platform.LocalClipboardManager.current
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { if (!busy) lanTargets = null },
            title = { Text("局域网传给电脑 (${targets.size} 张)") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "在 Windows 端点顶栏「局域网接力」，输入显示的 IP:端口 与 6 位 PIN（或粘贴扫码链接），同一 Wi-Fi 免流量直传原片、星标与配方。",
                        fontSize = 12.sp,
                        color = DarkroomColors.TextSecondary
                    )
                    androidx.compose.material3.OutlinedTextField(
                        value = hostInput,
                        onValueChange = { hostInput = it; statusMsg = null },
                        label = { Text("电脑地址或扫码链接") },
                        placeholder = { Text("192.168.1.5:19532") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    androidx.compose.material3.OutlinedTextField(
                        value = pinInput,
                        onValueChange = { pinInput = it; statusMsg = null },
                        label = { Text("6 位 PIN（链接含 pin 可留空）") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    androidx.compose.material3.TextButton(
                        onClick = {
                            val pasted = clip.getText()?.text.orEmpty().trim()
                            if (pasted.isNotBlank()) hostInput = pasted
                        },
                        contentPadding = PaddingValues(0.dp)
                    ) { Text("粘贴剪贴板链接", color = DarkroomColors.AmberAccent, fontSize = 12.sp) }
                    statusMsg?.let { Text(it, color = DarkroomColors.AmberAccent, fontSize = 11.sp) }
                }
            },
            confirmButton = {
                androidx.compose.material3.TextButton(
                    enabled = !busy && hostInput.isNotBlank(),
                    onClick = {
                        busy = true
                        statusMsg = "正在连接电脑端…"
                        actionScope.launch {
                            val res = onPushLanRelay(targets, hostInput, pinInput) { i, n, name ->
                                statusMsg = "正在传输 $i/$n · $name"
                            }
                            busy = false
                            statusMsg = res.getOrElse { "传输失败：${it.message}" }
                        }
                    }
                ) { Text(if (busy) "传输中…" else "开始直传", color = DarkroomColors.AmberAccent) }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(enabled = !busy, onClick = { lanTargets = null }) { Text("关闭") }
            }
        )
    }
    val isSelecting = batchSelectedIds.isNotEmpty()

    Box(modifier = Modifier.fillMaxSize().background(DarkroomColors.BgGround)) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Minimalist Leica/M-Film Top Header (zero AI boilerplate subtitles)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Brand mark: CCD-Film with signature camera red dot
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(9.dp)
                            .clip(CircleShape)
                            .background(DarkroomColors.RedDot)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "CCD-Film",
                        color = DarkroomColors.TextPrimary,
                        fontSize = 21.sp,
                        fontWeight = FontWeight.SemiBold,
                        fontFamily = FontFamily.Serif,
                        letterSpacing = 0.8.sp
                    )
                }

                // Clean action icons
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = DarkroomColors.BgRaised,
                    border = BorderStroke(1.dp, DarkroomColors.BorderHairline),
                    modifier = Modifier.clickable(onClick = onPickLocalPhoto)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.PhotoLibrary,
                            contentDescription = "选相册",
                            tint = DarkroomColors.AmberAccent,
                            modifier = Modifier.size(15.dp)
                        )
                        if (canShowLabel()) Text(
                            text = "相册",
                            color = DarkroomColors.TextPrimary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }

                Spacer(Modifier.width(6.dp))

                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = DarkroomColors.BgSurface,
                    border = BorderStroke(0.8.dp, DarkroomColors.AmberAccent.copy(alpha = 0.45f)),
                    modifier = Modifier.clickable(onClick = onOpenAiCommand)
                ) {
                    Text(
                        "AI 指令",
                        color = DarkroomColors.AmberAccent,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                    )
                }
                Spacer(Modifier.width(4.dp))
                IconButton(
                    onClick = onPickCameraFolder,
                    modifier = Modifier.size(44.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.FolderOpen,
                        contentDescription = "打开读卡器",
                        tint = DarkroomColors.TextSecondary,
                        modifier = Modifier.size(20.dp)
                    )
                }

                IconButton(
                    onClick = onRefreshUsb,
                    modifier = Modifier.size(44.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Refresh,
                        contentDescription = "刷新连接",
                        tint = DarkroomColors.TextSecondary,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            // Quiet connection status bar (only when connected or error)
            if (photos.isNotEmpty() || connectionState is CameraConnectionState.Connecting || connectionState is CameraConnectionState.Error) {
                ConnectionStatusStrip(
                    connectionState = connectionState,
                    photoCount = photos.size,
                    selectedCount = batchSelectedIds.size,
                    isSelecting = isSelecting,
                    onSelectAll = onSelectAllBatch,
                    onClearSelection = onClearBatchSelection,
                    onPickCameraFolder = onPickCameraFolder
                )
            }

            if (photos.isNotEmpty()) {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(TriageFilter.entries) { filter ->
                        val count = photos.count { filter.matches(catalogEntries[photoCatalogKey(it)]) }
                        val active = filter == triageFilter
                        if (filter == TriageFilter.ALL || filter == TriageFilter.UNRATED || count > 0 || active) {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = if (active) DarkroomColors.AmberDim else DarkroomColors.BgSurface,
                                border = BorderStroke(
                                    0.8.dp,
                                    if (active) DarkroomColors.AmberAccent else DarkroomColors.BorderHairline
                                ),
                                modifier = Modifier.clickable { onSetTriageFilter(filter) }
                            ) {
                                Text(
                                    text = "${filter.label} $count",
                                    color = if (active) DarkroomColors.AmberAccent else DarkroomColors.TextSecondary,
                                    fontSize = 11.sp,
                                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }
                    item {
                        val sheetTarget = if (isSelecting) selectedPhotos else filteredPhotos
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = DarkroomColors.BgRaised,
                            border = BorderStroke(0.8.dp, DarkroomColors.AmberAccent.copy(alpha = 0.45f)),
                            modifier = Modifier.clickable { onExportContactSheet(sheetTarget) }
                        ) {
                            Text(
                                text = "印相表",
                                color = DarkroomColors.AmberAccent,
                                fontSize = 11.sp,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    }
                    item {
                        val target = if (isSelecting) selectedPhotos else filteredPhotos
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = DarkroomColors.BgRaised,
                            border = BorderStroke(0.8.dp, DarkroomColors.AmberAccent.copy(alpha = 0.45f)),
                            modifier = Modifier.clickable { if (target.isNotEmpty()) collageTargets = target }
                        ) {
                            Text(
                                text = "拍立得拼图",
                                color = DarkroomColors.AmberAccent,
                                fontSize = 11.sp,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    }
                    item {
                        val target = if (isSelecting) selectedPhotos else filteredPhotos
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = DarkroomColors.BgRaised,
                            border = BorderStroke(0.8.dp, DarkroomColors.BorderHairline),
                            modifier = Modifier.clickable { onBalanceGroup(target) }
                        ) {
                            Text(
                                text = "拉齐整组",
                                color = DarkroomColors.TextPrimary,
                                fontSize = 11.sp,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    }
                    item {
                        val target = if (isSelecting) selectedPhotos else filteredPhotos
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = DarkroomColors.BgRaised,
                            border = BorderStroke(0.8.dp, DarkroomColors.BorderHairline),
                            modifier = Modifier.clickable { if (target.isNotEmpty()) lanTargets = target }
                        ) {
                            Text(
                                text = "传给电脑",
                                color = DarkroomColors.TextPrimary,
                                fontSize = 11.sp,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    }
                    item {
                        val burstTarget = if (isSelecting) selectedPhotos else filteredPhotos
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = DarkroomColors.BgRaised,
                            border = BorderStroke(0.8.dp, DarkroomColors.BorderHairline),
                            modifier = Modifier.clickable { onRunBurstPicker(burstTarget) }
                        ) {
                            Text(
                                text = "连拍选片",
                                color = DarkroomColors.TextPrimary,
                                fontSize = 11.sp,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
            }
            // Batch progress strip
            if (batchProgress != null) {
                Surface(
                    color = DarkroomColors.AmberDim,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(14.dp),
                            strokeWidth = 2.dp,
                            color = DarkroomColors.AmberAccent
                        )
                        Text(
                            text = batchProgress,
                            color = DarkroomColors.TextPrimary,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = "取消",
                            color = DarkroomColors.AmberAccent,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier
                                .clickable(onClick = onCancelBatchExport)
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
            }

            // Main Content: Contact Sheet Grid or Clean Empty State
            if (photos.isEmpty()) {
                EmptyCameraView(
                    connectionState = connectionState,
                    onPickCameraFolder = onPickCameraFolder,
                    onPickLocalPhoto = onPickLocalPhoto,
                    onRefreshUsb = onRefreshUsb
                )
            } else if (filteredPhotos.isEmpty()) {
                Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("「${triageFilter.label}」分组暂无照片", color = DarkroomColors.TextSecondary, fontSize = 13.sp)
                        OutlinedButton(onClick = { onSetTriageFilter(TriageFilter.ALL) }) {
                            Text("返回全部照片", color = DarkroomColors.AmberAccent, fontSize = 12.sp)
                        }
                    }
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 112.dp),
                    contentPadding = PaddingValues(
                        start = 10.dp,
                        end = 10.dp,
                        top = 8.dp,
                        bottom = if (isSelecting) 138.dp else 92.dp
                    ),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    items(filteredPhotos, key = { it.id }) { item ->
                        LaunchedEffect(item.id) {
                            onRequestThumb(item)
                        }
                        val bmp = thumbnails[item.id]
                        val selected = item.id in batchSelectedIds
                        val entry = catalogEntries[photoCatalogKey(item)]
                        val rating = entry?.rating ?: 0
                        val excluded = entry?.excluded ?: false

                        Box(
                            modifier = Modifier
                                .aspectRatio(1f)
                                .clip(RoundedCornerShape(6.dp))
                                .background(DarkroomColors.BgSurface)
                                .border(
                                    width = if (selected) 2.dp else 0.5.dp,
                                    color = if (selected) DarkroomColors.AmberAccent else DarkroomColors.BorderSubtle,
                                    shape = RoundedCornerShape(6.dp)
                                )
                                .semantics { contentDescription = item.baseName }
                                .combinedClickable(
                                    onClick = {
                                        if (isSelecting) onToggleBatchSelect(item.id)
                                        else onOpenPhoto(item)
                                    },
                                    onLongClick = { onToggleBatchSelect(item.id) }
                                )
                        ) {
                            if (bmp != null) {
                                Image(
                                    bitmap = bmp.displayImage(),
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            } else {
                                Box(
                                    modifier = Modifier.fillMaxSize(),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = item.baseName.takeLast(4),
                                        color = DarkroomColors.TextMuted,
                                        fontSize = 10.sp,
                                        fontFamily = FontFamily.Monospace
                                    )
                                }
                            }

                            // Minimal RAW badge only when RAW present
                            if (item.hasRaw) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.BottomStart)
                                        .padding(4.dp)
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(Color.Black.copy(alpha = 0.65f))
                                        .padding(horizontal = 5.dp, vertical = 1.dp)
                                ) {
                                    Text(
                                        text = item.badgeText,
                                        color = DarkroomColors.AmberAccent,
                                        fontSize = 9.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        fontFamily = FontFamily.Monospace
                                    )
                                }
                            }

                            if (rating > 0) {
                                Text(
                                    text = "★$rating",
                                    color = DarkroomColors.AmberAccent,
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier
                                        .align(Alignment.TopStart)
                                        .padding(4.dp)
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(Color.Black.copy(alpha = 0.7f))
                                        .padding(horizontal = 4.dp, vertical = 1.dp)
                                )
                            } else if (excluded) {
                                Text(
                                    text = "待删",
                                    color = Color(0xFFFF9284),
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier
                                        .align(Alignment.TopStart)
                                        .padding(4.dp)
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(Color(0xB32B1010))
                                        .padding(horizontal = 4.dp, vertical = 1.dp)
                                )
                            }
                            if (entry?.settings != null) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.BottomEnd)
                                        .padding(5.dp)
                                        .size(6.dp)
                                        .clip(CircleShape)
                                        .background(DarkroomColors.AmberAccent)
                                )
                            }

                            if (selected) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .background(Color.Black.copy(alpha = 0.25f))
                                )
                                Icon(
                                    imageVector = Icons.Filled.CheckCircle,
                                    contentDescription = "已选中",
                                    tint = DarkroomColors.AmberAccent,
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .padding(6.dp)
                                        .size(20.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        // Floating Selection Quick-Action Bar + One-Click Export Pill
        if (filteredPhotos.isNotEmpty() && batchProgress == null) {
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 14.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (isSelecting) {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = Color(0xF0181715),
                        border = BorderStroke(0.8.dp, DarkroomColors.BorderHairline),
                        shadowElevation = 6.dp
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Box {
                                Text(
                                    "打星",
                                    color = DarkroomColors.AmberAccent,
                                    fontSize = 12.sp,
                                    modifier = Modifier
                                        .clickable { showBatchRateMenu = true }
                                        .padding(horizontal = 8.dp, vertical = 6.dp)
                                )
                                androidx.compose.material3.DropdownMenu(
                                    expanded = showBatchRateMenu,
                                    onDismissRequest = { showBatchRateMenu = false }
                                ) {
                                    listOf(4, 3, 2, 1, 0).forEach { r ->
                                        androidx.compose.material3.DropdownMenuItem(
                                            text = { Text(if (r == 0) "清除星标" else "设为 ★$r") },
                                            onClick = {
                                                onRatePhotos(selectedPhotos, r)
                                                showBatchRateMenu = false
                                            }
                                        )
                                    }
                                }
                            }
                            Text(
                                if (triageFilter == TriageFilter.EXCLUDED) "恢复" else "待删",
                                color = if (triageFilter == TriageFilter.EXCLUDED) DarkroomColors.GreenOk else DarkroomColors.TextPrimary,
                                fontSize = 12.sp,
                                modifier = Modifier
                                    .clickable { onExcludePhotos(selectedPhotos, triageFilter != TriageFilter.EXCLUDED) }
                                    .padding(horizontal = 8.dp, vertical = 6.dp)
                            )
                            if (recipes.isNotEmpty()) {
                                Box {
                                    Text(
                                        "套配方",
                                        color = DarkroomColors.TextPrimary,
                                        fontSize = 12.sp,
                                        modifier = Modifier
                                            .clickable { showBatchRecipeMenu = true }
                                            .padding(horizontal = 8.dp, vertical = 6.dp)
                                    )
                                    androidx.compose.material3.DropdownMenu(
                                        expanded = showBatchRecipeMenu,
                                        onDismissRequest = { showBatchRecipeMenu = false }
                                    ) {
                                        recipes.forEach { r ->
                                            androidx.compose.material3.DropdownMenuItem(
                                                text = { Text(r.name) },
                                                onClick = {
                                                    onApplyRecipeToPhotos(selectedPhotos, r)
                                                    showBatchRecipeMenu = false
                                                }
                                            )
                                        }
                                    }
                                }
                            }
                            if (canDeleteOriginals) {
                                Text(
                                    "删原片",
                                    color = Color(0xFFFF9284),
                                    fontSize = 12.sp,
                                    modifier = Modifier
                                        .clickable { deleting = selectedPhotos }
                                        .padding(horizontal = 8.dp, vertical = 6.dp)
                                )
                            }
                        }
                    }
                }
                Surface(
                    modifier = Modifier.springBounceClick(onClick = onOpenBatchExport),
                    shape = RoundedCornerShape(28.dp),
                    color = DarkroomColors.AmberAccent,
                    shadowElevation = 10.dp
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = when {
                                isSelecting -> "一键导出已选 (${batchSelectedIds.size})"
                                triageFilter != TriageFilter.ALL -> "导出「${triageFilter.label}」(${filteredPhotos.size})"
                                else -> "一键导出全部 (${filteredPhotos.size})"
                            },
                            color = Color(0xFF14120F),
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = 0.3.sp
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ConnectionStatusStrip(
    connectionState: CameraConnectionState,
    photoCount: Int,
    selectedCount: Int,
    isSelecting: Boolean,
    onSelectAll: () -> Unit,
    onClearSelection: () -> Unit,
    onPickCameraFolder: () -> Unit
) {
    val dotColor = when (connectionState) {
        is CameraConnectionState.ConnectedMsc,
        is CameraConnectionState.ConnectedMtp -> DarkroomColors.GreenOk
        is CameraConnectionState.Connecting,
        is CameraConnectionState.RequestingPermission -> DarkroomColors.AmberAccent
        is CameraConnectionState.Error -> DarkroomColors.RedDot
        else -> DarkroomColors.TextMuted
    }
    val statusText = when (connectionState) {
        is CameraConnectionState.ConnectedMsc -> "${connectionState.deviceName} · $photoCount 张"
        is CameraConnectionState.ConnectedMtp -> "${connectionState.deviceName} · $photoCount 张"
        is CameraConnectionState.Connecting -> "正在读取设备..."
        is CameraConnectionState.RequestingPermission -> "请在弹窗允许访问..."
        is CameraConnectionState.Error -> "连接未就绪 · 点右侧打开读卡器"
        CameraConnectionState.Disconnected -> "$photoCount 张照片"
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(dotColor)
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = statusText,
            color = DarkroomColors.TextSecondary,
            fontSize = 12.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )

        if (connectionState is CameraConnectionState.Error) {
            Text(
                text = "打开目录",
                color = DarkroomColors.AmberAccent,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier
                    .clickable(onClick = onPickCameraFolder)
                    .padding(horizontal = 6.dp, vertical = 4.dp)
            )
        } else if (photoCount > 0) {
            if (isSelecting) {
                Text(
                    text = "全选",
                    color = DarkroomColors.AmberAccent,
                    fontSize = 12.sp,
                    modifier = Modifier
                        .clickable(onClick = onSelectAll)
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                )
                Text(
                    text = "取消 ($selectedCount)",
                    color = DarkroomColors.TextSecondary,
                    fontSize = 12.sp,
                    modifier = Modifier
                        .clickable(onClick = onClearSelection)
                        .padding(start = 4.dp, top = 4.dp, bottom = 4.dp)
                )
            } else {
                Text(
                    text = "多选",
                    color = DarkroomColors.AmberAccent,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier
                        .clickable(onClick = onSelectAll)
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }
        }
    }
}

@Composable
private fun EmptyCameraView(
    connectionState: CameraConnectionState,
    onPickCameraFolder: () -> Unit,
    onPickLocalPhoto: () -> Unit,
    onRefreshUsb: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Surface(
            shape = CircleShape,
            color = DarkroomColors.BgSurface,
            border = BorderStroke(1.dp, DarkroomColors.BorderHairline),
            modifier = Modifier.size(76.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Outlined.SdCard,
                    contentDescription = null,
                    tint = DarkroomColors.AmberAccent,
                    modifier = Modifier.size(34.dp)
                )
            }
        }

        Spacer(Modifier.height(20.dp))

        Text(
            text = "连接相机或读卡器",
            color = DarkroomColors.TextPrimary,
            fontSize = 17.sp,
            fontWeight = FontWeight.SemiBold
        )

        Spacer(Modifier.height(8.dp))

        Text(
            text = if (connectionState is CameraConnectionState.Error) {
                connectionState.message
            } else {
                "插上读卡器或数据线读取照片，也支持本机相册"
            },
            color = DarkroomColors.TextSecondary,
            fontSize = 13.sp,
            textAlign = TextAlign.Center,
            lineHeight = 19.sp
        )

        Spacer(Modifier.height(28.dp))

        Button(
            onClick = onPickCameraFolder,
            colors = ButtonDefaults.buttonColors(
                containerColor = DarkroomColors.AmberAccent,
                contentColor = Color(0xFF14120F)
            ),
            shape = RoundedCornerShape(24.dp),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
        ) {
            Icon(Icons.Outlined.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("打开读卡器 / 相机存储", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
        }

        Spacer(Modifier.height(12.dp))

        androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth()) {
            val scale = androidx.compose.ui.platform.LocalDensity.current.fontScale
            if (maxWidth < (158 + 116 * scale).dp) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    CameraAction("本机相册", Icons.Outlined.PhotoLibrary, onPickLocalPhoto, Modifier.fillMaxWidth())
                    CameraAction("扫描 USB", Icons.Outlined.Usb, onRefreshUsb, Modifier.fillMaxWidth())
                }
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    CameraAction("本机相册", Icons.Outlined.PhotoLibrary, onPickLocalPhoto, Modifier.weight(1f))
                    CameraAction("扫描 USB", Icons.Outlined.Usb, onRefreshUsb, Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun CameraAction(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector,
                         onClick: () -> Unit, modifier: Modifier) {
    OutlinedButton(
        onClick = onClick,
        modifier = modifier.heightIn(min = 48.dp),
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
        border = BorderStroke(1.dp, DarkroomColors.BorderHairline)
    ) {
        Icon(icon, null, Modifier.size(18.dp), tint = DarkroomColors.TextPrimary)
        Spacer(Modifier.width(6.dp))
        Text(label, color = DarkroomColors.TextPrimary, fontSize = 14.sp)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BatchExportBottomSheet(
    recipes: List<FilmRecipe>,
    onRecipe: (FilmRecipe?) -> Unit,
    onRename: suspend (String,String) -> String?,
    photoCount: Int,
    filmStocks: List<FilmStock>,
    preferences: AppPreferences,
    samplePhoto: CameraPhotoItem?,
    previewBitmap: Bitmap?,
    isLoadingPreview: Boolean,
    initialFilmIndex: Int,
    initialPaper: PrintPaperProfile,
    onPickRandomSample: (Int, PrintPaperProfile, Boolean) -> Unit,
    onRenderSample: (Int, PrintPaperProfile, Boolean) -> Unit,
    onToggleFavoriteFilm: (String) -> Unit,
    onToggleFavoritePaper: (PrintPaperProfile) -> Unit,
    hasSavedPhotoSettings: Boolean = false,
    onConfirmExport: (Int, PrintPaperProfile, Boolean, String, Boolean, Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    var useOwnSettings by remember(hasSavedPhotoSettings) { mutableStateOf(hasSavedPhotoSettings) }
    var groupByStar by remember { mutableStateOf(false) }
    var chosenId by remember { mutableStateOf<String?>(null) }
    val chosen=recipes.find { it.id==chosenId }
    var renaming by remember { mutableStateOf(false) }
    if(renaming && chosen!=null) RecipeNameDialog("配方改名",chosen.name,{onRename(chosen.id,it)}) {renaming=false}
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var selectedFilmIdx by remember { mutableIntStateOf(initialFilmIndex) }
    var selectedPaper by remember { mutableStateOf(initialPaper) }
    var dateStampEnabled by remember { mutableStateOf(preferences.defaultDateStamp) }
    val todayPrefix = remember { SimpleDateFormat("MMdd", Locale.US).format(Date()) }
    var createNewFolder by remember { mutableStateOf(true) }
    var customFolderName by remember { mutableStateOf("") }
    var filmCategory by remember {
        val initialKey = filmStocks.firstOrNull { it.index == initialFilmIndex }?.key
        mutableStateOf(
            if (initialKey != null && initialKey in preferences.favoriteFilmKeys) {
                FilmCategory.FAVORITES
            } else {
                FilmCategory.ALL
            }
        )
    }

    val filteredFilms = remember(filmStocks, filmCategory, preferences.favoriteFilmKeys) {
        filmStocks.filter { it.matchesCategory(filmCategory, preferences.favoriteFilmKeys) }
            .ifEmpty { filmStocks }
    }
    val activeStock = filmStocks.firstOrNull { it.index == selectedFilmIdx } ?: filmStocks.first()
    val defaultFolderHint = "${todayPrefix}_${activeStock.shortName.replace(" ", "")}"

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = DarkroomColors.BgSurface,
        dragHandle = null
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 16.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "批量导出 ($photoCount 张)",
                    color = DarkroomColors.TextPrimary,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = onDismiss, modifier = Modifier.size(40.dp)) {
                    Icon(Icons.Filled.Close, contentDescription = "关闭", tint = DarkroomColors.TextSecondary)
                }
            }

            Spacer(Modifier.height(10.dp))

            Text("配方",color=DarkroomColors.TextPrimary,fontWeight=FontWeight.Bold)
            if(recipes.isEmpty()) Text("在单张编辑页点「存配方」，这里就能套用。",color=DarkroomColors.TextSecondary,fontSize=12.sp)
            else LazyRow(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                item { androidx.compose.material3.FilterChip(selected=chosen==null,onClick={
                    chosenId=null;onRecipe(null);selectedFilmIdx=initialFilmIndex;selectedPaper=initialPaper;dateStampEnabled=preferences.defaultDateStamp
                    onRenderSample(selectedFilmIdx,selectedPaper,dateStampEnabled)
                },label={Text("手动")}) }
                items(recipes,key={ it.id }) { recipe ->
                    androidx.compose.material3.FilterChip(selected=chosenId==recipe.id,onClick={
                        chosenId=recipe.id;onRecipe(recipe);selectedFilmIdx=recipe.settings.filmIndex;selectedPaper=recipe.settings.printPaper;dateStampEnabled=recipe.settings.dateStampEnabled
                        onRenderSample(selectedFilmIdx,selectedPaper,dateStampEnabled)
                    },label={Text(recipe.name)})
                }
            }
            if(chosen!=null) androidx.compose.material3.TextButton(onClick={renaming=true}) { Text("改名 · "+chosen.name) }

            // Random Sample Live Preview Card
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(176.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0xFF0A0A09))
                    .border(1.dp, DarkroomColors.BorderHairline, RoundedCornerShape(12.dp))
            ) {
                if (previewBitmap != null) {
                    Image(
                        bitmap = previewBitmap.displayImage(),
                        contentDescription = "样张预览",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize()
                    )
                }
                if (isLoadingPreview) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black.copy(alpha = 0.45f)),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(22.dp),
                            strokeWidth = 2.dp,
                            color = DarkroomColors.AmberAccent
                        )
                    }
                }
                // Shuffle sample chip
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = Color.Black.copy(alpha = 0.68f),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(8.dp)
                        .clickable { onPickRandomSample(selectedFilmIdx, selectedPaper, dateStampEnabled) }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Casino,
                            contentDescription = "换一张",
                            tint = DarkroomColors.AmberAccent,
                            modifier = Modifier.size(14.dp)
                        )
                        Text("换一张", color = DarkroomColors.TextPrimary, fontSize = 11.sp)
                    }
                }

                if (samplePhoto != null) {
                    Text(
                        text = samplePhoto.baseName,
                        color = Color.White.copy(alpha = 0.78f),
                        fontSize = 10.sp,
                        fontFamily = FontFamily.Monospace,
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(8.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(Color.Black.copy(alpha = 0.55f))
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }

            Spacer(Modifier.height(14.dp))

            // Film Category Filter Pills
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(FilmCategory.entries) { cat ->
                    val active = cat == filmCategory
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = if (active) DarkroomColors.AmberAccent else DarkroomColors.BgRaised,
                        modifier = Modifier.clickable { filmCategory = cat }
                    ) {
                        Text(
                            text = cat.label,
                            color = if (active) Color(0xFF14120F) else DarkroomColors.TextSecondary,
                            fontSize = 12.sp,
                            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                        )
                    }
                }
            }

            Spacer(Modifier.height(10.dp))

            // Real 35mm Photorealistic Canister Wheel
            SkeuomorphicFilmWheel(
                stocks = filteredFilms,
                selectedFilmIndex = selectedFilmIdx,
                favoriteFilmKeys = preferences.favoriteFilmKeys,
                onSelectFilm = { idx ->
                    selectedFilmIdx = idx
                    onRenderSample(selectedFilmIdx, selectedPaper, dateStampEnabled)
                },
                onToggleFavorite = onToggleFavoriteFilm,
                compact = true
            )

            Spacer(Modifier.height(14.dp))

            // Darkroom Print Paper Strip
            Text(
                text = "暗房相纸",
                color = DarkroomColors.TextPrimary,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium
            )
            Spacer(Modifier.height(8.dp))

            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(PrintPaperProfile.entries) { paper ->
                    val isSel = paper == selectedPaper
                    val isFav = paper.name in preferences.favoritePaperNames
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (isSel) DarkroomColors.AmberDim else DarkroomColors.BgRaised,
                        border = BorderStroke(
                            1.dp,
                            if (isSel) DarkroomColors.AmberAccent else DarkroomColors.BorderHairline
                        ),
                        modifier = Modifier.clickable {
                            selectedPaper = paper
                            onRenderSample(selectedFilmIdx, selectedPaper, dateStampEnabled)
                        }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = paper.shortLabel,
                                color = if (isSel) DarkroomColors.AmberAccent else DarkroomColors.TextPrimary,
                                fontSize = 12.sp,
                                fontWeight = if (isSel) FontWeight.SemiBold else FontWeight.Normal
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

            Spacer(Modifier.height(5.dp))
            Text(
                text = selectedPaper.desc,
                color = DarkroomColors.TextMuted,
                fontSize = 11.sp
            )

            Spacer(Modifier.height(12.dp))

            // Human-centered New Subfolder for Batch Export
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Outlined.CreateNewFolder,
                    contentDescription = null,
                    tint = DarkroomColors.AmberAccent,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "新建相册文件夹",
                    color = DarkroomColors.TextPrimary,
                    fontSize = 13.sp,
                    modifier = Modifier.weight(1f)
                )
                Switch(
                    checked = createNewFolder,
                    onCheckedChange = { createNewFolder = it },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color(0xFF14120F),
                        checkedTrackColor = DarkroomColors.AmberAccent
                    )
                )
            }

            if (createNewFolder) {
                Spacer(Modifier.height(6.dp))
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = DarkroomColors.BgRaised,
                    border = BorderStroke(1.dp, DarkroomColors.BorderHairline),
                    modifier = Modifier.fillMaxWidth().height(40.dp)
                ) {
                    Box(
                        modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        if (customFolderName.isEmpty()) {
                            Text(
                                text = "默认：$defaultFolderHint",
                                color = DarkroomColors.TextSecondary.copy(alpha = 0.72f),
                                fontSize = 12.sp
                            )
                        }
                        BasicTextField(
                            value = customFolderName,
                            onValueChange = { customFolderName = it.take(32) },
                            singleLine = true,
                            textStyle = TextStyle(color = DarkroomColors.TextPrimary, fontSize = 13.sp),
                            cursorBrush = SolidColor(DarkroomColors.AmberAccent),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
                Spacer(Modifier.height(6.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    val quickNames = listOf(defaultFolderHint, "${todayPrefix}_扫街", "${todayPrefix}_人像", "${todayPrefix}_旅行")
                    items(quickNames) { qName ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = DarkroomColors.BgCard,
                            border = BorderStroke(0.8.dp, DarkroomColors.BorderHairline),
                            modifier = Modifier.clickable { customFolderName = qName }
                        ) {
                            Text(
                                text = qName,
                                color = DarkroomColors.TextSecondary,
                                fontSize = 10.sp,
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(10.dp))

            // Quartz Date Stamp Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "胶片日期印",
                    color = DarkroomColors.TextPrimary,
                    fontSize = 13.sp,
                    modifier = Modifier.weight(1f)
                )
                Switch(
                    checked = dateStampEnabled,
                    onCheckedChange = {
                        dateStampEnabled = it
                        onRenderSample(selectedFilmIdx, selectedPaper, dateStampEnabled)
                    },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color(0xFF14120F),
                        checkedTrackColor = DarkroomColors.AmberAccent
                    )
                )
            }

            // Per-photo settings & star-folder options
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "保留每张图各自已调参数",
                    color = DarkroomColors.TextPrimary,
                    fontSize = 13.sp,
                    modifier = Modifier.weight(1f)
                )
                Switch(
                    checked = useOwnSettings,
                    onCheckedChange = { useOwnSettings = it },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color(0xFF14120F),
                        checkedTrackColor = DarkroomColors.AmberAccent
                    )
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "按星级分文件夹保存",
                    color = DarkroomColors.TextPrimary,
                    fontSize = 13.sp,
                    modifier = Modifier.weight(1f)
                )
                Switch(
                    checked = groupByStar,
                    onCheckedChange = { groupByStar = it },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color(0xFF14120F),
                        checkedTrackColor = DarkroomColors.AmberAccent
                    )
                )
            }

            Spacer(Modifier.height(10.dp))

            Button(
                onClick = {
                    val finalFolder = if (createNewFolder) {
                        customFolderName.ifBlank { defaultFolderHint }
                    } else ""
                    onConfirmExport(selectedFilmIdx, selectedPaper, dateStampEnabled, finalFolder, useOwnSettings, groupByStar)
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = DarkroomColors.AmberAccent,
                    contentColor = Color(0xFF14120F)
                ),
                shape = RoundedCornerShape(24.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
            ) {
                Text(
                    text = "立即导出 $photoCount 张",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }

            Spacer(Modifier.height(10.dp))
        }
    }
}
@Composable
internal fun RecipeNameDialog(title:String, initial:String, submit:suspend (String)->String?, dismiss:()->Unit) {
    var name by remember(initial) { mutableStateOf(initial) }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val scope=androidx.compose.runtime.rememberCoroutineScope()
    androidx.compose.material3.AlertDialog(onDismissRequest=dismiss,title={Text(title)},
        text={Column {
            androidx.compose.material3.OutlinedTextField(name,{ name=it.take(40);error=null },singleLine=true,label={Text("配方名称")},isError=error!=null)
            error?.let { Text(it,color=Color.Red) }
        }},
        confirmButton={ androidx.compose.material3.TextButton(enabled=name.isNotBlank() && !busy,onClick={busy=true;scope.launch { try { error=submit(name);if(error==null)dismiss() } finally { busy=false } }}) {Text("确定")} },
        dismissButton={ androidx.compose.material3.TextButton(onClick=dismiss) { Text("取消") } })
}
