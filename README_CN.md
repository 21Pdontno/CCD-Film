<p align="center">
  <a href="https://21Pdontno.github.io/CCD-Film/">
    <img src="docs/images/readme_banner_v8.jpg" width="100%" alt="CCD-Film — 让每一台老相机，焕发胶片新机" />
  </a>
</p>

<p align="center">
  <strong>让每一台老相机，焕发胶片新机。</strong><br />
  <sub>Android 8.0+ · Windows x64 · 100% 本地离线暗房 · 读卡器直连秒解 RAW · 无损 PNG / 原生 EXIF · 内置 AI MCP</sub>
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
  <a href="README.md">English</a> · <strong>简体中文</strong> &nbsp; | &nbsp;
  <a href="https://21Pdontno.github.io/CCD-Film/"><strong>进入在线官网 ↗</strong></a> ·
  <a href="docs/index.html">库内官网源码 (docs/index.html)</a> ·
  <a href="#gallery">情绪样片墙</a> ·
  <a href="#pipeline">5 步暗房管线</a> ·
  <a href="#features">全部功能</a> ·
  <a href="#desktop-mcp">电脑版与 MCP</a> ·
  <a href="#build">源码构建</a>
</p>

<p align="center">
  <a href="desktop/README.md">Windows 版使用指南</a> ·
  <a href="docs/compatibility.md">相机格式兼容记录</a> ·
  <a href="docs/MCP使用说明.md">MCP 接入说明</a> ·
  <a href="docs/AI_MCP_批量修图与审美操作手册.md">AI 批量修图与审美手册</a>
</p>

---

## 一台老相机，一间随身与桌面离线暗房

> **不必为了某一种色调，去高价追捧一台网红专用相机。任何 2000 年代的老 CCD 与数码相机，插上读卡器就能拥有耐看的胶片生命力。**

**CCD-Film** 是面向数码相机与老 CCD 玩家的开源跨端暗房，提供 **Android 手机端**与 **Windows x64 桌面工作台**双端一致体验。扫街或旅拍回来，把 SD 卡接上手机或电脑，就能在本地一站式完成 **秒看专有 RAW → 1–4 星初筛 → 线性影调与去彩噪 → 32 款胶片 / 10 款相纸 / 11 款老 CCD 显影 → 自然人像微调 → 13 款真实拍立得与胶片边框装裱 → 无损 PNG 或带 EXIF 的 JPEG 批量出片**。

<table>
  <tr>
    <td width="25%" valign="top">
      <strong>🎞️ 老机噪点更出片</strong><br />
      <sub>保留未经手机涂抹的原始传感器噪点，CIELAB 只抽紫绿彩噪、保留 98.2% 明暗颗粒，顺势长出银盐呼吸感。</sub>
    </td>
    <td width="25%" valign="top">
      <strong>🔌 读卡器一站式出片</strong><br />
      <sub>手机直连读卡器秒解 <code>.RW2/.ARW/.CR2/.NEF/.RAF/.ORF/.DNG</code>，不用倒腾三四个专业软件。</sub>
    </td>
    <td width="25%" valign="top">
      <strong>🔒 100% 离线 · 原卡只读</strong><br />
      <sub>彻底断网照常工作，不上传任何照片；对相机 SD 卡与 <code>DCIM</code> 目录严格只读保护。</sub>
    </td>
    <td width="25%" valign="top">
      <strong>🤖 跨端口令 &amp; AI MCP</strong><br />
      <sub>一条 <code>CCDFILM1:</code> 口令微信互传配方；电脑端内置标准 MCP 服务让 AI 看图批量修片。</sub>
    </td>
  </tr>
</table>

---

<a name="gallery"></a>

## 样片画廊（全部经本地 C++17 显影引擎实时直出）

