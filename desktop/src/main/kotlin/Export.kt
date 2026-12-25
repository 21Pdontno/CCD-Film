package com.lx3.mfilm.export

import com.lx3.mfilm.platform.*
import com.lx3.mfilm.model.*
import com.drew.imaging.ImageMetadataReader
import com.drew.metadata.exif.*
import com.google.gson.*
import java.awt.*
import java.awt.image.BufferedImage
import java.io.File
import java.nio.file.Files
import java.text.SimpleDateFormat
import java.util.Date
import kotlin.math.roundToInt

data class FrameMetadata(val cameraModel:String="",val exifSummary:String="",val filmCode:String="",
    val filmName:String="",val dateText:String="",val customCaption:String="",val showWatermark:Boolean=true,
    val cropOffsetX:Float=0f,val cropOffsetY:Float=0f,val cropZoom:Float=1f,val diyFrame:DiyFrameConfig=DiyFrameConfig())

object FrameRenderer {
    private val info by lazy { Assets.open("frames/frames_meta.json").bufferedReader().use { JsonParser.parseReader(it).asJsonObject } }
    private val overlays=java.util.concurrent.ConcurrentHashMap<String,BufferedImage>()
    private fun cropRect(srcW:Int,srcH:Int,dstW:Int,dstH:Int,meta:FrameMetadata):IntArray {
        val scale=maxOf(dstW.toDouble()/srcW,dstH.toDouble()/srcH)*meta.cropZoom.coerceIn(1f,2.5f)
        val cw=(dstW/scale).roundToInt().coerceIn(1,srcW)
        val ch=(dstH/scale).roundToInt().coerceIn(1,srcH)
        val x=((srcW-cw)*(1-meta.cropOffsetX.coerceIn(-1f,1f))*.5).roundToInt().coerceIn(0,srcW-cw)
        val y=((srcH-ch)*(1-meta.cropOffsetY.coerceIn(-1f,1f))*.5).roundToInt().coerceIn(0,srcH-ch)
        return intArrayOf(x,y,cw,ch)
    }
    private fun sampleDominant(src:BufferedImage):Color {
        var r=0L;var g=0L;var b=0L;var n=0L
        val sx=maxOf(1,src.width/24);val sy=maxOf(1,src.height/24)
        var y=0; while(y<src.height) { var x=0; while(x<src.width) { val c=Color(src.getRGB(x,y)); r+=c.red; g+=c.green; b+=c.blue; n++; x+=sx }; y+=sy }
        if(n==0L) return Color(242,238,230)
        return Color(((r/n)*.24+240*.76).roundToInt().coerceIn(0,255),((g/n)*.24+238*.76).roundToInt().coerceIn(0,255),((b/n)*.24+232*.76).roundToInt().coerceIn(0,255))
    }
    private fun blurBackdrop(src:BufferedImage,outW:Int,outH:Int):BufferedImage {
        val sw=24; val sh=(24.0*outH/maxOf(1,outW)).roundToInt().coerceIn(12,48)
        val tiny=BufferedImage(sw,sh,BufferedImage.TYPE_INT_RGB)
        tiny.createGraphics().apply { setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_BILINEAR); drawImage(src,0,0,sw,sh,null); dispose() }
        val full=BufferedImage(outW,outH,BufferedImage.TYPE_INT_RGB)
        full.createGraphics().apply { setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_BILINEAR); drawImage(tiny,0,0,outW,outH,null); dispose() }
        return full
    }
    private fun detectWindow(ov:BufferedImage):FloatArray {
        val w=ov.width;val h=ov.height;val step=maxOf(1,minOf(w,h)/160)
        var minX=w;var minY=h;var maxX=0;var maxY=0;var found=false
        var y=0; while(y<h) { var x=0; while(x<w) { if(((ov.getRGB(x,y) ushr 24) and 0xFF)<32) { if(x<minX) minX=x; if(y<minY) minY=y; if(x>maxX) maxX=x; if(y>maxY) maxY=y; found=true }; x+=step }; y+=step }
        return if(found && maxX>minX+w/10 && maxY>minY+h/10) floatArrayOf(minX.toFloat()/w,minY.toFloat()/h,maxX.toFloat()/w,maxY.toFloat()/h)
        else floatArrayOf(.08f,.08f,.92f,.82f)
    }
    private fun renderProceduralInstant(src:Bitmap,meta:FrameMetadata,dark:Boolean,wide:Boolean):Bitmap {
        val awt=src.toAwt(); val winW=src.width.coerceIn(720,2600); val winH=if(wide) (winW*.625f).roundToInt() else winW
        val pad=maxOf(24,(winW*.085f).roundToInt()); val bottom=maxOf(64,(winH*if(wide) .26f else .29f).roundToInt())
        val outW=winW+pad*2; val outH=winH+pad+bottom
        val out=BufferedImage(outW,outH,BufferedImage.TYPE_INT_RGB); val g=out.createGraphics()
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_BILINEAR)
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,RenderingHints.VALUE_TEXT_ANTIALIAS_ON)
        g.color=if(dark) Color(22,21,20) else Color(246,243,236); g.fillRect(0,0,outW,outH)
        val cr=cropRect(src.width,src.height,winW,winH,meta)
        g.drawImage(awt,pad,pad,pad+winW,pad+winH,cr[0],cr[1],cr[0]+cr[2],cr[1]+cr[3],null)
        g.color=if(dark) Color(255,255,255,65) else Color(40,35,28,48); g.drawRect(pad,pad,winW,winH)
        if(meta.showWatermark) {
            val label=meta.customCaption.ifBlank { listOf(meta.filmName.ifBlank { meta.filmCode },meta.dateText).filter { it.isNotBlank() }.joinToString("  ·  ") }
            if(label.isNotBlank()) {
                g.color=if(dark) Color(224,212,188,215) else Color(62,57,50,185)
                g.font=Font(Font.SERIF,Font.ITALIC,(bottom*.19f).roundToInt().coerceIn(14,52))
                g.drawString(label,(outW-g.fontMetrics.stringWidth(label))/2,pad+winH+(bottom*.56f).roundToInt())
            }
        }
        g.dispose(); return Bitmap.from(out)
    }
    private fun renderFilm120(src:Bitmap,meta:FrameMetadata):Bitmap {
        val awt=src.toAwt(); val win=src.width.coerceIn(720,2600)
        val padX=maxOf(24,(win*.08f).roundToInt()); val padY=maxOf(48,(win*.135f).roundToInt())
        val outW=win+padX*2; val outH=win+padY*2
        val out=BufferedImage(outW,outH,BufferedImage.TYPE_INT_RGB); val g=out.createGraphics()
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_BILINEAR)
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,RenderingHints.VALUE_TEXT_ANTIALIAS_ON)
        g.color=Color(12,12,11); g.fillRect(0,0,outW,outH)
        val cr=cropRect(src.width,src.height,win,win,meta)
        g.drawImage(awt,padX,padY,padX+win,padY+win,cr[0],cr[1],cr[0]+cr[2],cr[1]+cr[3],null)
        g.color=Color(232,168,66,215); g.font=Font(Font.MONOSPACED,Font.BOLD,(padY*.24f).roundToInt().coerceIn(12,36))
        g.drawString("120   ${meta.filmCode.ifBlank { "PORTRA 400" }.uppercase()}   SAFETY FILM",padX,(padY*.60f).roundToInt())
        val rt=">  6  6A"; g.drawString(rt,outW-padX-g.fontMetrics.stringWidth(rt),(padY*.60f).roundToInt())
        val bt=meta.customCaption.ifBlank { listOf(meta.cameraModel.ifBlank { "6x6 MEDIUM FORMAT" },meta.dateText).filter { it.isNotBlank() }.joinToString("  ·  ") }
        g.drawString(bt.uppercase(),padX,padY+win+(padY*.62f).roundToInt())
        g.dispose(); return Bitmap.from(out)
    }
    private fun renderDarkroomFiled(src:Bitmap,meta:FrameMetadata):Bitmap {
        val awt=src.toAwt(); val side=minOf(src.width,src.height)
        val black=maxOf(12,(side*.036f).roundToInt()); val mat=maxOf(20,(side*.055f).roundToInt())
        val outW=src.width+(black+mat)*2; val outH=src.height+(black+mat)*2
        val out=BufferedImage(outW,outH,BufferedImage.TYPE_INT_RGB); val g=out.createGraphics()
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_BILINEAR)
        g.color=Color(245,242,234); g.fillRect(0,0,outW,outH)
        g.color=Color(15,14,13); g.fillRect(mat,mat,outW-mat*2,outH-mat*2)
        val cr=cropRect(src.width,src.height,src.width,src.height,meta)
        g.drawImage(awt,mat+black,mat+black,outW-mat-black,outH-mat-black,cr[0],cr[1],cr[0]+cr[2],cr[1]+cr[3],null)
        g.dispose(); return Bitmap.from(out)
    }
    /** Rejects UNC paths and any path outside the app-managed `diy_frames/` directory. */
    fun safeCustomPngFile(context: Context, path: String?): File? {
        val trimmed = path?.trim().orEmpty()
        if (trimmed.isBlank()) return null
        if (trimmed.startsWith("\\\\") || trimmed.startsWith("//")) return null
        if (!trimmed.endsWith(".png", ignoreCase = true)) return null
        val allowedRoot = File(context.filesDir, "diy_frames").canonicalFile.toPath()
        val candidate = runCatching { File(trimmed).canonicalFile }.getOrNull() ?: return null
        if (!candidate.toPath().startsWith(allowedRoot)) return null
        return candidate.takeIf { it.isFile }
    }

    private fun renderDiy(context: Context, src:Bitmap, meta:FrameMetadata):Bitmap {
        val cfg=meta.diyFrame; val awt=src.toAwt()
        val safePng = safeCustomPngFile(context, cfg.customPngPath)
        if(safePng!=null) {
            val ov=runCatching { javax.imageio.ImageIO.read(safePng) }.getOrNull()
            if(ov!=null) {
                val win=detectWindow(ov); val wf=(win[2]-win[0]).coerceAtLeast(.2f)
                val sc=(minOf(src.width,3200)/(ov.width*wf)).coerceIn(.45f,3.2f)
                var ow=maxOf(600,(ov.width*sc).roundToInt()); var oh=maxOf(600,(ov.height*sc).roundToInt())
                val dn=minOf(1f,4200f/maxOf(ow,oh)); ow=(ow*dn).roundToInt(); oh=(oh*dn).roundToInt()
                val out=BufferedImage(ow,oh,BufferedImage.TYPE_INT_RGB); val g=out.createGraphics()
                g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_BILINEAR)
                g.color=Color(245,242,236); g.fillRect(0,0,ow,oh)
                val l=(win[0]*ow).roundToInt()-2; val t=(win[1]*oh).roundToInt()-2; val r=(win[2]*ow).roundToInt()+2; val b=(win[3]*oh).roundToInt()+2
                val cr=cropRect(src.width,src.height,r-l,b-t,meta)
                g.drawImage(awt,l,t,r,b,cr[0],cr[1],cr[0]+cr[2],cr[1]+cr[3],null); g.drawImage(ov,0,0,ow,oh,null); g.dispose(); return Bitmap.from(out)
            }
        }
        val side=minOf(src.width,src.height)
        val pad=maxOf(16,(side*cfg.paddingFraction.coerceIn(.02f,.18f)).roundToInt())
        val extraB=if(meta.showWatermark) (side*cfg.bottomBoost.coerceIn(0f,.22f)).roundToInt() else 0
        var outW=src.width+pad*2; var outH=src.height+pad*2+extraB
        if(cfg.aspect.ratio>0f) {
            val cur=outW.toFloat()/outH.toFloat()
            if(cur>cfg.aspect.ratio) outH=(outW/cfg.aspect.ratio).roundToInt() else outW=(outH*cfg.aspect.ratio).roundToInt()
        }
        val out=BufferedImage(outW,outH,BufferedImage.TYPE_INT_RGB); val g=out.createGraphics()
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_BILINEAR)
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,RenderingHints.VALUE_TEXT_ANTIALIAS_ON)
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON)
        val darkText=when(cfg.backdrop) {
            DiyFrameBackdrop.WARM_PAPER -> { g.color=Color(248,245,238); g.fillRect(0,0,outW,outH); true }
            DiyFrameBackdrop.PURE_WHITE -> { g.color=Color.WHITE; g.fillRect(0,0,outW,outH); true }
            DiyFrameBackdrop.CHARCOAL -> { g.color=Color(20,19,18); g.fillRect(0,0,outW,outH); false }
            DiyFrameBackdrop.DOMINANT_TINT -> { g.color=sampleDominant(awt); g.fillRect(0,0,outW,outH); true }
            DiyFrameBackdrop.BLUR_PHOTO -> { g.drawImage(blurBackdrop(awt,outW,outH),0,0,null); g.color=Color(10,10,10,90); g.fillRect(0,0,outW,outH); false }
        }
        val avW=maxOf(100,outW-pad*2); val avH=maxOf(100,outH-pad*2-extraB)
        val fs=minOf(avW.toFloat()/src.width,avH.toFloat()/src.height)
        val dw=(src.width*fs).roundToInt(); val dh=(src.height*fs).roundToInt()
        val l=(outW-dw)/2; val t=pad+(avH-dh)/2; val rad=(minOf(dw,dh)*cfg.cornerRadiusFraction.coerceIn(0f,.08f)*2f).roundToInt()
        if(cfg.showShadow) {
            val off=(side*.012f).roundToInt().coerceIn(4,22)
            g.color=Color(0,0,0,if(darkText) 36 else 95); g.fillRoundRect(l+off/2,t+off,dw,dh,rad,rad)
        }
        val cr=cropRect(src.width,src.height,dw,dh,meta)
        val oldClip=g.clip
        if(rad>1) g.clip=java.awt.geom.RoundRectangle2D.Float(l.toFloat(),t.toFloat(),dw.toFloat(),dh.toFloat(),rad.toFloat(),rad.toFloat())
        g.drawImage(awt,l,t,l+dw,t+dh,cr[0],cr[1],cr[0]+cr[2],cr[1]+cr[3],null)
        g.clip=oldClip
        if(meta.showWatermark) {
            val ft=t+dh; val fh=maxOf(36,outH-ft); val cy=ft+(fh*.54f).roundToInt()
            val ts=(fh*.23f).roundToInt().coerceIn(13,56); val ss=(fh*.16f).roundToInt().coerceIn(10,38)
            val leftTitle=meta.customCaption.ifBlank { if(cfg.showCamera) meta.cameraModel.ifBlank { "CCD-Film" } else "" }
            val leftSub=if(cfg.showFilm) meta.filmName.ifBlank { meta.filmCode }.uppercase() else ""
            val rightTop=if(cfg.showExif) meta.exifSummary else ""
            val rightSub=if(cfg.showDate) meta.dateText else ""
            g.color=if(darkText) Color(28,27,25) else Color(242,239,233); g.font=Font(Font.SERIF,Font.BOLD,ts)
            if(leftTitle.isNotBlank()) g.drawString(leftTitle,l,cy-(ss*.12f).roundToInt())
            g.color=if(darkText) Color(115,110,102) else Color(210,205,196,200); g.font=Font(Font.MONOSPACED,Font.PLAIN,ss)
            if(leftSub.isNotBlank()) g.drawString(leftSub,l,cy+(ss*1.18f).roundToInt())
            if(rightTop.isNotBlank()) g.drawString(rightTop,l+dw-g.fontMetrics.stringWidth(rightTop),cy-(ss*.12f).roundToInt())
            if(rightSub.isNotBlank()) g.drawString(rightSub,l+dw-g.fontMetrics.stringWidth(rightSub),cy+(ss*1.18f).roundToInt())
        }
        g.dispose(); return Bitmap.from(out)
    }
    fun applyFrame(context:Context,src:Bitmap,style:FilmFrameStyle,meta:FrameMetadata):Bitmap {
        return when(style) {
            FilmFrameStyle.NONE -> src
            FilmFrameStyle.POLAROID_BLACK -> renderProceduralInstant(src,meta,dark=true,wide=false)
            FilmFrameStyle.INSTAX_WIDE -> renderProceduralInstant(src,meta,dark=false,wide=true)
            FilmFrameStyle.FILM_120_6X6 -> renderFilm120(src,meta)
            FilmFrameStyle.DARKROOM_FILED -> renderDarkroomFiled(src,meta)
            FilmFrameStyle.BLUR_GLASS -> renderDiy(context,src,meta.copy(diyFrame=DiyFrameConfig(DiyFrameBackdrop.BLUR_PHOTO,DiyFrameAspect.ORIGINAL,.085f,.08f,.025f,true)))
            FilmFrameStyle.DIY_CUSTOM -> renderDiy(context,src,meta)
            else -> applyScannedOrGallery(src,style,meta)
        }
    }
    private fun applyScannedOrGallery(src:Bitmap,style:FilmFrameStyle,meta:FrameMetadata):Bitmap {
        val gallery=style==FilmFrameStyle.GALLERY_EXIF
        val side=minOf(src.width,src.height)
        val border=maxOf(16,(side*.055).toInt())
        var w=src.width+2*border
        var h=src.height+border+if(meta.showWatermark) maxOf(48,(side*.145).toInt()) else border
        var l=border; var t=border; var r=w-border; var b=t+src.height
        val key=style.name.lowercase()
        val overlay=if(gallery) null else {
            val data=info.getAsJsonObject(key)
            val scan=overlays.computeIfAbsent(key) {
                val name=data["file"]?.asString ?: "$key.webp"
                Assets.open("frames/$name").use { checkNotNull(BitmapFactory.decodeStream(it)).toAwt() }
            }
            val scale=(minOf(src.width,3200)/(scan.width*(data["right"].asFloat-data["left"].asFloat))).coerceIn(.45f,3.2f)
            w=maxOf(600,(scan.width*scale).roundToInt())
            h=maxOf(600,(scan.height*scale).roundToInt())
            val down=minOf(1f,4200f/maxOf(w,h))
            w=(w*down).roundToInt(); h=(h*down).roundToInt()
            l=(data["left"].asFloat*w).roundToInt()-2; t=(data["top"].asFloat*h).roundToInt()-2
            r=(data["right"].asFloat*w).roundToInt()+2; b=(data["bottom"].asFloat*h).roundToInt()+2
            scan
        }
        val out=BufferedImage(w,h,BufferedImage.TYPE_INT_RGB)
        val g=out.createGraphics()
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_BILINEAR)
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,RenderingHints.VALUE_TEXT_ANTIALIAS_ON)
        g.color=if(key=="film_35mm" || key=="slide_mount") Color(16,15,14) else Color(248,246,242)
        g.fillRect(0,0,w,h)
        val scale=maxOf((r-l).toDouble()/src.width,(b-t).toDouble()/src.height)*meta.cropZoom.coerceIn(1f,2.5f)
        val cw=((r-l)/scale).roundToInt().coerceIn(1,src.width)
        val ch=((b-t)/scale).roundToInt().coerceIn(1,src.height)
        val x=((src.width-cw)*(1-meta.cropOffsetX.coerceIn(-1f,1f))*.5).roundToInt()
        val y=((src.height-ch)*(1-meta.cropOffsetY.coerceIn(-1f,1f))*.5).roundToInt()
        g.drawImage(src.toAwt(),l,t,r,b,x,y,x+cw,y+ch,null)
        if(overlay!=null) g.drawImage(overlay,0,0,w,h,null)
        if(gallery) {
            g.color=Color(30,28,24,42)
            g.stroke=BasicStroke(maxOf(1f,side*.0018f))
            g.drawRect(l,t,r-l,b-t)
        }
        if(meta.showWatermark && key != "film_35mm") {
            if(gallery) {
                val footerTop=b.toFloat()
                val padBottom=(h-b).toFloat()
                val centerY=footerTop+padBottom*.52f
                val titleSize=(padBottom*.22f).coerceIn(12f,64f)
                val subSize=(padBottom*.165f).coerceIn(10f,48f)
                val leftTitle=meta.customCaption.ifBlank { meta.cameraModel.ifBlank { "CCD-Film" } }
                val leftSub=meta.filmName.ifBlank { meta.filmCode }.uppercase()
                val rightTop=meta.exifSummary.ifBlank { meta.filmCode }

                g.color=Color(26,25,23)
                g.font=Font(Font.SERIF,Font.BOLD,titleSize.roundToInt())
                g.drawString(leftTitle,border,(centerY-subSize*.15f).roundToInt())

                g.color=Color(112,108,100)
                g.font=Font(Font.MONOSPACED,Font.PLAIN,subSize.roundToInt())
                g.drawString(leftSub,border,(centerY+subSize*1.15f).roundToInt())

                val rightTopW=g.fontMetrics.stringWidth(rightTop)
                g.drawString(rightTop,w-border-rightTopW,(centerY-subSize*.15f).roundToInt())

                if(meta.dateText.isNotBlank()) {
                    g.color=Color(154,148,138)
                    val dateW=g.fontMetrics.stringWidth(meta.dateText)
                    g.drawString(meta.dateText,w-border-dateW,(centerY+subSize*1.15f).roundToInt())
                }
            } else {
                val chinH=h-b
                if(chinH>32) {
                    val label=meta.customCaption.ifBlank {
                        if(key=="slide_mount") meta.cameraModel.ifBlank { meta.filmCode }
                        else listOf(meta.filmName.ifBlank { meta.filmCode },meta.dateText).filter { it.isNotBlank() }.joinToString("  ·  ")
                    }
                    if(label.isNotBlank()) {
                        val isSlide=key=="slide_mount"
                        val isAlbumen=key=="albumen_card"
                        val ratio=when { isAlbumen -> .24; isSlide -> .14; else -> .16 }
                        g.color=if(isSlide) Color(52,48,42,175) else Color(62,57,50,185)
                        g.font=Font(if(isSlide) Font.MONOSPACED else Font.SERIF, if(isSlide) Font.PLAIN else Font.ITALIC, (chinH*ratio).toInt().coerceIn(12,52))
                        val baseline=b+(chinH*if(isSlide) .54 else .56).toInt()
                        g.drawString(label,(w-g.fontMetrics.stringWidth(label))/2,baseline)
                    }
                }
            }
        }
        g.dispose()
        return Bitmap.from(out)
    }
}

