package com.lx3.mfilm.usb

import com.drew.imaging.ImageMetadataReader
import com.drew.metadata.exif.ExifIFD0Directory
import com.lx3.mfilm.model.*
import com.lx3.mfilm.nativebridge.NativeFilmEngine
import com.lx3.mfilm.platform.*
import com.lx3.mfilm.settings.DarkroomJson
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.sync.*
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import okio.FileSystem
import okio.Path.Companion.toOkioPath
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.File
import java.io.IOException
import java.nio.file.*
import java.nio.file.attribute.BasicFileAttributes
import java.security.MessageDigest
import java.util.UUID
import javax.imageio.ImageIO

class CameraUsbManager(private val context: Context) {
    val connectionState = MutableStateFlow<CameraConnectionState>(CameraConnectionState.Disconnected)
    val photos = MutableStateFlow<List<CameraPhotoItem>>(emptyList())
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val scanMutex = Mutex()
    private val transferMutex = Mutex()
    private val thumbnailSlots = Semaphore(3)
    private var generation = 0L
    private var last: Uri? = null
    private var monitor: Job? = null
    private var device: String? = null
    private var paths = mapOf<String, List<String>>()
    private val session = UUID.randomUUID().toString()

    private fun mounted() = File.listRoots().orEmpty().filter { File(it, "DCIM").isDirectory }
    fun findCandidateCameraDevice() = mounted().firstOrNull()

    fun register(callback: (File) -> Unit) {
        monitor?.cancel()
        monitor = scope.launch {
            var roots = mounted()
            while (isActive) {
                delay(2500)
                val now = mounted()
                (now - roots.toSet()).firstOrNull()?.let(callback)
                roots = now
            }
        }
    }

    fun unregister() {
        monitor?.cancel()
        scope.coroutineContext.cancelChildren()
    }

    data class DeleteResult(val removed: Int, val failed: Int)
    // Desktop camera imports are deliberately read-only, including the WPD copy path.
    fun deleteSelection(items: List<CameraPhotoItem>) = DeleteResult(0, items.size)

    suspend fun refresh() = connectAndScan(savedTree = last)
    suspend fun connectSafTree(uri: Uri) = scan(File(uri.path))
    suspend fun connectAndScan(targetDevice: File? = null, savedTree: Uri? = null) = withContext(Dispatchers.IO) {
        scan(targetDevice ?: mounted().firstOrNull(), savedTree)
    }

    private suspend fun scan(root: File?, fallback: Uri? = null) = withContext(Dispatchers.IO) {
        scanMutex.withLock {
            connectionState.value = CameraConnectionState.Connecting("正在读取相机")
            photos.value = emptyList()
            generation++
            val result = linkedMapOf<String, CameraPhotoItem>()
            fun add(path: String, size: Long, time: Long, portable: Boolean) {
                val file = File(path)
                val ext = file.extension.lowercase()
                val raw = ext in ALL_RAW_EXTS
                if (!raw && ext !in RASTER_EXTS) return
                val name = file.nameWithoutExtension
                val isJpegFamily = ext in setOf("jpg", "jpeg", "jpe", "jfif")
                val parentNorm = file.parent.orEmpty().lowercase()
                val key = if (raw || isJpegFamily) "$parentNorm|${name.uppercase()}" else path.lowercase()
                val prev = result[key]
                val id = if ((if (raw) prev?.rawPath else prev?.jpgPath) != null) path.lowercase() else key
                val old = result[id] ?: CameraPhotoItem(
                    "$generation:$id", name, file.parent.orEmpty(),
                    if (portable) PhotoSourceType.USB_MTP else PhotoSourceType.USB_MSC,
                    scanGeneration = generation
                )
                result[id] = old.copy(
                    rawPath = if (raw) path else old.rawPath,
                    jpgPath = if (raw) old.jpgPath else path,
                    sizeBytes = maxOf(old.sizeBytes, size),
                    lastModified = maxOf(old.lastModified, time)
                )
            }
            try {
                val camera = if (root == null) {
                    DarkroomJson.parseToJsonElement(bridge("devices")).jsonArray.firstOrNull()?.jsonPrimitive?.content
                } else null
                device = camera
                if (camera != null) {
                    val list = DarkroomJson.parseToJsonElement(bridge("list", camera)).jsonArray
                    paths = list.associate { entry ->
                        val tuple = entry.jsonArray
                        val parts = tuple[0].jsonArray.map { it.jsonPrimitive.content }
                        val path = parts.joinToString("/")
                        add(path, tuple[1].jsonPrimitive.long, 0L, true)
                        path to parts
                    }
                    connectionState.value = CameraConnectionState.ConnectedMtp(camera)
                } else {
                    val folder = root ?: fallback?.let { File(it.path) }
                    if (folder == null || !folder.isDirectory) {
                        connectionState.value = CameraConnectionState.Disconnected
                        return@withLock
                    }
                    val dcim = File(folder, "DCIM").takeIf { it.isDirectory } ?: folder
                    last = Uri(folder.absolutePath)
                    Files.walkFileTree(dcim.toPath(), object : SimpleFileVisitor<Path>() {
                        override fun visitFile(file: Path, attrs: BasicFileAttributes): FileVisitResult {
                            if (attrs.isRegularFile) {
                                add(file.toAbsolutePath().toString(), attrs.size(), attrs.lastModifiedTime().toMillis(), false)
                            }
                            return FileVisitResult.CONTINUE
                        }

                        override fun visitFileFailed(file: Path, exc: IOException): FileVisitResult =
                            FileVisitResult.CONTINUE
                    })
                    connectionState.value = CameraConnectionState.ConnectedMsc(dcim.name.ifBlank { folder.path }, "Windows")
                }
                photos.value = result.values.sortedByDescending { it.lastModified }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                connectionState.value = CameraConnectionState.Error("读取失败，请选择相机目录或切换 USB 存储模式")
            }
        }
    }

