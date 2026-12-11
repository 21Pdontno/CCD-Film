#include "film_engine.h"

#include <algorithm>
#include <cmath>
#include <cstring>
#include <sstream>
#include <thread>

#include "libraw/libraw.h"

namespace lx3 {

namespace {

constexpr float PI_F = 3.14159265358979323846f;
constexpr float CIN_BLACK = 0.0108f;

// 26 built-in physical film specs:
// 0..8   : SpektraFilm spectral profiles (.tab)
// 9..14  : M-Film native classic profiles (LOOK*.LUT)
// 15..25 : Analytically baked physical profiles (Classic Chrome, Vision3, Classic Neg, C200, etc.)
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
    // 11: Kodak Portra 400 Classic Warm (M-Film LOOK00)
    {"portra_classic", false, 0.30f, 0.40f, 0.97f, {1.0f, 0.28f, 0.06f}, 0.014f, 0.95f, false},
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
    {"doublex5222",   false, 0.00f, 0.24f, 0.92f, {1.0f, 0.28f, 0.06f}, 0.030f, 1.25f, true},
};

const FilmLookSpec kCustomCubeSpec = {
    "custom_cube", false, 0.0f, 0.28f, 0.94f, {1.0f, 0.28f, 0.06f}, 0.015f, 1.0f, false
};

inline int clampInt(int v, int lo, int hi) {
    return v < lo ? lo : (v > hi ? hi : v);
}

inline float clampFloat(float v, float lo, float hi) {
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

inline void lutApplyCubeFloat(const CustomCubeLut& cube, float r, float g, float b, uint8_t out[3]) {
    const int N = cube.size;
    float nr = (r - cube.domainMin[0]) / std::max(1e-6f, cube.domainMax[0] - cube.domainMin[0]);
    float ng = (g - cube.domainMin[1]) / std::max(1e-6f, cube.domainMax[1] - cube.domainMin[1]);
    float nb = (b - cube.domainMin[2]) / std::max(1e-6f, cube.domainMax[2] - cube.domainMin[2]);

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
            // Kodak Portra Endura: creamy warm highlights, soft skin midtones, gentle black floor
            r = r * 1.028f + 0.012f * (1.f - r);
            g = g * 1.005f + 0.008f * (1.f - g);
            b = b * 0.962f + 0.010f * (1.f - b);
            break;
        }
        case 2: {
            // Kodak Supra Endura: punchy commercial contrast, vivid clean chroma
            r = r * 0.80f + sCurve(r) * 0.20f;
            g = g * 0.80f + sCurve(g) * 0.20f;
            b = b * 0.80f + sCurve(b) * 0.20f;
            float l = 0.299f * r + 0.587f * g + 0.114f * b;
            r = l + (r - l) * 1.10f;
            g = l + (g - l) * 1.10f;
            b = l + (b - l) * 1.10f;
            break;
        }
        case 3: {
            // Kodak Endura Metallic: crisp metallic highlight sheen, deep rich blacks, cool lustre
            r = r * 0.68f + sCurve(r) * 0.32f;
            g = g * 0.68f + sCurve(g) * 0.32f;
            b = b * 0.66f + sCurve(b) * 0.34f;
            float hi = r * g * b;
            r = r * 0.985f + 0.030f * hi;
            g = g * 0.995f + 0.032f * hi;
            b = b * 1.020f + 0.040f * hi;
            break;
        }
        case 4: {
            // Fuji Crystal Archive: pure crisp whites, cool cyan-green shadow depth
            r = r * 0.982f;
            g = g * 1.016f + 0.009f * (1.f - g) * (1.f - g);
            b = b * 1.026f + 0.014f * (1.f - b) * (1.f - b);
            break;
        }
        case 5: {
            // Fuji Deep Matte: velvety low-contrast editorial matte, lifted black floor, gentle highlight roll
            r = 0.048f + r * 0.885f;
            g = 0.046f + g * 0.885f;
            b = 0.050f + b * 0.880f;
            float l = 0.299f * r + 0.587f * g + 0.114f * b;
            r = l + (r - l) * 0.92f;
            g = l + (g - l) * 0.92f;
            b = l + (b - l) * 0.92f;
            break;
        }
        case 6: {
            // Kodak Vision 2383: classic Hollywood print film, teal shadow split, warm golden highlights
            r = r * 0.72f + sCurve(r) * 0.28f;
            g = g * 0.75f + sCurve(g) * 0.25f;
            b = b * 0.75f + sCurve(b) * 0.25f;
            float shadow = (1.f - r) * (1.f - g);
            float hi = r * g;
            r = r + 0.032f * hi - 0.024f * shadow;
            g = g + 0.010f * shadow;
            b = b + 0.034f * shadow - 0.024f * hi;
            break;
        }
        case 7: {
            // Kodak Vision 2393: high-contrast theatrical print, deep crushed blacks & dramatic richness
            r = r * 0.56f + sCurve(r) * 0.44f;
            g = g * 0.58f + sCurve(g) * 0.42f;
            b = b * 0.58f + sCurve(b) * 0.42f;
            float shadow = (1.f - r) * (1.f - g);
            float hi = r * g;
            r = r * 0.99f + 0.036f * hi - 0.022f * shadow;
            b = b * 0.99f + 0.028f * shadow - 0.026f * hi;
            break;
        }
        case 8: {
            // Fuji Eterna 3513DI: Japanese cinema print, soft shoulder roll, subtle cyan shadows & delicate skin
            r = 0.020f + (r * 0.84f + sCurve(r) * 0.16f) * 0.94f;
            g = 0.024f + (g * 0.84f + sCurve(g) * 0.16f) * 0.95f;
            b = 0.028f + (b * 0.84f + sCurve(b) * 0.16f) * 0.93f;
            float shadow = (1.f - r) * (1.f - g);
            r -= 0.018f * shadow;
            g += 0.014f * shadow;
            b += 0.022f * shadow;
            break;
        }
        case 9: {
            // Ilford Warmtone FB (Fiber Base): warm ivory paper base & rich sepia-brown silver shadows
            r = 0.022f + r * 0.965f + 0.028f * r * (1.f - r);
            g = 0.018f + g * 0.945f + 0.012f * g * (1.f - g);
            b = 0.012f + b * 0.875f;
            break;
        }
        default:
            break;
    }

