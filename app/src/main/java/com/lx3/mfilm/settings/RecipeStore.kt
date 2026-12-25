package com.lx3.mfilm.settings

import com.google.gson.GsonBuilder
import com.lx3.mfilm.model.BuiltinFilmStocks
import com.lx3.mfilm.model.BwColorFilter
import com.lx3.mfilm.model.DevelopSettings
import com.lx3.mfilm.model.DiyFrameAspect
import com.lx3.mfilm.model.DiyFrameBackdrop
import com.lx3.mfilm.model.DiyFrameConfig
import com.lx3.mfilm.model.FilmFrameStyle
import com.lx3.mfilm.model.HslAdjustments
import com.lx3.mfilm.model.HslChannel
import com.lx3.mfilm.model.LightLeakStyle
import com.lx3.mfilm.model.LiquifyStroke
import com.lx3.mfilm.model.PhotoAdjustments
import com.lx3.mfilm.model.PrintPaperProfile
import com.lx3.mfilm.platform.*
import java.io.ByteArrayOutputStream
import java.util.Base64
import java.util.UUID
import java.util.zip.InflaterInputStream

data class FilmRecipe(
    val id: String,
    val name: String,
    val settings: DevelopSettings,
    val cube: String? = null,
    val filmName: String? = null
)

data class RecipeSharePayload(
    val version: Int = 1,
    val name: String = "",
    val settings: DevelopSettings = DevelopSettings(),
    val filmName: String? = null,
    val requiresCustomLut: Boolean = false
)

class RecipeStore(context: Context) {
    private val prefs = context.getSharedPreferences("film_recipes_v1", Context.MODE_PRIVATE)
    private val gson = GsonBuilder().setPrettyPrinting().create()
    private val compactGson = GsonBuilder().create()

    fun list(): List<FilmRecipe> = prefs.all.values.filterIsInstance<String>().mapNotNull {
        runCatching { compactGson.fromJson(it, FilmRecipe::class.java) }.getOrNull()
    }.sortedBy { it.name }

    private fun checked(name: String, id: String?): String {
        val text = name.trim()
        require(text.length in 1..40) { "请输入 1–40 字的配方名" }
        require(list().none { it.id != id && it.name.equals(text, true) }) { "已有同名配方" }
        return text
    }

    private fun persist(recipe: FilmRecipe) {
        check(prefs.edit().putString(recipe.id, compactGson.toJson(recipe)).commit()) { "配方保存失败" }
    }

    fun save(name: String, settings: DevelopSettings, cube: String?, filmName: String? = null): FilmRecipe {
        val recipe = FilmRecipe(UUID.randomUUID().toString(), checked(name, null), settings, cube, filmName)
        persist(recipe)
        return recipe
    }

    fun rename(id: String, name: String) = persist(list().first { it.id == id }.copy(name = checked(name, id)))
    fun delete(id: String) { check(prefs.edit().remove(id).commit()) { "配方删除失败" } }

    fun exportJson(recipe: FilmRecipe): String = gson.toJson(
        RecipeSharePayload(
            version = 1,
            name = recipe.name,
            settings = recipe.settings,
            filmName = recipe.filmName,
            requiresCustomLut = recipe.settings.filmIndex == -1 || recipe.cube != null
        )
    )

    fun exportShareCode(recipe: FilmRecipe): String {
        val json = compactGson.toJson(
            RecipeSharePayload(
                version = 1,
                name = recipe.name,
                settings = recipe.settings,
                filmName = recipe.filmName,
                requiresCustomLut = recipe.settings.filmIndex == -1 || recipe.cube != null
            )
        )
        // Deflate-compress with standard JDK zlib so QR codes stay compact and instantly scannable.
        val raw = json.toByteArray(Charsets.UTF_8)
        val compressed = java.io.ByteArrayOutputStream().use { baos ->
            java.util.zip.DeflaterOutputStream(baos, java.util.zip.Deflater(java.util.zip.Deflater.BEST_COMPRESSION)).use {
                it.write(raw)
            }
            baos.toByteArray()
        }
        return "$SHARE_CODE_ZLIB_PREFIX${Base64.getUrlEncoder().withoutPadding().encodeToString(compressed)}"
    }

