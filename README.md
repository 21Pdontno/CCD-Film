<h1 align="center"><img src="docs/images/ccd-film-centered-ee320715.jpg" width="100%" alt="CCD-Film"></h1>

<p align="center"><strong>A pocket darkroom for your camera’s RAW files and JPEGs.</strong><br>
<sub>Android 8.0+ &nbsp; · &nbsp; Offline processing &nbsp; · &nbsp; 1.0.0-alpha</sub></p>

<p align="center"><strong>English</strong> · <a href="README_CN.md">简体中文</a> &nbsp; | &nbsp; <a href="#gallery">Sample gallery</a> · <a href="#workflow">Quick start</a> · <a href="#build">Build</a></p>

## A darkroom for the ride home

CCD-Film is an Android photo editor for people who shoot with a digital camera. Plug the card into your phone after a walk, pick a frame and try a film stock before the pictures leave your hands. Development runs locally and saves a new JPEG to your gallery. You can start from a camera RAW file or give an existing JPEG the same film, paper and framing treatment.

The **Camera** tab handles browsing and development. Open **Frames** to mount a photo and position it inside the border. **Profile** holds your favourite stocks and papers, custom LUT import and export preferences.

<a name="gallery"></a>

## Sample gallery

Choose from 26 film looks. Compare skin tones and highlights in the portrait, then look at the glow around the signs in the night scene.

![Before and after developing a portrait, night scene, park and still life](docs/images/before_after_showcase.png)

<p align="center"><sub>Before and after · Portrait / Night café / Afternoon park / Monochrome still life</sub></p>

<a name="workflow"></a>

## Develop your first photo

1. Open the camera tab, connect a reader and grant access, or import a photo through the system picker. Direct camera access depends on the camera’s USB mode and the phone.
2. Select a photo and turn the film dial. Hold the comparison control to see the original while adjusting exposure, grain or halation.
3. Start with the standard scan, then switch print profiles to compare skin tones, shadows and highlights. Add a frame and adjust the crop if desired.
4. Export a JPEG or export a batch. The profile tab contains the JPEG quality, EXIF and film tag settings.

![App interface and film selection](docs/images/hero_showcase.png)

## Choose a stock and paper

Try Portra 400 for portraits, CineStill 800T for night scenes or Tri-X 400 for monochrome street photography. Import a 3D `.cube` LUT with 2–65 samples per axis to use your own grade.

![Print profile comparison using the same photo and stock](docs/images/print_papers_comparison.png)

Compare the standard scan with nine print profiles. Keep the stock and exposure fixed to see how the paper changes contrast.

<details>
<summary>View the film canisters</summary>

![Built-in film canisters](docs/images/canisters_gallery.png)

</details>

Long-press a photo to select multiple originals. The delete action asks for confirmation with both photo and file counts. Paired RAW and JPEG files are removed together. Matching video files are retained. Refresh the current source after shooting. Read-only mounts can refuse deletion.

### Import from a phone, card or camera

| Source | How to open it |
| --- | --- |
| A photo already on your phone | Open a RAW file or JPEG through the system file picker. |
| SD card in a USB reader | Grant USB access in Camera. Direct reading supports compatible FAT32 devices. If Android mounts the card itself, select its `DCIM` folder in the system picker. |
| Camera connected by cable | The app can browse photos over PTP/MTP. Availability depends on the camera’s USB mode, phone and cable. A card reader is another option. |

If you shoot RAW+JPEG pairs, enable the RAW preference in Profile. The editor uses a smaller preview while you compare looks and returns to the source file for full-resolution development on export.

### Work with light, grain and paper

Pick a stock for the base colour, then adjust exposure, warmth and tint. For a night scene, compare halation at the edges of signs and use bloom to soften bright areas. Grain amount and size have separate controls. With a monochrome stock, try a yellow, orange, red or green filter to change how colours separate into greys.

| Starting image | Stock and print profile to try | What to compare |
| --- | --- | --- |
| Window-light portrait | Portra 400 → Standard, then Portra Endura | Keep exposure fixed and compare skin tones and highlights. |
| Street after dark | CineStill 800T → Vision 2383 | Watch the glow around signs and the separation in the shadows. |
| Monochrome still life | Tri-X 400 → Ilford Warmtone FB | Follow the tones from paper white to shadow and check grain in the midtones. |

## Single-photo adjustments

Open **调节 (Adjust)** in the editor. Portrait retouching, basic adjustments and cropping work on the linear source before film development and grain. Dates and frames are composited afterwards. Single-photo and recipe exports follow the same order. Crop to the original aspect ratio, 1:1, 4:5, 3:2 or 16:9, drag to recompose, and pinch to zoom. With a frame selected the same gestures move the photo inside its aperture. Light and colour controls cover exposure, brightness, brilliance, contrast, saturation, vibrance, highlights, shadows, warmth and tint. Sharpening is under Details.

Portrait controls detect one face on device for subtle smoothing and jaw slimming. A separate local waist adjustment has a manually positioned centre. All three effects start at zero. Check nearby lines and fabric patterns when increasing the strength. The frame picker also includes a portrait mount extracted from a nineteenth-century albumen print scan.

## Frame and export

**Finish a single print.** Open Frames to try a gallery border with EXIF, an instant-photo mount, Polaroid 600, a sprocket-edged 35mm strip or a slide mount. Drag and pinch to position the subject, then choose whether to include lettering or a date stamp.

**Give a shoot a consistent look.** Select photos in the camera browser or export the whole set. Preview a sample and choose one stock, print profile, frame and date-stamp setting for the batch. Manual mode uses the default development adjustments. To reuse a complete edit, save a named recipe from the single-photo editor and select it in the batch sheet, where you can also rename it. Crop and frame offsets carry over. The app detects a new face per photo and reuses the manual waist position. The app reports how many images were saved. On Android 10 and later, you can name a subfolder under `Pictures/CCD-Film`.

**Choose what travels with the picture.** JPEG quality ranges from 75 to 100. Preserving EXIF can copy GPS coordinates when the source contains them. To share a photo without its shooting location, turn off EXIF preservation before exporting. Writing the film name is a separate setting.

<a name="build"></a>

## Build from source

Install JDK 21, Gradle 8.9, Android SDK 35, NDK 28.2.13676358 and CMake 3.22.1. Run the following from the repository root on a fresh checkout. Skip the first command if the matching LibRaw source is already in place.

```sh
git clone --depth 1 --branch 0.21.3 https://github.com/LibRaw/LibRaw.git app/src/main/cpp/third_party/LibRaw
gradle assembleDebug
```

APK path `app/build/outputs/apk/debug/app-debug.apk`.

[Build workflow](.github/workflows/android-build.yml) · [Film engine](app/src/main/cpp/film_engine.cpp) · [Preset catalogue](app/src/main/java/com/lx3/mfilm/model/FilmModels.kt)

The project declares GPL-3.0-or-later. For bundled colour tables and library licences, see [Third-party notices](THIRD_PARTY_NOTICES.md).
