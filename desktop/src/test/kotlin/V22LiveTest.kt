import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import com.lx3.mfilm.settings.optStr
import com.lx3.mfilm.ai.*
import com.lx3.mfilm.model.*
import com.lx3.mfilm.nativebridge.NativeFilmEngine
import com.lx3.mfilm.platform.*
import com.lx3.mfilm.settings.photoCatalogKey
import kotlinx.coroutines.runBlocking
import java.io.File
import java.util.Locale
import javax.imageio.ImageIO

fun main() = runBlocking {
    val apiKey = System.getenv("DEEPSEEK_API_KEY")?.trim().orEmpty()
    require(apiKey.isNotBlank()) { "DEEPSEEK_API_KEY env var required" }
    val cfg = AiConfig(
        baseUrl = System.getenv("DEEPSEEK_BASE_URL")?.trim().orEmpty().ifBlank { "https://api.deepseek.com" },
        model = System.getenv("DEEPSEEK_MODEL")?.trim().orEmpty().ifBlank { DarkroomChatAgent.DEFAULT_DEEPSEEK_MODEL },
        apiKey = apiKey
    )

    val outDir = File("""D:\LX3-MFilm\scratch\v22_live""").apply { mkdirs() }
    val libraw = File(home, "native/libraw.dll")
    if (libraw.isFile) runCatching { System.load(libraw.absolutePath) }
    val ctx = Context()
    NativeFilmEngine.ensureInitialized(ctx)

    val fjordFile = File("""D:\LX3-MFilm\android-app\docs\assets\v2\fjord_orig.jpg""")
    val fjordBmp = Bitmap.from(ImageIO.read(fjordFile))
    val handle = NativeFilmEngine.loadBitmapToHandle(fjordBmp)
    check(handle != 0L)

    val store = DarkroomChatStore(ctx)
    val sess = store.createSession("v22_live", "V2.2 实时协作测试")
    val photoKey = "local:${fjordFile.nameWithoutExtension}"
    var curSettings = DevelopSettings(filmIndex = 5) // Pro 400H
    var curMode = AgentMode.DISCUSS
    var curLocks = emptySet<String>()
    var bgJobStarted = false

    fun render(s: DevelopSettings): Bitmap {
        val out = Bitmap(fjordBmp.width, fjordBmp.height)
        check(NativeFilmEngine.render(handle, s, false, out))
        return out
    }
    store.ensureOriginalCommit(sess.id, photoKey, store.saveSnapshot("v22_orig", fjordBmp))

    val host = object : DarkroomToolHost {
        override fun getFilmStocks() = BuiltinFilmStocks
        override fun getSavedRecipeNames() = emptyList<String>()
        override fun getCurrentSettings() = curSettings
        override fun getActivePhotoName() = fjordFile.name
        override fun getAgentMode() = curMode
        override fun getLockedDomains() = curLocks
        override fun getProjectMemory() = store.loadSession(sess.id)!!.safeMemory
        override fun getProjectSummary(): String {
            val st = BuiltinFilmStocks.firstOrNull { it.index == curSettings.filmIndex }
            return "项目「北欧峡湾」共 1 张主图 ${fjordFile.name}；当前胶卷=${st?.displayName}；mode=${curMode.id}；locks=${curLocks}。"
        }
        override suspend fun inspectActivePhoto(): String {
            val m = PhotoAnalyzer.analyzeBitmap(photoKey, fjordFile.name, 0L, fjordBmp)
            return "fjord_orig.jpg (${fjordBmp.width}x${fjordBmp.height}) avgLuma=${"%.2f".format(Locale.US, m.avgLuma)} over=${"%.1f%%".format(Locale.US, m.overexposedRatio * 100)} under=${"%.1f%%".format(Locale.US, m.underexposedRatio * 100)} warm=${"%+.2f".format(Locale.US, m.colorCastWarm)} sharp=${"%.0f".format(Locale.US, m.sharpness)} faces=0"
        }
        override suspend fun updateProjectMemory(args: JsonObject): String {
            fun str(k: String) = args.optStr(k)
            fun strList(k: String) = (args[k] as? JsonArray)
                ?.mapNotNull { (it as? JsonPrimitive)?.takeIf { p -> p !is JsonNull }?.content?.trim() }?.filter { it.isNotEmpty() }?.distinct()
            store.updateProjectMemory(sess.id) { mem ->
                mem.copy(
                    theme = str("theme")?.takeIf { it.isNotEmpty() } ?: mem.theme,
                    preferredFilms = strList("preferredFilms")?.let { (mem.safePreferredFilms + it).distinct() } ?: mem.safePreferredFilms,
                    dislikes = strList("dislikes")?.let { (mem.safeDislikes + it).distinct() } ?: mem.safeDislikes,
                    notes = str("notes")?.takeIf { it.isNotEmpty() } ?: mem.notes
                )
            }
            return "已写入项目长期美学记忆"
        }
        override suspend fun applyPhotoAdjustments(args: JsonObject): Pair<String, Boolean> {
            val before = curSettings
            val (rawNext, notes) = DarkroomChatAgent.patchSettingsFromJson(before, args, BuiltinFilmStocks)
            val (next, blocked) = DarkroomToolCore.applyWithLocks(before, rawNext, curLocks)
            curSettings = next
            val snap = store.saveSnapshot("v22_${System.currentTimeMillis()}", render(next))
            store.addSingleCommit(sess.id, photoKey, args.optStr("commitLabel") ?: "AI调色", next, DarkroomVersionUtils.computeDiffChips(before, next), snap, author = "AI")
            val lbl = notes.joinToString("·") + if (blocked.isNotEmpty()) "（已尊重锁：${blocked.joinToString("、")}）" else ""
            return lbl to true
        }
        override suspend fun startBackgroundScan(): String {
            bgJobStarted = true
            return "已提交后台扫描任务（模拟队列：1张完成）"
        }
        override suspend fun undoOrReset(action: String, targetRef: String?) = "ok"
        override suspend fun saveCurrentAsRecipe(name: String) = "ok"
        override suspend fun runProjectBatchAction(action: String, rating: Int?, burgundyCollage: Boolean, styleArgs: JsonObject) = "ok"
    }

    val history = mutableListOf<DarkroomChatMessage>()

    // Round 1: DISCUSS mode (read-only + widgets + memory)
    println("\n=== ROUND 1: DISCUSS mode (stream + widgets + memory) ===")
    var r1Chunks = 0
    val t1 = System.currentTimeMillis()
    val p1 = "我现在在探讨方向阶段，先别改图。帮我诊断一下这张峡湾照片，弹直方图和选卷带控件给我参考，并把「北欧冷清阴天风光，不要太黄」写进项目记忆。"
    val r1 = DarkroomChatAgent.runAgentTurn(
        cfg, history, p1, host, deepThinking = false,
        onStatus = { println("  [status] $it") },
        onStreamText = { r1Chunks++ }
    ).getOrThrow()
    println("  time=${System.currentTimeMillis() - t1}ms chunks=$r1Chunks rounds=${r1.rounds} tok=${r1.totalTokens}")
    println("  photoModified=${r1.photoWasModified} widgets=${r1.widgets} tools=${r1.toolLogs.map { "${it.toolName}:${it.ok}" }}")
    println("  memory=${store.loadSession(sess.id)!!.safeMemory}")
    println("  reply=${r1.replyText.take(220)}")
    check(!r1.photoWasModified) { "DISCUSS mode MUST NOT modify photo!" }
    history += DarkroomChatMessage(role = "user", text = p1)
    history += DarkroomChatMessage(role = "assistant", text = r1.replyText, toolLogs = r1.toolLogs, widgets = r1.widgets)

    // Round 2: ACT mode with FILM locked (Pro 400H=5) + real C++ render
    println("\n=== ROUND 2: ACT mode + FILM LOCKED (Pro 400H=5) ===")
    curMode = AgentMode.ACT
    curLocks = setOf(DarkroomLockDomain.FILM.id)
    var r2Chunks = 0
    val t2 = System.currentTimeMillis()
    val p2 = "现在切到共改模式了！帮我把胶片换成 Kodak Gold 200，同时高光压 -0.35、阴影抬 +0.25、加 0.12 褪色，起名「北欧清冷v1」。"
    val r2 = DarkroomChatAgent.runAgentTurn(
        cfg, history, p2, host, deepThinking = false,
        onStatus = { println("  [status] $it") },
        onStreamText = { r2Chunks++ }
    ).getOrThrow()
    println("  time=${System.currentTimeMillis() - t2}ms chunks=$r2Chunks rounds=${r2.rounds} tok=${r2.totalTokens}")
    println("  filmIndex=${curSettings.filmIndex} (expected locked=5), hl=${curSettings.adjustments.highlights}, sh=${curSettings.adjustments.shadows}, fade=${curSettings.adjustments.fade}")
    println("  tools=${r2.toolLogs.map { "${it.toolName}(${it.summary})" }}")
    println("  reply=${r2.replyText.take(220)}")
    check(curSettings.filmIndex == 5) { "Locked FILM domain was overwritten! got ${curSettings.filmIndex}" }
    ImageIO.write(render(curSettings).toAwt(), "png", File(outDir, "01_act_locked.png"))
    history += DarkroomChatMessage(role = "user", text = p2)
    history += DarkroomChatMessage(role = "assistant", text = r2.replyText, toolLogs = r2.toolLogs)

    // Round 3: Deep Thinking (deepseek-v4-pro streaming + reasoningContent!)
    println("\n=== ROUND 3: DEEP THINKING (deepseek-v4-pro + reasoningContent) ===")
    curLocks = emptySet()
    var r3Chunks = 0
    var r3ReasonChunks = 0
    val t3 = System.currentTimeMillis()
    val p3 = "用深度思考结合我刚才记下的项目基调，给这张峡湾照片做一句进阶蓝色 HSL 微调建议并弹 6色HSL 和 分屏对比 控件让我自己摸。"
    val r3Res = DarkroomChatAgent.runAgentTurn(
        cfg, history, p3, host, deepThinking = true,
        onStatus = { println("  [status] $it") },
        onStreamText = { r3Chunks++ },
        onStreamReasoning = { r3ReasonChunks++ }
    )
    if (r3Res.isSuccess) {
        val r3 = r3Res.getOrThrow()
        println("  time=${System.currentTimeMillis() - t3}ms textChunks=$r3Chunks reasonChunks=$r3ReasonChunks reasonLen=${r3.reasoningText?.length ?: 0} rounds=${r3.rounds} tok=${r3.totalTokens}")
        println("  widgets=${r3.widgets} tools=${r3.toolLogs.map { it.toolName }}")
        println("  reasonPreview=${r3.reasoningText?.take(140)}")
        println("  reply=${r3.replyText.take(220)}")
        history += DarkroomChatMessage(role = "user", text = p3)
        history += DarkroomChatMessage(role = "assistant", text = r3.replyText, toolLogs = r3.toolLogs, widgets = r3.widgets, reasoningText = r3.reasoningText)
    } else {
        println("  [WARN] deepThinking call failed: ${r3Res.exceptionOrNull()?.message}")
        throw r3Res.exceptionOrNull()!!
    }

    // Round 4: start_background_scan tool
    println("\n=== ROUND 4: start_background_scan ===")
    val p4 = "顺便帮我启动一个后台扫描任务，去把这组照片体检一遍。"
    val r4 = DarkroomChatAgent.runAgentTurn(
        cfg, history, p4, host, deepThinking = false,
        onStatus = { println("  [status] $it") }
    ).getOrThrow()
    println("  bgJobStarted=$bgJobStarted tools=${r4.toolLogs.map { "${it.toolName}:${it.ok}" }}")
    println("  reply=${r4.replyText.take(180)}")

    NativeFilmEngine.releaseHandle(handle)
    store.deleteSession(sess.id)
    println("\nALL V2.2 LIVE API TESTS COMPLETED!")
}
