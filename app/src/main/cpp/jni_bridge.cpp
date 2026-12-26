#include <jni.h>
#ifdef _WIN32
#include "desktop_bitmap.h"
#else
#include <android/bitmap.h>
#include <android/log.h>
#endif
#include "portrait.h"
#include "thread_pool.h"

#include <atomic>
#include <algorithm>
#include <cmath>
#include <cstring>
#include <memory>
#include <mutex>
#include <shared_mutex>
#include <string>
#include <unordered_map>
#include <vector>

#include "film_engine.h"

#ifdef _WIN32
#define LOGE(...) fprintf(stderr,__VA_ARGS__)
#define LOGI(...) ((void)0)
#else
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, "LX3MFilmNative", __VA_ARGS__)
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO,  "LX3MFilmNative", __VA_ARGS__)

#endif

namespace {

lx3::FilmEngine& engine() {
    static lx3::FilmEngine instance;
    return instance;
}

// Reader-writer lock: multiple renders run in parallel; only LUT loads take exclusive lock
std::shared_mutex gEngineMutex;
std::mutex gLibRawMutex;

// Safe handle registry using shared_ptr to make Native Use-After-Free impossible!
std::mutex gHandleMutex;
std::atomic<jlong> gNextHandle{1};
std::unordered_map<jlong, std::shared_ptr<lx3::LinearImage>> gImageRegistry;

jlong registerImage(std::shared_ptr<lx3::LinearImage> img) {
    if (!img) return 0L;
    jlong id = gNextHandle.fetch_add(1, std::memory_order_relaxed);
    std::lock_guard<std::mutex> lock(gHandleMutex);
    gImageRegistry.emplace(id, std::move(img));
    return id;
}

std::shared_ptr<lx3::LinearImage> acquireImage(jlong handle) {
    if (handle <= 0L) return nullptr;
    std::lock_guard<std::mutex> lock(gHandleMutex);
    auto it = gImageRegistry.find(handle);
    return (it != gImageRegistry.end()) ? it->second : nullptr;
}

void unregisterImage(jlong handle) {
    if (handle <= 0L) return;
    std::shared_ptr<lx3::LinearImage> toDrop;
    {
        std::lock_guard<std::mutex> lock(gHandleMutex);
        auto it = gImageRegistry.find(handle);
        if (it != gImageRegistry.end()) {
            toDrop = std::move(it->second);
            gImageRegistry.erase(it);
        }
    }
    // Dropped outside lock; if any render still holds a shared_ptr, it finishes safely first!
}

// Convert JNI UTF-16 jstring to standards-compliant RFC-3629 UTF-8 (handles supplementary/emoji codepoints safely)
std::string jstringToUtf8(JNIEnv* env, jstring jStr) {
    if (!env || !jStr) return {};
    const jsize len = env->GetStringLength(jStr);
    if (len <= 0) return {};
    const jchar* chars = env->GetStringChars(jStr, nullptr);
    if (!chars) return {};
    std::string out;
    out.reserve(static_cast<size_t>(len) * 2u);
    for (jsize i = 0; i < len; ++i) {
        uint32_t cp = chars[i];
        if (cp >= 0xD800u && cp <= 0xDBFFu && (i + 1) < len) {
            uint32_t lo = chars[i + 1];
            if (lo >= 0xDC00u && lo <= 0xDFFFu) {
                cp = 0x10000u + (((cp - 0xD800u) << 10) | (lo - 0xDC00u));
                ++i;
            }
        }
        if (cp < 0x80u) {
            out.push_back(static_cast<char>(cp));
        } else if (cp < 0x800u) {
            out.push_back(static_cast<char>(0xC0u | (cp >> 6)));
            out.push_back(static_cast<char>(0x80u | (cp & 0x3Fu)));
        } else if (cp < 0x10000u) {
            out.push_back(static_cast<char>(0xE0u | (cp >> 12)));
            out.push_back(static_cast<char>(0x80u | ((cp >> 6) & 0x3Fu)));
            out.push_back(static_cast<char>(0x80u | (cp & 0x3Fu)));
        } else {
            out.push_back(static_cast<char>(0xF0u | (cp >> 18)));
            out.push_back(static_cast<char>(0x80u | ((cp >> 12) & 0x3Fu)));
            out.push_back(static_cast<char>(0x80u | ((cp >> 6) & 0x3Fu)));
            out.push_back(static_cast<char>(0x80u | (cp & 0x3Fu)));
        }
    }
    env->ReleaseStringChars(jStr, chars);
    return out;
}

} // namespace

