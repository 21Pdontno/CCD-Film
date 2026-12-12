package com.lx3.mfilm.ui

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import android.provider.OpenableColumns
import android.util.LruCache
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.lx3.mfilm.export.ExifExporter
import com.lx3.mfilm.export.FrameMetadata
import com.lx3.mfilm.export.FrameRenderer
import com.lx3.mfilm.model.ALL_RAW_EXTS
import com.lx3.mfilm.model.AppPreferences
import com.lx3.mfilm.model.BuiltinFilmStocks
import com.lx3.mfilm.model.CameraConnectionState
import com.lx3.mfilm.model.CameraPhotoItem
import com.lx3.mfilm.model.DevelopSettings
import com.lx3.mfilm.model.FilmCategory
import com.lx3.mfilm.model.FilmFrameStyle
import com.lx3.mfilm.model.FilmStock
import com.lx3.mfilm.model.MainTab
import com.lx3.mfilm.model.PhotoSourceType
import com.lx3.mfilm.model.PrintPaperProfile
import com.lx3.mfilm.nativebridge.NativeFilmEngine
import com.lx3.mfilm.settings.AppSettingsRepository
import com.lx3.mfilm.usb.CameraUsbManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import com.lx3.mfilm.settings.RecipeStore
import com.lx3.mfilm.settings.FilmRecipe
import com.lx3.mfilm.nativebridge.PhotoEditor
import com.lx3.mfilm.model.FaceRegion
import kotlinx.coroutines.ensureActive
import java.io.FileOutputStream

enum class EditorPanelMode {
    ADJUST,
    FILM,     // Tier 1: Skeuomorphic Film Roll Strip
    DARKROOM, // Tier 2: Intensity, Exposure, Push/Pull, Warmth, Tint, Vignette, B&W Filter
    PHYSICS   // Tier 3: Print Paper, Halation, Bloom, Grain, Date Stamp, Frame
}

data class EditorUiState(
    val activePhoto: CameraPhotoItem? = null,
    val face: FaceRegion? = null,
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
    val settings: DevelopSettings = DevelopSettings(),
    val statusToast: String? = null
)

