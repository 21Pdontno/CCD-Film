package com.lx3.mfilm.ai

import com.lx3.mfilm.model.BuiltinFilmStocks
import com.lx3.mfilm.model.CameraPhotoItem
import com.lx3.mfilm.model.DevelopSettings
import com.lx3.mfilm.model.FaceRegion
import com.lx3.mfilm.model.FilmStock
import com.lx3.mfilm.platform.Bitmap
import com.lx3.mfilm.platform.initOpenCv
import com.lx3.mfilm.platform.readRgbaBytes
import com.lx3.mfilm.settings.FilmRecipe
import com.lx3.mfilm.settings.PhotoCatalogEntry
import com.lx3.mfilm.settings.photoCatalogKey
import org.opencv.core.Core
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.MatOfDouble
import org.opencv.core.Rect
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc
import java.util.Calendar

data class PhotoMetrics(
    val key: String,
    val baseName: String,
    val captureMs: Long,
    val sharpness: Double,
    val isBlurry: Boolean,
    val overexposedRatio: Double,
    val underexposedRatio: Double,
    val avgLuma: Double,
    val colorCastWarm: Double,
    val aHash: Long = 0L
) {
    val isOverexposed: Boolean get() = overexposedRatio >= 0.08 || avgLuma >= 0.78
    val isUnderexposed: Boolean get() = underexposedRatio >= 0.25 || avgLuma <= 0.20
}

data class BatchPlanPreview(
    val matchedKeys: List<String>,
    val blurryKeys: List<String>,
    val overexposedKeys: List<String>,
    val underexposedKeys: List<String>,
    val resolvedRecipeName: String?,
    val resolvedFilmName: String?,
    val updatedEntries: Map<String, PhotoCatalogEntry>
)

/**
 * Zero-cost local OpenCV image analyzer & deterministic batch-plan preview engine.
 * Runs fully offline before calling any cloud LLM so 500-photo shoots cost pennies instead of dollars.
 */
object PhotoAnalyzer {
    // Calibrated at 320px normalized long edge: shallow-DOF sharp portraits ~370+, defocused shots ~15-270
    const val DEFAULT_BLUR_THRESHOLD = 280.0

    @Volatile private var cvReady = false
    private fun ensureCv(): Boolean {
        if (cvReady) return true
        synchronized(this) {
            if (cvReady) return true
            cvReady = runCatching { initOpenCv() }.getOrDefault(false)
            return cvReady
        }
    }

