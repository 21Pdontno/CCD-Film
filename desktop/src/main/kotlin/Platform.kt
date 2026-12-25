package com.lx3.mfilm.platform

import androidx.compose.runtime.*
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toComposeImageBitmap
import com.google.gson.Gson
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import java.io.*
import java.awt.Desktop
import java.awt.image.BufferedImage
import java.nio.ByteBuffer
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import javax.imageio.ImageIO

val home = File(System.getProperty("ccd.home","desktop/build")).absoluteFile
val dataRoot = File(System.getProperty("ccd.data",File(home,"data").path)).apply { mkdirs() }
val outputRoot = File(System.getProperty("ccd.output",File(dataRoot,"Pictures/CCD-Film").path))
const val canDeleteOriginals=false
object Assets {
    fun open(name:String)=checkNotNull(javaClass.classLoader.getResourceAsStream(name)) { name }
}
class Context {
    val applicationContext get()=this
    val filesDir=File(dataRoot,"settings").apply { mkdirs() }
    val cacheDir=File(dataRoot,"cache").apply { mkdirs() }
    val assets=Assets
    fun getSharedPreferences(key:String,mode:Int)=Preferences(File(filesDir,"$key.json"))
    companion object { const val MODE_PRIVATE=0 }
}
typealias Application=Context
data class Uri(val path:String) {
    override fun toString()=path
    companion object { fun parse(path:String)=Uri(path) }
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
    return java.io.ByteArrayOutputStream().use { baos ->
        ImageIO.createImageOutputStream(baos).use { ios ->
            val writer = ImageIO.getImageWritersByFormatName("jpeg").next()
            try {
                writer.output = ios
                val param = writer.defaultWriteParam.apply {
                    compressionMode = javax.imageio.ImageWriteParam.MODE_EXPLICIT
                    compressionQuality = quality.coerceIn(40, 95) / 100f
                }
                writer.write(null, javax.imageio.IIOImage(rgb, null, null), param)
            } finally { writer.dispose() }
        }
        baos.toByteArray()
    }
}

private val dataStoreCache = java.util.concurrent.ConcurrentHashMap<String, androidx.datastore.core.DataStore<androidx.datastore.preferences.core.Preferences>>()

