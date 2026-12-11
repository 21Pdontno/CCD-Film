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
import com.lx3.mfilm.model.FilmFrameStyle
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.min
import kotlin.math.roundToInt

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
    val cropZoom: Float = 1f     // 1f..2.5f zoom inside aperture
)

private data class ScannedFrameAsset(
    val overlay: Bitmap,
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float
)

object FrameRenderer {

    private val assetCache = ConcurrentHashMap<String, ScannedFrameAsset>()
    @Volatile
    private var metaJson: JSONObject? = null

    private fun loadMeta(context: Context): JSONObject? {
        metaJson?.let { return it }
        return runCatching {
            val text = context.assets.open("frames/frames_meta.json").bufferedReader().use { it.readText() }
            JSONObject(text).also { metaJson = it }
        }.getOrNull()
    }

    private fun loadScannedAsset(context: Context, assetName: String): ScannedFrameAsset? {
        assetCache[assetName]?.let { return it }
        val meta = loadMeta(context)?.optJSONObject(assetName) ?: return null
        val bmp = runCatching {
            context.assets.open("frames/" + meta.optString("file", "$assetName.webp")).use { BitmapFactory.decodeStream(it) }
        }.getOrNull() ?: return null

        val asset = ScannedFrameAsset(
            overlay = bmp,
            left = meta.optDouble("left", 0.08).toFloat(),
            top = meta.optDouble("top", 0.08).toFloat(),
            right = meta.optDouble("right", 0.92).toFloat(),
            bottom = meta.optDouble("bottom", 0.80).toFloat()
        )
        assetCache[assetName] = asset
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
            FilmFrameStyle.ALBUMEN_CARD -> renderScannedOverlay(context,src,"albumen_card",meta,false,false)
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
                    val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = if (isSlide) Color.argb(175, 52, 48, 42) else Color.argb(185, 62, 57, 50)
                        textSize = (chinH * if (isSlide) 0.14f else 0.16f).coerceIn(12f, 52f)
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
}
