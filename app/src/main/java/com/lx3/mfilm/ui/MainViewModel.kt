package com.lx3.mfilm.ui

import com.lx3.mfilm.platform.*
import androidx.compose.ui.graphics.Color
import com.lx3.mfilm.export.ExifExporter
import com.lx3.mfilm.export.FrameMetadata
import com.lx3.mfilm.export.FrameRenderer
import com.lx3.mfilm.model.ALL_RAW_EXTS
import com.lx3.mfilm.model.AppPreferences
import com.lx3.mfilm.model.BuiltinFilmStocks
import com.lx3.mfilm.model.CameraConnectionState
import com.lx3.mfilm.model.CameraPhotoItem
import com.lx3.mfilm.model.DevelopSettings
import com.lx3.mfilm.model.DiyFrameConfig
import com.lx3.mfilm.model.FilmCategory
import com.lx3.mfilm.model.FilmFrameStyle
import com.lx3.mfilm.model.FilmStock
import com.lx3.mfilm.model.MainTab
import com.lx3.mfilm.model.PhotoSourceType
import com.lx3.mfilm.model.PrintPaperProfile
import com.lx3.mfilm.nativebridge.NativeFilmEngine
import com.lx3.mfilm.ai.AiBatchPlan
import com.lx3.mfilm.ai.AiConfig
import com.lx3.mfilm.ai.AiConfigStore
import com.lx3.mfilm.ai.AiDarkroomClient
import com.lx3.mfilm.ai.AiOptimizePlan
import com.lx3.mfilm.ai.AiOptimizeResult
import com.lx3.mfilm.ai.BatchPlanPreview
import com.lx3.mfilm.ai.BurstPicker
import com.lx3.mfilm.ai.CameraRescueProfiles
import com.lx3.mfilm.ai.PhotoAnalyzer
import com.lx3.mfilm.ai.PhotoMetrics
import com.lx3.mfilm.export.ContactSheetItem
import com.lx3.mfilm.export.DarkroomPrintLab
import com.lx3.mfilm.settings.AppSettingsRepository
import com.lx3.mfilm.settings.FilmRecipe
import com.lx3.mfilm.settings.PhotoCatalogEntry
import com.lx3.mfilm.settings.PhotoCatalogStore
import com.lx3.mfilm.settings.RecipeStore
import com.lx3.mfilm.settings.TriageFilter
import com.lx3.mfilm.settings.photoCatalogKey
import com.lx3.mfilm.usb.CameraUsbManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import com.lx3.mfilm.nativebridge.PhotoEditor
import com.lx3.mfilm.model.FaceRegion
import com.lx3.mfilm.video.VideoInfo
import com.lx3.mfilm.video.VideoProcessor
import kotlinx.coroutines.ensureActive

enum class EditorPanelMode {
    ADJUST,
    FILM,     // Tier 1: Skeuomorphic Film Roll Strip
    DARKROOM, // Tier 2: Intensity, Exposure, Push/Pull, Warmth, Tint, Vignette, B&W Filter
    PHYSICS   // Tier 3: Print Paper, Halation, Bloom, Grain, Date Stamp, Frame
}

data class EditorUiState(
    val activePhoto: CameraPhotoItem? = null,
    val face: FaceRegion? = null,
    val detectingFace: Boolean = false,
    val embeddedPreview: Boolean = false,
    val activePhotoIndex: Int = -1,
    val totalCameraPhotos: Int = 0,
    val isRawPipeline: Boolean = false,
    val cameraModelLabel: String = "",
    val exifSummary: String = "",
    val sourceDimensions: String = "",
    val captureDateText: String = "",
    val previewBitmap: Bitmap? = null,
    val isLoadingPhoto: Boolean = false,
    val isExporting: Boolean = false,
    val isComparingOriginal: Boolean = false,
    val isImmersiveMode: Boolean = false,
    val panelMode: EditorPanelMode = EditorPanelMode.FILM,
    val selectedCategory: FilmCategory = FilmCategory.ALL,
    val selectedSceneTag: String? = null,
    val isFilmMatrixMode: Boolean = false,
    val settings: DevelopSettings = DevelopSettings(),
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
    val statusToast: String? = null
)

data class FrameStudioState(
    val sourceName: String = "",
    val cameraModel: String = "",
    val exifSummary: String = "",
    val dateText: String = "",
    val selectedStyle: FilmFrameStyle = FilmFrameStyle.POLAROID_600,
    val selectedFilmIndex: Int = -99,
    val diyFrame: DiyFrameConfig = DiyFrameConfig(),
    val customCaption: String = "",
    val showWatermark: Boolean = true,
    val cropOffsetX: Float = 0f,
    val cropOffsetY: Float = 0f,
    val cropZoom: Float = 1f,
    val previewBitmap: Bitmap? = null,
    val isLoading: Boolean = false,
    val isExporting: Boolean = false
)

data class VideoStudioState(
    val sourcePath: String? = null,
    val sourceName: String = "",
    val width: Int = 0,
    val height: Int = 0,
    val durationMs: Long = 0L,
    val fps: Float = 24f,
    val positionMs: Long = 0L,
    val trimStartMs: Long = 0L,
    val trimEndMs: Long = 0L,
    val isPlaying: Boolean = false,
    val isComparingOriginal: Boolean = false,
    val muteAudio: Boolean = false,
    val cinema24fps: Boolean = false,
    val selectedCategory: FilmCategory = FilmCategory.ALL,
    val settings: DevelopSettings = DevelopSettings(),
    val previewBitmap: Bitmap? = null,
    val isLoading: Boolean = false,
    val exportProgress: Float? = null,
    val exportStatus: String? = null
)

class MainViewModel @JvmOverloads constructor(application: Application, autoConnect: Boolean = true) : PlatformViewModel(application) {

    private val appContext = application.applicationContext
    val usbManager = CameraUsbManager(appContext)
    private val recipeStore = RecipeStore(appContext)
    val recipes = MutableStateFlow(recipeStore.list())
    private val catalogStore = PhotoCatalogStore(appContext)
    private val _catalogEntries = MutableStateFlow(catalogStore.loadAll())
    val catalogEntries: StateFlow<Map<String, PhotoCatalogEntry>> = _catalogEntries.asStateFlow()
    private val aiConfigStore = AiConfigStore(appContext)
    private val _aiConfig = MutableStateFlow(aiConfigStore.load())
    val aiConfig: StateFlow<AiConfig> = _aiConfig.asStateFlow()
    private val _aiMetricsCache = mutableMapOf<String, PhotoMetrics>()

    fun updateAiConfig(transform: (AiConfig) -> AiConfig) {
        val next = transform(_aiConfig.value)
        _aiConfig.value = next
        aiConfigStore.save(next)
    }

    suspend fun testAiConnection(config: AiConfig = _aiConfig.value): Result<String> =
        AiDarkroomClient.testConnection(config)

    /** Run DeepSeek multimodal optimization on the currently open photo & render real mini previews for every plan. */
    suspend fun runAiOptimizeActive(userHint: String = ""): Result<Pair<AiOptimizeResult, List<Bitmap?>>> = runCatching {
        val handle = previewHandle
        check(handle != 0L) { "请先打开一张照片" }
        val state = _editorState.value
        val active = checkNotNull(state.activePhoto) { "请先打开一张照片" }
        val cfg = _aiConfig.value
        require(cfg.isConfigured) { "请先在设置中填写 DeepSeek API Key" }

        val (jpegBytes, metrics) = withContext(Dispatchers.IO) {
            val mini = NativeFilmEngine.createMiniHandle(handle, 512)
            check(mini != 0L) { "无法生成预览图" }
            try {
                val (mw, mh) = NativeFilmEngine.getImageSize(mini) ?: error("预览尺寸无效")
                val orig = Bitmap.createBitmap(mw, mh, argbConfig)
                try {
                    check(NativeFilmEngine.render(mini, DevelopSettings(), true, orig)) { "预览渲染失败" }
                    val m = PhotoAnalyzer.analyzeBitmap(photoCatalogKey(active), active.baseName, active.lastModified, orig, state.face)
                    val jpg = orig.encodePreviewJpeg(512, 80)
                    jpg to m
                } finally { orig.recycle() }
            } finally { NativeFilmEngine.releaseHandle(mini) }
        }
        val meta = listOf(state.cameraModelLabel, state.exifSummary, state.sourceDimensions).filter { it.isNotBlank() }.joinToString(" · ")
        val aiRes = AiDarkroomClient.suggestOptimizations(
            config = cfg,
            previewJpeg = jpegBytes,
            metrics = metrics,
            cameraMeta = meta,
            currentSettings = state.settings,
            userHint = userHint,
            filmStocks = _filmStocks.value
        ).getOrThrow()

        val thumbs = withContext(Dispatchers.Default) {
            val mini = NativeFilmEngine.createMiniHandle(handle, 320)
            if (mini == 0L) return@withContext List<Bitmap?>(aiRes.plans.size) { null }
            try {
                aiRes.plans.map { plan ->
                    runCatching {
                        PhotoEditor.renderSource(mini, plan.settings.adjustments, state.face, false) { src, out ->
                            NativeFilmEngine.render(src, plan.settings, false, out)
                        }
                    }.getOrNull()
                }
            } finally { NativeFilmEngine.releaseHandle(mini) }
        }
        aiRes to thumbs
    }

    fun applyAiOptimizePlan(plan: AiOptimizePlan) {
        updateSettings { plan.settings }
        showToast("已应用 AI 方案：${plan.title}")
    }

    /** Analyze photos locally via OpenCV (0 API cost) and ask DeepSeek to translate spoken command into a safe dry-run plan. */
    suspend fun planSpokenBatchCommand(
        command: String,
        targetItems: List<CameraPhotoItem> = filteredCameraPhotos(),
        existingEntries: Map<String, PhotoCatalogEntry> = _catalogEntries.value,
        onProgress: (Int, Int, String) -> Unit = { _, _, _ -> }
    ): Result<Pair<AiBatchPlan, BatchPlanPreview>> = runCatching {
        val cfg = _aiConfig.value
        require(cfg.isConfigured) { "请先在设置中填写 DeepSeek API Key" }
        require(targetItems.isNotEmpty()) { "当前没有可分析的照片" }
        require(command.isNotBlank()) { "请输入指令" }

        // Local OpenCV metrics (cached per photo key for instant repeat commands!)
        val metricsMap = withContext(Dispatchers.IO) {
            val out = LinkedHashMap<String, PhotoMetrics>()
            for ((idx, item) in targetItems.withIndex()) {
                val key = photoCatalogKey(item)
                val cached = _aiMetricsCache[key]
                if (cached != null) {
                    out[key] = cached
                    continue
                }
                onProgress(idx + 1, targetItems.size, item.baseName)
                val thumb = thumbCache.get(item.id) ?: runCatching { usbManager.loadThumbnail(item) }.getOrNull()
                if (thumb != null) {
                    val m = PhotoAnalyzer.analyzeBitmap(key, item.baseName, item.lastModified, thumb)
                    _aiMetricsCache[key] = m
                    out[key] = m
                }
            }
            out
        }

        val blurryN = metricsMap.values.count { it.isBlurry }
        val overN = metricsMap.values.count { it.isOverexposed }
        val underN = metricsMap.values.count { it.isUnderexposed }

        val plan = AiDarkroomClient.planNaturalLanguageCommand(
            config = cfg,
            userCommand = command,
            totalPhotos = targetItems.size,
            blurryCount = blurryN,
            overexposedCount = overN,
            underexposedCount = underN,
            recipes = recipes.value,
            filmStocks = _filmStocks.value
        ).getOrThrow()

        val preview = PhotoAnalyzer.buildBatchPlanPreview(
            items = targetItems,
            metricsByKey = metricsMap,
            existingEntries = existingEntries,
            plan = plan,
            recipes = recipes.value,
            filmStocks = _filmStocks.value
        )
        plan to preview
    }

    fun commitBatchPlanPreview(preview: BatchPlanPreview) {
        updateCatalogEntries(preview.updatedEntries)
        showToast("已执行 AI 计划：更新 ${preview.updatedEntries.size} 张（虚焦待删 ${preview.blurryKeys.size} 张）")
    }

