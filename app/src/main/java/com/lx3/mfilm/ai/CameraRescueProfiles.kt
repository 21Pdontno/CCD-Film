package com.lx3.mfilm.ai

import com.lx3.mfilm.model.DevelopSettings

data class CameraRescueProfile(
    val id: String,
    val matchTokens: List<String>,
    val displayName: String,
    val summary: String,
    val highlightTrim: Float,
    val shadowLift: Float,
    val warmthTrim: Float,
    val tintTrim: Float,
    val baseChromaNoise: Float,
    val grainBoost: Float,
    val bloomBoost: Float
)

/**
 * Tailored correction profiles for classic CCD / compact cameras whose quirks
 * modern commercial apps ignore (e.g. LX3 high-ISO green/magenta shadow cast,
 * older Canon/Sony brittle highlights and harsh digital chroma noise).
 */
object CameraRescueProfiles {
    val ALL: List<CameraRescueProfile> = listOf(
        CameraRescueProfile(
            id = "lx3",
            matchTokens = listOf("DMC-LX3", "LX3"),
            displayName = "松下 LX3 救赎档案",
            summary = "修正暗部微绿偏、回收高光过曝余量、高 ISO 洗彩噪换细腻银盐颗粒",
            highlightTrim = -0.32f,
            shadowLift = 0.22f,
            warmthTrim = 0.05f,
            tintTrim = 0.08f,       // gentle magenta counter to LX3 green cast
            baseChromaNoise = 0.22f,
            grainBoost = 0.18f,
            bloomBoost = 0.10f
        ),
        CameraRescueProfile(
            id = "lx5_lx7",
            matchTokens = listOf("DMC-LX5", "DMC-LX7", "LX5", "LX7"),
            displayName = "松下 LX5 / LX7 档案",
            summary = "柔化数码锐度、稳住高光过渡、轻度去青绿偏色",
            highlightTrim = -0.26f,
            shadowLift = 0.18f,
            warmthTrim = 0.04f,
            tintTrim = 0.05f,
            baseChromaNoise = 0.18f,
            grainBoost = 0.12f,
            bloomBoost = 0.08f
        ),
        CameraRescueProfile(
            id = "grd",
            matchTokens = listOf("GR DIGITAL", "GRD", "GX100", "GX200"),
            displayName = "理光 GRD / GX 档案",
            summary = "保留硬朗街头反差的同时压住高光碎白并净化暗部彩噪",
            highlightTrim = -0.30f,
            shadowLift = 0.16f,
            warmthTrim = 0.02f,
            tintTrim = 0.04f,
            baseChromaNoise = 0.28f,
            grainBoost = 0.24f,
            bloomBoost = 0.04f
        ),
        CameraRescueProfile(
            id = "canon_g",
            matchTokens = listOf("POWERSHOT G", "IXUS", "POWERSHOT SD"),
            displayName = "佳能老 G / IXUS 档案",
            summary = "压住佳能老 CCD 易炸的高光白边，柔和过渡并补空气感",
            highlightTrim = -0.36f,
            shadowLift = 0.20f,
            warmthTrim = -0.02f,
            tintTrim = 0.0f,
            baseChromaNoise = 0.20f,
            grainBoost = 0.15f,
            bloomBoost = 0.12f
        ),
        CameraRescueProfile(
            id = "sony_ccd",
            matchTokens = listOf("DSC-F828", "DSC-R1", "DSC-W", "DSC-T", "DSC-RX100"),
            displayName = "索尼老 Cyber-shot / RX 档案",
            summary = "中和冷硬数码味，温和提暖肤色并降低暗部色度噪点",
            highlightTrim = -0.28f,
            shadowLift = 0.24f,
            warmthTrim = 0.09f,
            tintTrim = 0.03f,
            baseChromaNoise = 0.24f,
            grainBoost = 0.16f,
            bloomBoost = 0.10f
        ),
        CameraRescueProfile(
            id = "nikon_ccd",
            matchTokens = listOf("COOLPIX", "D70", "D50", "D40", "D200", "D80"),
            displayName = "尼康老 CCD 档案",
            summary = "保留标志性厚重暗部，轻压黄绿偏并回收高光细节",
            highlightTrim = -0.30f,
            shadowLift = 0.20f,
            warmthTrim = 0.03f,
            tintTrim = 0.06f,
            baseChromaNoise = 0.22f,
            grainBoost = 0.16f,
            bloomBoost = 0.08f
        ),
        CameraRescueProfile(
            id = "generic_ccd",
            matchTokens = emptyList(),
            displayName = "通用老 CCD 救赎",
            summary = "适度回收高光、净化数码彩噪并补细腻银盐颗粒",
            highlightTrim = -0.25f,
            shadowLift = 0.20f,
            warmthTrim = 0.03f,
            tintTrim = 0.02f,
            baseChromaNoise = 0.20f,
            grainBoost = 0.15f,
            bloomBoost = 0.08f
        )
    )

    fun match(cameraModel: String): CameraRescueProfile {
        val upper = cameraModel.uppercase()
        if (upper.isNotBlank()) {
            for (p in ALL) {
                if (p.matchTokens.isNotEmpty() && p.matchTokens.any { it in upper }) return p
            }
        }
        return ALL.last()
    }

    /** Extract ISO integer from an EXIF summary string like "24mm · f/2 · 1/125s · ISO 400". */
    fun parseIso(exifSummary: String): Int {
        val m = Regex("ISO\\s*(\\d+)", RegexOption.IGNORE_CASE).find(exifSummary) ?: return 100
        return m.groupValues[1].toIntOrNull()?.coerceIn(50, 25600) ?: 100
    }

    /**
     * Apply a camera rescue profile with ISO-adaptive chroma-noise → silver-grain conversion.
     * At ISO 80–160 chroma denoise stays subtle; at ISO 400–1600+ it scrubs digital color blotches
     * and replaces them with organic monochrome halide grain.
     */
    fun apply(
        base: DevelopSettings,
        cameraModel: String,
        exifSummary: String,
        isoOverride: Int? = null
    ): Pair<DevelopSettings, CameraRescueProfile> {
        val p = match(cameraModel)
        val iso = (isoOverride ?: parseIso(exifSummary)).coerceIn(50, 25600)
        val isoFactor = when {
            iso <= 160 -> 0.45f
            iso <= 250 -> 0.85f
            iso <= 450 -> 1.25f
            iso <= 900 -> 1.65f
            else -> 2.0f
        }
        val a = base.adjustments
        val next = base.copy(
            warmth = (base.warmth + p.warmthTrim).coerceIn(-1f, 1f),
            tint = (base.tint + p.tintTrim).coerceIn(-1f, 1f),
            grainScale = (base.grainScale + p.grainBoost * isoFactor).coerceIn(0f, 3.0f),
            bloomScale = maxOf(base.bloomScale, p.bloomBoost),
            adjustments = a.copy(
                highlights = (a.highlights + p.highlightTrim).coerceIn(-1f, 1f),
                shadows = (a.shadows + p.shadowLift).coerceIn(-1f, 1f),
                chromaNoise = (a.chromaNoise + p.baseChromaNoise * isoFactor).coerceIn(0f, 0.90f),
                sharpness = (a.sharpness - 0.0f).coerceIn(0f, 1f)
            )
        )
        return next to p
    }
}
