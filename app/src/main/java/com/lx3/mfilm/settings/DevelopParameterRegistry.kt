package com.lx3.mfilm.settings

import com.lx3.mfilm.ai.DarkroomLockDomain
import com.lx3.mfilm.ai.ParamDiffChip
import com.lx3.mfilm.model.BuiltinFilmStocks
import com.lx3.mfilm.model.BwColorFilter
import com.lx3.mfilm.model.DevelopSettings
import com.lx3.mfilm.model.DiyFrameAspect
import com.lx3.mfilm.model.DiyFrameBackdrop
import com.lx3.mfilm.model.DiyFrameConfig
import com.lx3.mfilm.model.FilmFrameStyle
import com.lx3.mfilm.model.FilmStock
import com.lx3.mfilm.model.HslAdjustments
import com.lx3.mfilm.model.HslBand
import com.lx3.mfilm.model.HslChannel
import com.lx3.mfilm.model.LightLeakStyle
import com.lx3.mfilm.model.LiquifyStroke
import com.lx3.mfilm.model.PhotoAdjustments
import com.lx3.mfilm.model.PrintPaperProfile
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import java.util.Locale
import kotlin.math.abs

enum class ParamFormat { PERCENT, SIGNED_100, EV, STOPS, MULTIPLIER, RATIO }

/**
 * Single source of truth for EVERY scalar develop parameter in CCD-Film.
 * Drives: OpenAI Tool Schema, MCP settingsSchema, RecipeStore sanitization,
 * AI/MCP JSON patching (with strict isFinite() clamping & portrait-warp guardrails),
 * Git-style Diff Chips, Leica optical dial tweaks, and lock-domain routing.
 */
class FloatParamSpec(
    val key: String,
    val label: String,
    val description: String,
    val domain: DarkroomLockDomain,
    val min: Float,
    val max: Float,
    val defaultValue: Float,
    val diffThreshold: Float = 0.015f,
    val format: ParamFormat = ParamFormat.SIGNED_100,
    val editableInDial: Boolean = true,
    val isPortraitWarp: Boolean = false,
    val includeInToolSchema: Boolean = true,
    val includeInDiff: Boolean = true,
    val getter: (DevelopSettings) -> Float,
    val setter: (DevelopSettings, Float) -> DevelopSettings
) {
    fun clamp(v: Float, fallback: Float = defaultValue): Float =
        (if (v.isFinite()) v else fallback).coerceIn(min, max)

    fun formatValue(v: Float): String = when (format) {
        ParamFormat.PERCENT -> "${(v * 100f).toInt()}%"
        ParamFormat.SIGNED_100 -> "%+.0f".format(Locale.US, v * 100f)
        ParamFormat.EV -> "%+.1f EV".format(Locale.US, v)
        ParamFormat.STOPS -> "%+.1f 档".format(Locale.US, v)
        ParamFormat.MULTIPLIER -> "%.2fx".format(Locale.US, v)
        ParamFormat.RATIO -> when {
            v <= 0.01f -> "原幅"
            abs(v - 1f) < 0.03f -> "1:1"
            abs(v - 0.8f) < 0.03f -> "4:5"
            abs(v - 1.5f) < 0.03f -> "3:2"
            abs(v - 1.777f) < 0.04f -> "16:9"
            else -> "%.2f".format(Locale.US, v)
        }
    }
}

object DevelopParameterRegistry {