    fun applyCameraRescueProfile() {
        val state = _editorState.value
        if (state.activePhoto == null) return
        val (next, profile) = CameraRescueProfiles.apply(state.settings, state.cameraModelLabel, state.exifSummary)
        val iso = CameraRescueProfiles.parseIso(state.exifSummary)
        updateSettings { next }
        showToast("已应用「${profile.displayName}」(ISO $iso 自适应洗彩噪+补颗粒)")
    }

    fun exportExposureTestStrip() {
        val handle = previewHandle
        if (handle == 0L) { showToast("请先打开一张照片"); return }
        val state = _editorState.value
        val base = state.settings
        val stops = listOf(-1.0f, -0.5f, 0.0f, 0.5f, 1.0f)
        workScope.launch {
            showToast("正在生成 5 档曝光试纸条…")
            val res = withContext(Dispatchers.IO) {
                val mini = NativeFilmEngine.createMiniHandle(handle, 560)
                if (mini == 0L) return@withContext Result.failure<Uri>(IllegalStateException("无法生成试纸条预览"))
                val strips = mutableListOf<Pair<String, Bitmap>>()
                try {
                    for (ev in stops) {
                        val s = base.copy(exposureEv = (base.exposureEv + ev).coerceIn(-4f, 4f))
                        val bmp = PhotoEditor.renderSource(mini, s.adjustments, state.face, false) { src, out ->
                            NativeFilmEngine.render(src, s, false, out)
                        } ?: continue
                        val lbl = if (ev == 0f) "0 EV" else String.format("%+.1f EV", ev)
                        strips.add(lbl to bmp)
                    }
                    DarkroomPrintLab.exportTestStrip(
                        appContext, strips,
                        "EXPOSURE TEST STRIP · ${state.activePhoto?.baseName.orEmpty()}",
                        state.cameraModelLabel.ifBlank { "CCD-Film Darkroom" }
                    )
                } finally {
                    strips.forEach { it.second.recycle() }
                    NativeFilmEngine.releaseHandle(mini)
                }
            }
            res.onSuccess { uri ->
                _lastExportedUri.value = uri
                showToast("已导出 5 档曝光试纸条 PNG")
            }.onFailure { showToast("试纸条失败：${it.message}") }
        }
    }

    fun exportFilmTestStrip() {
        val handle = previewHandle
        if (handle == 0L) { showToast("请先打开一张照片"); return }
        val state = _editorState.value
        val base = state.settings
        val picks = listOf("sf_portra400", "classic_neg", "cinestill800t", "trix400")
            .mapNotNull { key -> _filmStocks.value.firstOrNull { it.key == key } }
            .ifEmpty { _filmStocks.value.take(4) }
        workScope.launch {
            showToast("正在生成 4 卷胶片对比试纸条…")
            val res = withContext(Dispatchers.IO) {
                val mini = NativeFilmEngine.createMiniHandle(handle, 560)
                if (mini == 0L) return@withContext Result.failure<Uri>(IllegalStateException("无法生成试纸条预览"))
                val strips = mutableListOf<Pair<String, Bitmap>>()
                try {
                    for (stock in picks) {
                        val s = base.copy(filmIndex = stock.index)
                        val bmp = PhotoEditor.renderSource(mini, s.adjustments, state.face, false) { src, out ->
                            NativeFilmEngine.render(src, s, false, out)
                        } ?: continue
                        strips.add(stock.shortName to bmp)
                    }
                    DarkroomPrintLab.exportTestStrip(
                        appContext, strips,
                        "FILM TEST STRIP · ${state.activePhoto?.baseName.orEmpty()}",
                        state.cameraModelLabel.ifBlank { "CCD-Film Darkroom" }
                    )
                } finally {
                    strips.forEach { it.second.recycle() }
                    NativeFilmEngine.releaseHandle(mini)
                }
            }
            res.onSuccess { uri ->
                _lastExportedUri.value = uri
                showToast("已导出 4 卷对比试纸条 PNG")
            }.onFailure { showToast("试纸条失败：${it.message}") }
        }
    }

    fun exportRecipeCardPng(recipe: FilmRecipe) {
        workScope.launch {
            showToast("正在生成带二维码配方卡…")
            val handle = previewHandle
            val state = _editorState.value
            val shareCode = exportRecipeShareCode(recipe)
            val res = withContext(Dispatchers.IO) {
                var beforeBmp: Bitmap? = null
                var afterBmp: Bitmap? = null
                try {
                    if (handle != 0L) {
                        val mini = NativeFilmEngine.createMiniHandle(handle, 640)
                        if (mini != 0L) {
                            try {
                                val (mw, mh) = NativeFilmEngine.getImageSize(mini) ?: (0 to 0)
                                if (mw > 0 && mh > 0) {
                                    beforeBmp = Bitmap.createBitmap(mw, mh, argbConfig).also {
                                        NativeFilmEngine.render(mini, DevelopSettings(), true, it)
                                    }
                                    afterBmp = PhotoEditor.renderSource(mini, recipe.settings.adjustments, state.face, false) { src, out ->
                                        NativeFilmEngine.renderRecipe(appContext, recipe.cube, src, recipe.settings, out)
                                    }
                                }
                            } finally { NativeFilmEngine.releaseHandle(mini) }
                        }
                    }
                    DarkroomPrintLab.exportRecipeCard(appContext, recipe, shareCode, beforeBmp, afterBmp, _filmStocks.value)
                } finally {
                    beforeBmp?.recycle()
                    afterBmp?.recycle()
                }
            }
            res.onSuccess { uri ->
                _lastExportedUri.value = uri
                showToast("已生成配方卡 PNG（含 ZXing 二维码）")
            }.onFailure { showToast("配方卡失败：${it.message}") }
        }
    }

    fun exportContactSheetFor(items: List<CameraPhotoItem>, title: String = "CCD-FILM ROLL") {
        if (items.isEmpty()) { showToast("当前没有可印放的照片"); return }
        val target = items.take(36)
        val entriesSnap = _catalogEntries.value
        workScope.launch {
            _batchProgress.value = "正在印放接触印相表 (${target.size} 张)…"
            val res = withContext(Dispatchers.IO) {
                val sheetItems = mutableListOf<ContactSheetItem>()
                try {
                    for (item in target) {
                        val bmp = thumbCache.get(item.id) ?: runCatching { usbManager.loadThumbnail(item) }.getOrNull() ?: continue
                        val e = entriesSnap[photoCatalogKey(item)]
                        sheetItems.add(ContactSheetItem(bmp, item.baseName.take(12), e?.rating ?: 0))
                    }
                    DarkroomPrintLab.exportContactSheet(appContext, sheetItems, title, "CCD-Film · ${sheetItems.size} Frames")
                } catch (t: Throwable) {
                    Result.failure(t)
                }
            }
            _batchProgress.value = null
            res.onSuccess { uri ->
                _lastExportedUri.value = uri
                showToast("已导出接触印相表 PNG (${target.size} 张)")
            }.onFailure { showToast("接触印相表失败：${it.message}") }
        }
    }

    suspend fun runBurstPicker(
        items: List<CameraPhotoItem>,
        existingEntries: Map<String, PhotoCatalogEntry> = _catalogEntries.value,
        onCommit: ((Map<String, PhotoCatalogEntry>) -> Unit)? = null
    ): Result<String> = runCatching {
        require(items.size >= 2) { "至少需要 2 张照片才能检测连拍" }
        val metrics = withContext(Dispatchers.IO) {
            val out = LinkedHashMap<String, PhotoMetrics>()
            for (item in items) {
                val key = photoCatalogKey(item)
                val cached = _aiMetricsCache[key]
                if (cached != null) { out[key] = cached; continue }
                val bmp = thumbCache.get(item.id) ?: runCatching { usbManager.loadThumbnail(item) }.getOrNull() ?: continue
                val m = PhotoAnalyzer.analyzeBitmap(key, item.baseName, item.lastModified, bmp)
                _aiMetricsCache[key] = m
                out[key] = m
            }
            out
        }
        val picked = BurstPicker.pickBest(items, metrics, existingEntries)
        if (picked.groups.isEmpty()) {
            return@runCatching "未检测到明显的连拍重复组"
        }
        if (onCommit != null) {
            onCommit(picked.updatedEntries)
        } else {
            updateCatalogEntries(picked.updatedEntries)
        }
        val dupCount = picked.groups.sumOf { it.duplicates.size }
        "已识别 ${picked.groups.size} 组连拍：最佳 ${picked.groups.size} 张标 ★4，${dupCount} 张重复已移入待删"
    }
    private val _triageFilter = MutableStateFlow(TriageFilter.ALL)
    val triageFilter: StateFlow<TriageFilter> = _triageFilter.asStateFlow()
    private val _copiedSettings = MutableStateFlow<DevelopSettings?>(null)
    val copiedSettings: StateFlow<DevelopSettings?> = _copiedSettings.asStateFlow()
    private var copiedCube: String? = null
    private var restoredPhotoKey: String? = null
    private var batchSampleCamera=""
    private var batchSampleExif=""
    private var batchRecipe: FilmRecipe? = null

    fun setTriageFilter(filter: TriageFilter) {
        _triageFilter.value = filter
        _batchSelectedIds.value = emptySet()
    }

    fun filteredCameraPhotos(all: List<CameraPhotoItem> = usbPhotos.value): List<CameraPhotoItem> {
        val entries = _catalogEntries.value
        val filter = _triageFilter.value
        return all.filter { filter.matches(entries[photoCatalogKey(it)]) }
    }

    fun entryFor(item: CameraPhotoItem): PhotoCatalogEntry =
        _catalogEntries.value[photoCatalogKey(item)] ?: PhotoCatalogEntry()

    private fun updateCatalogEntries(updates: Map<String, PhotoCatalogEntry>) {
        if (updates.isEmpty()) return
        val next = _catalogEntries.value.toMutableMap()
        for ((k, v) in updates) {
            val isEmpty = v.rating == 0 && !v.excluded && v.group.isBlank() &&
                v.note.isBlank() && v.settings == null && v.cube == null
            if (isEmpty) next.remove(k) else next[k] = v
        }
        _catalogEntries.value = next
        catalogStore.putAll(updates)
    }

    private fun persistActivePhotoSettings() {
        val active = _editorState.value.activePhoto ?: return
        val key = photoCatalogKey(active)
        if (restoredPhotoKey != key) return
        val prev = _catalogEntries.value[key] ?: PhotoCatalogEntry()
        val cur = _editorState.value.settings
        if (prev.settings == cur) return
        updateCatalogEntries(mapOf(key to prev.copy(settings = cur)))
    }

    private fun loadStoredCubeHash(cube: String): Boolean {
        if (!cube.matches(Regex("[0-9a-f]{64}"))) return false
        val file = File(File(appContext.filesDir, "recipe_luts"), cube)
        if (!file.isFile) return false
        return runCatching { NativeFilmEngine.loadCustomCube(file.readBytes()).isSuccess }.getOrDefault(false)
    }

    fun setPhotosRating(items: List<CameraPhotoItem>, rating: Int, autoAdvance: Boolean = false) {
        if (items.isEmpty()) return
        val clamped = rating.coerceIn(0, 4)
        val updates = items.associate { item ->
            val key = photoCatalogKey(item)
            val prev = _catalogEntries.value[key] ?: PhotoCatalogEntry()
            val nextRating = if (items.size == 1 && prev.rating == clamped && clamped > 0) 0 else clamped
            key to prev.copy(rating = nextRating, excluded = if (nextRating > 0) false else prev.excluded)
        }
        updateCatalogEntries(updates)
        val label = if (items.size == 1) {
            val finalR = updates.values.first().rating
            if (finalR == 0) "已取消星标" else "已标为 ★$finalR"
        } else {
            if (clamped == 0) "已清空 ${items.size} 张星标" else "已将 ${items.size} 张标为 ★$clamped"
        }
        showToast(label)
        if (autoAdvance && items.size == 1 && _editorState.value.activePhoto?.id == items.first().id && clamped > 0) {
            navigatePhoto(1)
        }
    }

    fun setPhotosExcluded(items: List<CameraPhotoItem>, excluded: Boolean) {
        if (items.isEmpty()) return
        val updates = items.associate { item ->
            val key = photoCatalogKey(item)
            val prev = _catalogEntries.value[key] ?: PhotoCatalogEntry()
            key to prev.copy(excluded = excluded)
        }
        updateCatalogEntries(updates)
        showToast(if (excluded) "已移入「待删」分组 (${items.size} 张)" else "已从待删恢复 (${items.size} 张)")
    }