> 以下全部旅拍与人像样片均由当前版本 **CCD-Film 本地 C++17 显影引擎**直接输出；点击上方或下方展示图可直达 **[交互式暗房官网](https://21Pdontno.github.io/CCD-Film/)** 亲自上传照片或拖拽相框试玩。

### 1. 原片 → 胶片显影前后直观对比

<table>
  <tr>
    <td align="center" width="50%">
      <img src="docs/assets/v2/overpass_orig.jpg" width="100%" alt="日落桥下相机原片" /><br />
      <sub><strong>CAMERA RAW 原片</strong> · 日落桥下牵手漫步</sub>
    </td>
    <td align="center" width="50%">
      <img src="docs/assets/v2/overpass_gold200.jpg" width="100%" alt="日落桥下 Kodak Gold 200 显影后" /><br />
      <sub><strong>Kodak Gold 200 显影后</strong> · 暖金高光与扎实暗部反差</sub>
    </td>
  </tr>
  <tr>
    <td align="center" width="50%">
      <img src="docs/assets/v2/umbrella_orig.jpg" width="100%" alt="海边橙伞相机原片" /><br />
      <sub><strong>CAMERA RAW 原片</strong> · 海边橙伞午后</sub>
    </td>
    <td align="center" width="50%">
      <img src="docs/assets/v2/umbrella_portra400.jpg" width="100%" alt="海边橙伞 Kodak Portra 400 显影后" /><br />
      <sub><strong>Kodak Portra 400 显影后</strong> · 温润肤色与胶片空气感</sub>
    </td>
  </tr>
</table>

### 2. 深酒红麻布 · 情绪旅拍手作墙

<p align="center">
  <a href="https://21Pdontno.github.io/CCD-Film/#gallery">
    <img src="docs/images/readme_burgundy_wall.jpg" width="100%" alt="CCD-Film 官网情绪旅拍手作墙预览" />
  </a>
</p>

<p align="center"><sub>海边橙伞（Portra 400）· 窗光热咖啡（Gold 200）· 黄昏海边好友（Portra 400）· 日落桥下（Gold 200）· 海岸石屋（Pro 400H）· 夏日彩伞沙滩（Portra 400）</sub></p>

### 3. 官网同款：在线选图、换胶片、框内自由拖拽拍立得与 35mm 边框

<p align="center">
  <a href="https://21Pdontno.github.io/CCD-Film/#studio">
    <img src="docs/images/readme_studio_demo.jpg" width="100%" alt="CCD-Film 在线暗房试玩台：选图、换胶片、框内拖拽拍立得边框" />
  </a>
</p>

<p align="center"><sub>👆 点击图片直达 <a href="https://21Pdontno.github.io/CCD-Film/#studio">交互式在线暗房试玩台</a>：支持导入你自己本地照片，直接在拍立得 600 / Instax / 35mm 胶片齿孔框内拖拽构图、滚轮缩放并保存试玩成片。</sub></p>

### 4. 5 步线性暗房显影：一张普通原片如何长出胶片感？

所有影调校正、去彩噪与人像微调都在**进入胶片曲线之前在线性空间执行**，避免高光死白与暗部发脏。

<table>
  <tr>
    <td align="center" width="20%">
      <img src="docs/assets/v2/pipeline/step1_raw.jpg" width="100%" alt="01 线性原片" /><br />
      <sub><strong>01 · 线性解原片</strong><br />16-bit 原始宽容度</sub>
    </td>
    <td align="center" width="20%">
      <img src="docs/assets/v2/pipeline/step2_tone.jpg" width="100%" alt="02 影调与白平衡" /><br />
      <sub><strong>02 · 光影与白平衡</strong><br />EV / 高光阴影 / 色温</sub>
    </td>
    <td align="center" width="20%">
      <img src="docs/assets/v2/pipeline/step3_denoise.jpg" width="100%" alt="03 去彩噪留颗粒" /><br />
      <sub><strong>03 · CIELAB 去彩噪</strong><br />保留 98.2% 颗粒</sub>
    </td>
    <td align="center" width="20%">
      <img src="docs/assets/v2/pipeline/step4_film.jpg" width="100%" alt="04 胶片与相纸" /><br />
      <sub><strong>04 · 胶片与相纸</strong><br />Gold 200 + 2383</sub>
    </td>
    <td align="center" width="20%">
      <img src="docs/assets/v2/pipeline/step5_optics.jpg" width="100%" alt="05 光学暗房氛围" /><br />
      <sub><strong>05 · 光学暗房</strong><br />红晕 · 柔光 · 颗粒</sub>
    </td>
  </tr>
</table>

### 5. 同一卷底片，换一张暗房印相相纸（10 款内置相纸）

提供「标准扫描」与 9 款经典暗房相纸预设（Kodak Portra Endura、Supra Endura、Endura Metallic、Fuji Crystal Archive、Fuji Deep Matte、Kodak Vision 2383 / 2393、Fuji Eterna 3513DI、Ilford Warmtone FB）。固定同一张冬日海岸 Portra 400 底片切换相纸，即可直观对比黑位、反差与纸基暖调：

<table>
  <tr>
    <td align="center" width="25%">
      <img src="docs/assets/v2/shore_paper_std.jpg" width="100%" alt="标准扫描" /><br />
      <sub><strong>标准扫描 (Standard)</strong><br />忠实保留原卷色阶</sub>
    </td>
    <td align="center" width="25%">
      <img src="docs/assets/v2/shore_paper_matte.jpg" width="100%" alt="Fuji Deep Matte" /><br />
      <sub><strong>Fuji Deep Matte</strong><br />天鹅绒雾面微抬黑位</sub>
    </td>
    <td align="center" width="25%">
      <img src="docs/assets/v2/shore_paper_2393.jpg" width="100%" alt="Kodak Vision 2393" /><br />
      <sub><strong>Kodak Vision 2393</strong><br />深沉影院发行拷贝</sub>
    </td>
    <td align="center" width="25%">
      <img src="docs/assets/v2/shore_paper_warm.jpg" width="100%" alt="Ilford Warmtone FB" /><br />
      <sub><strong>Ilford Warmtone FB</strong><br />手工暖调钡地纸基</sub>
    </td>
  </tr>
</table>

### 6. 32 款实体胶片暗盒 · 11 款老 CCD 色彩曲线 · 13 款拍立得与胶片边框

涵盖 **负片（17）/ 电影（5）/ 反转片（5）/ 黑白（5）** 四大介质分类，叠加场景多标签与「样图对比矩阵」，同时支持导入外部 **`.cube` 3D-LUT（2–65 网格）**；另内置 **松下 LX3、佳能 IXUS 70 / G9、索尼 T70、富士 F30、理光 GRD、柯达 V570、尼康 S500、奥林巴斯 μ700、卡西欧 Z750、Leica M9** 等 11 款老 CCD 经典机型色彩曲线。

<details>
<summary><strong>点击展开：32 款内置胶卷 3D 暗盒图鉴 &amp; 13 款拍立得 / 胶片边框合集</strong></summary>

<br />

![内置胶卷外观图鉴](docs/images/canisters_gallery.png)

<br />

![六款代表性胶片边框与相框装裱效果](docs/images/frames_showcase.png)

<p align="center"><sub>画廊 EXIF 白边 · 宝丽来黑框 · 宽幅 Instax · 120 中画幅 6×6 · 暗房手锉黑边 · 35mm 反转片幻灯框（另有拍立得 600、35mm 胶片齿孔、名片纸托、毛玻璃悬浮框、DIY 与自定义透明 PNG 镂空边框）</sub></p>

</details>

---

<a name="features"></a>

## 核心功能详解

### 📸 相机直连与广泛 RAW 兼容
- **LibRaw 0.22.3 引擎**：实测通过 **索尼 ARW、佳能 CR2/CR3、尼康 NEF、松下 RW2（LX3/LX7）、徕卡 DNG、富士 RAF、奥林巴斯 ORF、宾得 PEF** 及数十种扩展名；普通位图兼容 **JPG / PNG / WebP / TIFF / BMP**（桌面端另有 `pillow-heif` 兜底 HEIC / AVIF）。
- **老 CCD / USB 协议深度优化（Android）**：
  - 修复上游 `libaums` SCSI 重试缓冲区越界崩溃（`newLimit > capacity: 72 > 36`）；
  - **64 KB 头部秒抽内嵌缩略图** + **前台打开/导出优先抢占 USB 总线**，彻底告别全黑转圈；
  - **三段式极速开图**：先顶缩略图 → 再读约 608 KB 的 RW2 `0x002E` 高清内嵌预览立刻调色 → 后台静默无缝升级全尺寸 16-bit RAW；
  - **exFAT / 系统挂载读卡器兼容**：支持通过系统目录选择器直接打开 `DCIM`。
  - *贴士*：部分 2000 年代老机型（如松下 LX3）在 `PTP` 模式下固件不上报 `.RW2`，请将相机 USB 设为 **PC / 大容量存储模式**或使用读卡器直连。

### ⭐ 完整初筛工作流与批量导出（手机 + 电脑双端）
- **1–4 星评级 + 「待删 / 排除」分组**：手机端网格顶部配横向筛选胶囊（`全部 / 未评 / ★4 / ★3 / ★2 / ★1 / 待删`），缩略图直观标示星标、待删和已调状态圆点。
- **单张独立参数记忆**：切到下一张再滑回来，每张照片的调色参数与胶卷独立持久化（手机端 `PhotoCatalogStore`，电脑端 `StudioCatalogStore`）。
- **筛选后一键批量导出**：支持 **「保留每张图各自已调参数」** 或 **「统一套用某个配方/胶卷」**，支持按星级自动建子文件夹、RAW+JPG 联动二次确认删废片、进度展示与随时取消。

### 🎛️ 五分组专业调节、自然人像液化与保留颗粒去彩噪
- **五分组清晰面板**：
  - `影调`：曝光 EV（-4..+4）、高光、阴影、白色色阶、黑色色阶、对比度、亮度、光感
  - `色彩`：色温、色调、自然饱和度、饱和度
  - `质感`：CIELAB 多尺度去彩噪（保留 98.2% 明暗颗粒）、清晰度、褪色抬黑、自然锐化
  - `光学暗房`：胶片强度、迫冲 Push（-1..+3 档）、黑白滤镜（黄/橙/红/绿）、高光红晕 Halation 与阈值、高光柔光 Bloom、银盐颗粒（强度/大小分离）、暗角与复古石英日期印
  - `构图与人像`：多画幅框内自由拖拽缩放 + 13 款边框；最多 30 步撤销重做、滑块中性点震动吸附与双击标签复位
- **本地人像引擎（YuNet + MediaPipe + OpenCV）**：
  - 两阶段本地人脸定位（最多 16 张人脸），瘦脸（脸颊）与收下颌沿人脸中轴水平内收、锁死五官、背景零畸变；
  - **手动推拉液化笔刷**：C² 连续柔边推拉（最多 64 笔独立撤销）直接推手臂、肩线与裙摆 + 可视化收腰靶心；
  - **OpenCV 双边磨皮**：自动避开眼带、睫毛与发丝，保留真实皮肤质感。

### 🧪 配方管理与微信跨端分享互通
- 在修图页顶栏点 **「配方」** 即可一键 **保存 / 应用 / 复制粘贴参数 / 改名 / 删除**。
- 支持生成单行分享口令 **`CCDFILM1:...`** 或导出 JSON 文件，直接通过微信/剪贴板在手机与电脑之间 100% 复现完全一致的显影效果。

### ⚡ 触控与 Windows Lightroom 快捷键总表
- **Android 手机端**：底部 Dock 动态测高（`onGloballyPositioned`）永不遮挡照片与对比按钮；顶栏胶片胶囊秒弹快换菜单；支持 **音量键切图** 与 **打星自动翻页**。
- **Windows 电脑端（`CCD-Film Studio`）**：三栏专业暗房 + 拖拽文件/文件夹/视频/LUT 即开：

| 快捷键 | 功能说明 | 快捷键 | 功能说明 |
| :--- | :--- | :--- | :--- |
| `Space` / `\` | 按住对比原片 / 切换对比 | `1` – `4` / `0` | 1–4 星评级 / 清除星标 |
| `Shift + 1–4` | 打星并自动跳下一张 | `X` | 标记待删 / 排除废片 |
| `Q` / `[ ]` | 快选胶片 / 上下切换胶卷 | `Ctrl+C` / `Ctrl+V` | 复制 / 粘贴整套暗房参数 |
| `Ctrl+Z` / `Ctrl+Y` | 撤销 / 重做（最多 30 步） | `Ctrl+S` / `Ctrl+E` | 导出当前 / 批量导出 |
| `Tab` / `F` | 沉浸式大图预览 | 拖拽文件夹 / `.cube` | 直接打开相册或导入外部 LUT |

### 🎞️ 视频暗房 & 💾 无损 PNG / 原生 EXIF 导出
- **Windows 视频暗房**：`FFmpeg` + 流式 C++ 显影内核，支持手机 MP4 与老 CCD 直出的 **`.MOV` / `.AVI` / `.MTS`**，按帧号生成真正流动的**时序动态银盐颗粒**（拒绝静态贴纸脏点），支持首尾裁切与 `24fps` 电影帧率。
- **Android 视频暗房**：基于官方 **Jetpack Media3 Transformer** + `SingleColorLut` 硬件 GPU 管线，实时预览与导出流畅省电。
- **静态双格式导出**：支持纯净 **24-bit 无损 PNG** 归档，或通过 Apache Commons Imaging 完整保留原相机型号、光圈、快门 EXIF 的高画质 **JPEG**（可单独开关去定位隐私）。

---

<a name="pipeline"></a>

## 线性显影管线流程图

```mermaid
flowchart LR
    A["RAW / 位图解码<br/>LibRaw 0.22.3 / TwelveMonkeys"] --> B["构图与人像<br/>YuNet + MediaPipe + 柔边液化"]
    B --> C["线性影调与去彩噪<br/>EV/高光阴影/色温 + CIELAB 去彩噪"]
    C --> D["胶片与相纸显影<br/>32 胶片 / 11 CCD / 10 相纸 / .cube"]
    D --> E["光学暗房氛围<br/>Halation 红晕 / Bloom 柔光 / 动态颗粒"]
    E --> F["装裱与导出<br/>日期印 + 13 边框 + JPEG(EXIF) / PNG 无损"]
```

---

<a name="desktop-mcp"></a>

## 电脑版内置 AI MCP 接口

Windows x64 便携包内置标准 stdio MCP 服务 **`ccd-film-mcp.cmd`**（基于官方 **MCP Kotlin SDK 0.4.0**），与桌面 GUI 实时共享目录、星标和配方库：

- 提供 **16 个工具**、**7 项资源**与 **3 套内置 Prompt**，涵盖 `list_photos`、`inspect_photo`、`render_preview`（返回实时图供 AI 视觉审片）、`save_recipe`、`batch_export` / `batch_job_start`（支持 `jpg` / `png`）以及 `export_video`。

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

详细接入与批量修图规范见 [docs/MCP使用说明.md](docs/MCP使用说明.md) 与 [docs/AI_MCP_批量修图与审美操作手册.md](docs/AI_MCP_批量修图与审美操作手册.md)。

---

<a name="build"></a>

## 源码构建与开源致谢

安装 JDK 21、Gradle 8.9、Android SDK 35、NDK 28.2.13676358 与 CMake 3.22.1：

```sh
git clone --depth 1 --branch 0.22.3 https://github.com/LibRaw/LibRaw.git app/src/main/cpp/third_party/LibRaw-0.22.3
gradle :app:assembleDebug
```

Windows 桌面端构建请参考 [desktop/README.md](desktop/README.md)（`gradle -p desktop bundle`）。

- 开源协议：**GPL-3.0-or-later**，第三方库与色彩表致谢见 [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md)。
- 基于 **LibRaw 0.22.3、OpenCV、YuNet、MediaPipe、smol-cube、Jetpack Media3、Apache Commons Imaging、TwelveMonkeys、MCP Kotlin SDK** 构建。