    val floatParams: List<FloatParamSpec> = listOf(
        // Film / Exposure / Color globals
        FloatParamSpec("intensity", "强度", "胶片/CCD 强度 0.0~1.0", DarkroomLockDomain.FILM, 0f, 1f, 1f, 0.02f, ParamFormat.PERCENT, getter = { it.intensity }, setter = { s, v -> s.copy(intensity = v) }),
        FloatParamSpec("exposureEv", "曝光", "曝光补偿 -4.0~+4.0 EV", DarkroomLockDomain.EXPOSURE, -4f, 4f, 0f, 0.02f, ParamFormat.EV, getter = { it.exposureEv }, setter = { s, v -> s.copy(exposureEv = v) }),
        FloatParamSpec("pushStops", "迫冲", "迫冲/拉冲 -2.0~+3.0 档", DarkroomLockDomain.EXPOSURE, -2f, 3f, 0f, 0.04f, ParamFormat.STOPS, getter = { it.pushStops }, setter = { s, v -> s.copy(pushStops = v) }),
        FloatParamSpec("warmth", "色温", "色温 -1.0(冷)~+1.0(暖)", DarkroomLockDomain.COLOR, -1f, 1f, 0f, 0.015f, ParamFormat.SIGNED_100, getter = { it.warmth }, setter = { s, v -> s.copy(warmth = v) }),
        FloatParamSpec("tint", "色调", "色调 -1.0(青绿)~+1.0(品红)", DarkroomLockDomain.COLOR, -1f, 1f, 0f, 0.015f, ParamFormat.SIGNED_100, getter = { it.tint }, setter = { s, v -> s.copy(tint = v) }),

        // Tone & Detail
        FloatParamSpec("brightness", "亮度", "亮度 -1.0~+1.0", DarkroomLockDomain.TONE, -1f, 1f, 0f, getter = { it.adjustments.brightness }, setter = { s, v -> s.copy(adjustments = s.adjustments.copy(brightness = v)) }),
        FloatParamSpec("brilliance", "光感", "光感 -1.0~+1.0", DarkroomLockDomain.TONE, -1f, 1f, 0f, getter = { it.adjustments.brilliance }, setter = { s, v -> s.copy(adjustments = s.adjustments.copy(brilliance = v)) }),
        FloatParamSpec("highlights", "高光", "高光 -1.0~+1.0", DarkroomLockDomain.TONE, -1f, 1f, 0f, getter = { it.adjustments.highlights }, setter = { s, v -> s.copy(adjustments = s.adjustments.copy(highlights = v)) }),
        FloatParamSpec("shadows", "阴影", "阴影 -1.0~+1.0", DarkroomLockDomain.TONE, -1f, 1f, 0f, getter = { it.adjustments.shadows }, setter = { s, v -> s.copy(adjustments = s.adjustments.copy(shadows = v)) }),
        FloatParamSpec("whites", "白阶", "白色色阶 -1.0~+1.0", DarkroomLockDomain.TONE, -1f, 1f, 0f, getter = { it.adjustments.whites }, setter = { s, v -> s.copy(adjustments = s.adjustments.copy(whites = v)) }),
        FloatParamSpec("blacks", "黑阶", "黑色色阶 -1.0~+1.0", DarkroomLockDomain.TONE, -1f, 1f, 0f, getter = { it.adjustments.blacks }, setter = { s, v -> s.copy(adjustments = s.adjustments.copy(blacks = v)) }),
        FloatParamSpec("contrast", "对比", "对比度 -1.0~+1.0", DarkroomLockDomain.TONE, -1f, 1f, 0f, getter = { it.adjustments.contrast }, setter = { s, v -> s.copy(adjustments = s.adjustments.copy(contrast = v)) }),
        FloatParamSpec("clarity", "清晰度", "清晰度 -1.0~+1.0", DarkroomLockDomain.TONE, -1f, 1f, 0f, getter = { it.adjustments.clarity }, setter = { s, v -> s.copy(adjustments = s.adjustments.copy(clarity = v)) }),
        FloatParamSpec("fade", "褪色", "褪色抬黑 0.0~1.0", DarkroomLockDomain.TONE, 0f, 1f, 0f, format = ParamFormat.PERCENT, getter = { it.adjustments.fade }, setter = { s, v -> s.copy(adjustments = s.adjustments.copy(fade = v)) }),
        FloatParamSpec("vibrance", "自然饱和", "自然饱和度 -1.0~+1.0", DarkroomLockDomain.COLOR, -1f, 1f, 0f, getter = { it.adjustments.vibrance }, setter = { s, v -> s.copy(adjustments = s.adjustments.copy(vibrance = v)) }),
        FloatParamSpec("saturation", "饱和", "饱和度 -1.0~+1.0", DarkroomLockDomain.COLOR, -1f, 1f, 0f, getter = { it.adjustments.saturation }, setter = { s, v -> s.copy(adjustments = s.adjustments.copy(saturation = v)) }),
        FloatParamSpec("chromaNoise", "降彩噪", "CIELAB 去彩噪 0.0~1.0", DarkroomLockDomain.TONE, 0f, 1f, 0f, format = ParamFormat.PERCENT, getter = { it.adjustments.chromaNoise }, setter = { s, v -> s.copy(adjustments = s.adjustments.copy(chromaNoise = v)) }),
        FloatParamSpec("sharpness", "锐化", "锐化 0.0~1.0", DarkroomLockDomain.TONE, 0f, 1f, 0f, format = ParamFormat.PERCENT, getter = { it.adjustments.sharpness }, setter = { s, v -> s.copy(adjustments = s.adjustments.copy(sharpness = v)) }),

        // Film & CCD Physics
        FloatParamSpec("grainScale", "颗粒", "银盐颗粒/CCD 彩噪 0.0~3.0", DarkroomLockDomain.PHYSICS, 0f, 3.0f, 1f, 0.04f, ParamFormat.PERCENT, getter = { it.grainScale }, setter = { s, v -> s.copy(grainScale = v) }),
        FloatParamSpec("grainSize", "粒径", "颗粒/噪点粗细 0.5~3.0", DarkroomLockDomain.PHYSICS, 0.5f, 3.0f, 1f, 0.04f, ParamFormat.PERCENT, getter = { it.grainSize }, setter = { s, v -> s.copy(grainSize = v) }),
        FloatParamSpec("halationScale", "红晕", "高光红晕/溢出 0.0~3.0", DarkroomLockDomain.PHYSICS, 0f, 3.0f, 1f, 0.04f, ParamFormat.PERCENT, getter = { it.halationScale }, setter = { s, v -> s.copy(halationScale = v) }),
        FloatParamSpec("halationThreshold", "光晕阈值", "光晕/满阱阈值 -0.60~+0.60", DarkroomLockDomain.PHYSICS, -0.60f, 0.60f, 0f, 0.04f, ParamFormat.SIGNED_100, getter = { it.halationThreshold }, setter = { s, v -> s.copy(halationThreshold = v) }),
        FloatParamSpec("bloomScale", "柔光", "高光柔光 0.0~3.0", DarkroomLockDomain.PHYSICS, 0f, 3.0f, 0f, 0.04f, ParamFormat.PERCENT, getter = { it.bloomScale }, setter = { s, v -> s.copy(bloomScale = v) }),
        FloatParamSpec("vignetteScale", "暗角", "镜头暗角 0.0~3.0", DarkroomLockDomain.PHYSICS, 0f, 3.0f, 1f, 0.04f, ParamFormat.PERCENT, getter = { it.vignetteScale }, setter = { s, v -> s.copy(vignetteScale = v) }),
        FloatParamSpec("lightLeakStrength", "漏光", "物理漏光强度 0.0~1.0", DarkroomLockDomain.LIGHT_LEAK, 0f, 1f, 0f, 0.04f, ParamFormat.PERCENT, getter = { it.lightLeakStrength }, setter = { s, v -> s.copy(lightLeakStrength = v) }),

        // Portrait (warp flags enforce AI guardrail!)
        FloatParamSpec("smooth", "轻磨皮", "人像轻磨皮 0.0~0.35（AI 上限 0.35；手动可达 1.0）", DarkroomLockDomain.PORTRAIT, 0f, 1f, 0f, 0.02f, ParamFormat.PERCENT, getter = { it.adjustments.smooth }, setter = { s, v -> s.copy(adjustments = s.adjustments.copy(smooth = v)) }),
        FloatParamSpec("slim", "自然瘦脸", "自然瘦脸 0.0~1.0（仅手动）", DarkroomLockDomain.PORTRAIT, 0f, 1f, 0f, 0.02f, ParamFormat.PERCENT, isPortraitWarp = true, includeInToolSchema = false, getter = { it.adjustments.slim }, setter = { s, v -> s.copy(adjustments = s.adjustments.copy(slim = v)) }),
        FloatParamSpec("jawTrim", "收下颌", "收下颌线 0.0~1.0（仅手动）", DarkroomLockDomain.PORTRAIT, 0f, 1f, 0f, 0.02f, ParamFormat.PERCENT, isPortraitWarp = true, includeInToolSchema = false, getter = { it.adjustments.jawTrim }, setter = { s, v -> s.copy(adjustments = s.adjustments.copy(jawTrim = v)) }),
        FloatParamSpec("waist", "收腰", "局部收腰 0.0~1.0（仅手动）", DarkroomLockDomain.PORTRAIT, 0f, 1f, 0f, 0.02f, ParamFormat.PERCENT, isPortraitWarp = true, includeInToolSchema = false, getter = { it.adjustments.waist }, setter = { s, v -> s.copy(adjustments = s.adjustments.copy(waist = v)) }),
        FloatParamSpec("waistX", "腰部横位置", "收腰中心横坐标 0..1", DarkroomLockDomain.PORTRAIT, 0f, 1f, 0.5f, includeInToolSchema = false, includeInDiff = false, editableInDial = false, getter = { it.adjustments.waistX }, setter = { s, v -> s.copy(adjustments = s.adjustments.copy(waistX = v)) }),
        FloatParamSpec("waistY", "腰部纵位置", "收腰中心纵坐标 0..1", DarkroomLockDomain.PORTRAIT, 0f, 1f, 0.6f, includeInToolSchema = false, includeInDiff = false, editableInDial = false, getter = { it.adjustments.waistY }, setter = { s, v -> s.copy(adjustments = s.adjustments.copy(waistY = v)) }),

        // Crop / Frame internal pan
        FloatParamSpec("ratio", "构图", "构图比例: 0原幅, 1.0方幅, 0.8四比五, 1.5三比二, 1.777十六比九", DarkroomLockDomain.CROP, 0f, 3f, 0f, 0.01f, ParamFormat.RATIO, editableInDial = false, getter = { it.adjustments.ratio }, setter = { s, v -> s.copy(adjustments = s.adjustments.copy(ratio = v)) }),
        FloatParamSpec("zoom", "裁切缩放", "构图缩放 1.0~10.0", DarkroomLockDomain.CROP, 1f, 10f, 1f, 0.02f, ParamFormat.MULTIPLIER, includeInToolSchema = false, getter = { it.adjustments.zoom }, setter = { s, v -> s.copy(adjustments = s.adjustments.copy(zoom = v)) }),
        FloatParamSpec("x", "构图横向", "构图横向偏移 -1..1", DarkroomLockDomain.CROP, -1f, 1f, 0f, includeInToolSchema = false, includeInDiff = false, editableInDial = false, getter = { it.adjustments.x }, setter = { s, v -> s.copy(adjustments = s.adjustments.copy(x = v)) }),
        FloatParamSpec("y", "构图纵向", "构图纵向偏移 -1..1", DarkroomLockDomain.CROP, -1f, 1f, 0f, includeInToolSchema = false, includeInDiff = false, editableInDial = false, getter = { it.adjustments.y }, setter = { s, v -> s.copy(adjustments = s.adjustments.copy(y = v)) }),
        FloatParamSpec("frameX", "框内横向", "边框内横向偏移 -1..1", DarkroomLockDomain.FRAME, -1f, 1f, 0f, includeInToolSchema = false, includeInDiff = false, editableInDial = false, getter = { it.adjustments.frameX }, setter = { s, v -> s.copy(adjustments = s.adjustments.copy(frameX = v)) }),
        FloatParamSpec("frameY", "框内纵向", "边框内纵向偏移 -1..1", DarkroomLockDomain.FRAME, -1f, 1f, 0f, includeInToolSchema = false, includeInDiff = false, editableInDial = false, getter = { it.adjustments.frameY }, setter = { s, v -> s.copy(adjustments = s.adjustments.copy(frameY = v)) }),
        FloatParamSpec("frameZoom", "框内缩放", "边框内缩放 1..2.5", DarkroomLockDomain.FRAME, 1f, 2.5f, 1f, includeInToolSchema = false, includeInDiff = false, editableInDial = false, getter = { it.adjustments.frameZoom }, setter = { s, v -> s.copy(adjustments = s.adjustments.copy(frameZoom = v)) }),
    )

