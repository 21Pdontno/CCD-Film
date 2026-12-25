package com.lx3.mfilm.export

import com.lx3.mfilm.ai.QrCodeMatrix
import com.lx3.mfilm.model.DevelopSettings
import com.lx3.mfilm.model.FilmStock
import com.lx3.mfilm.platform.Bitmap
import com.lx3.mfilm.settings.FilmRecipe
import java.awt.Color
import java.awt.Font
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.roundToInt

data class ContactSheetItem(val bitmap: Bitmap, val label: String, val rating: Int = 0)

/**
 * Generates darkroom contact sheets, exposure/film test strips, and ZXing QR recipe share cards
 * on Desktop using standard JDK Graphics2D + lossless PNG export (zero hand-rolled codecs).
 */
object DarkroomPrintLab {

    private fun drawSprocketRow(g: java.awt.Graphics2D, width: Int, y: Int, height: Int) {
        g.color = Color(238, 232, 220, 42)
        val holeW = 22
        val gap = 46
        var x = 22
        while (x + holeW < width - 16) {
            g.fillRoundRect(x, y, holeW, height, 4, 4)
            x += gap
        }
    }

    private fun drawCoverCrop(g: java.awt.Graphics2D, img: BufferedImage, x: Int, y: Int, w: Int, h: Int) {
        val sr = img.width.toDouble() / img.height.coerceAtLeast(1)
        val dr = w.toDouble() / h.coerceAtLeast(1)
        val sx: Int; val sy: Int; val sw: Int; val sh: Int
        if (sr > dr) {
            sh = img.height
            sw = (sh * dr).roundToInt().coerceIn(1, img.width)
            sx = (img.width - sw) / 2; sy = 0
        } else {
            sw = img.width
            sh = (sw / dr).roundToInt().coerceIn(1, img.height)
            sx = 0; sy = (img.height - sh) / 2
        }
        g.drawImage(img, x, y, x + w, y + h, sx, sy, sx + sw, sy + sh, null)
    }