data class FrameStudioState(
    val sourceName: String = "",
    val cameraModel: String = "",
    val exifSummary: String = "",
    val dateText: String = "",
    val selectedStyle: FilmFrameStyle = FilmFrameStyle.POLAROID_600,
    val selectedFilmIndex: Int = 0,
    val customCaption: String = "",
    val showWatermark: Boolean = true,
    val cropOffsetX: Float = 0f,
    val cropOffsetY: Float = 0f,
    val cropZoom: Float = 1f,
    val previewBitmap: Bitmap? = null,
    val isLoading: Boolean = false,
    val isExporting: Boolean = false
)

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    val usbManager = CameraUsbManager(appContext)
    private val recipeStore = RecipeStore(appContext)
    val recipes = MutableStateFlow(recipeStore.list())
    private var batchSampleCamera=""
    private var batchSampleExif=""
    private var batchRecipe: FilmRecipe? = null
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
    fun chooseBatchRecipe(recipe:FilmRecipe?) { batchRecipe=recipe }

    fun deleteSelected(items: List<CameraPhotoItem>) {
        if(items.isEmpty() || _batchProgress.value!=null) return
        _batchProgress.value="正在删除所选原片…"
        viewModelScope.launch {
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
    private var activeSourceFile: File? = null
    private var activeSourceIsRaw: Boolean = false
    private var openPhotoEpoch: Long = 0L
    private var openPhotoJob: Job? = null
    private var renderJob: Job? = null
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
        viewModelScope.launch(Dispatchers.IO) {
            NativeFilmEngine.ensureInitialized(appContext)
            _cacheSizeBytes.value = settingsRepo.computeCacheBytes()
        }
        usbManager.register { device ->
            viewModelScope.launch {
                usbManager.connectAndScan(device)
            }
        }
        val savedSaf = _preferences.value.lastSafTreeUri
        if (!savedSaf.isNullOrBlank() && usbManager.findCandidateCameraDevice() == null) {
            viewModelScope.launch {
                val uri = Uri.parse(savedSaf)
                val hasPerm = appContext.contentResolver.persistedUriPermissions.any {
                    it.uri == uri && it.isReadPermission
                }
                if (hasPerm) {
                    usbManager.connectSafTree(uri)
                    if (usbManager.photos.value.isEmpty()) {
                        usbManager.connectAndScan()
                    }
                } else {
                    usbManager.connectAndScan()
                }
            }
        } else {
            scanUsbCamera()
        }
    }

    fun selectTab(tab: MainTab) {
        _activeTab.value = tab
        if (tab == MainTab.PROFILE) {
            viewModelScope.launch(Dispatchers.IO) {
                _cacheSizeBytes.value = settingsRepo.computeCacheBytes()
            }
        } else if (tab == MainTab.FRAMES) {
            // Auto-populate Frame Studio with the first camera photo if nothing loaded yet
            if (frameSourceFile == null && usbPhotos.value.isNotEmpty()) {
                loadFrameSourceFromCamera(usbPhotos.value.first())
            }
        }
    }

    // --- Frame Studio Actions ---

    fun loadFrameSourceFromCamera(item: CameraPhotoItem) {
        frameLoadJob?.cancel()
        frameLoadJob = viewModelScope.launch {
            _frameStudio.value = _frameStudio.value.copy(isLoading = true, sourceName = item.baseName)
            val result = withContext(Dispatchers.IO) {
                NativeFilmEngine.ensureInitialized(appContext)
                val pair = usbManager.materializePhotoFile(item, preferRaw = _preferences.value.preferRaw)
                    ?: return@withContext null
                decodeFileForFrameStudio(pair.first, pair.second)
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
        frameLoadJob = viewModelScope.launch {
            val name = queryFileName(uri) ?: "PHOTO_${System.currentTimeMillis() % 10000}.jpg"
            val ext = name.substringAfterLast('.', "").lowercase()
            val isRaw = ext in ALL_RAW_EXTS
            val base = name.substringBeforeLast('.')
            _frameStudio.value = _frameStudio.value.copy(isLoading = true, sourceName = base)

            val result = withContext(Dispatchers.IO) {
                NativeFilmEngine.ensureInitialized(appContext)
                val cached = copyUriToCache(uri, name) ?: return@withContext null
                decodeFileForFrameStudio(cached, isRaw)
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
            val b = Bitmap.createBitmap(sz.first, sz.second, Bitmap.Config.ARGB_8888)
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

    private fun renderFrameStudioPreview() {
        val baseBmp = frameSourcePreviewBitmap ?: return
        val fs = _frameStudio.value
        val stock = _filmStocks.value.firstOrNull { it.index == fs.selectedFilmIndex }
            ?: _filmStocks.value.first()

        frameRenderJob?.cancel()
        frameRenderJob = viewModelScope.launch(Dispatchers.Default) {
            kotlinx.coroutines.delay(16)
            val meta = FrameMetadata(
                cameraModel = fs.cameraModel,
                exifSummary = fs.exifSummary,
                filmCode = stock.codeLabel,
                filmName = stock.displayName,
                dateText = fs.dateText,
                customCaption = fs.customCaption,
                showWatermark = fs.showWatermark,
                cropOffsetX = fs.cropOffsetX,
                cropOffsetY = fs.cropOffsetY,
                cropZoom = fs.cropZoom
            )
            val framed = FrameRenderer.applyFrame(appContext, baseBmp, fs.selectedStyle, meta)
            _frameStudio.value = _frameStudio.value.copy(previewBitmap = framed)
        }
    }

    fun exportFrameStudioPhoto() {
        val srcFile = frameSourceFile ?: return
        val isRaw = frameSourceIsRaw
        val fs = _frameStudio.value
        val prefs = _preferences.value
        val stock = _filmStocks.value.firstOrNull { it.index == fs.selectedFilmIndex }
            ?: _filmStocks.value.first()

        viewModelScope.launch {
            _frameStudio.value = _frameStudio.value.copy(isExporting = true)
            val res = withContext(Dispatchers.IO) {
                var fullBmp: Bitmap? = null
                try {
                    fullBmp = if (isRaw) {
                        val h = NativeFilmEngine.decodeRawToHandle(srcFile, maxDim = 0, halfSize = false)
                        if (h == 0L) return@withContext Result.failure<Uri>(IllegalStateException("RAW 解码失败"))
                        val sz = NativeFilmEngine.getImageSize(h) ?: run {
                            NativeFilmEngine.releaseHandle(h)
                            return@withContext Result.failure(IllegalStateException("获取尺寸失败"))
                        }
                        val b = Bitmap.createBitmap(sz.first, sz.second, Bitmap.Config.ARGB_8888)
                        val ok = NativeFilmEngine.render(h, DevelopSettings(), bypassOriginal = true, outBitmap = b)
                        NativeFilmEngine.releaseHandle(h)
                        if (!ok) {
                            b.recycle()
                            return@withContext Result.failure(IllegalStateException("渲染失败"))
                        }
                        b
                    } else {
                        CameraUsbManager.decodeOrientedSampledBitmap(srcFile, 0)
                            ?: return@withContext Result.failure(IllegalStateException("解码失败"))
                    }
                    ExifExporter.saveJpegWithPreferences(
                        context = appContext,
                        bitmap = fullBmp,
                        sourceFile = srcFile,
                        baseName = fs.sourceName.ifBlank { "CCD_FRAME" },
                        filmName = stock.displayName,
                        filmCode = stock.codeLabel,
                        prefs = prefs,
                        dateStampEnabled = false,
                        frameStyle = fs.selectedStyle,
                        frameCaption = fs.customCaption,
                        showFrameWatermark = fs.showWatermark,
                        frameCropOffsetX = fs.cropOffsetX,
                        frameCropOffsetY = fs.cropOffsetY,
                        frameCropZoom = fs.cropZoom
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
        val allPhotos = usbPhotos.value
        val pool = if (ids.isNotEmpty()) allPhotos.filter { it.id in ids } else allPhotos
        if (pool.isEmpty()) return

        val curId = _batchSamplePhoto.value?.id
        val candidates = if (pool.size > 1 && curId != null) pool.filter { it.id != curId } else pool
        val picked = candidates.random()
        _batchSamplePhoto.value = picked
        _isLoadingBatchPreview.value = true

        batchSampleLoadJob?.cancel()
        batchSampleLoadJob = viewModelScope.launch {
            val loaded = withContext(Dispatchers.IO) {
                NativeFilmEngine.ensureInitialized(appContext)
                val pair = usbManager.materializePhotoFile(picked, preferRaw = _preferences.value.preferRaw)
                    ?: return@withContext null
                val h = if (pair.second) {
                    NativeFilmEngine.decodeRawToHandle(pair.first, maxDim = 640, halfSize = true)
                } else {
                    val bmp = CameraUsbManager.decodeOrientedSampledBitmap(pair.first, 640) ?: return@withContext null
                    val id = NativeFilmEngine.loadBitmapToHandle(bmp)
                    bmp.recycle()
                    id
                }
                if (h == 0L) return@withContext null
                if (!_showBatchExportSheet.value) {
                    NativeFilmEngine.releaseHandle(h)
                    return@withContext null
                }
                val dateStr = ExifExporter.extractCaptureDateText(pair.first, _preferences.value.dateStampFormat)
                h to Triple(dateStr,ExifExporter.extractCameraModelLabel(pair.first),ExifExporter.extractExifSummary(pair.first))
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
        batchPreviewJob = viewModelScope.launch(Dispatchers.Default) {
            val sz = NativeFilmEngine.getImageSize(h) ?: return@launch
            var bmp = Bitmap.createBitmap(sz.first, sz.second, Bitmap.Config.ARGB_8888)
            val ok = NativeFilmEngine.renderRecipe(appContext,recipe?.cube,h,settings,bmp)
            if (ok) {
                val a=settings.adjustments
                val face=if(a.smooth>0 || a.slim>0) detectFace(h) else null
                bmp=PhotoEditor.apply(bmp,a,face)
                if (dateStampEnabled && batchSampleDateText.isNotEmpty()) {
                    ExifExporter.drawDateStamp(bmp, batchSampleDateText)
                }
                val previewStock=_filmStocks.value.firstOrNull { it.index==filmIndex }
                val framed=FrameRenderer.applyFrame(appContext,bmp,settings.frameStyle,FrameMetadata(cameraModel=batchSampleCamera,exifSummary=batchSampleExif,filmCode=previewStock?.codeLabel ?: recipe?.filmName.orEmpty(),filmName=previewStock?.displayName ?: recipe?.filmName.orEmpty(),dateText=batchSampleDateText,cropOffsetX=a.frameX,cropOffsetY=a.frameY,cropZoom=a.frameZoom))
                if(framed!==bmp) bmp.recycle()
                withContext(Dispatchers.Main.immediate) { ensureActive(); _batchPreviewBitmap.value=framed }
            } else {
                bmp.recycle()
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
        _batchSelectedIds.value = usbPhotos.value.map { it.id }.toSet()
    }

    fun updatePreferences(transform: (AppPreferences) -> AppPreferences) {
        val updated = transform(_preferences.value)
        _preferences.value = updated
        settingsRepo.save(updated)
        val srcFile = activeSourceFile
        if (srcFile != null && _editorState.value.activePhoto != null) {
            viewModelScope.launch {
                val dateStr = withContext(Dispatchers.IO) {
                    ExifExporter.extractCaptureDateText(srcFile, updated.dateStampFormat)
                }
                _editorState.value = _editorState.value.copy(captureDateText = dateStr)
                triggerRender()
            }
        }
    }

    fun clearLocalCache() {
        viewModelScope.launch(Dispatchers.IO) {
            val freed = settingsRepo.clearCache()
            _cacheSizeBytes.value = settingsRepo.computeCacheBytes()
            val mb = String.format("%.1f MB", freed / (1024.0 * 1024.0))
            showToast("已清理缓存 $mb")
        }
    }

    fun scanUsbCamera() {
        viewModelScope.launch {
            _batchSelectedIds.value=emptySet()
            thumbCache.evictAll(); _thumbnails.value=emptyMap()
            usbManager.refresh()
        }
    }

    fun openSafCameraFolder(treeUri: Uri) {
        viewModelScope.launch {
            runCatching {
                appContext.contentResolver.takePersistableUriPermission(
                    treeUri,
                    android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
            }
            runCatching { appContext.contentResolver.takePersistableUriPermission(treeUri,android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            updatePreferences { it.copy(lastSafTreeUri = treeUri.toString()) }
            usbManager.connectSafTree(treeUri)
        }
    }

    fun requestThumbnail(item: CameraPhotoItem) {
        if (thumbCache.get(item.id) != null || !thumbLoading.add(item.id)) return
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val bmp = usbManager.loadThumbnail(item)
                if (bmp != null) {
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
        val list = usbPhotos.value
        val idx = list.indexOfFirst { it.id == item.id }
        val epoch = ++openPhotoEpoch
        openPhotoJob?.cancel()
        renderJob?.cancel()
        openPhotoJob = viewModelScope.launch {
            _editorState.value = _editorState.value.copy(
                activePhoto = item,
                activePhotoIndex = idx,
                totalCameraPhotos = list.size,
                isLoadingPhoto = true,
                isImmersiveMode = false,
                previewBitmap = null,
                statusToast = null
            )
            val preferRaw = _preferences.value.preferRaw
            val loaded = withContext(Dispatchers.IO) {
                NativeFilmEngine.ensureInitialized(appContext)
                val pair = usbManager.materializePhotoFile(item, preferRaw = preferRaw) ?: return@withContext null
                decodeSourceForPreview(pair.first, pair.second)
            }
            if (epoch != openPhotoEpoch || _editorState.value.activePhoto == null) {
                if (loaded != null && loaded.handle != 0L) NativeFilmEngine.releaseHandle(loaded.handle)
                return@launch
            }
            if (loaded == null) {
                _editorState.value = _editorState.value.copy(
                    isLoadingPhoto = false,
                    statusToast = "读取照片失败，请检查读卡器或数据线"
                )
            } else {
                commitLoadedPreview(loaded)
                _editorState.value = _editorState.value.copy(
                    isLoadingPhoto = false,
                    face = loaded.face,
                    settings = _editorState.value.settings.copy(adjustments = com.lx3.mfilm.model.PhotoAdjustments()),
                    isRawPipeline = loaded.isRaw,
                    cameraModelLabel = loaded.cameraModel,
                    exifSummary = loaded.exifSummary,
                    sourceDimensions = loaded.dimensions,
                    captureDateText = loaded.captureDate
                )
                triggerRender()
            }
        }
    }

    fun navigatePhoto(delta: Int) {
        val list = usbPhotos.value
        val curIdx = _editorState.value.activePhotoIndex
        if (list.isEmpty() || curIdx < 0) return
        val nextIdx = curIdx + delta
        if (nextIdx in list.indices) {
            openCameraPhoto(list[nextIdx])
        }
    }

    fun openLocalUri(uri: Uri) {
        val epoch = ++openPhotoEpoch
        openPhotoJob?.cancel()
        renderJob?.cancel()
        openPhotoJob = viewModelScope.launch {
            val name = queryFileName(uri) ?: "LOCAL_${System.currentTimeMillis() % 10000}.jpg"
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
                isLoadingPhoto = true,
                isImmersiveMode = false,
                previewBitmap = null,
                statusToast = null
            )

            val loaded = withContext(Dispatchers.IO) {
                NativeFilmEngine.ensureInitialized(appContext)
                val cached = copyUriToCache(uri, name) ?: return@withContext null
                decodeSourceForPreview(cached, isRaw)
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
                    face = loaded.face,
                    settings = _editorState.value.settings.copy(adjustments = com.lx3.mfilm.model.PhotoAdjustments()),
                    isRawPipeline = loaded.isRaw,
                    cameraModelLabel = loaded.cameraModel,
                    exifSummary = loaded.exifSummary,
                    sourceDimensions = loaded.dimensions,
                    captureDateText = loaded.captureDate
                )
                triggerRender()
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
        val exifSummary: String,
        val face: FaceRegion?
    )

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
        val sz = NativeFilmEngine.getImageSize(handle)
        val dimText = if (sz != null) "${sz.first}×${sz.second}" else ""
        val dateText = ExifExporter.extractCaptureDateText(file, _preferences.value.dateStampFormat)
        val camModel = ExifExporter.extractCameraModelLabel(file)
        val exifSum = ExifExporter.extractExifSummary(file)
        val face = detectFace(handle)
        return LoadedPreviewMeta(file, handle, isRaw, dimText, dateText, camModel, exifSum, face)
    }

    private fun detectFace(handle: Long): FaceRegion? {
        val mini = NativeFilmEngine.createMiniHandle(handle, 400)
        return try {
            NativeFilmEngine.getImageSize(mini)?.let { (w,h) ->
                val bmp = Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888)
                try {
                    if (NativeFilmEngine.render(mini, DevelopSettings(), true, bmp)) {
                        try { PhotoEditor.locateFace(appContext, bmp) }
                        catch (e: RuntimeException) { android.util.Log.w("PhotoEditor","Face detection unavailable",e); null }
                        catch (e: UnsatisfiedLinkError) { android.util.Log.w("PhotoEditor","Face runtime unavailable",e); null }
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

    fun closeEditor() {
        openPhotoEpoch++
        openPhotoJob?.cancel()
        renderJob?.cancel()
        if (previewHandle != 0L) {
            NativeFilmEngine.releaseHandle(previewHandle)
            previewHandle = 0L
        }
        activeSourceFile = null
        activeSourceIsRaw = false
        _editorState.value = _editorState.value.copy(
            activePhoto = null,
            previewBitmap = null,
            isLoadingPhoto = false,
            isComparingOriginal = false,
            isImmersiveMode = false,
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
        _editorState.value = cur.copy(settings = cur.settings.copy(filmIndex = filmIndex))
        triggerRender()
    }

    fun updateSettings(transform: (DevelopSettings) -> DevelopSettings) {
        val cur = _editorState.value
        val settings = transform(cur.settings)
        if (settings == cur.settings) return
        _editorState.value = cur.copy(settings = settings)
        triggerRender()
    }

    fun resetAdjustments() {
        val cur = _editorState.value
        _editorState.value = cur.copy(
            settings = DevelopSettings(
                filmIndex = cur.settings.filmIndex,
                dateStampEnabled = _preferences.value.defaultDateStamp
            )
        )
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
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                NativeFilmEngine.ensureInitialized(appContext)
                val bytes = appContext.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                    ?: return@withContext Result.failure<String>(IllegalStateException("无法读取 .cube 文件"))
                NativeFilmEngine.loadCustomCube(bytes)
            }
            res.onSuccess { title ->
                val cleanTitle = title.ifBlank { queryFileName(uri)?.substringBeforeLast('.') ?: "Custom LUT" }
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
        renderJob = viewModelScope.launch(previewDispatcher) {
            val sz = NativeFilmEngine.getImageSize(handle) ?: return@launch
            var outBmp = Bitmap.createBitmap(sz.first, sz.second, Bitmap.Config.ARGB_8888)
            val ok = NativeFilmEngine.render(
                handle = handle,
                settings = state.settings,
                bypassOriginal = state.isComparingOriginal,
                outBitmap = outBmp
            )
            if (ok) {
                if (!coroutineContext[Job]!!.isActive) { outBmp.recycle(); return@launch }
                if (!state.isComparingOriginal) outBmp = PhotoEditor.apply(outBmp,state.settings.adjustments,state.face)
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
                            cropZoom = state.settings.adjustments.frameZoom, cropOffsetX = state.settings.adjustments.frameX, cropOffsetY = state.settings.adjustments.frameY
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
            } else {
                outBmp.recycle()
            }
        }
    }

    fun exportCurrentPhoto() {
        val photo = _editorState.value.activePhoto ?: return
        val srcFile = activeSourceFile ?: return
        val isRaw = activeSourceIsRaw
        val settings = _editorState.value.settings
        val face = _editorState.value.face
        val prefs = _preferences.value
        val stock = _filmStocks.value.firstOrNull { it.index == settings.filmIndex }
            ?: _filmStocks.value.first()

        viewModelScope.launch {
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
        frameStyle: FilmFrameStyle = FilmFrameStyle.NONE
    ) {
        val ids = _batchSelectedIds.value
        val allPhotos = usbPhotos.value
        val items = if (ids.isNotEmpty()) allPhotos.filter { it.id in ids } else allPhotos
        if (items.isEmpty()) return

        val recipe=batchRecipe
        closeBatchExportSheet()
        val settings = (recipe?.settings ?: DevelopSettings()).copy(
            filmIndex = filmIndex,
            printPaper = printPaper,
            frameStyle = recipe?.settings?.frameStyle ?: frameStyle,
            dateStampEnabled = dateStampEnabled
        )
        val prefs = _preferences.value
        val baseStock = _filmStocks.value.firstOrNull { it.index == filmIndex } ?: _filmStocks.value.first()
        val stock = if(filmIndex==-1 && recipe?.filmName!=null) baseStock.copy(index=-1,displayName=recipe.filmName,shortName=recipe.filmName,codeLabel=recipe.filmName.take(10)) else baseStock
        val label = recipe?.name ?: if (printPaper == PrintPaperProfile.STANDARD) stock.shortName else "${stock.shortName} · ${printPaper.shortLabel}"
        val cleanFolder = subFolder.trim()

        viewModelScope.launch {
            var okCount = 0
            for ((idx, item) in items.withIndex()) {
                _batchProgress.value = "正在显影 ${idx + 1}/${items.size} · ${item.baseName}"
                val ok = try { withContext(Dispatchers.IO) {
                    NativeFilmEngine.ensureInitialized(appContext)
                    val pair = usbManager.materializePhotoFile(item, preferRaw = prefs.preferRaw)
                        ?: return@withContext false
                    exportFileFullResolution(
                        pair.first, pair.second, item.baseName, settings, stock, prefs, cleanFolder, cube=recipe?.cube, detectPortrait=true
                    ).isSuccess
                }
                } catch(e:kotlinx.coroutines.CancellationException) { throw e } catch(e:Exception) { false }
                if (ok) okCount++
            }
            _batchProgress.value = null
            _batchSelectedIds.value = emptySet()
            val folderNote = if (cleanFolder.isNotEmpty()) " → $cleanFolder" else ""
            showToast("已导出 $okCount/${items.size} 张 ($label)$folderNote")
        }
    }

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
                    ?: return Result.failure(IllegalStateException("JPG 解码失败"))
                val h = NativeFilmEngine.loadBitmapToHandle(decoded)
                decoded.recycle()
                h
            }
            if (fullHandle == 0L) {
                return Result.failure(IllegalStateException("全分辨率解码失败"))
            }
            val sz = NativeFilmEngine.getImageSize(fullHandle)
                ?: return Result.failure(IllegalStateException("无法获取图像尺寸"))
            outBmp = Bitmap.createBitmap(sz.first, sz.second, Bitmap.Config.ARGB_8888)
            val ok = NativeFilmEngine.renderRecipe(appContext,cube,fullHandle,settings,outBmp)
            if (!ok) return Result.failure(IllegalStateException("显影渲染失败"))
            val a=settings.adjustments
            val detected=if(detectPortrait && (a.smooth>0 || a.slim>0)) detectFace(fullHandle) else face
            outBmp = PhotoEditor.apply(outBmp,a,detected)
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
                subFolder = subFolder
            )
        } finally {
            if (fullHandle != 0L) NativeFilmEngine.releaseHandle(fullHandle)
            outBmp?.recycle()
        }
    }

    private fun queryFileName(uri: Uri): String? {
        return appContext.contentResolver.query(uri, null, null, null, null)?.use { c ->
            val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (idx >= 0 && c.moveToFirst()) c.getString(idx) else null
        }
    }

    private fun copyUriToCache(uri: Uri, name: String): File? {
        return runCatching {
            val dir = File(appContext.cacheDir, "local_cache").apply { mkdirs() }
            val safe = name.replace(Regex("[^A-Za-z0-9._\\-]"), "_")
            val dst = File(dir, safe)
            appContext.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(dst).use { output -> input.copyTo(output) }
            }
            dst
        }.getOrNull()
    }

    override fun onCleared() {
        super.onCleared()
        usbManager.unregister()
        if (previewHandle != 0L) NativeFilmEngine.releaseHandle(previewHandle)
        if (batchSampleHandle != 0L) NativeFilmEngine.releaseHandle(batchSampleHandle)
    }
}
