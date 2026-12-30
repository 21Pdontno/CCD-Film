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
    private var activeTextInputSources by mutableStateOf<Set<String>>(emptySet())
    val textInputActive: Boolean get() = activeTextInputSources.isNotEmpty()
    fun setTextInputActive(source: String, active: Boolean) {
        activeTextInputSources = if (active) activeTextInputSources + source else activeTextInputSources - source
    }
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
            vm.restoreSettingsWithoutUndo(saved)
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

            // CENTER CANVAS + DRAG-RESIZABLE RIGHT INSPECTOR (Compose Multiplatform HorizontalSplitPane)
            val renderCenterCanvas: @Composable () -> Unit = {
                Box(
                    Modifier
                        .fillMaxSize()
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
            }

            if (controller.immersiveMode) {
                Box(Modifier.weight(1f).fillMaxHeight()) { renderCenterCanvas() }
            } else {
                @OptIn(ExperimentalSplitPaneApi::class)
                val splitState = rememberSplitPaneState(initialPositionPercentage = 0.71f)
                @OptIn(ExperimentalSplitPaneApi::class)
                HorizontalSplitPane(
                    splitPaneState = splitState,
                    modifier = Modifier.weight(1f).fillMaxHeight()
                ) {
                    first(minSize = 440.dp) {
                        renderCenterCanvas()
                    }
                    second(minSize = 308.dp) {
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
                                .fillMaxSize()
                                .background(StudioColors.PanelBg)
                        )
                    }
                    splitter {
                        visiblePart {
                            Box(Modifier.width(1.dp).fillMaxHeight().background(StudioColors.Border))
                        }
                        handle {
                            Box(
                                Modifier
                                    .markAsHandle()
                                    .width(7.dp)
                                    .fillMaxHeight()
                                    .pointerHoverIcon(PointerIcon(java.awt.Cursor(java.awt.Cursor.E_RESIZE_CURSOR)))
                            )
                        }
                    }
                }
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
        controller.setTextInputActive("dialogs", newGroupDialog || newRecipeDialog || renameRecipeTarget != null || moveGroupDialog || controller.showShortcutsDialog)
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
                DesktopAiConfigSection(vm) { controller.setTextInputActive("ai_cfg", it) }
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
internal fun SimpleTextDialog(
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
