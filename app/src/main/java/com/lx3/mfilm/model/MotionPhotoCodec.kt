package com.lx3.mfilm.model

import com.adobe.internal.xmp.XMPMetaFactory
import com.adobe.internal.xmp.options.PropertyOptions
import com.adobe.internal.xmp.options.SerializeOptions
import com.drew.imaging.jpeg.JpegSegmentReader
import com.drew.imaging.jpeg.JpegSegmentType
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.RandomAccessFile
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * Standards-compliant Android Motion Photo / Live Photo codec (shared across Android & Desktop).
 *
 * Uses official `metadata-extractor` (`JpegSegmentReader`) + Adobe `xmpcore` (`XMPMetaFactory`)
 * instead of hand-rolled XML regexes or destructive XMP replacement:
 * - Demuxes existing phone Live Photos (Xiaomi, OPPO, vivo, Samsung, Pixel, Xiaohongshu) via
 *   Google Motion Photo V2 `Container:Directory` (including `Item:Padding`), V1 `MicroVideoOffset`,
 *   or verified post-EOI ISO-BMFF `ftyp` fallback.
 * - Muxes cover JPEG + MP4 into `MVIMG_*.jpg` while preserving JFIF APP0, EXIF APP1, and any
 *   existing Lightroom/UltraHDR XMP metadata inside the cover JPEG.
 */
object MotionPhotoCodec {

    private val XMP_HEADER = "http://ns.adobe.com/xap/1.0/\u0000".toByteArray(StandardCharsets.ISO_8859_1)
    private const val NS_GCAMERA = "http://ns.google.com/photos/1.0/camera/"
    private const val NS_CONTAINER = "http://ns.google.com/photos/1.0/container/"
    private const val NS_ITEM = "http://ns.google.com/photos/1.0/container/item/"

    init {
        runCatching {
            val reg = XMPMetaFactory.getSchemaRegistry()
            reg.registerNamespace(NS_GCAMERA, "GCamera")
            reg.registerNamespace(NS_CONTAINER, "Container")
            reg.registerNamespace(NS_ITEM, "Item")
        }
    }

    data class ExtractedMotionPhoto(
        val sourceJpeg: File,
        val videoFile: File,
        val presentationTimestampUs: Long = 0L
    )

    /** Quick check whether a file is a Motion Photo JPEG containing an appended MP4 video. */
    fun isMotionPhoto(file: File): Boolean {
        if (!file.isFile || file.length() < 4096L) return false
        return findEmbeddedMp4Offset(file) != null
    }

    /** Extract the embedded MP4 video from a phone Motion Photo JPEG into [outMp4]. */
    fun extractMotionPhoto(jpegFile: File, outMp4: File): ExtractedMotionPhoto? {
        val hit = findEmbeddedMp4Offset(jpegFile) ?: return null
        val (mp4Offset, tsUs) = hit
        val totalLen = jpegFile.length()
        if (mp4Offset <= 0L || mp4Offset >= totalLen - 64L) return null
        outMp4.parentFile?.mkdirs()
        val tmp = File.createTempFile("mp_ext_", ".tmp", outMp4.parentFile)
        try {
            RandomAccessFile(jpegFile, "r").use { raf ->
                raf.seek(mp4Offset)
                tmp.outputStream().buffered().use { out ->
                    val buf = ByteArray(65536)
                    var rem = totalLen - mp4Offset
                    while (rem > 0L) {
                        val n = raf.read(buf, 0, minOf(buf.size.toLong(), rem).toInt())
                        if (n <= 0) break
                        out.write(buf, 0, n)
                        rem -= n
                    }
                }
            }
            if (tmp.isFile && tmp.length() > 1024L) {
                Files.move(tmp.toPath(), outMp4.toPath(), StandardCopyOption.REPLACE_EXISTING)
                return ExtractedMotionPhoto(jpegFile, outMp4, tsUs)
            }
            runCatching { outMp4.delete() }
            return null
        } finally {
            runCatching { if (tmp.exists()) tmp.delete() }
        }
    }

