package com.lx3.mfilm.platform

import android.content.Intent
import android.provider.OpenableColumns
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.graphics.asImageBitmap
import androidx.lifecycle.viewModelScope
import java.io.File

typealias Bitmap = android.graphics.Bitmap
typealias BitmapFactory = android.graphics.BitmapFactory
typealias Context = android.content.Context
typealias Uri = android.net.Uri
typealias Application = android.app.Application
typealias LruCache<K,V> = android.util.LruCache<K,V>

open class PlatformViewModel(app:Application): androidx.lifecycle.AndroidViewModel(app) {
    protected val workScope get() = viewModelScope
}
const val canDeleteOriginals = true
@Composable fun platformContext() = LocalContext.current
@Composable fun canShowLabel() = LocalConfiguration.current.run { screenWidthDp >= 230 + 100*fontScale }
@Composable fun PlatformBack(enabled:Boolean, action:()->Unit) = androidx.activity.compose.BackHandler(enabled,action)
fun Bitmap.displayImage() = asImageBitmap()
fun Context.showPhoto(uri:Uri) = startActivity(Intent(Intent.ACTION_VIEW).apply {
    setDataAndType(uri,"image/*")
    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
})
fun Context.mayRead(uri:Uri) = contentResolver.persistedUriPermissions.any { it.uri==uri && it.isReadPermission }
fun Context.keepAccess(uri:Uri) {
    val read=Intent.FLAG_GRANT_READ_URI_PERMISSION
    runCatching { contentResolver.takePersistableUriPermission(uri,read or Intent.FLAG_GRANT_WRITE_URI_PERMISSION) }
        .recoverCatching { contentResolver.takePersistableUriPermission(uri,read) }
}
fun Context.openSource(uri:Uri) = contentResolver.openInputStream(uri)
fun Context.displayName(uri:Uri):String? = contentResolver.query(uri,null,null,null,null)?.use { c ->
    val idx=c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
    if(idx>=0 && c.moveToFirst()) c.getString(idx) else null
}
fun Context.localFile(uri:Uri,name:String):File? = runCatching {
    val dir=File(cacheDir,"local_cache").apply { mkdirs() }
    val ext=name.substringAfterLast('.', "bin").filter { it.isLetterOrDigit() }.take(8)
    openSource(uri)?.use { input ->
        val dst=File.createTempFile("photo_",".$ext",dir)
        try { dst.outputStream().use { input.copyTo(it) }; dst }
        catch(e:Exception) { dst.delete(); throw e }
    }
}.getOrNull()
fun logDetectionFailure(e:Throwable) { android.util.Log.w("PhotoEditor","Face detection unavailable",e) }
fun initOpenCv(): Boolean = runCatching { org.opencv.android.OpenCVLoader.initLocal() }.getOrDefault(false)
fun Bitmap.readRgbaBytes(): ByteArray {
    val buf = java.nio.ByteBuffer.allocate(byteCount)
    copyPixelsToBuffer(buf)
    return buf.array()
}
fun Bitmap.writeRgbaBytes(bytes: ByteArray) {
    copyPixelsFromBuffer(java.nio.ByteBuffer.wrap(bytes))
}
fun Bitmap.encodePreviewJpeg(maxDim: Int = 512, quality: Int = 78): ByteArray {
    val maxSide = maxOf(width, height).coerceAtLeast(1)
    val scaled = if (maxSide > maxDim) {
        val ratio = maxDim.toFloat() / maxSide
        android.graphics.Bitmap.createScaledBitmap(
            this, (width * ratio).toInt().coerceAtLeast(1), (height * ratio).toInt().coerceAtLeast(1), true
        )
    } else this
    return try {
        java.io.ByteArrayOutputStream().use { out ->
            scaled.compress(android.graphics.Bitmap.CompressFormat.JPEG, quality.coerceIn(40, 95), out)
            out.toByteArray()
        }
    } finally {
        if (scaled !== this) scaled.recycle()
    }
}

val argbConfig = android.graphics.Bitmap.Config.ARGB_8888

const val zoomHint="双指缩放"
fun androidx.compose.ui.Modifier.wheelZoom(change:(Float)->Unit)=this
fun androidx.compose.ui.Modifier.wheelStep(onStep:(Int)->Unit)=this

fun decodeThumb(bytes:ByteArray):Bitmap? {
    val options=android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds=true }
    BitmapFactory.decodeByteArray(bytes,0,bytes.size,options)
    if(options.outWidth<=0 || options.outHeight<=0) return null
    options.inJustDecodeBounds=false
    options.inSampleSize=1
    while(maxOf(options.outWidth,options.outHeight)/options.inSampleSize>640) options.inSampleSize*=2
    return BitmapFactory.decodeByteArray(bytes,0,bytes.size,options)
}