    fun renderContactSheet(
        items: List<ContactSheetItem>,
        title: String,
        subtitle: String,
        dst: File
    ): File {
        require(items.isNotEmpty()) { "接触印相表至少需要 1 张照片" }
        val capped = items.take(36)
        val cols = when {
            capped.size <= 4 -> 2
            capped.size <= 9 -> 3
            capped.size <= 16 -> 4
            else -> 6
        }
        val rows = ceil(capped.size / cols.toDouble()).toInt()
        val cellW = 360
        val cellH = 260
        val padX = 48
        val gapX = 20
        val gapY = 44
        val headerH = 128
        val footerH = 74
        val outW = padX * 2 + cols * cellW + (cols - 1) * gapX
        val outH = headerH + rows * cellH + (rows - 1) * gapY + footerH

        val canvas = BufferedImage(outW, outH, BufferedImage.TYPE_INT_RGB)
        val g = canvas.createGraphics()
        try {
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR)
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON)
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)

            g.color = Color(14, 13, 12)
            g.fillRect(0, 0, outW, outH)
            drawSprocketRow(g, outW, 18, 14)
            drawSprocketRow(g, outW, outH - 32, 14)

            val amber = Color(230, 173, 74)
            g.color = Color(246, 241, 231)
            g.font = Font(Font.SERIF, Font.BOLD, 34)
            g.drawString(title, padX, 76)
            g.color = Color(168, 160, 148)
            g.font = Font(Font.MONOSPACED, Font.PLAIN, 15)
            g.drawString(subtitle, padX, 104)
            val stamp = SimpleDateFormat("yyyy.MM.dd", Locale.US).format(Date())
            g.color = amber
            g.drawString("CONTACT SHEET · ${capped.size} EXP · $stamp", outW - padX - g.fontMetrics.stringWidth("CONTACT SHEET · ${capped.size} EXP · $stamp"), 104)

            for ((idx, item) in capped.withIndex()) {
                val c = idx % cols
                val r = idx / cols
                val x = padX + c * (cellW + gapX)
                val y = headerH + r * (cellH + gapY)

                g.color = Color(24, 22, 20)
                g.fillRect(x - 2, y - 2, cellW + 4, cellH + 4)
                drawCoverCrop(g, item.bitmap.toAwt(), x, y, cellW, cellH)
                g.color = Color(56, 52, 46)
                g.drawRect(x, y, cellW, cellH)

                g.color = amber
                g.font = Font(Font.MONOSPACED, Font.BOLD, 13)
                val frameNum = String.format(Locale.US, "▶ %02dA", idx + 1)
                g.drawString(frameNum, x, y + cellH + 20)

                val meta = if (item.rating > 0) "${item.label}  ★${item.rating}" else item.label
                g.color = Color(185, 178, 166)
                g.font = Font(Font.MONOSPACED, Font.PLAIN, 12)
                val mw = g.fontMetrics.stringWidth(meta)
                g.drawString(meta, x + cellW - mw, y + cellH + 20)
            }
        } finally {
            g.dispose()
        }
        ExifExporter.writePng(Bitmap.from(canvas), dst)
        return dst
    }

    fun renderTestStrip(
        strips: List<Pair<String, Bitmap>>,
        title: String,
        subtitle: String,
        dst: File
    ): File {
        require(strips.isNotEmpty()) { "试纸条至少需要 1 个样段" }
        val capped = strips.take(12)
        val count = capped.size
        val tileW = 340
        val tileH = 440
        val pad = 40
        val gap = 12
        val headerH = 112
        val footerH = 74
        val outW = pad * 2 + count * tileW + (count - 1) * gap
        val outH = headerH + tileH + footerH

        val canvas = BufferedImage(outW, outH, BufferedImage.TYPE_INT_RGB)
        val g = canvas.createGraphics()
        try {
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR)
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON)
            g.color = Color(13, 12, 11)
            g.fillRect(0, 0, outW, outH)
            drawSprocketRow(g, outW, 14, 12)
            drawSprocketRow(g, outW, outH - 26, 12)

            g.color = Color(246, 241, 231)
            g.font = Font(Font.SERIF, Font.BOLD, 30)
            g.drawString(title, pad, 68)
            g.color = Color(168, 160, 148)
            g.font = Font(Font.MONOSPACED, Font.PLAIN, 14)
            g.drawString(subtitle, pad, 94)

            val amber = Color(230, 173, 74)
            for ((idx, pair) in capped.withIndex()) {
                val (label, bmp) = pair
                val x = pad + idx * (tileW + gap)
                val y = headerH
                drawCoverCrop(g, bmp.toAwt(), x, y, tileW, tileH)
                g.color = Color(60, 56, 48)
                g.drawRect(x, y, tileW, tileH)
                g.color = amber
                g.font = Font(Font.MONOSPACED, Font.BOLD, 15)
                val lw = g.fontMetrics.stringWidth(label)
                g.drawString(label, x + (tileW - lw) / 2, y + tileH + 28)
            }
        } finally {
            g.dispose()
        }
        ExifExporter.writePng(Bitmap.from(canvas), dst)
        return dst
    }

    fun renderRecipeCard(
        recipe: FilmRecipe,
        shareCode: String,
        beforeBmp: Bitmap?,
        afterBmp: Bitmap?,
        filmStocks: List<FilmStock>,
        dst: File
    ): File {
        val outW = 1080
        val outH = 1320
        val pad = 56
        val canvas = BufferedImage(outW, outH, BufferedImage.TYPE_INT_RGB)
        val g = canvas.createGraphics()
        try {
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR)
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON)
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)

            g.color = Color(17, 16, 15)
            g.fillRect(0, 0, outW, outH)

            val amber = Color(224, 172, 82)
            // Header
            g.color = Color(214, 66, 52)
            g.fillOval(pad, 52, 14, 14)
            g.color = Color(242, 238, 228)
            g.font = Font(Font.MONOSPACED, Font.BOLD, 18)
            g.drawString("CCD-FILM · RECIPE CARD", pad + 24, 65)

            g.color = Color(248, 244, 236)
            g.font = Font(Font.SERIF, Font.BOLD, 44)
            g.drawString(recipe.name, pad, 126)

            val stock = filmStocks.firstOrNull { it.index == recipe.settings.filmIndex }
            val filmLine = listOfNotNull(
                recipe.filmName ?: stock?.displayName ?: "Custom LUT",
                recipe.settings.printPaper.label
            ).joinToString("  ·  ")
            g.color = amber
            g.font = Font(Font.MONOSPACED, Font.PLAIN, 18)
            g.drawString(filmLine, pad, 162)

            // Before / After visual strip
            val imgTop = 196
            val imgH = 540
            if (beforeBmp != null && afterBmp != null) {
                val halfW = (outW - pad * 2 - 16) / 2
                drawCoverCrop(g, beforeBmp.toAwt(), pad, imgTop, halfW, imgH)
                drawCoverCrop(g, afterBmp.toAwt(), pad + halfW + 16, imgTop, halfW, imgH)
                g.color = Color(12, 12, 11, 210)
                g.fillRoundRect(pad + 14, imgTop + 14, 96, 30, 15, 15)
                g.fillRoundRect(pad + halfW + 30, imgTop + 14, 96, 30, 15, 15)
                g.color = Color(235, 230, 220); g.font = Font(Font.MONOSPACED, Font.BOLD, 13)
                g.drawString("BEFORE", pad + 34, imgTop + 34)
                g.color = amber
                g.drawString("AFTER", pad + halfW + 56, imgTop + 34)
            } else if (afterBmp != null) {
                drawCoverCrop(g, afterBmp.toAwt(), pad, imgTop, outW - pad * 2, imgH)
            } else {
                g.color = Color(30, 28, 26)
                g.fillRect(pad, imgTop, outW - pad * 2, imgH)
                g.color = Color(140, 134, 124)
                g.font = Font(Font.SANS_SERIF, Font.PLAIN, 20)
                g.drawString("CCD-Film 配方卡（扫右侧二维码导入）", pad + 180, imgTop + imgH / 2)
            }

            // Parameter summary grid (left) + real ZXing QR Code (right)
            val s: DevelopSettings = recipe.settings
            val a = s.adjustments
            val params = listOf(
                "曝光 EV" to String.format(Locale.US, "%+.2f", s.exposureEv),
                "高光 / 阴影" to "${(a.highlights * 100).roundToInt()} / ${(a.shadows * 100).roundToInt()}",
                "白阶 / 黑阶" to "${(a.whites * 100).roundToInt()} / ${(a.blacks * 100).roundToInt()}",
                "对比 / 清晰度" to "${(a.contrast * 100).roundToInt()} / ${(a.clarity * 100).roundToInt()}",
                "色温 / 色调" to "${(s.warmth * 100).roundToInt()} / ${(s.tint * 100).roundToInt()}",
                "褪色 / 饱和" to "${(a.fade * 100).roundToInt()} / ${(a.saturation * 100).roundToInt()}",
                "颗粒 / 红晕" to "${(s.grainScale * 100).roundToInt()}% / ${(s.halationScale * 100).roundToInt()}%",
                "柔光 / 暗角" to "${(s.bloomScale * 100).roundToInt()}% / ${(s.vignetteScale * 100).roundToInt()}%"
            )
            var py = 804
            g.font = Font(Font.MONOSPACED, Font.PLAIN, 19)
            for ((k, v) in params) {
                g.color = Color(156, 148, 136)
                g.drawString(k, pad, py)
                g.color = Color(242, 238, 228)
                g.drawString(v, pad + 210, py)
                py += 46
            }

            // Real ZXing QR Code with integer module scaling + ISO quiet zone for instant phone scanning
            val qrBox = 340
            val qrX = outW - pad - qrBox
            val qrY = 776
            val qr = QrCodeMatrix.encode(shareCode, quietZone = 4)
            val cell = (qrBox / qr.size).coerceAtLeast(2)
            val drawSize = cell * qr.size
            val offX = qrX + (qrBox - drawSize) / 2
            val offY = qrY + (qrBox - drawSize) / 2
            g.color = Color.WHITE
            g.fillRoundRect(qrX - 10, qrY - 10, qrBox + 20, qrBox + 20, 14, 14)
            g.color = Color.BLACK
            for (my in 0 until qr.size) {
                for (mx in 0 until qr.size) {
                    if (qr.modules[my * qr.size + mx]) {
                        g.fillRect(offX + mx * cell, offY + my * cell, cell, cell)
                    }
                }
            }
            g.color = Color(168, 160, 148)
            g.font = Font(Font.SANS_SERIF, Font.PLAIN, 15)
            val cap = "扫码或粘贴 CCDFILM2: 口令导入"
            g.drawString(cap, qrX + (qrBox - g.fontMetrics.stringWidth(cap)) / 2, qrY + qrBox + 38)

            g.color = Color(98, 94, 88)
            g.font = Font(Font.MONOSPACED, Font.PLAIN, 13)
            g.drawString("Generated locally by CCD-Film · QR via ZXing (Apache-2.0)", pad, outH - 42)
        } finally {
            g.dispose()
        }
        ExifExporter.writePng(Bitmap.from(canvas), dst)
        return dst
    }

    // Unified cross-platform wrappers matching Android DarkroomPrintLab signature for shared MainViewModel
    fun exportContactSheet(
        context: com.lx3.mfilm.platform.Context,
        items: List<ContactSheetItem>,
        title: String,
        subtitle: String
    ): Result<com.lx3.mfilm.platform.Uri> = runCatching {
        val stamp = SimpleDateFormat("MMdd_HHmmss", Locale.US).format(Date())
        val dst = File(com.lx3.mfilm.platform.outputRoot, "CCD_ContactSheet_$stamp.png")
        com.lx3.mfilm.platform.Uri(renderContactSheet(items, title, subtitle, dst).absolutePath)
    }

    fun exportTestStrip(
        context: com.lx3.mfilm.platform.Context,
        strips: List<Pair<String, Bitmap>>,
        title: String,
        subtitle: String
    ): Result<com.lx3.mfilm.platform.Uri> = runCatching {
        val stamp = SimpleDateFormat("MMdd_HHmmss", Locale.US).format(Date())
        val dst = File(com.lx3.mfilm.platform.outputRoot, "CCD_TestStrip_$stamp.png")
        com.lx3.mfilm.platform.Uri(renderTestStrip(strips, title, subtitle, dst).absolutePath)
    }

    fun exportRecipeCard(
        context: com.lx3.mfilm.platform.Context,
        recipe: FilmRecipe,
        shareCode: String,
        beforeBmp: Bitmap?,
        afterBmp: Bitmap?,
        filmStocks: List<FilmStock>
    ): Result<com.lx3.mfilm.platform.Uri> = runCatching {
        val safe = recipe.name.replace(Regex("[^A-Za-z0-9_\\-]"), "_").take(24).ifBlank { "recipe" }
        val dst = File(com.lx3.mfilm.platform.outputRoot, "CCD_Recipe_${safe}.png")
        com.lx3.mfilm.platform.Uri(renderRecipeCard(recipe, shareCode, beforeBmp, afterBmp, filmStocks, dst).absolutePath)
    }

    fun renderPolaroidCollage(
        items: List<ContactSheetItem>,
        title: String,
        burgundyBackdrop: Boolean,
        dst: File
    ): File {
        require(items.isNotEmpty()) { "拍立得拼图至少需要 1 张照片" }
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

        val canvas = BufferedImage(outW, outH, BufferedImage.TYPE_INT_RGB)
        val g = canvas.createGraphics()
        try {
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR)
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON)
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)

            g.color = if (burgundyBackdrop) Color(66, 20, 24) else Color(245, 239, 228)
            g.fillRect(0, 0, outW, outH)

            val inkMain = if (burgundyBackdrop) Color(247, 241, 229) else Color(30, 25, 22)
            val inkSub = if (burgundyBackdrop) Color(233, 185, 123) else Color(182, 58, 50)
            g.color = inkMain
            g.font = Font(Font.SERIF, Font.BOLD, 38)
            g.drawString(title, outerPad, 74)
            val stamp = SimpleDateFormat("yyyy.MM.dd", Locale.US).format(Date())
            g.color = inkSub
            g.font = Font(Font.MONOSPACED, Font.BOLD, 15)
            g.drawString("CCD-FILM POLAROID COLLAGE · ${capped.size} PRINTS · $stamp", outerPad, 104)

            val tilts = doubleArrayOf(-1.6, 1.4, -1.1, 1.5, -0.8, 1.3, -1.4, 0.9, -1.2)
            for ((idx, item) in capped.withIndex()) {
                val col = idx % cols
                val row = idx / cols
                val x = outerPad + col * (cardW + gap)
                val y = headerH + row * (cardH + gap)
                val savedTx = g.transform
                g.rotate(Math.toRadians(tilts[idx % tilts.size]), x + cardW / 2.0, y + cardH / 2.0)

                g.color = Color(18, 12, 8, if (burgundyBackdrop) 110 else 36)
                g.fillRoundRect(x + 8, y + 12, cardW, cardH, 8, 8)
                g.color = Color(252, 250, 244)
                g.fillRoundRect(x, y, cardW, cardH, 6, 6)
                drawCoverCrop(g, item.bitmap.toAwt(), x + imgPad, y + imgPad, imgW, imgH)
                // Washi tape
                g.color = Color(235, 221, 191, 215)
                g.fillRect(x + cardW / 2 - 42, y - 10, 84, 24)
                // Caption
                g.color = Color(42, 36, 32)
                g.font = Font(Font.SERIF, Font.PLAIN, 20)
                g.drawString(item.label.take(16), x + imgPad, y + imgPad + imgH + 46)
                val starStr = if (item.rating > 0) "★".repeat(item.rating) else String.format(Locale.US, "%02dA", idx + 1)
                g.color = Color(182, 58, 50)
                g.font = Font(Font.MONOSPACED, Font.BOLD, 13)
                g.drawString(starStr, x + cardW - imgPad - g.fontMetrics.stringWidth(starStr), y + imgPad + imgH + 46)
                g.transform = savedTx
            }

            val foot = "CCD-FILM · OFFLINE ANALOG DARKROOM"
            g.color = inkSub
            g.font = Font(Font.MONOSPACED, Font.PLAIN, 14)
            g.drawString(foot, (outW - g.fontMetrics.stringWidth(foot)) / 2, outH - 26)
        } finally {
            g.dispose()
        }
        ExifExporter.writePng(Bitmap.from(canvas), dst)
        return dst
    }

    fun exportPolaroidCollage(
        context: com.lx3.mfilm.platform.Context,
        items: List<ContactSheetItem>,
        title: String,
        burgundyBackdrop: Boolean = false
    ): Result<com.lx3.mfilm.platform.Uri> = runCatching {
        val stamp = SimpleDateFormat("MMdd_HHmmss", Locale.US).format(Date())
        val dst = File(com.lx3.mfilm.platform.outputRoot, "CCD_PolaroidCollage_$stamp.png")
        com.lx3.mfilm.platform.Uri(renderPolaroidCollage(items, title, burgundyBackdrop, dst).absolutePath)
    }
}
