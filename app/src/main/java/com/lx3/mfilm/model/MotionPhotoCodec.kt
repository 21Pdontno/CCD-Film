package com.lx3.mfilm.model

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.RandomAccessFile
import java.nio.charset.StandardCharsets

/**
 * Standards-compliant Android Motion Photo / Live Photo codec (shared across Android & Desktop).
 *
 * Supports:
 * - Demuxing (importing) existing phone Live Photos from Xiaomi, OPPO, vivo, Samsung, Google Pixel,
 *   and Xiaohongshu via Google Motion Photo V2 Container:Directory, legacy MicroVideoOffset,
 *   or binary ISO-BMFF `ftyp` signature scan after JPEG EOI (0xFFD9).
 * - Muxing (exporting) a high-res framed cover JPEG + framed MP4 into a single MVIMG_*.jpg file
 *   carrying dual-compatible V2 (Container:Directory) + V1 (MicroVideoOffset) XMP metadata so
 *   Android galleries and Xiaohongshu recognize it natively as a playable Live Photo.
 */
object MotionPhotoCodec {

    private val XMP_HEADER = "http://ns.adobe.com/xap/1.0/\u0000".toByteArray(StandardCharsets.ISO_8859_1)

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
                java.nio.file.Files.move(
                    tmp.toPath(),
                    outMp4.toPath(),
                    java.nio.file.StandardCopyOption.REPLACE_EXISTING
                )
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
     * Writes both Google Motion Photo V2 (`Container:Directory`) and V1 (`MicroVideoOffset`) XMP attributes
     * for maximum compatibility across Xiaomi/OPPO/vivo/Samsung/Pixel galleries and Xiaohongshu.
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
        val xmpXml = buildMotionPhotoXmp(mp4Len, presentationTimestampUs.coerceAtLeast(0L))
        val xmpBytes = xmpXml.toByteArray(StandardCharsets.UTF_8)
        val app1PayloadLen = 2 + XMP_HEADER.size + xmpBytes.size
        require(app1PayloadLen <= 0xFFFF) { "XMP 元数据超长" }

        // Strip any existing XMP APP1 packet from cover JPEG so there are no conflicting offsets
        val strippedJpeg = stripExistingXmpApp1(coverJpegBytes)

