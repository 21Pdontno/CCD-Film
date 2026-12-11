package com.lx3.mfilm

import android.app.Instrumentation
import android.content.ContentUris
import android.content.Intent
import android.graphics.*
import android.os.SystemClock
import android.provider.MediaStore
import android.view.InputDevice
import android.view.MotionEvent
import android.view.accessibility.AccessibilityNodeInfo
import java.io.File

/** Explicit opt-in: uses the virtual card directory on a dedicated Android emulator. */
internal fun verifyEditorGestures(test: Instrumentation) {
    check(android.os.Build.FINGERPRINT.contains("generic") || android.os.Build.MODEL.contains("sdk"))
    val ctx=test.targetContext
    val ui=test.uiAutomation
    val base="AdjustGesture"+SystemClock.elapsedRealtime()
    val photo=File(ctx.filesDir,"LX3_SIM_OTG/DCIM/$base.JPG")
    photo.parentFile!!.mkdirs()
    test.context.assets.open("weber.jpg").use { input -> photo.outputStream().use { input.copyTo(it) } }
    val saved=mutableListOf<android.net.Uri>()
    fun node(label:String): Rect {
        fun search(n:AccessibilityNodeInfo?): Rect? {
            if(n==null) return null
            if(n.text?.toString()==label || n.contentDescription?.toString()==label)
                return Rect().also { n.getBoundsInScreen(it) }
            for(i in 0 until n.childCount) search(n.getChild(i))?.let { return it }
            return null
        }
        repeat(80){ search(ui.rootInActiveWindow)?.let{return it}; SystemClock.sleep(150) }
        error("Missing editor control: $label")
    }
    fun touch(down:Long,action:Int,vararg points:PointF) {
        val props=Array(points.size){ i->MotionEvent.PointerProperties().apply { id=i;toolType=MotionEvent.TOOL_TYPE_FINGER } }
        val coords=Array(points.size){ i->MotionEvent.PointerCoords().apply { x=points[i].x; y=points[i].y;pressure=1f;size=1f } }
        val event=MotionEvent.obtain(down,SystemClock.uptimeMillis(),action,points.size,props,coords,0,0,1f,1f,0,0,InputDevice.SOURCE_TOUCHSCREEN,0)
        try { check(ui.injectInputEvent(event,true)) } finally { event.recycle() }
    }
    fun tap(label:String){
        val r=node(label); val p=PointF(r.exactCenterX(),r.exactCenterY());val down=SystemClock.uptimeMillis()
        touch(down,MotionEvent.ACTION_DOWN,p); touch(down,MotionEvent.ACTION_UP,p)
        SystemClock.sleep(350)
    }
    fun export():Bitmap {
        tap("保存")
        val images=MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        repeat(60){
            val id=ctx.contentResolver.query(images,arrayOf("_id"),"_display_name LIKE ?",arrayOf("$base%"),"_id DESC")?.use { if(it.moveToFirst()) it.getLong(0) else null }
            if(id!=null){
                val uri=ContentUris.withAppendedId(images,id)
                if(uri !in saved) {
                    val bmp=ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) }
                    if(bmp!=null){ saved.add(uri);return bmp }
                }
            }
            SystemClock.sleep(150)
        }
        error("Editor did not save a new JPEG")
    }
    try {
        ctx.startActivity(Intent(ctx,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        tap(base); tap("光学"); tap("名片纸托")
        val first=export()
        val preview=node("暗房预览")
        val x=preview.exactCenterX(); val y=preview.exactCenterY()
        var down=SystemClock.uptimeMillis()
        fun pair(radius:Float)=arrayOf(PointF(x-radius,y),PointF(x+radius,y))
        touch(down,MotionEvent.ACTION_DOWN,pair(60f)[0])
        touch(down,MotionEvent.ACTION_POINTER_DOWN or (1 shl 8),*pair(60f))
        for(i in 1..8){touch(down,MotionEvent.ACTION_MOVE,*pair(60f+9*i));SystemClock.sleep(30)}
        touch(down,MotionEvent.ACTION_POINTER_UP or (1 shl 8),*pair(132f))
        touch(down,MotionEvent.ACTION_UP,pair(132f)[0])
        SystemClock.sleep(600)
        val zoomed=export()
        down=SystemClock.uptimeMillis()
        touch(down,MotionEvent.ACTION_DOWN,PointF(x,y))
        for(i in 1..8) touch(down,MotionEvent.ACTION_MOVE,PointF(x+18*i,y))
        touch(down,MotionEvent.ACTION_UP,PointF(x+144,y))
        SystemClock.sleep(600)
        val moved=export()
        fun compare(a:Bitmap,b:Bitmap) {
            check(a.width==b.width && a.height==b.height)
            var inside=0; var count=0
            for(row in a.height/4 until 3*a.height/4 step 5)
                for(col in a.width/4 until 3*a.width/4 step 5){
                    inside+=kotlin.math.abs(Color.red(a.getPixel(col,row))-Color.red(b.getPixel(col,row))); count++
                }
            check(inside/count>3) { "Gesture did not change framing: mean delta "+inside.toFloat()/count }
            for(col in 4 until a.width-4 step 13)
                check(a.getPixel(col,a.height-10)==b.getPixel(col,b.height-10)) { "Paper mount moved" }
        }
        compare(first,zoomed); compare(zoomed,moved)
    } finally {
        photo.delete()
        saved.forEach { ctx.contentResolver.delete(it,null,null) }
    }
}
