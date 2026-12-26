package com.lx3.mfilm.usb

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbDeviceConnection
import android.hardware.usb.UsbManager
import android.mtp.MtpConstants
import android.mtp.MtpDevice
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import androidx.core.content.ContextCompat
import androidx.documentfile.provider.DocumentFile
import androidx.exifinterface.media.ExifInterface
import com.drew.imaging.ImageMetadataReader
import com.drew.metadata.exif.PanasonicRawIFD0Directory
import com.lx3.mfilm.model.ALL_RAW_EXTS
import com.lx3.mfilm.model.CameraConnectionState
import com.lx3.mfilm.model.CameraPhotoItem
import com.lx3.mfilm.model.PhotoSourceType
import com.lx3.mfilm.nativebridge.NativeFilmEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import me.jahnen.libaums.core.UsbMassStorageDevice
import me.jahnen.libaums.core.fs.FileSystem
import me.jahnen.libaums.core.fs.UsbFile
import me.jahnen.libaums.core.fs.UsbFileInputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

class CameraUsbManager(private val context: Context) {

    companion object {
        const val ACTION_USB_PERMISSION = "com.lx3.mfilm.USB_PERMISSION"
        private val CAMERA_VENDOR_NAMES = mapOf(
            0x04DA to "Panasonic LUMIX",
            0x04A9 to "Canon",
            0x04B0 to "Nikon",
            0x054C to "Sony",
            0x04CB to "Fujifilm",
            0x07B4 to "Olympus",
            0x05CA to "Ricoh / Pentax",
            0x07CF to "Casio",
            0x040A to "Kodak",
            0x04E8 to "Samsung",
            0x08AB to "Sigma",
            0x1A98 to "Leica"
        )
        private val RAW_EXTS = ALL_RAW_EXTS
        private val JPG_EXTS = com.lx3.mfilm.model.RASTER_EXTS
        private val VIDEO_EXTS = setOf("mov", "mp4", "avi", "mts", "m2ts", "mpg", "mpeg", "wmv", "thm")

        fun decodeOrientedSampledBitmap(file: File, maxDim: Int): Bitmap? {
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, opts)
            if (opts.outWidth <= 0 || opts.outHeight <= 0) return null
            var sample = 1
            if (maxDim > 0) {
                while (maxOf(opts.outWidth, opts.outHeight) / sample > maxDim * 2) {
                    sample *= 2
                }
            }
            val decOpts = BitmapFactory.Options().apply { inSampleSize = sample }
            val rawBmp = BitmapFactory.decodeFile(file.absolutePath, decOpts) ?: return null
            return applyExifOrientation(rawBmp, file)
        }