    fun copyCurrentSettings() {
        val cur = _editorState.value.settings
        _copiedSettings.value = cur
        copiedCube = if (cur.filmIndex == -1) runCatching { NativeFilmEngine.storeActiveCube(appContext) }.getOrNull() else null
        showToast("已复制当前调色参数")
    }

    fun pasteSettingsToActive() {
        val copied = _copiedSettings.value ?: run { showToast("暂无已复制的参数"); return }
        workScope.launch {
            val okCube = if (copied.filmIndex == -1 && !copiedCube.isNullOrBlank()) {
                withContext(Dispatchers.IO) { loadStoredCubeHash(copiedCube!!) }
            } else true
            val next = if (!okCube && copied.filmIndex == -1) copied.copy(filmIndex = 0) else copied
            updateSettings { next }
            showToast(if (okCube) "已粘贴调色参数" else "已粘贴参数（自定义 LUT 缺失，已切回默认胶卷）")
        }
    }

    fun applyRecipeToActive(recipe: FilmRecipe) {
        workScope.launch {
            val okCube = if (recipe.settings.filmIndex == -1 && !recipe.cube.isNullOrBlank()) {
                withContext(Dispatchers.IO) { loadStoredCubeHash(recipe.cube) }
            } else true
            val cur = _editorState.value
            val next = if (!okCube && recipe.settings.filmIndex == -1) recipe.settings.copy(filmIndex = 0) else recipe.settings
            recordHistoryBefore(cur.settings, coalesce = false)
            _editorState.value = cur.copy(
                settings = next,
                canUndo = undoStack.isNotEmpty(),
                canRedo = redoStack.isNotEmpty()
            )
            persistActivePhotoSettings()
            triggerRender()
            showToast(if (okCube) "已应用配方：${recipe.name}" else "已应用配方（自定义 LUT 缺失，已切回默认胶卷）")
        }
    }

    fun applyRecipeToPhotos(items: List<CameraPhotoItem>, recipe: FilmRecipe) {
        if (items.isEmpty()) return
        val updates = items.associate { item ->
            val key = photoCatalogKey(item)
            val prev = _catalogEntries.value[key] ?: PhotoCatalogEntry()
            key to prev.copy(settings = recipe.settings, cube = recipe.cube)
        }
        updateCatalogEntries(updates)
        showToast("已将「${recipe.name}」套用到 ${items.size} 张照片")
    }

    fun exportRecipeJson(recipe: FilmRecipe): String = recipeStore.exportJson(recipe)
    fun exportRecipeShareCode(recipe: FilmRecipe): String = recipeStore.exportShareCode(recipe)

    suspend fun importRecipeText(raw: String): String? {
        val res = withContext(Dispatchers.IO) { recipeStore.importFromText(raw) }
        return res.fold(
            onSuccess = { (saved, missingLut) ->
                recipes.value = recipeStore.list()
                showToast(
                    if (missingLut) "已导入「${saved.name}」（原配方含自定义 LUT，请另行导入 .cube）"
                    else "已导入配方：${saved.name}"
                )
                null
            },
            onFailure = { e -> e.message ?: "导入失败" }
        )
    }

    suspend fun saveRecipe(name:String): String? = runCatching {
        val settings=_editorState.value.settings
        val film=_filmStocks.value.firstOrNull { it.index==settings.filmIndex }?.displayName
        recipes.value=withContext(Dispatchers.IO) {
            val cube=if(settings.filmIndex==-1) NativeFilmEngine.storeActiveCube(appContext) else null
            recipeStore.save(name,settings,cube,film)
            recipeStore.list()
        }
        showToast("配方已保存")
    }.exceptionOrNull()?.message
    suspend fun renameRecipe(id:String,name:String): String? = runCatching {
        recipes.value=withContext(Dispatchers.IO) { recipeStore.rename(id,name); recipeStore.list() }
    }.exceptionOrNull()?.message
    fun deleteRecipe(id: String) {
        workScope.launch {
            val res = runCatching {
                withContext(Dispatchers.IO) {
                    recipeStore.delete(id)
                    recipeStore.list()
                }
            }
            res.onSuccess { list ->
                recipes.value = list
                if (batchRecipe?.id == id) batchRecipe = null
                showToast("配方已删除")
            }.onFailure { e ->
                showToast("删除配方失败：${e.message}")
            }
        }
    }
    fun chooseBatchRecipe(recipe:FilmRecipe?) { batchRecipe=recipe }

    fun deleteSelected(items: List<CameraPhotoItem>) {
        if(items.isEmpty() || _batchProgress.value!=null) return
        _batchProgress.value="正在删除所选原片…"
        workScope.launch {
            try {
                val result=usbManager.deleteSelection(items)
                _batchSelectedIds.value=emptySet()
                thumbCache.evictAll(); _thumbnails.value=emptyMap()
                usbManager.refresh()
                showToast("已删除 ${result.removed} 个文件" + if(result.failed>0) "，${result.failed} 个未删除（只读或连接已变化）" else "")
            } catch(e:Exception) { showToast("删除或刷新失败：${e.message}") }
            finally { _batchProgress.value=null }
        }
    }
    private val settingsRepo = AppSettingsRepository(appContext)

    val connectionState: StateFlow<CameraConnectionState> = usbManager.connectionState
    val usbPhotos: StateFlow<List<CameraPhotoItem>> = usbManager.photos

    private val _activeTab = MutableStateFlow(MainTab.CAMERA)
    val activeTab: StateFlow<MainTab> = _activeTab.asStateFlow()

    private val _preferences = MutableStateFlow(settingsRepo.load())
    val preferences: StateFlow<AppPreferences> = _preferences.asStateFlow()

    private val _cacheSizeBytes = MutableStateFlow(0L)
    val cacheSizeBytes: StateFlow<Long> = _cacheSizeBytes.asStateFlow()

    private val _showBatchExportSheet = MutableStateFlow(false)
    val showBatchExportSheet: StateFlow<Boolean> = _showBatchExportSheet.asStateFlow()

    private val _batchSamplePhoto = MutableStateFlow<CameraPhotoItem?>(null)
    val batchSamplePhoto: StateFlow<CameraPhotoItem?> = _batchSamplePhoto.asStateFlow()

    private val _batchPreviewBitmap = MutableStateFlow<Bitmap?>(null)
    val batchPreviewBitmap: StateFlow<Bitmap?> = _batchPreviewBitmap.asStateFlow()

    private val _isLoadingBatchPreview = MutableStateFlow(false)
    val isLoadingBatchPreview: StateFlow<Boolean> = _isLoadingBatchPreview.asStateFlow()

    private val _filmStocks = MutableStateFlow<List<FilmStock>>(BuiltinFilmStocks)
    val filmStocks: StateFlow<List<FilmStock>> = _filmStocks.asStateFlow()

    private val _editorState = MutableStateFlow(
        EditorUiState(
            settings = DevelopSettings(dateStampEnabled = _preferences.value.defaultDateStamp)
        )
    )
    val editorState: StateFlow<EditorUiState> = _editorState.asStateFlow()

    private val _frameStudio = MutableStateFlow(FrameStudioState())
    val frameStudio: StateFlow<FrameStudioState> = _frameStudio.asStateFlow()

    private val _videoStudio = MutableStateFlow(VideoStudioState())
    val videoStudio: StateFlow<VideoStudioState> = _videoStudio.asStateFlow()
    private var activeVideoInfo: VideoInfo? = null
    private var videoPreviewSourceBmp: Bitmap? = null
    private var videoSeekJob: Job? = null
    private var videoRenderJob: Job? = null
    private var videoPlayJob: Job? = null
    private var videoExportJob: Job? = null

    private val _filmPreviewThumbs = MutableStateFlow<Map<Int, Bitmap>>(emptyMap())
    val filmPreviewThumbs: StateFlow<Map<Int, Bitmap>> = _filmPreviewThumbs.asStateFlow()

    private val _batchSelectedIds = MutableStateFlow<Set<String>>(emptySet())
    val batchSelectedIds: StateFlow<Set<String>> = _batchSelectedIds.asStateFlow()

    private val _batchProgress = MutableStateFlow<String?>(null)
    val batchProgress: StateFlow<String?> = _batchProgress.asStateFlow()

    private val _lastExportedUri = MutableStateFlow<Uri?>(null)
    val lastExportedUri: StateFlow<Uri?> = _lastExportedUri.asStateFlow()

    private val thumbCache = object : LruCache<String, Bitmap>(28 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount / 1024
    }
    private val thumbLoading = java.util.Collections.synchronizedSet(mutableSetOf<String>())
    private val _thumbnails = MutableStateFlow<Map<String, Bitmap>>(emptyMap())
    val thumbnails: StateFlow<Map<String, Bitmap>> = _thumbnails.asStateFlow()

    private var previewHandle: Long = 0L
    private var batchSampleHandle: Long = 0L
    private var batchSampleDateText: String = ""
    private var latestBatchFilmIndex: Int = 0
    private var latestBatchPaper: PrintPaperProfile = PrintPaperProfile.STANDARD
    private var latestBatchDateStamp: Boolean = false
    private var batchPreviewJob: Job? = null
    private var batchSampleLoadJob: Job? = null
    private var batchExportJob: Job? = null
    private val undoStack = ArrayDeque<DevelopSettings>()
    private val redoStack = ArrayDeque<DevelopSettings>()
    private var lastHistoryPushMs: Long = 0L

    private fun clearEditHistory() {
        undoStack.clear()
        redoStack.clear()
        lastHistoryPushMs = 0L
    }

    private fun recordHistoryBefore(previous: DevelopSettings, coalesce: Boolean = false) {
        val now = System.currentTimeMillis()
        if (coalesce && undoStack.isNotEmpty() && now - lastHistoryPushMs < 550L) {
            lastHistoryPushMs = now
            return
        }
        undoStack.addLast(previous)
        while (undoStack.size > 30) undoStack.removeFirst()
        redoStack.clear()
        lastHistoryPushMs = now
    }

    fun undo() {
        val prev = undoStack.removeLastOrNull() ?: return
        val cur = _editorState.value
        redoStack.addLast(cur.settings)
        lastHistoryPushMs = 0L
        _editorState.value = cur.copy(
            settings = prev,
            canUndo = undoStack.isNotEmpty(),
            canRedo = redoStack.isNotEmpty()
        )
        persistActivePhotoSettings()
        triggerRender()
    }

    fun redo() {
        val next = redoStack.removeLastOrNull() ?: return
        val cur = _editorState.value
        undoStack.addLast(cur.settings)
        lastHistoryPushMs = 0L
        _editorState.value = cur.copy(
            settings = next,
            canUndo = undoStack.isNotEmpty(),
            canRedo = redoStack.isNotEmpty()
        )
        persistActivePhotoSettings()
        triggerRender()
    }

    fun cancelBatchExport() {
        batchExportJob?.cancel()
        batchExportJob = null
    }
    private var activeSourceFile: File? = null
    private var activeSourceIsRaw: Boolean = false
    private var openPhotoEpoch: Long = 0L
    private var openPhotoJob: Job? = null
    private var detectionJob: Job? = null
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    private val detectionDispatcher = Dispatchers.IO.limitedParallelism(1)
    private var renderJob: Job? = null
    private var matrixThumbJob: Job? = null
    private var prefetchJob: Job? = null
    // Native rendering is synchronous. Serialize preview work so rapid gestures cannot
    // accumulate many large bitmaps while cancelled renders finish their native call.
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    private val previewDispatcher = Dispatchers.Default.limitedParallelism(1)

    // Frame studio backing state
    private var frameSourceFile: File? = null
    private var frameSourceIsRaw: Boolean = false
    private var frameSourcePreviewBitmap: Bitmap? = null
    private var frameLoadJob: Job? = null
    private var frameRenderJob: Job? = null

    init {
        workScope.launch(Dispatchers.IO) {
            NativeFilmEngine.ensureInitialized(appContext)
            _cacheSizeBytes.value = settingsRepo.computeCacheBytes()
        }
        usbManager.register { device ->
            workScope.launch {
                usbManager.connectAndScan(device, _preferences.value.lastSafTreeUri?.let(Uri::parse))
            }
        }
        if (autoConnect) restoreConnection()
    }

