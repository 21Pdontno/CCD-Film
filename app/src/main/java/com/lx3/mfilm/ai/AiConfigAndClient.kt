package com.lx3.mfilm.ai

import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.lx3.mfilm.model.BuiltinFilmStocks
import com.lx3.mfilm.model.BwColorFilter
import com.lx3.mfilm.model.DevelopSettings
import com.lx3.mfilm.model.FilmFrameStyle
import com.lx3.mfilm.model.FilmStock
import com.lx3.mfilm.model.PrintPaperProfile
import com.lx3.mfilm.platform.Context
import com.lx3.mfilm.platform.darkroomPrefsDataStore
import com.lx3.mfilm.platform.isSecretEncrypted
import com.lx3.mfilm.platform.protectSecret
import com.lx3.mfilm.platform.readLegacyPrefSnapshot
import com.lx3.mfilm.platform.unprotectSecret
import com.lx3.mfilm.settings.DarkroomJson
import com.lx3.mfilm.settings.DevelopParameterRegistry
import com.lx3.mfilm.settings.FilmRecipe
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.util.Base64
import java.util.Locale

@Serializable
data class AiConfig(
    val baseUrl: String = "https://api.deepseek.com",
    val model: String = DarkroomChatAgent.DEFAULT_DEEPSEEK_MODEL,
    val apiKey: String = ""
) {
    val isConfigured: Boolean get() = apiKey.isNotBlank() && baseUrl.isNotBlank() && model.isNotBlank()
    fun endpoint(): String {
        val clean = baseUrl.trim().trimEnd('/')
        return if (clean.endsWith("/chat/completions", ignoreCase = true)) clean else "$clean/chat/completions"
    }
}

/**
 * DataStore-backed AI configuration store.
 * Android encrypts keys via AndroidKeyStore AES-256-GCM; Desktop encrypts keys via Windows DPAPI.
 * Transparently upgrades legacy plaintext keys and never silently overwrites keys with "" on crypto failure.
 */
class AiConfigStore(private val context: Context) {
    private val dataStore = darkroomPrefsDataStore(context, "ai_settings_v1")

    private object Keys {
        val BASE_URL = stringPreferencesKey("base_url")
        val MODEL = stringPreferencesKey("model")
        val API_KEY = stringPreferencesKey("api_key")
        val MIGRATED = booleanPreferencesKey("legacy_migrated_v1")
    }

    fun load(): AiConfig = runBlocking {
        var prefs = dataStore.data.first()
        if (prefs[Keys.MIGRATED] != true) {
            val legacy = readLegacyPrefSnapshot(context, "ai_settings_v1")
            dataStore.edit { mut ->
                (legacy["base_url"] as? String)?.let { mut[Keys.BASE_URL] = it }
                (legacy["model"] as? String)?.let { mut[Keys.MODEL] = it }
                (legacy["api_key"] as? String)?.let { mut[Keys.API_KEY] = it }
                mut[Keys.MIGRATED] = true
            }
            prefs = dataStore.data.first()
        }
        val baseUrl = prefs[Keys.BASE_URL].orEmpty().ifBlank { "https://api.deepseek.com" }
        val model = prefs[Keys.MODEL].orEmpty().ifBlank { DarkroomChatAgent.DEFAULT_DEEPSEEK_MODEL }
        val storedKey = prefs[Keys.API_KEY].orEmpty()
        val key = unprotectSecret(storedKey)
        if (storedKey.isNotEmpty() && !isSecretEncrypted(storedKey) && key.isNotEmpty()) {
            runCatching { protectSecret(key) }.getOrNull()?.takeIf { isSecretEncrypted(it) }?.let { enc ->
                dataStore.edit { it[Keys.API_KEY] = enc }
            }
        }
        AiConfig(baseUrl = baseUrl, model = model, apiKey = key)
    }

    fun save(config: AiConfig) {
        val trimmedKey = config.apiKey.trim()
        val storedKey = if (trimmedKey.isEmpty()) "" else protectSecret(trimmedKey)
        runBlocking {
            dataStore.edit { mut ->
                mut[Keys.BASE_URL] = config.baseUrl.trim()
                mut[Keys.MODEL] = config.model.trim()
                mut[Keys.API_KEY] = storedKey
                mut[Keys.MIGRATED] = true
            }
        }
    }
}

data class AiOptimizePlan(
    val title: String,
    val styleTag: String,
    val reason: String,
    val settings: DevelopSettings
)

data class AiOptimizeResult(
    val critique: String,
    val plans: List<AiOptimizePlan>
)

