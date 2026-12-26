#include <array>
#include <cstdio>
#include "film_engine.h"
#include "thread_pool.h"
#include "third_party/smol-cube/smol_cube.h"

#include <algorithm>
#include <cmath>
#include <cstring>
#include <sstream>

#include "libraw/libraw.h"
#ifndef CMS_NO_REGISTER_KEYWORD
#define CMS_NO_REGISTER_KEYWORD
#endif
#include "lcms2.h"
#ifdef _WIN32
#ifndef WIN32_LEAN_AND_MEAN
#define WIN32_LEAN_AND_MEAN
#endif
#include <windows.h>
#endif

namespace lx3 {

namespace {

constexpr float PI_F = 3.14159265358979323846f;
constexpr float CIN_BLACK = 0.0108f;

// 43 built-in physical film + CCD specs:
// 0..8   : SpektraFilm spectral profiles (.tab)
// 9..14  : M-Film native classic profiles (LOOK*.LUT)
// 15..31 : Analytically baked film profiles (Classic Chrome, Vision3, Classic Neg, C200, Lomo, Polaroid, etc.)
// 32..42 : Physical Digital CCD Sensor + ISP simulations (11 iconic cameras including Leica M9 & Panasonic LX3)
const FilmLookSpec kLookSpecs[BUILTIN_FILM_COUNT] = {
    // 0: Kodak Portra 400 (SpektraFilm)
    {"sf_portra400", false, 0.20f, 0.36f, 0.96f, {1.0f, 0.28f, 0.06f}, 0.014f, 0.95f, false},
    // 1: Kodak Portra 160 (SpektraFilm)
    {"sf_portra160", false, 0.20f, 0.26f, 0.97f, {1.0f, 0.30f, 0.07f}, 0.009f, 0.80f, false},
    // 2: Kodak Portra 800 (SpektraFilm)
    {"sf_portra800", false, 0.25f, 0.44f, 0.94f, {1.0f, 0.26f, 0.05f}, 0.022f, 1.25f, false},
    // 3: Kodak Gold 200 (SpektraFilm)
    {"sf_gold200",   false, 0.15f, 0.32f, 0.95f, {1.0f, 0.30f, 0.06f}, 0.016f, 1.05f, false},
    // 4: Kodak Ektar 100 (SpektraFilm)
    {"sf_ektar100",  false, 0.05f, 0.22f, 0.96f, {1.0f, 0.28f, 0.06f}, 0.009f, 0.78f, false},
    // 5: Fujifilm Pro 400H (SpektraFilm)
    {"sf_pro400h",   false, 0.22f, 0.32f, 0.95f, {1.0f, 0.46f, 0.24f}, 0.015f, 1.00f, false},
    // 6: Kodak Kodachrome 64 (SpektraFilm Slide)
    {"sf_kodachrome64", true, -0.10f, 0.14f, 0.94f, {1.0f, 0.32f, 0.08f}, 0.011f, 0.85f, false},
    // 7: Fujifilm Provia 100F (SpektraFilm Slide)
    {"sf_provia100f", true, -0.15f, 0.12f, 0.95f, {1.0f, 0.35f, 0.12f}, 0.008f, 0.75f, false},
    // 8: Fujifilm Velvia 100 (SpektraFilm Slide)
    {"sf_velvia100",  true, -0.20f, 0.12f, 0.93f, {1.0f, 0.28f, 0.06f}, 0.008f, 0.75f, false},
    // 9: CineStill 800T (M-Film LOOK01)
    {"cinestill800t", false, 0.00f, 0.72f, 0.90f, {1.0f, 0.20f, 0.03f}, 0.025f, 1.35f, false},
    // 10: Fujifilm Superia 400 (M-Film LOOK04)
    {"superia400",    false, 0.10f, 0.38f, 0.92f, {1.0f, 0.56f, 0.42f}, 0.019f, 1.15f, false},
    // 11: Kodak Portra 400 Overexposed (+1.5 stop creamy portrait)
    {"portra_classic", false, 0.65f, 0.44f, 0.94f, {1.0f, 0.30f, 0.08f}, 0.012f, 0.90f, false},
    // 12: Fujifilm Velvia 50 (M-Film LOOK05)
    {"velvia50",      true, -0.30f, 0.10f, 0.93f, {1.0f, 0.28f, 0.06f}, 0.007f, 0.70f, false},
    // 13: Kodak Tri-X 400 B&W (M-Film LOOK07)
    {"trix400",       false, 0.00f, 0.16f, 0.93f, {1.0f, 0.28f, 0.06f}, 0.034f, 1.30f, true},
    // 14: Ilford HP5 Plus 400 B&W (M-Film LOOK06)
    {"hp5",           false, 0.20f, 0.15f, 0.93f, {1.0f, 0.28f, 0.06f}, 0.026f, 1.25f, true},
    // 15: Fuji Classic Chrome
    {"classic_chrome", false, 0.05f, 0.22f, 0.95f, {1.0f, 0.34f, 0.10f}, 0.012f, 0.90f, false},
    // 16: Kodak Vision3 500T Cinema
    {"vision3_500t",  false, 0.05f, 0.55f, 0.91f, {1.0f, 0.24f, 0.05f}, 0.020f, 1.15f, false},
    // 17: Fuji Classic Neg (NC)
    {"classic_neg",   false, 0.05f, 0.28f, 0.94f, {1.0f, 0.36f, 0.14f}, 0.015f, 1.00f, false},
    // 18: Fujicolor C200
    {"fuji_c200",     false, 0.15f, 0.30f, 0.95f, {1.0f, 0.50f, 0.34f}, 0.014f, 0.95f, false},
    // 19: Kodak ColorPlus 200
    {"colorplus200",  false, 0.22f, 0.34f, 0.96f, {1.0f, 0.34f, 0.08f}, 0.018f, 1.10f, false},
    // 20: Kodak UltraMax 400
    {"ultramax400",   false, 0.12f, 0.36f, 0.95f, {1.0f, 0.30f, 0.06f}, 0.021f, 1.20f, false},
    // 21: CineStill 400D (Daylight Cinema)
    {"cinestill400d", false, 0.15f, 0.56f, 0.92f, {1.0f, 0.24f, 0.05f}, 0.018f, 1.15f, false},
    // 22: Kodak Vision3 250D (Daylight Cinema)
    {"vision3_250d",  false, 0.18f, 0.42f, 0.94f, {1.0f, 0.28f, 0.06f}, 0.015f, 1.00f, false},
    // 23: Agfa Vista 200
    {"agfa_vista200", false, 0.10f, 0.30f, 0.95f, {1.0f, 0.24f, 0.06f}, 0.017f, 1.05f, false},
    // 24: Fujifilm Acros 100 (Fine-grain B&W)
    {"acros100",      false, 0.05f, 0.10f, 0.95f, {1.0f, 0.28f, 0.06f}, 0.011f, 0.72f, true},
    // 25: Kodak Double-X 5222 (Cinema B&W)
    {"doublex5222",   false, 0.00f, 0.24f, 0.92f, {1.0f, 0.28f, 0.06f}, 0.032f, 1.30f, true},
    // 26: Lomography Color Negative 800 (Rich cyan-blue night & punchy street)
    {"lomo800",       false, 0.12f, 0.46f, 0.91f, {1.0f, 0.25f, 0.05f}, 0.028f, 1.35f, false},
    // 27: Kodak Ektachrome E100 (Crisp modern cool-blue slide)
    {"ektachrome_e100", true, -0.12f, 0.12f, 0.95f, {1.0f, 0.34f, 0.14f}, 0.008f, 0.74f, false},
    // 28: Fuji Natura 1600 (Japanese indoor low-light creamy pastel portrait)
    {"natura1600",    false, 0.32f, 0.36f, 0.93f, {1.0f, 0.44f, 0.24f}, 0.026f, 1.30f, false},
    // 29: Ilford Delta 3200 (Ultra-high-ISO gritty documentary B&W)
    {"delta3200",     false, 0.15f, 0.18f, 0.92f, {1.0f, 0.28f, 0.06f}, 0.048f, 1.55f, true},
    // 30: Polaroid SX-70 (Nostalgic faded teal-amber instant film)
    {"polaroid_sx70", false, 0.24f, 0.30f, 0.94f, {1.0f, 0.42f, 0.20f}, 0.019f, 1.15f, false},
    // 31: LomoChrome Purple (Creative green-to-violet-magenta shift)
    {"lomochrome_purple", false, 0.10f, 0.26f, 0.94f, {0.95f, 0.25f, 0.75f}, 0.020f, 1.15f, false},

    // --- 32..41: Physical Digital CCD Sensor + ISP Simulations (10 iconic cameras) ---
    // 32: Canon IXUS 70 / 80 IS (DIGIC III — warm rosy skin, creamy flash bloom, Y2K darling)
    {"ccd_canon_ixus",    false,  0.18f, 0.34f, 0.86f, {1.00f, 0.94f, 0.88f}, 0.015f, 0.85f, false, true, 0.94f, 0.025f, 1.15f, 0.22f},
    // 33: Canon PowerShot G9 / G10 (1/1.7" large CCD, DIGIC IV — dense rich tones & punchy reds)
    {"ccd_canon_g9",      false,  0.08f, 0.22f, 0.92f, {1.00f, 0.96f, 0.92f}, 0.012f, 0.80f, false, true, 1.04f, 0.015f, 0.85f, 0.28f},
    // 34: Sony Cyber-shot T70 / W80 (Super HAD CCD + Zeiss — cool crisp cyan-blue, deep shadows)
    {"ccd_sony_cybershot",false,  0.02f, 0.28f, 0.88f, {0.88f, 0.95f, 1.00f}, 0.014f, 0.78f, false, true, 0.92f, 0.038f, 0.95f, 0.32f},
    // 35: Fujifilm FinePix F30 / F31fd (1/1.7" Super CCD HR — wide latitude, clean oil-rich low-light)
    {"ccd_fuji_f30",      false,  0.14f, 0.20f, 0.96f, {0.96f, 1.00f, 0.98f}, 0.010f, 0.82f, false, true, 1.12f, 0.010f, 0.55f, 0.18f},
    // 36: Panasonic LUMIX DMC-LX3 (1/1.63" CCD + Leica Summicron — rich contrast, subtle cyan shadows)
    {"ccd_panasonic_lx3", false,  0.06f, 0.24f, 0.93f, {0.95f, 0.98f, 1.00f}, 0.016f, 0.88f, false, true, 1.02f, 0.018f, 1.10f, 0.30f},
    // 37: Ricoh GR Digital (GRD I/II — gritty street high-contrast digital grain, industrial cool tone)
    {"ccd_ricoh_grd",     false, -0.04f, 0.18f, 0.92f, {0.96f, 0.97f, 1.00f}, 0.028f, 1.05f, false, true, 0.96f, 0.020f, 0.70f, 0.38f},
    // 38: Kodak EasyShare V570 / Z710 (Kodak TruColor CCD — saturated warm golden-orange punch)
    {"ccd_kodak_easyshare",false, 0.12f, 0.30f, 0.87f, {1.00f, 0.92f, 0.82f}, 0.018f, 0.92f, false, true, 0.90f, 0.032f, 1.25f, 0.24f},
    // 39: Nikon COOLPIX S500 / 5000 (Earthy natural greens/browns, vintage fluorescent AWB charm)
    {"ccd_nikon_coolpix", false,  0.05f, 0.24f, 0.90f, {0.98f, 1.00f, 0.92f}, 0.016f, 0.86f, false, true, 0.95f, 0.022f, 1.05f, 0.26f},
    // 40: Olympus u700 / C-5050 (TruePic — legendary vivid "Olympus Blue" & crisp saturation)
    {"ccd_olympus_mju",   false,  0.04f, 0.26f, 0.89f, {0.86f, 0.94f, 1.00f}, 0.015f, 0.84f, false, true, 0.94f, 0.028f, 1.00f, 0.28f},
    // 41: Casio EXILIM EX-Z750 (Bright cool-pink luminous skin, soft Y2K highlight glow)
    {"ccd_casio_exilim",  false,  0.26f, 0.40f, 0.84f, {1.00f, 0.94f, 0.98f}, 0.013f, 0.82f, false, true, 0.88f, 0.030f, 0.90f, 0.18f},
    // 42: Leica M9 (Kodak KAF-18500 Full-Frame CCD — deep German micro-contrast, rich crimson/cobalt, clean latitude)
    {"ccd_leica_m9",      false, -0.02f, 0.14f, 0.98f, {1.00f, 0.94f, 0.90f}, 0.011f, 0.78f, false, true, 1.18f, 0.008f, 0.55f, 0.34f},
};

const FilmLookSpec kCustomCubeSpec = {
    "custom_cube", false, 0.0f, 0.28f, 0.94f, {1.0f, 0.28f, 0.06f}, 0.015f, 1.0f, false
};

inline int clampInt(int v, int lo, int hi) {
    return v < lo ? lo : (v > hi ? hi : v);
}

inline float clampFloat(float v, float lo, float hi) {
    if (!std::isfinite(v)) return lo;
    return v < lo ? lo : (v > hi ? hi : v);
}

inline int cineonEncode(float lin) {
    float x = (lin > 0.f ? lin : 0.f) * (1.f - CIN_BLACK) + CIN_BLACK;
    float v = (685.f + 300.f * std::log10(x)) / 1023.f;
    if (v < 0.f) return 0;
    if (v > 1.f) return 65535;
    return static_cast<int>(v * 65535.f + 0.5f);
}

inline float cineonDecode(float v) {
    float x = std::pow(10.f, (v * 1023.f - 685.f) / 300.f);
    return (x - CIN_BLACK) / (1.f - CIN_BLACK);
}

inline int cinPos(const uint16_t* cin, int lin) {
    if (lin < 0) lin = 0;
    if (lin < 4096) return cin[lin];
    if (lin > 65535) return cin[4096 + 3840];
    return cin[4096 + ((lin - 4096) >> 4)];
}

inline void lutApplyCineon33(const uint8_t* lut, int pr, int pg, int pb, uint8_t out[3]) {
    const int fr = pr & 255;
    const int fg = pg & 255;
    const int fb = pb & 255;
    const int ir = pr >> 8;
    const int ig = pg >> 8;
    const int ib = pb >> 8;

    const uint8_t* p = lut + (((ib * CINEON_GRID + ig) * CINEON_GRID + ir) * 3);
    constexpr int R = 3;
    constexpr int G = 3 * CINEON_GRID;
    constexpr int B = 3 * CINEON_GRID * CINEON_GRID;
    constexpr int O3 = R + G + B;

    int o1, o2, w0, w1, w2, w3;
    if (fr >= fg) {
        if (fg >= fb)      { o1 = R; o2 = R + G; w0 = 256 - fr; w1 = fr - fg; w2 = fg - fb; w3 = fb; }
        else if (fr >= fb) { o1 = R; o2 = R + B; w0 = 256 - fr; w1 = fr - fb; w2 = fb - fg; w3 = fg; }
        else               { o1 = B; o2 = R + B; w0 = 256 - fb; w1 = fb - fr; w2 = fr - fg; w3 = fg; }
    } else {
        if (fb >= fg)      { o1 = B; o2 = G + B; w0 = 256 - fb; w1 = fb - fg; w2 = fg - fr; w3 = fr; }
        else if (fb >= fr) { o1 = G; o2 = G + B; w0 = 256 - fg; w1 = fg - fb; w2 = fb - fr; w3 = fr; }
        else               { o1 = G; o2 = R + G; w0 = 256 - fg; w1 = fg - fr; w2 = fr - fb; w3 = fb; }
    }

    for (int c = 0; c < 3; ++c, ++p) {
        out[c] = static_cast<uint8_t>((w0 * p[0] + w1 * p[o1] + w2 * p[o2] + w3 * p[O3] + 128) >> 8);
    }
}

inline float sampleShaper1d(const std::vector<float>& shaper, int n, int ch, float v) {
    float idx = clampFloat(v, 0.f, 1.f) * static_cast<float>(n - 1);
    int i0 = std::min(static_cast<int>(idx), n - 2);
    float f = idx - static_cast<float>(i0);
    float a = shaper[static_cast<size_t>(i0) * 3 + ch];
    float b = shaper[static_cast<size_t>(i0 + 1) * 3 + ch];
    return a + (b - a) * f;
}

inline void lutApplyCubeFloat(const CustomCubeLut& cube, float r, float g, float b, uint8_t out[3]) {
    const int N = cube.size;
    float nr = (r - cube.domainMin[0]) / std::max(1e-6f, cube.domainMax[0] - cube.domainMin[0]);
    float ng = (g - cube.domainMin[1]) / std::max(1e-6f, cube.domainMax[1] - cube.domainMin[1]);
    float nb = (b - cube.domainMin[2]) / std::max(1e-6f, cube.domainMax[2] - cube.domainMin[2]);

    if (cube.shaperSize >= 2 && cube.shaper1d.size() >= static_cast<size_t>(cube.shaperSize) * 3u) {
        nr = sampleShaper1d(cube.shaper1d, cube.shaperSize, 0, nr);
        ng = sampleShaper1d(cube.shaper1d, cube.shaperSize, 1, ng);
        nb = sampleShaper1d(cube.shaper1d, cube.shaperSize, 2, nb);
    }

    nr = clampFloat(nr, 0.f, 1.f) * static_cast<float>(N - 1);
    ng = clampFloat(ng, 0.f, 1.f) * static_cast<float>(N - 1);
    nb = clampFloat(nb, 0.f, 1.f) * static_cast<float>(N - 1);

    int ir = std::min(static_cast<int>(nr), N - 2);
    int ig = std::min(static_cast<int>(ng), N - 2);
    int ib = std::min(static_cast<int>(nb), N - 2);

    float fr = nr - static_cast<float>(ir);
    float fg = ng - static_cast<float>(ig);
    float fb = nb - static_cast<float>(ib);

    const float* p = cube.data.data() + (((ib * N + ig) * N + ir) * 3);
    const int R = 3;
    const int G = 3 * N;
    const int B = 3 * N * N;
    const int O3 = R + G + B;

    int o1, o2;
    float w0, w1, w2, w3;
    if (fr >= fg) {
        if (fg >= fb)      { o1 = R; o2 = R + G; w0 = 1.f - fr; w1 = fr - fg; w2 = fg - fb; w3 = fb; }
        else if (fr >= fb) { o1 = R; o2 = R + B; w0 = 1.f - fr; w1 = fr - fb; w2 = fb - fg; w3 = fg; }
        else               { o1 = B; o2 = R + B; w0 = 1.f - fb; w1 = fb - fr; w2 = fr - fg; w3 = fg; }
    } else {
        if (fb >= fg)      { o1 = B; o2 = G + B; w0 = 1.f - fb; w1 = fb - fg; w2 = fg - fr; w3 = fr; }
        else if (fb >= fr) { o1 = G; o2 = G + B; w0 = 1.f - fg; w1 = fg - fb; w2 = fb - fr; w3 = fr; }
        else               { o1 = G; o2 = R + G; w0 = 1.f - fg; w1 = fg - fr; w2 = fr - fb; w3 = fb; }
    }

    for (int c = 0; c < 3; ++c, ++p) {
        float val = w0 * p[0] + w1 * p[o1] + w2 * p[o2] + w3 * p[O3];
        out[c] = static_cast<uint8_t>(clampInt(static_cast<int>(val * 255.f + 0.5f), 0, 255));
    }
}

inline uint8_t linearToSrgb8(float lin) {
    lin = clampFloat(lin, 0.f, 1.f);
    float s = (lin <= 0.0031308f) ? (lin * 12.92f) : (1.055f * std::pow(lin, 1.f / 2.4f) - 0.055f);
    return static_cast<uint8_t>(clampInt(static_cast<int>(s * 255.f + 0.5f), 0, 255));
}

inline float srgb8ToLinear(uint8_t v) {
    float s = static_cast<float>(v) / 255.f;
    return (s <= 0.04045f) ? (s / 12.92f) : std::pow((s + 0.055f) / 1.055f, 2.4f);
}

inline float hashGrain(uint32_t x, uint32_t y, uint32_t seed) {
    uint32_t h = x * 374761393u + y * 668265263u + seed * 1442695041u;
    h = (h ^ (h >> 13)) * 1274126177u;
    h ^= (h >> 16);
    uint32_t a = h & 0xFFFFu;
    uint32_t b = (h >> 16) & 0xFFFFu;
    return (static_cast<float>(a) + static_cast<float>(b)) / 65535.0f - 1.0f;
}

float computeAutoMeterEv(const std::vector<uint16_t>& lin, int w, int h) {
    uint32_t hist[4097] = {0};
    int count = 0;
    const int step = std::max(1, std::min(w, h) / 160);
    for (int y = 0; y < h; y += step) {
        const uint16_t* row = lin.data() + static_cast<size_t>(y) * w * 3;
        for (int x = 0; x < w; x += step) {
            const uint16_t* p = row + x * 3;
            int l = (871 * p[0] + 2929 * p[1] + 296 * p[2]) >> 12;
            hist[l > 4096 ? 4096 : l]++;
            count++;
        }
    }
    if (count == 0) return 0.f;
    double acc = 0.0;
    for (int v = 0; v <= 4096; ++v) {
        if (hist[v]) {
            acc += static_cast<double>(hist[v]) * std::log(static_cast<double>(v) / 4096.0 + 1e-4);
        }
    }
    float key = static_cast<float>(std::exp(acc / static_cast<double>(count)));
    float ev = std::log2(0.11f / std::max(key, 1e-4f));
    return clampFloat(ev, -2.0f, 3.5f);
}

float hdCurve(float x, float slope, float pivot, float black, float white) {
    float xx = std::log2((x > 1e-6f ? x : 1e-6f) / 0.18f) - pivot;
    float k = 4.f * slope / (white - black);
    return black + (white - black) / (1.f + std::exp(-k * xx));
}

float wrapAngle(float a) {
    a = std::fmod(a + PI_F, 2.f * PI_F);
    if (a < 0.f) a += 2.f * PI_F;
    return a - PI_F;
}

struct HueOp { int from; int to; float amount; float chroma; };

void bakePhysicalLut(
    std::vector<uint8_t>& dst,
    float sat,
    const float contrast[3],
    const float pivot[3],
    const float black[3],
    const float white[3],
    const HueOp* ops,
    int numOps
) {
    static constexpr float LUMA[3] = {0.2126f, 0.7152f, 0.0722f};
    static constexpr float REF[7][3] = {
        {1, 0, 0}, {1, 0.5f, 0}, {1, 1, 0}, {0, 1, 0}, {0, 1, 1}, {0, 0, 1}, {1, 0, 1}
    };
    float refAngle[7];
    for (int k = 0; k < 7; ++k) {
        float y = REF[k][0] * LUMA[0] + REF[k][1] * LUMA[1] + REF[k][2] * LUMA[2];
        refAngle[k] = std::atan2((REF[k][0] - y) / 1.5748f, (REF[k][2] - y) / 1.8556f);
    }

    dst.resize(CINEON_NGRID * 3);
    for (int i = 0; i < CINEON_NGRID; ++i) {
        int r = i % CINEON_GRID;
        int g = (i / CINEON_GRID) % CINEON_GRID;
        int b = i / (CINEON_GRID * CINEON_GRID);
        float in[3] = {
            cineonDecode(r / static_cast<float>(CINEON_GRID - 1)),
            cineonDecode(g / static_cast<float>(CINEON_GRID - 1)),
            cineonDecode(b / static_cast<float>(CINEON_GRID - 1))
        };

        float y = in[0] * LUMA[0] + in[1] * LUMA[1] + in[2] * LUMA[2];
        float out[3];
        for (int c = 0; c < 3; ++c) {
            float lin = y + (in[c] - y) * sat;
            if (lin < 0.f) lin = 0.f;
            out[c] = hdCurve(lin, contrast[c], pivot[c], black[c], white[c]);
        }

        if (numOps > 0) {
            float oy = out[0] * LUMA[0] + out[1] * LUMA[1] + out[2] * LUMA[2];
            float cb = (out[2] - oy) / 1.8556f;
            float cr = (out[0] - oy) / 1.5748f;
            float h = std::atan2(cr, cb);
            float ch = std::sqrt(cb * cb + cr * cr);
            float gate = std::min(1.f, ch / 0.04f);
            float dh = 0.f, cm = 1.f;
            const float sigma = 35.f * PI_F / 180.f;
            for (int k = 0; k < numOps; ++k) {
                float d = wrapAngle(h - refAngle[ops[k].from]) / sigma;
                float w = std::exp(-0.5f * d * d) * gate;
                dh += w * ops[k].amount * wrapAngle(refAngle[ops[k].to] - refAngle[ops[k].from]);
                cm *= 1.f + w * (ops[k].chroma - 1.f);
            }
            h += dh;
            ch *= cm;
            cb = ch * std::cos(h);
            cr = ch * std::sin(h);
            out[0] = oy + 1.5748f * cr;
            out[2] = oy + 1.8556f * cb;
            out[1] = (oy - LUMA[0] * out[0] - LUMA[2] * out[2]) / LUMA[1];
        }

        for (int c = 0; c < 3; ++c) {
            dst[i * 3 + c] =
                static_cast<uint8_t>(clampInt(static_cast<int>(out[c] * 255.f + 0.5f), 0, 255));
        }
    }
}

void bakeMonoLut(
    std::vector<uint8_t>& dst,
    const float mix[3],
    float slope,
    float pivot,
    float black,
    float white
) {
    dst.resize(CINEON_NGRID * 3);
    for (int i = 0; i < CINEON_NGRID; ++i) {
        int r = i % CINEON_GRID;
        int g = (i / CINEON_GRID) % CINEON_GRID;
        int b = i / (CINEON_GRID * CINEON_GRID);
        float inR = cineonDecode(r / static_cast<float>(CINEON_GRID - 1));
        float inG = cineonDecode(g / static_cast<float>(CINEON_GRID - 1));
        float inB = cineonDecode(b / static_cast<float>(CINEON_GRID - 1));
        float lum = inR * mix[0] + inG * mix[1] + inB * mix[2];
        float v = hdCurve(lum, slope, pivot, black, white);
        uint8_t u = static_cast<uint8_t>(clampInt(static_cast<int>(v * 255.f + 0.5f), 0, 255));
        dst[i * 3 + 0] = u;
        dst[i * 3 + 1] = u;
        dst[i * 3 + 2] = u;
    }
}

// Photographic print paper & cinema print film finishing (10 profiles, works on both color & B&W)
inline void applyPrintPaper(uint8_t rgb[3], int paper) {
    if (paper <= 0) return;
    float r = rgb[0] / 255.f;
    float g = rgb[1] / 255.f;
    float b = rgb[2] / 255.f;

    auto sCurve = [](float x) -> float {
        return x * x * (3.f - 2.f * x);
    };

    switch (paper) {
        case 1: {
            // Kodak Portra Endura: creamy warm highlights, soft skin midtones, gentle ivory base
            r = 0.015f + r * 1.065f + 0.024f * (1.f - r);
            g = 0.010f + g * 1.012f + 0.012f * (1.f - g);
            b = 0.006f + b * 0.905f + 0.014f * (1.f - b);
            break;
        }
        case 2: {
            // Kodak Supra Endura: punchy commercial contrast, vivid clean chroma
            r = r * 0.58f + sCurve(r) * 0.42f;
            g = g * 0.58f + sCurve(g) * 0.42f;
            b = b * 0.58f + sCurve(b) * 0.42f;
            float l = 0.299f * r + 0.587f * g + 0.114f * b;
            r = l + (r - l) * 1.24f;
            g = l + (g - l) * 1.24f;
            b = l + (b - l) * 1.24f;
            break;
        }
        case 3: {
            // Kodak Endura Metallic: crisp metallic highlight sheen, deep rich blacks, cool lustre
            r = r * 0.50f + sCurve(r) * 0.50f;
            g = g * 0.50f + sCurve(g) * 0.50f;
            b = b * 0.46f + sCurve(b) * 0.54f;
            float hi = r * g * b;
            r = r * 0.975f + 0.055f * hi;
            g = g * 0.992f + 0.062f * hi;
            b = b * 1.035f + 0.075f * hi;
            break;
        }
        case 4: {
            // Fuji Crystal Archive: pure crisp whites, distinct cool cyan-green shadow depth
            r = r * 0.935f - 0.012f * (1.f - r);
            g = g * 1.032f + 0.032f * (1.f - g) * (1.f - g);
            b = b * 1.055f + 0.048f * (1.f - b) * (1.f - b);
            break;
        }
        case 5: {
            // Fuji Deep Matte: velvety low-contrast editorial matte, clearly lifted black floor
            r = 0.088f + r * 0.805f;
            g = 0.084f + g * 0.805f;
            b = 0.092f + b * 0.798f;
            float l = 0.299f * r + 0.587f * g + 0.114f * b;
            r = l + (r - l) * 0.84f;
            g = l + (g - l) * 0.84f;
            b = l + (b - l) * 0.84f;
            break;
        }
        case 6: {
            // Kodak Vision 2383: bold classic Hollywood print film, teal shadows & warm golden highlights
            r = r * 0.55f + sCurve(r) * 0.45f;
            g = g * 0.60f + sCurve(g) * 0.40f;
            b = b * 0.60f + sCurve(b) * 0.40f;
            float shadow = (1.f - r) * (1.f - g);
            float hi = r * g;
            r = r + 0.068f * hi - 0.056f * shadow;
            g = g + 0.022f * shadow;
            b = b + 0.072f * shadow - 0.052f * hi;
            break;
        }
        case 7: {
            // Kodak Vision 2393: high-contrast theatrical print, deep crushed blacks & dramatic richness
            r = r * 0.36f + sCurve(r) * 0.64f;
            g = g * 0.38f + sCurve(g) * 0.62f;
            b = b * 0.38f + sCurve(b) * 0.62f;
            float shadow = (1.f - r) * (1.f - g);
            float hi = r * g;
            r = r * 0.985f + 0.068f * hi - 0.044f * shadow;
            b = b * 0.985f + 0.056f * shadow - 0.050f * hi;
            break;
        }
        case 8: {
            // Fuji Eterna 3513DI: Japanese cinema print, soft shoulder roll & expressive cyan shadows
            r = 0.036f + (r * 0.78f + sCurve(r) * 0.22f) * 0.89f;
            g = 0.044f + (g * 0.78f + sCurve(g) * 0.22f) * 0.92f;
            b = 0.052f + (b * 0.78f + sCurve(b) * 0.22f) * 0.89f;
            float shadow = (1.f - r) * (1.f - g);
            r -= 0.042f * shadow;
            g += 0.028f * shadow;
            b += 0.048f * shadow;
            break;
        }
        case 9: {
            // Ilford Warmtone FB (Fiber Base): unmistakable ivory paper base & rich warm silver shadows
            r = 0.040f + r * 0.960f + 0.055f * r * (1.f - r);
            g = 0.032f + g * 0.920f + 0.020f * g * (1.f - g);
            b = 0.018f + b * 0.790f;
            break;
        }
        default:
            break;
    }

    rgb[0] = static_cast<uint8_t>(clampInt(static_cast<int>(r * 255.f + 0.5f), 0, 255));
    rgb[1] = static_cast<uint8_t>(clampInt(static_cast<int>(g * 255.f + 0.5f), 0, 255));
    rgb[2] = static_cast<uint8_t>(clampInt(static_cast<int>(b * 255.f + 0.5f), 0, 255));
}

void bakeCcdIspLut(
    std::vector<uint8_t>& dst,
    const float ccm[9],
    float fwc,
    float contrast,
    float gamma,
    const float black[3],
    const float white[3],
    float sat
) {
    dst.resize(CINEON_NGRID * 3);
    auto srgbE = [](float v) -> float {
        v = clampFloat(v, 0.f, 1.f);
        return (v <= 0.0031308f) ? (v * 12.92f) : (1.055f * std::pow(v, 1.f / 2.4f) - 0.055f);
    };
    for (int ib = 0; ib < CINEON_GRID; ++ib) {
        float lb = std::max(0.f, cineonDecode(static_cast<float>(ib) / (CINEON_GRID - 1)));
        for (int ig = 0; ig < CINEON_GRID; ++ig) {
            float lg = std::max(0.f, cineonDecode(static_cast<float>(ig) / (CINEON_GRID - 1)));
            for (int ir = 0; ir < CINEON_GRID; ++ir) {
                float lr = std::max(0.f, cineonDecode(static_cast<float>(ir) / (CINEON_GRID - 1)));

                // 1. Sensor Full-Well Capacity hard-knee clipping (authentic CCD highlight ceiling)
                auto clipFwc = [fwc](float x) -> float {
                    if (x <= fwc * 0.85f) return x;
                    float over = x - fwc * 0.85f;
                    return fwc * 0.85f + (fwc * 0.18f) * (over / (over + fwc * 0.22f));
                };
                float cr = clipFwc(lr), cg = clipFwc(lg), cb = clipFwc(lb);

                // 2. Linear 3x3 Sensor/ISP Color Correction Matrix
                float mr = std::max(0.f, ccm[0] * cr + ccm[1] * cg + ccm[2] * cb);
                float mg = std::max(0.f, ccm[3] * cr + ccm[4] * cg + ccm[5] * cb);
                float mb = std::max(0.f, ccm[6] * cr + ccm[7] * cg + ccm[8] * cb);

                // 3. ISP sRGB gamma + characteristic digital S-curve contrast
                float rgb[3] = {
                    std::pow(clampFloat(srgbE(mr), 0.f, 1.f), gamma),
                    std::pow(clampFloat(srgbE(mg), 0.f, 1.f), gamma),
                    std::pow(clampFloat(srgbE(mb), 0.f, 1.f), gamma)
                };
                for (int c = 0; c < 3; ++c) {
                    float x = rgb[c];
                    float s = x * x * (3.f - 2.f * x);
                    float yv = clampFloat(x + (s - x) * contrast, 0.f, 1.f);
                    rgb[c] = clampFloat(black[c] + yv * (white[c] - black[c]), 0.f, 1.f);
                }

                // 4. ISP chroma saturation
                float l = 0.2126f * rgb[0] + 0.7152f * rgb[1] + 0.0722f * rgb[2];
                for (int c = 0; c < 3; ++c) {
                    rgb[c] = clampFloat(l + (rgb[c] - l) * sat, 0.f, 1.f);
                }

                uint8_t* o = dst.data() + (((ib * CINEON_GRID + ig) * CINEON_GRID + ir) * 3);
                o[0] = static_cast<uint8_t>(clampInt(static_cast<int>(rgb[0] * 255.f + 0.5f), 0, 255));
                o[1] = static_cast<uint8_t>(clampInt(static_cast<int>(rgb[1] * 255.f + 0.5f), 0, 255));
                o[2] = static_cast<uint8_t>(clampInt(static_cast<int>(rgb[2] * 255.f + 0.5f), 0, 255));
            }
        }
    }
}

} // namespace

FilmEngine::FilmEngine() {
    initCineonTable();
    bakeExtraPhysicalLuts();
}

void FilmEngine::initCineonTable() {
    for (int i = 0; i < 4096 + 3841; ++i) {
        float lin = static_cast<float>(i < 4096 ? i : 4096 + (i - 4096) * 16) / 4096.f;
        int code = cineonEncode(lin);
        cinTable_[i] = static_cast<uint16_t>((code * ((CINEON_GRID - 1) * 256)) >> 16);
    }
}

void FilmEngine::bakeExtraPhysicalLuts() {
    // 15: Fuji Classic Chrome — low-sat editorial, cyan blues, firm shadow roll
    {
        const HueOp ops[3] = {{5, 4, 0.22f, 0.78f}, {3, 4, 0.14f, 0.80f}, {0, 1, 0.06f, 0.90f}};
        const float c[3] = {0.205f, 0.202f, 0.194f}, p[3] = {-0.08f, -0.02f, 0.08f};
        const float bl[3] = {0.018f, 0.021f, 0.026f}, wh[3] = {0.965f, 0.955f, 0.930f};
        bakePhysicalLut(builtinLuts_[15], 0.78f, c, p, bl, wh, ops, 3);
    }
    // 16: Kodak Vision3 500T — tungsten cinema, deep teal-cyan shadows, crisp cool highlight roll
    {
        const HueOp ops[3] = {{5, 4, 0.28f, 1.12f}, {3, 4, 0.28f, 0.90f}, {1, 0, 0.12f, 1.06f}};
        const float c[3] = {0.202f, 0.194f, 0.182f}, p[3] = {0.14f, -0.02f, -0.16f};
        const float bl[3] = {0.010f, 0.034f, 0.052f}, wh[3] = {0.960f, 0.968f, 0.985f};
        bakePhysicalLut(builtinLuts_[16], 1.04f, c, p, bl, wh, ops, 3);
    }
    // 17: Fuji Classic Neg (NC) — punchy street contrast, cool cyan shadows, earthy amber-red midtones
    {
        const HueOp ops[3] = {{3, 4, 0.26f, 0.86f}, {1, 0, 0.14f, 1.06f}, {5, 4, 0.16f, 0.90f}};
        const float c[3] = {0.222f, 0.215f, 0.205f}, p[3] = {-0.14f, -0.02f, 0.12f};
        const float bl[3] = {0.015f, 0.028f, 0.034f}, wh[3] = {0.975f, 0.960f, 0.935f};
        bakePhysicalLut(builtinLuts_[17], 0.92f, c, p, bl, wh, ops, 3);
    }
    // 18: Fujicolor C200 — airy Japanese consumer negative, luminous pastel mint-cyan shadows
    {
        const HueOp ops[3] = {{3, 4, 0.24f, 1.08f}, {2, 3, 0.14f, 0.90f}, {5, 4, 0.14f, 0.96f}};
        const float c[3] = {0.158f, 0.164f, 0.160f}, p[3] = {0.08f, -0.14f, -0.04f};
        const float bl[3] = {0.028f, 0.046f, 0.042f}, wh[3] = {0.962f, 0.982f, 0.968f};
        bakePhysicalLut(builtinLuts_[18], 0.96f, c, p, bl, wh, ops, 3);
    }
    // 19: Kodak ColorPlus 200 — nostalgic warm golden highlights, softer vintage contrast
    {
        const HueOp ops[2] = {{2, 1, 0.16f, 1.12f}, {3, 2, 0.18f, 0.88f}};
        const float c[3] = {0.168f, 0.164f, 0.154f}, p[3] = {-0.26f, -0.06f, 0.22f};
        const float bl[3] = {0.038f, 0.030f, 0.024f}, wh[3] = {0.982f, 0.945f, 0.855f};
        bakePhysicalLut(builtinLuts_[19], 1.04f, c, p, bl, wh, ops, 2);
    }
    // 20: Kodak UltraMax 400 — vivid blues & warm yellows, punchy everyday 400 negative
    {
        const HueOp ops[3] = {{5, 5, 0.0f, 1.18f}, {2, 1, 0.10f, 1.12f}, {0, 6, 0.05f, 1.08f}};
        const float c[3] = {0.194f, 0.190f, 0.184f}, p[3] = {-0.12f, -0.02f, 0.06f};
        const float bl[3] = {0.022f, 0.022f, 0.028f}, wh[3] = {0.982f, 0.968f, 0.935f};
        bakePhysicalLut(builtinLuts_[20], 1.18f, c, p, bl, wh, ops, 3);
    }
    // 21: CineStill 400D — golden daylight cinema with warm amber midtones & clean skin
    {
        const HueOp ops[3] = {{1, 0, 0.14f, 1.12f}, {2, 1, 0.12f, 1.08f}, {4, 5, 0.08f, 0.94f}};
        const float c[3] = {0.172f, 0.170f, 0.164f}, p[3] = {-0.24f, -0.06f, 0.18f};
        const float bl[3] = {0.030f, 0.026f, 0.024f}, wh[3] = {0.988f, 0.958f, 0.905f};
        bakePhysicalLut(builtinLuts_[21], 1.06f, c, p, bl, wh, ops, 3);
    }
    // 22: Kodak Vision3 250D — Hollywood daylight cinema, wide latitude, creamy highlights
    {
        const HueOp ops[3] = {{1, 0, 0.06f, 1.04f}, {3, 2, 0.10f, 0.92f}, {5, 4, 0.12f, 0.94f}};
        const float c[3] = {0.162f, 0.162f, 0.158f}, p[3] = {-0.08f, 0.00f, 0.06f};
        const float bl[3] = {0.026f, 0.028f, 0.032f}, wh[3] = {0.968f, 0.958f, 0.938f};
        bakePhysicalLut(builtinLuts_[22], 0.94f, c, p, bl, wh, ops, 3);
    }
    // 23: Agfa Vista 200 — iconic punchy European crimson reds & crisp deep contrast
    {
        const HueOp ops[3] = {{0, 1, 0.14f, 1.38f}, {1, 0, 0.18f, 1.24f}, {3, 4, 0.18f, 0.88f}};
        const float c[3] = {0.225f, 0.215f, 0.205f}, p[3] = {-0.22f, 0.02f, 0.14f};
        const float bl[3] = {0.012f, 0.016f, 0.022f}, wh[3] = {0.988f, 0.955f, 0.920f};
        bakePhysicalLut(builtinLuts_[23], 1.22f, c, p, bl, wh, ops, 3);
    }
    // 24: Fujifilm Acros 100 — orthopanchromatic fine-grain B&W, luminous skin, obsidian blacks
    {
        const float mix[3] = {0.22f, 0.66f, 0.12f};
        bakeMonoLut(builtinLuts_[24], mix, 0.210f, -0.06f, 0.008f, 0.988f);
    }
    // 25: Kodak Double-X 5222 — dramatic cinema B&W, punchy contrast, silvery highlights
    {
        const float mix[3] = {0.46f, 0.42f, 0.12f};
        bakeMonoLut(builtinLuts_[25], mix, 0.265f, 0.14f, 0.022f, 0.962f);
    }
    // 26: Lomography 800 — punchy neon cyan-blue shadows & rich street saturation
    {
        const HueOp ops[3] = {{5, 4, 0.16f, 1.26f}, {0, 6, 0.10f, 1.20f}, {2, 1, 0.10f, 1.15f}};
        const float c[3] = {0.218f, 0.210f, 0.202f}, p[3] = {-0.08f, -0.04f, -0.10f};
        const float bl[3] = {0.014f, 0.028f, 0.048f}, wh[3] = {0.984f, 0.964f, 0.945f};
        bakePhysicalLut(builtinLuts_[26], 1.24f, c, p, bl, wh, ops, 3);
    }
    // 27: Kodak Ektachrome E100 — crisp modern cool-blue reversal slide
    {
        const HueOp ops[3] = {{5, 4, 0.10f, 1.22f}, {4, 5, 0.12f, 1.14f}, {0, 6, 0.06f, 1.12f}};
        const float c[3] = {0.238f, 0.236f, 0.230f}, p[3] = {0.06f, 0.00f, -0.12f};
        const float bl[3] = {0.008f, 0.012f, 0.024f}, wh[3] = {0.975f, 0.980f, 0.992f};
        bakePhysicalLut(builtinLuts_[27], 1.16f, c, p, bl, wh, ops, 3);
    }
    // 28: Fuji Natura 1600 — dreamy Japanese indoor low-light pastel, lifted blacks, soft skin
    {
        const HueOp ops[3] = {{3, 4, 0.18f, 0.88f}, {1, 2, 0.10f, 0.92f}, {5, 4, 0.14f, 0.86f}};
        const float c[3] = {0.148f, 0.150f, 0.146f}, p[3] = {-0.14f, -0.12f, -0.06f};
        const float bl[3] = {0.056f, 0.060f, 0.064f}, wh[3] = {0.968f, 0.966f, 0.955f};
        bakePhysicalLut(builtinLuts_[28], 0.84f, c, p, bl, wh, ops, 3);
    }
    // 29: Ilford Delta 3200 — gritty ultra-high-ISO documentary B&W with lifted charcoal shadows
    {
        const float mix[3] = {0.34f, 0.50f, 0.16f};
        bakeMonoLut(builtinLuts_[29], mix, 0.185f, -0.12f, 0.055f, 0.945f);
    }
    // 30: Polaroid SX-70 — nostalgic instant film, faded teal shadows, milky amber highlights
    {
        const HueOp ops[3] = {{3, 4, 0.30f, 0.82f}, {2, 1, 0.22f, 0.90f}, {5, 4, 0.24f, 0.84f}};
        const float c[3] = {0.155f, 0.158f, 0.148f}, p[3] = {-0.22f, -0.06f, 0.24f};
        const float bl[3] = {0.048f, 0.064f, 0.062f}, wh[3] = {0.958f, 0.935f, 0.858f};
        bakePhysicalLut(builtinLuts_[30], 0.82f, c, p, bl, wh, ops, 3);
    }
    // 31: LomoChrome Purple — creative green-to-violet-magenta hue shift
    {
        const HueOp ops[3] = {{3, 6, 0.88f, 1.25f}, {2, 0, 0.35f, 1.10f}, {4, 5, 0.24f, 1.12f}};
        const float c[3] = {0.205f, 0.195f, 0.205f}, p[3] = {-0.08f, 0.10f, -0.14f};
        const float bl[3] = {0.026f, 0.016f, 0.038f}, wh[3] = {0.975f, 0.945f, 0.978f};
        bakePhysicalLut(builtinLuts_[31], 1.15f, c, p, bl, wh, ops, 3);
    }

    // --- 32..41: Physical Digital CCD Sensor + ISP Simulations ---
    // 32: Canon IXUS 70 / 80 IS — warm rosy skin tones, creamy Y2K highlights
    {
        const float ccm[9] = {1.12f, -0.05f, -0.02f,  0.03f, 0.98f, -0.01f,  0.02f, -0.06f, 0.98f};
        const float bl[3] = {0.018f, 0.014f, 0.016f}, wh[3] = {1.00f, 0.982f, 0.955f};
        bakeCcdIspLut(builtinLuts_[32], ccm, 0.94f, 0.24f, 0.94f, bl, wh, 1.08f);
    }
    // 33: Canon PowerShot G9 / G10 — dense 1/1.7" CCD richness, deep punchy reds
    {
        const float ccm[9] = {1.14f, -0.08f, -0.04f, -0.02f, 1.04f, -0.02f, -0.03f, -0.05f, 1.05f};
        const float bl[3] = {0.008f, 0.008f, 0.010f}, wh[3] = {0.995f, 0.985f, 0.962f};
        bakeCcdIspLut(builtinLuts_[33], ccm, 1.04f, 0.34f, 1.02f, bl, wh, 1.14f);
    }
    // 34: Sony Cyber-shot T70 / W80 — Super HAD cool crisp cyan-blue, high clarity
    {
        const float ccm[9] = {0.94f, -0.02f,  0.04f, -0.03f, 1.05f,  0.03f, -0.04f,  0.06f, 1.14f};
        const float bl[3] = {0.006f, 0.014f, 0.024f}, wh[3] = {0.975f, 0.992f, 1.00f};
        bakeCcdIspLut(builtinLuts_[34], ccm, 0.92f, 0.36f, 1.04f, bl, wh, 1.12f);
    }
    // 35: Fujifilm FinePix F30 / F31fd — Super CCD HR wide latitude, clean organic skin
    {
        const float ccm[9] = {1.02f,  0.01f, -0.02f, -0.02f, 1.06f,  0.01f, -0.02f,  0.03f, 1.02f};
        const float bl[3] = {0.020f, 0.024f, 0.022f}, wh[3] = {0.985f, 0.988f, 0.976f};
        bakeCcdIspLut(builtinLuts_[35], ccm, 1.12f, 0.18f, 0.96f, bl, wh, 1.05f);
    }
    // 36: Panasonic LUMIX DMC-LX3 — Leica Summicron crisp contrast, subtle teal shadows
    {
        const float ccm[9] = {1.06f, -0.04f, -0.02f, -0.03f, 1.05f,  0.02f, -0.04f,  0.05f, 1.06f};
        const float bl[3] = {0.010f, 0.018f, 0.022f}, wh[3] = {0.992f, 0.988f, 0.978f};
        bakeCcdIspLut(builtinLuts_[36], ccm, 1.02f, 0.32f, 1.02f, bl, wh, 1.10f);
    }
    // 37: Ricoh GR Digital (GRD I/II) — industrial cool-neutral street contrast, gritty bite
    {
        const float ccm[9] = {0.98f,  0.02f,  0.01f,  0.01f, 1.00f,  0.02f,  0.02f,  0.04f, 1.06f};
        const float bl[3] = {0.012f, 0.015f, 0.020f}, wh[3] = {0.968f, 0.972f, 0.980f};
        bakeCcdIspLut(builtinLuts_[37], ccm, 0.96f, 0.46f, 1.08f, bl, wh, 0.84f);
    }
    // 38: Kodak EasyShare V570 / Z710 — bold golden-warm Kodak consumer CCD pop
    {
        const float ccm[9] = {1.18f, -0.04f, -0.06f,  0.04f, 1.02f, -0.05f, -0.04f, -0.08f, 0.96f};
        const float bl[3] = {0.016f, 0.012f, 0.008f}, wh[3] = {1.00f, 0.968f, 0.905f};
        bakeCcdIspLut(builtinLuts_[38], ccm, 0.90f, 0.32f, 0.98f, bl, wh, 1.22f);
    }
    // 39: Nikon COOLPIX S500 / 5000 — earthy greens/browns, nostalgic slight yellow-green AWB
    {
        const float ccm[9] = {1.04f,  0.03f, -0.04f,  0.02f, 1.06f, -0.03f, -0.05f, -0.02f, 0.96f};
        const float bl[3] = {0.014f, 0.018f, 0.012f}, wh[3] = {0.990f, 0.992f, 0.945f};
        bakeCcdIspLut(builtinLuts_[39], ccm, 0.95f, 0.24f, 1.00f, bl, wh, 1.04f);
    }
    // 40: Olympus u700 / C-5050 — iconic deep "Olympus Blue" & vivid TruePic punch
    {
        const float ccm[9] = {1.02f, -0.04f,  0.02f, -0.04f, 1.06f,  0.04f, -0.06f,  0.08f, 1.22f};
        const float bl[3] = {0.008f, 0.012f, 0.026f}, wh[3] = {0.985f, 0.990f, 1.00f};
        bakeCcdIspLut(builtinLuts_[40], ccm, 0.94f, 0.34f, 1.03f, bl, wh, 1.18f);
    }
    // 41: Casio EXILIM EX-Z750 — bright cool-pink Y2K luminous portrait glow
    {
        const float ccm[9] = {1.10f, -0.04f,  0.04f, -0.02f, 0.98f,  0.02f,  0.04f, -0.02f, 1.08f};
        const float bl[3] = {0.026f, 0.024f, 0.030f}, wh[3] = {1.00f, 0.985f, 0.995f};
        bakeCcdIspLut(builtinLuts_[41], ccm, 0.88f, 0.16f, 0.90f, bl, wh, 1.02f);
    }
    // 42: Leica M9 (Kodak KAF-18500 Full-Frame CCD) — rich German crimson & deep cobalt, dense shadow micro-contrast
    {
        const float ccm[9] = {1.16f, -0.10f, -0.06f, -0.04f, 1.04f,  0.00f, -0.02f, -0.08f, 1.14f};
        const float bl[3] = {0.004f, 0.006f, 0.012f}, wh[3] = {0.995f, 0.985f, 0.975f};
        bakeCcdIspLut(builtinLuts_[42], ccm, 1.18f, 0.36f, 1.06f, bl, wh, 1.12f);
    }
}

bool FilmEngine::loadBuiltinLut(int index, const uint8_t* bytes, size_t len) {
    if (index < 0 || index >= BUILTIN_FILM_COUNT || !bytes) return false;
    constexpr size_t rawSize = CINEON_NGRID * 3;
    constexpr size_t fol1Size = 8 + rawSize;
    if (len == fol1Size && bytes[0] == 'F' && bytes[1] == 'O' && bytes[2] == 'L' && bytes[3] == '1') {
        builtinLuts_[index].assign(bytes + 8, bytes + fol1Size);
        return true;
    }
    if (len == rawSize) {
        builtinLuts_[index].assign(bytes, bytes + rawSize);
        return true;
    }
    return false;
}

bool FilmEngine::loadCustomCube(const char* text, size_t len, std::string& outTitle, std::string& outError) {
    if (!text || len == 0) {
        outError = "Empty .cube file";
        return false;
    }
    constexpr size_t MAX_CUBE_BYTES = 16u * 1024u * 1024u;
    if (len > MAX_CUBE_BYTES) {
        outError = ".cube file exceeds 16 MB limit";
        return false;
    }

    // Preserve optional DOMAIN_MIN / DOMAIN_MAX tags across full header before data lines begin.
    float domMin[3] = {0.f, 0.f, 0.f};
    float domMax[3] = {1.f, 1.f, 1.f};
    {
        size_t pos = 0;
        while (pos < len) {
            size_t nl = pos;
            while (nl < len && text[nl] != '\n') ++nl;
            std::string line(text + pos, nl - pos);
            pos = (nl < len) ? (nl + 1) : len;
            if (!line.empty() && line[0] >= '+' && line[0] <= '9') break;
            if (line.rfind("DOMAIN_MIN", 0) == 0) {
                std::istringstream ls(line.substr(10));
                ls >> domMin[0] >> domMin[1] >> domMin[2];
            } else if (line.rfind("DOMAIN_MAX", 0) == 0) {
                std::istringstream ls(line.substr(10));
                ls >> domMax[0] >> domMax[1] >> domMax[2];
            }
        }
    }
    for (int c = 0; c < 3; ++c) {
        if (!std::isfinite(domMin[c]) || !std::isfinite(domMax[c]) || domMax[c] <= domMin[c]) {
            outError = "Invalid DOMAIN_MIN/DOMAIN_MAX in .cube file";
            return false;
        }
    }

    // Parse directly from memory via vendored aras-p/smol-cube (zero temp files on Android/Windows).
    smcube_luts* luts = smcube_load_from_memory_resolve_cube(text, len);

    if (!luts || smcube_get_count(luts) == 0) {
        if (luts) smcube_free(luts);
        outError = "smol-cube failed to parse .cube file";
        return false;
    }

    // Pick the 3D LUT entry and preserve any preceding 1D shaper LUT (Resolve / ACES .cube).
    size_t idx3d = smcube_get_count(luts);
    size_t idx1d = smcube_get_count(luts);
    for (size_t i = 0; i < smcube_get_count(luts); ++i) {
        int dim = smcube_lut_get_dimension(luts, i);
        if (dim == 1 && idx1d >= smcube_get_count(luts)) idx1d = i;
        if (dim == 3) {
            idx3d = i;
            break;
        }
    }
    if (idx3d >= smcube_get_count(luts)) {
        smcube_free(luts);
        outError = "1D-only .cube LUT is not supported; please import a 3D .cube LUT";
        return false;
    }

    const int sx = smcube_lut_get_size_x(luts, idx3d);
    const int sy = smcube_lut_get_size_y(luts, idx3d);
    const int sz = smcube_lut_get_size_z(luts, idx3d);
    if (sx < 2 || sx > 65 || sx != sy || sx != sz) {
        smcube_free(luts);
        outError = "Unsupported LUT_3D_SIZE (expected cubic 2..65)";
        return false;
    }

    CustomCubeLut parsed;
    const char* title = smcube_get_title(luts);
    parsed.title = (title && *title) ? title : "Custom LUT";
    parsed.size = sx;
    for (int c = 0; c < 3; ++c) {
        parsed.domainMin[c] = domMin[c];
        parsed.domainMax[c] = domMax[c];
    }
    if (idx1d < idx3d) {
        const int s1d = smcube_lut_get_size_x(luts, idx1d);
        if (s1d >= 2 && s1d <= 65536) {
            parsed.shaperSize = s1d;
            parsed.shaper1d.resize(static_cast<size_t>(s1d) * 3u);
            smcube_lut_convert_data(luts, idx1d, smcube_data_type::Float32, 3, parsed.shaper1d.data());
            for (float v : parsed.shaper1d) {
                if (!std::isfinite(v)) {
                    smcube_free(luts);
                    outError = ".cube 1D shaper contains NaN/Inf values";
                    return false;
                }
            }
        }
    }
    parsed.data.resize(static_cast<size_t>(sx) * sy * sz * 3);
    smcube_lut_convert_data(luts, idx3d, smcube_data_type::Float32, 3, parsed.data.data());
    smcube_free(luts);

    for (float v : parsed.data) {
        if (!std::isfinite(v)) {
            outError = ".cube file contains NaN/Inf values";
            return false;
        }
    }

    customCube_ = std::move(parsed);
    outTitle = customCube_.title;
    return true;
}

const FilmLookSpec& FilmEngine::getLookSpec(int index) {
    if (index >= 0 && index < BUILTIN_FILM_COUNT) return kLookSpecs[index];
    return kCustomCubeSpec;
}

static int openRawFile(LibRaw& raw, const std::string& path) {
#ifdef _WIN32
    if (path.empty()) return LIBRAW_FILE_UNSUPPORTED;
    int wlen = MultiByteToWideChar(CP_UTF8, 0, path.data(), static_cast<int>(path.size()), nullptr, 0);
    if (wlen <= 0) return LIBRAW_FILE_UNSUPPORTED;
    std::wstring wpath(static_cast<size_t>(wlen), L'\0');
    MultiByteToWideChar(CP_UTF8, 0, path.data(), static_cast<int>(path.size()), wpath.data(), wlen);
    return raw.open_file(wpath.c_str());
#else
    return raw.open_file(path.c_str());
#endif
}

bool FilmEngine::extractRawThumb(const std::string& path, std::vector<uint8_t>& outJpeg) {
    LibRaw raw;
    if (openRawFile(raw,path) != LIBRAW_SUCCESS) return false;
    if (raw.unpack_thumb() != LIBRAW_SUCCESS) return false;
    if (raw.imgdata.thumbnail.tformat != LIBRAW_THUMBNAIL_JPEG || !raw.imgdata.thumbnail.thumb) {
        return false;
    }
    const auto* ptr = reinterpret_cast<const uint8_t*>(raw.imgdata.thumbnail.thumb);
    const int64_t tlen = raw.imgdata.thumbnail.tlength;
    if (tlen <= 0 || tlen > 64LL * 1024LL * 1024LL) return false;
    outJpeg.assign(ptr, ptr + static_cast<size_t>(tlen));
    return true;
}

bool FilmEngine::decodeRaw(const std::string& path, int maxDim, bool halfSize,
                           LinearImage& outImg, std::string& outError) {
    LibRaw raw;
    int err = openRawFile(raw,path);
    if (err != LIBRAW_SUCCESS) {
        outError = std::string("LibRaw open failed: ") + libraw_strerror(err);
        return false;
    }

    raw.imgdata.params.use_camera_wb = 1;
    raw.imgdata.params.use_auto_wb = 0;
    raw.imgdata.params.output_color = 1;
    raw.imgdata.params.gamm[0] = 1.0;
    raw.imgdata.params.gamm[1] = 1.0;
    raw.imgdata.params.no_auto_bright = 1;
    raw.imgdata.params.output_bps = 16;
    raw.imgdata.params.half_size = halfSize ? 1 : 0;
    raw.imgdata.params.user_qual = halfSize ? 0 : 3;

    err = raw.unpack();
    if (err != LIBRAW_SUCCESS) {
        outError = std::string("LibRaw unpack failed: ") + libraw_strerror(err);
        return false;
    }
    // Enable LittleCMS2 embedded camera ICC color management when the RAW carries an ICC profile
    if (raw.imgdata.color.profile != nullptr && raw.imgdata.color.profile_length > 0) {
        raw.imgdata.params.camera_profile = const_cast<char*>("embed");
    }
    err = raw.dcraw_process();
    if (err != LIBRAW_SUCCESS) {
        outError = std::string("LibRaw process failed: ") + libraw_strerror(err);
        return false;
    }

    libraw_processed_image_t* mem = raw.dcraw_make_mem_image(&err);
    if (!mem || err != LIBRAW_SUCCESS) {
        outError = std::string("LibRaw mem_image failed: ") + libraw_strerror(err);
        return false;
    }

    const uint64_t expectedBytes = static_cast<uint64_t>(mem->width) * mem->height * 3 * sizeof(uint16_t);
    if (mem->type != LIBRAW_IMAGE_BITMAP || mem->colors != 3 || mem->bits != 16 ||
        mem->width == 0 || mem->height == 0 || mem->data_size < expectedBytes) {
        LibRaw::dcraw_clear_mem(mem);
        outError = "Unsupported LibRaw output format";
        return false;
    }

    const int srcW = mem->width;
    const int srcH = mem->height;
    constexpr uint64_t MAX_IMAGE_PIXELS = 100000000ULL;
    if (static_cast<uint64_t>(srcW) * static_cast<uint64_t>(srcH) > MAX_IMAGE_PIXELS) {
        LibRaw::dcraw_clear_mem(mem);
        outError = "Image dimensions exceed safety limit";
        return false;
    }
    const auto* src16 = reinterpret_cast<const uint16_t*>(mem->data);

    int dstW = srcW;
    int dstH = srcH;
    if (maxDim > 0 && std::max(srcW, srcH) > maxDim) {
        if (srcW >= srcH) {
            dstW = maxDim;
            dstH = std::max(1, static_cast<int>(std::lround(static_cast<double>(srcH) * maxDim / srcW)));
        } else {
            dstH = maxDim;
            dstW = std::max(1, static_cast<int>(std::lround(static_cast<double>(srcW) * maxDim / srcH)));
        }
    }

    outImg.width = dstW;
    outImg.height = dstH;
    outImg.fromRaw = true;
    outImg.lin.resize(static_cast<size_t>(dstW) * dstH * 3);

    if (dstW == srcW && dstH == srcH) {
        const size_t total = static_cast<size_t>(srcW) * srcH * 3;
        for (size_t i = 0; i < total; ++i) {
            outImg.lin[i] = static_cast<uint16_t>((src16[i] + 8) >> 4);
        }
    } else {
        for (int dy = 0; dy < dstH; ++dy) {
            int y0 = static_cast<int>((static_cast<int64_t>(dy) * srcH) / dstH);
            int y1 = std::max(y0 + 1, static_cast<int>((static_cast<int64_t>(dy + 1) * srcH) / dstH));
            uint16_t* dstRow = outImg.lin.data() + static_cast<size_t>(dy) * dstW * 3;
            for (int dx = 0; dx < dstW; ++dx) {
                int x0 = static_cast<int>((static_cast<int64_t>(dx) * srcW) / dstW);
                int x1 = std::max(x0 + 1, static_cast<int>((static_cast<int64_t>(dx + 1) * srcW) / dstW));
                uint64_t sr = 0, sg = 0, sb = 0, cnt = 0;
                for (int sy = y0; sy < y1; ++sy) {
                    const uint16_t* srow = src16 + static_cast<size_t>(sy) * srcW * 3;
                    for (int sx = x0; sx < x1; ++sx) {
                        sr += srow[sx * 3 + 0];
                        sg += srow[sx * 3 + 1];
                        sb += srow[sx * 3 + 2];
                        cnt++;
                    }
                }
                dstRow[dx * 3 + 0] = static_cast<uint16_t>((sr / cnt + 8) >> 4);
                dstRow[dx * 3 + 1] = static_cast<uint16_t>((sg / cnt + 8) >> 4);
                dstRow[dx * 3 + 2] = static_cast<uint16_t>((sb / cnt + 8) >> 4);
            }
        }
    }

    LibRaw::dcraw_clear_mem(mem);

    outImg.autoEv = computeAutoMeterEv(outImg.lin, dstW, dstH);
    outImg.seed = static_cast<uint32_t>(dstW * 7919u ^ dstH * 104729u ^ 12345u);
    return true;
}

bool FilmEngine::fromSrgbRgba(const uint8_t* rgba, int width, int height, LinearImage& outImg,
                             size_t rowStrideBytes,
                             const uint8_t* iccProfile, size_t iccProfileLen) {
    if (!rgba || width <= 0 || height <= 0) return false;
    const uint64_t pixels = static_cast<uint64_t>(width) * static_cast<uint64_t>(height);
    constexpr uint64_t kMaxPixels = (sizeof(void*) == 4) ? 28000000ULL : 100000000ULL;
    if (pixels > kMaxPixels) return false;
    const size_t minStride = static_cast<size_t>(width) * 4u;
    const size_t stride = (rowStrideBytes == 0u) ? minStride : rowStrideBytes;
    if (stride < minStride) return false;
    static const std::array<uint16_t, 256> srgbToLin4096 = []() {
        std::array<uint16_t, 256> tbl{};
        for (int i = 0; i < 256; ++i) {
            tbl[i] = static_cast<uint16_t>(std::lround(srgb8ToLinear(static_cast<uint8_t>(i)) * 4096.f));
        }
        return tbl;
    }();

    // Optional LittleCMS2 ICC -> linear sRGB transform (handles Display P3 / AdobeRGB / ProPhoto wide-gamut photos)
    cmsHPROFILE hIn = nullptr;
    cmsHPROFILE hOut = nullptr;
    cmsHTRANSFORM hXform = nullptr;
    if (iccProfile && iccProfileLen >= 128u && iccProfileLen <= 8u * 1024u * 1024u) {
        hIn = cmsOpenProfileFromMem(iccProfile, static_cast<cmsUInt32Number>(iccProfileLen));
        if (hIn && cmsGetColorSpace(hIn) == cmsSigRgbData) {
            hOut = cmsCreate_sRGBProfile();
            if (hOut) {
                hXform = cmsCreateTransform(hIn, TYPE_RGBA_8, hOut, TYPE_RGBA_8, INTENT_PERCEPTUAL, 0);
            }
        }
    }

    outImg.width = width;
    outImg.height = height;
    outImg.fromRaw = false;
    outImg.lin.resize(static_cast<size_t>(pixels) * 3u);
    if (hXform) {
        std::vector<uint8_t> tmpRow(static_cast<size_t>(width) * 4u);
        for (int y = 0; y < height; ++y) {
            const uint8_t* srow = rgba + static_cast<size_t>(y) * stride;
            cmsDoTransform(hXform, srow, tmpRow.data(), static_cast<cmsUInt32Number>(width));
            uint16_t* drow = outImg.lin.data() + static_cast<size_t>(y) * width * 3u;
            for (int x = 0; x < width; ++x) {
                drow[x * 3 + 0] = srgbToLin4096[tmpRow[x * 4 + 0]];
                drow[x * 3 + 1] = srgbToLin4096[tmpRow[x * 4 + 1]];
                drow[x * 3 + 2] = srgbToLin4096[tmpRow[x * 4 + 2]];
            }
        }
    } else {
        for (int y = 0; y < height; ++y) {
            const uint8_t* srow = rgba + static_cast<size_t>(y) * stride;
            uint16_t* drow = outImg.lin.data() + static_cast<size_t>(y) * width * 3u;
            for (int x = 0; x < width; ++x) {
                drow[x * 3 + 0] = srgbToLin4096[srow[x * 4 + 0]];
                drow[x * 3 + 1] = srgbToLin4096[srow[x * 4 + 1]];
                drow[x * 3 + 2] = srgbToLin4096[srow[x * 4 + 2]];
            }
        }
    }
    if (hXform) cmsDeleteTransform(hXform);
    if (hOut) cmsCloseProfile(hOut);
    if (hIn) cmsCloseProfile(hIn);
    outImg.autoEv = 0.0f;
    outImg.seed = static_cast<uint32_t>(width * 7919u ^ height * 104729u ^ 54321u);
    return true;
}

bool FilmEngine::createDownsampled(const LinearImage& src, int maxDim, LinearImage& outMini) {
    if (src.width <= 0 || src.height <= 0 || src.lin.empty() || maxDim <= 0) return false;
    int dstW = src.width;
    int dstH = src.height;
    if (std::max(src.width, src.height) > maxDim) {
        if (src.width >= src.height) {
            dstW = maxDim;
            dstH = std::max(1, static_cast<int>(std::lround(static_cast<double>(src.height) * maxDim / src.width)));
        } else {
            dstH = maxDim;
            dstW = std::max(1, static_cast<int>(std::lround(static_cast<double>(src.width) * maxDim / src.height)));
        }
    }

    outMini.width = dstW;
    outMini.height = dstH;
    outMini.fromRaw = src.fromRaw;
    outMini.autoEv = src.autoEv;
    outMini.seed = src.seed;
    outMini.lin.resize(static_cast<size_t>(dstW) * dstH * 3);

    for (int dy = 0; dy < dstH; ++dy) {
        int y0 = static_cast<int>((static_cast<int64_t>(dy) * src.height) / dstH);
        int y1 = std::max(y0 + 1, static_cast<int>((static_cast<int64_t>(dy + 1) * src.height) / dstH));
        uint16_t* dstRow = outMini.lin.data() + static_cast<size_t>(dy) * dstW * 3;
        for (int dx = 0; dx < dstW; ++dx) {
            int x0 = static_cast<int>((static_cast<int64_t>(dx) * src.width) / dstW);
            int x1 = std::max(x0 + 1, static_cast<int>((static_cast<int64_t>(dx + 1) * src.width) / dstW));
            uint64_t sr = 0, sg = 0, sb = 0, cnt = 0;
            for (int sy = y0; sy < y1; ++sy) {
                const uint16_t* srow = src.lin.data() + static_cast<size_t>(sy) * src.width * 3;
                for (int sx = x0; sx < x1; ++sx) {
                    sr += srow[sx * 3 + 0];
                    sg += srow[sx * 3 + 1];
                    sb += srow[sx * 3 + 2];
                    cnt++;
                }
            }
            dstRow[dx * 3 + 0] = static_cast<uint16_t>(sr / cnt);
            dstRow[dx * 3 + 1] = static_cast<uint16_t>(sg / cnt);
            dstRow[dx * 3 + 2] = static_cast<uint16_t>(sb / cnt);
        }
    }
    return true;
}

bool FilmEngine::render(const LinearImage& img, const DevelopParams& params, uint8_t* outRgba,
                        size_t rowStrideBytes) const {
    if (!outRgba || img.width <= 0 || img.height <= 0 || img.lin.empty()) return false;

    const int W = img.width;
    const int H = img.height;
    const size_t minStride = static_cast<size_t>(W) * 4u;
    const size_t outStride = (rowStrideBytes == 0u) ? minStride : rowStrideBytes;
    if (outStride < minStride) return false;
    if (static_cast<uint64_t>(W) * static_cast<uint64_t>(H) > 100000000ULL) return false;

    const float origGain = img.fromRaw ? std::exp2(img.autoEv) : 1.0f;

    if (params.bypassOriginal) {
        for (int y = 0; y < H; ++y) {
            const uint16_t* srow = img.lin.data() + static_cast<size_t>(y) * W * 3u;
            uint8_t* drow = outRgba + static_cast<size_t>(y) * outStride;
            for (int x = 0; x < W; ++x) {
                drow[x * 4 + 0] = linearToSrgb8((srow[x * 3 + 0] / 4096.f) * origGain);
                drow[x * 4 + 1] = linearToSrgb8((srow[x * 3 + 1] / 4096.f) * origGain);
                drow[x * 4 + 2] = linearToSrgb8((srow[x * 3 + 2] / 4096.f) * origGain);
                drow[x * 4 + 3] = 255;
            }
        }
        return true;
    }

    const bool useCustomCube = (params.filmIndex < 0) && hasCustomCube();
    const int safeIdx = clampInt(params.filmIndex, 0, BUILTIN_FILM_COUNT - 1);
    const FilmLookSpec& spec = useCustomCube ? kCustomCubeSpec : kLookSpecs[safeIdx];

    if (!useCustomCube && builtinLuts_[safeIdx].empty()) {
        return false;
    }

    // Chemical Push/Pull processing (-2..+3 stops): pushes exposure, deepens contrast, boosts silver grain
    const float push = clampFloat(params.pushStops, -2.0f, 3.0f);
    float totalEv = clampFloat(params.exposureEv, -4.0f, 4.0f) + push * 0.50f;
    if (img.fromRaw) {
        totalEv += spec.slide ? (1.0f + spec.baseEv) : (img.autoEv + spec.baseEv);
    } else {
        totalEv += spec.baseEv * 0.45f;
    }
    const float baseGain = std::exp2(totalEv);

    // Wide-latitude linear white-balance warmth + enlarger CMY green/magenta tint
    const float warm = clampFloat(params.warmth, -1.0f, 1.0f);
    const float tint = clampFloat(params.tint, -1.0f, 1.0f);
    // Optional B&W physical optical color filter (Yellow / Orange / Red / Green)
    float fR = 1.0f, fG = 1.0f, fB = 1.0f;
    if (spec.mono && params.bwFilter != 0) {
        switch (params.bwFilter) {
            case 1: fR = 1.24f; fG = 1.15f; fB = 0.46f; break; // Yellow: crisp clouds
            case 2: fR = 1.42f; fG = 1.02f; fB = 0.28f; break; // Orange: luminous skin, dark sky
            case 3: fR = 1.65f; fG = 0.72f; fB = 0.16f; break; // Red: dramatic black sky
            case 4: fR = 0.62f; fG = 1.45f; fB = 0.72f; break; // Green: rich foliage & portrait depth
            default: break;
        }
    }
    const float wbR = std::max(0.15f, 1.0f + 0.48f * warm + 0.26f * tint);
    const float wbG = std::max(0.15f, 1.0f + 0.03f * warm - 0.34f * tint);
    const float wbB = std::max(0.15f, 1.0f - 0.46f * warm + 0.26f * tint);
    const int64_t mulR = static_cast<int64_t>(baseGain * wbR * fR * 4096.f + 0.5f);
    const int64_t mulG = static_cast<int64_t>(baseGain * wbG * fG * 4096.f + 0.5f);
    const int64_t mulB = static_cast<int64_t>(baseGain * wbB * fB * 4096.f + 0.5f);

    const float halScaleClamped = clampFloat(params.halationScale, 0.f, 3.0f);
    const float halAmount = spec.halation * (halScaleClamped <= 1.f ? halScaleClamped : (1.f + (halScaleClamped - 1.f) * 1.65f));
    const float bloomScaleClamped = clampFloat(params.bloomScale, 0.f, 3.0f);
    const float bloomAmount = 0.85f * bloomScaleClamped;
    const bool doHal = (halAmount > 1e-4f);
    const bool doBloom = (bloomAmount > 1e-4f);
    // Lower effective halation knee smoothly so portraits & daylight highlights bloom naturally above 1.0
    const float effThr = clampFloat(spec.halThr * 0.66f + params.halationThreshold, 0.18f, 1.35f);
    const int halThr = static_cast<int>(effThr * 4096.f);
    const int bloomThr = static_cast<int>(clampFloat(0.28f + params.halationThreshold * 0.4f, 0.10f, 0.85f) * 4096.f);

    const bool isCcd = spec.isCcd;
    const float ccdSmearAmt = isCcd ? (spec.ccdSmear * halScaleClamped) : 0.f;
    const int GW = std::max(16, std::min(W, 180));
    const int GH = std::max(16, std::min(H, static_cast<int>(std::lround(180.0 * H / std::max(1, W)))));
    std::vector<float> glow;
    std::vector<float> bloomGlow;
    std::vector<float> colSmear;

    auto blurGrid2D = [&](std::vector<float>& grid, int passes) {
        std::vector<float> tmp(std::max(GW, GH));
        for (int pass = 0; pass < passes; ++pass) {
            for (int y = 0; y < GH; ++y) {
                float* r = grid.data() + static_cast<size_t>(y) * GW;
                for (int x = 0; x < GW; ++x) {
                    tmp[x] = 0.25f * (r[x > 0 ? x - 1 : 0] + 2.f * r[x] + r[x < GW - 1 ? x + 1 : GW - 1]);
                }
                std::memcpy(r, tmp.data(), sizeof(float) * GW);
            }
            for (int x = 0; x < GW; ++x) {
                for (int y = 0; y < GH; ++y) {
                    tmp[y] = 0.25f * (grid[static_cast<size_t>(y > 0 ? y - 1 : 0) * GW + x]
                                      + 2.f * grid[static_cast<size_t>(y) * GW + x]
                                      + grid[static_cast<size_t>(y < GH - 1 ? y + 1 : GH - 1) * GW + x]);
                }
                for (int y = 0; y < GH; ++y) grid[static_cast<size_t>(y) * GW + x] = tmp[y];
            }
        }
    };

    if (doHal || doBloom || ccdSmearAmt > 1e-4f) {
        if (doHal || ccdSmearAmt > 1e-4f) glow.assign(static_cast<size_t>(GW) * GH, 0.f);
        if (doBloom) bloomGlow.assign(static_cast<size_t>(GW) * GH, 0.f);
        std::vector<int> counts(static_cast<size_t>(GW) * GH, 0);
        if (ccdSmearAmt > 1e-4f) colSmear.assign(GW, 0.f);
        for (int y = 0; y < H; ++y) {
            int gy = (y * GH) / H;
            const uint16_t* row = img.lin.data() + static_cast<size_t>(y) * W * 3;
            for (int x = 0; x < W; ++x) {
                int gx = (x * GW) / W;
                int64_t r = (static_cast<int64_t>(row[x * 3 + 0]) * mulR) >> 12;
                int64_t g = (static_cast<int64_t>(row[x * 3 + 1]) * mulG) >> 12;
                int64_t b = (static_cast<int64_t>(row[x * 3 + 2]) * mulB) >> 12;
                int64_t l = (871 * r + 2929 * g + 296 * b) >> 12;
                size_t cell = static_cast<size_t>(gy) * GW + gx;
                if ((doHal || ccdSmearAmt > 1e-4f) && l > halThr) {
                    float ex = static_cast<float>(l - halThr);
                    glow[cell] += ex;
                    if (ccdSmearAmt > 1e-4f) colSmear[gx] += ex;
                }
                if (doBloom && l > bloomThr) {
                    bloomGlow[cell] += static_cast<float>(l - bloomThr);
                }
                counts[cell]++;
            }
        }
        for (size_t i = 0; i < counts.size(); ++i) {
            if (counts[i] > 0) {
                if (!glow.empty()) glow[i] /= static_cast<float>(counts[i]);
                if (!bloomGlow.empty()) bloomGlow[i] /= static_cast<float>(counts[i]);
            }
        }
        if (ccdSmearAmt > 1e-4f) {
            const float denom = static_cast<float>(std::max(1.0, static_cast<double>(H) * (static_cast<double>(W) / std::max(1, GW))));
            for (int x = 0; x < GW; ++x) {
                colSmear[x] = std::min(colSmear[x] / denom, 1600.f) * ccdSmearAmt;
            }
        }
        if (!glow.empty()) blurGrid2D(glow, 3);
        if (!bloomGlow.empty()) blurGrid2D(bloomGlow, 4);
    }

    const float vigStrength = 0.28f * clampFloat(params.vignetteScale, 0.f, 3.0f);
    std::vector<int> vigX(W), vigY(H);
    for (int x = 0; x < W; ++x) {
        float t = (W > 1) ? (2.f * x / (W - 1) - 1.f) : 0.f;
        vigX[x] = static_cast<int>(vigStrength * t * t * 4096.f);
    }
    for (int y = 0; y < H; ++y) {
        float t = (H > 1) ? (2.f * y / (H - 1) - 1.f) : 0.f;
        vigY[y] = static_cast<int>(vigStrength * t * t * 4096.f);
    }

    const float halR = halAmount * spec.halTint[0];
    const float halG = halAmount * spec.halTint[1];
    const float halB = halAmount * spec.halTint[2];
    const float pushGrainBoost = (push > 0.f) ? (1.0f + 0.36f * push) : (1.0f + 0.12f * push);
    const float rawGrainScale = clampFloat(params.grainScale, 0.f, 3.0f);
    const float grainScaleEff = (rawGrainScale <= 1.f) ? rawGrainScale : (1.f + (rawGrainScale - 1.f) * 2.25f);
    const float grainAmp = spec.grain * 255.f * grainScaleEff * pushGrainBoost * 1.45f;
    const bool doGrain = (grainAmp > 0.05f) && (W >= 240);
    const float gSize = clampFloat(params.grainSize * ((push > 0.f) ? (1.0f + 0.14f * push) : 1.0f), 0.5f, 3.0f);
    const float pushContrast = (push > 0.f) ? (0.14f * push) : (0.10f * push);
    const float intensity = clampFloat(params.intensity, 0.f, 1.f);
    const bool blendOrig = (intensity < 0.995f);
    const bool isMono = spec.mono;
    const int printPaper = clampInt(params.printPaper, 0, 9);
    const uint8_t* cineonLut = useCustomCube ? nullptr : builtinLuts_[safeIdx].data();

    // 6-band selective HSL (Red 0°, Orange/Skin 30°, Yellow 60°, Green 120°, Blue 220°, Purple 295°)
    bool doHsl = false;
    for (int i = 0; i < 18; ++i) {
        if (std::abs(params.hsl[i]) > 1e-3f) { doHsl = true; break; }
    }
    static constexpr float kHslCenters[6] = { 0.f, 32.f, 62.f, 125.f, 220.f, 295.f };
    static constexpr float kHslWidths[6]  = { 34.f, 30.f, 34.f, 58.f, 60.f, 55.f };

    auto applyHsl6 = [&](uint8_t rgb[3]) {
        float rf = rgb[0] * (1.f / 255.f);
        float gf = rgb[1] * (1.f / 255.f);
        float bf = rgb[2] * (1.f / 255.f);
        float cMax = std::max(rf, std::max(gf, bf));
        float cMin = std::min(rf, std::min(gf, bf));
        float delta = cMax - cMin;
        if (delta < 1e-4f) return;
        float hDeg;
        if (cMax == rf)      hDeg = 60.f * std::fmod((gf - bf) / delta + 6.f, 6.f);
        else if (cMax == gf) hDeg = 60.f * ((bf - rf) / delta + 2.f);
        else                 hDeg = 60.f * ((rf - gf) / delta + 4.f);
        float sVal = delta / cMax;
        float vVal = cMax;

        float dH = 0.f, dS = 0.f, dL = 0.f;
        for (int b = 0; b < 6; ++b) {
            float bh = clampFloat(params.hsl[b * 3 + 0], -1.f, 1.f);
            float bs = clampFloat(params.hsl[b * 3 + 1], -1.f, 1.f);
            float bl = clampFloat(params.hsl[b * 3 + 2], -1.f, 1.f);
            if (std::abs(bh) < 1e-3f && std::abs(bs) < 1e-3f && std::abs(bl) < 1e-3f) continue;
            float dist = std::abs(hDeg - kHslCenters[b]);
            if (dist > 180.f) dist = 360.f - dist;
            if (dist >= kHslWidths[b]) continue;
            float t = 1.f - dist / kHslWidths[b];
            float w = t * t * (3.f - 2.f * t);
            dH += bh * w;
            dS += bs * w;
            dL += bl * w;
        }
        if (std::abs(dH) < 1e-4f && std::abs(dS) < 1e-4f && std::abs(dL) < 1e-4f) return;

        // Wide-latitude HSL: +-55 deg hue, true 0% desaturation at -1.0, strong luminance lift/deepen
        float chromaW = clampFloat(sVal * 4.f, 0.f, 1.f);
        hDeg += dH * 55.f * chromaW;
        if (!std::isfinite(hDeg)) return;
        hDeg = std::fmod(hDeg, 360.f);
        if (hDeg < 0.f) hDeg += 360.f;
        sVal = clampFloat(sVal * (1.f + dS), 0.f, 1.f);
        vVal = clampFloat(vVal + dL * 0.45f * chromaW * (0.25f + 0.75f * (1.f - std::abs(2.f * vVal - 1.f))), 0.f, 1.f);

        float c = vVal * sVal;
        float hp = hDeg / 60.f;
        float x = c * (1.f - std::abs(std::fmod(hp, 2.f) - 1.f));
        float m = vVal - c;
        float r1 = 0.f, g1 = 0.f, b1 = 0.f;
        int sec = clampInt(static_cast<int>(hp), 0, 5);
        switch (sec) {
            case 0: r1 = c; g1 = x; b1 = 0; break;
            case 1: r1 = x; g1 = c; b1 = 0; break;
            case 2: r1 = 0; g1 = c; b1 = x; break;
            case 3: r1 = 0; g1 = x; b1 = c; break;
            case 4: r1 = x; g1 = 0; b1 = c; break;
            default: r1 = c; g1 = 0; b1 = x; break;
        }
        rgb[0] = static_cast<uint8_t>(clampInt(static_cast<int>((r1 + m) * 255.f + 0.5f), 0, 255));
        rgb[1] = static_cast<uint8_t>(clampInt(static_cast<int>((g1 + m) * 255.f + 0.5f), 0, 255));
        rgb[2] = static_cast<uint8_t>(clampInt(static_cast<int>((b1 + m) * 255.f + 0.5f), 0, 255));
    };

    // Physical optical light-leak overlay (5 analog styles, screen-blended with organic film waves)
    const int leakStyle = clampInt(params.lightLeakStyle, 0, 5);
    const float leakAmt = (leakStyle > 0) ? clampFloat(params.lightLeakStrength, 0.f, 1.f) : 0.f;
    const bool doLeak = (leakStyle > 0 && leakAmt > 1e-3f);
    const float invW = 1.f / std::max(1, W - 1);
    const float invH = 1.f / std::max(1, H - 1);

    auto applyLightLeak = [&](uint8_t rgb[3], float u, float v) {
        float lr = 0.f, lg = 0.f, lb = 0.f;
        const float wave = 0.86f + 0.14f * std::sin(v * 7.5f + u * 3.2f);
        switch (leakStyle) {
            case 1: { // Warm Edge: classic 35mm right-edge red-orange sprocket leak
                float edge = clampFloat((u - 0.62f) / 0.38f, 0.f, 1.f);
                float core = edge * edge * (0.72f + 0.28f * std::exp(-std::pow((v - 0.42f) / 0.48f, 2.f))) * wave;
                float hot = std::pow(edge, 4.f) * 0.65f;
                lr = (core * 0.92f + hot * 0.98f);
                lg = (core * 0.24f + hot * 0.58f);
                lb = (core * 0.05f + hot * 0.14f);
                break;
            }
            case 2: { // Amber Bottom: bottom cassette warm gold glow
                float bot = clampFloat((v - 0.58f) / 0.42f, 0.f, 1.f);
                float side = std::exp(-std::pow((u - 0.34f) / 0.45f, 2.f));
                float core = bot * bot * (0.55f + 0.55f * side) * wave;
                lr = core * 0.96f;
                lg = core * 0.52f;
                lb = core * 0.10f;
                break;
            }
            case 3: { // Sunset Flare: diagonal warm optical streak from top-left
                float diag = std::exp(-std::pow((u * 0.85f + v * 0.55f - 0.28f) / 0.30f, 2.f));
                float corner = std::exp(-((u * u + v * v) / 0.28f));
                float core = (diag * 0.62f + corner * 0.75f) * wave;
                lr = core * 0.98f;
                lg = core * 0.44f;
                lb = core * 0.12f;
                break;
            }
            case 4: { // Magenta Burn: first-of-roll left edge ruby/magenta burn
                float left = clampFloat((0.36f - u) / 0.36f, 0.f, 1.f);
                float band = std::exp(-std::pow((u - 0.18f) / 0.10f, 2.f)) * 0.55f;
                float core = (left * left * 0.88f + band) * wave;
                lr = core * 0.92f;
                lg = core * 0.14f;
                lb = core * 0.46f;
                break;
            }
            case 5: { // Soft Haze: gentle vintage dual-edge amber mist
                float lE = clampFloat((0.28f - u) / 0.28f, 0.f, 1.f);
                float rE = clampFloat((u - 0.70f) / 0.30f, 0.f, 1.f);
                float core = (lE * lE * 0.48f + rE * rE * 0.58f) * (0.82f + 0.18f * std::cos(v * 5.0f));
                lr = core * 0.95f;
                lg = core * 0.62f;
                lb = core * 0.32f;
                break;
            }
            default: break;
        }
        lr = clampFloat(lr * leakAmt, 0.f, 0.95f);
        lg = clampFloat(lg * leakAmt, 0.f, 0.95f);
        lb = clampFloat(lb * leakAmt, 0.f, 0.95f);
        // Optical Screen blend: preserves shadows gracefully and blooms highlights naturally
        float r0 = rgb[0] * (1.f / 255.f);
        float g0 = rgb[1] * (1.f / 255.f);
        float b0 = rgb[2] * (1.f / 255.f);
        float ro = 1.f - (1.f - r0) * (1.f - lr);
        float go = 1.f - (1.f - g0) * (1.f - lg);
        float bo = 1.f - (1.f - b0) * (1.f - lb);
        rgb[0] = static_cast<uint8_t>(clampInt(static_cast<int>(ro * 255.f + 0.5f), 0, 255));
        rgb[1] = static_cast<uint8_t>(clampInt(static_cast<int>(go * 255.f + 0.5f), 0, 255));
        rgb[2] = static_cast<uint8_t>(clampInt(static_cast<int>(bo * 255.f + 0.5f), 0, 255));
    };

    auto worker = [&](int yStart, int yEnd) {
        for (int y = yStart; y < yEnd; ++y) {
            const uint16_t* srcRow = img.lin.data() + static_cast<size_t>(y) * W * 3;
            uint8_t* dstRow = outRgba + static_cast<size_t>(y) * outStride;
            const int vy = 4096 - vigY[y];

            float gyf = (static_cast<float>(y) + 0.5f) * GH / H - 0.5f;
            int gy0 = clampInt(static_cast<int>(std::floor(gyf)), 0, GH - 1);
            int gy1 = std::min(gy0 + 1, GH - 1);
            float fy = clampFloat(gyf - gy0, 0.f, 1.f);
            const uint32_t grainY = static_cast<uint32_t>(y / gSize);

            for (int x = 0; x < W; ++x) {
                int64_t r = (static_cast<int64_t>(srcRow[x * 3 + 0]) * mulR) >> 12;
                int64_t g = (static_cast<int64_t>(srcRow[x * 3 + 1]) * mulG) >> 12;
                int64_t b = (static_cast<int64_t>(srcRow[x * 3 + 2]) * mulB) >> 12;

                int64_t vig = std::max<int64_t>(160, vy - vigX[x]);
                int vr = static_cast<int>(std::min<int64_t>((r * vig) >> 12, 10000000));
                int vg = static_cast<int>(std::min<int64_t>((g * vig) >> 12, 10000000));
                int vb = static_cast<int>(std::min<int64_t>((b * vig) >> 12, 10000000));

                if (doHal || doBloom || ccdSmearAmt > 1e-4f) {
                    float gxf = (static_cast<float>(x) + 0.5f) * GW / W - 0.5f;
                    int gx0 = clampInt(static_cast<int>(std::floor(gxf)), 0, GW - 1);
                    int gx1 = std::min(gx0 + 1, GW - 1);
                    float fx = clampFloat(gxf - gx0, 0.f, 1.f);

                    // Optical Bloom (independent gentle shoulder grid — never dead on daylight photos)
                    if (doBloom && !bloomGlow.empty()) {
                        float b00 = bloomGlow[static_cast<size_t>(gy0) * GW + gx0];
                        float b10 = bloomGlow[static_cast<size_t>(gy0) * GW + gx1];
                        float b01 = bloomGlow[static_cast<size_t>(gy1) * GW + gx0];
                        float b11 = bloomGlow[static_cast<size_t>(gy1) * GW + gx1];
                        float bVal = (b00 * (1.f - fx) + b10 * fx) * (1.f - fy)
                                   + (b01 * (1.f - fx) + b11 * fx) * fy;
                        int bl = static_cast<int>(bVal * bloomAmount);
                        vr += bl;
                        vg += bl;
                        vb += bl;
                    }

                    // Physical Halation (film red-orange scatter) or CCD Blooming + Vertical Smear
                    if ((doHal || ccdSmearAmt > 1e-4f) && !glow.empty()) {
                        float g00 = glow[static_cast<size_t>(gy0) * GW + gx0];
                        float g10 = glow[static_cast<size_t>(gy0) * GW + gx1];
                        float g01 = glow[static_cast<size_t>(gy1) * GW + gx0];
                        float g11 = glow[static_cast<size_t>(gy1) * GW + gx1];
                        float rawGlow = (g00 * (1.f - fx) + g10 * fx) * (1.f - fy)
                                      + (g01 * (1.f - fx) + g11 * fx) * fy;
                        if (doHal) {
                            int own = ((871 * r + 2929 * g + 296 * b) >> 12) - halThr;
                            float hVal = (own > 0) ? std::max(0.f, rawGlow - static_cast<float>(own)) : rawGlow;
                            vr += static_cast<int>(hVal * halR);
                            vg += static_cast<int>(hVal * halG);
                            vb += static_cast<int>(hVal * halB);
                        }
                        if (ccdSmearAmt > 1e-4f) {
                            float sm = colSmear[gx0] * (1.f - fx) + colSmear[gx1] * fx;
                            int smi = static_cast<int>(sm);
                            vr = std::min(vr + smi, 20000000);
                            vg = std::min(vg + smi, 20000000);
                            vb = std::min(vb + static_cast<int>(sm * 1.12f), 20000000);
                        }
                    }
                    vr = clampInt(vr, 0, 20000000);
                    vg = clampInt(vg, 0, 20000000);
                    vb = clampInt(vb, 0, 20000000);
                }

                uint8_t rgb[3];
                if (!useCustomCube) {
                    int pr = cinPos(cinTable_, vr);
                    int pg = cinPos(cinTable_, vg);
                    int pb = cinPos(cinTable_, vb);
                    lutApplyCineon33(cineonLut, pr, pg, pb, rgb);
                } else {
                    auto softSrgb = [](int v4096) -> float {
                        float lin = std::max(0.f, static_cast<float>(v4096) / 4096.f);
                        float mapped = lin / (1.f + 0.18f * lin) * 1.18f;
                        mapped = clampFloat(mapped, 0.f, 1.f);
                        return (mapped <= 0.0031308f) ? (mapped * 12.92f)
                                                      : (1.055f * std::pow(mapped, 1.f / 2.4f) - 0.055f);
                    };
                    lutApplyCubeFloat(customCube_, softSrgb(vr), softSrgb(vg), softSrgb(vb), rgb);
                }

                if (std::abs(pushContrast) > 1e-3f) {
                    for (int c = 0; c < 3; ++c) {
                        float x = rgb[c] / 255.f;
                        float s = x * x * (3.f - 2.f * x);
                        float yv = clampFloat(x + (s - x) * pushContrast, 0.f, 1.f);
                        rgb[c] = static_cast<uint8_t>(clampInt(static_cast<int>(yv * 255.f + 0.5f), 0, 255));
                    }
                }

                if (printPaper != 0) {
                    applyPrintPaper(rgb, printPaper);
                }

                if (doHsl && !isMono) {
                    applyHsl6(rgb);
                }

                if (doLeak) {
                    applyLightLeak(rgb, x * invW, y * invH);
                }

                if (doGrain) {
                    const uint32_t grainSeed = (params.frameSeed != 0u) ? params.frameSeed : img.seed;
                    int l = (rgb[0] * 77 + rgb[1] * 150 + rgb[2] * 29) >> 8;
                    uint32_t grainX = static_cast<uint32_t>(x / gSize);
                    float nLuma = hashGrain(grainX, grainY, grainSeed);
                    if (isCcd) {
                        // Authentic CCD electronic noise: shadow-weighted dark-current R/B chroma + fine read noise
                        float shadowW = 0.25f + 0.95f * (1.f - l / 255.f) * (1.f - l / 255.f);
                        int dg = static_cast<int>(nLuma * grainAmp * shadowW * 1.55f);
                        float nCr = hashGrain(grainX, grainY, grainSeed ^ 0x9E3779B9u);
                        float nCb = hashGrain(grainX, grainY, grainSeed ^ 0x85EBCA6Bu);
                        float cAmp = grainAmp * shadowW * spec.ccdChromaNoise * 0.95f;
                        rgb[0] = static_cast<uint8_t>(clampInt(static_cast<int>(rgb[0]) + dg + static_cast<int>(nCr * cAmp), 0, 255));
                        rgb[1] = static_cast<uint8_t>(clampInt(static_cast<int>(rgb[1]) + dg, 0, 255));
                        rgb[2] = static_cast<uint8_t>(clampInt(static_cast<int>(rgb[2]) + dg + static_cast<int>(nCb * cAmp), 0, 255));
                    } else {
                        float weight = static_cast<float>(l * (255 - l)) / 16256.f;
                        int dg = static_cast<int>(nLuma * grainAmp * weight * 2.2f);
                        if (isMono) {
                            int v = clampInt(static_cast<int>(rgb[0]) + dg, 0, 255);
                            rgb[0] = rgb[1] = rgb[2] = static_cast<uint8_t>(v);
                        } else {
                            float nChroma = hashGrain(grainX, grainY, grainSeed ^ 0x9E3779B9u);
                            int dc = static_cast<int>(nChroma * grainAmp * weight * 0.45f);
                            rgb[0] = static_cast<uint8_t>(clampInt(static_cast<int>(rgb[0]) + dg + dc, 0, 255));
                            rgb[1] = static_cast<uint8_t>(clampInt(static_cast<int>(rgb[1]) + dg, 0, 255));
                            rgb[2] = static_cast<uint8_t>(clampInt(static_cast<int>(rgb[2]) + dg - dc, 0, 255));
                        }
                    }
                }

                if (blendOrig) {
                    uint8_t or0 = linearToSrgb8((srcRow[x * 3 + 0] / 4096.f) * origGain);
                    uint8_t or1 = linearToSrgb8((srcRow[x * 3 + 1] / 4096.f) * origGain);
                    uint8_t or2 = linearToSrgb8((srcRow[x * 3 + 2] / 4096.f) * origGain);
                    float inv = 1.f - intensity;
                    rgb[0] = static_cast<uint8_t>(clampInt(static_cast<int>(or0 * inv + rgb[0] * intensity + 0.5f), 0, 255));
                    rgb[1] = static_cast<uint8_t>(clampInt(static_cast<int>(or1 * inv + rgb[1] * intensity + 0.5f), 0, 255));
                    rgb[2] = static_cast<uint8_t>(clampInt(static_cast<int>(or2 * inv + rgb[2] * intensity + 0.5f), 0, 255));
                }

                dstRow[x * 4 + 0] = rgb[0];
                dstRow[x * 4 + 1] = rgb[1];
                dstRow[x * 4 + 2] = rgb[2];
                dstRow[x * 4 + 3] = 255;
            }
        }
    };

    // Execute via reusable C++17 worker pool (zero per-frame std::thread spawn/join overhead)
    parallelFor(0, H, 64, worker);

    // Early-2000s CCD ISP micro-edge sharpening pass (3x3 unsharp mask using 3-row rolling buffer)
    if (isCcd && spec.ccdSharpen > 1e-3f && W >= 320 && H >= 240 && intensity > 0.05f) {
        const float amt = spec.ccdSharpen * intensity;
        const size_t rowBytes = static_cast<size_t>(W) * 4u;
        std::vector<uint8_t> prevRow(rowBytes);
        std::vector<uint8_t> currRow(rowBytes);
        std::vector<uint8_t> nextRow(rowBytes);
        std::memcpy(prevRow.data(), outRgba, rowBytes);
        std::memcpy(currRow.data(), outRgba + outStride, rowBytes);
        for (int y = 1; y < H - 1; ++y) {
            std::memcpy(nextRow.data(), outRgba + static_cast<size_t>(y + 1) * outStride, rowBytes);
            uint8_t* dst = outRgba + static_cast<size_t>(y) * outStride;
            for (int x = 1; x < W - 1; ++x) {
                const int o = x * 4;
                for (int c = 0; c < 3; ++c) {
                    int center = currRow[o + c];
                    int avg = (prevRow[o + c] + nextRow[o + c] + currRow[o - 4 + c] + currRow[o + 4 + c]) >> 2;
                    int diff = center - avg;
                    if (std::abs(diff) > 3) {
                        dst[o + c] = static_cast<uint8_t>(clampInt(center + static_cast<int>(diff * amt), 0, 255));
                    }
                }
            }
            prevRow.swap(currRow);
            currRow.swap(nextRow);
        }
    }

    return true;
}

} // namespace lx3