    private val byKey: Map<String, FloatParamSpec> = floatParams.associateBy { it.key }

    fun specFor(key: String): FloatParamSpec? = byKey[key]

    fun domainForKey(key: String): DarkroomLockDomain? = when {
        key == "film" || key == "filmIndex" || key == "bwFilter" -> DarkroomLockDomain.FILM
        key.startsWith("hsl_") || key == "orangeSat" -> DarkroomLockDomain.HSL
        key == "lightLeakStyle" -> DarkroomLockDomain.LIGHT_LEAK
        key == "frameStyle" || key == "dateStampEnabled" -> DarkroomLockDomain.FRAME
        key == "printPaper" -> DarkroomLockDomain.PAPER
        else -> byKey[key]?.domain
    }

    /** Build unified JSON Schema `properties` object for both OpenAI Tool Calling & MCP Server. */
    fun buildSettingsSchemaProperties(includeCommitLabel: Boolean = false, includePortraitWarp: Boolean = false): JsonObject =
        buildJsonObject {
            if (includeCommitLabel) {
                putJsonObject("commitLabel") {
                    put("type", "string")
                    put("description", "简短2-6字版本名，如 暖金v1、清透400H、宝丽来夕阳")
                }
            }
            putJsonObject("filmKey") {
                put("type", "string")
                put("description", "胶片或老 CCD key（0..31 胶片，32..42 共 ${BuiltinFilmStocks.count { it.isCcd }} 款 CCD），如 sf_portra400, sf_gold200, sf_pro400h, cinestill800t, classic_neg, trix400, ccd_panasonic_lx3, ccd_leica_m9")
            }
            putJsonObject("filmIndex") {
                put("type", "integer")
                put("description", "可选数字索引：0..${BuiltinFilmStocks.maxOf { it.index }}（-1 为自定义 .cube）")
            }
            putJsonObject("printPaper") {
                put("type", "string")
                put("description", PrintPaperProfile.entries.joinToString(", ") { it.name })
            }
            putJsonObject("frameStyle") {
                put("type", "string")
                put("description", FilmFrameStyle.entries.joinToString(", ") { it.name })
            }
            putJsonObject("lightLeakStyle") {
                put("type", "string")
                put("description", LightLeakStyle.entries.joinToString(", ") { it.name })
            }
            putJsonObject("bwFilter") {
                put("type", "string")
                put("description", BwColorFilter.entries.joinToString(", ") { it.name })
            }
            putJsonObject("dateStampEnabled") {
                put("type", "boolean")
                put("description", "复古石英日期印开关")
            }
            for (spec in floatParams) {
                if (!spec.includeInToolSchema && !(includePortraitWarp && spec.isPortraitWarp)) continue
                putJsonObject(spec.key) {
                    put("type", "number")
                    put("description", spec.description)
                }
            }
            putJsonObject("skippedFaceIndices") {
                put("type", "array")
                put("description", "多人合影时跳过不精修的人脸 0-based 序号列表，例如 [1, 3]")
                putJsonObject("items") { put("type", "integer") }
            }
            putJsonObject("hslBand") {
                put("type", "string")
                put("description", "6色HSL: RED, ORANGE(肤色), YELLOW, GREEN, BLUE, PURPLE")
            }
            putJsonObject("hslHue") { put("type", "number"); put("description", "-1.0~+1.0") }
            putJsonObject("hslSat") { put("type", "number"); put("description", "-1.0~+1.0") }
            putJsonObject("hslLum") { put("type", "number"); put("description", "-1.0~+1.0") }
        }

