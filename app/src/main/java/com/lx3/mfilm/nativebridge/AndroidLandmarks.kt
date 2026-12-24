package com.lx3.mfilm.nativebridge

import android.graphics.*
import android.content.Context
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.vision.facelandmarker.FaceLandmarker
import com.lx3.mfilm.model.FaceRegion
import java.io.File
import kotlin.math.*

object PlatformLandmarks {
    @Volatile private var cachedLandmarker: FaceLandmarker? = null
    @Volatile private var cachedYunetPath: String? = null
    private val detectorLock = Any()

    private fun getLandmarker(context: Context): FaceLandmarker? {
        cachedLandmarker?.let { return it }
        return synchronized(detectorLock) {
            cachedLandmarker?.let { return it }
            runCatching {
                val options = FaceLandmarker.FaceLandmarkerOptions.builder()
                    .setBaseOptions(BaseOptions.builder().setModelAssetPath("face_landmarker.task").build())
                    .setNumFaces(16)
                    .setMinFaceDetectionConfidence(0.25f)
                    .setMinFacePresenceConfidence(0.25f)
                    .setMinTrackingConfidence(0.25f)
                    .build()
                FaceLandmarker.createFromOptions(context.applicationContext, options).also {
                    cachedLandmarker = it
                }
            }.getOrNull()
        }
    }

    private fun getYunetModelPath(context: Context): String? {
        cachedYunetPath?.let { if (File(it).exists()) return it }
        return synchronized(detectorLock) {
            val out = File(context.applicationContext.filesDir, YuNetFaceDetector.MODEL_ASSET_NAME)
            if (!out.exists() || out.length() < 10_000L) {
                runCatching {
                    context.assets.open(YuNetFaceDetector.MODEL_ASSET_NAME).use { input ->
                        out.outputStream().use { input.copyTo(it) }
                    }
                }
            }
            if (out.exists() && out.length() > 10_000L) {
                out.absolutePath.also { cachedYunetPath = it }
            } else null
        }
    }

    // Two-stage coarse-to-fine face detection:
    // Stage 1: OpenCV YuNet (high recall on small/tilted/dark faces + Lab-CLAHE auto-retry)
    // Stage 2: MediaPipe 468-point refinement on each cropped close-up ROI (with YuNet 5-pt fallback)
    fun locateFace(context: Context, src: Bitmap): FaceRegion? {
        val landmarker = getLandmarker(context)
        val yunetPath = getYunetModelPath(context)

        // Stage 1: YuNet high-recall detection on full image
        val yunetFaces = if (yunetPath != null) {
            YuNetFaceDetector.detect(yunetPath, src, maxDim = 1024)
        } else emptyList()

        if (yunetFaces.isNotEmpty()) {
            val refined = ArrayList<FaceRegion>(yunetFaces.size)
            for (det in yunetFaces) {
                val roi = det.paddedRoi(src.width, src.height)
                val mpFace = if (landmarker != null && roi[2] >= 24 && roi[3] >= 24) {
                    val crop = Bitmap.createBitmap(src, roi[0], roi[1], roi[2], roi[3])
                    try {
                        detectMediaPipeSingle(landmarker, crop)?.let { f ->
                            mapFaceFromTile(f, roi[0], roi[1], roi[2], roi[3], src.width, src.height)
                        }
                    } finally {
                        crop.recycle()
                    }
                } else null
                refined.add(mpFace ?: det.toFallbackFaceRegion(src.width, src.height))
            }
            return refined.asGroup()
        }

        // Fallback if YuNet unavailable or found nothing: MediaPipe multi-crop (full + center + upper-center + 4 corners)
        if (landmarker != null) {
            searchFace(src) { bitmap -> detectMediaPipeAll(landmarker, bitmap) }?.let { return it }
        }
        return searchFace(src, ::platformFace)
    }

