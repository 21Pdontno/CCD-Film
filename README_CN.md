<h1 align="center"><img src="docs/images/ccd-film-centered-ee320715.jpg" width="100%" alt="CCD-Film"></h1>

<p align="center"><strong>把相机里的 RAW 和 JPEG，带进手机暗房。</strong><br>
<sub>Android 8.0+ &nbsp; · &nbsp; 离线显影 &nbsp; · &nbsp; 1.0.0-alpha</sub></p>

<p align="center"><a href="README.md">English</a> · <strong>简体中文</strong> &nbsp; | &nbsp; <a href="#gallery">显影样片</a> · <a href="#workflow">使用流程</a> · <a href="#build">源码构建</a></p>

## 一台相机，一间随身暗房

CCD-Film 是给数码相机用户做的 Android 暗房。扫街回来，把存储卡接上手机，就能从一卷照片里挑片、试色、印放，再把成片存进相册。整个流程在手机上完成，原片留在卡里。拍 RAW 时可以从传感器数据开始显影；只有相机直出的 JPEG，也能用同一套胶卷、相纸和边框。

应用里的三个入口对应三件事：**「相机」**负责看卡、挑片和显影；**「边框」**用来单独装裱照片、调整画面在框里的位置；**「我的」**收着常用胶卷和相纸，也能导入自己的 LUT、设置导出画质。

<a name="gallery"></a>

## 显影样片

从 26 款胶片风格中挑一卷。看人像时比较肤色和高光，看街角夜景时留意招牌周围的光晕。

![人像、夜景、公园与静物的显影前后对照](docs/images/before_after_showcase.png)

<p align="center"><sub>显影前后对照 · 人像 / 夜景 / 午后公园 / 黑白静物</sub></p>

<a name="workflow"></a>

## 从存储卡到第一张成片

1. 打开「相机」，接入读卡器并授权访问照片，也可以通过系统文件选择器导入。相机直连取决于设备的 USB 模式和手机的支持情况。
2. 选一张照片，在胶卷拨轮中挑选风格。按住「对比」检查原图，再微调曝光、颗粒或光晕。
3. 从「标准扫描」开始，切换相纸观察同一张照片的肤色、黑位和高光变化。需要相框时可调整构图与印字。
4. 导出 JPEG，或将一组照片批量导出。「我的」里可以设置 JPEG 质量、EXIF 和胶卷标记。

![应用界面与胶卷选择](docs/images/hero_showcase.png)

## 选胶卷与相纸

人像可从 Portra 400 开始，夜景试试 CineStill 800T，黑白街拍可选 Tri-X 400。想沿用自己的配色，可以导入每轴 2–65 个采样点的三维 `.cube` LUT。

![同一张底片在不同印相设置下的效果](docs/images/print_papers_comparison.png)

应用提供标准扫描和九款印相预设。固定胶片和曝光再切换相纸，最容易看清纸面反差的差别。

<details>
<summary>展开胶卷图鉴</summary>

![内置胶卷外观](docs/images/canisters_gallery.png)

</details>

### 怎样读到卡里的照片

| 照片在哪里 | 怎么打开 |
| --- | --- |
| 手机里已经有照片 | 从系统文件选择器打开一张 RAW 或 JPEG，直接进入编辑器。 |
| SD 卡接在 USB 读卡器上 | 在「相机」页授权 USB 访问。直读路径适用于支持的 FAT32 设备；如果 Android 已挂载卡，在系统文件选择器中选卡上的 `DCIM` 文件夹。 |
| 相机用数据线连接手机 | 应用会尝试通过 PTP/MTP 访问照片。能否读取取决于相机的 USB 模式、手机和连接线；也可以取卡用读卡器。 |

同一张照片同时拍了 RAW 和 JPEG 时，可以在「我的」设置优先读取 RAW。编辑时用缩小的预览快速比较不同胶卷，保存时再读取源文件进行全分辨率显影。

### 怎样调出自己想要的质感

先选胶卷决定基本色彩，再用曝光、色温和色偏校正画面。夜景可以用光晕观察招牌边缘的变化，用柔光控制亮部扩散；颗粒强度和大小分开调，适合在固定构图上逐项比较。选黑白卷后，还可以试黄、橙、红或绿滤镜，观察彩色物体转成灰阶时的明暗关系。

| 拿哪张照片试 | 胶卷与印相起点 | 重点看哪里 |
| --- | --- | --- |
| 窗边人像 | Portra 400 → 标准扫描，再换 Portra Endura | 保持曝光不动，比较肤色和脸部高光。 |
| 入夜街景 | CineStill 800T → Vision 2383 | 对照招牌周围的光晕，以及暗部保留下来的层次。 |
| 黑白静物 | Tri-X 400 → Ilford Warmtone FB | 从亮部纸白看到阴影，在中间调检查颗粒。 |

## 装裱与交付

**单张精修。** 在「边框」里选画廊 EXIF 白边、拍立得、宝丽来 600、35mm 齿孔或反转片幻灯框。拖动画面、双指缩放，把主体放进窗口；印字和日期印可按照片需要取舍。

**一组照片统一出片。** 从相机列表选中要导出的照片，或对整组使用批量导出。先抽一张预览，再统一指定胶卷、相纸、边框和日期印。批量任务使用面板里选的组合，其余显影参数取默认值。完成时会显示成功张数；Android 10 及以上可把一组照片存到 `Pictures/CCD-Film` 下的自定义子目录。

**分享前的设置。** JPEG 质量范围为 75–100。保留 EXIF 时，如果源文件带有 GPS 信息，导出图可能包含经纬度。需要隐藏拍摄地点时，导出前在「我的」关闭保留 EXIF；是否写入胶卷名称可另行设置。

<a name="build"></a>

## 从源码构建

准备 JDK 21、Gradle 8.9、Android SDK 35、NDK 28.2.13676358 和 CMake 3.22.1。首次检出后，在仓库根目录运行以下命令。已有相应版本的 LibRaw 源码时可跳过第一行。

```sh
git clone --depth 1 --branch 0.21.3 https://github.com/LibRaw/LibRaw.git app/src/main/cpp/third_party/LibRaw
gradle assembleDebug
```

安装包路径 `app/build/outputs/apk/debug/app-debug.apk`。

[构建工作流](.github/workflows/android-build.yml) · [显影引擎](app/src/main/cpp/film_engine.cpp) · [预设目录](app/src/main/java/com/lx3/mfilm/model/FilmModels.kt)

项目声明采用 GPL-3.0-or-later。配套色表和第三方库的来源及许可见[第三方声明](THIRD_PARTY_NOTICES.md)。