        outFile.parentFile?.mkdirs()
        val tmp = File.createTempFile("mvimg_", ".tmp", outFile.parentFile)
        try {
            tmp.outputStream().buffered().use { out ->
                // 1. JPEG SOI (FF D8)
                out.write(0xFF)
                out.write(0xD8)
                // 2. Motion Photo XMP APP1 segment (FF E1 + length + header + xml)
                out.write(0xFF)
                out.write(0xE1)
                out.write((app1PayloadLen shr 8) and 0xFF)
                out.write(app1PayloadLen and 0xFF)
                out.write(XMP_HEADER)
                out.write(xmpBytes)
                // 3. Remaining JPEG segments through EOI (FF D9)
                out.write(strippedJpeg, 2, strippedJpeg.size - 2)
                // 4. Embedded MP4 video payload appended directly after JPEG EOI
                mp4File.inputStream().buffered().use { it.copyTo(out) }
            }
            java.nio.file.Files.move(
                tmp.toPath(),
                outFile.toPath(),
                java.nio.file.StandardCopyOption.REPLACE_EXISTING
            )
        } finally {
            runCatching { if (tmp.exists()) tmp.delete() }
        }
    }

    private fun buildMotionPhotoXmp(mp4Len: Long, presentationTsUs: Long): String = buildString {
        append("<x:xmpmeta xmlns:x=\"adobe:ns:meta/\" x:xmptk=\"CCD-Film MotionPhoto\">")
        append("<rdf:RDF xmlns:rdf=\"http://www.w3.org/1999/02/22-rdf-syntax-ns#\">")
        append("<rdf:Description rdf:about=\"\"")
        append(" xmlns:GCamera=\"http://ns.google.com/photos/1.0/camera/\"")
        append(" xmlns:Container=\"http://ns.google.com/photos/1.0/container/\"")
        append(" xmlns:Item=\"http://ns.google.com/photos/1.0/container/item/\"")
        append(" GCamera:MotionPhoto=\"1\"")
        append(" GCamera:MotionPhotoVersion=\"1\"")
        append(" GCamera:MotionPhotoPresentationTimestampUs=\"$presentationTsUs\"")
        append(" GCamera:MicroVideo=\"1\"")
        append(" GCamera:MicroVideoVersion=\"1\"")
        append(" GCamera:MicroVideoOffset=\"$mp4Len\"")
        append(" GCamera:MicroVideoPresentationTimestampUs=\"$presentationTsUs\">")
        append("<Container:Directory><rdf:Seq>")
        append("<rdf:li rdf:parseType=\"Resource\"><Container:Item Item:Mime=\"image/jpeg\" Item:Semantic=\"Primary\" Item:Length=\"0\" Item:Padding=\"0\"/></rdf:li>")
        append("<rdf:li rdf:parseType=\"Resource\"><Container:Item Item:Mime=\"video/mp4\" Item:Semantic=\"MotionPhoto\" Item:Length=\"$mp4Len\" Item:Padding=\"0\"/></rdf:li>")
        append("</rdf:Seq></Container:Directory>")
        append("</rdf:Description></rdf:RDF></x:xmpmeta>")
    }

    private fun stripExistingXmpApp1(jpeg: ByteArray): ByteArray {
        val out = ByteArrayOutputStream(jpeg.size)
        out.write(jpeg, 0, 2) // SOI
        var pos = 2
        while (pos + 4 <= jpeg.size) {
            if (jpeg[pos] != 0xFF.toByte()) {
                out.write(jpeg, pos, jpeg.size - pos)
                return out.toByteArray()
            }
            // Skip JPEG fill bytes (repeated 0xFF per ISO/IEC 10918-1)
            var markerPos = pos + 1
            while (markerPos < jpeg.size && jpeg[markerPos] == 0xFF.toByte()) markerPos++
            if (markerPos >= jpeg.size) {
                out.write(jpeg, pos, jpeg.size - pos)
                return out.toByteArray()
            }
            val marker = jpeg[markerPos].toInt() and 0xFF
            // Start of Scan (DA) or EOI (D9): copy rest verbatim
            if (marker == 0xDA || marker == 0xD9) {
                out.write(jpeg, pos, jpeg.size - pos)
                return out.toByteArray()
            }
            if (marker == 0x00 || marker == 0x01 || (marker in 0xD0..0xD8)) {
                out.write(jpeg, pos, (markerPos + 1) - pos)
                pos = markerPos + 1
                continue
            }
            if (markerPos + 2 >= jpeg.size) {
                out.write(jpeg, pos, jpeg.size - pos)
                return out.toByteArray()
            }
            val segLen = ((jpeg[markerPos + 1].toInt() and 0xFF) shl 8) or (jpeg[markerPos + 2].toInt() and 0xFF)
            val totalSeg = (markerPos + 1 - pos) + segLen
            if (segLen < 2 || pos + totalSeg > jpeg.size) {
                out.write(jpeg, pos, jpeg.size - pos)
                return out.toByteArray()
            }
            val isXmp = marker == 0xE1 &&
                segLen >= 2 + XMP_HEADER.size &&
                matchesBytes(jpeg, markerPos + 3, XMP_HEADER)
            if (!isXmp) {
                out.write(jpeg, pos, totalSeg)
            }
            pos += totalSeg
        }
        return out.toByteArray()
    }

    /** Returns Pair(mp4StartOffsetInBytes, presentationTimestampUs) or null if not a Motion Photo. */
    private fun findEmbeddedMp4Offset(file: File): Pair<Long, Long>? {
        val totalLen = file.length()
        if (totalLen < 4096L) return null
        // Read head up to 128 KB to inspect JPEG SOI + XMP APP1 metadata
        val headSize = minOf(totalLen, 131072L).toInt()
        val head = ByteArray(headSize)
        RandomAccessFile(file, "r").use { raf ->
            raf.readFully(head)
            if (head[0] != 0xFF.toByte() || head[1] != 0xD8.toByte()) return null

            // Strategy 1 & 2: Parse XMP APP1 packet
            val xmp = extractXmpString(head)
            if (xmp != null) {
                val tsUs = Regex("(?:MotionPhotoPresentationTimestampUs|MicroVideoPresentationTimestampUs)\\s*=\\s*\"(-?\\d+)\"")
                    .find(xmp)?.groupValues?.getOrNull(1)?.toLongOrNull()?.coerceAtLeast(0L) ?: 0L

                // V2 Container:Directory Item:Length for video/mp4
                val v2Len = Regex("video/mp4[^>]{0,200}?Item:Length\\s*=\\s*\"(\\d+)\"")
                    .find(xmp)?.groupValues?.getOrNull(1)?.toLongOrNull()
                    ?: Regex("Item:Length\\s*=\\s*\"(\\d+)\"[^>]{0,200}?video/mp4")
                        .find(xmp)?.groupValues?.getOrNull(1)?.toLongOrNull()
                if (v2Len != null && v2Len in 1024L until totalLen) {
                    val off = totalLen - v2Len
                    if (isMp4FtypAt(raf, off)) return off to tsUs
                }

                // V1 MicroVideoOffset
                val v1Off = Regex("MicroVideoOffset\\s*=\\s*\"(\\d+)\"")
                    .find(xmp)?.groupValues?.getOrNull(1)?.toLongOrNull()
                if (v1Off != null && v1Off in 1024L until totalLen) {
                    val off = totalLen - v1Off
                    if (isMp4FtypAt(raf, off)) return off to tsUs
                }
            }

            // Strategy 3: Binary scan for ISO-BMFF `ftyp` box with valid major brand after JPEG EOI
            val validBrands = setOf("isom", "mp41", "mp42", "iso2", "iso6", "qt  ", "avc1", "M4V ")
            val scanChunk = ByteArray(65536)
            var filePos = 1024L
            var seenEoi = false
            while (filePos < totalLen - 16L) {
                raf.seek(filePos)
                val n = raf.read(scanChunk)
                if (n <= 16) break
                for (i in 0 until n - 1) {
                    if (!seenEoi && scanChunk[i] == 0xFF.toByte() && scanChunk[i + 1] == 0xD9.toByte()) {
                        seenEoi = true
                    }
                    if (seenEoi && i >= 4 && i + 8 <= n &&
                        scanChunk[i] == 'f'.code.toByte() &&
                        scanChunk[i + 1] == 't'.code.toByte() &&
                        scanChunk[i + 2] == 'y'.code.toByte() &&
                        scanChunk[i + 3] == 'p'.code.toByte()
                    ) {
                        val brand = String(scanChunk, i + 4, 4, StandardCharsets.ISO_8859_1)
                        val boxSize = ((scanChunk[i - 4].toInt() and 0xFF) shl 24) or
                            ((scanChunk[i - 3].toInt() and 0xFF) shl 16) or
                            ((scanChunk[i - 2].toInt() and 0xFF) shl 8) or
                            (scanChunk[i - 1].toInt() and 0xFF)
                        if (boxSize in 16..128 && brand in validBrands) {
                            val candidate = filePos + (i - 4)
                            if (candidate > 2048L && totalLen - candidate > 2048L) {
                                return candidate to 0L
                            }
                        }
                    }
                }
                filePos += maxOf(1, n - 16)
            }
        }
        return null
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

    private fun extractXmpString(head: ByteArray): String? {
        var pos = 2
        while (pos + 4 <= head.size) {
            if (head[pos] != 0xFF.toByte()) break
            val marker = head[pos + 1].toInt() and 0xFF
            if (marker == 0xDA || marker == 0xD9) break
            if (marker == 0x00 || marker == 0x01 || marker in 0xD0..0xD8) {
                pos += 2; continue
            }
            val segLen = ((head[pos + 2].toInt() and 0xFF) shl 8) or (head[pos + 3].toInt() and 0xFF)
            if (segLen < 2 || pos + 2 + segLen > head.size) break
            if (marker == 0xE1 && segLen > 2 + XMP_HEADER.size && matchesBytes(head, pos + 4, XMP_HEADER)) {
                val xmlStart = pos + 4 + XMP_HEADER.size
                val xmlLen = segLen - 2 - XMP_HEADER.size
                return String(head, xmlStart, xmlLen, StandardCharsets.UTF_8)
            }
            pos += 2 + segLen
        }
        return null
    }

    private fun matchesBytes(src: ByteArray, offset: Int, pattern: ByteArray): Boolean {
        if (offset + pattern.size > src.size) return false
        for (i in pattern.indices) {
            if (src[offset + i] != pattern[i]) return false
        }
        return true
    }
}
