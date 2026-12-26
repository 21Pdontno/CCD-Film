#pragma once

#include <cstdint>
#include <string>
#include <vector>

namespace lx3 {

constexpr int CINEON_GRID = 33;
constexpr int CINEON_NGRID = CINEON_GRID * CINEON_GRID * CINEON_GRID;
constexpr int BUILTIN_FILM_COUNT = 43;
constexpr int CCD_START_INDEX = 32;

struct FilmLookSpec {
    const char* key;
    bool slide;
    float baseEv;
    float halation;
    float halThr;
    float halTint[3];
    float grain;
    float grainSize;
    bool mono;
    bool isCcd = false;
    float ccdFwc = 1.0f;          // Full-well capacity highlight ceiling
    float ccdSmear = 0.0f;        // Vertical CCD shift-register smear
    float ccdChromaNoise = 0.0f;  // Shadow R/B electronic chroma noise ratio
    float ccdSharpen = 0.0f;      // Early-2000s ISP micro-edge sharpening
};

struct CustomCubeLut {
    int size = 0;
    float domainMin[3] = {0.f, 0.f, 0.f};
    float domainMax[3] = {1.f, 1.f, 1.f};
    int shaperSize = 0;
    std::vector<float> shaper1d; // optional leading 1D shaper LUT: shaperSize * 3 (R,G,B)
    std::vector<float> data; // size^3 * 3, R fastest
    std::string title;
};

struct LinearImage {
    int width = 0;
    int height = 0;
    bool fromRaw = false;
    float autoEv = 0.0f;
    uint32_t seed = 20261210u;
    std::vector<uint16_t> lin; // 4096 = 1.0, interleaved RGB
};

struct DevelopParams {
    int filmIndex = 0;             // 0..42 builtin (32 film + 11 CCD), -1 custom .cube
    float intensity = 1.0f;        // 0.0 .. 1.0 blend with original
    float exposureEv = 0.0f;       // -4.0 .. +4.0
    float warmth = 0.0f;           // -1.0 (cool) .. +1.0 (warm)
    float tint = 0.0f;             // -1.0 (green) .. +1.0 (magenta) enlarger CMY control
    float pushStops = 0.0f;        // -1.0 .. +3.0 chemical push/pull (links EV + contrast + grain)
    int bwFilter = 0;              // 0=None, 1=Yellow, 2=Orange, 3=Red, 4=Green (active on B&W stocks)
    float halationScale = 1.0f;    // 0.0 .. 2.5
    float halationThreshold = 0.0f;// -0.25 .. +0.25 offset from stock halThr
    float bloomScale = 0.0f;       // 0.0 .. 2.0 neutral optical highlight bloom
    float grainScale = 1.0f;       // 0.0 .. 2.0
    float grainSize = 1.0f;        // 0.5 .. 2.0 clump scale
    float vignetteScale = 1.0f;    // 0.0 .. 2.0
    int printPaper = 0;            // 0..9 darkroom papers & cinema print stocks
    bool bypassOriginal = false;
    uint32_t frameSeed = 0u;       // 0 = static img.seed (photo); non-zero = per-frame temporal grain (video)
    float hsl[18]{};               // 6 bands (R,O,Y,G,B,P) x (hue, sat, lum) each in -1..+1
    int lightLeakStyle = 0;        // 0=None, 1=WarmEdge, 2=AmberBottom, 3=SunsetFlare, 4=MagentaBurn, 5=SoftHaze
    float lightLeakStrength = 0.f; // 0.0 .. 1.0
};

class FilmEngine {
public:
    FilmEngine();

    // Load 33^3 Cineon LUT into slot 0..42 (accepts both 107,819B FOL1 and 107,811B raw SpektraFilm .tab)
    bool loadBuiltinLut(int index, const uint8_t* bytes, size_t len);

    bool loadCustomCube(const char* text, size_t len, std::string& outTitle, std::string& outError);
    bool hasCustomCube() const { return customCube_.size >= 2; }

    static bool decodeRaw(const std::string& path, int maxDim, bool halfSize,
                          LinearImage& outImg, std::string& outError);
    static bool extractRawThumb(const std::string& path, std::vector<uint8_t>& outJpeg);
    static bool fromSrgbRgba(const uint8_t* rgba, int width, int height, LinearImage& outImg,
                             size_t rowStrideBytes = 0,
                             const uint8_t* iccProfile = nullptr, size_t iccProfileLen = 0);

    // Fast in-memory linear downsample for live film-roll strip thumbnails (zero re-decode)
    static bool createDownsampled(const LinearImage& src, int maxDim, LinearImage& outMini);

    bool render(const LinearImage& img, const DevelopParams& params, uint8_t* outRgba,
                size_t rowStrideBytes = 0) const;
    const std::vector<uint8_t>* getBuiltinLut(int index) const {
        if (index < 0 || index >= BUILTIN_FILM_COUNT) return nullptr;
        return &builtinLuts_[index];
    }

    static const FilmLookSpec& getLookSpec(int index);

private:
    void initCineonTable();
    void bakeExtraPhysicalLuts();

    uint16_t cinTable_[4096 + 3841]{};
    std::vector<uint8_t> builtinLuts_[BUILTIN_FILM_COUNT];
    CustomCubeLut customCube_;
};

} // namespace lx3
