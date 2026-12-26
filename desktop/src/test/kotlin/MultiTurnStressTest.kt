import kotlinx.serialization.json.JsonObject
import com.lx3.mfilm.ai.AiConfig
import com.lx3.mfilm.ai.DarkroomChatAgent
import com.lx3.mfilm.ai.DarkroomChatMessage
import com.lx3.mfilm.ai.DarkroomChatStore
import com.lx3.mfilm.ai.DarkroomToolHost
import com.lx3.mfilm.ai.PhotoAnalyzer
import com.lx3.mfilm.ai.PhotoMetrics
import com.lx3.mfilm.export.ContactSheetItem
import com.lx3.mfilm.export.DarkroomPrintLab
import com.lx3.mfilm.export.FrameMetadata
import com.lx3.mfilm.export.FrameRenderer
import com.lx3.mfilm.model.*
import com.lx3.mfilm.nativebridge.NativeFilmEngine
import com.lx3.mfilm.platform.*
import com.lx3.mfilm.settings.PhotoCatalogEntry
import com.lx3.mfilm.settings.photoCatalogKey
import kotlinx.coroutines.runBlocking
import java.io.File
import java.util.Locale
import javax.imageio.ImageIO

data class TurnMetric(
    val turn: Int,
    val label: String,
    val rounds: Int,
    val promptTokens: Int,
    val completionTokens: Int,
    val totalTokens: Int,
    val latencySec: Double,
    val tools: List<String>,
    val historyCountSent: Int,
    val reply: String
)

