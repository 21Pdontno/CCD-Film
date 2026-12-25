package com.lx3.mfilm.ai

import com.lx3.mfilm.model.CameraPhotoItem
import com.lx3.mfilm.settings.PhotoCatalogEntry
import com.lx3.mfilm.settings.photoCatalogKey

data class BurstGroup(
    val best: CameraPhotoItem,
    val bestSharpness: Double,
    val duplicates: List<CameraPhotoItem>
)

data class BurstPickResult(
    val groups: List<BurstGroup>,
    val totalBurstPhotos: Int,
    val updatedEntries: Map<String, PhotoCatalogEntry>
)

/**
 * Deterministic burst-shot picker using OpenCV-computed 8x8 perceptual hashes (aHash Hamming distance)
 * and shooting timestamps. Always non-destructive: weaker duplicates are moved to「待删」for review.
 */
object BurstPicker {
    fun hammingDistance(a: Long, b: Long): Int = java.lang.Long.bitCount(a xor b)

    fun pickBest(
        items: List<CameraPhotoItem>,
        metricsByKey: Map<String, PhotoMetrics>,
        existingEntries: Map<String, PhotoCatalogEntry>,
        maxGapSeconds: Long = 12L,
        maxHamming: Int = 12,
        rateBest: Int = 4,
        markDuplicatesExcluded: Boolean = true
    ): BurstPickResult {
        val sorted = items.sortedWith(compareBy<CameraPhotoItem> { it.lastModified }.thenBy { it.baseName })
        val clusters = mutableListOf<MutableList<CameraPhotoItem>>()

        for (item in sorted) {
            val key = photoCatalogKey(item)
            val m = metricsByKey[key]
            val curCluster = clusters.lastOrNull()
            val prev = curCluster?.lastOrNull()
            val prevM = prev?.let { metricsByKey[photoCatalogKey(it)] }

            val timeClose = prev != null &&
                item.lastModified > 0L && prev.lastModified > 0L &&
                kotlin.math.abs(item.lastModified - prev.lastModified) <= maxGapSeconds * 1000L
            val visuallySimilar = m != null && prevM != null &&
                m.metricsValid && prevM.metricsValid &&
                m.aHash != 0L && m.aHash != -1L && prevM.aHash != 0L && prevM.aHash != -1L &&
                hammingDistance(m.aHash, prevM.aHash) <= maxHamming

            if (curCluster != null && timeClose && visuallySimilar) {
                curCluster.add(item)
            } else {
                clusters.add(mutableListOf(item))
            }
        }

        val burstGroups = mutableListOf<BurstGroup>()
        val updates = LinkedHashMap<String, PhotoCatalogEntry>()

        for (cluster in clusters) {
            if (cluster.size < 2) continue
            val ranked = cluster.sortedByDescending { metricsByKey[photoCatalogKey(it)]?.sharpness ?: 0.0 }
            val best = ranked.first()
            val dupes = ranked.drop(1)
            val bestSharp = metricsByKey[photoCatalogKey(best)]?.sharpness ?: 0.0
            burstGroups.add(BurstGroup(best, bestSharp, dupes))

            val bk = photoCatalogKey(best)
            val bp = existingEntries[bk] ?: PhotoCatalogEntry()
            updates[bk] = bp.copy(rating = maxOf(bp.rating, rateBest), excluded = false)

            if (markDuplicatesExcluded) {
                for (d in dupes) {
                    val dk = photoCatalogKey(d)
                    val dp = existingEntries[dk] ?: PhotoCatalogEntry()
                    updates[dk] = dp.copy(excluded = true)
                }
            }
        }

        return BurstPickResult(
            groups = burstGroups,
            totalBurstPhotos = burstGroups.sumOf { 1 + it.duplicates.size },
            updatedEntries = updates
        )
    }
}
