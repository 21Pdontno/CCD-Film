package com.lx3.mfilm

import android.app.Instrumentation
import java.io.File
import com.lx3.mfilm.usb.CameraUsbManager
import com.lx3.mfilm.settings.RecipeStore
import com.lx3.mfilm.model.*
import kotlinx.coroutines.runBlocking

internal fun verifyCameraRecipes(test: Instrumentation) = runBlocking {
    val ctx=test.targetContext
    check(android.os.Build.MODEL.contains("sdk") || android.os.Build.FINGERPRINT.contains("generic"))
    val manager=CameraUsbManager(ctx)
    check(manager.findCandidateCameraDevice()==null)
    val id="RecipeCheck"+System.nanoTime()
    val fixture=File(ctx.filesDir,"LX3_SIM_OTG/DCIM/$id")
    val files=mutableListOf<File>()
    fun add(path:String):File {
        val f=File(fixture,path);f.parentFile!!.mkdirs();f.writeBytes(byteArrayOf(1,2,3));files.add(f);return f
    }
    try {
        val keep=add("A/B/C/D/100_PANA/SAME.JPG")
        val jpg=add("other/100_PANA/SAME.JPG")
        val raw=add("other/100_PANA/SAME.RW2")
        val mov=add("other/100_PANA/SAME.MOV")
        val sibling=add("other/100_PANA/MOVIE.JPG")
        add("other/100_PANA/MOVIE.MOV")
        manager.connectAndScan()
        fun found()=manager.photos.value.filter { it.folderName.contains(id) }
        check(found().size==3 && found().count { it.baseName=="SAME" }==2)
        val previous=found().single { it.hasRaw }
        val newest=add("Z/NEW.JPG");newest.setLastModified(System.currentTimeMillis()+60_000)
        manager.refresh()
        check(found().size==4 && found().first().baseName=="NEW")
        check(manager.deleteSelection(listOf(previous)).removed==0 && jpg.exists())
        raw.appendBytes(byteArrayOf(4))
        val replaced=manager.deleteSelection(listOf(found().single { it.hasRaw }))
        check(replaced.removed==0 && replaced.failed==2 && jpg.exists() && raw.exists())
        manager.refresh()
        val confirmed=found().filter { it.hasRaw || it.baseName=="NEW" }
        val result=manager.deleteSelection(confirmed)
        check(result.removed==3 && result.failed==0)
        check(!jpg.exists() && !raw.exists() && !newest.exists() && keep.exists() && mov.exists() && sibling.exists())
        manager.refresh(); check(found().size==2)
        val store=RecipeStore(ctx)
        val settings=DevelopSettings(filmIndex=5,printPaper=PrintPaperProfile.FUJI_DEEP_MATTE,exposureEv=.63f,
            adjustments=PhotoAdjustments(ratio=1f,frameX=.8f,waist=.2f,smooth=.3f),frameStyle=FilmFrameStyle.ALBUMEN_CARD)
        store.save(id,settings,null)
        val stored=RecipeStore(ctx).list().single { it.name==id }
        check(stored.settings==settings && runCatching { store.save(id,settings,null) }.isFailure)
        val engine=com.lx3.mfilm.nativebridge.NativeFilmEngine
        engine.ensureInitialized(ctx)
        fun cube(reverse:Boolean)=buildString {
            appendLine("LUT_3D_SIZE 2")
            for(b in 0..1) for(g in 0..1) for(r in 0..1)
                appendLine(if(reverse) "${1-r} ${1-g} ${1-b}" else "$r $g $b")
        }.toByteArray()
        val handle=engine.loadBitmapToHandle(android.graphics.Bitmap.createBitmap(32,32,android.graphics.Bitmap.Config.ARGB_8888).apply { eraseColor(android.graphics.Color.rgb(50,120,200)) })
        try {
            val custom=DevelopSettings(filmIndex=-1,grainScale=0f)
            fun pixels(key:String?):android.graphics.Bitmap {
                val out=android.graphics.Bitmap.createBitmap(32,32,android.graphics.Bitmap.Config.ARGB_8888)
                check(engine.renderRecipe(ctx,key,handle,custom,out));return out
            }
            engine.loadCustomCube(cube(false)).getOrThrow()
            val key=engine.storeActiveCube(ctx)
            val first=pixels(null)
            engine.loadCustomCube(cube(true)).getOrThrow()
            val second=pixels(null)
            check(!second.sameAs(first) && pixels(key).sameAs(first) && pixels(null).sameAs(second))
        } finally { engine.releaseHandle(handle) }
        store.rename(stored.id,id+"Renamed")
        check(RecipeStore(ctx).list().single { it.id==stored.id }.name==id+"Renamed")
        ctx.getSharedPreferences("film_recipes_v1",0).edit().remove(stored.id).commit()
    } finally {
        manager.unregister()
        files.forEach { it.delete() }
        fixture.walkBottomUp().filter { it.isDirectory }.forEach { it.delete() }
    }
}