    private fun restoreConnection() = workScope.launch(Dispatchers.IO) {
        val savedSaf = _preferences.value.lastSafTreeUri
        if (!savedSaf.isNullOrBlank() && usbManager.findCandidateCameraDevice() == null) {
            workScope.launch {
                val uri = Uri.parse(savedSaf)
                val hasPerm = appContext.mayRead(uri)
                if (hasPerm) {
                    usbManager.connectSafTree(uri)
                    if (usbManager.photos.value.isEmpty()) {
                        usbManager.connectAndScan(savedTree = _preferences.value.lastSafTreeUri?.let(Uri::parse))
                    }
                } else {
                    usbManager.connectAndScan(savedTree = _preferences.value.lastSafTreeUri?.let(Uri::parse))
                }
            }
        } else {
            scanUsbCamera()
        }
    }

    fun selectTab(tab: MainTab) {
        _activeTab.value = tab
        if (tab == MainTab.PROFILE) {
            workScope.launch(Dispatchers.IO) {
                _cacheSizeBytes.value = settingsRepo.computeCacheBytes()
            }
        } else if (tab == MainTab.FRAMES) {
            // Auto-populate Frame Studio with the first camera photo if nothing loaded yet
            if (frameSourceFile == null && usbPhotos.value.isNotEmpty()) {
                loadFrameSourceFromCamera(usbPhotos.value.first())
            }
        }
    }

    // Try the actual decoder, not just the transfer. Never substitute a thumbnail for export.
    private suspend fun <T:Any> readCamera(item:CameraPhotoItem, preferRaw:Boolean,
                                           attempt:(File,Boolean)->T?):T? {
        val tried=mutableSetOf<File>()
        val choices=if(item.hasRaw && item.hasJpg) listOf(preferRaw,!preferRaw) else listOf(preferRaw)
        for(choice in choices) {
            val pair=try { usbManager.materializePhotoFile(item,choice) }
                catch(e:kotlinx.coroutines.CancellationException) { throw e }
                catch(_:Exception) { null } ?: continue
            if(!tried.add(pair.first)) continue
            attempt(pair.first,pair.second)?.let { return it }
            // Probe unfamiliar extensions and mislabeled files by content.
            if(pair.first.extension.lowercase() !in setOf("jpg","jpeg","jpe","jfif") &&
                (!pair.second || !item.hasJpg)) attempt(pair.first,!pair.second)?.let { return it }
        }
        // MTP objects stay separate for deletion. Match companions only in the same storage and parent.
        if(item.sourceType==PhotoSourceType.USB_MTP && item.hasRaw && !item.hasJpg) {
            val jpg=usbPhotos.value.singleOrNull { it.sourceType==item.sourceType && it.hasJpg && !it.hasRaw &&
                it.scanGeneration==item.scanGeneration && it.folderName==item.folderName &&
                it.baseName.equals(item.baseName,true) && it.jpgPath?.substringAfterLast('.')?.lowercase() in setOf("jpg","jpeg") }
            if(jpg!=null) return readCamera(jpg,false,attempt)
        }
        return null
    }

    // --- Frame Studio Actions ---

    fun loadFrameSourceFromCamera(item: CameraPhotoItem) {
        frameLoadJob?.cancel()
        frameLoadJob = workScope.launch {
            _frameStudio.value = _frameStudio.value.copy(isLoading = true, sourceName = item.baseName)
            val result = withContext(Dispatchers.IO) {
                NativeFilmEngine.ensureInitialized(appContext)
                readCamera(item,_preferences.value.preferRaw,::decodeFileForFrameStudio)
            }
            if (result != null) {
                frameSourceFile = result.file
                frameSourceIsRaw = result.isRaw
                frameSourcePreviewBitmap = result.baseBitmap
                _frameStudio.value = _frameStudio.value.copy(
                    isLoading = false,
                    sourceName = item.baseName,
                    cameraModel = result.cameraModel,
                    exifSummary = result.exifSummary,
                    dateText = result.dateText,
                    cropOffsetX = 0f,
                    cropOffsetY = 0f,
                    cropZoom = 1f
                )
                renderFrameStudioPreview()
            } else {
                _frameStudio.value = _frameStudio.value.copy(isLoading = false)
                showToast("读取照片失败")
            }
        }
    }

    fun loadFrameSourceFromUri(uri: Uri) {
        frameLoadJob?.cancel()
        frameLoadJob = workScope.launch {
            val name = appContext.displayName(uri) ?: "PHOTO_${System.currentTimeMillis() % 10000}.jpg"
            val ext = name.substringAfterLast('.', "").lowercase()
            val isRaw = ext in ALL_RAW_EXTS
            val base = name.substringBeforeLast('.')
            _frameStudio.value = _frameStudio.value.copy(isLoading = true, sourceName = base)

            val result = withContext(Dispatchers.IO) {
                NativeFilmEngine.ensureInitialized(appContext)
                val cached = appContext.localFile(uri, name) ?: return@withContext null
                decodeFileForFrameStudio(cached, isRaw) ?: decodeFileForFrameStudio(cached,!isRaw)
            }
            if (result != null) {
                frameSourceFile = result.file
                frameSourceIsRaw = result.isRaw
                frameSourcePreviewBitmap = result.baseBitmap
                _frameStudio.value = _frameStudio.value.copy(
                    isLoading = false,
                    sourceName = base,
                    cameraModel = result.cameraModel,
                    exifSummary = result.exifSummary,
                    dateText = result.dateText,
                    cropOffsetX = 0f,
                    cropOffsetY = 0f,
                    cropZoom = 1f
                )
                renderFrameStudioPreview()
            } else {
                _frameStudio.value = _frameStudio.value.copy(isLoading = false)
                showToast("无法读取所选照片")
            }
        }
    }

    private data class FrameDecodedSource(
        val file: File,
        val isRaw: Boolean,
        val baseBitmap: Bitmap,
        val cameraModel: String,
        val exifSummary: String,
        val dateText: String
    )

    private fun decodeFileForFrameStudio(file: File, isRaw: Boolean): FrameDecodedSource? {
        val baseBmp = if (isRaw) {
            val h = NativeFilmEngine.decodeRawToHandle(file, maxDim = 760, halfSize = true)
            if (h == 0L) return null
            val sz = NativeFilmEngine.getImageSize(h) ?: run {
                NativeFilmEngine.releaseHandle(h); return null
            }
            val b = Bitmap.createBitmap(sz.first, sz.second, argbConfig)
            val ok = NativeFilmEngine.render(h, DevelopSettings(), bypassOriginal = true, outBitmap = b)
            NativeFilmEngine.releaseHandle(h)
            if (!ok) { b.recycle(); return null }
            b
        } else {
            CameraUsbManager.decodeOrientedSampledBitmap(file, 760) ?: return null
        }
        return FrameDecodedSource(
            file = file,
            isRaw = isRaw,
            baseBitmap = baseBmp,
            cameraModel = ExifExporter.extractCameraModelLabel(file),
            exifSummary = ExifExporter.extractExifSummary(file),
            dateText = ExifExporter.extractCaptureDateText(file, _preferences.value.dateStampFormat)
        )
    }

    fun setFrameStudioStyle(style: FilmFrameStyle) {
        _frameStudio.value = _frameStudio.value.copy(
            selectedStyle = style,
            cropOffsetX = 0f,
            cropOffsetY = 0f,
            cropZoom = 1f
        )
        renderFrameStudioPreview()
    }

    fun setFrameWatermark(enabled: Boolean) {
        _frameStudio.value = _frameStudio.value.copy(showWatermark = enabled)
        renderFrameStudioPreview()
    }

    fun panZoomFrameStudio(deltaX: Float, deltaY: Float, zoomFactor: Float) {
        val cur = _frameStudio.value
        val nextZoom = (cur.cropZoom * zoomFactor).coerceIn(1f, 2.5f)
        val nextX = (cur.cropOffsetX + deltaX).coerceIn(-1f, 1f)
        val nextY = (cur.cropOffsetY + deltaY).coerceIn(-1f, 1f)
        if (nextZoom == cur.cropZoom && nextX == cur.cropOffsetX && nextY == cur.cropOffsetY) return
        _frameStudio.value = cur.copy(
            cropZoom = nextZoom,
            cropOffsetX = nextX,
            cropOffsetY = nextY
        )
        renderFrameStudioPreview()
    }

    fun resetFrameStudioCrop() {
        _frameStudio.value = _frameStudio.value.copy(cropOffsetX = 0f, cropOffsetY = 0f, cropZoom = 1f)
        renderFrameStudioPreview()
    }

    fun setFrameStudioCaption(caption: String) {
        _frameStudio.value = _frameStudio.value.copy(customCaption = caption.take(40))
        renderFrameStudioPreview()
    }

    fun setFrameStudioFilmIndex(filmIndex: Int) {
        _frameStudio.value = _frameStudio.value.copy(selectedFilmIndex = filmIndex)
        renderFrameStudioPreview()
    }

    fun updateFrameStudioDiy(transform: (DiyFrameConfig) -> DiyFrameConfig) {
        val next = transform(_frameStudio.value.diyFrame)
        _frameStudio.value = _frameStudio.value.copy(diyFrame = next)
        _editorState.value = _editorState.value.copy(settings = _editorState.value.settings.copy(diyFrame = next))
        renderFrameStudioPreview()
    }

    fun importDiyFramePng(uri: Uri) {
        workScope.launch {
            val savedPath = withContext(Dispatchers.IO) {
                runCatching {
                    val dir = File(appContext.filesDir, "diy_frames").apply { mkdirs() }
                    val dst = File(dir, "custom_frame_${System.currentTimeMillis()}.png")
                    appContext.openSource(uri)?.use { input ->
                        dst.outputStream().use { input.copyTo(it) }
                    } ?: return@runCatching null
                    dst.absolutePath
                }.getOrNull()
            }
            if (savedPath != null) {
                updateFrameStudioDiy { it.copy(customPngPath = savedPath) }
                _frameStudio.value = _frameStudio.value.copy(selectedStyle = FilmFrameStyle.DIY_CUSTOM)
                renderFrameStudioPreview()
                showToast("已导入自定义透明 PNG 边框")
            } else {
                showToast("无法读取所选 PNG 边框文件")
            }
        }
    }

    private fun renderFrameStudioPreview() {
        val baseBmp = frameSourcePreviewBitmap ?: return
        val fs = _frameStudio.value
        val stock = _filmStocks.value.firstOrNull { it.index == fs.selectedFilmIndex }

        frameRenderJob?.cancel()
        frameRenderJob = workScope.launch(Dispatchers.Default) {
            kotlinx.coroutines.delay(16)
            var sourceForFrame = baseBmp
            var tempFilmed: Bitmap? = null
            if (stock != null && fs.selectedFilmIndex >= 0) {
                val h = NativeFilmEngine.loadBitmapToHandle(baseBmp)
                if (h != 0L) {
                    try {
                        val b = Bitmap.createBitmap(baseBmp.width, baseBmp.height, argbConfig)
                        if (NativeFilmEngine.render(h, DevelopSettings(filmIndex = stock.index), false, b)) {
                            sourceForFrame = b
                            tempFilmed = b
                        } else {
                            b.recycle()
                        }
                    } finally {
                        NativeFilmEngine.releaseHandle(h)
                    }
                }
            }
            val meta = FrameMetadata(
                cameraModel = fs.cameraModel,
                exifSummary = fs.exifSummary,
                filmCode = stock?.codeLabel ?: "ORIGINAL",
                filmName = stock?.displayName ?: "Original",
                dateText = fs.dateText,
                customCaption = fs.customCaption,
                showWatermark = fs.showWatermark,
                cropOffsetX = fs.cropOffsetX,
                cropOffsetY = fs.cropOffsetY,
                cropZoom = fs.cropZoom,
                diyFrame = fs.diyFrame
            )
            val framed = FrameRenderer.applyFrame(appContext, sourceForFrame, fs.selectedStyle, meta)
            if (tempFilmed != null && tempFilmed !== framed) tempFilmed.recycle()
            _frameStudio.value = _frameStudio.value.copy(previewBitmap = framed)
        }
    }

