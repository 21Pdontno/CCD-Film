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
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.pointerInput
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
import java.io.File
import javax.swing.JFileChooser
import kotlin.math.roundToInt

/**
 * Controller shared between Desktop.kt (global keyboard shortcuts) and DesktopStudio UI.
 */
class StudioController(
    val vm: MainViewModel,
    private val store: StudioCatalogStore = StudioCatalogStore()
) {
    var catalog by mutableStateOf(store.load())
        internal set
    var viewMode by mutableStateOf(StudioViewMode.EDIT)
    var rightTab by mutableStateOf(RightInspectorTab.ADJUST)
    var activeFilter by mutableStateOf<LibraryFilter>(LibraryFilter.All)
    var selectedKeys by mutableStateOf<Set<String>>(emptySet())
    var lastClickedKey by mutableStateOf<String?>(null)
    var copiedSettings by mutableStateOf<DevelopSettings?>(null)
    var showFilmstrip by mutableStateOf(true)
    var gridCellDp by mutableStateOf(188f)
    var showExportDialog by mutableStateOf(false)
    var showSettingsDialog by mutableStateOf(false)
    var showAiOptimizeDialog by mutableStateOf(false)
    var showAiCommandDialog by mutableStateOf(false)
    var showLanRelayDialog by mutableStateOf(false)
    var showDeleteDialog by mutableStateOf(false)
    var textInputActive by mutableStateOf(false)
    var deleteTargets by mutableStateOf<List<CameraPhotoItem>>(emptyList())
    var exportProgressText by mutableStateOf<String?>(null)
    var exportProgressFrac by mutableStateOf(0f)
    var exportJob: Job? = null
    var lastStatus by mutableStateOf<String?>(null)
    var allowDcimDelete by mutableStateOf(false)
    var pendingSelectFilePath by mutableStateOf<String?>(null)
    var immersiveMode by mutableStateOf(false)
    var ctrlDown by mutableStateOf(false)
    var shiftDown by mutableStateOf(false)
    var canvasZoom by mutableStateOf(1f)
    var showShortcutsDialog by mutableStateOf(false)
    var pendingOpenFolder by mutableStateOf(false)
    var showFilmQuickPicker by mutableStateOf(false)
    var liquifyActive by mutableStateOf(false)
    var liquifyRadius by mutableStateOf(0.12f)
    var liquifyStrength by mutableStateOf(0.65f)

    // Guard so restoring saved per-photo settings doesn't immediately overwrite them as "dirty"
    var restoredForPhotoId: String? = null

    fun revealInExplorer(item: CameraPhotoItem) {
        val path = item.rawPath ?: item.jpgPath ?: item.localUri?.path ?: return
        val file = File(path)
        if (!file.exists()) {
            lastStatus = "找不到原文件：$path"
            return
        }
        runCatching {
            if (file.absolutePath.contains(',')) {
                ProcessBuilder("explorer.exe", file.parentFile?.absolutePath ?: file.absolutePath).start()
            } else {
                ProcessBuilder("explorer.exe", "/select,${file.absolutePath}").start()
            }
            lastStatus = "已在资源管理器中定位：${file.name}"
        }.onFailure {
            lastStatus = "打开资源管理器失败：${it.message}"
        }
    }

    fun stepToEdge(toEnd: Boolean) {
        val filtered = currentFilteredPhotos(vm.usbPhotos.value)
        if (filtered.isEmpty()) return
        selectPhoto(if (toEnd) filtered.last() else filtered.first())
    }

    fun rateAndMaybeAdvance(rating: Int, autoAdvance: Boolean) {
        val targets = targetItems()
        if (targets.isEmpty()) return
        setRating(targets, rating, toggleSame = !autoAdvance && rating > 0)
        if (autoAdvance && targets.size == 1) {
            stepInFiltered(1)
        }
    }

    fun stepFilmStock(delta: Int, favoritesOnly: Boolean = false) {
        if (vm.editorState.value.activePhoto == null) return
        val allStocks = vm.filmStocks.value
        if (allStocks.isEmpty()) return
        val favKeys = vm.preferences.value.favoriteFilmKeys
        val pool = if (favoritesOnly) {
            val favs = allStocks.filter { it.key in favKeys }
            if (favs.isNotEmpty()) favs else allStocks
        } else allStocks
        val curFilmIdx = vm.editorState.value.settings.filmIndex
        val pos = pool.indexOfFirst { it.index == curFilmIdx }
        val nextPos = if (pos < 0) 0 else ((pos + delta) % pool.size + pool.size) % pool.size
        val next = pool[nextPos]
        vm.selectFilm(next.index)
        val scopeLabel = if (favoritesOnly && pool.size < allStocks.size) "收藏胶片" else "胶片"
        lastStatus = "已切换${scopeLabel}：${next.displayName}（${nextPos + 1}/${pool.size}）"
    }

    fun setNote(item: CameraPhotoItem, note: String) {
        val k = photoStableKey(item)
        val prev = catalog.entries[k] ?: PhotoCatalogEntry()
        val mut = catalog.entries.toMutableMap()
        mut[k] = prev.copy(note = note.trim().take(40))
        catalog = catalog.copy(entries = mut)
        persist()
        lastStatus = if (note.isBlank()) "已清除照片备注标签" else "已更新照片标签：$note"
    }

    fun openSingleFileWithSiblings(file: File) {
        val parent = file.parentFile
        if (parent != null && parent.isDirectory) {
            pendingSelectFilePath = file.absolutePath.lowercase()
            vm.openSafCameraFolder(Uri(parent.absolutePath))
            lastStatus = "已加载同目录照片，可用 ←/→ 或拖动切换"
        } else {
            vm.openLocalUri(Uri(file.absolutePath))
        }
    }

    fun persist() = store.save(catalog)

    fun entryFor(item: CameraPhotoItem): PhotoCatalogEntry =
        catalog.entries[photoStableKey(item)] ?: PhotoCatalogEntry()

    fun currentFilteredPhotos(allPhotos: List<CameraPhotoItem>): List<CameraPhotoItem> =
        filterPhotos(allPhotos, catalog.entries, activeFilter)

    fun saveActivePhotoSettings(photo: CameraPhotoItem?, settings: DevelopSettings) {
        if (photo == null) return
        val k = photoStableKey(photo)
        val prev = catalog.entries[k] ?: PhotoCatalogEntry()
        if (prev.settings == settings) return
        val nextEntries = catalog.entries.toMutableMap()
        nextEntries[k] = prev.copy(settings = settings)
        catalog = catalog.copy(entries = nextEntries)
        persist()
    }

    fun selectPhoto(item: CameraPhotoItem, addToggle: Boolean = false, rangeTo: Boolean = false, filtered: List<CameraPhotoItem> = emptyList()) {
        val k = photoStableKey(item)
        selectedKeys = when {
            rangeTo && lastClickedKey != null && filtered.isNotEmpty() -> {
                val i1 = filtered.indexOfFirst { photoStableKey(it) == lastClickedKey }
                val i2 = filtered.indexOfFirst { photoStableKey(it) == k }
                if (i1 >= 0 && i2 >= 0) {
                    val range = minOf(i1, i2)..maxOf(i1, i2)
                    selectedKeys + range.map { photoStableKey(filtered[it]) }
                } else setOf(k)
            }
            addToggle -> if (k in selectedKeys) selectedKeys - k else selectedKeys + k
            else -> setOf(k)
        }
        lastClickedKey = k
        // Persist current edits before switching away
        val curPhoto = vm.editorState.value.activePhoto
        if (curPhoto != null && photoStableKey(curPhoto) != k && restoredForPhotoId == curPhoto.id) {
            saveActivePhotoSettings(curPhoto, vm.editorState.value.settings)
        }
        if (curPhoto?.id != item.id) {
            restoredForPhotoId = null
            vm.openCameraPhoto(item)
        }
    }

    fun stepInFiltered(delta: Int) {
        val filtered = currentFilteredPhotos(vm.usbPhotos.value)
        if (filtered.isEmpty()) return
        val curKey = vm.editorState.value.activePhoto?.let(::photoStableKey)
        val idx = filtered.indexOfFirst { photoStableKey(it) == curKey }
        val nextIdx = if (idx < 0) 0 else (idx + delta).coerceIn(0, filtered.lastIndex)
        selectPhoto(filtered[nextIdx])
    }

    fun setRating(items: List<CameraPhotoItem>, rating: Int, toggleSame: Boolean = true) {
        if (items.isEmpty()) return
        val mut = catalog.entries.toMutableMap()
        val r = rating.coerceIn(0, 4)
        for (item in items) {
            val k = photoStableKey(item)
            val prev = mut[k] ?: PhotoCatalogEntry()
            val nextRating = if (toggleSame && items.size == 1 && prev.rating == r) 0 else r
            mut[k] = prev.copy(rating = nextRating, excluded = false)
        }
        catalog = catalog.copy(entries = mut)
        persist()
        lastStatus = if (r == 0) "已清除 ${items.size} 张星标" else "已将 ${items.size} 张标为 ${r}星"
    }

    fun setExcluded(items: List<CameraPhotoItem>, excluded: Boolean) {
        if (items.isEmpty()) return
        val mut = catalog.entries.toMutableMap()
        for (item in items) {
            val k = photoStableKey(item)
            val prev = mut[k] ?: PhotoCatalogEntry()
            mut[k] = prev.copy(excluded = excluded)
        }
        catalog = catalog.copy(entries = mut)
        persist()
        lastStatus = if (excluded) "已将 ${items.size} 张移入「已排除 / 待删」" else "已恢复 ${items.size} 张"
    }

    fun toggleExcludedActiveOrSelected() {
        val targets = targetItems()
        if (targets.isEmpty()) return
        val allExcluded = targets.all { entryFor(it).excluded }
        setExcluded(targets, !allExcluded)
    }

    fun addCustomGroup(name: String) {
        val clean = name.trim().take(24)
        if (clean.isEmpty()) return
        if (clean !in catalog.customGroups) {
            catalog = catalog.copy(customGroups = catalog.customGroups + clean)
            persist()
        }
        activeFilter = LibraryFilter.CustomGroup(clean)
        lastStatus = "已创建分组「$clean」"
    }

    fun deleteCustomGroup(name: String) {
        val mut = catalog.entries.toMutableMap()
        mut.forEach { (k, v) -> if (v.group == name) mut[k] = v.copy(group = "") }
        catalog = catalog.copy(entries = mut, customGroups = catalog.customGroups - name)
        if (activeFilter == LibraryFilter.CustomGroup(name)) activeFilter = LibraryFilter.All
        persist()
        lastStatus = "已删除分组「$name」（照片已保留）"
    }

    fun assignGroup(items: List<CameraPhotoItem>, groupName: String) {
        if (items.isEmpty()) return
        val mut = catalog.entries.toMutableMap()
        for (item in items) {
            val k = photoStableKey(item)
            val prev = mut[k] ?: PhotoCatalogEntry()
            mut[k] = prev.copy(group = groupName)
        }
        val groups = if (groupName.isNotBlank() && groupName !in catalog.customGroups)
            catalog.customGroups + groupName else catalog.customGroups
        catalog = catalog.copy(entries = mut, customGroups = groups)
        persist()
        lastStatus = if (groupName.isBlank()) "已移出分组" else "已将 ${items.size} 张移至「$groupName」"
    }

    fun autoGroupCurrentLibrary() {
        val all = vm.usbPhotos.value
        if (all.isEmpty()) {
            lastStatus = "请先打开照片文件夹"
            return
        }
        val mapping = autoGroupByTimeGap(all, 90L)
        val newNames = mapping.values.distinct()
        val mut = catalog.entries.toMutableMap()
        for ((k, g) in mapping) {
            val prev = mut[k] ?: PhotoCatalogEntry()
            mut[k] = prev.copy(group = g)
        }
        val mergedGroups = (catalog.customGroups + newNames).distinct()
        catalog = catalog.copy(entries = mut, customGroups = mergedGroups)
        persist()
        lastStatus = "已按拍摄时间自动分成 ${newNames.size} 组"
    }

    fun targetItems(): List<CameraPhotoItem> {
        val all = vm.usbPhotos.value
        val byKey = selectedKeys
        if (byKey.isNotEmpty()) {
            val hits = all.filter { photoStableKey(it) in byKey }
            if (hits.isNotEmpty()) return hits
        }
        return vm.editorState.value.activePhoto?.let { listOf(it) } ?: emptyList()
    }

    fun applySettingsToItems(items: List<CameraPhotoItem>, settings: DevelopSettings, cube: String? = null, label: String = "参数") {
        if (items.isEmpty()) return
        val keys = items.map(::photoStableKey)
        catalog = catalog.copy(entries = applySettingsToKeys(catalog.entries, keys, settings, cube))
        persist()
        val active = vm.editorState.value.activePhoto
        if (active != null && photoStableKey(active) in keys) {
            vm.updateSettings { settings }
        }
        lastStatus = "已将「$label」应用到 ${items.size} 张照片"
    }

    fun copyCurrentSettings() {
        if (vm.editorState.value.activePhoto == null) return
        copiedSettings = vm.editorState.value.settings
        lastStatus = "已复制当前调色参数（Ctrl+V 粘贴）"
    }

    fun pasteSettingsToTargets() {
        val s = copiedSettings ?: run { lastStatus = "尚未复制调色参数"; return }
        applySettingsToItems(targetItems(), s, label = "已复制参数")
    }

    fun applyRecipeToActive(recipe: FilmRecipe) {
        val active = vm.editorState.value.activePhoto ?: return
        applySettingsToItems(listOf(active), recipe.settings, recipe.cube, label = recipe.name)
    }

    fun applyRecipeToGroup(recipe: FilmRecipe) {
        val filtered = currentFilteredPhotos(vm.usbPhotos.value)
        if (filtered.isEmpty()) return
        applySettingsToItems(filtered, recipe.settings, recipe.cube, label = "${recipe.name} → ${activeFilter.displayName()}")
    }

    fun applyRecipeToSelected(recipe: FilmRecipe) {
        val targets = targetItems()
        if (targets.isEmpty()) return
        applySettingsToItems(targets, recipe.settings, recipe.cube, label = recipe.name)
    }

    fun requestDelete(items: List<CameraPhotoItem>) {
        if (items.isEmpty()) return
        deleteTargets = items
        showDeleteDialog = true
    }

    fun updateExportPrefs(
        dir: String = catalog.lastExportDir,
        format: String = catalog.exportFormat,
        quality: Int = catalog.jpegQuality,
        keepName: Boolean = catalog.keepFilename,
        groupSub: Boolean = catalog.groupSubFolder,
        skipExist: Boolean = catalog.skipExisting
    ) {
        catalog = catalog.copy(
            lastExportDir = dir,
            exportFormat = format,
            jpegQuality = quality.coerceIn(50, 100),
            keepFilename = keepName,
            groupSubFolder = groupSub,
            skipExisting = skipExist
        )
        persist()
    }
}

