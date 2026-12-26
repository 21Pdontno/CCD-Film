package com.lx3.mfilm.export

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import com.lx3.mfilm.model.DiyFrameAspect
import com.lx3.mfilm.model.DiyFrameBackdrop
import com.lx3.mfilm.model.DiyFrameConfig
import com.lx3.mfilm.model.FilmFrameStyle
import com.lx3.mfilm.settings.AtomicFileIo
import com.lx3.mfilm.settings.DarkroomJson
import com.lx3.mfilm.settings.optDouble
import com.lx3.mfilm.settings.optStr
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.random.Random

data class FrameMetadata(
    val cameraModel: String = "",
    val exifSummary: String = "",
    val filmCode: String = "PORTRA 400",
    val filmName: String = "Kodak Portra 400",
    val dateText: String = "",
    val customCaption: String = "",
    val showWatermark: Boolean = true,
    val cropOffsetX: Float = 0f, // -1f..1f normalized pan inside aperture
    val cropOffsetY: Float = 0f, // -1f..1f normalized pan inside aperture
    val cropZoom: Float = 1f,    // 1f..2.5f zoom inside aperture
    val diyFrame: DiyFrameConfig = DiyFrameConfig()
)

private data class ScannedFrameAsset(
    val overlay: Bitmap,
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float
)

object FrameRenderer {

    private val assetCache = object : android.util.LruCache<String, ScannedFrameAsset>(8) {}
    @Volatile
    private var metaJson: JsonObject? = null

    private fun loadMeta(context: Context): JsonObject? {
        metaJson?.let { return it }
        return runCatching {
            val text = context.assets.open("frames/frames_meta.json").bufferedReader().use { it.readText() }
            DarkroomJson.parseToJsonElement(text).jsonObject.also { metaJson = it }
        }.getOrNull()
    }

    private fun loadScannedAsset(context: Context, assetName: String): ScannedFrameAsset? {
        assetCache.get(assetName)?.let { return it }
        val meta = loadMeta(context)?.get(assetName) as? JsonObject ?: return null
        val fileName = meta.optStr("file") ?: "$assetName.webp"
        val bmp = runCatching {
            context.assets.open("frames/$fileName").use { BitmapFactory.decodeStream(it) }
        }.getOrNull() ?: return null

        val asset = ScannedFrameAsset(
            overlay = bmp,
            left = (meta.optDouble("left") ?: 0.08).toFloat(),
            top = (meta.optDouble("top") ?: 0.08).toFloat(),
            right = (meta.optDouble("right") ?: 0.92).toFloat(),
            bottom = (meta.optDouble("bottom") ?: 0.80).toFloat()
        )
        assetCache.put(assetName, asset)
        return asset
    }

    /**
     * Composites [src] cleanly behind a real flatbed-scanned film/instant frame overlay.
     * Supports interactive pan & zoom crop inside the aperture and optional watermark toggle.
     */
    fun applyFrame(
        context: Context,
        src: Bitmap,
        style: FilmFrameStyle,
        meta: FrameMetadata
    ): Bitmap {
        return when (style) {
            FilmFrameStyle.ALBUMEN_CARD -> renderScannedOverlay(
                context, src, "albumen_card", meta, supportsChinCaption = true, darkBackdrop = false
            )
            FilmFrameStyle.NONE -> src
            FilmFrameStyle.GALLERY_EXIF -> renderGalleryExif(src, meta)
            FilmFrameStyle.POLAROID_600 -> renderScannedOverlay(
                context, src, "polaroid_600", meta, supportsChinCaption = true, darkBackdrop = false
            )
            FilmFrameStyle.INSTAX_MINI -> renderScannedOverlay(
                context, src, "instax_mini", meta, supportsChinCaption = true, darkBackdrop = false
            )
            FilmFrameStyle.FILM_35MM -> renderScannedOverlay(
                context, src, "film_35mm", meta, supportsChinCaption = false, darkBackdrop = true
            )
            FilmFrameStyle.SLIDE_MOUNT -> renderScannedOverlay(
                context, src, "slide_mount", meta, supportsChinCaption = true, darkBackdrop = true
            )
            FilmFrameStyle.POLAROID_BLACK -> renderProceduralInstant(src, meta, dark = true, wide = false)
            FilmFrameStyle.INSTAX_WIDE -> renderProceduralInstant(src, meta, dark = false, wide = true)
            FilmFrameStyle.FILM_120_6X6 -> renderFilm120(src, meta)
            FilmFrameStyle.DARKROOM_FILED -> renderDarkroomFiled(src, meta)
            FilmFrameStyle.BLUR_GLASS -> renderDiyFrame(
                context, src, meta.copy(
                    diyFrame = DiyFrameConfig(
                        backdrop = DiyFrameBackdrop.BLUR_PHOTO,
                        aspect = DiyFrameAspect.ORIGINAL,
                        paddingFraction = 0.085f,
                        bottomBoost = 0.08f,
                        cornerRadiusFraction = 0.025f,
                        showShadow = true
                    )
                )
            )
            FilmFrameStyle.DIY_CUSTOM -> renderDiyFrame(context, src, meta)
        }
    }

