import com.google.gson.*
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.modelcontextprotocol.kotlin.sdk.*
import io.modelcontextprotocol.kotlin.sdk.server.Server
import io.modelcontextprotocol.kotlin.sdk.server.ServerOptions
import io.modelcontextprotocol.kotlin.sdk.server.StdioServerTransport
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import kotlinx.io.asSink
import kotlinx.io.asSource
import kotlinx.io.buffered
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json as KxJson
import kotlinx.serialization.json.JsonObject as KxJsonObject
import kotlinx.serialization.json.jsonObject
import com.lx3.mfilm.ai.DarkroomToolCore
import com.lx3.mfilm.ai.DarkroomWidgetType
import com.lx3.mfilm.export.ExifExporter
import com.lx3.mfilm.export.FrameMetadata
import com.lx3.mfilm.export.FrameRenderer
import com.lx3.mfilm.model.*
import com.lx3.mfilm.nativebridge.NativeFilmEngine
import com.lx3.mfilm.nativebridge.PhotoEditor
import com.lx3.mfilm.platform.*
import com.lx3.mfilm.settings.AppSettingsRepository
import com.lx3.mfilm.settings.DarkroomJson
import com.lx3.mfilm.settings.DevelopParameterRegistry
import com.lx3.mfilm.settings.FilmRecipe
import com.lx3.mfilm.settings.RecipeStore
import com.lx3.mfilm.usb.CameraUsbManager
import com.lx3.mfilm.video.VideoProcessor
import java.io.*
import java.nio.file.*
import java.nio.file.attribute.BasicFileAttributes
import java.util.Base64
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import javax.imageio.ImageIO
import kotlin.math.roundToInt

private const val MCP_SERVER_NAME = "ccd-film-mcp"
private const val MCP_SERVER_VERSION = "1.0.0"

private val gson: Gson = GsonBuilder().serializeNulls().disableHtmlEscaping().create()
private val prettyGson: Gson = GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create()
private val liveBridgeHttpClient: HttpClient by lazy {
    HttpClient(OkHttp) {
        followRedirects = false
        install(HttpTimeout) {
            connectTimeoutMillis = 2_000
            requestTimeoutMillis = 8_000
            socketTimeoutMillis = 8_000
        }
    }
}

private val SERVER_INSTRUCTIONS = """
CCD-Film Desktop MCP Server — 离线胶片显影与批量暗房操控引擎。

核心渲染管线（严格顺序）：
1. 解码：RAW（LibRaw 0.22.3，16-bit 线性空间，支持 ARW/CR2/CR3/NEF/RW2/DNG/RAF/ORF/PEF 等）或位图（JPG/PNG/HEIC/AVIF/WebP/TIFF/BMP）。同名同目录 RAW+JPG 自动配对，首选解码失败自动回退另一份。
2. 线性源图准备（PhotoEditor.nativePrepare）：裁切构图（ratio/zoom/x/y）→ 人像微调（smooth/slim/jawTrim/waist）→ 彩色降噪（chromaNoise）→ 基础影调（brightness/brilliance/contrast/highlights/shadows/whites/blacks/clarity/fade/saturation/vibrance）→ 锐化（sharpness）。
3. 胶片/CCD 显影（NativeFilmEngine.render）：32 款内置胶片（index 0..31）、11 款物理 CCD 机型模拟（index 32..42，含徕卡 M9）或自定义 .cube 3D-LUT（index -1 + cubeHash）→ exposureEv(-4..4)、warmth(-1..1)、tint(-1..1)、pushStops(-2..3)、bwFilter、halation(0..3)、bloom(0..3)、grain(0..3)、vignette(0..3)、6色HSL、5款物理漏光、printPaper。
4. 后期封装：日期印（dateStampEnabled）→ 边框渲染（13 种预设或 DIY/PNG 镂空边框）→ 导出 JPEG（保留 EXIF/胶片标记）或无损 PNG（`format: "png"`）。

安全准则：
- 相机/存储卡源目录严格只读，绝不写入或删除任何原片。
- 推荐工作流：先 get_project_guide / list_catalog 了解参数 → list_photos 扫描目录 → render_preview（可返回缩略图 base64 供视觉审阅）调参确认 → save_recipe 保存配方 → batch_export 或 batch_job_start 批量出片。
- 配方、设置与桌面 GUI 共用同一份 Data/settings 存储，修改实时互通。
""".trimIndent()

private data class PhotoGroup(
    val id: String,
    val baseName: String,
    val folder: String,
    val rawPath: String?,
    val jpgPath: String?,
    val sizeBytes: Long,
    val lastModified: Long
) {
    val hasRaw get() = rawPath != null
    val hasJpg get() = jpgPath != null
    val primaryExt: String
        get() = (rawPath ?: jpgPath)?.substringAfterLast('.', "")?.lowercase().orEmpty()
    val badge: String
        get() = when {
            rawPath != null && jpgPath != null -> "RAW+" + (jpgPath.substringAfterLast('.', "JPG").uppercase())
            rawPath != null -> rawPath.substringAfterLast('.', "RAW").uppercase()
            else -> jpgPath?.substringAfterLast('.', "JPG")?.uppercase() ?: ""
        }
}

private data class BatchJob(
    val id: String,
    val total: Int,
    val status: String, // running, completed, cancelled, failed
    val done: AtomicInteger = AtomicInteger(0),
    val succeeded: AtomicInteger = AtomicInteger(0),
    val failed: AtomicInteger = AtomicInteger(0),
    val skipped: AtomicInteger = AtomicInteger(0),
    val cancelFlag: AtomicBoolean = AtomicBoolean(false),
    @Volatile var currentFile: String = "",
    @Volatile var outputDir: String = "",
    @Volatile var startedAtMs: Long = System.currentTimeMillis(),
    @Volatile var finishedAtMs: Long = 0L,
    @Volatile var error: String? = null,
    val results: MutableList<JsonObject> = java.util.Collections.synchronizedList(mutableListOf())
)

private fun isCameraProtectedPath(dir: File): Boolean {
    var p: File? = dir.canonicalFile
    while (p != null) {
        val n = p.name
        if (n.equals("DCIM", true) || n.equals("AVCHD", true) || n.equals("PRIVATE", true)) return true
        p = p.parentFile
    }
    return false
}

private val batchExecutor = Executors.newSingleThreadExecutor { r ->
    Thread(r, "ccd-mcp-batch").apply { isDaemon = true }
}
private val batchJobs = ConcurrentHashMap<String, BatchJob>()

fun main(args: Array<String>) {
    runMcpServer(args)
}

fun runMcpServer(args: Array<String>) {
    // Capture real stdout/stdin before redirecting System.out -> System.err so stray prints never break MCP stdio framing.
    val mcpInput = FileInputStream(FileDescriptor.`in`).asSource().buffered()
    val mcpOutput = FileOutputStream(FileDescriptor.out).asSink().buffered()
    val stderrPrint = System.err
    System.setOut(stderrPrint)

    System.setProperty("java.io.tmpdir", desktopContext.cacheDir.path)
    ImageIO.setUseCache(false)
    val librawFile = File(home, "native/libraw.dll")
    if (librawFile.isFile) {
        runCatching { System.load(librawFile.absolutePath) }
            .onFailure { stderrPrint.println("[ccd-mcp] libraw preload warning: ${it.message}") }
    }
    NativeFilmEngine.ensureInitialized(desktopContext)

    val server = Server(
        serverInfo = Implementation(name = MCP_SERVER_NAME, version = MCP_SERVER_VERSION),
        options = ServerOptions(
            capabilities = ServerCapabilities(
                tools = ServerCapabilities.Tools(listChanged = false),
                resources = ServerCapabilities.Resources(subscribe = false, listChanged = false),
                prompts = ServerCapabilities.Prompts(listChanged = false)
            )
        )
    )

    // Register MCP Prompts (native protocol playbooks so any AI learns how to operate & iterate).
    server.addPrompt(
        name = "ccd_film_quickstart",
        description = "CCD-Film 完整操作指南：项目运行逻辑、工具决策树、安全红线与最小闭环步骤。"
    ) {
        GetPromptResult(
            description = "CCD-Film Desktop MCP 快速上手与安全规范",
            messages = listOf(PromptMessage(Role.user, TextContent(buildPlaybookMarkdown())))
        )
    }
    server.addPrompt(
        name = "batch_develop_workflow",
        description = "大批量照片处理 SOP：扫盘 → 抽样预览 → 看图反馈微调 → 保存配方 → 异步批量导出与故障复核。",
        arguments = listOf(
            PromptArgument(name = "sourceDir", description = "相机卡或原片目录路径", required = false),
            PromptArgument(name = "styleGoal", description = "目标色调风格（如 日系清透 / 复古暖金 / 夜景霓虹）", required = false)
        )
    ) { req ->
        val src = req.arguments?.get("sourceDir").orEmpty().ifBlank { "<未指定，自动扫描 DCIM 盘符>" }
        val goal = req.arguments?.get("styleGoal").orEmpty().ifBlank { "自然胶片感" }
        GetPromptResult(
            description = "批量显影与反馈闭环工作流",
            messages = listOf(
                PromptMessage(
                    Role.user,
                    TextContent(
                        """
                        目标目录：$src
                        目标风格：$goal

                        请严格按以下步骤执行并向用户简洁汇报关键判断与反馈：
                        1. 调用 `list_catalog` 查看合适胶片与相纸；如有需要调用 `list_recipes` 复用已有配方。
                        2. 调用 `list_photos`（`limit=50` 分页）获取总张数、RAW/JPG 配对比例与样片路径；不要一次性拉全量大目录。
                        3. 抽取 1–3 张代表性样片，调用 `render_preview(includeImageBase64=true, maxDim=768)` 查看成片；必要时再调用一次 `compareOriginal=true` 对比原图。
                        4. 根据画面反馈按小步调整：高光过曝减 `highlights(-0.2..-0.6)`、暗部偏闷加 `shadows(+0.2..+0.5)`、反差不够调 `contrast`/`clarity`、空气感加 `fade(0.08..0.25)`、冷暖偏色微调 `warmth`/`tint`；含人像则先确认 `detectFaces=true`。
                        5. 确认满意后调用 `save_recipe` 持久化配方（若需更新旧配方传 `overwrite=true`），方便桌面 GUI 同步可见。
                        6. ≤20 张可用 `batch_export`；>20 张或全尺寸 RAW 必须用 `batch_job_start`，随后轮询 `batch_job_status`，完成后汇报 `succeeded/failed/skipped/outputDir` 及失败项原因。
                        """.trimIndent()
                    )
                )
            )
        )
    }
    server.addPrompt(
        name = "portrait_retouch_guide",
        description = "人像磨皮 / 瘦脸（原生曲线形变）/ 收下颌安全阈值与对比验收指南。"
    ) {
        GetPromptResult(
            description = "自然人像微调指南",
            messages = listOf(
                PromptMessage(
                    Role.user,
                    TextContent(
                        """
                        人像微调必须先调用 `inspect_photo(path, detectFaces=true)` 确认人脸数量（最多支持 16 张脸）。
                        推荐自然起步值：
                        - `slim`（自然瘦脸，原生轮廓曲线形变）：0.15–0.25（超过 0.55 可能产生背景轻微弯曲）
                        - `jawTrim`（收下颌）：0.08–0.18
                        - `smooth`（OpenCV 双边磨皮，自动避开眼带）：0.15–0.35
                        - `clarity`（中频反差）：人像慎用过高，建议 -0.10..+0.15
                        调整后必须调用 `render_preview(includeImageBase64=true)` 对比原图，核验眼睛、鼻尖、嘴角与背景直线未变形，再保存配方并批量导出。
                        """.trimIndent()
                    )
                )
            )
        )
    }

    // Register MCP Resources via official SDK
    val resourcesList = handleResourcesList().getAsJsonArray("resources")
    for (el in resourcesList) {
        val r = el.asJsonObject
        val uri = r.get("uri").asString
        val name = r.get("name").asString
        val desc = r.get("description").asString
        val mime = r.get("mimeType").asString
        server.addResource(uri = uri, name = name, description = desc, mimeType = mime) {
            val read = handleResourcesRead(JsonObject().apply { addProperty("uri", uri) })
            val item = read.getAsJsonArray("contents")[0].asJsonObject
            ReadResourceResult(
                contents = listOf(
                    TextResourceContents(
                        text = item.get("text").asString,
                        uri = item.get("uri").asString,
                        mimeType = item.get("mimeType").asString
                    )
                )
            )
        }
    }

    // Register MCP Tools via official SDK
    val toolsList = handleToolsList().getAsJsonArray("tools")
    for (el in toolsList) {
        val t = el.asJsonObject
        val name = t.get("name").asString
        val desc = t.get("description").asString
        val schema = t.getAsJsonObject("inputSchema")
        val propsKx = schema.getAsJsonObject("properties").toKxJsonObject()
        val reqList = schema.getAsJsonArray("required")?.map { it.asString }.orEmpty()
        server.addTool(
            name = name,
            description = desc,
            inputSchema = Tool.Input(properties = propsKx, required = reqList)
        ) { req ->
            val argsGson = try {
                JsonParser.parseString(req.arguments.toString()).asJsonObject
            } catch (_: Exception) { JsonObject() }
            val resultGson = handleToolsCall(JsonObject().apply {
                addProperty("name", name)
                add("arguments", argsGson)
            })
            val isError = resultGson.get("isError")?.asBoolean ?: false
            val contents = resultGson.getAsJsonArray("content").map { c ->
                val obj = c.asJsonObject
                if (obj.get("type").asString == "image") {
                    ImageContent(data = obj.get("data").asString, mimeType = obj.get("mimeType").asString)
                } else {
                    TextContent(text = obj.get("text").asString)
                }
            }
            CallToolResult(content = contents, isError = isError)
        }
    }

    stderrPrint.println("[ccd-mcp] SDK server ready (home=$home, data=$dataRoot, output=$outputRoot)")
    runBlocking {
        val closed = CompletableDeferred<Unit>()
        server.onClose { closed.complete(Unit) }
        server.connect(StdioServerTransport(inputStream = mcpInput, outputStream = mcpOutput))
        closed.await()
    }
}

