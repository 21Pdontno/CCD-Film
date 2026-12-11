<div align="center">

# ● CCD-Film

### Turn Any Vintage CCD or Digital Camera into a Pocket Analog Darkroom

**Direct USB-C Card Reader & Camera Import · Real Scene-Linear Light Simulation · 26 Film Stocks × 10 Darkroom Print Papers · 100% Offline & Open Source**

[English](README.md) · [简体中文](README_CN.md) · [Third-Party Notices](THIRD_PARTY_NOTICES.md)

![Android 8.0+](https://img.shields.io/badge/Android-8.0%2B-3DDC84?style=flat-square&logo=android&logoColor=white)
![Engine: C++17 + LibRaw](https://img.shields.io/badge/Engine-C%2B%2B17%20%2B%20LibRaw%200.21.3-ECA834?style=flat-square)
![26 Films x 10 Papers](https://img.shields.io/badge/Darkroom-26%20Films%20%C3%97%2010%20Papers-E0442F?style=flat-square)
![License: GPL-3.0-or-later](https://img.shields.io/badge/License-GPL--3.0--or--later-4A4843?style=flat-square)

<br/>

<img src="docs/images/hero_showcase.png" alt="CCD-Film Overview" width="100%" />

</div>

---

## Why CCD-Film Exists

If you love shooting vintage CCD compacts or classic digital cameras, you know the four frustrations that keep great photos trapped on an SD card:

1. **Painful Transfer Workflow**: Pulling cards, finding a laptop, importing into desktop editors, and AirDropping back to your phone kills the joy of sharing moments while they're fresh.
2. **Firmware Risk**: Hacking discontinued vintage camera firmware for custom color profiles carries real bricking risk.
3. **Flat "Plastic" Mobile Filters**: Most mobile film apps paste a static 2D color preset over already-clipped 8-bit JPEGs — resulting in harsh highlights, muddy shadows, and fake uniform digital noise.
4. **Missing Darkroom Paper Character**: Real analog photography is never just about the film stock — it's the interplay between the negative and the **photographic print paper** under the enlarger.

**CCD-Film solves all four.** Plug any **USB-C SD/CF/xD card reader** or camera OTG cable straight into your Android phone, browse 16-bit RAW & JPG shots directly from the card, and develop them in seconds through a true **scene-linear optical & darkroom simulation engine** — with zero camera firmware modification.

---

## How It Works: From Camera Card to Framed Print in 4 Steps

```mermaid
flowchart LR
    A["1. Plug & Browse\nUSB-C Card Reader / OTG\n22+ RAW Formats & JPG"] --> B["2. Roll a Film Stock\n35mm Canister Wheel\n26 Stocks + Haptic Clicks"]
    B --> C["3. Print in the Darkroom\nLinear Halation · Push/Pull\n10 Photographic Papers"]
    C --> D["4. Frame & Archive\nPolaroid · Instax · E-6 Slide\nBatch Export to New Folder"]
```

- **Universal Hardware Compatibility**: Works out of the box with SD / microSD / CF / xD / Memory Stick readers and 12 major camera brands (Panasonic, Canon, Nikon, Sony, Fujifilm, Olympus, Ricoh, Casio, Kodak, Leica, Pentax) via a 3-channel SAF + USB Mass Storage + PTP/MTP intake layer, decoding **22+ RAW formats** via LibRaw 0.21.3.
- **Effortless One-Handed Ergonomics**: Swipe left/right across the canvas to step through your roll (keeping your active recipe), roll physical 35mm canisters at the bottom with mechanical haptic detents, and press-and-hold the thumb-zone translucent **Compare** pill to check against the original.
- **Roll-by-Roll Batch Export**: Shot 50 photos on a weekend walk? Tap **Batch Export**, preview on a live random sample, create a dedicated album subfolder (e.g. `Kyoto_Portra400`), and archive the entire roll at full resolution in one go.

---

## Why It Looks Like Real Film — Not a Filter

Instead of tinting a finished image, **CCD-Film** models the actual physical journey of light from lens to film emulsion to darkroom paper:

- **Scene-Linear Optical Propagation**: Red-layer **halation**, neutral optical **bloom**, lens **vignette**, and chemical **push/pull (`-1` to `+3` stops)** are computed in scene-linear light *before* the film characteristic H&D curve. Streetlights and neon signs naturally bloom with warm amber-red halation instead of synthetic glow overlays.
- **Organic Silver-Halide Grain**: Clump size and intensity dynamically couple with each film stock's ISO and chemical push setting, preserving tactile analog texture across shadows, midtones, and highlights.
- **True Darkroom Print Papers**: Printing the same negative onto **Kodak Portra Endura**, **Fuji Deep Matte**, **Kodak Vision 2383**, or **Ilford Warmtone FB** produces unmistakably distinct black-point lift, highlight roll-off, and shadow color separation.

---

## Four Classic Genres: Real Engine Before & After

All comparisons below are rendered **100% directly by CCD-Film's C++17 optical engine** using free stock photography from [Pexels](https://www.pexels.com) — zero external post-processing:

<p align="center">
  <img src="docs/images/before_after_showcase.png" alt="Portrait, Street Night, Landscape, and Still Life Before & After" width="100%" />
</p>

- **Portrait (`Kodak Portra 400 × Portra Endura`)**: Softens clinical digital skin tones into warm, creamy editorial highlights with natural shadow latitude.
- **Street Night (`CineStill 800T × Vision 2383`)**: Deep tungsten teal shadows paired with authentic linear red halation glowing around neon signs and wet pavement reflections.
- **Landscape (`Fujifilm Velvia 100 × Fuji Crystal Archive`)**: Rich reversal-slide saturation and crisp alpine color separation across alpenglow peaks and glacial water.
- **Still Life (`Kodak Tri-X 400 × Ilford Warmtone FB`)**: Transforms everyday light into a gallery-grade warm-tone silver-gelatin baryta print with tactile grain.

---

## One Negative, Four Darkroom Print Papers

See how the exact same `Kodak Portra 400` portrait shifts in mood, black-point depth, and highlight warmth across four darkroom print papers:

<p align="center">
  <img src="docs/images/print_papers_comparison.png" alt="Darkroom Print Paper Comparison" width="100%" />
</p>

| Darkroom Print Paper | Character & Best Use |
| :--- | :--- |
| **Standard Scan** | Clean neutral negative scan baseline |
| **Kodak Portra Endura** | Warm creamy highlights & gentle skin-tone roll-off — ideal for portraits |
| **Kodak Supra Endura** | Crisp commercial contrast & vibrant color pop — great for sunny street |
| **Kodak Endura Metallic** | Cool pearlescent sheen & deep punchy blacks — architecture & night |
| **Fuji Crystal Archive** | Pure luminous whites with subtle cool cyan shadows — landscapes |
| **Fuji Deep Matte** | Velvety lifted blacks & soft low contrast — editorial mood |
| **Kodak Vision 2383** | Iconic Hollywood cinema print — teal shadows meet warm golden highlights |
| **Kodak Vision 2393** | High-contrast theatrical cinema print — dramatic tonal punch |
| **Fuji Eterna 3513DI** | Japanese cinema release print — soft shoulder roll-off & delicate cyan |
| **Ilford Warmtone FB** | Archival warm baryta fiber base — rich brown-black silver-gelatin B&W |

---

## 26 Built-In Film Stocks (+ Unlimited `.cube` 3D-LUTs)

<p align="center">
  <img src="docs/images/canisters_gallery.png" alt="CCD-Film 35mm Canister Gallery" width="100%" />
</p>

Every film stock carries intuitive scene tags (`#Portrait` `#Daylight` `#Night` `#Street` `#Landscape` `#B&W`) and supports quick `★` favoriting:

- **Color Negative (12)** — *Portraits, Daylight & Everyday Nostalgia*
  - `Kodak Portra 400 / 160 / 800 / Classic`: Legendary portrait latitude and forgiving warm skin rendering.
  - `Kodak Gold 200 / ColorPlus 200 / UltraMax 400`: Golden-hour nostalgia and punchy blue skies.
  - `Kodak Ektar 100`: Ultra-fine grain and vivid color saturation for sunlit landscapes.
  - `Fujifilm Pro 400H / Fuji C200 / Superia 400 / Classic Neg`: Airy Japanese pastel greens and gritty street-photography character.
- **Cinema & Editorial (6)** — *Nightlife, Neon & Storytelling*
  - `CineStill 800T / 400D`: Remjet-removed cinema stocks delivering unmistakable red halation around bright point lights.
  - `Kodak Vision3 500T / 250D`: Motion-picture negative latitude with cinematic teal shadows and creamy highlights.
  - `Fuji Classic Chrome / Agfa Vista 200`: Muted documentary journalism tones and classic rich red-orange punch.
- **Slide / Reversal (4)** — *Deep Transparency Color*
  - `Kodak Kodachrome 64` · `Fujifilm Provia 100F` · `Velvia 100` · `Velvia 50`.
- **Black & White Silver Halide (4)** — *With Physical Optical Color Filters*
  - `Kodak Tri-X 400` · `Ilford HP5 Plus` · `Fujifilm Acros 100` · `Kodak Double-X 5222`. Selecting any monochrome stock automatically reveals **B&W Optical Color Filters (Yellow / Orange / Red / Green)** to darken skies or brighten skin just like screwing glass filters onto a lens.
- **Custom `.cube` 3D-LUT Import**: Load any external `17³ / 33³ / 65³` `.cube` LUT directly from your device.

---

## Real Flatbed-Scanned Frames & Thoughtful Craft

- **Authentic Scanned Borders**: **Polaroid 600** (real diamond-embossed chemical pod texture), **Instax Mini**, **2×2 E-6 Cardboard Slide Mount**, **35mm Sprocket Rebate**, and **Gallery EXIF White Mat**.
- **Interactive In-Frame Composition & Clean Border Mode**: Drag and pinch-zoom your photo *inside* the frame aperture with 1:1 full-resolution export fidelity; toggle **Watermark Off** anytime for pure, blank archival paper borders.
- **Privacy & Ergonomics**: Double-tap any darkroom slider label to snap back to zero (with zero-point haptic detents), open newly exported prints in your system gallery with one tap, and control **EXIF stripping**, film recipe tags, RAW priority, quartz date stamps, and JPEG quality (`85%–100%`) in **Profile**.

---

## Build from Source

Prerequisites: **JDK 21** · **Android SDK (API 35)** · **NDK 28.x** · **CMake 3.22.1+** · **Gradle 8.9**

```bash
# macOS / Linux
./gradlew assembleDebug

# Windows (PowerShell 7)
.\gradlew.bat assembleDebug
```
Output APK: `app/build/outputs/apk/debug/app-debug.apk`

---

## License & Attributions

Released under **`GPL-3.0-or-later`**. See [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md) for upstream attributions including **LibRaw** (`LGPL-2.1` / `CDDL-1.0`), **SpektraFilm** (`CC BY-SA 4.0`), **M-Film** (`GPL-2.0`), and **libaums** (`Apache-2.0`). Showcase photographs courtesy of [Pexels](https://www.pexels.com).
