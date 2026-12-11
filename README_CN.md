<div align="center">

# ● CCD-Film

**面向 USB-C 读卡器与复古 CCD / 数码相机的开源安卓物理胶片暗房**

[English](README.md) · [简体中文](README_CN.md) · [第三方开源致谢](THIRD_PARTY_NOTICES.md)

![Android 8.0+](https://img.shields.io/badge/Android-8.0%2B-3DDC84?style=flat-square&logo=android&logoColor=white)
![C++17 + LibRaw](https://img.shields.io/badge/Engine-C%2B%2B17%20%2B%20LibRaw%200.21.3-ECA834?style=flat-square)
![Jetpack Compose](https://img.shields.io/badge/UI-Jetpack%20Compose-4285F4?style=flat-square&logo=jetpackcompose&logoColor=white)
![License: GPL-3.0-or-later](https://img.shields.io/badge/License-GPL--3.0--or--later-E0442F?style=flat-square)

<br/>

<img src="docs/images/hero_showcase.png" alt="CCD-Film 界面展示" width="100%" />

</div>

---

## 为什么做 CCD-Film？

**直接从老式 CCD / 数码相机导片到手机，几秒内把 CCD 照片显影成真正的胶片质感。**

- **相机直连，极速导片**：插上任意 USB-C 读卡器或相机 OTG 数据线即可直读 16-bit RAW 与 JPG，**无需刷写相机固件、不冒变砖风险**，拍完就能在手机上挑片、显影、一键批量导出新建文件夹归档。
- **不是简单滤镜，而是真实光线物理模拟**：普通修图软件只在裁切完的 8-bit JPG 上盖一层死板滤镜；**CCD-Film** 在**场景线性光阶段（色调曲线之前）**模拟真实光线传播——先计算红光物理光晕（Halation）、高光柔光（Bloom）、镜头暗角与化学迫冲（Push/Pull），再进入胶片特征曲线，完整保留细腻自然的**真实银盐颗粒感**。
- **10 款暗房相纸，不同纸基不同灵魂**：还原真实湿暗房「底片 → 放大机 → 相纸印放」流程，内置 **Kodak Portra / Supra / Metallic Endura、Fuji Crystal Archive / Deep Matte、Vision 2383 / 2393、Eterna 3513DI、Ilford Warmtone FB** 等 10 种相纸，同一卷底片印在不同相纸上会呈现出截然不同的暗部色偏、高光过渡与纸基反差。
- **拟物手感与真实相框**：底部大尺寸 **26 卷影棚级 35mm 实物胶卷拨轮**配机械震动反馈，叠加**真实扫描质感的宝丽来、拍立得、35mm 底片与 2×2 反转片幻灯框**，支持框内自由拖拽缩放与一键去水印。

---

## 前后效果对比（真实 C++ 物理引擎直出）

以下所有对比图均由 **CCD-Film 内置 C++17 场景线性光引擎**直接渲染输出，展示不同光线场景下的红光物理光晕、暗房相纸色偏与真实银盐颗粒：

<p align="center">
  <img src="docs/images/before_after_showcase.png" alt="CCD-Film 前后对比展示" width="100%" />
</p>

### 同一卷胶片 × 四款不同暗房相纸

还原真实湿暗房印放流程——同一张 Kodak Portra 400 底片在不同相纸上呈现截然不同的纸基反差、暗部青暖色偏与高光过渡：

<p align="center">
  <img src="docs/images/print_papers_comparison.png" alt="CCD-Film 暗房相纸对比" width="100%" />
</p>

---

## 核心特性

### 1. 通用读卡器与全品牌 CCD / 数码相机直连
- **三通道免 Root 兼容架构**：
  - **SAF 存储自动重连**：完美适配 Android 8–15（含 HyperOS / MIUI / ColorOS / OriginOS），支持 FAT32 / exFAT 读卡器并记住已授权目录。
  - **USB 大容量直读（`libaums`）**：支持多分区存储卡与兼容 MSC 的老款 CCD。
  - **USB PTP / MTP 回退**：自动识别松下、佳能、尼康、索尼、富士、奥林巴斯、理光、卡西欧、柯达、徕卡、宾得等 12 个品牌设备。
- **内置 LibRaw 0.21.3，原生支持 22+ 种 RAW 格式**：`.RW2`、`.RAW`、`.CR2`、`.CRW`、`.CR3`、`.NEF`、`.NRW`、`.ARW`、`.RAF`、`.ORF`、`.DNG`、`.PEF`、`.KDC` 等以及 `.JPG`。
- **智能底片灯箱**：自动合并 `RAW+JPG`、过滤视频伴生封面小图（`.MOV/.AVI/.MP4`）、自动纠正 EXIF 旋转方向，并动态读取真实相机型号。

### 2. 35mm 实物胶卷吸附拨轮 & 26 卷物理胶片
砍掉冗余的底部小图，大尺寸实物胶卷居中弹簧浮起，手指拨动即触发机械震动并实时刷新顶部画面：

<p align="center">
  <img src="docs/images/canisters_gallery.png" alt="CCD-Film 实物胶卷一览" width="100%" />
</p>

- **彩色负片（12 卷）**：Kodak Portra 400 / 160 / 800 / Classic、Gold 200、Ektar 100、ColorPlus 200、UltraMax 400、Fujifilm Pro 400H、Classic Neg、Superia 400、Fujicolor C200
- **电影与纪实（6 卷）**：CineStill 800T、CineStill 400D、Kodak Vision3 500T / 250D、Fuji Classic Chrome、Agfa Vista 200
- **反转片（4 卷）**：Kodak Kodachrome 64、Fujifilm Provia 100F、Velvia 100、Velvia 50
- **黑白银盐（4 卷）**：Kodak Tri-X 400、Ilford HP5 Plus、Fujifilm Acros 100、Kodak Double-X 5222
- **无限扩展**：支持导入任意外部 `.cube` 3D-LUT 查找表（`17³ / 33³ / 65³`）

### 3. 渐进式三层暗房与 10 款印放相纸
- **第一层 · 胶卷**：收藏 / 负片 / 电影 / 反转片 / 黑白分类切换 + 实物胶卷居中拨轮 + 场景 `#Tag`。
- **第二层 · 暗房**：胶片强度、曝光 EV、**化学迫冲 Push/Pull（-1 ~ +3 档）**、色温、**放大机青/品色调 Tint**、镜头暗角，以及黑白卷专属**光学滤镜（黄/橙/红/绿镜）**；所有滑块支持零点震动吸附与双击名称归零。
- **第三层 · 光学**：**10 款暗房印放相纸**（标准扫描、Kodak Portra/Supra/Metallic Endura、Fuji Crystal Archive / Deep Matte、Kodak Vision 2383 / 2393、Fuji Eterna 3513DI、Ilford Warmtone FB）、高光红晕（+ 阈值）、光学柔光、银盐颗粒（+ 粗细）与石英日期印。
- **顺滑单手交互**：画面左右滑动切上一张/下一张（自动沿用当前配方）、右下三分之一半透明「对比」胶囊按住看原图、导出后顶部悬浮提示一键「查看」直达系统相册。

### 4. 真实扫描相框 & 批量新建文件夹导出
- **6 款精选边框**：宝丽来 600（真实菱格药包纹理）、拍立得相纸、2×2 E-6 反转片幻灯框、35mm 齿孔底片、画廊白边、无框。
- **框内自由构图 + 一键去水印**：单指拖拽、双指缩放框内照片，导出 1:1 精准还原；随时一键关闭「印字」，保留纯粹无字的复古纸基留白。
- **一键批量导出 + 新建相册文件夹**：抽屉内随机抽样实时预览，支持勾选「新建相册文件夹」将整卷照片整齐归档到 `Pictures/CCD-Film/<自定义文件夹>/`；「我的」页面统一管理收藏夹与 EXIF 隐私脱敏开关。

---

## 从源码构建

需要 **JDK 21**、**Android SDK (API 35)**、**NDK 28.x**、**CMake 3.22.1+** 与 **Gradle 8.9**：

```powershell
# Windows (PowerShell 7)
.\gradlew.bat assembleDebug
```

编译产物位于 `app/build/outputs/apk/debug/app-debug.apk`。

---

## 开源协议与致谢

本项目采用 **`GPL-3.0-or-later`** 协议开源。完整第三方依赖及色彩科学致谢见 [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md)（包含 LibRaw、SpektraFilm、M-Film、libaums 等开源项目）。
