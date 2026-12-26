package com.lx3.mfilm.video

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaMuxer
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
import androidx.media3.effect.BitmapOverlay
import androidx.media3.effect.FrameDropEffect
import androidx.media3.effect.OverlayEffect
import androidx.media3.effect.SingleColorLut
import com.google.common.collect.ImmutableList
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import com.lx3.mfilm.export.ExifExporter
import com.lx3.mfilm.export.FrameMetadata
import com.lx3.mfilm.export.FrameRenderer
import com.lx3.mfilm.model.DevelopSettings
import com.lx3.mfilm.model.FilmFrameStyle
import com.lx3.mfilm.model.MotionPhotoCodec
import com.lx3.mfilm.nativebridge.NativeFilmEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.nio.ByteBuffer
import kotlin.coroutines.coroutineContext
import kotlin.coroutines.resume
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
 * Android hardware GPU video grading + standards-compliant Motion Photo (Live Photo) creator.
 * - Regular unframed videos use Jetpack Media3 Transformer + SingleColorLut.
 * - Live Photos & framed videos use full C++ NativeFilmEngine + FrameRenderer (all 13 borders)
 *   + hardware MediaCodec Surface H.264 encoding + Google Motion Photo V2/V1 XMP muxing.
 */
object VideoProcessor {