    fun importFromText(raw: String): Result<Pair<FilmRecipe, Boolean>> = runCatching {
        val trimmed = raw.trim()
        require(trimmed.isNotEmpty()) { "请输入配方分享口令或 JSON 内容" }
        val jsonText = when {
            trimmed.startsWith(SHARE_CODE_ZLIB_PREFIX, ignoreCase = true) -> {
                val b64 = trimmed.substring(SHARE_CODE_ZLIB_PREFIX.length).replace("\\s+".toRegex(), "")
                require(b64.length <= MAX_SHARE_B64_LEN) { "配方口令过长，已拒绝解析" }
                val compressed = Base64.getUrlDecoder().decode(b64)
                inflateBoundedUtf8(compressed, MAX_DECOMPRESSED_BYTES)
            }
            trimmed.startsWith(SHARE_CODE_PREFIX, ignoreCase = true) -> {
                val b64 = trimmed.substring(SHARE_CODE_PREFIX.length).replace("\\s+".toRegex(), "")
                require(b64.length <= MAX_SHARE_B64_LEN) { "配方口令过长，已拒绝解析" }
                String(Base64.getDecoder().decode(b64), Charsets.UTF_8)
            }
            else -> {
                require(trimmed.length <= MAX_DECOMPRESSED_BYTES) { "配方 JSON 过长，已拒绝解析" }
                trimmed
            }
        }
        val payload = compactGson.fromJson(jsonText, RecipeSharePayload::class.java)
            ?: throw IllegalArgumentException("无法解析配方格式")
        val rawName = @Suppress("USELESS_ELVIS") (payload.name ?: "")
        val baseName = rawName.trim().ifBlank { "导入配方" }.take(34)
        var uniqueName = baseName
        val existing = list().map { it.name.lowercase() }.toSet()
        var seq = 2
        while (uniqueName.lowercase() in existing) {
            uniqueName = "${baseName.take(35)}_$seq"
            seq++
        }
        val safeSettings = sanitizeImportedSettings(payload.settings)
        val missingLut = payload.requiresCustomLut || safeSettings.filmIndex == -1
        val savedSettings = if (safeSettings.filmIndex == -1) {
            safeSettings.copy(filmIndex = 0)
        } else {
            safeSettings
        }
        val saved = save(uniqueName, savedSettings, cube = null, filmName = payload.filmName)
        saved to missingLut
    }

