<p align="center">
  <a href="https://21Pdontno.github.io/CCD-Film/">
    <img src="docs/images/readme/01_hero_cover.jpg" width="100%" alt="CCD-Film — 让每一台老相机，焕发胶片新生" />
  </a>
</p>

<h2 align="center">让每一台老相机，焕发胶片新生</h2>

<p align="center">
  面向老 CCD 与数码相机玩家的一站式跨端离线胶片暗房（<strong>Android &amp; Windows x64</strong>）<br />
  <sub>读卡器直连秒解专有 RAW · 32 款实体胶片 · 10 款暗房相纸 · 11 款老 CCD · 13 款真实相框 · 内置 AI MCP</sub>
</p>

<p align="center">
  <a href="https://21Pdontno.github.io/CCD-Film/">
    <img src="https://img.shields.io/badge/%F0%9F%8C%90_%E8%AE%BF%E9%97%AE%E4%BA%A4%E4%BA%92%E5%BC%8F%E5%AE%98%E7%BD%91_%26_%E5%9C%A8%E7%BA%BF%E8%AF%95%E7%8E%A9-B63A32?style=for-the-badge" alt="访问 CCD-Film 交互式官网" />
  </a>
  <a href="https://github.com/21Pdontno/CCD-Film/releases/latest/download/CCD-Film-Android.apk">
    <img src="https://img.shields.io/badge/%E2%AC%87%EF%B8%8F_%E4%B8%8B%E8%BD%BD_Android_%E7%89%88_(APK)-46151A?style=for-the-badge" alt="下载 Android 版 APK" />
  </a>
  <a href="https://github.com/21Pdontno/CCD-Film/releases/latest/download/CCD-Film-Windows-x64.zip">
    <img src="https://img.shields.io/badge/%E2%AC%87%EF%B8%8F_%E4%B8%8B%E8%BD%BD_Windows_%E6%A1%8C%E9%9D%A2%E7%89%88_(ZIP)-1E1916?style=for-the-badge" alt="下载 Windows 桌面版 ZIP" />
  </a>
</p>

<p align="center">
  <strong>简体中文</strong> · <a href="README_EN.md">English</a> &nbsp; | &nbsp;
  <a href="https://21Pdontno.github.io/CCD-Film/"><strong>中文官网 ↗</strong></a> ·
  <a href="https://21Pdontno.github.io/CCD-Film/en.html">English Website ↗</a> ·
  <a href="docs/index.html">库内官网源码</a>
</p>

<p align="center">
  <img src="https://img.shields.io/badge/Android-8.0%2B-34A853?style=flat-square" alt="Android 8.0+" />
  <img src="https://img.shields.io/badge/Windows-10%20%2F%2011%20x64-0078D4?style=flat-square" alt="Windows x64" />
  <img src="https://img.shields.io/badge/Offline-100%25%20Local-B63A32?style=flat-square" alt="100% 本地离线" />
  <img src="https://img.shields.io/badge/Engine-C%2B%2B17%20%2B%20LibRaw%200.22.3-46151A?style=flat-square" alt="C++17 + LibRaw 0.22.3" />
  <img src="https://img.shields.io/badge/License-GPL--3.0-1E1916?style=flat-square" alt="GPL-3.0" />
</p>

---