private fun JsonObject.toKxJsonObject(): KxJsonObject =
    KxJson.parseToJsonElement(gson.toJson(this)).jsonObject

private class ResourceNotFoundException(msg: String) : RuntimeException(msg)

private fun handleResourcesList(): JsonObject = JsonObject().apply {
    val arr = JsonArray()
    fun addRes(uri: String, name: String, desc: String, mime: String) {
        arr.add(JsonObject().apply {
            addProperty("uri", uri)
            addProperty("name", name)
            addProperty("description", desc)
            addProperty("mimeType", mime)
        })
    }
    addRes("ccd-film://docs/architecture", "项目架构与显影管线说明", "完整的渲染顺序、参数范围、RAW+JPG 配对、安全策略与批量工作流指南", "text/markdown")
    addRes("ccd-film://docs/playbook", "AI 操作与反馈闭环手册", "详尽的参数反馈速查表、常见报错自愈方案、看图调参闭环与异步任务轮询模板", "text/markdown")
    addRes("ccd-film://catalog/films", "胶片与 CCD 库目录（32 胶片 + 10 CCD）", "所有内置胶片（0..31）与物理 CCD 机型（32..41）的 index、key、品牌、分类、场景标签与黑白标记", "application/json")
    addRes("ccd-film://catalog/papers", "暗房相纸目录（10 款）", "所有暗房印放相纸枚举与说明", "application/json")
    addRes("ccd-film://catalog/frames", "边框与 DIY 参数目录（13 款）", "预设边框与 DIY 背景/画幅选项", "application/json")
    addRes("ccd-film://state/recipes", "已保存配方列表", "实时读取与桌面端共享的 Data/settings/film_recipes_v1.json", "application/json")
    addRes("ccd-film://state/preferences", "软件偏好与路径配置", "当前导出质量、RAW 优先策略、收藏、数据与输出目录", "application/json")
    add("resources", arr)
}

private fun handleResourcesRead(params: JsonObject): JsonObject {
    val uri = params.get("uri")?.asString ?: throw IllegalArgumentException("Missing uri")
    val (mime, text) = when (uri) {
        "ccd-film://docs/architecture" -> "text/markdown" to buildArchitectureMarkdown()
        "ccd-film://docs/playbook" -> "text/markdown" to buildPlaybookMarkdown()
        "ccd-film://catalog/films" -> "application/json" to prettyGson.toJson(buildFilmsJson())
        "ccd-film://catalog/papers" -> "application/json" to prettyGson.toJson(buildPapersJson())
        "ccd-film://catalog/frames" -> "application/json" to prettyGson.toJson(buildFramesJson())
        "ccd-film://state/recipes" -> "application/json" to prettyGson.toJson(buildRecipesJson())
        "ccd-film://state/preferences" -> "application/json" to prettyGson.toJson(buildPreferencesJson())
        else -> throw ResourceNotFoundException("Unknown resource: $uri")
    }
    return JsonObject().apply {
        add("contents", JsonArray().apply {
            add(JsonObject().apply {
                addProperty("uri", uri)
                addProperty("mimeType", mime)
                addProperty("text", text)
            })
        })
    }
}

private fun buildPlaybookMarkdown(): String = """
# CCD-Film MCP 操作与反馈闭环手册

本手册直接嵌入 MCP 协议（`prompts` + `resources` + `get_project_guide`），确保任何 AI 客户端无需额外文档即可准确理解项目运行逻辑、安全操作大批量照片，并依据成片反馈持续微调。

## 1. 底层开源架构（真实管线顺序）
1. **解码层**：LibRaw 0.22.3（RAW 16-bit 线性空间，支持 ARW/CR2/CR3/NEF/RW2/DNG/RAF/ORF/PEF 等）+ TwelveMonkeys ImageIO 3.15.3（JPEG/WebP/TIFF/PNG/BMP）+ `pillow-heif`（仅 HEIC/AVIF 兜底）。
2. **几何与人像层**：原生曲线人像形变（瘦脸/收下颌，最多 16 张脸）+ 局部收腰 + 裁切。
3. **线性影调层**：`brightness`、`brilliance`、`contrast`、`highlights`（负值回收 RAW 线性过曝余量）、`shadows`、`whites`、`blacks`、`fade`、`vibrance`、`saturation`。
4. **胶片/CCD 显影层**：`smol-cube`（MIT/Unlicense）解析 `.cube` 3D-LUT + 32 款内置 Cineon 33³ 胶片 LUT + 11 款物理 CCD 传感器模型（3×3 CCM / FWC 溢出 / 拖影 / 电子彩噪 / ISP 锐化）+ `exposureEv`/`warmth`/`tint`/`pushStops`/`bwFilter`/`halation`/`bloom`/`grain`/`vignette`/6色HSL/5款漏光/`printPaper`。
5. **OpenCV 空间滤波层**：`YCrCb` + `bilateralFilter` 彩色降噪、双边磨皮（自动保护眼带）、`GaussianBlur` 清晰度与锐化。
6. **封装导出层**：日期印 + 13 款预设/DIY 边框 + Apache Commons Imaging 1.0.0-alpha6 无损写入 EXIF 与胶片标签。
7. **共享存储层**：Jetpack DataStore Multiplatform（`Data/settings/*.preferences_pb`），与桌面 GUI 实时互通。

## 2. 画面问题 → 参数反馈速查表
| 观察到的画面问题 | 建议调整参数 | 推荐单步幅度 |
|---|---|---|
| 高光过曝 / 天空发白 | `highlights` 负向、`whites` 负向、`exposureEv` 微降 | `-0.20 .. -0.45` / `-0.3 EV` |
| 暗部死黑 / 细节闷 | `shadows` 正向、`blacks` 正向 | `+0.20 .. +0.45` |
| 整体偏灰缺乏层次 | `contrast` 正向、`clarity` 正向、`blacks` 微降 | `+0.10 .. +0.25` |
| 想要复古雾面/胶片空气感 | `fade` 正向 + `printPaper=FUJI_DEEP_MATTE` | `fade: 0.08 .. 0.25` |
| 肤色发暗或偏青 | `warmth` 正向、`brilliance` 微增、选 `sf_portra400`/`natura1600` | `+0.08 .. +0.20` |
| 高 ISO 暗部彩噪明显 | `chromaNoise` 正向（OpenCV YCrCb 仅滤色度不糊细节） | `0.25 .. 0.65` |
| 画面偏软不够利落 | `sharpness` 正向、`clarity` 微增（人像慎用过高） | `0.15 .. 0.35` |
| 人像轮廓微调 | 先 `inspect_photo(detectFaces=true)`，再 `slim=0.15..0.25`、`jawTrim=0.08..0.18`、`smooth=0.15..0.35` | 小步递增并对比原图 |

## 3. 标准看图反馈闭环（推荐）
1. `list_catalog` 确认目标胶片/相纸/边框枚举名，绝不臆造枚举值。
2. `list_photos(limit=50)` 分页了解目录规模与 RAW+JPG 配对情况。
3. 抽样调用 `render_preview(includeImageBase64=true, maxDim=768)` 查看真实渲染图。
4. 如需客观核对是否过度调色，再调用一次 `render_preview(compareOriginal=true, includeImageBase64=true)`。
5. 根据视觉反馈每次微调 1–3 个参数，确认满意后立即 `save_recipe` 固化。
6. 批量生产：≤20 张用 `batch_export`；>20 张或全尺寸 RAW 用 `batch_job_start`，每 1–2 秒轮询 `batch_job_status`。
7. **反馈输出规范**：每次完成后向用户简洁汇报：① 使用了什么胶片/配方及关键参数、② 成功/失败/跳过数量与输出目录、③ 如有失败项，必须带上 `includeResults=true` 里的具体文件名和错误原因，以及下一步建议。

## 4. 安全红线与故障自愈
- **严格只读原片**：绝不修改或删除相机/存储卡源目录；`batch_export` 会拒绝直接写入 `DCIM` 目录。
- **同名配方冲突**：先 `list_recipes` 确认；覆盖更新显式传 `overwrite=true`。
- **大目录防卡死**：始终使用 `list_photos` 分页参数 `offset/limit`。
- **中断续跑**：开启 `skipExisting=true` 与 `keepFilename=true` 重新发起任务即可自动跳过已完成文件。
- **无相机盘符**：`list_photos` 未检测到 DCIM 盘符时，提示用户检查相机 PC/读卡器模式或显式传入 `dir`。
""".trimIndent()