    /** Append nested properties directly into a DSL [JsonObjectBuilder]. */
    fun JsonObjectBuilder.putSettingsSchemaObject(includeCommitLabel: Boolean = false, includePortraitWarp: Boolean = false) {
        put("type", "object")
        put("properties", buildSettingsSchemaProperties(includeCommitLabel, includePortraitWarp))
    }

    /**
     * Unified safe patcher for AI Agent, MCP Server, LiveCanvasBridge, and batch overrides.
     * Strict `isFinite()` enforcement prevents NaN from ever reaching the C++ engine.
     * Hard guardrail: AI paths keep [allowPortraitWarp] = false and [maxSmooth] = 0.35f.
     */
    fun patchSettingsFromJson(
        cur: DevelopSettings,
        args: JsonObject,
        filmStocks: List<FilmStock> = BuiltinFilmStocks,
        allowPortraitWarp: Boolean = false,
        maxSmooth: Float = 0.35f,
        strictEnums: Boolean = false
    ): Pair<DevelopSettings, List<String>> {
        var s = sanitize(cur)
        val notes = mutableListOf<String>()

        args.optStr("filmKey")?.let { fk ->
            val st = filmStocks.firstOrNull {
                it.key.equals(fk, true) || it.shortName.equals(fk, true) || it.displayName.equals(fk, true)
            }
            if (st != null) {
                s = s.copy(filmIndex = st.index); notes += st.shortName
            } else if (strictEnums) {
                throw IllegalArgumentException("未知胶片/CCD key: $fk")
            } else {
                notes += "未识别胶片($fk)"
            }
        } ?: args.optInt("filmIndex")?.let { idx ->
            if (idx == -1 || filmStocks.any { it.index == idx }) {
                s = s.copy(filmIndex = idx)
                notes += filmStocks.firstOrNull { it.index == idx }?.shortName ?: "自定义LUT"
            } else if (strictEnums) {
                throw IllegalArgumentException("非法 filmIndex: $idx")
            }
        }

        args.optStr("printPaper")?.let { p ->
            val m = PrintPaperProfile.entries.firstOrNull { it.name.equals(p, true) || it.shortLabel == p }
            if (m != null) { s = s.copy(printPaper = m); notes += m.shortLabel }
            else if (strictEnums) throw IllegalArgumentException("未知相纸: $p")
            else notes += "未识别相纸($p)"
        }
        args.optStr("frameStyle")?.let { f ->
            val m = FilmFrameStyle.entries.firstOrNull { it.name.equals(f, true) || it.shortLabel == f }
            if (m != null) { s = s.copy(frameStyle = m); notes += m.shortLabel }
            else if (strictEnums) throw IllegalArgumentException("未知边框: $f")
            else notes += "未识别边框($f)"
        }
        args.optStr("lightLeakStyle")?.let { l ->
            val m = LightLeakStyle.entries.firstOrNull { it.name.equals(l, true) || it.label == l }
            if (m != null) {
                val amt = args.optFloat("lightLeakStrength")?.coerceIn(0f, 1f)
                    ?: if (m == LightLeakStyle.NONE) 0f else s.lightLeakStrength.coerceAtLeast(0.55f)
                s = s.copy(lightLeakStyle = m, lightLeakStrength = amt)
                notes += m.label
            } else if (strictEnums) throw IllegalArgumentException("未知漏光: $l")
            else notes += "未识别漏光($l)"
        }
        args.optStr("bwFilter")?.let { b ->
            val m = BwColorFilter.entries.firstOrNull { it.name.equals(b, true) }
            if (m != null) { s = s.copy(bwFilter = m); notes += m.label }
            else if (strictEnums) throw IllegalArgumentException("未知黑白滤镜: $b")
            else notes += "未识别滤镜($b)"
        }
        args.optBool("dateStampEnabled")?.let { v ->
            s = s.copy(dateStampEnabled = v)
            notes += if (v) "开日期印" else "关日期印"
        }

        var blockedPortrait = false
        for (spec in floatParams) {
            if (spec.key == "lightLeakStrength" && args.optStr("lightLeakStyle") != null) continue
            val raw = args.optFloat(spec.key) ?: continue
            if (spec.isPortraitWarp && !allowPortraitWarp) {
                blockedPortrait = true
                continue
            }
            val upper = if (spec.key == "smooth") minOf(spec.max, maxSmooth.coerceIn(0f, 1f)) else spec.max
            val clamped = raw.coerceIn(spec.min, upper)
            s = spec.setter(s, clamped)
            if (spec.includeInDiff && spec.key !in setOf("whites", "blacks", "brightness", "vibrance", "sharpness")) {
                notes += "${spec.label} ${spec.formatValue(clamped)}"
            }
        }
        if (blockedPortrait) notes += "已按护栏跳过人脸/身形变形参数"

        (args["skippedFaceIndices"] as? JsonArray)?.let { arr ->
            val skipSet = arr.mapNotNull { (it as? JsonPrimitive)?.intOrNull }.filter { it in 0..15 }.toSet()
            s = s.copy(adjustments = s.adjustments.copy(skippedFaceIndices = skipSet))
            notes += if (skipSet.isEmpty()) "全脸精修" else "跳过人脸${skipSet.map { it + 1 }}"
        }

        args.optStr("hslBand")?.let { bandStr ->
            val band = HslBand.entries.firstOrNull { it.name.equals(bandStr, true) || it.label.contains(bandStr, true) }
            if (band != null) {
                val oldCh = s.adjustments.hsl.channel(band)
                val nextCh = oldCh.copy(
                    hue = args.optFloat("hslHue")?.coerceIn(-1f, 1f) ?: oldCh.hue,
                    sat = args.optFloat("hslSat")?.coerceIn(-1f, 1f) ?: oldCh.sat,
                    lum = args.optFloat("hslLum")?.coerceIn(-1f, 1f) ?: oldCh.lum
                )
                s = s.copy(adjustments = s.adjustments.copy(hsl = s.adjustments.hsl.withChannel(band, nextCh)))
                notes += "HSL·${band.label}"
            } else if (strictEnums) {
                throw IllegalArgumentException("未知 HSL 色带: $bandStr")
            } else {
                notes += "未识别HSL色带($bandStr)"
            }
        }

        // Also support structured nested `hsl` object when MCP passes per-band values directly
        (args["hsl"] as? JsonObject)?.let { hslObj ->
            var hsl = s.adjustments.hsl
            for (band in HslBand.entries) {
                val bandObj = (hslObj[band.name.lowercase(Locale.US)] ?: hslObj[band.name]) as? JsonObject ?: continue
                val curCh = hsl.channel(band)
                hsl = hsl.withChannel(
                    band,
                    curCh.copy(
                        hue = bandObj.optFloat("hue")?.coerceIn(-1f, 1f) ?: curCh.hue,
                        sat = bandObj.optFloat("sat")?.coerceIn(-1f, 1f) ?: curCh.sat,
                        lum = bandObj.optFloat("lum")?.coerceIn(-1f, 1f) ?: curCh.lum
                    )
                )
            }
            s = s.copy(adjustments = s.adjustments.copy(hsl = hsl))
        }

        return sanitize(s) to notes
    }