    /**
     * Mux [coverJpegBytes] and [mp4File] into a single standards-compliant Motion Photo JPEG at [outFile].
     * Preserves JFIF APP0 / EXIF APP1 ordering and merges Motion Photo V2+V1 properties into any
     * existing XMP packet via Adobe XMP Core (`XMPMetaFactory`).
     */
    fun muxMotionPhoto(
        coverJpegBytes: ByteArray,
        mp4File: File,
        presentationTimestampUs: Long = 0L,
        outFile: File
    ) {
        require(coverJpegBytes.size >= 4 && coverJpegBytes[0] == 0xFF.toByte() && coverJpegBytes[1] == 0xD8.toByte()) {
            "封面图不是有效的 JPEG 格式"
        }
        require(mp4File.isFile && mp4File.length() > 256L) {
            "动态视频片段为空，无法封装实况照片"
        }
        val mp4Len = mp4File.length()
        val tsUs = presentationTimestampUs.coerceAtLeast(0L)

        // Extract any existing XMP payload so we merge rather than destroy Lightroom/UltraHDR XMP tags
        val existingXmp = extractExistingXmpBytes(coverJpegBytes)
        val xmpBytes = buildMergedMotionPhotoXmp(existingXmp, mp4Len, tsUs)
        val app1PayloadLen = 2 + XMP_HEADER.size + xmpBytes.size
        require(app1PayloadLen <= 0xFFFF) { "XMP 元数据超长" }

        // Rebuild JPEG segments keeping APP0 (JFIF) and EXIF APP1 ahead of our merged XMP APP1
        val rebuiltJpeg = injectXmpAfterApp0AndExif(coverJpegBytes, xmpBytes)

        outFile.parentFile?.mkdirs()
        val tmp = File.createTempFile("mvimg_", ".tmp", outFile.parentFile)
        try {
            tmp.outputStream().buffered().use { out ->
                out.write(rebuiltJpeg)
                mp4File.inputStream().buffered().use { it.copyTo(out) }
            }
            Files.move(tmp.toPath(), outFile.toPath(), StandardCopyOption.REPLACE_EXISTING)
        } finally {
            runCatching { if (tmp.exists()) tmp.delete() }
        }
    }

    private fun buildMergedMotionPhotoXmp(existingXmp: ByteArray?, mp4Len: Long, presentationTsUs: Long): ByteArray {
        val xmp = if (existingXmp != null && existingXmp.isNotEmpty()) {
            runCatching { XMPMetaFactory.parseFromBuffer(existingXmp) }.getOrNull() ?: XMPMetaFactory.create()
        } else {
            XMPMetaFactory.create()
        }

        // Write Google Motion Photo V2 + V1 properties via official XMP API
        xmp.setPropertyInteger(NS_GCAMERA, "MotionPhoto", 1)
        xmp.setPropertyInteger(NS_GCAMERA, "MotionPhotoVersion", 1)
        xmp.setPropertyLong(NS_GCAMERA, "MotionPhotoPresentationTimestampUs", presentationTsUs)
        xmp.setPropertyInteger(NS_GCAMERA, "MicroVideo", 1)
        xmp.setPropertyInteger(NS_GCAMERA, "MicroVideoVersion", 1)
        xmp.setPropertyLong(NS_GCAMERA, "MicroVideoOffset", mp4Len)
        xmp.setPropertyLong(NS_GCAMERA, "MicroVideoPresentationTimestampUs", presentationTsUs)

        // Replace Container:Directory sequence with standards-compliant Primary + MotionPhoto items
        xmp.deleteProperty(NS_CONTAINER, "Directory")
        val seqOpts = PropertyOptions().setArray(true).setArrayOrdered(true)
        xmp.setProperty(NS_CONTAINER, "Directory", null, seqOpts)

        fun appendDirectoryItem(index1Based: Int, mime: String, semantic: String, length: Long) {
            val itemPath = "Directory[$index1Based]"
            xmp.setProperty(NS_CONTAINER, itemPath, null, PropertyOptions().setStruct(true))
            val innerPath = "$itemPath/Container:Item"
            xmp.setProperty(NS_CONTAINER, innerPath, null, PropertyOptions().setStruct(true))
            xmp.setStructField(NS_CONTAINER, innerPath, NS_ITEM, "Mime", mime)
            xmp.setStructField(NS_CONTAINER, innerPath, NS_ITEM, "Semantic", semantic)
            xmp.setStructField(NS_CONTAINER, innerPath, NS_ITEM, "Length", length.toString())
            xmp.setStructField(NS_CONTAINER, innerPath, NS_ITEM, "Padding", "0")
        }
        appendDirectoryItem(1, "image/jpeg", "Primary", 0L)
        appendDirectoryItem(2, "video/mp4", "MotionPhoto", mp4Len)

        val opts = SerializeOptions()
            .setOmitPacketWrapper(true)
            .setUseCompactFormat(true)
            .setIndent(" ")
            .setNewline("\n")
        return XMPMetaFactory.serializeToBuffer(xmp, opts)
    }

