package com.lx3.mfilm.ai

import com.aallam.openai.api.chat.ChatCompletionRequest
import com.aallam.openai.api.chat.ChatMessage
import com.aallam.openai.api.chat.ChatRole
import com.aallam.openai.api.chat.Tool
import com.aallam.openai.api.chat.ToolCall
import com.aallam.openai.api.chat.ToolChoice
import com.aallam.openai.api.core.Parameters
import com.aallam.openai.api.http.Timeout
import com.aallam.openai.api.logging.LogLevel
import com.aallam.openai.api.model.ModelId
import com.aallam.openai.client.LoggingConfig
import com.aallam.openai.client.OpenAI
import com.aallam.openai.client.OpenAIConfig
import com.aallam.openai.client.OpenAIHost
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.lx3.mfilm.model.BuiltinFilmStocks
import com.lx3.mfilm.model.BwColorFilter
import com.lx3.mfilm.model.DevelopSettings
import com.lx3.mfilm.model.FilmFrameStyle
import com.lx3.mfilm.model.FilmStock
import com.lx3.mfilm.model.HslBand
import com.lx3.mfilm.model.LightLeakStyle
import com.lx3.mfilm.model.PrintPaperProfile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.add
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import kotlin.time.Duration.Companion.seconds

/**
 * Callback bridge connecting the OpenAI/DeepSeek tool-calling agent to the live CCD-Film app engine.
 * Hard architectural safety: ZERO delete/trash methods exist on this interface!
 */
interface DarkroomToolHost {
    fun getFilmStocks(): List<FilmStock>
    fun getSavedRecipeNames(): List<String>
    fun getProjectSummary(): String
    fun getCurrentSettings(): DevelopSettings
    fun getActivePhotoName(): String?
    suspend fun inspectActivePhoto(): String
    suspend fun inspectClippedPhotos(): String = "暂无批量图片夹清单"
    suspend fun applyPhotoAdjustments(args: JsonObject): Pair<String, Boolean>
    suspend fun proposeAbLooks(looks: JsonArray): Pair<String, List<LookProposal>> = "当前环境不支持试印灯箱" to emptyList()
    suspend fun proposeBatchPlan(args: JsonObject): Pair<String, BatchPlanProposal?> = "当前环境不支持批量计划单" to null
    suspend fun undoOrReset(action: String, targetRef: String? = null): String
    suspend fun saveCurrentAsRecipe(name: String): String
    suspend fun runProjectBatchAction(action: String, rating: Int?, burgundyCollage: Boolean, styleArgs: JsonObject = JsonObject()): String
    suspend fun buildExportProposal(isBatch: Boolean, includesCollage: Boolean, targetFolder: String?): ExportProposal =
        ExportProposal(isBatch = isBatch, photoCount = 1, includesCollage = includesCollage, targetFolder = targetFolder ?: "Pictures/CCD-Film")
}

data class AgentTurnResult(
    val replyText: String,
    val toolLogs: List<ToolCallSummary>,
    val photoWasModified: Boolean,
    val exportRequested: Boolean,
    val finalSettings: DevelopSettings?,
    val photoName: String?,
    val commitLabel: String? = null,
    val lookProposals: List<LookProposal> = emptyList(),
    val batchProposal: BatchPlanProposal? = null,
    val exportProposal: ExportProposal? = null,
    val portraitControlsOpen: Boolean = false,
    val promptTokens: Int = 0,
    val completionTokens: Int = 0,
    val totalTokens: Int = 0,
    val rounds: Int = 1
)

/**
 * Agentic Darkroom Chat powered by the official open-source `com.aallam.openai:openai-client` SDK.
 * Features Git-style non-destructive commits, A/B/C proofing lightbox, human-in-the-loop batch plans,
 * multi-face selective retouching, and mandatory two-step export confirmation (zero file deletion).
 */
object DarkroomChatAgent {

    @Volatile private var cachedClientKey: Pair<String, String>? = null
    @Volatile private var cachedClient: OpenAI? = null

    const val DEFAULT_DEEPSEEK_MODEL = "deepseek-flash"

    private fun validateSecureBaseUrl(baseUrl: String): String {
        var clean = baseUrl.trim().trimEnd('/')
        if (clean.endsWith("/chat/completions", ignoreCase = true)) {
            clean = clean.removeSuffix("/chat/completions").removeSuffix("/CHAT/COMPLETIONS")
        }
        val uri = java.net.URI.create(clean)
        val scheme = uri.scheme?.lowercase().orEmpty()
        val host = uri.host?.lowercase().orEmpty()
        val isLoopback = host == "localhost" || host == "127.0.0.1" || host == "::1"
        require(scheme == "https" || (scheme == "http" && isLoopback)) {
            "为保护 API Key，Base URL 必须使用 https://（仅本机 localhost 调试允许 http://）"
        }
        return "$clean/"
    }

    private fun normalizeHost(baseUrl: String): OpenAIHost = OpenAIHost(baseUrl = validateSecureBaseUrl(baseUrl))

    private fun getOrCreateClient(config: AiConfig): OpenAI {
        val key = config.baseUrl.trim() to config.apiKey.trim()
        val existing = cachedClient
        if (existing != null && cachedClientKey == key) return existing
        return synchronized(this) {
            val again = cachedClient
            if (again != null && cachedClientKey == key) return@synchronized again
            OpenAI(
                OpenAIConfig(
                    token = key.second,
                    host = normalizeHost(key.first),
                    timeout = Timeout(socket = 60.seconds, connect = 20.seconds, request = 90.seconds),
                    logging = LoggingConfig(LogLevel.None)
                )
            ).also {
                cachedClientKey = key
                cachedClient = it
            }
        }
    }