private fun buildArchitectureMarkdown(): String = """
# CCD-Film Desktop 架构与 AI 操控指南

## 1. 运行路径（与桌面 GUI 完全共享）
- 程序目录 (`home`): `$home`
- 数据与配方目录 (`dataRoot`): `$dataRoot`
- 默认导出目录 (`outputRoot`): `$outputRoot`
- 配方文件: `${File(desktopContext.filesDir, "film_recipes_v1.json").absolutePath}`
- 自定义 LUT 仓库: `${File(desktopContext.filesDir, "recipe_luts").absolutePath}`

## 2. 渲染管线顺序
1. **解码阶段**：RAW 使用 LibRaw 0.22.3（支持 ARW/CR2/CR3/NEF/RW2/DNG/RAF/ORF/PEF 等数十种扩展名），保留线性空间高光余量；普通位图支持 JPG/PNG/HEIC/AVIF/WebP/TIFF/BMP 并自动应用 EXIF 方向。同名同目录 RAW+JPG 自动配对，优先文件失败时自动回退另一份。
2. **线性源图调节 (`PhotoEditor.nativePrepare`)**：
   - 构图裁切：`ratio` (0=原幅, >0 目标宽高比)、`zoom` (1..3)、`x/y` (-1..1)
   - 人像微调（本地 MediaPipe 识别最多 16 张脸）：`slim` (0..1 瘦脸)、`jawTrim` (0..1 收下颌)、`smooth` (0..1 轻磨皮)、`waist` (0..1 局部收腰) + `waistX/waistY` (0..1)
   - 降噪：`chromaNoise` (0..1 彩色降噪)
   - 基础影调：`brightness` (-1..1)、`brilliance` (-1..1 光感)、`contrast` (-1..1)、`highlights` (-1..1 高光，负值回收 RAW 过曝余量)、`shadows` (-1..1 阴影)、`whites` (-1..1 白色色阶)、`blacks` (-1..1 黑色色阶)、`clarity` (-1..1 中频清晰度)、`fade` (0..1 胶片褪色抬黑)、`vibrance` (-1..1 自然饱和度)、`saturation` (-1..1 饱和度)
   - 细节锐化：`sharpness` (0..1)
3. **胶片显影 (`NativeFilmEngine.render`)**：
   - 胶卷/CCD：`filmIndex` (0..31 内置胶片，32..42 物理 CCD 机型，或 `-1` 搭配 `cubeHash` 使用导入的 `.cube` 3D-LUT)
   - 暗房参数：`intensity` (0..1)、`exposureEv` (-4..4)、`warmth` (-1..1)、`tint` (-1..1)、`pushStops` (-2..3)、`bwFilter` (`NONE|YELLOW|ORANGE|RED|GREEN`)
   - 光学与相纸：`halationScale` (0..3.0)、`halationThreshold` (-0.60..0.60)、`bloomScale` (0..3.0)、`grainScale` (0..3.0)、`grainSize` (0.5..3.0)、`vignetteScale` (0..3.0)、6色HSL、5款物理漏光、`printPaper` (10 款相纸枚举名)
4. **封装与导出**：
   - 日期印：`dateStampEnabled` (bool)
   - 边框：`frameStyle` (13 款枚举名) + `diyFrame` + `frameCropX/Y/Zoom`
   - 导出保存：支持 `format: "jpg" | "png"`（默认读取软件偏好）。JPEG 通过 Commons Imaging 无损保留 EXIF（`exportExif`）、写入胶片描述（`writeFilmTag`）并控制质量（`jpegQuality` 50..100）；PNG 为无损 24-bit 输出（不含相机 EXIF，可选写入 UTF-8 `Software` 胶卷标记）。

## 3. 批量工作流建议
1. `list_photos` 扫描相机卡或本地目录（支持分页 `offset`/`limit`，避免大目录刷屏）。
2. 用 `render_preview`（`includeImageBase64: true`）抽样渲染并直接查看效果，逐步微调高光/阴影/胶卷/色温/相纸。
3. `save_recipe` 保存满意的参数为命名配方（桌面端「批量导出」和「我的」页立即可见）。
4. 少量照片用 `batch_export` 同步执行；大量照片（>20 张或全尺寸 RAW）用 `batch_job_start` + `batch_job_status` 异步执行，避免超时。
5. 若要从只读相机卡拷回原片整理，使用 `batch_import_copy`（源目录严格只读）。
""".trimIndent()

private fun buildFilmsJson(): JsonArray = JsonArray().apply {
    BuiltinFilmStocks.forEach { s ->
        add(JsonObject().apply {
            addProperty("index", s.index)
            addProperty("key", s.key)
            addProperty("brand", s.brand)
            addProperty("displayName", s.displayName)
            addProperty("shortName", s.shortName)
            addProperty("isoLabel", s.isoLabel)
            addProperty("subtitle", s.subtitle)
            addProperty("category", s.category.name)
            addProperty("categoryLabel", s.category.label)
            addProperty("isMono", s.isMono)
            add("tags", JsonArray().apply { s.tags.forEach { add(it) } })
            if (s.secondaryCategories.isNotEmpty()) {
                add("secondaryCategories", JsonArray().apply { s.secondaryCategories.forEach { add(it.name) } })
            }
        })
    }
}

private fun buildPapersJson(): JsonArray = JsonArray().apply {
    PrintPaperProfile.entries.forEach { p ->
        add(JsonObject().apply {
            addProperty("name", p.name)
            addProperty("label", p.label)
            addProperty("shortLabel", p.shortLabel)
            addProperty("desc", p.desc)
        })
    }
}

private fun buildFramesJson(): JsonObject = JsonObject().apply {
    add("styles", JsonArray().apply {
        FilmFrameStyle.entries.forEach { f ->
            add(JsonObject().apply {
                addProperty("name", f.name)
                addProperty("label", f.label)
                addProperty("shortLabel", f.shortLabel)
                addProperty("desc", f.desc)
            })
        }
    })
    add("diyBackdrops", JsonArray().apply {
        DiyFrameBackdrop.entries.forEach { b ->
            add(JsonObject().apply { addProperty("name", b.name); addProperty("label", b.label) })
        }
    })
    add("diyAspects", JsonArray().apply {
        DiyFrameAspect.entries.forEach { a ->
            add(JsonObject().apply { addProperty("name", a.name); addProperty("label", a.label); addProperty("ratio", a.ratio) })
        }
    })
}

private fun buildRecipesJson(): JsonArray = JsonArray().apply {
    RecipeStore(desktopContext).list().forEach { r ->
        add(recipeToJson(r))
    }
}

private fun recipeToJson(r: FilmRecipe): JsonObject = JsonObject().apply {
    addProperty("id", r.id)
    addProperty("name", r.name)
    addProperty("filmName", r.filmName ?: BuiltinFilmStocks.firstOrNull { it.index == r.settings.filmIndex }?.displayName)
    addProperty("cubeHash", r.cube)
    add("settings", gson.toJsonTree(r.settings))
}

private fun buildPreferencesJson(): JsonObject {
    val prefs = AppSettingsRepository(desktopContext).load()
    return JsonObject().apply {
        addProperty("homeDir", home.absolutePath)
        addProperty("dataRoot", dataRoot.absolutePath)
        addProperty("outputRoot", outputRoot.absolutePath)
        addProperty("recipesFile", File(desktopContext.filesDir, "film_recipes_v1.json").absolutePath)
        add("preferences", gson.toJsonTree(prefs))
    }
}

private fun settingsSchema(): JsonObject = objSchema(
    mapOf(
        "filmIndex" to prop("integer", "胶片/CCD 编号：0..31 内置胶片，32..42 物理 CCD 机型，-1 表示自定义 .cube LUT"),
        "filmKey" to prop("string", "可选：按胶片 key/名称匹配（如 sf_portra400、classic_neg、cinestill800t）"),
        "intensity" to numProp("胶片强度 0..1，默认 1.0"),
        "exposureEv" to numProp("曝光 EV -4..+4，默认 0"),
        "warmth" to numProp("色温 -1..1（负冷正暖），默认 0"),
        "tint" to numProp("色调 青/品 -1..1，默认 0"),
        "pushStops" to numProp("迫冲档位 -2..3，默认 0"),
        "bwFilter" to prop("string", "黑白滤镜：NONE|YELLOW|ORANGE|RED|GREEN"),
        "halationScale" to numProp("高光红晕 0..3.0，默认 1.0"),
        "halationThreshold" to numProp("红晕阈值 -0.60..0.60，默认 0"),
        "bloomScale" to numProp("高光柔光 0..3.0，默认 0"),
        "grainScale" to numProp("银盐颗粒 0..3.0，默认 1.0"),
        "grainSize" to numProp("颗粒大小 0.5..3.0，默认 1.0"),
        "vignetteScale" to numProp("镜头暗角 0..3.0，默认 1.0"),
        "lightLeakStyle" to prop("string", "漏光样式：NONE|WARM_EDGE|AMBER_BOTTOM|SUNSET_FLARE|MAGENTA_BURN|SOFT_HAZE"),
        "lightLeakStrength" to numProp("漏光强度 0..1，默认 0"),
        "printPaper" to prop("string", "相纸枚举名，如 STANDARD/KODAK_PORTRA_ENDURA/FUJI_DEEP_MATTE/CINE_2383 等"),
        "frameStyle" to prop("string", "边框枚举名，如 NONE/GALLERY_EXIF/POLAROID_600/FILM_120_6X6/DIY_CUSTOM 等"),
        "dateStampEnabled" to prop("boolean", "是否打印石英日期印"),
        "frameCaption" to prop("string", "可选边框落款文字"),
        "showFrameWatermark" to prop("boolean", "是否显示边框文字/EXIF"),
        "diyFrame" to objSchema(mapOf(
            "backdrop" to prop("string", "WARM_PAPER|PURE_WHITE|CHARCOAL|DOMINANT_TINT|BLUR_PHOTO"),
            "aspect" to prop("string", "ORIGINAL|SQUARE_1_1|PORTRAIT_4_5|PORTRAIT_3_4|STORY_9_16"),
            "paddingFraction" to numProp("四周留白 0.02..0.18"),
            "bottomBoost" to numProp("底部加宽 0..0.22"),
            "cornerRadiusFraction" to numProp("圆角 0..0.08"),
            "showShadow" to prop("boolean", "投影"),
            "showCamera" to prop("boolean", "显示机型"),
            "showExif" to prop("boolean", "显示拍摄参数"),
            "showFilm" to prop("boolean", "显示胶片名"),
            "showDate" to prop("boolean", "显示日期"),
            "customPngPath" to prop("string", "可选自定义透明 PNG 边框路径")
        ), description = "DIY 边框配置"),
        "adjustments" to objSchema(mapOf(
            "brightness" to numProp("亮度 -1..1"),
            "brilliance" to numProp("光感 -1..1"),
            "contrast" to numProp("对比度 -1..1"),
            "highlights" to numProp("高光 -1..1（负值回收 RAW 过曝余量）"),
            "shadows" to numProp("阴影 -1..1"),
            "whites" to numProp("白色色阶 -1..1"),
            "blacks" to numProp("黑色色阶 -1..1"),
            "clarity" to numProp("清晰度（中频反差） -1..1"),
            "fade" to numProp("褪色/抬黑 0..1"),
            "vibrance" to numProp("自然饱和度 -1..1"),
            "saturation" to numProp("饱和度 -1..1"),
            "sharpness" to numProp("锐化 0..1"),
            "chromaNoise" to numProp("彩色降噪 0..1"),
            "smooth" to numProp("轻磨皮 0..1"),
            "slim" to numProp("瘦脸 0..1"),
            "jawTrim" to numProp("收下颌 0..1"),
            "waist" to numProp("局部收腰 0..1"),
            "waistX" to numProp("腰部横位置 0..1"),
            "waistY" to numProp("腰部纵位置 0..1"),
            "ratio" to numProp("裁切比例：0=原幅，1=1:1，0.8=4:5，1.5=3:2"),
            "zoom" to numProp("裁切缩放 1..3"),
            "x" to numProp("裁切横移 -1..1"),
            "y" to numProp("裁切纵移 -1..1"),
            "frameX" to numProp("框内横移 -1..1"),
            "frameY" to numProp("框内纵移 -1..1"),
            "frameZoom" to numProp("框内缩放 1..2.5")
        ), description = "线性源图基础调节、细节、构图与人像参数（全部与现有配方兼容）")
    ),
    description = "胶片显影与基础调节参数（只需传要修改的字段，其余保持配方或默认值）"
)

