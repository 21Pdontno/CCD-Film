package com.lx3.mfilm.platform

import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.input.pointer.*
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.lx3.mfilm.settings.DarkroomJson
import com.sun.jna.platform.win32.Crypt32Util
import kotlinx.coroutines.*
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import java.awt.Desktop
import java.awt.image.BufferedImage
import java.io.*
import java.nio.ByteBuffer
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import javax.imageio.ImageIO

val home = File(System.getProperty("ccd.home", "desktop/build")).absoluteFile
val dataRoot = File(System.getProperty("ccd.data", File(home, "data").path)).apply { mkdirs() }
val outputRoot = File(System.getProperty("ccd.output", File(dataRoot, "Pictures/CCD-Film").path))
const val canDeleteOriginals = false

object Assets {
    fun open(name: String) = checkNotNull(javaClass.classLoader.getResourceAsStream(name)) { name }
}

class Context {
    val applicationContext get() = this
    val filesDir = File(dataRoot, "settings").apply { mkdirs() }
    val cacheDir = File(dataRoot, "cache").apply { mkdirs() }
    val assets = Assets
    companion object { const val MODE_PRIVATE = 0 }
}

typealias Application = Context

data class Uri(val path: String) {
    override fun toString() = path
    companion object { fun parse(path: String) = Uri(path) }
}

fun initOpenCv(): Boolean = runCatching { nu.pattern.OpenCV.loadLocally(); true }.getOrDefault(false)

fun Bitmap.readRgbaBytes(): ByteArray = rgba()
fun Bitmap.writeRgbaBytes(bytes: ByteArray) {
    val buf = pixels.duplicate()
    buf.clear()
    buf.put(bytes)
}

fun Bitmap.encodePreviewJpeg(maxDim: Int = 512, quality: Int = 78): ByteArray {
    val awt = toAwt()
    val maxSide = maxOf(awt.width, awt.height).coerceAtLeast(1)
    val tw = if (maxSide > maxDim) (awt.width * maxDim / maxSide).coerceAtLeast(1) else awt.width
    val th = if (maxSide > maxDim) (awt.height * maxDim / maxSide).coerceAtLeast(1) else awt.height
    val rgb = BufferedImage(tw, th, BufferedImage.TYPE_INT_RGB).apply {
        createGraphics().apply {
            setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION, java.awt.RenderingHints.VALUE_INTERPOLATION_BILINEAR)
            drawImage(awt, 0, 0, tw, th, null)
            dispose()
        }
    }
    return ByteArrayOutputStream().use { baos ->
        ImageIO.createImageOutputStream(baos).use { ios ->
            val writer = ImageIO.getImageWritersByFormatName("jpeg").next()
            try {
                writer.output = ios
                val param = writer.defaultWriteParam.apply {
                    compressionMode = javax.imageio.ImageWriteParam.MODE_EXPLICIT
                    compressionQuality = quality.coerceIn(40, 95) / 100f
                }
                writer.write(null, javax.imageio.IIOImage(rgb, null, null), param)
            } finally {
                writer.dispose()
            }
        }
        baos.toByteArray()
    }
}

private val dataStoreCache = ConcurrentHashMap<String, DataStore<androidx.datastore.preferences.core.Preferences>>()

/** Single-instance Jetpack DataStore Multiplatform provider (eliminates the old mut.clear() Preferences shim). */
fun darkroomPrefsDataStore(
    context: Context,
    name: String
): DataStore<androidx.datastore.preferences.core.Preferences> {
    val dsFile = File(context.filesDir, "$name.preferences_pb").canonicalFile
    return dataStoreCache.computeIfAbsent(dsFile.absolutePath) { path ->
        androidx.datastore.preferences.core.PreferenceDataStoreFactory.createWithPath(
            produceFile = { okio.Path.run { path.toPath() } }
        )
    }
}

