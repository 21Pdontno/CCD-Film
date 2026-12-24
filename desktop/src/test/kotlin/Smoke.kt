import com.lx3.mfilm.platform.*
import com.lx3.mfilm.nativebridge.*
import com.lx3.mfilm.usb.CameraUsbManager
import com.lx3.mfilm.export.*
import com.lx3.mfilm.model.*
import com.lx3.mfilm.ui.MainViewModel
import java.io.File
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import javax.imageio.ImageIO

fun main(args:Array<String>)=runBlocking {
    val dir=File(args[0])
    val portrait=File(args[1])
    val ctx=desktopContext
    NativeFilmEngine.ensureInitialized(ctx)
    val camera=CameraUsbManager(ctx)
    args.getOrNull(2)?.let { card ->
        val start=System.nanoTime()
        camera.connectSafTree(Uri(File(card).absolutePath))
        val catalog=camera.photos.value
        check(catalog.isNotEmpty())
        println("Card index only: rows="+catalog.size+" raw="+catalog.count { it.rawPath!=null }+
            " JPEG/raster="+catalog.count { it.jpgPath!=null }+" elapsed(ms)="+(System.nanoTime()-start)/1_000_000)
    }
    camera.connectSafTree(Uri(dir.absolutePath))
    val photos=camera.photos.value
    check(photos.isNotEmpty())
    photos.forEach { photo ->
        val (file,raw)=checkNotNull(camera.materializePhotoFile(photo,true))
        check(raw && camera.loadThumbnail(photo)!=null) { photo.toString() }
        val h=NativeFilmEngine.decodeRawToHandle(file,0,false)
        try {
            val (w,height)=checkNotNull(NativeFilmEngine.getImageSize(h)) { file.name }
            val bmp=Bitmap(w,height)
            check(NativeFilmEngine.render(h,DevelopSettings(),false,bmp))
            println("${file.name}: $w x $height")
        } finally { NativeFilmEngine.releaseHandle(h) }
    }
    File(dir.parentFile,"raster").listFiles().orEmpty().forEach { file ->
        val full=checkNotNull(CameraUsbManager.decodeOrientedSampledBitmap(file,0)) { file.name }
        val preview=checkNotNull(CameraUsbManager.decodeOrientedSampledBitmap(file,360)) { file.name }
        check(full.width==820 && preview.width<full.width)
        println("Raster: "+file.extension)
    }
    val src=checkNotNull(CameraUsbManager.decodeOrientedSampledBitmap(portrait,1280))
    val face=checkNotNull(PhotoEditor.locateFace(ctx,src))
    check(face.contour.size==34)
    println("Face mesh OK")
    val handle=NativeFilmEngine.loadBitmapToHandle(src)
    try {
        fun warp(a:PhotoAdjustments)=checkNotNull(PhotoEditor.renderSource(handle,a,face,false) { id,out ->
            NativeFilmEngine.render(id,DevelopSettings(),true,out)
        }).toAwt()
        val original=warp(PhotoAdjustments())
        val corrected=warp(PhotoAdjustments(slim=.65f,jawTrim=.3f))
        val strong=warp(PhotoAdjustments(slim=1f,jawTrim=1f))
        for(i in 0..4) {
            val x=(face.contour[i*2]*src.width).toInt()
            val y=(face.contour[i*2+1]*src.height).toInt()
            check(original.getRGB(x,y)==strong.getRGB(x,y)) { "Feature shifted at $i" }
        }
        val radius=(face.eyeSpan*src.width*1.7).toInt()
        val x=(face.x*src.width).toInt()-radius
        val y=(face.y*src.height).toInt()-radius/2
        val sheet=java.awt.image.BufferedImage(960,320,java.awt.image.BufferedImage.TYPE_INT_RGB)
        val g=sheet.createGraphics()
        listOf(original,corrected,strong).forEachIndexed { index,b ->
            g.drawImage(b,index*320,0,(index+1)*320,320,x,y,x+radius*2,y+radius*2,null)
        }
        g.dispose()
        ImageIO.write(sheet,"png",File(dataRoot,"portrait.png"))
    } finally { NativeFilmEngine.releaseHandle(handle) }
    for(style in FilmFrameStyle.entries) {
        val out=FrameRenderer.applyFrame(ctx,src,style,FrameMetadata())
        check(out.width>0 && out.height>0)
    }
    val vm=MainViewModel(ctx, autoConnect=false)
    withTimeout(80000) {
        withContext(Dispatchers.Main) { vm.openLocalUri(Uri(portrait.path)) }
        val first=vm.editorState.first { it.previewBitmap!=null && !it.detectingFace }
        check(first.face!=null)
        withContext(Dispatchers.Main) {
            vm.updateSettings { it.copy(adjustments=PhotoAdjustments(slim=.75f,jawTrim=.3f)) }
        }
        val second=vm.editorState.first { it.previewBitmap!=null && it.previewBitmap!==first.previewBitmap }
        check(!first.previewBitmap!!.rgba().contentEquals(second.previewBitmap!!.rgba()))
        withContext(Dispatchers.Main) { vm.exportCurrentPhoto() }
        val path=vm.lastExportedUri.first { it!=null }!!.path
        check(ImageIO.read(File(path)).width==ImageIO.read(portrait).width)
        println("Full portrait JPEG $path")
        val pair=File(dataRoot,"pair").apply { mkdirs() }
        File(pair,"fallback.RW2").writeText("invalid")
        portrait.copyTo(File(pair,"fallback.JPG"),true)
        vm.usbManager.connectSafTree(Uri(pair.path))
        withContext(Dispatchers.Main) { vm.openCameraPhoto(vm.usbPhotos.value.single()) }
        val fallback=vm.editorState.first { it.activePhoto?.baseName=="fallback" && it.previewBitmap!=null && !it.detectingFace }
        check(!fallback.isRawPipeline)
        println("Pair fallback OK")
    }
    vm.onCleared()
    println("PASS")
}
