package com.lx3.mfilm.studio

import com.lx3.mfilm.model.DevelopSettings
import com.lx3.mfilm.platform.outputRoot
import com.lx3.mfilm.settings.DarkroomJson
import com.lx3.mfilm.settings.RecipeStore
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.application.ApplicationCall
import io.ktor.server.application.install
import io.ktor.server.cio.CIO
import io.ktor.server.engine.EmbeddedServer
import io.ktor.server.engine.embeddedServer
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.plugins.ratelimit.RateLimit
import io.ktor.server.plugins.ratelimit.rateLimit
import io.ktor.server.request.receiveChannel
import io.ktor.server.response.header
import io.ktor.server.response.respond
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.routing
import io.ktor.utils.io.readAvailable
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.Serializable
import okio.FileSystem
import okio.Path.Companion.toOkioPath
import java.io.File
import java.net.Inet4Address
import java.net.NetworkInterface
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.security.SecureRandom
import java.text.SimpleDateFormat
import java.util.Base64
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlin.time.Duration.Companion.minutes

data class LanRelayReceivedFile(
    val file: File,
    val rating: Int,
    val group: String,
    val settings: DevelopSettings?
)

@Serializable
private data class RelayOkResponse(val ok: Boolean, val host: String? = null, val file: String? = null, val error: String? = null)

/**
 * Embedded Ktor CIO LAN relay server (replaces hand-rolled `com.sun.net.httpserver.HttpServer`).
 * Removes `?pin=` URL query leak (strictly accepts `X-CCD-Pin` header; mobile HTML reads `#pin=` fragment),
 * enforces Ktor RateLimit + per-IP lockout, sanitizes upload filenames/control chars, and uses Okio atomicMove.
 */