/** One-time read of legacy JSON prefs file if migrating onto DataStore. */
fun readLegacyPrefSnapshot(context: Context, prefsName: String): Map<String, Any?> {
    val f = File(context.filesDir, "$prefsName.json")
    if (!f.isFile) return emptyMap()
    return runCatching {
        val obj = DarkroomJson.parseToJsonElement(f.readText(Charsets.UTF_8)).jsonObject
        val out = LinkedHashMap<String, Any?>()
        for ((k, v) in obj) {
            when (v) {
                is JsonPrimitive -> when {
                    v.isString -> out[k] = v.content
                    v.booleanOrNull != null -> out[k] = v.booleanOrNull
                    v.intOrNull != null -> out[k] = v.intOrNull
                }
                is JsonArray -> out[k] = v.mapNotNull { (it as? JsonPrimitive)?.content }.toSet()
                is JsonObject -> Unit
            }
        }
        out
    }.getOrDefault(emptyMap())
}

private const val DPAPI_PREFIX = "DPAPIv1:"

fun isSecretEncrypted(stored: String): Boolean = stored.startsWith(DPAPI_PREFIX)

/**
 * Encrypts Desktop user API keys using Windows DPAPI (`net.java.dev.jna:jna-platform` Crypt32Util),
 * bound strictly to the current Windows user account. Throws on failure rather than storing plaintext or "".
 */
fun protectSecret(plain: String): String {
    if (plain.isEmpty()) return ""
    val encrypted = Crypt32Util.cryptProtectData(plain.toByteArray(Charsets.UTF_8))
    return DPAPI_PREFIX + Base64.getEncoder().encodeToString(encrypted)
}

fun unprotectSecret(stored: String): String {
    if (stored.isEmpty()) return ""
    if (!stored.startsWith(DPAPI_PREFIX)) return stored // Legacy plaintext; caller upgrades transparently
    return runCatching {
        val bytes = Base64.getDecoder().decode(stored.removePrefix(DPAPI_PREFIX))
        String(Crypt32Util.cryptUnprotectData(bytes), Charsets.UTF_8)
    }.onFailure {
        System.err.println("[DesktopPlatform] DPAPI decrypt failed: ${it.message}")
    }.getOrDefault("")
}

open class PlatformViewModel(app: Application) {
    protected val workScope = CoroutineScope(Dispatchers.Main.immediate + SupervisorJob())
    open fun onCleared() { workScope.cancel() }
}

/** Backed by official `androidx.collection.LruCache` (replaces O(n^2) hand-rolled LinkedHashMap scan). */
typealias LruCache<K, V> = androidx.collection.LruCache<K, V>

val desktopContext = Context()
fun platformContext() = desktopContext
fun canShowLabel() = true
var back: (() -> Unit)? = null
@Composable fun PlatformBack(enabled: Boolean, action: () -> Unit) { SideEffect { back = action.takeIf { enabled } } }
fun Context.showPhoto(uri: Uri) = Desktop.getDesktop().open(File(uri.path))
fun Context.mayRead(uri: Uri) = File(uri.path).isDirectory
fun Context.keepAccess(uri: Uri) = Unit
fun Context.openSource(uri: Uri) = File(uri.path).takeIf { it.isFile }?.inputStream()
fun Context.displayName(uri: Uri) = File(uri.path).name
fun Context.localFile(uri: Uri, name: String) = File(uri.path).takeIf { it.isFile }
fun logDetectionFailure(e: Throwable) { e.printStackTrace() }

const val argbConfig = 1

class Bitmap(val width: Int, val height: Int) {
    val byteCount = Math.multiplyExact(Math.multiplyExact(width, height), 4)
    val pixels: ByteBuffer = ByteBuffer.allocateDirect(byteCount)
    val config = argbConfig
    fun copy(config: Int, mutable: Boolean) = Bitmap(width, height).also { it.pixels.duplicate().put(pixels.duplicate()) }
    fun recycle() { display = null }
    private var display: androidx.compose.ui.graphics.ImageBitmap? = null
    fun displayImage() = display ?: toAwt().toComposeImageBitmap().also { display = it }
    fun rgba() = ByteArray(byteCount).also { pixels.duplicate().get(it) }
    fun toAwt(): BufferedImage {
        val out = BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB)
        val data = (out.raster.dataBuffer as java.awt.image.DataBufferInt).data
        val input = pixels.duplicate().asIntBuffer()
        for (i in data.indices) data[i] = Integer.rotateRight(input.get(), 8)
        return out
    }
    fun setImage(img: BufferedImage) {
        display = null
        val output = pixels.duplicate().asIntBuffer()
        val row = IntArray(width)
        for (y in 0 until height) {
            img.getRGB(0, y, width, 1, row, 0, width)
            for (v in row) output.put(Integer.rotateLeft(v, 8))
        }
    }
    companion object {
        fun createBitmap(w: Int, h: Int, config: Int) = Bitmap(w, h)
        fun from(img: BufferedImage) = Bitmap(img.width, img.height).also { it.setImage(img) }
    }
}

