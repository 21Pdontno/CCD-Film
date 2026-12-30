import com.lx3.mfilm.ai.*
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
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.jsonObject
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import java.io.File
import javax.imageio.ImageIO

/**
 * Standard JUnit 5 test suite covering CCD-Film core engine, guardrails, persistence,
 * Option B portrait warping, LittleCMS2/.cube shaper, xmpcore MotionPhoto, and AI contracts.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class DarkroomJUnitSuite {
    private lateinit var ctx: Context

    @BeforeAll
    fun initNative() {
        ctx = Context()
        val libraw = File(com.lx3.mfilm.platform.home, "native/libraw.dll")
        if (libraw.isFile) runCatching { System.load(libraw.absolutePath) }
        NativeFilmEngine.ensureInitialized(ctx)
    }

    @Test
    fun aiPortraitWarpGuardrailAndEnumValidation() {
        val warpArgs = DarkroomJson.parseToJsonElement(
            """{"slim":0.95,"jawTrim":0.8,"waist":0.9,"smooth":0.99,"filmKey":"nonexistent_film"}"""
        ).jsonObject
        val (patched, notes) = DarkroomChatAgent.patchSettingsFromJson(DevelopSettings(), warpArgs, BuiltinFilmStocks)
        assertEquals(0f, patched.adjustments.slim)
        assertEquals(0f, patched.adjustments.jawTrim)
        assertEquals(0f, patched.adjustments.waist)
        assertTrue(patched.adjustments.smooth <= 0.351f)
        assertTrue(notes.any { it.contains("未识别胶片") })
    }

    @Test
    fun aiEndpointAndLanRelaySsrfGuards() {
        val httpBlocked = runCatching {
            kotlinx.coroutines.runBlocking {
                DarkroomChatAgent.completeText(
                    AiConfig(baseUrl = "http://evil.example.com/v1", model = "deepseek-flash", apiKey = "sk-dummy-test-value-not-real"),
                    systemPrompt = null, userText = "hi"
                )
            }
        }
        assertTrue(httpBlocked.isFailure, "Non-loopback HTTP AI baseUrl must be rejected")
        assertNull(LanRelayClient.parseEndpoint("http://169.254.169.254:80/?pin=123456"))
        assertNull(LanRelayClient.parseEndpoint("http://8.8.8.8:19532/#pin=123456"))
        val ok = LanRelayClient.parseEndpoint("http://192.168.1.50:19532/#pin=654321")
        assertNotNull(ok)
        assertEquals("654321", ok?.pin)
    }

    @Test
    fun dpapiSecretEncryptionAndParameterSanitization() {
        val secret = "junit-dpapi-secret-2026"
        val enc = protectSecret(secret)
        assertTrue(isSecretEncrypted(enc))
        assertNotEquals(secret, enc)
        assertEquals(secret, unprotectSecret(enc))

        val sanitized = DevelopParameterRegistry.sanitize(
            DevelopSettings(exposureEv = Float.NaN, grainScale = Float.POSITIVE_INFINITY, pushStops = -99f)
        )
        assertEquals(0f, sanitized.exposureEv)
        assertEquals(1f, sanitized.grainScale)
        assertEquals(-2f, sanitized.pushStops)
    }

    @Test
    fun sqldelightRecipeAtomicUpsertAndCompactionCursor() {
        val rStore = RecipeStore(ctx)
        val name = "__junit_atomic_${System.currentTimeMillis()}"
        val r1 = rStore.saveOrOverwrite(name, DevelopSettings(exposureEv = 0.2f), null, "Portra 400")
        val r2 = rStore.saveOrOverwrite(name, DevelopSettings(exposureEv = 0.7f), null, "Portra 400")
        try {
            assertEquals(r1.id, r2.id)
            assertEquals(0.7f, r2.settings.exposureEv, 0.01f)
        } finally {
            rStore.delete(r2.id)
        }

        val chatStore = DarkroomChatStore(ctx)
        val sess = chatStore.createSession("junit_comp_${System.currentTimeMillis()}", "JUnit Compaction")
        try {
            repeat(85) { i ->
                chatStore.appendMessage(sess.id, DarkroomChatMessage(role = if (i % 2 == 0) "user" else "assistant", text = "m$i"))
            }
            val loaded = chatStore.loadSession(sess.id)!!
            assertEquals(80, loaded.safeMessages.size)
            val cutoff = loaded.safeMessages.dropLast(12).last().seq
            chatStore.applyCompaction(sess.id, "summary", cutoff, 68)
            val after = chatStore.loadSession(sess.id)!!
            val pending = after.safeMessages.dropLast(12).count { it.seq > after.safeMemory.compactedUpToSeq }
            assertEquals(0, pending)
        } finally {
            chatStore.deleteSession(sess.id)
        }
    }

    @Test
    fun darkroomToolCoreLockDomainsAndSliderMapping() {
        assertEquals(32, DarkroomToolCore.filmCount)
        assertEquals(11, DarkroomToolCore.ccdCount)
        assertEquals(DarkroomLockDomain.COLOR, DarkroomToolCore.domainForKey("warmth"))
        assertEquals(DarkroomLockDomain.HSL, DarkroomToolCore.domainForKey("hsl_RED_sat"))
        assertEquals(DarkroomLockDomain.TONE, DarkroomToolCore.domainForKey("highlights"))
        assertEquals(DarkroomLockDomain.PHYSICS, DarkroomToolCore.domainForKey("grainScale"))
        assertEquals(DarkroomLockDomain.PORTRAIT, DarkroomToolCore.domainForKey("slim"))

        // Auto-restoring per-photo settings must NOT pollute Undo history
        val vm = com.lx3.mfilm.ui.MainViewModel(ctx, autoConnect = false)
        try {
            vm.restoreSettingsWithoutUndo(DevelopSettings(exposureEv = 0.6f, warmth = 0.25f))
            assertEquals(0.6f, vm.editorState.value.settings.exposureEv, 0.001f)
            assertFalse(vm.editorState.value.canUndo, "restoreSettingsWithoutUndo must not push to Undo stack")
        } finally {
            vm.onCleared()
        }
    }

    @Test
    fun optionBGpupixelSlimmingAndCube1d3dShaper() = runTest {
        val portraitFile = File("""D:\LX3-MFilm\scratch\pexels_samples\01_portrait.jpg""")
        assertTrue(portraitFile.isFile, "Missing test portrait fixture")
        val yunetFile = File(ctx.filesDir, "models/face_detection_yunet_2023mar.onnx").apply {
            parentFile?.mkdirs()
            if (!isFile || length() < 10_000L) {
                com.lx3.mfilm.platform.Assets.open(YuNetFaceDetector.MODEL_ASSET_NAME).use { writeBytes(it.readBytes()) }
            }
        }
        val bmp = Bitmap.from(ImageIO.read(portraitFile))
        val dets = YuNetFaceDetector.detect(yunetFile.absolutePath, bmp, maxDim = 1024)
        assertTrue(dets.isNotEmpty())
        val face = dets.first().toFallbackFaceRegion(bmp.width, bmp.height)
        assertEquals(42, face.contour.size)

        val handle = NativeFilmEngine.loadBitmapToHandle(bmp)
        assertNotEquals(0L, handle)
        try {
            val base = PhotoEditor.renderSource(handle, PhotoAdjustments(), face, original = false) { h, out ->
                NativeFilmEngine.render(h, DevelopSettings(), false, out)
            }!!
            val slim = PhotoEditor.renderSource(
                handle, PhotoAdjustments(slim = 0.65f, jawTrim = 0.40f), face, original = false
            ) { h, out ->
                NativeFilmEngine.render(h, DevelopSettings(), false, out)
            }!!
            assertEquals(base.width, slim.width)
            assertEquals(base.height, slim.height)
            val b1 = base.pixels.duplicate().apply { rewind() }
            val b2 = slim.pixels.duplicate().apply { rewind() }
            var changed = 0
            repeat(base.width * base.height) {
                val d = kotlin.math.abs((b1.get().toInt() and 0xFF) - (b2.get().toInt() and 0xFF)) +
                    kotlin.math.abs((b1.get().toInt() and 0xFF) - (b2.get().toInt() and 0xFF)) +
                    kotlin.math.abs((b1.get().toInt() and 0xFF) - (b2.get().toInt() and 0xFF))
                b1.get(); b2.get()
                if (d > 12) changed++
            }
            assertTrue(changed > 400, "Expected visible Option B warp difference, got $changed")
        } finally {
            NativeFilmEngine.releaseHandle(handle)
        }

        val shaperCube = buildString {
            appendLine("TITLE \"JUnit 1D+3D\"")
            appendLine("LUT_1D_SIZE 4")
            appendLine("LUT_3D_SIZE 2")
            appendLine("0.0 0.0 0.0")
            appendLine("0.33 0.33 0.33")
            appendLine("0.67 0.67 0.67")
            appendLine("1.0 1.0 1.0")
            for (b in 0..1) for (g in 0..1) for (r in 0..1) appendLine("$r.0 $g.0 $b.0")
        }
        assertTrue(NativeFilmEngine.loadCustomCube(shaperCube.toByteArray(Charsets.UTF_8)).isSuccess)
    }

    @Test
    fun motionPhotoXmpcoreRoundtripPreservesApp0() {
        val portraitFile = File("""D:\LX3-MFilm\scratch\pexels_samples\01_portrait.jpg""")
        val cover = portraitFile.readBytes()
        val mp4 = File.createTempFile("ju_mp4_", ".mp4")
        val mv = File.createTempFile("ju_mv_", ".jpg")
        val out = File.createTempFile("ju_ext_", ".mp4")
        try {
            val payload = ByteArray(4096) { (it * 17).toByte() }
            payload[0] = 0; payload[1] = 0; payload[2] = 0; payload[3] = 20
            "ftypisom\u0000\u0000\u0000\u0000isom".toByteArray(Charsets.ISO_8859_1).copyInto(payload, 4)
            mp4.writeBytes(payload)

            MotionPhotoCodec.muxMotionPhoto(cover, mp4, 333_000L, mv)
            assertTrue(MotionPhotoCodec.isMotionPhoto(mv))
            val ext = MotionPhotoCodec.extractMotionPhoto(mv, out)
            assertNotNull(ext)
            assertEquals(333_000L, ext!!.presentationTimestampUs)
            assertArrayEquals(payload, out.readBytes())
        } finally {
            mp4.delete(); mv.delete(); out.delete()
        }
    }
}