> [!TIP]
> **为什么做 CCD-Film？**
> 不必为了某一种色调，去高价追捧一台网红专用相机。2000 年代的老 CCD 因为保留着未经手机算法涂抹的**完整原始噪点**，进暗房反而更能长出迷人的银盐颗粒。
>
> 点上方 **[访问交互式官网](https://21Pdontno.github.io/CCD-Film/)**，即可直接在浏览器里上传你的照片，在线体验换胶片、套拍立得/35mm 边框与框内自由拖拽构图。

### 快速导航

| 视觉展台 | 详细文档 |
| :--- | :--- |
| [原片 → 胶片前后对比](#before-after) · [核心架构总览](#overview) · [5 步线性暗房](#pipeline) | [Windows 桌面版使用指南](desktop/README.md) · [已测相机格式兼容记录](docs/compatibility.md) |
| [10 款暗房相纸与 13 款边框](#frames) · [多人选脸与去彩噪](#portrait) · [桌面工作台](#desktop-mcp) | [MCP 接入说明](docs/MCP使用说明.md) · [AI 批量修图与审美操作手册](docs/AI_MCP_批量修图与审美操作手册.md) |

---

<a name="before-after"></a>

## 一、原片 → 胶片显影前后对比

<p align="center">
  <a href="https://21Pdontno.github.io/CCD-Film/#gallery">
    <img src="docs/images/readme/02_before_after.jpg" width="100%" alt="四题材相机原片与胶片显影前后对比" />
  </a>
</p>

<p align="center"><sub>全部样片由本地 C++17 显影引擎实时直出，未经过任何第三方后期修图 · 点击图片前往官网查看更多样片</sub></p>

---

<a name="overview"></a>

## 二、核心能力总览

<p align="center">
  <img src="docs/images/readme/03_bento_features.jpg" width="100%" alt="CCD-Film 核心能力 Bento 总览" />
</p>

<br />

| 能力维度 | 核心规格与亮点 |
| :--- | :--- |
| **胶片与老 CCD 库** | **32 款实体胶片**（负片 17 / 电影 5 / 反转片 5 / 黑白 5）+ **10 款暗房印相相纸** + **11 款经典老 CCD** + 外部 **`.cube` 3D LUT**（2–65 网格） |
| **读卡器与 RAW 兼容** | **LibRaw 0.22.3** 支持 `.RW2 / .ARW / .CR2 / .CR3 / .NEF / .RAF / .ORF / .DNG / .PEF`；64 KB 头部秒抽缩略图，三段极速开图，原卡严格只读 |
| **自然人像与去彩噪** | 本地 **YuNet + MediaPipe** 定位最多 16 张人脸；沿中轴瘦脸收下颌、C² 柔边手动推拉液化、双边磨皮自动避眼；**CIELAB 去彩噪保留 98.2% 明暗颗粒** |
| **真实装裱边框** | **13 款边框**：拍立得 600、Instax、宝丽来黑框、35mm 胶片齿孔、35mm E-6 幻灯片、120 6×6、画廊 EXIF 白边与 DIY 透明 PNG，支持**框内自由拖拽缩放** |
| **双端视频与导出** | Windows `FFmpeg` 流式 C++ 时序动态银盐颗粒（`.MOV/.AVI/.MTS/.MP4` + `24fps`）；Android `Media3` GPU 管线；静态支持 **24-bit 无损 PNG** 与 **原生 EXIF JPEG** |
| **跨端互通与 AI** | 一条 **`CCDFILM1:`** 口令微信双端 100% 复现配方；Windows 端内置标准 **AI MCP 服务**（16 工具 / 7 资源 / 3 Prompt） |

---

<a name="pipeline"></a>

## 三、5 步线性暗房显影管线

所有曝光校正、白平衡、去彩噪与人像微调均在**进入胶片曲线之前在线性空间完成**，避免高光死白与暗部发脏；双端支持最多 **30 步撤销重做**、滑块中性点吸附与双击复位。

<p align="center">
  <a href="https://21Pdontno.github.io/CCD-Film/#pipeline">
    <img src="docs/images/readme/04_pipeline_5steps.jpg" width="100%" alt="5 步线性暗房显影阶梯图解" />
  </a>
</p>

---

<a name="frames"></a>

## 四、10 款暗房印相相纸 & 13 款真实相框

<p align="center">
  <img src="docs/images/readme/05_print_papers.jpg" width="100%" alt="10 款暗房印相相纸四格对照" />
</p>

<br />

<p align="center">
  <a href="https://21Pdontno.github.io/CCD-Film/#studio">
    <img src="docs/images/readme/06_frames_gallery.jpg" width="100%" alt="真实拍立得 600、Instax、35mm 胶片齿孔与幻灯片边框展台" />
  </a>
</p>

<details>
<summary><strong>点击展开：32 款内置胶卷 3D 暗盒完整图鉴</strong></summary>

<br />

![内置胶卷外观图鉴](docs/images/canisters_gallery.png)

</details>

---

<a name="portrait"></a>

## 五、多人合影精准选脸 & 保留颗粒去彩噪

<p align="center">
  <a href="https://21Pdontno.github.io/CCD-Film/#portrait">
    <img src="docs/images/readme/07_portrait_denoise.jpg" width="100%" alt="多人合影人脸定位与 CIELAB 去彩噪" />
  </a>
</p>

---

<a name="desktop-mcp"></a>

## 六、双端无缝接力：Android 随身暗房 & Windows 工作台

<p align="center">
  <img src="docs/images/readme/08_desktop_studio.jpg" width="100%" alt="CCD-Film Studio Windows 桌面端三栏工作台实机界面" />
</p>

<br />

| 使用场景 | 📱 Android 随身暗房 | 🖥️ Windows 桌面工作台（CCD-Film Studio） |
| :--- | :--- | :--- |
| **导图与读卡** | Type-C 读卡器直连秒看 RAW、64 KB 头部缩略图、RW2 `0x002E` 三段极速开图、exFAT 目录直读 | 拖拽文件夹、SD 卡目录、老 CCD 视频或 `.cube` LUT 直接打开 |
| **初筛与操作** | 1–4 星评级 + 待删分组、单张独立记参数、**音量键切图**、打星自动翻页、底栏动态测高防遮挡 | 专业三栏界面 + 完整 **Lightroom 快捷键** + 按星级自动建目录批量导出 |
| **视频与扩展** | 官方 Jetpack Media3 GPU 硬件管线省电导出 | FFmpeg + 流式 C++ 时序动态银盐颗粒 + 内置 **AI MCP Server** |

> [!NOTE]
> **老相机 USB 直连小贴士**：松下 LX3 等 2000 年代老机型在 `PTP` 模式下固件本身不上报 `.RW2` 文件。手机直连读 RAW 时，请把相机 USB 菜单切至 **PC / 大容量存储模式**，或直接拔出 SD 卡插进普通 Type-C 读卡器即可秒读。

---

## 七、快捷键、AI MCP 配置与源码构建

<details>
<summary><strong>展开查看：Windows Lightroom 全套快捷键对照表</strong></summary>

<br />

| 快捷键 | 功能说明 | 快捷键 | 功能说明 |
| :--- | :--- | :--- | :--- |
| `Space` / `\` | 按住对比原片 / 切换对比 | `1` – `4` / `0` | 1–4 星评级 / 清除星标 |
| `Shift + 1–4` | 打星并自动跳下一张 | `X` | 标记待删 / 排除废片 |
| `Q` / `[ ]` | 快选胶片 / 上下切换胶卷 | `Ctrl+C` / `Ctrl+V` | 复制 / 粘贴整套暗房参数 |
| `Ctrl+Z` / `Ctrl+Y` | 撤销 / 重做（最多 30 步） | `Ctrl+S` / `Ctrl+E` | 导出当前 / 批量导出 |
| `Tab` / `F` | 沉浸式大图预览 | 拖拽文件夹 / `.cube` | 直接打开相册或导入外部 LUT |

</details>

<details>
<summary><strong>展开查看：内置 AI MCP 服务配置（MCP Kotlin SDK 0.4.0）</strong></summary>

<br />

Windows 桌面便携包内置标准 stdio MCP 服务 **`ccd-film-mcp.cmd`**（与桌面 GUI 共享实时目录、星标和配方库），提供 **16 个工具、7 项资源与 3 套内置 Prompt**（含 `list_photos`、`inspect_photo`、`render_preview`、`save_recipe`、`batch_export`、`export_video`）：

```json
{
  "mcpServers": {
    "ccd-film": {
      "command": "D:\\LX3-MFilm\\deliverables\\Windows\\CCD-Film\\ccd-film-mcp.cmd",
      "args": []
    }
  }
}
```

</details>

<details>
<summary><strong>展开查看：从源码构建 &amp; 开源协议致谢（GPL-3.0）</strong></summary>

<br />

环境要求：JDK 21、Gradle 8.9、Android SDK 35、NDK 28.2.13676358、CMake 3.22.1。

```sh
git clone --depth 1 --branch 0.22.3 https://github.com/LibRaw/LibRaw.git app/src/main/cpp/third_party/LibRaw-0.22.3
gradle :app:assembleDebug
```

Windows 桌面端构建步骤见 [desktop/README.md](desktop/README.md)（`gradle -p desktop bundle`）。

- 开源协议：**GPL-3.0-or-later**，第三方库与色彩表致谢见 [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md)。
- 基于 **LibRaw 0.22.3、OpenCV、YuNet、MediaPipe、smol-cube、Jetpack Media3、Apache Commons Imaging、TwelveMonkeys、MCP Kotlin SDK** 构建。

</details>
