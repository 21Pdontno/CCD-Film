package com.lx3.mfilm.export

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.lx3.mfilm.ai.QrCodeMatrix
import com.lx3.mfilm.model.FilmStock
import com.lx3.mfilm.settings.FilmRecipe
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.roundToInt

data class ContactSheetItem(val bitmap: Bitmap, val label: String, val rating: Int = 0)

/**
 * Android counterpart of DarkroomPrintLab: contact sheets, exposure/film test strips,
 * and ZXing QR recipe share cards saved losslessly as PNG to Pictures/CCD-Film.
 */
object DarkroomPrintLab {

    private fun savePngToGallery(context: Context, bmp: Bitmap, fileName: String): Result<Uri> = runCatching {
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
            put(MediaStore.Images.Media.MIME_TYPE, "image/png")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/CCD-Film")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
        }
        val resolver = context.contentResolver
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            ?: throw IllegalStateException("无法创建相册文件")
        try {
            resolver.openOutputStream(uri)?.use { out ->
                if (!bmp.compress(Bitmap.CompressFormat.PNG, 100, out)) {
                    throw IllegalStateException("PNG 编码失败")
                }
            } ?: throw IllegalStateException("无法写入输出流")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                values.clear()
                values.put(MediaStore.Images.Media.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
            }
            uri
        } catch (t: Throwable) {
            runCatching { resolver.delete(uri, null, null) }
            throw t
        }
    }

    private fun drawCover(canvas: Canvas, src: Bitmap, dst: RectF, paint: Paint) {
        val sr = src.width.toFloat() / src.height.coerceAtLeast(1)
        val dr = dst.width() / dst.height().coerceAtLeast(1f)
        val sRect = if (sr > dr) {
            val sw = (src.height * dr).roundToInt().coerceIn(1, src.width)
            val sx = (src.width - sw) / 2
            Rect(sx, 0, sx + sw, src.height)
        } else {
            val sh = (src.width / dr).roundToInt().coerceIn(1, src.height)
            val sy = (src.height - sh) / 2
            Rect(0, sy, src.width, sy + sh)
        }
        canvas.drawBitmap(src, sRect, dst, paint)
    }

    private fun drawSprockets(canvas: Canvas, w: Int, y: Float, h: Float) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(46, 238, 232, 220) }
        var x = 22f
        while (x + 22f < w - 16f) {
            canvas.drawRoundRect(RectF(x, y, x + 22f, y + h), 4f, 4f, p)
            x += 46f
        }
    }

    fun exportContactSheet(
        context: Context,
        items: List<ContactSheetItem>,
        title: String,
        subtitle: String
    ): Result<Uri> {
        if (items.isEmpty()) return Result.failure(IllegalArgumentException("至少需要 1 张照片"))
        val capped = items.take(36)
        val cols = when {
            capped.size <= 4 -> 2
            capped.size <= 9 -> 3
            capped.size <= 16 -> 4
            else -> 6
        }
        val rows = ceil(capped.size / cols.toDouble()).toInt()
        val cellW = 320
        val cellH = 230
        val padX = 40
        val gapX = 16
        val gapY = 38
        val headerH = 114
        val footerH = 62
        val outW = padX * 2 + cols * cellW + (cols - 1) * gapX
        val outH = headerH + rows * cellH + (rows - 1) * gapY + footerH

        val out = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        return try {
            val c = Canvas(out)
            c.drawColor(Color.rgb(14, 13, 12))
            drawSprockets(c, outW, 14f, 12f)
            drawSprockets(c, outW, outH - 26f, 12f)
            val titleP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(246, 241, 231); textSize = 30f; typeface = Typeface.SERIF
            }
            val subP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(168, 160, 148); textSize = 14f; typeface = Typeface.MONOSPACE
            }
            val amberP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(230, 173, 74); textSize = 13f; typeface = Typeface.MONOSPACE
            }
            val bmpP = Paint(Paint.FILTER_BITMAP_FLAG)
            c.drawText(title, padX.toFloat(), 66f, titleP)
            c.drawText(subtitle, padX.toFloat(), 92f, subP)
            for ((idx, item) in capped.withIndex()) {
                val x = padX + (idx % cols) * (cellW + gapX)
                val y = headerH + (idx / cols) * (cellH + gapY)
                drawCover(c, item.bitmap, RectF(x.toFloat(), y.toFloat(), (x + cellW).toFloat(), (y + cellH).toFloat()), bmpP)
                c.drawText(String.format(Locale.US, "▶ %02dA", idx + 1), x.toFloat(), (y + cellH + 18).toFloat(), amberP)
                val meta = if (item.rating > 0) "${item.label} ★${item.rating}" else item.label
                subP.textAlign = Paint.Align.RIGHT
                c.drawText(meta, (x + cellW).toFloat(), (y + cellH + 18).toFloat(), subP)
                subP.textAlign = Paint.Align.LEFT
            }
            val stamp = SimpleDateFormat("MMdd_HHmmss", Locale.US).format(Date())
            savePngToGallery(context, out, "CCD_ContactSheet_$stamp.png")
        } finally {
            out.recycle()
        }
    }

    fun exportTestStrip(
        context: Context,
        strips: List<Pair<String, Bitmap>>,
        title: String,
        subtitle: String
    ): Result<Uri> {
        if (strips.isEmpty()) return Result.failure(IllegalArgumentException("至少需要 1 个样段"))
        val capped = strips.take(12)
        val tileW = 280
        val tileH = 370
        val pad = 34
        val gap = 10
        val headerH = 100
        val footerH = 62
        val outW = pad * 2 + capped.size * tileW + (capped.size - 1) * gap
        val outH = headerH + tileH + footerH
        val out = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        return try {
            val c = Canvas(out)
            c.drawColor(Color.rgb(13, 12, 11))
            drawSprockets(c, outW, 12f, 10f)
            drawSprockets(c, outW, outH - 22f, 10f)
            val titleP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(246, 241, 231); textSize = 26f; typeface = Typeface.SERIF
            }
            val subP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(168, 160, 148); textSize = 13f; typeface = Typeface.MONOSPACE
            }
            val amberP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(230, 173, 74); textSize = 14f; typeface = Typeface.MONOSPACE; textAlign = Paint.Align.CENTER
            }
            val bmpP = Paint(Paint.FILTER_BITMAP_FLAG)
            c.drawText(title, pad.toFloat(), 58f, titleP)
            c.drawText(subtitle, pad.toFloat(), 82f, subP)
            for ((idx, pair) in capped.withIndex()) {
                val x = pad + idx * (tileW + gap)
                drawCover(c, pair.second, RectF(x.toFloat(), headerH.toFloat(), (x + tileW).toFloat(), (headerH + tileH).toFloat()), bmpP)
                c.drawText(pair.first, x + tileW / 2f, (headerH + tileH + 26).toFloat(), amberP)
            }
            val stamp = SimpleDateFormat("MMdd_HHmmss", Locale.US).format(Date())
            savePngToGallery(context, out, "CCD_TestStrip_$stamp.png")
        } finally {
            out.recycle()
        }
    }

    fun exportRecipeCard(
        context: Context,
        recipe: FilmRecipe,
        shareCode: String,
        beforeBmp: Bitmap?,
        afterBmp: Bitmap?,
        filmStocks: List<FilmStock>
    ): Result<Uri> {
        val outW = 1080
        val outH = 1320
        val pad = 56f
        val out = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        return try {
            val c = Canvas(out)
            c.drawColor(Color.rgb(17, 16, 15))
            val bmpP = Paint(Paint.FILTER_BITMAP_FLAG)
            val redP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(214, 66, 52) }
            c.drawCircle(pad + 7f, 59f, 7f, redP)
            val monoP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(242, 238, 228); textSize = 18f; typeface = Typeface.MONOSPACE }
            c.drawText("CCD-FILM · RECIPE CARD", pad + 24f, 65f, monoP)
            val titleP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(248, 244, 236); textSize = 44f; typeface = Typeface.SERIF }
            c.drawText(recipe.name, pad, 126f, titleP)
            val stock = filmStocks.firstOrNull { it.index == recipe.settings.filmIndex }
            val amberP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(224, 172, 82); textSize = 18f; typeface = Typeface.MONOSPACE }
            c.drawText("${recipe.filmName ?: stock?.displayName ?: "Custom LUT"}  ·  ${recipe.settings.printPaper.label}", pad, 162f, amberP)

            if (beforeBmp != null && afterBmp != null) {
                val half = (outW - pad * 2f - 16f) / 2f
                drawCover(c, beforeBmp, RectF(pad, 196f, pad + half, 736f), bmpP)
                drawCover(c, afterBmp, RectF(pad + half + 16f, 196f, outW - pad, 736f), bmpP)
            } else if (afterBmp != null) {
                drawCover(c, afterBmp, RectF(pad, 196f, outW - pad, 736f), bmpP)
            }

            val s = recipe.settings; val a = s.adjustments
            val params = listOf(
                "曝光 EV" to String.format(Locale.US, "%+.2f", s.exposureEv),
                "高光 / 阴影" to "${(a.highlights * 100).roundToInt()} / ${(a.shadows * 100).roundToInt()}",
                "对比 / 清晰度" to "${(a.contrast * 100).roundToInt()} / ${(a.clarity * 100).roundToInt()}",
                "色温 / 色调" to "${(s.warmth * 100).roundToInt()} / ${(s.tint * 100).roundToInt()}",
                "褪色 / 饱和" to "${(a.fade * 100).roundToInt()} / ${(a.saturation * 100).roundToInt()}",
                "颗粒 / 红晕" to "${(s.grainScale * 100).roundToInt()}% / ${(s.halationScale * 100).roundToInt()}%"
            )
            var py = 820f
            val lblP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(156, 148, 136); textSize = 20f; typeface = Typeface.MONOSPACE }
            for ((k, v) in params) {
                c.drawText(k, pad, py, lblP)
                c.drawText(v, pad + 210f, py, monoP)
                py += 54f
            }

            val qrBox = 340
            val qrX = outW - pad - qrBox
            val qrY = 776f
            val qr = QrCodeMatrix.encode(shareCode, quietZone = 4)
            val cell = (qrBox / qr.size).coerceAtLeast(2)
            val drawSize = cell * qr.size
            val offX = qrX + (qrBox - drawSize) / 2f
            val offY = qrY + (qrBox - drawSize) / 2f
            val whiteP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
            c.drawRoundRect(RectF(qrX - 10f, qrY - 10f, qrX + qrBox + 10f, qrY + qrBox + 10f), 14f, 14f, whiteP)
            val blackP = Paint().apply { color = Color.BLACK }
            for (my in 0 until qr.size) {
                for (mx in 0 until qr.size) {
                    if (qr.modules[my * qr.size + mx]) {
                        c.drawRect(offX + mx * cell, offY + my * cell, offX + (mx + 1) * cell, offY + (my + 1) * cell, blackP)
                    }
                }
            }
            lblP.textSize = 15f; lblP.textAlign = Paint.Align.CENTER
            c.drawText("扫码或粘贴 CCDFILM2: 导入", qrX + qrBox / 2f, qrY + qrBox + 38f, lblP)
            val safe = recipe.name.replace(Regex("[^A-Za-z0-9_\\-]"), "_").take(24).ifBlank { "recipe" }
            savePngToGallery(context, out, "CCD_Recipe_${safe}.png")
        } finally {
            out.recycle()
        }
    }

    /**
     * Editorial Polaroid 2x2 / 3x3 scrapbook collage board (warm cotton paper or deep burgundy linen)
     * ready to post on Xiaohongshu / Moments.
     */
    fun exportPolaroidCollage(
        context: Context,
        items: List<ContactSheetItem>,
        title: String,
        burgundyBackdrop: Boolean = false
    ): Result<Uri> {
        if (items.isEmpty()) return Result.failure(IllegalArgumentException("至少需要 1 张照片"))
        val capped = items.take(9)
        val cols = if (capped.size <= 4) 2 else 3
        val rows = ceil(capped.size / cols.toDouble()).toInt()
        val cardW = 420
        val cardH = 510
        val imgPad = 24
        val imgW = cardW - imgPad * 2
        val imgH = 380
        val outerPad = 64
        val gap = 34
        val headerH = 128
        val footerH = 74
        val outW = outerPad * 2 + cols * cardW + (cols - 1) * gap
        val outH = headerH + rows * cardH + (rows - 1) * gap + footerH

        val out = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        return try {
            val c = Canvas(out)
            c.drawColor(if (burgundyBackdrop) Color.rgb(66, 20, 24) else Color.rgb(245, 239, 228))
            val inkMain = if (burgundyBackdrop) Color.rgb(247, 241, 229) else Color.rgb(30, 25, 22)
            val inkSub = if (burgundyBackdrop) Color.rgb(233, 185, 123) else Color.rgb(182, 58, 50)

            val titleP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = inkMain; textSize = 38f; typeface = Typeface.SERIF }
            val metaP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = inkSub; textSize = 15f; typeface = Typeface.MONOSPACE }
            val shadowP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(if (burgundyBackdrop) 110 else 36, 18, 12, 8) }
            val paperP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(252, 250, 244) }
            val tapeP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(215, 235, 221, 191) }
            val capP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(42, 36, 32); textSize = 20f; typeface = Typeface.SERIF }
            val tagP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(182, 58, 50); textSize = 13f; typeface = Typeface.MONOSPACE; textAlign = Paint.Align.RIGHT }
            val bmpP = Paint(Paint.FILTER_BITMAP_FLAG)

            c.drawText(title, outerPad.toFloat(), 74f, titleP)
            val stamp = SimpleDateFormat("yyyy.MM.dd", Locale.US).format(Date())
            c.drawText("CCD-FILM POLAROID COLLAGE · ${capped.size} PRINTS · $stamp", outerPad.toFloat(), 104f, metaP)

            val tilts = floatArrayOf(-1.6f, 1.4f, -1.1f, 1.5f, -0.8f, 1.3f, -1.4f, 0.9f, -1.2f)
            for ((idx, item) in capped.withIndex()) {
                val col = idx % cols
                val row = idx / cols
                val x = outerPad + col * (cardW + gap)
                val y = headerH + row * (cardH + gap)
                c.save()
                c.rotate(tilts[idx % tilts.size], x + cardW / 2f, y + cardH / 2f)
                c.drawRoundRect(RectF(x + 8f, y + 12f, x + cardW + 8f, y + cardH + 12f), 6f, 6f, shadowP)
                c.drawRoundRect(RectF(x.toFloat(), y.toFloat(), (x + cardW).toFloat(), (y + cardH).toFloat()), 5f, 5f, paperP)
                drawCover(c, item.bitmap, RectF((x + imgPad).toFloat(), (y + imgPad).toFloat(), (x + imgPad + imgW).toFloat(), (y + imgPad + imgH).toFloat()), bmpP)
                // Washi tape accent on top edge
                c.drawRect(RectF(x + cardW / 2f - 42f, y - 10f, x + cardW / 2f + 42f, y + 14f), tapeP)
                c.drawText(item.label.take(16), (x + imgPad).toFloat(), (y + imgPad + imgH + 46).toFloat(), capP)
                val starStr = if (item.rating > 0) "★".repeat(item.rating) else String.format(Locale.US, "%02dA", idx + 1)
                c.drawText(starStr, (x + cardW - imgPad).toFloat(), (y + imgPad + imgH + 46).toFloat(), tagP)
                c.restore()
            }

            metaP.textAlign = Paint.Align.CENTER
            c.drawText("CCD-FILM · OFFLINE ANALOG DARKROOM", outW / 2f, (outH - 26).toFloat(), metaP)
            val fileStamp = SimpleDateFormat("MMdd_HHmmss", Locale.US).format(Date())
            savePngToGallery(context, out, "CCD_PolaroidCollage_$fileStamp.png")
        } finally {
            out.recycle()
        }
    }
}