    companion object {
        const val SHARE_CODE_PREFIX = "CCDFILM1:"
        const val SHARE_CODE_ZLIB_PREFIX = "CCDFILM2:"
        const val MAX_SHARE_B64_LEN = 65_536
        const val MAX_DECOMPRESSED_BYTES = 65_536

        private fun finite(v: Float, lo: Float, hi: Float, fallback: Float = 0f): Float =
            (if (v.isFinite()) v else fallback).coerceIn(lo, hi)

        private fun safeCh(ch: HslChannel?): HslChannel = if (ch == null) HslChannel() else HslChannel(
            hue = finite(ch.hue, -1f, 1f),
            sat = finite(ch.sat, -1f, 1f),
            lum = finite(ch.lum, -1f, 1f)
        )

        private fun inflateBoundedUtf8(compressed: ByteArray, maxBytes: Int): String {
            InflaterInputStream(compressed.inputStream()).use { inf ->
                val out = ByteArrayOutputStream()
                val buf = ByteArray(4096)
                var total = 0
                while (true) {
                    val n = inf.read(buf)
                    if (n < 0) break
                    total += n
                    require(total <= maxBytes) { "配方解压体积超过安全上限（${maxBytes / 1024} KB）" }
                    out.write(buf, 0, n)
                }
                return out.toString(Charsets.UTF_8.name())
            }
        }

        /** Sanitizes untrusted deserialized [DevelopSettings] from recipes, QR codes, or LAN headers. */
        @Suppress("USELESS_ELVIS")
        fun sanitizeImportedSettings(raw: DevelopSettings?): DevelopSettings {
            val s = raw ?: return DevelopSettings()
            val ra = s.adjustments ?: PhotoAdjustments()
            val rh = ra.hsl ?: HslAdjustments()
            val rd = s.diyFrame ?: DiyFrameConfig()
            val safeStrokes = (ra.liquifyStrokes ?: emptyList())
                .filter { it.startX.isFinite() && it.startY.isFinite() && it.endX.isFinite() && it.endY.isFinite() }
                .take(64)
                .map {
                    LiquifyStroke(
                        startX = it.startX.coerceIn(0f, 1f),
                        startY = it.startY.coerceIn(0f, 1f),
                        endX = it.endX.coerceIn(0f, 1f),
                        endY = it.endY.coerceIn(0f, 1f),
                        radius = finite(it.radius, 0.02f, 0.30f, 0.12f),
                        strength = finite(it.strength, 0.05f, 1.0f, 0.60f)
                    )
                }
            val safeSkipped = (ra.skippedFaceIndices ?: emptySet()).filter { it in 0..15 }.toSet()
            val safeAdj = PhotoAdjustments(
                brightness = finite(ra.brightness, -1f, 1f),
                brilliance = finite(ra.brilliance, -1f, 1f),
                contrast = finite(ra.contrast, -1f, 1f),
                saturation = finite(ra.saturation, -1f, 1f),
                vibrance = finite(ra.vibrance, -1f, 1f),
                highlights = finite(ra.highlights, -1f, 1f),
                shadows = finite(ra.shadows, -1f, 1f),
                whites = finite(ra.whites, -1f, 1f),
                blacks = finite(ra.blacks, -1f, 1f),
                clarity = finite(ra.clarity, -1f, 1f),
                fade = finite(ra.fade, 0f, 1f),
                sharpness = finite(ra.sharpness, 0f, 1f),
                smooth = finite(ra.smooth, 0f, 1f),
                slim = finite(ra.slim, 0f, 1f),
                waist = finite(ra.waist, 0f, 1f),
                waistX = finite(ra.waistX, 0f, 1f, 0.5f),
                waistY = finite(ra.waistY, 0f, 1f, 0.6f),
                chromaNoise = finite(ra.chromaNoise, 0f, 1f),
                jawTrim = finite(ra.jawTrim, 0f, 1f),
                ratio = finite(ra.ratio, 0f, 3f),
                zoom = finite(ra.zoom, 1f, 10f, 1f),
                x = finite(ra.x, -1f, 1f),
                y = finite(ra.y, -1f, 1f),
                frameX = finite(ra.frameX, -1f, 1f),
                frameY = finite(ra.frameY, -1f, 1f),
                frameZoom = finite(ra.frameZoom, 1f, 2.5f, 1f),
                liquifyStrokes = safeStrokes,
                skippedFaceIndices = safeSkipped,
                hsl = HslAdjustments(
                    red = safeCh(rh.red),
                    orange = safeCh(rh.orange),
                    yellow = safeCh(rh.yellow),
                    green = safeCh(rh.green),
                    blue = safeCh(rh.blue),
                    purple = safeCh(rh.purple)
                )
            )
            // Never accept untrusted local/UNC customPngPath from imported recipes or LAN requests.
            val safeDiy = DiyFrameConfig(
                backdrop = rd.backdrop ?: DiyFrameBackdrop.WARM_PAPER,
                aspect = rd.aspect ?: DiyFrameAspect.ORIGINAL,
                paddingFraction = finite(rd.paddingFraction, 0.02f, 0.18f, 0.06f),
                bottomBoost = finite(rd.bottomBoost, 0f, 0.22f, 0.09f),
                cornerRadiusFraction = finite(rd.cornerRadiusFraction, 0f, 0.08f, 0f),
                showShadow = rd.showShadow,
                showCamera = rd.showCamera,
                showExif = rd.showExif,
                showFilm = rd.showFilm,
                showDate = rd.showDate,
                customPngPath = null
            )
            val safeFilmIdx = if (s.filmIndex == -1 || s.filmIndex in BuiltinFilmStocks.indices) s.filmIndex else 0
            return DevelopSettings(
                adjustments = safeAdj,
                filmIndex = safeFilmIdx,
                intensity = finite(s.intensity, 0f, 1f, 1f),
                exposureEv = finite(s.exposureEv, -4f, 4f),
                warmth = finite(s.warmth, -1f, 1f),
                tint = finite(s.tint, -1f, 1f),
                pushStops = finite(s.pushStops, -1f, 3f),
                bwFilter = s.bwFilter ?: BwColorFilter.NONE,
                halationScale = finite(s.halationScale, 0f, 2.5f, 1f),
                halationThreshold = finite(s.halationThreshold, -0.35f, 0.35f),
                bloomScale = finite(s.bloomScale, 0f, 1.5f),
                grainScale = finite(s.grainScale, 0f, 2.2f, 1f),
                grainSize = finite(s.grainSize, 0.5f, 2.0f, 1f),
                vignetteScale = finite(s.vignetteScale, 0f, 2.0f, 1f),
                printPaper = s.printPaper ?: PrintPaperProfile.STANDARD,
                frameStyle = s.frameStyle ?: FilmFrameStyle.NONE,
                diyFrame = safeDiy,
                dateStampEnabled = s.dateStampEnabled,
                lightLeakStyle = s.lightLeakStyle ?: LightLeakStyle.NONE,
                lightLeakStrength = finite(s.lightLeakStrength, 0f, 1f)
            )
        }
    }
}
