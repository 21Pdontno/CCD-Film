<p align="center"><img src="docs/images/darkroom-cover.jpg" width="100%" alt="A silver compact camera beside flower prints and a phone displaying the same photograph"></p>

<h1 align="center">CCD-Film</h1>

<p align="center"><strong>A pocket darkroom for your camera’s RAW files and JPEGs.</strong><br>
<sub>Android 8.0+ &nbsp; · &nbsp; Offline processing &nbsp; · &nbsp; 1.0.0-alpha</sub></p>

<p align="center"><strong>English</strong> · <a href="README_CN.md">简体中文</a> &nbsp; | &nbsp; <a href="#gallery">Sample gallery</a> · <a href="#workflow">Quick start</a> · <a href="#build">Build</a></p>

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
