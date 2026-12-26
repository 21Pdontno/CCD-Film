package com.lx3.mfilm.nativebridge

import com.lx3.mfilm.model.FaceRegion
import com.lx3.mfilm.platform.*
import com.lx3.mfilm.settings.AtomicFileIo
import com.lx3.mfilm.settings.DarkroomJson
import kotlinx.serialization.json.float
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import kotlin.math.hypot

object PlatformLandmarks {
    private val model by lazy {
        File(File(desktopContext.filesDir, "models").apply { mkdirs() }, "face_landmarker.task").also { file ->
            if (!file.isFile || file.length() < 10_000L) {
                runCatching {
                    val bytes = Assets.open(file.name).use { it.readBytes() }
                    AtomicFileIo.writeBytes(file, bytes)
                }
            }
        }
    }

    fun locateFace(context: Context, src: Bitmap): FaceRegion? {
        val yunetPath = YuNetModelStore.ensureModelPath(context)
        val yunetFaces = if (yunetPath != null) {
            YuNetFaceDetector.detect(yunetPath, src, maxDim = 1024)
        } else emptyList()

        if (yunetFaces.isNotEmpty()) {
            val awt = src.toAwt()
            val refined = ArrayList<FaceRegion>(yunetFaces.size)
            for ((idx, det) in yunetFaces.withIndex()) {
                val roi = det.paddedRoi(src.width, src.height)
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

        return runCatching { detectMediaPipeOnAwt(src.toAwt()) }.getOrNull()
    }

    private fun detectMediaPipeOnAwt(awt: BufferedImage): FaceRegion? {
        val json = bridge("face", model.path) { ImageIO.write(awt, "png", it) }
        val faces = DarkroomJson.parseToJsonElement(json).jsonArray.map { row ->
            val pts = row.jsonArray
            fun x(i: Int) = pts[i].jsonArray[0].jsonPrimitive.float
            fun y(i: Int) = pts[i].jsonArray[1].jsonPrimitive.float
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
