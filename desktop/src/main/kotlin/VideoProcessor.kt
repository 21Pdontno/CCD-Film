package com.lx3.mfilm.video

import com.lx3.mfilm.export.ExifExporter
import com.lx3.mfilm.export.FrameMetadata
import com.lx3.mfilm.export.FrameRenderer
import com.lx3.mfilm.model.DevelopSettings
import com.lx3.mfilm.model.FilmFrameStyle
import com.lx3.mfilm.model.MotionPhotoCodec
import com.lx3.mfilm.nativebridge.NativeFilmEngine
import com.lx3.mfilm.platform.Bitmap
import com.lx3.mfilm.platform.Context
import com.lx3.mfilm.platform.Uri
import com.lx3.mfilm.platform.home
import com.lx3.mfilm.platform.outputRoot
import com.lx3.mfilm.settings.DarkroomJson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.file.Files
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.imageio.IIOImage
import javax.imageio.ImageIO
import javax.imageio.ImageWriteParam
import kotlin.coroutines.coroutineContext
import kotlin.math.roundToInt

data class VideoInfo(
    val file: File,
    val width: Int,
    val height: Int,
    val durationMs: Long,
    val fps: Float,
    val hasAudio: Boolean
)

object VideoProcessor {

    private fun resolveTool(name: String): String {
        val bundled = File(home, "ffmpeg/$name.exe")
        if (bundled.isFile) return bundled.absolutePath
        return name
    }

    fun probe(context: Context, file: File): VideoInfo? = runCatching {
        if (!file.isFile) return null
        val cmd = listOf(
            resolveTool("ffprobe"),
            "-v", "error",
            "-show_entries", "stream=codec_type,width,height,avg_frame_rate,duration:stream_tags=rotate:stream_side_data=rotation:format=duration",
            "-of", "json",
            file.absolutePath
        )
        val p = ProcessBuilder(cmd).redirectErrorStream(true).start()
        val buf = StringBuilder()
        val reader = Thread({
            runCatching { p.inputStream.bufferedReader(Charsets.UTF_8).use { buf.append(it.readText()) } }
        }, "ccd-ffprobe-read").apply { isDaemon = true; start() }
        if (!p.waitFor(15, java.util.concurrent.TimeUnit.SECONDS)) {
            p.destroyForcibly()
            return null
        }
        reader.join(2000)
        if (p.exitValue() != 0) return null
        val root = DarkroomJson.parseToJsonElement(buf.toString()).jsonObject
        val streams = root["streams"]?.jsonArray ?: return null
        var width = 0
        var height = 0
        var rotation = 0
        var fps = 24f
        var hasAudio = false
        var streamDurationSec = 0.0
        for (el in streams) {
            val s = el as? JsonObject ?: continue
            val type = (s["codec_type"] as? JsonPrimitive)?.content
            when (type) {
                "video" -> {
                    if (width == 0) {
                        width = (s["width"] as? JsonPrimitive)?.intOrNull ?: 0
                        height = (s["height"] as? JsonPrimitive)?.intOrNull ?: 0
                        val rate = (s["avg_frame_rate"] as? JsonPrimitive)?.content ?: "24/1"
                        val parts = rate.split("/")
                        val num = parts.getOrNull(0)?.toFloatOrNull() ?: 24f
                        val den = parts.getOrNull(1)?.toFloatOrNull() ?: 1f
                        if (den > 0f && num > 0f) fps = (num / den).coerceIn(5f, 120f)
                        streamDurationSec = (s["duration"] as? JsonPrimitive)?.content?.toDoubleOrNull() ?: 0.0
                        val tagRot = (s["tags"] as? JsonObject)?.get("rotate")?.let { (it as? JsonPrimitive)?.content?.toIntOrNull() }
                        val sideRot = (s["side_data_list"] as? JsonArray)?.firstNotNullOfOrNull { sd ->
                            ((sd as? JsonObject)?.get("rotation") as? JsonPrimitive)?.content?.toDoubleOrNull()?.roundToInt()
                        }
                        rotation = ((tagRot ?: sideRot ?: 0) % 360 + 360) % 360
                    }
                }
                "audio" -> hasAudio = true
            }
        }
        if (width <= 0 || height <= 0) return null
        // Swap logical width/height for 90°/270° rotated mobile portrait videos so rawvideo pipes match auto-rotation!
        val dispW = if (rotation == 90 || rotation == 270) height else width
        val dispH = if (rotation == 90 || rotation == 270) width else height
        val fmtDuration = (root["format"] as? JsonObject)?.get("duration")?.let { (it as? JsonPrimitive)?.content?.toDoubleOrNull() } ?: streamDurationSec
        val durationMs = (fmtDuration * 1000.0).toLong().coerceAtLeast(100L)
        VideoInfo(file, dispW, dispH, durationMs, fps, hasAudio)
    }.getOrNull()

