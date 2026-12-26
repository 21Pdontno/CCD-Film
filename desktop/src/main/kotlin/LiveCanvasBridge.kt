package com.lx3.mfilm.studio

import com.lx3.mfilm.ai.DarkroomToolCore
import com.lx3.mfilm.ai.DarkroomWidgetType
import com.lx3.mfilm.ai.ProjectMemoryBrief
import com.lx3.mfilm.platform.dataRoot
import com.lx3.mfilm.settings.AtomicFileIo
import com.lx3.mfilm.settings.DarkroomJson
import com.lx3.mfilm.settings.optStr
import com.lx3.mfilm.ui.MainViewModel
import io.ktor.http.HttpStatusCode
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.application.ApplicationCall
import io.ktor.server.application.install
import io.ktor.server.cio.CIO
import io.ktor.server.engine.EmbeddedServer
import io.ktor.server.engine.embeddedServer
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.request.receiveText
import io.ktor.server.response.header
import io.ktor.server.response.respond
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.routing
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import java.io.File
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.swing.SwingUtilities

@Serializable
data class LiveBridgeMeta(val port: Int, val token: String, val pid: Long)

@Serializable
private data class BridgeStateDto(
    val activePhoto: String? = null,
    val cameraModel: String = "",
    val exifSummary: String = "",
    val filmKey: String? = null,
    val filmName: String? = null,
    val exposureEv: Float = 0f,
    val warmth: Float = 0f,
    val tint: Float = 0f,
    val frameStyle: String = "",
    val printPaper: String = "",
    val agentMode: String = "ACT",
    val sessionTitle: String = "",
    val commitCount: Int = 0,
    val headCommitId: String? = null,
    val lockedDomains: List<String> = emptyList(),
    val memory: ProjectMemoryBrief? = null,
    val catalogSummary: String = ""
)

@Serializable
private data class BridgeActionDto(
    val ok: Boolean,
    val message: String = "",
    val memory: ProjectMemoryBrief? = null,
    val error: String? = null
)

/**
 * Embedded Ktor CIO loopback-only IPC bridge connecting Desktop McpServer.kt to live DesktopStudio GUI.
 * Replaces hand-rolled `com.sun.net.httpserver.HttpServer` + Gson with Ktor 3.0.2 + kotlinx.serialization.
 * Strictly binds to 127.0.0.1 with a fresh 256-bit SecureRandom Bearer token. Zero delete endpoints exist.
 */
class LiveCanvasBridge(private val vm: MainViewModel) {
    private val bridgeFile = File(File(dataRoot, "settings").apply { mkdirs() }, "live_bridge.json")
    private val tokenBytes = ByteArray(32).also { SecureRandom().nextBytes(it) }
    private val token = Base64.getUrlEncoder().withoutPadding().encodeToString(tokenBytes)
    @Volatile private var engine: EmbeddedServer<*, *>? = null

    fun start() {
        if (engine != null) return
        runCatching {
            val srv = embeddedServer(CIO, host = "127.0.0.1", port = 0) {
                install(ContentNegotiation) { json(DarkroomJson) }
                routing {
                    get("/state") {
                        if (!checkBearer(call)) return@get
                        call.respond(buildState())
                    }
                    post("/adjust") {
                        if (!checkBearer(call)) return@post
                        call.respond(handleAdjust(readJsonBody(call)))
                    }
                    post("/widgets") {
                        if (!checkBearer(call)) return@post
                        call.respond(handleWidgets(readJsonBody(call)))
                    }
                    post("/memory") {
                        if (!checkBearer(call)) return@post
                        call.respond(handleMemory(readJsonBody(call)))
                    }
                    post("/checkout") {
                        if (!checkBearer(call)) return@post
                        call.respond(handleCheckout(readJsonBody(call)))
                    }
                }
            }.also { it.start(wait = false) }
            val port = runBlocking { srv.engine.resolvedConnectors().first().port }
            engine = srv
            val meta = LiveBridgeMeta(port = port, token = token, pid = ProcessHandle.current().pid())
            AtomicFileIo.writeText(bridgeFile, DarkroomJson.encodeToString(meta))
        }
    }

    fun stop() {
        runCatching { engine?.stop(200, 500) }
        engine = null
        runCatching { if (bridgeFile.isFile) bridgeFile.delete() }
    }