    /** Sanitize untrusted [DevelopSettings] from recipes, QR codes, LAN headers, or MCP calls. */
    fun sanitize(raw: DevelopSettings?): DevelopSettings {
        var s = raw ?: return DevelopSettings()
        val ra = s.adjustments
        val safeStrokes = ra.liquifyStrokes
            .filter { it.startX.isFinite() && it.startY.isFinite() && it.endX.isFinite() && it.endY.isFinite() }
            .take(64)
            .map {
                LiquifyStroke(
                    startX = it.startX.coerceIn(0f, 1f),
                    startY = it.startY.coerceIn(0f, 1f),
                    endX = it.endX.coerceIn(0f, 1f),
                    endY = it.endY.coerceIn(0f, 1f),
                    radius = (if (it.radius.isFinite()) it.radius else 0.12f).coerceIn(0.02f, 0.30f),
                    strength = (if (it.strength.isFinite()) it.strength else 0.60f).coerceIn(0.05f, 1.0f)
                )
            }
        fun safeCh(ch: HslChannel) = HslChannel(
            hue = (if (ch.hue.isFinite()) ch.hue else 0f).coerceIn(-1f, 1f),
            sat = (if (ch.sat.isFinite()) ch.sat else 0f).coerceIn(-1f, 1f),
            lum = (if (ch.lum.isFinite()) ch.lum else 0f).coerceIn(-1f, 1f)
        )
        val safeHsl = HslAdjustments(
            red = safeCh(ra.hsl.red),
            orange = safeCh(ra.hsl.orange),
            yellow = safeCh(ra.hsl.yellow),
            green = safeCh(ra.hsl.green),
            blue = safeCh(ra.hsl.blue),
            purple = safeCh(ra.hsl.purple)
        )
        // Always null out untrusted customPngPath when sanitizing imported settings.
        val rd = s.diyFrame
        val safeDiy = DiyFrameConfig(
            backdrop = rd.backdrop,
            aspect = rd.aspect,
            paddingFraction = (if (rd.paddingFraction.isFinite()) rd.paddingFraction else 0.06f).coerceIn(0.02f, 0.18f),
            bottomBoost = (if (rd.bottomBoost.isFinite()) rd.bottomBoost else 0.09f).coerceIn(0f, 0.22f),
            cornerRadiusFraction = (if (rd.cornerRadiusFraction.isFinite()) rd.cornerRadiusFraction else 0f).coerceIn(0f, 0.08f),
            showShadow = rd.showShadow,
            showCamera = rd.showCamera,
            showExif = rd.showExif,
            showFilm = rd.showFilm,
            showDate = rd.showDate,
            customPngPath = null
        )
        val safeFilmIdx = if (s.filmIndex == -1 || s.filmIndex in BuiltinFilmStocks.indices || BuiltinFilmStocks.any { it.index == s.filmIndex }) s.filmIndex else 0
        s = s.copy(
            filmIndex = safeFilmIdx,
            adjustments = ra.copy(
                liquifyStrokes = safeStrokes,
                skippedFaceIndices = ra.skippedFaceIndices.filter { it in 0..15 }.toSet(),
                hsl = safeHsl
            ),
            diyFrame = safeDiy
        )
        for (spec in floatParams) {
            s = spec.setter(s, spec.clamp(spec.getter(s)))
        }
        return s
    }

