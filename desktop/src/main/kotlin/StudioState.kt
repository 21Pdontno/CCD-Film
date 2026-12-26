package com.lx3.mfilm.studio

import com.lx3.mfilm.export.ExifExporter
import com.lx3.mfilm.model.*
import com.lx3.mfilm.nativebridge.NativeFilmEngine
import com.lx3.mfilm.nativebridge.PhotoEditor
import com.lx3.mfilm.platform.*
import com.lx3.mfilm.settings.AtomicFileIo
import com.lx3.mfilm.settings.DarkroomJson
import com.lx3.mfilm.settings.DarkroomPrettyJson
import com.lx3.mfilm.settings.PhotoCatalogEntry
import com.lx3.mfilm.settings.PhotoCatalogStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import java.awt.Desktop
import java.io.File
import kotlin.coroutines.coroutineContext

/** Stable key per photo across rescans (survives scanGeneration increments). */
fun photoStableKey(item: CameraPhotoItem): String =
    (item.rawPath ?: item.jpgPath ?: item.localUri?.path ?: item.id).lowercase()

enum class StudioViewMode { EDIT, GRID }
enum class RightInspectorTab(val label: String) {
    ADJUST("调色"),
    FILM("胶片"),
    RECIPES("配方"),
    FRAME("边框"),
    AI_CHAT("AI暗房")
}

sealed class LibraryFilter {
    data object All : LibraryFilter()
    data object Unrated : LibraryFilter()
    data class Star(val value: Int) : LibraryFilter()   // 1..4
    data object Excluded : LibraryFilter()
    data class CustomGroup(val name: String) : LibraryFilter()

    fun displayName(): String = when (this) {
        All -> "全部照片"
        Unrated -> "未标星"
        is Star -> "${value}星照片"
        Excluded -> "已排除 / 待删"
        is CustomGroup -> name
    }

    fun folderSlug(): String = when (this) {
        All -> ""
        Unrated -> "未标星"
        is Star -> "${value}星"
        Excluded -> "待删"
        is CustomGroup -> name.filter { it.isLetterOrDigit() || it in "_- ·" }.trim().ifBlank { "分组" }
    }
}

@Serializable
data class StudioCatalogData(
    val entries: Map<String, PhotoCatalogEntry> = emptyMap(),
    val customGroups: List<String> = emptyList(),
    val lastExportDir: String = outputRoot.absolutePath,
    val exportFormat: String = "PNG",
    val jpegQuality: Int = 95,
    val keepFilename: Boolean = true,
    val groupSubFolder: Boolean = false,
    val skipExisting: Boolean = false
)

/**
 * Reuses the unified shared [PhotoCatalogStore] (SQLDelight) for per-photo entries,
 * keeping only lightweight Desktop workspace view preferences in JSON via `kotlinx.serialization`.
 */
class StudioCatalogStore(private val file: File = File(dataRoot, "settings/studio_catalog_v1.json")) {
    private val sharedStore by lazy { PhotoCatalogStore(desktopContext) }

    fun load(): StudioCatalogData {
        val jsonMeta = runCatching {
            if (!file.isFile) null
            else DarkroomJson.decodeFromString<StudioCatalogData>(file.readText(Charsets.UTF_8))
        }.getOrNull()
        val sqlEntries = runCatching { sharedStore.loadAll() }.getOrDefault(emptyMap())
        val merged = if (sqlEntries.isNotEmpty()) sqlEntries else jsonMeta?.entries.orEmpty()
        if (sqlEntries.isEmpty() && !jsonMeta?.entries.isNullOrEmpty()) {
            runCatching { sharedStore.putAll(jsonMeta!!.entries) }
        }
        return (jsonMeta ?: StudioCatalogData()).copy(entries = merged)
    }

    @Synchronized
    fun save(data: StudioCatalogData) {
        runCatching { sharedStore.putAll(data.entries) }
        runCatching {
            AtomicFileIo.writeText(file, DarkroomPrettyJson.encodeToString(data.copy(entries = emptyMap())))
        }
    }
}

data class BatchExportOptions(
    val outputDir: File,
    val format: ExportFormat,
    val jpegQuality: Int,
    val keepFilename: Boolean,
    val groupSubFolder: Boolean,
    val skipExisting: Boolean,
    val writeFilmTag: Boolean = true,
    val exportExif: Boolean = true
)

data class BatchExportResult(
    val total: Int,
    val ok: Int,
    val skipped: Int,
    val failed: Int,
    val cancelled: Boolean,
    val outputDir: File
)

data class SafeDeleteResult(
    val trashed: Int,
    val excludedOnly: Int,
    val blocked: Int,
    val message: String
)

