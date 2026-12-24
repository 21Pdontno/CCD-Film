package com.lx3.mfilm.video

import com.lx3.mfilm.model.DevelopSettings
import com.lx3.mfilm.nativebridge.NativeFilmEngine
import com.lx3.mfilm.platform.Bitmap
import com.lx3.mfilm.platform.Context
import com.lx3.mfilm.platform.Uri
import com.lx3.mfilm.platform.home
import com.lx3.mfilm.platform.outputRoot
import com.google.gson.JsonParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.ByteBuffer
import java.nio.file.Files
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
            "-show_entries", "stream=codec_type,width,height,avg_frame_rate,duration:format=duration",
            "-of", "json",
            file.absolutePath
        )
        val p = ProcessBuilder(cmd).redirectErrorStream(true).start()
        val jsonText = p.inputStream.bufferedReader().readText()
        if (p.waitFor() != 0) return null
        val root = JsonParser.parseString(jsonText).asJsonObject
        val streams = root.getAsJsonArray("streams") ?: return null
        var width = 0
        var height = 0
        var fps = 24f
        var hasAudio = false
        var streamDurationSec = 0.0
        for (el in streams) {
            val s = el.asJsonObject
            when (s.get("codec_type")?.asString) {
                "video" -> {
                    if (width == 0) {
                        width = s.get("width")?.asInt ?: 0
                        height = s.get("height")?.asInt ?: 0
                        val rate = s.get("avg_frame_rate")?.asString ?: "24/1"
                        val parts = rate.split("/")
                        val num = parts.getOrNull(0)?.toFloatOrNull() ?: 24f
                        val den = parts.getOrNull(1)?.toFloatOrNull() ?: 1f
                        if (den > 0f && num > 0f) fps = (num / den).coerceIn(5f, 120f)
                        streamDurationSec = s.get("duration")?.asString?.toDoubleOrNull() ?: 0.0
                    }
                }
                "audio" -> hasAudio = true
            }
        }
        if (width <= 0 || height <= 0) return null
        val fmtDuration = root.getAsJsonObject("format")?.get("duration")?.asString?.toDoubleOrNull() ?: streamDurationSec
        val durationMs = (fmtDuration * 1000.0).toLong().coerceAtLeast(100L)
        VideoInfo(file, width, height, durationMs, fps, hasAudio)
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
            "-ss", String.format(java.util.Locale.US, "%.3f", sec),
            "-i", file.absolutePath,
            "-frames:v", "1",
            "-vf", "scale=$dstW:$dstH",
            "-pix_fmt", "rgba",
            "-f", "rawvideo",
            "-"
        )
        val p = ProcessBuilder(cmd).start()
        val expected = dstW * dstH * 4
        val bytes = p.inputStream.readNBytes(expected)
        p.waitFor()
        if (bytes.size < expected) return null
        val bmp = Bitmap(dstW, dstH)
        bmp.pixels.duplicate().put(bytes)
        bmp
    }.getOrNull()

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
            val ffmpeg = resolveTool("ffmpeg")
            val startSec = (trimStartMs.coerceAtLeast(0L) / 1000.0)
            val endMs = if (trimEndMs > trimStartMs) trimEndMs.coerceAtMost(info.durationMs) else info.durationMs
            val durSec = ((endMs - trimStartMs).coerceAtLeast(100L) / 1000.0)
            val outFps = if (cinema24fps) 24f else info.fps.coerceIn(12f, 60f)
            val totalFrames = (durSec * outFps).roundToInt().coerceAtLeast(1)

            // Cap output at 1920px long side for crisp, fast CPU export while preserving aspect ratio (even dims)
            val scale = if (maxOf(info.width, info.height) > 1920) 1920f / maxOf(info.width, info.height).toFloat() else 1f
            val w = ((info.width * scale).roundToInt() and 0x7FFFFFFE).coerceAtLeast(2)
            val h = ((info.height * scale).roundToInt() and 0x7FFFFFFE).coerceAtLeast(2)

            val outDir = File(outputRoot, "Videos").apply { mkdirs() }
            val safeStock = stockName.replace(Regex("[^A-Za-z0-9_\\-]"), "_")
            val baseName = info.file.nameWithoutExtension.replace(Regex("[^A-Za-z0-9_\\-]"), "_")
            val tmpOut = File.createTempFile("ccd_vid_", ".mp4", outDir)
            val finalOut = File(outDir, "${baseName}_${safeStock}_${System.currentTimeMillis() % 100000}.mp4")

            val decodeFilter = buildString {
                if (cinema24fps) append("fps=24,")
                append("scale=$w:$h")
            }
            val decCmd = listOf(
                ffmpeg, "-v", "error",
                "-ss", String.format(java.util.Locale.US, "%.3f", startSec),
                "-t", String.format(java.util.Locale.US, "%.3f", durSec),
                "-i", info.file.absolutePath,
                "-vf", decodeFilter,
                "-pix_fmt", "rgba",
                "-f", "rawvideo",
                "-"
            )

            val encCmd = mutableListOf(
                ffmpeg, "-v", "error", "-y",
                "-f", "rawvideo", "-pix_fmt", "rgba",
                "-s", "${w}x${h}",
                "-r", String.format(java.util.Locale.US, "%.3f", outFps),
                "-i", "-"
            )
            if (info.hasAudio && !muteAudio) {
                encCmd += listOf(
                    "-ss", String.format(java.util.Locale.US, "%.3f", startSec),
                    "-t", String.format(java.util.Locale.US, "%.3f", durSec),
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
            val frameBytes = w * h * 4
            val rawArr = ByteArray(frameBytes)
            val outArr = ByteArray(frameBytes)
            val inBuf = ByteBuffer.allocateDirect(frameBytes)
            val outBuf = ByteBuffer.allocateDirect(frameBytes)

            try {
                val decIn = dec.inputStream
                val encOut = enc.outputStream
                var frameIdx = 0
                while (true) {
                    coroutineContext.ensureActive()
                    var readTotal = 0
                    while (readTotal < frameBytes) {
                        val n = decIn.read(rawArr, readTotal, frameBytes - readTotal)
                        if (n <= 0) break
                        readTotal += n
                    }
                    if (readTotal < frameBytes) break

                    inBuf.clear(); inBuf.put(rawArr); inBuf.flip()
                    outBuf.clear()
                    // Per-frame temporal silver-halide grain seed
                    val seed = ((frameIdx + 1) * 2654435761L).toInt().let { if (it == 0) 1 else it }
                    val ok = NativeFilmEngine.renderRgbaFrame(inBuf, outBuf, w, h, settings, false, seed)
                    if (!ok) error("视频第 ${frameIdx + 1} 帧显影失败")
                    outBuf.position(0); outBuf.get(outArr)
                    encOut.write(outArr)
                    frameIdx++
                    if (frameIdx == 1 || frameIdx % 4 == 0) {
                        val frac = (frameIdx.toFloat() / totalFrames.toFloat()).coerceIn(0.02f, 0.98f)
                        onProgress(frac, "正在显影第 $frameIdx / $totalFrames 帧…")
                    }
                }
                encOut.flush()
                encOut.close()
                val decRc = dec.waitFor()
                val encErr = enc.inputStream.bufferedReader().readText()
                val encRc = enc.waitFor()
                check(decRc == 0 && encRc == 0 && tmpOut.length() > 0L) {
                    "视频编码失败 (dec=$decRc, enc=$encRc): ${encErr.take(180)}"
                }
                Files.move(tmpOut.toPath(), finalOut.toPath())
                onProgress(1f, "导出完成")
                Uri(finalOut.absolutePath)
            } catch (t: Throwable) {
                dec.destroyForcibly()
                enc.destroyForcibly()
                tmpOut.delete()
                throw t
            }
        }
    }
}
