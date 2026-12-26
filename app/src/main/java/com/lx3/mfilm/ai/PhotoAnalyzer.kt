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
import kotlinx.serialization.Serializable
import java.time.Instant
import java.time.ZoneId

@Serializable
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
    val aHash: Long = 0L,
    val metricsValid: Boolean = true,
    val faceCount: Int = 0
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
        blurThreshold: Double = DEFAULT_BLUR_THRESHOLD,
        detectedFaceCount: Int = face?.allFaces()?.size ?: 0
    ): PhotoMetrics {
        if (!ensureCv()) {
            return PhotoMetrics(key, baseName, captureMs, 0.0, false, 0.0, 0.0, 0.5, 0.0, 0L, metricsValid = false, faceCount = detectedFaceCount)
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

            // 8x8 perceptual average hash for future burst dedupe (guard flat black/white frames)
            Imgproc.resize(gray, small, Size(8.0, 8.0))
            val buf = ByteArray(64)
            small.get(0, 0, buf)
            val vals = buf.map { it.toInt() and 0xFF }
            val spread = (vals.maxOrNull() ?: 0) - (vals.minOrNull() ?: 0)
            val avg = vals.sum() / 64.0
            var hash = 0L
            if (spread >= 4) {
                for (i in 0 until 64) {
                    if (vals[i] >= avg) hash = hash or (1L shl i)
                }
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
                aHash = hash,
                metricsValid = true,
                faceCount = detectedFaceCount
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
            val hour = Instant.ofEpochMilli(ts).atZone(ZoneId.systemDefault()).hour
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
            val isBlur = m != null && m.metricsValid && m.sharpness < thresh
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

    data class LocalFilmRecommendation(
        val stock: FilmStock,
        val reason: String,
        val suggestedEv: Float,
        val suggestedWarmth: Float
    )

    /**
     * Zero-API-key offline scene & histogram film recommender.
     * Analyzes brightness, color cast, highlight/shadow headroom and portrait presence to suggest Top 3 rolls.
     */
    fun recommendFilmsLocal(
        metrics: PhotoMetrics,
        hasFace: Boolean,
        filmStocks: List<FilmStock> = BuiltinFilmStocks
    ): List<LocalFilmRecommendation> {
        fun byKey(key: String) = filmStocks.firstOrNull { it.key == key }
        val evFix = when {
            metrics.avgLuma < 0.28 -> ((0.36 - metrics.avgLuma) * 2.2).toFloat().coerceIn(0f, 0.75f)
            metrics.avgLuma > 0.72 -> ((0.64 - metrics.avgLuma) * 2.0).toFloat().coerceIn(-0.75f, 0f)
            else -> 0f
        }
        val wbFix = (-metrics.colorCastWarm * 0.45).toFloat().coerceIn(-0.22f, 0.22f)

        val picks: List<Pair<String, String>> = when {
            metrics.avgLuma < 0.30 -> listOf(
                "cinestill800t" to "暗光夜色首选 · 霓虹青蓝与招牌红晕",
                "vision3_500t" to "电影 500T 灯光卷 · 暗部深邃不发脏",
                "natura1600" to "微光高感日系柔肤 · 保留自然颗粒"
            )
            hasFace && metrics.colorCastWarm >= 0.04 -> listOf(
                "sf_pro400h" to "日系清透薄荷青 · 中和老 CCD 肤色偏黄",
                "sf_portra400" to "经典人像负片 · 宽容高光与自然肤色",
                "ccd_canon_ixus" to "千禧冷白皮 CCD · 轻暖清透人像质感"
            )
            hasFace -> listOf(
                "sf_portra400" to "温润人像标杆 · 肤色细腻宽容度高",
                "sf_gold200" to "阳光复古暖金 · 日常旅拍氛围感",
                "sf_portra160" to "柔润细腻微粒 · 自然光人像耐看"
            )
            metrics.avgLuma > 0.58 || metrics.overexposedRatio > 0.05 -> listOf(
                "sf_gold200" to "晴日暖金日常 · 高光柔和过渡不刺眼",
                "sf_ektar100" to "晴天浓郁风光 · 极细颗粒色彩明快",
                "ccd_panasonic_lx3" to "松下 LX3 徕卡微反差 · 晴日街拍通透"
            )
            metrics.colorCastWarm < -0.04 -> listOf(
                "classic_neg" to "硬朗街头青绿暗部 · 阴天氛围拉满",
                "classic_chrome" to "低饱和纪实电影感 · 深青天空高级耐看",
                "trix400" to "硬朗银盐黑白 · 阴天影调反差极佳"
            )
            else -> listOf(
                "sf_gold200" to "万能旅拍暖金卷 · 日常随手拍都出彩",
                "classic_neg" to "胶片街头高质感 · 色彩克制有故事感",
                "sf_pro400h" to "通透空气感负片 · 清爽不闷不偏红"
            )
        }
        return picks.mapNotNull { (k, reason) ->
            byKey(k)?.let { LocalFilmRecommendation(it, reason, evFix, wbFix) }
        }
    }

    /**
     * Zero-API-key offline group exposure & white-balance equalizer.
     * Aligns inconsistent shots in a travel roll toward the group's median luma & warm cast gently.
     */
    fun balanceGroupExposureAndWb(
        items: List<CameraPhotoItem>,
        metricsByKey: Map<String, PhotoMetrics>,
        existingEntries: Map<String, PhotoCatalogEntry>,
        fallbackSettings: DevelopSettings
    ): Map<String, PhotoCatalogEntry> {
        val valid = items.mapNotNull { item ->
            val key = photoCatalogKey(item)
            metricsByKey[key]?.let { key to it }
        }
        if (valid.size < 2) return emptyMap()
        val lumas = valid.map { it.second.avgLuma }.sorted()
        val warms = valid.map { it.second.colorCastWarm }.sorted()
        val targetLuma = lumas[lumas.size / 2].coerceIn(0.38, 0.56)
        val targetWarm = warms[warms.size / 2].coerceIn(-0.08, 0.08)

        val updates = LinkedHashMap<String, PhotoCatalogEntry>(valid.size)
        for ((key, m) in valid) {
            val prev = existingEntries[key] ?: PhotoCatalogEntry()
            val cur = prev.settings ?: fallbackSettings
            val deltaEv = ((targetLuma - m.avgLuma) * 2.6).toFloat().coerceIn(-0.85f, 0.85f)
            val deltaWarm = ((targetWarm - m.colorCastWarm) * 0.75).toFloat().coerceIn(-0.28f, 0.28f)
            val nextS = cur.copy(
                exposureEv = (cur.exposureEv + deltaEv).coerceIn(-4f, 4f),
                warmth = (cur.warmth + deltaWarm).coerceIn(-1f, 1f)
            )
            updates[key] = prev.copy(settings = nextS)
        }
        return updates
    }

    /** Real OpenCV 32-bin RGB + luminance histogram for the in-chat HistogramDiagnosticWidget. */
    fun computeHistogram(bmp: Bitmap, metricsHint: PhotoMetrics? = null): HistogramData {
        if (!ensureCv() || bmp.width < 4 || bmp.height < 4) return HistogramData(valid = false)
        val rgba = Mat(bmp.height, bmp.width, CvType.CV_8UC4)
        val bgr = Mat()
        val gray = Mat()
        val ch = ArrayList<Mat>(3)
        try {
            rgba.put(0, 0, bmp.readRgbaBytes())
            Imgproc.cvtColor(rgba, bgr, Imgproc.COLOR_RGBA2BGR)
            Imgproc.cvtColor(bgr, gray, Imgproc.COLOR_BGR2GRAY)
            Core.split(bgr, ch)

            fun calcBins(mat: Mat): IntArray {
                val hist = Mat()
                val ranges = org.opencv.core.MatOfFloat(0f, 256f)
                val size = org.opencv.core.MatOfInt(32)
                try {
                    Imgproc.calcHist(listOf(mat), org.opencv.core.MatOfInt(0), Mat(), hist, size, ranges)
                    val out = IntArray(32)
                    val arr = FloatArray(1)
                    for (i in 0 until 32) {
                        hist.get(i, 0, arr)
                        out[i] = arr[0].toInt()
                    }
                    return out
                } finally {
                    hist.release(); ranges.release(); size.release()
                }
            }

            val total = (bmp.width * bmp.height).toDouble().coerceAtLeast(1.0)
            val hiMask = Mat()
            val loMask = Mat()
            val overRatio: Double
            val underRatio: Double
            val avgLuma: Double
            try {
                avgLuma = (Core.mean(gray).`val`[0] / 255.0).coerceIn(0.0, 1.0)
                Imgproc.threshold(gray, hiMask, 247.0, 255.0, Imgproc.THRESH_BINARY)
                Imgproc.threshold(gray, loMask, 10.0, 255.0, Imgproc.THRESH_BINARY_INV)
                overRatio = Core.countNonZero(hiMask) / total
                underRatio = Core.countNonZero(loMask) / total
            } finally {
                hiMask.release(); loMask.release()
            }
            val bgrMean = Core.mean(bgr).`val`
            val warmCast = ((bgrMean[2] - bgrMean[0]) / 255.0).coerceIn(-1.0, 1.0)
            return HistogramData(
                lumaBins = calcBins(gray),
                bBins = calcBins(ch[0]),
                gBins = calcBins(ch[1]),
                rBins = calcBins(ch[2]),
                avgLuma = metricsHint?.avgLuma ?: avgLuma,
                overexposedRatio = metricsHint?.overexposedRatio ?: overRatio,
                underexposedRatio = metricsHint?.underexposedRatio ?: underRatio,
                colorCastWarm = metricsHint?.colorCastWarm ?: warmCast,
                sharpness = metricsHint?.sharpness ?: 0.0,
                valid = true
            )
        } catch (_: Throwable) {
            return HistogramData(valid = false)
        } finally {
            rgba.release(); bgr.release(); gray.release(); ch.forEach { it.release() }
        }
    }
}
