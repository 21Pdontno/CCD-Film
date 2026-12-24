package com.lx3.mfilm

import android.app.Activity
import android.app.Instrumentation
import android.graphics.*
import android.os.Bundle
import com.lx3.mfilm.model.*
import com.lx3.mfilm.nativebridge.*
import com.lx3.mfilm.export.*
import java.io.File

class AdjustmentChecks : Instrumentation() {
    private var formats=false
    private var recipeUi = false
    private var cameraRecipes = false
    private var gestures = false
    override fun onCreate(arguments: Bundle?) {
        super.onCreate(arguments)
        formats=arguments?.getString("formats")=="true"
        recipeUi=arguments?.getString("recipeUi")=="true"
        cameraRecipes = arguments?.getString("cameraRecipes")=="true"
        gestures = arguments?.getString("gestures") == "true"
        start()
    }
    override fun onStart() {
        val result = Bundle()
        try {
            if(recipeUi) { verifyEditorGestures(this,true); result.putString("stream","PASS: save recipe, rename, batch vs single JPEG, deletion cancel and confirm"); finish(Activity.RESULT_OK,result); return }
            if(cameraRecipes) { verifyCameraRecipes(this); result.putString("stream","PASS: full scan, refresh, file-pair delete, stale confirmation, persisted recipe and rename"); finish(Activity.RESULT_OK,result); return }
            if (gestures) {
                verifyEditorGestures(this)
                result.putString("stream","PASS: editor frame selection, two-finger zoom, one-finger pan and three JPEG exports")
                finish(Activity.RESULT_OK,result)
                return
            }
            NativeFilmEngine.ensureInitialized(targetContext)
            if(formats) {
                val sources=File(targetContext.filesDir,"check-raw").listFiles().orEmpty()
                check(sources.isNotEmpty())
                val aliases=mapOf("arw" to "IW","rw2" to "AW2")
                for((ext,alias) in aliases) {
                    val source=sources.firstOrNull { it.extension.equals(ext,true) } ?: continue
                    val probe=File.createTempFile("alias_",".$alias",targetContext.cacheDir)
                    try {
                        source.copyTo(probe,true)
                        val h=NativeFilmEngine.decodeRawToHandle(probe,512,true)
                        check(h!=0L && alias.lowercase() in ALL_RAW_EXTS)
                        NativeFilmEngine.releaseHandle(h)
                    } finally { probe.delete() }
                }
                val report=sources.sortedBy { it.name }.map { file ->
                    val thumb=NativeFilmEngine.extractRawThumbnailBitmap(file)
                    val thumbOK=thumb!=null
                    thumb?.recycle()
                    val sizes=listOf(1440,0).map { dim ->
                        val h=NativeFilmEngine.decodeRawToHandle(file,dim,dim!=0)
                        try {
                            val size=NativeFilmEngine.getImageSize(h)
                            if(size==null) "FAIL" else {
                                val b=Bitmap.createBitmap(size.first,size.second,Bitmap.Config.ARGB_8888)
                                try {
                                    check(NativeFilmEngine.render(h,DevelopSettings(),false,b))
                                    if(dim==0) java.io.ByteArrayOutputStream().use {
                                        check(b.compress(Bitmap.CompressFormat.JPEG,90,it) && it.size()>1000)
                                    }
                                } finally { b.recycle() }
                                "${size.first}x${size.second}"
                            }
                        } finally { NativeFilmEngine.releaseHandle(h) }
                    }
                    "${file.name} thumb=$thumbOK $sizes"
                }
                result.putString("stream",report.joinToString("\n"))
                finish(if(report.any { "FAIL" in it || "false" in it }) Activity.RESULT_CANCELED else Activity.RESULT_OK,result)
                return
            }
            fun base(src:Bitmap,a:PhotoAdjustments,face:FaceRegion?):Bitmap {
                val h=NativeFilmEngine.loadBitmapToHandle(src)
                try { return checkNotNull(PhotoEditor.renderSource(h,a,face,false) { raw,out ->
                    NativeFilmEngine.render(raw,DevelopSettings(),true,out)
                }) } finally { NativeFilmEngine.releaseHandle(h) }
            }
            fun reference(src:Bitmap):Bitmap {
                val out=Bitmap.createBitmap(src.width,src.height,Bitmap.Config.ARGB_8888)
                val h=NativeFilmEngine.loadBitmapToHandle(src)
                try { check(NativeFilmEngine.render(h,DevelopSettings(),true,out));return out } finally { NativeFilmEngine.releaseHandle(h) }
            }
            val flat=Bitmap.createBitmap(400,400,Bitmap.Config.ARGB_8888).apply { eraseColor(Color.rgb(150,130,110)) }
            val flatHandle=NativeFilmEngine.loadBitmapToHandle(flat)
            try {
                val region=FaceRegion(.5f,.4f,.2f,.35f,.55f,.65f,.55f)
                fun film(a:PhotoAdjustments,grain:Float)=checkNotNull(PhotoEditor.renderSource(flatHandle,a,region,false) { raw,out ->
                    NativeFilmEngine.render(raw,DevelopSettings(grainScale=grain),false,out)
                })
                val baseline=film(PhotoAdjustments(),2f)
                check(!baseline.sameAs(film(PhotoAdjustments(),0f))) { "Fixture must actually contain film grain" }
                check(baseline.sameAs(film(PhotoAdjustments(smooth=1f,sharpness=1f,slim=.8f,waist=.8f),2f))) {
                    "Retouch modified downstream film grain on a flat base"
                }
            } finally { NativeFilmEngine.releaseHandle(flatHandle); flat.recycle() }
            val image = context.assets.open("weber.jpg").use { BitmapFactory.decodeStream(it) }
            val face = checkNotNull(PhotoEditor.locateFace(targetContext,image)) { "No landmarks on portrait fixture" }
            val options = listOf(PhotoAdjustments(), PhotoAdjustments(smooth=.7f),PhotoAdjustments(slim=.8f))
            val variants = options.map { base(image.copy(Bitmap.Config.ARGB_8888,true),it,face) }
            check(reference(image).sameAs(variants[0]))
            check(!variants[1].sameAs(variants[0]) && !variants[2].sameAs(variants[0]))
            for (i in 1..2) check(variants[i].getPixel(4,4)==variants[0].getPixel(4,4))
            val example=File(targetContext.filesDir,"adjustment-example.jpg")
            if (example.exists()) {
                val input=BitmapFactory.decodeFile(example.path)
                val region=checkNotNull(PhotoEditor.locateFace(targetContext,input))
                val samples=listOf(PhotoAdjustments(),PhotoAdjustments(smooth=.7f,slim=.6f),
                    PhotoAdjustments(waist=.7f,waistX=.48f,waistY=.90f))
                val sheet=Bitmap.createBitmap(input.width*samples.size,input.height,Bitmap.Config.ARGB_8888)
                val canvas=Canvas(sheet)
                samples.forEachIndexed { index,settings ->
                    val b=base(input.copy(Bitmap.Config.ARGB_8888,true),settings,region)
                    canvas.drawBitmap(b,index*input.width.toFloat(),0f,null)
                    b.recycle()
                }
                targetContext.openFileOutput("adjustment-colour-check.jpg",0).use { sheet.compress(Bitmap.CompressFormat.JPEG,94,it) }
                input.recycle(); sheet.recycle()
            }
            val sheet = Bitmap.createBitmap(image.width*3,image.height,Bitmap.Config.ARGB_8888)
            val canvas = Canvas(sheet)
            variants.forEachIndexed { i,b -> canvas.drawBitmap(b,i*image.width.toFloat(),0f,null) }
            targetContext.openFileOutput("portrait-check.jpg",0).use { sheet.compress(Bitmap.CompressFormat.JPEG,94,it) }
            val w=256
            val pattern = Bitmap.createBitmap(w,w,Bitmap.Config.ARGB_8888)
            for(y in 0 until w) for(x in 0 until w) pattern.setPixel(x,y,Color.rgb(x,y,(x xor y)))
            check(PhotoEditor.locateFace(targetContext,pattern)==null)
            val params = listOf(PhotoAdjustments(brilliance=.6f),PhotoAdjustments(shadows=.8f),
                PhotoAdjustments(highlights=-.8f),PhotoAdjustments(sharpness=.7f),PhotoAdjustments(contrast=.6f),
                PhotoAdjustments(vibrance=.8f), PhotoAdjustments(brightness=.6f),PhotoAdjustments(saturation=-.5f),
                PhotoAdjustments(waist=.8f))
            val patternReference=reference(pattern)
            for(p in params) check(!base(pattern.copy(Bitmap.Config.ARGB_8888,true),p,null).sameAs(patternReference)) { p.toString() }
            val anchor=FaceRegion(.5f,.40f,.22f,.34f,.55f,.66f,.55f)
            val lower=base(pattern,PhotoAdjustments(jawTrim=1f),anchor)
            val slim=base(pattern,PhotoAdjustments(slim=1f),anchor)
            check(!slim.sameAs(lower) && !lower.sameAs(patternReference))
            for (x in 0 until w) for(y in 0 until w) {
                if(y<105 || x<24 || x>232 || x in 120..135) {
                    check(slim.getPixel(x,y)==patternReference.getPixel(x,y)) { "protected pixel $x,$y" }
                }
            }
            val crop=base(pattern.copy(Bitmap.Config.ARGB_8888,true),PhotoAdjustments(ratio=.5f,x=1f),null)
            check(crop.width==128 && crop.height==256 && crop.getPixel(10,20)==patternReference.getPixel(10,20))
            val meta = FrameMetadata(cropZoom=2f,cropOffsetX=.8f)
            val frame=FrameRenderer.applyFrame(targetContext,pattern,FilmFrameStyle.ALBUMEN_CARD,meta)
            val centered=FrameRenderer.applyFrame(targetContext,pattern,FilmFrameStyle.ALBUMEN_CARD,FrameMetadata())
            check(!frame.sameAs(centered) && frame.getPixel(0,0)==centered.getPixel(0,0))
            val uri=ExifExporter.saveJpegWithPreferences(targetContext,pattern,null,"adjustment-test","Test",
                prefs=AppPreferences(exportExif=false,writeFilmTag=false,jpegQuality=100),dateStampEnabled=false,
                frameStyle=FilmFrameStyle.ALBUMEN_CARD,frameCropZoom=2f,frameCropOffsetX=.8f).getOrThrow()
            try {
                val decoded=targetContext.contentResolver.openInputStream(uri)!!.use { BitmapFactory.decodeStream(it) }
                check(decoded.width==frame.width && decoded.height==frame.height)
                val x=frame.width/2; val y=frame.height/2
                check(kotlin.math.abs(Color.red(decoded.getPixel(x,y))-Color.red(frame.getPixel(x,y)))<8)
            } finally { targetContext.contentResolver.delete(uri,null,null) }
            result.putString("stream","PASS: neutral identity, face detection, portrait retouch, local warp, nine sliders, anchored crop, fixed frame and JPEG export")
            finish(Activity.RESULT_OK,result)
        } catch(t:Throwable) {
            result.putString("stream",t.stackTraceToString()); finish(Activity.RESULT_CANCELED,result)
        }
    }
}
