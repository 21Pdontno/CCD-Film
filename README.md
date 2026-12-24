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
  <a href="#desktop-mcp">Desktop &amp; MCP</a>
</p>

<p align="center">
  <a href="desktop/README.md">Windows x64 Guide</a> ·
  <a href="docs/compatibility.md">Tested Camera Formats</a> ·
  <a href="docs/MCP使用说明.md">MCP Guide (CN)</a> ·
  <a href="docs/AI_MCP_批量修图与审美操作手册.md">AI Batch Playbook (CN)</a>
</p>

---

## Why CCD-Film?

> **You don't need an overpriced hype camera just to chase a film look. Any 2000s classic CCD or digital camera can come alive with authentic silver halide character.**

Classic CCD sensors preserve **raw, un-smeared organic noise** that pairs naturally with analog film grain — yet old cameras ship without film simulations, and proprietary RAW formats (`.RW2 / .ARW / .CR2 / .NEF / .RAF / .ORF / .DNG`) are painful to edit on mobile. **CCD-Film** puts a complete, 100% offline darkroom in your pocket and on your desktop:

- **One-stop card-to-print workflow**: Plug in a card reader → instant RAW preview → 1–4 star triage → linear tone & CIELAB chroma denoise → **32 film stocks + 10 print papers + 11 classic CCD profiles** → natural portrait retouching → **13 authentic Polaroid & 35mm frames** → batch export lossless PNG or EXIF JPEG.
- **100% Offline & Read-Only Originals**: Zero cloud uploads, works completely offline, and never writes to your camera's SD card or `DCIM` directory.
- **Try it live**: Click **[Visit Official Website](https://21Pdontno.github.io/CCD-Film/)** above to interactively test film stocks, Polaroid/35mm borders, and drag-to-compose right in your browser.

---

<a name="gallery"></a>

## Real-Engine Gallery (Rendered Locally by CCD-Film C++17 Core)

<table>
  <tr>
    <td align="center" width="33%">
      <img src="docs/assets/v2/umbrella_portra400.jpg" width="100%" alt="Orange Umbrella — Kodak Portra 400" /><br />
      <sub><strong>Orange Umbrella</strong> · Kodak Portra 400</sub>
    </td>
    <td align="center" width="33%">
      <img src="docs/assets/v2/coffee_gold200.jpg" width="100%" alt="Window Light Coffee — Kodak Gold 200" /><br />
      <sub><strong>Window Light Coffee</strong> · Kodak Gold 200</sub>
    </td>
    <td align="center" width="33%">
      <img src="docs/assets/v2/overpass_gold200.jpg" width="100%" alt="Sunset Underpass — Kodak Gold 200" /><br />
      <sub><strong>Sunset Underpass</strong> · Kodak Gold 200</sub>
    </td>
  </tr>
  <tr>
    <td align="center" width="33%">
      <img src="docs/assets/v2/ocean_duo_portra400.jpg" width="100%" alt="Dusk by the Sea — Kodak Portra 400" /><br />
      <sub><strong>Dusk by the Sea</strong> · Kodak Portra 400</sub>
    </td>
    <td align="center" width="33%">
      <img src="docs/assets/v2/village_pro400h.jpg" width="100%" alt="Coastal Stone Village — Fujifilm Pro 400H" /><br />
      <sub><strong>Coastal Stone Village</strong> · Fujifilm Pro 400H</sub>
    </td>
    <td align="center" width="33%">
      <img src="docs/assets/v2/sand_portra400.jpg" width="100%" alt="Striped Beach Umbrella — Kodak Portra 400" /><br />
      <sub><strong>Striped Beach Umbrella</strong> · Kodak Portra 400</sub>
    </td>
  </tr>
</table>

---

<a name="pipeline"></a>

## 5-Step Linear Darkroom Pipeline

All exposure recovery, chroma denoising, and portrait edits run in **linear space before the film curve**, preventing clipped highlights and muddy shadows.

<table>
  <tr>
    <td align="center" width="25%">
      <img src="docs/assets/v2/pipeline/step1_raw.jpg" width="100%" alt="Step 1 Linear RAW" /><br />
      <sub><strong>01 · 16-bit Linear Decode</strong><br />LibRaw 0.22.3 full latitude</sub>
    </td>
    <td align="center" width="25%">
      <img src="docs/assets/v2/pipeline/step2_tone.jpg" width="100%" alt="Step 2 Linear Tone & WB" /><br />
      <sub><strong>02 · Tone &amp; White Balance</strong><br />EV / Highlights / Shadows / WB</sub>
    </td>
    <td align="center" width="25%">
      <img src="docs/assets/v2/pipeline/step4_film.jpg" width="100%" alt="Step 4 Film & Print Paper" /><br />
      <sub><strong>03–04 · Chroma NR &amp; Film</strong><br />98.2% grain kept · Gold 200</sub>
    </td>
    <td align="center" width="25%">
      <img src="docs/assets/v2/pipeline/step5_optics.jpg" width="100%" alt="Step 5 Optical Darkroom" /><br />
      <sub><strong>05 · Optical Darkroom</strong><br />Halation · Bloom · Silver Grain</sub>
    </td>
  </tr>
</table>

### Same Negative, Different Darkroom Print Papers (10 Built-in Papers)

<table>
  <tr>
    <td align="center" width="25%">
      <img src="docs/assets/v2/shore_paper_std.jpg" width="100%" alt="Standard Scan" /><br />
      <sub><strong>Standard Scan</strong></sub>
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

<details>
<summary>View 32 built-in 3D film canisters &amp; 13 Polaroid / film borders</summary>

<br />

![Built-in film canisters](docs/images/canisters_gallery.png)

![Representative borders from the 13-frame library](docs/images/frames_showcase.png)

</details>

---

<a name="features"></a>

## Feature Highlights

- **32 Film Emulsions + 10 Darkroom Print Papers + 11 Classic CCDs + Custom `.cube` LUTs**: Negative (17), Cinema (5), Slide (5), and B&W (5), plus 11 iconic CCD curves (Panasonic LX3, Canon IXUS 70 / G9, Sony T70, Ricoh GRD, Fuji F30, Leica M9, and more).
- **Direct Camera & Card Reader RAW (LibRaw 0.22.3)**: Tested with Sony ARW, Canon CR2/CR3, Nikon NEF, Panasonic RW2 (including instant 3-stage `0x002E` preview), Leica DNG, Fuji RAF, Olympus ORF, and Pentax PEF; Android includes 64 KB fast header thumbnails and exFAT reader support.
- **Natural Portrait Retouching & Grain-Preserving Chroma NR**: Local YuNet + MediaPipe detection for up to 16 faces, axis-aligned cheek/jaw refinement, OpenCV eye-safe bilateral smoothing, C² soft manual push liquify brush, and CIELAB multi-scale chroma denoise preserving 98.2% natural luminance grain.
- **13 Authentic Borders with In-Frame Pan & Zoom**: Polaroid 600, Instax Wide, Polaroid Black, 35mm sprocket strip, 35mm E-6 slide mount, 120 6×6, Gallery EXIF, Darkroom Filed, Albumen Card, and custom transparent PNG frames.
- **Star-Rating Triage & Cross-Device Recipe Codes**: Per-photo persistent settings, volume-key stepping on Android, full Lightroom shortcuts on Windows, and single-line **`CCDFILM1:...`** recipe tokens for instant mobile ↔ desktop sharing.
- **Temporal-Grain Video Darkroom & Lossless Export**: Desktop `FFmpeg` + streaming C++ core (supports `.MP4 / .MOV / .AVI / .MTS` with per-frame temporal grain) and Android Jetpack Media3 GPU pipeline; export 24-bit lossless PNG or EXIF-preserving JPEG.

---

<a name="desktop-mcp"></a>

## Desktop Studio & Built-in AI MCP Server

The Windows x64 portable package bundles **`CCD-Film Studio`** (three-column darkroom, drag-and-drop, Lightroom shortcuts, star-sorted batch export) plus **`ccd-film-mcp.cmd`**, a stdio MCP server powered by **MCP Kotlin SDK 0.4.0** offering **16 tools, 7 resources, and 3 prompts** so AI assistants can inspect shoots, recommend stocks, and batch-render locally.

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

- Licensed under **GPL-3.0-or-later**. See [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md) for bundled color tables and third-party libraries.
- Built on **LibRaw 0.22.3, OpenCV, YuNet, MediaPipe, smol-cube, Jetpack Media3, Apache Commons Imaging, TwelveMonkeys, and MCP Kotlin SDK**.
