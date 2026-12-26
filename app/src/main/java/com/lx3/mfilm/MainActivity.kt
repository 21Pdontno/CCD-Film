package com.lx3.mfilm

import android.content.Intent
import android.graphics.Color
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.os.Build
import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.lifecycle.lifecycleScope
import com.lx3.mfilm.ui.DarkroomApp
import com.lx3.mfilm.ui.MainViewModel
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels()

    private val pickLocalPhotoLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.openLocalUri(uri)
        }
    }

    private val pickFramePhotoLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.loadFrameSourceFromUri(uri)
        }
    }

    private val pickDiyFramePngLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.importDiyFramePng(uri)
        }
    }

    private val pickVideoLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.openVideoUri(uri)
        }
    }

    private val pickCubeLutLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.importCubeLut(uri)
        }
    }

    private val pickRecipeFileLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            val text = runCatching {
                contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
            }.getOrNull()
            if (text.isNullOrBlank()) {
                viewModel.showToast("无法读取配方文件")
            } else {
                lifecycleScope.launch {
                    val err = viewModel.importRecipeText(text)
                    if (err != null) viewModel.showToast("导入失败：$err")
                }
            }
        }
    }

    private val pickCameraFolderLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { treeUri ->
        if (treeUri != null) {
            viewModel.openSafCameraFolder(treeUri)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )
        handleUsbIntent(intent)
        viewModel.onScheduleOsBackgroundScan = { paths ->
            com.lx3.mfilm.ai.DarkroomScanWorker.enqueue(applicationContext, paths)
        }

        setContent {
            DarkroomApp(
                viewModel = viewModel,
                onPickLocalPhoto = {
                    pickLocalPhotoLauncher.launch(arrayOf("image/*", "application/octet-stream", "*/*"))
                },
                onPickFramePhoto = {
                    pickFramePhotoLauncher.launch(arrayOf("image/*", "application/octet-stream", "*/*"))
                },
                onImportDiyFramePng = {
                    pickDiyFramePngLauncher.launch(arrayOf("image/png", "image/*"))
                },
                onPickVideo = {
                    pickVideoLauncher.launch(arrayOf("video/*", "image/jpeg", "image/*"))
                },
                onPickCameraFolder = {
                    // Start on the removable volume when Android has already mounted the camera.
                    val initialDirectory = runCatching {
                        val card = getSystemService(android.os.storage.StorageManager::class.java)
                            .storageVolumes.singleOrNull { it.isRemovable &&
                                it.state in setOf(android.os.Environment.MEDIA_MOUNTED, android.os.Environment.MEDIA_MOUNTED_READ_ONLY) }
                        card?.uuid?.let { android.provider.DocumentsContract.buildDocumentUri(
                            "com.android.externalstorage.documents", "$it:DCIM") }
                    }.getOrNull()
                    pickCameraFolderLauncher.launch(initialDirectory)
                },
                onImportCubeLut = {
                    pickCubeLutLauncher.launch(arrayOf("*/*"))
                },
                onShareRecipeText = { name, shareCode ->
                    val sendIntent = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_SUBJECT, "CCD-Film 配方：$name")
                        putExtra(Intent.EXTRA_TEXT, "CCD-Film 胶片配方「$name」\n\n$shareCode")
                    }
                    startActivity(Intent.createChooser(sendIntent, "分享配方"))
                },
                onImportRecipeFile = {
                    pickRecipeFileLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
                }
            )
        }
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        val inEditor = viewModel.editorState.value.activePhoto != null && viewModel.editorState.value.totalCameraPhotos > 1
        if (inEditor && viewModel.preferences.value.volumeKeyNavigate) {
            when (keyCode) {
                KeyEvent.KEYCODE_VOLUME_DOWN -> { viewModel.navigatePhoto(1); return true }
                KeyEvent.KEYCODE_VOLUME_UP -> { viewModel.navigatePhoto(-1); return true }
            }
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleUsbIntent(intent)
    }

    private fun handleUsbIntent(intent: Intent?) {
        if (intent?.action == UsbManager.ACTION_USB_DEVICE_ATTACHED) {
            val device: UsbDevice? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                intent.getParcelableExtra(UsbManager.EXTRA_DEVICE, UsbDevice::class.java)
            } else {
                @Suppress("DEPRECATION")
                intent.getParcelableExtra(UsbManager.EXTRA_DEVICE)
            }
            if (device != null) {
                viewModel.scanUsbCamera()
            }
        }
    }
}