    private fun renderScannedOverlay(
        context: Context,
        src: Bitmap,
        assetName: String,
        meta: FrameMetadata,
        supportsChinCaption: Boolean,
        darkBackdrop: Boolean
    ): Bitmap {
        val asset = loadScannedAsset(context, assetName) ?: return renderGalleryExif(src, meta)

        val ovW = asset.overlay.width.toFloat()
        val ovH = asset.overlay.height.toFloat()
        val winFracW = (asset.right - asset.left).coerceAtLeast(0.2f)

        val targetWinW = (src.width.toFloat()).coerceAtMost(3200f)
        val scale = (targetWinW / (ovW * winFracW)).coerceIn(0.45f, 3.2f)
        var outW = (ovW * scale).roundToInt().coerceAtLeast(600)
        var outH = (ovH * scale).roundToInt().coerceAtLeast(600)
        val maxSide = maxOf(outW, outH)
        if (maxSide > 4200) {
            val down = 4200f / maxSide
            outW = (outW * down).roundToInt()
            outH = (outH * down).roundToInt()
        }

        val out = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        c.drawColor(if (darkBackdrop) Color.rgb(16, 15, 14) else Color.rgb(245, 242, 236))

        val dstRect = RectF(
            (asset.left * outW - 2f).coerceAtLeast(0f),
            (asset.top * outH - 2f).coerceAtLeast(0f),
            (asset.right * outW + 2f).coerceAtMost(outW.toFloat()),
            (asset.bottom * outH + 2f).coerceAtMost(outH.toFloat())
        )

        val srcRect = computePannedCropRect(
            srcW = src.width,
            srcH = src.height,
            dstW = dstRect.width(),
            dstH = dstRect.height(),
            offsetX = meta.cropOffsetX,
            offsetY = meta.cropOffsetY,
            zoom = meta.cropZoom
        )
        c.drawBitmap(src, srcRect, dstRect, Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))