    fun extractPreviewFrame(context: Context, file: File, timeMs: Long, maxDim: Int = 640): Bitmap? = runCatching {
        val info = probe(context, file) ?: return null
        val scale = if (maxOf(info.width, info.height) > maxDim) {
            maxDim.toFloat() / maxOf(info.width, info.height).toFloat()
        } else 1f
        val dstW = ((info.width * scale).roundToInt() and 0x7FFFFFFE).coerceAtLeast(2)
        val dstH = ((info.height * scale).roundToInt() and 0x7FFFFFFE).coerceAtLeast(2)
        val sec = (timeMs.coerceAtLeast(0L) / 1000.0)
        val cmd = listOf(
            resolveTool("ffmpeg"),
            "-v", "error",
            "-ss", String.format(Locale.US, "%.3f", sec),
            "-i", file.absolutePath,
            "-frames:v", "1",
            "-vf", "scale=$dstW:$dstH",
            "-pix_fmt", "rgba",
            "-f", "rawvideo",
            "-"
        )
        val p = ProcessBuilder(cmd).start()
        val errTail = StringBuilder()
        val errDrainer = Thread({
            runCatching {
                p.errorStream.bufferedReader(Charsets.UTF_8).use { r ->
                    val buf = CharArray(1024)
                    while (true) {
                        val n = r.read(buf)
                        if (n < 0) break
                        if (errTail.length < 4096) errTail.append(buf, 0, minOf(n, 4096 - errTail.length))
                    }
                }
            }
        }, "ccd-ffmpeg-prev-err").apply { isDaemon = true; start() }
        val expected = dstW * dstH * 4
        try {
            val bytes = p.inputStream.use { it.readNBytes(expected) }
            val finished = p.waitFor(15, java.util.concurrent.TimeUnit.SECONDS)
            if (!finished) {
                p.destroyForcibly()
                return null
            }
            errDrainer.join(1000)
            if (bytes.size < expected) return null
            val bmp = Bitmap(dstW, dstH)
            bmp.pixels.duplicate().put(bytes)
            bmp
        } finally {
            if (p.isAlive) p.destroyForcibly()
        }
    }.getOrNull()

