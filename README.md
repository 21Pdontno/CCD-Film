<p align="center">
  <a href="https://21Pdontno.github.io/CCD-Film/">
    <img src="docs/images/readme_banner_v8.jpg" width="100%" alt="CCD-Film — Every Old CCD, Reborn in Silver Halide" />
  </a>
</p>

<p align="center">
  <strong>Every Old CCD, Reborn in Silver Halide.</strong><br />
  <sub>Android 8.0+ · Windows x64 · 100% Offline Darkroom · Instant USB/SD RAW · Lossless PNG &amp; EXIF · Built-in AI MCP</sub>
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
  <strong>English</strong> · <a href="README_CN.md">简体中文</a> &nbsp; | &nbsp;
  <a href="https://21Pdontno.github.io/CCD-Film/"><strong>Launch Website ↗</strong></a> ·
  <a href="docs/index.html">Website Source (docs/index.html)</a> ·
  <a href="#gallery">Gallery</a> ·
  <a href="#pipeline">5-Step Darkroom</a> ·
  <a href="#features">Features</a> ·
  <a href="#desktop-mcp">Desktop &amp; MCP</a> ·
  <a href="#build">Build</a>
</p>

<p align="center">
  <a href="desktop/README.md">Windows x64 Guide</a> ·
  <a href="docs/compatibility.md">Tested Camera Formats</a> ·
  <a href="docs/MCP使用说明.md">MCP Guide (CN)</a> ·
  <a href="docs/AI_MCP_批量修图与审美操作手册.md">AI Batch Playbook (CN)</a>
</p>

---

## A Pocket & Desktop Offline Darkroom for Classic Cameras

> **You don't need an overpriced hype camera just to chase a film look. Any 2000s classic CCD or digital camera can come alive with authentic silver halide character.**

**CCD-Film** is an open-source film darkroom for classic CCD and digital camera shooters on **Android** and **Windows x64**. Plug in an SD card after a trip to **preview proprietary RAWs instantly → triage with 1–4 stars → recover linear tones & remove chroma blotches → develop across 32 film emulsions, 10 print papers & 11 classic CCDs → refine portraits naturally → mount in 13 Polaroid & 35mm borders → batch export lossless PNG or EXIF-preserving JPEG**.

<table>
  <tr>
    <td width="25%" valign="top">
      <strong>🎞️ Organic Sensor Character</strong><br />
      <sub>Classic CCDs keep un-smeared luminance noise; CIELAB chroma NR removes only color blotches while retaining 98.2% grain.</sub>
    </td>
    <td width="25%" valign="top">
      <strong>🔌 Direct Reader-to-Print</strong><br />
      <sub>Decode <code>.RW2/.ARW/.CR2/.NEF/.RAF/.ORF/.DNG</code> straight from a USB-C card reader without desktop roundtrips.</sub>
    </td>
    <td width="25%" valign="top">
      <strong>🔒 100% Offline &amp; Read-Only</strong><br />
      <sub>Zero cloud uploads, runs completely offline, and protects camera SD cards &amp; <code>DCIM</code> directories read-only.</sub>
    </td>
    <td width="25%" valign="top">
      <strong>🤖 Cross-Device &amp; AI MCP</strong><br />
      <sub>Share <code>CCDFILM1:</code> recipe codes between phone &amp; PC, or let AI agents inspect and batch-develop via built-in MCP.</sub>
    </td>
  </tr>
</table>

---

<a name="gallery"></a>

## Real-Engine Gallery (Rendered Locally by CCD-Film C++17 Core)

