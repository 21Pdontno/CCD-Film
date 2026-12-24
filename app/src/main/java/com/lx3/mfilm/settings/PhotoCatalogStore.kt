package com.lx3.mfilm.settings

import com.google.gson.Gson
import com.lx3.mfilm.model.CameraPhotoItem
import com.lx3.mfilm.model.DevelopSettings
import com.lx3.mfilm.platform.Context

/** Stable key per photo across rescans (aligned with Desktop Studio's photoStableKey). */
fun photoCatalogKey(item: CameraPhotoItem): String =
    (item.rawPath ?: item.jpgPath ?: item.localUri?.path ?: item.id).lowercase()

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
 * Persists per-photo ratings, excluded/trash triage flags, and non-destructive develop settings
 * across both Android (SharedPreferences) and Desktop (DataStore-backed Preferences).
 */
class PhotoCatalogStore(context: Context) {
    private val prefs = context.getSharedPreferences("photo_catalog_v1", Context.MODE_PRIVATE)
    private val gson = Gson()

    fun loadAll(): Map<String, PhotoCatalogEntry> {
        val out = LinkedHashMap<String, PhotoCatalogEntry>()
        for ((k, v) in prefs.all) {
            if (v is String) {
                runCatching { gson.fromJson(v, PhotoCatalogEntry::class.java) }
                    .getOrNull()
                    ?.let { out[k] = it }
            }
        }
        return out
    }

    fun put(key: String, entry: PhotoCatalogEntry) {
        val isEmpty = entry.rating == 0 && !entry.excluded && entry.group.isBlank() &&
            entry.note.isBlank() && entry.settings == null && entry.cube == null
        if (isEmpty) {
            prefs.edit().remove(key).apply()
        } else {
            prefs.edit().putString(key, gson.toJson(entry)).apply()
        }
    }

    fun putAll(updates: Map<String, PhotoCatalogEntry>) {
        if (updates.isEmpty()) return
        val editor = prefs.edit()
        for ((key, entry) in updates) {
            val isEmpty = entry.rating == 0 && !entry.excluded && entry.group.isBlank() &&
                entry.note.isBlank() && entry.settings == null && entry.cube == null
            if (isEmpty) editor.remove(key) else editor.putString(key, gson.toJson(entry))
        }
        editor.apply()
    }
}