    private fun extractExistingXmpBytes(jpeg: ByteArray): ByteArray? = runCatching {
        val segs = JpegSegmentReader.readSegments(
            com.drew.lang.SequentialByteArrayReader(jpeg),
            setOf(JpegSegmentType.APP1)
        )
        for (seg in segs.getSegments(JpegSegmentType.APP1)) {
            if (seg.size > XMP_HEADER.size && matchesBytes(seg, 0, XMP_HEADER)) {
                return@runCatching seg.copyOfRange(XMP_HEADER.size, seg.size)
            }
        }
        null
    }.getOrNull()

    /**
     * Rewrites JPEG header segments in standards-compliant order:
     * SOI -> APP0 (JFIF, if present) -> EXIF APP1 (if present) -> merged MotionPhoto XMP APP1 -> rest of JPEG.
     * Strips any duplicate legacy XMP APP1 packet cleanly while respecting ISO/IEC 10918-1 0xFF fill bytes.
     */
    private fun injectXmpAfterApp0AndExif(jpeg: ByteArray, xmpBytes: ByteArray): ByteArray {
        val app1PayloadLen = 2 + XMP_HEADER.size + xmpBytes.size
        val out = ByteArrayOutputStream(jpeg.size + app1PayloadLen + 16)
        out.write(jpeg, 0, 2) // SOI (FF D8)

        fun writeMergedXmp() {
            out.write(0xFF)
            out.write(0xE1)
            out.write((app1PayloadLen shr 8) and 0xFF)
            out.write(app1PayloadLen and 0xFF)
            out.write(XMP_HEADER)
            out.write(xmpBytes)
        }

        var xmpWritten = false
        var pos = 2
        while (pos + 2 <= jpeg.size) {
            if (jpeg[pos] != 0xFF.toByte()) {
                if (!xmpWritten) { writeMergedXmp(); xmpWritten = true }
                out.write(jpeg, pos, jpeg.size - pos)
                return out.toByteArray()
            }
            var markerPos = pos + 1
            while (markerPos < jpeg.size && jpeg[markerPos] == 0xFF.toByte()) markerPos++
            if (markerPos >= jpeg.size) {
                if (!xmpWritten) { writeMergedXmp(); xmpWritten = true }
                out.write(jpeg, pos, jpeg.size - pos)
                return out.toByteArray()
            }
            val marker = jpeg[markerPos].toInt() and 0xFF
            // Start of Scan (DA) or EOI (D9): inject XMP before scan if not yet written, then copy rest verbatim
            if (marker == 0xDA || marker == 0xD9) {
                if (!xmpWritten) { writeMergedXmp(); xmpWritten = true }
                out.write(jpeg, pos, jpeg.size - pos)
                return out.toByteArray()
            }
            if (marker == 0x00 || marker == 0x01 || (marker in 0xD0..0xD8)) {
                out.write(jpeg, pos, (markerPos + 1) - pos)
                pos = markerPos + 1
                continue
            }
            if (markerPos + 2 >= jpeg.size) {
                if (!xmpWritten) { writeMergedXmp(); xmpWritten = true }
                out.write(jpeg, pos, jpeg.size - pos)
                return out.toByteArray()
            }
            val segLen = ((jpeg[markerPos + 1].toInt() and 0xFF) shl 8) or (jpeg[markerPos + 2].toInt() and 0xFF)
            val totalSeg = (markerPos + 1 - pos) + segLen
            if (segLen < 2 || pos + totalSeg > jpeg.size) {
                if (!xmpWritten) { writeMergedXmp(); xmpWritten = true }
                out.write(jpeg, pos, jpeg.size - pos)
                return out.toByteArray()
            }
            val isXmp = marker == 0xE1 &&
                segLen >= 2 + XMP_HEADER.size &&
                matchesBytes(jpeg, markerPos + 3, XMP_HEADER)
            val isApp0 = marker == 0xE0
            val isExifApp1 = marker == 0xE1 && !isXmp

            if (isXmp) {
                // Replace existing XMP in-place (preserving APP0/EXIF ahead of it)
                if (!xmpWritten) { writeMergedXmp(); xmpWritten = true }
            } else if (isApp0 || isExifApp1) {
                out.write(jpeg, pos, totalSeg)
            } else {
                // First non-APP0/non-EXIF segment (e.g. DQT, ICC APP2, SOF): place merged XMP cleanly right here
                if (!xmpWritten) { writeMergedXmp(); xmpWritten = true }
                out.write(jpeg, pos, totalSeg)
            }
            pos += totalSeg
        }
        if (!xmpWritten) writeMergedXmp()
        return out.toByteArray()
    }

