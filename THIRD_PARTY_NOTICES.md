# Third-Party Notices & Attributions

CCD Darkroom builds upon the work of several open-source photography and Android projects:

1. **LibRaw (0.21.3)**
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