    fun exportFrameStudioPhoto() {
        val srcFile = frameSourceFile ?: return
        val isRaw = frameSourceIsRaw
        val fs = _frameStudio.value
        val prefs = _preferences.value
        val stock = _filmStocks.value.firstOrNull { it.index == fs.selectedFilmIndex }

        workScope.launch {
            _frameStudio.value = _frameStudio.value.copy(isExporting = true)
            val res = withContext(Dispatchers.IO) {
                var fullBmp: Bitmap? = null
                try {
                    val bypassFilm = stock == null || fs.selectedFilmIndex < 0
                    val devSettings = if (bypassFilm) DevelopSettings() else DevelopSettings(filmIndex = stock!!.index)
                    fullBmp = if (isRaw) {
                        val h = NativeFilmEngine.decodeRawToHandle(srcFile, maxDim = 0, halfSize = false)
                        if (h == 0L) return@withContext Result.failure<Uri>(IllegalStateException("RAW 解码失败"))
                        val sz = NativeFilmEngine.getImageSize(h) ?: run {
                            NativeFilmEngine.releaseHandle(h)
                            return@withContext Result.failure(IllegalStateException("获取尺寸失败"))
                        }
                        val b = Bitmap.createBitmap(sz.first, sz.second, argbConfig)
                        val ok = NativeFilmEngine.render(h, devSettings, bypassOriginal = bypassFilm, outBitmap = b)
                        NativeFilmEngine.releaseHandle(h)
                        if (!ok) {
                            b.recycle()
                            return@withContext Result.failure(IllegalStateException("渲染失败"))
                        }
                        b
                    } else {
                        val decoded = CameraUsbManager.decodeOrientedSampledBitmap(srcFile, 0)
                            ?: return@withContext Result.failure(IllegalStateException("解码失败"))
                        if (bypassFilm) {
                            decoded
                        } else {
                            val h = NativeFilmEngine.loadBitmapToHandle(decoded)
                            decoded.recycle()
                            if (h == 0L) return@withContext Result.failure(IllegalStateException("显影加载失败"))
                            val sz = NativeFilmEngine.getImageSize(h) ?: run {
                                NativeFilmEngine.releaseHandle(h)
                                return@withContext Result.failure(IllegalStateException("获取尺寸失败"))
                            }
                            val b = Bitmap.createBitmap(sz.first, sz.second, argbConfig)
                            val ok = NativeFilmEngine.render(h, devSettings, bypassOriginal = false, outBitmap = b)
                            NativeFilmEngine.releaseHandle(h)
                            if (!ok) { b.recycle(); return@withContext Result.failure(IllegalStateException("显影失败")) }
                            b
                        }
                    }
                    ExifExporter.saveJpegWithPreferences(
                        context = appContext,
                        bitmap = fullBmp,
                        sourceFile = srcFile,
                        baseName = fs.sourceName.ifBlank { "CCD_FRAME" },
                        filmName = stock?.displayName ?: "Original",
                        filmCode = stock?.codeLabel ?: "ORIGINAL",
                        prefs = prefs,
                        dateStampEnabled = false,
                        frameStyle = fs.selectedStyle,
                        frameCaption = fs.customCaption,
                        showFrameWatermark = fs.showWatermark,
                        frameCropOffsetX = fs.cropOffsetX,
                        frameCropOffsetY = fs.cropOffsetY,
                        frameCropZoom = fs.cropZoom,
                        diyFrame = fs.diyFrame
                    )
                } finally {
                    fullBmp?.recycle()
                }
            }
            _frameStudio.value = _frameStudio.value.copy(isExporting = false)
            res.onSuccess { uri ->
                _lastExportedUri.value = uri
                showToast("已保存至相册 Pictures/CCD-Film")
            }.onFailure { e ->
                showToast("导出失败：${e.message}")
            }
        }
    }

    // --- Video Darkroom Studio ---

    fun openVideoUri(uri: Uri) {
        videoPlayJob?.cancel()
        videoSeekJob?.cancel()
        _activeTab.value = MainTab.VIDEO
        _videoStudio.value = _videoStudio.value.copy(isLoading = true, isPlaying = false)
        workScope.launch {
            val loaded = withContext(Dispatchers.IO) {
                NativeFilmEngine.ensureInitialized(appContext)
                val name = appContext.displayName(uri) ?: "VIDEO_${System.currentTimeMillis() % 10000}.mp4"
                val file = appContext.localFile(uri, name) ?: return@withContext null
                val info = VideoProcessor.probe(appContext, file) ?: return@withContext null
                val frame = VideoProcessor.extractPreviewFrame(appContext, file, 0L, 640)
                Triple(name.substringBeforeLast('.'), info, frame)
            }
            if (loaded != null) {
                val (name, info, frame) = loaded
                activeVideoInfo = info
                videoPreviewSourceBmp?.recycle()
                videoPreviewSourceBmp = frame
                _videoStudio.value = _videoStudio.value.copy(
                    sourcePath = info.file.absolutePath,
                    sourceName = name,
                    width = info.width,
                    height = info.height,
                    durationMs = info.durationMs,
                    fps = info.fps,
                    positionMs = 0L,
                    trimStartMs = 0L,
                    trimEndMs = info.durationMs,
                    isLoading = false,
                    isPlaying = false
                )
                renderVideoPreviewFrame()
            } else {
                _videoStudio.value = _videoStudio.value.copy(isLoading = false)
                showToast("无法读取所选视频文件")
            }
        }
    }

    fun seekVideoMs(ms: Long) {
        val info = activeVideoInfo ?: return
        val clamped = ms.coerceIn(0L, info.durationMs)
        _videoStudio.value = _videoStudio.value.copy(positionMs = clamped)
        videoSeekJob?.cancel()
        videoSeekJob = workScope.launch(Dispatchers.IO) {
            kotlinx.coroutines.delay(40)
            val frame = VideoProcessor.extractPreviewFrame(appContext, info.file, clamped, 640) ?: return@launch
            withContext(Dispatchers.Main.immediate) {
                videoPreviewSourceBmp?.recycle()
                videoPreviewSourceBmp = frame
                renderVideoPreviewFrame()
            }
        }
    }

    fun toggleVideoPlay() {
        val info = activeVideoInfo ?: return
        val next = !_videoStudio.value.isPlaying
        _videoStudio.value = _videoStudio.value.copy(isPlaying = next)
        videoPlayJob?.cancel()
        if (next) {
            videoPlayJob = workScope.launch(Dispatchers.IO) {
                var pos = _videoStudio.value.positionMs
                val endMs = _videoStudio.value.trimEndMs.takeIf { it > 0L } ?: info.durationMs
                val stepMs = 250L
                while (true) {
                    ensureActive()
                    pos += stepMs
                    if (pos >= endMs) pos = _videoStudio.value.trimStartMs.coerceIn(0L, info.durationMs)
                    val frame = VideoProcessor.extractPreviewFrame(appContext, info.file, pos, 540)
                    if (frame != null) {
                        withContext(Dispatchers.Main.immediate) {
                            videoPreviewSourceBmp?.recycle()
                            videoPreviewSourceBmp = frame
                            _videoStudio.value = _videoStudio.value.copy(positionMs = pos)
                            renderVideoPreviewFrame()
                        }
                    }
                    kotlinx.coroutines.delay(180)
                }
            }
        }
    }

    fun setVideoCategory(cat: FilmCategory) {
        _videoStudio.value = _videoStudio.value.copy(selectedCategory = cat)
    }

    fun selectVideoFilm(filmIndex: Int) {
        _videoStudio.value = _videoStudio.value.copy(settings = _videoStudio.value.settings.copy(filmIndex = filmIndex))
        renderVideoPreviewFrame()
    }

    fun updateVideoSettings(transform: (DevelopSettings) -> DevelopSettings) {
        _videoStudio.value = _videoStudio.value.copy(settings = transform(_videoStudio.value.settings))
        renderVideoPreviewFrame()
    }

    fun setVideoCompareOriginal(comparing: Boolean) {
        _videoStudio.value = _videoStudio.value.copy(isComparingOriginal = comparing)
        renderVideoPreviewFrame()
    }

    fun toggleVideoMute() {
        _videoStudio.value = _videoStudio.value.copy(muteAudio = !_videoStudio.value.muteAudio)
    }

    fun toggleVideo24fps() {
        _videoStudio.value = _videoStudio.value.copy(cinema24fps = !_videoStudio.value.cinema24fps)
    }

    fun setVideoTrimStart(ms: Long) {
        val cur = _videoStudio.value
        val end = cur.trimEndMs.takeIf { it > 0L } ?: cur.durationMs
        _videoStudio.value = cur.copy(trimStartMs = ms.coerceIn(0L, (end - 200L).coerceAtLeast(0L)))
    }

    fun setVideoTrimEnd(ms: Long) {
        val cur = _videoStudio.value
        _videoStudio.value = cur.copy(trimEndMs = ms.coerceIn((cur.trimStartMs + 200L).coerceAtMost(cur.durationMs), cur.durationMs))
    }

    private fun renderVideoPreviewFrame() {
        val src = videoPreviewSourceBmp ?: return
        val vs = _videoStudio.value
        videoRenderJob?.cancel()
        videoRenderJob = workScope.launch(Dispatchers.Default) {
            val h = NativeFilmEngine.loadBitmapToHandle(src)
            if (h == 0L) return@launch
            try {
                val out = Bitmap.createBitmap(src.width, src.height, argbConfig)
                if (NativeFilmEngine.render(h, vs.settings, vs.isComparingOriginal, out)) {
                    withContext(Dispatchers.Main.immediate) {
                        _videoStudio.value = _videoStudio.value.copy(previewBitmap = out)
                    }
                } else {
                    out.recycle()
                }
            } finally {
                NativeFilmEngine.releaseHandle(h)
            }
        }
    }

    fun exportVideo() {
        val info = activeVideoInfo ?: return
        if (_videoStudio.value.exportProgress != null) return
        videoPlayJob?.cancel()
        val vs = _videoStudio.value
        val stockName = _filmStocks.value.firstOrNull { it.index == vs.settings.filmIndex }?.shortName ?: "Film"
        _videoStudio.value = vs.copy(isPlaying = false, exportProgress = 0.01f, exportStatus = "准备渲染视频…")
        videoExportJob?.cancel()
        videoExportJob = workScope.launch {
            val res = try {
                VideoProcessor.exportFilmedVideo(
                    context = appContext,
                    info = info,
                    settings = vs.settings,
                    stockName = stockName,
                    trimStartMs = vs.trimStartMs,
                    trimEndMs = vs.trimEndMs,
                    muteAudio = vs.muteAudio,
                    cinema24fps = vs.cinema24fps,
                    onProgress = { p, msg ->
                        _videoStudio.value = _videoStudio.value.copy(exportProgress = p, exportStatus = msg)
                    }
                )
            } catch (_: kotlinx.coroutines.CancellationException) {
                _videoStudio.value = _videoStudio.value.copy(exportProgress = null, exportStatus = null)
                showToast("已取消视频导出")
                return@launch
            }
            _videoStudio.value = _videoStudio.value.copy(exportProgress = null, exportStatus = null)
            res.onSuccess { uri ->
                _lastExportedUri.value = uri
                showToast("胶片视频已保存")
            }.onFailure { e ->
                showToast("视频导出失败：${e.message}")
            }
        }
    }

    fun cancelVideoExport() {
        videoExportJob?.cancel()
        videoExportJob = null
    }

    // --- Batch Export Sheet ---

    fun openBatchExportSheet() {
        batchRecipe=null
        _showBatchExportSheet.value = true
        pickRandomBatchSample(
            filmIndex = _editorState.value.settings.filmIndex,
            printPaper = _editorState.value.settings.printPaper,
            dateStampEnabled = _preferences.value.defaultDateStamp
        )
    }

    fun closeBatchExportSheet() {
        _showBatchExportSheet.value = false
        batchPreviewJob?.cancel()
        batchSampleLoadJob?.cancel()
        if (batchSampleHandle != 0L) {
            NativeFilmEngine.releaseHandle(batchSampleHandle)
            batchSampleHandle = 0L
        }
        _batchPreviewBitmap.value = null
        _batchSamplePhoto.value = null
    }

