package com.lx3.mfilm.nativebridge

import com.lx3.mfilm.model.FaceRegion
import com.lx3.mfilm.platform.Bitmap
import com.lx3.mfilm.platform.initOpenCv
import com.lx3.mfilm.platform.readRgbaBytes
import org.opencv.core.Core
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc
import org.opencv.objdetect.FaceDetectorYN
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Shared OpenCV YuNet (FaceDetectorYN, MIT) high-recall face detector for Android & Desktop.
 * Handles tiny faces in full-body portraits, tilted/profile faces, group photos, and dark/backlit
 * images (via automatic Lab-CLAHE retry), returning both padded ROI boxes for Stage-2 MediaPipe
 * 468-point refinement and a robust 5-keypoint FaceRegion fallback.
 */
object YuNetFaceDetector {
    const val MODEL_ASSET_NAME = "face_detection_yunet_2023mar.onnx"

    data class Detection(
        val boxX: Float, val boxY: Float, val boxW: Float, val boxH: Float,
        val leftEyeX: Float, val leftEyeY: Float,
        val rightEyeX: Float, val rightEyeY: Float,
        val noseX: Float, val noseY: Float,
        val mouthLeftX: Float, val mouthLeftY: Float,
        val mouthRightX: Float, val mouthRightY: Float,
        val score: Float
    ) {
        /** Expanded square-ish ROI in pixel coordinates for Stage-2 MediaPipe close-up detection. */
        fun paddedRoi(imgW: Int, imgH: Int): IntArray {
            val side = max(boxW, boxH) * 2.35f
            val cx = boxX + boxW * 0.5f
            val cy = boxY + boxH * 0.52f
            val left = (cx - side * 0.5f).roundToInt().coerceIn(0, max(0, imgW - 2))
            val top = (cy - side * 0.5f).roundToInt().coerceIn(0, max(0, imgH - 2))
            val right = (cx + side * 0.5f).roundToInt().coerceIn(left + 2, imgW)
            val bottom = (cy + side * 0.5f).roundToInt().coerceIn(top + 2, imgH)
            return intArrayOf(left, top, right - left, bottom - top)
        }

        /** Convert YuNet's 5 keypoints + box into a normalized FaceRegion fallback (never null). */
        fun toFallbackFaceRegion(imgW: Int, imgH: Int): FaceRegion {
            val w = imgW.toFloat().coerceAtLeast(1f)
            val h = imgH.toFloat().coerceAtLeast(1f)
            // Normalize eye ordering (viewer's left eye first)
            val (ex1, ey1, ex2, ey2) = if (leftEyeX <= rightEyeX) {
                floatArrayOf(leftEyeX / w, leftEyeY / h, rightEyeX / w, rightEyeY / h)
            } else {
                floatArrayOf(rightEyeX / w, rightEyeY / h, leftEyeX / w, leftEyeY / h)
            }
            val (mx1, my1, mx2, my2) = if (mouthLeftX <= mouthRightX) {
                floatArrayOf(mouthLeftX / w, mouthLeftY / h, mouthRightX / w, mouthRightY / h)
            } else {
                floatArrayOf(mouthRightX / w, mouthRightY / h, mouthLeftX / w, mouthLeftY / h)
            }
            val cx = (ex1 + ex2) * 0.5f
            val cy = (ey1 + ey2) * 0.5f
            val eyeDistPx = hypot((ex2 - ex1) * w, (ey2 - ey1) * h).coerceAtLeast(boxW * 0.30f)
            val span = (eyeDistPx / w).coerceAtLeast(boxW * 0.32f / w)
            val nx = noseX / w
            val ny = noseY / h

            // Build orientation-aware jaw & cheek contour from 5 keypoints + bounding box
            val dx = (ex2 - ex1) * w
            val dy = (ey2 - ey1) * h
            val len = hypot(dx, dy).coerceAtLeast(1f)
            val ax = dx / len
            val ay = dy / len
            // Downward unit vector perpendicular to eye axis
            val px = -ay
            val py = ax
            val jawDown = max(boxH * 0.56f, eyeDistPx * 1.15f)
            val halfW = max(boxW * 0.52f, eyeDistPx * 1.05f)
            val leftJawX = ((cx * w - ax * halfW * 0.88f + px * jawDown * 0.68f) / w).coerceIn(0f, 1f)
            val leftJawY = ((cy * h - ay * halfW * 0.88f + py * jawDown * 0.68f) / h).coerceIn(0f, 1f)
            val rightJawX = ((cx * w + ax * halfW * 0.88f + px * jawDown * 0.68f) / w).coerceIn(0f, 1f)
            val rightJawY = ((cy * h + ay * halfW * 0.88f + py * jawDown * 0.68f) / h).coerceIn(0f, 1f)

            // Match portrait.h's 21-point contour layout: outer eyes, nose, mouth corners, 6 L/R contour pairs,
            // plus nose bridge/ridge targets (195, 197, 5) and chin tip (152) along the tilted eye axis.
            val contour = ArrayList<Float>(42)
            contour.add(ex1); contour.add(ey1)
            contour.add(ex2); contour.add(ey2)
            contour.add(nx); contour.add(ny)
            contour.add(mx1); contour.add(my1)
            contour.add(mx2); contour.add(my2)
            val widths = floatArrayOf(1.00f, 0.98f, 0.94f, 0.86f, 0.72f, 0.48f)
            val downs = floatArrayOf(0.26f, 0.48f, 0.70f, 0.92f, 1.12f, 1.28f)
            for (i in 0 until 6) {
                val r = halfW * widths[i]
                val d = jawDown * downs[i]
                val lx = ((cx * w - ax * r + px * d) / w).coerceIn(0f, 1f)
                val ly = ((cy * h - ay * r + py * d) / h).coerceIn(0f, 1f)
                val rx = ((cx * w + ax * r + px * d) / w).coerceIn(0f, 1f)
                val ry = ((cy * h + ay * r + py * d) / h).coerceIn(0f, 1f)
                contour.add(lx); contour.add(ly)
                contour.add(rx); contour.add(ry)
            }
            // Extra 4 GPUPixel reference points: 195, 197, 5 (nose ridge) & 152 (chin tip)
            val n195x = (cx + (nx - cx) * 0.45f).coerceIn(0f, 1f)
            val n195y = (cy + (ny - cy) * 0.45f).coerceIn(0f, 1f)
            val n197x = (cx + (nx - cx) * 0.25f).coerceIn(0f, 1f)
            val n197y = (cy + (ny - cy) * 0.25f).coerceIn(0f, 1f)
            val n5x = (cx + (nx - cx) * 0.72f).coerceIn(0f, 1f)
            val n5y = (cy + (ny - cy) * 0.72f).coerceIn(0f, 1f)
            val mouthMidX = (mx1 + mx2) * 0.5f
            val mouthMidY = (my1 + my2) * 0.5f
            val chinX = ((mouthMidX * w + px * jawDown * 0.42f) / w).coerceIn(0f, 1f)
            val chinY = ((mouthMidY * h + py * jawDown * 0.42f) / h).coerceIn(0f, 1f)
            contour.add(n195x); contour.add(n195y)
            contour.add(n197x); contour.add(n197y)
            contour.add(n5x); contour.add(n5y)
            contour.add(chinX); contour.add(chinY)
            return FaceRegion(cx, cy, span, leftJawX, leftJawY, rightJawX, rightJawY, contour = contour)
        }
    }

