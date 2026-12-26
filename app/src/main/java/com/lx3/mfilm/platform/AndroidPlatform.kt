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

private const val KEYSTORE_PROVIDER = "AndroidKeyStore"
private const val AI_SECRET_ALIAS = "ccd_film_ai_key_v1"
private const val ENC_PREFIX = "ENCv1:"

private val dataStoreCache = java.util.concurrent.ConcurrentHashMap<String, androidx.datastore.core.DataStore<androidx.datastore.preferences.core.Preferences>>()

fun darkroomPrefsDataStore(
    context: Context,
    name: String
): androidx.datastore.core.DataStore<androidx.datastore.preferences.core.Preferences> {
    val appCtx = context.applicationContext ?: context
    val dsFile = File(File(appCtx.filesDir, "datastore").apply { mkdirs() }, "$name.preferences_pb").canonicalFile
    return dataStoreCache.computeIfAbsent(dsFile.absolutePath) { path ->
        androidx.datastore.preferences.core.PreferenceDataStoreFactory.createWithPath(
            produceFile = { okio.Path.run { path.toPath() } }
        )
    }
}

fun readLegacyPrefSnapshot(context: Context, prefsName: String): Map<String, Any?> = runCatching {
    val appCtx = context.applicationContext ?: context
    appCtx.getSharedPreferences(prefsName, android.content.Context.MODE_PRIVATE).all.toMap()
}.getOrDefault(emptyMap())

fun isSecretEncrypted(stored: String): Boolean = stored.startsWith(ENC_PREFIX)

private fun getOrCreateSecretKey(): javax.crypto.SecretKey {
    val ks = java.security.KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
    (ks.getKey(AI_SECRET_ALIAS, null) as? javax.crypto.SecretKey)?.let { return it }
    val kg = javax.crypto.KeyGenerator.getInstance(
        android.security.keystore.KeyProperties.KEY_ALGORITHM_AES,
        KEYSTORE_PROVIDER
    )
    kg.init(
        android.security.keystore.KeyGenParameterSpec.Builder(
            AI_SECRET_ALIAS,
            android.security.keystore.KeyProperties.PURPOSE_ENCRYPT or
                android.security.keystore.KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(android.security.keystore.KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(android.security.keystore.KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
    )
    return kg.generateKey()
}

/**
 * Encrypts user API keys via AndroidKeyStore AES-256-GCM.
 * Never swallows encryption errors by returning "" (which previously wiped saved keys silently).
 */
fun protectSecret(plain: String): String {
    if (plain.isEmpty()) return ""
    val cipher = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding")
    cipher.init(javax.crypto.Cipher.ENCRYPT_MODE, getOrCreateSecretKey())
    val ivB64 = java.util.Base64.getEncoder().encodeToString(cipher.iv)
    val ctB64 = java.util.Base64.getEncoder().encodeToString(cipher.doFinal(plain.toByteArray(Charsets.UTF_8)))
    return "$ENC_PREFIX$ivB64:$ctB64"
}

fun unprotectSecret(stored: String): String {
    if (stored.isEmpty()) return ""
    if (!stored.startsWith(ENC_PREFIX)) return stored
    return runCatching {
        val parts = stored.removePrefix(ENC_PREFIX).split(':', limit = 2)
        if (parts.size != 2) return@runCatching ""
        val iv = java.util.Base64.getDecoder().decode(parts[0])
        val ct = java.util.Base64.getDecoder().decode(parts[1])
        val cipher = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(
            javax.crypto.Cipher.DECRYPT_MODE,
            getOrCreateSecretKey(),
            javax.crypto.spec.GCMParameterSpec(128, iv)
        )
        String(cipher.doFinal(ct), Charsets.UTF_8)
    }.onFailure {
        android.util.Log.w("AndroidPlatform", "Keystore decrypt failed; returning empty", it)
    }.getOrDefault("")
}
