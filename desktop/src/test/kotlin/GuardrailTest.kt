import com.google.gson.JsonParser
import com.lx3.mfilm.ai.*
import com.lx3.mfilm.export.FrameRenderer
import com.lx3.mfilm.model.*
import com.lx3.mfilm.nativebridge.NativeFilmEngine
import com.lx3.mfilm.nativebridge.YuNetFaceDetector
import com.lx3.mfilm.platform.Bitmap
import com.lx3.mfilm.platform.Context
import com.lx3.mfilm.platform.protectSecret
import com.lx3.mfilm.platform.unprotectSecret
import com.lx3.mfilm.settings.LanRelayClient
import com.lx3.mfilm.settings.RecipeStore
import com.lx3.mfilm.studio.LanRelayReceivedFile
import com.lx3.mfilm.studio.LanRelayServer
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URI
import java.util.Base64
import java.util.zip.DeflaterOutputStream
import javax.imageio.ImageIO

fun main() {
    val ctx = Context()
    val libraw = File(com.lx3.mfilm.platform.home, "native/libraw.dll")
    if (libraw.isFile) runCatching { System.load(libraw.absolutePath) }
    NativeFilmEngine.ensureInitialized(ctx)

    // 1. AI portrait warp hard guardrail & finite clamping
    val warpArgs = JsonParser.parseString(
        """{"slim":0.95,"jawTrim":0.8,"waist":0.9,"smooth":0.99,"filmKey":"nonexistent_film"}"""
    ).asJsonObject
    val (patched, notes) = DarkroomChatAgent.patchSettingsFromJson(DevelopSettings(), warpArgs, BuiltinFilmStocks)
    check(patched.adjustments.slim == 0f) { "AI must not set slim" }
    check(patched.adjustments.jawTrim == 0f) { "AI must not set jawTrim" }
    check(patched.adjustments.waist == 0f) { "AI must not set waist" }
    check(patched.adjustments.smooth <= 0.351f) { "AI smooth must be capped at 0.35, got ${patched.adjustments.smooth}" }
    check(notes.any { it.contains("未识别胶片") }) { "Unrecognized enum must be reported" }
    println("[PASS 1] AI portrait warp hard guardrail + unrecognized enum warning")

    // 2. HTTPS enforcement for AI Base URL
    val httpBlocked = runCatching {
        kotlinx.coroutines.runBlocking {
            DarkroomChatAgent.completeText(
                AiConfig(baseUrl = "http://example.com/v1", model = "deepseek-flash", apiKey = "sk-dummy-test-value-not-real"),
                systemPrompt = null, userText = "hi"
            )
        }
    }
    check(httpBlocked.isFailure) { "Non-loopback HTTP AI baseUrl must be rejected" }
    println("[PASS 2] AI non-loopback HTTP rejected")

    // 3. customPngPath arbitrary file read / UNC SMB blocking
    check(FrameRenderer.safeCustomPngFile(ctx, """\\127.0.0.1\share\evil.png""") == null) { "UNC path must be blocked" }
    check(FrameRenderer.safeCustomPngFile(ctx, """C:\Windows\System32\calc.png""") == null) { "Outside diy_frames must be blocked" }
    val sanitized = RecipeStore.sanitizeImportedSettings(
        DevelopSettings(
            exposureEv = Float.NaN,
            warmth = Float.POSITIVE_INFINITY,
            diyFrame = DiyFrameConfig(customPngPath = """\\attacker\share\x.png""")
        )
    )
    check(sanitized.exposureEv.isFinite() && sanitized.warmth.isFinite()) { "Non-finite floats must be sanitized" }
    check(sanitized.diyFrame.customPngPath == null) { "Imported customPngPath must be cleared" }
    println("[PASS 3] customPngPath UNC/outside blocking + NaN sanitization")

    // 4. RecipeStore zlib decompression bomb guard
    val bombBytes = ByteArray(128 * 1024) { 'A'.code.toByte() }
    val compressed = ByteArrayOutputStream().use { baos ->
        DeflaterOutputStream(baos).use { it.write(bombBytes) }
        baos.toByteArray()
    }
    val bombCode = "CCDFILM2:" + Base64.getUrlEncoder().withoutPadding().encodeToString(compressed)
    val store = RecipeStore(ctx)
    val bombRes = store.importFromText(bombCode)
    check(bombRes.isFailure) { "zlib bomb exceeding 64KB must fail" }
    println("[PASS 4] RecipeStore zlib bomb rejected (${bombRes.exceptionOrNull()?.message})")

    // 5. LanRelayClient SSRF / private host check + #pin fragment parsing
    check(LanRelayClient.parseEndpoint("http://169.254.169.254:80/?pin=123456") == null) { "Cloud metadata IP must be blocked" }
    check(LanRelayClient.parseEndpoint("http://example.com:19532/?pin=123456") == null) { "Public domain must be blocked" }
    val parsedLan = LanRelayClient.parseEndpoint("http://192.168.1.50:19532/#pin=654321")
    check(parsedLan != null && parsedLan.pin == "654321") { "Fragment #pin= must parse cleanly" }
    println("[PASS 5] LanRelayClient SSRF guard + fragment PIN parse")

    // 6. LanRelayServer hardening (header PIN, no dir leak, ext whitelist, rate limit lockout, settings sanitize)
    var lastRec: LanRelayReceivedFile? = null
    val srv = LanRelayServer { lastRec = it }
    try {
        val shareUrl = srv.start().getOrThrow()
        val ep = LanRelayClient.parseEndpoint(shareUrl)!!
        val pingConn = (URI.create("${ep.baseUrl}/ping").toURL().openConnection() as HttpURLConnection).apply {
            setRequestProperty("X-CCD-Pin", ep.pin)
        }
        val pingBody = pingConn.inputStream.bufferedReader().use { it.readText() }
        check(pingConn.responseCode == 200 && !pingBody.contains("dir")) { "ping must succeed without leaking host dir" }

        // Bad extension rejected
        val badExt = (URI.create("${ep.baseUrl}/upload?name=malware.exe").toURL().openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"; doOutput = true
            setRequestProperty("X-CCD-Pin", ep.pin)
        }
        badExt.outputStream.use { it.write(ByteArray(16)) }
        check(badExt.responseCode == 400) { "exe upload must return 400, got ${badExt.responseCode}" }

        // Reserved Windows filename rejected
        val badName = (URI.create("${ep.baseUrl}/upload?name=CON.jpg").toURL().openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"; doOutput = true
            setRequestProperty("X-CCD-Pin", ep.pin)
        }
        badName.outputStream.use { it.write(ByteArray(16)) }
        check(badName.responseCode == 400) { "CON.jpg must return 400, got ${badName.responseCode}" }

        // Valid upload with injected customPngPath gets cleared
        val evilSettingsJson = """{"filmIndex":0,"diyFrame":{"customPngPath":"\\\\attacker\\x.png"},"exposureEv":0.5}"""
        val evilB64 = Base64.getEncoder().encodeToString(evilSettingsJson.toByteArray())
        val goodConn = (URI.create("${ep.baseUrl}/upload?name=test.jpg&rating=3").toURL().openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"; doOutput = true
            setRequestProperty("X-CCD-Pin", ep.pin)
            setRequestProperty("X-CCD-Settings", evilB64)
        }
        goodConn.outputStream.use { it.write(ByteArray(64) { 1 }) }
        check(goodConn.responseCode == 200) { "Valid upload failed: ${goodConn.responseCode}" }
        check(lastRec?.settings?.diyFrame?.customPngPath == null) { "Server must strip customPngPath from X-CCD-Settings" }

        // Rate limit lockout after 5 wrong PIN attempts
        var lastCode = 0
        repeat(5) {
            val badPin = (URI.create("${ep.baseUrl}/ping").toURL().openConnection() as HttpURLConnection).apply {
                setRequestProperty("X-CCD-Pin", "000000")
            }
            lastCode = badPin.responseCode
            badPin.disconnect()
        }
        check(lastCode == 429) { "5 wrong PINs must trigger 429 lockout, got $lastCode" }
        println("[PASS 6] LanRelayServer hardened (no dir leak, ext/reserved check, settings sanitize, 429 lockout)")
    } finally {
        srv.stop()
    }

    // 7. DarkroomChatStore: path traversal block, preserve roots after >40 commits, per-photo head, look snapshot cleanup
    val cs = DarkroomChatStore(ctx)
    check(cs.loadSession("../../etc/passwd") == null) { "Traversal id must return null" }
    val s = cs.createSession("guard_test", "GuardTest")
    val lookSnap = cs.saveSnapshot("look_orphan_test", Bitmap(16, 16))!!
    check(File(lookSnap).isFile)
    cs.appendMessage(
        s.id,
        DarkroomChatMessage(
            role = "assistant", text = "looks",
            lookProposals = listOf(LookProposal("A", "Warm", "", DevelopSettings(), lookSnap))
        )
    )
    cs.ensureOriginalCommit(s.id, "photoA", null)
    cs.ensureOriginalCommit(s.id, "photoB", null)
    repeat(44) { i ->
        cs.addSingleCommit(s.id, if (i % 2 == 0) "photoA" else "photoB", "step$i", DevelopSettings(exposureEv = i * 0.01f), emptyList(), null)
    }
    val reloaded = cs.loadSession(s.id)!!
    check(reloaded.safeCommits.any { it.isOriginal && it.photoKey == "photoA" }) { "Original root photoA must survive pruning" }
    check(reloaded.safeCommits.any { it.isOriginal && it.photoKey == "photoB" }) { "Original root photoB must survive pruning" }
    check(reloaded.safeHeadByPhoto["photoA"] != reloaded.safeHeadByPhoto["photoB"]) { "Per-photo heads must stay isolated" }
    cs.deleteSession(s.id)
    check(!File(lookSnap).exists()) { "deleteSession must clean up lookProposal snapshots" }
    println("[PASS 7] DarkroomChatStore traversal guard, root preservation, per-photo heads, look snapshot cleanup")

    // 8. BurstPicker & PhotoAnalyzer invalid-metrics safety + CameraRescueProfiles SD1 fix
    val p1 = CameraPhotoItem("1", "A", "DCIM", PhotoSourceType.LOCAL_URI, sizeBytes = 0L, lastModified = 0L)
    val p2 = CameraPhotoItem("2", "B", "DCIM", PhotoSourceType.LOCAL_URI, sizeBytes = 0L, lastModified = 0L)
    val blackM = mapOf(
        "local:A" to PhotoMetrics("local:A", "A", 0L, 0.0, false, 0.0, 1.0, 0.0, 0.0, -1L, metricsValid = true),
        "local:B" to PhotoMetrics("local:B", "B", 0L, 0.0, false, 0.0, 1.0, 0.0, 0.0, -1L, metricsValid = true)
    )
    check(BurstPicker.pickBest(listOf(p1, p2), blackM, emptyMap()).groups.isEmpty()) { "Flat black/no-ts frames must not cluster" }
    val invalidM = mapOf(
        com.lx3.mfilm.settings.photoCatalogKey(p1) to PhotoMetrics("k", "A", 0L, 0.0, false, 0.0, 0.0, 0.5, 0.0, 0L, metricsValid = false)
    )
    val bp = PhotoAnalyzer.buildBatchPlanPreview(listOf(p1), invalidM, emptyMap(), AiBatchPlan("t", markBlurryExcluded = true), emptyList())
    check(bp.blurryKeys.isEmpty()) { "Invalid OpenCV metrics must never mark photos blurry" }
    check(CameraRescueProfiles.match("Sigma SD1 Merrill").id == "generic_ccd") { "Sigma SD1 must not match Canon G/IXUS" }
    println("[PASS 8] BurstPicker flat/no-ts, PhotoAnalyzer invalid-metrics, Sigma SD1 rescue check")

    // 9. Native C++ NaN/Inf render safety & in-memory .cube parser (reject NaN cube + parse valid cube)
    val nanCube = "LUT_3D_SIZE 2\n" + "nan 0.0 0.0\n" + "0 0 0\n".repeat(7)
    check(NativeFilmEngine.loadCustomCube(nanCube.toByteArray()).isFailure) { "NaN .cube must be rejected" }
    val identityCube = """
        TITLE "Identity2"
        LUT_3D_SIZE 2
        0 0 0
        1 0 0
        0 1 0
        1 1 0
        0 0 1
        1 0 1
        0 1 1
        1 1 1
    """.trimIndent()
    check(NativeFilmEngine.loadCustomCube(identityCube.toByteArray()).isSuccess) { "In-memory valid .cube must succeed" }
    val testBmp = Bitmap(32, 32)
    val h = NativeFilmEngine.loadBitmapToHandle(testBmp)
    check(h != 0L)
    val outBmp = Bitmap(32, 32)
    val nanSettings = DevelopSettings(
        filmIndex = -1,
        exposureEv = Float.NaN,
        warmth = Float.NEGATIVE_INFINITY,
        grainScale = Float.NaN,
        lightLeakStyle = LightLeakStyle.WARM_EDGE,
        lightLeakStrength = Float.NaN,
        adjustments = PhotoAdjustments(
            hsl = HslAdjustments(orange = HslChannel(hue = -50f, sat = Float.NaN, lum = 5f))
        )
    )
    check(NativeFilmEngine.render(h, nanSettings, false, outBmp)) { "C++ NaN/extreme HSL render must not fail" }
    NativeFilmEngine.releaseHandle(h)
    println("[PASS 9] Native C++ in-memory .cube + NaN/extreme HSL safety")

    // 10. Real YuNet faceCount wired into PhotoMetrics + Desktop secret pass-through contract
    val yunetFile = File(ctx.cacheDir, YuNetFaceDetector.MODEL_ASSET_NAME)
    if (!yunetFile.isFile || yunetFile.length() < 10_000L) {
        ctx.assets.open(YuNetFaceDetector.MODEL_ASSET_NAME).use { inp -> yunetFile.outputStream().use { inp.copyTo(it) } }
    }
    val bridgeBmp = Bitmap.from(ImageIO.read(File("""D:\LX3-MFilm\android-app\docs\assets\v2\bridge_orig.jpg""")))
    val bridgeDets = YuNetFaceDetector.detect(yunetFile.absolutePath, bridgeBmp, maxDim = 640)
    val bridgeMetrics = PhotoAnalyzer.analyzeBitmap(
        "bridge", "DSC_0001.JPG", 0L, bridgeBmp,
        face = bridgeDets.firstOrNull()?.toFallbackFaceRegion(bridgeBmp.width, bridgeBmp.height),
        detectedFaceCount = bridgeDets.size
    )
    check(bridgeMetrics.metricsValid && bridgeDets.isNotEmpty() && bridgeMetrics.faceCount == bridgeDets.size) {
        "Bridge portrait must flow real YuNet faceCount into PhotoMetrics, got dets=${bridgeDets.size}, metrics=${bridgeMetrics.faceCount}"
    }
    val fjordBmp = Bitmap.from(ImageIO.read(File("""D:\LX3-MFilm\android-app\docs\assets\v2\fjord_orig.jpg""")))
    val fjordDets = YuNetFaceDetector.detect(yunetFile.absolutePath, fjordBmp, maxDim = 640)
    val fjordMetrics = PhotoAnalyzer.analyzeBitmap(
        "fjord", "DSC_0002.JPG", 0L, fjordBmp,
        face = fjordDets.firstOrNull()?.toFallbackFaceRegion(fjordBmp.width, fjordBmp.height),
        detectedFaceCount = fjordDets.size
    )
    check(fjordMetrics.metricsValid && fjordMetrics.faceCount == 0) {
        "Pure landscape fjord scene should report 0 faces, got ${fjordMetrics.faceCount}"
    }
    val dummySecret = "desktop-secret-roundtrip-check"
    check(unprotectSecret(protectSecret(dummySecret)) == dummySecret) { "Desktop secret pass-through round-trip failed" }
    println("[PASS 10] YuNet faceCount -> PhotoMetrics (bridge=${bridgeMetrics.faceCount}, fjord=${fjordMetrics.faceCount}) + secret pass-through")

    println("\nALL 10 GUARDRAIL TESTS PASSED!")
}
