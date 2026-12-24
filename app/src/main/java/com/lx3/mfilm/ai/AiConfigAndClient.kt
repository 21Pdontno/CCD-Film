package com.lx3.mfilm.ai

import com.google.gson.Gson
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.lx3.mfilm.model.BuiltinFilmStocks
import com.lx3.mfilm.model.BwColorFilter
import com.lx3.mfilm.model.DevelopSettings
import com.lx3.mfilm.model.FilmFrameStyle
import com.lx3.mfilm.model.FilmStock
import com.lx3.mfilm.model.PhotoAdjustments
import com.lx3.mfilm.model.PrintPaperProfile
import com.lx3.mfilm.platform.Context
import com.lx3.mfilm.settings.FilmRecipe
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.net.HttpURLConnection
import java.net.URI
import java.util.Base64

data class AiConfig(
    val baseUrl: String = "https://api.deepseek.com",
    val model: String = "deepseek-flash",
    val apiKey: String = ""
) {
    val isConfigured: Boolean get() = apiKey.isNotBlank() && baseUrl.isNotBlank() && model.isNotBlank()
    fun endpoint(): String {
        val clean = baseUrl.trim().trimEnd('/')
        return if (clean.endsWith("/chat/completions")) clean else "$clean/chat/completions"
    }
}