    /** Returns Pair(mp4StartOffsetInBytes, presentationTimestampUs) or null if not a Motion Photo. */
    private fun findEmbeddedMp4Offset(file: File): Pair<Long, Long>? {
        val totalLen = file.length()
        if (totalLen < 4096L) return null

        RandomAccessFile(file, "r").use { raf ->
            val soi = ByteArray(2)
            raf.readFully(soi)
            if (soi[0] != 0xFF.toByte() || soi[1] != 0xD8.toByte()) return null

            // Strategy 1 & 2: Standards-compliant JPEG APP1 extraction via metadata-extractor + Adobe XMP Core
            val xmpHit = runCatching {
                val segs = JpegSegmentReader.readSegments(file, setOf(JpegSegmentType.APP1))
                for (seg in segs.getSegments(JpegSegmentType.APP1)) {
                    if (seg.size <= XMP_HEADER.size || !matchesBytes(seg, 0, XMP_HEADER)) continue
                    val xmpBuf = seg.copyOfRange(XMP_HEADER.size, seg.size)
                    val xmp = XMPMetaFactory.parseFromBuffer(xmpBuf)

                    val tsUs = (xmp.getPropertyLong(NS_GCAMERA, "MotionPhotoPresentationTimestampUs")
                        ?: xmp.getPropertyLong(NS_GCAMERA, "MicroVideoPresentationTimestampUs")
                        ?: 0L).coerceAtLeast(0L)

                    // V2 Container:Directory lookup (supports multiple items and optional Item:Padding)
                    val dirCount = runCatching { xmp.countArrayItems(NS_CONTAINER, "Directory") }.getOrDefault(0)
                    if (dirCount > 0) {
                        var trailingBytes = 0L
                        var foundVideoLen = -1L
                        for (i in dirCount downTo 1) {
                            val itemPath = "Directory[$i]/Container:Item"
                            val mime = runCatching {
                                xmp.getStructField(NS_CONTAINER, itemPath, NS_ITEM, "Mime")?.value
                            }.getOrNull() ?: ""
                            val lenVal = runCatching {
                                xmp.getStructField(NS_CONTAINER, itemPath, NS_ITEM, "Length")?.value?.toLongOrNull()
                            }.getOrNull() ?: 0L
                            val padVal = runCatching {
                                xmp.getStructField(NS_CONTAINER, itemPath, NS_ITEM, "Padding")?.value?.toLongOrNull()
                            }.getOrNull() ?: 0L
                            if (mime.equals("video/mp4", ignoreCase = true) || mime.equals("video/quicktime", ignoreCase = true)) {
                                foundVideoLen = lenVal
                                trailingBytes += lenVal + padVal
                                break
                            } else if (lenVal > 0L) {
                                trailingBytes += lenVal + padVal
                            }
                        }
                        if (foundVideoLen > 1024L && trailingBytes in 1024L until totalLen) {
                            val off = totalLen - trailingBytes
                            if (isMp4FtypAt(raf, off)) return@runCatching off to tsUs
                        }
                    }

                    // V1 MicroVideoOffset fallback
                    val v1Off = xmp.getPropertyLong(NS_GCAMERA, "MicroVideoOffset")
                    if (v1Off != null && v1Off in 1024L until totalLen) {
                        val off = totalLen - v1Off
                        if (isMp4FtypAt(raf, off)) return@runCatching off to tsUs
                    }
                }
                null
            }.getOrNull()
            if (xmpHit != null) return xmpHit

            // Strategy 3: Verified post-primary-EOI ISO-BMFF `ftyp` box scan
            // Scans backwards from EOF for a valid `ftyp` box preceded by JPEG EOI (0xFFD9),
            // immune to EXIF thumbnail 0xFFD9 markers inside APP1.
            val validBrands = setOf("isom", "mp41", "mp42", "iso2", "iso6", "qt  ", "avc1", "M4V ", "mp71")
            val scanChunk = ByteArray(65536)
            var filePos = 1024L
            var lastCandidate: Long? = null
            while (filePos < totalLen - 16L) {
                raf.seek(filePos)
                val n = raf.read(scanChunk)
                if (n <= 16) break
                for (i in 4 until n - 8) {
                    if (scanChunk[i] == 'f'.code.toByte() &&
                        scanChunk[i + 1] == 't'.code.toByte() &&
                        scanChunk[i + 2] == 'y'.code.toByte() &&
                        scanChunk[i + 3] == 'p'.code.toByte()
                    ) {
                        val brand = String(scanChunk, i + 4, 4, StandardCharsets.ISO_8859_1)
                        val boxSize = ((scanChunk[i - 4].toInt() and 0xFF) shl 24) or
                            ((scanChunk[i - 3].toInt() and 0xFF) shl 16) or
                            ((scanChunk[i - 2].toInt() and 0xFF) shl 8) or
                            (scanChunk[i - 1].toInt() and 0xFF)
                        val candidate = filePos + (i - 4)
                        if (boxSize in 16..128 && brand in validBrands &&
                            candidate > 2048L && totalLen - candidate > 2048L &&
                            hasPrecedingJpegEoi(raf, candidate)
                        ) {
                            lastCandidate = candidate
                        }
                    }
                }
                filePos += maxOf(1, n - 16)
            }
            if (lastCandidate != null) return lastCandidate to 0L
        }
        return null
    }

