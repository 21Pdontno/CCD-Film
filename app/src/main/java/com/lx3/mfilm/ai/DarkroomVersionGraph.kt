package com.lx3.mfilm.ai

import com.lx3.mfilm.model.BuiltinFilmStocks
import com.lx3.mfilm.model.DevelopSettings
import com.lx3.mfilm.model.FilmFrameStyle
import com.lx3.mfilm.model.FilmStock
import com.lx3.mfilm.model.HslBand
import com.lx3.mfilm.model.LightLeakStyle
import com.lx3.mfilm.model.PrintPaperProfile
import java.util.Locale
import java.util.UUID
import kotlin.math.abs

/**
 * Tactile editable parameter pill shown inside an AI Darkroom Commit card.
 * Tapping selects it for the Leica optical tick dial; tapping × strips that single change cleanly.
 */
data class ParamDiffChip(
    val key: String,
    val label: String,
    val valueText: String,
    val currentValue: Float = 0f,
    val minValue: Float = -1f,
    val maxValue: Float = 1f,
    val editable: Boolean = true,
    val removable: Boolean = true
)

/**
 * One real C++-rendered branch candidate inside the A/B/C Darkroom Proofing Lightbox.
 */
data class LookProposal(
    val letter: String,          // "A", "B", "C"
    val title: String,           // e.g. "暖金 Gold"
    val subtitle: String,        // e.g. "暖金奶油 · 颗粒1.2"
    val settings: DevelopSettings,
    val snapshotPath: String? = null
)

/**
 * One photo inside a human-in-the-loop Smart Batch Plan (Contact Sheet Review Grid).
 */
data class BatchProposalItem(
    val photoKey: String,
    val baseName: String,
    val bucket: String,          // e.g. "过曝压光", "人像微调", "风景统一"
    val deltaSummary: String,    // e.g. "过曝 · -0.58 EV"
    val proposedSettings: DevelopSettings,
    val rating: Int? = null,
    val included: Boolean = true
)

data class BatchPlanProposal(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val summary: String,
    val items: List<BatchProposalItem> = emptyList(),
    val applyBalanceGroup: Boolean = false,
    val targetRating: Int? = null,
    val generateCollage: Boolean = false,
    val burgundyCollage: Boolean = true,
    val appliedCommitId: String? = null,
    val reverted: Boolean = false
) {
    val safeItems: List<BatchProposalItem>
        get() = @Suppress("USELESS_ELVIS") (items ?: emptyList())
}

/**
 * Strict Two-Step Export Confirmation Gate payload.
 * AI can ONLY propose an export — the human must explicitly tap Confirm.
 */
data class ExportProposal(
    val id: String = UUID.randomUUID().toString(),
    val isBatch: Boolean = false,
    val photoCount: Int = 1,
    val versionLabel: String = "",
    val formatSummary: String = "原分辨率 JPEG 95% · 完整 EXIF",
    val targetFolder: String = "Pictures/CCD-Film",
    val includesCollage: Boolean = false,
    val blurryReviewCount: Int = 0,
    val confirmed: Boolean = false
)

/**
 * Immutable Git-style Darkroom Commit node.
 * Supports non-destructive checkout to ANY previous version, automatic branching when editing
 * from an earlier commit (never overwriting prior explorations), and 1-tap atomic batch revert!
 */
data class DarkroomCommit(
    val id: String = "c" + UUID.randomUUID().toString().take(6),
    val shortCode: String = "v1",
    val parentId: String? = null,
    val photoKey: String? = null,
    val label: String = "调色",
    val isOriginal: Boolean = false,
    val isBranch: Boolean = false,
    val isBatch: Boolean = false,
    val settings: DevelopSettings? = null,
    val batchBefore: Map<String, DevelopSettings>? = null,
    val batchAfter: Map<String, DevelopSettings>? = null,
    val batchNullBeforeKeys: Set<String> = emptySet(),
    val snapshotPath: String? = null,
    val diffChips: List<ParamDiffChip> = emptyList(),
    val timestampMs: Long = System.currentTimeMillis()
) {
    val safeDiffChips: List<ParamDiffChip>
        get() = @Suppress("USELESS_ELVIS") (diffChips ?: emptyList())
    val safeBatchNullBeforeKeys: Set<String>
        get() = @Suppress("USELESS_ELVIS") (batchNullBeforeKeys ?: emptySet())
}

object DarkroomVersionUtils {

