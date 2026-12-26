package com.lx3.mfilm.settings

import com.lx3.mfilm.ai.PhotoMetrics
import com.lx3.mfilm.model.CameraPhotoItem
import com.lx3.mfilm.model.DevelopSettings
import com.lx3.mfilm.platform.Context
import com.lx3.mfilm.platform.DarkroomDatabaseProvider
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString

/** Stable key per photo across rescans (aligned with Desktop Studio's photoStableKey). */
fun photoCatalogKey(item: CameraPhotoItem): String =
    (item.rawPath ?: item.jpgPath ?: item.localUri?.path ?: item.id).lowercase()

@Serializable
data class PhotoCatalogEntry(
    val rating: Int = 0,               // 0..4
    val excluded: Boolean = false,
    val group: String = "",
    val note: String = "",
    val settings: DevelopSettings? = null,
    val cube: String? = null
)

enum class TriageFilter(val label: String, val folderSlug: String) {
    ALL("全部", ""),
    UNRATED("未评", "未标星"),
    STAR_4("★4", "4星"),
    STAR_3("★3", "3星"),
    STAR_2("★2", "2星"),
    STAR_1("★1", "1星"),
    EXCLUDED("待删", "待删");

    fun matches(entry: PhotoCatalogEntry?): Boolean {
        val e = entry ?: return this == ALL || this == UNRATED
        return when (this) {
            ALL -> !e.excluded
            UNRATED -> !e.excluded && e.rating == 0
            STAR_4 -> !e.excluded && e.rating == 4
            STAR_3 -> !e.excluded && e.rating == 3
            STAR_2 -> !e.excluded && e.rating == 2
            STAR_1 -> !e.excluded && e.rating == 1
            EXCLUDED -> e.excluded
        }
    }
}

/**
 * SQLDelight-backed per-photo catalog & metrics store shared by Android and Desktop.
 * Replaces giant SharedPreferences/DataStore JSON blobs with indexed ACID SQLite rows,
 * and persists background scan metrics from DarkroomScanWorker.
 */
class PhotoCatalogStore(context: Context) {
    private val db = DarkroomDatabaseProvider.get(context)
    private val q = db.darkroomQueries

    init {
        migrateLegacyJsonIfEmpty(context)
    }

    private fun migrateLegacyJsonIfEmpty(context: Context) {
        runCatching {
            val existing = q.selectAllCatalog().executeAsList()
            if (existing.isNotEmpty()) return
            // Read legacy Desktop JSON fallback file if present
            val legacyFile = java.io.File(context.filesDir, "photo_catalog_v1.json")
            if (legacyFile.isFile) {
                val map = DarkroomJson.decodeFromString<Map<String, PhotoCatalogEntry>>(legacyFile.readText(Charsets.UTF_8))
                putAll(map)
            }
        }
    }

    fun loadAll(): Map<String, PhotoCatalogEntry> {
        val out = LinkedHashMap<String, PhotoCatalogEntry>()
        for (row in q.selectAllCatalog().executeAsList()) {
            val settings = row.settings_json?.let { raw ->
                runCatching { DarkroomJson.decodeFromString<DevelopSettings>(raw) }.getOrNull()
            }
            out[row.photo_key] = PhotoCatalogEntry(
                rating = row.rating.toInt(),
                excluded = row.excluded != 0L,
                group = row.grp,
                note = row.note,
                settings = settings,
                cube = row.cube
            )
        }
        return out
    }

    fun put(key: String, entry: PhotoCatalogEntry) {
        val isEmpty = entry.rating == 0 && !entry.excluded && entry.group.isBlank() &&
            entry.note.isBlank() && entry.settings == null && entry.cube == null
        if (isEmpty) {
            q.deleteCatalogEntry(key)
        } else {
            val sJson = entry.settings?.let { DarkroomJson.encodeToString(it) }
            q.upsertCatalogEntry(
                photo_key = key,
                rating = entry.rating.toLong(),
                excluded = if (entry.excluded) 1L else 0L,
                grp = entry.group,
                note = entry.note,
                settings_json = sJson,
                cube = entry.cube,
                updated_at_ms = System.currentTimeMillis()
            )
        }
    }

    fun putAll(updates: Map<String, PhotoCatalogEntry>) {
        if (updates.isEmpty()) return
        db.transaction {
            for ((key, entry) in updates) {
                put(key, entry)
            }
        }
    }

    // --- Persisted OpenCV + YuNet metrics (consumed by DarkroomScanWorker, MainViewModel & AI) ---

    fun saveMetric(metrics: PhotoMetrics, lastModifiedMs: Long = metrics.captureMs) {
        q.upsertMetric(
            photo_key = metrics.key.lowercase(),
            file_name = metrics.baseName,
            last_modified_ms = lastModifiedMs,
            payload_json = DarkroomJson.encodeToString(metrics),
            scanned_at_ms = System.currentTimeMillis()
        )
    }

    fun saveMetrics(list: List<PhotoMetrics>) {
        if (list.isEmpty()) return
        val now = System.currentTimeMillis()
        db.transaction {
            for (m in list) {
                q.upsertMetric(
                    photo_key = m.key.lowercase(),
                    file_name = m.baseName,
                    last_modified_ms = m.captureMs,
                    payload_json = DarkroomJson.encodeToString(m),
                    scanned_at_ms = now
                )
            }
        }
    }

    fun loadAllMetrics(): Map<String, PhotoMetrics> {
        val out = LinkedHashMap<String, PhotoMetrics>()
        for (row in q.selectAllMetrics().executeAsList()) {
            runCatching { DarkroomJson.decodeFromString<PhotoMetrics>(row.payload_json) }
                .getOrNull()
                ?.let { out[row.photo_key] = it }
        }
        return out
    }

    fun loadMetric(key: String): PhotoMetrics? {
        val row = q.selectMetricByKey(key.lowercase()).executeAsOneOrNull() ?: return null
        return runCatching { DarkroomJson.decodeFromString<PhotoMetrics>(row.payload_json) }.getOrNull()
    }
}