    /** Confirm a JPEG EOI marker (0xFFD9) sits immediately before [mp4Offset] (allowing up to 64 bytes vendor padding). */
    private fun hasPrecedingJpegEoi(raf: RandomAccessFile, mp4Offset: Long): Boolean {
        val window = minOf(66L, mp4Offset).toInt()
        if (window < 2) return false
        val tail = ByteArray(window)
        raf.seek(mp4Offset - window)
        raf.readFully(tail)
        for (i in window - 2 downTo 0) {
            if (tail[i] == 0xFF.toByte() && tail[i + 1] == 0xD9.toByte()) return true
        }
        return false
    }

    private fun isMp4FtypAt(raf: RandomAccessFile, offset: Long): Boolean {
        if (offset < 0L || offset + 12L > raf.length()) return false
        val probe = ByteArray(12)
        raf.seek(offset)
        raf.readFully(probe)
        return probe[4] == 'f'.code.toByte() &&
            probe[5] == 't'.code.toByte() &&
            probe[6] == 'y'.code.toByte() &&
            probe[7] == 'p'.code.toByte()
    }

    private fun matchesBytes(src: ByteArray, offset: Int, pattern: ByteArray): Boolean {
        if (offset + pattern.size > src.size) return false
        for (i in pattern.indices) {
            if (src[offset + i] != pattern[i]) return false
        }
        return true
    }
}
