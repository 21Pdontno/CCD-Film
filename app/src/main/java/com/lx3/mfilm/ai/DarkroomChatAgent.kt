package com.lx3.mfilm.ai

import com.aallam.openai.api.chat.ChatCompletionRequest
import com.aallam.openai.api.chat.ChatMessage
import com.aallam.openai.api.chat.ChatResponseFormat
import com.aallam.openai.api.chat.ChatRole
import com.aallam.openai.api.chat.StreamOptions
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
import com.lx3.mfilm.model.BuiltinFilmStocks
import com.lx3.mfilm.model.DevelopSettings
import com.lx3.mfilm.model.FilmFrameStyle
import com.lx3.mfilm.model.FilmStock
import com.lx3.mfilm.model.LightLeakStyle
import com.lx3.mfilm.model.PrintPaperProfile
import com.lx3.mfilm.settings.DarkroomJson
import com.lx3.mfilm.settings.DevelopParameterRegistry
import com.lx3.mfilm.settings.DevelopParameterRegistry.putSettingsSchemaObject
import com.lx3.mfilm.settings.optBool
import com.lx3.mfilm.settings.optInt
import com.lx3.mfilm.settings.optStr
import io.ktor.http.URLProtocol
import io.ktor.http.Url
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import java.util.UUID
import kotlin.time.Duration.Companion.seconds

/**
 * Callback bridge connecting the OpenAI/DeepSeek tool-calling agent to the live CCD-Film app engine.
 * Fully typed on `kotlinx.serialization.json` (zero Gson leak). ZERO delete/trash methods exist!
 */
interface DarkroomToolHost {
    fun getFilmStocks(): List<FilmStock>
    fun getSavedRecipeNames(): List<String>
    fun getProjectSummary(): String
    fun getCurrentSettings(): DevelopSettings
    fun getActivePhotoName(): String?
    fun getAgentMode(): AgentMode = AgentMode.ACT
    fun getLockedDomains(): Set<String> = emptySet()
    fun getProjectMemory(): ProjectMemoryBrief = ProjectMemoryBrief()
    suspend fun updateProjectMemory(args: JsonObject): String = "已更新项目美学记忆"
    suspend fun applyCompactedSummary(summary: String, compactedUpToSeq: Long, compactedCount: Int) {}
    suspend fun startBackgroundScan(): String = "当前环境不支持后台扫描任务"
    suspend fun inspectActivePhoto(): String
    suspend fun inspectClippedPhotos(): String = "暂无批量图片夹清单"
    suspend fun applyPhotoAdjustments(args: JsonObject): Pair<String, Boolean>
    suspend fun proposeAbLooks(looks: JsonArray): Pair<String, List<LookProposal>> = "当前环境不支持试印灯箱" to emptyList()
    suspend fun proposeBatchPlan(args: JsonObject): Pair<String, BatchPlanProposal?> = "当前环境不支持批量计划单" to null
    suspend fun undoOrReset(action: String, targetRef: String? = null): String
    suspend fun saveCurrentAsRecipe(name: String): String
    suspend fun runProjectBatchAction(action: String, rating: Int?, burgundyCollage: Boolean, styleArgs: JsonObject = buildJsonObject {}): String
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
    val widgets: List<DarkroomWidgetType> = emptyList(),
    val reasoningText: String? = null,
    val mode: String = "ACT",
    val promptTokens: Int = 0,
    val completionTokens: Int = 0,
    val totalTokens: Int = 0,
    val rounds: Int = 1
)

/**
 * Agentic Darkroom Chat powered by `com.aallam.openai:openai-client:4.1.0`.
 * Uses Ktor `Url` validation, monotonic sequence-based rolling compaction, structured `JsonObject`
 * tool contracts backed by [DevelopParameterRegistry], and safe streaming tool-call accumulation.
 */
object DarkroomChatAgent {

    @Volatile private var cachedClientKey: Pair<String, String>? = null
    @Volatile private var cachedClient: OpenAI? = null

    const val DEFAULT_DEEPSEEK_MODEL = "deepseek-flash"
    const val DEFAULT_DEEPSEEK_REASONING_MODEL = "deepseek-v4-pro"