    fun analyzeBitmap(
        key: String,
        baseName: String,
        captureMs: Long,
        bmp: Bitmap,
        face: FaceRegion? = null,
        blurThreshold: Double = DEFAULT_BLUR_THRESHOLD
    ): PhotoMetrics {
        if (!ensureCv()) {
            return PhotoMetrics(key, baseName, captureMs, 100.0, false, 0.0, 0.0, 0.5, 0.0, 0L)
        }
        val w = bmp.width
        val h = bmp.height
        val rgba = Mat(h, w, CvType.CV_8UC4)
        val bgr = Mat()
        val gray = Mat()
        val lap = Mat()
        val mean = MatOfDouble()
        val std = MatOfDouble()
        val small = Mat()
        try {
            rgba.put(0, 0, bmp.readRgbaBytes())
            Imgproc.cvtColor(rgba, bgr, Imgproc.COLOR_RGBA2BGR)
            Imgproc.cvtColor(bgr, gray, Imgproc.COLOR_BGR2GRAY)

            // Focus metric: use face ROI when a clear face is present so bokeh never triggers false blur!
            val roi = if (face != null) {
                val span = (face.eyeSpan * w * 1.4f).toInt().coerceAtLeast(32)
                val cx = (face.x * w).toInt()
                val cy = (face.y * h).toInt()
                val rx = (cx - span / 2).coerceIn(0, (w - 8).coerceAtLeast(0))
                val ry = (cy - span / 2).coerceIn(0, (h - 8).coerceAtLeast(0))
                val rw = span.coerceAtMost(w - rx).coerceAtLeast(1)
                val rh = span.coerceAtMost(h - ry).coerceAtLeast(1)
                gray.submat(Rect(rx, ry, rw, rh))
            } else gray
            try {
                // Normalize sharpness evaluation around 320px long edge for resolution independence
                val maxSide = maxOf(roi.cols(), roi.rows()).coerceAtLeast(1)
                val evalMat = if (maxSide > 320) {
                    val tmp = Mat()
                    val scale = 320.0 / maxSide
                    Imgproc.resize(roi, tmp, Size((roi.cols() * scale).coerceAtLeast(8.0), (roi.rows() * scale).coerceAtLeast(8.0)))
                    tmp
                } else roi
                try {
                    Imgproc.Laplacian(evalMat, lap, CvType.CV_64F)
                    Core.meanStdDev(lap, mean, std)
                } finally {
                    if (evalMat !== roi) evalMat.release()
                }
            } finally {
                if (roi !== gray) roi.release()
            }
            val sd = std.toArray().firstOrNull() ?: 0.0
            val variance = sd * sd

            // Exposure histogram stats
            val total = (w * h).toDouble().coerceAtLeast(1.0)
            val hiMask = Mat()
            val loMask = Mat()
            val avgLuma: Double
            val hiRatio: Double
            val loRatio: Double
            try {
                avgLuma = (Core.mean(gray).`val`[0] / 255.0).coerceIn(0.0, 1.0)
                Imgproc.threshold(gray, hiMask, 247.0, 255.0, Imgproc.THRESH_BINARY)
                Imgproc.threshold(gray, loMask, 10.0, 255.0, Imgproc.THRESH_BINARY_INV)
                hiRatio = Core.countNonZero(hiMask) / total
                loRatio = Core.countNonZero(loMask) / total
            } finally {
                hiMask.release(); loMask.release()
            }

            // Warm/cool color cast (-1 cool .. +1 warm)
            val bgrMean = Core.mean(bgr).`val`
            val warmCast = ((bgrMean[2] - bgrMean[0]) / 255.0).coerceIn(-1.0, 1.0)

            // 8x8 perceptual average hash for future burst dedupe
            Imgproc.resize(gray, small, Size(8.0, 8.0))
            val buf = ByteArray(64)
            small.get(0, 0, buf)
            val avg = buf.sumOf { (it.toInt() and 0xFF) } / 64.0
            var hash = 0L
            for (i in 0 until 64) {
                if ((buf[i].toInt() and 0xFF) >= avg) hash = hash or (1L shl i)
            }

            return PhotoMetrics(
                key = key,
                baseName = baseName,
                captureMs = captureMs,
                sharpness = variance,
                isBlurry = variance < blurThreshold,
                overexposedRatio = hiRatio,
                underexposedRatio = loRatio,
                avgLuma = avgLuma,
                colorCastWarm = warmCast,
                aHash = hash
            )
        } finally {
            rgba.release(); bgr.release(); gray.release(); lap.release()
            mean.release(); std.release(); small.release()
        }
    }