    rgb[0] = static_cast<uint8_t>(clampInt(static_cast<int>(r * 255.f + 0.5f), 0, 255));
    rgb[1] = static_cast<uint8_t>(clampInt(static_cast<int>(g * 255.f + 0.5f), 0, 255));
    rgb[2] = static_cast<uint8_t>(clampInt(static_cast<int>(b * 255.f + 0.5f), 0, 255));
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
    // 16: Kodak Vision3 500T — tungsten cinema, teal shadows, warm skin/highlights
    {
        const HueOp ops[3] = {{5, 4, 0.18f, 1.05f}, {3, 4, 0.20f, 0.92f}, {1, 0, 0.08f, 1.08f}};
        const float c[3] = {0.188f, 0.182f, 0.175f}, p[3] = {-0.10f, -0.02f, 0.06f};
        const float bl[3] = {0.014f, 0.028f, 0.038f}, wh[3] = {0.975f, 0.960f, 0.925f};
        bakePhysicalLut(builtinLuts_[16], 0.98f, c, p, bl, wh, ops, 3);
    }
    // 17: Fuji Classic Neg (NC) — punchy street contrast, cool cyan shadows, earthy amber-red midtones
    {
        const HueOp ops[3] = {{3, 4, 0.26f, 0.86f}, {1, 0, 0.14f, 1.06f}, {5, 4, 0.16f, 0.90f}};
        const float c[3] = {0.222f, 0.215f, 0.205f}, p[3] = {-0.14f, -0.02f, 0.12f};
        const float bl[3] = {0.015f, 0.028f, 0.034f}, wh[3] = {0.975f, 0.960f, 0.935f};
        bakePhysicalLut(builtinLuts_[17], 0.92f, c, p, bl, wh, ops, 3);
    }
    // 18: Fujicolor C200 — airy Japanese consumer negative, gentle green-mint shadows
    {
        const HueOp ops[3] = {{3, 4, 0.15f, 1.02f}, {2, 3, 0.08f, 0.94f}, {0, 1, 0.05f, 0.98f}};
        const float c[3] = {0.174f, 0.178f, 0.172f}, p[3] = {0.02f, -0.08f, 0.02f};
        const float bl[3] = {0.024f, 0.034f, 0.030f}, wh[3] = {0.965f, 0.972f, 0.955f};
        bakePhysicalLut(builtinLuts_[18], 1.02f, c, p, bl, wh, ops, 3);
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
    // 21: CineStill 400D — warm daylight motion picture stock with clean skin & red halation
    {
        const HueOp ops[2] = {{1, 0, 0.08f, 1.06f}, {4, 5, 0.10f, 0.96f}};
        const float c[3] = {0.178f, 0.176f, 0.170f}, p[3] = {-0.12f, -0.03f, 0.08f};
        const float bl[3] = {0.024f, 0.026f, 0.032f}, wh[3] = {0.978f, 0.962f, 0.932f};
        bakePhysicalLut(builtinLuts_[21], 1.00f, c, p, bl, wh, ops, 2);
    }
    // 22: Kodak Vision3 250D — Hollywood daylight cinema, wide latitude, creamy highlights
    {
        const HueOp ops[3] = {{1, 0, 0.06f, 1.04f}, {3, 2, 0.10f, 0.92f}, {5, 4, 0.12f, 0.94f}};
        const float c[3] = {0.162f, 0.162f, 0.158f}, p[3] = {-0.08f, 0.00f, 0.06f};
        const float bl[3] = {0.026f, 0.028f, 0.032f}, wh[3] = {0.968f, 0.958f, 0.938f};
        bakePhysicalLut(builtinLuts_[22], 0.94f, c, p, bl, wh, ops, 3);
    }
    // 23: Agfa Vista 200 — iconic punchy reds & crisp European contrast
    {
        const HueOp ops[3] = {{0, 1, 0.08f, 1.22f}, {1, 0, 0.10f, 1.12f}, {3, 4, 0.12f, 0.92f}};
        const float c[3] = {0.198f, 0.192f, 0.186f}, p[3] = {-0.14f, 0.00f, 0.08f};
        const float bl[3] = {0.020f, 0.022f, 0.026f}, wh[3] = {0.980f, 0.964f, 0.940f};
        bakePhysicalLut(builtinLuts_[23], 1.12f, c, p, bl, wh, ops, 3);
    }
    // 24: Fujifilm Acros 100 — orthopanchromatic fine-grain B&W, deep rich blacks, luminous skin
    {
        const float mix[3] = {0.26f, 0.62f, 0.12f};
        bakeMonoLut(builtinLuts_[24], mix, 0.215f, -0.02f, 0.012f, 0.982f);
    }
    // 25: Kodak Double-X 5222 — classic cinema B&W, silvery midtones, dramatic shadow falloff
    {
        const float mix[3] = {0.36f, 0.50f, 0.14f};
        bakeMonoLut(builtinLuts_[25], mix, 0.225f, 0.06f, 0.016f, 0.975f);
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

    CustomCubeLut parsed;
    parsed.title = "Custom LUT";

    std::istringstream iss(std::string(text, len));
    std::string line;
    while (std::getline(iss, line)) {
        auto hashPos = line.find('#');
        if (hashPos != std::string::npos) line.resize(hashPos);
        size_t start = line.find_first_not_of(" \t\r\n");
        if (start == std::string::npos) continue;
        std::string trimmed = line.substr(start);

        if (trimmed.rfind("TITLE", 0) == 0) {
            auto q1 = trimmed.find('"');
            auto q2 = trimmed.rfind('"');
            if (q1 != std::string::npos && q2 != std::string::npos && q2 > q1) {
                parsed.title = trimmed.substr(q1 + 1, q2 - q1 - 1);
            }
            continue;
        }
        if (trimmed.rfind("LUT_3D_SIZE", 0) == 0) {
            std::istringstream ls(trimmed.substr(11));
            ls >> parsed.size;
            if (parsed.size < 2 || parsed.size > 65) {
                outError = "Unsupported LUT_3D_SIZE (expected 2..65)";
                return false;
            }
            parsed.data.reserve(static_cast<size_t>(parsed.size) * parsed.size * parsed.size * 3);
            continue;
        }
        if (trimmed.rfind("DOMAIN_MIN", 0) == 0) {
            std::istringstream ls(trimmed.substr(10));
            ls >> parsed.domainMin[0] >> parsed.domainMin[1] >> parsed.domainMin[2];
            continue;
        }
        if (trimmed.rfind("DOMAIN_MAX", 0) == 0) {
            std::istringstream ls(trimmed.substr(10));
            ls >> parsed.domainMax[0] >> parsed.domainMax[1] >> parsed.domainMax[2];
            continue;
        }
        if (trimmed.rfind("LUT_1D_SIZE", 0) == 0) {
            outError = "1D .cube LUT is not supported; please import a 3D .cube LUT";
            return false;
        }

        float r = 0.f, g = 0.f, b = 0.f;
        std::istringstream ls(trimmed);
        if (ls >> r >> g >> b) {
            parsed.data.push_back(r);
            parsed.data.push_back(g);
            parsed.data.push_back(b);
        }
    }

    if (parsed.size < 2) {
        outError = "Missing LUT_3D_SIZE in .cube file";
        return false;
    }
    const size_t expectedFloats = static_cast<size_t>(parsed.size) * parsed.size * parsed.size * 3;
    if (parsed.data.size() != expectedFloats) {
        outError = "Unexpected entry count in .cube file";
        return false;
    }

    customCube_ = std::move(parsed);
    outTitle = customCube_.title;
    return true;
}

const FilmLookSpec& FilmEngine::getLookSpec(int index) {
    if (index >= 0 && index < BUILTIN_FILM_COUNT) return kLookSpecs[index];
    return kCustomCubeSpec;
}

bool FilmEngine::extractRawThumb(const std::string& path, std::vector<uint8_t>& outJpeg) {
    LibRaw raw;
    if (raw.open_file(path.c_str()) != LIBRAW_SUCCESS) return false;
    if (raw.unpack_thumb() != LIBRAW_SUCCESS) return false;
    if (raw.imgdata.thumbnail.tformat != LIBRAW_THUMBNAIL_JPEG || !raw.imgdata.thumbnail.thumb) {
        return false;
    }
    const auto* ptr = reinterpret_cast<const uint8_t*>(raw.imgdata.thumbnail.thumb);
    outJpeg.assign(ptr, ptr + raw.imgdata.thumbnail.tlength);
    return true;
}

bool FilmEngine::decodeRaw(const std::string& path, int maxDim, bool halfSize,
                           LinearImage& outImg, std::string& outError) {
    LibRaw raw;
    int err = raw.open_file(path.c_str());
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

    const size_t expectedBytes = static_cast<size_t>(mem->width) * mem->height * 3 * sizeof(uint16_t);
    if (mem->type != LIBRAW_IMAGE_BITMAP || mem->colors != 3 || mem->bits != 16 ||
        mem->width == 0 || mem->height == 0 || mem->data_size < expectedBytes) {
        LibRaw::dcraw_clear_mem(mem);
        outError = "Unsupported LibRaw output format";
        return false;
    }

    const int srcW = mem->width;
    const int srcH = mem->height;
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
            int y0 = (dy * srcH) / dstH;
            int y1 = std::max(y0 + 1, ((dy + 1) * srcH) / dstH);
            uint16_t* dstRow = outImg.lin.data() + static_cast<size_t>(dy) * dstW * 3;
            for (int dx = 0; dx < dstW; ++dx) {
                int x0 = (dx * srcW) / dstW;
                int x1 = std::max(x0 + 1, ((dx + 1) * srcW) / dstW);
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

bool FilmEngine::fromSrgbRgba(const uint8_t* rgba, int width, int height, LinearImage& outImg) {
    if (!rgba || width <= 0 || height <= 0) return false;
    static const std::array<uint16_t, 256> srgbToLin4096 = []() {
        std::array<uint16_t, 256> tbl{};
        for (int i = 0; i < 256; ++i) {
            tbl[i] = static_cast<uint16_t>(std::lround(srgb8ToLinear(static_cast<uint8_t>(i)) * 4096.f));
        }
        return tbl;
    }();

    outImg.width = width;
    outImg.height = height;
    outImg.fromRaw = false;
    outImg.lin.resize(static_cast<size_t>(width) * height * 3);
    const size_t n = static_cast<size_t>(width) * height;
    for (size_t i = 0; i < n; ++i) {
        outImg.lin[i * 3 + 0] = srgbToLin4096[rgba[i * 4 + 0]];
        outImg.lin[i * 3 + 1] = srgbToLin4096[rgba[i * 4 + 1]];
        outImg.lin[i * 3 + 2] = srgbToLin4096[rgba[i * 4 + 2]];
    }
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
        int y0 = (dy * src.height) / dstH;
        int y1 = std::max(y0 + 1, ((dy + 1) * src.height) / dstH);
        uint16_t* dstRow = outMini.lin.data() + static_cast<size_t>(dy) * dstW * 3;
        for (int dx = 0; dx < dstW; ++dx) {
            int x0 = (dx * src.width) / dstW;
            int x1 = std::max(x0 + 1, ((dx + 1) * src.width) / dstW);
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

bool FilmEngine::render(const LinearImage& img, const DevelopParams& params, uint8_t* outRgba) const {
    if (!outRgba || img.width <= 0 || img.height <= 0 || img.lin.empty()) return false;

    const int W = img.width;
    const int H = img.height;

    const float origGain = img.fromRaw ? std::exp2(img.autoEv) : 1.0f;

    if (params.bypassOriginal) {
        const size_t n = static_cast<size_t>(W) * H;
        for (size_t i = 0; i < n; ++i) {
            outRgba[i * 4 + 0] = linearToSrgb8((img.lin[i * 3 + 0] / 4096.f) * origGain);
            outRgba[i * 4 + 1] = linearToSrgb8((img.lin[i * 3 + 1] / 4096.f) * origGain);
            outRgba[i * 4 + 2] = linearToSrgb8((img.lin[i * 3 + 2] / 4096.f) * origGain);
            outRgba[i * 4 + 3] = 255;
        }
        return true;
    }

    const bool useCustomCube = (params.filmIndex < 0) && hasCustomCube();
    const int safeIdx = clampInt(params.filmIndex, 0, BUILTIN_FILM_COUNT - 1);
    const FilmLookSpec& spec = useCustomCube ? kCustomCubeSpec : kLookSpecs[safeIdx];

    if (!useCustomCube && builtinLuts_[safeIdx].empty()) {
        return false;
    }

    // Chemical Push/Pull processing (-1..+3 stops): pushes exposure, deepens contrast, boosts silver grain
    const float push = clampFloat(params.pushStops, -1.0f, 3.0f);
    float totalEv = clampFloat(params.exposureEv, -4.0f, 4.0f) + push * 0.45f;
    if (img.fromRaw) {
        totalEv += spec.slide ? (1.0f + spec.baseEv) : (img.autoEv + spec.baseEv);
    } else {
        totalEv += spec.baseEv * 0.45f;
    }
    const float baseGain = std::exp2(totalEv);

    // Physical linear white-balance warmth + enlarger CMY green/magenta tint
    const float warm = clampFloat(params.warmth, -1.0f, 1.0f);
    const float tint = clampFloat(params.tint, -1.0f, 1.0f);
    // Optional B&W physical optical color filter (Yellow / Orange / Red / Green)
    float fR = 1.0f, fG = 1.0f, fB = 1.0f;
    if (spec.mono && params.bwFilter != 0) {
        switch (params.bwFilter) {
            case 1: fR = 1.18f; fG = 1.12f; fB = 0.55f; break; // Yellow: crisp clouds
            case 2: fR = 1.32f; fG = 1.02f; fB = 0.36f; break; // Orange: luminous skin, dark sky
            case 3: fR = 1.50f; fG = 0.80f; fB = 0.22f; break; // Red: dramatic black sky
            case 4: fR = 0.72f; fG = 1.32f; fB = 0.78f; break; // Green: rich foliage & portrait depth
            default: break;
        }
    }
    const int64_t mulR = static_cast<int64_t>(baseGain * (1.0f + 0.16f * warm + 0.08f * tint) * fR * 4096.f + 0.5f);
    const int64_t mulG = static_cast<int64_t>(baseGain * (1.0f + 0.02f * warm - 0.12f * tint) * fG * 4096.f + 0.5f);
    const int64_t mulB = static_cast<int64_t>(baseGain * (1.0f - 0.16f * warm + 0.08f * tint) * fB * 4096.f + 0.5f);

    const float halAmount = spec.halation * clampFloat(params.halationScale, 0.f, 2.5f);
    const float bloomAmount = 0.35f * clampFloat(params.bloomScale, 0.f, 2.0f);
    const bool doGlowGrid = (halAmount > 1e-4f) || (bloomAmount > 1e-4f);
    const float effThr = clampFloat(spec.halThr + params.halationThreshold, 0.45f, 1.40f);
    const int halThr = static_cast<int>(effThr * 4096.f);

    const int GW = std::max(16, std::min(W, 180));
    const int GH = std::max(16, std::min(H, static_cast<int>(std::lround(180.0 * H / std::max(1, W)))));
    std::vector<float> glow;

    if (doGlowGrid) {
        glow.assign(static_cast<size_t>(GW) * GH, 0.f);
        std::vector<int> counts(static_cast<size_t>(GW) * GH, 0);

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
                if (l > halThr) glow[cell] += static_cast<float>(l - halThr);
                counts[cell]++;
            }
        }
        for (size_t i = 0; i < glow.size(); ++i) {
            if (counts[i] > 0) glow[i] /= static_cast<float>(counts[i]);
        }

        std::vector<float> tmp(std::max(GW, GH));
        const int blurPasses = (bloomAmount > 0.1f) ? 3 : 2;
        for (int pass = 0; pass < blurPasses; ++pass) {
            for (int y = 0; y < GH; ++y) {
                float* r = glow.data() + static_cast<size_t>(y) * GW;
                for (int x = 0; x < GW; ++x) {
                    tmp[x] = 0.25f * (r[x > 0 ? x - 1 : 0] + 2.f * r[x] + r[x < GW - 1 ? x + 1 : GW - 1]);
                }
                std::memcpy(r, tmp.data(), sizeof(float) * GW);
            }
            for (int x = 0; x < GW; ++x) {
                for (int y = 0; y < GH; ++y) {
                    tmp[y] = 0.25f * (glow[static_cast<size_t>(y > 0 ? y - 1 : 0) * GW + x]
                                      + 2.f * glow[static_cast<size_t>(y) * GW + x]
                                      + glow[static_cast<size_t>(y < GH - 1 ? y + 1 : GH - 1) * GW + x]);
                }
                for (int y = 0; y < GH; ++y) glow[static_cast<size_t>(y) * GW + x] = tmp[y];
            }
        }
    }

    const float vigStrength = 0.06f * clampFloat(params.vignetteScale, 0.f, 2.5f);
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
    const float pushGrainBoost = (push > 0.f) ? (1.0f + 0.32f * push) : (1.0f + 0.15f * push);
    const float grainAmp = spec.grain * 255.f * clampFloat(params.grainScale, 0.f, 2.5f) * pushGrainBoost;
    const bool doGrain = (grainAmp > 0.05f) && (W >= 240);
    const float gSize = clampFloat(params.grainSize * ((push > 0.f) ? (1.0f + 0.12f * push) : 1.0f), 0.5f, 2.5f);
    const float pushContrast = (push > 0.f) ? (0.14f * push) : (0.10f * push);
    const float intensity = clampFloat(params.intensity, 0.f, 1.f);
    const bool blendOrig = (intensity < 0.995f);
    const bool isMono = spec.mono;
    const int printPaper = clampInt(params.printPaper, 0, 9);
    const uint8_t* cineonLut = useCustomCube ? nullptr : builtinLuts_[safeIdx].data();

    unsigned int numThreads = std::thread::hardware_concurrency();
    if (numThreads < 2) numThreads = 2;
    if (numThreads > 8) numThreads = 8;
    if (H < 120) numThreads = 1;

    auto worker = [&](int yStart, int yEnd) {
        for (int y = yStart; y < yEnd; ++y) {
            const uint16_t* srcRow = img.lin.data() + static_cast<size_t>(y) * W * 3;
            uint8_t* dstRow = outRgba + static_cast<size_t>(y) * W * 4;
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

                int64_t vig = std::max(512, vy - vigX[x]);
                int vr = static_cast<int>(std::min<int64_t>((r * vig) >> 12, 10000000));
                int vg = static_cast<int>(std::min<int64_t>((g * vig) >> 12, 10000000));
                int vb = static_cast<int>(std::min<int64_t>((b * vig) >> 12, 10000000));

                if (doGlowGrid) {
                    float gxf = (static_cast<float>(x) + 0.5f) * GW / W - 0.5f;
                    int gx0 = clampInt(static_cast<int>(std::floor(gxf)), 0, GW - 1);
                    int gx1 = std::min(gx0 + 1, GW - 1);
                    float fx = clampFloat(gxf - gx0, 0.f, 1.f);

                    float g00 = glow[static_cast<size_t>(gy0) * GW + gx0];
                    float g10 = glow[static_cast<size_t>(gy0) * GW + gx1];
                    float g01 = glow[static_cast<size_t>(gy1) * GW + gx0];
                    float g11 = glow[static_cast<size_t>(gy1) * GW + gx1];
                    float rawGlow = (g00 * (1.f - fx) + g10 * fx) * (1.f - fy)
                                  + (g01 * (1.f - fx) + g11 * fx) * fy;

                    // Optical Bloom (neutral soft scatter across highlights)
                    if (bloomAmount > 1e-4f) {
                        int bl = static_cast<int>(rawGlow * bloomAmount);
                        vr += bl;
                        vg += bl;
                        vb += bl;
                    }

                    // Physical Halation (red-orange scatter minus highlight's own core)
                    if (halAmount > 1e-4f) {
                        int own = ((871 * r + 2929 * g + 296 * b) >> 12) - halThr;
                        float hVal = (own > 0) ? std::max(0.f, rawGlow - static_cast<float>(own)) : rawGlow;
                        vr += static_cast<int>(hVal * halR);
                        vg += static_cast<int>(hVal * halG);
                        vb += static_cast<int>(hVal * halB);
                    }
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

                if (doGrain) {
                    int l = (rgb[0] * 77 + rgb[1] * 150 + rgb[2] * 29) >> 8;
                    float weight = static_cast<float>(l * (255 - l)) / 16256.f;
                    uint32_t grainX = static_cast<uint32_t>(x / gSize);
                    float nLuma = hashGrain(grainX, grainY, img.seed);
                    int dg = static_cast<int>(nLuma * grainAmp * weight * 2.2f);
                    if (isMono) {
                        int v = clampInt(static_cast<int>(rgb[0]) + dg, 0, 255);
                        rgb[0] = rgb[1] = rgb[2] = static_cast<uint8_t>(v);
                    } else {
                        float nChroma = hashGrain(grainX, grainY, img.seed ^ 0x9E3779B9u);
                        int dc = static_cast<int>(nChroma * grainAmp * weight * 0.45f);
                        rgb[0] = static_cast<uint8_t>(clampInt(static_cast<int>(rgb[0]) + dg + dc, 0, 255));
                        rgb[1] = static_cast<uint8_t>(clampInt(static_cast<int>(rgb[1]) + dg, 0, 255));
                        rgb[2] = static_cast<uint8_t>(clampInt(static_cast<int>(rgb[2]) + dg - dc, 0, 255));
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

    if (numThreads == 1) {
        worker(0, H);
    } else {
        std::vector<std::thread> pool;
        pool.reserve(numThreads);
        int chunk = (H + static_cast<int>(numThreads) - 1) / static_cast<int>(numThreads);
        for (unsigned int t = 0; t < numThreads; ++t) {
            int y0 = static_cast<int>(t) * chunk;
            int y1 = std::min(H, y0 + chunk);
            if (y0 < y1) pool.emplace_back(worker, y0, y1);
        }
        for (auto& th : pool) th.join();
    }

    return true;
}

} // namespace lx3
