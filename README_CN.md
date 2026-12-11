<p align="center"><img src="docs/images/darkroom-cover.jpg" width="100%" alt="银色数码相机、花卉印相与显示同一张照片的手机"></p>

<h1 align="center">CCD-Film</h1>

<p align="center"><strong>把相机里的 RAW 和 JPEG，带进手机暗房。</strong><br>
<sub>Android 8.0+ &nbsp; · &nbsp; 离线显影 &nbsp; · &nbsp; 1.0.0-alpha</sub></p>

<p align="center"><a href="README.md">English</a> · <strong>简体中文</strong> &nbsp; | &nbsp; <a href="#gallery">显影样片</a> · <a href="#workflow">使用流程</a> · <a href="#build">源码构建</a></p>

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
