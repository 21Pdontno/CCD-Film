import com.lx3.mfilm.ai.*
import com.lx3.mfilm.export.FrameRenderer
import com.lx3.mfilm.model.*
import com.lx3.mfilm.nativebridge.NativeFilmEngine
import com.lx3.mfilm.nativebridge.PhotoEditor
import com.lx3.mfilm.nativebridge.YuNetFaceDetector
import com.lx3.mfilm.platform.Bitmap
import com.lx3.mfilm.platform.Context
import com.lx3.mfilm.platform.isSecretEncrypted
import com.lx3.mfilm.platform.protectSecret
import com.lx3.mfilm.platform.unprotectSecret
import com.lx3.mfilm.settings.DarkroomJson
import com.lx3.mfilm.settings.DevelopParameterRegistry
import com.lx3.mfilm.settings.LanRelayClient
import com.lx3.mfilm.settings.RecipeStore
import com.lx3.mfilm.settings.optInt
import com.lx3.mfilm.settings.optStr
import com.lx3.mfilm.studio.LanRelayReceivedFile
import com.lx3.mfilm.studio.LanRelayServer
import kotlinx.serialization.json.jsonObject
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
    val warpArgs = DarkroomJson.parseToJsonElement(
        """{"slim":0.95,"jawTrim":0.8,"waist":0.9,"smooth":0.99,"filmKey":"nonexistent_film"}"""
    ).jsonObject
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

    // 11. DarkroomToolCore dynamic counts, lock enforcement, full HSL diff/strip, ProjectMemory & Discuss/Act persistence
    check(DarkroomToolCore.ccdCount == 11 && DarkroomToolCore.filmCount == 32) {
        "Catalog counts drifted: film=${DarkroomToolCore.filmCount}, ccd=${DarkroomToolCore.ccdCount}"
    }
    val lockBase = DevelopSettings(filmIndex = 0, exposureEv = 0.2f)
    val lockCandidate = DevelopSettings(
        filmIndex = 9,
        exposureEv = -1.5f,
        warmth = 0.4f,
        adjustments = PhotoAdjustments(
            whites = -0.25f,
            fade = 0.2f,
            hsl = HslAdjustments(blue = HslChannel(hue = 0.1f, sat = -0.3f, lum = -0.1f))
        )
    )
    val (lockedOut, blockedLabels) = DarkroomToolCore.applyWithLocks(
        lockBase, lockCandidate, setOf(DarkroomLockDomain.FILM.id, DarkroomLockDomain.EXPOSURE.id)
    )
    check(lockedOut.filmIndex == 0 && lockedOut.exposureEv == 0.2f && lockedOut.warmth == 0.4f) {
        "Lock enforcement failed: film=${lockedOut.filmIndex}, ev=${lockedOut.exposureEv}, warmth=${lockedOut.warmth}"
    }
    check(blockedLabels.contains("胶卷") && blockedLabels.contains("曝光")) { "Blocked labels missing: $blockedLabels" }
    val richDiff = DarkroomVersionUtils.computeDiffChips(lockBase, lockedOut, BuiltinFilmStocks)
    check(richDiff.any { it.key == "whites" } && richDiff.any { it.key == "fade" } && richDiff.any { it.key == "hsl_BLUE_sat" }) {
        "Full diff chip coverage missing keys: ${richDiff.map { it.key }}"
    }
    val (tweakedBlue, _) = DarkroomVersionUtils.applyParamTweak(lockedOut, "hsl_BLUE_sat", 0.55f)
    check(kotlin.math.abs(tweakedBlue.adjustments.safeHsl.blue.sat - 0.55f) < 1e-3f)
    val (strippedBlue, _) = DarkroomVersionUtils.stripParam(tweakedBlue, "hsl_BLUE_sat")
    check(kotlin.math.abs(strippedBlue.adjustments.safeHsl.blue.sat) < 1e-3f)
    val memSess = cs.createSession("mem_test", "MemoryTest")
    cs.updateProjectMemory(memSess.id) { ProjectMemoryBrief(theme = "京都阴天", dislikes = listOf("不要太黄"), rollingSummary = "测试摘要") }
    cs.toggleLockedDomain(memSess.id, DarkroomLockDomain.FILM.id)
    cs.setAgentMode(memSess.id, AgentMode.DISCUSS)
    cs.setDeepThinking(memSess.id, true)
    cs.addSingleCommit(memSess.id, "p1", "人手微调", lockBase, emptyList(), null, author = "HUMAN")
    val memReloaded = cs.loadSession(memSess.id)!!
    check(memReloaded.safeMemory.theme == "京都阴天" && DarkroomLockDomain.FILM.id in memReloaded.safeLockedDomains &&
        memReloaded.safeAgentMode == AgentMode.DISCUSS && memReloaded.deepThinking &&
        memReloaded.safeCommits.last().safeAuthor == "HUMAN") {
        "Session memory/locks/mode/thinking/author persistence failed"
    }
    cs.deleteSession(memSess.id)
    println("[PASS 11] DarkroomToolCore (32/11), lock enforcement, full HSL diff/strip, memory/Discuss/HUMAN commit persistence")

    // 12. Real OpenCV 32-bin histogram + LiveCanvasBridge loopback auth & cleanup
    val hist = PhotoAnalyzer.computeHistogram(fjordBmp)
    check(hist.valid && hist.lumaBins.size == 32 && hist.lumaBins.sum() > 0) { "Real OpenCV histogram failed" }
    val bridgeVm = com.lx3.mfilm.ui.MainViewModel(ctx, autoConnect = false)
    val liveBridge = com.lx3.mfilm.studio.LiveCanvasBridge(bridgeVm)
    val bridgeMetaFile = File(ctx.filesDir, "live_bridge.json")
    try {
        liveBridge.start()
        check(bridgeMetaFile.isFile) { "live_bridge.json must be created on start()" }
        val meta = DarkroomJson.parseToJsonElement(bridgeMetaFile.readText(Charsets.UTF_8)).jsonObject
        val port = meta.optInt("port") ?: error("missing port")
        val token = meta.optStr("token") ?: error("missing token")
        val unauthConn = (URI.create("http://127.0.0.1:$port/state").toURL().openConnection() as HttpURLConnection)
        check(unauthConn.responseCode == 401) { "LiveCanvasBridge must reject missing token with 401, got ${unauthConn.responseCode}" }
        unauthConn.disconnect()
        val authConn = (URI.create("http://127.0.0.1:$port/state").toURL().openConnection() as HttpURLConnection).apply {
            setRequestProperty("Authorization", "Bearer $token")
        }
        val stateBody = authConn.inputStream.bufferedReader().use { it.readText() }
        check(authConn.responseCode == 200 && stateBody.contains("catalogSummary")) { "Authenticated /state failed" }
        authConn.disconnect()
    } finally {
        liveBridge.stop()
        bridgeVm.onCleared()
    }
    check(!bridgeMetaFile.exists()) { "live_bridge.json must be removed on stop()" }
    println("[PASS 12] OpenCV 32-bin histogram + LiveCanvasBridge 401/auth/cleanup")

    // 13. Phase 1+2 regressions: DPAPI encryption, SQLDelight atomic saveOrOverwrite, NaN sanitization & compaction cursor
    val sampleSecret = "dpapi-roundtrip-check-value-2026"
    val encSecret = protectSecret(sampleSecret)
    check(isSecretEncrypted(encSecret) && encSecret != sampleSecret) { "Desktop DPAPI must encrypt secrets" }
    check(unprotectSecret(encSecret) == sampleSecret) { "Desktop DPAPI roundtrip mismatch" }

    val rStore = RecipeStore(ctx)
    val rName = "__guardrail_atomic_${System.currentTimeMillis()}"
    val r1 = rStore.saveOrOverwrite(rName, DevelopSettings(exposureEv = 0.4f), null, "Portra 400")
    val r2 = rStore.saveOrOverwrite(rName, DevelopSettings(exposureEv = 0.8f), null, "Portra 400")
    check(r1.id == r2.id && kotlin.math.abs(r2.settings.exposureEv - 0.8f) < 0.01f) { "Atomic saveOrOverwrite must preserve ID" }
    rStore.delete(r2.id)

    val nanSanitized = DevelopParameterRegistry.sanitize(
        DevelopSettings(exposureEv = Float.NaN, grainScale = Float.POSITIVE_INFINITY, pushStops = -99f)
    )
    check(nanSanitized.exposureEv == 0f && nanSanitized.grainScale == 1f && nanSanitized.pushStops == -2f) {
        "DevelopParameterRegistry.sanitize failed on NaN/Inf: $nanSanitized"
    }

    val compStore = DarkroomChatStore(ctx)
    val compSess = compStore.createSession("comp_test_${System.currentTimeMillis()}", "压缩防死循环测试")
    try {
        repeat(85) { i ->
            compStore.appendMessage(compSess.id, DarkroomChatMessage(role = if (i % 2 == 0) "user" else "assistant", text = "msg $i"))
        }
        val loaded85 = compStore.loadSession(compSess.id)!!
        check(loaded85.safeMessages.size == 80 && loaded85.safeMessages.last().seq >= 85L) { "Expected 80 retained / seq>=85, got size=${loaded85.safeMessages.size}, seq=${loaded85.safeMessages.lastOrNull()?.seq}" }
        val cutoffSeq = loaded85.safeMessages.dropLast(12).last().seq
        compStore.applyCompaction(compSess.id, "历史摘要", cutoffSeq, 68)
        val afterComp = compStore.loadSession(compSess.id)!!
        val uncompactedAfter = afterComp.safeMessages.dropLast(12).count { it.seq > afterComp.safeMemory.compactedUpToSeq }
        check(uncompactedAfter == 0) { "Compaction cursor must prevent infinite re-compaction, got $uncompactedAfter" }
    } finally {
        compStore.deleteSession(compSess.id)
    }
    println("[PASS 13] Desktop DPAPI + SQLDelight atomic upsert + NaN sanitize + compaction cursor")

    // 14. Phase 3 regressions: Option B GPUPixel curveWarp (21-pt), 1D+3D .cube shaper, MotionPhotoCodec xmpcore preservation
    val portraitFile = File("""D:\LX3-MFilm\scratch\pexels_samples\01_portrait.jpg""")
    val portraitBmp = Bitmap.from(ImageIO.read(portraitFile))
    val pDets = YuNetFaceDetector.detect(yunetFile.absolutePath, portraitBmp, maxDim = 1024)
    check(pDets.isNotEmpty()) { "Portrait YuNet detection must find face" }
    val pFace = pDets.first().toFallbackFaceRegion(portraitBmp.width, portraitBmp.height)
    check(pFace.contour.size == 42) { "Expected 21-point (42-float) contour layout, got ${pFace.contour.size}" }
    val pHandle = NativeFilmEngine.loadBitmapToHandle(portraitBmp)
    check(pHandle != 0L) { "Failed to load portrait handle" }
    try {
        val baseOut = PhotoEditor.renderSource(pHandle, PhotoAdjustments(), pFace, original = false) { h, bmp ->
            NativeFilmEngine.render(h, DevelopSettings(), false, bmp)
        }!!
        val slimOut = PhotoEditor.renderSource(
            pHandle,
            PhotoAdjustments(slim = 0.70f, jawTrim = 0.45f, chromaNoise = 0.25f, smooth = 0.20f),
            pFace,
            original = false
        ) { h, bmp ->
            NativeFilmEngine.render(h, DevelopSettings(), false, bmp)
        }!!
        val bBuf = baseOut.pixels.duplicate().apply { rewind() }
        val sBuf = slimOut.pixels.duplicate().apply { rewind() }
        var diffPixels = 0
        val totalPx = baseOut.width * baseOut.height
        for (i in 0 until totalPx) {
            val dr = kotlin.math.abs((bBuf.get().toInt() and 0xFF) - (sBuf.get().toInt() and 0xFF))
            val dg = kotlin.math.abs((bBuf.get().toInt() and 0xFF) - (sBuf.get().toInt() and 0xFF))
            val db = kotlin.math.abs((bBuf.get().toInt() and 0xFF) - (sBuf.get().toInt() and 0xFF))
            bBuf.get(); sBuf.get()
            if (dr + dg + db > 12) diffPixels++
        }
        check(diffPixels > 500) { "Option B slimming + OpenCV spatial pass must noticeably transform portrait (diffPixels=$diffPixels)" }
    } finally {
        NativeFilmEngine.releaseHandle(pHandle)
    }

    // 1D shaper + 3D .cube LUT test (Resolve header declares LUT_1D_SIZE & LUT_3D_SIZE before data rows)
    val shaperCube = buildString {
        appendLine("TITLE \"Phase3 Shaper Test\"")
        appendLine("LUT_1D_SIZE 4")
        appendLine("LUT_3D_SIZE 2")
        appendLine("0.0 0.0 0.0")
        appendLine("0.35 0.35 0.35")
        appendLine("0.70 0.70 0.70")
        appendLine("1.0 1.0 1.0")
        for (b in 0..1) for (g in 0..1) for (r in 0..1) appendLine("$r.0 $g.0 $b.0")
    }
    val cubeRes = NativeFilmEngine.loadCustomCube(shaperCube.toByteArray(Charsets.UTF_8))
    check(cubeRes.isSuccess) { "1D+3D .cube shaper load failed: ${cubeRes.exceptionOrNull()}" }

    // MotionPhotoCodec xmpcore: verify APP0 order, existing XMP tag preservation & MP4 byte-exact roundtrip
    val coverRaw = portraitFile.readBytes()
    val fakeMp4 = File.createTempFile("mp_p3_", ".mp4")
    val muxedMv = File.createTempFile("mv_p3_", ".jpg")
    val extMp4 = File.createTempFile("ex_p3_", ".mp4")
    try {
        val mp4Payload = ByteArray(4096) { i -> (i * 31).toByte() }
        // Valid ISO-BMFF ftyp box header (size=20, 'ftyp', 'isom', minor=0, compat='isom')
        mp4Payload[0] = 0; mp4Payload[1] = 0; mp4Payload[2] = 0; mp4Payload[3] = 20
        "ftypisom\u0000\u0000\u0000\u0000isom".toByteArray(Charsets.ISO_8859_1).copyInto(mp4Payload, 4)
        fakeMp4.writeBytes(mp4Payload)
        MotionPhotoCodec.muxMotionPhoto(coverRaw, fakeMp4, 420_000L, muxedMv)
        val muxBytes = muxedMv.readBytes()
        // If source had JFIF APP0 (FF E0), verify APP0 remains immediately after SOI (FF D8)
        if (coverRaw.size > 4 && coverRaw[2] == 0xFF.toByte() && coverRaw[3] == 0xE0.toByte()) {
            check(muxBytes[2] == 0xFF.toByte() && muxBytes[3] == 0xE0.toByte()) {
                "MotionPhotoCodec must preserve JFIF APP0 right after SOI!"
            }
        }
        check(MotionPhotoCodec.isMotionPhoto(muxedMv)) { "xmpcore muxed MVIMG not detected as MotionPhoto" }
        val ext = MotionPhotoCodec.extractMotionPhoto(muxedMv, extMp4)
        check(ext != null && ext.presentationTimestampUs == 420_000L && extMp4.readBytes().contentEquals(mp4Payload)) {
            "xmpcore MotionPhoto roundtrip mismatch: ts=${ext?.presentationTimestampUs}"
        }
    } finally {
        fakeMp4.delete(); muxedMv.delete(); extMp4.delete()
    }
    println("[PASS 14] Option B GPUPixel curveWarp (21-pt) + 1D/3D .cube shaper + xmpcore MotionPhoto APP0/roundtrip")

    println("\nALL 14 GUARDRAIL TESTS PASSED!")
}
