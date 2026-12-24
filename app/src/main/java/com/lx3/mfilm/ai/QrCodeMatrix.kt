package com.lx3.mfilm.ai

import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel

/**
 * Thin wrapper around official Google ZXing core (Apache-2.0) to produce standards-compliant
 * QR code bit matrices for shareable recipe cards. Zero hand-rolled QR encoding!
 */
object QrCodeMatrix {
    data class Matrix(val size: Int, val modules: BooleanArray)

    fun encode(text: String, quietZone: Int = 4): Matrix {
        val hints = mapOf(
            EncodeHintType.CHARACTER_SET to "UTF-8",
            EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.L,
            EncodeHintType.MARGIN to quietZone
        )
        val bm = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, 1, 1, hints)
        val w = bm.width
        val h = bm.height
        val size = maxOf(w, h)
        val bits = BooleanArray(size * size)
        for (y in 0 until h) {
            for (x in 0 until w) {
                bits[y * size + x] = bm.get(x, y)
            }
        }
        return Matrix(size, bits)
    }
}
