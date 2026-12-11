package com.lx3.mfilm.nativebridge

import android.graphics.*
import android.content.Context
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.vision.facelandmarker.FaceLandmarker
import com.lx3.mfilm.model.FaceRegion
import com.lx3.mfilm.model.PhotoAdjustments
import kotlin.math.*

object PhotoEditor {
    // Use the ungraded preview once; normalized anchors are reused at export resolution.
    fun locateFace(context: Context, src: Bitmap): FaceRegion? {
        val options = FaceLandmarker.FaceLandmarkerOptions.builder()
            .setBaseOptions(BaseOptions.builder().setModelAssetPath("face_landmarker.task").build())
            .setNumFaces(1).build()
        return try { FaceLandmarker.createFromOptions(context,options).use { detector ->
            val image = BitmapImageBuilder(src.copy(Bitmap.Config.ARGB_8888,false)).build()
            try {
                val points = detector.detect(image).faceLandmarks().firstOrNull() ?: return@use null
                val left = points[33]
                val right = points[263]
                val span = hypot(right.x()-left.x(), (right.y()-left.y())*src.height/src.width)
                FaceRegion((left.x()+right.x())*.5f,(left.y()+right.y())*.5f,span*.72f,
                    points[172].x(),points[172].y(),points[397].x(),points[397].y())
            } finally { image.close() }
        } } catch (error: LinkageError) {
            // Tasks Vision 0.10.21 supplies ARM binaries. Keep x86 Android usable.
            val w = (src.width / 2 * 2).coerceAtLeast(2)
            val small = Bitmap.createBitmap(w,src.height,Bitmap.Config.RGB_565)
            try {
                Canvas(small).drawBitmap(src,null,Rect(0,0,w,small.height),Paint(Paint.FILTER_BITMAP_FLAG))
                val faces = arrayOfNulls<android.media.FaceDetector.Face>(1)
                android.media.FaceDetector(w,small.height,1).findFaces(small,faces)
                faces[0]?.let {
                    val p=PointF(); it.getMidPoint(p)
                    val span=it.eyesDistance()/w
                    val x=p.x/w; val y=p.y/small.height
                    val jawY=y+.65f*it.eyesDistance()/small.height
                    FaceRegion(x,y,span,x-.76f*span,jawY,x+.76f*span,jawY)
                }
            } finally { small.recycle() }
        }
    }

    // Takes ownership of the mutable render bitmap, returning the final image.
    fun apply(src: Bitmap, a: PhotoAdjustments, face: FaceRegion?): Bitmap {
        val w = src.width
        val h = src.height
        var img = src
        if (a.smooth != 0f || a.sharpness != 0f || a.contrast != 0f || a.brilliance != 0f ||
            a.brightness != 0f || a.saturation != 0f || a.vibrance != 0f || a.highlights != 0f || a.shadows != 0f) {
            nativeTone(src, floatArrayOf(a.brightness,a.brilliance,a.contrast,a.saturation,a.vibrance,
                a.highlights,a.shadows,a.sharpness,a.smooth,face?.x ?: -10f,face?.y ?: -10f,face?.eyeSpan ?: 0f))
        }
        if ((face != null && a.slim > 0f) || a.waist > 0f) {
            val n = 80
            val mesh = FloatArray(2*(n+1)*(n+1))
            var i = 0
            for (row in 0..n) for (col in 0..n) {
                val x = w * col.toFloat()/n
                val y = h * row.toFloat()/n
                fun shift(cx: Float, cy: Float, rx: Float, ry: Float, strength: Float): Float {
                    val dx = x-cx
                    val d = (dx/rx)*(dx/rx) + ((y-cy)/ry)*((y-cy)/ry)
                    return -dx * (1f-d).coerceAtLeast(0f).let { it*it } * strength
                }
                var dx = 0f
                if (face != null && face.eyeSpan > 0f && a.slim > 0f) {
                    val e = face.eyeSpan*w
                    // Landmark-centred radial falloff, following GPUPixel's contour-warp approach.
                    fun jawOffset(jx: Float, jy: Float): Float {
                        val radius = 1.10f*e
                        val distance = hypot(x-jx*w, y-jy*h)
                        val weight = (1-distance/radius).coerceAtLeast(0f)
                        return (face.x-jx)*w*.16f*a.slim*weight*weight
                    }
                    dx += jawOffset(face.leftJawX,face.leftJawY)+jawOffset(face.rightJawX,face.rightJawY)
                }
                if (a.waist > 0f) dx += shift(a.waistX*w,a.waistY*h,.30f*w,.22f*h,.30f*a.waist)
                mesh[i++] = if (col==0 || col==n || row==0 || row==n) x else x+dx
                mesh[i++] = y
            }
            img = Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888)
            Canvas(img).drawBitmapMesh(src,n,n,mesh,0,null,0,Paint(Paint.FILTER_BITMAP_FLAG))
            src.recycle()
        }
        if (a.ratio == 0f && a.zoom == 1f) return img
        val ratio = if (a.ratio > 0f) a.ratio else w.toFloat()/h
        val cw = (minOf(w.toFloat(), h*ratio)/a.zoom).roundToInt().coerceIn(1,w)
        val ch = (minOf(h.toFloat(), w/ratio)/a.zoom).roundToInt().coerceIn(1,h)
        val left = ((w-cw)*(1-a.x)/2).roundToInt().coerceIn(0,w-cw)
        val top = ((h-ch)*(1-a.y)/2).roundToInt().coerceIn(0,h-ch)
        val crop = Bitmap.createBitmap(img,left,top,cw,ch)
        if (crop !== img) img.recycle()
        return crop
    }

    private external fun nativeTone(bitmap: Bitmap, parameters: FloatArray)
}