    internal fun validateSecureBaseUrl(baseUrl: String): String {
        var clean = baseUrl.trim().trimEnd('/')
        val suffixIdx = clean.lowercase().lastIndexOf("/chat/completions")
        if (suffixIdx >= 0 && suffixIdx + "/chat/completions".length == clean.length) {
            clean = clean.substring(0, suffixIdx).trimEnd('/')
        }
        val parsed = Url(clean)
        val scheme = parsed.protocol
        val host = parsed.host.trim('[', ']').lowercase()
        val isLoopback = host == "localhost" || host == "127.0.0.1" || host == "::1"
        require(scheme == URLProtocol.HTTPS || (scheme == URLProtocol.HTTP && isLoopback)) {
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

    /** Shared OpenAI-compatible SDK completion helper (supports multimodal data URLs & JSON object mode). */
    suspend fun completeText(
        config: AiConfig,
        systemPrompt: String?,
        userText: String,
        imageDataUrl: String? = null,
        temperature: Double? = null,
        maxTokens: Int? = null,
        jsonObjectMode: Boolean = false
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
                maxTokens = maxTokens,
                responseFormat = if (jsonObjectMode) ChatResponseFormat.JsonObject else null
            )
        )
        resp.choices.firstOrNull()?.message?.content.orEmpty().trim()
    }

