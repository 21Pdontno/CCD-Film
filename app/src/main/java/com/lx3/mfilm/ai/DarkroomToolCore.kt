package com.lx3.mfilm.ai

import com.lx3.mfilm.model.BuiltinFilmStocks
import com.lx3.mfilm.model.DevelopSettings
import com.lx3.mfilm.model.FilmFrameStyle
import com.lx3.mfilm.model.LightLeakStyle
import com.lx3.mfilm.model.PrintPaperProfile
import com.lx3.mfilm.settings.DevelopParameterRegistry
import kotlinx.serialization.Serializable
import kotlin.math.abs

/**
 * Single source of truth shared by:
 * 1) In-app DeepSeek Darkroom Agent (Android & Desktop)
 * 2) Desktop MCP Server (McpServer.kt) + Live Canvas Bridge
 *
 * Eliminates catalog count drift ("10 vs 11 CCDs"), unifies parameter lock enforcement,
 * declares MCP-Apps-inspired interactive widget schemas, and stores durable per-project memory.
 */
object DarkroomToolCore {
    val filmCount: Int get() = BuiltinFilmStocks.count { !it.isCustom && !it.isCcd }
    val ccdCount: Int get() = BuiltinFilmStocks.count { it.isCcd }
    val paperCount: Int get() = PrintPaperProfile.entries.size
    val frameCount: Int get() = FilmFrameStyle.entries.size
    val lightLeakCount: Int get() = LightLeakStyle.entries.count { it != LightLeakStyle.NONE }

    fun catalogHeadline(): String =
        "${filmCount} 款内置胶片 · ${ccdCount} 款物理 CCD 机型 · ${paperCount} 款暗房相纸 · ${frameCount} 款边框 · ${lightLeakCount} 款物理漏光"

