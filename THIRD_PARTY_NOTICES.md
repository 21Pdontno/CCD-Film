# Third-Party Notices & Attributions

CCD Darkroom builds upon the work of several open-source photography and Android projects:

1. **LibRaw (0.22.3)**
   - Upstream: https://github.com/LibRaw/LibRaw
   - License: LGPL-2.1 / CDDL-1.0
   - Usage: Native C++ RAW image decoding and embedded thumbnail extraction.

2. **libaums (`me.jahnen.libaums:core`)**
   - Upstream: https://github.com/magnusja/libaums
   - License: Apache-2.0
   - Usage: Root-free Android USB Mass Storage (FAT32 / SCSI) fallback access.

3. **M-Film**
   - Upstream: https://github.com/HNGSeries/mfilm-canon-film-simulation
   - License: GPL-2.0
   - Usage: Cineon 33^3 LUT format, classic film color tables (`LOOK00.LUT`..`LOOK07.LUT`), physical halation/vignette/grain pipeline inspiration, and darkroom design language.

4. **SpektraFilm Color Tables (`assets/luts/spektra/*.tab`)**
   - Upstream: https://github.com/andreavolpato/spektrafilm
   - License: CC BY-SA 4.0 (full license text bundled in `app/src/main/assets/luts/spektra/SPEKTRAFILM_LICENSE.txt`)
   - Usage: 9 physically modeled spectral film tables (Portra 160/400/800, Gold 200, Ektar 100, Pro 400H, Kodachrome 64, Provia 100F, Velvia 100).

5. **AndroidX / Jetpack Compose / ExifInterface / DocumentFile**
   - License: Apache-2.0

6. **MediaPipe Face Landmarker** — [Google AI Edge](https://github.com/google-ai-edge/mediapipe), Android Tasks Vision 0.10.21. Offline face landmarks guide the cheek warp and localized smoothing. [Float16 model bundle, revision 1](https://storage.googleapis.com/mediapipe-models/face_landmarker/face_landmarker/float16/1/face_landmarker.task), SHA-256 `64184e229b263107bc2b804c6625db1341ff2bb731874b0bcc2fe6544e0bc9ff`.

7. **Albumen portrait mount** — Cundall, Downes & Co., *Wilkie Collins*, 1864. Boston Public Library, [original public-domain scan and rights information](https://commons.wikimedia.org/wiki/File:Wilkie_Collins_by_Cundall,_Downes_%26_Co_-_Original.tif). The portrait window has been removed and the mount resized.

8. **Design references** — [GPUPixel contour warp](https://github.com/pixpark/gpupixel/blob/main/src/filter/face_reshape_filter.cc) informed the localized jaw adjustment. [OpenPS adjustment controls](https://github.com/AkatsukiRika/OpenPS/blob/main/OpenPS/app/src/main/java/com/akatsukirika/openps/repo/AdjustFunctionRepo.kt) informed the edit panel. CCD-Film implements its own processing and UI for these controls.

Test fixture: *Lisa Weber*, Jeremiah Gurney, Boston Public Library, Philip Hale Photograph Collection. The public-domain scan was resized for the Android instrumentation test. [Source and rights](https://commons.wikimedia.org/wiki/File:Lisa_Weber_(BPL_Hale_Coll).jpg).

9. **Independent JPEG Group, release 10**. This software is based in part on the work of the Independent JPEG Group. Android uses IJG for JPEG-compressed image data inside RAW files. [Source and license in README](https://www.ijg.org/files/jpegsrc.v10.tar.gz).

10. **Windows x64** uses Compose Multiplatform and Skiko (JetBrains), Kotlin and kotlinx.coroutines, Gson, metadata-extractor, OpenJDK, LibRaw 0.22.3, OpenCV (`org.openpnp:opencv:4.9.0-0`), Model Context Protocol Kotlin SDK (`io.modelcontextprotocol:kotlin-sdk:0.4.0`), TwelveMonkeys ImageIO (`3.15.3`), Apache Commons Imaging (`1.0.0-alpha6`), Jetpack DataStore (`1.1.4`), Coil 3 (`3.1.0`), and the MediaPipe Tasks 0.10.33 Python Vision API with the model listed above.
11. **Additional vendored open-source modules**:
    - **`aras-p/smol-cube`** (MIT / Unlicense) — `.cube` 3D-LUT parser (`app/src/main/cpp/third_party/smol-cube/`).
    - **`pixpark/gpupixel`** (Apache-2.0) — `curveWarp` face contour reshaping algorithm (`app/src/main/cpp/third_party/gpupixel/`).
    - **`magnusja/libaums`** (Apache-2.0) — patched `ScsiBlockDevice.kt` resolving upstream Issue #410 (`newLimit > capacity`).
    - **OpenCV** (Apache-2.0) — Android `org.opencv:opencv:4.12.0` & Desktop `org.openpnp:opencv:4.9.0-0` for chroma denoising, bilateral skin smoothing, clarity, sharpening, focus/exposure metrics, and perceptual hashes.
    - **ZXing Core** (Apache-2.0) — `com.google.zxing:core:3.5.3` for standards-compliant QR codes on shareable recipe cards.