private fun handleToolsList(): JsonObject {
    val tools = JsonArray()
    fun addTool(name: String, description: String, schema: JsonObject) {
        tools.add(JsonObject().apply {
            addProperty("name", name)
            addProperty("description", description)
            add("inputSchema", schema)
        })
    }

    addTool(
        "get_project_guide",
        "获取 CCD-Film 桌面版的完整运行逻辑、渲染管线顺序、参数范围、存储路径与推荐批量工作流，让 AI 准确理解本项目。",
        objSchema(emptyMap())
    )
    addTool(
        "list_catalog",
        "列出所有可用的 ${DarkroomToolCore.catalogHeadline()} 及黑白滤镜（实时与 App 内置 AI 同步）。",
        objSchema(mapOf(
            "category" to prop("string", "可选：ALL|NEGATIVE|CINEMA|SLIDE|BW"),
            "sceneTag" to prop("string", "可选：#人像|#日系|#复古|#街拍|#夜景|#风光|#纪实|#静物|#创意"),
            "monoOnly" to prop("boolean", "可选：仅返回黑白胶片")
        ))
    )
    addTool(
        "list_photos",
        "只读扫描目录、DCIM 文件夹或相机盘符（自动合并同名同目录 RAW+JPG），支持递归、格式过滤和分页。",
        objSchema(mapOf(
            "dir" to prop("string", "目标目录路径；留空时自动检测已挂载含 DCIM 的盘符"),
            "recursive" to prop("boolean", "是否递归子目录，默认 true"),
            "filterExt" to prop("string", "可选逗号分隔扩展名过滤，如 rw2,arw,jpg"),
            "offset" to prop("integer", "分页起始偏移，默认 0"),
            "limit" to prop("integer", "分页条数 1..500，默认 100")
        ))
    )
    addTool(
        "inspect_photo",
        "查看单张照片的 EXIF、尺寸、RAW/JPG 配对状态；可选运行本地人脸检测（detectFaces=true）。",
        objSchema(mapOf(
            "path" to prop("string", "照片文件绝对路径"),
            "detectFaces" to prop("boolean", "是否运行 MediaPipe 人脸检测，默认 false")
        ), required = listOf("path"))
    )
    addTool(
        "import_lut",
        "导入并校验本地 .cube 3D-LUT 文件至共享配方库，返回 SHA-256 cubeHash（可在 save_recipe / batch_export 中引用）。",
        objSchema(mapOf("path" to prop("string", ".cube 文件路径")), required = listOf("path"))
    )
    addTool(
        "list_recipes",
        "读取当前所有已保存的胶片+基础调节配方（与桌面 GUI 实时共享）。",
        objSchema(emptyMap())
    )
    addTool(
        "save_recipe",
        "保存或更新命名配方（包含胶片、基础影调如高光/阴影/白色/黑色/清晰度/褪色、暗房光学、相纸、边框与人像参数）。",
        objSchema(mapOf(
            "name" to prop("string", "配方名称（1..40 字）"),
            "baseRecipe" to prop("string", "可选：基于已有配方 id 或名称继承后再覆盖"),
            "settings" to settingsSchema(),
            "cubePath" to prop("string", "可选：同时导入并绑定一个 .cube LUT 文件路径"),
            "cubeHash" to prop("string", "可选：已导入的 64 位十六进制 cubeHash"),
            "overwrite" to prop("boolean", "若同名配方已存在是否覆盖，默认 false")
        ), required = listOf("name"))
    )
    addTool(
        "rename_recipe",
        "重命名已保存的配方（支持按 id 或旧名称查找）。",
        objSchema(mapOf(
            "recipe" to prop("string", "配方 id 或当前名称"),
            "newName" to prop("string", "新名称（1..40 字）")
        ), required = listOf("recipe", "newName"))
    )
    addTool(
        "delete_recipe",
        "删除已保存的配方（支持按 id 或名称查找）。",
        objSchema(mapOf("recipe" to prop("string", "配方 id 或名称")), required = listOf("recipe"))
    )
    addTool(
        "render_preview",
        "快速渲染单张照片预览 JPEG，可选返回 base64 图像块供多模态 AI 直接看图调参。",
        objSchema(mapOf(
            "path" to prop("string", "照片文件路径"),
            "recipe" to prop("string", "可选：套用配方 id 或名称"),
            "settings" to settingsSchema(),
            "cubeHash" to prop("string", "可选：自定义 LUT cubeHash（filmIndex=-1）"),
            "maxDim" to prop("integer", "长边最大像素 256..2048，默认 1024"),
            "compareOriginal" to prop("boolean", "是否输出原图对比，默认 false"),
            "detectPortrait" to prop("boolean", "当含磨皮/瘦脸/收下颌参数时自动检测人脸，默认 true"),
            "savePath" to prop("string", "可选：保存预览 JPEG 到指定路径"),
            "includeImageBase64" to prop("boolean", "是否附带 MCP image/jpeg 内容块，默认 false")
        ), required = listOf("path"))
    )
    addTool(
        "batch_import_copy",
        "从只读相机卡或源目录批量拷贝照片到本地工作目录（保留 RAW+JPG 配对，绝不修改/删除源文件）。",
        objSchema(mapOf(
            "sourceDir" to prop("string", "源目录路径（只读）"),
            "destDir" to prop("string", "目标本地目录路径"),
            "recursive" to prop("boolean", "默认 true"),
            "filterExt" to prop("string", "可选扩展名过滤，如 rw2,arw,jpg"),
            "skipExisting" to prop("boolean", "若目标已存在同名同大小文件则跳过，默认 true"),
            "limit" to prop("integer", "可选最多拷贝组数")
        ), required = listOf("sourceDir", "destDir"))
    )
    addTool(
        "batch_export",
        "同步批量套用配方/参数并全尺寸显影导出大量照片。大批量（>20张 RAW）建议使用 batch_job_start。",
        batchExportSchema()
    )
    addTool(
        "batch_job_start",
        "启动后台异步批量导出任务，立即返回 jobId，适合数百/数千张照片批量处理。",
        batchExportSchema()
    )
    addTool(
        "batch_job_status",
        "查询后台批量导出任务进度、当前文件与完成统计。",
        objSchema(mapOf(
            "jobId" to prop("string", "batch_job_start 返回的 jobId"),
            "includeResults" to prop("boolean", "是否返回每个文件的详细结果列表，默认 false")
        ), required = listOf("jobId"))
    )
    addTool(
        "batch_job_cancel",
        "取消正在运行的后台批量导出任务（当前正在显影的那一张完成后安全停止）。",
        objSchema(mapOf("jobId" to prop("string", "batch_job_start 返回的 jobId")), required = listOf("jobId"))
    )
    addTool(
        "export_video",
        "对视频文件套用胶片模拟并导出 MP4（调用现有 FFmpeg + 动态银盐颗粒引擎，支持首尾裁切与 24fps 电影感）。",
        objSchema(mapOf(
            "path" to prop("string", "视频文件绝对路径"),
            "recipe" to prop("string", "可选配方 id 或名称"),
            "settings" to settingsSchema(),
            "trimStartMs" to prop("integer", "起始毫秒，默认 0"),
            "trimEndMs" to prop("integer", "结束毫秒，默认 0 表示到末尾"),
            "muteAudio" to prop("boolean", "是否静音，默认 false"),
            "cinema24fps" to prop("boolean", "是否转换为 24fps 电影感，默认 false")
        ), required = listOf("path"))
    )
    addTool(
        "live_get_state",
        "读取桌面版 GUI 当前实时打开的照片、参数、已锁定维度、项目长期记忆档案与版本轨状态（需桌面 GUI 正在运行）。",
        objSchema(emptyMap())
    )
    addTool(
        "live_adjust_photo",
        "直接操控桌面版 GUI 屏幕上正在打开的那张图实时显影，并记录为 AI 版本节点（自动尊重用户参数锁与人脸变形护栏）。",
        objSchema(mapOf(
            "commitLabel" to prop("string", "简短版本名（2-8字）"),
            "filmKey" to prop("string", "胶片或老 CCD key"),
            "exposureEv" to numProp("曝光补偿 -4..4"),
            "warmth" to numProp("色温 -1..1"),
            "tint" to numProp("色调 -1..1"),
            "highlights" to numProp("高光 -1..1"),
            "shadows" to numProp("阴影 -1..1"),
            "contrast" to numProp("对比度 -1..1"),
            "fade" to numProp("褪色 0..1"),
            "grainScale" to numProp("颗粒 0..2.2"),
            "frameStyle" to prop("string", "边框枚举名"),
            "printPaper" to prop("string", "相纸枚举名"),
            "lightLeakStyle" to prop("string", "漏光枚举名"),
            "lightLeakStrength" to numProp("漏光强度 0..1"),
            "hslBand" to prop("string", "RED|ORANGE|YELLOW|GREEN|BLUE|PURPLE"),
            "hslHue" to numProp("-1..1"),
            "hslSat" to numProp("-1..1"),
            "hslLum" to numProp("-1..1")
        ))
    )
    addTool(
        "live_pop_widgets",
        "在桌面版 GUI 右侧协作面板中弹出指定原生交互控件，供摄影师亲手拖拽微调并与主画布实时同步。",
        objSchema(mapOf(
            "widgets" to JsonObject().apply {
                addProperty("type", "array")
                addProperty("description", "可选：" + DarkroomWidgetType.entries.joinToString("|") { it.name })
                add("items", JsonObject().apply { addProperty("type", "string") })
            }
        ), required = listOf("widgets"))
    )
    addTool(
        "live_update_memory",
        "更新桌面版当前项目的长期美学记忆档案（主题基调、偏好胶卷、明确忌口、备忘、待办）。",
        objSchema(mapOf(
            "theme" to prop("string", "项目主题基调"),
            "preferredFilms" to JsonObject().apply { addProperty("type", "array"); add("items", JsonObject().apply { addProperty("type", "string") }) },
            "dislikes" to JsonObject().apply { addProperty("type", "array"); add("items", JsonObject().apply { addProperty("type", "string") }) },
            "notes" to prop("string", "长期备忘"),
            "todoItems" to JsonObject().apply { addProperty("type", "array"); add("items", JsonObject().apply { addProperty("type", "string") }) }
        ))
    )
    addTool(
        "live_checkout_commit",
        "操作桌面版当前照片的双标版本轨：仅回退 AI 改动（revert_ai）、撤销上一步（undo）或切换到指定版本节点（checkout）。",
        objSchema(mapOf(
            "action" to prop("string", "revert_ai | undo | checkout"),
            "commitId" to prop("string", "当 action=checkout 时必填版本 id")
        ), required = listOf("action"))
    )

    return JsonObject().apply { add("tools", tools) }
}

private fun batchExportSchema(): JsonObject = objSchema(mapOf(
    "inputDir" to prop("string", "输入目录（与 files 二选一）"),
    "files" to JsonObject().apply {
        addProperty("type", "array")
        addProperty("description", "输入照片绝对路径数组（与 inputDir 二选一）")
        add("items", JsonObject().apply { addProperty("type", "string") })
    },
    "recursive" to prop("boolean", "扫描 inputDir 时是否递归，默认 true"),
    "filterExt" to prop("string", "可选扩展名过滤，如 rw2,arw,jpg"),
    "limit" to prop("integer", "可选最多处理照片数"),
    "recipe" to prop("string", "可选：套用已保存配方的 id 或名称"),
    "settings" to settingsSchema(),
    "cubeHash" to prop("string", "可选：自定义 LUT cubeHash（filmIndex=-1）"),
    "outputDir" to prop("string", "可选输出绝对路径；默认保存在程序 Pictures/CCD-Film/<subFolder>"),
    "subFolder" to prop("string", "可选输出子目录名"),
    "preferRaw" to prop("boolean", "RAW+JPG 共存时是否优先用 RAW，默认 true"),
    "maxDim" to prop("integer", "可选长边缩放上限，0 表示全尺寸输出（默认 0）"),
    "format" to prop("string", "导出格式：jpg（默认读取软件偏好）| png（无损 24-bit PNG，不含相机 EXIF）"),
    "jpegQuality" to prop("integer", "JPEG 质量 50..100，默认读取软件偏好（95）"),
    "exportExif" to prop("boolean", "是否保留 EXIF（仅 JPEG 生效），默认读取软件偏好"),
    "writeFilmTag" to prop("boolean", "是否写入胶片标记，默认读取软件偏好"),
    "detectPortrait" to prop("boolean", "含人像调节时是否自动识别人脸，默认 true"),
    "overwrite" to prop("boolean", "目标文件已存在时是否覆盖，默认 false"),
    "skipExisting" to prop("boolean", "目标文件已存在时是否跳过，默认 true"),
    "keepFilename" to prop("boolean", "为 true 时输出 <原名>.<jpg|png> 而不带时间戳后缀，默认 false")
))