    @Volatile private var cvReady = false
    private var cachedDetector: FaceDetectorYN? = null
    private var cachedModelPath: String? = null
    private val lock = Any()

    private fun ensureOpenCv(): Boolean {
        if (cvReady) return true
        synchronized(lock) {
            if (cvReady) return true
            cvReady = runCatching { initOpenCv() }.getOrDefault(false)
            return cvReady
        }
    }

    private fun getDetector(modelPath: String, w: Int, h: Int, scoreThresh: Float): FaceDetectorYN? {
        if (!ensureOpenCv()) return null
        return synchronized(lock) {
            if (cachedDetector == null || cachedModelPath != modelPath) {
                cachedDetector = runCatching {
                    FaceDetectorYN.create(modelPath, "", Size(w.toDouble(), h.toDouble()), scoreThresh, 0.35f, 32)
                }.getOrNull()
                cachedModelPath = modelPath
            }
            cachedDetector?.apply {
                setInputSize(Size(w.toDouble(), h.toDouble()))
                setScoreThreshold(scoreThresh)
            }
        }
    }

    /**
     * Detect faces on [src] with automatic dark/backlit Lab-CLAHE retry if first pass finds nothing.
     * Results are sorted largest-area-first (primary subject first).
     */
    fun detect(modelPath: String, src: Bitmap, maxDim: Int = 1024): List<Detection> {
        if (!ensureOpenCv()) return emptyList()
        val origW = src.width
        val origH = src.height
        if (origW < 16 || origH < 16) return emptyList()

        val rgbaBytes = src.readRgbaBytes()
        val rgba = Mat(origH, origW, CvType.CV_8UC4)
        val bgr = Mat()
        val scaled = Mat()
        try {
            rgba.put(0, 0, rgbaBytes)
            Imgproc.cvtColor(rgba, bgr, Imgproc.COLOR_RGBA2BGR)

            val scale = if (max(origW, origH) > maxDim) maxDim.toDouble() / max(origW, origH) else 1.0
            val workMat = if (scale < 0.999) {
                Imgproc.resize(
                    bgr, scaled,
                    Size((origW * scale).roundToInt().coerceAtLeast(16).toDouble(),
                        (origH * scale).roundToInt().coerceAtLeast(16).toDouble()),
                    0.0, 0.0, Imgproc.INTER_AREA
                )
                scaled
            } else bgr

            val invScale = (origW.toFloat() / workMat.cols().toFloat())
            val minFacePx = max(12f, min(origW, origH) * 0.018f)
            // Pass 1: high-precision detection eliminating tire/wheel/background false positives
            var found = runPass(modelPath, workMat, 0.72f, invScale, minFacePx)
            if (found.isEmpty()) {
                // Pass 2: Lab-CLAHE adaptive contrast enhancement for dark/backlit/underexposed portraits
                val enhanced = enhanceLowLight(workMat)
                try {
                    found = runPass(modelPath, enhanced, 0.62f, invScale, minFacePx)
                } finally {
                    enhanced.release()
                }
            }
            return found.sortedByDescending { it.boxW * it.boxH }.take(16)
        } finally {
            rgba.release(); bgr.release(); scaled.release()
        }
    }

