package com.lx3.mfilm.settings

import com.lx3.mfilm.platform.*
import com.lx3.mfilm.model.AppPreferences
import com.lx3.mfilm.model.DateStampFormat
import com.lx3.mfilm.model.ExportFormat
import java.io.File

class AppSettingsRepository(private val context: Context) {

    private val prefs = context.getSharedPreferences("lx3_mfilm_prefs", Context.MODE_PRIVATE)

    fun load(): AppPreferences {
        val fmtOrdinal = prefs.getInt("date_stamp_format", 0)
        val fmt = DateStampFormat.entries.getOrElse(fmtOrdinal) { DateStampFormat.CLASSIC_SHORT }
        val exportFmtOrdinal = prefs.getInt("export_format", 0)
        val exportFmt = ExportFormat.entries.getOrElse(exportFmtOrdinal) { ExportFormat.JPEG }
        val defaultFavs = setOf("sf_portra400", "classic_neg", "cinestill800t", "trix400")
        val savedFavs = prefs.getStringSet("favorite_film_keys", null)?.toSet() ?: defaultFavs
        val defaultFavPapers = setOf("KODAK_PORTRA_ENDURA", "FUJI_DEEP_MATTE", "CINE_2383")
        val savedFavPapers = prefs.getStringSet("favorite_paper_names", null)?.toSet() ?: defaultFavPapers
        return AppPreferences(
            exportExif = prefs.getBoolean("export_exif", true),
            writeFilmTag = prefs.getBoolean("write_film_tag", true),
            exportFormat = exportFmt,
            jpegQuality = prefs.getInt("jpeg_quality", 95),
            preferRaw = prefs.getBoolean("prefer_raw", true),
            defaultDateStamp = prefs.getBoolean("default_date_stamp", false),
            dateStampFormat = fmt,
            favoriteFilmKeys = savedFavs,
            favoritePaperNames = savedFavPapers,
            lastSafTreeUri = prefs.getString("last_saf_tree_uri", null),
            autoAdvanceOnRate = prefs.getBoolean("auto_advance_on_rate", false),
            volumeKeyNavigate = prefs.getBoolean("volume_key_navigate", true)
        )
    }

    fun save(p: AppPreferences) {
        prefs.edit()
            .putBoolean("export_exif", p.exportExif)
            .putBoolean("write_film_tag", p.writeFilmTag)
            .putInt("export_format", p.exportFormat.ordinal)
            .putInt("jpeg_quality", p.jpegQuality)
            .putBoolean("prefer_raw", p.preferRaw)
            .putBoolean("default_date_stamp", p.defaultDateStamp)
            .putInt("date_stamp_format", p.dateStampFormat.ordinal)
            .putStringSet("favorite_film_keys", p.favoriteFilmKeys)
            .putStringSet("favorite_paper_names", p.favoritePaperNames)
            .putString("last_saf_tree_uri", p.lastSafTreeUri)
            .putBoolean("auto_advance_on_rate", p.autoAdvanceOnRate)
            .putBoolean("volume_key_navigate", p.volumeKeyNavigate)
            .apply()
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