private fun handleToolsCall(params: JsonObject): JsonObject {
    val name = params.get("name")?.asString ?: throw IllegalArgumentException("Missing tool name")
    val args = params.getAsJsonObject("arguments") ?: JsonObject()
    return try {
        when (name) {
            "get_project_guide" -> textResult(JsonObject().apply {
                addProperty("server", "$MCP_SERVER_NAME@$MCP_SERVER_VERSION")
                addProperty("homeDir", home.absolutePath)
                addProperty("dataRoot", dataRoot.absolutePath)
                addProperty("outputRoot", outputRoot.absolutePath)
                addProperty("instructions", SERVER_INSTRUCTIONS)
                add("supportedRawExts", gson.toJsonTree(ALL_RAW_EXTS.sorted()))
                add("supportedRasterExts", gson.toJsonTree(RASTER_EXTS.sorted()))
                addProperty("architectureMarkdown", buildArchitectureMarkdown())
                addProperty("playbookMarkdown", buildPlaybookMarkdown())
                add("feedbackLoop", gson.toJsonTree(listOf(
                    "1. list_catalog / list_recipes 选定胶片、相纸或基准配方",
                    "2. list_photos 分页扫盘（绝不写入只读源目录）",
                    "3. render_preview(includeImageBase64=true) 抽样看图审阅，必要时 compareOriginal=true 对比",
                    "4. 根据画面问题小步调整影调/色温/人像参数并重复步骤 3 验证",
                    "5. save_recipe 固化配方（与桌面 GUI 实时共享 Data/settings DataStore）",
                    "6. 小批量用 batch_export；大批量用 batch_job_start + 轮询 batch_job_status",
                    "7. 检查 succeeded/failed/skipped，若有 failed 则拉取 includeResults=true 汇报并排查"
                )))
                add("troubleshooting", gson.toJsonTree(mapOf(
                    "未检测到带 DCIM 的相机盘符" to "改为显式传入 dir 参数，或提醒用户确认相机处于 PC/读卡器模式且盘符已挂载",
                    "已有同名配方" to "先 list_recipes 核对；确认要更新时传 overwrite=true，或换新名称保存",
                    "安全限制：禁止直接向相机 DCIM 目录写入" to "留空 outputDir（默认导出到 Pictures/CCD-Film）或指定本地非 DCIM 目录",
                    "解码失败" to "确认文件未损坏且扩展名在 supportedRawExts/supportedRasterExts 中；RAW+JPG 配对会自动尝试回退另一份",
                    "batch_job 超时或中断" to "用 batch_job_status 查询进度，必要时 batch_job_cancel；开启 skipExisting=true 可断点续跑"
                )))
            })
            "list_catalog" -> textResult(toolListCatalog(args))
            "list_photos" -> textResult(toolListPhotos(args))
            "inspect_photo" -> textResult(toolInspectPhoto(args))
            "import_lut" -> textResult(toolImportLut(args))
            "list_recipes" -> textResult(JsonObject().apply {
                val list = buildRecipesJson()
                addProperty("count", list.size())
                add("recipes", list)
            })
            "save_recipe" -> textResult(toolSaveRecipe(args))
            "rename_recipe" -> textResult(toolRenameRecipe(args))
            "delete_recipe" -> textResult(toolDeleteRecipe(args))
            "render_preview" -> toolRenderPreview(args)
            "batch_import_copy" -> textResult(toolBatchImportCopy(args))
            "batch_export" -> textResult(toolBatchExportSync(args))
            "batch_job_start" -> textResult(toolBatchJobStart(args))
            "batch_job_status" -> textResult(toolBatchJobStatus(args))
            "batch_job_cancel" -> textResult(toolBatchJobCancel(args))
            "export_video" -> textResult(toolExportVideo(args))
            "live_get_state" -> textResult(callLiveBridge("/state", null))
            "live_adjust_photo" -> textResult(callLiveBridge("/adjust", args))
            "live_pop_widgets" -> textResult(callLiveBridge("/widgets", args))
            "live_update_memory" -> textResult(callLiveBridge("/memory", args))
            "live_checkout_commit" -> textResult(callLiveBridge("/checkout", args))
            else -> errorResult("Unknown tool: $name")
        }
    } catch (t: Throwable) {
        errorResult(t.message ?: t.javaClass.simpleName)
    }
}

private fun toolListCatalog(args: JsonObject): JsonObject {
    val cat = args.getStringOrNull("category")?.uppercase()
    val tag = args.getStringOrNull("sceneTag")
    val monoOnly = args.getBoolOrNull("monoOnly") == true
    val filtered = BuiltinFilmStocks.filter { s ->
        val okCat = cat.isNullOrBlank() || cat == "ALL" || s.category.name == cat || s.secondaryCategories.any { it.name == cat }
        val okTag = tag.isNullOrBlank() || tag in s.tags
        val okMono = !monoOnly || s.isMono
        okCat && okTag && okMono
    }
    return JsonObject().apply {
        addProperty("filmCount", filtered.size)
        add("films", JsonArray().apply {
            filtered.forEach { s ->
                add(JsonObject().apply {
                    addProperty("index", s.index)
                    addProperty("key", s.key)
                    addProperty("brand", s.brand)
                    addProperty("displayName", s.displayName)
                    addProperty("category", s.category.name)
                    addProperty("isMono", s.isMono)
                    add("tags", JsonArray().apply { s.tags.forEach { add(it) } })
                })
            }
        })
        add("sceneTags", gson.toJsonTree(FilmSceneTags))
        add("papers", buildPapersJson())
        add("frames", buildFramesJson())
        add("bwFilters", gson.toJsonTree(BwColorFilter.entries.map { it.name }))
    }
}

private fun toolListPhotos(args: JsonObject): JsonObject {
    val dirArg = args.getStringOrNull("dir")
    val recursive = args.getBoolOrNull("recursive") ?: true
    val exts = parseExtFilter(args.getStringOrNull("filterExt"))
    val offset = (args.getIntOrNull("offset") ?: 0).coerceAtLeast(0)
    val limit = (args.getIntOrNull("limit") ?: 100).coerceIn(1, 500)

    val root = if (dirArg.isNullOrBlank()) {
        File.listRoots().orEmpty().firstOrNull { File(it, "DCIM").isDirectory }
            ?: throw IllegalArgumentException("未检测到带 DCIM 的相机盘符，请显式传入 dir 参数")
    } else {
        File(dirArg)
    }
    require(root.isDirectory) { "目录不存在：$root" }
    val scanRoot = File(root, "DCIM").takeIf { dirArg.isNullOrBlank() && it.isDirectory } ?: root

    val t0 = System.currentTimeMillis()
    val groups = scanPhotoGroups(scanRoot, recursive, exts)
    val slice = groups.drop(offset).take(limit)

    return JsonObject().apply {
        addProperty("scannedDir", scanRoot.absolutePath)
        addProperty("total", groups.size)
        addProperty("rawCount", groups.count { it.hasRaw })
        addProperty("pairedCount", groups.count { it.hasRaw && it.hasJpg })
        addProperty("offset", offset)
        addProperty("limit", limit)
        addProperty("elapsedMs", System.currentTimeMillis() - t0)
        add("photos", JsonArray().apply {
            slice.forEach { g ->
                add(JsonObject().apply {
                    addProperty("baseName", g.baseName)
                    addProperty("folder", g.folder)
                    addProperty("badge", g.badge)
                    addProperty("rawPath", g.rawPath)
                    addProperty("jpgPath", g.jpgPath)
                    addProperty("sizeBytes", g.sizeBytes)
                    addProperty("lastModified", g.lastModified)
                })
            }
        })
    }
}

private fun toolInspectPhoto(args: JsonObject): JsonObject {
    val file = File(requireString(args, "path"))
    require(file.isFile) { "文件不存在：$file" }
    val ext = file.extension.lowercase()
    val isRaw = ext in ALL_RAW_EXTS
    val prefs = AppSettingsRepository(desktopContext).load()
    val meta = ExifExporter.extractAllMeta(file, prefs.dateStampFormat)
    val detectFaces = args.getBoolOrNull("detectFaces") ?: false

    var width = 0
    var height = 0
    var autoFaceCount = 0
    var faceBoxes: JsonArray? = null
    val handle = openHandle(file, isRaw, maxDim = if (detectFaces) 1024 else 512, halfSize = true)
    try {
        if (handle != 0L) {
            NativeFilmEngine.getImageSize(handle)?.let { (w, h) -> width = w; height = h }
            if (detectFaces) {
                val bmp = Bitmap(width, height)
                try {
                    if (NativeFilmEngine.render(handle, DevelopSettings(), true, bmp)) {
                        val face = runCatching { PhotoEditor.locateFace(desktopContext, bmp) }.getOrNull()
                        if (face != null) {
                            val all = listOf(face) + face.additionalFaces
                            autoFaceCount = all.size
                            faceBoxes = JsonArray().apply {
                                all.forEach { f ->
                                    add(JsonObject().apply {
                                        addProperty("x", f.x)
                                        addProperty("y", f.y)
                                        addProperty("eyeSpan", f.eyeSpan)
                                    })
                                }
                            }
                        }
                    }
                } finally { bmp.recycle() }
            }
        }
    } finally {
        if (handle != 0L) NativeFilmEngine.releaseHandle(handle)
    }

    val pairDir = file.parentFile
    val stem = file.nameWithoutExtension
    val siblings = pairDir?.listFiles().orEmpty().filter {
        it.isFile && it.absolutePath != file.absolutePath && it.nameWithoutExtension.equals(stem, true) &&
            (it.extension.lowercase() in ALL_RAW_EXTS || it.extension.lowercase() in RASTER_EXTS)
    }

    return JsonObject().apply {
        addProperty("path", file.absolutePath)
        addProperty("baseName", stem)
        addProperty("isRaw", isRaw)
        addProperty("sizeBytes", file.length())
        addProperty("previewDims", if (width > 0) "${width}x$height" else "unknown")
        addProperty("cameraModel", meta.cameraModel)
        addProperty("exifSummary", meta.exifSummary)
        addProperty("captureDate", meta.dateText)
        add("pairedFiles", JsonArray().apply { siblings.forEach { add(it.absolutePath) } })
        if (detectFaces) {
            addProperty("faceCount", autoFaceCount)
            add("faces", faceBoxes ?: JsonArray())
        }
    }
}

private fun toolImportLut(args: JsonObject): JsonObject {
    val file = File(requireString(args, "path"))
    require(file.isFile) { "LUT 文件不存在：$file" }
    val bytes = file.readBytes()
    val title = NativeFilmEngine.loadCustomCube(bytes).getOrThrow()
    val hash = NativeFilmEngine.storeActiveCube(desktopContext)
    return JsonObject().apply {
        addProperty("title", title.ifBlank { file.nameWithoutExtension })
        addProperty("cubeHash", hash)
        addProperty("filmIndex", -1)
    }
}

private fun toolSaveRecipe(args: JsonObject): JsonObject {
    val name = requireString(args, "name").trim()
    val store = RecipeStore(desktopContext)
    val overwrite = args.getBoolOrNull("overwrite") ?: false
    val existing = store.list().firstOrNull { it.name.equals(name, true) }
    if (existing != null && !overwrite) {
        throw IllegalArgumentException("已有同名配方「$name」，如需覆盖请传 overwrite=true")
    }

    val base = args.getStringOrNull("baseRecipe")?.let { findRecipe(store, it) }
    var cubeHash = args.getStringOrNull("cubeHash") ?: base?.cube
    var cubeTitle: String? = base?.filmName
    args.getStringOrNull("cubePath")?.let { path ->
        val f = File(path)
        require(f.isFile) { "LUT 文件不存在：$f" }
        cubeTitle = NativeFilmEngine.loadCustomCube(f.readBytes()).getOrThrow().ifBlank { f.nameWithoutExtension }
        cubeHash = NativeFilmEngine.storeActiveCube(desktopContext)
    }

    val settingsObj = args.getAsJsonObject("settings")
    val merged = applySettingsOverrides(base?.settings ?: DevelopSettings(), settingsObj)
    val finalSettings = if (cubeHash != null && args.getStringOrNull("cubePath") != null) {
        merged.copy(filmIndex = -1)
    } else merged

    val filmName = if (finalSettings.filmIndex == -1) {
        cubeTitle ?: base?.filmName ?: "Custom LUT"
    } else {
        BuiltinFilmStocks.firstOrNull { it.index == finalSettings.filmIndex }?.displayName
    }

    val saved = if (overwrite) {
        store.saveOrOverwrite(name, finalSettings, if (finalSettings.filmIndex == -1) cubeHash else null, filmName)
    } else {
        store.save(name, finalSettings, if (finalSettings.filmIndex == -1) cubeHash else null, filmName)
    }
    return recipeToJson(saved)
}

private fun toolRenameRecipe(args: JsonObject): JsonObject {
    val store = RecipeStore(desktopContext)
    val rec = findRecipe(store, requireString(args, "recipe"))
    val newName = requireString(args, "newName").trim()
    store.rename(rec.id, newName)
    val updated = store.list().first { it.id == rec.id }
    return recipeToJson(updated)
}

private fun toolDeleteRecipe(args: JsonObject): JsonObject {
    val store = RecipeStore(desktopContext)
    val rec = findRecipe(store, requireString(args, "recipe"))
    store.delete(rec.id)
    return JsonObject().apply {
        addProperty("deletedId", rec.id)
        addProperty("deletedName", rec.name)
        addProperty("remaining", store.list().size)
    }
}

