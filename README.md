<p align="center">
  <a href="https://21Pdontno.github.io/CCD-Film/">
    <img src="docs/images/readme/01_hero_cover.jpg" width="100%" alt="CCD-Film — Every Old CCD, Reborn in Silver Halide" />
  </a>
</p>

<p align="center">
  <a href="https://21Pdontno.github.io/CCD-Film/">
    <img src="https://img.shields.io/badge/%F0%9F%8C%90_Visit_Official_Website_%26_Online_Darkroom-B63A32?style=for-the-badge" alt="Visit CCD-Film Official Website" />
  </a>
  <a href="https://github.com/21Pdontno/CCD-Film/releases/latest/download/CCD-Film-Android.apk">
    <img src="https://img.shields.io/badge/%E2%AC%87%EF%B8%8F_Download_Android_(APK)-46151A?style=for-the-badge" alt="Download Android APK" />
  </a>
  <a href="https://github.com/21Pdontno/CCD-Film/releases/latest/download/CCD-Film-Windows-x64.zip">
    <img src="https://img.shields.io/badge/%E2%AC%87%EF%B8%8F_Download_Windows_x64_(ZIP)-1E1916?style=for-the-badge" alt="Download Windows x64 ZIP" />
  </a>
</p>

<p align="center">
  <img src="https://img.shields.io/badge/Android-8.0%2B-34A853?style=flat-square" alt="Android 8.0+" />
  <img src="https://img.shields.io/badge/Windows-10%20%2F%2011%20x64-0078D4?style=flat-square" alt="Windows x64" />
  <img src="https://img.shields.io/badge/Offline-100%25%20Local-B63A32?style=flat-square" alt="100% Offline" />
  <img src="https://img.shields.io/badge/Engine-C%2B%2B17%20%2B%20LibRaw%200.22.3-46151A?style=flat-square" alt="C++17 + LibRaw 0.22.3" />
  <img src="https://img.shields.io/badge/License-GPL--3.0-1E1916?style=flat-square" alt="GPL-3.0" />
</p>

<p align="center">
  <strong>English</strong> · <a href="README_CN.md">简体中文</a> &nbsp; | &nbsp;
  <a href="https://21Pdontno.github.io/CCD-Film/"><strong>🚀 Launch Official Website ↗</strong></a> ·
  <a href="docs/index.html">Website Source (docs/index.html)</a> ·
  <a href="#before-after">Before &amp; After</a> ·
  <a href="#overview">Overview</a> ·
  <a href="#pipeline">5-Step Pipeline</a> ·
  <a href="#frames">Papers &amp; Borders</a> ·
  <a href="#desktop-mcp">Desktop &amp; MCP</a>
</p>

<p align="center">
  <a href="desktop/README.md">Windows x64 Guide</a> ·
  <a href="docs/compatibility.md">Tested Camera Formats</a> ·
  <a href="docs/MCP使用说明.md">MCP Guide (CN)</a> ·
  <a href="docs/AI_MCP_批量修图与审美操作手册.md">AI Batch Playbook (CN)</a>
</p>

---

