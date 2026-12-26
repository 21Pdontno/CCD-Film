package com.lx3.mfilm.nativebridge

import com.lx3.mfilm.model.FaceRegion
import com.lx3.mfilm.model.PhotoAdjustments
import com.lx3.mfilm.platform.Bitmap
import com.lx3.mfilm.platform.initOpenCv
import com.lx3.mfilm.platform.readRgbaBytes
import com.lx3.mfilm.platform.writeRgbaBytes
import org.opencv.core.Core
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.Point
import org.opencv.core.Scalar
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc
import java.nio.ByteBuffer
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.roundToInt

/**
 * Shared OpenCV image processing pipeline (Android org.opencv:opencv 4.12.0 + Desktop org.openpnp:opencv 4.9.0).
 * Replaces hand-rolled nested pixel loops for chroma denoising, skin smoothing, clarity, and sharpening.
 */
object OpenCvOps {
    @Volatile private var loaded = false

    private fun ensureLoaded(): Boolean {
        if (loaded) return true
        synchronized(this) {
            if (loaded) return true
            loaded = runCatching { initOpenCv() }.getOrDefault(false)
            return loaded
        }
    }

    private fun finiteClamp(v: Float, lo: Float, hi: Float): Float =
        (if (v.isFinite()) v else 0f).coerceIn(lo, hi)

    fun applySpatialAdjustments(bmp: Bitmap, a: PhotoAdjustments, face: FaceRegion?) {
        val chromaAmt = finiteClamp(a.chromaNoise, 0f, 1f)
        val smoothAmt = finiteClamp(a.smooth, 0f, 1f)
        val clarityAmt = finiteClamp(a.clarity, -1f, 1f)
        val sharpAmt = finiteClamp(a.sharpness, 0f, 1f)
        val needChroma = chromaAmt > 0.005f
        val needSmooth = smoothAmt > 0.005f && face != null
        val needClarity = abs(clarityAmt) > 0.005f
        val needSharp = sharpAmt > 0.005f
        if (!needChroma && !needSmooth && !needClarity && !needSharp) return
        if (!ensureLoaded()) return

        val w = bmp.width
        val h = bmp.height
        val rgbaBytes = bmp.readRgbaBytes()
        val rgbaMat = Mat(h, w, CvType.CV_8UC4)
        val bgr = Mat()
        try {
            rgbaMat.put(0, 0, rgbaBytes)
            Imgproc.cvtColor(rgbaMat, bgr, Imgproc.COLOR_RGBA2BGR)

            // 1. Multi-Scale CIELAB + Luma-Guided Chroma Denoise (Darktable/RawTherapee-inspired).
            //    Leaves L (luminance/detail) 100% untouched while removing both impulse chroma spikes
            //    and large low-frequency purple/green CCD blotches without edge color bleeding.
            if (needChroma) {
                applyLabLumaGuidedChromaDenoise(bgr, chromaAmt)
            }

            // 2. Portrait skin smoothing via OpenCV bilateralFilter + feathered face mask protecting eyes.
            if (needSmooth) {
                val smoothMat = Mat()
                val mask = Mat.zeros(h, w, CvType.CV_8UC1)
                val maskF = Mat()
                val mask3 = Mat()
                val bgrF = Mat()
                val smoothF = Mat()
                val invMask = Mat()
                val ones = Mat(h, w, CvType.CV_32FC3, Scalar(1.0, 1.0, 1.0))
                val p1 = Mat()
                val p2 = Mat()
                try {
                    val sigma = 14.0 + smoothAmt * 46.0
                    Imgproc.bilateralFilter(bgr, smoothMat, 7, sigma, sigma * 0.55)
                    for (f in face!!.activeFaces(a.safeSkippedFaceIndices)) {
                        val cx = f.x * w
                        val cy = f.y * h
                        val span = (f.eyeSpan * w).coerceAtLeast(8f)
                        val angle = if (f.contour.size >= 4) {
                            Math.toDegrees(atan2((f.contour[3] - f.contour[1]) * h.toDouble(), (f.contour[2] - f.contour[0]) * w.toDouble()))
                        } else 0.0
                        Imgproc.ellipse(mask, Point(cx.toDouble(), (cy + 0.35f * span).toDouble()),
                            Size(span * 1.05, span * 1.35), angle, 0.0, 360.0, Scalar(255.0), -1)
                        // Protect eye band
                        Imgproc.ellipse(mask, Point(cx.toDouble(), cy.toDouble()),
                            Size(span * 0.92, span * 0.26), angle, 0.0, 360.0, Scalar(0.0), -1)
                    }
                    val blurK = ((minOf(w, h) / 40).coerceIn(5, 31) or 1).toDouble()
                    Imgproc.GaussianBlur(mask, mask, Size(blurK, blurK), 0.0)
                    mask.convertTo(maskF, CvType.CV_32FC1, smoothAmt / 255.0)
                    Imgproc.cvtColor(maskF, mask3, Imgproc.COLOR_GRAY2BGR)
                    bgr.convertTo(bgrF, CvType.CV_32FC3)
                    smoothMat.convertTo(smoothF, CvType.CV_32FC3)
                    Core.subtract(ones, mask3, invMask)
                    Core.multiply(smoothF, mask3, p1)
                    Core.multiply(bgrF, invMask, p2)
                    Core.add(p1, p2, bgrF)
                    bgrF.convertTo(bgr, CvType.CV_8UC3)
                } finally {
                    smoothMat.release(); mask.release(); maskF.release(); mask3.release()
                    bgrF.release(); smoothF.release(); invMask.release(); ones.release(); p1.release(); p2.release()
                }
            }

            // 3. Mid-radius local contrast (Clarity) via OpenCV GaussianBlur unsharp mask.
            if (needClarity) {
                val blurred = Mat()
                try {
                    val sigma = (maxOf(w, h) / 140.0).coerceIn(2.0, 12.0)
                    Imgproc.GaussianBlur(bgr, blurred, Size(0.0, 0.0), sigma)
                    val amt = clarityAmt * 1.15
                    Core.addWeighted(bgr, 1.0 + amt, blurred, -amt, 0.0, bgr)
                } finally { blurred.release() }
            }

            // 4. Fine sharpening via OpenCV GaussianBlur unsharp mask.
            if (needSharp) {
                val blurred = Mat()
                try {
                    Imgproc.GaussianBlur(bgr, blurred, Size(0.0, 0.0), 1.0)
                    val amt = sharpAmt * 1.85
                    Core.addWeighted(bgr, 1.0 + amt, blurred, -amt, 0.0, bgr)
                } finally { blurred.release() }
            }

            Imgproc.cvtColor(bgr, rgbaMat, Imgproc.COLOR_BGR2RGBA)
            rgbaMat.get(0, 0, rgbaBytes)
            bmp.writeRgbaBytes(rgbaBytes)
        } finally {
            rgbaMat.release()
            bgr.release()
        }
    }