    /** Build a deterministic, safe dry-run execution preview for an AiBatchPlan. Never deletes files! */
    fun buildBatchPlanPreview(
        items: List<CameraPhotoItem>,
        metricsByKey: Map<String, PhotoMetrics>,
        existingEntries: Map<String, PhotoCatalogEntry>,
        plan: AiBatchPlan,
        recipes: List<FilmRecipe>,
        filmStocks: List<FilmStock> = BuiltinFilmStocks
    ): BatchPlanPreview {
        val matched = items.filter { item ->
            val sh = plan.startHour
            val eh = plan.endHour
            if (sh == null && eh == null) return@filter true
            val ts = metricsByKey[photoCatalogKey(item)]?.captureMs ?: item.lastModified
            if (ts <= 0L) return@filter true
            val cal = Calendar.getInstance().apply { timeInMillis = ts }
            val hour = cal.get(Calendar.HOUR_OF_DAY)
            when {
                sh != null && eh != null && sh <= eh -> hour in sh..eh
                sh != null && eh != null -> hour >= sh || hour <= eh
                sh != null -> hour >= sh
                else -> hour <= eh!!
            }
        }

        // Resolve recipe (fuzzy match by exact, contains, or trailing number like "配方3")
        val recipe: FilmRecipe? = plan.recipeQuery?.trim()?.takeIf { it.isNotEmpty() }?.let { q ->
            recipes.firstOrNull { it.name.equals(q, true) }
                ?: recipes.firstOrNull { it.name.contains(q, true) || q.contains(it.name, true) }
                ?: run {
                    val idx = Regex("\\d+").find(q)?.value?.toIntOrNull()
                    if (idx != null && idx in 1..recipes.size) recipes[idx - 1] else null
                }
        }

        val resolvedFilm: FilmStock? = plan.filmKey?.let { key ->
            filmStocks.firstOrNull {
                it.key.equals(key, true) || it.displayName.equals(key, true) || it.shortName.equals(key, true)
            }
        }

        val blurryKeys = mutableListOf<String>()
        val overKeys = mutableListOf<String>()
        val underKeys = mutableListOf<String>()
        val updates = LinkedHashMap<String, PhotoCatalogEntry>()

        val thresh = plan.blurThresholdOverride ?: DEFAULT_BLUR_THRESHOLD
        for (item in matched) {
            val key = photoCatalogKey(item)
            val prev = existingEntries[key] ?: PhotoCatalogEntry()
            val m = metricsByKey[key]
            val isBlur = m != null && m.sharpness < thresh
            if (plan.markBlurryExcluded && isBlur) {
                blurryKeys += key
                updates[key] = prev.copy(excluded = true)
                continue
            }

            var nextSettings: DevelopSettings? = recipe?.settings ?: prev.settings
            val needSettingsEdit = recipe != null || resolvedFilm != null || plan.printPaper != null ||
                plan.frameStyle != null || plan.warmthDelta != 0f || plan.exposureDelta != 0f ||
                (plan.autoFixOverexposed && m?.isOverexposed == true) ||
                (plan.autoFixUnderexposed && m?.isUnderexposed == true)

            if (needSettingsEdit) {
                var s = nextSettings ?: DevelopSettings()
                if (recipe == null && resolvedFilm != null) s = s.copy(filmIndex = resolvedFilm.index)
                plan.printPaper?.let { s = s.copy(printPaper = it) }
                plan.frameStyle?.let { s = s.copy(frameStyle = it) }
                if (plan.warmthDelta != 0f) s = s.copy(warmth = (s.warmth + plan.warmthDelta).coerceIn(-1f, 1f))
                if (plan.exposureDelta != 0f) s = s.copy(exposureEv = (s.exposureEv + plan.exposureDelta).coerceIn(-4f, 4f))
                if (plan.autoFixOverexposed && m?.isOverexposed == true) {
                    overKeys += key
                    val a = s.adjustments
                    s = s.copy(
                        adjustments = a.copy(
                            highlights = (a.highlights + plan.highlightRecoverDelta).coerceIn(-1f, 1f),
                            whites = (a.whites - 0.15f).coerceIn(-1f, 1f)
                        )
                    )
                }
                if (plan.autoFixUnderexposed && m?.isUnderexposed == true) {
                    underKeys += key
                    val a = s.adjustments
                    s = s.copy(
                        adjustments = a.copy(
                            shadows = (a.shadows + plan.shadowLiftDelta).coerceIn(-1f, 1f),
                            blacks = (a.blacks + 0.10f).coerceIn(-1f, 1f)
                        )
                    )
                }
                nextSettings = s
            }

            val nextRating = plan.setRating ?: prev.rating
            val nextCube = if (recipe != null) recipe.cube else prev.cube
            updates[key] = prev.copy(
                rating = nextRating,
                settings = nextSettings,
                cube = nextCube
            )
        }

        return BatchPlanPreview(
            matchedKeys = matched.map(::photoCatalogKey),
            blurryKeys = blurryKeys,
            overexposedKeys = overKeys,
            underexposedKeys = underKeys,
            resolvedRecipeName = recipe?.name,
            resolvedFilmName = resolvedFilm?.displayName ?: recipe?.filmName,
            updatedEntries = updates
        )
    }
}
