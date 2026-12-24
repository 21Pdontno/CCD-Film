# CCD-Film · Windows x64 测试版

把整个压缩包解压到电脑上可写的目录。保留 app、runtime 和 CCD-Film.exe 的相对位置，双击 CCD-Film.exe 即可。运行时已随附，日常使用无需安装 Java、Python 或 Android 模拟器。请勿把程序解压到相机卡上。

## 从相机到电脑

1. 用能传数据的 USB 线连接相机，选择 PC、USB 存储或读卡器模式。若资源管理器中出现盘符和 DCIM 文件夹，打开软件就会自动扫描。接入新盘后也会自动检查。
2. 需要指定另一张卡时，点右上角文件夹并选中它的 DCIM。也可把照片或文件夹拖到资源管理器里的 CCD-Film.exe 图标上打开。Windows 能挂载的 exFAT 和 FAT32 盘都可使用。
3. 只有 PTP/MTP 时，先确认资源管理器能浏览相机。按 F5 扫描，软件优先查找带 DCIM 的盘符，其次尝试第一台 Windows 便携设备。便携设备通过 Windows 驱动读取，部分相机只公开 JPEG，传输较慢时可改用读卡器。此路径仍待实机验证。
4. 同一文件夹的同名 RAW 和 JPEG 合并显示，在「我的」可调整读取优先级。若一份文件无法解码，会尝试另一份。单独选用内嵌 JPEG 时，输出尺寸受该预览图限制。
5. 打开照片，底栏「调节」默认进入「基础」影调（曝光 EV、高光、阴影、白色/黑色色阶、对比度、亮度、光感、清晰度、褪色、自然饱和度、饱和度、色温、色调），也可切换「细节 / 构图 / 人像」分别控制降噪、锐化、瘦脸和收下颌。先试瘦脸 20 和收下颌 10，按住对比观察轮廓。合照中的人共用力度。鼠标拖动调整取景，滚轮缩放。方向键切换照片，Ctrl + S 保存，Ctrl + Z/Y 撤销重做，Space 按住对比，Esc 返回。
6. 电脑版内置 **MCP stdio 服务**（`ccd-film-mcp.cmd`），支持让 AI 客户端理解项目逻辑并批量扫盘、调参、预览、保存配方及批量导出，详见随附的 `MCP使用说明.md` 或软件「我的 → AI MCP 批量接口」。

成片保存在程序目录的 Pictures/CCD-Film，可使用批量导出子目录。配方、设置与缓存保存在 Data。电脑端只读访问相机，不提供删除原片操作。移动或更新程序前请保留 Pictures 和 Data。文件选择器、系统相册和边框文字排印采用 Windows 实现。

## 从源码构建

在项目 android-app 根目录使用 x64 JDK 21、Gradle 8.9、VS Build Tools 的 x64 C++ 工具链、CPython 3.10。JAVA_HOME 指向 JDK，LIBRAW_WIN 指向解压后的 LibRaw 0.22.3 官方 Win64 SDK，BRIDGE_ENV 指向项目内独立虚拟环境。可在 x64 Native Tools 命令行执行，也可设置 VC_DEV 指向 VsDevCmd.bat。

```bat
call desktop\native\build.cmd
"%BRIDGE_ENV%\Scripts\python.exe" -m pip install mediapipe==0.10.33 pywin32==312 Pillow==12.3.0 pillow-heif==1.8.1 PyInstaller==6.22.3
"%BRIDGE_ENV%\Scripts\python.exe" -m PyInstaller --noconfirm --workpath desktop/build/bridge-build --specpath desktop/build --distpath desktop/build --name ccd-bridge --add-binary "%BRIDGE_ENV%\Lib\site-packages\mediapipe\tasks\c\libmediapipe.dll:." --exclude-module numpy --exclude-module cv2 --exclude-module matplotlib --exclude-module tkinter --hidden-import win32timezone desktop/bridge.py
call gradle -p desktop bundle
python desktop/package.py desktop/build/release
```

构建输出路径应为空。人脸检测通过固定版本的 MediaPipe C 接口调用，升级前请核对结构体布局。显影、调节、主界面、配方和编辑流程与 Android 共用。独立构建无需 Android SDK。

可用 gradle -p desktop smoke -Psamples=D:/path/to/raw -Pportrait=D:/path/to/portrait.jpg 做回归。RAW 目录仅放测试 RAW，人像需为清晰的单人正脸。可加 -PcardIndexOnly=E:/DCIM 只统计指定卡的目录，解码和导出仍使用测试样片。