    fun pickRandomBatchSample(
        filmIndex: Int,
        printPaper: PrintPaperProfile,
        dateStampEnabled: Boolean
    ) {
        latestBatchFilmIndex = filmIndex
        latestBatchPaper = printPaper
        latestBatchDateStamp = dateStampEnabled

        val ids = _batchSelectedIds.value
        val filtered = filteredCameraPhotos()
        val pool = if (ids.isNotEmpty()) usbPhotos.value.filter { it.id in ids } else filtered
        if (pool.isEmpty()) return

        val curId = _batchSamplePhoto.value?.id
        val candidates = if (pool.size > 1 && curId != null) pool.filter { it.id != curId } else pool
        val picked = candidates.random()
        _batchSamplePhoto.value = picked
        _isLoadingBatchPreview.value = true

        batchSampleLoadJob?.cancel()
        batchSampleLoadJob = workScope.launch {
            val loaded = withContext(Dispatchers.IO) {
                NativeFilmEngine.ensureInitialized(appContext)
                readCamera(picked,_preferences.value.preferRaw) { file,raw ->
                    val h = if (raw) {
                        NativeFilmEngine.decodeRawToHandle(file, maxDim = 640, halfSize = true)
                    } else {
                        val bmp = CameraUsbManager.decodeOrientedSampledBitmap(file, 640) ?: return@readCamera null
                        val id = NativeFilmEngine.loadBitmapToHandle(bmp)
                        bmp.recycle()
                        id
                    }
                    if (h == 0L) return@readCamera null
                    if (!_showBatchExportSheet.value) {
                        NativeFilmEngine.releaseHandle(h)
                        return@readCamera null
                    }
                    val dateStr = ExifExporter.extractCaptureDateText(file, _preferences.value.dateStampFormat)
                    h to Triple(dateStr,ExifExporter.extractCameraModelLabel(file),ExifExporter.extractExifSummary(file))
                }
            }
            if (loaded != null) {
                if (!_showBatchExportSheet.value) {
                    NativeFilmEngine.releaseHandle(loaded.first)
                    return@launch
                }
                if (batchSampleHandle != 0L) NativeFilmEngine.releaseHandle(batchSampleHandle)
                batchSampleHandle = loaded.first
                batchSampleDateText = loaded.second.first
                batchSampleCamera = loaded.second.second
                batchSampleExif = loaded.second.third
                _isLoadingBatchPreview.value = false
                renderBatchSamplePreview(latestBatchFilmIndex, latestBatchPaper, latestBatchDateStamp)
            } else {
                _isLoadingBatchPreview.value = false
            }
        }
    }

    fun renderBatchSamplePreview(
        filmIndex: Int,
        printPaper: PrintPaperProfile,
        dateStampEnabled: Boolean
    ) {
        latestBatchFilmIndex = filmIndex
        latestBatchPaper = printPaper
        latestBatchDateStamp = dateStampEnabled

        val h = batchSampleHandle
        if (h == 0L) return
        val recipe = batchRecipe
        val settings=(recipe?.settings ?: DevelopSettings()).copy(filmIndex=filmIndex,printPaper=printPaper,dateStampEnabled=dateStampEnabled)
        batchPreviewJob?.cancel()
        batchPreviewJob = workScope.launch(Dispatchers.Default) {
            val a=settings.adjustments
            val face=if(a.smooth>0 || a.slim>0 || a.jawTrim>0) detectFace(h) else null
            val bmp=PhotoEditor.renderSource(h,a,face,false) { src,out ->
                NativeFilmEngine.renderRecipe(appContext,recipe?.cube,src,settings,out)
            }
            if (bmp!=null) {
                if (dateStampEnabled && batchSampleDateText.isNotEmpty()) {
                    ExifExporter.drawDateStamp(bmp, batchSampleDateText)
                }
                val previewStock=_filmStocks.value.firstOrNull { it.index==filmIndex }
                val framed=FrameRenderer.applyFrame(appContext,bmp,settings.frameStyle,FrameMetadata(cameraModel=batchSampleCamera,exifSummary=batchSampleExif,filmCode=previewStock?.codeLabel ?: recipe?.filmName.orEmpty(),filmName=previewStock?.displayName ?: recipe?.filmName.orEmpty(),dateText=batchSampleDateText,cropOffsetX=a.frameX,cropOffsetY=a.frameY,cropZoom=a.frameZoom))
                if(framed!==bmp) bmp.recycle()
                withContext(Dispatchers.Main.immediate) { ensureActive(); _batchPreviewBitmap.value=framed }
            }
        }
    }

    fun toggleFavoriteFilm(filmKey: String) {
        updatePreferences { prefs ->
            val cur = prefs.favoriteFilmKeys
            val next = if (filmKey in cur) cur - filmKey else cur + filmKey
            prefs.copy(favoriteFilmKeys = next)
        }
    }

    fun toggleFavoritePaper(paper: PrintPaperProfile) {
        if (paper == PrintPaperProfile.STANDARD) return
        updatePreferences { prefs ->
            val cur = prefs.favoritePaperNames
            val next = if (paper.name in cur) cur - paper.name else cur + paper.name
            prefs.copy(favoritePaperNames = next)
        }
    }

    fun selectAllBatch() {
        _batchSelectedIds.value = filteredCameraPhotos().map { it.id }.toSet()
    }

    fun updatePreferences(transform: (AppPreferences) -> AppPreferences) {
        val updated = transform(_preferences.value)
        _preferences.value = updated
        settingsRepo.save(updated)
        val srcFile = activeSourceFile
        if (srcFile != null && _editorState.value.activePhoto != null) {
            workScope.launch {
                val dateStr = withContext(Dispatchers.IO) {
                    ExifExporter.extractCaptureDateText(srcFile, updated.dateStampFormat)
                }
                _editorState.value = _editorState.value.copy(captureDateText = dateStr)
                triggerRender()
            }
        }
    }

    fun clearLocalCache() {
        workScope.launch(Dispatchers.IO) {
            val freed = settingsRepo.clearCache()
            _cacheSizeBytes.value = settingsRepo.computeCacheBytes()
            val mb = String.format("%.1f MB", freed / (1024.0 * 1024.0))
            showToast("已清理缓存 $mb")
        }
    }

    fun scanUsbCamera() {
        workScope.launch {
            _batchSelectedIds.value=emptySet()
            thumbCache.evictAll(); _thumbnails.value=emptyMap()
            usbManager.connectAndScan(savedTree = _preferences.value.lastSafTreeUri?.let(Uri::parse))
        }
    }

    fun openSafCameraFolder(treeUri: Uri) {
        workScope.launch {
            appContext.keepAccess(treeUri)
            updatePreferences { it.copy(lastSafTreeUri = treeUri.toString()) }
            usbManager.connectSafTree(treeUri)
        }
    }

    fun requestThumbnail(item: CameraPhotoItem) {
        if (thumbCache.get(item.id) != null || !thumbLoading.add(item.id)) return
        workScope.launch(Dispatchers.IO) {
            try {
                val bmp = try { usbManager.loadThumbnail(item) }
                    catch(e:kotlinx.coroutines.CancellationException) { throw e }
                    catch(_:Exception) { null }
                if (bmp != null && usbPhotos.value.firstOrNull()?.scanGeneration==item.scanGeneration) {
                    thumbCache.put(item.id, bmp)
                    _thumbnails.value = thumbCache.snapshot()
                }
            } finally {
                thumbLoading.remove(item.id)
            }
        }
    }

    fun toggleBatchSelect(itemId: String) {
        val cur = _batchSelectedIds.value
        _batchSelectedIds.value = if (itemId in cur) cur - itemId else cur + itemId
    }

    fun clearBatchSelection() {
        _batchSelectedIds.value = emptySet()
    }

    fun selectCategory(category: FilmCategory) {
        _editorState.value = _editorState.value.copy(selectedCategory = category)
    }

    fun openCameraPhoto(item: CameraPhotoItem) {
        persistActivePhotoSettings()
        val filtered = filteredCameraPhotos()
        val list = if (filtered.any { it.id == item.id }) filtered else usbPhotos.value
        val idx = list.indexOfFirst { it.id == item.id }
        val key = photoCatalogKey(item)
        val savedEntry = _catalogEntries.value[key]
        val initialSettings = savedEntry?.settings ?: _editorState.value.settings.copy(adjustments = com.lx3.mfilm.model.PhotoAdjustments())
        restoredPhotoKey = key
        val epoch = ++openPhotoEpoch
        detectionJob?.cancel()
        openPhotoJob?.cancel()
        renderJob?.cancel()
        prefetchJob?.cancel()
        if(previewHandle!=0L) NativeFilmEngine.releaseHandle(previewHandle)
        previewHandle=0L
        activeSourceFile=null
        clearEditHistory()
        // Stage 0 (0ms): immediately show cached grid thumbnail instead of black screen
        val cachedThumb = thumbCache.get(item.id)
        openPhotoJob = workScope.launch {
            _editorState.value = _editorState.value.copy(
                activePhoto = item,
                activePhotoIndex = idx,
                totalCameraPhotos = list.size,
                isLoadingPhoto = true, face = null, detectingFace = false, embeddedPreview = false,
                sourceDimensions = "", cameraModelLabel = "", isRawPipeline = false,
                isImmersiveMode = false,
                canUndo = false, canRedo = false,
                settings = initialSettings,
                previewBitmap = cachedThumb,
                statusToast = null
            )
            val preferRaw = _preferences.value.preferRaw

            // Stage 1 (~0.3s): fast HD embedded preview JPEG for USB/SAF RAW so user can grade immediately!
            if (preferRaw && item.hasRaw && (item.sourceType == PhotoSourceType.USB_MSC || item.sourceType == PhotoSourceType.SAF_TREE)) {
                val fastBmp = withContext(Dispatchers.IO) {
                    NativeFilmEngine.ensureInitialized(appContext)
                    usbManager.extractFastRawPreviewBitmap(item)
                }
                if (fastBmp != null) {
                    if (epoch != openPhotoEpoch || _editorState.value.activePhoto == null) {
                        fastBmp.recycle()
                        return@launch
                    }
                    val fastHandle = withContext(Dispatchers.Default) {
                        val h = NativeFilmEngine.loadBitmapToHandle(fastBmp)
                        fastBmp.recycle()
                        h
                    }
                    if (fastHandle != 0L) {
                        if (epoch != openPhotoEpoch || _editorState.value.activePhoto == null) {
                            NativeFilmEngine.releaseHandle(fastHandle)
                            return@launch
                        }
                        if (previewHandle != 0L) NativeFilmEngine.releaseHandle(previewHandle)
                        previewHandle = fastHandle
                        val fsz = NativeFilmEngine.getImageSize(fastHandle)
                        _editorState.value = _editorState.value.copy(
                            isLoadingPhoto = false,
                            embeddedPreview = true,
                            isRawPipeline = false,
                            sourceDimensions = if (fsz != null) "${fsz.first}×${fsz.second} · 极速预览" else "极速预览"
                        )
                        triggerRender()
                    }
                }
            }

            // Stage 2: transfer & decode full 16-bit RAW in background and seamlessly upgrade previewHandle
            val loaded = loadPreview {
                readCamera(item,preferRaw,::decodeSourceForPreview)
            }
            if (epoch != openPhotoEpoch || _editorState.value.activePhoto == null) {
                if (loaded != null && loaded.handle != 0L) NativeFilmEngine.releaseHandle(loaded.handle)
                return@launch
            }
            if (loaded == null) {
                if (previewHandle == 0L) {
                    _editorState.value = _editorState.value.copy(
                        isLoadingPhoto = false,
                        statusToast = "无法读取 ${item.badgeText}。请检查连接、文件完整性或 RAW 压缩模式"
                    )
                }
            } else {
                commitLoadedPreview(loaded)
                if (item.hasRaw && preferRaw && !loaded.isRaw) showToast("RAW 无法解码，已使用兼容图像")
                _editorState.value = _editorState.value.copy(
                    isLoadingPhoto = false,
                    embeddedPreview = false,
                    face = null, detectingFace = true,
                    isRawPipeline = loaded.isRaw,
                    cameraModelLabel = loaded.cameraModel,
                    exifSummary = loaded.exifSummary,
                    sourceDimensions = loaded.dimensions,
                    captureDateText = loaded.captureDate
                )
                triggerRender()
                if (_editorState.value.isFilmMatrixMode) refreshFilmMatrixThumbs()
                detectAfterPreview(loaded.handle,epoch)
                prefetchNextPhoto(list, idx, epoch)
            }
        }
    }

