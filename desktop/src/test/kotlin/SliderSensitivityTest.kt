import com.lx3.mfilm.model.*
import com.lx3.mfilm.nativebridge.NativeFilmEngine
import com.lx3.mfilm.nativebridge.PhotoEditor
import com.lx3.mfilm.nativebridge.YuNetFaceDetector
import com.lx3.mfilm.platform.Bitmap
import com.lx3.mfilm.platform.Context
import com.lx3.mfilm.platform.home
import com.lx3.mfilm.platform.readRgbaBytes
import java.io.File
import java.util.Locale
import javax.imageio.ImageIO
import kotlin.math.abs

private data class DeltaStats(val mean: Double, val p95: Int, val max: Int, val pctGe3: Double)

private fun diffBytes(base: ByteArray, test: ByteArray): DeltaStats {
    val n = minOf(base.size, test.size) / 4
    val hist = IntArray(256)
    var sum = 0.0
    var ge3 = 0
    var maxD = 0
    for (i in 0 until n) {
        val o = i * 4
        val dr = abs((base[o].toInt() and 0xFF) - (test[o].toInt() and 0xFF))
        val dg = abs((base[o + 1].toInt() and 0xFF) - (test[o + 1].toInt() and 0xFF))
        val db = abs((base[o + 2].toInt() and 0xFF) - (test[o + 2].toInt() and 0xFF))
        val d = maxOf(dr, maxOf(dg, db))
        val avg = (dr + dg + db) / 3.0
        sum += avg
        hist[d]++
        if (d >= 3) ge3++
        if (d > maxD) maxD = d
    }
    var acc = 0
    var p95 = 0
    val thr = (n * 0.95).toInt()
    for (v in 0..255) {
        acc += hist[v]
        if (acc >= thr) { p95 = v; break }
    }
    return DeltaStats(sum / n.coerceAtLeast(1), p95, maxD, ge3 * 100.0 / n.coerceAtLeast(1))
}

