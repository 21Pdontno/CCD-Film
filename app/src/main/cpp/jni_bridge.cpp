#include <jni.h>
#include <android/bitmap.h>
#include <android/log.h>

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

#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, "LX3MFilmNative", __VA_ARGS__)
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO,  "LX3MFilmNative", __VA_ARGS__)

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

} // namespace

extern "C" {

JNIEXPORT jboolean JNICALL
Java_com_lx3_mfilm_nativebridge_NativeFilmEngine_nativeLoadBuiltinLut(
    JNIEnv* env, jobject /*thiz*/, jint index, jbyteArray data) {
    if (!data) return JNI_FALSE;
    jsize len = env->GetArrayLength(data);
    jbyte* ptr = env->GetByteArrayElements(data, nullptr);
    if (!ptr) return JNI_FALSE;

    std::unique_lock<std::shared_mutex> lock(gEngineMutex);
    bool ok = engine().loadBuiltinLut(index, reinterpret_cast<const uint8_t*>(ptr), static_cast<size_t>(len));
    env->ReleaseByteArrayElements(data, ptr, JNI_ABORT);
    return ok ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jstring JNICALL
Java_com_lx3_mfilm_nativebridge_NativeFilmEngine_nativeLoadCustomCube(
    JNIEnv* env, jobject /*thiz*/, jbyteArray utf8Bytes) {
    if (!utf8Bytes) return env->NewStringUTF("ERR:Empty buffer");
    jsize len = env->GetArrayLength(utf8Bytes);
    jbyte* ptr = env->GetByteArrayElements(utf8Bytes, nullptr);
    if (!ptr) return env->NewStringUTF("ERR:Memory error");

    std::string title, err;
    bool ok = false;
    {
        std::unique_lock<std::shared_mutex> lock(gEngineMutex);
        ok = engine().loadCustomCube(reinterpret_cast<const char*>(ptr), static_cast<size_t>(len), title, err);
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
    const char* cPath = env->GetStringUTFChars(jPath, nullptr);
    std::string path(cPath ? cPath : "");
    env->ReleaseStringUTFChars(jPath, cPath);

    std::vector<uint8_t> jpeg;
    {
        std::lock_guard<std::mutex> lock(gLibRawMutex);
        if (!lx3::FilmEngine::extractRawThumb(path, jpeg) || jpeg.empty()) {
            return nullptr;
        }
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
    const char* cPath = env->GetStringUTFChars(jPath, nullptr);
    std::string path(cPath ? cPath : "");
    env->ReleaseStringUTFChars(jPath, cPath);

    auto img = std::make_shared<lx3::LinearImage>();
    std::string err;
    bool ok = false;
    {
        std::lock_guard<std::mutex> lock(gLibRawMutex);
        ok = lx3::FilmEngine::decodeRaw(path, maxDim, halfSize == JNI_TRUE, *img, err);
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

    void* pixels = nullptr;
    if (AndroidBitmap_lockPixels(env, bitmap, &pixels) != ANDROID_BITMAP_RESULT_SUCCESS) return 0L;

    auto img = std::make_shared<lx3::LinearImage>();
    bool ok = lx3::FilmEngine::fromSrgbRgba(
        reinterpret_cast<const uint8_t*>(pixels),
        static_cast<int>(info.width),
        static_cast<int>(info.height),
        *img
    );
    AndroidBitmap_unlockPixels(env, bitmap);

    if (!ok) return 0L;
    return registerImage(std::move(img));
}

JNIEXPORT jlong JNICALL
Java_com_lx3_mfilm_nativebridge_NativeFilmEngine_nativeCreateMiniHandle(
    JNIEnv* /*env*/, jobject /*thiz*/, jlong srcHandle, jint maxDim) {
    auto src = acquireImage(srcHandle);
    if (!src) return 0L;
    auto mini = std::make_shared<lx3::LinearImage>();
    if (!lx3::FilmEngine::createDownsampled(*src, maxDim, *mini)) return 0L;
    return registerImage(std::move(mini));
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

    void* pixels = nullptr;
    if (AndroidBitmap_lockPixels(env, outBitmap, &pixels) != ANDROID_BITMAP_RESULT_SUCCESS) return JNI_FALSE;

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

    bool ok = false;
    {
        std::shared_lock<std::shared_mutex> lock(gEngineMutex);
        ok = engine().render(*img, params, reinterpret_cast<uint8_t*>(pixels));
    }
    AndroidBitmap_unlockPixels(env, outBitmap);
    return ok ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT void JNICALL
Java_com_lx3_mfilm_nativebridge_NativeFilmEngine_nativeReleaseImage(
    JNIEnv* /*env*/, jobject /*thiz*/, jlong handle) {
    unregisterImage(handle);
}

} // extern "C"

// Prepare an independent linear RGB source; preserve RAW headroom, metering and grain seed.
extern "C" JNIEXPORT jlong JNICALL
Java_com_lx3_mfilm_nativebridge_PhotoEditor_nativePrepare(JNIEnv* env, jobject, jlong handle, jfloatArray values) {
    const auto src = acquireImage(handle);
    if (!src || env->GetArrayLength(values) != 24) return 0;
    float p[24];
    env->GetFloatArrayRegion(values, 0, 24, p);
    const int w = src->width, h = src->height;
    const float ratio = p[18] > 0 ? p[18] : float(w)/h;
    const int cw = std::clamp(int(std::lround(std::min(float(w),h*ratio)/p[19])),1,w);
    const int ch = std::clamp(int(std::lround(std::min(float(h),w/ratio)/p[19])),1,h);
    const int left = std::clamp(int(std::lround((w-cw)*(1-p[20])*.5f)),0,w-cw);
    const int top = std::clamp(int(std::lround((h-ch)*(1-p[21])*.5f)),0,h-ch);
    try {
        auto out = std::make_shared<lx3::LinearImage>();
        out->width=cw; out->height=ch; out->fromRaw=src->fromRaw; out->autoEv=src->autoEv; out->seed=src->seed;
        out->lin.resize(size_t(cw)*ch*3);
        const float eye=p[11]*w;
        auto pixel=[&](int x,int y){ return &src->lin[(size_t(y)*w+x)*3]; };
        for (int y=0;y<ch;++y) for (int x=0;x<cw;++x) {
            const int sy=top+y;
            float sx=float(left+x);
            if (p[16]>0 && eye>1) {
                float shift=0;
                for(int j=12;j<=14;j+=2){
                    const float weight=std::max(0.f,1-std::hypot(sx-p[j]*w,sy-p[j+1]*h)/(1.1f*eye));
                    shift+=(p[9]-p[j])*w*.16f*p[16]*weight*weight;
                }
                sx-=shift;
            }
            if (p[17]>0) {
                const float dx=(sx-p[22]*w)/(.30f*w), dy=(sy-p[23]*h)/(.22f*h);
                const float weight=std::max(0.f,1-dx*dx-dy*dy);
                sx+=(sx-p[22]*w)*.30f*p[17]*weight*weight;
            }
            sx=std::clamp(sx,0.f,float(w-1));
            const int ix=int(sx), jx=std::min(ix+1,w-1);
            const auto a=pixel(ix,sy), b=pixel(jx,sy);
            float c[3];
            for(int k=0;k<3;++k) c[k]=(a[k]+(b[k]-a[k])*(sx-ix))/4096.f;
            const float lum=.2126f*c[0]+.7152f*c[1]+.0722f*c[2];
            const float l=std::min(lum,1.f);
            const float mid=4*l*(1-l);
            const float delta=mid*(.22f*p[0]+.16f*p[1]*(1.4f-l))
                +.45f*p[6]*(1-l)*(1-l)*std::min(1.f,l*8)
                +.45f*p[5]*l*l*std::min(1.f,(1-l)*8)+(lum-.5f)*.75f*p[2];
            const float chroma=std::min(1.f,*std::max_element(c,c+3)-*std::min_element(c,c+3));
            const float sat=1+p[3]+p[4]*(1-chroma)*(1-chroma)*.8f;
            float smooth=0;
            if(p[8]>0 && eye>1){
                const float dx=(sx-p[9]*w)/(1.08f*eye),dy=(sy-p[10]*h-.30f*eye)/(1.45f*eye);
                smooth=p[8]*std::clamp(2*(1-dx*dx-dy*dy),0.f,1.f);
            }
            for(int k=0;k<3;++k){
                float detail=0;
                if(smooth>0 || p[7]>0){
                    const float avg=(pixel(std::max(0,ix-1),sy)[k]+pixel(jx,sy)[k]+
                        pixel(ix,std::max(0,sy-1))[k]+pixel(ix,std::min(h-1,sy+1))[k])/(4.f*4096);
                    const float d=c[k]-avg;
                    detail=d*(1.6f*p[7]-smooth*std::max(0.f,1-std::abs(d)*16));
                }
                out->lin[(size_t(y)*cw+x)*3+k]=uint16_t(std::lround(std::clamp(
                    (lum+delta+(c[k]-lum)*sat+detail)*4096.f,0.f,65535.f)));
            }
        }
        return registerImage(out);
    } catch(const std::bad_alloc&) { return 0; }
}