    /** Apply [candidate] over [current] while strictly honoring user-locked parameter domains. */
    fun applyWithLocks(
        current: DevelopSettings,
        candidate: DevelopSettings,
        lockedDomains: Set<String>
    ): Pair<DevelopSettings, List<String>> {
        if (lockedDomains.isEmpty()) return candidate to emptyList()
        var out = candidate
        val blocked = mutableListOf<String>()
        val curA = current.adjustments
        val nextA = candidate.adjustments

        if (DarkroomLockDomain.FILM.id in lockedDomains && out.filmIndex != current.filmIndex) {
            out = out.copy(filmIndex = current.filmIndex, intensity = current.intensity, bwFilter = current.bwFilter)
            blocked += DarkroomLockDomain.FILM.label
        }
        if (DarkroomLockDomain.EXPOSURE.id in lockedDomains &&
            (abs(out.exposureEv - current.exposureEv) > 1e-4f || abs(out.pushStops - current.pushStops) > 1e-4f)
        ) {
            out = out.copy(exposureEv = current.exposureEv, pushStops = current.pushStops)
            blocked += DarkroomLockDomain.EXPOSURE.label
        }
        if (DarkroomLockDomain.COLOR.id in lockedDomains &&
            (abs(out.warmth - current.warmth) > 1e-4f ||
                abs(out.tint - current.tint) > 1e-4f ||
                abs(nextA.saturation - curA.saturation) > 1e-4f ||
                abs(nextA.vibrance - curA.vibrance) > 1e-4f)
        ) {
            out = out.copy(
                warmth = current.warmth,
                tint = current.tint,
                adjustments = out.adjustments.copy(saturation = curA.saturation, vibrance = curA.vibrance)
            )
            blocked += DarkroomLockDomain.COLOR.label
        }
        if (DarkroomLockDomain.TONE.id in lockedDomains &&
            (abs(nextA.brightness - curA.brightness) > 1e-4f ||
                abs(nextA.brilliance - curA.brilliance) > 1e-4f ||
                abs(nextA.contrast - curA.contrast) > 1e-4f ||
                abs(nextA.highlights - curA.highlights) > 1e-4f ||
                abs(nextA.shadows - curA.shadows) > 1e-4f ||
                abs(nextA.whites - curA.whites) > 1e-4f ||
                abs(nextA.blacks - curA.blacks) > 1e-4f ||
                abs(nextA.clarity - curA.clarity) > 1e-4f ||
                abs(nextA.fade - curA.fade) > 1e-4f ||
                abs(nextA.sharpness - curA.sharpness) > 1e-4f ||
                abs(nextA.chromaNoise - curA.chromaNoise) > 1e-4f)
        ) {
            out = out.copy(
                adjustments = out.adjustments.copy(
                    brightness = curA.brightness,
                    brilliance = curA.brilliance,
                    contrast = curA.contrast,
                    highlights = curA.highlights,
                    shadows = curA.shadows,
                    whites = curA.whites,
                    blacks = curA.blacks,
                    clarity = curA.clarity,
                    fade = curA.fade,
                    sharpness = curA.sharpness,
                    chromaNoise = curA.chromaNoise
                )
            )
            blocked += DarkroomLockDomain.TONE.label
        }
        if (DarkroomLockDomain.HSL.id in lockedDomains && nextA.safeHsl != curA.safeHsl) {
            out = out.copy(adjustments = out.adjustments.copy(hsl = curA.safeHsl))
            blocked += DarkroomLockDomain.HSL.label
        }
        if (DarkroomLockDomain.PHYSICS.id in lockedDomains &&
            (abs(out.grainScale - current.grainScale) > 1e-4f ||
                abs(out.grainSize - current.grainSize) > 1e-4f ||
                abs(out.halationScale - current.halationScale) > 1e-4f ||
                abs(out.bloomScale - current.bloomScale) > 1e-4f ||
                abs(out.vignetteScale - current.vignetteScale) > 1e-4f)
        ) {
            out = out.copy(
                grainScale = current.grainScale,
                grainSize = current.grainSize,
                halationScale = current.halationScale,
                bloomScale = current.bloomScale,
                vignetteScale = current.vignetteScale
            )
            blocked += DarkroomLockDomain.PHYSICS.label
        }
        if (DarkroomLockDomain.LIGHT_LEAK.id in lockedDomains &&
            (out.safeLightLeakStyle != current.safeLightLeakStyle ||
                abs(out.lightLeakStrength - current.lightLeakStrength) > 1e-4f)
        ) {
            out = out.copy(lightLeakStyle = current.safeLightLeakStyle, lightLeakStrength = current.lightLeakStrength)
            blocked += DarkroomLockDomain.LIGHT_LEAK.label
        }
        if (DarkroomLockDomain.PORTRAIT.id in lockedDomains &&
            (abs(nextA.smooth - curA.smooth) > 1e-4f ||
                abs(nextA.slim - curA.slim) > 1e-4f ||
                abs(nextA.jawTrim - curA.jawTrim) > 1e-4f ||
                abs(nextA.waist - curA.waist) > 1e-4f ||
                nextA.safeSkippedFaceIndices != curA.safeSkippedFaceIndices)
        ) {
            out = out.copy(
                adjustments = out.adjustments.copy(
                    smooth = curA.smooth,
                    slim = curA.slim,
                    jawTrim = curA.jawTrim,
                    waist = curA.waist,
                    skippedFaceIndices = curA.safeSkippedFaceIndices
                )
            )
            blocked += DarkroomLockDomain.PORTRAIT.label
        }
        if (DarkroomLockDomain.CROP.id in lockedDomains &&
            (abs(nextA.ratio - curA.ratio) > 1e-4f ||
                abs(nextA.zoom - curA.zoom) > 1e-4f ||
                abs(nextA.x - curA.x) > 1e-4f ||
                abs(nextA.y - curA.y) > 1e-4f)
        ) {
            out = out.copy(
                adjustments = out.adjustments.copy(ratio = curA.ratio, zoom = curA.zoom, x = curA.x, y = curA.y)
            )
            blocked += DarkroomLockDomain.CROP.label
        }
        if (DarkroomLockDomain.FRAME.id in lockedDomains &&
            (out.frameStyle != current.frameStyle || out.dateStampEnabled != current.dateStampEnabled)
        ) {
            out = out.copy(frameStyle = current.frameStyle, dateStampEnabled = current.dateStampEnabled)
            blocked += DarkroomLockDomain.FRAME.label
        }
        if (DarkroomLockDomain.PAPER.id in lockedDomains && out.printPaper != current.printPaper) {
            out = out.copy(printPaper = current.printPaper)
            blocked += DarkroomLockDomain.PAPER.label
        }
        return out to blocked.distinct()
    }

    /** Map a param chip / tweak key to the corresponding editor UI domain via the single ParameterRegistry. */
    fun domainForKey(key: String): DarkroomLockDomain? = DevelopParameterRegistry.domainForKey(key)