class AiConfigStore(context: Context) {
    private val prefs = context.getSharedPreferences("ai_settings_v1", Context.MODE_PRIVATE)
    fun load(): AiConfig = AiConfig(
        baseUrl = prefs.getString("base_url", "https://api.deepseek.com").orEmpty().ifBlank { "https://api.deepseek.com" },
        model = prefs.getString("model", "deepseek-flash").orEmpty().ifBlank { "deepseek-flash" },
        apiKey = prefs.getString("api_key", "").orEmpty()
    )
    fun save(config: AiConfig) {
        prefs.edit()
            .putString("base_url", config.baseUrl.trim())
            .putString("model", config.model.trim())
            .putString("api_key", config.apiKey.trim())
            .apply()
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

data class AiBatchPlan(
    val summary: String,
    val startHour: Int? = null,             // 0..23 inclusive
    val endHour: Int? = null,               // 0..23 inclusive
    val markBlurryExcluded: Boolean = false,
    val blurThresholdOverride: Double? = null,
    val recipeQuery: String? = null,
    val filmKey: String? = null,
    val printPaper: PrintPaperProfile? = null,
    val frameStyle: FilmFrameStyle? = null,
    val setRating: Int? = null,             // 1..4
    val autoFixOverexposed: Boolean = false,
    val autoFixUnderexposed: Boolean = false,
    val highlightRecoverDelta: Float = -0.35f,
    val shadowLiftDelta: Float = 0.35f,
    val warmthDelta: Float = 0f,
    val exposureDelta: Float = 0f
)

/**
 * Lightweight OpenAI-compatible client (defaults to DeepSeek `deepseek-flash` multimodal API).
 * Zero external SDK bloat — uses standard HttpURLConnection + Gson on both Android and Desktop.
 */
object AiDarkroomClient {
    private val gson = Gson()

    suspend fun testConnection(config: AiConfig): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            require(config.isConfigured) { "请先填写 API Key、Base URL 和模型名" }
            val body = JsonObject().apply {
                addProperty("model", config.model.trim())
                addProperty("max_tokens", 32)
                add("messages", JsonArray().apply {
                    add(JsonObject().apply {
                        addProperty("role", "user")
                        addProperty("content", "Reply strictly with: OK")
                    })
                })
            }
            val text = postChat(config, body, timeoutMs = 20_000)
            "连接成功（${config.model}）：${text.take(40)}"
        }
    }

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
                "sharpness=${"%.1f".format(metrics.sharpness)}, blurry=${metrics.isBlurry}, " +
                    "overexposed=${"%.1f%%".format(metrics.overexposedRatio * 100)}, " +
                    "underexposed=${"%.1f%%".format(metrics.underexposedRatio * 100)}, " +
                    "avgLuma=${"%.2f".format(metrics.avgLuma)}, warmCast=${"%+.2f".format(metrics.colorCastWarm)}"
            } else "N/A"
            val hintLine = if (userHint.isNotBlank()) "\n用户补充偏好：$userHint" else ""

            val systemPrompt = """
你是 CCD-Film 的资深暗房调色总监。请仔细观看这张照片，结合客观图像指标，给出一句简短专业的画面点评，并设计 4 套风格明显不同、可以直接用 CCD-Film 真实参数渲染的重构方案（例如：稳妥救片、情绪胶片、二次构图重构、黑白纪实或日系清透）。
所有输出必须是严格合法的 JSON（不要 markdown 代码块），结构如下：
{
  "critique": "40字以内中文点评，指出亮点和曝光/构图问题",
  "plans": [
    {
      "title": "方案名（4-8字）",
      "styleTag": "标签（如 稳妥救片 / 二次构图 / 电影感 / 黑白）",
      "reason": "25字以内说明为什么这样调",
      "filmKey": "必须从可选胶片列表精确选取",
      "printPaper": "必须从可选相纸列表精确选取",
      "frameStyle": "必须从可选边框列表精确选取（多数方案建议 NONE，最多 1-2 套加框）",
      "exposureEv": 0.0,
      "warmth": 0.0,
      "tint": 0.0,
      "grainScale": 0.8,
      "halationScale": 0.3,
      "bloomScale": 0.0,
      "bwFilter": "NONE",
      "highlights": 0.0,
      "shadows": 0.0,
      "whites": 0.0,
      "blacks": 0.0,
      "contrast": 0.0,
      "brilliance": 0.0,
      "clarity": 0.0,
      "fade": 0.0,
      "vibrance": 0.0,
      "saturation": 0.0,
      "chromaNoise": 0.0,
      "sharpness": 0.0,
      "ratio": 0.0,
      "zoom": 1.0,
      "x": 0.0,
      "y": 0.0
    }
  ]
}
参数范围约束：exposureEv[-2.5,2.5], warmth/tint/highlights/shadows/whites/blacks/contrast/brilliance/clarity/vibrance/saturation[-1,1], fade/chromaNoise/sharpness[0,1], grainScale[0,2], halationScale[0,2], bloomScale[0,1], ratio(0=原幅, 1=1:1, 0.8=4:5, 1.5=3:2, 1.777=16:9), zoom[1,2.0], x/y[-0.5,0.5], bwFilter(NONE|YELLOW|ORANGE|RED|GREEN)。
克制高级，切忌全拉满！
            """.trimIndent()

            val userText = """
拍摄信息：$cameraMeta
本地 OpenCV 体检：$metricText
当前胶片 index=${currentSettings.filmIndex}$hintLine
可选 filmKey：$filmCatalog
可选 printPaper：$paperCatalog
可选 frameStyle：$frameCatalog
请返回 JSON。
            """.trimIndent()

            val b64 = Base64.getEncoder().encodeToString(previewJpeg)
            val body = JsonObject().apply {
                addProperty("model", config.model.trim())
                addProperty("temperature", 0.55)
                add("messages", JsonArray().apply {
                    add(JsonObject().apply {
                        addProperty("role", "system")
                        addProperty("content", systemPrompt)
                    })
                    add(JsonObject().apply {
                        addProperty("role", "user")
                        add("content", JsonArray().apply {
                            add(JsonObject().apply {
                                addProperty("type", "image_url")
                                add("image_url", JsonObject().apply {
                                    addProperty("url", "data:image/jpeg;base64,$b64")
                                })
                            })
                            add(JsonObject().apply {
                                addProperty("type", "text")
                                addProperty("text", userText)
                            })
                        })
                    })
                })
            }

            val raw = postChat(config, body, timeoutMs = 45_000)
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
你是 CCD-Film 的批量修图指令翻译器。用户会用很口语化的中文描述一批老相机照片的处理要求（如“早9点到晚10点”、“把糊的删掉”、“换富士经典那卷或配方3”、“过曝压高光、太暗提亮”）。
请将用户意图翻译成严格合法的 JSON（不要 markdown 代码块）：
{
  "summary": "一句人话总结即将执行的操作",
  "startHour": null,
  "endHour": null,
  "markBlurryExcluded": false,
  "recipeQuery": null,
  "filmKey": null,
  "printPaper": null,
  "frameStyle": null,
  "setRating": null,
  "autoFixOverexposed": false,
  "autoFixUnderexposed": false,
  "highlightRecoverDelta": -0.35,
  "shadowLiftDelta": 0.35,
  "warmthDelta": 0.0,
  "exposureDelta": 0.0
}
说明：
- 删除模糊/虚焦照片请设 markBlurryExcluded=true（软件只会安全移入「待删」分组，绝不直接销毁原片）。
- 时间范围如“早上9点到晚上10点”设 startHour=9, endHour=22。
- 用户提到某个配方名称或序号（如“配方3”），把对应最接近的配方名填入 recipeQuery。
- 用户提到胶卷风格（如“富士经典负片”），从 filmKey 列表选最匹配的一个。
- 压高光/过曝修复 -> autoFixOverexposed=true；提亮暗部/过暗修复 -> autoFixUnderexposed=true。
            """.trimIndent()

            val userText = """