/** Filter a list of photos by the active left-sidebar filter. */
fun filterPhotos(
    photos: List<CameraPhotoItem>,
    entries: Map<String, PhotoCatalogEntry>,
    filter: LibraryFilter
): List<CameraPhotoItem> = when (filter) {
    LibraryFilter.All -> photos.filter { !(entries[photoStableKey(it)]?.excluded ?: false) }
    LibraryFilter.Unrated -> photos.filter {
        val e = entries[photoStableKey(it)]
        !(e?.excluded ?: false) && (e?.rating ?: 0) == 0
    }
    is LibraryFilter.Star -> photos.filter {
        val e = entries[photoStableKey(it)]
        !(e?.excluded ?: false) && (e?.rating ?: 0) == filter.value
    }
    LibraryFilter.Excluded -> photos.filter { entries[photoStableKey(it)]?.excluded ?: false }
    is LibraryFilter.CustomGroup -> photos.filter {
        val e = entries[photoStableKey(it)]
        !(e?.excluded ?: false) && e?.group == filter.name
    }
}

/** Auto-group photos by shooting timestamp gaps (>= gapSeconds starts a new group). */
fun autoGroupByTimeGap(
    photos: List<CameraPhotoItem>,
    gapSeconds: Long = 90L
): Map<String, String> {
    if (photos.isEmpty()) return emptyMap()
    val sorted = photos.sortedWith(compareBy<CameraPhotoItem> { it.lastModified }.thenBy { it.baseName })
    val map = linkedMapOf<String, String>()
    var groupIdx = 1
    var prevTime = sorted.first().lastModified
    for (item in sorted) {
        if (item.lastModified - prevTime >= gapSeconds * 1000L && prevTime > 0L) {
            groupIdx++
        }
        prevTime = item.lastModified
        map[photoStableKey(item)] = "时段组 %02d".format(groupIdx)
    }
    return map
}

/** Move local writable files to Windows Recycle Bin when supported; refuse silently destroying read-only/camera DCIM cards. */
fun movePhotosToTrash(items: List<CameraPhotoItem>, allowDcim: Boolean = false): SafeDeleteResult {
    val desktop = runCatching { Desktop.getDesktop() }.getOrNull()
    val canTrash = desktop != null && desktop.isSupported(Desktop.Action.MOVE_TO_TRASH)
    if (!canTrash) {
        return SafeDeleteResult(0, items.size, 0, "当前系统不支持回收站 API，已改为移入「已排除」分组")
    }
    var trashed = 0
    var blocked = 0
    for (item in items) {
        val files = listOfNotNull(item.rawPath, item.jpgPath).distinct().map { File(it) }.filter { it.isFile }
        if (files.isEmpty()) {
            blocked++
            continue
        }
        val anyDcim = files.any { it.absolutePath.contains("\\DCIM\\", ignoreCase = true) || it.absolutePath.contains("/DCIM/", ignoreCase = true) }
        if (anyDcim && !allowDcim) {
            blocked++
            continue
        }
        var okAll = true
        for (f in files) {
            val moved = runCatching { desktop!!.moveToTrash(f) }.getOrDefault(false)
            if (!moved) okAll = false
        }
        if (okAll) trashed++ else blocked++
    }
    val msg = buildString {
        if (trashed > 0) append("已将 $trashed 张照片移入系统回收站")
        if (blocked > 0) {
            if (isNotEmpty()) append("；")
            append("$blocked 张受保护或位于 DCIM 目录未删除")
        }
    }.ifBlank { "没有可删除的文件" }
    return SafeDeleteResult(trashed, 0, blocked, msg)
}

