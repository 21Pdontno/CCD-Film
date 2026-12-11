<div align="center">

# ● CCD-Film

**An open-source physical film darkroom for Android — built for USB-C OTG card readers and vintage CCD / digital cameras.**

[English](README.md) · [简体中文](README_CN.md) · [Third-Party Notices](THIRD_PARTY_NOTICES.md)

![Android 8.0+](https://img.shields.io/badge/Android-8.0%2B-3DDC84?style=flat-square&logo=android&logoColor=white)
![C++17 + LibRaw](https://img.shields.io/badge/Engine-C%2B%2B17%20%2B%20LibRaw%200.21.3-ECA834?style=flat-square)
![Jetpack Compose](https://img.shields.io/badge/UI-Jetpack%20Compose-4285F4?style=flat-square&logo=jetpackcompose&logoColor=white)
![License: GPL-3.0-or-later](https://img.shields.io/badge/License-GPL--3.0--or--later-E0442F?style=flat-square)

<br/>

<img src="docs/images/hero_showcase.png" alt="CCD-Film Showcase" width="100%" />

</div>

---

## Why CCD-Film?

**Export directly from your CCD camera to your phone — and turn digital CCD shots into authentic analog film in seconds.**

- **Direct CCD-to-Phone Workflow**: Plug in any USB-C SD/CF/xD card reader or camera OTG cable (zero camera firmware modification) and browse 16-bit RAW & JPG shots straight off your card.
- **Real Light Simulation, Not a Flat Filter**: Most mobile apps slap a static 2D LUT onto already-clipped 8-bit JPEGs. **CCD-Film** simulates real **scene-linear light propagation** *before* the film tone curve — computing true red-layer halation, optical bloom, lens vignette, and chemical push/pull in linear light while preserving organic **silver-halide grain**.
- **True Darkroom Print Paper Modeling**: Just like printing a negative onto different papers in a wet darkroom, choose from **10 physical photographic & cinema print papers** (Kodak Portra/Supra/Metallic Endura, Fuji Crystal Archive / Deep Matte, Kodak Vision 2383/2393, Fuji Eterna 3513DI, Ilford Warmtone FB) — each delivering its own highlight roll-off, black-point depth, and color separation.
- **Tactile Framing & Effortless Batch Export**: Roll through **26 photorealistic 35mm film canisters**, mount prints into **real flatbed-scanned Polaroid, Instax, 35mm, or E-6 slide frames**, and batch-export entire rolls into custom album folders with full EXIF privacy control.

---

## Before & After: Real Optical Simulation

Every comparison below is rendered directly by **CCD-Film's C++17 scene-linear engine** (zero Photoshop post-processing):

<p align="center">
  <img src="docs/images/before_after_showcase.png" alt="CCD-Film Before and After Comparisons" width="100%" />
</p>

### One Film Roll, Four Darkroom Print Papers

Print the exact same Kodak Portra 400 negative onto different photographic & cinema print stocks to shape highlight roll-off, black-point depth, and shadow color cast:

<p align="center">
  <img src="docs/images/print_papers_comparison.png" alt="CCD-Film Darkroom Print Paper Comparison" width="100%" />
</p>

---

## Architecture & Optical Pipeline

Unlike static LUT overlays, **CCD-Film** executes a multi-threaded C++17 scene-linear optical pipeline where **halation, optical bloom, lens vignette, B&W color filters, and chemical push/pull** occur in linear light *before* the film characteristic H&D curve and darkroom print paper response.

```mermaid
flowchart LR
    subgraph Intake["1. Universal Hardware Intake (Zero Camera Mod)"]
        A1["SAF Storage Tree\n(SD / CF / xD Readers)"]
        A2["USB Mass Storage\n(libaums Multi-Partition)"]
        A3["USB PTP / MTP\n(12 Camera Brands)"]
        A4["Local Gallery\n(RAW / JPG)"]
    end

    subgraph Decode["2. Scene-Linear Decode"]
        B1["LibRaw 0.21.3\n16-bit Linear (22+ RAW)"]
        B2["EXIF Auto-Orient\nsRGB -> Linear"]
    end

    subgraph Engine["3. C++17 Multi-Threaded Darkroom Engine"]
        C1["WB Warmth + CMY Tint\nPush/Pull (-1..+3 EV)\nB&W Optical Filters"]
        C2["Linear-Light Halation\n& Optical Bloom + Vignette"]
        C3["26 Spectral / Analytical\nFilm Emulsions + .cube LUT"]
        C4["10 Darkroom Print Papers\n+ Silver-Halide Grain"]
    end

    subgraph Output["4. Framing & Privacy Export"]
        D1["Real Flatbed-Scanned Frames\nInteractive Pan / Zoom Crop"]
        D2["MediaStore Full-Res JPEG\nCustom Subfolder + EXIF Toggle"]
    end

    A1 & A2 & A3 --> B1 & B2
    A4 --> B1 & B2
    B1 & B2 --> C1 --> C2 --> C3 --> C4 --> D1 --> D2
```

---

## Key Features

### 1. Universal Card Reader & CCD Compatibility
- **3-Channel Connection Architecture**:
  - **SAF Storage Auto-Reconnect**: Works seamlessly across Android 8–15 (including HyperOS / MIUI / ColorOS / OriginOS) with FAT32 / exFAT SD, microSD, CF, xD, and Memory Stick readers, remembering your authorized folder.
  - **Direct USB Mass Storage (`libaums`)**: Multi-partition FAT32 direct reading without root.
  - **USB PTP/MTP Fallback**: Supports older PTP-only CCD cameras across Panasonic, Canon, Nikon, Sony, Fujifilm, Olympus, Ricoh, Casio, Kodak, Leica, and Pentax.
- **22+ RAW Formats via LibRaw 0.21.3**: `.RW2`, `.RAW`, `.CR2`, `.CRW`, `.CR3`, `.NEF`, `.NRW`, `.ARW`, `.SRF`, `.SR2`, `.RAF`, `.ORF`, `.DNG`, `.PEF`, `.MRW`, `.KDC`, `.DCR`, `.X3F`, `.SRW`, `.ERF`, `.3FR`, `.IIQ`, plus `.JPG`.
- **Smart Contact Sheet**: Pairs `RAW+JPG` automatically, filters out video companion cover thumbnails (`.MOV/.AVI/.MP4/.MPG/.THM`), respects EXIF orientation, and displays real camera metadata.

### 2. Tactile 35mm Film Canister Wheel & 26 Film Stocks
Roll large studio-lit 35mm film canisters across the center reticle with spring physics and mechanical haptic detents — the main preview updates live as you spin.

<p align="center">
  <img src="docs/images/canisters_gallery.png" alt="CCD-Film 35mm Canister Gallery" width="100%" />
</p>

| Category | Built-in Film Stocks |
| :--- | :--- |
| **Color Negative (12)** | Kodak Portra 400 · Portra 160 · Portra 800 · Portra Classic · Gold 200 · Ektar 100 · ColorPlus 200 · UltraMax 400 · Fujifilm Pro 400H · Classic Neg · Superia 400 · Fujicolor C200 |
| **Cinema & Editorial (6)** | CineStill 800T · CineStill 400D · Kodak Vision3 500T · Vision3 250D · Fuji Classic Chrome · Agfa Vista 200 |
| **Slide / Reversal (4)** | Kodak Kodachrome 64 · Fujifilm Provia 100F · Velvia 100 · Velvia 50 |
| **Black & White (4)** | Kodak Tri-X 400 · Ilford HP5 Plus · Fujifilm Acros 100 · Kodak Double-X 5222 |
| **Custom 3D-LUT** | Import any external `.cube` 3D-LUT (`17³` / `33³` / `65³`) directly in-app |

### 3. Progressive 3-Tier Darkroom & 10 Print Papers
- **Tier 1 · Film**: Category tabs (`Favorites / All / Negative / Cinema / Slide / B&W`), snapping 35mm canister wheel, `#tags`, and `★` favorites.
- **Tier 2 · Darkroom**: Film Intensity, Exposure EV, **Chemical Push/Pull (`-1` to `+3` stops)**, Warmth, **Enlarger CMY Tint**, Optical Vignette, and **B&W Optical Color Filters** (Yellow / Orange / Red / Green — auto-revealed for monochrome stocks). Double-tap any label to snap back to zero.
- **Tier 3 · Optics & Paper**: **10 Darkroom Print Papers** (Standard Scan, Kodak Portra Endura, Supra Endura, Endura Metallic, Fuji Crystal Archive, Fuji Deep Matte, Kodak Vision 2383, Vision 2393, Fuji Eterna 3513DI, Ilford Warmtone FB), Linear Halation (+ threshold), Optical Bloom, Silver-Halide Grain (+ coarseness), and Analog Quartz Date Stamp.
- **Ergonomic Gestures**: Swipe left/right across the photo to step through your roll (preserving your active recipe), pinch to zoom, and press-and-hold the thumb-zone translucent **Compare** pill to peek at the original.

### 4. Real Flatbed-Scanned Frames & Batch Export
- **6 Curated Frame Styles**: **Polaroid 600** (real diamond-embossed pod texture), **Instax Mini**, **2×2 E-6 Slide Transparency**, **35mm Sprocket Rebate**, **Gallery EXIF White Mat**, and **Borderless**.
- **Interactive Framing & Watermark Control**: Drag and pinch-zoom the photo *inside* the frame aperture with 1:1 full-resolution export fidelity; toggle **Watermark On/Off** anytime for pure blank Polaroid/Instax paper borders.
- **One-Click Batch Export**: Live random-sample preview with shuffle, favorite film & paper selection, and **Create New Album Subfolder** (`Pictures/CCD-Film/<YourFolder>/`) to keep every roll cleanly organized.
- **Privacy First**: Toggle original EXIF preservation, film recipe tags, RAW vs JPG priority, and JPEG quality (`85%–100%`) in **Profile**.

---

## Project Structure

```text
app/src/main/
├── assets/
│   ├── canisters/        # 27 studio-lit photorealistic 35mm canister WebP assets
│   ├── frames/           # Real flatbed-scanned Polaroid / Instax / 35mm / Slide WebP overlays + metadata
│   └── luts/             # M-Film Cineon LUTs + SpektraFilm spectral lookup tables
├── cpp/
│   ├── film_engine.h/.cpp   # C++17 multi-threaded linear-light optical & film emulation engine
│   ├── jni_bridge.cpp       # Thread-safe shared_ptr handle registry & AndroidBitmap JNI bridge
│   └── third_party/LibRaw/  # LibRaw 0.21.3 static build for 22+ camera RAW formats
└── java/com/lx3/mfilm/
    ├── usb/              # 3-channel SAF + libaums MSC + MTP camera/card-reader manager
    ├── export/           # FrameRenderer (scanned overlay compositor) & ExifExporter (MediaStore)
    ├── model/            # FilmStock, PrintPaperProfile, FilmFrameStyle, DevelopSettings
    ├── nativebridge/     # NativeFilmEngine JNI wrapper
    ├── settings/         # SharedPreferences persistence & cache manager
    └── ui/               # DarkroomApp, MainViewModel, DarkroomSplashOverlay, FilmCanisterWheel, 4 Screens
```

---

## Build from Source

### Prerequisites
- **JDK 21**
- **Android SDK** (API 35), **NDK 28.x**, **CMake 3.22.1+**
- **Gradle 8.9**

### Command Line Build
```bash
# Linux / macOS
./gradlew assembleDebug

# Windows (PowerShell 7)
.\gradlew.bat assembleDebug
```
The compiled APK will be generated at:
`app/build/outputs/apk/debug/app-debug.apk`

---

## License & Attributions

This project is released under **`GPL-3.0-or-later`** to remain compatible with upstream open-source color-science & RAW decoding components. See [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md) for full license attributions including **LibRaw** (`LGPL-2.1` / `CDDL-1.0`), **SpektraFilm** (`CC BY-SA 4.0`), **M-Film** (`GPL-2.0`), and **libaums** (`Apache-2.0`).