> Every photograph below is rendered directly by the local **CCD-Film C++17 engine**. Click the showcase banners to launch the **[Interactive Official Website](https://21Pdontno.github.io/CCD-Film/)** and test stocks or drag photos inside Polaroid/35mm frames live in your browser.

### 1. Camera RAW → Film Before & After

<table>
  <tr>
    <td align="center" width="50%">
      <img src="docs/assets/v2/overpass_orig.jpg" width="100%" alt="Sunset Underpass Original" /><br />
      <sub><strong>CAMERA RAW Original</strong> · Sunset Underpass</sub>
    </td>
    <td align="center" width="50%">
      <img src="docs/assets/v2/overpass_gold200.jpg" width="100%" alt="Sunset Underpass Kodak Gold 200" /><br />
      <sub><strong>Kodak Gold 200 Developed</strong> · Warm golden roll-off</sub>
    </td>
  </tr>
  <tr>
    <td align="center" width="50%">
      <img src="docs/assets/v2/umbrella_orig.jpg" width="100%" alt="Orange Umbrella Original" /><br />
      <sub><strong>CAMERA RAW Original</strong> · Seaside Orange Umbrella</sub>
    </td>
    <td align="center" width="50%">
      <img src="docs/assets/v2/umbrella_portra400.jpg" width="100%" alt="Orange Umbrella Kodak Portra 400" /><br />
      <sub><strong>Kodak Portra 400 Developed</strong> · Natural skin &amp; sunlit air</sub>
    </td>
  </tr>
</table>

### 2. Handmade Burgundy Scrapbook Wall

<p align="center">
  <a href="https://21Pdontno.github.io/CCD-Film/#gallery">
    <img src="docs/images/readme_burgundy_wall.jpg" width="100%" alt="CCD-Film Burgundy Scrapbook Photo Wall" />
  </a>
</p>

<p align="center"><sub>Orange Umbrella (Portra 400) · Window Coffee (Gold 200) · Dusk by the Sea (Portra 400) · Sunset Underpass (Gold 200) · Coastal Village (Pro 400H) · Summer Beach (Portra 400)</sub></p>

### 3. Live Online Darkroom Playground (In-Frame Pan & Zoom)

<p align="center">
  <a href="https://21Pdontno.github.io/CCD-Film/#studio">
    <img src="docs/images/readme_studio_demo.jpg" width="100%" alt="CCD-Film Interactive Online Darkroom Playground" />
  </a>
</p>

<p align="center"><sub>👆 Click to open the <a href="https://21Pdontno.github.io/CCD-Film/#studio">Interactive Online Darkroom</a> — test your own local photos, swap film stocks, mount real Polaroid 600 / Instax / 35mm borders, and drag-to-compose right inside the frame.</sub></p>

### 4. 5-Step Linear Darkroom Pipeline

All exposure recovery, chroma denoising, and portrait edits run in **linear space before the film curve**, preventing clipped highlights and muddy shadows.

<table>
  <tr>
    <td align="center" width="20%">
      <img src="docs/assets/v2/pipeline/step1_raw.jpg" width="100%" alt="01 Linear RAW" /><br />
      <sub><strong>01 · 16-bit Decode</strong><br />Full RAW latitude</sub>
    </td>
    <td align="center" width="20%">
      <img src="docs/assets/v2/pipeline/step2_tone.jpg" width="100%" alt="02 Tone & WB" /><br />
      <sub><strong>02 · Tone &amp; WB</strong><br />EV / Hi / Sh / Temp</sub>
    </td>
    <td align="center" width="20%">
      <img src="docs/assets/v2/pipeline/step3_denoise.jpg" width="100%" alt="03 CIELAB Chroma NR" /><br />
      <sub><strong>03 · Chroma NR</strong><br />98.2% grain kept</sub>
    </td>
    <td align="center" width="20%">
      <img src="docs/assets/v2/pipeline/step4_film.jpg" width="100%" alt="04 Film & Paper" /><br />
      <sub><strong>04 · Film &amp; Paper</strong><br />Gold 200 + 2383</sub>
    </td>
    <td align="center" width="20%">
      <img src="docs/assets/v2/pipeline/step5_optics.jpg" width="100%" alt="05 Optical Darkroom" /><br />
      <sub><strong>05 · Darkroom Optics</strong><br />Halation · Bloom · Grain</sub>
    </td>
  </tr>
</table>

### 5. Same Negative, 10 Darkroom Print Papers

<table>
  <tr>
    <td align="center" width="25%">
      <img src="docs/assets/v2/shore_paper_std.jpg" width="100%" alt="Standard Scan" /><br />
      <sub><strong>Standard Scan</strong><br />Faithful negative latitude</sub>
    </td>
    <td align="center" width="25%">
      <img src="docs/assets/v2/shore_paper_matte.jpg" width="100%" alt="Fuji Deep Matte" /><br />
      <sub><strong>Fuji Deep Matte</strong><br />Velvet lifted blacks</sub>
    </td>
    <td align="center" width="25%">
      <img src="docs/assets/v2/shore_paper_2393.jpg" width="100%" alt="Kodak Vision 2393" /><br />
      <sub><strong>Kodak Vision 2393</strong><br />High-contrast cinema print</sub>
    </td>
    <td align="center" width="25%">
      <img src="docs/assets/v2/shore_paper_warm.jpg" width="100%" alt="Ilford Warmtone FB" /><br />
      <sub><strong>Ilford Warmtone FB</strong><br />Warm baryta paper base</sub>
    </td>
  </tr>
</table>

### 6. 32 Film Stocks · 11 Classic CCDs · 13 Authentic Borders

Organized across **Negative (17) / Cinema (5) / Slide (5) / B&W (5)** with scene-tag filters, custom **`.cube` 3D-LUT import (2–65 grid)**, and 11 classic CCD profiles (**Panasonic LX3, Canon IXUS 70 / G9, Sony T70, Fuji F30, Ricoh GRD, Kodak V570, Nikon S500, Olympus μ700, Casio Z750, Leica M9**).

<details>
<summary><strong>Expand: 32 Built-in 3D Film Canisters &amp; 13 Polaroid / Film Borders</strong></summary>

<br />

![Built-in film canisters](docs/images/canisters_gallery.png)

<br />

![Representative borders from the 13-frame library](docs/images/frames_showcase.png)

</details>

---

<a name="features"></a>

## Feature Deep Dive

- **Wide Camera & RAW Compatibility (LibRaw 0.22.3)**: Sony ARW, Canon CR2/CR3, Nikon NEF, Panasonic RW2 (with 3-stage instant `0x002E` preview), Leica DNG, Fuji RAF, Olympus ORF, Pentax PEF, plus JPG/PNG/WebP/TIFF/BMP (and `pillow-heif` HEIC/AVIF fallback on Desktop). Android includes patched `libaums` SCSI retry handling, 64 KB fast header thumbnails, foreground USB priority queue, and system-mounted exFAT reader support.
- **Star-Rating Triage & Smart Batch Export**: 1–4 star ratings, Excluded/Trash filter, per-photo persistent settings, multi-select batch actions, batch export preserving **each photo's own edits** or applying a unified recipe, optional star-based subfolders, and RAW+JPG paired deletion confirmation.
- **5-Group Linear Adjustments & Natural Portrait Engine**: Tone (8), Color (4), Texture & CIELAB Chroma NR (4), Optical Darkroom (6: Halation, Bloom, Push, Silver Grain, Vignette, Quartz Date Stamp), and Crop/Portrait (YuNet + MediaPipe detection for up to 16 faces, axis-aligned cheek/jaw refinement, eye-safe OpenCV bilateral smoothing, C² soft manual push liquify brush, visual waist anchor, 30-step Undo/Redo).
- **Cross-Device Recipes & Ergonomics**: Save, rename, copy/paste edits, and share single-line **`CCDFILM1:...`** recipe tokens between Android and Windows. Android features dynamic dock height measurement, quick film switcher, volume-key stepping, and auto-advance; Windows features full Lightroom shortcuts (`Space`, `\`, `1–4`, `Shift+1–4`, `X`, `Q`, `[ ]`, `Ctrl+C/V`, `Ctrl+Z/Y`, `Ctrl+S`, `Ctrl+E`, `Tab/F`).
- **Temporal-Grain Video Darkroom & Lossless Export**: Desktop `FFmpeg` + streaming C++ core (`.MP4 / .MOV / .AVI / .MTS` with per-frame temporal silver grain & 24fps mode) and Android Jetpack Media3 GPU pipeline; export 24-bit lossless PNG or EXIF-preserving JPEG via Apache Commons Imaging.

---

<a name="pipeline"></a>

## Processing Pipeline

```mermaid
flowchart LR
    A["RAW / Raster Decode<br/>LibRaw 0.22.3 / TwelveMonkeys"] --> B["Crop & Portrait<br/>YuNet + MediaPipe + Soft Liquify"]
    B --> C["Linear Tone & Chroma NR<br/>EV / Highlights / Shadows / WB + CIELAB NR"]
    C --> D["Film & Paper Stage<br/>32 Stocks / 11 CCDs / 10 Papers / .cube"]
    D --> E["Optical Darkroom<br/>Halation / Bloom / Temporal Grain"]
    E --> F["Frame & Export<br/>Date Stamp + 13 Borders + JPEG(EXIF) / Lossless PNG"]
```

---

<a name="desktop-mcp"></a>

## Desktop Studio & Built-in AI MCP Server

The Windows x64 portable package bundles **`CCD-Film Studio`** plus **`ccd-film-mcp.cmd`**, a headless stdio MCP server built on **MCP Kotlin SDK 0.4.0** sharing live settings and recipes with the GUI — offering **16 tools, 7 resources, and 3 prompts** (`list_photos`, `inspect_photo`, `render_preview`, `save_recipe`, `batch_export`, `batch_job_start`, `export_video`).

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

---

<a name="build"></a>

## Build from Source & Credits

Install JDK 21, Gradle 8.9, Android SDK 35, NDK 28.2.13676358, and CMake 3.22.1:

```sh
git clone --depth 1 --branch 0.22.3 https://github.com/LibRaw/LibRaw.git app/src/main/cpp/third_party/LibRaw-0.22.3
gradle :app:assembleDebug
```

Desktop build: see [desktop/README.md](desktop/README.md) (`gradle -p desktop bundle`).

- Licensed under **GPL-3.0-or-later**. See [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).
- Built on **LibRaw 0.22.3, OpenCV, YuNet, MediaPipe, smol-cube, Jetpack Media3, Apache Commons Imaging, TwelveMonkeys, and MCP Kotlin SDK**.