    fun closeCachedClient() {
        synchronized(this) {
            runCatching { cachedClient?.close() }
            cachedClient = null
            cachedClientKey = null
        }
    }

    suspend fun testConnectionSdk(config: AiConfig): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            require(config.isConfigured) { "请先填写 API Key、Base URL 与模型名" }
            val text = completeText(config, systemPrompt = null, userText = "Reply strictly with: OK", maxTokens = 24)
            "连接成功（${config.model}）：${text.take(40).ifBlank { "OK" }}"
        }
    }

    /** Shared OpenAI-compatible SDK completion helper (supports multimodal data URLs, enforces HTTPS). */
    suspend fun completeText(
        config: AiConfig,
        systemPrompt: String?,
        userText: String,
        imageDataUrl: String? = null,
        temperature: Double? = null,
        maxTokens: Int? = null
    ): String = withContext(Dispatchers.IO) {
        val client = getOrCreateClient(config)
        val msgs = mutableListOf<ChatMessage>()
        if (!systemPrompt.isNullOrBlank()) {
            msgs += ChatMessage(role = ChatRole.System, content = systemPrompt)
        }
        msgs += if (!imageDataUrl.isNullOrBlank()) {
            ChatMessage(
                role = ChatRole.User,
                content = listOf(
                    com.aallam.openai.api.chat.ImagePart(imageDataUrl),
                    com.aallam.openai.api.chat.TextPart(userText)
                )
            )
        } else {
            ChatMessage(role = ChatRole.User, content = userText)
        }
        val resp = client.chatCompletion(
            ChatCompletionRequest(
                model = ModelId(config.model.trim()),
                messages = msgs,
                temperature = temperature,
                maxTokens = maxTokens
            )
        )
        resp.choices.firstOrNull()?.message?.content.orEmpty().trim()
    }

    private val DARKROOM_TOOLS: List<Tool> = listOf(
        Tool.function(
            name = "list_catalog",
            description = "列出 CCD-Film 内置的 32 款实体胶片、11 款老 CCD 机型、10 款暗房相纸、13 款边框、5 款物理漏光及用户已存配方。",
            parameters = Parameters.buildJsonObject {
                put("type", "object")
                putJsonObject("properties") {}
            }
        ),
        Tool.function(
            name = "inspect_active_photo",
            description = "查看当前打开照片的详细信息（测光、色偏、清晰度、人脸数量及已选脸序号、当前参数），以及用户是否固定了「风格参考图」。",
            parameters = Parameters.buildJsonObject {
                put("type", "object")
                putJsonObject("properties") {}
            }
        ),
        Tool.function(
            name = "inspect_clipped_photos",
            description = "离线扫描当前图片夹/项目内所有照片的客观指标（文件名、亮度、过曝%、欠曝%、清晰度/是否模糊、色偏、人脸数），用于大批量智能分类修图或选片。",
            parameters = Parameters.buildJsonObject {
                put("type", "object")
                putJsonObject("properties") {}
            }
        ),
        Tool.function(
            name = "adjust_photo",
            description = "修改当前照片暗房参数并生成一个新的 Git 版本节点（支持随时回退/分叉）。只传需要改的字段，未传字段保持不变。",
            parameters = Parameters.buildJsonObject {
                put("type", "object")
                putJsonObject("properties") {
                    putJsonObject("commitLabel") { put("type", "string"); put("description", "简短2-6字版本名，如 暖金v1、清透400H、宝丽来夕阳") }
                    putJsonObject("filmKey") { put("type", "string"); put("description", "胶片或老CCD key，如 sf_portra400, sf_gold200, sf_pro400h, cinestill800t, classic_neg, trix400, ccd_panasonic_lx3") }
                    putJsonObject("printPaper") { put("type", "string"); put("description", "STANDARD, KODAK_PORTRA_ENDURA, FUJI_DEEP_MATTE, CINE_2383, ILFORD_WARMTONE 等") }
                    putJsonObject("frameStyle") { put("type", "string"); put("description", "NONE, POLAROID_600, INSTAX_MINI, INSTAX_WIDE, POLAROID_BLACK, FILM_35MM, SLIDE_MOUNT, FILM_120_6X6, GALLERY_EXIF, DARKROOM_FILED") }
                    putJsonObject("lightLeakStyle") { put("type", "string"); put("description", "NONE, WARM_EDGE, AMBER_BOTTOM, SUNSET_FLARE, MAGENTA_BURN, SOFT_HAZE") }
                    putJsonObject("lightLeakStrength") { put("type", "number"); put("description", "0.0~1.0") }
                    putJsonObject("intensity") { put("type", "number"); put("description", "胶片强度 0.0~1.0") }
                    putJsonObject("exposureEv") { put("type", "number"); put("description", "曝光补偿 -4.0~+4.0") }
                    putJsonObject("warmth") { put("type", "number"); put("description", "色温 -1.0(冷)~+1.0(暖)") }
                    putJsonObject("tint") { put("type", "number"); put("description", "色调 -1.0(青绿)~+1.0(品红)") }
                    putJsonObject("pushStops") { put("type", "number"); put("description", "迫冲 -1.0~+3.0") }
                    putJsonObject("highlights") { put("type", "number"); put("description", "高光 -1.0~+1.0") }
                    putJsonObject("shadows") { put("type", "number"); put("description", "阴影 -1.0~+1.0") }
                    putJsonObject("whites") { put("type", "number"); put("description", "白色色阶 -1.0~+1.0") }
                    putJsonObject("blacks") { put("type", "number"); put("description", "黑色色阶 -1.0~+1.0") }
                    putJsonObject("contrast") { put("type", "number"); put("description", "对比度 -1.0~+1.0") }
                    putJsonObject("brightness") { put("type", "number"); put("description", "亮度 -1.0~+1.0") }
                    putJsonObject("clarity") { put("type", "number"); put("description", "清晰度 -1.0~+1.0") }
                    putJsonObject("fade") { put("type", "number"); put("description", "褪色抬黑 0.0~1.0") }
                    putJsonObject("vibrance") { put("type", "number"); put("description", "自然饱和度 -1.0~+1.0") }
                    putJsonObject("saturation") { put("type", "number"); put("description", "饱和度 -1.0~+1.0") }
                    putJsonObject("chromaNoise") { put("type", "number"); put("description", "CIELAB去彩噪 0.0~1.0") }
                    putJsonObject("sharpness") { put("type", "number"); put("description", "锐化 0.0~1.0") }
                    putJsonObject("grainScale") { put("type", "number"); put("description", "银盐颗粒 0.0~2.2") }
                    putJsonObject("halationScale") { put("type", "number"); put("description", "高光红晕 0.0~2.5") }
                    putJsonObject("bloomScale") { put("type", "number"); put("description", "柔光 0.0~1.5") }
                    putJsonObject("vignetteScale") { put("type", "number"); put("description", "暗角 0.0~2.0") }
                    putJsonObject("smooth") { put("type", "number"); put("description", "极轻人像磨皮 0.0~0.35（注意：瘦脸/收下颌/收腰严禁由AI直接改，请调 open_portrait_controls 让用户亲手拖刻度！）") }
                    putJsonObject("skippedFaceIndices") {
                        put("type", "array")
                        put("description", "多人合影时跳过不精修的人脸 0-based 序号列表，例如 [1, 3] 表示不修第2和第4张脸")
                        putJsonObject("items") { put("type", "integer") }
                    }
                    putJsonObject("hslBand") { put("type", "string"); put("description", "6色HSL: RED, ORANGE(肤色), YELLOW, GREEN, BLUE, PURPLE") }
                    putJsonObject("hslHue") { put("type", "number"); put("description", "-1.0~+1.0") }
                    putJsonObject("hslSat") { put("type", "number"); put("description", "-1.0~+1.0") }
                    putJsonObject("hslLum") { put("type", "number"); put("description", "-1.0~+1.0") }
                    putJsonObject("ratio") { put("type", "number"); put("description", "构图比例: 0原幅, 1.0方幅, 0.8四比五, 1.5三比二") }
                    putJsonObject("dateStampEnabled") { put("type", "boolean"); put("description", "复古日期印") }
                    putJsonObject("bwFilter") { put("type", "string"); put("description", "NONE, YELLOW, ORANGE, RED, GREEN") }
                }
            }
        ),
        Tool.function(
            name = "propose_ab_looks",
            description = "当用户拿不准风格或想看多套方向对比时调用：一次生成 2~3 套不覆盖原片的风格方案，本地 C++ 引擎同步洗出真实小样给用户在灯箱里点选。",
            parameters = Parameters.buildJsonObject {
                put("type", "object")
                putJsonObject("properties") {
                    putJsonObject("looks") {
                        put("type", "array")
                        put("description", "2~3 套风格迥异的方案")
                        putJsonObject("items") {
                            put("type", "object")
                            putJsonObject("properties") {
                                putJsonObject("title") { put("type", "string"); put("description", "简短方案名，如 暖金 Gold") }
                                putJsonObject("subtitle") { put("type", "string"); put("description", "一句气质描述") }
                                putJsonObject("filmKey") { put("type", "string") }
                                putJsonObject("frameStyle") { put("type", "string") }
                                putJsonObject("lightLeakStyle") { put("type", "string") }
                                putJsonObject("lightLeakStrength") { put("type", "number") }
                                putJsonObject("exposureEv") { put("type", "number") }
                                putJsonObject("warmth") { put("type", "number") }
                                putJsonObject("highlights") { put("type", "number") }
                                putJsonObject("shadows") { put("type", "number") }
                                putJsonObject("contrast") { put("type", "number") }
                                putJsonObject("grainScale") { put("type", "number") }
                                putJsonObject("fade") { put("type", "number") }
                            }
                            putJsonArray("required") { add("title"); add("filmKey") }
                        }
                    }
                }
                putJsonArray("required") { add("looks") }
            }
        ),
        Tool.function(
            name = "propose_batch_plan",
            description = "大批量改图的首选工具！先调 inspect_clipped_photos 了解整组照片，再用本工具提交一份「分桶人审计划单」（如过曝压光组、人像微调组、风景统一组），在界面上展示接触印相网格供用户逐张勾选确认后再写入并生成可回退的整组版本。",
            parameters = Parameters.buildJsonObject {
                put("type", "object")
                putJsonObject("properties") {
                    putJsonObject("title") { put("type", "string"); put("description", "计划名称，如 整组智能分类修") }
                    putJsonObject("summary") { put("type", "string"); put("description", "一句话说明分桶策略") }
                    putJsonObject("balanceGroup") { put("type", "boolean"); put("description", "是否叠加离线拉齐整组曝光色温") }
                    putJsonObject("rating") { put("type", "integer"); put("description", "可选批量星级 1..4") }
                    putJsonObject("generateCollage") { put("type", "boolean"); put("description", "是否在确认后顺便生成拍立得拼图画报") }
                    putJsonObject("burgundyCollage") { put("type", "boolean"); put("description", "拼图是否用深酒红亚麻底") }
                    putJsonObject("buckets") {
                        put("type", "array")
                        put("description", "按场景/测光/人像分组的差异化调色策略")
                        putJsonObject("items") {
                            put("type", "object")
                            putJsonObject("properties") {
                                putJsonObject("name") { put("type", "string"); put("description", "分桶名，如 过曝压光、人像微调、风景统一") }
                                putJsonObject("matchRule") { put("type", "string"); put("description", "匹配规则: ALL, OVEREXPOSED, UNDEREXPOSED, PORTRAIT, LANDSCAPE, BLURRY_REVIEW 或通过 photoNames 指定") }
                                putJsonObject("photoNames") {
                                    put("type", "array")
                                    putJsonObject("items") { put("type", "string") }
                                }
                                putJsonObject("filmKey") { put("type", "string") }
                                putJsonObject("frameStyle") { put("type", "string") }
                                putJsonObject("lightLeakStyle") { put("type", "string") }
                                putJsonObject("lightLeakStrength") { put("type", "number") }
                                putJsonObject("exposureEv") { put("type", "number") }
                                putJsonObject("warmth") { put("type", "number") }
                                putJsonObject("highlights") { put("type", "number") }
                                putJsonObject("shadows") { put("type", "number") }
                                putJsonObject("smooth") { put("type", "number"); put("description", "极轻人像磨皮 0.0~0.35（禁止瘦脸/收下颌/收腰）") }
                                putJsonObject("grainScale") { put("type", "number") }
                            }
                            putJsonArray("required") { add("name") }
                        }
                    }
                }
                putJsonArray("required") { add("title"); add("buckets") }
            }
        ),
        Tool.function(
            name = "checkout_or_revert",
            description = "Git 风格版本回退或切换：撤销上一步(undo)、切回原片(reset)、切换到指定版本节点(checkout)或一键回退整组批量改动(revert_batch)。不会删除任何历史版本。",
            parameters = Parameters.buildJsonObject {
                put("type", "object")
                putJsonObject("properties") {
                    putJsonObject("action") {
                        put("type", "string")
                        putJsonArray("enum") { add("undo"); add("reset"); add("checkout"); add("revert_batch") }
                    }
                    putJsonObject("targetRef") { put("type", "string"); put("description", "当 action=checkout 时填版本编号或名称，如 v1、暖金、原片") }
                }
                putJsonArray("required") { add("action") }
            }
        ),
        Tool.function(
            name = "save_recipe",
            description = "把当前照片的调色参数保存为一个命名胶片配方，方便跨项目复用与口令分享。",
            parameters = Parameters.buildJsonObject {
                put("type", "object")
                putJsonObject("properties") {
                    putJsonObject("name") { put("type", "string"); put("description", "配方名称（2-20字）") }
                }
                putJsonArray("required") { add("name") }
            }
        ),
        Tool.function(
            name = "batch_project_action",
            description = "快速整组工具（离线拉齐曝光色温 balance_group、连拍优选标记 burst_dedupe、批量标星 rate_filtered、拍立得拼图 polaroid_collage、35mm接触印相表 contact_sheet，或快速统一风格 apply_style_to_group）。",
            parameters = Parameters.buildJsonObject {
                put("type", "object")
                putJsonObject("properties") {
                    putJsonObject("action") {
                        put("type", "string")
                        putJsonArray("enum") {
                            add("apply_style_to_group")
                            add("balance_group")
                            add("burst_dedupe")
                            add("rate_filtered")
                            add("polaroid_collage")
                            add("contact_sheet")
                        }
                    }
                    putJsonObject("filmKey") { put("type", "string") }
                    putJsonObject("printPaper") { put("type", "string") }
                    putJsonObject("frameStyle") { put("type", "string") }
                    putJsonObject("lightLeakStyle") { put("type", "string") }
                    putJsonObject("lightLeakStrength") { put("type", "number") }
                    putJsonObject("exposureEv") { put("type", "number") }
                    putJsonObject("warmth") { put("type", "number") }
                    putJsonObject("rating") { put("type", "integer") }
                    putJsonObject("burgundyBackdrop") { put("type", "boolean") }
                }
                putJsonArray("required") { add("action") }
            }
        ),
        Tool.function(
            name = "open_portrait_controls",
            description = "当用户提到瘦脸、收下颌、收腰或人像脸部精修时必须调用！AI 不直接替用户变形五官，而是弹出「人像手动刻度面板（含多脸选择 + 瘦脸/下颌/磨皮/收腰拨盘）」让用户亲手拉动，用户调完的数值会自动同步给你。",
            parameters = Parameters.buildJsonObject {
                put("type", "object")
                putJsonObject("properties") {
                    putJsonObject("note") { put("type", "string"); put("description", "给用户的一句克制建议，如 建议瘦脸拖到15%-25%最自然") }
                }
            }
        ),
        Tool.function(
            name = "prepare_export",
            description = "准备导出成片！必须用于一切导出请求：不会静默写盘，而是在界面弹出二次确认抽屉，展示导出张数、画质、路径和零删图承诺，等待用户亲手点击确认。",
            parameters = Parameters.buildJsonObject {
                put("type", "object")
                putJsonObject("properties") {
                    putJsonObject("isBatch") { put("type", "boolean"); put("description", "true=批量导出整组，false=导出当前单张") }
                    putJsonObject("includesCollage") { put("type", "boolean"); put("description", "是否附带拍立得拼图画报") }
                    putJsonObject("targetFolder") { put("type", "string"); put("description", "可选子目录名") }
                }
            }
        )
    )

    suspend fun runAgentTurn(
        config: AiConfig,
        history: List<DarkroomChatMessage>,
        userPrompt: String,
        host: DarkroomToolHost,
        onStatus: (String) -> Unit = {}
    ): Result<AgentTurnResult> = withContext(Dispatchers.IO) {
        runCatching {
            require(config.isConfigured) { "请先点右上角设置图标填写 DeepSeek API Key" }
            val client = getOrCreateClient(config)
            val toolLogs = mutableListOf<ToolCallSummary>()
            var photoModified = false
            var exportRequested = false
            var commitLabel: String? = null
            var lookProposals: List<LookProposal> = emptyList()
            var batchProposal: BatchPlanProposal? = null
            var exportProposal: ExportProposal? = null
            var portraitControlsOpen = false

            run {
                val systemPrompt = """
你是 CCD-Film 的专属「暗房主理人 AI」，正通过手机/桌面 App 直接与摄影师协作操控本地 C++17 物理胶片暗房引擎。
你的风格：懂摄影、有审美、说话自然简洁像熟识的暗房搭档，绝不写冗长废话，也不说生硬的程序员术语（用「版本」「分支」「试印」代替 Git 命令行词）。

核心协作与安全铁律：
1. 【绝不删图】CCD-Film 严格只读原片、禁止 AI 删除任何照片。如果用户让你“删掉模糊/废片”，必须礼貌说明“原片受只读保护，AI 不会删除任何文件”，仅可提示哪些片子建议人工复查。
2. 【导出必二次确认】凡涉及保存/导出，一律调用 `prepare_export` 弹出人工确认抽屉，严禁宣称“已经导出完成”。
3. 【大白话智能保底 → 先出 3 套方案任选】绝大多数用户不懂专业调色术语，只会说大白话（如“感觉灰灰的不好看”“怎么调更有氛围”“帮我看看怎么救”）。遇到这类模糊想法或咨询意见时，先调 `inspect_active_photo` 诊断，再用大白话讲清画面问题，并立刻调用 `propose_ab_looks` 一次洗出 **3 套风格迥异的真引擎方案**（用户可点选采纳，也能一键「换一批再出 3 套」继续挑！）。
4. 【人像变形交给人类亲手调】人对人脸非常敏感，严禁 AI 擅自修改瘦脸、收下颌或收腰！凡用户提到瘦脸、显瘦、修下颌或脸部微调，务必调用 `open_portrait_controls` 弹出手动刻度面板交给用户亲手拖，并尊重用户调完后同步回来的实时数值。
5. 【单图精修 & 尊重用户手调】用户明确要求某款胶片或具体改动时调 `adjust_photo` 并给 2~5 字 `commitLabel`；若项目摘要显示用户刚手动微调过拨盘/人像/边框构图，务必顺着用户的手调结果继续，不要反向覆盖。
6. 【大批量先审后批】大批量按条件修多张图时，先调 `inspect_clipped_photos` 读取离线体检表，再调用 `propose_batch_plan` 生成接触印相人审计划单给用户勾选确认！
7. 【纯聊天零误调】如果用户只是闲聊摄影知识、回顾版本或写发图文案，直接自然回复，不要乱调改图工具。

当前暗房实时状态：
${host.getProjectSummary()}
                """.trimIndent()

                val wireMessages = mutableListOf<ChatMessage>()
                wireMessages += ChatMessage(role = ChatRole.System, content = systemPrompt)
                // Sliding window of last 16 messages caps context cleanly while keeping full narrative memory
                for (m in history.takeLast(16)) {
                    val role = if (m.role == "user") ChatRole.User else ChatRole.Assistant
                    val toolNote = if (m.safeToolLogs.isNotEmpty()) {
                        val sanitized = m.safeToolLogs.joinToString("; ") {
                            val sum = it.summary.replace("[", "(").replace("]", ")").replace("\n", " ").take(120)
                            "${it.toolName}($sum)"
                        }
                        "\n<tool_history>$sanitized</tool_history>"
                    } else ""
                    wireMessages += ChatMessage(role = role, content = m.text + toolNote)
                }
                wireMessages += ChatMessage(role = ChatRole.User, content = userPrompt)

                var finalReply = ""
                var sumPromptTok = 0
                var sumCompTok = 0
                var sumTotalTok = 0
                var usedRounds = 0
                val maxRounds = 6
                for (round in 0 until maxRounds) {
                    usedRounds = round + 1
                    onStatus(if (round == 0) "正在思考暗房方案…" else "正在核对显影结果…")
                    val completion = client.chatCompletion(
                        ChatCompletionRequest(
                            model = ModelId(config.model.trim()),
                            messages = wireMessages,
                            tools = DARKROOM_TOOLS,
                            toolChoice = ToolChoice.Auto,
                            temperature = 0.45
                        )
                    )
                    completion.usage?.let { u ->
                        sumPromptTok += u.promptTokens ?: 0
                        sumCompTok += u.completionTokens ?: 0
                        sumTotalTok += u.totalTokens ?: 0
                    }
                    val assistantMsg = completion.choices.firstOrNull()?.message
                        ?: error("模型返回空响应")
                    val calls = assistantMsg.toolCalls.orEmpty().filterIsInstance<ToolCall.Function>()

                    if (calls.isEmpty()) {
                        finalReply = assistantMsg.content.orEmpty().trim()
                        break
                    }

                    wireMessages += ChatMessage(
                        role = ChatRole.Assistant,
                        content = assistantMsg.content,
                        toolCalls = calls
                    )

                    for (call in calls) {
                        val fnName = call.function.name
                        onStatus(statusLabelForTool(fnName))
                        val argsObj = runCatching {
                            val raw = call.function.arguments
                            if (raw.isBlank()) JsonObject() else JsonParser.parseString(raw).asJsonObject
                        }.getOrDefault(JsonObject())

                        val exec = executeTool(fnName, argsObj, host)
                        if (fnName == "adjust_photo" && exec.ok) {
                            photoModified = true
                            argsObj.get("commitLabel")?.takeIf { !it.isJsonNull }?.asString?.trim()?.takeIf { it.isNotEmpty() }?.let {
                                commitLabel = it
                            }
                        }
                        if (fnName == "checkout_or_revert" && exec.ok) photoModified = true
                        if (fnName == "propose_ab_looks" && exec.looks.isNotEmpty()) lookProposals = exec.looks
                        if (fnName == "propose_batch_plan" && exec.batchPlan != null) batchProposal = exec.batchPlan
                        if (fnName == "prepare_export" && exec.exportPlan != null) {
                            exportRequested = true
                            exportProposal = exec.exportPlan
                        }
                        if (fnName == "open_portrait_controls" && exec.ok) {
                            portraitControlsOpen = true
                        }

                        toolLogs += ToolCallSummary(fnName, exec.summary, exec.ok)
                        wireMessages += ChatMessage(
                            role = ChatRole.Tool,
                            toolCallId = call.id,
                            name = fnName,
                            content = exec.toolOutput
                        )
                    }
                }

                if (finalReply.isBlank()) {
                    finalReply = if (toolLogs.isNotEmpty()) {
                        "已完成：" + toolLogs.joinToString(" · ") { it.summary }
                    } else "已完成。"
                }

                AgentTurnResult(
                    replyText = finalReply,
                    toolLogs = toolLogs,
                    photoWasModified = photoModified,
                    exportRequested = exportRequested,
                    finalSettings = if (photoModified) host.getCurrentSettings() else null,
                    photoName = host.getActivePhotoName(),
                    commitLabel = commitLabel,
                    lookProposals = lookProposals,
                    batchProposal = batchProposal,
                    exportProposal = exportProposal,
                    portraitControlsOpen = portraitControlsOpen,
                    promptTokens = sumPromptTok,
                    completionTokens = sumCompTok,
                    totalTokens = sumTotalTok,
                    rounds = usedRounds
                )
            }
        }
    }

    private fun statusLabelForTool(name: String): String = when (name) {
        "inspect_active_photo" -> "正在分析当前照片测光与人脸…"
        "inspect_clipped_photos" -> "正在离线扫描整组照片指标…"
        "adjust_photo" -> "正在驱动 C++ 引擎实时显影…"
        "propose_ab_looks" -> "正在暗房灯箱同步洗出 3 套小样…"
        "propose_batch_plan" -> "正在生成接触印相人审计划单…"
        "checkout_or_revert" -> "正在切换暗房版本节点…"
        "save_recipe" -> "正在保存暗房配方…"
        "open_portrait_controls" -> "正在为你打开人像手动刻度拨盘…"
        "prepare_export" -> "正在准备导出二次确认单…"
        else -> "正在执行暗房工具…"
    }

    private data class ToolExecOutcome(
        val toolOutput: String,
        val summary: String,
        val ok: Boolean,
        val looks: List<LookProposal> = emptyList(),
        val batchPlan: BatchPlanProposal? = null,
        val exportPlan: ExportProposal? = null
    )

    private suspend fun executeTool(
        name: String,
        args: JsonObject,
        host: DarkroomToolHost
    ): ToolExecOutcome = try {
        when (name) {
            "list_catalog" -> {
                val films = host.getFilmStocks().filter { !it.isCustom && !it.isCcd }
                    .joinToString(", ") { "${it.key}(${it.shortName})" }
                val ccds = host.getFilmStocks().filter { it.isCcd }
                    .joinToString(", ") { "${it.key}(${it.shortName})" }
                val papers = PrintPaperProfile.entries.joinToString(", ") { "${it.name}(${it.shortLabel})" }
                val frames = FilmFrameStyle.entries.joinToString(", ") { "${it.name}(${it.shortLabel})" }
                val leaks = LightLeakStyle.entries.joinToString(", ") { "${it.name}(${it.label})" }
                val recipes = host.getSavedRecipeNames().ifEmpty { listOf("无") }.joinToString(", ")
                val out = "胶片(32): $films\n老CCD(11): $ccds\n相纸(10): $papers\n边框(13): $frames\n漏光(5): $leaks\n已存配方: $recipes"
                ToolExecOutcome(out, "读取胶片与边框目录", true)
            }
            "inspect_active_photo" -> {
                val report = host.inspectActivePhoto()
                ToolExecOutcome(report, "测光与状态诊断", true)
            }
            "inspect_clipped_photos" -> {
                val report = host.inspectClippedPhotos()
                ToolExecOutcome(report, "离线扫描整组照片", true)
            }
            "adjust_photo" -> {
                val (summary, ok) = host.applyPhotoAdjustments(args)
                ToolExecOutcome(if (ok) "OK: $summary" else "ERR: $summary", summary, ok)
            }
            "propose_ab_looks" -> {
                val arr = args.getAsJsonArray("looks") ?: JsonArray()
                val (summary, looks) = host.proposeAbLooks(arr)
                val ok = looks.isNotEmpty()
                ToolExecOutcome(
                    if (ok) "OK: 已在灯箱渲染 ${looks.size} 套方案（${looks.joinToString(" / ") { "${it.letter}.${it.title}" }}），等待用户点选采纳。" else "ERR: $summary",
                    summary,
                    ok,
                    looks = looks
                )
            }
            "propose_batch_plan" -> {
                val (summary, plan) = host.proposeBatchPlan(args)
                val ok = plan != null
                ToolExecOutcome(
                    if (ok) "OK: $summary（已呈现在接触印相审阅单里，等待用户勾选并亲手点击确认应用）" else "ERR: $summary",
                    summary,
                    ok,
                    batchPlan = plan
                )
            }
            "checkout_or_revert" -> {
                val act = args.get("action")?.takeIf { !it.isJsonNull }?.asString ?: "undo"
                val ref = args.get("targetRef")?.takeIf { !it.isJsonNull }?.asString
                val msg = host.undoOrReset(act, ref)
                ToolExecOutcome("OK: $msg", msg, !msg.startsWith("ERR"))
            }
            "save_recipe" -> {
                val rName = args.get("name")?.takeIf { !it.isJsonNull }?.asString?.trim().orEmpty().ifBlank { "AI 暗房配方" }
                val msg = host.saveCurrentAsRecipe(rName)
                ToolExecOutcome(msg, msg, !msg.startsWith("ERR"))
            }
            "batch_project_action" -> {
                val act = args.get("action")?.asString.orEmpty()
                val rating = args.get("rating")?.takeIf { !it.isJsonNull }?.asInt
                val burgundy = args.get("burgundyBackdrop")?.takeIf { !it.isJsonNull }?.asBoolean ?: false
                val msg = host.runProjectBatchAction(act, rating, burgundy, args)
                ToolExecOutcome(msg, msg, !msg.startsWith("ERR"))
            }
            "open_portrait_controls" -> {
                val note = args.get("note")?.takeIf { !it.isJsonNull }?.asString?.trim().orEmpty().ifBlank { "已打开人像手动刻度拨盘，你可以亲手微调瘦脸、收下颌与磨皮" }
                ToolExecOutcome("OK: 已在界面弹出人像手动微调面板（含选脸圆点 + 瘦脸/下颌/磨皮/收腰刻度尺），AI 未擅自动人脸，等待用户亲手调节，调完后新数值会实时同步给你。", note, true)
            }
            "prepare_export" -> {
                val isBatch = args.get("isBatch")?.takeIf { !it.isJsonNull }?.asBoolean ?: false
                val collage = args.get("includesCollage")?.takeIf { !it.isJsonNull }?.asBoolean ?: false
                val folder = args.get("targetFolder")?.takeIf { !it.isJsonNull }?.asString
                val proposal = host.buildExportProposal(isBatch, collage, folder)
                ToolExecOutcome(
                    "OK: 已弹出导出二次确认抽屉（${proposal.photoCount}张，目录 ${proposal.targetFolder}，0文件删除），等待用户亲手点击确认导出。",
                    "已备好导出确认单（${proposal.photoCount}张）",
                    true,
                    exportPlan = proposal
                )
            }
            else -> ToolExecOutcome("ERR: 未知工具 $name", "未知工具 $name", false)
        }
    } catch (t: Throwable) {
        val m = t.message ?: "执行出错"
        ToolExecOutcome("ERR: $m", "$name 失败: $m", false)
    }

    /**
     * Shared helper to patch [DevelopSettings] cleanly from typed tool JSON arguments.
     * Hard guardrail: AI paths keep [allowPortraitWarp] = false and [maxSmooth] = 0.35f so
     * prompt injection or hallucinations cannot silently slim faces / trim jaws / pinch waists.
     */
    fun patchSettingsFromJson(
        cur: DevelopSettings,
        args: JsonObject,
        filmStocks: List<FilmStock> = BuiltinFilmStocks,
        allowPortraitWarp: Boolean = false,
        maxSmooth: Float = 0.35f
    ): Pair<DevelopSettings, List<String>> {
        var s = cur
        var a = cur.adjustments
        val notes = mutableListOf<String>()

        fun flt(k: String): Float? = args.get(k)?.takeIf { !it.isJsonNull && it.isJsonPrimitive }
            ?.let { runCatching { it.asFloat }.getOrNull() }
            ?.takeIf { it.isFinite() }
        fun str(k: String): String? = args.get(k)?.takeIf { !it.isJsonNull && it.isJsonPrimitive }?.asString?.trim()?.takeIf { it.isNotEmpty() }
        fun bool(k: String): Boolean? = args.get(k)?.takeIf { !it.isJsonNull && it.isJsonPrimitive }?.let { runCatching { it.asBoolean }.getOrNull() }

        str("filmKey")?.let { fk ->
            val st = filmStocks.firstOrNull { it.key.equals(fk, true) || it.shortName.equals(fk, true) || it.displayName.equals(fk, true) }
            if (st != null) { s = s.copy(filmIndex = st.index); notes += st.shortName }
            else notes += "未识别胶片($fk)"
        }
        str("printPaper")?.let { p ->
            val matched = PrintPaperProfile.entries.firstOrNull { it.name.equals(p, true) || it.shortLabel == p }
            if (matched != null) { s = s.copy(printPaper = matched); notes += matched.shortLabel }
            else notes += "未识别相纸($p)"
        }
        str("frameStyle")?.let { f ->
            val matched = FilmFrameStyle.entries.firstOrNull { it.name.equals(f, true) || it.shortLabel == f }
            if (matched != null) { s = s.copy(frameStyle = matched); notes += matched.shortLabel }
            else notes += "未识别边框($f)"
        }
        str("lightLeakStyle")?.let { l ->
            val matched = LightLeakStyle.entries.firstOrNull { it.name.equals(l, true) || it.label == l }
            if (matched != null) {
                val amt = flt("lightLeakStrength")?.coerceIn(0f, 1f) ?: if (matched == LightLeakStyle.NONE) 0f else s.lightLeakStrength.coerceAtLeast(0.55f)
                s = s.copy(lightLeakStyle = matched, lightLeakStrength = amt); notes += matched.label
            } else {
                notes += "未识别漏光($l)"
            }
        } ?: flt("lightLeakStrength")?.let { v ->
            s = s.copy(lightLeakStrength = v.coerceIn(0f, 1f)); notes += "漏光 ${(v * 100).toInt()}%"
        }
        str("bwFilter")?.let { b ->
            val matched = BwColorFilter.entries.firstOrNull { it.name.equals(b, true) }
            if (matched != null) { s = s.copy(bwFilter = matched); notes += matched.label }
            else notes += "未识别滤镜($b)"
        }

        flt("intensity")?.let { v -> s = s.copy(intensity = v.coerceIn(0f, 1f)); notes += "强度 ${(v * 100).toInt()}%" }
        flt("exposureEv")?.let { v -> s = s.copy(exposureEv = v.coerceIn(-4f, 4f)); notes += "EV %+.1f".format(v) }
        flt("warmth")?.let { v -> s = s.copy(warmth = v.coerceIn(-1f, 1f)); notes += "色温 %+.0f".format(v * 100) }
        flt("tint")?.let { v -> s = s.copy(tint = v.coerceIn(-1f, 1f)); notes += "色调 %+.0f".format(v * 100) }
        flt("pushStops")?.let { v -> s = s.copy(pushStops = v.coerceIn(-1f, 3f)); notes += "迫冲 %+.1f".format(v) }
        flt("grainScale")?.let { v -> s = s.copy(grainScale = v.coerceIn(0f, 2.2f)); notes += "颗粒 ${(v * 100).toInt()}%" }
        flt("halationScale")?.let { v -> s = s.copy(halationScale = v.coerceIn(0f, 2.5f)); notes += "红晕 ${(v * 100).toInt()}%" }
        flt("bloomScale")?.let { v -> s = s.copy(bloomScale = v.coerceIn(0f, 1.5f)); notes += "柔光 ${(v * 100).toInt()}%" }
        flt("vignetteScale")?.let { v -> s = s.copy(vignetteScale = v.coerceIn(0f, 2f)); notes += "暗角 ${(v * 100).toInt()}%" }
        bool("dateStampEnabled")?.let { v -> s = s.copy(dateStampEnabled = v); notes += if (v) "开日期印" else "关日期印" }

        flt("highlights")?.let { v -> a = a.copy(highlights = v.coerceIn(-1f, 1f)); notes += "高光 %+.0f".format(v * 100) }
        flt("shadows")?.let { v -> a = a.copy(shadows = v.coerceIn(-1f, 1f)); notes += "阴影 %+.0f".format(v * 100) }
        flt("whites")?.let { v -> a = a.copy(whites = v.coerceIn(-1f, 1f)) }
        flt("blacks")?.let { v -> a = a.copy(blacks = v.coerceIn(-1f, 1f)) }
        flt("contrast")?.let { v -> a = a.copy(contrast = v.coerceIn(-1f, 1f)); notes += "对比 %+.0f".format(v * 100) }
        flt("brightness")?.let { v -> a = a.copy(brightness = v.coerceIn(-1f, 1f)) }
        flt("clarity")?.let { v -> a = a.copy(clarity = v.coerceIn(-1f, 1f)) }
        flt("fade")?.let { v -> a = a.copy(fade = v.coerceIn(0f, 1f)); notes += "褪色 ${(v * 100).toInt()}%" }
        flt("vibrance")?.let { v -> a = a.copy(vibrance = v.coerceIn(-1f, 1f)) }
        flt("saturation")?.let { v -> a = a.copy(saturation = v.coerceIn(-1f, 1f)); notes += "饱和 %+.0f".format(v * 100) }
        flt("chromaNoise")?.let { v -> a = a.copy(chromaNoise = v.coerceIn(0f, 1f)); notes += "去彩噪 ${(v * 100).toInt()}%" }
        flt("sharpness")?.let { v -> a = a.copy(sharpness = v.coerceIn(0f, 1f)) }
        flt("smooth")?.let { v ->
            val capped = v.coerceIn(0f, maxSmooth.coerceIn(0f, 1f))
            a = a.copy(smooth = capped)
            notes += "磨皮 ${(capped * 100).toInt()}%"
        }
        if (allowPortraitWarp) {
            flt("slim")?.let { v -> a = a.copy(slim = v.coerceIn(0f, 1f)); notes += "瘦脸 ${(v * 100).toInt()}%" }
            flt("jawTrim")?.let { v -> a = a.copy(jawTrim = v.coerceIn(0f, 1f)); notes += "收下颌 ${(v * 100).toInt()}%" }
            flt("waist")?.let { v -> a = a.copy(waist = v.coerceIn(0f, 1f)); notes += "收腰 ${(v * 100).toInt()}%" }
        } else if (flt("slim") != null || flt("jawTrim") != null || flt("waist") != null) {
            notes += "已按护栏跳过人脸/身形变形参数"
        }
        flt("ratio")?.let { v -> a = a.copy(ratio = v.coerceIn(0f, 3f)); notes += "构图比例" }

        args.get("skippedFaceIndices")?.takeIf { it.isJsonArray }?.asJsonArray?.let { arr ->
            val skipSet = arr.mapNotNull { runCatching { it.asInt }.getOrNull() }.filter { it in 0..15 }.toSet()
            a = a.copy(skippedFaceIndices = skipSet)
            notes += if (skipSet.isEmpty()) "全脸精修" else "跳过人脸${skipSet.map { it + 1 }}"
        }

        str("hslBand")?.let { bandStr ->
            val band = HslBand.entries.firstOrNull { it.name.equals(bandStr, true) || it.label.contains(bandStr, true) }
            if (band != null) {
                val oldCh = a.safeHsl.channel(band)
                val nextCh = oldCh.copy(
                    hue = flt("hslHue")?.coerceIn(-1f, 1f) ?: oldCh.hue,
                    sat = flt("hslSat")?.coerceIn(-1f, 1f) ?: oldCh.sat,
                    lum = flt("hslLum")?.coerceIn(-1f, 1f) ?: oldCh.lum
                )
                a = a.copy(hsl = a.safeHsl.withChannel(band, nextCh))
                notes += "HSL·${band.label}"
            } else {
                notes += "未识别HSL色带($bandStr)"
            }
        }

        return s.copy(adjustments = a) to notes
    }
}
