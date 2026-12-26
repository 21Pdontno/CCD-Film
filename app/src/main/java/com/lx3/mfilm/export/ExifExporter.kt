package com.lx3.mfilm.export

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.exifinterface.media.ExifInterface
import com.lx3.mfilm.model.AppPreferences
import com.lx3.mfilm.model.DateStampFormat
import com.lx3.mfilm.model.DiyFrameConfig
import com.lx3.mfilm.model.ExportFormat
import com.lx3.mfilm.model.FilmFrameStyle
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

data class ParsedPhotoMeta(
    val cameraModel: String,
    val exifSummary: String,
    val dateText: String
)

object ExifExporter {

    fun extractAllMeta(file: File?, format: DateStampFormat): ParsedPhotoMeta {
        if (file == null || !file.exists()) return ParsedPhotoMeta("", "", "")
        return runCatching {
            val exif = ExifInterface(file.absolutePath)
            val model = exif.getAttribute(ExifInterface.TAG_MODEL)?.trim().orEmpty()
            val make = exif.getAttribute(ExifInterface.TAG_MAKE)?.trim().orEmpty()
            val cam = when {
                model.isNotEmpty() && make.isNotEmpty() && !model.startsWith(make, ignoreCase = true) -> "$make $model"
                model.isNotEmpty() -> model
                else -> make
            }
            val parts = mutableListOf<String>()
            exif.getAttributeDouble(ExifInterface.TAG_FOCAL_LENGTH, -1.0).takeIf { it > 0.0 }?.let { fl ->
                parts.add("${fl.toInt()}mm")
            }
            exif.getAttributeDouble(ExifInterface.TAG_F_NUMBER, -1.0).takeIf { it > 0.0 }?.let { f ->
                parts.add("f/${String.format(Locale.US, "%.1f", f).removeSuffix(".0")}")
            }
            exif.getAttributeDouble(ExifInterface.TAG_EXPOSURE_TIME, -1.0).takeIf { it > 0.0 }?.let { et ->
                if (et < 0.5) parts.add("1/${(1.0 / et).toInt().coerceAtLeast(1)}s")
                else parts.add("${String.format(Locale.US, "%.1f", et)}s")
            }
            exif.getAttribute(ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY)?.let { iso ->
                parts.add("ISO $iso")
            }
            val rawDate = exif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL)
                ?: exif.getAttribute(ExifInterface.TAG_DATETIME)
            val date = if (!rawDate.isNullOrBlank() && Regex("^\\d{4}:\\d{2}:\\d{2}").containsMatchIn(rawDate)) {
                val yy = rawDate.substring(2, 4)
                val yyyy = rawDate.substring(0, 4)
                val mm = rawDate.substring(5, 7)
                val dd = rawDate.substring(8, 10)
                if (format == DateStampFormat.FULL_DOT) "$yyyy.$mm.$dd" else "'$yy $mm $dd"
            } else {
                val cal = java.util.Calendar.getInstance().apply { timeInMillis = file.lastModified() }
                val yyyy = cal.get(java.util.Calendar.YEAR)
                val yy = yyyy % 100
                val mm = cal.get(java.util.Calendar.MONTH) + 1
                val dd = cal.get(java.util.Calendar.DAY_OF_MONTH)
                if (format == DateStampFormat.FULL_DOT) String.format(Locale.US, "%04d.%02d.%02d", yyyy, mm, dd)
                else String.format(Locale.US, "'%02d %02d %02d", yy, mm, dd)
            }
            ParsedPhotoMeta(cam, parts.joinToString(" · "), date)
        }.getOrElse { ParsedPhotoMeta("", "", "") }
    }

    private val PRESERVED_EXIF_TAGS = listOf(
        ExifInterface.TAG_MAKE,
        ExifInterface.TAG_MODEL,
        ExifInterface.TAG_DATETIME,
        ExifInterface.TAG_DATETIME_ORIGINAL,
        ExifInterface.TAG_DATETIME_DIGITIZED,
        ExifInterface.TAG_EXPOSURE_TIME,
        ExifInterface.TAG_F_NUMBER,
        ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY,
        ExifInterface.TAG_FOCAL_LENGTH,
        ExifInterface.TAG_FOCAL_LENGTH_IN_35MM_FILM,
        ExifInterface.TAG_EXPOSURE_BIAS_VALUE,
        ExifInterface.TAG_METERING_MODE,
        ExifInterface.TAG_WHITE_BALANCE,
        ExifInterface.TAG_FLASH,
        ExifInterface.TAG_LENS_MAKE,
        ExifInterface.TAG_LENS_MODEL,
        ExifInterface.TAG_GPS_LATITUDE,
        ExifInterface.TAG_GPS_LATITUDE_REF,
        ExifInterface.TAG_GPS_LONGITUDE,
        ExifInterface.TAG_GPS_LONGITUDE_REF,
        ExifInterface.TAG_GPS_ALTITUDE,
        ExifInterface.TAG_GPS_ALTITUDE_REF
    )

    fun extractCameraModelLabel(sourceFile: File?): String {
        if (sourceFile == null || !sourceFile.exists()) return ""
        return runCatching {
            val exif = ExifInterface(sourceFile.absolutePath)
            val make = exif.getAttribute(ExifInterface.TAG_MAKE)?.trim().orEmpty()
            val model = exif.getAttribute(ExifInterface.TAG_MODEL)?.trim().orEmpty()
            when {
                model.isNotEmpty() && make.isNotEmpty() && model.startsWith(make, ignoreCase = true) -> model
                model.isNotEmpty() && make.isNotEmpty() -> "$make $model"
                model.isNotEmpty() -> model
                make.isNotEmpty() -> make
                else -> ""
            }
        }.getOrDefault("")
    }

    fun extractExifSummary(sourceFile: File?): String {
        if (sourceFile == null || !sourceFile.exists()) return ""
        return runCatching {
            val exif = ExifInterface(sourceFile.absolutePath)
            val parts = mutableListOf<String>()

            val fl35 = exif.getAttributeInt(ExifInterface.TAG_FOCAL_LENGTH_IN_35MM_FILM, 0)
            if (fl35 > 0) {
                parts += "${fl35}mm"
            } else {
                val fl = exif.getAttributeDouble(ExifInterface.TAG_FOCAL_LENGTH, 0.0)
                if (fl > 0.0) parts += "${fl.roundToInt()}mm"
            }

            val fNum = exif.getAttributeDouble(ExifInterface.TAG_F_NUMBER, 0.0)
            if (fNum > 0.0) {
                parts += String.format(Locale.US, "f/%.1f", fNum).removeSuffix(".0")
            }

            val exp = exif.getAttributeDouble(ExifInterface.TAG_EXPOSURE_TIME, 0.0)
            if (exp > 0.0) {
                parts += if (exp < 0.5) {
                    "1/${(1.0 / exp).roundToInt()}s"
                } else {
                    val formatted = String.format(Locale.US, "%.1f", exp).removeSuffix(".0")
                    "${formatted}s"
                }
            }

            val iso = exif.getAttribute(ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY)?.trim()
            if (!iso.isNullOrEmpty()) {
                parts += "ISO $iso"
            }
            parts.joinToString(" · ")
        }.getOrDefault("")
    }

    fun extractCaptureDateText(sourceFile: File?, format: DateStampFormat): String {
        val rawDate = runCatching {
            if (sourceFile != null && sourceFile.exists()) {
                val exif = ExifInterface(sourceFile.absolutePath)
                exif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL)
                    ?: exif.getAttribute(ExifInterface.TAG_DATETIME)
            } else null
        }.getOrNull()

        if (rawDate != null && rawDate.length >= 10 && rawDate[4] == ':' && rawDate[7] == ':') {
            val yyyy = rawDate.substring(0, 4)
            val yy = rawDate.substring(2, 4)
            val mm = rawDate.substring(5, 7)
            val dd = rawDate.substring(8, 10)
            return when (format) {
                DateStampFormat.CLASSIC_SHORT -> "'$yy $mm $dd"
                DateStampFormat.FULL_DOT -> "$yyyy.$mm.$dd"
            }
        }
        val now = Date()
        return when (format) {
            DateStampFormat.CLASSIC_SHORT -> SimpleDateFormat("''yy MM dd", Locale.US).format(now)
            DateStampFormat.FULL_DOT -> SimpleDateFormat("yyyy.MM.dd", Locale.US).format(now)
        }
    }

    // Classic analog quartz data-back glowing orange date stamp
    fun drawDateStamp(bitmap: Bitmap, dateText: String) {
        if (dateText.isBlank()) return
        val canvas = Canvas(bitmap)
        val shortSide = minOf(bitmap.width, bitmap.height).toFloat()
        val textSize = (shortSide * 0.038f).coerceAtLeast(14f)
        val marginX = shortSide * 0.045f
        val marginY = shortSide * 0.045f

        val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.MONOSPACE
            this.textSize = textSize
            letterSpacing = 0.08f
            color = Color.argb(190, 255, 68, 16)
            maskFilter = BlurMaskFilter(textSize * 0.28f, BlurMaskFilter.Blur.NORMAL)
            textAlign = Paint.Align.RIGHT
        }
        val corePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.MONOSPACE
            this.textSize = textSize
            letterSpacing = 0.08f
            color = Color.argb(235, 255, 168, 56)
            textAlign = Paint.Align.RIGHT
        }

        val x = bitmap.width - marginX
        val y = bitmap.height - marginY
        canvas.drawText(dateText, x, y, glowPaint)
        canvas.drawText(dateText, x, y, corePaint)
    }

    fun saveJpegWithPreferences(
        context: Context,
        bitmap: Bitmap,
        sourceFile: File?,
        baseName: String,
        filmName: String,
        filmCode: String = filmName.uppercase().take(12),
        prefs: AppPreferences,
        dateStampEnabled: Boolean,
        frameStyle: FilmFrameStyle = FilmFrameStyle.NONE,
        frameCaption: String = "",
        showFrameWatermark: Boolean = true,
        frameCropOffsetX: Float = 0f,
        frameCropOffsetY: Float = 0f,
        frameCropZoom: Float = 1f,
        diyFrame: DiyFrameConfig = DiyFrameConfig(),
        subFolder: String = ""
    ): Result<Uri> {
        return runCatching {
            val safeFilm = filmName.replace(Regex("[^A-Za-z0-9_\\-]"), "_")
            val safeBase = baseName.replace(Regex("[^A-Za-z0-9_\\-\\.\\u4e00-\\u9fa5]"), "_").trim(' ', '.').take(80).ifBlank { "photo" }
            val isPng = prefs.exportFormat == ExportFormat.PNG
            val displayName = "${safeBase}_${safeFilm}_${System.currentTimeMillis()}.${prefs.exportFormat.extension}"
            val dateText = extractCaptureDateText(sourceFile, prefs.dateStampFormat)

            // Do not mutate caller's bitmap when stamping date!
            val workBitmap = if (dateStampEnabled) {
                bitmap.copy(Bitmap.Config.ARGB_8888, true).also { drawDateStamp(it, dateText) }
            } else bitmap

            val framedBitmap = if (frameStyle != FilmFrameStyle.NONE) {
                val meta = FrameMetadata(
                    cameraModel = extractCameraModelLabel(sourceFile),
                    exifSummary = extractExifSummary(sourceFile),
                    filmCode = filmCode,
                    filmName = filmName,
                    dateText = dateText,
                    customCaption = frameCaption,
                    showWatermark = showFrameWatermark,
                    cropOffsetX = frameCropOffsetX,
                    cropOffsetY = frameCropOffsetY,
                    cropZoom = frameCropZoom,
                    diyFrame = diyFrame
                )
                FrameRenderer.applyFrame(context, workBitmap, frameStyle, meta)
            } else {
                workBitmap
            }

            val tmpFile = File.createTempFile("export_", ".${prefs.exportFormat.extension}", context.cacheDir)
            try {
                if (isPng) {
                    FileOutputStream(tmpFile).use { fos ->
                        if (!framedBitmap.compress(Bitmap.CompressFormat.PNG, 100, fos)) {
                            throw IllegalStateException("PNG 编码失败")
                        }
                    }
                } else {
                    val quality = prefs.jpegQuality.coerceIn(75, 100)
                    FileOutputStream(tmpFile).use { fos ->
                        if (!framedBitmap.compress(Bitmap.CompressFormat.JPEG, quality, fos)) {
                            throw IllegalStateException("JPEG 编码失败")
                        }
                    }

                    if (prefs.exportExif || prefs.writeFilmTag) {
                        runCatching {
                            val dstExif = ExifInterface(tmpFile.absolutePath)
                            if (prefs.exportExif && sourceFile != null && sourceFile.exists()) {
                                val srcExif = ExifInterface(sourceFile.absolutePath)
                                for (tag in PRESERVED_EXIF_TAGS) {
                                    val v = srcExif.getAttribute(tag)
                                    if (v != null) dstExif.setAttribute(tag, v)
                                }
                            }
                            dstExif.setAttribute(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL.toString())
                            if (prefs.writeFilmTag) {
                                dstExif.setAttribute(ExifInterface.TAG_SOFTWARE, "CCD-Film ($filmName)")
                                dstExif.setAttribute(ExifInterface.TAG_USER_COMMENT, "Developed with CCD-Film: $filmName")
                            }
                            dstExif.saveAttributes()
                        }
                    }
                }

                val values = ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, displayName)
                    put(MediaStore.Images.Media.MIME_TYPE, prefs.exportFormat.mimeType)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        val cleanSub = subFolder.trim()
                            .replace(Regex("[\\\\/:*?\"<>|]"), "_")
                            .trim('.', ' ')
                        val relPath = if (cleanSub.isNotEmpty()) {
                            Environment.DIRECTORY_PICTURES + "/CCD-Film/" + cleanSub
                        } else {
                            Environment.DIRECTORY_PICTURES + "/CCD-Film"
                        }
                        put(MediaStore.Images.Media.RELATIVE_PATH, relPath)
                        put(MediaStore.Images.Media.IS_PENDING, 1)
                    }
                }

                val resolver = context.contentResolver
                val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                    ?: throw IllegalStateException("无法创建相册文件")

                try {
                    resolver.openOutputStream(uri)?.use { out ->
                        tmpFile.inputStream().use { input -> input.copyTo(out) }
                    } ?: throw IllegalStateException("无法写入相册输出流")

                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        values.clear()
                        values.put(MediaStore.Images.Media.IS_PENDING, 0)
                        resolver.update(uri, values, null, null)
                    }
                } catch (e: Throwable) {
                    runCatching { resolver.delete(uri, null, null) }
                    throw e
                }

                uri
            } finally {
                if (framedBitmap !== bitmap) {
                    framedBitmap.recycle()
                }
                tmpFile.delete()
            }
        }
    }
}