    suspend fun materializePhotoFile(item: CameraPhotoItem, preferRaw: Boolean): Pair<File, Boolean>? {
        val path = (if (preferRaw) item.rawPath ?: item.jpgPath else item.jpgPath ?: item.rawPath) ?: return null
        if (generation != item.scanGeneration) return null
        val raw = item.rawPath == path
        if (item.sourceType != PhotoSourceType.USB_MTP) return File(path).takeIf { it.isFile }?.let { it to raw }
        return transferMutex.withLock {
            if (generation != item.scanGeneration) return@withLock null
            val parts = paths[path] ?: return@withLock null
            val folder = File(context.cacheDir, "camera_cache").apply { mkdirs() }
            val key = MessageDigest.getInstance("SHA-256")
                .digest("$session/$generation/$path".toByteArray())
                .joinToString("") { "%02x".format(it) }
            val safeExt = File(path).extension.filter { it.isLetterOrDigit() }.take(8).ifBlank { "bin" }
            val dst = File(folder, "$key.$safeExt")
            if (!dst.isFile) {
                val staging = Files.createTempDirectory(folder.toPath(), "wpd").toFile()
                try {
                    bridge("copy", checkNotNull(device), staging.absolutePath) {
                        it.write(DarkroomJson.encodeToString(parts).toByteArray(Charsets.UTF_8))
                    }
                    val src = staging.listFiles()?.singleOrNull() ?: return@withLock null
                    if (generation != item.scanGeneration || src.length() == 0L) return@withLock null
                    FileSystem.SYSTEM.atomicMove(src.toOkioPath(), dst.toOkioPath())
                } finally {
                    staging.deleteRecursively()
                }
            }
            dst to raw
        }
    }

    suspend fun extractFastRawPreviewBitmap(item: CameraPhotoItem): Bitmap? = null
    suspend fun prefetchPhoto(item: CameraPhotoItem) = Unit

    suspend fun loadThumbnail(item: CameraPhotoItem) = thumbnailSlots.withPermit {
        val (file, raw) = materializePhotoFile(item, false) ?: return@withPermit null
        if (raw) NativeFilmEngine.extractRawThumbnailBitmap(file) else decodeOrientedSampledBitmap(file, 360)
    }

    companion object {
        fun decodeOrientedSampledBitmap(file: File, maxDim: Int): Bitmap? = runCatching {
            if (file.extension.lowercase() in setOf("heic", "heif", "hif", "avif")) {
                val tmp = File.createTempFile("raster-", ".png", desktopContext.cacheDir)
                try {
                    bridge("raster", file.absolutePath, tmp.absolutePath, maxDim.toString())
                    return@runCatching Bitmap.from(ImageIO.read(tmp))
                } finally {
                    tmp.delete()
                }
            }
            val image = ImageIO.createImageInputStream(file)?.use { stream ->
                val reader = ImageIO.getImageReaders(stream).asSequence().firstOrNull() ?: return@use null
                try {
                    reader.input = stream
                    val step = if (maxDim > 0) maxOf(1, maxOf(reader.getWidth(0), reader.getHeight(0)) / maxDim) else 1
                    reader.read(0, reader.defaultReadParam.apply { setSourceSubsampling(step, step, 0, 0) })
                } finally {
                    reader.dispose()
                }
            } ?: return@runCatching file.inputStream().use { BitmapFactory.decodeStream(it) }
            val orientation = runCatching {
                ImageMetadataReader.readMetadata(file)
                    .getFirstDirectoryOfType(ExifIFD0Directory::class.java)
                    ?.getInteger(ExifIFD0Directory.TAG_ORIENTATION)
            }.getOrNull() ?: 1
            if (orientation !in 2..8) return@runCatching Bitmap.from(image)
            val w = image.width
            val h = image.height
            val out = BufferedImage(
                if (orientation >= 5) h else w,
                if (orientation >= 5) w else h,
                BufferedImage.TYPE_INT_ARGB
            )
            val g = out.createGraphics()
            try {
                g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR)
                g.translate(out.width / 2.0, out.height / 2.0)
                if (orientation in listOf(2, 4, 5, 7)) g.scale(-1.0, 1.0)
                g.rotate(when (orientation) { 3, 4 -> Math.PI; 6, 5 -> Math.PI / 2; 7, 8 -> -Math.PI / 2; else -> 0.0 })
                g.drawImage(image, -w / 2, -h / 2, null)
            } finally {
                g.dispose()
            }
            Bitmap.from(out)
        }.getOrNull()
    }
}