    private fun scaleBitmapExact(src: Bitmap, targetW: Int, targetH: Int): Bitmap {
        if (src.width == targetW && src.height == targetH) return src
        val dst = BufferedImage(targetW, targetH, BufferedImage.TYPE_INT_ARGB)
        val g = dst.createGraphics()
        try {
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR)
            g.drawImage(src.toAwt(), 0, 0, targetW, targetH, null)
        } finally {
            g.dispose()
        }
        return Bitmap.from(dst)
    }

    private fun encodeJpegBytes(bmp: Bitmap, quality: Float = 0.95f): ByteArray {
        val awt = bmp.toAwt()
        val rgb = BufferedImage(awt.width, awt.height, BufferedImage.TYPE_INT_RGB)
        rgb.createGraphics().apply { drawImage(awt, 0, 0, null); dispose() }
        val baos = ByteArrayOutputStream()
        val writer = ImageIO.getImageWritersByFormatName("jpeg").next()
        try {
            val ios = ImageIO.createImageOutputStream(baos)
            writer.output = ios
            val param = writer.defaultWriteParam.apply {
                compressionMode = ImageWriteParam.MODE_EXPLICIT
                compressionQuality = quality
            }
            writer.write(null, IIOImage(rgb, null, null), param)
            ios.close()
        } finally {
            writer.dispose()
        }
        return baos.toByteArray()
    }

    private suspend fun renderToMp4Internal(
        context: Context,
        info: VideoInfo,
        settings: DevelopSettings,
        frameMeta: FrameMetadata,
        startMs: Long,
        endMs: Long,
        outFps: Float,
        maxLongSide: Int,
        muteAudio: Boolean,
        coverTargetFrameIdx: Int?,
        tmpOut: File,
        onProgress: (Float, String) -> Unit
    ): Bitmap? {
        NativeFilmEngine.ensureInitialized(context)
        val ffmpeg = resolveTool("ffmpeg")
        val startSec = startMs.coerceAtLeast(0L) / 1000.0
        val durSec = (endMs - startMs).coerceAtLeast(100L) / 1000.0
        val totalFrames = (durSec * outFps).roundToInt().coerceAtLeast(1)

        val scale = if (maxOf(info.width, info.height) > maxLongSide) maxLongSide.toFloat() / maxOf(info.width, info.height).toFloat() else 1f
        val w = ((info.width * scale).roundToInt() and 0x7FFFFFFE).coerceAtLeast(2)
        val h = ((info.height * scale).roundToInt() and 0x7FFFFFFE).coerceAtLeast(2)

        val useFrame = settings.frameStyle != FilmFrameStyle.NONE
        val encW: Int
        val encH: Int
        if (useFrame) {
            val probeBmp = Bitmap(w, h)
            val probeFramed = FrameRenderer.applyFrame(context, probeBmp, settings.frameStyle, frameMeta)
            val fScale = if (maxOf(probeFramed.width, probeFramed.height) > maxLongSide) {
                maxLongSide.toFloat() / maxOf(probeFramed.width, probeFramed.height).toFloat()
            } else 1f
            encW = ((probeFramed.width * fScale).roundToInt() and 0x7FFFFFFE).coerceAtLeast(2)
            encH = ((probeFramed.height * fScale).roundToInt() and 0x7FFFFFFE).coerceAtLeast(2)
        } else {
            encW = w; encH = h
        }

        val decodeFilter = "fps=${String.format(Locale.US, "%.3f", outFps)},scale=$w:$h"
        val decCmd = listOf(
            ffmpeg, "-v", "error",
            "-ss", String.format(Locale.US, "%.3f", startSec),
            "-t", String.format(Locale.US, "%.3f", durSec),
            "-i", info.file.absolutePath,
            "-vf", decodeFilter,
            "-pix_fmt", "rgba",
            "-f", "rawvideo",
            "-"
        )

        val encCmd = mutableListOf(
            ffmpeg, "-v", "error", "-y",
            "-f", "rawvideo", "-pix_fmt", "rgba",
            "-s", "${encW}x${encH}",
            "-r", String.format(Locale.US, "%.3f", outFps),
            "-i", "-"
        )
        if (info.hasAudio && !muteAudio) {
            encCmd += listOf(
                "-ss", String.format(Locale.US, "%.3f", startSec),
                "-t", String.format(Locale.US, "%.3f", durSec),
                "-i", info.file.absolutePath,
                "-map", "0:v:0", "-map", "1:a:0?",
                "-c:a", "aac", "-b:a", "192k"
            )
        } else {
            encCmd += listOf("-map", "0:v:0", "-an")
        }
        encCmd += listOf(
            "-c:v", "libx264", "-preset", "veryfast", "-crf", "17",
            "-pix_fmt", "yuv420p", "-movflags", "+faststart",
            tmpOut.absolutePath
        )

        val dec = ProcessBuilder(decCmd).start()
        val enc = ProcessBuilder(encCmd).redirectErrorStream(true).start()
        val decErrBuf = StringBuilder()
        val encErrBuf = StringBuilder()
        fun drainTail(stream: java.io.InputStream, out: StringBuilder, name: String): Thread =
            Thread({
                runCatching {
                    stream.bufferedReader(Charsets.UTF_8).use { r ->
                        val chunk = CharArray(1024)
                        while (true) {
                            val n = r.read(chunk)
                            if (n < 0) break
                            synchronized(out) {
                                out.append(chunk, 0, n)
                                if (out.length > 4096) out.delete(0, out.length - 4096)
                            }
                        }
                    }
                }
            }, name).apply { isDaemon = true; start() }
        val decErrThread = drainTail(dec.errorStream, decErrBuf, "ccd-ffmpeg-dec-err")
        val encErrThread = drainTail(enc.inputStream, encErrBuf, "ccd-ffmpeg-enc-err")
        val srcFrameBytes = w * h * 4
        val rawArr = ByteArray(srcFrameBytes)
        val outArr = ByteArray(encW * encH * 4)
        val inBuf = ByteBuffer.allocateDirect(srcFrameBytes)
        val outBuf = ByteBuffer.allocateDirect(srcFrameBytes)
        var coverBmp: Bitmap? = null

        try {
            val decIn = dec.inputStream
            val encOut = enc.outputStream
            var frameIdx = 0
            while (true) {
                coroutineContext.ensureActive()
                var readTotal = 0
                while (readTotal < srcFrameBytes) {
                    val n = decIn.read(rawArr, readTotal, srcFrameBytes - readTotal)
                    if (n <= 0) break
                    readTotal += n
                }
                if (readTotal < srcFrameBytes) break

                inBuf.clear(); inBuf.put(rawArr); inBuf.flip()
                outBuf.clear()
                val seed = ((frameIdx + 1) * 2654435761L).toInt().let { if (it == 0) 1 else it }
                val ok = NativeFilmEngine.renderRgbaFrame(inBuf, outBuf, w, h, settings, false, seed)
                if (!ok) error("视频第 ${frameIdx + 1} 帧显影失败")

                if (useFrame || settings.dateStampEnabled || coverTargetFrameIdx != null) {
                    val graded = Bitmap(w, h)
                    outBuf.position(0)
                    graded.pixels.duplicate().put(outBuf)
                    if (settings.dateStampEnabled && frameMeta.dateText.isNotBlank()) {
                        ExifExporter.drawDateStamp(graded, frameMeta.dateText)
                    }
                    val framed = if (useFrame) FrameRenderer.applyFrame(context, graded, settings.frameStyle, frameMeta) else graded
                    val scaled = scaleBitmapExact(framed, encW, encH)
                    if (coverTargetFrameIdx != null && (frameIdx <= coverTargetFrameIdx || coverBmp == null)) {
                        // Keep latest frame up to target index so shorter-than-expected clips grab the nearest frame instead of frame 0!
                        coverBmp = framed
                    }
                    scaled.pixels.duplicate().apply { position(0); get(outArr) }
                    encOut.write(outArr)
                } else {
                    outBuf.position(0); outBuf.get(outArr)
                    encOut.write(outArr)
                }
                frameIdx++
                if (frameIdx == 1 || frameIdx % 4 == 0) {
                    val frac = (frameIdx.toFloat() / totalFrames.toFloat()).coerceIn(0.02f, 0.94f)
                    onProgress(frac, "正在显影第 $frameIdx / $totalFrames 帧…")
                }
            }
            encOut.flush()
            runCatching { encOut.close() }
            runCatching { decIn.close() }
            val decOk = dec.waitFor(180, java.util.concurrent.TimeUnit.SECONDS)
            val encOk = enc.waitFor(180, java.util.concurrent.TimeUnit.SECONDS)
            decErrThread.join(1000)
            encErrThread.join(1000)
            val decRc = if (decOk) dec.exitValue() else -1
            val encRc = if (encOk) enc.exitValue() else -1
            val encErr = synchronized(encErrBuf) { encErrBuf.toString() }
            val decErr = synchronized(decErrBuf) { decErrBuf.toString() }
            check(decOk && encOk && decRc == 0 && encRc == 0 && tmpOut.length() > 0L) {
                "视频编码失败 (dec=$decRc, enc=$encRc): ${(encErr.ifBlank { decErr }).take(220)}"
            }
            return coverBmp
        } catch (t: Throwable) {
            tmpOut.delete()
            throw t
        } finally {
            runCatching { dec.inputStream.close() }
            runCatching { enc.outputStream.close() }
            if (dec.isAlive) dec.destroyForcibly()
            if (enc.isAlive) enc.destroyForcibly()
        }
    }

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
            val startMs = trimStartMs.coerceIn(0L, (info.durationMs - 300L).coerceAtLeast(0L))
            val rawEnd = if (trimEndMs > startMs) trimEndMs.coerceAtMost(info.durationMs) else info.durationMs
            val endMs = rawEnd.coerceAtMost(startMs + 6000L).coerceAtLeast((startMs + 400L).coerceAtMost(info.durationMs))
            val clampedCover = coverMs.coerceIn(startMs, endMs)
            val outFps = if (cinema24fps) 24f else info.fps.coerceIn(15f, 30f)
            val coverIdx = (((clampedCover - startMs) / 1000.0) * outFps).roundToInt().coerceAtLeast(0)

            val outDir = File(outputRoot, "LivePhotos").apply { mkdirs() }
            val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            val safeStock = stockName.replace(Regex("[^A-Za-z0-9_\\-]"), "_")
            val tmpMp4 = File.createTempFile("ccd_live_", ".mp4", outDir)
            val finalMvimg = File(outDir, "MVIMG_${stamp}_${safeStock}.jpg")
            val dateText = SimpleDateFormat("''yy MM dd", Locale.US).format(Date())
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
                val coverBmp = renderToMp4Internal(
                    context = context, info = info, settings = settings, frameMeta = frameMeta,
                    startMs = startMs, endMs = endMs, outFps = outFps, maxLongSide = 1280,
                    muteAudio = muteAudio, coverTargetFrameIdx = coverIdx,
                    tmpOut = tmpMp4, onProgress = onProgress
                ) ?: error("未能生成实况封面帧")
                onProgress(0.96f, "正在封装标准实况照片 (Motion Photo)…")
                val jpegBytes = encodeJpegBytes(coverBmp, 0.95f)
                val coverUs = ((clampedCover - startMs).coerceAtLeast(0L)) * 1000L
                MotionPhotoCodec.muxMotionPhoto(jpegBytes, tmpMp4, coverUs, finalMvimg)
                onProgress(1f, "实况照片已导出至 LivePhotos")
                Uri(finalMvimg.absolutePath)
            } finally {
                tmpMp4.delete()
            }
        }
    }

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
            val startMs = trimStartMs.coerceAtLeast(0L)
            val endMs = if (trimEndMs > startMs) trimEndMs.coerceAtMost(info.durationMs) else info.durationMs
            val outFps = if (cinema24fps) 24f else info.fps.coerceIn(12f, 60f)
            val outDir = File(outputRoot, "Videos").apply { mkdirs() }
            val safeStock = stockName.replace(Regex("[^A-Za-z0-9_\\-]"), "_")
            val baseName = info.file.nameWithoutExtension.replace(Regex("[^A-Za-z0-9_\\-]"), "_")
            val tmpOut = File.createTempFile("ccd_vid_", ".mp4", outDir)
            val finalOut = File(outDir, "${baseName}_${safeStock}_${System.currentTimeMillis() % 100000}.mp4")
            val dateText = SimpleDateFormat("''yy MM dd", Locale.US).format(Date())
            val frameMeta = FrameMetadata(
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
            try {
                renderToMp4Internal(
                    context = context, info = info, settings = settings, frameMeta = frameMeta,
                    startMs = startMs, endMs = endMs, outFps = outFps, maxLongSide = 1920,
                    muteAudio = muteAudio, coverTargetFrameIdx = null,
                    tmpOut = tmpOut, onProgress = onProgress
                )
                Files.move(tmpOut.toPath(), finalOut.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING)
                onProgress(1f, "导出完成")
                Uri(finalOut.absolutePath)
            } finally {
                if (tmpOut.exists()) runCatching { tmpOut.delete() }
            }
        }
    }
}
