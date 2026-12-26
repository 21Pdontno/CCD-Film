package com.lx3.mfilm.nativebridge

import com.lx3.mfilm.platform.Context
import com.lx3.mfilm.settings.AtomicFileIo
import java.io.File

/**
 * Single source of truth for extracting the bundled YuNet ONNX face detector model.
 * Eliminates 4 duplicated extractions into mixed cacheDir/filesDir locations.
 */
object YuNetModelStore {
    private const val ASSET_NAME = "face_detection_yunet_2023mar.onnx"
    private const val MIN_VALID_BYTES = 10_000L

    @Volatile
    private var cachedPath: String? = null

    fun ensureModelPath(context: Context): String? {
        val current = cachedPath
        if (current != null && File(current).let { it.isFile && it.length() > MIN_VALID_BYTES }) {
            return current
        }
        return synchronized(this) {
            val again = cachedPath
            if (again != null && File(again).let { it.isFile && it.length() > MIN_VALID_BYTES }) {
                return@synchronized again
            }
            runCatching {
                val dir = File(context.filesDir, "models").apply { mkdirs() }
                val target = File(dir, ASSET_NAME)
                if (!target.isFile || target.length() < MIN_VALID_BYTES) {
                    val bytes = context.assets.open(ASSET_NAME).use { it.readBytes() }
                    require(bytes.size > MIN_VALID_BYTES) { "Invalid YuNet asset size: ${bytes.size}" }
                    AtomicFileIo.writeBytes(target, bytes)
                }
                target.absolutePath.also { cachedPath = it }
            }.getOrNull()
        }
    }
}
