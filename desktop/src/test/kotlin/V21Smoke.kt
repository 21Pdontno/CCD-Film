import com.lx3.mfilm.ai.AiConfig
import com.lx3.mfilm.ai.DarkroomChatAgent
import com.lx3.mfilm.ai.DarkroomChatMessage
import com.lx3.mfilm.ai.DarkroomChatStore
import com.lx3.mfilm.ai.DarkroomToolHost
import com.lx3.mfilm.ai.PhotoAnalyzer
import com.lx3.mfilm.export.ContactSheetItem
import com.lx3.mfilm.export.DarkroomPrintLab
import com.lx3.mfilm.export.FrameMetadata
import com.lx3.mfilm.export.FrameRenderer
import com.lx3.mfilm.model.*
import com.lx3.mfilm.nativebridge.NativeFilmEngine
import com.lx3.mfilm.nativebridge.YuNetFaceDetector
import com.lx3.mfilm.platform.*
import com.lx3.mfilm.settings.LanRelayClient
import com.lx3.mfilm.studio.LanRelayServer
import kotlinx.coroutines.runBlocking
import java.io.File
import javax.imageio.ImageIO

fun main() = runBlocking {
    val outDir = File("""D:\LX3-MFilm\scratch\v21_smoke""").apply { mkdirs() }
    val bridgeImg = File("""D:\LX3-MFilm\android-app\docs\assets\v2\bridge_orig.jpg""")
    val umbrellaImg = File("""D:\LX3-MFilm\android-app\docs\assets\v2\umbrella_orig.jpg""")

    // Load native libs cleanly
    val libraw = File(home, "native/libraw.dll")
    if (libraw.isFile) runCatching { System.load(libraw.absolutePath) }
    val ctx = Context()
    NativeFilmEngine.ensureInitialized(ctx)

    // 1. Test C++ 6-Band HSL + Physical Light Leak
    val srcAwt = ImageIO.read(umbrellaImg)
    val srcBmp = Bitmap.from(srcAwt)
    val h = NativeFilmEngine.loadBitmapToHandle(srcBmp)
    check(h != 0L) { "loadBitmapToHandle failed" }
    val testSettings = DevelopSettings(
        filmIndex = 0, // Portra 400
        lightLeakStyle = LightLeakStyle.WARM_EDGE,
        lightLeakStrength = 0.65f,
        adjustments = PhotoAdjustments(
            hsl = HslAdjustments(orange = HslChannel(hue = -0.15f, sat = -0.25f, lum = 0.15f))
        )
    )
    val graded = Bitmap(srcBmp.width, srcBmp.height)
    check(NativeFilmEngine.render(h, testSettings, false, graded)) { "C++ HSL+LightLeak render failed" }
    ImageIO.write(graded.toAwt(), "png", File(outDir, "01_hsl_lightleak.png"))
    NativeFilmEngine.releaseHandle(h)
    println("[PASS] 1. C++ 6-band HSL + Light Leak rendered (${graded.width}x${graded.height})")

    // 2. Test YuNetFaceDetector precision on 4-person bridge portrait
    val bridgeBmp = Bitmap.from(ImageIO.read(bridgeImg))
    val yunetTmp = File(ctx.cacheDir, YuNetFaceDetector.MODEL_ASSET_NAME)
    if (!yunetTmp.isFile) ctx.assets.open(YuNetFaceDetector.MODEL_ASSET_NAME).use { inp -> yunetTmp.outputStream().use { inp.copyTo(it) } }
    val dets = YuNetFaceDetector.detect(yunetTmp.absolutePath, bridgeBmp)
    println("[PASS] 2. YuNetFaceDetector on bridge portrait: ${dets.size} faces detected (scores=${dets.map { "%.2f".format(it.score) }})")
    check(dets.size == 4) { "Expected 4 real faces on bridge photo, got ${dets.size}" }

    // 3. Test MotionPhotoCodec mux + detect + demux round-trip with Polaroid 600 framed cover
    val framedCover = FrameRenderer.applyFrame(
        ctx, graded, FilmFrameStyle.POLAROID_600,
        FrameMetadata(filmCode = "PORTRA 400", filmName = "Kodak Portra 400", dateText = "'26 12 25")
    )
    val coverBytes = framedCover.encodePreviewJpeg(maxDim = 1200, quality = 94)
    val fakeMp4 = File(outDir, "sample_payload.mp4").apply {
        // Minimal valid ISO-BMFF ftyp header + payload bytes
        val payload = ByteArray(4096) { (it and 0xFF).toByte() }
        payload[0] = 0; payload[1] = 0; payload[2] = 0; payload[3] = 24
        payload[4] = 'f'.code.toByte(); payload[5] = 't'.code.toByte(); payload[6] = 'y'.code.toByte(); payload[7] = 'p'.code.toByte()
        payload[8] = 'i'.code.toByte(); payload[9] = 's'.code.toByte(); payload[10] = 'o'.code.toByte(); payload[11] = 'm'.code.toByte()
        writeBytes(payload)
    }
    val mvimg = File(outDir, "MVIMG_TEST.jpg")
    MotionPhotoCodec.muxMotionPhoto(coverBytes, fakeMp4, 1500_000L, mvimg)
    check(MotionPhotoCodec.isMotionPhoto(mvimg)) { "isMotionPhoto failed" }
    val extractedMp4 = File(outDir, "extracted.mp4")
    val ext = MotionPhotoCodec.extractMotionPhoto(mvimg, extractedMp4)
    check(ext != null && extractedMp4.readBytes().contentEquals(fakeMp4.readBytes())) { "MotionPhoto demux mismatch" }
    println("[PASS] 3. MotionPhotoCodec V2+V1 XMP mux/demux byte-exact round-trip (${mvimg.length()} bytes)")

    // 4. Test Polaroid Collage (Cotton Paper & Burgundy Linen)
    val items = listOf(
        ContactSheetItem(graded, "Portra 400", 4),
        ContactSheetItem(bridgeBmp, "Gold 200", 4),
        ContactSheetItem(srcBmp, "Pro 400H", 3),
        ContactSheetItem(graded, "CineStill 800T", 4)
    )
    val cotton = DarkroomPrintLab.renderPolaroidCollage(items, "TRAVEL ROLL", false, File(outDir, "04_collage_cotton.png"))
    val burgundy = DarkroomPrintLab.renderPolaroidCollage(items, "TRAVEL ROLL", true, File(outDir, "04_collage_burgundy.png"))
    check(cotton.length() > 50_000L && burgundy.length() > 50_000L)
    println("[PASS] 4. Polaroid Collage Cotton (${cotton.length() / 1024} KB) & Burgundy (${burgundy.length() / 1024} KB)")

    // 5. Test Offline Film Recommender
    val metrics = PhotoAnalyzer.analyzeBitmap("k1", "umbrella.jpg", 0L, srcBmp)
    val recs = PhotoAnalyzer.recommendFilmsLocal(metrics, hasFace = false)
    check(recs.size == 3) { "Expected 3 local film recommendations" }
    println("[PASS] 5. Offline Recommender Top 3: ${recs.joinToString(" | ") { "${it.stock.shortName}(${it.reason})" }}")

    // 6. Test LAN Relay Server + Client Loopback with PIN + Settings
    var receivedName: String? = null
    var receivedRating = 0
    val srv = LanRelayServer { rec ->
        receivedName = rec.file.name
        receivedRating = rec.rating
    }
    try {
        val url = srv.start().getOrThrow()
        val ep = LanRelayClient.parseEndpoint(url)!!
        LanRelayClient.ping(ep).getOrThrow()
        LanRelayClient.uploadPhoto(ep, mvimg, 4, "精选", testSettings).getOrThrow()
        check(receivedName != null && receivedRating == 4) { "LAN upload verification failed" }
        println("[PASS] 6. LAN Relay Server+Client loopback verified (url=$url, file=$receivedName, ★$receivedRating)")
    } finally {
        srv.stop()
    }

    // 7. Test Per-Project Chat Store Persistence
    val chatStore = DarkroomChatStore(ctx)
    val p1 = chatStore.getOrCreateForProject("test_proj_kyoto", "京都旅拍测试")
    chatStore.appendMessage(p1.id, DarkroomChatMessage(role = "user", text = "帮我调成清透日系"))
    val reloaded = chatStore.loadSession(p1.id)
    check(reloaded != null && reloaded.safeMessages.isNotEmpty())
    chatStore.deleteSession(p1.id)
    println("[PASS] 7. DarkroomChatStore per-project persistence verified")

    // 8. Optional Live DeepSeek Agent Test (when DEEPSEEK_API_KEY env var is passed!)
    val apiKey = System.getenv("DEEPSEEK_API_KEY")?.trim().orEmpty()
    if (apiKey.isNotBlank()) {
        val baseUrl = System.getenv("DEEPSEEK_BASE_URL")?.trim().orEmpty().ifBlank { "https://api.deepseek.com" }
        val model = System.getenv("DEEPSEEK_MODEL")?.trim().orEmpty().ifBlank { DarkroomChatAgent.DEFAULT_DEEPSEEK_MODEL }
        val cfg = AiConfig(baseUrl = baseUrl, model = model, apiKey = apiKey)
        println("\n=== [LIVE DEEPSEEK AGENT TEST ($model @ $baseUrl)] ===")
        val pingRes = DarkroomChatAgent.testConnectionSdk(cfg).getOrThrow()
        println("[LIVE PASS] Connectivity: $pingRes")

        var liveSettings = DevelopSettings()
        val liveHandle = NativeFilmEngine.loadBitmapToHandle(srcBmp)
        val liveHost = object : DarkroomToolHost {
            override fun getFilmStocks() = BuiltinFilmStocks
            override fun getSavedRecipeNames() = emptyList<String>()
            override fun getProjectSummary() = "测试项目：海边旅拍，当前打开 umbrella_orig.jpg"
            override fun getCurrentSettings() = liveSettings
            override fun getActivePhotoName() = "umbrella_orig.jpg"
            override suspend fun inspectActivePhoto(): String {
                val m = PhotoAnalyzer.analyzeBitmap("u", "umbrella_orig.jpg", 0L, srcBmp)
                return "文件: umbrella_orig.jpg (${srcBmp.width}x${srcBmp.height}), avgLuma=${"%.2f".format(m.avgLuma)}, warmCast=${"%+.2f".format(m.colorCastWarm)}, 人脸=0, 当前胶片=sf_portra400"
            }
            override suspend fun applyPhotoAdjustments(args: kotlinx.serialization.json.JsonObject): Pair<String, Boolean> {
                val (patched, notes) = DarkroomChatAgent.patchSettingsFromJson(liveSettings, args, BuiltinFilmStocks)
                liveSettings = patched
                return (if (notes.isEmpty()) "无改动" else notes.joinToString(" · ")) to true
            }
            override suspend fun undoOrReset(action: String, targetRef: String?) = "已重置"
            override suspend fun saveCurrentAsRecipe(name: String) = "已保存配方「$name」"
            override suspend fun runProjectBatchAction(action: String, rating: Int?, burgundyCollage: Boolean, styleArgs: kotlinx.serialization.json.JsonObject) = "已执行 $action"
        }

        val turn = DarkroomChatAgent.runAgentTurn(
            config = cfg,
            history = emptyList(),
            userPrompt = "先帮我看一下这张海边照片的状态，然后帮我换成柯达 Gold 200 胶片，稍微加一点暖橙边漏光（40%），再套上拍立得 600 边框。",
            host = liveHost,
            onStatus = { println("  [Agent Status] $it") }
        ).getOrThrow()
        println("[LIVE PASS] Tool calls executed: ${turn.toolLogs}")
        println("[LIVE PASS] Assistant reply:\n${turn.replyText}")

        val liveOut = Bitmap(srcBmp.width, srcBmp.height)
        check(NativeFilmEngine.render(liveHandle, liveSettings, false, liveOut))
        val liveFramed = if (liveSettings.frameStyle != FilmFrameStyle.NONE) {
            val stock = BuiltinFilmStocks.firstOrNull { it.index == liveSettings.filmIndex } ?: BuiltinFilmStocks.first()
            FrameRenderer.applyFrame(ctx, liveOut, liveSettings.frameStyle, FrameMetadata(filmCode = stock.codeLabel, filmName = stock.displayName, dateText = "'26 12 25"))
        } else liveOut
        ImageIO.write(liveFramed.toAwt(), "png", File(outDir, "08_live_deepseek_result.png"))
        NativeFilmEngine.releaseHandle(liveHandle)
        println("[LIVE PASS] Saved AI-edited real photo -> ${File(outDir, "08_live_deepseek_result.png").absolutePath}")
    }

    println("\nALL V2.1 SMOKE TESTS PASSED!")
}