@Serializable
data class AiBatchPlan(
    val summary: String = "已解析批量处理计划",
    val startHour: Int? = null,
    val endHour: Int? = null,
    val markBlurryExcluded: Boolean = false,
    val blurThresholdOverride: Double? = null,
    val recipeQuery: String? = null,
    val filmKey: String? = null,
    val printPaper: PrintPaperProfile? = null,
    val frameStyle: FilmFrameStyle? = null,
    val setRating: Int? = null,
    val autoFixOverexposed: Boolean = false,
    val autoFixUnderexposed: Boolean = false,
    val highlightRecoverDelta: Float = -0.35f,
    val shadowLiftDelta: Float = 0.35f,
    val warmthDelta: Float = 0f,
    val exposureDelta: Float = 0f
)

@Serializable
private data class OptimizePlanDto(
    val title: String = "",
    val styleTag: String = "",
    val reason: String = "",
    val filmKey: String? = null,
    val printPaper: String? = null,
    val frameStyle: String? = null,
    val bwFilter: String? = null,
    val intensity: Float? = null,
    val exposureEv: Float? = null,
    val warmth: Float? = null,
    val tint: Float? = null,
    val grainScale: Float? = null,
    val halationScale: Float? = null,
    val bloomScale: Float? = null,
    val highlights: Float? = null,
    val shadows: Float? = null,
    val whites: Float? = null,
    val blacks: Float? = null,
    val contrast: Float? = null,
    val brightness: Float? = null,
    val brilliance: Float? = null,
    val clarity: Float? = null,
    val fade: Float? = null,
    val vibrance: Float? = null,
    val saturation: Float? = null,
    val chromaNoise: Float? = null,
    val sharpness: Float? = null,
    val ratio: Float? = null,
    val zoom: Float? = null,
    val x: Float? = null,
    val y: Float? = null
)

@Serializable
private data class OptimizeResultDto(
    val critique: String = "",
    val plans: List<OptimizePlanDto> = emptyList()
)

@Serializable
private data class BatchPlanDto(
    val summary: String = "",
    val startHour: Int? = null,
    val endHour: Int? = null,
    val markBlurryExcluded: Boolean = false,
    val recipeQuery: String? = null,
    val filmKey: String? = null,
    val printPaper: String? = null,
    val frameStyle: String? = null,
    val setRating: Int? = null,
    val autoFixOverexposed: Boolean = false,
    val autoFixUnderexposed: Boolean = false,
    val highlightRecoverDelta: Float = -0.35f,
    val shadowLiftDelta: Float = 0.35f,
    val warmthDelta: Float = 0f,
    val exposureDelta: Float = 0f
)

/**
 * Structured AI Darkroom helper backed by `openai-kotlin` SDK + `responseFormat = JsonObject`
 * + `kotlinx.serialization` (zero Gson, zero hand-rolled JSON extractors).
 */
object AiDarkroomClient {

    suspend fun suggestOptimizations(
        config: AiConfig,
        previewJpeg: ByteArray,
        metrics: PhotoMetrics?,
        cameraMeta: String,
        currentSettings: DevelopSettings,
        userHint: String = "",
        filmStocks: List<FilmStock> = BuiltinFilmStocks
    ): Result<AiOptimizeResult> = withContext(Dispatchers.IO) {
        runCatching {
            require(config.isConfigured) { "请先在设置中填写 DeepSeek API Key" }
            val filmCatalog = filmStocks.filter { !it.isCustom }.joinToString(", ") { "${it.key}(${it.displayName})" }
            val paperCatalog = PrintPaperProfile.entries.joinToString(", ") { it.name }
            val frameCatalog = FilmFrameStyle.entries.joinToString(", ") { it.name }
            val metricText = if (metrics != null) {
                "sharpness=${"%.1f".format(Locale.US, metrics.sharpness)}, blurry=${metrics.isBlurry}, " +
                    "overexposed=${"%.1f%%".format(Locale.US, metrics.overexposedRatio * 100)}, " +
                    "underexposed=${"%.1f%%".format(Locale.US, metrics.underexposedRatio * 100)}, " +
                    "avgLuma=${"%.2f".format(Locale.US, metrics.avgLuma)}, warmCast=${"%+.2f".format(Locale.US, metrics.colorCastWarm)}"
            } else "N/A"
            val hintLine = if (userHint.isNotBlank()) "\n用户补充偏好：$userHint" else ""

            val systemPrompt = """
你是 CCD-Film 的资深暗房调色总监。请仔细观看照片并结合客观指标，返回严格 JSON 对象：
{"critique":"40字以内中文点评","plans":[{"title":"方案名","styleTag":"标签","reason":"25字以内理由","filmKey":"...","printPaper":"STANDARD","frameStyle":"NONE","exposureEv":0.0,"warmth":0.0,"tint":0.0,"grainScale":0.8,"halationScale":0.3,"bloomScale":0.0,"bwFilter":"NONE","highlights":0.0,"shadows":0.0,"whites":0.0,"blacks":0.0,"contrast":0.0,"brilliance":0.0,"clarity":0.0,"fade":0.0,"vibrance":0.0,"saturation":0.0,"chromaNoise":0.0,"sharpness":0.0,"ratio":0.0,"zoom":1.0,"x":0.0,"y":0.0}]}
给出 4 套风格明显的方案，克制高级，不要全拉满。
            """.trimIndent()

            val userText = """
拍摄信息：$cameraMeta
本地 OpenCV 体检：$metricText
当前胶片 index=${currentSettings.filmIndex}$hintLine
可选 filmKey：$filmCatalog
可选 printPaper：$paperCatalog
可选 frameStyle：$frameCatalog
请返回 JSON 对象。
            """.trimIndent()

            val b64 = Base64.getEncoder().encodeToString(previewJpeg)
            val raw = DarkroomChatAgent.completeText(
                config = config,
                systemPrompt = systemPrompt,
                userText = userText,
                imageDataUrl = "data:image/jpeg;base64,$b64",
                temperature = 0.55,
                jsonObjectMode = true
            )
            parseOptimizeResult(raw, currentSettings, filmStocks)
        }
    }