    private fun detectMediaPipeAll(detector: FaceLandmarker, bitmap: Bitmap): FaceRegion? {
        val copy = bitmap.copy(Bitmap.Config.ARGB_8888, false)
        val image = BitmapImageBuilder(copy).build()
        return try {
            synchronized(detectorLock) {
                detector.detect(image).faceLandmarks().map { points ->
                    val left = points[33]
                    val right = points[263]
                    val span = hypot(right.x() - left.x(), (right.y() - left.y()) * bitmap.height / bitmap.width)
                    FaceRegion(
                        (left.x() + right.x()) * .5f, (left.y() + right.y()) * .5f, span * .72f,
                        points[172].x(), points[172].y(), points[397].x(), points[397].y(),
                        contour = faceIndices.flatMap { i -> listOf(points[i].x(), points[i].y()) }
                    )
                }.asGroup()
            }
        } catch (_: Throwable) {
            null
        } finally {
            image.close()
            if (!copy.isRecycled) copy.recycle()
        }
    }

    private fun detectMediaPipeSingle(detector: FaceLandmarker, crop: Bitmap): FaceRegion? =
        detectMediaPipeAll(detector, crop)

    private fun mapFaceFromTile(
        f: FaceRegion, left: Int, top: Int, w: Int, h: Int, fullW: Int, fullH: Int
    ): FaceRegion {
        fun x(v: Float) = (left + v * w) / fullW
        fun y(v: Float) = (top + v * h) / fullH
        return FaceRegion(
            x(f.x), y(f.y), f.eyeSpan * w / fullW,
            x(f.leftJawX), y(f.leftJawY), x(f.rightJawX), y(f.rightJawY),
            contour = f.contour.mapIndexed { i, v -> if (i % 2 == 0) x(v) else y(v) }
        )
    }

    private fun searchFace(src: Bitmap, detect: (Bitmap) -> FaceRegion?): FaceRegion? {
        detect(src)?.let { return it }
        if (min(src.width, src.height) < 160) return null
        val w = (src.width * .60f).roundToInt()
        val h = (src.height * .60f).roundToInt()
        val cx = (src.width - w) / 2
        val cy = (src.height - h) / 2
        val upperY = (src.height - h) / 4
        // Check center & upper-center first (most portraits), then 4 corners
        val tiles = listOf(
            cx to upperY, cx to cy,
            0 to 0, (src.width - w) to 0,
            0 to (src.height - h), (src.width - w) to (src.height - h)
        ).distinct()
        for ((left, top) in tiles) {
            val tile = Bitmap.createBitmap(src, left, top, w, h)
            val face = try { detect(tile) } finally { tile.recycle() } ?: continue
            val mapped = mapFaceFromTile(face, left, top, w, h, src.width, src.height)
            return mapped.copy(additionalFaces = face.additionalFaces.map {
                mapFaceFromTile(it, left, top, w, h, src.width, src.height)
            })
        }
        return null
    }

    private fun List<FaceRegion>.asGroup(): FaceRegion? =
        firstOrNull()?.copy(additionalFaces=drop(1))

    private fun platformFace(src: Bitmap): FaceRegion? {
        val w = (src.width / 2 * 2).coerceAtLeast(2)
        val small = Bitmap.createBitmap(w,src.height,Bitmap.Config.RGB_565)
        return try {
            Canvas(small).drawBitmap(src,null,Rect(0,0,w,small.height),Paint(Paint.FILTER_BITMAP_FLAG))
            val faces = arrayOfNulls<android.media.FaceDetector.Face>(16)
            android.media.FaceDetector(w,small.height,faces.size).findFaces(small,faces)
            faces.filterNotNull().map {
                val p=PointF(); it.getMidPoint(p)
                val span=it.eyesDistance()/w
                val x=p.x/w; val y=p.y/small.height
                val jawY=y+.65f*it.eyesDistance()/small.height
                FaceRegion(x,y,span,x-.76f*span,jawY,x+.76f*span,jawY)
            }.asGroup()
        } finally { small.recycle() }
    }

}