    private fun prefetchNextPhoto(list: List<CameraPhotoItem>, curIdx: Int, epoch: Long) {
        val nextItem = list.getOrNull(curIdx + 1) ?: return
        prefetchJob?.cancel()
        prefetchJob = workScope.launch(Dispatchers.IO) {
            kotlinx.coroutines.delay(650)
            if (epoch != openPhotoEpoch || _editorState.value.activePhoto == null) return@launch
            runCatching { usbManager.prefetchPhoto(nextItem) }
        }
    }

    fun useEmbeddedPreview() {
        val state=_editorState.value
        val item=state.activePhoto ?: return
        if(state.isLoadingPhoto || state.previewBitmap!=null || !item.hasRaw) return
        val epoch=++openPhotoEpoch
        _editorState.value=state.copy(isLoadingPhoto=true,statusToast=null)
        openPhotoJob=workScope.launch {
            val loaded=loadPreview {
                val raw=if(item.localUri!=null) appContext.localFile(item.localUri,item.rawPath ?: item.baseName)
                    else usbManager.materializePhotoFile(item,true)?.takeIf { it.second }?.first
                val bytes=raw?.let(NativeFilmEngine::embeddedJpeg) ?: return@loadPreview null
                val dir=File(appContext.cacheDir,"local_cache").apply { mkdirs() }
                val file=File.createTempFile("embedded_",".jpg",dir)
                file.writeBytes(bytes)
                decodeSourceForPreview(file,false)
            }
            if(epoch!=openPhotoEpoch) {
                loaded?.let { NativeFilmEngine.releaseHandle(it.handle) }
                return@launch
            }
            if(loaded==null) {
                _editorState.value=state.copy(statusToast="没有可读取的内嵌 JPEG，请尝试相机配对的 JPEG")
                return@launch
            }
            commitLoadedPreview(loaded)
            _editorState.value=state.copy(embeddedPreview=true,detectingFace=true,statusToast=null,
                settings=state.settings.copy(adjustments=com.lx3.mfilm.model.PhotoAdjustments()),
                sourceDimensions=loaded.dimensions,captureDateText=loaded.captureDate)
            triggerRender()
            detectAfterPreview(loaded.handle,epoch)
        }
    }

    fun navigatePhoto(delta: Int) {
        val filtered = filteredCameraPhotos()
        val list = if (filtered.isNotEmpty()) filtered else usbPhotos.value
        val activeId = _editorState.value.activePhoto?.id ?: return
        val curIdx = list.indexOfFirst { it.id == activeId }
        if (list.isEmpty() || curIdx < 0) return
        val nextIdx = curIdx + delta
        if (nextIdx in list.indices) {
            openCameraPhoto(list[nextIdx])
        }
    }

    fun openLocalUri(uri: Uri) {
        val epoch = ++openPhotoEpoch
        detectionJob?.cancel()
        openPhotoJob?.cancel()
        renderJob?.cancel()
        if(previewHandle!=0L) NativeFilmEngine.releaseHandle(previewHandle)
        previewHandle=0L
        activeSourceFile=null
        clearEditHistory()
        openPhotoJob = workScope.launch {
            val name = appContext.displayName(uri) ?: "LOCAL_${System.currentTimeMillis() % 10000}.jpg"
            val ext = name.substringAfterLast('.', "").lowercase()
            val isRaw = ext in ALL_RAW_EXTS
            val base = name.substringBeforeLast('.')

            val item = CameraPhotoItem(
                id = "local:$uri",
                baseName = base,
                folderName = "本机相册",
                sourceType = PhotoSourceType.LOCAL_URI,
                rawPath = if (isRaw) name else null,
                jpgPath = if (!isRaw) name else null,
                localUri = uri
            )

            _editorState.value = _editorState.value.copy(
                activePhoto = item,
                activePhotoIndex = -1,
                totalCameraPhotos = 0,
                isLoadingPhoto = true, face = null, detectingFace = false, embeddedPreview = false,
                sourceDimensions = "", cameraModelLabel = "", isRawPipeline = false,
                isImmersiveMode = false,
                canUndo = false, canRedo = false,
                previewBitmap = null,
                statusToast = null
            )

            val loaded = loadPreview {
                val cached = appContext.localFile(uri, name) ?: return@loadPreview null
                decodeSourceForPreview(cached, isRaw) ?: decodeSourceForPreview(cached,!isRaw)
            }

            if (epoch != openPhotoEpoch || _editorState.value.activePhoto == null) {
                if (loaded != null && loaded.handle != 0L) NativeFilmEngine.releaseHandle(loaded.handle)
                return@launch
            }
            if (loaded == null) {
                _editorState.value = _editorState.value.copy(
                    isLoadingPhoto = false,
                    statusToast = "无法解码所选照片"
                )
            } else {
                commitLoadedPreview(loaded)
                _editorState.value = _editorState.value.copy(
                    isLoadingPhoto = false,
                    face = null, detectingFace = true,
                    settings = _editorState.value.settings.copy(adjustments = com.lx3.mfilm.model.PhotoAdjustments()),
                    isRawPipeline = loaded.isRaw,
                    cameraModelLabel = loaded.cameraModel,
                    exifSummary = loaded.exifSummary,
                    sourceDimensions = loaded.dimensions,
                    captureDateText = loaded.captureDate
                )
                triggerRender()
                if (_editorState.value.isFilmMatrixMode) refreshFilmMatrixThumbs()
                detectAfterPreview(loaded.handle,epoch)
            }
        }
    }

    private data class LoadedPreviewMeta(
        val file: File,
        val handle: Long,
        val isRaw: Boolean,
        val dimensions: String,
        val captureDate: String,
        val cameraModel: String,
        val exifSummary: String
    )

    private suspend fun loadPreview(decode:suspend ()->LoadedPreviewMeta?):LoadedPreviewMeta? {
        var pending:LoadedPreviewMeta?=null
        try {
            withContext(Dispatchers.IO) {
                NativeFilmEngine.ensureInitialized(appContext)
                pending=decode()
            }
            return pending.also { pending=null }
        } catch(e:kotlinx.coroutines.CancellationException) { throw e }
        catch(_:Exception) { return null }
        finally { pending?.let { NativeFilmEngine.releaseHandle(it.handle) } }
    }

    private fun decodeSourceForPreview(file: File, isRaw: Boolean): LoadedPreviewMeta? {
        val handle = if (isRaw) {
            NativeFilmEngine.decodeRawToHandle(file, maxDim = 1440, halfSize = true)
        } else {
            val bmp = CameraUsbManager.decodeOrientedSampledBitmap(file, 1440) ?: return null
            val h = NativeFilmEngine.loadBitmapToHandle(bmp)
            bmp.recycle()
            h
        }
        if (handle == 0L) return null
        try {
        val sz = NativeFilmEngine.getImageSize(handle)
        val dimText = if (sz != null) "${sz.first}×${sz.second}" else ""
        val parsed = ExifExporter.extractAllMeta(file, _preferences.value.dateStampFormat)
        return LoadedPreviewMeta(file, handle, isRaw, dimText, parsed.dateText, parsed.cameraModel, parsed.exifSummary)
        } catch(e:Exception) { NativeFilmEngine.releaseHandle(handle); throw e }
    }

    private fun detectAfterPreview(handle:Long,epoch:Long) {
        detectionJob=workScope.launch {
            kotlinx.coroutines.delay(300)
            if (epoch != openPhotoEpoch || handle != previewHandle) return@launch
            val face=withContext(detectionDispatcher) { detectFace(handle) }
            if(epoch==openPhotoEpoch && handle==previewHandle)
                _editorState.value=_editorState.value.copy(face=face,detectingFace=false)
        }
    }

    private fun detectFace(handle: Long): FaceRegion? {
        val mini = NativeFilmEngine.createMiniHandle(handle, 1024)
        return try {
            NativeFilmEngine.getImageSize(mini)?.let { (w,h) ->
                val bmp = Bitmap.createBitmap(w,h,argbConfig)
                try {
                    if (NativeFilmEngine.render(mini, DevelopSettings(), true, bmp)) {
                        try { PhotoEditor.locateFace(appContext, bmp) }
                        catch (e: Exception) { logDetectionFailure(e); null }
                        catch (e: UnsatisfiedLinkError) { logDetectionFailure(e); null }
                    } else null
                } finally { bmp.recycle() }
            }
        } finally { if (mini != 0L) NativeFilmEngine.releaseHandle(mini) }
    }

    private fun commitLoadedPreview(loaded: LoadedPreviewMeta) {
        if (previewHandle != 0L) {
            NativeFilmEngine.releaseHandle(previewHandle)
        }
        previewHandle = loaded.handle
        activeSourceFile = loaded.file
        activeSourceIsRaw = loaded.isRaw
    }

    fun selectSceneTag(tag: String?) {
        val cur = _editorState.value
        val next = if (cur.selectedSceneTag == tag) null else tag
        _editorState.value = cur.copy(selectedSceneTag = next)
    }

    fun toggleFilmMatrixMode() {
        val next = !_editorState.value.isFilmMatrixMode
        _editorState.value = _editorState.value.copy(isFilmMatrixMode = next)
        if (next) refreshFilmMatrixThumbs()
    }

    private fun refreshFilmMatrixThumbs() {
        val handle = previewHandle
        if (handle == 0L) return
        val stocks = _filmStocks.value
        matrixThumbJob?.cancel()
        matrixThumbJob = workScope.launch(Dispatchers.Default) {
            val mini = NativeFilmEngine.createMiniHandle(handle, 150)
            if (mini == 0L) return@launch
            try {
                val (w, h) = NativeFilmEngine.getImageSize(mini) ?: return@launch
                val results = LinkedHashMap<Int, Bitmap>(stocks.size)
                for (stock in stocks) {
                    ensureActive()
                    val bmp = Bitmap.createBitmap(w, h, argbConfig)
                    val s = DevelopSettings(filmIndex = stock.index)
                    if (NativeFilmEngine.render(mini, s, false, bmp)) {
                        results[stock.index] = bmp
                    } else {
                        bmp.recycle()
                    }
                }
                withContext(Dispatchers.Main.immediate) {
                    _filmPreviewThumbs.value = results
                }
            } finally {
                NativeFilmEngine.releaseHandle(mini)
            }
        }
    }

    fun closeEditor() {
        persistActivePhotoSettings()
        restoredPhotoKey = null
        openPhotoEpoch++
        detectionJob?.cancel()
        openPhotoJob?.cancel()
        renderJob?.cancel()
        matrixThumbJob?.cancel()
        prefetchJob?.cancel()
        _filmPreviewThumbs.value = emptyMap()
        if (previewHandle != 0L) {
            NativeFilmEngine.releaseHandle(previewHandle)
            previewHandle = 0L
        }
        activeSourceFile = null
        activeSourceIsRaw = false
        clearEditHistory()
        _editorState.value = _editorState.value.copy(
            activePhoto = null,
            previewBitmap = null,
            isLoadingPhoto = false,
            isComparingOriginal = false,
            isImmersiveMode = false,
            canUndo = false,
            canRedo = false,
            panelMode = EditorPanelMode.FILM
        )
    }

    fun setPanelMode(mode: EditorPanelMode) {
        _editorState.value = _editorState.value.copy(panelMode = mode, isImmersiveMode = false)
    }

    fun toggleImmersiveMode() {
        _editorState.value = _editorState.value.copy(isImmersiveMode = !_editorState.value.isImmersiveMode)
    }

    fun selectFilm(filmIndex: Int) {
        val cur = _editorState.value
        if (cur.settings.filmIndex == filmIndex) return
        recordHistoryBefore(cur.settings, coalesce = false)
        _editorState.value = cur.copy(
            settings = cur.settings.copy(filmIndex = filmIndex),
            canUndo = undoStack.isNotEmpty(),
            canRedo = redoStack.isNotEmpty()
        )
        persistActivePhotoSettings()
        triggerRender()
    }

    fun updateSettings(transform: (DevelopSettings) -> DevelopSettings) {
        val cur = _editorState.value
        val settings = transform(cur.settings)
        if (settings == cur.settings) return
        recordHistoryBefore(cur.settings, coalesce = true)
        _editorState.value = cur.copy(
            settings = settings,
            canUndo = undoStack.isNotEmpty(),
            canRedo = redoStack.isNotEmpty()
        )
        persistActivePhotoSettings()
        triggerRender()
    }

