<p align="center">
  <a href="https://21Pdontno.github.io/CCD-Film/en.html">
    <img src="docs/images/readme/01_hero_cover.jpg" width="100%" alt="CCD-Film — Every Old CCD, Reborn in Silver Halide" />
  </a>
</p>

<h2 align="center">Every Old CCD, Reborn in Silver Halide</h2>

<p align="center">
  An all-in-one, 100% offline film darkroom for classic CCD &amp; digital cameras (<strong>Android &amp; Windows x64</strong>)<br />
  <sub>Direct USB/SD RAW Decoding · 32 Film Emulsions · 10 Print Papers · 11 Classic CCDs · 13 Real Borders · Built-in AI MCP</sub>
</p>

<p align="center">
  <a href="https://21Pdontno.github.io/CCD-Film/en.html">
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
  <a href="README.md">简体中文</a> · <strong>English</strong> &nbsp; | &nbsp;
  <a href="https://21Pdontno.github.io/CCD-Film/en.html"><strong>English Website ↗</strong></a> ·
  <a href="https://21Pdontno.github.io/CCD-Film/">中文官网 ↗</a> ·
  <a href="docs/en.html">Website Source</a>
</p>

<p align="center">
  <img src="https://img.shields.io/badge/Android-8.0%2B-34A853?style=flat-square" alt="Android 8.0+" />
  <img src="https://img.shields.io/badge/Windows-10%20%2F%2011%20x64-0078D4?style=flat-square" alt="Windows x64" />
  <img src="https://img.shields.io/badge/Offline-100%25%20Local-B63A32?style=flat-square" alt="100% Offline" />
  <img src="https://img.shields.io/badge/Engine-C%2B%2B17%20%2B%20LibRaw%200.22.3-46151A?style=flat-square" alt="C++17 + LibRaw 0.22.3" />
  <img src="https://img.shields.io/badge/License-GPL--3.0-1E1916?style=flat-square" alt="GPL-3.0" />
</p>

---