    private const val LUT_SIZE = 33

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
            scaleToArgb(raw, maxDim)
        } finally {
            retriever.release()
        }
    }.getOrNull()

    private fun scaleToArgb(raw: Bitmap, maxDim: Int): Bitmap {
        val longest = maxOf(raw.width, raw.height)
        val scaled = if (maxDim > 0 && longest > maxDim) {
            val ratio = maxDim.toFloat() / longest.toFloat()
            val dstW = ((raw.width * ratio).roundToInt() and 0x7FFFFFFE).coerceAtLeast(2)
            val dstH = ((raw.height * ratio).roundToInt() and 0x7FFFFFFE).coerceAtLeast(2)
            Bitmap.createScaledBitmap(raw, dstW, dstH, true).also {
                if (it !== raw) raw.recycle()
            }
        } else raw
        return if (scaled.config == Bitmap.Config.ARGB_8888) scaled
        else scaled.copy(Bitmap.Config.ARGB_8888, false).also { scaled.recycle() }
    }

    private fun ensureEvenSize(bmp: Bitmap): Bitmap {
        val ew = (bmp.width and 0x7FFFFFFE).coerceAtLeast(2)
        val eh = (bmp.height and 0x7FFFFFFE).coerceAtLeast(2)
        if (ew == bmp.width && eh == bmp.height) return bmp
        val out = Bitmap.createBitmap(ew, eh, Bitmap.Config.ARGB_8888)
        Canvas(out).drawBitmap(bmp, Rect(0, 0, ew, eh), Rect(0, 0, ew, eh), Paint(Paint.FILTER_BITMAP_FLAG))
        bmp.recycle()
        return out
    }

    /**
     * Bake a 33x33x33 GPU SingleColorLut directly through our real C++ NativeFilmEngine so Media3
     * hardware export matches ALL 43 film/CCD stocks, custom .cube LUTs, 10 print papers, B&W
     * optical filters, chemical push contrast, and 6-band 18-channel HSL with zero duplicated math.
     */
    private fun buildMedia3ColorLutCube(s: DevelopSettings): Array<Array<IntArray>> {
        val n = LUT_SIZE
        val w = n
        val h = n * n
        val bytes = w * h * 4
        val inBuf = ByteBuffer.allocateDirect(bytes)
        val outBuf = ByteBuffer.allocateDirect(bytes)
        for (b in 0 until n) {
            val bv = ((b * 255) / (n - 1)).toByte()
            for (g in 0 until n) {
                val gv = ((g * 255) / (n - 1)).toByte()
                for (r in 0 until n) {
                    val rv = ((r * 255) / (n - 1)).toByte()
                    inBuf.put(rv).put(gv).put(bv).put(0xFF.toByte())
                }
            }
        }
        inBuf.rewind()
        val colorOnly = s.copy(
            halationScale = 0f,
            bloomScale = 0f,
            grainScale = 0f,
            vignetteScale = 0f,
            lightLeakStyle = com.lx3.mfilm.model.LightLeakStyle.NONE,
            lightLeakStrength = 0f
        )
        val ok = NativeFilmEngine.renderRgbaFrame(inBuf, outBuf, w, h, colorOnly, false, 0)
        val src = if (ok) outBuf else inBuf
        src.rewind()
        val cube = Array(n) { Array(n) { IntArray(n) } }
        for (b in 0 until n) {
            for (g in 0 until n) {
                for (r in 0 until n) {
                    val rv = src.get().toInt() and 0xFF
                    val gv = src.get().toInt() and 0xFF
                    val bv = src.get().toInt() and 0xFF
                    src.get() // alpha
                    cube[r][g][b] = Color.rgb(rv, gv, bv)
                }
            }
        }
        return cube
    }

    private class ReusableRgbaBuffers {
        var inBuf: ByteBuffer? = null
        var outBuf: ByteBuffer? = null
        fun ensure(bytes: Int): Pair<ByteBuffer, ByteBuffer> {
            val curIn = inBuf
            val curOut = outBuf
            if (curIn != null && curOut != null && curIn.capacity() >= bytes && curOut.capacity() >= bytes) {
                curIn.clear(); curIn.limit(bytes)
                curOut.clear(); curOut.limit(bytes)
                return curIn to curOut
            }
            val nIn = ByteBuffer.allocateDirect(bytes)
            val nOut = ByteBuffer.allocateDirect(bytes)
            inBuf = nIn; outBuf = nOut
            return nIn to nOut
        }
    }

    private fun renderSingleFramedBitmap(
        context: Context,
        rawFrame: Bitmap,
        settings: DevelopSettings,
        frameMeta: FrameMetadata,
        frameSeed: Int,
        buffers: ReusableRgbaBuffers
    ): Bitmap {
        val w = rawFrame.width
        val h = rawFrame.height
        val (rgbaIn, rgbaOut) = buffers.ensure(w * h * 4)
        rawFrame.copyPixelsToBuffer(rgbaIn)
        rgbaIn.rewind()
        val ok = NativeFilmEngine.renderRgbaFrame(rgbaIn, rgbaOut, w, h, settings, false, frameSeed)
        val graded = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        if (ok) {
            rgbaOut.rewind()
            graded.copyPixelsFromBuffer(rgbaOut)
        } else {
            Canvas(graded).drawBitmap(rawFrame, 0f, 0f, null)
        }
        if (settings.dateStampEnabled && frameMeta.dateText.isNotBlank()) {
            ExifExporter.drawDateStamp(graded, frameMeta.dateText)
        }
        val framed = if (settings.frameStyle != FilmFrameStyle.NONE) {
            val f = FrameRenderer.applyFrame(context, graded, settings.frameStyle, frameMeta)
            if (f !== graded) graded.recycle()
            f
        } else graded
        return ensureEvenSize(framed)
    }

    /**
     * Hardware H.264 MediaCodec Surface encoder supporting ALL 13 FrameRenderer borders, full C++ film
     * grain/HSL/light-leak per frame, and optional trimmed audio pass-through via MediaExtractor.
     */
    private suspend fun encodeClipWithFrames(
        context: Context,
        info: VideoInfo,
        settings: DevelopSettings,
        frameMeta: FrameMetadata,
        startMs: Long,
        endMs: Long,
        targetFps: Int,
        maxSourceDim: Int,
        muteAudio: Boolean,
        coverTargetMs: Long?,
        onProgress: (Float, String) -> Unit,
        outMp4: File
    ): Bitmap? {
        val durMs = (endMs - startMs).coerceAtLeast(300L)
        val frameCount = ((durMs / 1000.0) * targetFps).roundToInt().coerceIn(4, 180)
        val buffers = ReusableRgbaBuffers()

        val retriever = MediaMetadataRetriever()
        retriever.setDataSource(info.file.absolutePath)

        var coverBitmap: Bitmap? = null
        var bestCoverDelta = Long.MAX_VALUE
        var encoder: MediaCodec? = null
        var inputSurface: android.view.Surface? = null
        var firstOut: Bitmap? = null
        var firstOutConsumed = false
        var muxer: MediaMuxer? = null
        var muxerStarted = false
        var videoTrackIdx = -1
        var audioTrackIdx = -1
        var audioExtractor: MediaExtractor? = null
        var srcAudioTrack = -1

        try {
            // Probe first frame to establish exact framed output dimensions
            val firstRaw0 = retriever.getFrameAtTime(startMs * 1000L, MediaMetadataRetriever.OPTION_CLOSEST)
                ?: retriever.getFrameAtTime(startMs * 1000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                ?: error("无法读取视频首帧")
            val firstRaw = scaleToArgb(firstRaw0, maxSourceDim)
            val firstBmp = renderSingleFramedBitmap(context, firstRaw, settings, frameMeta, 1, buffers)
            firstOut = firstBmp
            firstRaw.recycle()
            // Cap encoded video dimensions to 1080px longest side for universal hardware H.264 compatibility
            val encScale = if (maxOf(firstBmp.width, firstBmp.height) > 1080) {
                1080f / maxOf(firstBmp.width, firstBmp.height).toFloat()
            } else 1f
            val encW = ((firstBmp.width * encScale).roundToInt() and 0x7FFFFFFE).coerceAtLeast(64)
            val encH = ((firstBmp.height * encScale).roundToInt() and 0x7FFFFFFE).coerceAtLeast(64)

            val fmt = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, encW, encH).apply {
                setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
                setInteger(MediaFormat.KEY_BIT_RATE, (encW * encH * 5).coerceIn(2_500_000, 10_000_000))
                setInteger(MediaFormat.KEY_FRAME_RATE, targetFps)
                setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    setInteger(MediaFormat.KEY_MAX_B_FRAMES, 0)
                }
            }
            encoder = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
            encoder.configure(fmt, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            val surface = encoder.createInputSurface()
            inputSurface = surface
            encoder.start()

            muxer = MediaMuxer(outMp4.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)

            // Prepare optional audio pass-through
            if (!muteAudio && info.hasAudio) {
                runCatching {
                    val ex = MediaExtractor()
                    ex.setDataSource(info.file.absolutePath)
                    for (i in 0 until ex.trackCount) {
                        val tf = ex.getTrackFormat(i)
                        val mime = tf.getString(MediaFormat.KEY_MIME) ?: ""
                        if (mime.startsWith("audio/")) {
                            ex.selectTrack(i)
                            audioExtractor = ex
                            srcAudioTrack = i
                            break
                        }
                    }
                    if (srcAudioTrack < 0) ex.release()
                }
            }

            val bufInfo = MediaCodec.BufferInfo()
            val paint = Paint(Paint.FILTER_BITMAP_FLAG)
            val dstRect = Rect(0, 0, encW, encH)
            // Enforce deterministic fixed-FPS video PTS instead of wall-clock lockCanvas timestamps
            // so video stays in tight A/V sync with the trimmed audio track regardless of CPU/C++ frame time.
            var encodedVideoFrameIdx = 0L
            var lastVideoPtsUs = -1L

            fun drainEncoder(eos: Boolean) {
                val enc = encoder ?: return
                if (eos) enc.signalEndOfInputStream()
                var eosRetries = 0
                while (true) {
                    val outIdx = enc.dequeueOutputBuffer(bufInfo, if (eos) 10_000L else 0L)
                    when {
                        outIdx == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                            if (!eos) break
                            if (++eosRetries >= 500) break
                        }
                        outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                            if (!muxerStarted) {
                                videoTrackIdx = muxer!!.addTrack(enc.outputFormat)
                                if (audioExtractor != null && srcAudioTrack >= 0) {
                                    audioTrackIdx = runCatching {
                                        muxer!!.addTrack(audioExtractor!!.getTrackFormat(srcAudioTrack))
                                    }.getOrDefault(-1)
                                }
                                muxer!!.start()
                                muxerStarted = true
                            }
                        }
                        outIdx >= 0 -> {
                            eosRetries = 0
                            val encoded = enc.getOutputBuffer(outIdx)
                            if (encoded != null && bufInfo.size > 0 && (bufInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0 && muxerStarted) {
                                val targetPtsUs = (encodedVideoFrameIdx * 1_000_000L) / targetFps.coerceAtLeast(1)
                                bufInfo.presentationTimeUs = if (targetPtsUs > lastVideoPtsUs) targetPtsUs else (lastVideoPtsUs + 1L)
                                lastVideoPtsUs = bufInfo.presentationTimeUs
                                encodedVideoFrameIdx++
                                encoded.position(bufInfo.offset)
                                encoded.limit(bufInfo.offset + bufInfo.size)
                                muxer!!.writeSampleData(videoTrackIdx, encoded, bufInfo)
                            }
                            enc.releaseOutputBuffer(outIdx, false)
                            if ((bufInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) break
                        }
                    }
                }
            }

            for (i in 0 until frameCount) {
                coroutineContext.ensureActive()
                val tMs = startMs + ((i.toLong() * durMs) / frameCount.coerceAtLeast(1))
                val bmp = if (i == 0) {
                    firstOutConsumed = true
                    firstBmp
                } else {
                    val raw0 = retriever.getFrameAtTime(tMs * 1000L, MediaMetadataRetriever.OPTION_CLOSEST)
                        ?: retriever.getFrameAtTime(tMs * 1000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                    if (raw0 != null) {
                        val raw = scaleToArgb(raw0, maxSourceDim)
                        val seed = ((i + 1) * 2654435761L).toInt().let { if (it == 0) 1 else it }
                        renderSingleFramedBitmap(context, raw, settings, frameMeta, seed, buffers).also { raw.recycle() }
                    } else null
                }
                if (bmp != null) {
                    val canvas = surface.lockCanvas(null)
                    try {
                        canvas.drawColor(Color.BLACK)
                        canvas.drawBitmap(bmp, null, dstRect, paint)
                    } finally {
                        surface.unlockCanvasAndPost(canvas)
                    }
                    // Keep closest high-res framed cover bitmap if requested
                    if (coverTargetMs != null) {
                        val d = kotlin.math.abs(tMs - coverTargetMs)
                        if (d < bestCoverDelta) {
                            bestCoverDelta = d
                            coverBitmap?.recycle()
                            coverBitmap = bmp.copy(Bitmap.Config.ARGB_8888, false)
                        }
                    }
                    bmp.recycle()
                }
                drainEncoder(false)
                if (i == 0 || i % 3 == 0) {
                    val frac = 0.05f + 0.85f * (i.toFloat() / frameCount.toFloat())
                    onProgress(frac, "正在显影实况帧 ${i + 1}/$frameCount…")
                }
            }
            drainEncoder(true)

            // Copy trimmed audio samples into MP4 if present
            if (muxerStarted && audioTrackIdx >= 0 && audioExtractor != null) {
                val ex = audioExtractor!!
                val tf = ex.getTrackFormat(srcAudioTrack)
                val maxInput = runCatching { tf.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE) }
                    .getOrDefault(256 * 1024).coerceIn(64 * 1024, 4 * 1024 * 1024)
                ex.seekTo(startMs * 1000L, MediaExtractor.SEEK_TO_CLOSEST_SYNC)
                val audioBuf = ByteBuffer.allocate(maxInput)
                val aInfo = MediaCodec.BufferInfo()
                val startUs = startMs * 1000L
                val endUs = endMs * 1000L
                var lastAudioPtsUs = -1L
                while (true) {
                    coroutineContext.ensureActive()
                    audioBuf.clear()
                    val sampleSize = ex.readSampleData(audioBuf, 0)
                    if (sampleSize < 0) break
                    val pts = ex.sampleTime
                    if (pts > endUs) break
                    if (pts >= startUs) {
                        val relPts = (pts - startUs).coerceAtLeast(0L)
                        if (relPts > lastAudioPtsUs) {
                            aInfo.offset = 0
                            aInfo.size = sampleSize
                            aInfo.presentationTimeUs = relPts
                            lastAudioPtsUs = relPts
                            aInfo.flags = if ((ex.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC) != 0) {
                                MediaCodec.BUFFER_FLAG_KEY_FRAME
                            } else 0
                            muxer!!.writeSampleData(audioTrackIdx, audioBuf, aInfo)
                        }
                    }
                    ex.advance()
                }
            }
            return coverBitmap
        } finally {
            if (!firstOutConsumed) runCatching { firstOut?.recycle() }
            runCatching { retriever.release() }
            runCatching { audioExtractor?.release() }
            runCatching { inputSurface?.release() }
            runCatching { encoder?.stop(); encoder?.release() }
            runCatching { if (muxerStarted) muxer?.stop(); muxer?.release() }
        }
    }

    /**
     * Export a standards-compliant Android Motion Photo (Live Photo `MVIMG_*.jpg`) directly to DCIM/Camera,
     * with full C++ film grading (HSL, light leak, print paper, dynamic grain) AND all 13 FrameRenderer borders.
     */
    suspend fun exportLivePhoto(
        context: Context,
        info: VideoInfo,
        settings: DevelopSettings,
        stockName: String,
        stockCode: String,
        trimStartMs: Long,
        trimEndMs: Long,
        coverMs: Long,
        muteAudio: Boolean,
        cinema24fps: Boolean,
        onProgress: (Float, String) -> Unit
    ): Result<Uri> = withContext(Dispatchers.IO) {
        runCatching {
            NativeFilmEngine.ensureInitialized(context)
            val startMs = trimStartMs.coerceIn(0L, (info.durationMs - 300L).coerceAtLeast(0L))
            val rawEnd = if (trimEndMs > startMs) trimEndMs.coerceAtMost(info.durationMs) else info.durationMs
            // Cap Live Photo length at 6.0s for Xiaohongshu & Android Gallery compatibility
            val endMs = rawEnd.coerceAtMost(startMs + 6000L).coerceAtLeast((startMs + 400L).coerceAtMost(info.durationMs))
            val clampedCover = coverMs.coerceIn(startMs, endMs)
            val targetFps = if (cinema24fps) 24 else 20

            val tmpMp4 = File(context.cacheDir, "ccd_live_${System.currentTimeMillis()}.mp4")
            val tmpMvimg = File(context.cacheDir, "MVIMG_CCD_${System.currentTimeMillis()}.jpg")
            val dateText = java.text.SimpleDateFormat("''yy MM dd", java.util.Locale.US).format(java.util.Date())
            val frameMeta = FrameMetadata(
                cameraModel = "CCD-Film Live",
                filmCode = stockCode,
                filmName = stockName,
                dateText = dateText,
                showWatermark = true,
                cropOffsetX = settings.adjustments.frameX,
                cropOffsetY = settings.adjustments.frameY,
                cropZoom = settings.adjustments.frameZoom,
                diyFrame = settings.diyFrame
            )

            try {
                onProgress(0.03f, "正在准备实况图与边框…")
                val coverBmp = encodeClipWithFrames(
                    context = context,
                    info = info,
                    settings = settings,
                    frameMeta = frameMeta,
                    startMs = startMs,
                    endMs = endMs,
                    targetFps = targetFps,
                    maxSourceDim = 1080,
                    muteAudio = muteAudio,
                    coverTargetMs = clampedCover,
                    onProgress = onProgress,
                    outMp4 = tmpMp4
                ) ?: error("无法生成实况图封面帧")

                onProgress(0.93f, "正在封装标准实况照片 (Motion Photo)…")
                val jpegBytes = ByteArrayOutputStream().use { baos ->
                    coverBmp.compress(Bitmap.CompressFormat.JPEG, 95, baos)
                    coverBmp.recycle()
                    baos.toByteArray()
                }
                val coverOffsetUs = ((clampedCover - startMs).coerceAtLeast(0L)) * 1000L
                MotionPhotoCodec.muxMotionPhoto(jpegBytes, tmpMp4, coverOffsetUs, tmpMvimg)

                val stamp = java.text.SimpleDateFormat("yyyyMMdd_HHmmss", java.util.Locale.US).format(java.util.Date())
                val displayName = "MVIMG_${stamp}_CCD.jpg"
                val values = ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, displayName)
                    put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_DCIM}/Camera")
                        put(MediaStore.Images.Media.IS_PENDING, 1)
                    }
                }
                val resolver = context.contentResolver
                val outUri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                    ?: error("无法创建相册实况记录")
                try {
                    resolver.openOutputStream(outUri)?.use { out ->
                        FileInputStream(tmpMvimg).use { it.copyTo(out) }
                    } ?: error("无法写入实况照片")
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        values.clear()
                        values.put(MediaStore.Images.Media.IS_PENDING, 0)
                        resolver.update(outUri, values, null, null)
                    }
                } catch (t: Throwable) {
                    runCatching { resolver.delete(outUri, null, null) }
                    throw t
                }
                onProgress(1f, "实况照片已保存至相册 DCIM/Camera")
                outUri
            } finally {
                tmpMp4.delete()
                tmpMvimg.delete()
            }
        }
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
            val tmpOut = File(context.cacheDir, "ccd_vid_${System.currentTimeMillis()}.mp4")
            val safeStock = stockName.replace(Regex("[^A-Za-z0-9_\\-]"), "_")
            val baseName = info.file.nameWithoutExtension.replace(Regex("[^A-Za-z0-9_\\-]"), "_")
            val displayName = "${baseName}_${safeStock}_${System.currentTimeMillis() % 100000}.mp4"

            try {
                if (settings.frameStyle != FilmFrameStyle.NONE) {
                    val startMs = trimStartMs.coerceAtLeast(0L)
                    val endMs = if (trimEndMs > startMs) trimEndMs.coerceAtMost(info.durationMs) else info.durationMs
                    val dateText = java.text.SimpleDateFormat("''yy MM dd", java.util.Locale.US).format(java.util.Date())
                    val meta = FrameMetadata(
                        cameraModel = "CCD-Film Video",
                        filmCode = stockName.uppercase(),
                        filmName = stockName,
                        dateText = dateText,
                        showWatermark = true,
                        cropOffsetX = settings.adjustments.frameX,
                        cropOffsetY = settings.adjustments.frameY,
                        cropZoom = settings.adjustments.frameZoom,
                        diyFrame = settings.diyFrame
                    )
                    encodeClipWithFrames(
                        context = context,
                        info = info,
                        settings = settings,
                        frameMeta = meta,
                        startMs = startMs,
                        endMs = endMs,
                        targetFps = if (cinema24fps) 24 else 20,
                        maxSourceDim = 1080,
                        muteAudio = muteAudio,
                        coverTargetMs = null,
                        onProgress = onProgress,
                        outMp4 = tmpOut
                    )?.recycle()
                } else {
                    val singleColorLut = SingleColorLut.createFromCube(buildMedia3ColorLutCube(settings))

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
                    var dateOverlayBmp: Bitmap? = null
                    if (settings.dateStampEnabled) {
                        val dateText = java.text.SimpleDateFormat("''yy MM dd", java.util.Locale.US).format(java.util.Date())
                        val ovW = info.width.coerceIn(320, 1920)
                        val ovH = info.height.coerceIn(320, 1920)
                        dateOverlayBmp = Bitmap.createBitmap(ovW, ovH, Bitmap.Config.ARGB_8888).also { bmp ->
                            ExifExporter.drawDateStamp(bmp, dateText)
                        }
                        videoEffects.add(OverlayEffect(ImmutableList.of(BitmapOverlay.createStaticBitmapOverlay(dateOverlayBmp))))
                    }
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
                    } finally {
                        runCatching { dateOverlayBmp?.recycle() }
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
                try {
                    resolver.openOutputStream(outUri)?.use { out ->
                        FileInputStream(tmpOut).use { it.copyTo(out) }
                    } ?: error("无法写入视频文件")
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        values.clear()
                        values.put(MediaStore.Video.Media.IS_PENDING, 0)
                        resolver.update(outUri, values, null, null)
                    }
                } catch (t: Throwable) {
                    runCatching { resolver.delete(outUri, null, null) }
                    throw t
                }
                onProgress(1f, "视频已保存至 Movies/CCD-Film")
                outUri
            } finally {
                tmpOut.delete()
            }
        }
    }
}