class Preferences(private val file:File) {
    // Backed by official Jetpack DataStore Multiplatform (androidx.datastore:datastore-preferences-core:1.1.4).
    private val dsFile = File(file.parentFile, file.nameWithoutExtension + ".preferences_pb").canonicalFile
    private val store = dataStoreCache.computeIfAbsent(dsFile.absolutePath) { path ->
        androidx.datastore.preferences.core.PreferenceDataStoreFactory.createWithPath(
            produceFile = { okio.Path.run { path.toPath() } }
        )
    }
    private val gson=Gson()
    val all: MutableMap<String, Any?> = run {
        val loaded = runCatching {
            runBlocking { store.data.first() }
        }.getOrNull()
        val map: MutableMap<String, Any?> = mutableMapOf()
        loaded?.asMap()?.forEach { (k, v) -> map[k.name] = v }
        // One-time migration from legacy JSON prefs file if DataStore is empty.
        if (map.isEmpty() && file.isFile) {
            runCatching {
                val legacy = gson.fromJson(file.readText(), Map::class.java)
                legacy?.entries?.forEach { (k, v) -> if (k is String) map[k] = v }
            }
        }
        map
    }
    fun getString(k:String,d:String?)=all[k] as? String ?: d
    fun getStringSet(k:String,d:Set<String>?)=(all[k] as? Collection<*>)?.filterIsInstance<String>()?.toSet() ?: d
    fun getBoolean(k:String,d:Boolean)=all[k] as? Boolean ?: d
    fun getInt(k:String,d:Int)=(all[k] as? Number)?.toInt() ?: d
    fun edit()=this
    fun putString(k:String,v:String?)=also { if (v == null) all.remove(k) else all[k]=v }
    fun putStringSet(k:String,v:Set<String>)=also { all[k]=v }
    fun putInt(k:String,v:Int)=also { all[k]=v }
    fun putBoolean(k:String,v:Boolean)=also { all[k]=v }
    fun remove(k:String)=also { all.remove(k) }
    @Synchronized fun commit()=runCatching {
        val snapshot = all.toMap()
        kotlinx.coroutines.runBlocking {
            store.updateData { prefs ->
                val mut = prefs.toMutablePreferences()
                mut.clear()
                for ((k, v) in snapshot) when (v) {
                    is Boolean -> mut[androidx.datastore.preferences.core.booleanPreferencesKey(k)] = v
                    is Int -> mut[androidx.datastore.preferences.core.intPreferencesKey(k)] = v
                    is Long -> mut[androidx.datastore.preferences.core.longPreferencesKey(k)] = v
                    is String -> mut[androidx.datastore.preferences.core.stringPreferencesKey(k)] = v
                    is Set<*> -> mut[androidx.datastore.preferences.core.stringSetPreferencesKey(k)] = v.filterIsInstance<String>().toSet()
                    is Collection<*> -> mut[androidx.datastore.preferences.core.stringSetPreferencesKey(k)] = v.filterIsInstance<String>().toSet()
                    is Number -> mut[androidx.datastore.preferences.core.intPreferencesKey(k)] = v.toInt()
                }
                mut.toPreferences()
            }
        }
    }.isSuccess
    fun apply(){ commit() }
}
// Desktop stores user API config inside the local user Data/settings DataStore.
fun protectSecret(plain: String): String = plain
fun unprotectSecret(stored: String): String = stored
open class PlatformViewModel(app:Application) {
    protected val workScope=CoroutineScope(Dispatchers.Main.immediate+SupervisorJob())
    open fun onCleared(){ workScope.cancel() }
}
open class LruCache<K,V>(private val limit:Int) {
    private val entries=LinkedHashMap<K,V>(32,.75f,true)
    open fun sizeOf(key:K,value:V)=1
    @Synchronized fun get(key:K)=entries[key]
    @Synchronized fun snapshot()=entries.toMap()
    @Synchronized fun put(key:K,item:V) {
        entries[key]=item
        while(entries.isNotEmpty() && entries.entries.sumOf { sizeOf(it.key,it.value) }>limit)
            entries.remove(entries.keys.first())
    }
    @Synchronized fun evictAll()=entries.clear()
}
val desktopContext=Context()
fun platformContext()=desktopContext
fun canShowLabel()=true
var back: (() -> Unit)?=null
@Composable fun PlatformBack(enabled:Boolean,action:()->Unit){ SideEffect { back=action.takeIf { enabled } } }
fun Context.showPhoto(uri:Uri)=Desktop.getDesktop().open(File(uri.path))
fun Context.mayRead(uri:Uri)=File(uri.path).isDirectory
fun Context.keepAccess(uri:Uri)=Unit
fun Context.openSource(uri:Uri)=File(uri.path).takeIf { it.isFile }?.inputStream()
fun Context.displayName(uri:Uri)=File(uri.path).name
fun Context.localFile(uri:Uri,name:String)=File(uri.path).takeIf { it.isFile }
fun logDetectionFailure(e:Throwable) { e.printStackTrace() }

