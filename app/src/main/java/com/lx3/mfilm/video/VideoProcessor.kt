package com.lx3.mfilm.video

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import androidx.annotation.OptIn
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.FrameDropEffect
import androidx.media3.effect.SingleColorLut
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import com.lx3.mfilm.model.DevelopSettings
import com.lx3.mfilm.nativebridge.NativeFilmEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import kotlin.coroutines.resume
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.roundToInt

data class VideoInfo(
    val file: File,
    val width: Int,
    val height: Int,
    val durationMs: Long,
    val fps: Float,
    val hasAudio: Boolean
)

/**
 * Android hardware GPU video grading powered by official Jetpack Media3 Transformer + SingleColorLut.
 * Replaces hand-rolled GLSL 3D-LUT texture packing and shader sampling.
 */
object VideoProcessor {

    private const val LUT_SIZE = 33
    private const val CIN_BLACK = 0.0108

    fun probe(context: Context, file: File): VideoInfo? = runCatching {
        if (!file.isFile) return null
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(file.absolutePath)
            val rawW = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
            val rawH = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
            val rot = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
            val w = if (rot == 90 || rot == 270) rawH else rawW
            val h = if (rot == 90 || rot == 270) rawW else rawH
            val dur = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            val hasAudio = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO) == "yes"
            val fps = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_CAPTURE_FRAMERATE)?.toFloatOrNull() ?: 30f
            } else 30f
            if (w <= 0 || h <= 0) return null
            VideoInfo(file, w, h, dur.coerceAtLeast(100L), fps.coerceIn(12f, 60f), hasAudio)
        } finally {
            retriever.release()
        }
    }.getOrNull()

    fun extractPreviewFrame(context: Context, file: File, timeMs: Long, maxDim: Int = 640): Bitmap? = runCatching {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(file.absolutePath)
            val raw = retriever.getFrameAtTime(timeMs.coerceAtLeast(0L) * 1000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                ?: return null
            val longest = maxOf(raw.width, raw.height)
            val scaled = if (longest > maxDim) {
                val ratio = maxDim.toFloat() / longest.toFloat()
                val dstW = (raw.width * ratio).roundToInt().coerceAtLeast(2)
                val dstH = (raw.height * ratio).roundToInt().coerceAtLeast(2)
                Bitmap.createScaledBitmap(raw, dstW, dstH, true).also {
                    if (it !== raw) raw.recycle()
                }
            } else raw
            if (scaled.config == Bitmap.Config.ARGB_8888) scaled
            else scaled.copy(Bitmap.Config.ARGB_8888, false).also { scaled.recycle() }
        } finally {
            retriever.release()
        }
    }.getOrNull()

    private fun linearToCineonIndex(lin: Double): Double {
        val x = lin.coerceAtLeast(0.0) * (1.0 - CIN_BLACK) + CIN_BLACK
        return ((685.0 + 300.0 * log10(x)) / 1023.0).coerceIn(0.0, 1.0) * (LUT_SIZE - 1)
    }

    private fun sampleCineon33(lut: ByteArray, rIdx: Double, gIdx: Double, bIdx: Double): IntArray {
        val r0 = rIdx.toInt().coerceIn(0, LUT_SIZE - 2)
        val g0 = gIdx.toInt().coerceIn(0, LUT_SIZE - 2)
        val b0 = bIdx.toInt().coerceIn(0, LUT_SIZE - 2)
        val fr = rIdx - r0
        val fg = gIdx - g0
        val fb = bIdx - b0
        fun px(r: Int, g: Int, b: Int, c: Int): Double =
            (lut[((b * LUT_SIZE + g) * LUT_SIZE + r) * 3 + c].toInt() and 0xFF).toDouble()
        val out = IntArray(3)
        for (c in 0..2) {
            val c00 = px(r0, g0, b0, c) * (1.0 - fr) + px(r0 + 1, g0, b0, c) * fr
            val c10 = px(r0, g0 + 1, b0, c) * (1.0 - fr) + px(r0 + 1, g0 + 1, b0, c) * fr
            val c01 = px(r0, g0, b0 + 1, c) * (1.0 - fr) + px(r0 + 1, g0, b0 + 1, c) * fr
            val c11 = px(r0, g0 + 1, b0 + 1, c) * (1.0 - fr) + px(r0 + 1, g0 + 1, b0 + 1, c) * fr
            val c0 = c00 * (1.0 - fg) + c10 * fg
            val c1 = c01 * (1.0 - fg) + c11 * fg
            out[c] = (c0 * (1.0 - fb) + c1 * fb).roundToInt().coerceIn(0, 255)
        }
        return out
    }

    /** Bakes Cineon 33^3 LUT + exposure/WB/push/intensity into a standard sRGB 3D cube for Media3 SingleColorLut. */
    private fun buildMedia3ColorLutCube(rgb33: ByteArray, s: DevelopSettings): Array<Array<IntArray>> {
        val evGain = 2.0.pow((s.exposureEv + s.pushStops * 0.35f).toDouble())
        val wR = (1.0 + s.warmth * 0.22 + s.tint * 0.10).coerceIn(0.5, 1.8)
        val wG = (1.0 - s.tint * 0.12).coerceIn(0.5, 1.8)
        val wB = (1.0 - s.warmth * 0.22 + s.tint * 0.08).coerceIn(0.5, 1.8)
        val intensity = s.intensity.coerceIn(0f, 1f).toDouble()
        val cube = Array(LUT_SIZE) { Array(LUT_SIZE) { IntArray(LUT_SIZE) } }
        for (r in 0 until LUT_SIZE) {
            val sr = r.toDouble() / (LUT_SIZE - 1)
            val lr = linearToCineonIndex(sr.pow(2.2) * evGain * wR)
            for (g in 0 until LUT_SIZE) {
                val sg = g.toDouble() / (LUT_SIZE - 1)
                val lg = linearToCineonIndex(sg.pow(2.2) * evGain * wG)
                for (b in 0 until LUT_SIZE) {
                    val sb = b.toDouble() / (LUT_SIZE - 1)
                    val lb = linearToCineonIndex(sb.pow(2.2) * evGain * wB)
                    val graded = sampleCineon33(rgb33, lr, lg, lb)
                    val outR = (sr * 255.0 * (1.0 - intensity) + graded[0] * intensity).roundToInt().coerceIn(0, 255)
                    val outG = (sg * 255.0 * (1.0 - intensity) + graded[1] * intensity).roundToInt().coerceIn(0, 255)
                    val outB = (sb * 255.0 * (1.0 - intensity) + graded[2] * intensity).roundToInt().coerceIn(0, 255)
                    cube[r][g][b] = Color.rgb(outR, outG, outB)
                }
            }
        }
        return cube
    }

    @OptIn(UnstableApi::class)
    suspend fun exportFilmedVideo(
        context: Context,
        info: VideoInfo,
        settings: DevelopSettings,
        stockName: String,
        trimStartMs: Long,
        trimEndMs: Long,
        muteAudio: Boolean,
        cinema24fps: Boolean,
        onProgress: (Float, String) -> Unit
    ): Result<Uri> = withContext(Dispatchers.IO) {
        runCatching {
            NativeFilmEngine.ensureInitialized(context)
            val lutSlot = settings.filmIndex.coerceIn(0, 42)
            val rgbBytes = NativeFilmEngine.getBuiltinLutBytes(lutSlot)
                ?: error("无法读取胶卷 LUT 数据")
            val singleColorLut = SingleColorLut.createFromCube(buildMedia3ColorLutCube(rgbBytes, settings))

            val tmpOut = File(context.cacheDir, "ccd_vid_${System.currentTimeMillis()}.mp4")
            val safeStock = stockName.replace(Regex("[^A-Za-z0-9_\\-]"), "_")
            val baseName = info.file.nameWithoutExtension.replace(Regex("[^A-Za-z0-9_\\-]"), "_")
            val displayName = "${baseName}_${safeStock}_${System.currentTimeMillis() % 100000}.mp4"

            val mediaItemBuilder = MediaItem.Builder().setUri(Uri.fromFile(info.file))
            if (trimStartMs > 0L || (trimEndMs in 1L until info.durationMs)) {
                val clip = MediaItem.ClippingConfiguration.Builder()
                    .setStartPositionMs(trimStartMs.coerceAtLeast(0L))
                    .apply {
                        if (trimEndMs > trimStartMs) setEndPositionMs(trimEndMs.coerceAtMost(info.durationMs))
                    }
                    .build()
                mediaItemBuilder.setClippingConfiguration(clip)
            }

            val videoEffects = mutableListOf<Effect>(singleColorLut)
            if (cinema24fps) {
                videoEffects.add(FrameDropEffect.createDefaultFrameDropEffect(24f))
            }

            val editedItem = EditedMediaItem.Builder(mediaItemBuilder.build())
                .setRemoveAudio(muteAudio)
                .setEffects(Effects(emptyList(), videoEffects))
                .build()

            try {
                suspendCancellableCoroutine<Unit> { cont ->
                    val mainHandler = Handler(Looper.getMainLooper())
                    lateinit var transformer: Transformer
                    val progressHolder = ProgressHolder()
                    val poll = object : Runnable {
                        override fun run() {
                            if (!cont.isActive) return
                            val state = transformer.getProgress(progressHolder)
                            if (state == Transformer.PROGRESS_STATE_AVAILABLE) {
                                val frac = (progressHolder.progress / 100f).coerceIn(0.02f, 0.98f)
                                onProgress(frac, "GPU 硬件显影导出中 ${progressHolder.progress}%…")
                            }
                            mainHandler.postDelayed(this, 250L)
                        }
                    }

                    mainHandler.post {
                        transformer = Transformer.Builder(context)
                            .setVideoMimeType(MimeTypes.VIDEO_H264)
                            .addListener(object : Transformer.Listener {
                                override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                                    mainHandler.removeCallbacks(poll)
                                    if (cont.isActive) cont.resume(Unit)
                                }

                                override fun onError(
                                    composition: Composition,
                                    exportResult: ExportResult,
                                    exportException: ExportException
                                ) {
                                    mainHandler.removeCallbacks(poll)
                                    if (cont.isActive) cont.cancel(exportException)
                                }
                            })
                            .build()
                        transformer.start(editedItem, tmpOut.absolutePath)
                        mainHandler.postDelayed(poll, 250L)
                    }

                    cont.invokeOnCancellation {
                        mainHandler.post {
                            mainHandler.removeCallbacks(poll)
                            runCatching { transformer.cancel() }
                        }
                    }
                }

                val values = ContentValues().apply {
                    put(MediaStore.Video.Media.DISPLAY_NAME, displayName)
                    put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        put(MediaStore.Video.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MOVIES}/CCD-Film")
                        put(MediaStore.Video.Media.IS_PENDING, 1)
                    }
                }
                val resolver = context.contentResolver
                val outUri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
                    ?: error("无法创建相册视频记录")
                resolver.openOutputStream(outUri)?.use { out ->
                    FileInputStream(tmpOut).use { it.copyTo(out) }
                } ?: error("无法写入视频文件")
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    values.clear()
                    values.put(MediaStore.Video.Media.IS_PENDING, 0)
                    resolver.update(outUri, values, null, null)
                }
                onProgress(1f, "视频已保存至 Movies/CCD-Film")
                outUri
            } finally {
                tmpOut.delete()
            }
        }
    }
}