fun main() {
    val ctx = Context()
    val libraw = File(home, "native/libraw.dll")
    if (libraw.isFile) runCatching { System.load(libraw.absolutePath) }
    NativeFilmEngine.ensureInitialized(ctx)

    val yunetFile = File(ctx.cacheDir, YuNetFaceDetector.MODEL_ASSET_NAME)
    if (!yunetFile.isFile || yunetFile.length() < 10_000L) {
        ctx.assets.open(YuNetFaceDetector.MODEL_ASSET_NAME).use { inp -> yunetFile.outputStream().use { inp.copyTo(it) } }
    }

    val bridgeBmp = Bitmap.from(ImageIO.read(File("""D:\LX3-MFilm\android-app\docs\assets\v2\bridge_orig.jpg""")))
    val umbrellaBmp = Bitmap.from(ImageIO.read(File("""D:\LX3-MFilm\android-app\docs\assets\v2\umbrella_orig.jpg""")))
    val bridgeDets = YuNetFaceDetector.detect(yunetFile.absolutePath, bridgeBmp, maxDim = 1024)
    val bridgeFace = if (bridgeDets.isEmpty()) null else {
        val all = bridgeDets.map { it.toFallbackFaceRegion(bridgeBmp.width, bridgeBmp.height) }
        all.first().copy(additionalFaces = all.drop(1))
    }

    fun renderFull(handle: Long, s: DevelopSettings, face: FaceRegion?): ByteArray {
        val bmp = PhotoEditor.renderSource(handle, s.adjustments, face, false) { ph, out ->
            NativeFilmEngine.render(ph, s, false, out)
        } ?: error("renderSource returned null")
        return try { bmp.readRgbaBytes() } finally { bmp.recycle() }
    }

    fun runSuite(name: String, src: Bitmap, face: FaceRegion?, filmIdx: Int) {
        val h = NativeFilmEngine.loadBitmapToHandle(src)
        val baseS = DevelopSettings(filmIndex = filmIdx)
        val base = renderFull(h, baseS, face)
        println("\n=== SLIDER SENSITIVITY: $name (filmIndex=$filmIdx, ${src.width}x${src.height}, faces=${face?.allFaces()?.size ?: 0}) ===")
        println("%-24s | %6s | %4s | %4s | %7s | %s".format("CONTROL", "MEAN", "P95", "MAX", "%>=3", "STATUS"))
        println("-".repeat(78))

        val cases = listOf(
            "exposureEv -4" to baseS.copy(exposureEv = -4f),
            "exposureEv +4" to baseS.copy(exposureEv = +4f),
            "intensity 0" to baseS.copy(intensity = 0f),
            "warmth -1" to baseS.copy(warmth = -1f),
            "warmth +1" to baseS.copy(warmth = +1f),
            "tint -1" to baseS.copy(tint = -1f),
            "tint +1" to baseS.copy(tint = +1f),
            "pushStops -2" to baseS.copy(pushStops = -2f),
            "pushStops +3" to baseS.copy(pushStops = +3f),
            "highlights -1" to baseS.copy(adjustments = PhotoAdjustments(highlights = -1f)),
            "highlights +1" to baseS.copy(adjustments = PhotoAdjustments(highlights = +1f)),
            "shadows -1" to baseS.copy(adjustments = PhotoAdjustments(shadows = -1f)),
            "shadows +1" to baseS.copy(adjustments = PhotoAdjustments(shadows = +1f)),
            "whites -1" to baseS.copy(adjustments = PhotoAdjustments(whites = -1f)),
            "whites +1" to baseS.copy(adjustments = PhotoAdjustments(whites = +1f)),
            "blacks -1" to baseS.copy(adjustments = PhotoAdjustments(blacks = -1f)),
            "blacks +1" to baseS.copy(adjustments = PhotoAdjustments(blacks = +1f)),
            "contrast -1" to baseS.copy(adjustments = PhotoAdjustments(contrast = -1f)),
            "contrast +1" to baseS.copy(adjustments = PhotoAdjustments(contrast = +1f)),
            "brightness -1" to baseS.copy(adjustments = PhotoAdjustments(brightness = -1f)),
            "brightness +1" to baseS.copy(adjustments = PhotoAdjustments(brightness = +1f)),
            "brilliance -1" to baseS.copy(adjustments = PhotoAdjustments(brilliance = -1f)),
            "brilliance +1" to baseS.copy(adjustments = PhotoAdjustments(brilliance = +1f)),
            "vibrance -1" to baseS.copy(adjustments = PhotoAdjustments(vibrance = -1f)),
            "vibrance +1" to baseS.copy(adjustments = PhotoAdjustments(vibrance = +1f)),
            "saturation -1" to baseS.copy(adjustments = PhotoAdjustments(saturation = -1f)),
            "saturation +1" to baseS.copy(adjustments = PhotoAdjustments(saturation = +1f)),
            "clarity -1" to baseS.copy(adjustments = PhotoAdjustments(clarity = -1f)),
            "clarity +1" to baseS.copy(adjustments = PhotoAdjustments(clarity = +1f)),
            "fade 1" to baseS.copy(adjustments = PhotoAdjustments(fade = 1f)),
            "sharpness 1" to baseS.copy(adjustments = PhotoAdjustments(sharpness = 1f)),
            "chromaNoise 1" to baseS.copy(adjustments = PhotoAdjustments(chromaNoise = 1f)),
            "grainScale 0" to baseS.copy(grainScale = 0f),
            "grainScale 3.0" to baseS.copy(grainScale = 3.0f),
            "grainSize 3.0" to baseS.copy(grainScale = 2.0f, grainSize = 3.0f),
            "halationScale 3.0" to baseS.copy(halationScale = 3.0f),
            "halationThr -0.6" to baseS.copy(halationScale = 2.5f, halationThreshold = -0.6f),
            "bloomScale 3.0" to baseS.copy(bloomScale = 3.0f),
            "vignetteScale 0" to baseS.copy(vignetteScale = 0f),
            "vignetteScale 3.0" to baseS.copy(vignetteScale = 3.0f),
            "lightLeak WARM 1" to baseS.copy(lightLeakStyle = LightLeakStyle.WARM_EDGE, lightLeakStrength = 1f),
            "hsl ORANGE sat -1" to baseS.copy(adjustments = PhotoAdjustments(hsl = HslAdjustments(orange = HslChannel(sat = -1f)))),
            "hsl ORANGE hue +1" to baseS.copy(adjustments = PhotoAdjustments(hsl = HslAdjustments(orange = HslChannel(hue = 1f)))),
            "hsl ORANGE lum +1" to baseS.copy(adjustments = PhotoAdjustments(hsl = HslAdjustments(orange = HslChannel(lum = 1f)))),
            "hsl BLUE sat -1" to baseS.copy(adjustments = PhotoAdjustments(hsl = HslAdjustments(blue = HslChannel(sat = -1f)))),
            "paper PORTRA_ENDURA" to baseS.copy(printPaper = PrintPaperProfile.KODAK_PORTRA_ENDURA),
            "paper CRYSTAL" to baseS.copy(printPaper = PrintPaperProfile.FUJI_CRYSTAL),
            "paper DEEP_MATTE" to baseS.copy(printPaper = PrintPaperProfile.FUJI_DEEP_MATTE),
            "paper CINE_2383" to baseS.copy(printPaper = PrintPaperProfile.CINE_2383),
            "paper WARMTONE" to baseS.copy(printPaper = PrintPaperProfile.ILFORD_WARMTONE),
            "smooth 1" to baseS.copy(adjustments = PhotoAdjustments(smooth = 1f)),
            "slim 1" to baseS.copy(adjustments = PhotoAdjustments(slim = 1f)),
            "jawTrim 1" to baseS.copy(adjustments = PhotoAdjustments(jawTrim = 1f)),
            "waist 1" to baseS.copy(adjustments = PhotoAdjustments(waist = 1f))
        )
        for ((lbl, s) in cases) {
            val st = diffBytes(base, renderFull(h, s, face))
            val tag = when {
                st.max == 0 -> "DEAD(0)"
                st.p95 < 8 || (st.mean < 1.5 && st.pctGe3 < 15.0) -> "VERY_WEAK"
                st.p95 < 20 || st.mean < 4.0 -> "WEAK"
                else -> "OK"
            }
            println("%-24s | %6.2f | %4d | %4d | %6.1f%% | %s".format(Locale.US, lbl, st.mean, st.p95, st.max, st.pctGe3, tag))
        }
        // Dedicated face-ROI measurement for portrait sliders
        if (face != null) {
            val w = src.width
            val ht = src.height
            fun roiDiff(testBytes: ByteArray): DeltaStats {
                val f = face.allFaces().first()
                val pad = (f.eyeSpan * w * 2.1f).toInt().coerceAtLeast(32)
                val x0 = (f.x * w - pad).toInt().coerceIn(0, w - 1)
                val x1 = (f.x * w + pad).toInt().coerceIn(x0 + 1, w)
                val y0 = (f.y * ht - pad * 0.6).toInt().coerceIn(0, ht - 1)
                val y1 = (f.y * ht + pad * 1.6).toInt().coerceIn(y0 + 1, ht)
                val subA = java.io.ByteArrayOutputStream()
                val subB = java.io.ByteArrayOutputStream()
                for (yy in y0 until y1) {
                    val off = (yy * w + x0) * 4
                    val len = (x1 - x0) * 4
                    subA.write(base, off, len)
                    subB.write(testBytes, off, len)
                }
                return diffBytes(subA.toByteArray(), subB.toByteArray())
            }
            println("  --- Primary Face ROI (not diluted by background) ---")
            for ((lbl, s) in listOf(
                "ROI smooth 1.0" to baseS.copy(adjustments = PhotoAdjustments(smooth = 1f)),
                "ROI slim 1.0" to baseS.copy(adjustments = PhotoAdjustments(slim = 1f)),
                "ROI jawTrim 1.0" to baseS.copy(adjustments = PhotoAdjustments(jawTrim = 1f))
            )) {
                val st = roiDiff(renderFull(h, s, face))
                println("  %-22s | %6.2f | %4d | %4d | %6.1f%%".format(Locale.US, lbl, st.mean, st.p95, st.max, st.pctGe3))
            }
        }
        NativeFilmEngine.releaseHandle(h)
    }

    runSuite("BRIDGE (Portrait)", bridgeBmp, bridgeFace, 0)
    runSuite("UMBRELLA (Bright Sun)", umbrellaBmp, null, 0)
}