private fun toolRenderPreview(args: JsonObject): JsonObject {
    val file = File(requireString(args, "path"))
    require(file.isFile) { "照片文件不存在：$file" }
    val store = RecipeStore(desktopContext)
    val recipe = args.getStringOrNull("recipe")?.let { findRecipe(store, it) }
    val settingsObj = args.getAsJsonObject("settings")
    val settings = applySettingsOverrides(recipe?.settings ?: DevelopSettings(), settingsObj)
    val cubeHash = args.getStringOrNull("cubeHash") ?: recipe?.cube
    val frameCaption = settingsObj?.getStringOrNull("frameCaption").orEmpty()
    val showWatermark = settingsObj?.getBoolOrNull("showFrameWatermark") ?: true
    val maxDim = (args.getIntOrNull("maxDim") ?: 1024).coerceIn(256, 2048)
    val compareOriginal = args.getBoolOrNull("compareOriginal") ?: false
    val detectPortrait = args.getBoolOrNull("detectPortrait") ?: true
    val includeBase64 = args.getBoolOrNull("includeImageBase64") ?: false
    val savePath = args.getStringOrNull("savePath")

    val isRaw = file.extension.lowercase() in ALL_RAW_EXTS
    val prefs = AppSettingsRepository(desktopContext).load()
    val stock = BuiltinFilmStocks.firstOrNull { it.index == settings.filmIndex } ?: BuiltinFilmStocks.first()
    val filmDisplay = if (settings.filmIndex == -1) (recipe?.filmName ?: "Custom LUT") else stock.displayName
    val filmCode = if (settings.filmIndex == -1) filmDisplay.uppercase().take(10) else stock.codeLabel

    var handle = 0L
    var outBmp: Bitmap? = null
    var framedBmp: Bitmap? = null
    val t0 = System.currentTimeMillis()
    try {
        handle = openHandle(file, isRaw, maxDim = maxDim, halfSize = true)
        check(handle != 0L) { "无法解码照片：${file.name}" }
        val a = settings.adjustments
        var detectedFace: FaceRegion? = null
        if (!compareOriginal && detectPortrait && (a.smooth > 0f || a.slim > 0f || a.jawTrim > 0f)) {
            val (w, h) = NativeFilmEngine.getImageSize(handle) ?: error("无效图像尺寸")
            val detectBmp = Bitmap(w, h)
            try {
                if (NativeFilmEngine.render(handle, DevelopSettings(), true, detectBmp)) {
                    detectedFace = runCatching { PhotoEditor.locateFace(desktopContext, detectBmp) }.getOrNull()
                }
            } finally { detectBmp.recycle() }
        }
        outBmp = PhotoEditor.renderSource(handle, a, detectedFace, compareOriginal) { src, out ->
            if (compareOriginal) NativeFilmEngine.render(src, settings, true, out)
            else NativeFilmEngine.renderRecipe(desktopContext, cubeHash, src, settings, out)
        } ?: error("显影渲染失败")

        val meta = ExifExporter.extractAllMeta(file, prefs.dateStampFormat)
        if (!compareOriginal && settings.dateStampEnabled && meta.dateText.isNotEmpty()) {
            ExifExporter.drawDateStamp(outBmp, meta.dateText)
        }
        framedBmp = if (!compareOriginal && settings.frameStyle != FilmFrameStyle.NONE) {
            FrameRenderer.applyFrame(
                desktopContext, outBmp, settings.frameStyle,
                FrameMetadata(
                    meta.cameraModel, meta.exifSummary, filmCode, filmDisplay, meta.dateText,
                    frameCaption, showWatermark, a.frameX, a.frameY, a.frameZoom, settings.diyFrame
                )
            )
        } else outBmp

        val outFile = if (!savePath.isNullOrBlank()) {
            val target = File(savePath).canonicalFile
            require(!isCameraProtectedPath(target)) { "安全限制：禁止将预览文件写入相机 DCIM/AVCHD/PRIVATE 目录" }
            target.also { it.parentFile?.mkdirs() }
        } else {
            val dir = File(desktopContext.cacheDir, "mcp_previews").apply { mkdirs() }
            File(dir, "${file.nameWithoutExtension}_${System.currentTimeMillis()}.jpg")
        }
        encodeJpeg(framedBmp, file, outFile, quality = 90, keepExif = false, filmTag = "")

        val info = JsonObject().apply {
            addProperty("sourcePath", file.absolutePath)
            addProperty("previewPath", outFile.absolutePath)
            addProperty("width", framedBmp.width)
            addProperty("height", framedBmp.height)
            addProperty("sizeBytes", outFile.length())
            addProperty("film", filmDisplay)
            addProperty("compareOriginal", compareOriginal)
            addProperty("elapsedMs", System.currentTimeMillis() - t0)
        }
        val content = JsonArray().apply {
            add(JsonObject().apply {
                addProperty("type", "text")
                addProperty("text", prettyGson.toJson(info))
            })
            if (includeBase64) {
                val b64 = Base64.getEncoder().encodeToString(outFile.readBytes())
                add(JsonObject().apply {
                    addProperty("type", "image")
                    addProperty("data", b64)
                    addProperty("mimeType", "image/jpeg")
                })
            }
        }
        return JsonObject().apply {
            add("content", content)
            addProperty("isError", false)
        }
    } finally {
        if (framedBmp != null && framedBmp !== outBmp) framedBmp.recycle()
        outBmp?.recycle()
        if (handle != 0L) NativeFilmEngine.releaseHandle(handle)
    }
}

private fun toolBatchImportCopy(args: JsonObject): JsonObject {
    val srcDir = File(requireString(args, "sourceDir")).canonicalFile
    val dstDir = File(requireString(args, "destDir")).canonicalFile
    require(srcDir.isDirectory) { "源目录不存在：$srcDir" }
    require(!isCameraProtectedPath(dstDir)) { "安全限制：目标目录不能位于相机只读目录（DCIM/AVCHD/PRIVATE）" }
    require(!dstDir.toPath().startsWith(srcDir.toPath())) { "安全限制：目标目录不能位于只读源目录内部" }
    dstDir.mkdirs()

    val recursive = args.getBoolOrNull("recursive") ?: true
    val skipExisting = args.getBoolOrNull("skipExisting") ?: true
    val exts = parseExtFilter(args.getStringOrNull("filterExt"))
    val limit = args.getIntOrNull("limit")

    var groups = scanPhotoGroups(srcDir, recursive, exts)
    if (limit != null && limit > 0) groups = groups.take(limit)

    var copied = 0
    var skipped = 0
    var failed = 0
    var totalBytes = 0L
    val errors = JsonArray()
    val t0 = System.currentTimeMillis()

    groups.forEach { g ->
        listOfNotNull(g.rawPath, g.jpgPath).forEach { p ->
            val src = File(p)
            val rel = runCatching { srcDir.toPath().relativize(src.toPath()) }.getOrNull() ?: Paths.get(src.name)
            val dst = dstDir.toPath().resolve(rel).toFile().canonicalFile
            require(dst.toPath().startsWith(dstDir.toPath())) { "安全限制：目标文件路径越界" }
            try {
                dst.parentFile?.mkdirs()
                if (skipExisting && dst.isFile && dst.length() == src.length()) {
                    skipped++
                } else {
                    Files.copy(src.toPath(), dst.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.COPY_ATTRIBUTES)
                    copied++
                    totalBytes += src.length()
                }
            } catch (e: Exception) {
                failed++
                errors.add("${src.name}: ${e.message}")
            }
        }
    }

    return JsonObject().apply {
        addProperty("sourceDir", srcDir.absolutePath)
        addProperty("destDir", dstDir.absolutePath)
        addProperty("photoGroups", groups.size)
        addProperty("copiedFiles", copied)
        addProperty("skippedFiles", skipped)
        addProperty("failedFiles", failed)
        addProperty("copiedBytes", totalBytes)
        addProperty("elapsedMs", System.currentTimeMillis() - t0)
        if (errors.size() > 0) add("errors", errors)
    }
}

private data class ExportPlan(
    val groups: List<PhotoGroup>,
    val settings: DevelopSettings,
    val cubeHash: String?,
    val filmDisplay: String,
    val filmCode: String,
    val recipeName: String?,
    val frameCaption: String,
    val showWatermark: Boolean,
    val outDir: File,
    val preferRaw: Boolean,
    val maxDim: Int,
    val format: ExportFormat,
    val quality: Int,
    val keepExif: Boolean,
    val writeFilmTag: Boolean,
    val detectPortrait: Boolean,
    val overwrite: Boolean,
    val skipExisting: Boolean,
    val keepFilename: Boolean,
    val sourceRoots: List<File>
)

private fun buildExportPlan(args: JsonObject): ExportPlan {
    val inputDirStr = args.getStringOrNull("inputDir")
    val filesArr = args.getAsJsonArray("files")
    require(!inputDirStr.isNullOrBlank() || (filesArr != null && filesArr.size() > 0)) {
        "请提供 inputDir 或 files 参数"
    }

    val recursive = args.getBoolOrNull("recursive") ?: true
    val exts = parseExtFilter(args.getStringOrNull("filterExt"))
    val limit = args.getIntOrNull("limit")

    val sourceRoots = mutableListOf<File>()
    var groups = if (!inputDirStr.isNullOrBlank()) {
        val dir = File(inputDirStr).canonicalFile
        require(dir.isDirectory) { "输入目录不存在：$dir" }
        sourceRoots += dir
        scanPhotoGroups(dir, recursive, exts)
    } else {
        val list = filesArr.map { File(it.asString).canonicalFile }.filter { it.isFile }
        require(list.isNotEmpty()) { "files 中没有有效文件" }
        list.mapNotNull { it.parentFile }.distinct().forEach { sourceRoots += it }
        groupFiles(list)
    }
    if (limit != null && limit > 0) groups = groups.take(limit)
    require(groups.isNotEmpty()) { "未找到可处理的照片文件" }

    val store = RecipeStore(desktopContext)
    val recipe = args.getStringOrNull("recipe")?.let { findRecipe(store, it) }
    val settingsObj = args.getAsJsonObject("settings")
    val settings = applySettingsOverrides(recipe?.settings ?: DevelopSettings(), settingsObj)
    val cubeHash = args.getStringOrNull("cubeHash") ?: recipe?.cube
    val frameCaption = settingsObj?.getStringOrNull("frameCaption").orEmpty()
    val showWatermark = settingsObj?.getBoolOrNull("showFrameWatermark") ?: true

    val stock = BuiltinFilmStocks.firstOrNull { it.index == settings.filmIndex } ?: BuiltinFilmStocks.first()
    val filmDisplay = if (settings.filmIndex == -1) (recipe?.filmName ?: "Custom LUT") else stock.displayName
    val filmCode = if (settings.filmIndex == -1) filmDisplay.uppercase().take(10) else stock.codeLabel

    val prefs = AppSettingsRepository(desktopContext).load()
    val outputDirArg = args.getStringOrNull("outputDir")
    val subFolder = args.getStringOrNull("subFolder").orEmpty()
        .filter { it.isLetterOrDigit() || it in " _-." }.trim(' ', '.').take(90)
    val outDir = if (!outputDirArg.isNullOrBlank()) {
        File(outputDirArg).canonicalFile
    } else {
        File(outputRoot, subFolder).canonicalFile
    }
    // Safety: refuse to write directly onto any mounted camera DCIM/AVCHD/PRIVATE tree.
    require(!isCameraProtectedPath(outDir)) { "安全限制：禁止直接向相机 DCIM/AVCHD/PRIVATE 目录写入导出文件" }
    outDir.mkdirs()

    return ExportPlan(
        groups = groups,
        settings = settings,
        cubeHash = cubeHash,
        filmDisplay = filmDisplay,
        filmCode = filmCode,
        recipeName = recipe?.name,
        frameCaption = frameCaption,
        showWatermark = showWatermark,
        outDir = outDir,
        preferRaw = args.getBoolOrNull("preferRaw") ?: prefs.preferRaw,
        maxDim = (args.getIntOrNull("maxDim") ?: 0).coerceAtLeast(0),
        format = when (val f = args.getStringOrNull("format")?.trim()?.lowercase()) {
            null, "" -> prefs.exportFormat
            "jpg", "jpeg" -> ExportFormat.JPEG
            "png" -> ExportFormat.PNG
            else -> throw IllegalArgumentException("不支持的导出格式：$f（仅支持 jpg 或 png）")
        },
        quality = (args.getIntOrNull("jpegQuality") ?: prefs.jpegQuality).coerceIn(50, 100),
        keepExif = args.getBoolOrNull("exportExif") ?: prefs.exportExif,
        writeFilmTag = args.getBoolOrNull("writeFilmTag") ?: prefs.writeFilmTag,
        detectPortrait = args.getBoolOrNull("detectPortrait") ?: true,
        overwrite = args.getBoolOrNull("overwrite") ?: false,
        skipExisting = args.getBoolOrNull("skipExisting") ?: true,
        keepFilename = args.getBoolOrNull("keepFilename") ?: false,
        sourceRoots = sourceRoots
    )
}