        val fullRect = RectF(0f, 0f, outW.toFloat(), outH.toFloat())
        c.drawBitmap(asset.overlay, null, fullRect, Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))

        // Respect watermark toggle: when showWatermark == false, leave a 100% pure blank archival paper chin!
        if (supportsChinCaption && meta.showWatermark) {
            val chinTop = asset.bottom * outH
            val chinH = outH - chinTop
            if (chinH > 32f) {
                val caption = meta.customCaption.ifBlank {
                    when (assetName) {
                        "slide_mount" -> meta.cameraModel.ifBlank { meta.filmCode }
                        else -> buildString {
                            append(meta.filmName.ifBlank { meta.filmCode })
                            if (meta.dateText.isNotBlank()) {
                                append("  ·  ")
                                append(meta.dateText)
                            }
                        }
                    }
                }
                if (caption.isNotBlank()) {
                    val isSlide = assetName == "slide_mount"
                    val isAlbumen = assetName == "albumen_card"
                    val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = if (isSlide) Color.argb(175, 52, 48, 42) else Color.argb(185, 62, 57, 50)
                        textSize = (chinH * when {
                            isAlbumen -> 0.24f
                            isSlide -> 0.14f
                            else -> 0.16f
                        }).coerceIn(12f, 52f)
                        typeface = if (isSlide) Typeface.MONOSPACE else Typeface.create(Typeface.SERIF, Typeface.ITALIC)
                        textAlign = Paint.Align.CENTER
                        letterSpacing = 0.06f
                    }
                    val baseline = chinTop + chinH * if (isSlide) 0.54f else 0.56f
                    c.drawText(caption, outW / 2f, baseline, textPaint)
                }
            }
        }

        return out
    }

    private fun computePannedCropRect(
        srcW: Int,
        srcH: Int,
        dstW: Float,
        dstH: Float,
        offsetX: Float,
        offsetY: Float,
        zoom: Float
    ): Rect {
        val safeZoom = zoom.coerceIn(1f, 2.5f)
        val srcRatio = srcW.toFloat() / srcH.toFloat()
        val dstRatio = dstW / dstH

        val baseCropW: Float
        val baseCropH: Float
        if (srcRatio > dstRatio) {
            baseCropH = srcH.toFloat()
            baseCropW = (srcH * dstRatio).coerceAtMost(srcW.toFloat())
        } else {
            baseCropW = srcW.toFloat()
            baseCropH = (srcW / dstRatio).coerceAtMost(srcH.toFloat())
        }

        val cropW = (baseCropW / safeZoom).roundToInt().coerceIn(1, srcW)
        val cropH = (baseCropH / safeZoom).roundToInt().coerceIn(1, srcH)

        val maxShiftX = (srcW - cropW) / 2f
        val maxShiftY = (srcH - cropH) / 2f
        // Positive user drag moves image right -> shifts source crop window left
        val left = (maxShiftX - offsetX.coerceIn(-1f, 1f) * maxShiftX).roundToInt().coerceIn(0, srcW - cropW)
        val top = (maxShiftY - offsetY.coerceIn(-1f, 1f) * maxShiftY).roundToInt().coerceIn(0, srcH - cropH)

        return Rect(left, top, left + cropW, top + cropH)
    }

    private fun renderGalleryExif(src: Bitmap, meta: FrameMetadata): Bitmap {
        val w = src.width
        val h = src.height
        val shortSide = min(w, h).toFloat()
        val padSide = (shortSide * 0.055f).toInt().coerceAtLeast(16)
        val padTop = padSide
        val padBottom = if (meta.showWatermark) {
            (shortSide * 0.145f).toInt().coerceAtLeast(48)
        } else {
            padSide
        }

        val outW = w + padSide * 2
        val outH = h + padTop + padBottom
        val out = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)

        // Museum archival warm cotton mat
        c.drawColor(Color.rgb(248, 246, 242))

        val imgRect = RectF(
            padSide.toFloat(),
            padTop.toFloat(),
            (padSide + w).toFloat(),
            (padTop + h).toFloat()
        )
        val srcRect = computePannedCropRect(
            w, h, imgRect.width(), imgRect.height(),
            meta.cropOffsetX, meta.cropOffsetY, meta.cropZoom
        )
        c.drawBitmap(src, srcRect, imgRect, Paint(Paint.FILTER_BITMAP_FLAG))

        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = (shortSide * 0.0018f).coerceAtLeast(1f)
            color = Color.argb(42, 30, 28, 24)
        }
        c.drawRect(imgRect, borderPaint)

        if (meta.showWatermark) {
            val footerTop = padTop + h.toFloat()
            val centerY = footerTop + padBottom * 0.52f
            val titleSize = (padBottom * 0.22f).coerceIn(12f, 64f)
            val subSize = (padBottom * 0.165f).coerceIn(10f, 48f)

            val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(26, 25, 23)
                textSize = titleSize
                typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD)
                letterSpacing = 0.05f
            }
            val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(112, 108, 100)
                textSize = subSize
                typeface = Typeface.MONOSPACE
                letterSpacing = 0.04f
            }

            val leftTitle = meta.customCaption.ifBlank {
                meta.cameraModel.ifBlank { "CCD-Film" }
            }
            c.drawText(leftTitle, padSide.toFloat(), centerY - subSize * 0.15f, titlePaint)

            val leftSub = meta.filmName.ifBlank { meta.filmCode }
            c.drawText(leftSub.uppercase(), padSide.toFloat(), centerY + subSize * 1.15f, subPaint)

            val rightPaint = Paint(subPaint).apply { textAlign = Paint.Align.RIGHT }
            val rightTop = meta.exifSummary.ifBlank { meta.filmCode }
            c.drawText(rightTop, (outW - padSide).toFloat(), centerY - subSize * 0.15f, rightPaint)

            if (meta.dateText.isNotBlank()) {
                val datePaint = Paint(rightPaint).apply { color = Color.rgb(154, 148, 138) }
                c.drawText(meta.dateText, (outW - padSide).toFloat(), centerY + subSize * 1.15f, datePaint)
            }
        }

        return out
    }

    private fun sampleDominantTint(src: Bitmap): Int {
        var rSum = 0L; var gSum = 0L; var bSum = 0L; var n = 0L
        val stepX = (src.width / 24).coerceAtLeast(1)
        val stepY = (src.height / 24).coerceAtLeast(1)
        var y = 0
        while (y < src.height) {
            var x = 0
            while (x < src.width) {
                val px = src.getPixel(x, y)
                rSum += Color.red(px); gSum += Color.green(px); bSum += Color.blue(px); n++
                x += stepX
            }
            y += stepY
        }
        if (n == 0L) return Color.rgb(242, 238, 230)
        // Soft desaturated pastel tint derived from photo dominant hue
        val r = ((rSum / n) * 0.24f + 240f * 0.76f).roundToInt().coerceIn(0, 255)
        val g = ((gSum / n) * 0.24f + 238f * 0.76f).roundToInt().coerceIn(0, 255)
        val b = ((bSum / n) * 0.24f + 232f * 0.76f).roundToInt().coerceIn(0, 255)
        return Color.rgb(r, g, b)
    }

    private fun createBlurredBackdrop(src: Bitmap, outW: Int, outH: Int): Bitmap {
        val smallW = 48
        val smallH = (48f * outH / outW.coerceAtLeast(1)).roundToInt().coerceIn(24, 96)
        val tiny = Bitmap.createScaledBitmap(src, smallW, smallH, true)
        val soft = Bitmap.createScaledBitmap(tiny, (smallW / 2).coerceAtLeast(12), (smallH / 2).coerceAtLeast(12), true)
        tiny.recycle()
        val full = Bitmap.createScaledBitmap(soft, outW, outH, true)
        soft.recycle()
        return full
    }

    private fun renderProceduralInstant(src: Bitmap, meta: FrameMetadata, dark: Boolean, wide: Boolean): Bitmap {
        val winW = src.width.coerceIn(720, 2600)
        val winH = if (wide) (winW * 0.625f).roundToInt() else winW
        val sidePad = (winW * 0.085f).roundToInt().coerceAtLeast(24)
        val topPad = sidePad
        val bottomPad = (winH * if (wide) 0.26f else 0.29f).roundToInt().coerceAtLeast(64)
        val outW = winW + sidePad * 2
        val outH = winH + topPad + bottomPad

        val out = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        c.drawColor(if (dark) Color.rgb(22, 21, 20) else Color.rgb(246, 243, 236))

        val dstRect = RectF(sidePad.toFloat(), topPad.toFloat(), (sidePad + winW).toFloat(), (topPad + winH).toFloat())
        val srcRect = computePannedCropRect(src.width, src.height, dstRect.width(), dstRect.height(), meta.cropOffsetX, meta.cropOffsetY, meta.cropZoom)
        c.drawBitmap(src, srcRect, dstRect, Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))

        val insetPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = (outW * 0.002f).coerceAtLeast(1.5f)
            color = if (dark) Color.argb(65, 255, 255, 255) else Color.argb(48, 40, 35, 28)
        }
        c.drawRect(dstRect, insetPaint)

        if (meta.showWatermark) {
            val caption = meta.customCaption.ifBlank {
                listOf(meta.filmName.ifBlank { meta.filmCode }, meta.dateText).filter { it.isNotBlank() }.joinToString("  ·  ")
            }
            if (caption.isNotBlank()) {
                val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = if (dark) Color.argb(215, 224, 212, 188) else Color.argb(185, 62, 57, 50)
                    textSize = (bottomPad * 0.19f).coerceIn(14f, 52f)
                    typeface = Typeface.create(Typeface.SERIF, Typeface.ITALIC)
                    textAlign = Paint.Align.CENTER
                    letterSpacing = 0.05f
                }
                c.drawText(caption, outW / 2f, topPad + winH + bottomPad * 0.56f, tp)
            }
        }
        return out
    }

    private fun renderFilm120(src: Bitmap, meta: FrameMetadata): Bitmap {
        val winSide = src.width.coerceIn(720, 2600)
        val padSide = (winSide * 0.08f).roundToInt().coerceAtLeast(24)
        val padVert = (winSide * 0.135f).roundToInt().coerceAtLeast(48)
        val outW = winSide + padSide * 2
        val outH = winSide + padVert * 2
        val out = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        c.drawColor(Color.rgb(12, 12, 11))

        val dstRect = RectF(padSide.toFloat(), padVert.toFloat(), (padSide + winSide).toFloat(), (padVert + winSide).toFloat())
        val srcRect = computePannedCropRect(src.width, src.height, dstRect.width(), dstRect.height(), meta.cropOffsetX, meta.cropOffsetY, meta.cropZoom)
        c.drawBitmap(src, srcRect, dstRect, Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))

        // Classic Hasselblad A12 dual left V-notches
        val notchPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(12, 12, 11) }
        val ns = (winSide * 0.012f).coerceAtLeast(4f)
        for (ny in listOf(padVert + winSide * 0.24f, padVert + winSide * 0.76f)) {
            val path = android.graphics.Path().apply {
                moveTo(padSide.toFloat(), ny - ns)
                lineTo(padSide + ns * 1.15f, ny)
                lineTo(padSide.toFloat(), ny + ns)
                close()
            }
            c.drawPath(path, notchPaint)
        }

        // Amber-gold 120 film rebate markings along top & bottom edges
        val rebatePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(215, 232, 168, 66)
            textSize = (padVert * 0.24f).coerceIn(12f, 36f)
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            letterSpacing = 0.12f
        }
        val stockCode = meta.filmCode.ifBlank { "PORTRA 400" }.uppercase()
        c.drawText("120   $stockCode   SAFETY FILM", padSide.toFloat(), padVert * 0.60f, rebatePaint)
        rebatePaint.textAlign = Paint.Align.RIGHT
        c.drawText("▶  6  6A", (outW - padSide).toFloat(), padVert * 0.60f, rebatePaint)

        rebatePaint.textAlign = Paint.Align.LEFT
        val bottomText = meta.customCaption.ifBlank {
            listOf(meta.cameraModel.ifBlank { "6×6 MEDIUM FORMAT" }, meta.dateText).filter { it.isNotBlank() }.joinToString("  ·  ")
        }
        c.drawText(bottomText.uppercase(), padSide.toFloat(), padVert + winSide + padVert * 0.62f, rebatePaint)
        return out
    }

    private fun renderDarkroomFiled(src: Bitmap, meta: FrameMetadata): Bitmap {
        val w = src.width
        val h = src.height
        val shortSide = min(w, h).toFloat()
        val blackBorder = (shortSide * 0.036f).roundToInt().coerceAtLeast(12)
        val paperMat = (shortSide * 0.055f).roundToInt().coerceAtLeast(20)
        val outW = w + (blackBorder + paperMat) * 2
        val outH = h + (blackBorder + paperMat) * 2
        val out = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        c.drawColor(Color.rgb(245, 242, 234))

        val blackRect = RectF(paperMat.toFloat(), paperMat.toFloat(), (outW - paperMat).toFloat(), (outH - paperMat).toFloat())
        val blackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(15, 14, 13) }
        c.drawRect(blackRect, blackPaint)

        // Subtle organic rough filed-carrier edge jitter
        val rng = Random(w * 31 + h * 17)
        val jagMax = (blackBorder * 0.18f).coerceAtLeast(2f)
        val step = (shortSide * 0.014f).coerceAtLeast(6f)
        var x = blackRect.left
        while (x < blackRect.right) {
            c.drawRect(x, blackRect.top - rng.nextFloat() * jagMax, x + step, blackRect.top + jagMax, blackPaint)
            c.drawRect(x, blackRect.bottom - jagMax, x + step, blackRect.bottom + rng.nextFloat() * jagMax, blackPaint)
            x += step
        }
        var y = blackRect.top
        while (y < blackRect.bottom) {
            c.drawRect(blackRect.left - rng.nextFloat() * jagMax, y, blackRect.left + jagMax, y + step, blackPaint)
            c.drawRect(blackRect.right - jagMax, y, blackRect.right + rng.nextFloat() * jagMax, y + step, blackPaint)
            y += step
        }

        val imgRect = RectF(
            (paperMat + blackBorder).toFloat(),
            (paperMat + blackBorder).toFloat(),
            (outW - paperMat - blackBorder).toFloat(),
            (outH - paperMat - blackBorder).toFloat()
        )
        val srcRect = computePannedCropRect(w, h, imgRect.width(), imgRect.height(), meta.cropOffsetX, meta.cropOffsetY, meta.cropZoom)
        c.drawBitmap(src, srcRect, imgRect, Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))
        return out
    }

    private fun detectTransparentWindow(overlay: Bitmap): FloatArray {
        val w = overlay.width
        val h = overlay.height
        val step = (min(w, h) / 160).coerceAtLeast(1)
        var minX = w; var minY = h; var maxX = 0; var maxY = 0
        var found = false
        var y = 0
        while (y < h) {
            var x = 0
            while (x < w) {
                if (Color.alpha(overlay.getPixel(x, y)) < 32) {
                    if (x < minX) minX = x
                    if (y < minY) minY = y
                    if (x > maxX) maxX = x
                    if (y > maxY) maxY = y
                    found = true
                }
                x += step
            }
            y += step
        }
        return if (found && maxX > minX + w / 10 && maxY > minY + h / 10) {
            floatArrayOf(minX.toFloat() / w, minY.toFloat() / h, maxX.toFloat() / w, maxY.toFloat() / h)
        } else {
            floatArrayOf(0.08f, 0.08f, 0.92f, 0.82f)
        }
    }

    private fun decodeBoundedOverlay(file: File, maxSide: Int = 3600): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / sample > maxSide) sample *= 2
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        return runCatching { BitmapFactory.decodeFile(file.absolutePath, opts) }.getOrNull()
    }

    private fun renderDiyFrame(context: Context, src: Bitmap, meta: FrameMetadata): Bitmap {
        val cfg = meta.diyFrame
        // Custom user-imported transparent PNG frame mode (containment-checked + bounded decode + try/finally recycle)
        val safeFile = AtomicFileIo.safeCustomPngFile(context.filesDir, cfg.customPngPath)
        if (safeFile != null) {
            val ov = decodeBoundedOverlay(safeFile)
            if (ov != null) {
                try {
                    val win = detectTransparentWindow(ov)
                    val winFracW = (win[2] - win[0]).coerceAtLeast(0.2f)
                    val targetWinW = src.width.toFloat().coerceAtMost(3200f)
                    val scale = (targetWinW / (ov.width * winFracW)).coerceIn(0.45f, 3.2f)
                    var outW = (ov.width * scale).roundToInt().coerceAtLeast(600)
                    var outH = (ov.height * scale).roundToInt().coerceAtLeast(600)
                    val maxSide = maxOf(outW, outH)
                    if (maxSide > 4200) {
                        val down = 4200f / maxSide
                        outW = (outW * down).roundToInt()
                        outH = (outH * down).roundToInt()
                    }
                    val out = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
                    val c = Canvas(out)
                    c.drawColor(Color.rgb(245, 242, 236))
                    val dstRect = RectF(win[0] * outW - 2f, win[1] * outH - 2f, win[2] * outW + 2f, win[3] * outH + 2f)
                    val srcRect = computePannedCropRect(src.width, src.height, dstRect.width(), dstRect.height(), meta.cropOffsetX, meta.cropOffsetY, meta.cropZoom)
                    c.drawBitmap(src, srcRect, dstRect, Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))
                    c.drawBitmap(ov, null, RectF(0f, 0f, outW.toFloat(), outH.toFloat()), Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))
                    return out
                } finally {
                    ov.recycle()
                }
            }
        }

        val w = src.width
        val h = src.height
        val shortSide = min(w, h).toFloat()
        val pad = (shortSide * cfg.paddingFraction.coerceIn(0.02f, 0.18f)).roundToInt().coerceAtLeast(16)
        val extraBottom = if (meta.showWatermark) (shortSide * cfg.bottomBoost.coerceIn(0f, 0.22f)).roundToInt() else 0

        var outW = w + pad * 2
        var outH = h + pad * 2 + extraBottom
        if (cfg.aspect.ratio > 0f) {
            val targetRatio = cfg.aspect.ratio
            val curRatio = outW.toFloat() / outH.toFloat()
            if (curRatio > targetRatio) {
                outH = (outW / targetRatio).roundToInt()
            } else {
                outW = (outH * targetRatio).roundToInt()
            }
        }

        val out = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        val darkText: Boolean
        when (cfg.backdrop) {
            DiyFrameBackdrop.WARM_PAPER -> { c.drawColor(Color.rgb(248, 245, 238)); darkText = true }
            DiyFrameBackdrop.PURE_WHITE -> { c.drawColor(Color.WHITE); darkText = true }
            DiyFrameBackdrop.CHARCOAL -> { c.drawColor(Color.rgb(20, 19, 18)); darkText = false }
            DiyFrameBackdrop.DOMINANT_TINT -> { c.drawColor(sampleDominantTint(src)); darkText = true }
            DiyFrameBackdrop.BLUR_PHOTO -> {
                val bg = createBlurredBackdrop(src, outW, outH)
                c.drawBitmap(bg, 0f, 0f, Paint(Paint.FILTER_BITMAP_FLAG))
                bg.recycle()
                c.drawColor(Color.argb(90, 10, 10, 10))
                darkText = false
            }
        }

        val availW = (outW - pad * 2).coerceAtLeast(100)
        val availH = (outH - pad * 2 - extraBottom).coerceAtLeast(100)
        val fitScale = min(availW.toFloat() / w, availH.toFloat() / h)
        val drawW = w * fitScale
        val drawH = h * fitScale
        val left = (outW - drawW) / 2f
        val top = pad + (availH - drawH) / 2f
        val imgRect = RectF(left, top, left + drawW, top + drawH)
        val radius = min(drawW, drawH) * cfg.cornerRadiusFraction.coerceIn(0f, 0.08f)

        if (cfg.showShadow) {
            val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(if (darkText) 36 else 95, 0, 0, 0)
            }
            val off = (shortSide * 0.012f).coerceIn(4f, 22f)
            c.drawRoundRect(RectF(imgRect.left + off * 0.4f, imgRect.top + off, imgRect.right + off * 0.4f, imgRect.bottom + off), radius, radius, shadowPaint)
        }

        val srcRect = computePannedCropRect(w, h, imgRect.width(), imgRect.height(), meta.cropOffsetX, meta.cropOffsetY, meta.cropZoom)
        c.save()
        if (radius > 0.5f) {
            val clipPath = android.graphics.Path().apply { addRoundRect(imgRect, radius, radius, android.graphics.Path.Direction.CW) }
            c.clipPath(clipPath)
        }
        c.drawBitmap(src, srcRect, imgRect, Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))
        c.restore()

        if (meta.showWatermark) {
            val footerTop = imgRect.bottom
            val footerH = (outH - footerTop).coerceAtLeast(36f)
            val centerY = footerTop + footerH * 0.54f
            val titleSize = (footerH * 0.23f).coerceIn(13f, 56f)
            val subSize = (footerH * 0.16f).coerceIn(10f, 38f)

            val primaryColor = if (darkText) Color.rgb(28, 27, 25) else Color.rgb(242, 239, 233)
            val secondaryColor = if (darkText) Color.rgb(115, 110, 102) else Color.argb(200, 210, 205, 196)

            val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = primaryColor; textSize = titleSize
                typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD); letterSpacing = 0.04f
            }
            val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = secondaryColor; textSize = subSize; typeface = Typeface.MONOSPACE
            }

            val leftTitle = meta.customCaption.ifBlank {
                if (cfg.showCamera) meta.cameraModel.ifBlank { "CCD-Film" } else ""
            }
            val leftSub = if (cfg.showFilm) meta.filmName.ifBlank { meta.filmCode }.uppercase() else ""
            val rightTop = if (cfg.showExif) meta.exifSummary else ""
            val rightSub = if (cfg.showDate) meta.dateText else ""

            if (leftTitle.isNotBlank()) c.drawText(leftTitle, imgRect.left, centerY - subSize * 0.12f, titlePaint)
            if (leftSub.isNotBlank()) c.drawText(leftSub, imgRect.left, centerY + subSize * 1.18f, subPaint)

            val rightPaint = Paint(subPaint).apply { textAlign = Paint.Align.RIGHT }
            if (rightTop.isNotBlank()) c.drawText(rightTop, imgRect.right, centerY - subSize * 0.12f, rightPaint)
            if (rightSub.isNotBlank()) c.drawText(rightSub, imgRect.right, centerY + subSize * 1.18f, rightPaint)
        }
        return out
    }
}
