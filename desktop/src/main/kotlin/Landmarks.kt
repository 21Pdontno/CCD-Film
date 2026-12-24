package com.lx3.mfilm.nativebridge

import com.lx3.mfilm.platform.*
import com.lx3.mfilm.model.FaceRegion
import com.google.gson.JsonParser
import javax.imageio.ImageIO
import kotlin.math.hypot
import java.io.File

object PlatformLandmarks {
    private val model by lazy {
        File(desktopContext.filesDir,"face_landmarker.task").also { file ->
            Assets.open(file.name).use { stream -> file.outputStream().use { stream.copyTo(it) } }
        }
    }
    private val yunetModel by lazy {
        File(desktopContext.filesDir, YuNetFaceDetector.MODEL_ASSET_NAME).also { file ->
            if (!file.exists() || file.length() < 10_000L) {
                runCatching {
                    Assets.open(file.name).use { stream -> file.outputStream().use { stream.copyTo(it) } }
                }
            }
        }
    }

    fun locateFace(context: Context, src: Bitmap): FaceRegion? {
        // Stage 1: Pure-native OpenCV YuNet (fast, offline, zero Python dependency, high recall on small/dark/tilted faces)
        val yunetFaces = if (yunetModel.exists() && yunetModel.length() > 10_000L) {
            YuNetFaceDetector.detect(yunetModel.absolutePath, src, maxDim = 1024)
        } else emptyList()

        if (yunetFaces.isNotEmpty()) {
            val awt = src.toAwt()
            val refined = ArrayList<FaceRegion>(yunetFaces.size)
            for ((idx, det) in yunetFaces.withIndex()) {
                val roi = det.paddedRoi(src.width, src.height)
                // Run Stage-2 Python MediaPipe only on up to 2 primary faces (avoids multi-process stalls on crowd shots);
                // secondary/distant faces use YuNet's instant 5-keypoint landmark geometry.
                val mpFace = if (idx < 2 && det.boxW >= 30f && roi[2] >= 32 && roi[3] >= 32) {
                    runCatching {
                        val sub = awt.getSubimage(roi[0], roi[1], roi[2], roi[3])
                        detectMediaPipeOnAwt(sub)?.let { f ->
                            fun mx(v: Float) = (roi[0] + v * roi[2]) / src.width
                            fun my(v: Float) = (roi[1] + v * roi[3]) / src.height
                            FaceRegion(
                                mx(f.x), my(f.y), f.eyeSpan * roi[2] / src.width,
                                mx(f.leftJawX), my(f.leftJawY), mx(f.rightJawX), my(f.rightJawY),
                                contour = f.contour.mapIndexed { i, v -> if (i % 2 == 0) mx(v) else my(v) }
                            )
                        }
                    }.getOrNull()
                } else null
                refined.add(mpFace ?: det.toFallbackFaceRegion(src.width, src.height))
            }
            return refined.firstOrNull()?.copy(additionalFaces = refined.drop(1))
        }

        // Fallback to direct Python MediaPipe on full image if YuNet model missing or found nothing
        return runCatching { detectMediaPipeOnAwt(src.toAwt()) }.getOrNull()
    }

    private fun detectMediaPipeOnAwt(awt: java.awt.image.BufferedImage): FaceRegion? {
        val json = bridge("face", model.path) { ImageIO.write(awt, "png", it) }
        val faces = JsonParser.parseString(json).asJsonArray.map { row ->
            val pts = row.asJsonArray
            fun x(i: Int) = pts[i].asJsonArray[0].asFloat
            fun y(i: Int) = pts[i].asJsonArray[1].asFloat
            val span = hypot(x(263) - x(33), (y(263) - y(33)) * awt.height / awt.width)
            FaceRegion(
                (x(33) + x(263)) * .5f, (y(33) + y(263)) * .5f, span * .72f,
                x(172), y(172), x(397), y(397),
                contour = faceIndices.flatMap { listOf(x(it), y(it)) }
            )
        }
        return faces.firstOrNull()?.copy(additionalFaces = faces.drop(1))
    }
}
