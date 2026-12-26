package com.lx3.mfilm.nativebridge

import com.lx3.mfilm.platform.*
import com.lx3.mfilm.model.FaceRegion
import com.lx3.mfilm.model.PhotoAdjustments

// 21 MediaPipe landmarks: outer eyes (33,263), nose tip (1), mouth corners (61,291),
// 6 L/R cheek-jaw contour pairs (234..365), plus GPUPixel curveWarp targets (195,197,5) and chin tip (152).
internal val faceIndices = listOf(33,263,1,61,291,234,454,93,323,132,361,58,288,172,397,136,365,195,197,5,152)

object PhotoEditor {
    fun locateFace(context: Context, src: Bitmap) = PlatformLandmarks.locateFace(context,src)

    // 26 controls followed by 45 floats per active (non-skipped) face. No landmark data enters saved recipes.
    private fun FaceRegion?.geometry(skippedIndices: Set<Int>): FloatArray {
        if (this == null) return floatArrayOf()
        return activeFaces(skippedIndices).flatMap { f ->
            val c = when (f.contour.size) {
                42 -> f.contour
                34 -> f.contour + List(8) { 0f }
                else -> listOf(f.leftJawX, f.leftJawY, f.rightJawX, f.rightJawY) + List(38) { 0f }
            }
            listOf(f.x, f.y, f.eyeSpan) + c
        }.toFloatArray()
    }

    private fun List<com.lx3.mfilm.model.LiquifyStroke>.toFloatArray(): FloatArray {
        if (isEmpty()) return floatArrayOf()
        val capped = takeLast(64)
        val out = FloatArray(capped.size * 6)
        capped.forEachIndexed { idx, s ->
            val o = idx * 6
            out[o] = s.startX; out[o + 1] = s.startY
            out[o + 2] = s.endX; out[o + 3] = s.endY
            out[o + 4] = s.radius; out[o + 5] = s.strength
        }
        return out
    }

    internal fun renderSource(handle: Long, a: PhotoAdjustments, face: FaceRegion?,
                              original: Boolean, render: (Long, Bitmap) -> Boolean): Bitmap? {
        val strokes = a.safeLiquifyStrokes
        val skipped = a.safeSkippedFaceIndices
        val neutral = a.copy(
            frameX = 0f, frameY = 0f, frameZoom = 1f,
            liquifyStrokes = strokes, skippedFaceIndices = emptySet(),
            hsl = com.lx3.mfilm.model.HslAdjustments()
        ) == PhotoAdjustments()
        val prepared = if(original || neutral) handle else nativePrepareWithLiquify(handle, floatArrayOf(
            a.brightness,a.brilliance,a.contrast,a.saturation,a.vibrance,a.highlights,a.shadows,
            0f,0f,a.whites,a.blacks,0f,a.fade,0f,0f,0f,
            a.slim,a.waist,a.ratio,a.zoom,a.x,a.y,a.waistX,a.waistY,0f,a.jawTrim) +
            face.geometry(skipped), strokes.toFloatArray())
        if(prepared==0L) return null
        try {
            val (w,h)=NativeFilmEngine.getImageSize(prepared) ?: return null
            val output=Bitmap.createBitmap(w,h,argbConfig)
            if(render(prepared,output)) {
                if(!original) OpenCvOps.applySpatialAdjustments(output, a, face)
                return output
            }
            output.recycle()
            return null
        } finally { if(prepared!=handle) NativeFilmEngine.releaseHandle(prepared) }
    }

    private external fun nativePrepareWithLiquify(handle:Long, parameters:FloatArray, liquify:FloatArray):Long
}