    fun computeDiffChips(
        prev: DevelopSettings,
        next: DevelopSettings,
        filmStocks: List<FilmStock> = BuiltinFilmStocks
    ): List<ParamDiffChip> {
        val out = mutableListOf<ParamDiffChip>()
        if (prev.filmIndex != next.filmIndex) {
            val st = filmStocks.firstOrNull { it.index == next.filmIndex }
            out += ParamDiffChip("film", st?.shortName ?: "胶片", "胶片", 0f, 0f, 1f, editable = false, removable = false)
        }
        if (prev.bwFilter != next.bwFilter && next.bwFilter != BwColorFilter.NONE) {
            out += ParamDiffChip("bwFilter", next.bwFilter.label, "滤镜", 1f, 0f, 1f, editable = false, removable = true)
        }
        for (spec in floatParams) {
            if (!spec.includeInDiff) continue
            val pv = spec.getter(prev)
            val nv = spec.getter(next)
            if (spec.key == "lightLeakStrength") {
                if (prev.lightLeakStyle != next.lightLeakStyle || abs(pv - nv) > spec.diffThreshold) {
                    if (next.lightLeakStyle != LightLeakStyle.NONE && nv > 0.01f) {
                        out += ParamDiffChip(spec.key, next.lightLeakStyle.label, spec.formatValue(nv), nv, spec.min, spec.max)
                    }
                }
                continue
            }
            if (abs(pv - nv) > spec.diffThreshold) {
                if (spec.min == 0f && spec.defaultValue == 0f && nv <= 0.01f && spec.key in setOf("smooth", "slim", "jawTrim", "waist", "zoom")) continue
                out += ParamDiffChip(
                    key = spec.key,
                    label = spec.label,
                    valueText = spec.formatValue(nv),
                    currentValue = nv,
                    minValue = spec.min,
                    maxValue = if (spec.key == "zoom") 3f else spec.max,
                    editable = spec.editableInDial,
                    removable = true
                )
            }
        }
        if (prev.frameStyle != next.frameStyle && next.frameStyle != FilmFrameStyle.NONE) {
            out += ParamDiffChip("frameStyle", next.frameStyle.shortLabel, "边框", 1f, 0f, 1f, editable = false, removable = true)
        }
        if (prev.printPaper != next.printPaper && next.printPaper != PrintPaperProfile.STANDARD) {
            out += ParamDiffChip("printPaper", next.printPaper.shortLabel, "相纸", 1f, 0f, 1f, editable = false, removable = true)
        }
        if (prev.dateStampEnabled != next.dateStampEnabled) {
            out += ParamDiffChip("dateStampEnabled", "日期印", if (next.dateStampEnabled) "开" else "关", if (next.dateStampEnabled) 1f else 0f, 0f, 1f, editable = false, removable = true)
        }
        for (band in HslBand.entries) {
            val pb = prev.adjustments.hsl.channel(band)
            val nb = next.adjustments.hsl.channel(band)
            if (abs(pb.hue - nb.hue) > 0.02f) {
                out += ParamDiffChip("hsl_${band.name}_hue", "${band.label}色相", "%+.0f".format(Locale.US, nb.hue * 100f), nb.hue, -1f, 1f)
            }
            if (abs(pb.sat - nb.sat) > 0.02f) {
                out += ParamDiffChip("hsl_${band.name}_sat", "${band.label}饱和", "%+.0f".format(Locale.US, nb.sat * 100f), nb.sat, -1f, 1f)
            }
            if (abs(pb.lum - nb.lum) > 0.02f) {
                out += ParamDiffChip("hsl_${band.name}_lum", "${band.label}明度", "%+.0f".format(Locale.US, nb.lum * 100f), nb.lum, -1f, 1f)
            }
        }
        return out.take(16)
    }

