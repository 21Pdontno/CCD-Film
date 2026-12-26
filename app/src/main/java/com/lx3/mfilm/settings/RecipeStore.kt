package com.lx3.mfilm.settings

import com.lx3.mfilm.model.DevelopSettings
import com.lx3.mfilm.platform.Context
import com.lx3.mfilm.platform.DarkroomDatabaseProvider
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import java.io.ByteArrayOutputStream
import java.util.Base64
import java.util.UUID
import java.util.zip.Deflater
import java.util.zip.DeflaterOutputStream
import java.util.zip.InflaterInputStream

@Serializable
data class FilmRecipe(
    val id: String,
    val name: String,
    val settings: DevelopSettings,
    val cube: String? = null,
    val filmName: String? = null
)

@Serializable
data class RecipeSharePayload(
    val version: Int = 1,
    val name: String = "",
    val settings: DevelopSettings = DevelopSettings(),
    val filmName: String? = null,
    val requiresCustomLut: Boolean = false
)

/**
 * SQLDelight-backed film recipe store shared by Android and Desktop.
 * Supports atomic upsert-by-id (fixing delete-before-save loss in McpServer) and delegates all
 * untrusted deserialized parameter sanitization to [DevelopParameterRegistry].
 */
class RecipeStore(context: Context) {
    private val db = DarkroomDatabaseProvider.get(context)
    private val q = db.darkroomQueries

    fun list(): List<FilmRecipe> = q.selectAllRecipes().executeAsList().mapNotNull { row ->
        runCatching {
            FilmRecipe(
                id = row.id,
                name = row.name,
                settings = DevelopParameterRegistry.sanitize(
                    DarkroomJson.decodeFromString<DevelopSettings>(row.settings_json)
                ),
                cube = row.cube,
                filmName = row.film_name
            )
        }.getOrNull()
    }

    private fun checked(name: String, id: String?): String {
        val text = name.trim()
        require(text.length in 1..40) { "请输入 1–40 字的配方名" }
        val clash = q.selectRecipeByName(text).executeAsOneOrNull()
        require(clash == null || clash.id == id) { "已有同名配方" }
        return text
    }

    private fun persist(recipe: FilmRecipe) {
        q.upsertRecipe(
            id = recipe.id,
            name = recipe.name,
            settings_json = DarkroomJson.encodeToString(DevelopParameterRegistry.sanitize(recipe.settings)),
            cube = recipe.cube,
            film_name = recipe.filmName,
            updated_at_ms = System.currentTimeMillis()
        )
    }

    fun save(name: String, settings: DevelopSettings, cube: String?, filmName: String? = null): FilmRecipe {
        val safeName = checked(name, null)
        val recipe = FilmRecipe(UUID.randomUUID().toString(), safeName, DevelopParameterRegistry.sanitize(settings), cube, filmName)
        persist(recipe)
        return recipe
    }

    /** Atomic save-or-overwrite by name, preserving existing recipe ID on overwrite. */
    fun saveOrOverwrite(name: String, settings: DevelopSettings, cube: String?, filmName: String? = null): FilmRecipe {
        val text = name.trim()
        require(text.length in 1..40) { "请输入 1–40 字的配方名" }
        val existing = q.selectRecipeByName(text).executeAsOneOrNull()
        val recipe = FilmRecipe(
            id = existing?.id ?: UUID.randomUUID().toString(),
            name = text,
            settings = DevelopParameterRegistry.sanitize(settings),
            cube = cube,
            filmName = filmName
        )
        persist(recipe)
        return recipe
    }

    fun rename(id: String, name: String) {
        val existing = list().first { it.id == id }
        persist(existing.copy(name = checked(name, id)))
    }

    fun delete(id: String) {
        q.deleteRecipeById(id)
    }

    fun exportJson(recipe: FilmRecipe): String = DarkroomPrettyJson.encodeToString(
        RecipeSharePayload(
            version = 1,
            name = recipe.name,
            settings = recipe.settings,
            filmName = recipe.filmName,
            requiresCustomLut = recipe.settings.filmIndex == -1 || recipe.cube != null
        )
    )

    fun exportShareCode(recipe: FilmRecipe): String {
        val json = DarkroomJson.encodeToString(
            RecipeSharePayload(
                version = 1,
                name = recipe.name,
                settings = recipe.settings,
                filmName = recipe.filmName,
                requiresCustomLut = recipe.settings.filmIndex == -1 || recipe.cube != null
            )
        )
        val raw = json.toByteArray(Charsets.UTF_8)
        val compressed = ByteArrayOutputStream().use { baos ->
            DeflaterOutputStream(baos, Deflater(Deflater.BEST_COMPRESSION)).use { it.write(raw) }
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
                require(b64.length <= MAX_SHARE_B64_LEN) { "配方口令过长，已拒绝解析" }
                val compressed = Base64.getUrlDecoder().decode(b64)
                inflateBoundedUtf8(compressed, MAX_DECOMPRESSED_BYTES)
            }
            trimmed.startsWith(SHARE_CODE_PREFIX, ignoreCase = true) -> {
                val b64 = trimmed.substring(SHARE_CODE_PREFIX.length).replace("\\s+".toRegex(), "")
                require(b64.length <= MAX_SHARE_B64_LEN) { "配方口令过长，已拒绝解析" }
                String(Base64.getDecoder().decode(b64), Charsets.UTF_8)
            }
            else -> {
                require(trimmed.length <= MAX_DECOMPRESSED_BYTES) { "配方 JSON 过长，已拒绝解析" }
                trimmed
            }
        }
        val payload = DarkroomJson.decodeFromString<RecipeSharePayload>(jsonText)
        val baseName = payload.name.trim().ifBlank { "导入配方" }.take(34)
        var uniqueName = baseName
        val existing = list().map { it.name.lowercase() }.toSet()
        var seq = 2
        while (uniqueName.lowercase() in existing) {
            uniqueName = "${baseName.take(35)}_$seq"
            seq++
        }
        val safeSettings = sanitizeImportedSettings(payload.settings)
        val missingLut = payload.requiresCustomLut || safeSettings.filmIndex == -1
        val savedSettings = if (safeSettings.filmIndex == -1) safeSettings.copy(filmIndex = 0) else safeSettings
        val saved = save(uniqueName, savedSettings, cube = null, filmName = payload.filmName)
        saved to missingLut
    }

    companion object {
        const val SHARE_CODE_PREFIX = "CCDFILM1:"
        const val SHARE_CODE_ZLIB_PREFIX = "CCDFILM2:"
        const val MAX_SHARE_B64_LEN = 65_536
        const val MAX_DECOMPRESSED_BYTES = 65_536

        private fun inflateBoundedUtf8(compressed: ByteArray, maxBytes: Int): String {
            InflaterInputStream(compressed.inputStream()).use { inf ->
                val out = ByteArrayOutputStream()
                val buf = ByteArray(4096)
                var total = 0
                while (true) {
                    val n = inf.read(buf)
                    if (n < 0) break
                    total += n
                    require(total <= maxBytes) { "配方解压体积超过安全上限（${maxBytes / 1024} KB）" }
                    out.write(buf, 0, n)
                }
                return out.toString(Charsets.UTF_8.name())
            }
        }

        fun sanitizeImportedSettings(raw: DevelopSettings?): DevelopSettings =
            DevelopParameterRegistry.sanitize(raw)
    }
}
