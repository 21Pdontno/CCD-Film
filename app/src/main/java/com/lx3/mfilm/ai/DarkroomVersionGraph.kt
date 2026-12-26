package com.lx3.mfilm.ai

import com.lx3.mfilm.model.BuiltinFilmStocks
import com.lx3.mfilm.model.DevelopSettings
import com.lx3.mfilm.model.FilmStock
import com.lx3.mfilm.settings.DevelopParameterRegistry
import kotlinx.serialization.Serializable
import java.util.UUID

/**
 * Tactile editable parameter pill shown inside an AI Darkroom Commit card.
 * Tapping selects it for the Leica optical tick dial; tapping × strips that single change cleanly.
 */
@Serializable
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
@Serializable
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
@Serializable
data class BatchProposalItem(
    val photoKey: String,
    val baseName: String,
    val bucket: String,
    val deltaSummary: String,
    val proposedSettings: DevelopSettings,
    val rating: Int? = null,
    val included: Boolean = true
)

@Serializable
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
    val safeItems: List<BatchProposalItem> get() = items
}

/**
 * Strict Two-Step Export Confirmation Gate payload.
 * AI can ONLY propose an export — the human must explicitly tap Confirm.
 */
@Serializable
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
 */
@Serializable
data class DarkroomCommit(
    val id: String = "c" + UUID.randomUUID().toString().take(6),
    val shortCode: String = "v1",
    val parentId: String? = null,
    val photoKey: String? = null,
    val label: String = "调色",
    val author: String = "AI", // "AI" | "HUMAN"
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
    val safeAuthor: String get() = author
    val safeDiffChips: List<ParamDiffChip> get() = diffChips
    val safeBatchNullBeforeKeys: Set<String> get() = batchNullBeforeKeys
}

/** Thin facade delegating all param metadata/diff/tweak/strip math to [DevelopParameterRegistry]. */
object DarkroomVersionUtils {
    fun computeDiffChips(
        prev: DevelopSettings,
        next: DevelopSettings,
        filmStocks: List<FilmStock> = BuiltinFilmStocks
    ): List<ParamDiffChip> = DevelopParameterRegistry.computeDiffChips(prev, next, filmStocks)

    fun applyParamTweak(cur: DevelopSettings, key: String, value: Float): Pair<DevelopSettings, String> =
        DevelopParameterRegistry.applyParamTweak(cur, key, value)

    fun stripParam(cur: DevelopSettings, key: String): Pair<DevelopSettings, String> =
        DevelopParameterRegistry.stripParam(cur, key)

    fun formatChipValue(key: String, value: Float): String =
        DevelopParameterRegistry.formatChipValue(key, value)
}