    fun applyParamTweak(cur: DevelopSettings, key: String, value: Float): Pair<DevelopSettings, String> {
        if (key == "orangeSat") return applyParamTweak(cur, "hsl_ORANGE_sat", value)
        if (key.startsWith("hsl_")) {
            val parts = key.split('_')
            val band = parts.getOrNull(1)?.let { n -> HslBand.entries.firstOrNull { it.name.equals(n, true) } }
            val field = parts.getOrNull(2)?.lowercase(Locale.US)
            if (band != null && field != null) {
                val clamped = (if (value.isFinite()) value else 0f).coerceIn(-1f, 1f)
                val ch = cur.adjustments.hsl.channel(band)
                val nextCh = when (field) {
                    "hue" -> ch.copy(hue = clamped)
                    "sat" -> ch.copy(sat = clamped)
                    "lum" -> ch.copy(lum = clamped)
                    else -> ch
                }
                val lbl = when (field) { "hue" -> "色相"; "sat" -> "饱和"; else -> "明度" }
                return cur.copy(adjustments = cur.adjustments.copy(hsl = cur.adjustments.hsl.withChannel(band, nextCh))) to
                    "${band.label}$lbl %+.0f".format(Locale.US, clamped * 100f)
            }
        }
        val spec = byKey[key] ?: return cur to key
        val clamped = spec.clamp(value)
        return spec.setter(cur, clamped) to "${spec.label} ${spec.formatValue(clamped)}"
    }

