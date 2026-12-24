<p align="center">
  <a href="https://21Pdontno.github.io/CCD-Film/">
    <img src="docs/images/readme_banner_v8.jpg" width="100%" alt="CCD-Film — 让每一台老相机，焕发胶片新机" />
  </a>
</p>

<p align="center">
  <strong>让每一台老相机，焕发胶片新机。</strong><br />
  <sub>Android 8.0+ · Windows x64 · 100% 本地离线暗房 · 读卡器直连秒解 RAW · 无损 PNG / EXIF · 内置 AI MCP</sub>
</p>

<p align="center">
  <a href="https://21Pdontno.github.io/CCD-Film/">
    <img src="https://img.shields.io/badge/%F0%9F%8C%90_%E8%AE%BF%E9%97%AE%E4%BA%A4%E4%BA%92%E5%BC%8F%E5%AE%98%E7%BD%91_%26_%E5%9C%A8%E7%BA%BF%E8%AF%95%E7%8E%A9-B63A32?style=for-the-badge" alt="访问 CCD-Film 官网与在线暗房试玩" />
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
  <a href="#pipeline">5 步暗房显影</a> ·
  <a href="#features">全部功能</a> ·
  <a href="#desktop-mcp">电脑版与 MCP</a>
</p>

<p align="center">
  <a href="desktop/README.md">Windows 版使用指南</a> ·
  <a href="docs/compatibility.md">相机格式兼容记录</a> ·
  <a href="docs/MCP使用说明.md">MCP 接入说明</a> ·
  <a href="docs/AI_MCP_批量修图与审美操作手册.md">AI 批量修图与审美手册</a>
</p>

---

## 我们解决什么痛点？

> **不必为了某一种色调，去高价追捧一台网红专用相机。任何一台 2000 年代的老 CCD 与数码相机，插上读卡器就能拥有耐看的胶片生命力。**

老 CCD 拍出的照片因为保留了未经手机算法涂抹的**完整原始噪点**，进暗房反而更能长出迷人的银盐颗粒。但老相机出厂没有机内胶片模拟，专有 RAW 格式（`.RW2 / .ARW / .CR2 / .NEF / .RAF / .ORF / .DNG`）在手机上也很难处理——**CCD-Film** 把整套暗房工作流浓缩进你的口袋与桌面：

- **读卡器直连一站式出片**：插卡秒看 RAW → 1–4 星初筛 → 线性影调与去彩噪 → 32 款胶片 + 10 款暗房相纸 + 11 款经典 CCD → 自然人像微调 → 13 款真实拍立得/胶片边框 → 无损 PNG 或带 EXIF 的 JPEG 批量导出。
- **100% 本地离线 · 原卡只读**：断网照常工作，不上传任何原片，对相机 SD 卡与 `DCIM` 目录严格只读保护。
- **支持在线试玩**：点上方 **「访问交互式官网」** 即可直接在浏览器里选图、换胶片、套拍立得与 35mm 边框并自由拖拽构图！

---

<a name="gallery"></a>

## 情绪旅拍样片墙（全部经本地 C++17 显影引擎直出）

<table>
  <tr>
    <td align="center" width="33%">
      <img src="docs/assets/v2/umbrella_portra400.jpg" width="100%" alt="海边橙伞与小狗 Kodak Portra 400" /><br />
      <sub><strong>海边橙伞午后</strong> · Kodak Portra 400</sub>
    </td>
    <td align="center" width="33%">
      <img src="docs/assets/v2/coffee_gold200.jpg" width="100%" alt="窗光热咖啡 Kodak Gold 200" /><br />
      <sub><strong>午后窗边热咖啡</strong> · Kodak Gold 200</sub>
    </td>
    <td align="center" width="33%">
      <img src="docs/assets/v2/overpass_gold200.jpg" width="100%" alt="日落桥下漫步 Kodak Gold 200" /><br />
      <sub><strong>日落桥下牵手漫步</strong> · Kodak Gold 200</sub>
    </td>
  </tr>
  <tr>
    <td align="center" width="33%">
      <img src="docs/assets/v2/ocean_duo_portra400.jpg" width="100%" alt="黄昏海边好友 Kodak Portra 400" /><br />
      <sub><strong>黄昏海边好友</strong> · Kodak Portra 400</sub>
    </td>
    <td align="center" width="33%">
      <img src="docs/assets/v2/village_pro400h.jpg" width="100%" alt="海岸石屋晴海 Fujifilm Pro 400H" /><br />
      <sub><strong>海岸石屋晴海</strong> · Fujifilm Pro 400H</sub>
    </td>
    <td align="center" width="33%">
      <img src="docs/assets/v2/sand_portra400.jpg" width="100%" alt="夏日彩伞沙滩 Kodak Portra 400" /><br />
      <sub><strong>夏日彩伞沙滩</strong> · Kodak Portra 400</sub>
    </td>
  </tr>
</table>

---

<a name="pipeline"></a>

## 5 步线性暗房显影：一张普通原片如何长出胶片感？

所有影调校正、去彩噪与人像微调均在进入胶片曲线之前在线性空间执行，避免高光死白与暗部发脏。

