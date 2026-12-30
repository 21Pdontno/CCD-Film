import androidx.compose.runtime.*
import androidx.compose.ui.window.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.input.key.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import com.lx3.mfilm.platform.*
import com.lx3.mfilm.studio.*
import com.lx3.mfilm.ui.*
import java.awt.Dimension
import java.awt.datatransfer.DataFlavor
import java.awt.dnd.DnDConstants
import java.awt.dnd.DropTarget
import java.awt.dnd.DropTargetAdapter
import java.awt.dnd.DropTargetDropEvent
import javax.swing.JFileChooser
import javax.swing.SwingUtilities
import java.io.File

fun main(args: Array<String>) {
    if (args.contains("--mcp")) {
        runMcpServer(args.filterNot { it == "--mcp" }.toTypedArray())
        return
    }
    System.setProperty("java.io.tmpdir", desktopContext.cacheDir.path)
    System.setProperty("skiko.library.path", File(home, "native").path)
    val log = java.io.PrintStream(File(dataRoot, "last-run.log"))
    System.setErr(log)
    System.load(File(home, "native/libraw.dll").absolutePath)
    javax.imageio.ImageIO.setUseCache(false)

    application {
        val vm = remember { MainViewModel(desktopContext, autoConnect = args.isEmpty()) }
        val controller = remember { StudioController(vm) }
        var legacyMode by remember { mutableStateOf(false) }

        val icon = remember {
            androidx.compose.ui.graphics.painter.BitmapPainter(
                Assets.open("ccd-icon.png").use { checkNotNull(BitmapFactory.decodeStream(it)).displayImage() }
            )
        }
        val state = rememberWindowState(width = 1440.dp, height = 900.dp)

        Window(
            onCloseRequest = {
                val active = vm.editorState.value.activePhoto
                if (active != null && controller.restoredForPhotoId == active.id) {
                    controller.saveActivePhotoSettings(active, vm.editorState.value.settings)
                }
                controller.persist()
                vm.onCleared()
                runCatching { log.flush(); log.close() }
                exitApplication()
            },
            title = if (legacyMode) "CCD-Film · 精简/视频模式" else "CCD-Film Studio",
            state = state,
            icon = icon,
            onPreviewKeyEvent = { e ->
                // Always track modifier keys for Ctrl+Click / Shift+Click multi-selection
                controller.ctrlDown = e.isCtrlPressed
                controller.shiftDown = e.isShiftPressed
                // Ignore single-key shortcuts while typing inside a dialog or AI chat text field
                val hasActiveModal = controller.showExportDialog ||
                    controller.showDeleteDialog ||
                    controller.showSettingsDialog ||
                    controller.showAiOptimizeDialog ||
                    controller.showAiCommandDialog ||
                    controller.showLanRelayDialog ||
                    controller.showShortcutsDialog ||
                    controller.textInputActive
                val inEditor = vm.editorState.value.activePhoto != null
                val ch = e.utf16CodePoint
                if (legacyMode) {
                    when {
                        e.key == Key.Spacebar && inEditor -> {
                            if (e.type == KeyEventType.KeyDown) vm.setCompareOriginal(true)
                            else if (e.type == KeyEventType.KeyUp) vm.setCompareOriginal(false)
                            true
                        }
                        e.type != KeyEventType.KeyDown -> false
                        e.key == Key.Escape && back != null -> { back?.invoke(); true }
                        e.key == Key.DirectionLeft && inEditor -> { vm.navigatePhoto(-1); true }
                        e.key == Key.DirectionRight && inEditor -> { vm.navigatePhoto(1); true }
                        e.key == Key.F5 -> { vm.scanUsbCamera(); true }
                        e.isCtrlPressed && e.key == Key.Z && inEditor -> { if (e.isShiftPressed) vm.redo() else vm.undo(); true }
                        e.isCtrlPressed && e.key == Key.Y && inEditor -> { vm.redo(); true }
                        e.isCtrlPressed && e.key == Key.S && vm.editorState.value.previewBitmap != null -> { vm.exportCurrentPhoto(); true }
                        else -> false
                    }
                } else if (hasActiveModal) {
                    if (e.type == KeyEventType.KeyDown && e.key == Key.Escape) {
                        controller.showExportDialog = false
                        controller.showDeleteDialog = false
                        controller.showSettingsDialog = false
                        controller.showAiOptimizeDialog = false
                        controller.showAiCommandDialog = false
                        controller.showLanRelayDialog = false
                        controller.showShortcutsDialog = false
                        true
                    } else false
                } else {
                    val digitRating = when {
                        e.isCtrlPressed || e.isAltPressed -> null
                        e.key == Key.Zero || e.key == Key.NumPad0 || ch == '0'.code -> 0
                        e.key == Key.One || e.key == Key.NumPad1 || ch == '1'.code -> 1
                        e.key == Key.Two || e.key == Key.NumPad2 || ch == '2'.code -> 2
                        e.key == Key.Three || e.key == Key.NumPad3 || ch == '3'.code -> 3
                        e.key == Key.Four || e.key == Key.NumPad4 || ch == '4'.code -> 4
                        else -> null
                    }
                    when {
                        e.key == Key.Spacebar && inEditor && controller.viewMode == StudioViewMode.EDIT -> {
                            if (e.type == KeyEventType.KeyDown) vm.setCompareOriginal(true)
                            else if (e.type == KeyEventType.KeyUp) vm.setCompareOriginal(false)
                            true
                        }
                        e.type != KeyEventType.KeyDown -> false
                        // Star ratings (top-row 0-4, numpad 0-4, IME utf16 fallback; Shift auto-advances!)
                        digitRating != null -> { controller.rateAndMaybeAdvance(digitRating, autoAdvance = e.isShiftPressed); true }
                        !e.isCtrlPressed && (e.key == Key.Five || e.key == Key.NumPad5 || ch == '5'.code) -> {
                            controller.lastStatus = "当前分组支持 1–4 星（按 1–4 打星、Shift+1–4 打星并切下一张、0 清除）"
                            true
                        }
                        // Navigation: arrows, Home/End, PageUp/PageDown, Enter in grid
                        e.key == Key.DirectionLeft || e.key == Key.DirectionUp -> { controller.stepInFiltered(-1); true }
                        e.key == Key.DirectionRight || e.key == Key.DirectionDown -> { controller.stepInFiltered(1); true }
                        e.key == Key.MoveHome -> { controller.stepToEdge(toEnd = false); true }
                        e.key == Key.MoveEnd -> { controller.stepToEdge(toEnd = true); true }
                        e.key == Key.PageUp -> { controller.stepInFiltered(-10); true }
                        e.key == Key.PageDown -> { controller.stepInFiltered(10); true }
                        e.key == Key.Enter && controller.viewMode == StudioViewMode.GRID && inEditor -> {
                            controller.viewMode = StudioViewMode.EDIT; true
                        }
                        // Standard Esc behavior: exit immersive -> clear multi-select -> switch back to grid
                        e.key == Key.Escape -> {
                            when {
                                controller.showFilmQuickPicker -> controller.showFilmQuickPicker = false
                                controller.immersiveMode -> controller.immersiveMode = false
                                controller.selectedKeys.size > 1 -> {
                                    val active = vm.editorState.value.activePhoto
                                    controller.selectedKeys = active?.let { setOf(photoStableKey(it)) } ?: emptySet()
                                }
                                controller.viewMode == StudioViewMode.EDIT -> controller.viewMode = StudioViewMode.GRID
                            }
                            true
                        }
                        // Compare toggle (\ backslash - Lightroom standard)
                        !e.isCtrlPressed && (e.key == Key.Backslash || ch == '\\'.code) && inEditor -> {
                            vm.setCompareOriginal(!vm.editorState.value.isComparingOriginal); true
                        }
                        // Immersive / Zen preview (Tab or F)
                        !e.isCtrlPressed && (e.key == Key.Tab || e.key == Key.F) -> {
                            controller.immersiveMode = !controller.immersiveMode
                            controller.lastStatus = if (controller.immersiveMode) "已进入沉浸预览（按 Tab / F / Esc 退出）" else "已退出沉浸预览"
                            true
                        }
                        // Film stock quick switching ([ / ] all, Shift+[ / ] favorites, IME 【/】 supported)
                        !e.isCtrlPressed && !e.isAltPressed && (e.key == Key.LeftBracket || ch == '['.code || ch == '{'.code || ch == '【'.code) && inEditor -> {
                            controller.stepFilmStock(-1, favoritesOnly = e.isShiftPressed); true
                        }
                        !e.isCtrlPressed && !e.isAltPressed && (e.key == Key.RightBracket || ch == ']'.code || ch == '}'.code || ch == '】'.code) && inEditor -> {
                            controller.stepFilmStock(1, favoritesOnly = e.isShiftPressed); true
                        }
                        !e.isCtrlPressed && !e.isAltPressed && (e.key == Key.Q || ch == 'q'.code || ch == 'Q'.code) && inEditor -> {
                            controller.showFilmQuickPicker = !controller.showFilmQuickPicker; true
                        }
                        // Exclude / Restore (X / U / P)
                        (e.key == Key.X || ch == 'x'.code || ch == 'X'.code) && !e.isCtrlPressed -> { controller.toggleExcludedActiveOrSelected(); true }
                        (e.key == Key.U || e.key == Key.P || ch == 'u'.code || ch == 'p'.code) && !e.isCtrlPressed -> {
                            controller.setExcluded(controller.targetItems(), false); true
                        }
                        // Grid toggle (G)
                        (e.key == Key.G || ch == 'g'.code) && !e.isCtrlPressed -> {
                            controller.viewMode = if (controller.viewMode == StudioViewMode.EDIT) StudioViewMode.GRID else StudioViewMode.EDIT
                            true
                        }
                        // Reset current photo (R) with Undo support
                        (e.key == Key.R || ch == 'r'.code) && !e.isCtrlPressed && inEditor -> {
                            vm.resetAdjustments()
                            controller.lastStatus = "已重置当前照片参数（Ctrl+Z 可撤销）"
                            true
                        }
                        // Zoom shortcuts (Ctrl + =/+ / - / 0)
                        e.isCtrlPressed && (e.key == Key.Equals || e.key == Key.NumPadAdd || ch == '+'.code) -> {
                            controller.canvasZoom = (controller.canvasZoom * 1.25f).coerceIn(1f, 6f); true
                        }
                        e.isCtrlPressed && (e.key == Key.Minus || e.key == Key.NumPadSubtract || ch == '-'.code) -> {
                            controller.canvasZoom = (controller.canvasZoom / 1.25f).coerceIn(1f, 6f); true
                        }
                        e.isCtrlPressed && (e.key == Key.Zero || e.key == Key.NumPad0) -> {
                            controller.canvasZoom = 1f; true
                        }
                        // Delete / Refresh / Open / Export / SelectAll / Copy / Paste / Undo / Redo
                        e.key == Key.Delete -> { controller.requestDelete(controller.targetItems()); true }
                        e.key == Key.F5 -> { vm.scanUsbCamera(); true }
                        e.isCtrlPressed && e.key == Key.O -> { controller.pendingOpenFolder = true; true }
                        e.isCtrlPressed && e.key == Key.E -> { controller.showExportDialog = true; true }
                        e.isCtrlPressed && e.key == Key.A -> {
                            val filtered = controller.currentFilteredPhotos(vm.usbPhotos.value)
                            controller.selectedKeys = filtered.map(::photoStableKey).toSet()
                            controller.lastStatus = "已全选当前分组 ${filtered.size} 张"
                            true
                        }
                        e.isCtrlPressed && e.key == Key.C -> { controller.copyCurrentSettings(); true }
                        e.isCtrlPressed && e.key == Key.V -> { controller.pasteSettingsToTargets(); true }
                        e.isCtrlPressed && e.key == Key.Z && inEditor -> { if (e.isShiftPressed) vm.redo() else vm.undo(); true }
                        e.isCtrlPressed && e.key == Key.Y && inEditor -> { vm.redo(); true }
                        e.isCtrlPressed && e.isShiftPressed && e.key == Key.S -> { controller.showExportDialog = true; true }
                        e.isCtrlPressed && e.key == Key.S && inEditor -> {
                            vm.editorState.value.activePhoto?.let { active ->
                                controller.selectedKeys = setOf(photoStableKey(active))
                                controller.showExportDialog = true
                            }
                            true
                        }
                        else -> false
                    }
                }
            }
        ) {
            window.minimumSize = if (legacyMode) Dimension(480, 680) else Dimension(1100, 680)

            DisposableEffect(window) {
                val target = DropTarget(window, DnDConstants.ACTION_COPY, object : DropTargetAdapter() {
                    override fun drop(dtde: DropTargetDropEvent) {
                        runCatching {
                            dtde.acceptDrop(DnDConstants.ACTION_COPY)
                            val files = dtde.transferable.getTransferData(DataFlavor.javaFileListFlavor) as? List<*>
                            val first = files?.firstOrNull() as? File ?: return
                            SwingUtilities.invokeLater {
                                when {
                                    first.isDirectory -> vm.openSafCameraFolder(Uri(first.absolutePath))
                                    first.extension.equals("cube", true) -> vm.importCubeLut(Uri(first.absolutePath))
                                    first.extension.lowercase() in setOf("mp4", "mov", "avi", "mts", "m2ts", "mkv", "mpg", "mpeg") ||
                                        (first.extension.lowercase() in setOf("jpg", "jpeg") && com.lx3.mfilm.model.MotionPhotoCodec.isMotionPhoto(first)) -> {
                                        legacyMode = true
                                        vm.openVideoUri(Uri(first.absolutePath))
                                    }
                                    first.isFile -> controller.openSingleFileWithSiblings(first)
                                }
                            }
                        }
                        dtde.dropComplete(true)
                    }
                }, true)
                onDispose { target.isActive = false }
            }

            fun choose(folder: Boolean = false, title: String? = null, initial: File? = null, action: (Uri) -> Unit) {
                val dialog = JFileChooser(initial?.takeIf { it.exists() }).apply {
                    fileSelectionMode = if (folder) JFileChooser.DIRECTORIES_ONLY else JFileChooser.FILES_ONLY
                    dialogTitle = title ?: if (folder) "选择相机或照片文件夹" else "打开照片或 LUT"
                }
                if (dialog.showOpenDialog(window) == JFileChooser.APPROVE_OPTION) {
                    action(Uri(dialog.selectedFile.absolutePath))
                }
            }

            val mcpConfigJson = remember {
                val cmdFile = File(home.parentFile ?: home, "ccd-film-mcp.cmd")
                val escaped = cmdFile.absolutePath.replace("\\", "\\\\").replace("\"", "\\\"")
                """
                {
                  "mcpServers": {
                    "ccd-film": {
                      "command": "$escaped",
                      "args": []
                    }
                  }
                }
                """.trimIndent()
            }

            if (legacyMode) {
                MaterialTheme(colorScheme = darkColorScheme()) {
                    DarkroomApp(
                        vm,
                        { choose(action = vm::openLocalUri) },
                        { choose(action = vm::loadFrameSourceFromUri) },
                        { choose(action = vm::importDiyFramePng) },
                        { choose(action = vm::openVideoUri) },
                        { choose(true, action = vm::openSafCameraFolder) },
                        { choose(action = vm::importCubeLut) },
                        mcpConfigJson = mcpConfigJson
                    )
                }
            } else {
                MaterialTheme(colorScheme = studioDarkColorScheme()) {
                    DesktopStudio(
                        controller = controller,
                        chooseOpenFile = {
                            choose(title = "导入单张照片（自动加载同目录）") { uri ->
                                controller.openSingleFileWithSiblings(File(uri.path))
                            }
                        },
                        chooseOpenFolder = { choose(folder = true, title = "打开照片或 DCIM 文件夹", action = vm::openSafCameraFolder) },
                        chooseImportLut = { choose(title = "导入 .cube 3D-LUT", action = vm::importCubeLut) },
                        chooseDiyFramePng = { choose(title = "导入透明 PNG 边框", action = vm::importDiyFramePng) },
                        chooseExportDir = { initial, onPick ->
                            choose(folder = true, title = "选择导出文件夹", initial = initial) { uri ->
                                onPick(File(uri.path))
                            }
                        },
                        mcpConfigJson = mcpConfigJson,
                        onSwitchLegacyMobile = {
                            vm.selectTab(com.lx3.mfilm.model.MainTab.VIDEO)
                            legacyMode = true
                        }
                    )
                }
            }

            LaunchedEffect(Unit) {
                args.firstOrNull()?.let { name ->
                    val file = File(name)
                    if (file.isDirectory) vm.openSafCameraFolder(Uri(file.absolutePath))
                    else if (file.isFile) controller.openSingleFileWithSiblings(file)
                }
            }
        }
    }
}
