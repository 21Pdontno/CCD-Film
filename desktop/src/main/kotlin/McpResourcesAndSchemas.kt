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


// Extracted from McpServer.kt: MCP Resources, Docs & Tool JSON Schemas
internal fun handleResourcesList(): JsonObject = JsonObject().apply {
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

internal fun handleResourcesRead(params: JsonObject): JsonObject {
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

internal fun buildPlaybookMarkdown(): String = """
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

internal fun buildArchitectureMarkdown(): String = """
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

internal fun buildFilmsJson(): JsonArray = JsonArray().apply {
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

internal fun buildPapersJson(): JsonArray = JsonArray().apply {
    PrintPaperProfile.entries.forEach { p ->
        add(JsonObject().apply {
            addProperty("name", p.name)
            addProperty("label", p.label)
            addProperty("shortLabel", p.shortLabel)
            addProperty("desc", p.desc)
        })
    }
}

internal fun buildFramesJson(): JsonObject = JsonObject().apply {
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

internal fun buildRecipesJson(): JsonArray = JsonArray().apply {
    RecipeStore(desktopContext).list().forEach { r ->
        add(recipeToJson(r))
    }
}

internal fun recipeToJson(r: FilmRecipe): JsonObject = JsonObject().apply {
    addProperty("id", r.id)
    addProperty("name", r.name)
    addProperty("filmName", r.filmName ?: BuiltinFilmStocks.firstOrNull { it.index == r.settings.filmIndex }?.displayName)
    addProperty("cubeHash", r.cube)
    add("settings", gson.toJsonTree(r.settings))
}

internal fun buildPreferencesJson(): JsonObject {
    val prefs = AppSettingsRepository(desktopContext).load()
    return JsonObject().apply {
        addProperty("homeDir", home.absolutePath)
        addProperty("dataRoot", dataRoot.absolutePath)
        addProperty("outputRoot", outputRoot.absolutePath)
        addProperty("recipesFile", File(desktopContext.filesDir, "film_recipes_v1.json").absolutePath)
        add("preferences", gson.toJsonTree(prefs))
    }
}

internal fun settingsSchema(): JsonObject = objSchema(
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

internal fun handleToolsList(): JsonObject {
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

internal fun batchExportSchema(): JsonObject = objSchema(mapOf(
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

