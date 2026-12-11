[English](README.md) · **简体中文**

# CCD-Film · 安卓随身暗房

从读卡器导入相机 RAW 或 JPEG，在手机上选胶卷、换相纸，把照片显影成 JPEG。显影在 Android 设备上完成，相机可以继续使用原有固件。

**Android 8.0 及以上 · 1.0.0-alpha · 26 款内置胶片风格**

![人像、夜景、公园与静物的显影前后对照](docs/images/before_after_showcase.png)

## 从存储卡到第一张成片

1. 打开「相机」，接入读卡器并授权访问照片，也可以通过系统文件选择器导入。相机直连取决于设备的 USB 模式和手机的支持情况。
2. 选一张照片，在胶卷拨轮中挑选风格。按住「对比」检查原图，再微调曝光、颗粒或光晕。
3. 从「标准扫描」开始，切换相纸观察同一张照片的肤色、黑位和高光变化。需要相框时可调整构图与印字。
4. 导出 JPEG，或将一组照片批量导出。「我的」里可以设置 JPEG 质量、EXIF 和胶卷标记。

![应用界面与胶卷选择](docs/images/hero_showcase.png)

## 选胶卷与相纸

人像可从 Portra 400 开始，夜景试试 CineStill 800T，黑白街拍可选 Tri-X 400。想沿用自己的配色，可以导入自定义 `.cube` LUT。

![同一张底片在不同印相设置下的效果](docs/images/print_papers_comparison.png)

应用提供标准扫描和九款印相预设。固定胶片和曝光再切换相纸，最容易看清纸面反差的差别。

<details>
<summary>展开胶卷图鉴</summary>

![内置胶卷外观](docs/images/canisters_gallery.png)

</details>

## 从源码构建

准备 JDK 21、Gradle 8.9、Android SDK 35、NDK 28.2.13676358 和 CMake 3.22.1。首次检出后，在仓库根目录运行以下命令。已有相应版本的 LibRaw 源码时可跳过第一行。

```sh
git clone --depth 1 --branch 0.21.3 https://github.com/LibRaw/LibRaw.git app/src/main/cpp/third_party/LibRaw
gradle assembleDebug
```

安装包路径 `app/build/outputs/apk/debug/app-debug.apk`。

[构建工作流](.github/workflows/android-build.yml) · [显影引擎](app/src/main/cpp/film_engine.cpp) · [预设目录](app/src/main/java/com/lx3/mfilm/model/FilmModels.kt)

项目声明采用 GPL-3.0-or-later。配套色表和第三方库的来源及许可见[Third-party notices](THIRD_PARTY_NOTICES.md).
