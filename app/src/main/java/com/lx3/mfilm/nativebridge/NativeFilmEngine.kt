package com.lx3.mfilm.nativebridge

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.lx3.mfilm.model.DevelopSettings
import java.io.File

object NativeFilmEngine {

    @Volatile
    private var initialized = false

    init {
        System.loadLibrary("lx3mfilm")
    }

    // Slot 0..8: SpektraFilm spectral 33^3 .tab
    // Slot 9..14: M-Film native 33^3 LOOK*.LUT
    // Slot 15..16: Analytically baked in C++ (Classic Chrome, Vision3 500T)
    private val ASSET_SLOTS: List<Pair<Int, String>> = listOf(
        0 to "luts/spektra/portra400.tab",
        1 to "luts/spektra/portra160.tab",
        2 to "luts/spektra/portra800.tab",
        3 to "luts/spektra/gold200.tab",
        4 to "luts/spektra/ektar100.tab",
        5 to "luts/spektra/pro400h.tab",
        6 to "luts/spektra/kodachrome64.tab",
        7 to "luts/spektra/provia100f.tab",
        8 to "luts/spektra/velvia100.tab",
        9 to "luts/LOOK01.LUT",  // CineStill 800T
        10 to "luts/LOOK04.LUT", // Fuji Superia 400
        11 to "luts/LOOK00.LUT", // Kodak Portra 400 Classic Warm
        12 to "luts/LOOK05.LUT", // Fuji Velvia 50
        13 to "luts/LOOK07.LUT", // Kodak Tri-X 400
        14 to "luts/LOOK06.LUT"  // Ilford HP5 Plus 400
    )

    fun ensureInitialized(context: Context) {
        if (initialized) return
        synchronized(this) {
            if (initialized) return
            val am = context.assets
            for ((slot, path) in ASSET_SLOTS) {
                am.open(path).use { input ->
                    val bytes = input.readBytes()
                    nativeLoadBuiltinLut(slot, bytes)
                }
            }
            initialized = true
        }
    }

    private var cubeBytes: ByteArray? = null
    @Synchronized fun storeActiveCube(context: Context): String {
        val bytes=checkNotNull(cubeBytes) { "自定义 LUT 尚未加载" }
        val key=java.security.MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
        val dir=File(context.filesDir,"recipe_luts").apply { mkdirs() }
        val file=File(dir,key)
        if (!file.exists()) {
            val tmp=File.createTempFile("lut",".tmp",dir)
            try { tmp.writeBytes(bytes); check(tmp.renameTo(file)) } finally { tmp.delete() }
        }
        return key
    }
    @Synchronized fun renderRecipe(context:Context,cube:String?,handle:Long,settings:DevelopSettings,output:Bitmap): Boolean {
        if (cube==null || settings.filmIndex!=-1) return render(handle,settings,false,output)
        require(cube.matches(Regex("[0-9a-f]{64}")))
        val saved=cubeBytes
        return try {
            val bytes=try { File(File(context.filesDir,"recipe_luts"),cube).readBytes() } catch (_:java.io.IOException) { return false }
            if (!nativeLoadCustomCube(bytes).startsWith("OK:")) return false
            render(handle,settings,false,output)
        } finally { if(saved!=null) nativeLoadCustomCube(saved) }
    }
    @Synchronized fun loadCustomCube(bytes: ByteArray): Result<String> {
        val resp = nativeLoadCustomCube(bytes)
        return if (resp.startsWith("OK:")) {
            cubeBytes=bytes
            Result.success(resp.removePrefix("OK:"))
        } else {
            Result.failure(IllegalArgumentException(resp.removePrefix("ERR:")))
        }
    }

    fun extractRawThumbnailBitmap(rawFile: File): Bitmap? {
        val jpeg = nativeExtractRawThumb(rawFile.absolutePath) ?: return null
        return BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size)
    }

    fun decodeRawToHandle(rawFile: File, maxDim: Int, halfSize: Boolean): Long {
        return nativeDecodeRaw(rawFile.absolutePath, maxDim, halfSize)
    }

    fun loadBitmapToHandle(bitmap: Bitmap): Long {
        val argb = if (bitmap.config == Bitmap.Config.ARGB_8888) {
            bitmap
        } else {
            bitmap.copy(Bitmap.Config.ARGB_8888, false)
        }
        val handle = nativeLoadFromBitmap(argb)
        if (argb !== bitmap) argb.recycle()
        return handle
    }

    fun createMiniHandle(srcHandle: Long, maxDim: Int = 180): Long {
        if (srcHandle == 0L) return 0L
        return nativeCreateMiniHandle(srcHandle, maxDim)
    }

    fun getImageSize(handle: Long): Pair<Int, Int>? {
        val arr = nativeGetImageSize(handle) ?: return null
        if (arr.size < 2) return null
        return arr[0] to arr[1]
    }

    @Synchronized fun render(
        handle: Long,
        settings: DevelopSettings,
        bypassOriginal: Boolean,
        outBitmap: Bitmap
    ): Boolean {
        return nativeRenderToBitmap(
            handle,
            settings.filmIndex,
            settings.intensity,
            settings.exposureEv,
            settings.warmth,
            settings.tint,
            settings.pushStops,
            settings.bwFilter.ordinal,
            settings.halationScale,
            settings.halationThreshold,
            settings.bloomScale,
            settings.grainScale,
            settings.grainSize,
            settings.vignetteScale,
            settings.printPaper.ordinal,
            bypassOriginal,
            outBitmap
        )
    }

    fun releaseHandle(handle: Long) {
        if (handle != 0L) nativeReleaseImage(handle)
    }

    private external fun nativeLoadBuiltinLut(index: Int, data: ByteArray): Boolean
    private external fun nativeLoadCustomCube(utf8Bytes: ByteArray): String
    private external fun nativeExtractRawThumb(path: String): ByteArray?
    private external fun nativeDecodeRaw(path: String, maxDim: Int, halfSize: Boolean): Long
    private external fun nativeLoadFromBitmap(bitmap: Bitmap): Long
    private external fun nativeCreateMiniHandle(srcHandle: Long, maxDim: Int): Long
    private external fun nativeGetImageSize(handle: Long): IntArray?
    private external fun nativeRenderToBitmap(
        handle: Long,
        filmIndex: Int,
        intensity: Float,
        exposureEv: Float,
        warmth: Float,
        tint: Float,
        pushStops: Float,
        bwFilter: Int,
        halationScale: Float,
        halationThreshold: Float,
        bloomScale: Float,
        grainScale: Float,
        grainSize: Float,
        vignetteScale: Float,
        printPaper: Int,
        bypassOriginal: Boolean,
        outBitmap: Bitmap
    ): Boolean

    private external fun nativeReleaseImage(handle: Long)
}