> **You don't need an overpriced hype camera just to chase a film look. Any 2000s classic CCD or digital camera can come alive with authentic silver halide character.**
>
> **CCD-Film** is an open-source, 100% offline film darkroom for **Android** and **Windows x64**. Click **[Visit Official Website](https://21Pdontno.github.io/CCD-Film/)** above to try film stocks, Polaroid/35mm borders, and in-frame drag-to-compose right in your browser.

<a name="before-after"></a>

## 🎞️ Camera RAW → Film Before & After

<p align="center">
  <a href="https://21Pdontno.github.io/CCD-Film/#gallery">
    <img src="docs/images/readme/02_before_after.jpg" width="100%" alt="CCD-Film Before and After Across Four Real Scenes" />
  </a>
</p>

---

<a name="overview"></a>

## 🧩 All-in-One Offline Darkroom Overview

<p align="center">
  <img src="docs/images/readme/03_bento_features.jpg" width="100%" alt="CCD-Film Bento Feature Overview" />
</p>

---

<a name="pipeline"></a>

## 🧪 5-Step Linear Darkroom Pipeline

<p align="center">
  <a href="https://21Pdontno.github.io/CCD-Film/#pipeline">
    <img src="docs/images/readme/04_pipeline_5steps.jpg" width="100%" alt="CCD-Film 5-Step Linear Darkroom Progression" />
  </a>
</p>

---

<a name="frames"></a>

## 🖼️ 10 Darkroom Print Papers · 13 Authentic Polaroid & 35mm Borders

<p align="center">
  <img src="docs/images/readme/05_print_papers.jpg" width="100%" alt="Same Negative Across Four Darkroom Print Papers" />
</p>

<br />

<p align="center">
  <a href="https://21Pdontno.github.io/CCD-Film/#studio">
    <img src="docs/images/readme/06_frames_gallery.jpg" width="100%" alt="Real Polaroid 600, Instax, 35mm Sprocket Strip and E-6 Slide Borders" />
  </a>
</p>

<details>
<summary><strong>Expand: 32 Built-in 3D Film Canisters Gallery</strong></summary>

<br />

![Built-in film canisters](docs/images/canisters_gallery.png)

</details>

---

## 👤 Selective Multi-Face Portrait Engine & Grain-Preserving Chroma NR

<p align="center">
  <a href="https://21Pdontno.github.io/CCD-Film/#portrait">
    <img src="docs/images/readme/07_portrait_denoise.jpg" width="100%" alt="Multi-Face Detection, Natural Liquify and CIELAB Chroma Denoise" />
  </a>
</p>

---

<a name="desktop-mcp"></a>

## 🖥️ Windows Desktop Studio & Built-in AI MCP Server

<p align="center">
  <img src="docs/images/readme/08_desktop_studio.jpg" width="100%" alt="CCD-Film Studio Windows Desktop Interface and Shortcuts" />
</p>

---

## 📋 Technical Specs, Shortcuts & Build Guide

- **Wide RAW Compatibility (LibRaw 0.22.3)**: Tested with Sony ARW, Canon CR2/CR3, Nikon NEF, Panasonic RW2 (instant 3-stage `0x002E` preview), Leica DNG, Fuji RAF, Olympus ORF, Pentax PEF, plus JPG/PNG/WebP/TIFF/BMP (HEIC/AVIF on Desktop). Android includes patched `libaums` SCSI retry bounds, 64 KB fast header thumbnails, foreground USB priority, and read-only exFAT card reader support.
- **Triage, Cross-Device Recipes & Video Darkroom**: 1–4 star ratings + Excluded filter, per-photo persistent parameters, single-line **`CCDFILM1:...`** recipe tokens for mobile ↔ desktop sync, Windows FFmpeg temporal-grain video darkroom (`.MP4/.MOV/.AVI/.MTS`, `24fps`), Android Jetpack Media3 GPU pipeline, and lossless 24-bit PNG or EXIF-preserving JPEG export.

<details>
<summary><strong>Expand: Windows Lightroom Shortcuts &amp; AI MCP Server Configuration</strong></summary>

<br />

| Shortcut | Action | Shortcut | Action |
| :--- | :--- | :--- | :--- |
| `Space` / `\` | Hold / Toggle original compare | `1` – `4` / `0` | Star rating / Clear stars |
| `Shift + 1–4` | Rate &amp; auto-advance | `X` | Mark excluded / trash |
| `Q` / `[ ]` | Quick stock menu / Step roll | `Ctrl+C` / `Ctrl+V` | Copy / Paste full recipe |
| `Ctrl+Z` / `Ctrl+Y` | Undo / Redo (up to 30 steps) | `Ctrl+S` / `Ctrl+E` | Export single / Batch export |
| `Tab` / `F` | Immersive preview | Drag folder / `.cube` | Open album or custom 3D LUT |

Built-in stdio MCP server **`ccd-film-mcp.cmd`** (MCP Kotlin SDK 0.4.0 — 16 tools, 7 resources, 3 prompts):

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
<summary><strong>Expand: Build from Source &amp; Open-Source Credits (GPL-3.0)</strong></summary>

<br />

Install JDK 21, Gradle 8.9, Android SDK 35, NDK 28.2.13676358, and CMake 3.22.1:

```sh
git clone --depth 1 --branch 0.22.3 https://github.com/LibRaw/LibRaw.git app/src/main/cpp/third_party/LibRaw-0.22.3
gradle :app:assembleDebug
```

Desktop build: see [desktop/README.md](desktop/README.md) (`gradle -p desktop bundle`).

- Licensed under **GPL-3.0-or-later**. See [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).
- Powered by **LibRaw 0.22.3, OpenCV, YuNet, MediaPipe, smol-cube, Jetpack Media3, Apache Commons Imaging, TwelveMonkeys, and MCP Kotlin SDK**.

</details>