    fun resetAdjustments() {
        val cur = _editorState.value
        val next = DevelopSettings(
            filmIndex = cur.settings.filmIndex,
            dateStampEnabled = _preferences.value.defaultDateStamp
        )
        if (next == cur.settings) return
        recordHistoryBefore(cur.settings, coalesce = false)
        _editorState.value = cur.copy(
            settings = next,
            canUndo = undoStack.isNotEmpty(),
            canRedo = redoStack.isNotEmpty()
        )
        persistActivePhotoSettings()
        triggerRender()
    }

    fun setCompareOriginal(comparing: Boolean) {
        val cur = _editorState.value
        if (cur.isComparingOriginal == comparing) return
        _editorState.value = cur.copy(isComparingOriginal = comparing)
        triggerRender()
    }

    fun showToast(msg: String) {
        _editorState.value = _editorState.value.copy(statusToast = msg)
    }

    fun clearToast() {
        _editorState.value = _editorState.value.copy(statusToast = null)
        _lastExportedUri.value = null
    }

    fun importCubeLut(uri: Uri) {
        workScope.launch {
            val res = withContext(Dispatchers.IO) {
                NativeFilmEngine.ensureInitialized(appContext)
                val bytes = appContext.openSource(uri)?.use { it.readBytes() }
                    ?: return@withContext Result.failure<String>(IllegalStateException("无法读取 .cube 文件"))
                NativeFilmEngine.loadCustomCube(bytes)
            }
            res.onSuccess { title ->
                val cleanTitle = title.ifBlank { appContext.displayName(uri)?.substringBeforeLast('.') ?: "Custom LUT" }
                val customStock = FilmStock(
                    index = -1,
                    key = "custom_cube",
                    brand = "CUSTOM",
                    displayName = cleanTitle,
                    shortName = cleanTitle.take(12),
                    codeLabel = cleanTitle.uppercase().take(10),
                    isoLabel = "LUT",
                    subtitle = "自定义 .cube 3D-LUT",
                    tags = listOf("#自定义", "#LUT"),
                    category = FilmCategory.CINEMA,
                    engineBadge = ".CUBE",
                    accentColor = Color(0xFF4DD0E1),
                    canisterBg = Color(0xFF1E3A42),
                    canisterStripe = Color(0xFF4DD0E1),
                    isCustom = true
                )
                val baseList = _filmStocks.value.filterNot { it.isCustom }
                _filmStocks.value = listOf(customStock) + baseList
                _editorState.value = _editorState.value.copy(
                    selectedCategory = FilmCategory.ALL,
                    settings = _editorState.value.settings.copy(filmIndex = -1),
                    statusToast = "已导入 LUT：$cleanTitle"
                )
                triggerRender()
            }.onFailure { e ->
                showToast("导入失败：${e.message}")
            }
        }
    }

    private fun triggerRender() {
        val handle = previewHandle
        if (handle == 0L) return
        val state = _editorState.value
        val stock = _filmStocks.value.firstOrNull { it.index == state.settings.filmIndex }
            ?: _filmStocks.value.first()

        renderJob?.cancel()
        renderJob = workScope.launch(previewDispatcher) {
            val outBmp=PhotoEditor.renderSource(handle,state.settings.adjustments,state.face,state.isComparingOriginal) { src,out ->
                NativeFilmEngine.render(src,state.settings,state.isComparingOriginal,out)
            }
            if (outBmp!=null) {
                if (!coroutineContext[Job]!!.isActive) { outBmp.recycle(); return@launch }
                if (state.settings.dateStampEnabled && !state.isComparingOriginal && state.captureDateText.isNotEmpty()) {
                    ExifExporter.drawDateStamp(outBmp, state.captureDateText)
                }
                val finalBmp = if (state.settings.frameStyle != FilmFrameStyle.NONE && !state.isComparingOriginal) {
                    val framed = FrameRenderer.applyFrame(
                        appContext,
                        outBmp,
                        state.settings.frameStyle,
                        FrameMetadata(
                            cameraModel = state.cameraModelLabel,
                            exifSummary = state.exifSummary,
                            filmCode = stock.codeLabel,
                            filmName = stock.displayName,
                            dateText = state.captureDateText,
                            cropZoom = state.settings.adjustments.frameZoom, cropOffsetX = state.settings.adjustments.frameX, cropOffsetY = state.settings.adjustments.frameY,
                            diyFrame = state.settings.diyFrame
                        )
                    )
                    if (framed !== outBmp) outBmp.recycle()
                    framed
                } else {
                    outBmp
                }
                var published = false
                try {
                    withContext(Dispatchers.Main.immediate) {
                        ensureActive()
                        _editorState.value = _editorState.value.copy(previewBitmap = finalBmp)
                        published = true
                    }
                } finally { if (!published) finalBmp.recycle() }
            }
        }
    }

    fun exportCurrentPhoto() {
        val photo = _editorState.value.activePhoto ?: return
        if (_editorState.value.isLoadingPhoto || _editorState.value.previewBitmap==null || _editorState.value.isExporting) return
        val srcFile = activeSourceFile ?: return
        val isRaw = activeSourceIsRaw
        val settings = _editorState.value.settings
        val face = _editorState.value.face
        val prefs = _preferences.value
        val stock = _filmStocks.value.firstOrNull { it.index == settings.filmIndex }
            ?: _filmStocks.value.first()

        workScope.launch {
            _editorState.value = _editorState.value.copy(isExporting = true, statusToast = null)
            val result = withContext(Dispatchers.IO) {
                exportFileFullResolution(srcFile, isRaw, photo.baseName, settings, stock, prefs, face = face)
            }
            result.onSuccess { uri ->
                _lastExportedUri.value = uri
                _editorState.value = _editorState.value.copy(
                    isExporting = false,
                    statusToast = "已保存至相册 Pictures/CCD-Film"
                )
            }.onFailure { e ->
                _editorState.value = _editorState.value.copy(
                    isExporting = false,
                    statusToast = "导出失败：${e.message}"
                )
            }
        }
    }

    fun exportBatchWithFilm(
        filmIndex: Int,
        printPaper: PrintPaperProfile,
        dateStampEnabled: Boolean,
        subFolder: String = "",
        frameStyle: FilmFrameStyle = FilmFrameStyle.NONE,
        useOwnSettings: Boolean = false,
        groupByStarFolder: Boolean = false
    ) {
        val ids = _batchSelectedIds.value
        val allPhotos = usbPhotos.value
        val items = if (ids.isNotEmpty()) allPhotos.filter { it.id in ids } else filteredCameraPhotos(allPhotos)
        if (items.isEmpty()) return

        val recipe=batchRecipe
        val entriesSnapshot = _catalogEntries.value
        closeBatchExportSheet()
        val fallbackSettings = (recipe?.settings ?: DevelopSettings()).copy(
            filmIndex = filmIndex,
            printPaper = printPaper,
            frameStyle = recipe?.settings?.frameStyle ?: frameStyle,
            dateStampEnabled = dateStampEnabled
        )
        val prefs = _preferences.value
        val baseStock = _filmStocks.value.firstOrNull { it.index == filmIndex } ?: _filmStocks.value.first()
        val fallbackStock = if(filmIndex==-1 && recipe?.filmName!=null) baseStock.copy(index=-1,displayName=recipe.filmName,shortName=recipe.filmName,codeLabel=recipe.filmName.take(10)) else baseStock
        val label = if (useOwnSettings) "各自参数" else (recipe?.name ?: if (printPaper == PrintPaperProfile.STANDARD) fallbackStock.shortName else "${fallbackStock.shortName} · ${printPaper.shortLabel}")
        val cleanFolder = subFolder.trim()

        batchExportJob?.cancel()
        batchExportJob = workScope.launch {
            var okCount = 0
            var cancelled = false
            try {
                for ((idx, item) in items.withIndex()) {
                    ensureActive()
                    _batchProgress.value = "正在显影 ${idx + 1}/${items.size} · ${item.baseName}"
                    val entry = entriesSnapshot[photoCatalogKey(item)]
                    val itemSettings = if (useOwnSettings && entry?.settings != null) entry.settings else fallbackSettings
                    val itemCube = if (useOwnSettings && entry?.settings != null) entry.cube else recipe?.cube
                    val itemStock = _filmStocks.value.firstOrNull { it.index == itemSettings.filmIndex } ?: fallbackStock
                    val targetFolder = if (groupByStarFolder) {
                        val starSlug = if ((entry?.rating ?: 0) > 0) "${entry!!.rating}星" else "未标星"
                        if (cleanFolder.isNotEmpty()) "${cleanFolder}_$starSlug" else starSlug
                    } else cleanFolder
                    val ok = try { withContext(Dispatchers.IO) {
                        NativeFilmEngine.ensureInitialized(appContext)
                        readCamera(item,prefs.preferRaw) { file,raw ->
                            val exported=exportFileFullResolution(
                                file, raw, item.baseName, itemSettings, itemStock, prefs, targetFolder, cube=itemCube, detectPortrait=true
                            )
                            if(exported.exceptionOrNull() is DecodeFailure) null else exported.isSuccess
                        } ?: false
                    }
                    } catch(e:kotlinx.coroutines.CancellationException) { throw e } catch(e:Exception) { false }
                    if (ok) okCount++
                }
            } catch (_: kotlinx.coroutines.CancellationException) {
                cancelled = true
            } finally {
                _batchProgress.value = null
                _batchSelectedIds.value = emptySet()
                batchExportJob = null
                val folderNote = if (cleanFolder.isNotEmpty()) " → $cleanFolder" else ""
                if (cancelled) {
                    showToast("已取消批量导出，已完成 $okCount/${items.size} 张")
                } else {
                    showToast("已导出 $okCount/${items.size} 张 ($label)$folderNote")
                }
            }
        }
    }

    private class DecodeFailure : IllegalStateException("全分辨率解码失败")

    private fun exportFileFullResolution(
        srcFile: File,
        isRaw: Boolean,
        baseName: String,
        settings: DevelopSettings,
        stock: FilmStock,
        prefs: AppPreferences,
        subFolder: String = "",
        face: FaceRegion? = null, cube:String? = null, detectPortrait:Boolean=false
    ): Result<Uri> {
        var fullHandle = 0L
        var outBmp: Bitmap? = null
        return try {
            fullHandle = if (isRaw) {
                NativeFilmEngine.decodeRawToHandle(srcFile, maxDim = 0, halfSize = false)
            } else {
                val decoded = CameraUsbManager.decodeOrientedSampledBitmap(srcFile, 0)
                    ?: return Result.failure(DecodeFailure())
                val h = NativeFilmEngine.loadBitmapToHandle(decoded)
                decoded.recycle()
                h
            }
            if (fullHandle == 0L) {
                return Result.failure(DecodeFailure())
            }
            val a=settings.adjustments
            val detected=if(detectPortrait && (a.smooth>0 || a.slim>0 || a.jawTrim>0)) detectFace(fullHandle) else face
            outBmp=PhotoEditor.renderSource(fullHandle,a,detected,false) { src,out ->
                NativeFilmEngine.renderRecipe(appContext,cube,src,settings,out)
            } ?: return Result.failure(IllegalStateException("显影渲染失败"))
            ExifExporter.saveJpegWithPreferences(
                context = appContext,
                bitmap = outBmp,
                sourceFile = srcFile,
                baseName = baseName,
                filmName = stock.displayName,
                filmCode = stock.codeLabel,
                prefs = prefs,
                dateStampEnabled = settings.dateStampEnabled,
                frameStyle = settings.frameStyle,
                frameCropZoom = settings.adjustments.frameZoom, frameCropOffsetX = settings.adjustments.frameX, frameCropOffsetY = settings.adjustments.frameY,
                diyFrame = settings.diyFrame,
                subFolder = subFolder
            )
        } finally {
            if (fullHandle != 0L) NativeFilmEngine.releaseHandle(fullHandle)
            outBmp?.recycle()
        }
    }

    override fun onCleared() {
        super.onCleared()
        usbManager.unregister()
        if (previewHandle != 0L) NativeFilmEngine.releaseHandle(previewHandle)
        if (batchSampleHandle != 0L) NativeFilmEngine.releaseHandle(batchSampleHandle)
    }
}