    suspend fun planNaturalLanguageCommand(
        config: AiConfig,
        userCommand: String,
        totalPhotos: Int,
        blurryCount: Int,
        overexposedCount: Int,
        underexposedCount: Int,
        recipes: List<FilmRecipe>,
        filmStocks: List<FilmStock> = BuiltinFilmStocks
    ): Result<AiBatchPlan> = withContext(Dispatchers.IO) {
        runCatching {
            require(config.isConfigured) { "请先在设置中填写 DeepSeek API Key" }
            require(userCommand.isNotBlank()) { "请输入你想执行的口语指令" }

            val recipeList = if (recipes.isEmpty()) "无" else recipes.joinToString(", ") { it.name }
            val filmCatalog = filmStocks.filter { !it.isCustom }.joinToString(", ") { "${it.key}(${it.displayName})" }
            val paperCatalog = PrintPaperProfile.entries.joinToString(", ") { it.name }
            val frameCatalog = FilmFrameStyle.entries.joinToString(", ") { it.name }

            val systemPrompt = """
你是 CCD-Film 的批量修图指令翻译器。请将用户的口语指令翻译为严格 JSON 对象：
{"summary":"人话总结","startHour":null,"endHour":null,"markBlurryExcluded":false,"recipeQuery":null,"filmKey":null,"printPaper":null,"frameStyle":null,"setRating":null,"autoFixOverexposed":false,"autoFixUnderexposed":false,"highlightRecoverDelta":-0.35,"shadowLiftDelta":0.35,"warmthDelta":0.0,"exposureDelta":0.0}
说明：删除糊片只设 markBlurryExcluded=true（安全标为待删，绝不删原片）。
            """.trimIndent()

            val userText = """
用户口语指令：$userCommand
当前目录体检摘要：共 $totalPhotos 张，本地检测到虚焦 $blurryCount 张，过曝 $overexposedCount 张，偏暗 $underexposedCount 张。
用户已保存配方：$recipeList
可选 filmKey：$filmCatalog
可选 printPaper：$paperCatalog
可选 frameStyle：$frameCatalog
请只返回 JSON 对象。
            """.trimIndent()

            val raw = DarkroomChatAgent.completeText(
                config = config,
                systemPrompt = systemPrompt,
                userText = userText,
                temperature = 0.15,
                jsonObjectMode = true
            )
            parseBatchPlan(raw)
        }
    }

