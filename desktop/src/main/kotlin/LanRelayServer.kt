package com.lx3.mfilm.studio

import com.google.gson.Gson
import com.lx3.mfilm.model.DevelopSettings
import com.lx3.mfilm.platform.outputRoot
import com.lx3.mfilm.settings.RecipeStore
import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import java.io.File
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.security.SecureRandom
import java.text.SimpleDateFormat
import java.util.Base64
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

data class LanRelayReceivedFile(
    val file: File,
    val rating: Int,
    val group: String,
    val settings: DevelopSettings?
)

/**
 * Zero-dependency LAN darkroom relay server built on JDK HttpServer.
 * Generates a CSPRNG 6-digit session PIN with constant-time check and per-IP lockout,
 * binds strictly to the detected LAN IPv4 (never 0.0.0.0), enforces upload size & extension
 * whitelists, sanitizes imported DevelopSettings, and accepts RAW/JPEG uploads over Wi-Fi.
 */
class LanRelayServer(
    private val onFileReceived: (LanRelayReceivedFile) -> Unit
) {
    private val gson = Gson()
    private val fileAllocLock = Any()
    private val failedAttempts = ConcurrentHashMap<String, FailRecord>()

    @Volatile private var server: HttpServer? = null
    @Volatile private var executor: ExecutorService? = null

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
        get() = server != null

    @Synchronized
    fun start(): Result<String> = runCatching {
        if (server != null) return@runCatching shareUrl
        lanIp = detectLanIpv4() ?: "127.0.0.1"
        receiveDir.mkdirs()

        val srv = try {
            HttpServer.create(InetSocketAddress(lanIp, 19532), 0)
        } catch (_: Throwable) {
            HttpServer.create(InetSocketAddress(lanIp, 0), 0)
        }
        port = srv.address.port
        val pool = Executors.newFixedThreadPool(3) { r ->
            Thread(r, "ccd-lan-relay").apply { isDaemon = true }
        }
        executor = pool
        srv.executor = pool

        srv.createContext("/ping") { ex ->
            if (!checkPin(ex)) return@createContext
            respond(ex, 200, "application/json; charset=utf-8", """{"ok":true,"host":"CCD-Film Studio"}""")
        }

        srv.createContext("/upload") { ex ->
            if (!ex.requestMethod.equals("POST", true)) {
                respond(ex, 405, "text/plain; charset=utf-8", "Method Not Allowed")
                return@createContext
            }
            if (!checkPin(ex)) return@createContext
            var tmp: File? = null
            try {
                val contentLen = ex.requestHeaders.getFirst("Content-Length")?.toLongOrNull() ?: -1L
                if (contentLen > MAX_UPLOAD_BYTES) {
                    respond(ex, 413, "application/json; charset=utf-8", """{"ok":false,"error":"文件超过 200MB 上限"}""")
                    return@createContext
                }
                val params = parseQuery(ex.requestURI.rawQuery)
                val rawName = params["name"]?.takeIf { it.isNotBlank() } ?: "photo_${System.currentTimeMillis()}.jpg"
                val safeName = sanitizeUploadFilename(rawName)
                    ?: run {
                        respond(ex, 400, "application/json; charset=utf-8", """{"ok":false,"error":"不支持的文件名或扩展名"}""")
                        return@createContext
                    }
                val rating = (params["rating"]?.toIntOrNull() ?: 0).coerceIn(0, 4)
                val group = params["group"].orEmpty().take(30)
                val settingsHeader = ex.requestHeaders.getFirst("X-CCD-Settings")
                val parsedSettings = settingsHeader?.takeIf { it.isNotBlank() && it.length <= MAX_SETTINGS_HEADER_LEN }?.let { b64 ->
                    runCatching {
                        val json = String(Base64.getDecoder().decode(b64), StandardCharsets.UTF_8)
                        val raw = gson.fromJson(json, DevelopSettings::class.java)
                        RecipeStore.sanitizeImportedSettings(raw)
                    }.getOrNull()
                }

                receiveDir.mkdirs()
                val tmpFile = File.createTempFile("upload_", ".part", receiveDir)
                tmp = tmpFile
                var written = 0L
                val buf = ByteArray(64 * 1024)
                ex.requestBody.use { input ->
                    tmpFile.outputStream().buffered().use { out ->
                        while (true) {
                            val n = input.read(buf)
                            if (n < 0) break
                            written += n
                            if (written > MAX_UPLOAD_BYTES) {
                                respond(ex, 413, "application/json; charset=utf-8", """{"ok":false,"error":"文件超过 200MB 上限"}""")
                                return@createContext
                            }
                            out.write(buf, 0, n)
                        }
                    }
                }
                if (written <= 0L) {
                    respond(ex, 400, "application/json; charset=utf-8", """{"ok":false,"error":"空文件"}""")
                    return@createContext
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
                    Files.move(tmpFile.toPath(), candidate.toPath(), StandardCopyOption.REPLACE_EXISTING)
                    tmp = null
                    candidate
                }
                onFileReceived(LanRelayReceivedFile(dst, rating, group, parsedSettings))
                respond(ex, 200, "application/json; charset=utf-8", """{"ok":true,"file":${gson.toJson(dst.name)}}""")
            } catch (t: Throwable) {
                respond(ex, 500, "application/json; charset=utf-8", """{"ok":false,"error":${gson.toJson(t.message ?: "error")}}""")
            } finally {
                tmp?.let { runCatching { it.delete() } }
            }
        }

        // Minimal mobile browser fallback page so iPhone or any phone browser can also push photos!
        srv.createContext("/") { ex ->
            val html = """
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
                    const hp=new URLSearchParams(location.hash.replace(/^#/,'')).get('pin');
                    if(hp) return hp;
                    return new URLSearchParams(location.search).get('pin')||'';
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
            ex.responseHeaders.set("Content-Security-Policy", "default-src 'self'; script-src 'unsafe-inline'; style-src 'unsafe-inline'; connect-src 'self'; frame-ancestors 'none'")
            respond(ex, 200, "text/html; charset=utf-8", html)
        }

        srv.start()
        server = srv
        shareUrl
    }

    @Synchronized
    fun stop() {
        runCatching { server?.stop(0) }
        runCatching { executor?.shutdownNow() }
        server = null
        executor = null
    }

    private fun checkPin(ex: HttpExchange): Boolean {
        val ip = ex.remoteAddress?.address?.hostAddress ?: "unknown"
        val now = System.currentTimeMillis()
        val rec = failedAttempts[ip]
        if (rec != null && rec.lockedUntilMs > now) {
            respond(ex, 429, "application/json; charset=utf-8", """{"ok":false,"error":"尝试次数过多，请稍后再试"}""")
            return false
        }
        val headerPin = ex.requestHeaders.getFirst("X-CCD-Pin")?.trim().orEmpty()
        val candidate = headerPin.ifBlank { parseQuery(ex.requestURI.rawQuery)["pin"].orEmpty().trim() }
        val ok = MessageDigest.isEqual(
            candidate.toByteArray(StandardCharsets.UTF_8),
            pin.toByteArray(StandardCharsets.UTF_8)
        )
        if (!ok) {
            if (failedAttempts.size > 256) failedAttempts.entries.removeIf { it.value.lockedUntilMs < now }
            val nextCount = (if (rec != null && rec.lockedUntilMs <= now && rec.count >= MAX_PIN_ATTEMPTS) 0 else rec?.count ?: 0) + 1
            val lockUntil = if (nextCount >= MAX_PIN_ATTEMPTS) now + LOCKOUT_MS else 0L
            failedAttempts[ip] = FailRecord(nextCount, lockUntil)
            val status = if (lockUntil > now) 429 else 403
            respond(ex, status, "application/json; charset=utf-8", """{"ok":false,"error":"PIN 错误"}""")
            return false
        }
        failedAttempts.remove(ip)
        return true
    }

    private fun respond(ex: HttpExchange, code: Int, contentType: String, body: String) {
        val bytes = body.toByteArray(StandardCharsets.UTF_8)
        ex.responseHeaders.set("Content-Type", contentType)
        ex.responseHeaders.set("X-Content-Type-Options", "nosniff")
        ex.sendResponseHeaders(code, bytes.size.toLong())
        ex.responseBody.use { it.write(bytes) }
    }

    private fun parseQuery(raw: String?): Map<String, String> {
        if (raw.isNullOrBlank()) return emptyMap()
        return raw.split('&').mapNotNull { part ->
            val idx = part.indexOf('=')
            if (idx <= 0) null
            else runCatching {
                URLDecoder.decode(part.substring(0, idx), "UTF-8") to
                    URLDecoder.decode(part.substring(idx + 1), "UTF-8")
            }.getOrNull()
        }.toMap()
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