class LanRelayServer(
    private val onFileReceived: (LanRelayReceivedFile) -> Unit
) {
    private val fileAllocLock = Any()
    private val failedAttempts = ConcurrentHashMap<String, FailRecord>()
    @Volatile private var engine: EmbeddedServer<*, *>? = null

    val pin: String = String.format(Locale.US, "%06d", 100_000 + secureRandom.nextInt(900_000))
    val receiveDir: File = File(
        outputRoot,
        "LAN_Relay/${SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())}"
    )

    @Volatile var lanIp: String = "127.0.0.1"
        private set
    @Volatile var port: Int = 0
        private set

    val shareUrl: String
        get() = "http://$lanIp:$port/#pin=$pin"

    val isRunning: Boolean
        get() = engine != null

    @Synchronized
    fun start(): Result<String> = runCatching {
        if (engine != null) return@runCatching shareUrl
        lanIp = detectLanIpv4() ?: "127.0.0.1"
        receiveDir.mkdirs()

        val srv = try {
            createEngine(lanIp, 19532).also { it.start(wait = false) }
        } catch (_: Throwable) {
            createEngine(lanIp, 0).also { it.start(wait = false) }
        }
        port = runBlocking { srv.engine.resolvedConnectors().first().port }
        engine = srv
        shareUrl
    }

    private fun createEngine(bindHost: String, bindPort: Int) = embeddedServer(CIO, host = bindHost, port = bindPort) {
        install(ContentNegotiation) { json(DarkroomJson) }
        val apiLimiter = io.ktor.server.plugins.ratelimit.RateLimitName("relay-api")
        install(RateLimit) {
            register(apiLimiter) {
                rateLimiter(limit = 120, refillPeriod = 1.minutes)
            }
        }
        routing {
            get("/") {
                call.response.header(
                    "Content-Security-Policy",
                    "default-src 'self'; script-src 'unsafe-inline'; style-src 'unsafe-inline'; connect-src 'self'; frame-ancestors 'none'"
                )
                call.response.header("X-Content-Type-Options", "nosniff")
                call.respondText(MOBILE_UPLOAD_HTML, ContentType.Text.Html.withParameter("charset", "utf-8"))
            }
            rateLimit(apiLimiter) {
                get("/ping") {
                    if (!checkPin(call)) return@get
                    call.response.header("X-Content-Type-Options", "nosniff")
                    call.respond(RelayOkResponse(ok = true, host = "CCD-Film Studio"))
                }
                post("/upload") {
                    if (!checkPin(call)) return@post
                    call.response.header("X-Content-Type-Options", "nosniff")
                    handleUpload(call)
                }
            }
        }
    }

    private suspend fun handleUpload(call: ApplicationCall) {
        var tmp: File? = null
        try {
            val contentLen = call.request.headers["Content-Length"]?.toLongOrNull() ?: -1L
            if (contentLen > MAX_UPLOAD_BYTES) {
                call.respond(HttpStatusCode.PayloadTooLarge, RelayOkResponse(ok = false, error = "文件超过 200MB 上限"))
                return
            }
            val rawName = call.request.queryParameters["name"]?.takeIf { it.isNotBlank() } ?: "photo_${System.currentTimeMillis()}.jpg"
            val safeName = sanitizeUploadFilename(rawName)
                ?: run {
                    call.respond(HttpStatusCode.BadRequest, RelayOkResponse(ok = false, error = "不支持的文件名或扩展名"))
                    return
                }
            val rating = (call.request.queryParameters["rating"]?.toIntOrNull() ?: 0).coerceIn(0, 4)
            val group = call.request.queryParameters["group"].orEmpty().filter { !it.isISOControl() }.take(30)
            val parsedSettings = call.request.headers["X-CCD-Settings"]
                ?.takeIf { it.isNotBlank() && it.length <= MAX_SETTINGS_HEADER_LEN }
                ?.let { b64 ->
                    runCatching {
                        val json = String(Base64.getDecoder().decode(b64), StandardCharsets.UTF_8)
                        RecipeStore.sanitizeImportedSettings(DarkroomJson.decodeFromString<DevelopSettings>(json))
                    }.getOrNull()
                }

            receiveDir.mkdirs()
            val tmpFile = File.createTempFile("upload_", ".part", receiveDir)
            tmp = tmpFile
            var written = 0L
            val buf = ByteArray(64 * 1024)
            val channel = call.receiveChannel()
            tmpFile.outputStream().buffered().use { out ->
                while (true) {
                    val n = channel.readAvailable(buf, 0, buf.size)
                    if (n < 0) break
                    if (n == 0) continue
                    written += n
                    if (written > MAX_UPLOAD_BYTES) {
                        call.respond(HttpStatusCode.PayloadTooLarge, RelayOkResponse(ok = false, error = "文件超过 200MB 上限"))
                        return
                    }
                    out.write(buf, 0, n)
                }
            }
            if (written <= 0L) {
                call.respond(HttpStatusCode.BadRequest, RelayOkResponse(ok = false, error = "空文件"))
                return
            }
            val dst = synchronized(fileAllocLock) {
                var candidate = File(receiveDir, safeName)
                var seq = 1
                val base = safeName.substringBeforeLast('.', safeName)
                val ext = safeName.substringAfterLast('.', "")
                while (candidate.exists()) {
                    val nextName = if (ext.isNotEmpty()) "${base}_$seq.$ext" else "${base}_$seq"
                    candidate = File(receiveDir, nextName)
                    seq++
                }
                require(candidate.canonicalFile.toPath().startsWith(receiveDir.canonicalFile.toPath())) { "非法目标路径" }
                FileSystem.SYSTEM.atomicMove(tmpFile.toOkioPath(), candidate.toOkioPath())
                tmp = null
                candidate
            }
            onFileReceived(LanRelayReceivedFile(dst, rating, group, parsedSettings))
            call.respond(RelayOkResponse(ok = true, file = dst.name))
        } catch (t: Throwable) {
            call.respond(HttpStatusCode.InternalServerError, RelayOkResponse(ok = false, error = t.message ?: "error"))
        } finally {
            tmp?.let { runCatching { it.delete() } }
        }
    }

    private suspend fun checkPin(call: ApplicationCall): Boolean {
        val ip = call.request.local.remoteHost
        val now = System.currentTimeMillis()
        val rec = failedAttempts[ip]
        if (rec != null && rec.lockedUntilMs > now) {
            call.respond(HttpStatusCode.TooManyRequests, RelayOkResponse(ok = false, error = "尝试次数过多，请稍后再试"))
            return false
        }
        // Strictly header-only PIN (URL ?pin= query param removed to prevent log/history leakage).
        val headerPin = call.request.headers["X-CCD-Pin"]?.trim().orEmpty()
        val ok = MessageDigest.isEqual(
            headerPin.toByteArray(StandardCharsets.UTF_8),
            pin.toByteArray(StandardCharsets.UTF_8)
        )
        if (!ok) {
            if (failedAttempts.size > 256) failedAttempts.entries.removeIf { it.value.lockedUntilMs < now }
            val nextCount = (if (rec != null && rec.lockedUntilMs <= now && rec.count >= MAX_PIN_ATTEMPTS) 0 else rec?.count ?: 0) + 1
            val lockUntil = if (nextCount >= MAX_PIN_ATTEMPTS) now + LOCKOUT_MS else 0L
            failedAttempts[ip] = FailRecord(nextCount, lockUntil)
            val status = if (lockUntil > now) HttpStatusCode.TooManyRequests else HttpStatusCode.Forbidden
            call.respond(status, RelayOkResponse(ok = false, error = "PIN 错误"))
            return false
        }
        failedAttempts.remove(ip)
        return true
    }

    @Synchronized
    fun stop() {
        runCatching { engine?.stop(200, 500) }
        engine = null
    }

    private fun detectLanIpv4(): String? {
        val candidates = mutableListOf<String>()
        runCatching {
            val ifaces = NetworkInterface.getNetworkInterfaces()
            while (ifaces.hasMoreElements()) {
                val nif = ifaces.nextElement()
                if (!nif.isUp || nif.isLoopback || nif.isVirtual) continue
                val addrs = nif.inetAddresses
                while (addrs.hasMoreElements()) {
                    val addr = addrs.nextElement()
                    if (addr is Inet4Address && !addr.isLoopbackAddress && addr.isSiteLocalAddress) {
                        candidates.add(addr.hostAddress)
                    }
                }
            }
        }
        return candidates.firstOrNull { it.startsWith("192.168.") }
            ?: candidates.firstOrNull { it.startsWith("10.") }
            ?: candidates.firstOrNull()
    }

    private data class FailRecord(val count: Int, val lockedUntilMs: Long)

    companion object {
        private val secureRandom = SecureRandom()
        private const val MAX_UPLOAD_BYTES = 200L * 1024L * 1024L
        private const val MAX_SETTINGS_HEADER_LEN = 65_536
        private const val MAX_PIN_ATTEMPTS = 5
        private const val LOCKOUT_MS = 5L * 60L * 1000L

        private val WINDOWS_RESERVED_NAMES = setOf(
            "CON", "PRN", "AUX", "NUL",
            "COM1", "COM2", "COM3", "COM4", "COM5", "COM6", "COM7", "COM8", "COM9",
            "LPT1", "LPT2", "LPT3", "LPT4", "LPT5", "LPT6", "LPT7", "LPT8", "LPT9"
        )

        private val ALLOWED_UPLOAD_EXTS = setOf(
            "jpg", "jpeg", "png", "webp", "tif", "tiff", "bmp", "heic", "heif", "avif",
            "dng", "rw2", "rwl", "arw", "sr2", "srf", "cr2", "cr3", "crw",
            "nef", "nrw", "raf", "orf", "pef", "srw", "erf", "kdc", "dcr",
            "mos", "mrw", "raw", "3fr", "fff", "iiq", "x3f", "gpr"
        )

        private val MOBILE_UPLOAD_HTML = """
            <!DOCTYPE html><html lang="zh-CN"><head><meta charset="UTF-8"/>
            <meta name="viewport" content="width=device-width,initial-scale=1"/>
            <title>CCD-Film 局域网暗房接力</title>
            <style>
              body{margin:0;padding:24px;background:#161412;color:#f5efe4;font-family:-apple-system,sans-serif;}
              .box{max-width:440px;margin:0 auto;padding:22px;border-radius:16px;background:#221e1b;border:1px solid #3a332d;}
              h2{margin:0 0 8px;font-size:20px;} p{color:#b6aa9c;font-size:13px;line-height:1.6;}
              input[type=file]{width:100%;margin:14px 0;padding:12px;border-radius:10px;background:#161412;color:#f5efe4;border:1px dashed #d69a3c;}
              button{width:100%;height:44px;border:none;border-radius:10px;background:#d69a3c;color:#141210;font-weight:700;font-size:15px;}
              #log{margin-top:12px;font-size:12px;color:#e7c58a;white-space:pre-wrap;}
            </style></head><body><div class="box">
              <h2>CCD-Film 局域网暗房接力</h2>
              <p>同一 Wi-Fi 下直传 RAW / JPG 原片到电脑工作台，零压缩、不走云盘。</p>
              <input id="f" type="file" multiple accept="image/*,.rw2,.arw,.cr2,.cr3,.nef,.raf,.orf,.dng,.pef,.srw"/>
              <button onclick="send()">开始直传到电脑</button>
              <div id="log"></div>
            </div><script>
              function getPin(){
                return new URLSearchParams(location.hash.replace(/^#/,'')).get('pin')||'';
              }
              async function send(){
                const pin=getPin();
                const files=document.getElementById('f').files;
                const log=document.getElementById('log');
                if(!files.length){log.textContent='请先选择照片';return;}
                let ok=0;
                for(let i=0;i<files.length;i++){
                  const file=files[i];
                  log.textContent='正在传输 '+(i+1)+'/'+files.length+': '+file.name;
                  const res=await fetch('/upload?name='+encodeURIComponent(file.name),{method:'POST',headers:{'X-CCD-Pin':pin},body:file});
                  if(res.ok) ok++;
                }
                log.textContent='传输完成：成功 '+ok+'/'+files.length+' 张，已同步至电脑工作台！';
              }
            </script></body></html>
        """.trimIndent()

        internal fun sanitizeUploadFilename(rawName: String): String? {
            val cleaned = rawName.substringAfterLast('/').substringAfterLast('\\')
                .filter { it.isLetterOrDigit() || it in "._- " }
                .trim(' ', '.')
                .take(120)
            if (cleaned.isBlank() || !cleaned.contains('.')) return null
            val base = cleaned.substringBeforeLast('.').trim(' ', '.').uppercase(Locale.US)
            val ext = cleaned.substringAfterLast('.').lowercase(Locale.US)
            if (base.isBlank() || base in WINDOWS_RESERVED_NAMES) return null
            if (ext !in ALLOWED_UPLOAD_EXTS) return null
            return cleaned
        }
    }
}
