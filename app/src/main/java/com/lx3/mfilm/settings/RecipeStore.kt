package com.lx3.mfilm.settings

import com.google.gson.GsonBuilder
import com.lx3.mfilm.model.DevelopSettings
import com.lx3.mfilm.platform.*
import java.util.Base64
import java.util.UUID

data class FilmRecipe(
    val id: String,
    val name: String,
    val settings: DevelopSettings,
    val cube: String? = null,
    val filmName: String? = null
)

data class RecipeSharePayload(
    val version: Int = 1,
    val name: String = "",
    val settings: DevelopSettings = DevelopSettings(),
    val filmName: String? = null,
    val requiresCustomLut: Boolean = false
)

class RecipeStore(context: Context) {
    private val prefs = context.getSharedPreferences("film_recipes_v1", Context.MODE_PRIVATE)
    private val gson = GsonBuilder().setPrettyPrinting().create()
    private val compactGson = GsonBuilder().create()

    fun list(): List<FilmRecipe> = prefs.all.values.filterIsInstance<String>().mapNotNull {
        runCatching { compactGson.fromJson(it, FilmRecipe::class.java) }.getOrNull()
    }.sortedBy { it.name }

    private fun checked(name: String, id: String?): String {
        val text = name.trim()
        require(text.length in 1..40) { "请输入 1–40 字的配方名" }
        require(list().none { it.id != id && it.name.equals(text, true) }) { "已有同名配方" }
        return text
    }

    private fun persist(recipe: FilmRecipe) {
        check(prefs.edit().putString(recipe.id, compactGson.toJson(recipe)).commit()) { "配方保存失败" }
    }

    fun save(name: String, settings: DevelopSettings, cube: String?, filmName: String? = null): FilmRecipe {
        val recipe = FilmRecipe(UUID.randomUUID().toString(), checked(name, null), settings, cube, filmName)
        persist(recipe)
        return recipe
    }

    fun rename(id: String, name: String) = persist(list().first { it.id == id }.copy(name = checked(name, id)))
    fun delete(id: String) { check(prefs.edit().remove(id).commit()) { "配方删除失败" } }

    fun exportJson(recipe: FilmRecipe): String = gson.toJson(
        RecipeSharePayload(
            version = 1,
            name = recipe.name,
            settings = recipe.settings,
            filmName = recipe.filmName,
            requiresCustomLut = recipe.settings.filmIndex == -1 || recipe.cube != null
        )
    )

    fun exportShareCode(recipe: FilmRecipe): String {
        val json = compactGson.toJson(
            RecipeSharePayload(
                version = 1,
                name = recipe.name,
                settings = recipe.settings,
                filmName = recipe.filmName,
                requiresCustomLut = recipe.settings.filmIndex == -1 || recipe.cube != null
            )
        )
        // Deflate-compress with standard JDK zlib so QR codes stay compact and instantly scannable.
        val raw = json.toByteArray(Charsets.UTF_8)
        val compressed = java.io.ByteArrayOutputStream().use { baos ->
            java.util.zip.DeflaterOutputStream(baos, java.util.zip.Deflater(java.util.zip.Deflater.BEST_COMPRESSION)).use {
                it.write(raw)
            }
            baos.toByteArray()
        }
        return "$SHARE_CODE_ZLIB_PREFIX${Base64.getUrlEncoder().withoutPadding().encodeToString(compressed)}"
    }

    fun importFromText(raw: String): Result<Pair<FilmRecipe, Boolean>> = runCatching {
        val trimmed = raw.trim()
        require(trimmed.isNotEmpty()) { "请输入配方分享口令或 JSON 内容" }
        val jsonText = when {
            trimmed.startsWith(SHARE_CODE_ZLIB_PREFIX, ignoreCase = true) -> {
                val b64 = trimmed.substring(SHARE_CODE_ZLIB_PREFIX.length).replace("\\s+".toRegex(), "")
                val compressed = Base64.getUrlDecoder().decode(b64)
                java.util.zip.InflaterInputStream(compressed.inputStream()).bufferedReader(Charsets.UTF_8).use { it.readText() }
            }
            trimmed.startsWith(SHARE_CODE_PREFIX, ignoreCase = true) -> {
                val b64 = trimmed.substring(SHARE_CODE_PREFIX.length).replace("\\s+".toRegex(), "")
                String(Base64.getDecoder().decode(b64), Charsets.UTF_8)
            }
            else -> trimmed
        }
        val payload = compactGson.fromJson(jsonText, RecipeSharePayload::class.java)
            ?: throw IllegalArgumentException("无法解析配方格式")
        val baseName = payload.name.trim().ifBlank { "导入配方" }.take(34)
        var uniqueName = baseName
        val existing = list().map { it.name.lowercase() }.toSet()
        var seq = 2
        while (uniqueName.lowercase() in existing) {
            uniqueName = "${baseName.take(35)}_$seq"
            seq++
        }
        val missingLut = payload.requiresCustomLut || payload.settings.filmIndex == -1
        val savedSettings = if (payload.settings.filmIndex == -1) {
            payload.settings.copy(filmIndex = 0)
        } else {
            payload.settings
        }
        val saved = save(uniqueName, savedSettings, cube = null, filmName = payload.filmName)
        saved to missingLut
    }

    companion object {
        const val SHARE_CODE_PREFIX = "CCDFILM1:"
        const val SHARE_CODE_ZLIB_PREFIX = "CCDFILM2:"
    }
}