fun main() = runBlocking {
    val apiKey = System.getenv("DEEPSEEK_API_KEY")?.trim().orEmpty()
    require(apiKey.isNotBlank()) { "DEEPSEEK_API_KEY env var is required" }
    val baseUrl = System.getenv("DEEPSEEK_BASE_URL")?.trim().orEmpty().ifBlank { "https://api.deepseek.com" }
    val model = System.getenv("DEEPSEEK_MODEL")?.trim().orEmpty().ifBlank { "deepseek-flash" }
    val cfg = AiConfig(baseUrl = baseUrl, model = model, apiKey = apiKey)

    val outDir = File("""D:\LX3-MFilm\scratch\ai_stress""").apply { mkdirs() }
    val assetsDir = File("""D:\LX3-MFilm\android-app\docs\assets\v2""")
    val photoFiles = assetsDir.listFiles { f -> f.isFile && f.name.endsWith("_orig.jpg") }
        ?.sortedBy { it.name }
        ?: error("No *_orig.jpg found in ${assetsDir.absolutePath}")
    require(photoFiles.size == 12) { "Expected 12 travel photos, found ${photoFiles.size}" }

    val libraw = File(home, "native/libraw.dll")
    if (libraw.isFile) runCatching { System.load(libraw.absolutePath) }
    val ctx = Context()
    NativeFilmEngine.ensureInitialized(ctx)

    // Load all 12 real travel photos + compute OpenCV metrics once
    val bitmaps = LinkedHashMap<String, Bitmap>()
    val items = mutableListOf<CameraPhotoItem>()
    val metricsMap = LinkedHashMap<String, PhotoMetrics>()
    photoFiles.forEachIndexed { idx, f ->
        val bmp = Bitmap.from(ImageIO.read(f))
        val item = CameraPhotoItem(
            id = "p_${idx + 1}",
            baseName = f.nameWithoutExtension,
            folderName = "travel_roll",
            sourceType = PhotoSourceType.LOCAL_URI,
            jpgPath = f.absolutePath,
            lastModified = f.lastModified()
        )
        val key = photoCatalogKey(item)
        bitmaps[key] = bmp
        items += item
        metricsMap[key] = PhotoAnalyzer.analyzeBitmap(key, item.baseName, item.lastModified, bmp)
    }

    val activeItem = items.first { it.baseName == "umbrella_orig" }
    val activeKey = photoCatalogKey(activeItem)
    val activeBmp = bitmaps[activeKey]!!
    val activeHandle = NativeFilmEngine.loadBitmapToHandle(activeBmp)
    check(activeHandle != 0L) { "Failed to load active bitmap into C++ engine" }

    // Real stateful darkroom workspace mirroring MainViewModel
    var currentSettings = DevelopSettings()
    val undoStack = ArrayDeque<DevelopSettings>()
    val savedRecipes = mutableListOf<Pair<String, DevelopSettings>>()
    val catalogEntries = LinkedHashMap<String, PhotoCatalogEntry>()
    items.forEach { catalogEntries[photoCatalogKey(it)] = PhotoCatalogEntry() }

    fun renderPhoto(bmp: Bitmap, handle: Long?, settings: DevelopSettings): Bitmap {
        val h = handle ?: NativeFilmEngine.loadBitmapToHandle(bmp)
        val ownHandle = (handle == null)
        try {
            val out = Bitmap(bmp.width, bmp.height)
            check(NativeFilmEngine.render(h, settings, false, out)) { "Native render failed" }
            return if (settings.frameStyle != FilmFrameStyle.NONE) {
                val st = BuiltinFilmStocks.firstOrNull { it.index == settings.filmIndex } ?: BuiltinFilmStocks.first()
                FrameRenderer.applyFrame(
                    ctx, out, settings.frameStyle,
                    FrameMetadata(
                        cameraModel = "LUMIX DMC-LX3",
                        exifSummary = "24mm · f/2.8 · 1/500s · ISO 100",
                        filmCode = st.codeLabel,
                        filmName = st.displayName,
                        dateText = "'26 12 25"
                    )
                )
            } else out
        } finally {
            if (ownHandle && h != 0L) NativeFilmEngine.releaseHandle(h)
        }
    }

    var collageFile: File? = null

    val host = object : DarkroomToolHost {
        override fun getFilmStocks() = BuiltinFilmStocks
        override fun getSavedRecipeNames() = savedRecipes.map { it.first }
        override fun getProjectSummary(): String {
            val st = BuiltinFilmStocks.firstOrNull { it.index == currentSettings.filmIndex }
            val rated = catalogEntries.values.count { it.rating >= 4 }
            return "当前暗房项目「2026海岛与古都旅拍」共 ${items.size} 张实拍照片（已标4星 $rated 张）；当前打开：${activeItem.baseName}.jpg；当前胶片：${st?.shortName ?: "Portra 400"}；边框：${currentSettings.frameStyle.shortLabel}；漏光：${currentSettings.lightLeakStyle.label}；可撤销步数：${undoStack.size}"
        }

        override fun getCurrentSettings() = currentSettings
        override fun getActivePhotoName() = "${activeItem.baseName}.jpg"

        override suspend fun inspectActivePhoto(): String {
            val m = metricsMap[activeKey]!!
            val st = BuiltinFilmStocks.firstOrNull { it.index == currentSettings.filmIndex }
            return buildString {
                append("文件: ${activeItem.baseName}.jpg (${activeBmp.width}x${activeBmp.height}), 相机: LUMIX DMC-LX3, ")
                append("客观亮度 avgLuma=${"%.2f".format(Locale.US, m.avgLuma)}, 清晰度=${"%.0f".format(Locale.US, m.sharpness)}, ")
                append("高光溢出=${"%.1f".format(Locale.US, m.overexposedRatio * 100)}%, 色温偏暖=${"%+.2f".format(Locale.US, m.colorCastWarm)}, ")
                append("人脸=0, 当前胶片=${st?.key}(${st?.shortName}), EV=${"%+.2f".format(Locale.US, currentSettings.exposureEv)}, ")
                append("warmth=${"%+.2f".format(Locale.US, currentSettings.warmth)}, frame=${currentSettings.frameStyle.name}, ")
                append("lightLeak=${currentSettings.lightLeakStyle.name}(${(currentSettings.lightLeakStrength * 100).toInt()}%), ")
                append("grain=${"%.2f".format(Locale.US, currentSettings.grainScale)}")
            }
        }

        override suspend fun applyPhotoAdjustments(args: JsonObject): Pair<String, Boolean> {
            undoStack.addLast(currentSettings)
            val (patched, notes) = DarkroomChatAgent.patchSettingsFromJson(currentSettings, args, BuiltinFilmStocks)
            currentSettings = patched
            catalogEntries[activeKey] = (catalogEntries[activeKey] ?: PhotoCatalogEntry()).copy(settings = currentSettings)
            return (if (notes.isEmpty()) "无改动" else notes.joinToString(" · ")) to true
        }

        override suspend fun undoOrReset(action: String, targetRef: String?): String {
            return if (action == "reset") {
                undoStack.addLast(currentSettings)
                currentSettings = DevelopSettings()
                catalogEntries[activeKey] = (catalogEntries[activeKey] ?: PhotoCatalogEntry()).copy(settings = currentSettings)
                "已重置为默认参数"
            } else {
                val prev = undoStack.removeLastOrNull()
                if (prev != null) {
                    currentSettings = prev
                    catalogEntries[activeKey] = (catalogEntries[activeKey] ?: PhotoCatalogEntry()).copy(settings = currentSettings)
                    val st = BuiltinFilmStocks.firstOrNull { it.index == currentSettings.filmIndex }
                    "已撤销上一步，当前回到 ${st?.shortName ?: "原参数"} / 边框 ${currentSettings.frameStyle.shortLabel}"
                } else {
                    "当前没有可撤销的步骤"
                }
            }
        }

        override suspend fun saveCurrentAsRecipe(name: String): String {
            savedRecipes += name to currentSettings
            return "已保存命名配方「$name」（共 ${savedRecipes.size} 个自定义配方）"
        }

        override suspend fun runProjectBatchAction(
            action: String,
            rating: Int?,
            burgundyCollage: Boolean,
            styleArgs: JsonObject
        ): String {
            return when (action) {
                "apply_style_to_group" -> {
                    var noteSummary = ""
                    for (item in items) {
                        val k = photoCatalogKey(item)
                        val prev = catalogEntries[k] ?: PhotoCatalogEntry()
                        val base = prev.settings ?: currentSettings
                        val (patched, notes) = DarkroomChatAgent.patchSettingsFromJson(base, styleArgs, BuiltinFilmStocks)
                        if (noteSummary.isEmpty()) noteSummary = notes.joinToString(" · ")
                        catalogEntries[k] = prev.copy(settings = patched)
                    }
                    // Also sync active photo
                    currentSettings = catalogEntries[activeKey]?.settings ?: currentSettings
                    "已批量将 ${items.size} 张照片统一套用：$noteSummary"
                }
                "balance_group" -> {
                    val updates = PhotoAnalyzer.balanceGroupExposureAndWb(items, metricsMap, catalogEntries, currentSettings)
                    updates.forEach { (k, v) -> catalogEntries[k] = v }
                    currentSettings = catalogEntries[activeKey]?.settings ?: currentSettings
                    "已离线分析并拉齐整组 ${updates.size} 张照片的曝光与色温基准"
                }
                "rate_filtered" -> {
                    val r = (rating ?: 4).coerceIn(1, 4)
                    for (item in items) {
                        val k = photoCatalogKey(item)
                        val prev = catalogEntries[k] ?: PhotoCatalogEntry()
                        catalogEntries[k] = prev.copy(rating = r)
                    }
                    "已将整组 ${items.size} 张照片批量标为 ★$r"
                }
                "polaroid_collage" -> {
                    val sheetItems = items.take(9).map { item ->
                        val k = photoCatalogKey(item)
                        val e = catalogEntries[k]
                        val s = (e?.settings ?: currentSettings).copy(frameStyle = FilmFrameStyle.NONE)
                        val st = BuiltinFilmStocks.firstOrNull { it.index == s.filmIndex } ?: BuiltinFilmStocks.first()
                        val graded = renderPhoto(bitmaps[k]!!, null, s)
                        ContactSheetItem(graded, st.shortName, e?.rating ?: 4)
                    }
                    val outFile = File(outDir, "turn5_batch_collage.png")
                    DarkroomPrintLab.renderPolaroidCollage(sheetItems, "2026 TRAVEL ROLL", burgundyCollage, outFile)
                    collageFile = outFile
                    "已生成 ${sheetItems.size} 格${if (burgundyCollage) "深酒红亚麻底" else "暖棉纸底"}拍立得拼图画报 -> ${outFile.name}"
                }
                "contact_sheet" -> "已生成 35mm 接触印相表（${items.size} 张）"
                "burst_dedupe" -> "已完成连拍去重选优"
                else -> "ERR: 未知批量指令 $action"
            }
        }
    }

    // Persistent on-device project chat store
    val chatStore = DarkroomChatStore(ctx)
    val session = chatStore.createSession("stress_test_travel_12", "海岛与古都12张压测")
    var sessionId = session.id

    val scriptTurns = listOf(
        Triple(1, "首轮识图 + 初始调色(Gold 200)",
            "先帮我看一下当前这张海边遮阳伞照片的状态，然后给我调一个温暖复古的柯达 Gold 200 胶片风格，稍微加点暖色和淡淡的颗粒。"),
        Triple(2, "同图反复改 #1 (换Pro 400H+冷调+HSL+35mm框)",
            "我看了一下感觉还是有点偏黄偏暖，帮我在同一张图上再改改：换成清透日系富士 Pro 400H，色温拉冷到 -0.25，高光压到 -0.3，把橙色(ORANGE)饱和度降到 -0.2，再套一个 35mm 胶片齿孔边框。"),
        Triple(3, "纯摄影聊天 + 上下文记忆 + 存配方",
            "顺便问你个摄影问题，为什么刚才从 Gold 200 换成 Pro 400H 会显得更通透清冷？另外我觉得现在这套参数挺舒服的，帮我存成一个配方叫「海边清透35mm」。"),
        Triple(4, "撤销 + 同图反复改 #2 (宝丽来600+夕阳漏光+强颗粒)",
            "我想反悔试另一套感觉：先撤销刚才那步，回到原来的 Gold 200，然后换成拍立得 600 边框，加 45% 夕阳斜光漏光（SUNSET_FLARE），再把银盐颗粒调到 1.3。"),
        Triple(5, "12张整组大批量改图 + 拉齐影调 + 标星 + 酒红拼图",
            "现在这个项目里有 12 张旅拍照片，我要大批量统一处理：把这 12 张全部统一换成柯达 Portra 400 胶片并叠加 25% 柔和柔雾漏光（SOFT_HAZE），离线自动拉齐整组曝光和色温，全部标 4 星，最后生成一张深酒红底的拍立得拼图画报。"),
        Triple(6, "多轮总结 + 聊天写文案（检验零误调工具）",
            "帮我回顾一下今天这 5 轮下来我们对照片都折腾了哪几个版本？另外如果我要把这组 12 张旅拍发小红书，帮我写两句自然接地气、别太端着的胶片文案。")
    )

    val turnMetrics = mutableListOf<TurnMetric>()
    val stateSnapshots = mutableListOf<String>()

    try {
        for ((idx, label, prompt) in scriptTurns) {
            val loaded = chatStore.loadSession(sessionId)!!
            val historyBefore = loaded.safeMessages
            val userMsg = DarkroomChatMessage(role = "user", text = prompt)
            chatStore.appendMessage(sessionId, userMsg)

            val t0 = System.nanoTime()
            val res = DarkroomChatAgent.runAgentTurn(
                config = cfg,
                history = historyBefore,
                userPrompt = prompt,
                host = host
            ).getOrThrow()
            val elapsed = (System.nanoTime() - t0) / 1e9

            // Render real image whenever active photo was modified
            var snapPath: String? = null
            if (res.photoWasModified) {
                val rendered = renderPhoto(activeBmp, activeHandle, currentSettings)
                val outName = when (idx) {
                    1 -> "turn1_gold200.png"
                    2 -> "turn2_pro400h_35mm.png"
                    4 -> "turn4_undo_polaroid_sunset.png"
                    else -> "turn${idx}_edit.png"
                }
                ImageIO.write(rendered.toAwt(), "png", File(outDir, outName))
                snapPath = chatStore.saveSnapshot("t$idx", rendered)
            }

            val assistantMsg = DarkroomChatMessage(
                role = "assistant",
                text = res.replyText,
                toolLogs = res.toolLogs,
                snapshotPath = snapPath,
                settingsSnapshot = res.finalSettings,
                photoName = res.photoName,
                exportReady = res.exportRequested
            )
            chatStore.appendMessage(sessionId, assistantMsg)

            val st = BuiltinFilmStocks.firstOrNull { it.index == currentSettings.filmIndex }
            stateSnapshots += "Turn $idx 状态: film=${st?.key}(${st?.shortName}), EV=${"%+.2f".format(Locale.US, currentSettings.exposureEv)}, warmth=${"%+.2f".format(Locale.US, currentSettings.warmth)}, hl=${"%+.2f".format(Locale.US, currentSettings.adjustments.highlights)}, orangeSat=${"%+.2f".format(Locale.US, currentSettings.adjustments.safeHsl.orange.sat)}, frame=${currentSettings.frameStyle.name}, leak=${currentSettings.lightLeakStyle.name}(${(currentSettings.lightLeakStrength * 100).toInt()}%), grain=${"%.2f".format(Locale.US, currentSettings.grainScale)}, recipes=${savedRecipes.map { it.first }}"

            turnMetrics += TurnMetric(
                turn = idx,
                label = label,
                rounds = res.rounds,
                promptTokens = res.promptTokens,
                completionTokens = res.completionTokens,
                totalTokens = res.totalTokens,
                latencySec = elapsed,
                tools = res.toolLogs.map { "${it.toolName}(${it.summary})" },
                historyCountSent = historyBefore.takeLast(16).size,
                reply = res.replyText
            )
            println("[TURN $idx DONE] rounds=${res.rounds}, tok=${res.totalTokens} (in=${res.promptTokens}/out=${res.completionTokens}), ${"%.2f".format(Locale.US, elapsed)}s")
        }

        // Write comprehensive UTF-8 report
        val report = buildString {
            appendLine("=== CCD-Film DeepSeek Multi-Turn & Batch Stress Test Report ===")
            appendLine("Model: $model @ $baseUrl")
            appendLine("Dataset: ${items.size} real travel photos (${items.joinToString(", ") { it.baseName }})")
            appendLine()
            appendLine("## 1. Token & Context Telemetry (Per Turn)")
            appendLine("| Turn | 场景 | 历史条数 | API轮次 | Prompt Tokens | Completion Tokens | Total Tokens | 耗时(s) | 调用工具 |")
            appendLine("|------|------|----------|---------|---------------|-------------------|--------------|---------|----------|")
            var sumIn = 0; var sumOut = 0; var sumAll = 0; var sumTime = 0.0
            for (m in turnMetrics) {
                sumIn += m.promptTokens; sumOut += m.completionTokens; sumAll += m.totalTokens; sumTime += m.latencySec
                appendLine("| T${m.turn} | ${m.label} | ${m.historyCountSent} | ${m.rounds} | ${m.promptTokens} | ${m.completionTokens} | ${m.totalTokens} | ${"%.2f".format(Locale.US, m.latencySec)} | ${m.tools.ifEmpty { listOf("无(纯聊天)") }.joinToString(" ; ")} |")
            }
            appendLine("| 合计 | 6轮完整压测 | 滑窗上限16条 | ${turnMetrics.sumOf { it.rounds }} | $sumIn | $sumOut | $sumAll | ${"%.2f".format(Locale.US, sumTime)} | - |")
            appendLine()
            appendLine("## 2. Active Photo State Transitions (Proof of Iterative Re-edit & Undo)")
            stateSnapshots.forEach { appendLine("- $it") }
            appendLine()
            appendLine("## 3. 12-Photo Batch State Verification (After Turn 5)")
            for (item in items) {
                val k = photoCatalogKey(item)
                val e = catalogEntries[k]!!
                val s = e.settings
                val st = BuiltinFilmStocks.firstOrNull { it.index == (s?.filmIndex ?: 0) }
                appendLine("- ${item.baseName}: ★${e.rating}, film=${st?.shortName}, leak=${s?.lightLeakStyle?.label}(${((s?.lightLeakStrength ?: 0f) * 100).toInt()}%), balancedEV=${"%+.2f".format(Locale.US, s?.exposureEv ?: 0f)}, balancedWarmth=${"%+.2f".format(Locale.US, s?.warmth ?: 0f)}")
            }
            appendLine("Collage rendered: ${collageFile?.absolutePath ?: "NONE"} (${(collageFile?.length() ?: 0L) / 1024} KB)")
            appendLine()
            appendLine("## 4. Full 6-Turn Conversation Transcript")
            for (m in turnMetrics) {
                appendLine("### Turn ${m.turn}: ${m.label}")
                appendLine("**User**: ${scriptTurns[m.turn - 1].third}")
                appendLine("**Tools**: ${m.tools.ifEmpty { listOf("(none)") }.joinToString(" -> ")}")
                appendLine("**DeepSeek**:")
                appendLine(m.reply)
                appendLine()
            }
        }
        val reportFile = File(outDir, "report.txt")
        reportFile.writeText(report, Charsets.UTF_8)
        println("Report written cleanly to: ${reportFile.absolutePath}")
    } finally {
        chatStore.deleteSession(sessionId)
        NativeFilmEngine.releaseHandle(activeHandle)
    }
}