    /** Compute human-friendly interactive Diff Chips between [prev] and [next] settings. */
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
        if (abs(prev.exposureEv - next.exposureEv) > 0.02f) {
            out += ParamDiffChip("exposureEv", "曝光", "%+.1f EV".format(Locale.US, next.exposureEv), next.exposureEv, -4.0f, 4.0f)
        }
        if (abs(prev.warmth - next.warmth) > 0.015f) {
            out += ParamDiffChip("warmth", "色温", "%+.0f".format(Locale.US, next.warmth * 100f), next.warmth, -1f, 1f)
        }
        if (abs(prev.tint - next.tint) > 0.015f) {
            out += ParamDiffChip("tint", "色调", "%+.0f".format(Locale.US, next.tint * 100f), next.tint, -1f, 1f)
        }
        if (abs(prev.adjustments.highlights - next.adjustments.highlights) > 0.015f) {
            out += ParamDiffChip("highlights", "高光", "%+.0f".format(Locale.US, next.adjustments.highlights * 100f), next.adjustments.highlights, -1f, 1f)
        }
        if (abs(prev.adjustments.shadows - next.adjustments.shadows) > 0.015f) {
            out += ParamDiffChip("shadows", "阴影", "%+.0f".format(Locale.US, next.adjustments.shadows * 100f), next.adjustments.shadows, -1f, 1f)
        }
        if (abs(prev.adjustments.contrast - next.adjustments.contrast) > 0.015f) {
            out += ParamDiffChip("contrast", "对比", "%+.0f".format(Locale.US, next.adjustments.contrast * 100f), next.adjustments.contrast, -1f, 1f)
        }
        if (abs(prev.adjustments.saturation - next.adjustments.saturation) > 0.015f) {
            out += ParamDiffChip("saturation", "饱和", "%+.0f".format(Locale.US, next.adjustments.saturation * 100f), next.adjustments.saturation, -1f, 1f)
        }
        if (abs(prev.grainScale - next.grainScale) > 0.04f) {
            out += ParamDiffChip("grainScale", "颗粒", "${(next.grainScale * 100).toInt()}%", next.grainScale, 0f, 2.2f)
        }
        if (abs(prev.halationScale - next.halationScale) > 0.04f) {
            out += ParamDiffChip("halationScale", "红晕", "${(next.halationScale * 100).toInt()}%", next.halationScale, 0f, 2.5f)
        }
        if (abs(prev.bloomScale - next.bloomScale) > 0.04f) {
            out += ParamDiffChip("bloomScale", "柔光", "${(next.bloomScale * 100).toInt()}%", next.bloomScale, 0f, 1.5f)
        }
        if (prev.safeLightLeakStyle != next.safeLightLeakStyle || abs(prev.lightLeakStrength - next.lightLeakStrength) > 0.04f) {
            if (next.safeLightLeakStyle != LightLeakStyle.NONE && next.lightLeakStrength > 0.01f) {
                out += ParamDiffChip("lightLeakStrength", next.safeLightLeakStyle.label, "${(next.lightLeakStrength * 100).toInt()}%", next.lightLeakStrength, 0f, 1f)
            }
        }
        if (prev.frameStyle != next.frameStyle && next.frameStyle != FilmFrameStyle.NONE) {
            out += ParamDiffChip("frameStyle", next.frameStyle.shortLabel, "边框", 1f, 0f, 1f, editable = false, removable = true)
        }
        if (prev.printPaper != next.printPaper && next.printPaper != PrintPaperProfile.STANDARD) {
            out += ParamDiffChip("printPaper", next.printPaper.shortLabel, "相纸", 1f, 0f, 1f, editable = false, removable = true)
        }
        if (abs(prev.adjustments.smooth - next.adjustments.smooth) > 0.02f && next.adjustments.smooth > 0.01f) {
            out += ParamDiffChip("smooth", "轻磨皮", "${(next.adjustments.smooth * 100).toInt()}%", next.adjustments.smooth, 0f, 1f)
        }
        if (abs(prev.adjustments.slim - next.adjustments.slim) > 0.02f && next.adjustments.slim > 0.01f) {
            out += ParamDiffChip("slim", "自然瘦脸", "${(next.adjustments.slim * 100).toInt()}%", next.adjustments.slim, 0f, 1f)
        }
        val prevOrg = prev.adjustments.safeHsl.orange.sat
        val nextOrg = next.adjustments.safeHsl.orange.sat
        if (abs(prevOrg - nextOrg) > 0.02f) {
            out += ParamDiffChip("orangeSat", "肤色橙", "%+.0f".format(Locale.US, nextOrg * 100f), nextOrg, -1f, 1f)
        }
        return out.take(7)
    }

    /** Apply a human tweak from the Leica optical dial directly to [cur]. */
    fun applyParamTweak(cur: DevelopSettings, key: String, value: Float): Pair<DevelopSettings, String> {
        val a = cur.adjustments
        return when (key) {
            "exposureEv" -> cur.copy(exposureEv = value.coerceIn(-4f, 4f)) to "曝光 %+.1f EV".format(Locale.US, value)
            "warmth" -> cur.copy(warmth = value.coerceIn(-1f, 1f)) to "色温 %+.0f".format(Locale.US, value * 100f)
            "tint" -> cur.copy(tint = value.coerceIn(-1f, 1f)) to "色调 %+.0f".format(Locale.US, value * 100f)
            "highlights" -> cur.copy(adjustments = a.copy(highlights = value.coerceIn(-1f, 1f))) to "高光 %+.0f".format(Locale.US, value * 100f)
            "shadows" -> cur.copy(adjustments = a.copy(shadows = value.coerceIn(-1f, 1f))) to "阴影 %+.0f".format(Locale.US, value * 100f)
            "contrast" -> cur.copy(adjustments = a.copy(contrast = value.coerceIn(-1f, 1f))) to "对比 %+.0f".format(Locale.US, value * 100f)
            "saturation" -> cur.copy(adjustments = a.copy(saturation = value.coerceIn(-1f, 1f))) to "饱和 %+.0f".format(Locale.US, value * 100f)
            "grainScale" -> cur.copy(grainScale = value.coerceIn(0f, 2.2f)) to "颗粒 ${(value * 100).toInt()}%"
            "halationScale" -> cur.copy(halationScale = value.coerceIn(0f, 2.5f)) to "红晕 ${(value * 100).toInt()}%"
            "bloomScale" -> cur.copy(bloomScale = value.coerceIn(0f, 1.5f)) to "柔光 ${(value * 100).toInt()}%"
            "lightLeakStrength" -> cur.copy(lightLeakStrength = value.coerceIn(0f, 1f)) to "漏光 ${(value * 100).toInt()}%"
            "smooth" -> cur.copy(adjustments = a.copy(smooth = value.coerceIn(0f, 1f))) to "轻磨皮 ${(value * 100).toInt()}%"
            "slim" -> cur.copy(adjustments = a.copy(slim = value.coerceIn(0f, 1f))) to "自然瘦脸 ${(value * 100).toInt()}%"
            "jawTrim" -> cur.copy(adjustments = a.copy(jawTrim = value.coerceIn(0f, 1f))) to "收下颌 ${(value * 100).toInt()}%"
            "waist" -> cur.copy(adjustments = a.copy(waist = value.coerceIn(0f, 1f))) to "收腰 ${(value * 100).toInt()}%"
            "orangeSat" -> {
                val org = a.safeHsl.orange.copy(sat = value.coerceIn(-1f, 1f))
                cur.copy(adjustments = a.copy(hsl = a.safeHsl.withChannel(HslBand.ORANGE, org))) to "肤色橙 %+.0f".format(Locale.US, value * 100f)
            }
            else -> cur to key
        }
    }

    /** Strip ONE single AI change cleanly (when user taps × on a Diff Chip). */
    fun stripParam(cur: DevelopSettings, key: String): Pair<DevelopSettings, String> {
        val a = cur.adjustments
        return when (key) {
            "exposureEv" -> cur.copy(exposureEv = 0f) to "取消曝光改动"
            "warmth" -> cur.copy(warmth = 0f) to "取消色温改动"
            "tint" -> cur.copy(tint = 0f) to "取消色调改动"
            "highlights" -> cur.copy(adjustments = a.copy(highlights = 0f)) to "取消高光改动"
            "shadows" -> cur.copy(adjustments = a.copy(shadows = 0f)) to "取消阴影改动"
            "contrast" -> cur.copy(adjustments = a.copy(contrast = 0f)) to "取消对比改动"
            "saturation" -> cur.copy(adjustments = a.copy(saturation = 0f)) to "取消饱和改动"
            "grainScale" -> cur.copy(grainScale = 1f) to "恢复默认颗粒"
            "halationScale" -> cur.copy(halationScale = 0f) to "关闭红晕"
            "bloomScale" -> cur.copy(bloomScale = 0f) to "关闭柔光"
            "lightLeakStrength" -> cur.copy(lightLeakStyle = LightLeakStyle.NONE, lightLeakStrength = 0f) to "关闭漏光"
            "frameStyle" -> cur.copy(frameStyle = FilmFrameStyle.NONE) to "移除边框"
            "printPaper" -> cur.copy(printPaper = PrintPaperProfile.STANDARD) to "恢复标准相纸"
            "smooth" -> cur.copy(adjustments = a.copy(smooth = 0f)) to "关闭磨皮"
            "slim" -> cur.copy(adjustments = a.copy(slim = 0f)) to "关闭瘦脸"
            "jawTrim" -> cur.copy(adjustments = a.copy(jawTrim = 0f)) to "关闭收下颌"
            "waist" -> cur.copy(adjustments = a.copy(waist = 0f)) to "关闭收腰"
            "orangeSat" -> {
                val org = a.safeHsl.orange.copy(sat = 0f)
                cur.copy(adjustments = a.copy(hsl = a.safeHsl.withChannel(HslBand.ORANGE, org))) to "恢复橙色饱和"
            }
            else -> cur to "未改动"
        }
    }

    fun formatChipValue(key: String, value: Float): String = when (key) {
        "exposureEv" -> "%+.1f EV".format(Locale.US, value)
        "grainScale", "halationScale", "bloomScale", "lightLeakStrength", "smooth", "slim", "jawTrim", "waist" -> "${(value * 100).toInt()}%"
        else -> "%+.0f".format(Locale.US, value * 100f)
    }
}