用户口语指令：$userCommand
当前目录体检摘要：共 $totalPhotos 张，本地检测到虚焦 $blurryCount 张，过曝 $overexposedCount 张，偏暗 $underexposedCount 张。
用户已保存配方：$recipeList
可选 filmKey：$filmCatalog
可选 printPaper：$paperCatalog
可选 frameStyle：$frameCatalog
请只返回 JSON。
            """.trimIndent()

            val body = JsonObject().apply {
                addProperty("model", config.model.trim())
                addProperty("temperature", 0.15)
                add("messages", JsonArray().apply {
                    add(JsonObject().apply { addProperty("role", "system"); addProperty("content", systemPrompt) })
                    add(JsonObject().apply { addProperty("role", "user"); addProperty("content", userText) })
                })
            }

            val raw = postChat(config, body, timeoutMs = 30_000)
            parseBatchPlan(raw)
        }
    }

    internal fun parseOptimizeResult(raw: String, fallback: DevelopSettings, filmStocks: List<FilmStock> = BuiltinFilmStocks): AiOptimizeResult {
        val obj = extractJsonObject(raw)
        val critique = obj.str("critique").ifBlank { "已完成画面分析，为你准备了以下重构方案。" }
        val plansArr = obj.getAsJsonArray("plans") ?: JsonArray()
        val parsed = mutableListOf<AiOptimizePlan>()
        for (el in plansArr) {
            if (!el.isJsonObject) continue
            val p = el.asJsonObject
            val fk = p.str("filmKey")
            val stockIdx = filmStocks.firstOrNull {
                it.key.equals(fk, true) || it.displayName.equals(fk, true) || it.shortName.equals(fk, true)
            }?.index ?: fallback.filmIndex.coerceAtLeast(0)
            val paper = PrintPaperProfile.entries.firstOrNull { it.name.equals(p.str("printPaper"), true) } ?: PrintPaperProfile.STANDARD
            val frame = FilmFrameStyle.entries.firstOrNull { it.name.equals(p.str("frameStyle"), true) } ?: FilmFrameStyle.NONE
            val bw = BwColorFilter.entries.firstOrNull { it.name.equals(p.str("bwFilter"), true) } ?: BwColorFilter.NONE
            val adj = PhotoAdjustments(
                brightness = p.flt("brightness", 0f).coerceIn(-1f, 1f),
                brilliance = p.flt("brilliance", 0f).coerceIn(-1f, 1f),
                contrast = p.flt("contrast", 0f).coerceIn(-1f, 1f),
                saturation = p.flt("saturation", 0f).coerceIn(-1f, 1f),
                vibrance = p.flt("vibrance", 0f).coerceIn(-1f, 1f),
                highlights = p.flt("highlights", 0f).coerceIn(-1f, 1f),
                shadows = p.flt("shadows", 0f).coerceIn(-1f, 1f),
                whites = p.flt("whites", 0f).coerceIn(-1f, 1f),
                blacks = p.flt("blacks", 0f).coerceIn(-1f, 1f),
                clarity = p.flt("clarity", 0f).coerceIn(-1f, 1f),
                fade = p.flt("fade", 0f).coerceIn(0f, 1f),
                chromaNoise = p.flt("chromaNoise", 0f).coerceIn(0f, 1f),
                sharpness = p.flt("sharpness", 0f).coerceIn(0f, 1f),
                ratio = p.flt("ratio", 0f).coerceAtLeast(0f),
                zoom = p.flt("zoom", 1f).coerceIn(1f, 2.2f),
                x = p.flt("x", 0f).coerceIn(-0.6f, 0.6f),
                y = p.flt("y", 0f).coerceIn(-0.6f, 0.6f)
            )
            val s = DevelopSettings(
                filmIndex = stockIdx,
                intensity = p.flt("intensity", 1f).coerceIn(0f, 1f),
                exposureEv = p.flt("exposureEv", 0f).coerceIn(-2.5f, 2.5f),
                warmth = p.flt("warmth", 0f).coerceIn(-1f, 1f),
                tint = p.flt("tint", 0f).coerceIn(-1f, 1f),
                grainScale = p.flt("grainScale", 0.8f).coerceIn(0f, 2.2f),
                halationScale = p.flt("halationScale", 0.4f).coerceIn(0f, 2.5f),
                bloomScale = p.flt("bloomScale", 0f).coerceIn(0f, 1.5f),
                bwFilter = bw,
                printPaper = paper,
                frameStyle = frame,
                adjustments = adj
            )
            parsed.add(
                AiOptimizePlan(
                    title = p.str("title").ifBlank { "方案 ${parsed.size + 1}" },
                    styleTag = p.str("styleTag").ifBlank { "推荐" },
                    reason = p.str("reason").ifBlank { "根据画面光比与色彩优化" },
                    settings = s
                )
            )
        }
        require(parsed.isNotEmpty()) { "AI 返回内容中未找到有效方案" }
        return AiOptimizeResult(critique, parsed.take(5))
    }

    internal fun parseBatchPlan(raw: String): AiBatchPlan {
        val o = extractJsonObject(raw)
        val paper = o.strOrNull("printPaper")?.let { name -> PrintPaperProfile.entries.firstOrNull { it.name.equals(name, true) } }
        val frame = o.strOrNull("frameStyle")?.let { name -> FilmFrameStyle.entries.firstOrNull { it.name.equals(name, true) } }
        val sh = o.intOrNull("startHour")?.coerceIn(0, 23)
        val eh = o.intOrNull("endHour")?.coerceIn(0, 23)
        return AiBatchPlan(
            summary = o.str("summary").ifBlank { "已解析批量处理计划" },
            startHour = sh,
            endHour = eh,
            markBlurryExcluded = o.bool("markBlurryExcluded", false),
            recipeQuery = o.strOrNull("recipeQuery"),
            filmKey = o.strOrNull("filmKey"),
            printPaper = paper,
            frameStyle = frame,
            setRating = o.intOrNull("setRating")?.coerceIn(1, 4),
            autoFixOverexposed = o.bool("autoFixOverexposed", false),
            autoFixUnderexposed = o.bool("autoFixUnderexposed", false),
            highlightRecoverDelta = o.flt("highlightRecoverDelta", -0.35f).coerceIn(-0.85f, 0f),
            shadowLiftDelta = o.flt("shadowLiftDelta", 0.35f).coerceIn(0f, 0.85f),
            warmthDelta = o.flt("warmthDelta", 0f).coerceIn(-0.5f, 0.5f),
            exposureDelta = o.flt("exposureDelta", 0f).coerceIn(-1.5f, 1.5f)
        )
    }

    private fun extractJsonObject(raw: String): JsonObject {
        val cleaned = raw.trim()
            .removePrefix("```json").removePrefix("```JSON").removePrefix("```")
            .removeSuffix("```").trim()
        val s = cleaned.indexOf('{')
        val e = cleaned.lastIndexOf('}')
        require(s >= 0 && e > s) { "AI 未返回合法 JSON：${raw.take(120)}" }
        return JsonParser.parseString(cleaned.substring(s, e + 1)).asJsonObject
    }

    private fun postChat(config: AiConfig, body: JsonObject, timeoutMs: Int): String {
        val conn = (URI.create(config.endpoint()).toURL().openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 15_000
            readTimeout = timeoutMs
            doOutput = true
            setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            setRequestProperty("Authorization", "Bearer ${config.apiKey.trim()}")
        }
        try {
            val bytes = gson.toJson(body).toByteArray(Charsets.UTF_8)
            conn.outputStream.use { it.write(bytes) }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val respText = stream?.bufferedReader(Charsets.UTF_8)?.use(BufferedReader::readText).orEmpty()
            if (code !in 200..299) {
                throw IllegalStateException("API 请求失败 (HTTP $code)：${respText.take(180)}")
            }
            val root = JsonParser.parseString(respText).asJsonObject
            val choices = root.getAsJsonArray("choices")
            require(choices != null && choices.size() > 0) { "API 返回空结果" }
            val msg = choices[0].asJsonObject.getAsJsonObject("message")
            return msg?.get("content")?.takeIf { !it.isJsonNull }?.asString.orEmpty()
        } finally {
            conn.disconnect()
        }
    }

    private fun JsonObject.str(k: String): String =
        if (has(k) && !get(k).isJsonNull) runCatching { get(k).asString }.getOrDefault("") else ""
    private fun JsonObject.strOrNull(k: String): String? = str(k).trim().takeIf { it.isNotEmpty() && !it.equals("null", true) }
    private fun JsonObject.flt(k: String, d: Float): Float =
        if (has(k) && !get(k).isJsonNull) runCatching { get(k).asFloat }.getOrDefault(d) else d
    private fun JsonObject.intOrNull(k: String): Int? =
        if (has(k) && !get(k).isJsonNull) runCatching { get(k).asInt }.getOrNull() else null
    private fun JsonObject.bool(k: String, d: Boolean): Boolean =
        if (has(k) && !get(k).isJsonNull) runCatching { get(k).asBoolean }.getOrDefault(d) else d
}