@Composable
fun DesktopStudio(
    controller: StudioController,
    chooseOpenFile: () -> Unit,
    chooseOpenFolder: () -> Unit,
    chooseImportLut: () -> Unit,
    chooseDiyFramePng: () -> Unit,
    chooseExportDir: (File, (File) -> Unit) -> Unit,
    mcpConfigJson: String,
    onSwitchLegacyMobile: () -> Unit
) {
    val vm = controller.vm
    val scope = rememberCoroutineScope()
    // Keep LiveCanvasBridge alive for the entire DesktopStudio lifecycle (never killed by immersive mode)
    DisposableEffect(vm) {
        val bridge = LiveCanvasBridge(vm)
        bridge.start()
        onDispose { bridge.stop() }
    }
    val allPhotos by vm.usbPhotos.collectAsState()
    val editorState by vm.editorState.collectAsState()
    val prefs by vm.preferences.collectAsState()
    val recipes by vm.recipes.collectAsState()
    val filmStocks by vm.filmStocks.collectAsState()
    val thumbnails by vm.thumbnails.collectAsState()
    val connState by vm.connectionState.collectAsState()

    val filtered = remember(allPhotos, controller.catalog.entries, controller.activeFilter) {
        controller.currentFilteredPhotos(allPhotos)
    }

    // Restore per-photo saved DevelopSettings when active photo finishes loading (and only once per open)
    LaunchedEffect(editorState.activePhoto?.id, editorState.isLoadingPhoto) {
        val active = editorState.activePhoto ?: return@LaunchedEffect
        if (editorState.isLoadingPhoto) return@LaunchedEffect
        if (controller.restoredForPhotoId == active.id) return@LaunchedEffect
        controller.restoredForPhotoId = active.id
        val saved = controller.entryFor(active).settings
        if (saved != null && saved != editorState.settings) {
            vm.updateSettings { saved }
        }
    }

    // Keep MainViewModel catalog & AI mutations synced with Desktop Studio's single source of truth
    LaunchedEffect(vm, controller) {
        vm.syncExternalCatalogEntries(controller.catalog.entries.mapValues { (_, v) ->
            com.lx3.mfilm.settings.PhotoCatalogEntry(
                rating = v.rating, excluded = v.excluded, group = v.group, note = v.note, settings = v.settings, cube = v.cube
            )
        })
        vm.onCatalogChangedByAi = { updates ->
            javax.swing.SwingUtilities.invokeLater {
                val mut = controller.catalog.entries.toMutableMap()
                for ((k, v) in updates) {
                    val empty = v.rating == 0 && !v.excluded && v.group.isBlank() &&
                        v.note.isBlank() && v.settings == null && v.cube == null
                    if (empty) mut.remove(k) else mut[k] = PhotoCatalogEntry(
                        rating = v.rating, excluded = v.excluded, group = v.group, note = v.note, settings = v.settings, cube = v.cube
                    )
                }
                controller.catalog = controller.catalog.copy(entries = mut)
                controller.persist()
            }
        }
        vm.desktopBatchExportHandler = { targets, includesCollage, _ ->
            javax.swing.SwingUtilities.invokeLater {
                controller.selectedKeys = targets.map(::photoStableKey).toSet()
                controller.showExportDialog = true
                controller.lastStatus = if (includesCollage) {
                    "已选中 ${targets.size} 张待导出（请在导出弹窗确认路径并勾选拼图）"
                } else {
                    "已选中 ${targets.size} 张待导出（请在导出弹窗点击确认导出）"
                }
            }
        }
    }

    // Mirror user catalog edits (rating / exclude / group) into MainViewModel so AI reads live state
    LaunchedEffect(controller.catalog.entries) {
        vm.syncExternalCatalogEntries(controller.catalog.entries.mapValues { (_, v) ->
            com.lx3.mfilm.settings.PhotoCatalogEntry(
                rating = v.rating, excluded = v.excluded, group = v.group, note = v.note, settings = v.settings, cube = v.cube
            )
        })
    }

    // Persist edits back to the active photo's catalog entry whenever user changes sliders
    LaunchedEffect(editorState.activePhoto?.id, editorState.settings) {
        val active = editorState.activePhoto ?: return@LaunchedEffect
        if (controller.restoredForPhotoId == active.id) {
            controller.saveActivePhotoSettings(active, editorState.settings)
        }
    }

    // Auto-select target photo (when opened from single file) or first photo after scanning
    LaunchedEffect(allPhotos, controller.pendingSelectFilePath) {
        if (allPhotos.isEmpty()) return@LaunchedEffect
        val targetPath = controller.pendingSelectFilePath
        if (targetPath != null) {
            val match = allPhotos.firstOrNull {
                it.rawPath?.lowercase() == targetPath || it.jpgPath?.lowercase() == targetPath
            }
            if (match != null) {
                controller.pendingSelectFilePath = null
                controller.selectPhoto(match)
                return@LaunchedEffect
            }
        }
        if (editorState.activePhoto == null) {
            controller.selectPhoto(allPhotos.first())
        }
    }

    // Toast feedback forwarding
    LaunchedEffect(editorState.statusToast) {
        editorState.statusToast?.let {
            controller.lastStatus = it
            vm.clearToast()
        }
    }

    // Precompute counts for left sidebar
    val countAll = remember(allPhotos, controller.catalog.entries) {
        allPhotos.count { !(controller.entryFor(it).excluded) }
    }
    val countUnrated = remember(allPhotos, controller.catalog.entries) {
        allPhotos.count { val e = controller.entryFor(it); !e.excluded && e.rating == 0 }
    }
    val countExcluded = remember(allPhotos, controller.catalog.entries) {
        allPhotos.count { controller.entryFor(it).excluded }
    }
    val starCounts = remember(allPhotos, controller.catalog.entries) {
        (1..4).associateWith { s ->
            allPhotos.count { val e = controller.entryFor(it); !e.excluded && e.rating == s }
        }
    }
    val groupCounts = remember(allPhotos, controller.catalog.entries, controller.catalog.customGroups) {
        controller.catalog.customGroups.associateWith { g ->
            allPhotos.count { val e = controller.entryFor(it); !e.excluded && e.group == g }
        }
    }

    var newGroupDialog by remember { mutableStateOf(false) }
    var newRecipeDialog by remember { mutableStateOf(false) }
    var renameRecipeTarget by remember { mutableStateOf<FilmRecipe?>(null) }
    var moveGroupDialog by remember { mutableStateOf(false) }

    Column(
        Modifier
            .fillMaxSize()
            .background(StudioColors.CanvasBg)
    ) {
        // ==================== TOP STUDIO TOOLBAR ====================
        StudioTopBar(
            controller = controller,
            allPhotosCount = allPhotos.size,
            connState = connState,
            activePhoto = editorState.activePhoto,
            exifSummary = editorState.exifSummary,
            cameraModel = editorState.cameraModelLabel,
            isRaw = editorState.isRawPipeline,
            canUndo = editorState.canUndo,
            canRedo = editorState.canRedo,
            isComparing = editorState.isComparingOriginal,
            onOpenFolder = chooseOpenFolder,
            onOpenFile = chooseOpenFile,
            onRefresh = { vm.scanUsbCamera() },
            onUndo = { vm.undo() },
            onRedo = { vm.redo() },
            onToggleCompare = { vm.setCompareOriginal(!editorState.isComparingOriginal) },
            onExportCurrent = {
                val active = editorState.activePhoto ?: return@StudioTopBar
                controller.selectedKeys = setOf(photoStableKey(active))
                controller.showExportDialog = true
            },
            onOpenBatchExport = { controller.showExportDialog = true },
            onOpenSettings = { controller.showSettingsDialog = true },
            onOpenAiOptimize = { controller.showAiOptimizeDialog = true },
            onOpenAiCommand = { controller.showAiCommandDialog = true },
            onOpenLanRelay = { controller.showLanRelayDialog = true },
            onSwitchLegacy = onSwitchLegacyMobile
        )

        // ==================== 3-ZONE MAIN WORKSPACE ====================
        Row(Modifier.weight(1f).fillMaxWidth()) {
            // LEFT SIDEBAR: Groups, Star Filters & Thumbnail Library
            if (!controller.immersiveMode) {
                StudioLeftSidebar(
                controller = controller,
                allPhotos = allPhotos,
                filtered = filtered,
                thumbnails = thumbnails,
                activePhotoId = editorState.activePhoto?.id,
                countAll = countAll,
                countUnrated = countUnrated,
                countExcluded = countExcluded,
                starCounts = starCounts,
                groupCounts = groupCounts,
                onRequestThumb = { vm.requestThumbnail(it) },
                onNewGroup = { newGroupDialog = true },
                onMoveToGroup = { moveGroupDialog = true },
                onDeleteSelected = { controller.requestDelete(controller.targetItems()) },
                onApplyCurrentToGroup = {
                    if (editorState.activePhoto != null && filtered.isNotEmpty()) {
                        controller.applySettingsToItems(filtered, editorState.settings, label = "当前参数 → ${controller.activeFilter.displayName()}")
                    }
                },
                onExportGroup = {
                    controller.selectedKeys = filtered.map(::photoStableKey).toSet()
                    controller.showExportDialog = true
                },
                modifier = Modifier
                    .width(296.dp)
                    .fillMaxHeight()
                    .background(StudioColors.PanelBg)
            )

            Box(Modifier.width(1.dp).fillMaxHeight().background(StudioColors.Border))
            }

            // CENTER CANVAS: Edit View or Library Grid View
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .background(StudioColors.CanvasBg)
            ) {
                if (controller.viewMode == StudioViewMode.GRID || allPhotos.isEmpty()) {
                    StudioGridView(
                        controller = controller,
                        allPhotos = allPhotos,
                        filtered = filtered,
                        thumbnails = thumbnails,
                        activePhotoId = editorState.activePhoto?.id,
                        onOpenFolder = chooseOpenFolder,
                        onOpenFile = chooseOpenFile,
                        onRequestThumb = { vm.requestThumbnail(it) },
                        onOpenInEditor = { item ->
                            controller.selectPhoto(item)
                            controller.viewMode = StudioViewMode.EDIT
                        }
                    )
                } else {
                    StudioEditCanvas(
                        controller = controller,
                        editorState = editorState,
                        filtered = filtered,
                        thumbnails = thumbnails,
                        filmStocks = filmStocks,
                        onRequestThumb = { vm.requestThumbnail(it) },
                        onPrev = { controller.stepInFiltered(-1) },
                        onNext = { controller.stepInFiltered(1) },
                        onCompare = { vm.setCompareOriginal(it) },
                        onDeleteCurrent = { controller.requestDelete(controller.targetItems()) }
                    )
                }

                // Bottom-floating export progress banner
                val progText = controller.exportProgressText
                if (progText != null) {
                    Row(
                        Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = 12.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(StudioColors.PanelAlt.copy(alpha = 0.96f))
                            .border(1.dp, StudioColors.Accent.copy(alpha = 0.5f), RoundedCornerShape(8.dp))
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        CircularProgressIndicator(
                            progress = { controller.exportProgressFrac.coerceIn(0f, 1f) },
                            color = StudioColors.Accent,
                            strokeWidth = 2.5.dp,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(progText, color = StudioColors.TextPrimary, fontSize = 12.sp)
                        TextButton(
                            onClick = { controller.exportJob?.cancel() },
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)
                        ) { Text("取消", color = StudioColors.Danger, fontSize = 11.5.sp) }
                    }
                }
            }

            Box(Modifier.width(1.dp).fillMaxHeight().background(StudioColors.Border))

            // RIGHT INSPECTOR: Adjust / Film / Recipes / Frame + Sticky Export Footer
            if (!controller.immersiveMode) {
                StudioRightInspector(
                controller = controller,
                editorState = editorState,
                filmStocks = filmStocks,
                recipes = recipes,
                prefs = prefs,
                filteredCount = filtered.size,
                selectedCount = controller.targetItems().size,
                onUpdateSettings = { vm.updateSettings(it) },
                onSelectFilm = { vm.selectFilm(it) },
                onResetPhoto = { vm.resetAdjustments() },
                onImportLut = chooseImportLut,
                onImportDiyFrame = chooseDiyFramePng,
                onToggleFavFilm = { vm.toggleFavoriteFilm(it) },
                onNewRecipe = { newRecipeDialog = true },
                onRenameRecipe = { renameRecipeTarget = it },
                onDeleteRecipe = { vm.deleteRecipe(it.id) },
                onSyncToSelected = {
                    val targets = controller.targetItems()
                    if (targets.isNotEmpty()) controller.applySettingsToItems(targets, editorState.settings, label = "当前参数")
                },
                onSyncToGroup = {
                    if (filtered.isNotEmpty()) controller.applySettingsToItems(filtered, editorState.settings, label = "当前参数 → ${controller.activeFilter.displayName()}")
                },
                onExportCurrent = {
                    val active = editorState.activePhoto ?: return@StudioRightInspector
                    controller.selectedKeys = setOf(photoStableKey(active))
                    controller.showExportDialog = true
                },
                onExportBatch = { controller.showExportDialog = true },
                modifier = Modifier
                    .width(336.dp)
                    .fillMaxHeight()
                    .background(StudioColors.PanelBg)
            )
            }
        }

        // ==================== COMPACT STATUS BAR ====================
        Row(
            Modifier
                .fillMaxWidth()
                .height(24.dp)
                .background(StudioColors.PanelAlt)
                .border(0.5.dp, StudioColors.Border)
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                controller.lastStatus ?: "就绪 · 1-4 标星 · ←/→ 切图 · [ / ] 切胶片 · X 待删 · \\ 对比 · Tab 沉浸 · G 网格 · Ctrl+S 导出",
                color = StudioColors.TextSecondary,
                fontSize = 10.5.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Text(
                "快捷键表",
                color = StudioColors.Accent,
                fontSize = 10.5.sp,
                modifier = Modifier
                    .clip(RoundedCornerShape(3.dp))
                    .clickable { controller.showShortcutsDialog = true }
                    .padding(horizontal = 6.dp)
            )
            Spacer(Modifier.width(8.dp))
            Text(
                "当前分组：${controller.activeFilter.displayName()} (${filtered.size})  ·  已选：${controller.selectedKeys.size}",
                color = StudioColors.TextMuted,
                fontSize = 10.5.sp
            )
        }
    }

    // ==================== DIALOGS ====================
    LaunchedEffect(controller.pendingOpenFolder) {
        if (controller.pendingOpenFolder) {
            controller.pendingOpenFolder = false
            chooseOpenFolder()
        }
    }

    LaunchedEffect(newGroupDialog, newRecipeDialog, renameRecipeTarget, moveGroupDialog, controller.showShortcutsDialog) {
        controller.textInputActive = newGroupDialog || newRecipeDialog || renameRecipeTarget != null || moveGroupDialog || controller.showShortcutsDialog
    }

    if (newGroupDialog) {
        SimpleTextDialog(
            title = "新建分组",
            placeholder = "例如：砂岩平光 / 廊下逆光 / 精选",
            confirmText = "创建",
            onDismiss = { newGroupDialog = false },
            onConfirm = { controller.addCustomGroup(it); newGroupDialog = false }
        )
    }

    if (newRecipeDialog) {
        SimpleTextDialog(
            title = "保存当前调色为配方",
            placeholder = "例如：富士CC_户外清透",
            confirmText = "保存配方",
            onDismiss = { newRecipeDialog = false },
            onConfirm = { name ->
                scope.launch {
                    val err = vm.saveRecipe(name)
                    controller.lastStatus = err ?: "配方「$name」已保存（与桌面 MCP 实时共享）"
                }
                newRecipeDialog = false
            }
        )
    }

    renameRecipeTarget?.let { target ->
        SimpleTextDialog(
            title = "重命名配方",
            initialValue = target.name,
            placeholder = "输入新配方名",
            confirmText = "确定",
            onDismiss = { renameRecipeTarget = null },
            onConfirm = { name ->
                scope.launch {
                    val err = vm.renameRecipe(target.id, name)
                    controller.lastStatus = err ?: "配方已重命名为「$name」"
                }
                renameRecipeTarget = null
            }
        )
    }

    if (moveGroupDialog) {
        val targets = controller.targetItems()
        var customName by remember { mutableStateOf("") }
        Dialog(onDismissRequest = { moveGroupDialog = false }) {
            Column(
                Modifier
                    .width(340.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(StudioColors.PanelAlt)
                    .border(1.dp, StudioColors.BorderStrong, RoundedCornerShape(10.dp))
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("将 ${targets.size} 张照片移至分组", color = StudioColors.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    StudioPillButton("（无分组 / 清除）", false, Modifier.fillMaxWidth()) {
                        controller.assignGroup(targets, "")
                        moveGroupDialog = false
                    }
                    controller.catalog.customGroups.forEach { g ->
                        StudioPillButton(g, false, Modifier.fillMaxWidth()) {
                            controller.assignGroup(targets, g)
                            moveGroupDialog = false
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    StudioTextField(customName, { customName = it }, "新建并移入...", Modifier.weight(1f))
                    Button(
                        onClick = {
                            if (customName.isNotBlank()) {
                                controller.assignGroup(targets, customName.trim())
                                moveGroupDialog = false
                            }
                        },
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                    ) { Text("确定", fontSize = 11.5.sp) }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = { moveGroupDialog = false }) { Text("取消", color = StudioColors.TextSecondary) }
                }
            }
        }
    }

    if (controller.showDeleteDialog) {
        val targets = controller.deleteTargets
        val anyDcim = targets.any {
            val p = it.rawPath ?: it.jpgPath ?: ""
            p.contains("\\DCIM\\", ignoreCase = true) || p.contains("/DCIM/", ignoreCase = true)
        }
        Dialog(onDismissRequest = { controller.showDeleteDialog = false }) {
            Column(
                Modifier
                    .width(400.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(StudioColors.PanelAlt)
                    .border(1.dp, StudioColors.BorderStrong, RoundedCornerShape(10.dp))
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.DeleteOutline, null, tint = StudioColors.Danger, modifier = Modifier.size(20.dp))
                    Text("删除 / 排除 ${targets.size} 张照片", color = StudioColors.TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                }
                Text(
                    "推荐先「仅移入待删分组」，不触碰磁盘原片，可随时按 U 恢复；如需彻底移除，可将本地文件移入 Windows 回收站。",
                    color = StudioColors.TextSecondary, fontSize = 12.sp, lineHeight = 17.sp
                )
                if (anyDcim) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(6.dp))
                            .background(StudioColors.DangerSoft)
                            .padding(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = controller.allowDcimDelete,
                            onCheckedChange = { controller.allowDcimDelete = it }
                        )
                        Text("检测到路径含 DCIM（相机卡），确认允许移入回收站", color = Color(0xFFFCA5A5), fontSize = 11.5.sp)
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { controller.showDeleteDialog = false }) {
                        Text("取消", color = StudioColors.TextSecondary)
                    }
                    Spacer(Modifier.width(6.dp))
                    OutlinedButton(onClick = {
                        controller.setExcluded(targets, true)
                        controller.selectedKeys = emptySet()
                        controller.showDeleteDialog = false
                    }) { Text("仅标待删", fontSize = 12.sp) }
                    Spacer(Modifier.width(6.dp))
                    Button(
                        colors = ButtonDefaults.buttonColors(containerColor = StudioColors.Danger, contentColor = Color.White),
                        onClick = {
                            val res = movePhotosToTrash(targets, allowDcim = controller.allowDcimDelete)
                            controller.lastStatus = res.message
                            controller.showDeleteDialog = false
                            controller.allowDcimDelete = false
                            if (res.trashed > 0) {
                                controller.selectedKeys = emptySet()
                                vm.scanUsbCamera()
                            } else if (res.excludedOnly > 0) {
                                controller.setExcluded(targets, true)
                            }
                        }
                    ) { Text("移入回收站", fontSize = 12.sp) }
                }
            }
        }
    }

    if (controller.showExportDialog) {
        val selectedTargets = controller.targetItems()
        val exportScopeInit = if (controller.selectedKeys.size > 1) 0 else if (selectedTargets.size == 1) 0 else 1
        var scopeMode by remember { mutableStateOf(exportScopeInit) } // 0=所选, 1=当前分组, 2=全部(排除待删)
        var outDir by remember { mutableStateOf(controller.catalog.lastExportDir) }
        var fmtPng by remember { mutableStateOf(controller.catalog.exportFormat == "PNG") }
        var quality by remember { mutableStateOf(controller.catalog.jpegQuality) }
        var keepName by remember { mutableStateOf(controller.catalog.keepFilename) }
        var groupSub by remember { mutableStateOf(controller.catalog.groupSubFolder) }
        var skipExist by remember { mutableStateOf(controller.catalog.skipExisting) }

        val exportItems = when (scopeMode) {
            0 -> selectedTargets
            1 -> filtered
            else -> allPhotos.filter { !controller.entryFor(it).excluded }
        }

        Dialog(onDismissRequest = { controller.showExportDialog = false }) {
            Column(
                Modifier
                    .width(460.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(StudioColors.PanelAlt)
                    .border(1.dp, StudioColors.BorderStrong, RoundedCornerShape(10.dp))
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("批量导出成片", color = StudioColors.TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)

                // Scope selector
                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text("导出范围", color = StudioColors.TextSecondary, fontSize = 11.5.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        StudioPillButton("所选 (${selectedTargets.size})", scopeMode == 0, Modifier.weight(1f)) { scopeMode = 0 }
                        StudioPillButton("当前组 (${filtered.size})", scopeMode == 1, Modifier.weight(1f)) { scopeMode = 1 }
                        StudioPillButton("全部有效 ($countAll)", scopeMode == 2, Modifier.weight(1f)) { scopeMode = 2 }
                    }
                }

                // Output folder
                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text("输出目录", color = StudioColors.TextSecondary, fontSize = 11.5.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        StudioTextField(outDir, { outDir = it }, "选择输出文件夹", Modifier.weight(1f))
                        OutlinedButton(
                            onClick = { chooseExportDir(File(outDir)) { chosen -> outDir = chosen.absolutePath } },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                        ) { Text("浏览...", fontSize = 11.5.sp) }
                    }
                }

                // Format
                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text("输出格式", color = StudioColors.TextSecondary, fontSize = 11.5.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        StudioPillButton("PNG 无损 (24-bit)", fmtPng, Modifier.weight(1f)) { fmtPng = true }
                        StudioPillButton("JPEG (保留 EXIF)", !fmtPng, Modifier.weight(1f)) { fmtPng = false }
                    }
                    if (!fmtPng) {
                        StudioSliderRow(
                            "JPEG 质量", quality.toFloat(), 60f..100f, defaultValue = 95f,
                            formatValue = { "${it.roundToInt()}%" }
                        ) { quality = it.roundToInt() }
                    }
                }

                // Options
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { keepName = !keepName }) {
                        Checkbox(checked = keepName, onCheckedChange = { keepName = it })
                        Text("保留原文件名（不加时间戳）", color = StudioColors.TextPrimary, fontSize = 12.sp)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { groupSub = !groupSub }) {
                        Checkbox(checked = groupSub, onCheckedChange = { groupSub = it })
                        Text("按分组 / 星级自动创建子文件夹", color = StudioColors.TextPrimary, fontSize = 12.sp)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { skipExist = !skipExist }) {
                        Checkbox(checked = skipExist, onCheckedChange = { skipExist = it })
                        Text("跳过已存在的同名文件（断点续导）", color = StudioColors.TextPrimary, fontSize = 12.sp)
                    }
                }

                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { controller.showExportDialog = false }) { Text("取消", color = StudioColors.TextSecondary) }
                    Spacer(Modifier.width(8.dp))
                    Button(
                        enabled = exportItems.isNotEmpty() && outDir.isNotBlank(),
                        onClick = {
                            val chosenFormat = if (fmtPng) ExportFormat.PNG else ExportFormat.JPEG
                            controller.updateExportPrefs(outDir, chosenFormat.name, quality, keepName, groupSub, skipExist)
                            controller.showExportDialog = false
                            val opts = BatchExportOptions(
                                outputDir = File(outDir),
                                format = chosenFormat,
                                jpegQuality = quality,
                                keepFilename = keepName,
                                groupSubFolder = groupSub,
                                skipExisting = skipExist,
                                writeFilmTag = prefs.writeFilmTag,
                                exportExif = prefs.exportExif
                            )
                            controller.exportJob?.cancel()
                            controller.exportJob = scope.launch {
                                val res = runStudioBatchExport(
                                    items = exportItems,
                                    entries = controller.catalog.entries,
                                    defaultSettings = editorState.settings,
                                    filmStocks = filmStocks,
                                    preferRaw = prefs.preferRaw,
                                    dateStampFormat = prefs.dateStampFormat,
                                    options = opts,
                                    resolveFile = { item, pRaw -> vm.usbManager.materializePhotoFile(item, pRaw) },
                                    onProgress = { i, n, name ->
                                        controller.exportProgressFrac = i.toFloat() / maxOf(1, n)
                                        controller.exportProgressText = "正在导出 $i/$n · $name"
                                    }
                                )
                                controller.exportProgressText = null
                                controller.lastStatus = if (res.cancelled) {
                                    "已取消导出，完成 ${res.ok}/${res.total} 张"
                                } else {
                                    "导出完成：成功 ${res.ok}，跳过 ${res.skipped}，失败 ${res.failed} → ${res.outputDir.absolutePath}"
                                }
                            }
                        }
                    ) { Text("开始导出 (${exportItems.size} 张)", fontSize = 12.sp) }
                }
            }
        }
    }

    if (controller.showShortcutsDialog) {
        Dialog(onDismissRequest = { controller.showShortcutsDialog = false }) {
            Column(
                Modifier
                    .width(450.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(StudioColors.PanelAlt)
                    .border(1.dp, StudioColors.BorderStrong, RoundedCornerShape(10.dp))
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("桌面快捷键速查", color = StudioColors.TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                val shortcuts = listOf(
                    "1–4 / 小键盘 1–4" to "标 1–4 星（再按同键清除）",
                    "Shift + 1–4" to "标星并自动跳到下一张",
                    "0 / 小键盘 0" to "清除当前星标",
                    "X / U / P" to "标待删 / 恢复取消排除",
                    "← ↑ / → ↓" to "上一张 / 下一张照片",
                    "Home / End" to "跳到首张 / 末张",
                    "[ / ]" to "切换上一卷 / 下一卷胶片",
                    "Shift + [ / ]" to "仅在收藏胶片中循环切换",
                    "Q" to "展开 / 关闭右上角胶片快选面板",
                    "PageUp / PageDown" to "快跳 ±10 张",
                    "Space (按住) / \\" to "临时 / 切换原图对比",
                    "G / Enter" to "切换编辑视图 ↔ 图库网格",
                    "Tab / F" to "沉浸预览（隐藏左右栏）",
                    "滚轮 / Ctrl + + - 0" to "画布缩放 / 适应 100%",
                    "Ctrl+点击 / Shift+点击" to "多选 / 连选缩略图",
                    "右键照片" to "快捷菜单 / 资源管理器定位",
                    "Ctrl+C / Ctrl+V" to "复制 / 粘贴调色参数",
                    "R / Ctrl+Z / Ctrl+Y" to "重置当前图 / 撤销 / 重做",
                    "Ctrl+O / Ctrl+S / Ctrl+E" to "打开文件夹 / 导出 / 批量导出",
                    "Delete / F5" to "删除确认（回收站） / 刷新"
                )
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    shortcuts.forEach { (k, desc) ->
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                k,
                                color = StudioColors.Accent,
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace,
                                modifier = Modifier.width(172.dp)
                            )
                            Text(desc, color = StudioColors.TextSecondary, fontSize = 11.5.sp)
                        }
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    Button(onClick = { controller.showShortcutsDialog = false }) { Text("知道了", fontSize = 12.sp) }
                }
            }
        }
    }

    if (controller.showSettingsDialog) {
        Dialog(onDismissRequest = { controller.showSettingsDialog = false }) {
            Column(
                Modifier
                    .width(460.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(StudioColors.PanelAlt)
                    .border(1.dp, StudioColors.BorderStrong, RoundedCornerShape(10.dp))
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("偏好设置与 AI MCP 接口", color = StudioColors.TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                Row(
                    Modifier.fillMaxWidth().clickable { vm.updatePreferences { it.copy(preferRaw = !it.preferRaw) } },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("RAW+JPG 共存时优先使用 RAW 解码", color = StudioColors.TextPrimary, fontSize = 12.sp)
                    Switch(checked = prefs.preferRaw, onCheckedChange = { v -> vm.updatePreferences { it.copy(preferRaw = v) } })
                }
                Row(
                    Modifier.fillMaxWidth().clickable { vm.updatePreferences { it.copy(writeFilmTag = !it.writeFilmTag) } },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("写入胶片信息标记", color = StudioColors.TextPrimary, fontSize = 12.sp)
                    Switch(checked = prefs.writeFilmTag, onCheckedChange = { v -> vm.updatePreferences { it.copy(writeFilmTag = v) } })
                }
                HorizontalDivider(color = StudioColors.Border)
                DesktopAiConfigSection(vm) { controller.textInputActive = it }
                HorizontalDivider(color = StudioColors.Border)
                Text("MCP 客户端配置 JSON（与配方库实时共享）", color = StudioColors.TextSecondary, fontSize = 11.5.sp)
                Box(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(6.dp))
                        .background(StudioColors.CanvasBg)
                        .border(1.dp, StudioColors.Border, RoundedCornerShape(6.dp))
                        .padding(10.dp)
                ) {
                    Text(mcpConfigJson, color = StudioColors.TextSecondary, fontSize = 10.5.sp)
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    OutlinedButton(onClick = {
                        Toolkit.getDefaultToolkit().systemClipboard.setContents(StringSelection(mcpConfigJson), null)
                        controller.lastStatus = "已复制 MCP 配置 JSON"
                    }) { Text("复制配置", fontSize = 11.5.sp) }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = { controller.showSettingsDialog = false; onSwitchLegacyMobile() }) {
                            Text("切换旧版界面（含视频）", color = StudioColors.TextSecondary, fontSize = 11.5.sp)
                        }
                        Button(onClick = { controller.showSettingsDialog = false }) { Text("完成", fontSize = 12.sp) }
                    }
                }
            }
        }
    }

    if (controller.showAiOptimizeDialog) {
        DesktopAiOptimizeDialog(
            vm = vm,
            filmStocks = filmStocks,
            onOpenSettings = { controller.showSettingsDialog = true },
            onApplied = { controller.lastStatus = it },
            onDismiss = { controller.showAiOptimizeDialog = false }
        )
    }

    if (controller.showAiCommandDialog) {
        val target = if (controller.selectedKeys.size > 1) {
            allPhotos.filter { photoStableKey(it) in controller.selectedKeys }
        } else filtered
        DesktopAiCommandDialog(
            vm = vm,
            controller = controller,
            targetPhotos = target,
            onOpenSettings = { controller.showSettingsDialog = true },
            onDismiss = { controller.showAiCommandDialog = false }
        )
    }

    if (controller.showLanRelayDialog) {
        var receivedList by remember { mutableStateOf(listOf<String>()) }
        val relayServer = remember {
            LanRelayServer { rec ->
                javax.swing.SwingUtilities.invokeLater {
                    val k = rec.file.absolutePath.lowercase()
                    if (rec.rating > 0 || rec.group.isNotBlank() || rec.settings != null) {
                        val mut = controller.catalog.entries.toMutableMap()
                        val prev = mut[k] ?: PhotoCatalogEntry()
                        mut[k] = prev.copy(
                            rating = if (rec.rating > 0) rec.rating else prev.rating,
                            group = rec.group.ifBlank { prev.group },
                            settings = rec.settings ?: prev.settings
                        )
                        controller.catalog = controller.catalog.copy(entries = mut)
                        controller.persist()
                    }
                    receivedList = (receivedList + rec.file.name).takeLast(12)
                    controller.lastStatus = "局域网已收到：${rec.file.name}"
                }
            }
        }
        var shareUrl by remember { mutableStateOf<String?>(null) }
        var startErr by remember { mutableStateOf<String?>(null) }
        DisposableEffect(Unit) {
            val res = relayServer.start()
            res.onSuccess { shareUrl = it }.onFailure { startErr = it.message }
            onDispose { relayServer.stop() }
        }
        val qrMatrix = remember(shareUrl) { shareUrl?.let { com.lx3.mfilm.ai.QrCodeMatrix.encode(it, quietZone = 2) } }

        Dialog(onDismissRequest = { controller.showLanRelayDialog = false }) {
            Column(
                Modifier
                    .width(440.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(StudioColors.PanelAlt)
                    .border(1.dp, StudioColors.BorderStrong, RoundedCornerShape(10.dp))
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("局域网暗房接力（手机 ↔ 电脑免云盘直传）", color = StudioColors.TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    "手机与电脑连入同一 Wi-Fi：可用手机版 CCD-Film「传给电脑」填入下方地址与 PIN（同步传原片 + 星标 + 配方），也可用手机相机直接扫码网页传图。",
                    color = StudioColors.TextSecondary, fontSize = 11.5.sp, lineHeight = 16.sp
                )
                if (startErr != null) {
                    Text("启动服务失败：$startErr", color = StudioColors.Danger, fontSize = 12.sp)
                } else if (shareUrl != null && qrMatrix != null) {
                    Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier
                                .size(148.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(Color.White)
                                .padding(8.dp)
                        ) {
                            Canvas(Modifier.fillMaxSize()) {
                                val cell = minOf(size.width, size.height) / qrMatrix.size
                                for (y in 0 until qrMatrix.size) {
                                    for (x in 0 until qrMatrix.size) {
                                        if (qrMatrix.modules[y * qrMatrix.size + x]) {
                                            drawRect(
                                                Color.Black,
                                                topLeft = androidx.compose.ui.geometry.Offset(x * cell, y * cell),
                                                size = androidx.compose.ui.geometry.Size(cell + 0.5f, cell + 0.5f)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("局域网地址", color = StudioColors.TextMuted, fontSize = 10.5.sp)
                            Text("${relayServer.lanIp}:${relayServer.port}", color = StudioColors.Accent, fontSize = 14.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
                            Text("6 位会话 PIN 码", color = StudioColors.TextMuted, fontSize = 10.5.sp)
                            Text(relayServer.pin, color = StudioColors.TextPrimary, fontSize = 18.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
                            OutlinedButton(
                                onClick = {
                                    Toolkit.getDefaultToolkit().systemClipboard.setContents(StringSelection(shareUrl!!), null)
                                    controller.lastStatus = "已复制局域网接力链接"
                                },
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                            ) { Text("复制完整链接", fontSize = 11.sp) }
                        }
                    }
                    Text(
                        if (receivedList.isEmpty()) "等待手机传输…（接收目录：${relayServer.receiveDir.name}）"
                        else "本次已接收 ${receivedList.size} 张：${receivedList.takeLast(3).joinToString("、")}",
                        color = if (receivedList.isEmpty()) StudioColors.TextMuted else StudioColors.Accent,
                        fontSize = 11.sp
                    )
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    OutlinedButton(
                        enabled = relayServer.receiveDir.isDirectory,
                        onClick = {
                            vm.openSafCameraFolder(Uri(relayServer.receiveDir.absolutePath))
                            controller.showLanRelayDialog = false
                            controller.lastStatus = "已载入局域网接收目录"
                        }
                    ) { Text("在工作台打开接收目录", fontSize = 11.5.sp) }
                    Button(onClick = { controller.showLanRelayDialog = false }) { Text("停止并关闭", fontSize = 12.sp) }
                }
            }
        }
    }
}

@Composable
private fun StudioTopBar(
    controller: StudioController,
    allPhotosCount: Int,
    connState: CameraConnectionState,
    activePhoto: CameraPhotoItem?,
    exifSummary: String,
    cameraModel: String,
    isRaw: Boolean,
    canUndo: Boolean,
    canRedo: Boolean,
    isComparing: Boolean,
    onOpenFolder: () -> Unit,
    onOpenFile: () -> Unit,
    onRefresh: () -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onToggleCompare: () -> Unit,
    onExportCurrent: () -> Unit,
    onOpenBatchExport: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenAiOptimize: () -> Unit,
    onOpenAiCommand: () -> Unit,
    onOpenLanRelay: () -> Unit,
    onSwitchLegacy: () -> Unit
) {
    Row(
        Modifier
            .fillMaxWidth()
            .height(44.dp)
            .background(StudioColors.PanelAlt)
            .border(0.5.dp, StudioColors.Border)
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Brand wordmark matching original CCD-Film Leica red dot + warm ivory typography
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                Modifier
                    .height(26.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(StudioColors.CanvasBg)
                    .border(0.75.dp, StudioColors.BorderStrong, RoundedCornerShape(6.dp))
                    .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box(Modifier.size(7.dp).clip(CircleShape).background(StudioColors.Danger))
                Text(
                    "CCD-FILM",
                    color = StudioColors.TextPrimary,
                    fontSize = 12.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.8.sp
                )
                Text(
                    "STUDIO",
                    color = StudioColors.Accent,
                    fontSize = 9.5.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(3.dp))
                        .background(StudioColors.AccentDim)
                        .padding(horizontal = 4.dp, vertical = 1.dp)
                )
            }
            Spacer(Modifier.width(4.dp))
            StudioToolbarButton(Icons.Outlined.FolderOpen, "打开文件夹", onClick = onOpenFolder)
            StudioToolbarButton(Icons.Outlined.Image, "导入单图", onClick = onOpenFile)
            StudioToolbarButton(Icons.Rounded.Refresh, null, onClick = onRefresh)
        }

        Spacer(Modifier.weight(1f))

        // Center View switcher & active photo summary
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(StudioColors.CanvasBg)
                    .border(1.dp, StudioColors.Border, RoundedCornerShape(6.dp))
                    .padding(2.dp)
            ) {
                StudioPillButton("编辑视图", controller.viewMode == StudioViewMode.EDIT) { controller.viewMode = StudioViewMode.EDIT }
                Spacer(Modifier.width(2.dp))
                StudioPillButton("图库网格 (G)", controller.viewMode == StudioViewMode.GRID) { controller.viewMode = StudioViewMode.GRID }
            }
            if (activePhoto != null) {
                Text(
                    activePhoto.baseName,
                    color = StudioColors.TextPrimary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1
                )
                if (isRaw) {
                    Text(
                        activePhoto.badgeText,
                        color = StudioColors.StarGold,
                        fontSize = 10.sp,
                        modifier = Modifier
                            .clip(RoundedCornerShape(3.dp))
                            .background(StudioColors.StarGold.copy(alpha = 0.16f))
                            .padding(horizontal = 4.dp, vertical = 1.dp)
                    )
                }
                if (exifSummary.isNotBlank()) {
                    Text(
                        listOf(cameraModel, exifSummary).filter { it.isNotBlank() }.joinToString(" · "),
                        color = StudioColors.TextMuted,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            } else {
                val msg = when (connState) {
                    is CameraConnectionState.ConnectedMsc -> "${connState.deviceName} · ${allPhotosCount} 张"
                    is CameraConnectionState.Connecting -> "正在扫描..."
                    else -> "拖入文件夹或点击左上角「打开文件夹」"
                }
                Text(msg, color = StudioColors.TextMuted, fontSize = 11.5.sp)
            }
        }

        Spacer(Modifier.weight(1f))

        // Right toolbar actions
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            StudioToolbarButton(Icons.AutoMirrored.Rounded.Undo, null, enabled = canUndo, onClick = onUndo)
            StudioToolbarButton(Icons.AutoMirrored.Rounded.Redo, null, enabled = canRedo, onClick = onRedo)
            StudioToolbarButton(Icons.Rounded.Compare, "对比", active = isComparing, enabled = activePhoto != null, onClick = onToggleCompare)
            if (activePhoto != null) StudioPillButton("AI 优化", false, onClick = onOpenAiOptimize)
            if (allPhotosCount > 0) StudioPillButton("一句话", false, onClick = onOpenAiCommand)
            StudioPillButton("局域网接力", false, onClick = onOpenLanRelay)
            StudioToolbarButton(Icons.Outlined.VideoLibrary, "实况/视频", onClick = onSwitchLegacy)
            StudioToolbarButton(Icons.Outlined.Settings, null, onClick = onOpenSettings)
            Spacer(Modifier.width(4.dp))
            Button(
                onClick = onOpenBatchExport,
                enabled = allPhotosCount > 0,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                modifier = Modifier.height(28.dp),
                shape = RoundedCornerShape(6.dp)
            ) {
                Icon(Icons.Rounded.FileDownload, null, modifier = Modifier.size(14.dp))
                Spacer(Modifier.width(4.dp))
                Text("批量导出", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun StudioLeftSidebar(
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
private fun StudioEditCanvas(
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
        controller.textInputActive = showNoteDialog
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
private fun StudioGridView(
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

@Composable
private fun StudioRightInspector(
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
                    onTextInputFocusChanged = { controller.textInputActive = it },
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

                        // Primary Sub-Option Toggle: [ 胶片 32 ] | [ CCD 10 ]
                        val isCcdMode = filmCat == FilmCategory.CCD
                        var ccdBrand by remember { mutableStateOf("ALL") }
                        val filmOnlyCats = remember { FilmCategory.entries.filter { it != FilmCategory.CCD } }
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxWidth()) {
                            StudioPillButton("胶片模拟 (32)", !isCcdMode, Modifier.weight(1f)) {
                                filmCat = FilmCategory.ALL
                                if (curFilm?.isCcd == true) filmStocks.firstOrNull { !it.isCcd }?.let { onSelectFilm(it.index) }
                            }
                            StudioPillButton("CCD 数码模拟 (11)", isCcdMode, Modifier.weight(1f)) {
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

@Composable
private fun SimpleTextDialog(
    title: String,
    initialValue: String = "",
    placeholder: String,
    confirmText: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var text by remember { mutableStateOf(initialValue) }
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focusRequester.requestFocus() } }
    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .width(340.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(StudioColors.PanelAlt)
                .border(1.dp, StudioColors.BorderStrong, RoundedCornerShape(10.dp))
                .onPreviewKeyEvent { ev ->
                    if (ev.type == KeyEventType.KeyDown && ev.key == Key.Enter && text.isNotBlank()) {
                        onConfirm(text.trim()); true
                    } else if (ev.type == KeyEventType.KeyDown && ev.key == Key.Escape) {
                        onDismiss(); true
                    } else false
                }
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(title, color = StudioColors.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            StudioTextField(text, { text = it }, placeholder, Modifier.fillMaxWidth().focusRequester(focusRequester))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = onDismiss) { Text("取消", color = StudioColors.TextSecondary) }
                Spacer(Modifier.width(6.dp))
                Button(enabled = text.isNotBlank(), onClick = { onConfirm(text.trim()) }) {
                    Text(confirmText, fontSize = 12.sp)
                }
            }
        }
    }
}
