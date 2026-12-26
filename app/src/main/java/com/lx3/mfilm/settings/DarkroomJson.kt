package com.lx3.mfilm.settings

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.floatOrNull
import kotlinx.serialization.json.intOrNull
import okio.FileSystem
import okio.Path.Companion.toOkioPath
import java.io.File

/**
 * Single shared kotlinx.serialization Json configuration across Android, Desktop, AI Agent & MCP.
 * Replaces mixed Gson + org.json usage with compile-time Kotlin null-safety and backward compatibility
 * for legacy JSON payloads saved with missing/null newer fields.
 */
val DarkroomJson: Json = Json {
    ignoreUnknownKeys = true
    coerceInputValues = true
    encodeDefaults = true
    explicitNulls = false
}

val DarkroomPrettyJson: Json = Json(DarkroomJson) {
    prettyPrint = true
}

/** Safe typed accessors for dynamic kotlinx.serialization [JsonObject] tool arguments. */
fun JsonObject.optStr(key: String): String? =
    (this[key] as? JsonPrimitive)?.takeIf { it !is JsonNull }?.content?.trim()?.takeIf { it.isNotEmpty() }

fun JsonObject.optFloat(key: String): Float? =
    (this[key] as? JsonPrimitive)?.takeIf { it !is JsonNull }?.floatOrNull?.takeIf { it.isFinite() }

fun JsonObject.optDouble(key: String): Double? =
    (this[key] as? JsonPrimitive)?.takeIf { it !is JsonNull }?.doubleOrNull?.takeIf { it.isFinite() }

fun JsonObject.optInt(key: String): Int? =
    (this[key] as? JsonPrimitive)?.takeIf { it !is JsonNull }?.intOrNull

fun JsonObject.optBool(key: String): Boolean? =
    (this[key] as? JsonPrimitive)?.takeIf { it !is JsonNull }?.booleanOrNull

fun JsonElement.asFiniteFloatOrNull(): Float? =
    (this as? JsonPrimitive)?.takeIf { it !is JsonNull }?.floatOrNull?.takeIf { it.isFinite() }

/**
 * Shared atomic file writer powered by Okio `FileSystem.SYSTEM.atomicMove` (transitive via DataStore).
 * Eliminates scattered hand-rolled `Files.move` / unreliable `File.renameTo` blocks.
 */
object AtomicFileIo {
    private val fs = FileSystem.SYSTEM

    fun writeBytes(target: File, bytes: ByteArray) {
        val parent = target.parentFile ?: error("Missing parent directory for $target")
        parent.mkdirs()
        val tmp = File.createTempFile(target.nameWithoutExtension.take(24).ifBlank { "tmp" } + "_", ".tmp", parent)
        try {
            tmp.writeBytes(bytes)
            fs.atomicMove(tmp.toOkioPath(), target.toOkioPath())
        } finally {
            if (tmp.exists()) runCatching { tmp.delete() }
        }
    }

    fun writeText(target: File, text: String) = writeBytes(target, text.toByteArray(Charsets.UTF_8))

    /** Strict containment check rejecting path traversal & UNC escapes for local DIY frame PNGs. */
    fun safeCustomPngFile(filesDir: File, rawPath: String?): File? {
        if (rawPath.isNullOrBlank()) return null
        if (rawPath.startsWith("\\\\") || rawPath.startsWith("//")) return null
        val root = runCatching { File(filesDir, "diy_frames").canonicalFile.toPath() }.getOrNull() ?: return null
        val target = runCatching { File(rawPath).canonicalFile }.getOrNull() ?: return null
        if (!target.toPath().startsWith(root)) return null
        if (!target.extension.equals("png", ignoreCase = true)) return null
        return target.takeIf { it.isFile }
    }
}
