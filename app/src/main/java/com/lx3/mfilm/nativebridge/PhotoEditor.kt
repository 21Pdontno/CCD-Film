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

    internal fun renderSource(handle: Long, a: PhotoAdjustments, face: FaceRegion?,
                              original: Boolean, render: (Long, Bitmap) -> Boolean): Bitmap? {
        val neutral = a.copy(frameX=0f,frameY=0f,frameZoom=1f)==PhotoAdjustments()
        val prepared = if(original || neutral) handle else nativePrepare(handle,floatArrayOf(
            a.brightness,a.brilliance,a.contrast,a.saturation,a.vibrance,a.highlights,a.shadows,
            a.sharpness,a.smooth,face?.x ?: 0f,face?.y ?: 0f,face?.eyeSpan ?: 0f,
            face?.leftJawX ?: 0f,face?.leftJawY ?: 0f,face?.rightJawX ?: 0f,face?.rightJawY ?: 0f,
            a.slim,a.waist,a.ratio,a.zoom,a.x,a.y,a.waistX,a.waistY))
        if(prepared==0L) return null
        try {
            val (w,h)=NativeFilmEngine.getImageSize(prepared) ?: return null
            val output=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888)
            if(render(prepared,output)) return output
            output.recycle()
            return null
        } finally { if(prepared!=handle) NativeFilmEngine.releaseHandle(prepared) }
    }

    private external fun nativePrepare(handle:Long, parameters:FloatArray):Long
}