private fun executeExportPlan(plan: ExportPlan, job: BatchJob?): JsonObject {
    val prefs = AppSettingsRepository(desktopContext).load()
    val t0 = System.currentTimeMillis()
    var okCount = 0
    var failCount = 0
    var skipCount = 0
    val results = job?.results ?: mutableListOf()

    for (g in plan.groups) {
        if (job?.cancelFlag?.get() == true) break
        job?.currentFile = g.baseName
        val safeName = g.baseName.filter { it.isLetterOrDigit() || it in " _-." }.trim(' ', '.').take(90).ifBlank { "photo" }
        val ext = plan.format.extension
        val dst = if (plan.keepFilename) {
            File(plan.outDir, "$safeName.$ext")
        } else {
            File(plan.outDir, "${safeName}_${System.currentTimeMillis()}.$ext")
        }

        if (dst.exists() && !plan.overwrite) {
            if (plan.skipExisting) {
                skipCount++
                job?.skipped?.incrementAndGet()
                job?.done?.incrementAndGet()
                results.add(JsonObject().apply {
                    addProperty("baseName", g.baseName)
                    addProperty("status", "skipped")
                    addProperty("outputPath", dst.absolutePath)
                })
                continue
            } else {
                failCount++
                job?.failed?.incrementAndGet()
                job?.done?.incrementAndGet()
                results.add(JsonObject().apply {
                    addProperty("baseName", g.baseName)
                    addProperty("status", "failed")
                    addProperty("error", "目标文件已存在且 overwrite=false: ${dst.name}")
                    addProperty("outputPath", dst.absolutePath)
                })
                continue
            }
        }

        val candidates = if (plan.preferRaw) {
            listOfNotNull(g.rawPath?.let { it to true }, g.jpgPath?.let { it to false })
        } else {
            listOfNotNull(g.jpgPath?.let { it to false }, g.rawPath?.let { it to true })
        }

        var doneThis = false
        var lastErr: String? = null
        for ((candIdx, pair) in candidates.withIndex()) {
            val (srcPath, isRaw) = pair
            val srcFile = File(srcPath)
            var handle = 0L
            var outBmp: Bitmap? = null
            var framedBmp: Bitmap? = null
            try {
                handle = openHandle(srcFile, isRaw, maxDim = plan.maxDim, halfSize = false)
                if (handle == 0L) {
                    lastErr = "解码失败: ${srcFile.name}"
                    continue
                }
                val a = plan.settings.adjustments
                var face: FaceRegion? = null
                if (plan.detectPortrait && (a.smooth > 0f || a.slim > 0f || a.jawTrim > 0f)) {
                    val mini = NativeFilmEngine.createMiniHandle(handle, 640)
                    if (mini != 0L) {
                        try {
                            val (mw, mh) = NativeFilmEngine.getImageSize(mini) ?: (0 to 0)
                            if (mw > 0 && mh > 0) {
                                val detectBmp = Bitmap(mw, mh)
                                try {
                                    if (NativeFilmEngine.render(mini, DevelopSettings(), true, detectBmp)) {
                                        face = runCatching { PhotoEditor.locateFace(desktopContext, detectBmp) }.getOrNull()
                                    }
                                } finally { detectBmp.recycle() }
                            }
                        } finally { NativeFilmEngine.releaseHandle(mini) }
                    }
                }
                outBmp = PhotoEditor.renderSource(handle, a, face, false) { src, out ->
                    NativeFilmEngine.renderRecipe(desktopContext, plan.cubeHash, src, plan.settings, out)
                } ?: error("显影渲染失败")

                val meta = ExifExporter.extractAllMeta(srcFile, prefs.dateStampFormat)
                if (plan.settings.dateStampEnabled && meta.dateText.isNotEmpty()) {
                    ExifExporter.drawDateStamp(outBmp, meta.dateText)
                }
                framedBmp = if (plan.settings.frameStyle != FilmFrameStyle.NONE) {
                    FrameRenderer.applyFrame(
                        desktopContext, outBmp, plan.settings.frameStyle,
                        FrameMetadata(
                            meta.cameraModel, meta.exifSummary, plan.filmCode, plan.filmDisplay, meta.dateText,
                            plan.frameCaption, plan.showWatermark, a.frameX, a.frameY, a.frameZoom, plan.settings.diyFrame
                        )
                    )
                } else outBmp

                if (plan.format == ExportFormat.PNG) {
                    ExifExporter.writePng(
                        framedBmp, dst,
                        filmTag = if (plan.writeFilmTag) plan.filmDisplay else ""
                    )
                } else {
                    encodeJpeg(
                        framedBmp, srcFile, dst,
                        quality = plan.quality,
                        keepExif = plan.keepExif,
                        filmTag = if (plan.writeFilmTag) plan.filmDisplay else ""
                    )
                }
                okCount++
                job?.succeeded?.incrementAndGet()
                results.add(JsonObject().apply {
                    addProperty("baseName", g.baseName)
                    addProperty("status", "ok")
                    addProperty("sourcePath", srcFile.absolutePath)
                    addProperty("usedFallback", candIdx > 0)
                    addProperty("outputPath", dst.absolutePath)
                    addProperty("format", plan.format.extension)
                    addProperty("width", framedBmp.width)
                    addProperty("height", framedBmp.height)
                    addProperty("sizeBytes", dst.length())
                })
                doneThis = true
                break
            } catch (e: Exception) {
                lastErr = e.message ?: e.javaClass.simpleName
            } finally {
                if (framedBmp != null && framedBmp !== outBmp) framedBmp.recycle()
                outBmp?.recycle()
                if (handle != 0L) NativeFilmEngine.releaseHandle(handle)
            }
        }

        if (!doneThis) {
            failCount++
            job?.failed?.incrementAndGet()
            results.add(JsonObject().apply {
                addProperty("baseName", g.baseName)
                addProperty("status", "failed")
                addProperty("error", lastErr ?: "未知错误")
            })
        }
        job?.done?.incrementAndGet()
    }

    return JsonObject().apply {
        addProperty("total", plan.groups.size)
        addProperty("succeeded", okCount)
        addProperty("failed", failCount)
        addProperty("skipped", skipCount)
        addProperty("outputDir", plan.outDir.absolutePath)
        addProperty("format", plan.format.extension)
        addProperty("film", plan.filmDisplay)
        addProperty("recipe", plan.recipeName)
        addProperty("elapsedMs", System.currentTimeMillis() - t0)
        add("results", JsonArray().apply { results.forEach { add(it) } })
    }
}

private fun toolBatchExportSync(args: JsonObject): JsonObject = executeExportPlan(buildExportPlan(args), null)

private fun toolBatchJobStart(args: JsonObject): JsonObject {
    val plan = buildExportPlan(args)
    val id = UUID.randomUUID().toString().take(8)
    val job = BatchJob(id = id, total = plan.groups.size, status = "running", outputDir = plan.outDir.absolutePath)
    if (batchJobs.size > 50) {
        batchJobs.entries
            .filter { it.value.status != "running" }
            .sortedBy { it.value.finishedAtMs }
            .take(batchJobs.size - 50)
            .forEach { batchJobs.remove(it.key) }
    }
    batchJobs[id] = job
    batchExecutor.submit {
        try {
            executeExportPlan(plan, job)
            val finalStatus = if (job.cancelFlag.get()) "cancelled" else "completed"
            batchJobs[id] = job.copy(status = finalStatus, finishedAtMs = System.currentTimeMillis(), currentFile = "")
        } catch (t: Throwable) {
            batchJobs[id] = job.copy(status = "failed", finishedAtMs = System.currentTimeMillis(), error = t.message ?: t.javaClass.simpleName)
        }
    }
    return JsonObject().apply {
        addProperty("jobId", id)
        addProperty("status", "running")
        addProperty("total", plan.groups.size)
        addProperty("outputDir", plan.outDir.absolutePath)
    }
}

private fun toolBatchJobStatus(args: JsonObject): JsonObject {
    val id = requireString(args, "jobId")
    val job = batchJobs[id] ?: throw IllegalArgumentException("未找到任务：$id")
    val includeResults = args.getBoolOrNull("includeResults") ?: false
    return JsonObject().apply {
        addProperty("jobId", job.id)
        addProperty("status", job.status)
        addProperty("total", job.total)
        addProperty("done", job.done.get())
        addProperty("succeeded", job.succeeded.get())
        addProperty("failed", job.failed.get())
        addProperty("skipped", job.skipped.get())
        addProperty("currentFile", job.currentFile)
        addProperty("outputDir", job.outputDir)
        addProperty("elapsedMs", (if (job.finishedAtMs > 0L) job.finishedAtMs else System.currentTimeMillis()) - job.startedAtMs)
        job.error?.let { addProperty("error", it) }
        if (includeResults) {
            add("results", JsonArray().apply { synchronized(job.results) { job.results.forEach { add(it) } } })
        }
    }
}

private fun toolBatchJobCancel(args: JsonObject): JsonObject {
    val id = requireString(args, "jobId")
    val job = batchJobs[id] ?: throw IllegalArgumentException("未找到任务：$id")
    job.cancelFlag.set(true)
    return JsonObject().apply {
        addProperty("jobId", id)
        addProperty("cancelRequested", true)
    }
}

private fun toolExportVideo(args: JsonObject): JsonObject = runBlocking {
    val file = File(requireString(args, "path"))
    require(file.isFile) { "视频文件不存在：$file" }
    val info = VideoProcessor.probe(desktopContext, file) ?: error("无法解析视频（请确认 ffmpeg/ffprobe 可用且文件有效）")
    val store = RecipeStore(desktopContext)
    val recipe = args.getStringOrNull("recipe")?.let { findRecipe(store, it) }
    val settings = applySettingsOverrides(recipe?.settings ?: DevelopSettings(), args.getAsJsonObject("settings"))
    val stockName = if (settings.filmIndex == -1) (recipe?.filmName ?: "Custom_LUT") else {
        BuiltinFilmStocks.firstOrNull { it.index == settings.filmIndex }?.shortName ?: "Film"
    }
    val trimStart = (args.getLongOrNull("trimStartMs") ?: 0L).coerceIn(0L, (info.durationMs - 100L).coerceAtLeast(0L))
    val rawEnd = args.getLongOrNull("trimEndMs")
    val trimEnd = if (rawEnd == null || rawEnd <= 0L) info.durationMs else rawEnd.coerceIn(trimStart + 100L, info.durationMs)
    val mute = args.getBoolOrNull("muteAudio") ?: false
    val c24 = args.getBoolOrNull("cinema24fps") ?: false
    val outUri = VideoProcessor.exportFilmedVideo(desktopContext, info, settings, stockName, trimStart, trimEnd, mute, c24) { _, _ -> }
        .getOrThrow()
    JsonObject().apply {
        addProperty("sourcePath", file.absolutePath)
        addProperty("outputPath", outUri.path)
        addProperty("width", info.width)
        addProperty("height", info.height)
        addProperty("durationMs", trimEnd - trimStart)
        addProperty("cinema24fps", c24)
        addProperty("muteAudio", mute)
    }
}

private fun openHandle(file: File, isRaw: Boolean, maxDim: Int, halfSize: Boolean): Long {
    return if (isRaw) {
        NativeFilmEngine.decodeRawToHandle(file, maxDim, halfSize)
    } else {
        val bmp = CameraUsbManager.decodeOrientedSampledBitmap(file, maxDim) ?: return 0L
        try { NativeFilmEngine.loadBitmapToHandle(bmp) } finally { bmp.recycle() }
    }
}

private fun encodeJpeg(bmp: Bitmap, sourceFile: File, dst: File, quality: Int, keepExif: Boolean, filmTag: String) {
    ExifExporter.writeJpegWithExif(bmp, sourceFile, dst, quality, keepExif, filmTag)
}