    /**
     * O(N) Box-filter Guided Filter (He et al., TPAMI 2013): filters [src] using [guide] (Luma)
     * so chroma transitions lock tightly onto luminance edges (zero color bleeding).
     */
    private fun lumaGuidedFilter(guideF: Mat, srcF: Mat, radius: Int, eps: Double): Mat {
        val k = Size((radius * 2 + 1).toDouble(), (radius * 2 + 1).toDouble())
        val meanI = Mat(); val meanP = Mat(); val meanIp = Mat(); val meanII = Mat()
        val prodIp = Mat(); val prodII = Mat()
        val covIp = Mat(); val varI = Mat()
        val aMat = Mat(); val bMat = Mat(); val meanA = Mat(); val meanB = Mat()
        val tmp1 = Mat(); val tmp2 = Mat()
        val out = Mat()
        try {
            Imgproc.boxFilter(guideF, meanI, CvType.CV_32F, k)
            Imgproc.boxFilter(srcF, meanP, CvType.CV_32F, k)
            Core.multiply(guideF, srcF, prodIp)
            Imgproc.boxFilter(prodIp, meanIp, CvType.CV_32F, k)
            Core.multiply(meanI, meanP, tmp1)
            Core.subtract(meanIp, tmp1, covIp)

            Core.multiply(guideF, guideF, prodII)
            Imgproc.boxFilter(prodII, meanII, CvType.CV_32F, k)
            Core.multiply(meanI, meanI, tmp2)
            Core.subtract(meanII, tmp2, varI)
            Core.add(varI, Scalar(eps), varI)

            Core.divide(covIp, varI, aMat)
            Core.multiply(aMat, meanI, tmp1)
            Core.subtract(meanP, tmp1, bMat)

            Imgproc.boxFilter(aMat, meanA, CvType.CV_32F, k)
            Imgproc.boxFilter(bMat, meanB, CvType.CV_32F, k)

            Core.multiply(meanA, guideF, tmp1)
            Core.add(tmp1, meanB, out)
            return out
        } finally {
            meanI.release(); meanP.release(); meanIp.release(); meanII.release()
            prodIp.release(); prodII.release(); covIp.release(); varI.release()
            aMat.release(); bMat.release(); meanA.release(); meanB.release()
            tmp1.release(); tmp2.release()
        }
    }