    internal fun parseOptimizeResult(
        raw: String,
        fallback: DevelopSettings,
        filmStocks: List<FilmStock> = BuiltinFilmStocks
    ): AiOptimizeResult {
        val dto = DarkroomJson.decodeFromString<OptimizeResultDto>(stripCodeFence(raw))
        val parsed = dto.plans.mapIndexed { idx, p ->
            val patch: JsonObject = buildJsonObject {
                p.filmKey?.let { put("filmKey", it) }
                p.printPaper?.let { put("printPaper", it) }
                p.frameStyle?.let { put("frameStyle", it) }
                p.bwFilter?.let { put("bwFilter", it) }
                p.intensity?.let { put("intensity", it) }
                p.exposureEv?.let { put("exposureEv", it.coerceIn(-2.5f, 2.5f)) }
                p.warmth?.let { put("warmth", it) }
                p.tint?.let { put("tint", it) }
                p.grainScale?.let { put("grainScale", it) }
                p.halationScale?.let { put("halationScale", it) }
                p.bloomScale?.let { put("bloomScale", it) }
                p.highlights?.let { put("highlights", it) }
                p.shadows?.let { put("shadows", it) }
                p.whites?.let { put("whites", it) }
                p.blacks?.let { put("blacks", it) }
                p.contrast?.let { put("contrast", it) }
                p.brightness?.let { put("brightness", it) }
                p.brilliance?.let { put("brilliance", it) }
                p.clarity?.let { put("clarity", it) }
                p.fade?.let { put("fade", it) }
                p.vibrance?.let { put("vibrance", it) }
                p.saturation?.let { put("saturation", it) }
                p.chromaNoise?.let { put("chromaNoise", it) }
                p.sharpness?.let { put("sharpness", it) }
                p.ratio?.let { put("ratio", it) }
                p.zoom?.let { put("zoom", it.coerceIn(1f, 2.2f)) }
                p.x?.let { put("x", it.coerceIn(-0.6f, 0.6f)) }
                p.y?.let { put("y", it.coerceIn(-0.6f, 0.6f)) }
            }
            val base = DevelopSettings(filmIndex = fallback.filmIndex.coerceAtLeast(0))
            val (s, _) = DevelopParameterRegistry.patchSettingsFromJson(
                base, patch, filmStocks, allowPortraitWarp = false, maxSmooth = 0.35f, strictEnums = false
            )
            AiOptimizePlan(
                title = p.title.trim().ifBlank { "方案 ${idx + 1}" },
                styleTag = p.styleTag.trim().ifBlank { "推荐" },
                reason = p.reason.trim().ifBlank { "根据画面光比与色彩优化" },
                settings = s
            )
        }
        require(parsed.isNotEmpty()) { "AI 返回内容中未找到有效方案" }
        return AiOptimizeResult(dto.critique.trim().ifBlank { "已完成画面分析，为你准备了以下重构方案。" }, parsed.take(5))
    }

    internal fun parseBatchPlan(raw: String): AiBatchPlan {
        val o = DarkroomJson.decodeFromString<BatchPlanDto>(stripCodeFence(raw))
        val paper = o.printPaper?.let { n -> PrintPaperProfile.entries.firstOrNull { it.name.equals(n, true) } }
        val frame = o.frameStyle?.let { n -> FilmFrameStyle.entries.firstOrNull { it.name.equals(n, true) } }
        return AiBatchPlan(
            summary = o.summary.trim().ifBlank { "已解析批量处理计划" },
            startHour = o.startHour?.coerceIn(0, 23),
            endHour = o.endHour?.coerceIn(0, 23),
            markBlurryExcluded = o.markBlurryExcluded,
            recipeQuery = o.recipeQuery?.trim()?.takeIf { it.isNotEmpty() && !it.equals("null", true) },
            filmKey = o.filmKey?.trim()?.takeIf { it.isNotEmpty() && !it.equals("null", true) },
            printPaper = paper,
            frameStyle = frame,
            setRating = o.setRating?.coerceIn(1, 4),
            autoFixOverexposed = o.autoFixOverexposed,
            autoFixUnderexposed = o.autoFixUnderexposed,
            highlightRecoverDelta = (if (o.highlightRecoverDelta.isFinite()) o.highlightRecoverDelta else -0.35f).coerceIn(-0.85f, 0f),
            shadowLiftDelta = (if (o.shadowLiftDelta.isFinite()) o.shadowLiftDelta else 0.35f).coerceIn(0f, 0.85f),
            warmthDelta = (if (o.warmthDelta.isFinite()) o.warmthDelta else 0f).coerceIn(-0.5f, 0.5f),
            exposureDelta = (if (o.exposureDelta.isFinite()) o.exposureDelta else 0f).coerceIn(-1.5f, 1.5f)
        )
    }

    private fun stripCodeFence(raw: String): String {
        val cleaned = raw.trim()
            .removePrefix("```json").removePrefix("```JSON").removePrefix("```")
            .removeSuffix("```").trim()
        val s = cleaned.indexOf('{')
        val e = cleaned.lastIndexOf('}')
        require(s >= 0 && e > s) { "AI 未返回合法 JSON：${raw.take(120)}" }
        return cleaned.substring(s, e + 1)
    }
}