private fun applySettingsOverrides(base: DevelopSettings, obj: JsonObject?): DevelopSettings {
    if (obj == null) return DevelopParameterRegistry.sanitize(base)
    // Validate strict filmKey / filmIndex / enums before delegating to the single DevelopParameterRegistry truth source.
    obj.getStringOrNull("filmKey")?.let { key ->
        BuiltinFilmStocks.firstOrNull {
            it.key.equals(key, true) || it.displayName.equals(key, true) || it.shortName.equals(key, true)
        } ?: throw IllegalArgumentException("未找到胶片：$key")
    }
    obj.getIntOrNull("filmIndex")?.let { idx ->
        require(idx == -1 || idx in 0 until BuiltinFilmStocks.size) { "filmIndex 须为 -1 或 0..${BuiltinFilmStocks.size - 1}" }
    }
    obj.getStringOrNull("bwFilter")?.let { enumByName<BwColorFilter>(it, "bwFilter") }
    obj.getStringOrNull("printPaper")?.let { enumByName<PrintPaperProfile>(it, "printPaper") }
    obj.getStringOrNull("frameStyle")?.let { enumByName<FilmFrameStyle>(it, "frameStyle") }
    obj.getStringOrNull("lightLeakStyle")?.let { enumByName<LightLeakStyle>(it, "lightLeakStyle") }

    // Flatten optional nested `adjustments` into a single kotlinx JsonObject so DevelopParameterRegistry handles ALL scalar clamping & isFinite() checks.
    val mergedRaw = obj.deepCopy()
    obj.getAsJsonObject("adjustments")?.entrySet()?.forEach { (k, v) ->
        if (!mergedRaw.has(k)) mergedRaw.add(k, v)
    }
    val kxObj = KxJson.parseToJsonElement(gson.toJson(mergedRaw)).jsonObject
    var (s, _) = DevelopParameterRegistry.patchSettingsFromJson(
        cur = base,
        args = kxObj,
        filmStocks = BuiltinFilmStocks,
        allowPortraitWarp = true,
        maxSmooth = 1.0f,
        strictEnums = true
    )
    obj.getIntOrNull("filmIndex")?.let { s = s.copy(filmIndex = it) }

    obj.getAsJsonObject("diyFrame")?.let { d ->
        var cfg = s.diyFrame
        d.getStringOrNull("backdrop")?.let { cfg = cfg.copy(backdrop = enumByName(it, "diyFrame.backdrop")) }
        d.getStringOrNull("aspect")?.let { cfg = cfg.copy(aspect = enumByName(it, "diyFrame.aspect")) }
        d.getFloatOrNull("paddingFraction")?.takeIf { it.isFinite() }?.let { cfg = cfg.copy(paddingFraction = it.coerceIn(0.02f, 0.18f)) }
        d.getFloatOrNull("bottomBoost")?.takeIf { it.isFinite() }?.let { cfg = cfg.copy(bottomBoost = it.coerceIn(0f, 0.22f)) }
        d.getFloatOrNull("cornerRadiusFraction")?.takeIf { it.isFinite() }?.let { cfg = cfg.copy(cornerRadiusFraction = it.coerceIn(0f, 0.08f)) }
        d.getBoolOrNull("showShadow")?.let { cfg = cfg.copy(showShadow = it) }
        d.getBoolOrNull("showCamera")?.let { cfg = cfg.copy(showCamera = it) }
        d.getBoolOrNull("showExif")?.let { cfg = cfg.copy(showExif = it) }
        d.getBoolOrNull("showFilm")?.let { cfg = cfg.copy(showFilm = it) }
        d.getBoolOrNull("showDate")?.let { cfg = cfg.copy(showDate = it) }
        if (d.has("customPngPath")) {
            val rawPng = d.getStringOrNull("customPngPath")
            if (rawPng.isNullOrBlank()) {
                cfg = cfg.copy(customPngPath = null)
            } else {
                val safe = FrameRenderer.safeCustomPngFile(desktopContext, rawPng)
                    ?: throw IllegalArgumentException("安全限制：customPngPath 必须位于应用 diy_frames 目录且为有效 PNG")
                cfg = cfg.copy(customPngPath = safe.absolutePath)
            }
        }
        s = s.copy(diyFrame = cfg)
    }
    obj.getAsJsonObject("adjustments")?.get("liquifyStrokes")?.takeIf { it.isJsonArray }?.asJsonArray?.let { arr ->
        val list = arr.mapNotNull { el ->
            if (!el.isJsonObject) return@mapNotNull null
            val o = el.asJsonObject
            val sx = o.getFloatOrNull("startX")?.takeIf { it.isFinite() } ?: return@mapNotNull null
            val sy = o.getFloatOrNull("startY")?.takeIf { it.isFinite() } ?: return@mapNotNull null
            val ex = o.getFloatOrNull("endX")?.takeIf { it.isFinite() } ?: return@mapNotNull null
            val ey = o.getFloatOrNull("endY")?.takeIf { it.isFinite() } ?: return@mapNotNull null
            LiquifyStroke(
                startX = sx.coerceIn(0f, 1f), startY = sy.coerceIn(0f, 1f),
                endX = ex.coerceIn(0f, 1f), endY = ey.coerceIn(0f, 1f),
                radius = (o.getFloatOrNull("radius")?.takeIf { it.isFinite() } ?: 0.08f).coerceIn(0.02f, 0.30f),
                strength = (o.getFloatOrNull("strength")?.takeIf { it.isFinite() } ?: 0.65f).coerceIn(0.05f, 1.0f)
            )
        }.take(64)
        s = s.copy(adjustments = s.adjustments.copy(liquifyStrokes = list))
    }
    return DevelopParameterRegistry.sanitize(s)
}

private inline fun <reified E : Enum<E>> enumByName(name: String, field: String): E =
    enumValues<E>().firstOrNull { it.name.equals(name.trim(), true) }
        ?: throw IllegalArgumentException("无效的 $field 值：$name（可选：${enumValues<E>().joinToString("|") { it.name }}）")

private fun findRecipe(store: RecipeStore, idOrName: String): FilmRecipe {
    val list = store.list()
    return list.firstOrNull { it.id == idOrName }
        ?: list.firstOrNull { it.name.equals(idOrName.trim(), true) }
        ?: throw IllegalArgumentException("未找到配方：$idOrName")
}

private fun parseExtFilter(filter: String?): Set<String>? {
    if (filter.isNullOrBlank()) return null
    return filter.split(',', ';', ' ')
        .map { it.trim().trimStart('.').lowercase() }
        .filter { it.isNotEmpty() }
        .toSet()
        .takeIf { it.isNotEmpty() }
}

private fun scanPhotoGroups(root: File, recursive: Boolean, exts: Set<String>?): List<PhotoGroup> {
    val files = mutableListOf<Pair<File, BasicFileAttributes>>()
    val maxDepth = if (recursive) Int.MAX_VALUE else 1
    Files.walkFileTree(root.toPath(), emptySet(), maxDepth, object : SimpleFileVisitor<Path>() {
        override fun visitFile(file: Path, attrs: BasicFileAttributes): FileVisitResult {
            if (attrs.isRegularFile) {
                val f = file.toFile()
                val ext = f.extension.lowercase()
                val supported = ext in ALL_RAW_EXTS || ext in RASTER_EXTS
                if (supported && (exts == null || ext in exts)) {
                    files += f to attrs
                }
            }
            return FileVisitResult.CONTINUE
        }
        override fun visitFileFailed(file: Path, exc: IOException): FileVisitResult = FileVisitResult.CONTINUE
    })
    return groupFilesWithAttrs(files)
}

private fun groupFiles(files: List<File>): List<PhotoGroup> =
    groupFilesWithAttrs(files.map { it to Files.readAttributes(it.toPath(), BasicFileAttributes::class.java) })

private fun groupFilesWithAttrs(entries: List<Pair<File, BasicFileAttributes>>): List<PhotoGroup> {
    val result = linkedMapOf<String, PhotoGroup>()
    for ((file, attrs) in entries) {
        val ext = file.extension.lowercase()
        val isRaw = ext in ALL_RAW_EXTS
        val stem = file.nameWithoutExtension
        val key = if (isRaw || ext == "jpg" || ext == "jpeg") {
            file.parent + "|" + stem.uppercase()
        } else file.absolutePath
        val prev = result[key]
        val id = if ((if (isRaw) prev?.rawPath else prev?.jpgPath) != null) file.absolutePath else key
        val old = result[id] ?: PhotoGroup(id, stem, file.parent.orEmpty(), null, null, 0L, 0L)
        result[id] = old.copy(
            rawPath = if (isRaw) file.absolutePath else old.rawPath,
            jpgPath = if (isRaw) old.jpgPath else file.absolutePath,
            sizeBytes = maxOf(old.sizeBytes, attrs.size()),
            lastModified = maxOf(old.lastModified, attrs.lastModifiedTime().toMillis())
        )
    }
    return result.values.sortedByDescending { it.lastModified }
}

private fun textResult(json: JsonElement): JsonObject = JsonObject().apply {
    add("content", JsonArray().apply {
        add(JsonObject().apply {
            addProperty("type", "text")
            addProperty("text", prettyGson.toJson(json))
        })
    })
    addProperty("isError", false)
}

private fun errorResult(message: String): JsonObject = JsonObject().apply {
    add("content", JsonArray().apply {
        add(JsonObject().apply {
            addProperty("type", "text")
            addProperty("text", message)
        })
    })
    addProperty("isError", true)
}

private fun callLiveBridge(path: String, body: JsonObject?): JsonObject {
    val metaFile = File(File(dataRoot, "settings"), "live_bridge.json")
    if (!metaFile.isFile) {
        throw IllegalStateException("桌面版 CCD-Film GUI 当前未运行（未找到 live_bridge.json）。请先打开电脑版软件再调用实时画布工具。")
    }
    val meta = JsonParser.parseString(metaFile.readText(Charsets.UTF_8)).asJsonObject
    val port = meta.get("port")?.asInt ?: error("live_bridge.json 缺少有效 port")
    require(port in 1024..65535) { "非法桥接端口：$port" }
    val token = meta.get("token")?.asString?.takeIf { it.length >= 16 } ?: error("live_bridge.json 缺少有效 token")
    val url = "http://127.0.0.1:$port$path"
    val (code, text) = runBlocking {
        val resp = if (body != null) {
            liveBridgeHttpClient.post(url) {
                header("Authorization", "Bearer $token")
                contentType(ContentType.Application.Json)
                setBody(gson.toJson(body))
            }
        } else {
            liveBridgeHttpClient.get(url) {
                header("Authorization", "Bearer $token")
            }
        }
        val raw = resp.bodyAsText()
        require(raw.length <= 2 * 1024 * 1024) { "实时画布桥接响应体超限" }
        resp.status.value to raw
    }
    if (code !in 200..299) {
        throw IllegalStateException("实时画布桥接返回 HTTP $code: $text")
    }
    return if (text.isBlank()) JsonObject() else JsonParser.parseString(text).asJsonObject
}

private fun prop(type: String, description: String): JsonObject = JsonObject().apply {
    addProperty("type", type)
    addProperty("description", description)
}

private fun numProp(description: String): JsonObject = prop("number", description)

private fun objSchema(
    properties: Map<String, JsonObject>,
    required: List<String> = emptyList(),
    description: String? = null
): JsonObject = JsonObject().apply {
    addProperty("type", "object")
    if (description != null) addProperty("description", description)
    add("properties", JsonObject().apply { properties.forEach { (k, v) -> add(k, v) } })
    if (required.isNotEmpty()) add("required", JsonArray().apply { required.forEach { add(it) } })
}

private fun requireString(obj: JsonObject, key: String): String =
    obj.getStringOrNull(key) ?: throw IllegalArgumentException("缺少必填参数：$key")

private fun JsonObject.getStringOrNull(key: String): String? =
    get(key)?.takeIf { !it.isJsonNull }?.asString

private fun JsonObject.getBoolOrNull(key: String): Boolean? =
    get(key)?.takeIf { !it.isJsonNull && it.isJsonPrimitive }?.asBoolean

private fun JsonObject.getIntOrNull(key: String): Int? =
    get(key)?.takeIf { !it.isJsonNull && it.isJsonPrimitive }?.asInt

private fun JsonObject.getLongOrNull(key: String): Long? =
    get(key)?.takeIf { !it.isJsonNull && it.isJsonPrimitive }?.asLong

private fun JsonObject.getFloatOrNull(key: String): Float? =
    get(key)?.takeIf { !it.isJsonNull && it.isJsonPrimitive }?.asFloat