extern "C" {

JNIEXPORT jboolean JNICALL
Java_com_lx3_mfilm_nativebridge_NativeFilmEngine_nativeLoadBuiltinLut(
    JNIEnv* env, jobject /*thiz*/, jint index, jbyteArray data) {
    if (!data) return JNI_FALSE;
    jsize len = env->GetArrayLength(data);
    if (len <= 0) return JNI_FALSE;
    jbyte* ptr = env->GetByteArrayElements(data, nullptr);
    if (!ptr) return JNI_FALSE;

    bool ok = false;
    try {
        std::unique_lock<std::shared_mutex> lock(gEngineMutex);
        ok = engine().loadBuiltinLut(index, reinterpret_cast<const uint8_t*>(ptr), static_cast<size_t>(len));
    } catch (const std::exception& e) {
        LOGE("loadBuiltinLut exception: %s", e.what());
        ok = false;
    }
    env->ReleaseByteArrayElements(data, ptr, JNI_ABORT);
    return ok ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jstring JNICALL
Java_com_lx3_mfilm_nativebridge_NativeFilmEngine_nativeLoadCustomCube(
    JNIEnv* env, jobject /*thiz*/, jbyteArray utf8Bytes) {
    if (!utf8Bytes) return env->NewStringUTF("ERR:Empty buffer");
    jsize len = env->GetArrayLength(utf8Bytes);
    if (len <= 0) return env->NewStringUTF("ERR:Empty buffer");
    jbyte* ptr = env->GetByteArrayElements(utf8Bytes, nullptr);
    if (!ptr) return env->NewStringUTF("ERR:Memory error");

    std::string title, err;
    bool ok = false;
    try {
        std::unique_lock<std::shared_mutex> lock(gEngineMutex);
        ok = engine().loadCustomCube(reinterpret_cast<const char*>(ptr), static_cast<size_t>(len), title, err);
    } catch (const std::exception& e) {
        ok = false;
        err = e.what();
    }
    env->ReleaseByteArrayElements(utf8Bytes, ptr, JNI_ABORT);

    if (!ok) {
        return env->NewStringUTF((std::string("ERR:") + err).c_str());
    }
    return env->NewStringUTF((std::string("OK:") + title).c_str());
}

JNIEXPORT jbyteArray JNICALL
Java_com_lx3_mfilm_nativebridge_NativeFilmEngine_nativeExtractRawThumb(
    JNIEnv* env, jobject /*thiz*/, jstring jPath) {
    if (!jPath) return nullptr;
    std::string path = jstringToUtf8(env, jPath);
    if (path.empty()) return nullptr;

    std::vector<uint8_t> jpeg;
    try {
        std::lock_guard<std::mutex> lock(gLibRawMutex);
        if (!lx3::FilmEngine::extractRawThumb(path, jpeg) || jpeg.empty()) {
            return nullptr;
        }
    } catch (const std::exception& e) {
        LOGE("extractRawThumb exception: %s", e.what());
        return nullptr;
    }
    jbyteArray out = env->NewByteArray(static_cast<jsize>(jpeg.size()));
    if (!out) return nullptr;
    env->SetByteArrayRegion(out, 0, static_cast<jsize>(jpeg.size()), reinterpret_cast<const jbyte*>(jpeg.data()));
    return out;
}

JNIEXPORT jlong JNICALL
Java_com_lx3_mfilm_nativebridge_NativeFilmEngine_nativeDecodeRaw(
    JNIEnv* env, jobject /*thiz*/, jstring jPath, jint maxDim, jboolean halfSize) {
    if (!jPath) return 0L;
    std::string path = jstringToUtf8(env, jPath);
    if (path.empty()) return 0L;

    auto img = std::make_shared<lx3::LinearImage>();
    std::string err;
    bool ok = false;
    try {
        std::lock_guard<std::mutex> lock(gLibRawMutex);
        ok = lx3::FilmEngine::decodeRaw(path, maxDim, halfSize == JNI_TRUE, *img, err);
    } catch (const std::exception& e) {
        ok = false;
        err = e.what();
    }
    if (!ok) {
        LOGE("decodeRaw failed (%s): %s", path.c_str(), err.c_str());
        return 0L;
    }
    LOGI("decodeRaw ok: %dx%d autoEv=%.2f", img->width, img->height, img->autoEv);
    return registerImage(std::move(img));
}

JNIEXPORT jlong JNICALL
Java_com_lx3_mfilm_nativebridge_NativeFilmEngine_nativeLoadFromBitmap(
    JNIEnv* env, jobject /*thiz*/, jobject bitmap) {
    if (!bitmap) return 0L;
    AndroidBitmapInfo info;
    if (AndroidBitmap_getInfo(env, bitmap, &info) != ANDROID_BITMAP_RESULT_SUCCESS) return 0L;
    if (info.format != ANDROID_BITMAP_FORMAT_RGBA_8888) return 0L;
    if (info.width == 0 || info.height == 0 ||
        static_cast<uint64_t>(info.stride) < static_cast<uint64_t>(info.width) * 4ULL) {
        LOGE("Invalid bitmap stride: %ux%u stride=%u", info.width, info.height, info.stride);
        return 0L;
    }

    void* pixels = nullptr;
    if (AndroidBitmap_lockPixels(env, bitmap, &pixels) != ANDROID_BITMAP_RESULT_SUCCESS || !pixels) return 0L;

    auto img = std::make_shared<lx3::LinearImage>();
    bool ok = false;
    try {
        ok = lx3::FilmEngine::fromSrgbRgba(
            reinterpret_cast<const uint8_t*>(pixels),
            static_cast<int>(info.width),
            static_cast<int>(info.height),
            *img,
            static_cast<size_t>(info.stride)
        );
    } catch (const std::exception& e) {
        LOGE("fromSrgbRgba exception: %s", e.what());
        ok = false;
    }
    AndroidBitmap_unlockPixels(env, bitmap);

    if (!ok) return 0L;
    return registerImage(std::move(img));
}

JNIEXPORT jlong JNICALL
Java_com_lx3_mfilm_nativebridge_NativeFilmEngine_nativeCreateMiniHandle(
    JNIEnv* /*env*/, jobject /*thiz*/, jlong srcHandle, jint maxDim) {
    auto src = acquireImage(srcHandle);
    if (!src) return 0L;
    try {
        auto mini = std::make_shared<lx3::LinearImage>();
        if (!lx3::FilmEngine::createDownsampled(*src, maxDim, *mini)) return 0L;
        return registerImage(std::move(mini));
    } catch (const std::exception& e) {
        LOGE("createMiniHandle exception: %s", e.what());
        return 0L;
    }
}

JNIEXPORT jintArray JNICALL
Java_com_lx3_mfilm_nativebridge_NativeFilmEngine_nativeGetImageSize(
    JNIEnv* env, jobject /*thiz*/, jlong handle) {
    auto img = acquireImage(handle);
    if (!img) return nullptr;
    jint vals[2] = {img->width, img->height};
    jintArray arr = env->NewIntArray(2);
    if (!arr) return nullptr;
    env->SetIntArrayRegion(arr, 0, 2, vals);
    return arr;
}

JNIEXPORT jboolean JNICALL
Java_com_lx3_mfilm_nativebridge_NativeFilmEngine_nativeRenderToBitmap(
    JNIEnv* env, jobject /*thiz*/,
    jlong handle,
    jint filmIndex,
    jfloat intensity,
    jfloat exposureEv,
    jfloat warmth,
    jfloat tint,
    jfloat pushStops,
    jint bwFilter,
    jfloat halationScale,
    jfloat halationThreshold,
    jfloat bloomScale,
    jfloat grainScale,
    jfloat grainSize,
    jfloat vignetteScale,
    jint printPaper,
    jboolean bypassOriginal,
    jfloatArray hsl18,
    jint lightLeakStyle,
    jfloat lightLeakStrength,
    jobject outBitmap) {
    auto img = acquireImage(handle);
    if (!img || !outBitmap) return JNI_FALSE;

    AndroidBitmapInfo info;
    if (AndroidBitmap_getInfo(env, outBitmap, &info) != ANDROID_BITMAP_RESULT_SUCCESS) return JNI_FALSE;
    if (info.format != ANDROID_BITMAP_FORMAT_RGBA_8888) return JNI_FALSE;
    if (static_cast<int>(info.width) != img->width || static_cast<int>(info.height) != img->height) {
        LOGE("Bitmap size mismatch: bitmap=%ux%u img=%dx%d", info.width, info.height, img->width, img->height);
        return JNI_FALSE;
    }
    if (static_cast<uint64_t>(info.stride) < static_cast<uint64_t>(info.width) * 4ULL) {
        LOGE("Invalid outBitmap stride: %ux%u stride=%u", info.width, info.height, info.stride);
        return JNI_FALSE;
    }

    void* pixels = nullptr;
    if (AndroidBitmap_lockPixels(env, outBitmap, &pixels) != ANDROID_BITMAP_RESULT_SUCCESS || !pixels) return JNI_FALSE;

    lx3::DevelopParams params;
    params.filmIndex = filmIndex;
    params.intensity = intensity;
    params.exposureEv = exposureEv;
    params.warmth = warmth;
    params.tint = tint;
    params.pushStops = pushStops;
    params.bwFilter = bwFilter;
    params.halationScale = halationScale;
    params.halationThreshold = halationThreshold;
    params.bloomScale = bloomScale;
    params.grainScale = grainScale;
    params.grainSize = grainSize;
    params.vignetteScale = vignetteScale;
    params.printPaper = printPaper;
    params.bypassOriginal = (bypassOriginal == JNI_TRUE);
    if (hsl18 && env->GetArrayLength(hsl18) >= 18) {
        env->GetFloatArrayRegion(hsl18, 0, 18, params.hsl);
    }
    params.lightLeakStyle = lightLeakStyle;
    params.lightLeakStrength = lightLeakStrength;

    bool ok = false;
    try {
        std::shared_lock<std::shared_mutex> lock(gEngineMutex);
        ok = engine().render(*img, params, reinterpret_cast<uint8_t*>(pixels), static_cast<size_t>(info.stride));
    } catch (const std::exception& e) {
        LOGE("renderToBitmap exception: %s", e.what());
        ok = false;
    }
    AndroidBitmap_unlockPixels(env, outBitmap);
    return ok ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_lx3_mfilm_nativebridge_NativeFilmEngine_nativeRenderRgbaFrame(
    JNIEnv* env, jobject /*thiz*/,
    jobject inDirectBuf,
    jobject outDirectBuf,
    jint width,
    jint height,
    jint filmIndex,
    jfloat intensity,
    jfloat exposureEv,
    jfloat warmth,
    jfloat tint,
    jfloat pushStops,
    jint bwFilter,
    jfloat halationScale,
    jfloat halationThreshold,
    jfloat bloomScale,
    jfloat grainScale,
    jfloat grainSize,
    jfloat vignetteScale,
    jint printPaper,
    jboolean bypassOriginal,
    jint frameSeed,
    jfloatArray hsl18,
    jint lightLeakStyle,
    jfloat lightLeakStrength) {
    if (!inDirectBuf || !outDirectBuf || width <= 0 || height <= 0) return JNI_FALSE;
    const auto* inPtr = reinterpret_cast<const uint8_t*>(env->GetDirectBufferAddress(inDirectBuf));
    auto* outPtr = reinterpret_cast<uint8_t*>(env->GetDirectBufferAddress(outDirectBuf));
    const jlong need = static_cast<jlong>(width) * static_cast<jlong>(height) * 4;
    if (!inPtr || !outPtr || env->GetDirectBufferCapacity(inDirectBuf) < need || env->GetDirectBufferCapacity(outDirectBuf) < need) {
        return JNI_FALSE;
    }

    try {
        lx3::LinearImage img;
        if (!lx3::FilmEngine::fromSrgbRgba(inPtr, width, height, img)) return JNI_FALSE;

        lx3::DevelopParams params;
        params.filmIndex = filmIndex;
        params.intensity = intensity;
        params.exposureEv = exposureEv;
        params.warmth = warmth;
        params.tint = tint;
        params.pushStops = pushStops;
        params.bwFilter = bwFilter;
        params.halationScale = halationScale;
        params.halationThreshold = halationThreshold;
        params.bloomScale = bloomScale;
        params.grainScale = grainScale;
        params.grainSize = grainSize;
        params.vignetteScale = vignetteScale;
        params.printPaper = printPaper;
        params.bypassOriginal = (bypassOriginal == JNI_TRUE);
        params.frameSeed = static_cast<uint32_t>(frameSeed);
        if (hsl18 && env->GetArrayLength(hsl18) >= 18) {
            env->GetFloatArrayRegion(hsl18, 0, 18, params.hsl);
        }
        params.lightLeakStyle = lightLeakStyle;
        params.lightLeakStrength = lightLeakStrength;

        std::shared_lock<std::shared_mutex> lock(gEngineMutex);
        return engine().render(img, params, outPtr) ? JNI_TRUE : JNI_FALSE;
    } catch (const std::exception& e) {
        LOGE("renderRgbaFrame exception: %s", e.what());
        return JNI_FALSE;
    }
}

JNIEXPORT jbyteArray JNICALL
Java_com_lx3_mfilm_nativebridge_NativeFilmEngine_nativeGetBuiltinLutBytes(
    JNIEnv* env, jobject /*thiz*/, jint index) {
    std::shared_lock<std::shared_mutex> lock(gEngineMutex);
    const auto* lut = engine().getBuiltinLut(index);
    if (!lut || lut->empty()) return nullptr;
    jbyteArray out = env->NewByteArray(static_cast<jsize>(lut->size()));
    if (!out) return nullptr;
    env->SetByteArrayRegion(out, 0, static_cast<jsize>(lut->size()), reinterpret_cast<const jbyte*>(lut->data()));
    return out;
}

JNIEXPORT void JNICALL
Java_com_lx3_mfilm_nativebridge_NativeFilmEngine_nativeReleaseImage(
    JNIEnv* /*env*/, jobject /*thiz*/, jlong handle) {
    unregisterImage(handle);
}

} // extern "C"

struct LiquifyPush {
    float x0, y0, x1, y1, radius, strength;
};

static jlong prepareLinearImpl(
    const std::shared_ptr<lx3::LinearImage>& src,
    const float* p, int count,
    const float* liqData, int liqCount
) {
    if (!src || count < 26) return 0;
    const int faceTail = count - 26;
    int faceStride = portrait::Face::STRIDE_V2;
    if (faceTail == 0) {
        faceStride = portrait::Face::STRIDE_V2;
    } else if (faceTail % portrait::Face::STRIDE_V2 == 0 && faceTail <= 16 * portrait::Face::STRIDE_V2) {
        faceStride = portrait::Face::STRIDE_V2;
    } else if (faceTail % portrait::Face::STRIDE_V1 == 0 && faceTail <= 16 * portrait::Face::STRIDE_V1) {
        faceStride = portrait::Face::STRIDE_V1;
    } else {
        return 0;
    }
    const int w = src->width, h = src->height;
    const float safeRatio = (std::isfinite(p[18]) && p[18] > 0.f) ? p[18] : float(w)/h;
    const float safeZoom = std::clamp(std::isfinite(p[19]) ? p[19] : 1.f, 1.f, 10.f);
    const float safePanX = std::clamp(std::isfinite(p[20]) ? p[20] : 0.f, -1.f, 1.f);
    const float safePanY = std::clamp(std::isfinite(p[21]) ? p[21] : 0.f, -1.f, 1.f);
    const int cw = std::clamp(int(std::lround(std::min(float(w),h*safeRatio)/safeZoom)),1,w);
    const int ch = std::clamp(int(std::lround(std::min(float(h),w/safeRatio)/safeZoom)),1,h);
    const int left = std::clamp(int(std::lround((w-cw)*(1-safePanX)*.5f)),0,w-cw);
    const int top = std::clamp(int(std::lround((h-ch)*(1-safePanY)*.5f)),0,h-ch);
    // Cap pixel allocation safely on 32-bit ABIs (armeabi-v7a) to avoid native OOM
    constexpr uint64_t kMaxPreparePixels = (sizeof(void*) == 4) ? 28000000ULL : 100000000ULL;
    if (static_cast<uint64_t>(cw) * static_cast<uint64_t>(ch) > kMaxPreparePixels) return 0;
    float sp[26];
    for (int i = 0; i < 26; ++i) sp[i] = std::isfinite(p[i]) ? p[i] : 0.f;
    try {
        auto out = std::make_shared<lx3::LinearImage>();
        out->width=cw; out->height=ch; out->fromRaw=src->fromRaw; out->autoEv=src->autoEv; out->seed=src->seed;
        out->lin.resize(static_cast<size_t>(cw) * static_cast<size_t>(ch) * 3u);
        auto strength=[](float v) { v=std::clamp(v,0.f,1.f); return v*(.65f+.35f*v); };
        const float slim=strength(sp[16]), jaw=strength(sp[25]), soften=strength(sp[8]);
        const float waistVal = std::clamp(sp[17], 0.f, 1.f);
        const float waistXNorm = std::clamp(sp[22], 0.f, 1.f);
        const float waistYNorm = std::clamp(sp[23], 0.f, 1.f);
        std::vector<portrait::Face> faces;
        if(slim || jaw || soften) for(int i=26;i<count;i+=faceStride) {
            if(std::isfinite(p[i+2]) && p[i+2]*w>1) faces.emplace_back(p+i,faceStride,w,h);
        }
        std::vector<LiquifyPush> strokes;
        if (liqData && liqCount >= 6) {
            const int nStrokes = std::min(64, liqCount / 6);
            const float minDim = float(std::min(w, h));
            strokes.reserve(nStrokes);
            for (int i = 0; i < nStrokes; ++i) {
                const float* s = liqData + i * 6;
                if (!std::isfinite(s[0]) || !std::isfinite(s[1]) || !std::isfinite(s[2]) || !std::isfinite(s[3])) continue;
                const float r = std::clamp(std::isfinite(s[4]) ? s[4] : 0.12f, 0.02f, 0.30f) * minDim;
                const float st = std::clamp(std::isfinite(s[5]) ? s[5] : 0.65f, 0.05f, 1.0f);
                strokes.push_back({s[0] * w, s[1] * h, s[2] * w, s[3] * h, r, st});
            }
        }
        const float whitesAmt = std::clamp(sp[9], -1.f, 1.f);
        const float blacksAmt = std::clamp(sp[10], -1.f, 1.f);
        const float fadeAmt = std::clamp(sp[12], 0.f, 1.f);
        const float brightAmt = std::clamp(sp[0], -1.f, 1.f);
        const float brillAmt = std::clamp(sp[1], -1.f, 1.f);
        const float contrAmt = std::clamp(sp[2], -1.f, 1.f);
        const float satIn = std::clamp(sp[3], -1.f, 1.f);
        const float vibIn = std::clamp(sp[4], -1.f, 1.f);
        const float hiAmt = std::clamp(sp[5], -1.f, 1.f);
        const float shAmt = std::clamp(sp[6], -1.f, 1.f);
        const float satBase = (satIn >= 0.f ? (1.f + satIn * 1.45f) : (1.f + satIn));
        auto pixel=[&](int x,int y){ return &src->lin[(size_t(y)*w+x)*3]; };

        // Row-parallel execution via persistent C++17 worker pool
        lx3::parallelFor(0, ch, 48, [&](int yStart, int yEnd) {
            for (int y=yStart;y<yEnd;++y) for (int x=0;x<cw;++x) {
                float sx=float(left+x), fy=float(top+y);
                // Apply manual liquify push strokes in reverse order (inverse mapping of Forward Warp)
                for (int si = int(strokes.size()) - 1; si >= 0; --si) {
                    const auto& st = strokes[si];
                    const float dist = std::hypot(sx - st.x1, fy - st.y1);
                    if (dist >= st.radius) continue;
                    const float wgt = portrait::wendlandC2(dist / st.radius);
                    float dx = (st.x1 - st.x0) * st.strength;
                    float dy = (st.y1 - st.y0) * st.strength;
                    const float mag = std::hypot(dx, dy);
                    const float maxStep = st.radius * 0.48f;
                    if (mag > maxStep && mag > 1e-4f) {
                        const float sc = maxStep / mag;
                        dx *= sc; dy *= sc;
                    }
                    sx -= dx * wgt;
                    fy -= dy * wgt;
                }
                // Option B: GPUPixel 9-pair curveWarp (with O(1) per-face bounding box skip)
                if ((slim > 1e-4f || jaw > 1e-4f) && !faces.empty()) {
                    for (const auto& face : faces) {
                        face.applyWarp(sx, fy, slim, jaw, w, h);
                    }
                }
                if (waistVal > 1e-4f) {
                    const float wx = waistXNorm * w, wy = waistYNorm * h;
                    const float rx = std::max(32.f, 0.175f * w);
                    const float ry = std::max(36.f, 0.24f * h);
                    const float u = (sx - wx) / rx;
                    const float v = (fy - wy) / ry;
                    const float au = std::abs(u), av = std::abs(v);
                    if (au < 1.f && av < 1.f) {
                        const float envV = portrait::wendlandC2(av);
                        const float envH = (1.f - au * au) * (1.f - au * au);
                        sx += (sx - wx) * (0.48f * waistVal * envV * envH);
                        fy -= (fy - wy) * (0.05f * waistVal * envV * envH);
                    }
                }
                if (!std::isfinite(fy)) fy = float(top + y);
                if (!std::isfinite(sx)) sx = float(left + x);
                fy=std::clamp(fy,0.f,float(h-1));
                const int sy=int(fy), jy=std::min(sy+1,h-1);
                sx=std::clamp(sx,0.f,float(w-1));
                const int ix=int(sx), jx=std::min(ix+1,w-1);
                const auto a=pixel(ix,sy), b=pixel(jx,sy);
                float c[3];
                const auto d=pixel(ix,jy), e=pixel(jx,jy);
                for(int k=0;k<3;++k) {
                    float upper=a[k]+(b[k]-a[k])*(sx-ix);
                    float lower=d[k]+(e[k]-d[k])*(sx-ix);
                    c[k]=(upper+(lower-upper)*(fy-sy))/4096.f;
                }
                const float lum=.2126f*c[0]+.7152f*c[1]+.0722f*c[2];
                const float l=std::min(lum,1.f);
                const float mid=4*l*(1-l);
                const float invL=1.f-l;
                const float hiHeadroom=lum>1.f ? (lum-1.f)*std::min(0.f,hiAmt)*.68f : 0.f;
                const float delta=mid*(.42f*brightAmt+.34f*brillAmt*(1.4f-l))
                    +.68f*shAmt*invL*invL*std::min(1.f,l*8)
                    +.78f*hiAmt*l*l*std::min(1.f,invL*8)+hiHeadroom
                    +.65f*whitesAmt*l*l*(.35f+.65f*std::min(lum,2.f))
                    +.42f*blacksAmt*invL*invL
                    +.18f*fadeAmt*invL*invL
                    +(lum-.5f)*1.05f*contrAmt;
                const float chroma=std::min(1.f,*std::max_element(c,c+3)-*std::min_element(c,c+3));
                const float sat=std::max(0.f,satBase+vibIn*(1-chroma)*(1-chroma)*1.55f);
                for(int k=0;k<3;++k){
                    out->lin[(size_t(y)*cw+x)*3+k]=uint16_t(std::lround(std::clamp(
                        (lum+delta+(c[k]-lum)*sat)*4096.f,0.f,65535.f)));
                }
            }
        });
        return registerImage(out);
    } catch(const std::exception&) { return 0; }
}

extern "C" JNIEXPORT jlong JNICALL
Java_com_lx3_mfilm_nativebridge_PhotoEditor_nativePrepareWithLiquify(
    JNIEnv* env, jobject, jlong handle, jfloatArray values, jfloatArray liquify
) {
    if (!values) return 0;
    const auto src = acquireImage(handle);
    const int count = env->GetArrayLength(values);
    constexpr int kMaxParams = 26 + 16 * portrait::Face::STRIDE_V2;
    if (!src || count < 26 || count > kMaxParams) return 0;
    float p[kMaxParams];
    env->GetFloatArrayRegion(values, 0, count, p);
    const int liqCount = liquify ? std::min(64 * 6, env->GetArrayLength(liquify)) : 0;
    float liq[64 * 6];
    if (liqCount > 0) env->GetFloatArrayRegion(liquify, 0, liqCount, liq);
    return prepareLinearImpl(src, p, count, liqCount > 0 ? liq : nullptr, liqCount);
}