data class ParsedPhotoMeta(val cameraModel:String,val exifSummary:String,val dateText:String)

object ExifExporter {
    fun extractAllMeta(file:File?,format:DateStampFormat):ParsedPhotoMeta {
        if(file==null || !file.isFile) return ParsedPhotoMeta("","","")
        val m=meta(file)
        val cam=m?.getFirstDirectoryOfType(ExifIFD0Directory::class.java)?.getString(272).orEmpty()
        val sub=m?.getFirstDirectoryOfType(ExifSubIFDDirectory::class.java)
        val exif=if(sub==null) "" else listOfNotNull(sub.getDescription(37386),sub.getDescription(33437),sub.getDescription(33434),
            sub.getInteger(34855)?.let { "ISO $it" }).joinToString(" · ")
        val date=sub?.dateOriginal ?: Date(file.lastModified())
        val dateText=SimpleDateFormat(if(format==DateStampFormat.FULL_DOT) "yyyy.MM.dd" else "''yy MM dd").format(date)
        return ParsedPhotoMeta(cam,exif,dateText)
    }
    private fun meta(file:File)=runCatching { ImageMetadataReader.readMetadata(file) }.getOrNull()
    fun extractCameraModelLabel(file:File)=meta(file)?.getFirstDirectoryOfType(ExifIFD0Directory::class.java)?.getString(272).orEmpty()
    fun extractExifSummary(file:File):String {
        val sub=meta(file)?.getFirstDirectoryOfType(ExifSubIFDDirectory::class.java) ?: return ""
        return listOfNotNull(sub.getDescription(37386),sub.getDescription(33437),sub.getDescription(33434),
            sub.getInteger(34855)?.let { "ISO $it" }).joinToString(" · ")
    }
    fun extractCaptureDateText(file:File,format:DateStampFormat):String {
        val date=meta(file)?.getFirstDirectoryOfType(ExifSubIFDDirectory::class.java)?.dateOriginal ?: Date(file.lastModified())
        return SimpleDateFormat(if(format==DateStampFormat.FULL_DOT) "yyyy.MM.dd" else "''yy MM dd").format(date)
    }
    fun drawDateStamp(bitmap:Bitmap,text:String) {
        val img=bitmap.toAwt()
        val g=img.createGraphics()
        g.font=Font(Font.MONOSPACED,Font.BOLD,maxOf(12,img.width/29))
        g.color=Color(255,151,70)
        g.drawString(text,img.width-g.fontMetrics.stringWidth(text)-img.width/22,img.height-img.height/17)
        g.dispose(); bitmap.setImage(img)
    }
    fun writeJpegWithExif(bitmap:Bitmap,sourceFile:File?,dst:File,quality:Int,keepExif:Boolean,filmTag:String) {
        dst.parentFile?.mkdirs()
        val awt=bitmap.toAwt()
        val rgb=BufferedImage(awt.width,awt.height,BufferedImage.TYPE_INT_RGB).apply {
            createGraphics().apply { drawImage(awt,0,0,null); dispose() }
        }
        val rawBytes=java.io.ByteArrayOutputStream().use { baos ->
            javax.imageio.ImageIO.createImageOutputStream(baos).use { ios ->
                val writer=javax.imageio.ImageIO.getImageWritersByFormatName("jpeg").next()
                try {
                    writer.output=ios
                    val param=writer.defaultWriteParam.apply {
                        compressionMode=javax.imageio.ImageWriteParam.MODE_EXPLICIT
                        compressionQuality=(quality.coerceIn(50,100)/100f)
                    }
                    writer.write(null,javax.imageio.IIOImage(rgb,null,null),param)
                } finally { writer.dispose() }
            }
            baos.toByteArray()
        }
        val tmp=File.createTempFile("ccd_",".part",dst.parentFile)
        try {
            val outputSet=if(keepExif || filmTag.isNotBlank()) buildExifOutputSet(sourceFile,keepExif,filmTag) else null
            if(outputSet!=null) {
                val wroteExif = runCatching {
                    tmp.outputStream().buffered().use { out ->
                        org.apache.commons.imaging.formats.jpeg.exif.ExifRewriter()
                            .updateExifMetadataLossless(rawBytes,out,outputSet)
                    }
                }.isSuccess
                if (!wroteExif) tmp.writeBytes(rawBytes)
            } else {
                tmp.writeBytes(rawBytes)
            }
            check(tmp.length()>0L) { "JPEG 编码输出为空" }
            Files.move(tmp.toPath(),dst.toPath(),java.nio.file.StandardCopyOption.REPLACE_EXISTING)
        } finally { tmp.delete() }
    }
    private fun buildExifOutputSet(sourceFile:File?,keepExif:Boolean,filmTag:String):org.apache.commons.imaging.formats.tiff.write.TiffOutputSet? {
        val out=org.apache.commons.imaging.formats.tiff.write.TiffOutputSet()
        var wrote=false
        if(keepExif && sourceFile!=null && sourceFile.isFile) {
            runCatching {
                val srcMeta=org.apache.commons.imaging.Imaging.getMetadata(sourceFile)
                val srcExif=(srcMeta as? org.apache.commons.imaging.formats.jpeg.JpegImageMetadata)?.exif
                    ?: (srcMeta as? org.apache.commons.imaging.formats.tiff.TiffImageMetadata)
                if(srcExif!=null) {
                    val copied=srcExif.outputSet
                    copied.rootDirectory?.removeField(org.apache.commons.imaging.formats.tiff.constants.TiffTagConstants.TIFF_TAG_ORIENTATION)
                    copied.orCreateRootDirectory.add(org.apache.commons.imaging.formats.tiff.constants.TiffTagConstants.TIFF_TAG_ORIENTATION,1.toShort())
                    if(filmTag.isNotBlank()) {
                        copied.orCreateRootDirectory.removeField(org.apache.commons.imaging.formats.tiff.constants.TiffTagConstants.TIFF_TAG_IMAGE_DESCRIPTION)
                        copied.orCreateRootDirectory.add(org.apache.commons.imaging.formats.tiff.constants.TiffTagConstants.TIFF_TAG_IMAGE_DESCRIPTION,filmTag)
                    }
                    return copied
                }
                val m=meta(sourceFile)
                val ifd0=m?.getFirstDirectoryOfType(ExifIFD0Directory::class.java)
                val sub=m?.getFirstDirectoryOfType(ExifSubIFDDirectory::class.java)
                val rootDir=out.orCreateRootDirectory
                ifd0?.getString(271)?.let { rootDir.add(org.apache.commons.imaging.formats.tiff.constants.TiffTagConstants.TIFF_TAG_MAKE,it); wrote=true }
                ifd0?.getString(272)?.let { rootDir.add(org.apache.commons.imaging.formats.tiff.constants.TiffTagConstants.TIFF_TAG_MODEL,it); wrote=true }
                ifd0?.getString(306)?.let { rootDir.add(org.apache.commons.imaging.formats.tiff.constants.TiffTagConstants.TIFF_TAG_DATE_TIME,it); wrote=true }
                val exifDir=out.orCreateExifDirectory
                sub?.getString(36867)?.let { exifDir.add(org.apache.commons.imaging.formats.tiff.constants.ExifTagConstants.EXIF_TAG_DATE_TIME_ORIGINAL,it); wrote=true }
                sub?.getString(36868)?.let { exifDir.add(org.apache.commons.imaging.formats.tiff.constants.ExifTagConstants.EXIF_TAG_DATE_TIME_DIGITIZED,it); wrote=true }
                sub?.getInteger(34855)?.let { exifDir.add(org.apache.commons.imaging.formats.tiff.constants.ExifTagConstants.EXIF_TAG_ISO,it.toShort()); wrote=true }
                sub?.getRational(33434)?.let { exifDir.add(org.apache.commons.imaging.formats.tiff.constants.ExifTagConstants.EXIF_TAG_EXPOSURE_TIME,org.apache.commons.imaging.common.RationalNumber(it.numerator.toInt(),it.denominator.toInt())); wrote=true }
                sub?.getRational(33437)?.let { exifDir.add(org.apache.commons.imaging.formats.tiff.constants.ExifTagConstants.EXIF_TAG_FNUMBER,org.apache.commons.imaging.common.RationalNumber(it.numerator.toInt(),it.denominator.toInt())); wrote=true }
                sub?.getRational(37386)?.let { exifDir.add(org.apache.commons.imaging.formats.tiff.constants.ExifTagConstants.EXIF_TAG_FOCAL_LENGTH,org.apache.commons.imaging.common.RationalNumber(it.numerator.toInt(),it.denominator.toInt())); wrote=true }
            }
        }
        val rootDir=out.orCreateRootDirectory
        rootDir.removeField(org.apache.commons.imaging.formats.tiff.constants.TiffTagConstants.TIFF_TAG_ORIENTATION)
        rootDir.add(org.apache.commons.imaging.formats.tiff.constants.TiffTagConstants.TIFF_TAG_ORIENTATION,1.toShort())
        if(filmTag.isNotBlank()) {
            rootDir.removeField(org.apache.commons.imaging.formats.tiff.constants.TiffTagConstants.TIFF_TAG_IMAGE_DESCRIPTION)
            rootDir.add(org.apache.commons.imaging.formats.tiff.constants.TiffTagConstants.TIFF_TAG_IMAGE_DESCRIPTION,filmTag)
            wrote=true
        }
        return if(wrote) out else null
    }
    fun writePng(bitmap:Bitmap,dst:File,filmTag:String="") {
        dst.parentFile?.mkdirs()
        val awt=bitmap.toAwt()
        val rgb=BufferedImage(awt.width,awt.height,BufferedImage.TYPE_INT_RGB).apply {
            createGraphics().apply { drawImage(awt,0,0,null); dispose() }
        }
        val tmp=File.createTempFile("ccd_",".part",dst.parentFile)
        try {
            javax.imageio.ImageIO.createImageOutputStream(tmp).use { ios ->
                val writer=javax.imageio.ImageIO.getImageWritersByFormatName("png").next()
                try {
                    writer.output=ios
                    val meta=if(filmTag.isNotBlank()) runCatching {
                        val param=writer.defaultWriteParam
                        val m=writer.getDefaultImageMetadata(javax.imageio.ImageTypeSpecifier.createFromBufferedImageType(rgb.type),param)
                        val fmt="javax_imageio_png_1.0"
                        val root=m.getAsTree(fmt) as org.w3c.dom.Element
                        val doc=root.ownerDocument
                        val textNode=doc.createElement("iTXt")
                        val entry=doc.createElement("iTXtEntry")
                        entry.setAttribute("keyword","Software")
                        entry.setAttribute("compressionFlag","FALSE")
                        entry.setAttribute("compressionMethod","0")
                        entry.setAttribute("languageTag","")
                        entry.setAttribute("translatedKeyword","")
                        entry.setAttribute("text","CCD-Film ($filmTag)")
                        textNode.appendChild(entry)
                        root.appendChild(textNode)
                        m.setFromTree(fmt,root)
                        m
                    }.getOrNull() else null
                    writer.write(null,javax.imageio.IIOImage(rgb,null,meta),null)
                } finally { writer.dispose() }
            }
            check(tmp.length()>0L) { "PNG 编码输出为空" }
            Files.move(tmp.toPath(),dst.toPath(),java.nio.file.StandardCopyOption.REPLACE_EXISTING)
        } finally { tmp.delete() }
    }
    fun saveJpegWithPreferences(context:Context,bitmap:Bitmap,sourceFile:File,baseName:String,filmName:String,
        filmCode:String,prefs:AppPreferences,dateStampEnabled:Boolean,frameStyle:FilmFrameStyle,frameCaption:String="",
        showFrameWatermark:Boolean=true,frameCropOffsetX:Float=0f,frameCropOffsetY:Float=0f,frameCropZoom:Float=1f,
        diyFrame:DiyFrameConfig=DiyFrameConfig(),subFolder:String=""):Result<Uri> = runCatching {
        val m=extractAllMeta(sourceFile,prefs.dateStampFormat)
        if(dateStampEnabled) drawDateStamp(bitmap,m.dateText)
        val out=FrameRenderer.applyFrame(context,bitmap,frameStyle,FrameMetadata(m.cameraModel,
            m.exifSummary,filmCode,filmName,m.dateText,frameCaption,showFrameWatermark,frameCropOffsetX,frameCropOffsetY,frameCropZoom,diyFrame))
        fun clean(s:String)=s.filter { it.isLetterOrDigit() || it in " _-." }.trim(' ','.').take(90)
        val dir=File(outputRoot,clean(subFolder)).canonicalFile
        require(dir.toPath().startsWith(outputRoot.canonicalFile.toPath()))
        dir.mkdirs()
        val dst=File(dir,clean(baseName)+"_"+System.currentTimeMillis()+"."+prefs.exportFormat.extension)
        if(prefs.exportFormat==ExportFormat.PNG) {
            writePng(out,dst,if(prefs.writeFilmTag) filmName else "")
        } else {
            writeJpegWithExif(out,sourceFile,dst,prefs.jpegQuality,prefs.exportExif,if(prefs.writeFilmTag) filmName else "")
        }
        Uri(dst.path)
    }
}