        fun applyExifOrientation(bmp: Bitmap, file: File): Bitmap {
            val orientation = runCatching {
                ExifInterface(file.absolutePath).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL
                )
            }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)

            val matrix = Matrix()
            when (orientation) {
                ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
                ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
                ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
                ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
                ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
                ExifInterface.ORIENTATION_TRANSPOSE -> { matrix.postRotate(90f); matrix.postScale(-1f,1f) }
                ExifInterface.ORIENTATION_TRANSVERSE -> { matrix.postRotate(-90f); matrix.postScale(-1f,1f) }
                else -> return bmp
            }
            val rotated = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, matrix, true)
            if (rotated !== bmp) bmp.recycle()
            return rotated
        }
    }

    private val usbManager = context.getSystemService(Context.USB_SERVICE) as UsbManager

    // libaums & MtpDevice are NOT thread-safe; serialize all USB I/O to prevent bus collisions!
    private val usbIoMutex = Mutex()
    private val foregroundUsbOps = AtomicInteger(0)
    private val thumbConcurrency = Semaphore(2)

    private val _connectionState = MutableStateFlow<CameraConnectionState>(CameraConnectionState.Disconnected)
    val connectionState: StateFlow<CameraConnectionState> = _connectionState.asStateFlow()

    private val _photos = MutableStateFlow<List<CameraPhotoItem>>(emptyList())
    val photos: StateFlow<List<CameraPhotoItem>> = _photos.asStateFlow()

    @Volatile private var generation = 0L
    @Volatile private var currentTree: Uri? = null
    suspend fun refresh() {
        val tree = currentTree
        if (tree != null) connectSafTree(tree) else connectAndScan()
    }

    private fun publish(items: List<CameraPhotoItem>) {
        _photos.value = items.sortedWith(compareByDescending<CameraPhotoItem> { it.lastModified }
            .thenByDescending { it.folderName }.thenByDescending { it.baseName }).map { it.copy(scanGeneration = generation,id=it.id+"@"+generation) }
    }

    private val scannedFiles = java.util.concurrent.ConcurrentHashMap<String, Pair<Long, Long>>()
    private var activeMscDevice: UsbMassStorageDevice? = null
    private var activeFileSystem: FileSystem? = null
    private val mscFileMap = java.util.concurrent.ConcurrentHashMap<String, UsbFile>()

    // Optional virtual LX3 SD folder for Android Emulator / offline testing (never overrides real USB)
    private val simFileMap = java.util.concurrent.ConcurrentHashMap<String, File>()

    // SAF (Storage Access Framework) mounted camera USB volume map
    private val safUriMap = java.util.concurrent.ConcurrentHashMap<String, Uri>()

    private val sessionId=java.util.UUID.randomUUID().toString()
    private var activeMtpDevice: MtpDevice? = null
    private var activeMtpConn: UsbDeviceConnection? = null

    private var receiverRegistered = false
    private var onPermissionGrantedCallback: ((UsbDevice) -> Unit)? = null

    private val usbReceiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context, intent: Intent) {
            val device: UsbDevice? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                intent.getParcelableExtra(UsbManager.EXTRA_DEVICE, UsbDevice::class.java)
            } else {
                @Suppress("DEPRECATION")
                intent.getParcelableExtra(UsbManager.EXTRA_DEVICE)
            }
            when (intent.action) {
                ACTION_USB_PERMISSION -> {
                    val granted = intent.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED, false)
                    if (granted && device != null) {
                        onPermissionGrantedCallback?.invoke(device)
                    } else {
                        _connectionState.value = CameraConnectionState.Error("未授予 USB 访问权限，请重新点击连接")
                    }
                }
                UsbManager.ACTION_USB_DEVICE_ATTACHED -> {
                    if (device != null) {
                        onPermissionGrantedCallback?.invoke(device)
                    }
                }
                UsbManager.ACTION_USB_DEVICE_DETACHED -> {
                    closeAll()
                    _photos.value = emptyList()
                    _connectionState.value = CameraConnectionState.Disconnected
                }
            }
        }
    }

    fun register(onDeviceReady: (UsbDevice) -> Unit) {
        onPermissionGrantedCallback = onDeviceReady
        if (receiverRegistered) return
        val systemFilter = IntentFilter().apply {
            addAction(UsbManager.ACTION_USB_DEVICE_ATTACHED)
            addAction(UsbManager.ACTION_USB_DEVICE_DETACHED)
        }
        val permFilter = IntentFilter(ACTION_USB_PERMISSION)
        ContextCompat.registerReceiver(context, usbReceiver, systemFilter, ContextCompat.RECEIVER_EXPORTED)
        ContextCompat.registerReceiver(context, usbReceiver, permFilter, ContextCompat.RECEIVER_NOT_EXPORTED)
        receiverRegistered = true
    }

    fun unregister() {
        if (receiverRegistered) {
            runCatching { context.unregisterReceiver(usbReceiver) }
            receiverRegistered = false
        }
        closeAll()
    }

    fun findCandidateCameraDevice(): UsbDevice? {
        return usbManager.deviceList.values.filter { dev ->
            (0 until dev.interfaceCount).any {
                dev.getInterface(it).interfaceClass in setOf(6, 8)
            } || dev.vendorId in CAMERA_VENDOR_NAMES
        }.maxByOrNull { dev ->
            val storage = (0 until dev.interfaceCount).any { dev.getInterface(it).interfaceClass == 8 }
            (if (dev.vendorId == 0x04da) 4 else 0) +
                (if (storage) 2 else 0) + (if (dev.vendorId in CAMERA_VENDOR_NAMES) 1 else 0)
        }
    }

    fun requestPermissionIfNeeded(device: UsbDevice): Boolean {
        if (usbManager.hasPermission(device)) return true
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        } else {
            PendingIntent.FLAG_UPDATE_CURRENT
        }
        // Android 14+ (targetSdk 34+) REQUIRES explicit package on FLAG_MUTABLE PendingIntent!
        val permIntent = Intent(ACTION_USB_PERMISSION).apply {
            setPackage(context.packageName)
        }
        val pi = PendingIntent.getBroadcast(context, 0, permIntent, flags)
        _connectionState.value = CameraConnectionState.RequestingPermission(friendlyName(device))
        usbManager.requestPermission(device, pi)
        return false
    }

    suspend fun connectAndScan(targetDevice: UsbDevice? = null, savedTree: Uri? = null) = withContext(Dispatchers.IO) {
        usbIoMutex.withLock {
            val device = targetDevice ?: findCandidateCameraDevice()
            if (device == null) {
                if (restoreMountedCard(savedTree)) return@withLock
                // Check if emulator/test virtual LX3 SD mirror exists (app external files dir)
                val simDcim = findSimLx3DcimDir()
                if (simDcim != null) {
                    closeAll()
                    val items = scanSimDirectory(simDcim)
                    publish(items)
                    _connectionState.value = CameraConnectionState.ConnectedMsc(
                        deviceName = "Panasonic DMC-LX3 (模拟器虚拟 OTG)",
                        volumeLabel = "LX3 FAT32"
                    )
                    return@withLock
                }
                closeAll()
                _connectionState.value = CameraConnectionState.Disconnected
                return@withLock
            }
            if (!requestPermissionIfNeeded(device)) return@withLock

            closeAll()
            val devName = friendlyName(device)
            _connectionState.value = CameraConnectionState.Connecting(devName)

            // 1. Try USB Mass Storage (MSC / FAT32) via libaums with warm-up + 3 retries (handles LX3 SCSI Unit Attention)
            val hasMscInterface = (0 until device.interfaceCount).any { device.getInterface(it).interfaceClass == 8 }
            val hasPtpInterface = (0 until device.interfaceCount).any { device.getInterface(it).interfaceClass == 6 }
            var lastMscError: String? = null

            if (hasMscInterface) {
                delay(250)
                for (attempt in 1..5) {
                    delay(if (attempt == 1) 180L else 420L)
                    val mscDevices = try { UsbMassStorageDevice.getMassStorageDevices(context) } catch (e: Exception) {
                        lastMscError = "枚举存储接口失败：${e.message ?: e.javaClass.simpleName}"
                        if (attempt < 5) delay(500)
                        continue
                    }
                    val matchedMsc = mscDevices.firstOrNull { it.usbDevice.deviceId == device.deviceId }

                    if (matchedMsc == null) {
                        lastMscError = "已发现 USB 设备，存储接口未就绪"
                        if (attempt < 5) delay(500)
                        continue
                    }
                    var stage = "存储握手"
                    try {
                        matchedMsc.init()
                        stage = "读取分区"
                        // Iterate ALL partitions (supports multi-partition & multi-LUN card readers!)
                        val volumes = matchedMsc.partitions.mapNotNull { runCatching { it.fileSystem }.getOrNull() }
                        if (volumes.isEmpty()) error("未检测到可读取分区，请通过系统选择 DCIM 文件夹")
                        val fs = volumes.first()
                        activeMscDevice = matchedMsc
                        activeFileSystem = fs
                        stage = "扫描 DCIM"
                        val items = volumes.flatMapIndexed { index, volume -> scanMscFileSystem(volume, index) }
                        publish(items)
                        _connectionState.value = CameraConnectionState.ConnectedMsc(
                            deviceName = devName,
                            volumeLabel = fs.volumeLabel.ifBlank { "SD Card" }
                        )
                        return@withLock
                    } catch (e: Exception) {
                        lastMscError = "$stage · ${e.javaClass.simpleName}: ${e.message.orEmpty()}"
                        android.util.Log.w("CameraUsbManager", "MSC attempt $attempt failed at $stage: ${e.message}")
                        runCatching { matchedMsc.close() }
                        closeAll()
                        if (attempt < 5) delay(500)
                    }
                }
            }

            // 2. Fallback: Android native MtpDevice (only if device exposes PTP/Still Image or wasn't MSC)
            if (hasPtpInterface || !hasMscInterface) {
                try {
                    val conn = usbManager.openDevice(device)
                        ?: throw IllegalStateException("无法打开 USB 设备连接")
                    val mtp = MtpDevice(device)
                    if (!mtp.open(conn)) {
                        conn.close()
                        throw IllegalStateException("PTP/MTP 握手未响应")
                    }
                    activeMtpConn = conn
                    activeMtpDevice = mtp
                    val items = scanMtpDevice(mtp)
                    publish(items)
                    _connectionState.value = CameraConnectionState.ConnectedMtp(devName)
                    return@withLock
                } catch (e: Exception) {
                    closeAll()
                    val detail = lastMscError ?: e.message ?: "连接失败"
                    _connectionState.value = CameraConnectionState.Error(
                        "USB 直连被系统占用或握手失败（$detail）。请点下方「打开相机 U 盘」直接读取 DCIM 文件夹！"
                    )
                    return@withLock
                }
            }

            // Android may mount the card itself after USB enumeration has completed.
            if (savedTree != null) for (attempt in 1..3) {
                if (restoreMountedCard(savedTree)) return@withLock
                if (attempt < 3) delay(750)
            }
            // MSC-only device failed all 3 libaums attempts (typically HyperOS/Android 14+ kernel usb-storage took ownership)
            _connectionState.value = CameraConnectionState.Error(
                "PC 模式读取失败（${lastMscError ?: "无法读取分区"}）。如使用 exFAT 卡，请点「打开目录」选择卡内 DCIM。系统也看不到卡时，请切换相机到 PTP 或使用读卡器。"
            )
        }
    }

    private fun restoreMountedCard(uri: Uri?): Boolean {
        if (uri == null || uri.authority != "com.android.externalstorage.documents") return false
        val id = android.provider.DocumentsContract.getTreeDocumentId(uri)
        if (!Regex("[0-9a-fA-F]{4}-[0-9a-fA-F]{4}").matches(id.substringBefore(':'))) return false
        if (context.contentResolver.persistedUriPermissions.none { it.uri == uri && it.isReadPermission }) return false
        val root = DocumentFile.fromTreeUri(context, uri) ?: return false
        if (!root.isDirectory || !root.canRead()) return false
        scanGrantedTree(uri)
        return _connectionState.value is CameraConnectionState.ConnectedMsc
    }

    // Channel 3: SAF DocumentTree reader
    suspend fun connectSafTree(treeUri: Uri) = withContext(Dispatchers.IO) {
        usbIoMutex.withLock { scanGrantedTree(treeUri) }
    }

    private fun scanGrantedTree(treeUri: Uri) {
            closeAll()
            currentTree = treeUri
            _connectionState.value = CameraConnectionState.Connecting("系统挂载的相机 U 盘")
            try {
                val root = DocumentFile.fromTreeUri(context, treeUri)
                    ?: throw IllegalStateException("无法打开所选目录")
                val items = scanSafDirectory(root)
                publish(items)
                _connectionState.value = CameraConnectionState.ConnectedMsc(
                    deviceName = "相机 U 盘 (${root.name ?: "LX3"})",
                    volumeLabel = "系统直读"
                )
            } catch (e: Exception) {
                _connectionState.value = CameraConnectionState.Error(
                    "读取相机 U 盘目录失败：${e.message}"
                )
            }
    }

    private fun scanSafDirectory(rootDir: DocumentFile): List<CameraPhotoItem> {
        safUriMap.clear()
        data class PairAcc(
            val baseName: String,
            val folder: String,
            var rawPath: String? = null,
            var jpgPath: String? = null,
            var sizeBytes: Long = 0L,
            var lastMod: Long = 0L
        )
        val grouped = linkedMapOf<String, PairAcc>()

        // Query each folder once. DocumentFile calls otherwise make several IPCs per photo.
        data class Entry(val id: String, val name: String, val directory: Boolean,
                         val size: Long, val modified: Long)
        val columns = arrayOf(Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME,
            Document.COLUMN_MIME_TYPE, Document.COLUMN_SIZE, Document.COLUMN_LAST_MODIFIED)
        val visited = hashSetOf<String>()
        fun walk(id: String, folderLabel: String, top: Boolean = false) {
            if (!visited.add(id)) return
            val children = DocumentsContract.buildChildDocumentsUriUsingTree(rootDir.uri, id)
            val entries = ArrayList<Entry>()
            context.contentResolver.query(children, columns, null, null, null)?.use { cursor ->
                val col = columns.map { cursor.getColumnIndex(it) }
                while (cursor.moveToNext()) {
                    val name = cursor.getString(col[1]) ?: continue
                    if (name.startsWith(".") || '/' in name) continue
                    entries += Entry(cursor.getString(col[0]), name,
                        cursor.getString(col[2]) == Document.MIME_TYPE_DIR,
                        if (col[3] >= 0) cursor.getLong(col[3]) else 0L,
                        if (col[4] >= 0) cursor.getLong(col[4]) else 0L)
                }
            } ?: error("无法列出目录 $folderLabel")
            if (top) entries.firstOrNull { it.directory && it.name.equals("DCIM", true) }?.let {
                walk(it.id, it.name)
                return
            }
            for (child in entries) {
                val name = child.name
                if (child.directory) {
                    walk(child.id, "$folderLabel/$name")
                } else {
                    val dot = name.lastIndexOf('.')
                    if (dot <= 0) continue
                    val ext = name.substring(dot + 1).lowercase()
                    val base = name.substring(0, dot)
                    val groupKey = "$folderLabel/${base.uppercase()}" +
                        if (ext in RAW_EXTS || ext in setOf("jpg","jpeg")) "" else ".$ext"
                    if (ext !in RAW_EXTS && ext !in JPG_EXTS) continue

                    val fullKey = "$folderLabel/$name"
                    safUriMap[fullKey] = DocumentsContract.buildDocumentUriUsingTree(rootDir.uri, child.id)
                    scannedFiles[fullKey] = child.size to child.modified
                    val duplicate = grouped[groupKey]?.let { if(ext in RAW_EXTS) it.rawPath != null else it.jpgPath != null } == true
                    val acc = grouped.getOrPut(if(duplicate) "$groupKey/$name" else groupKey) { PairAcc(base, folderLabel) }
                    if (ext in RAW_EXTS) {
                        acc.rawPath = fullKey
                        acc.sizeBytes = child.size
                    } else {
                        acc.jpgPath = fullKey
                        if (acc.sizeBytes == 0L) acc.sizeBytes = child.size
                    }
                    acc.lastMod = maxOf(acc.lastMod, child.modified)
                }
            }
        }

        walk(DocumentsContract.getDocumentId(rootDir.uri), rootDir.name ?: "DCIM", top = true)

        return grouped.values
            .filter { acc -> acc.rawPath != null || acc.jpgPath != null }
            .sortedByDescending { it.lastMod }
            .map { acc ->
                CameraPhotoItem(
                    id = "saf:${acc.rawPath ?: acc.jpgPath}",
                    baseName = acc.baseName,
                    folderName = acc.folder,
                    sourceType = PhotoSourceType.SAF_TREE,
                    rawPath = acc.rawPath,
                    jpgPath = acc.jpgPath,
                    sizeBytes = acc.sizeBytes,
                    lastModified = acc.lastMod
                )
            }
    }

    private fun findSimLx3DcimDir(): File? {
        val candidates = listOfNotNull(
            File(context.filesDir, "LX3_SIM_OTG/DCIM"),
            context.getExternalFilesDir(null)?.let { File(it, "LX3_SIM_OTG/DCIM") },
            File(Environment.getExternalStorageDirectory(), "LX3_SIM_OTG/DCIM")
        )
        return candidates.firstOrNull { it.exists() && it.isDirectory }
    }

    private fun scanSimDirectory(dcimDir: File): List<CameraPhotoItem> {
        simFileMap.clear()
        data class PairAcc(
            val baseName: String,
            val folder: String,
            var rawPath: String? = null,
            var jpgPath: String? = null,
            var sizeBytes: Long = 0L,
            var lastMod: Long = 0L
        )

        val grouped = linkedMapOf<String, PairAcc>()

        fun walk(dir: File, folderLabel: String) {
            val children = dir.listFiles() ?: error("无法列出目录：$folderLabel")
            for (child in children) {
                if (child.name.startsWith(".")) continue
                if (child.isDirectory) {
                    walk(child, "$folderLabel/${child.name}")
                } else {
                    val name = child.name
                    val dot = name.lastIndexOf('.')
                    if (dot <= 0) continue
                    val ext = name.substring(dot + 1).lowercase()
                    val base = name.substring(0, dot)
                    val groupKey = "$folderLabel/${base.uppercase()}" +
                        if (ext in RAW_EXTS || ext in setOf("jpg","jpeg")) "" else ".$ext"
                    if (ext !in RAW_EXTS && ext !in JPG_EXTS) continue

                    val fullKey = "$folderLabel/$name"
                    simFileMap[fullKey] = child
                    scannedFiles[fullKey] = child.length() to child.lastModified()
                    val duplicate = grouped[groupKey]?.let { if(ext in RAW_EXTS) it.rawPath != null else it.jpgPath != null } == true
                    val acc = grouped.getOrPut(if(duplicate) "$groupKey/$name" else groupKey) { PairAcc(base, folderLabel) }
                    if (ext in RAW_EXTS) {
                        acc.rawPath = fullKey
                        acc.sizeBytes = child.length()
                    } else {
                        acc.jpgPath = fullKey
                        if (acc.sizeBytes == 0L) acc.sizeBytes = child.length()
                    }
                    acc.lastMod = maxOf(acc.lastMod, child.lastModified())
                }
            }
        }

        walk(dcimDir, "DCIM")
        return grouped.values
            .filter { acc -> acc.rawPath != null || acc.jpgPath != null }
            .sortedByDescending { it.lastMod }
            .map { acc ->
                CameraPhotoItem(
                    id = "sim:${acc.rawPath ?: acc.jpgPath}",
                    baseName = acc.baseName,
                    folderName = acc.folder,
                    sourceType = PhotoSourceType.USB_MSC,
                    rawPath = acc.rawPath,
                    jpgPath = acc.jpgPath,
                    sizeBytes = acc.sizeBytes,
                    lastModified = acc.lastMod
                )
            }
    }

    private fun scanMscFileSystem(fs: FileSystem, volume: Int): List<CameraPhotoItem> {
        val root = fs.rootDirectory
        val dcim = root.listFiles().firstOrNull { it.isDirectory && it.name.equals("DCIM", ignoreCase = true) }
        val scanRoot = dcim ?: root

        data class PairAcc(
            val baseName: String,
            val folder: String,
            var rawPath: String? = null,
            var jpgPath: String? = null,
            var sizeBytes: Long = 0L,
            var lastMod: Long = 0L
        )

        val grouped = linkedMapOf<String, PairAcc>()

        fun walk(dir: UsbFile, folderLabel: String) {
            val children = dir.listFiles()
            for (child in children) {
                if (child.name.startsWith(".")) continue
                if (child.isDirectory) {
                    walk(child, "$folderLabel/${child.name}")
                } else {
                    val name = child.name
                    val dot = name.lastIndexOf('.')
                    if (dot <= 0) continue
                    val ext = name.substring(dot + 1).lowercase()
                    val base = name.substring(0, dot)
                    val groupKey = "$folderLabel/${base.uppercase()}" +
                        if (ext in RAW_EXTS || ext in setOf("jpg","jpeg")) "" else ".$ext"
                    if (ext !in RAW_EXTS && ext !in JPG_EXTS) continue

                    val fullKey = "$folderLabel/$name"
                    mscFileMap[fullKey] = child
                    scannedFiles[fullKey] = child.length to child.lastModified()

                    val duplicate = grouped[groupKey]?.let { if(ext in RAW_EXTS) it.rawPath != null else it.jpgPath != null } == true
                    val acc = grouped.getOrPut(if(duplicate) "$groupKey/$name" else groupKey) { PairAcc(base, folderLabel) }
                    if (ext in RAW_EXTS) {
                        acc.rawPath = fullKey
                        acc.sizeBytes = child.length
                    } else {
                        acc.jpgPath = fullKey
                        if (acc.sizeBytes == 0L) acc.sizeBytes = child.length
                    }
                    acc.lastMod = maxOf(acc.lastMod, child.lastModified())
                }
            }
        }

        walk(scanRoot, "vol$volume/" + scanRoot.name.ifBlank { "DCIM" })
        return grouped.values
            .filter { acc -> acc.rawPath != null || acc.jpgPath != null }
            .sortedByDescending { it.lastMod }
            .map { acc ->
                CameraPhotoItem(
                    id = "msc:${acc.rawPath ?: acc.jpgPath}",
                    baseName = acc.baseName,
                    folderName = acc.folder,
                    sourceType = PhotoSourceType.USB_MSC,
                    rawPath = acc.rawPath,
                    jpgPath = acc.jpgPath,
                    sizeBytes = acc.sizeBytes,
                    lastModified = acc.lastMod
                )
            }
    }

    private fun scanMtpDevice(mtp: MtpDevice): List<CameraPhotoItem> {
        val result = mutableListOf<CameraPhotoItem>()
        val storageIds = mtp.storageIds ?: return result
        for (sid in storageIds) {
            val handles = java.util.ArrayDeque<Int>()
            fun enqueue(parent:Int) {
                runCatching { mtp.getObjectHandles(sid,0,parent) }.getOrNull()?.forEach { handles.add(it) }
            }
            enqueue(0)
            enqueue(-1)
            val visited = mutableSetOf<Int>()
            while (handles.isNotEmpty()) {
                val h = handles.removeFirst()
                if (!visited.add(h)) continue
                val info = runCatching { mtp.getObjectInfo(h) }.getOrNull() ?: continue
                if (info.format == MtpConstants.FORMAT_ASSOCIATION) {
                    enqueue(h); continue
                }
                val fmt = info.format
                val name = info.name ?: continue
                val lower = name.lowercase()
                val ext = lower.substringAfterLast('.', "")
                val isRaw = ext in RAW_EXTS || (fmt == 0x3811 && ext !in JPG_EXTS)
                val isImg = fmt == 0x380D || fmt == 0x380B || fmt == MtpConstants.FORMAT_EXIF_JPEG ||
                    fmt == MtpConstants.FORMAT_JFIF ||
                    ext in JPG_EXTS ||
                    isRaw
                if (!isImg) continue
                val dot = name.lastIndexOf('.')
                val base = if (dot > 0) name.substring(0, dot) else name
                result.add(
                    CameraPhotoItem(
                        id = "mtp:$h",
                        baseName = base,
                        folderName = "PTP/$sid/${info.parent}",
                        sourceType = PhotoSourceType.USB_MTP,
                        rawPath = if (isRaw) name else null,
                        jpgPath = if (!isRaw) name else null,
                        mtpObjectHandle = h,
                        sizeBytes = info.compressedSizeLong,
                        lastModified = info.dateModified
                    )
                )
            }
        }
        return result.sortedByDescending { it.lastModified }
    }

    /**
     * Extracts embedded preview JPEG from Panasonic RW2 buffers via official `metadata-extractor`
     * (`PanasonicRawIFD0Directory.TAG_JPG_FROM_RAW`) before falling back to structured segment slicing.
     */
    private fun extractRw2PreviewWithMetadataExtractor(buf: ByteArray, len: Int): ByteArray? = runCatching {
        val meta = ImageMetadataReader.readMetadata(java.io.ByteArrayInputStream(buf, 0, len))
        val dir = meta.getFirstDirectoryOfType(PanasonicRawIFD0Directory::class.java) ?: return@runCatching null
        dir.getByteArray(PanasonicRawIFD0Directory.TagJpgFromRaw)?.takeIf { it.size > 4096 }
    }.getOrNull()

    private fun readLe16(b: ByteArray, off: Int): Int =
        (b[off].toInt() and 0xFF) or ((b[off + 1].toInt() and 0xFF) shl 8)

    private fun readLe32(b: ByteArray, off: Int): Int =
        (b[off].toInt() and 0xFF) or
            ((b[off + 1].toInt() and 0xFF) shl 8) or
            ((b[off + 2].toInt() and 0xFF) shl 16) or
            ((b[off + 3].toInt() and 0xFF) shl 24)

    /**
     * Fast offset-only probe for USB MSC partial reads (reads only 16 KB header before seeking to exact range).
     */
    private fun parseRw2JpgFromRawRange(header: ByteArray, validLen: Int): Pair<Int, Int>? {
        if (validLen < 32) return null
        if (header[0] != 0x49.toByte() || header[1] != 0x49.toByte() || readLe16(header, 2) != 0x0055) return null
        val ifdOff = readLe32(header, 4).toLong() and 0xFFFFFFFFL
        if (ifdOff < 8L || ifdOff + 2L >= validLen.toLong()) return null
        val count = readLe16(header, ifdOff.toInt())
        for (i in 0 until count) {
            val eLong = ifdOff + 2L + i.toLong() * 12L
            if (eLong + 12L > validLen.toLong()) break
            val e = eLong.toInt()
            val tag = readLe16(header, e)
            if (tag == 0x002E) {
                val len = readLe32(header, e + 4).toLong() and 0xFFFFFFFFL
                val off = readLe32(header, e + 8).toLong() and 0xFFFFFFFFL
                if (off > 0L && off < Int.MAX_VALUE.toLong() && len in 4096L..4_000_000L) {
                    return off.toInt() to len.toInt()
                }
            }
        }
        return null
    }

    /**
     * Fast-path HD embedded preview JPEG reader for RAW files over USB MSC / SAF.
     * Reads only ~650KB-1MB instead of the entire 12-50MB RAW so the editor opens in <0.5s!
     */
    suspend fun extractFastRawPreviewBitmap(item: CameraPhotoItem): Bitmap? = withContext(Dispatchers.IO) {
        if (!item.hasRaw) return@withContext null
        foregroundUsbOps.incrementAndGet()
        try {
            when (item.sourceType) {
                PhotoSourceType.USB_MSC -> {
                    val key = item.rawPath ?: return@withContext null
                    simFileMap[key]?.let { f ->
                        if (f.exists()) return@withContext NativeFilmEngine.embeddedJpeg(f)?.let { decodePreviewJpegBytes(it) }
                    }
                    val usbFile = mscFileMap[key] ?: return@withContext null
                    val fileLen = runCatching { usbFile.length }.getOrDefault(0L)
                    if (fileLen <= 0L) return@withContext null
                    val jpegBytes = usbIoMutex.withLock {
                        runCatching {
                            val chunk = (activeFileSystem?.chunkSize ?: 4096).coerceIn(4096, 65536)
                            val headLen = minOf(fileLen, 16_384L).toInt()
                            val head = readMscBytes(usbFile, 0L, headLen, chunk) ?: return@runCatching null
                            val rw2Range = parseRw2JpgFromRawRange(head, head.size)
                            if (rw2Range != null && rw2Range.first.toLong() + rw2Range.second.toLong() <= fileLen) {
                                readMscBytes(usbFile, rw2Range.first.toLong(), rw2Range.second, maxOf(chunk, 65536))
                            } else {
                                // Generic RAW fallback: read up to 1MB header and find largest embedded JPEG
                                val probeLen = minOf(fileLen, 1_048_576L).toInt()
                                val buf = readMscBytes(usbFile, 0L, probeLen, maxOf(chunk, 65536)) ?: return@runCatching null
                                sliceLargestJpeg(buf, buf.size)
                            }
                        }.getOrNull()
                    }
                    jpegBytes?.let { decodePreviewJpegBytes(it) }
                }
                PhotoSourceType.SAF_TREE -> {
                    val key = item.rawPath ?: return@withContext null
                    val uri = safUriMap[key] ?: return@withContext null
                    val buf = runCatching {
                        context.contentResolver.openInputStream(uri)?.use { input ->
                            val maxRead = 1_200_000
                            val out = ByteArray(maxRead)
                            var total = 0
                            while (total < maxRead) {
                                val n = input.read(out, total, maxRead - total)
                                if (n <= 0) break
                                total += n
                            }
                            if (total > 4096) out to total else null
                        }
                    }.getOrNull() ?: return@withContext null
                    val jpegBytes = extractRw2PreviewWithMetadataExtractor(buf.first, buf.second)
                        ?: sliceLargestJpeg(buf.first, buf.second)
                    jpegBytes?.let { decodePreviewJpegBytes(it) }
                }
                else -> null
            }
        } finally {
            foregroundUsbOps.decrementAndGet()
        }
    }

    private fun readMscBytes(usbFile: UsbFile, startOffset: Long, length: Int, chunk: Int): ByteArray? {
        val out = ByteArray(length)
        val bb = ByteBuffer.allocate(chunk)
        var done = 0
        while (done < length) {
            val want = minOf(chunk, length - done)
            bb.clear()
            bb.limit(want)
            usbFile.read(startOffset + done, bb)
            val got = bb.position()
            if (got <= 0) break
            System.arraycopy(bb.array(), 0, out, done, got)
            done += got
        }
        return if (done >= length) out else null
    }

    /** Finds the largest valid standalone JPEG inside [buf] by tracking nested SOI/EOI depth cleanly. */
    private fun sliceLargestJpeg(buf: ByteArray, len: Int): ByteArray? {
        var bestStart = -1
        var bestEnd = -1
        var pos = 0
        while (pos + 4 < len) {
            if (buf[pos] == 0xFF.toByte() && buf[pos + 1] == 0xD8.toByte() && buf[pos + 2] == 0xFF.toByte()) {
                var depth = 1
                var scan = pos + 2
                var foundEnd = -1
                while (scan + 1 < len) {
                    if (buf[scan] == 0xFF.toByte()) {
                        val m = buf[scan + 1].toInt() and 0xFF
                        if (m == 0xD8 && scan + 2 < len && buf[scan + 2] == 0xFF.toByte()) {
                            depth++
                            scan += 2
                            continue
                        } else if (m == 0xD9) {
                            depth--
                            if (depth == 0) {
                                foundEnd = scan + 2
                                break
                            }
                            scan += 2
                            continue
                        }
                    }
                    scan++
                }
                if (foundEnd > pos + 4096) {
                    if (foundEnd - pos > bestEnd - bestStart) {
                        bestStart = pos
                        bestEnd = foundEnd
                    }
                    pos = foundEnd
                    continue
                }
            }
            pos++
        }
        return if (bestStart >= 0 && bestEnd > bestStart + 4096) buf.copyOfRange(bestStart, bestEnd) else null
    }

    private fun decodePreviewJpegBytes(bytes: ByteArray): Bitmap? = runCatching {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
        if (opts.outWidth <= 0 || opts.outHeight <= 0) return null
        opts.inJustDecodeBounds = false
        opts.inSampleSize = 1
        while (maxOf(opts.outWidth, opts.outHeight) / opts.inSampleSize > 1440) opts.inSampleSize *= 2
        val raw = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts) ?: return null
        if (raw.config == Bitmap.Config.ARGB_8888) raw
        else raw.copy(Bitmap.Config.ARGB_8888, false).also { raw.recycle() }
    }.getOrNull()

    suspend fun prefetchPhoto(item: CameraPhotoItem) {
        if (foregroundUsbOps.get() > 0) return
        when (item.sourceType) {
            PhotoSourceType.USB_MSC -> {
                val key = item.rawPath ?: item.jpgPath ?: return
                materializeMscOrSimFile(key, isForeground = false)
            }
            PhotoSourceType.SAF_TREE -> {
                val key = item.rawPath ?: item.jpgPath ?: return
                materializeSafFile(key)
            }
            else -> Unit
        }
    }

    private fun extractEmbeddedJpegFromBytes(buf: ByteArray, length: Int): Bitmap? {
        var pos = 0
        var best: Bitmap? = null
        var bestArea = 0
        while (pos + 4 < length) {
            if (buf[pos] == 0xFF.toByte() && buf[pos + 1] == 0xD8.toByte() && buf[pos + 2] == 0xFF.toByte()) {
                var end = pos + 3
                var foundEnd = -1
                while (end + 1 < length) {
                    if (buf[end] == 0xFF.toByte() && buf[end + 1] == 0xD9.toByte()) {
                        foundEnd = end + 2
                        break
                    }
                    end++
                }
                if (foundEnd > pos + 1024) {
                    val bmp = com.lx3.mfilm.platform.decodeThumb(buf.copyOfRange(pos, foundEnd))
                    if (bmp != null) {
                        val area = bmp.width * bmp.height
                        if (area > bestArea) {
                            best?.recycle()
                            best = bmp
                            bestArea = area
                        } else {
                            bmp.recycle()
                        }
                        if (bestArea >= 640 * 480) return best
                        pos = foundEnd
                        continue
                    }
                    // Outer JPEG may contain a nested EXIF thumbnail whose EOI came first; keep scanning inside!
                    pos += 3
                    continue
                }
            }
            pos++
        }
        return best
    }

    private suspend fun readMscHeaderThumb(key: String): Bitmap? {
        simFileMap[key]?.let { f ->
            if (f.exists()) return NativeFilmEngine.extractRawThumbnailBitmap(f)
        }
        val usbFile = mscFileMap[key] ?: return null
        if (foregroundUsbOps.get() > 0) return null
        val fileLen = runCatching { usbFile.length }.getOrDefault(0L)
        if (fileLen <= 0L) return null
        val maxRead = minOf(fileLen, 65_536L).toInt()
        val data = usbIoMutex.withLock {
            if (foregroundUsbOps.get() > 0) return@withLock null
            runCatching {
                val out = ByteArray(maxRead)
                val chunk = (activeFileSystem?.chunkSize ?: 4096).coerceIn(4096, 32768)
                val bb = ByteBuffer.allocate(chunk)
                var offset = 0L
                while (offset < maxRead) {
                    if (foregroundUsbOps.get() > 0) return@runCatching null
                    val want = minOf(chunk, maxRead - offset.toInt())
                    bb.clear()
                    bb.limit(want)
                    usbFile.read(offset, bb)
                    val got = bb.position()
                    if (got <= 0) break
                    System.arraycopy(bb.array(), 0, out, offset.toInt(), got)
                    offset += got
                }
                if (offset > 2048) out to offset.toInt() else null
            }.onFailure { e ->
                android.util.Log.w("CameraUsbManager", "readMscHeaderThumb failed for $key: ${e.message}")
            }.getOrNull()
        } ?: return null
        return extractEmbeddedJpegFromBytes(data.first, data.second)
    }

    private fun readSafHeaderThumb(key: String): Bitmap? {
        val uri = safUriMap[key] ?: return null
        val maxRead = 524_288
        val data = runCatching {
            context.contentResolver.openInputStream(uri)?.use { input ->
                val out = ByteArray(maxRead)
                var total = 0
                while (total < maxRead) {
                    val n = input.read(out, total, maxRead - total)
                    if (n <= 0) break
                    total += n
                }
                if (total > 2048) out to total else null
            }
        }.getOrNull() ?: return null
        return extractEmbeddedJpegFromBytes(data.first, data.second)
    }

    suspend fun loadThumbnail(item: CameraPhotoItem): Bitmap? = withContext(Dispatchers.IO) {
        if (foregroundUsbOps.get() > 0) return@withContext null
        thumbConcurrency.withPermit {
            if (foregroundUsbOps.get() > 0) return@withPermit null
            when (item.sourceType) {
                PhotoSourceType.USB_MSC -> {
                    val jpgKey = item.jpgPath
                    if (jpgKey != null) {
                        val file = materializeMscOrSimFile(jpgKey, isForeground = false)
                        if (file != null) decodeOrientedSampledBitmap(file, 360)?.let { return@withPermit it }
                    }
                    val rawKey = item.rawPath
                    if (rawKey != null) {
                        readMscHeaderThumb(rawKey)?.let { return@withPermit it }
                    }
                    null
                }
                PhotoSourceType.USB_MTP -> {
                    val h = item.mtpObjectHandle ?: return@withPermit null
                    val bytes = usbIoMutex.withLock {
                        if (foregroundUsbOps.get() > 0) return@withLock null
                        if (item.scanGeneration == generation) runCatching { activeMtpDevice?.getThumbnail(h) }.getOrNull() else null
                    }
                    val thumb = bytes?.let { com.lx3.mfilm.platform.decodeThumb(it) }
                    if (thumb != null) return@withPermit thumb
                    if (foregroundUsbOps.get() > 0) return@withPermit null
                    materializePhotoFile(item, true)?.let { (file, raw) ->
                        if (raw) NativeFilmEngine.extractRawThumbnailBitmap(file) else decodeOrientedSampledBitmap(file, 360)
                    }
                }
                PhotoSourceType.SAF_TREE -> {
                    val jpgKey = item.jpgPath
                    if (jpgKey != null) {
                        val f = materializeSafFile(jpgKey)
                        if (f != null) decodeOrientedSampledBitmap(f, 360)?.let { return@withPermit it }
                    }
                    val rawKey = item.rawPath
                    if (rawKey != null) {
                        readSafHeaderThumb(rawKey)?.let { return@withPermit it }
                        val f = materializeSafFile(rawKey)
                        if (f != null) return@withPermit NativeFilmEngine.extractRawThumbnailBitmap(f)
                    }
                    null
                }
                PhotoSourceType.LOCAL_URI -> null
            }
        }
    }

    suspend fun materializePhotoFile(item: CameraPhotoItem, preferRaw: Boolean): Pair<File, Boolean>? =
        withContext(Dispatchers.IO) {
            foregroundUsbOps.incrementAndGet()
            try {
                when (item.sourceType) {
                    PhotoSourceType.USB_MSC -> {
                        if (preferRaw && item.rawPath != null) {
                            val f = materializeMscOrSimFile(item.rawPath, isForeground = true)
                            if (f != null) return@withContext f to true
                        }
                        if (item.jpgPath != null) {
                            val f = materializeMscOrSimFile(item.jpgPath, isForeground = true)
                            if (f != null) return@withContext f to false
                        }
                        if (item.rawPath != null) {
                            val f = materializeMscOrSimFile(item.rawPath, isForeground = true)
                            if (f != null) return@withContext f to true
                        }
                        null
                    }
                    PhotoSourceType.USB_MTP -> {
                        val h = item.mtpObjectHandle ?: return@withContext null
                        val ext = (item.rawPath ?: item.jpgPath)?.substringAfterLast('.', "jpg") ?: "jpg"
                        val name = cachedName("$sessionId:$generation:$h:${item.sizeBytes}:${item.lastModified}",item.baseName+"."+ext)
                        val outFile = File(cacheDir(), "mtp_$name")
                        usbIoMutex.withLock {
                            if (item.scanGeneration!=generation) return@withLock null
                            fun valid(f:File) = f.length()>0 && (item.sizeBytes<=0 || item.sizeBytes==0xffffffffL || f.length()==item.sizeBytes)
                            if (!valid(outFile)) {
                                val tmp=File(cacheDir(),"mtp_$name.part")
                                try {
                                    val ok=activeMtpDevice?.importFile(h,tmp.absolutePath)==true
                                    if (!ok || !valid(tmp) || !tmp.renameTo(outFile)) return@withLock null
                                } finally { tmp.delete() }
                            }
                            outFile to item.hasRaw
                        }
                    }
                    PhotoSourceType.SAF_TREE -> {
                        if (preferRaw && item.rawPath != null) {
                            val f = materializeSafFile(item.rawPath)
                            if (f != null) return@withContext f to true
                        }
                        if (item.jpgPath != null) {
                            val f = materializeSafFile(item.jpgPath)
                            if (f != null) return@withContext f to false
                        }
                        if (item.rawPath != null) {
                            val f = materializeSafFile(item.rawPath)
                            if (f != null) return@withContext f to true
                        }
                        null
                    }
                    PhotoSourceType.LOCAL_URI -> null
                }
            } finally {
                foregroundUsbOps.decrementAndGet()
            }
        }

    private suspend fun materializeMscOrSimFile(key: String, isForeground: Boolean = true): File? {
        simFileMap[key]?.let { if (it.exists()) return it }

        val usbFile = mscFileMap[key] ?: return null
        val expected = runCatching { usbFile.length }.getOrDefault(0L)
        if (expected <= 0L) return null
        val mod = runCatching { usbFile.lastModified() }.getOrDefault(0L)
        val safeName = cachedName("$sessionId:${activeMscDevice?.usbDevice?.deviceId}:$mod:$expected", key)
        val outFile = File(cacheDir(), "msc_$safeName")
        if (outFile.exists() && outFile.length() == expected) {
            return outFile
        }
        if (!isForeground && foregroundUsbOps.get() > 0) return null
        return usbIoMutex.withLock {
            if (outFile.exists() && outFile.length() == expected) {
                return@withLock outFile
            }
            if (!isForeground && foregroundUsbOps.get() > 0) return@withLock null
            for (attempt in 1..2) {
                val partial = File.createTempFile("msc_", ".part", cacheDir())
                val ok = runCatching {
                    val baseChunk = (activeFileSystem?.chunkSize ?: 4096).coerceAtLeast(4096)
                    val bufSize = if (attempt == 1) (baseChunk * 64).coerceIn(65536, 262144) else baseChunk.coerceIn(4096, 16384)
                    val bb = ByteBuffer.allocate(bufSize)
                    FileOutputStream(partial).use { output ->
                        var offset = 0L
                        while (offset < expected) {
                            if (!isForeground && foregroundUsbOps.get() > 0) return@runCatching false
                            val want = minOf(bufSize.toLong(), expected - offset).toInt()
                            bb.clear()
                            bb.limit(want)
                            usbFile.read(offset, bb)
                            val got = bb.position()
                            if (got <= 0) break
                            output.write(bb.array(), 0, got)
                            offset += got
                        }
                    }
                    partial.length() == expected && partial.renameTo(outFile)
                }.onFailure { e ->
                    android.util.Log.w("CameraUsbManager", "MSC read attempt $attempt failed ($key): ${e.message}")
                }.getOrDefault(false)
                if (ok) return@withLock outFile
                partial.delete()
                if (attempt == 1) delay(150)
            }
            null
        }
    }

    private val safWriteLock = Any()

    private fun materializeSafFile(key: String): File? {
        val uri = safUriMap[key] ?: return null
        val doc=DocumentFile.fromSingleUri(context,uri)
        val size=doc?.length() ?: 0L
        val safeName = cachedName("$uri:${doc?.lastModified()}:$size",key)
        val outFile = File(cacheDir(), "saf_$safeName")
        fun valid(file:File)=file.length()>0 && (size<=0 || file.length()==size)
        return synchronized(safWriteLock) {
            if (valid(outFile)) return@synchronized outFile
            val tmpFile = File(cacheDir(), "saf_${safeName}.tmp")
            runCatching {
                context.contentResolver.openInputStream(uri)?.use { input ->
                    FileOutputStream(tmpFile).use { output ->
                        val buf = ByteArray(64 * 1024)
                        while (true) {
                            val read = input.read(buf)
                            if (read <= 0) break
                            output.write(buf, 0, read)
                        }
                    }
                } ?: return@runCatching null
                check(valid(tmpFile) && tmpFile.renameTo(outFile))
                outFile
            }.onFailure {
                tmpFile.delete()
            }.getOrNull()
        }
    }

    private fun cachedName(identity:String,path:String):String {
        val hash=java.security.MessageDigest.getInstance("SHA-256").digest((identity+"|"+path).toByteArray())
        return hash.joinToString("") { "%02x".format(it) }+"."+path.substringAfterLast('.', "jpg").filter { it.isLetterOrDigit() }.take(8)
    }
    private fun cacheDir(): File {
        val dir = File(context.cacheDir, "camera_cache")
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    private fun sameFile(item: CameraPhotoItem, path: String): Boolean {
        val now=when(item.sourceType) {
            PhotoSourceType.USB_MSC -> simFileMap[path]?.let { it.length() to it.lastModified() }
                ?: mscFileMap[path]?.let { it.length to it.lastModified() }
            PhotoSourceType.SAF_TREE -> safUriMap[path]?.let { DocumentFile.fromSingleUri(context,it) }?.let { it.length() to it.lastModified() }
            PhotoSourceType.USB_MTP -> {
                val info=item.mtpObjectHandle?.let { activeMtpDevice?.getObjectInfo(it) } ?: return false
                return info.name==path && info.compressedSizeLong==item.sizeBytes && info.dateModified==item.lastModified
            }
            PhotoSourceType.LOCAL_URI -> null
        }
        return now!=null && now==scannedFiles[path]
    }
    data class DeleteResult(val removed: Int, val failed: Int)
    suspend fun deleteSelection(selection: List<CameraPhotoItem>): DeleteResult = withContext(Dispatchers.IO) {
        usbIoMutex.withLock {
            var removed = 0
            var failed = 0
            val snapshot = _photos.value.associateBy { it.id }
            for (item in selection.distinctBy { it.id }) {
                val paths = listOfNotNull(item.rawPath,item.jpgPath).distinct()
                if (item.scanGeneration != generation || snapshot[item.id] != item || !paths.all { runCatching { sameFile(item,it) }.getOrDefault(false) }) {
                    failed += paths.size.coerceAtLeast(1)
                    continue
                }
                for (path in paths) {
                    val ok = runCatching {
                        if (generation != item.scanGeneration) return@runCatching false
                        when (item.sourceType) {
                            PhotoSourceType.USB_MSC -> simFileMap[path]?.let { file ->
                                val root = findSimLx3DcimDir()?.canonicalFile ?: return@let false
                                file.isFile && file.canonicalFile.toPath().startsWith(root.toPath()) && file.delete()
                            } ?: mscFileMap[path]?.let { if(it.isDirectory) false else { it.delete(); true } } ?: false
                            PhotoSourceType.SAF_TREE -> safUriMap[path]?.let {
                                android.provider.DocumentsContract.deleteDocument(context.contentResolver,it)
                            } == true
                            PhotoSourceType.USB_MTP -> item.mtpObjectHandle?.let { h ->
                                val device = activeMtpDevice ?: return@let false
                                val info = device.getObjectInfo(h) ?: return@let false
                                info.name == path && info.dateModified == item.lastModified && device.deleteObject(h)
                            } == true
                            PhotoSourceType.LOCAL_URI -> false
                        }
                    }.getOrDefault(false)
                    if (ok) removed++ else failed++
                }
            }
            DeleteResult(removed,failed)
        }
    }

    private fun friendlyName(device: UsbDevice): String {
        val product = device.productName?.takeIf { it.isNotBlank() }
        val manu = device.manufacturerName?.takeIf { it.isNotBlank() }
        val knownBrand = CAMERA_VENDOR_NAMES[device.vendorId]
        return when {
            knownBrand != null && product != null -> "$knownBrand $product"
            knownBrand != null -> "$knownBrand (USB)"
            product != null && manu != null -> "$manu $product"
            product != null -> product
            else -> "USB 读卡器/相机 (${String.format("%04X:%04X", device.vendorId, device.productId)})"
        }
    }

    // Hand-rolled warmUpMscScsi() CBW/CSW packet sender removed:
    // fixed directly in vendored libaums ScsiBlockDevice.kt (upstream Issue #410).

    private fun closeAll() {
        generation++
        currentTree = null
        _photos.value = emptyList()
        scannedFiles.clear()
        mscFileMap.clear()
        simFileMap.clear()
        safUriMap.clear()
        runCatching { activeMscDevice?.close() }
        activeMscDevice = null
        activeFileSystem = null
        runCatching { activeMtpDevice?.close() }
        activeMtpDevice = null
        runCatching { activeMtpConn?.close() }
        activeMtpConn = null
    }
}