    /**
     * Multi-scale chroma denoise for a single Lab chroma channel (a or b):
     * 1) 3x3 median removes isolated CCD hot-pixel chroma spikes
     * 2) 1/2 & 1/4 pyramid bilateral removes large 15-30px low-frequency purple/green blotches
     * 3) Luma-guided filter snaps chroma boundaries back to sharp luminance edges
     * 4) Shadow-adaptive blend protects vivid bright highlights while cleaning dark shadow noise
     */
    private fun denoiseChromaPlane(ch: Mat, guideF: Mat, shadowWeight: Mat, invWeight: Mat, strength: Float) {
        val w = ch.cols(); val h = ch.rows()
        val med = Mat(); val d2 = Mat(); val d4 = Mat()
        val f2 = Mat(); val f4 = Mat(); val u2 = Mat(); val uFull = Mat()
        val fine = Mat(); val chF = Mat(); val origF = Mat()
        val p1 = Mat(); val p2 = Mat(); val blended = Mat()
        var guided: Mat? = null
        try {
            // Step A: Kill isolated RGB impulse chroma spikes
            Imgproc.medianBlur(ch, med, 3)

            // Step B: Multi-scale pyramid for low-frequency CCD blotches (if image large enough)
            val sigmaC = 14.0 + strength * 42.0
            if (minOf(w, h) >= 64) {
                Imgproc.pyrDown(med, d2)
                if (minOf(d2.cols(), d2.rows()) >= 32) {
                    Imgproc.pyrDown(d2, d4)
                    Imgproc.bilateralFilter(d4, f4, 7, sigmaC * 1.25, 16.0)
                    Imgproc.resize(f4, u2, d2.size(), 0.0, 0.0, Imgproc.INTER_LINEAR)
                    val wCoarse = (0.35 + strength * 0.45).coerceIn(0.2, 0.8)
                    Imgproc.bilateralFilter(d2, f2, 5, sigmaC, 12.0)
                    Core.addWeighted(u2, wCoarse, f2, 1.0 - wCoarse, 0.0, f2)
                } else {
                    Imgproc.bilateralFilter(d2, f2, 5, sigmaC, 12.0)
                }
                Imgproc.resize(f2, uFull, Size(w.toDouble(), h.toDouble()), 0.0, 0.0, Imgproc.INTER_LINEAR)
                Imgproc.bilateralFilter(med, fine, 5, sigmaC * 0.8, 10.0)
                val wPyr = (0.40 + strength * 0.45).coerceIn(0.3, 0.85)
                Core.addWeighted(uFull, wPyr, fine, 1.0 - wPyr, 0.0, fine)
            } else {
                Imgproc.bilateralFilter(med, fine, 5, sigmaC, 10.0)
            }

            // Step C: Luma-guided edge-preserving refinement (eliminates color bleeding across edges)
            fine.convertTo(chF, CvType.CV_32F, 1.0 / 255.0)
            val gRadius = (3 + (strength * 5).roundToInt()).coerceIn(3, 8)
            val gEps = 0.004 + (1.0 - strength) * 0.008
            guided = lumaGuidedFilter(guideF, chF, gRadius, gEps)

            // Step D: Shadow-adaptive blend with original chroma
            ch.convertTo(origF, CvType.CV_32F, 1.0 / 255.0)
            Core.multiply(guided, shadowWeight, p1)
            Core.multiply(origF, invWeight, p2)
            Core.add(p1, p2, blended)
            blended.convertTo(ch, CvType.CV_8UC1, 255.0)
        } finally {
            med.release(); d2.release(); d4.release(); f2.release(); f4.release()
            u2.release(); uFull.release(); fine.release(); chF.release(); origF.release()
            p1.release(); p2.release(); blended.release(); guided?.release()
        }
    }

    private fun applyLabLumaGuidedChromaDenoise(bgr: Mat, strength: Float) {
        val lab = Mat()
        val channels = ArrayList<Mat>(3)
        val guideF = Mat()
        val darkF = Mat()
        val shadowWeight = Mat()
        val invWeight = Mat()
        val ones = Mat(bgr.rows(), bgr.cols(), CvType.CV_32FC1, Scalar(1.0))
        try {
            Imgproc.cvtColor(bgr, lab, Imgproc.COLOR_BGR2Lab)
            Core.split(lab, channels)
            // L channel in [0, 1] as edge-preserving guidance image
            channels[0].convertTo(guideF, CvType.CV_32F, 1.0 / 255.0)
            // Shadow-adaptive weight: shadows get 100% of strength, bright highlights keep 58% to stay vivid
            Core.subtract(ones, guideF, darkF)
            Core.multiply(darkF, darkF, darkF) // emphasize deeper shadows smoothly
            darkF.convertTo(shadowWeight, CvType.CV_32F, (strength * 0.42).toDouble(), (strength * 0.58).toDouble())
            Core.min(shadowWeight, ones, shadowWeight)
            Core.subtract(ones, shadowWeight, invWeight)

            denoiseChromaPlane(channels[1], guideF, shadowWeight, invWeight, strength)
            denoiseChromaPlane(channels[2], guideF, shadowWeight, invWeight, strength)

            Core.merge(channels, lab)
            Imgproc.cvtColor(lab, bgr, Imgproc.COLOR_Lab2BGR)
        } finally {
            lab.release(); guideF.release(); darkF.release()
            shadowWeight.release(); invWeight.release(); ones.release()
            channels.forEach { it.release() }
        }
    }
}