> [!TIP]
> **Why CCD-Film?**
> You don't need an overpriced hype camera just to chase a film look. Classic 2000s CCD sensors preserve **raw, un-smeared organic noise** that pairs naturally with analog silver halide grain.
>
> Open our **[Interactive Official Website](https://21Pdontno.github.io/CCD-Film/en.html)** to upload your own local photo, swap film stocks, mount real Polaroid/35mm borders, and drag-to-compose right in your browser.

### Quick Navigation

| Visual Showcases | Documentation |
| :--- | :--- |
| [RAW → Film Before & After](#before-after) · [Architecture Overview](#overview) · [5-Step Pipeline](#pipeline) | [Windows x64 Guide](desktop/README.md) · [Tested Camera Formats](docs/compatibility.md) |
| [Print Papers & Borders](#frames) · [Portrait & Chroma NR](#portrait) · [Desktop Studio](#desktop-mcp) | [MCP Guide (CN)](docs/MCP使用说明.md) · [AI Batch Playbook (CN)](docs/AI_MCP_批量修图与审美操作手册.md) |

---

<a name="before-after"></a>

## 1. Camera RAW → Film Before & After

<p align="center">
  <a href="https://21Pdontno.github.io/CCD-Film/en.html#gallery">
    <img src="docs/images/readme/02_before_after.jpg" width="100%" alt="Before and After Across Four Real Scenes" />
  </a>
</p>

<p align="center"><sub>Every photograph is rendered directly by the local C++17 developing engine · Click to explore more on the website</sub></p>

---

<a name="overview"></a>

## 2. All-in-One Offline Darkroom Overview

<p align="center">
  <img src="docs/images/readme/03_bento_features.jpg" width="100%" alt="CCD-Film Feature Overview Bento" />
</p>

<br />

| Capability | Technical Highlights |
| :--- | :--- |
| **Film & CCD Library** | **32 physical film stocks** (17 Negative / 5 Cinema / 5 Slide / 5 B&W) + **10 darkroom print papers** + **11 classic CCD profiles** + custom **`.cube` 3D LUTs** (2–65 grid) |
| **Direct RAW & USB** | **LibRaw 0.22.3** for `.RW2 / .ARW / .CR2 / .CR3 / .NEF / .RAF / .ORF / .DNG / .PEF`; 64 KB fast thumbnails, 3-stage instant RAW preview, strictly read-only SD cards |
| **Portrait & Denoise** | Local **YuNet + MediaPipe** up to 16 faces; axis-aligned cheek/jaw trim, C² soft manual push liquify, eye-safe bilateral smoothing; **CIELAB Chroma NR keeps 98.2% luminance grain** |
| **Authentic Borders** | **13 borders**: Polaroid 600, Instax, Polaroid Black, 35mm sprocket strip, E-6 slide mount, 120 6×6, Gallery EXIF, DIY transparent PNGs with **in-frame pan & zoom** |
| **Video & Lossless** | Windows `FFmpeg` streaming C++ temporal silver grain (`.MOV/.AVI/.MTS/.MP4`, `24fps`); Android `Media3` GPU pipeline; **24-bit lossless PNG** & **EXIF-preserving JPEG** |
| **Sync & AI MCP** | Single-line **`CCDFILM1:`** recipe tokens sync mobile ↔ desktop 100%; built-in Windows **AI MCP Server** (16 tools / 7 resources / 3 prompts) |

---

<a name="pipeline"></a>

## 3. 5-Step Linear Darkroom Pipeline

All exposure recovery, white balance, chroma denoising, and portrait edits run in **linear space before the film curve**, preventing clipped highlights and muddy shadows, with **30-step Undo/Redo**.

<p align="center">
  <a href="https://21Pdontno.github.io/CCD-Film/en.html#pipeline">
    <img src="docs/images/readme/04_pipeline_5steps.jpg" width="100%" alt="5-Step Linear Darkroom Progression" />
  </a>
</p>

---

<a name="frames"></a>

## 4. 10 Darkroom Print Papers & 13 Authentic Borders

<p align="center">
  <img src="docs/images/readme/05_print_papers.jpg" width="100%" alt="Darkroom Print Papers Comparison" />
</p>

<br />

<p align="center">
  <a href="https://21Pdontno.github.io/CCD-Film/en.html#studio">
    <img src="docs/images/readme/06_frames_gallery.jpg" width="100%" alt="Real Polaroid 600, Instax, 35mm Sprocket Strip and E-6 Slide Borders" />
  </a>
</p>

<details>
<summary><strong>Expand: 32 Built-in 3D Film Canisters Gallery</strong></summary>

<br />

![Built-in film canisters](docs/images/canisters_gallery.png)

</details>

---

<a name="portrait"></a>

## 5. Multi-Face Selective Portrait & Grain-Preserving Denoise

<p align="center">
  <a href="https://21Pdontno.github.io/CCD-Film/en.html#portrait">
    <img src="docs/images/readme/07_portrait_denoise.jpg" width="100%" alt="Multi-Face Detection and CIELAB Chroma Denoise" />
  </a>
</p>

---

<a name="desktop-mcp"></a>

## 6. Dual-Platform Workflow: Android & Windows Studio

<p align="center">
  <img src="docs/images/readme/08_desktop_studio.jpg" width="100%" alt="CCD-Film Studio Windows Desktop Interface" />
</p>

<br />

| Workflow | 📱 Android Pocket Darkroom | 🖥️ Windows Desktop Studio |
| :--- | :--- | :--- |
| **Import & RAW** | USB-C card reader RAW preview, 64 KB fast header thumbnails, RW2 `0x002E` 3-stage open, exFAT reader | Drag-and-drop folders, SD directories, classic CCD videos, or `.cube` LUTs |
| **Triage & Speed** | 1–4 star ratings + Excluded filter, per-photo state, **volume-key stepping**, dynamic dock height | Three-column darkroom + full **Lightroom shortcuts** + star-sorted batch export |
| **Video & AI** | Official Jetpack Media3 GPU hardware pipeline | FFmpeg + streaming C++ temporal grain + built-in **AI MCP Server** |

> [!NOTE]
> **Classic Camera USB Tip**: Some 2000s cameras (such as Panasonic LX3) hide `.RW2` files in `PTP` mode by firmware design. Switch the camera USB mode to **PC / Mass Storage**, or plug the SD card into a USB-C card reader for instant read-only RAW access.

---

## 7. Shortcuts, AI MCP & Build from Source

<details>
<summary><strong>Expand: Windows Lightroom Shortcuts</strong></summary>

<br />

| Shortcut | Action | Shortcut | Action |
| :--- | :--- | :--- | :--- |
| `Space` / `\` | Hold / Toggle original compare | `1` – `4` / `0` | Star rating / Clear stars |
| `Shift + 1–4` | Rate &amp; auto-advance | `X` | Mark excluded / trash |
| `Q` / `[ ]` | Quick stock menu / Step roll | `Ctrl+C` / `Ctrl+V` | Copy / Paste full recipe |
| `Ctrl+Z` / `Ctrl+Y` | Undo / Redo (up to 30 steps) | `Ctrl+S` / `Ctrl+E` | Export single / Batch export |
| `Tab` / `F` | Immersive preview | Drag folder / `.cube` | Open album or custom 3D LUT |

</details>

<details>
<summary><strong>Expand: Built-in AI MCP Server (MCP Kotlin SDK 0.4.0)</strong></summary>

<br />

The portable Windows package bundles stdio MCP server **`ccd-film-mcp.cmd`** (16 tools, 7 resources, 3 prompts — including `list_photos`, `inspect_photo`, `render_preview`, `save_recipe`, `batch_export`, `export_video`):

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
<summary><strong>Expand: Build from Source &amp; License (GPL-3.0)</strong></summary>

<br />

Install JDK 21, Gradle 8.9, Android SDK 35, NDK 28.2.13676358, and CMake 3.22.1:

```sh
git clone --depth 1 --branch 0.22.3 https://github.com/LibRaw/LibRaw.git app/src/main/cpp/third_party/LibRaw-0.22.3
gradle :app:assembleDebug
```

Desktop build: see [desktop/README.md](desktop/README.md) (`gradle -p desktop bundle`).

- Licensed under **GPL-3.0-or-later**. See [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).
- Built with **LibRaw 0.22.3, OpenCV, YuNet, MediaPipe, smol-cube, Jetpack Media3, Apache Commons Imaging, TwelveMonkeys, and MCP Kotlin SDK**.

</details>
