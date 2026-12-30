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

internal val gson: Gson = GsonBuilder().serializeNulls().disableHtmlEscaping().create()
internal val prettyGson: Gson = GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create()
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

internal class ResourceNotFoundException(msg: String) : RuntimeException(msg)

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

internal fun prop(type: String, description: String): JsonObject = JsonObject().apply {
    addProperty("type", type)
    addProperty("description", description)
}

internal fun numProp(description: String): JsonObject = prop("number", description)

internal fun objSchema(
    properties: Map<String, JsonObject>,
    required: List<String> = emptyList(),
    description: String? = null
): JsonObject = JsonObject().apply {
    addProperty("type", "object")
    if (description != null) addProperty("description", description)
    add("properties", JsonObject().apply { properties.forEach { (k, v) -> add(k, v) } })
    if (required.isNotEmpty()) add("required", JsonArray().apply { required.forEach { add(it) } })
}

internal fun requireString(obj: JsonObject, key: String): String =
    obj.getStringOrNull(key) ?: throw IllegalArgumentException("缺少必填参数：$key")

internal fun JsonObject.getStringOrNull(key: String): String? =
    get(key)?.takeIf { !it.isJsonNull }?.asString

internal fun JsonObject.getBoolOrNull(key: String): Boolean? =
    get(key)?.takeIf { !it.isJsonNull && it.isJsonPrimitive }?.asBoolean

internal fun JsonObject.getIntOrNull(key: String): Int? =
    get(key)?.takeIf { !it.isJsonNull && it.isJsonPrimitive }?.asInt

internal fun JsonObject.getLongOrNull(key: String): Long? =
    get(key)?.takeIf { !it.isJsonNull && it.isJsonPrimitive }?.asLong

internal fun JsonObject.getFloatOrNull(key: String): Float? =
    get(key)?.takeIf { !it.isJsonNull && it.isJsonPrimitive }?.asFloat
