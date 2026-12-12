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
internal fun verifyEditorGestures(test: Instrumentation, recipeUi:Boolean=false) {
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
        val texts=mutableListOf<String>()
        fun dump(n:AccessibilityNodeInfo?) { if(n==null)return; n.text?.let { texts.add(it.toString()) };for(i in 0 until n.childCount)dump(n.getChild(i)) }
        dump(ui.rootInActiveWindow)
        error("Missing editor control: $label; visible: "+texts.joinToString())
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
    fun export(clickSave:Boolean=true):Bitmap {
        if(clickSave) tap("保存")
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
        tap(base)
        if(recipeUi) {
            fun setName(value:String) {
                fun field(n:AccessibilityNodeInfo?):AccessibilityNodeInfo? {
                    if(n==null || n.isEditable) return n
                    for(i in 0 until n.childCount) field(n.getChild(i))?.let{return it}
                    return null
                }
                val edit=checkNotNull(field(ui.rootInActiveWindow))
                check(edit.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT,android.os.Bundle().apply {
                    putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,value)
                }))
                tap("确定")
            }
            fun hold(label:String) {
                val bounds=node(label);val point=PointF(bounds.exactCenterX(),bounds.exactCenterY())
                val t=SystemClock.uptimeMillis();touch(t,MotionEvent.ACTION_DOWN,point);SystemClock.sleep(750);touch(t,MotionEvent.ACTION_UP,point);SystemClock.sleep(350)
            }
            val name="R"+SystemClock.elapsedRealtime()
            tap("调节");tap("1:1");tap("存配方");setName(name)
            val single=export();check(single.width==single.height)
            tap("返回");hold(base);tap("删除所选原片");tap("取消");check(photo.exists())
            tap("一键导出已选 (1)");SystemClock.sleep(850);tap(name);tap("改名 · "+name);setName(name+"B")
            node(name+"B")
            // Scroll the sheet down to its export action.
            val metrics=ctx.resources.displayMetrics
            repeat(4) {
                val t=SystemClock.uptimeMillis();val x=metrics.widthPixels*.6f
                val y=metrics.heightPixels*.84f;val span=metrics.heightPixels*.49f
                touch(t,MotionEvent.ACTION_DOWN,PointF(x,y))
                for(i in 1..10) { touch(t,MotionEvent.ACTION_MOVE,PointF(x,y-span*i/10)); SystemClock.sleep(20) }
                touch(t,MotionEvent.ACTION_UP,PointF(x,y-span)); SystemClock.sleep(250)
            }
            tap("立即导出 1 张")
            val batch=export(false)
            check(batch.width==single.width && batch.height==single.height)
            var total=0L; var count=0
            for(y in 0 until batch.height step 9) for(x in 0 until batch.width step 9) {
                total+=kotlin.math.abs(Color.red(batch.getPixel(x,y))-Color.red(single.getPixel(x,y)));count++
            }
            check(total.toDouble()/count<4) { "Recipe output differs from single JPEG" }
            hold(base);tap("删除所选原片");tap("确认删除")
            repeat(40){ if(photo.exists()) SystemClock.sleep(100) }
            check(!photo.exists())
            val record=com.lx3.mfilm.settings.RecipeStore(ctx).list().single { it.name==name+"B" }
            ctx.getSharedPreferences("film_recipes_v1",0).edit().remove(record.id).commit()
            return
        }
        tap("光学"); tap("名片纸托")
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