const val argbConfig=1
class Bitmap(val width:Int,val height:Int) {
    val byteCount=Math.multiplyExact(Math.multiplyExact(width,height),4)
    val pixels:ByteBuffer=ByteBuffer.allocateDirect(byteCount)
    val config=argbConfig
    fun copy(config:Int,mutable:Boolean)=Bitmap(width,height).also { it.pixels.duplicate().put(pixels.duplicate()) }
    fun recycle() { display=null }
    private var display:androidx.compose.ui.graphics.ImageBitmap?=null
    fun displayImage()=display ?: toAwt().toComposeImageBitmap().also { display=it }
    fun rgba()=ByteArray(byteCount).also { pixels.duplicate().get(it) }
    fun toAwt():BufferedImage {
        val out=BufferedImage(width,height,BufferedImage.TYPE_INT_ARGB)
        val data=(out.raster.dataBuffer as java.awt.image.DataBufferInt).data
        val input=pixels.duplicate().asIntBuffer()
        for(i in data.indices) data[i]=Integer.rotateRight(input.get(),8)
        return out
    }
    fun setImage(img:BufferedImage) {
        display=null
        val output=pixels.duplicate().asIntBuffer()
        val row=IntArray(width)
        for(y in 0 until height) {
            img.getRGB(0,y,width,1,row,0,width)
            for(v in row) output.put(Integer.rotateLeft(v,8))
        }
    }
    companion object {
        fun createBitmap(w:Int,h:Int,config:Int)=Bitmap(w,h)
        fun from(img:BufferedImage)=Bitmap(img.width,img.height).also { it.setImage(img) }
    }
}
object BitmapFactory {
    fun decodeByteArray(bytes:ByteArray,start:Int,size:Int)=decodeStream(bytes.inputStream(start,size))
    fun decodeStream(input:InputStream):Bitmap?=runCatching {
        val bytes=input.readBytes()
        ImageIO.read(bytes.inputStream())?.let { Bitmap.from(it) } ?:
            org.jetbrains.skia.Image.makeFromEncoded(bytes).use { image ->
                image.encodeToData(org.jetbrains.skia.EncodedImageFormat.PNG)?.use {
                    Bitmap.from(ImageIO.read(it.bytes.inputStream()))
                }
            }
    }.getOrNull()
}
fun bridge(vararg args:String,send:(OutputStream)->Unit={}):String {
    val exe=File(home,"ccd-bridge/ccd-bridge.exe")
    val process=ProcessBuilder(listOf(exe.path)+args).apply {
        environment()["MPLCONFIGDIR"]=File(dataRoot,"mpl").path
        environment()["TEMP"]=desktopContext.cacheDir.path
        environment()["TMP"]=desktopContext.cacheDir.path
        redirectError(ProcessBuilder.Redirect.INHERIT)
    }.start()
    try {
        process.outputStream.use(send)
        val text=process.inputStream.bufferedReader().readText()
        check(process.waitFor()==0) { "无法完成操作 · ${args.first()}" }
        return text
    } finally { process.destroy() }
}

const val zoomHint="滚轮缩放"
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
fun Modifier.wheelZoom(change:(Float)->Unit)=onPointerEvent(PointerEventType.Scroll) { event ->
    val delta=event.changes.firstOrNull()?.scrollDelta?.y ?: 0f
    if(delta!=0f) {
        change((1f-.10f*delta).coerceIn(.65f,1.4f))
        event.changes.forEach { it.consume() }
    }
}

@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
fun Modifier.wheelStep(onStep:(Int)->Unit)=onPointerEvent(PointerEventType.Scroll) { event ->
    val delta=event.changes.firstOrNull()?.scrollDelta?.y ?: 0f
    if(delta!=0f) {
        onStep(if(delta>0f) 1 else -1)
        event.changes.forEach { it.consume() }
    }
}

fun decodeThumb(bytes:ByteArray):Bitmap?=runCatching {
    ImageIO.createImageInputStream(bytes.inputStream()).use { stream ->
        val reader=ImageIO.getImageReaders(stream).asSequence().firstOrNull() ?: return@use null
        try {
            reader.input=stream
            val step=maxOf(1,maxOf(reader.getWidth(0),reader.getHeight(0))/360)
            Bitmap.from(reader.read(0,reader.defaultReadParam.apply { setSourceSubsampling(step,step,0,0) }))
        } finally { reader.dispose() }
    }
}.getOrNull()
