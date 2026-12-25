# Third-Party Notices & Attributions

CCD-Film (CCD Darkroom) builds upon the following open-source libraries, models, and public-domain assets.
Note on distribution: combined builds include GPL-2.0 (`M-Film` reference tables/formats), LGPL-2.1/CDDL-1.0 (`LibRaw`), CC BY-SA 4.0 (`SpektraFilm`), and optional external `FFmpeg` (which may carry GPLv2+ `libx264`). Review license obligations before redistributing modified binaries.

1. **LibRaw (0.22.3)**
   - Upstream: https://github.com/LibRaw/LibRaw
   - License: LGPL-2.1 / CDDL-1.0
   - Usage: Native C++ RAW image decoding and embedded thumbnail extraction (Android & Windows).

2. **libaums (`me.jahnen.libaums:core`)**
   - Upstream: https://github.com/magnusja/libaums
   - License: Apache-2.0
   - Usage: Root-free Android USB Mass Storage (FAT32 / SCSI) fallback access, including patched `ScsiBlockDevice.kt` (Issue #410 `newLimit > capacity`).

3. **M-Film**
   - Upstream: https://github.com/HNGSeries/mfilm-canon-film-simulation
   - License: GPL-2.0
   - Usage: Cineon 33^3 LUT format, classic film color tables (`LOOK00.LUT`..`LOOK07.LUT`), physical halation/vignette/grain pipeline inspiration.

4. **SpektraFilm Color Tables (`assets/luts/spektra/*.tab`)**
   - Upstream: https://github.com/andreavolpato/spektrafilm
   - License: CC BY-SA 4.0 (full text bundled in `app/src/main/assets/luts/spektra/SPEKTRAFILM_LICENSE.txt`)
   - Usage: 9 physically modeled spectral film tables (Portra 160/400/800, Gold 200, Ektar 100, Pro 400H, Kodachrome 64, Provia 100F, Velvia 100).

5. **AndroidX / Jetpack Compose / ExifInterface / DocumentFile / DataStore / Media3 (`transformer`, `effect`, `common` 1.4.1)**
   - License: Apache-2.0

6. **MediaPipe Face Landmarker** — [Google AI Edge](https://github.com/google-ai-edge/mediapipe), Android Tasks Vision 0.10.21 & Python Tasks 0.10.33.
   - License: Apache-2.0
   - Model: [Float16 model bundle, revision 1](https://storage.googleapis.com/mediapipe-models/face_landmarker/face_landmarker/float16/1/face_landmarker.task), SHA-256 `64184e229b263107bc2b804c6625db1341ff2bb731874b0bcc2fe6544e0bc9ff`.

7. **OpenCV Zoo YuNet Face Detection (`face_detection_yunet_2023mar.onnx`)**
   - Upstream: https://github.com/opencv/opencv_zoo/tree/main/models/face_detection_yunet
   - License: MIT
   - Usage: Offline multi-face detection supporting up to 16 faces per frame.

8. **OpenCV**
   - Android: `org.opencv:opencv:4.12.0`
   - Desktop: `org.openpnp:opencv:4.9.0-0`
   - License: Apache-2.0
   - Usage: CIELAB chroma denoising, bilateral skin smoothing, clarity, sharpening, focus/exposure metrics, and perceptual hashes.

9. **AI Darkroom Agent & Networking Stack (Android & Desktop)**
   - `com.aallam.openai:openai-client:4.0.1` — MIT (https://github.com/aallam/openai-kotlin)
   - `io.ktor:ktor-client-okhttp:3.0.2` & OkHttp `4.12.0` — Apache-2.0
   - `org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3` & `kotlinx-coroutines` — Apache-2.0
   - `com.mikepenz:multiplatform-markdown-renderer-m3:0.29.0` — Apache-2.0
   - `org.slf4j:slf4j-nop:2.0.16` — MIT

10. **Serialization, Metadata, Imaging & QR (Android & Desktop)**
    - `com.google.code.gson:gson:2.10.1` — Apache-2.0
    - `com.drewnoakes:metadata-extractor:2.19.0` & `xmpcore:6.1.11` — Apache-2.0 / BSD-3-Clause
    - `io.coil-kt.coil3:coil-compose:3.1.0` — Apache-2.0
    - `com.google.zxing:core:3.5.3` — Apache-2.0 (recipe card QR codes)
    - TwelveMonkeys ImageIO `3.15.3` (Desktop) — BSD-3-Clause
    - Apache Commons Imaging `1.0.0-alpha6` (Desktop) — Apache-2.0
    - `io.modelcontextprotocol:kotlin-sdk:0.4.0` (Desktop) — MIT
    - `pillow-heif` / Pillow (Desktop Python bridge) — BSD-3-Clause / HPND

11. **FFmpeg / ffprobe (Desktop Video External Tool)**
    - Upstream: https://ffmpeg.org
    - License: LGPL-2.1+ or GPL-2.0+ depending on build configuration (desktop invokes an external `ffmpeg` binary, which may include `libx264` under GPL-2.0+). Not statically linked into JVM bytecode.

12. **Independent JPEG Group, release 10**
    - Usage: JPEG-compressed image data inside RAW files on Android (`app/src/main/cpp/third_party/jpeg-10/`).
    - Source: https://www.ijg.org/files/jpegsrc.v10.tar.gz

13. **`aras-p/smol-cube`**
    - Upstream: https://github.com/aras-p/smol-cube
    - License: MIT / Unlicense (`app/src/main/cpp/third_party/smol-cube/LICENSE`)
    - Usage: In-memory `.cube` 3D-LUT parser (modified to add `smcube_load_from_memory_resolve_cube`).

14. **Design References & Public-Domain Assets**
    - [GPUPixel contour warp](https://github.com/pixpark/gpupixel) (Apache-2.0) informed the localized jaw adjustment design (note: `app/src/main/cpp/third_party/gpupixel/` is reference material and not compiled into the current CMake/MSVC targets).
    - [OpenPS adjustment controls](https://github.com/AkatsukiRika/OpenPS) informed the edit panel layout.
    - Albumen portrait mount: Cundall, Downes & Co., *Wilkie Collins*, 1864 (Boston Public Library, public domain, [source](https://commons.wikimedia.org/wiki/File:Wilkie_Collins_by_Cundall,_Downes_%26_Co_-_Original.tif)).
    - Test fixture: *Lisa Weber*, Jeremiah Gurney (Boston Public Library, public domain, [source](https://commons.wikimedia.org/wiki/File:Lisa_Weber_(BPL_Hale_Coll).jpg)).

15. **Windows Runtime**
    - Compose Multiplatform & Skiko (JetBrains, Apache-2.0), OpenJDK (GPL-2.0 with Classpath Exception).