    private suspend fun checkBearer(call: ApplicationCall): Boolean {
        call.response.header("X-Content-Type-Options", "nosniff")
        val auth = call.request.headers["Authorization"].orEmpty().removePrefix("Bearer ").trim()
        val ok = MessageDigest.isEqual(
            auth.toByteArray(StandardCharsets.UTF_8),
            token.toByteArray(StandardCharsets.UTF_8)
        )
        if (!ok) {
            call.respond(HttpStatusCode.Unauthorized, BridgeActionDto(ok = false, error = "unauthorized"))
        }
        return ok
    }

    private suspend fun readJsonBody(call: ApplicationCall): JsonObject {
        val raw = call.receiveText()
        if (raw.isBlank()) return buildJsonObject {}
        return runCatching { DarkroomJson.parseToJsonElement(raw).jsonObject }.getOrDefault(buildJsonObject {})
    }

    private fun buildState(): BridgeStateDto {
        val st = vm.editorState.value
        val sess = vm.chatState.value.activeSession
        val film = vm.filmStocks.value.firstOrNull { it.index == st.settings.filmIndex }
        return BridgeStateDto(
            activePhoto = st.activePhoto?.baseName,
            cameraModel = st.cameraModelLabel,
            exifSummary = st.exifSummary,
            filmKey = film?.key,
            filmName = film?.displayName,
            exposureEv = st.settings.exposureEv,
            warmth = st.settings.warmth,
            tint = st.settings.tint,
            frameStyle = st.settings.frameStyle.name,
            printPaper = st.settings.printPaper.name,
            agentMode = sess?.safeAgentMode?.id ?: "ACT",
            sessionTitle = sess?.title ?: "",
            commitCount = sess?.commits?.size ?: 0,
            headCommitId = sess?.headCommitId,
            lockedDomains = sess?.lockedDomains.orEmpty().toList(),
            memory = sess?.memory,
            catalogSummary = DarkroomToolCore.catalogHeadline()
        )
    }

    private suspend fun handleAdjust(body: JsonObject): BridgeActionDto {
        val label = body.optStr("commitLabel") ?: "MCP协作调色"
        val res = vm.applyExternalLiveAdjustments(body, label)
        return BridgeActionDto(ok = res.isSuccess, message = res.getOrElse { it.message ?: "调整失败" })
    }

    private fun handleWidgets(body: JsonObject): BridgeActionDto {
        val arr = body["widgets"] as? JsonArray ?: return BridgeActionDto(ok = false, message = "缺少 widgets 数组")
        val list = arr.mapNotNull { el ->
            val raw = (el as? JsonPrimitive)?.content?.trim()?.uppercase() ?: return@mapNotNull null
            DarkroomWidgetType.entries.firstOrNull { it.name == raw }
        }.distinct()
        SwingUtilities.invokeLater { vm.pushAiWidgets(list) }
        return BridgeActionDto(ok = list.isNotEmpty(), message = "已在桌面端弹出控件：${list.joinToString("、") { it.label }}")
    }

    private fun handleMemory(body: JsonObject): BridgeActionDto {
        val sess = vm.chatState.value.activeSession ?: return BridgeActionDto(ok = false, message = "无活跃项目")
        fun strList(k: String) = (body[k] as? JsonArray)
            ?.mapNotNull { (it as? JsonPrimitive)?.content?.trim() }
            ?.filter { it.isNotEmpty() }
            ?.distinct()
        val cur = sess.memory
        val next = cur.copy(
            theme = body.optStr("theme") ?: cur.theme,
            preferredFilms = strList("preferredFilms")?.let { (cur.preferredFilms + it).distinct() } ?: cur.preferredFilms,
            dislikes = strList("dislikes")?.let { (cur.dislikes + it).distinct() } ?: cur.dislikes,
            notes = body.optStr("notes") ?: cur.notes,
            todoItems = strList("todoItems") ?: cur.todoItems
        )
        SwingUtilities.invokeLater { vm.saveChatProjectMemory(next) }
        return BridgeActionDto(ok = true, message = "已更新项目美学记忆", memory = next)
    }

    private fun handleCheckout(body: JsonObject): BridgeActionDto {
        val act = body.optStr("action")?.lowercase().orEmpty()
        SwingUtilities.invokeLater {
            when (act) {
                "revert_ai" -> vm.revertLastAiOnlyCommit()
                "undo" -> vm.revertAiLastCommit()
                "checkout" -> body.optStr("commitId")?.let { vm.checkoutAiCommit(it) }
                else -> vm.revertLastAiOnlyCommit()
            }
        }
        return BridgeActionDto(ok = true, message = "已通知桌面画布执行版本操作：$act")
    }
}