    private fun buildDarkroomTools(): List<Tool> = listOf(
        Tool.function(
            name = "list_catalog",
            description = "列出 CCD-Film 内置的 ${DarkroomToolCore.catalogHeadline()} 及用户已存配方。",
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
                putSettingsSchemaObject(includeCommitLabel = true, includePortraitWarp = false)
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
            description = "大批量改图的首选工具！先调 inspect_clipped_photos 了解整组照片，再用本工具提交一份「分桶人审计划单」。",
            parameters = Parameters.buildJsonObject {
                put("type", "object")
                putJsonObject("properties") {
                    putJsonObject("title") { put("type", "string") }
                    putJsonObject("summary") { put("type", "string") }
                    putJsonObject("balanceGroup") { put("type", "boolean") }
                    putJsonObject("rating") { put("type", "integer") }
                    putJsonObject("generateCollage") { put("type", "boolean") }
                    putJsonObject("burgundyCollage") { put("type", "boolean") }
                    putJsonObject("buckets") {
                        put("type", "array")
                        putJsonObject("items") {
                            put("type", "object")
                            putJsonObject("properties") {
                                putJsonObject("name") { put("type", "string") }
                                putJsonObject("matchRule") { put("type", "string"); put("description", "ALL, OVEREXPOSED, UNDEREXPOSED, PORTRAIT, LANDSCAPE, BLURRY_REVIEW 或通过 photoNames 指定") }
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
            description = "Git 风格版本回退或切换：撤销上一步(undo)、切回原片(reset)、切换到指定版本节点(checkout)或一键回退整组批量改动(revert_batch)。",
            parameters = Parameters.buildJsonObject {
                put("type", "object")
                putJsonObject("properties") {
                    putJsonObject("action") {
                        put("type", "string")
                        putJsonArray("enum") { add("undo"); add("reset"); add("checkout"); add("revert_batch") }
                    }
                    putJsonObject("targetRef") { put("type", "string") }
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
                    putJsonObject("name") { put("type", "string") }
                }
                putJsonArray("required") { add("name") }
            }
        ),
        Tool.function(
            name = "batch_project_action",
            description = "快速整组工具（balance_group、burst_dedupe、rate_filtered、polaroid_collage、contact_sheet、apply_style_to_group）。",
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
            description = "当用户提到瘦脸、收下颌、收腰或人像脸部精修时必须调用！AI 不直接替用户变形五官，而是弹出人像手动刻度面板。",
            parameters = Parameters.buildJsonObject {
                put("type", "object")
                putJsonObject("properties") {
                    putJsonObject("note") { put("type", "string") }
                }
            }
        ),
        Tool.function(
            name = "prepare_export",
            description = "准备导出成片！不会静默写盘，而是弹出二次确认抽屉等待用户亲手确认。",
            parameters = Parameters.buildJsonObject {
                put("type", "object")
                putJsonObject("properties") {
                    putJsonObject("isBatch") { put("type", "boolean") }
                    putJsonObject("includesCollage") { put("type", "boolean") }
                    putJsonObject("targetFolder") { put("type", "string") }
                }
            }
        ),
        Tool.function(
            name = "show_darkroom_widget",
            description = "把软件原生的专业暗房交互控件直接弹进对话流，供摄影师亲手拖拽、挑卷、看直方图或分屏对比（双向同步主画布）！",
            parameters = Parameters.buildJsonObject {
                put("type", "object")
                putJsonObject("properties") {
                    putJsonObject("widgets") {
                        put("type", "array")
                        putJsonObject("items") {
                            put("type", "string")
                            putJsonArray("enum") {
                                DarkroomWidgetType.entries.forEach { add(it.name) }
                            }
                        }
                    }
                }
                putJsonArray("required") { add("widgets") }
            }
        ),
        Tool.function(
            name = "update_project_memory",
            description = "把本项目的长期美学基调、偏好胶卷、明确忌口、备忘或待办写入项目档案卡。",
            parameters = Parameters.buildJsonObject {
                put("type", "object")
                putJsonObject("properties") {
                    putJsonObject("theme") { put("type", "string") }
                    putJsonObject("preferredFilms") { put("type", "array"); putJsonObject("items") { put("type", "string") } }
                    putJsonObject("dislikes") { put("type", "array"); putJsonObject("items") { put("type", "string") } }
                    putJsonObject("notes") { put("type", "string") }
                    putJsonObject("todoItems") { put("type", "array"); putJsonObject("items") { put("type", "string") } }
                }
            }
        ),
        Tool.function(
            name = "start_background_scan",
            description = "提交持久化后台扫描任务，用户收起 AI 面板或切换照片也不会中断。",
            parameters = Parameters.buildJsonObject {
                put("type", "object")
                putJsonObject("properties") {}
            }
        )
    )

    private val DISCUSS_ONLY_TOOLS = setOf(
        "list_catalog", "inspect_active_photo", "inspect_clipped_photos",
        "show_darkroom_widget", "update_project_memory", "start_background_scan"
    )

    /**
     * Monotonic sequence-cursor history compaction.
     * Permanently fixes the old `takeLast(80)` infinite re-compaction bug where `80 - 68 = 12 >= 10`
     * triggered an extra paid LLM call on every single message once a session reached 80 messages!
     */
    private suspend fun maybeCompactHistory(
        config: AiConfig,
        history: List<DarkroomChatMessage>,
        host: DarkroomToolHost
    ): ProjectMemoryBrief {
        val memory = host.getProjectMemory()
        if (history.size <= 20) return memory
        val older = history.dropLast(12)
        val hasSeq = older.any { it.seq > 0L }
        val uncompacted = if (hasSeq) {
            older.filter { it.seq > memory.compactedUpToSeq }
        } else {
            val delta = history.size - memory.compactedMessageCount
            if (delta < 10) return memory else older
        }
        if (uncompacted.size < 10) return memory

        val newHighWater = uncompacted.maxOfOrNull { it.seq } ?: memory.compactedUpToSeq
        val transcript = uncompacted.joinToString("\n") { m ->
            val tag = if (m.role == "user") "摄影师" else "AI"
            "$tag: ${m.text.take(180)}"
        }.take(4000)
        val prompt = buildString {
            if (memory.rollingSummary.isNotBlank()) append("现有摘要：\n${memory.rollingSummary}\n\n")
            append("新增早期对话：\n$transcript\n\n")
            append("请用 220 字以内中文提炼保留：项目色调目标、用户明确偏好/忌口、关键版本决定和未完成事项，去掉寒暄废话。")
        }
        val compacted = runCatching {
            completeText(config, systemPrompt = "你是精炼的暗房项目记忆整理助手。", userText = prompt, temperature = 0.2, maxTokens = 320)
        }.getOrNull()?.trim().orEmpty()
        return if (compacted.isNotEmpty()) {
            val newCount = memory.compactedMessageCount + uncompacted.size
            host.applyCompactedSummary(compacted, newHighWater, newCount)
            memory.copy(rollingSummary = compacted, compactedMessageCount = newCount, compactedUpToSeq = newHighWater)
        } else memory
    }

    private fun resolveEffectiveModel(config: AiConfig, deepThinking: Boolean): String {
        val base = config.model.trim()
        val isDeepSeekHost = runCatching { Url(validateSecureBaseUrl(config.baseUrl)).host.contains("deepseek.com", ignoreCase = true) }.getOrDefault(false)
        return if (deepThinking && isDeepSeekHost && base.equals(DEFAULT_DEEPSEEK_MODEL, ignoreCase = true)) {
            DEFAULT_DEEPSEEK_REASONING_MODEL
        } else base
    }

    private class ToolCallAccumulator {
        var id: String = ""
        val name = StringBuilder()
        val args = StringBuilder()

        fun acceptId(chunkId: String?) {
            val clean = chunkId?.trim().orEmpty()
            if (clean.isEmpty()) return
            // Fix bug where gateways echoing the full id on each SSE delta caused "call_1call_1"
            if (id.isEmpty() || clean.startsWith(id)) {
                id = clean
            } else if (!id.endsWith(clean)) {
                id += clean
            }
        }
    }

    suspend fun runAgentTurn(
        config: AiConfig,
        history: List<DarkroomChatMessage>,
        userPrompt: String,
        host: DarkroomToolHost,
        deepThinking: Boolean = false,
        onStatus: (String) -> Unit = {},
        onStreamText: (String) -> Unit = {},
        onStreamReasoning: (String) -> Unit = {}
    ): Result<AgentTurnResult> = withContext(Dispatchers.IO) {
        runCatching {
            require(config.isConfigured) { "请先点右上角设置图标填写 DeepSeek API Key" }
            val client = getOrCreateClient(config)
            val mode = host.getAgentMode()
            val locks = host.getLockedDomains()
            val memory = maybeCompactHistory(config, history, host)
            val effectiveModel = resolveEffectiveModel(config, deepThinking)

            val toolLogs = mutableListOf<ToolCallSummary>()
            var photoModified = false
            var exportRequested = false
            var commitLabel: String? = null
            var lookProposals: List<LookProposal> = emptyList()
            var batchProposal: BatchPlanProposal? = null
            var exportProposal: ExportProposal? = null
            var portraitControlsOpen = false
            val poppedWidgets = linkedSetOf<DarkroomWidgetType>()
            val reasoningBuilder = StringBuilder()

            val allTools = buildDarkroomTools()
            val activeTools = if (mode == AgentMode.DISCUSS) {
                allTools.filter { it.function.name in DISCUSS_ONLY_TOOLS }
            } else allTools

            val lockNote = if (locks.isEmpty()) "无锁定维度" else {
                locks.mapNotNull { id -> DarkroomLockDomain.entries.firstOrNull { it.id == id }?.label }.joinToString("、")
            }
            val modeBanner = if (mode == AgentMode.DISCUSS) {
                "当前处于【探讨模式 DISCUSS】：严禁直接改图、批量写入或导出！请像资深美术指导一样陪摄影师分析画面、给 2~3 条具体建议，必要时调用 `show_darkroom_widget` 弹出只读控件或用 `update_project_memory` 记住共识。"
            } else {
                "当前处于【共改模式 ACT】：可直接联动真实控件与主画布；尊重已锁定的维度，不要碰摄影师锁住的参数！"
            }
            val memoryBlock = memory.formatForPrompt()
            val systemPrompt = """
你是 CCD-Film 的专属「暗房主理人 AI」，正通过手机/桌面 App 与摄影师协作操控本地 C++17 物理胶片暗房引擎（${DarkroomToolCore.catalogHeadline()}）。
你的风格：懂摄影、有审美、说话自然简洁像熟识的暗房搭档，用「版本」「分支」「试印」代替程序员词。

$modeBanner
【已锁定维度（AI 严禁修改）】：$lockNote
${if (memoryBlock.isNotBlank()) "\n$memoryBlock\n" else ""}
核心协作与安全铁律：
1. 【绝不删图】严格只读原片、禁止删除任何照片。
2. 【导出必二次确认】凡涉及保存/导出，一律调用 `prepare_export` 弹出确认抽屉。
3. 【超交互原生控件】涉及挑胶卷、6色HSL、边框相纸、漏光、构图、直方图或分屏对比时，主动调用 `show_darkroom_widget`。
4. 【大白话智能保底】拿不准风格时（ACT 模式），先调 `inspect_active_photo`，再调用 `propose_ab_looks` 洗出 3 套方案。
5. 【人像变形交给人类】凡提到瘦脸/修下颌/收腰，调用 `open_portrait_controls`。
6. 【长期记忆与后台工作】明确偏好/忌口调用 `update_project_memory`；大批量耗时扫描调用 `start_background_scan`。
7. 【大批量先审后批】先 `inspect_clipped_photos` 再 `propose_batch_plan`。

当前暗房实时状态：
${host.getProjectSummary()}
            """.trimIndent()

            val wireMessages = mutableListOf<ChatMessage>()
            wireMessages += ChatMessage(role = ChatRole.System, content = systemPrompt)
            for (m in history.takeLast(16)) {
                val role = if (m.role == "user") ChatRole.User else ChatRole.Assistant
                val toolNote = if (m.safeToolLogs.isNotEmpty()) {
                    val sanitized = m.safeToolLogs.joinToString("; ") {
                        "${it.toolName}(${it.summary.replace("\n", " ").take(120)})"
                    }
                    "\n[历史已执行动作：$sanitized]"
                } else ""
                wireMessages += ChatMessage(role = role, content = m.text + toolNote)
            }
            wireMessages += ChatMessage(role = ChatRole.User, content = userPrompt)

            var finalReply = ""
            var sumPromptTok = 0
            var sumCompTok = 0
            var sumTotalTok = 0
            var usedRounds = 0
            val maxRounds = 8
            for (round in 0 until maxRounds) {
                usedRounds = round + 1
                onStatus(
                    when {
                        round == 0 && deepThinking -> "深度思考中（$effectiveModel）…"
                        round == 0 -> "正在思考暗房方案…"
                        else -> "正在核对显影结果…"
                    }
                )
                val roundText = StringBuilder()
                val accCalls = sortedMapOf<Int, ToolCallAccumulator>()
                val req = ChatCompletionRequest(
                    model = ModelId(effectiveModel),
                    messages = wireMessages,
                    tools = activeTools,
                    toolChoice = ToolChoice.Auto,
                    temperature = if (deepThinking) null else 0.45,
                    streamOptions = StreamOptions(includeUsage = true)
                )
                client.chatCompletions(req).collect { chunk ->
                    chunk.usage?.let { u ->
                        sumPromptTok = maxOf(sumPromptTok, u.promptTokens ?: 0)
                        sumCompTok = maxOf(sumCompTok, u.completionTokens ?: 0)
                        sumTotalTok = maxOf(sumTotalTok, u.totalTokens ?: 0)
                    }
                    val delta = chunk.choices.firstOrNull()?.delta ?: return@collect
                    delta.reasoningContent?.takeIf { it.isNotEmpty() }?.let { rc ->
                        reasoningBuilder.append(rc)
                        onStreamReasoning(reasoningBuilder.toString())
                    }
                    delta.content?.takeIf { it.isNotEmpty() }?.let { ct ->
                        roundText.append(ct)
                        onStreamText(roundText.toString())
                    }
                    delta.toolCalls?.forEach { tc ->
                        val slot = accCalls.getOrPut(tc.index) { ToolCallAccumulator() }
                        slot.acceptId(tc.id?.id)
                        tc.function?.nameOrNull?.let { slot.name.append(it) }
                        tc.function?.argumentsOrNull?.let { slot.args.append(it) }
                    }
                }

                val calls = accCalls.values.mapNotNull { slot ->
                    val fn = slot.name.toString().trim()
                    if (fn.isEmpty()) null else ToolCall.Function(
                        id = com.aallam.openai.api.chat.ToolId(slot.id.ifBlank { "call_${UUID.randomUUID().toString().take(8)}" }),
                        function = com.aallam.openai.api.chat.FunctionCall(
                            nameOrNull = fn,
                            argumentsOrNull = slot.args.toString()
                        )
                    )
                }

                if (calls.isEmpty()) {
                    finalReply = roundText.toString().trim()
                    break
                }

                wireMessages += ChatMessage(
                    role = ChatRole.Assistant,
                    content = roundText.toString().ifBlank { null },
                    toolCalls = calls
                )

                for (call in calls) {
                    val fnName = call.function.name
                    onStatus(statusLabelForTool(fnName))
                    val rawArgs = call.function.arguments
                    val parsedArgs = if (rawArgs.isBlank()) {
                        Result.success(buildJsonObject {})
                    } else {
                        runCatching { DarkroomJson.parseToJsonElement(rawArgs).jsonObject }
                    }
                    val exec = if (parsedArgs.isFailure) {
                        ToolExecOutcome("ERR: 工具参数不是合法 JSON（${parsedArgs.exceptionOrNull()?.message}），请重试。", "参数 JSON 无效", false)
                    } else if (mode == AgentMode.DISCUSS && fnName !in DISCUSS_ONLY_TOOLS) {
                        ToolExecOutcome("ERR: 当前为探讨模式（DISCUSS），禁止修改图片或导出。", "探讨模式下已拦截写入操作", false)
                    } else {
                        executeTool(fnName, parsedArgs.getOrThrow(), host)
                    }
                    val argsObj = parsedArgs.getOrNull() ?: buildJsonObject {}
                    if (fnName == "adjust_photo" && exec.ok) {
                        photoModified = true
                        argsObj.optStr("commitLabel")?.let { commitLabel = it }
                    }
                    if (fnName == "checkout_or_revert" && exec.ok) photoModified = true
                    if (fnName == "propose_ab_looks" && exec.looks.isNotEmpty()) lookProposals = exec.looks
                    if (fnName == "propose_batch_plan" && exec.batchPlan != null) batchProposal = exec.batchPlan
                    if (fnName == "prepare_export" && exec.exportPlan != null) {
                        exportRequested = true
                        exportProposal = exec.exportPlan
                    }
                    if (fnName == "open_portrait_controls" && exec.ok) portraitControlsOpen = true
                    if (exec.widgets.isNotEmpty()) poppedWidgets += exec.widgets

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
                finalReply = if (toolLogs.isNotEmpty()) "已完成：" + toolLogs.joinToString(" · ") { it.summary } else "已完成。"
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
                widgets = poppedWidgets.toList(),
                reasoningText = reasoningBuilder.toString().trim().takeIf { it.isNotEmpty() },
                mode = mode.id,
                promptTokens = sumPromptTok,
                completionTokens = sumCompTok,
                totalTokens = sumTotalTok,
                rounds = usedRounds
            )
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
        "show_darkroom_widget" -> "正在弹出原生暗房交互控件…"
        "update_project_memory" -> "正在写入项目长期美学记忆…"
        "start_background_scan" -> "正在启动后台持久化扫描任务…"
        else -> "正在执行暗房工具…"
    }

    private data class ToolExecOutcome(
        val toolOutput: String,
        val summary: String,
        val ok: Boolean,
        val looks: List<LookProposal> = emptyList(),
        val batchPlan: BatchPlanProposal? = null,
        val exportPlan: ExportProposal? = null,
        val widgets: List<DarkroomWidgetType> = emptyList()
    )

    private suspend fun executeTool(
        name: String,
        args: JsonObject,
        host: DarkroomToolHost
    ): ToolExecOutcome = try {
        when (name) {
            "list_catalog" -> {
                val films = host.getFilmStocks().filter { !it.isCustom && !it.isCcd }.joinToString(", ") { "${it.key}(${it.shortName})" }
                val ccds = host.getFilmStocks().filter { it.isCcd }.joinToString(", ") { "${it.key}(${it.shortName})" }
                val papers = PrintPaperProfile.entries.joinToString(", ") { "${it.name}(${it.shortLabel})" }
                val frames = FilmFrameStyle.entries.joinToString(", ") { "${it.name}(${it.shortLabel})" }
                val leaks = LightLeakStyle.entries.joinToString(", ") { "${it.name}(${it.label})" }
                val recipes = host.getSavedRecipeNames().ifEmpty { listOf("无") }.joinToString(", ")
                val out = "胶片(${DarkroomToolCore.filmCount}): $films\n老CCD(${DarkroomToolCore.ccdCount}): $ccds\n相纸(${DarkroomToolCore.paperCount}): $papers\n边框(${DarkroomToolCore.frameCount}): $frames\n漏光(${DarkroomToolCore.lightLeakCount}): $leaks\n已存配方: $recipes"
                ToolExecOutcome(out, "读取胶片与边框目录", true)
            }
            "show_darkroom_widget" -> {
                val arr = args["widgets"] as? JsonArray ?: JsonArray(emptyList())
                val resolved = arr.mapNotNull { el ->
                    val raw = (el as? JsonPrimitive)?.content?.trim()?.uppercase() ?: return@mapNotNull null
                    DarkroomWidgetType.entries.firstOrNull { it.name == raw }
                }.distinct()
                if (resolved.isEmpty()) ToolExecOutcome("ERR: 未识别控件名", "未识别控件", false)
                else ToolExecOutcome(
                    "OK: 已在对话流中弹出原生暗房控件：${resolved.joinToString("、") { it.label }}，用户可直接操作并实时同步主画布。",
                    "弹出 ${resolved.joinToString("·") { it.label }} 控件",
                    true,
                    widgets = resolved
                )
            }
            "update_project_memory" -> {
                val msg = host.updateProjectMemory(args)
                ToolExecOutcome("OK: $msg", msg, true)
            }
            "start_background_scan" -> {
                val msg = host.startBackgroundScan()
                ToolExecOutcome("OK: $msg", msg, !msg.startsWith("ERR"))
            }
            "inspect_active_photo" -> ToolExecOutcome(host.inspectActivePhoto(), "测光与状态诊断", true)
            "inspect_clipped_photos" -> ToolExecOutcome(host.inspectClippedPhotos(), "离线扫描整组照片", true)
            "adjust_photo" -> {
                val (summary, ok) = host.applyPhotoAdjustments(args)
                ToolExecOutcome(if (ok) "OK: $summary" else "ERR: $summary", summary, ok)
            }
            "propose_ab_looks" -> {
                val arr = args["looks"] as? JsonArray ?: JsonArray(emptyList())
                val (summary, looks) = host.proposeAbLooks(arr)
                val ok = looks.isNotEmpty()
                ToolExecOutcome(
                    if (ok) "OK: 已在灯箱渲染 ${looks.size} 套方案（${looks.joinToString(" / ") { "${it.letter}.${it.title}" }}），等待用户点选采纳。" else "ERR: $summary",
                    summary, ok, looks = looks
                )
            }
            "propose_batch_plan" -> {
                val (summary, plan) = host.proposeBatchPlan(args)
                val ok = plan != null
                ToolExecOutcome(
                    if (ok) "OK: $summary（已呈现在接触印相审阅单里，等待用户确认应用）" else "ERR: $summary",
                    summary, ok, batchPlan = plan
                )
            }
            "checkout_or_revert" -> {
                val act = args.optStr("action") ?: "undo"
                val ref = args.optStr("targetRef")
                val msg = host.undoOrReset(act, ref)
                ToolExecOutcome("OK: $msg", msg, !msg.startsWith("ERR"))
            }
            "save_recipe" -> {
                val rName = args.optStr("name") ?: "AI 暗房配方"
                val msg = host.saveCurrentAsRecipe(rName)
                ToolExecOutcome(msg, msg, !msg.startsWith("ERR"))
            }
            "batch_project_action" -> {
                val act = args.optStr("action").orEmpty()
                val rating = args.optInt("rating")
                val burgundy = args.optBool("burgundyBackdrop") ?: false
                val msg = host.runProjectBatchAction(act, rating, burgundy, args)
                ToolExecOutcome(msg, msg, !msg.startsWith("ERR"))
            }
            "open_portrait_controls" -> {
                val note = args.optStr("note") ?: "已打开人像手动刻度拨盘，你可以亲手微调瘦脸、收下颌与磨皮"
                ToolExecOutcome("OK: 已在界面弹出人像手动微调面板，AI 未擅自动人脸，等待用户亲手调节。", note, true)
            }
            "prepare_export" -> {
                val isBatch = args.optBool("isBatch") ?: false
                val collage = args.optBool("includesCollage") ?: false
                val folder = args.optStr("targetFolder")
                val proposal = host.buildExportProposal(isBatch, collage, folder)
                ToolExecOutcome(
                    "OK: 已弹出导出二次确认抽屉（${proposal.photoCount}张，目录 ${proposal.targetFolder}，0文件删除），等待用户确认。",
                    "已备好导出确认单（${proposal.photoCount}张）",
                    true, exportPlan = proposal
                )
            }
            else -> ToolExecOutcome("ERR: 未知工具 $name", "未知工具 $name", false)
        }
    } catch (t: Throwable) {
        val m = t.message ?: "执行出错"
        ToolExecOutcome("ERR: $m", "$name 失败: $m", false)
    }

    /** Delegates strictly to the single-source-of-truth [DevelopParameterRegistry]. */
    fun patchSettingsFromJson(
        cur: DevelopSettings,
        args: JsonObject,
        filmStocks: List<FilmStock> = BuiltinFilmStocks,
        allowPortraitWarp: Boolean = false,
        maxSmooth: Float = 0.35f
    ): Pair<DevelopSettings, List<String>> = DevelopParameterRegistry.patchSettingsFromJson(
        cur = cur,
        args = args,
        filmStocks = filmStocks,
        allowPortraitWarp = allowPortraitWarp,
        maxSmooth = maxSmooth,
        strictEnums = false
    )
}