    fun stripParam(cur: DevelopSettings, key: String): Pair<DevelopSettings, String> {
        if (key == "orangeSat") return stripParam(cur, "hsl_ORANGE_sat")
        if (key.startsWith("hsl_")) {
            val parts = key.split('_')
            val band = parts.getOrNull(1)?.let { n -> HslBand.entries.firstOrNull { it.name.equals(n, true) } }
            val field = parts.getOrNull(2)?.lowercase(Locale.US)
            if (band != null && field != null) {
                val ch = cur.adjustments.hsl.channel(band)
                val nextCh = when (field) {
                    "hue" -> ch.copy(hue = 0f)
                    "sat" -> ch.copy(sat = 0f)
                    "lum" -> ch.copy(lum = 0f)
                    else -> HslChannel()
                }
                return cur.copy(adjustments = cur.adjustments.copy(hsl = cur.adjustments.hsl.withChannel(band, nextCh))) to "还原${band.label}色"
            }
        }
        return when (key) {
            "bwFilter" -> cur.copy(bwFilter = BwColorFilter.NONE) to "关闭黑白滤镜"
            "frameStyle" -> cur.copy(frameStyle = FilmFrameStyle.NONE) to "移除边框"
            "printPaper" -> cur.copy(printPaper = PrintPaperProfile.STANDARD) to "恢复标准相纸"
            "dateStampEnabled" -> cur.copy(dateStampEnabled = false) to "关闭日期印"
            "lightLeakStrength" -> cur.copy(lightLeakStyle = LightLeakStyle.NONE, lightLeakStrength = 0f) to "关闭漏光"
            "ratio" -> cur.copy(adjustments = cur.adjustments.copy(ratio = 0f, x = 0f, y = 0f, zoom = 1f)) to "恢复原幅构图"
            else -> {
                val spec = byKey[key] ?: return cur to "未改动"
                spec.setter(cur, spec.defaultValue) to "还原${spec.label}"
            }
        }
    }

    fun formatChipValue(key: String, value: Float): String {
        val spec = byKey[key] ?: return "%+.0f".format(Locale.US, value * 100f)
        return spec.formatValue(value)
    }
}