<table>
  <tr>
    <td align="center" width="25%">
      <img src="docs/assets/v2/pipeline/step1_raw.jpg" width="100%" alt="Step 1 线性原片" /><br />
      <sub><strong>01 · 16-bit 线性原片</strong><br />LibRaw 直解保留完整余量</sub>
    </td>
    <td align="center" width="25%">
      <img src="docs/assets/v2/pipeline/step2_tone.jpg" width="100%" alt="Step 2 影调与白平衡" /><br />
      <sub><strong>02 · 拉回光影与白平衡</strong><br />EV / 高光阴影 / 色温</sub>
    </td>
    <td align="center" width="25%">
      <img src="docs/assets/v2/pipeline/step4_film.jpg" width="100%" alt="Step 4 胶片与相纸显影" /><br />
      <sub><strong>03–04 · 去彩噪 & 胶片相纸</strong><br />保留 98.2% 颗粒 · Gold 200</sub>
    </td>
    <td align="center" width="25%">
      <img src="docs/assets/v2/pipeline/step5_optics.jpg" width="100%" alt="Step 5 光学暗房氛围" /><br />
      <sub><strong>05 · 光学暗房氛围</strong><br />高光红晕 · 柔光 · 银盐颗粒</sub>
    </td>
  </tr>
</table>

### 同一卷底片，换一张暗房印相相纸（10 款内置相纸）

<table>
  <tr>
    <td align="center" width="25%">
      <img src="docs/assets/v2/shore_paper_std.jpg" width="100%" alt="标准扫描" /><br />
      <sub><strong>标准扫描 (Standard)</strong></sub>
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

<details>
<summary>展开内置 32 款胶片 3D 暗盒图鉴 &amp; 13 款拍立得/胶片边框预览</summary>

<br />

![内置胶卷外观图鉴](docs/images/canisters_gallery.png)

![代表性胶片与拍立得边框装裱效果](docs/images/frames_showcase.png)

</details>

---

<a name="features"></a>

## 核心功能总览

- **32 款实体胶片 + 10 款暗房相纸 + 11 款老 CCD + 外部 `.cube` LUT**：涵盖负片（17）/ 电影（5）/ 反转片（5）/ 黑白（5），另内置松下 LX3、佳能 IXUS 70 / G9、索尼 T70、理光 GRD、富士 F30、Leica M9 等 11 款经典 CCD 色彩曲线。
- **相机直连与广泛 RAW 兼容（LibRaw 0.22.3）**：支持索尼 ARW、佳能 CR2/CR3、尼康 NEF、松下 RW2（含 LX3 `0x002E` 极速内嵌预览）、徕卡 DNG、富士 RAF、奥林巴斯 ORF、宾得 PEF；Android 端支持 64 KB 秒抽缩略图、读卡器 exFAT 直读与 USB 总线优先抢占。
- **多人合影精准定位、自然人像液化与保留颗粒去彩噪**：基于本地 YuNet + MediaPipe 定位最多 16 张人脸，瘦脸/收下颌沿中轴水平内收不歪嘴，配 OpenCV 双边磨皮自动避眼、C² 柔边手动推拉液化笔刷与可视化收腰；CIELAB 多尺度去彩噪只清色度紫绿脏斑，保留 98.2% 原始明暗颗粒。
- **13 款拍立得与胶片边框（框内自由拖拽缩放）**：拍立得 600、Instax 宽幅、宝丽来黑框、35mm 胶片齿孔、35mm E-6 幻灯片框、120 6×6、画廊 EXIF 白边、暗房手锉黑边、复古名片相纸与 DIY 透明 PNG 边框。
- **1–4 星初筛工作流 & 跨端配方口令**：单张独立记忆参数，Android 支持音量键切图与打星自动翻页，Windows 支持完整 Lightroom 快捷键；支持生成单行口令 **`CCDFILM1:...`** 微信双端互通配方。
- **双端视频暗房 & 无损 PNG / EXIF 导出**：Windows 端基于 FFmpeg + 流式 C++ 引擎（支持 `.MOV / .AVI / .MTS / .MP4` 时序动态银盐颗粒），Android 端基于 Jetpack Media3 硬件管线；静态导出支持 24-bit 无损 PNG 与 Apache Commons Imaging 原生 EXIF JPEG。

---

<a name="desktop-mcp"></a>

## 电脑版工作台与内置 AI MCP 接口

Windows x64 便携包内置 **`CCD-Film Studio`**（三栏专业暗房、拖拽即开、按星级分文件夹批量导出）以及标准 stdio MCP 服务 **`ccd-film-mcp.cmd`**（基于 **MCP Kotlin SDK 0.4.0**），提供 **16 个工具、7 项资源与 3 套内置 Prompt**，让 AI 直接看图选卷、调参、保存配方并批量导出。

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

详细接入方式见 [docs/MCP使用说明.md](docs/MCP使用说明.md) 与 [docs/AI_MCP_批量修图与审美操作手册.md](docs/AI_MCP_批量修图与审美操作手册.md)。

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