    private fun runPass(modelPath: String, bgr: Mat, scoreThresh: Float, invScale: Float, minFacePx: Float): List<Detection> {
        val det = getDetector(modelPath, bgr.cols(), bgr.rows(), scoreThresh) ?: return emptyList()
        val out = Mat()
        return try {
            synchronized(lock) {
                det.setInputSize(Size(bgr.cols().toDouble(), bgr.rows().toDouble()))
                det.setScoreThreshold(scoreThresh)
                det.detect(bgr, out)
            }
            if (out.empty() || out.rows() <= 0 || out.cols() < 15) return emptyList()
            val buf = FloatArray(out.cols())
            val list = ArrayList<Detection>(out.rows())
            for (r in 0 until out.rows()) {
                out.get(r, 0, buf)
                val bx = buf[0] * invScale
                val by = buf[1] * invScale
                val bw = buf[2] * invScale
                val bh = buf[3] * invScale
                if (max(bw, bh) < minFacePx) continue
                // Reject abnormal aspect ratios (non-face objects like wheels/signs)
                val aspect = bw / bh.coerceAtLeast(1f)
                if (aspect !in 0.48f..1.75f) continue
                val lex = buf[4] * invScale; val ley = buf[5] * invScale
                val rex = buf[6] * invScale; val rey = buf[7] * invScale
                val nx = buf[8] * invScale; val ny = buf[9] * invScale
                val mlx = buf[10] * invScale; val mly = buf[11] * invScale
                val mrx = buf[12] * invScale; val mry = buf[13] * invScale
                // Sanity-check keypoint geometry: eyes must be distinct and above mouth
                val eyeDist = hypot(rex - lex, rey - ley)
                val eyeMidY = (ley + rey) * 0.5f
                val mouthMidY = (mly + mry) * 0.5f
                if (eyeDist < bw * 0.16f || mouthMidY <= eyeMidY + bh * 0.08f) continue
                // Nose should lie roughly inside the bounding box horizontally
                if (nx < bx - bw * 0.15f || nx > bx + bw * 1.15f) continue
                list.add(
                    Detection(
                        boxX = bx, boxY = by,
                        boxW = bw, boxH = bh,
                        leftEyeX = lex, leftEyeY = ley,
                        rightEyeX = rex, rightEyeY = rey,
                        noseX = nx, noseY = ny,
                        mouthLeftX = mlx, mouthLeftY = mly,
                        mouthRightX = mrx, mouthRightY = mry,
                        score = buf[14]
                    )
                )
            }
            list
        } catch (_: Throwable) {
            emptyList()
        } finally {
            out.release()
        }
    }

    private fun enhanceLowLight(bgr: Mat): Mat {
        val lab = Mat()
        val ch = ArrayList<Mat>(3)
        val out = Mat()
        try {
            Imgproc.cvtColor(bgr, lab, Imgproc.COLOR_BGR2Lab)
            Core.split(lab, ch)
            val clahe = Imgproc.createCLAHE(2.8, Size(8.0, 8.0))
            clahe.apply(ch[0], ch[0])
            Core.merge(ch, lab)
            Imgproc.cvtColor(lab, out, Imgproc.COLOR_Lab2BGR)
            return out
        } finally {
            lab.release()
            ch.forEach { it.release() }
        }
    }
}