/** Export a list of photos using each photo's own saved settings (or fallback recipe/settings) to any user-selected folder. */
suspend fun runStudioBatchExport(
    items: List<CameraPhotoItem>,
    entries: Map<String, PhotoCatalogEntry>,
    defaultSettings: DevelopSettings,
    filmStocks: List<FilmStock>,
    preferRaw: Boolean,
    dateStampFormat: DateStampFormat,
    options: BatchExportOptions,
    resolveFile: suspend (CameraPhotoItem, Boolean) -> Pair<File, Boolean>?,
    onProgress: (index: Int, total: Int, name: String) -> Unit
): BatchExportResult = withContext(Dispatchers.IO) {
    NativeFilmEngine.ensureInitialized(desktopContext)
    options.outputDir.mkdirs()
    var ok = 0
    var skipped = 0
    var failed = 0
    var cancelled = false
    try {
        for ((idx, item) in items.withIndex()) {
            coroutineContext.ensureActive()
            onProgress(idx + 1, items.size, item.baseName)
            val entry = entries[photoStableKey(item)]
            val settings = entry?.settings ?: defaultSettings
            val cube = entry?.cube
            val stock = filmStocks.firstOrNull { it.index == settings.filmIndex } ?: filmStocks.first()
            val subDir = if (options.groupSubFolder) {
                val slug = when {
                    !entry?.group.isNullOrBlank() -> entry!!.group
                    (entry?.rating ?: 0) > 0 -> "${entry!!.rating}星"
                    else -> "未分组"
                }.filter { it.isLetterOrDigit() || it in "_- ·" }.trim().ifBlank { "导出" }
                File(options.outputDir, slug)
            } else {
                options.outputDir
            }
            subDir.mkdirs()
            val cleanBase = item.baseName.filter { it.isLetterOrDigit() || it in " _-." }.trim(' ', '.').ifBlank { "photo_${idx + 1}" }
            val ext = options.format.extension
            val dst = if (options.keepFilename) File(subDir, "$cleanBase.$ext")
            else File(subDir, "${cleanBase}_${System.currentTimeMillis()}.$ext")
            if (options.skipExisting && dst.isFile && dst.length() > 0L) {
                skipped++
                continue
            }
            val success = runCatching {
                val pair = resolveFile(item, preferRaw) ?: return@runCatching false
                val (srcFile, isRaw) = pair
                var fullHandle = 0L
                var outBmp: Bitmap? = null
                try {
                    fullHandle = if (isRaw) {
                        NativeFilmEngine.decodeRawToHandle(srcFile, maxDim = 0, halfSize = false)
                    } else {
                        val decoded = com.lx3.mfilm.usb.CameraUsbManager.decodeOrientedSampledBitmap(srcFile, 0)
                            ?: return@runCatching false
                        val h = NativeFilmEngine.loadBitmapToHandle(decoded)
                        decoded.recycle()
                        h
                    }
                    if (fullHandle == 0L) return@runCatching false
                    val a = settings.adjustments
                    val face = if (a.smooth > 0f || a.slim > 0f || a.jawTrim > 0f) {
                        val mini = NativeFilmEngine.createMiniHandle(fullHandle, 512)
                        try {
                            NativeFilmEngine.getImageSize(mini)?.let { (w, h) ->
                                val tmp = Bitmap.createBitmap(w, h, argbConfig)
                                try {
                                    if (NativeFilmEngine.render(mini, DevelopSettings(), true, tmp)) {
                                        runCatching { PhotoEditor.locateFace(desktopContext, tmp) }.getOrNull()
                                    } else null
                                } finally { tmp.recycle() }
                            }
                        } finally { if (mini != 0L) NativeFilmEngine.releaseHandle(mini) }
                    } else null
                    outBmp = PhotoEditor.renderSource(fullHandle, a, face, false) { src, out ->
                        NativeFilmEngine.renderRecipe(desktopContext, cube, src, settings, out)
                    } ?: return@runCatching false

                    val meta = ExifExporter.extractAllMeta(srcFile, dateStampFormat)
                    val stamped = if (settings.dateStampEnabled) outBmp.copy(argbConfig, true).also { ExifExporter.drawDateStamp(it, meta.dateText) } else outBmp
                    val framed = com.lx3.mfilm.export.FrameRenderer.applyFrame(
                        desktopContext, stamped, settings.frameStyle,
                        com.lx3.mfilm.export.FrameMetadata(
                            cameraModel = meta.cameraModel,
                            exifSummary = meta.exifSummary,
                            filmCode = stock.codeLabel,
                            filmName = stock.displayName,
                            dateText = meta.dateText,
                            showWatermark = true,
                            cropOffsetX = a.frameX,
                            cropOffsetY = a.frameY,
                            cropZoom = a.frameZoom,
                            diyFrame = settings.diyFrame
                        )
                    )
                    try {
                        val tag = if (options.writeFilmTag) stock.displayName else ""
                        if (options.format == ExportFormat.PNG) {
                            ExifExporter.writePng(framed, dst, tag)
                        } else {
                            ExifExporter.writeJpegWithExif(framed, srcFile, dst, options.jpegQuality, options.exportExif, tag)
                        }
                    } finally {
                        if (framed !== stamped && framed !== outBmp) framed.recycle()
                        if (stamped !== outBmp) stamped.recycle()
                    }
                    true
                } finally {
                    if (fullHandle != 0L) NativeFilmEngine.releaseHandle(fullHandle)
                    outBmp?.recycle()
                }
            }.getOrDefault(false)
            if (success) ok++ else failed++
        }
    } catch (_: CancellationException) {
        cancelled = true
    }
    BatchExportResult(items.size, ok, skipped, failed, cancelled, options.outputDir)
}

/** Friendly helper to apply a saved recipe onto multiple items in catalog map. */
fun applySettingsToKeys(
    entries: Map<String, PhotoCatalogEntry>,
    keys: Collection<String>,
    settings: DevelopSettings,
    cube: String? = null
): Map<String, PhotoCatalogEntry> {
    if (keys.isEmpty()) return entries
    val mut = entries.toMutableMap()
    for (k in keys) {
        val prev = mut[k] ?: PhotoCatalogEntry()
        mut[k] = prev.copy(settings = settings, cube = cube)
    }
    return mut
}

/** Compact summary badge for a DevelopSettings preset/recipe. */
fun summarizeSettings(settings: DevelopSettings, filmStocks: List<FilmStock>): String {
    val film = filmStocks.firstOrNull { it.index == settings.filmIndex }?.shortName ?: "自定义 LUT"
    return if (settings.printPaper == PrintPaperProfile.STANDARD) film
    else "$film · ${settings.printPaper.shortLabel}"
}
