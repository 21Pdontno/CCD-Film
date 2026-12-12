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
import androidx.core.content.ContextCompat
import androidx.documentfile.provider.DocumentFile
import androidx.exifinterface.media.ExifInterface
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
            0x177C to "Leica"
        )
        private val RAW_EXTS = ALL_RAW_EXTS
        private val JPG_EXTS = setOf("jpg", "jpeg")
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

    private val scannedFiles = mutableMapOf<String,Pair<Long,Long>>()
    private var activeMscDevice: UsbMassStorageDevice? = null
    private var activeFileSystem: FileSystem? = null
    private val mscFileMap = mutableMapOf<String, UsbFile>()

    // Optional virtual LX3 SD folder for Android Emulator / offline testing (never overrides real USB)
    private val simFileMap = mutableMapOf<String, File>()

    // SAF (Storage Access Framework) mounted camera USB volume map (100% compatible with HyperOS / Android 14-15!)
    private val safUriMap = mutableMapOf<String, Uri>()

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
        val filter = IntentFilter().apply {
            addAction(ACTION_USB_PERMISSION)
            addAction(UsbManager.ACTION_USB_DEVICE_ATTACHED)
            addAction(UsbManager.ACTION_USB_DEVICE_DETACHED)
        }
        ContextCompat.registerReceiver(context, usbReceiver, filter, ContextCompat.RECEIVER_EXPORTED)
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
        val list = usbManager.deviceList.values
        if (list.isEmpty()) return null
        return list.firstOrNull { it.vendorId in CAMERA_VENDOR_NAMES }
            ?: list.firstOrNull { dev ->
                (0 until dev.interfaceCount).any { dev.getInterface(it).interfaceClass == 8 }
            }
            ?: list.firstOrNull { dev ->
                (0 until dev.interfaceCount).any { dev.getInterface(it).interfaceClass == 6 }
            }
            ?: list.firstOrNull()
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

    suspend fun connectAndScan(targetDevice: UsbDevice? = null) = withContext(Dispatchers.IO) {
        usbIoMutex.withLock {
            val device = targetDevice ?: findCandidateCameraDevice()
            if (device == null) {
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
                delay(350)
                for (attempt in 1..3) {
                    val mscDevices = UsbMassStorageDevice.getMassStorageDevices(context)
                    val matchedMsc = mscDevices.firstOrNull { it.usbDevice.deviceId == device.deviceId }

                    if (matchedMsc == null) {
                        lastMscError = "未匹配到 Mass Storage 接口"
                        break
                    }
                    try {
                        matchedMsc.init()
                        // Iterate ALL partitions (supports multi-partition & multi-LUN card readers!)
                        val volumes = matchedMsc.partitions.mapNotNull { runCatching { it.fileSystem }.getOrNull() }
                        if (volumes.isEmpty()) error("未检测到可读取分区，请通过系统选择 DCIM 文件夹")
                        val fs = volumes.first()
                        activeMscDevice = matchedMsc
                        activeFileSystem = fs
                        val items = volumes.flatMapIndexed { index, volume -> scanMscFileSystem(volume, index) }
                        publish(items)
                        _connectionState.value = CameraConnectionState.ConnectedMsc(
                            deviceName = devName,
                            volumeLabel = fs.volumeLabel.ifBlank { "SD Card" }
                        )
                        return@withLock
                    } catch (e: Exception) {
                        lastMscError = "${e.javaClass.simpleName}: ${e.message ?: "init failed"}"
                        runCatching { matchedMsc.close() }
                        closeAll()
                        if (attempt < 3) delay(500)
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

            // MSC-only device failed all 3 libaums attempts (typically HyperOS/Android 14+ kernel usb-storage took ownership)
            _connectionState.value = CameraConnectionState.Error(
                "系统已接管相机 U 盘（${lastMscError ?: "SCSI busy"}）。请直接点下方「打开相机 U 盘」选择 LX3 的 DCIM 目录！"
            )
        }
    }

    // Channel 3: SAF DocumentTree reader (100% compatible with HyperOS / MIUI / ColorOS / OriginOS / Android 14-15)
    suspend fun connectSafTree(treeUri: Uri) = withContext(Dispatchers.IO) {
        usbIoMutex.withLock {
            closeAll()
            currentTree = treeUri
            _connectionState.value = CameraConnectionState.Connecting("系统挂载的相机 U 盘")
            try {
                val root = DocumentFile.fromTreeUri(context, treeUri)
                    ?: throw IllegalStateException("无法打开所选目录")
                val dcim = root.listFiles().firstOrNull {
                    it.isDirectory && it.name.equals("DCIM", ignoreCase = true)
                }
                val scanRoot = dcim ?: root
                val items = scanSafDirectory(scanRoot)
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

        fun walk(dir: DocumentFile, folderLabel: String) {
            val children = dir.listFiles()
            for (child in children) {
                val name = child.name ?: continue
                if (name.startsWith(".")) continue
                if (child.isDirectory) {
                    walk(child, "$folderLabel/$name")
                } else {
                    val dot = name.lastIndexOf('.')
                    if (dot <= 0) continue
                    val ext = name.substring(dot + 1).lowercase()
                    val base = name.substring(0, dot)
                    val groupKey = "$folderLabel/${base.uppercase()}"
                    if (ext !in RAW_EXTS && ext !in JPG_EXTS) continue

                    val fullKey = "$folderLabel/$name"
                    safUriMap[fullKey] = child.uri
                    scannedFiles[fullKey] = child.length() to child.lastModified()
                    val acc = grouped.getOrPut(groupKey) { PairAcc(base, folderLabel) }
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

        walk(rootDir, rootDir.name ?: "DCIM")

        return grouped.values
            .filter { acc -> acc.rawPath != null || acc.jpgPath != null }
            .sortedByDescending { it.lastMod }
            .map { acc ->
                CameraPhotoItem(
                    id = "saf:${acc.folder}/${acc.baseName}",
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
                    val groupKey = "$folderLabel/${base.uppercase()}"
                    if (ext !in RAW_EXTS && ext !in JPG_EXTS) continue

                    val fullKey = "$folderLabel/$name"
                    simFileMap[fullKey] = child
                    scannedFiles[fullKey] = child.length() to child.lastModified()
                    val acc = grouped.getOrPut(groupKey) { PairAcc(base, folderLabel) }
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
                    id = "sim:${acc.folder}/${acc.baseName}",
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
                    val groupKey = "$folderLabel/${base.uppercase()}"
                    if (ext !in RAW_EXTS && ext !in JPG_EXTS) continue

                    val fullKey = "$folderLabel/$name"
                    mscFileMap[fullKey] = child
                    scannedFiles[fullKey] = child.length to child.lastModified()

                    val acc = grouped.getOrPut(groupKey) { PairAcc(base, folderLabel) }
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
                    id = "msc:${acc.folder}/${acc.baseName}",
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
            mtp.getObjectHandles(sid, 0, 0)?.forEach { handles.add(it) }
            mtp.getObjectHandles(sid, 0, -1)?.forEach { handles.add(it) }
            val visited = mutableSetOf<Int>()
            while (handles.isNotEmpty()) {
                val h = handles.removeFirst()
                if (!visited.add(h)) continue
                val info = mtp.getObjectInfo(h) ?: continue
                if (info.format == MtpConstants.FORMAT_ASSOCIATION) {
                    mtp.getObjectHandles(sid, 0, h)?.forEach { if (it !in visited) handles.add(it) }; continue
                }
                val fmt = info.format
                val name = info.name ?: continue
                val lower = name.lowercase()
                val ext = lower.substringAfterLast('.', "")
                val isRaw = ext in RAW_EXTS
                val isImg = fmt == MtpConstants.FORMAT_EXIF_JPEG ||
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
                        folderName = "PTP",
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

    suspend fun loadThumbnail(item: CameraPhotoItem): Bitmap? = withContext(Dispatchers.IO) {
        when (item.sourceType) {
            PhotoSourceType.USB_MSC -> {
                val jpgKey = item.jpgPath
                if (jpgKey != null) {
                    val file = materializeMscOrSimFile(jpgKey)
                    if (file != null) return@withContext decodeOrientedSampledBitmap(file, 360)
                }
                val rawKey = item.rawPath
                if (rawKey != null) {
                    val file = materializeMscOrSimFile(rawKey)
                    if (file != null) {
                        val thumb = NativeFilmEngine.extractRawThumbnailBitmap(file)
                        if (thumb != null) return@withContext thumb
                    }
                }
                null
            }
            PhotoSourceType.USB_MTP -> {
                val h = item.mtpObjectHandle ?: return@withContext null
                val bytes = usbIoMutex.withLock { activeMtpDevice?.getThumbnail(h) } ?: return@withContext null
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            }
            PhotoSourceType.SAF_TREE -> {
                val jpgKey = item.jpgPath
                if (jpgKey != null) {
                    val f = materializeSafFile(jpgKey)
                    if (f != null) return@withContext decodeOrientedSampledBitmap(f, 360)
                }
                val rawKey = item.rawPath
                if (rawKey != null) {
                    val f = materializeSafFile(rawKey)
                    if (f != null) return@withContext NativeFilmEngine.extractRawThumbnailBitmap(f)
                }
                null
            }
            PhotoSourceType.LOCAL_URI -> null
        }
    }

    suspend fun materializePhotoFile(item: CameraPhotoItem, preferRaw: Boolean): Pair<File, Boolean>? =
        withContext(Dispatchers.IO) {
            when (item.sourceType) {
                PhotoSourceType.USB_MSC -> {
                    if (preferRaw && item.rawPath != null) {
                        val f = materializeMscOrSimFile(item.rawPath)
                        if (f != null) return@withContext f to true
                    }
                    if (item.jpgPath != null) {
                        val f = materializeMscOrSimFile(item.jpgPath)
                        if (f != null) return@withContext f to false
                    }
                    if (item.rawPath != null) {
                        val f = materializeMscOrSimFile(item.rawPath)
                        if (f != null) return@withContext f to true
                    }
                    null
                }
                PhotoSourceType.USB_MTP -> {
                    val h = item.mtpObjectHandle ?: return@withContext null
                    val ext = (item.rawPath ?: item.jpgPath)?.substringAfterLast('.', "jpg") ?: "jpg"
                    val name = cachedName("$h:${item.sizeBytes}:${item.lastModified}",item.baseName+"."+ext)
                    val outFile = File(cacheDir(), "mtp_$name")
                    if (!outFile.exists() || outFile.length()==0L || (item.sizeBytes>0 && outFile.length()!=item.sizeBytes)) {
                        val ok = usbIoMutex.withLock {
                            item.scanGeneration==generation && activeMtpDevice?.importFile(h, outFile.absolutePath) == true
                        }
                        if (!ok) { outFile.delete(); return@withContext null }
                    }
                    outFile to item.hasRaw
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
        }

    private suspend fun materializeMscOrSimFile(key: String): File? {
        simFileMap[key]?.let { if (it.exists()) return it }

        val usbFile = mscFileMap[key] ?: return null
        val safeName = cachedName("${activeMscDevice?.usbDevice?.deviceId}:${usbFile.lastModified()}:${usbFile.length}",key)
        val outFile = File(cacheDir(), "msc_$safeName")
        if (outFile.exists() && outFile.length() == usbFile.length && usbFile.length > 0L) {
            return outFile
        }
        return usbIoMutex.withLock {
            if (outFile.exists() && outFile.length() == usbFile.length && usbFile.length > 0L) {
                return@withLock outFile
            }
            runCatching {
                UsbFileInputStream(usbFile).use { input ->
                    FileOutputStream(outFile).use { output ->
                        val buf = ByteArray(64 * 1024)
                        while (true) {
                            val read = input.read(buf)
                            if (read <= 0) break
                            output.write(buf, 0, read)
                        }
                    }
                }
                outFile
            }.getOrNull()
        }
    }

    private val safWriteLock = Any()

    private fun materializeSafFile(key: String): File? {
        val uri = safUriMap[key] ?: return null
        val safeName = cachedName(uri.toString()+":"+DocumentFile.fromSingleUri(context,uri)?.lastModified(),key)
        val outFile = File(cacheDir(), "saf_$safeName")
        if (outFile.exists() && outFile.length() > 0L) return outFile
        return synchronized(safWriteLock) {
            if (outFile.exists() && outFile.length() > 0L) return@synchronized outFile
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
                if (!tmpFile.renameTo(outFile)) {
                    tmpFile.copyTo(outFile, overwrite = true)
                    tmpFile.delete()
                }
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