object BitmapFactory {
    fun decodeByteArray(bytes: ByteArray, start: Int, size: Int) = decodeStream(bytes.inputStream(start, size))
    fun decodeStream(input: InputStream): Bitmap? = runCatching {
        val bytes = input.readBytes()
        ImageIO.read(bytes.inputStream())?.let { Bitmap.from(it) }
            ?: org.jetbrains.skia.Image.makeFromEncoded(bytes).use { image ->
                image.encodeToData(org.jetbrains.skia.EncodedImageFormat.PNG)?.use {
                    Bitmap.from(ImageIO.read(it.bytes.inputStream()))
                }
            }
    }.getOrNull()
}

/**
 * Invokes bundled ccd-bridge.exe safely: drains stdout concurrently BEFORE finishing stdin write
 * and enforces a hard timeout so pipes can never deadlock or hang the JVM indefinitely.
 */
fun bridge(vararg args: String, timeoutSeconds: Long = 60L, send: (OutputStream) -> Unit = {}): String {
    val exe = File(home, "ccd-bridge/ccd-bridge.exe")
    val process = ProcessBuilder(listOf(exe.path) + args).apply {
        environment()["MPLCONFIGDIR"] = File(dataRoot, "mpl").path
        environment()["TEMP"] = desktopContext.cacheDir.path
        environment()["TMP"] = desktopContext.cacheDir.path
        redirectError(ProcessBuilder.Redirect.INHERIT)
    }.start()
    val stdoutBuf = StringBuilder()
    val readerError = java.util.concurrent.atomic.AtomicReference<Throwable?>(null)
    val readerThread = Thread({
        runCatching {
            process.inputStream.bufferedReader(Charsets.UTF_8).use { r ->
                stdoutBuf.append(r.readText())
            }
        }.onFailure { readerError.set(it) }
    }, "ccd-bridge-stdout").apply {
        isDaemon = true
        start()
    }
    try {
        process.outputStream.use(send)
        val finished = process.waitFor(timeoutSeconds, TimeUnit.SECONDS)
        if (!finished) {
            process.destroyForcibly()
            error("桥接进程超时 (${timeoutSeconds}s) · ${args.firstOrNull().orEmpty()}")
        }
        readerThread.join(5_000L)
        readerError.get()?.let { throw it }
        check(process.exitValue() == 0) { "无法完成操作 · ${args.firstOrNull().orEmpty()}" }
        return stdoutBuf.toString()
    } finally {
        process.destroyForcibly()
    }
}

const val zoomHint = "滚轮缩放"

@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
fun Modifier.wheelZoom(change: (Float) -> Unit) = onPointerEvent(PointerEventType.Scroll) { event ->
    val delta = event.changes.firstOrNull()?.scrollDelta?.y ?: 0f
    if (delta != 0f) {
        change((1f - .10f * delta).coerceIn(.65f, 1.4f))
        event.changes.forEach { it.consume() }
    }
}

@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
fun Modifier.wheelStep(onStep: (Int) -> Unit) = onPointerEvent(PointerEventType.Scroll) { event ->
    val delta = event.changes.firstOrNull()?.scrollDelta?.y ?: 0f
    if (delta != 0f) {
        onStep(if (delta > 0f) 1 else -1)
        event.changes.forEach { it.consume() }
    }
}

fun decodeThumb(bytes: ByteArray): Bitmap? = runCatching {
    ImageIO.createImageInputStream(bytes.inputStream()).use { stream ->
        val reader = ImageIO.getImageReaders(stream).asSequence().firstOrNull() ?: return@use null
        try {
            reader.input = stream
            val step = maxOf(1, maxOf(reader.getWidth(0), reader.getHeight(0)) / 360)
            Bitmap.from(reader.read(0, reader.defaultReadParam.apply { setSourceSubsampling(step, step, 0, 0) }))
        } finally {
            reader.dispose()
        }
    }
}.getOrNull()
