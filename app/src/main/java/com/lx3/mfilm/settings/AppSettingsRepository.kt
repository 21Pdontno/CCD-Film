package com.lx3.mfilm.settings

import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import com.lx3.mfilm.model.AppPreferences
import com.lx3.mfilm.model.DateStampFormat
import com.lx3.mfilm.model.ExportFormat
import com.lx3.mfilm.platform.Context
import com.lx3.mfilm.platform.darkroomPrefsDataStore
import com.lx3.mfilm.platform.readLegacyPrefSnapshot
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import java.io.File

/**
 * Unified DataStore-backed app preferences store for both Android and Desktop.
 * Replaces legacy Android SharedPreferences & Desktop's buggy `mut.clear()` shim.
 */
class AppSettingsRepository(private val context: Context) {
    private val dataStore = darkroomPrefsDataStore(context, "lx3_mfilm_prefs")

    private object Keys {
        val EXPORT_EXIF = booleanPreferencesKey("export_exif")
        val WRITE_FILM_TAG = booleanPreferencesKey("write_film_tag")
        val EXPORT_FORMAT = intPreferencesKey("export_format")
        val JPEG_QUALITY = intPreferencesKey("jpeg_quality")
        val PREFER_RAW = booleanPreferencesKey("prefer_raw")
        val DEFAULT_DATE_STAMP = booleanPreferencesKey("default_date_stamp")
        val DATE_STAMP_FORMAT = intPreferencesKey("date_stamp_format")
        val FAV_FILMS = stringSetPreferencesKey("favorite_film_keys")
        val FAV_PAPERS = stringSetPreferencesKey("favorite_paper_names")
        val LAST_SAF_TREE = stringPreferencesKey("last_saf_tree_uri")
        val AUTO_ADVANCE = booleanPreferencesKey("auto_advance_on_rate")
        val VOLUME_NAV = booleanPreferencesKey("volume_key_navigate")
        val MIGRATED = booleanPreferencesKey("legacy_migrated_v1")
    }

    fun load(): AppPreferences = runBlocking {
        var prefs = dataStore.data.first()
        if (prefs[Keys.MIGRATED] != true) {
            val legacy = readLegacyPrefSnapshot(context, "lx3_mfilm_prefs")
            if (legacy.isNotEmpty()) {
                dataStore.edit { mut ->
                    (legacy["export_exif"] as? Boolean)?.let { mut[Keys.EXPORT_EXIF] = it }
                    (legacy["write_film_tag"] as? Boolean)?.let { mut[Keys.WRITE_FILM_TAG] = it }
                    (legacy["export_format"] as? Number)?.let { mut[Keys.EXPORT_FORMAT] = it.toInt() }
                    (legacy["jpeg_quality"] as? Number)?.let { mut[Keys.JPEG_QUALITY] = it.toInt() }
                    (legacy["prefer_raw"] as? Boolean)?.let { mut[Keys.PREFER_RAW] = it }
                    (legacy["default_date_stamp"] as? Boolean)?.let { mut[Keys.DEFAULT_DATE_STAMP] = it }
                    (legacy["date_stamp_format"] as? Number)?.let { mut[Keys.DATE_STAMP_FORMAT] = it.toInt() }
                    (legacy["favorite_film_keys"] as? Collection<*>)?.filterIsInstance<String>()?.toSet()?.let { mut[Keys.FAV_FILMS] = it }
                    (legacy["favorite_paper_names"] as? Collection<*>)?.filterIsInstance<String>()?.toSet()?.let { mut[Keys.FAV_PAPERS] = it }
                    (legacy["last_saf_tree_uri"] as? String)?.let { mut[Keys.LAST_SAF_TREE] = it }
                    (legacy["auto_advance_on_rate"] as? Boolean)?.let { mut[Keys.AUTO_ADVANCE] = it }
                    (legacy["volume_key_navigate"] as? Boolean)?.let { mut[Keys.VOLUME_NAV] = it }
                    mut[Keys.MIGRATED] = true
                }
                prefs = dataStore.data.first()
            } else {
                dataStore.edit { it[Keys.MIGRATED] = true }
            }
        }
        val fmt = DateStampFormat.entries.getOrElse(prefs[Keys.DATE_STAMP_FORMAT] ?: 0) { DateStampFormat.CLASSIC_SHORT }
        val exportFmt = ExportFormat.entries.getOrElse(prefs[Keys.EXPORT_FORMAT] ?: 0) { ExportFormat.JPEG }
        val defaultFavs = setOf("sf_portra400", "classic_neg", "cinestill800t", "trix400")
        val defaultFavPapers = setOf("KODAK_PORTRA_ENDURA", "FUJI_DEEP_MATTE", "CINE_2383")
        AppPreferences(
            exportExif = prefs[Keys.EXPORT_EXIF] ?: true,
            writeFilmTag = prefs[Keys.WRITE_FILM_TAG] ?: true,
            exportFormat = exportFmt,
            jpegQuality = prefs[Keys.JPEG_QUALITY] ?: 95,
            preferRaw = prefs[Keys.PREFER_RAW] ?: true,
            defaultDateStamp = prefs[Keys.DEFAULT_DATE_STAMP] ?: false,
            dateStampFormat = fmt,
            favoriteFilmKeys = prefs[Keys.FAV_FILMS] ?: defaultFavs,
            favoritePaperNames = prefs[Keys.FAV_PAPERS] ?: defaultFavPapers,
            lastSafTreeUri = prefs[Keys.LAST_SAF_TREE],
            autoAdvanceOnRate = prefs[Keys.AUTO_ADVANCE] ?: false,
            volumeKeyNavigate = prefs[Keys.VOLUME_NAV] ?: true
        )
    }

    fun save(p: AppPreferences) {
        runBlocking {
            dataStore.edit { mut ->
                mut[Keys.EXPORT_EXIF] = p.exportExif
                mut[Keys.WRITE_FILM_TAG] = p.writeFilmTag
                mut[Keys.EXPORT_FORMAT] = p.exportFormat.ordinal
                mut[Keys.JPEG_QUALITY] = p.jpegQuality
                mut[Keys.PREFER_RAW] = p.preferRaw
                mut[Keys.DEFAULT_DATE_STAMP] = p.defaultDateStamp
                mut[Keys.DATE_STAMP_FORMAT] = p.dateStampFormat.ordinal
                mut[Keys.FAV_FILMS] = p.favoriteFilmKeys
                mut[Keys.FAV_PAPERS] = p.favoritePaperNames
                if (p.lastSafTreeUri == null) mut.remove(Keys.LAST_SAF_TREE) else mut[Keys.LAST_SAF_TREE] = p.lastSafTreeUri
                mut[Keys.AUTO_ADVANCE] = p.autoAdvanceOnRate
                mut[Keys.VOLUME_NAV] = p.volumeKeyNavigate
                mut[Keys.MIGRATED] = true
            }
        }
    }

    fun computeCacheBytes(): Long {
        fun dirSize(dir: File): Long {
            if (!dir.exists()) return 0L
            return dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
        }
        return dirSize(File(context.cacheDir, "camera_cache")) +
            dirSize(File(context.cacheDir, "local_cache"))
    }

    fun clearCache(): Long {
        val before = computeCacheBytes()
        File(context.cacheDir, "camera_cache").deleteRecursively()
        File(context.cacheDir, "local_cache").deleteRecursively()
        return before
    }
}