    /** Map localized Android/Desktop slider labels to their parameter domain for live AI glow indicators. */
    fun domainForSliderLabel(label: String): DarkroomLockDomain? = when {
        label.contains("强度") && (label.contains("胶片") || label.contains("CCD")) -> DarkroomLockDomain.FILM
        label.contains("曝光") || label.contains("迫冲") -> DarkroomLockDomain.EXPOSURE
        label.contains("色相") || label.contains("饱和") && label.contains("·") || label.contains("明度") && label.contains("·") -> DarkroomLockDomain.HSL
        label.contains("色温") || label.contains("色调") || label.contains("饱和") -> DarkroomLockDomain.COLOR
        label.contains("高光") && !label.contains("溢出") && !label.contains("红晕") && !label.contains("柔光") ||
            label.contains("阴影") || label.contains("白色") || label.contains("黑色") ||
            label.contains("对比") || label.contains("亮度") || label.contains("光感") ||
            label.contains("清晰") || label.contains("褪色") || label.contains("锐化") || label.contains("降噪") -> DarkroomLockDomain.TONE
        label.contains("颗粒") || label.contains("噪点") || label.contains("红晕") || label.contains("溢出") ||
            label.contains("柔光") || label.contains("暗角") -> DarkroomLockDomain.PHYSICS
        label.contains("漏光") -> DarkroomLockDomain.LIGHT_LEAK
        label.contains("磨皮") || label.contains("瘦脸") || label.contains("下颌") || label.contains("收腰") || label.contains("腰部") -> DarkroomLockDomain.PORTRAIT
        label.contains("缩放") -> DarkroomLockDomain.CROP
        else -> null
    }
}

enum class DarkroomLockDomain(val id: String, val label: String) {
    FILM("film", "胶卷"),
    EXPOSURE("exposure", "曝光"),
    COLOR("color", "色温/饱和"),
    TONE("tone", "影调"),
    HSL("hsl", "HSL"),
    PHYSICS("physics", "颗粒/光学"),
    LIGHT_LEAK("light_leak", "漏光"),
    PORTRAIT("portrait", "人像"),
    CROP("crop", "构图"),
    FRAME("frame", "边框"),
    PAPER("paper", "相纸")
}

enum class AgentMode(val id: String, val label: String, val hint: String) {
    DISCUSS("DISCUSS", "探讨", "只聊方向与建议，不动图"),
    ACT("ACT", "共改", "可联动控件实时调图")
}

enum class DarkroomWidgetType(val label: String) {
    FILM_STRIP("选卷带"),
    HSL_WHEEL("6色HSL"),
    FRAME_PAPER("边框相纸"),
    LIGHT_LEAK("物理漏光"),
    CROP_RATIO("构图裁切"),
    HISTOGRAM("直方图诊断"),
    SPLIT_COMPARE("分屏对比")
}

/**
 * Durable per-project aesthetic memory persisted alongside each shooting session.
 * Survives past sliding-window truncation via automatic rolling compaction.
 */
@Serializable
data class ProjectMemoryBrief(
    val theme: String = "",
    val preferredFilms: List<String> = emptyList(),
    val dislikes: List<String> = emptyList(),
    val notes: String = "",
    val rollingSummary: String = "",
    val todoItems: List<String> = emptyList(),
    val compactedMessageCount: Int = 0,
    val compactedUpToSeq: Long = 0L
) {
    val safePreferredFilms: List<String> get() = preferredFilms
    val safeDislikes: List<String> get() = dislikes
    val safeTodoItems: List<String> get() = todoItems

    fun isEmpty(): Boolean =
        theme.isBlank() && safePreferredFilms.isEmpty() && safeDislikes.isEmpty() &&
            notes.isBlank() && rollingSummary.isBlank() && safeTodoItems.isEmpty()

    fun formatForPrompt(): String {
        if (isEmpty()) return ""
        return buildString {
            append("【本项目长期美学记忆（跨天/跨轮永久有效）】")
            if (theme.isNotBlank()) append("\n- 主题基调：$theme")
            if (safePreferredFilms.isNotEmpty()) append("\n- 偏好胶卷/CCD：${safePreferredFilms.joinToString("、")}")
            if (safeDislikes.isNotEmpty()) append("\n- 明确忌口/避雷：${safeDislikes.joinToString("、")}")
            if (notes.isNotBlank()) append("\n- 摄影师备忘：$notes")
            if (safeTodoItems.isNotEmpty()) append("\n- 待办清单：${safeTodoItems.joinToString("；")}")
            if (rollingSummary.isNotBlank()) append("\n- 早期对话压缩摘要：$rollingSummary")
        }
    }
}

/** Real OpenCV histogram snapshot rendered by HistogramDiagnosticWidget. */
data class HistogramData(
    val lumaBins: IntArray = IntArray(32),
    val rBins: IntArray = IntArray(32),
    val gBins: IntArray = IntArray(32),
    val bBins: IntArray = IntArray(32),
    val avgLuma: Double = 0.5,
    val overexposedRatio: Double = 0.0,
    val underexposedRatio: Double = 0.0,
    val colorCastWarm: Double = 0.0,
    val sharpness: Double = 0.0,
    val valid: Boolean = false
)
