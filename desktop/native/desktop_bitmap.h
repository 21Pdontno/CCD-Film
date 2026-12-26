#pragma once
#include <cstdint>
// Desktop pixels live in a direct RGBA buffer owned by the JVM bitmap.
struct AndroidBitmapInfo { uint32_t width, height, stride; int format; };
constexpr int ANDROID_BITMAP_RESULT_SUCCESS=0, ANDROID_BITMAP_FORMAT_RGBA_8888=1;
inline int AndroidBitmap_getInfo(JNIEnv* env,jobject bitmap,AndroidBitmapInfo* info) {
    if (!env || !bitmap || !info) return -1;
    auto cls=env->GetObjectClass(bitmap);
    if (!cls) { if (env->ExceptionCheck()) env->ExceptionClear(); return -1; }
    auto wFid = env->GetFieldID(cls,"width","I");
    auto hFid = env->GetFieldID(cls,"height","I");
    env->DeleteLocalRef(cls);
    if (!wFid || !hFid) { if (env->ExceptionCheck()) env->ExceptionClear(); return -1; }
    jint w = env->GetIntField(bitmap, wFid);
    jint h = env->GetIntField(bitmap, hFid);
    if (w <= 0 || h <= 0 || w > 32768 || h > 32768) return -1;
    info->width = static_cast<uint32_t>(w);
    info->height = static_cast<uint32_t>(h);
    info->stride = static_cast<uint32_t>(w) * 4u;
    info->format = ANDROID_BITMAP_FORMAT_RGBA_8888;
    return ANDROID_BITMAP_RESULT_SUCCESS;
}
inline int AndroidBitmap_lockPixels(JNIEnv* env,jobject bitmap,void** pixels) {
    if (!env || !bitmap || !pixels) return -1;
    AndroidBitmapInfo info;
    if (AndroidBitmap_getInfo(env, bitmap, &info) != ANDROID_BITMAP_RESULT_SUCCESS) return -1;
    auto cls=env->GetObjectClass(bitmap);
    if (!cls) { if (env->ExceptionCheck()) env->ExceptionClear(); return -1; }
    auto bufFid = env->GetFieldID(cls,"pixels","Ljava/nio/ByteBuffer;");
    env->DeleteLocalRef(cls);
    if (!bufFid) { if (env->ExceptionCheck()) env->ExceptionClear(); return -1; }
    auto buffer=env->GetObjectField(bitmap, bufFid);
    if (!buffer) { if (env->ExceptionCheck()) env->ExceptionClear(); return -1; }
    uint64_t need = static_cast<uint64_t>(info.width) * static_cast<uint64_t>(info.height) * 4ULL;
    jlong cap = env->GetDirectBufferCapacity(buffer);
    void* addr = (cap >= 0 && static_cast<uint64_t>(cap) >= need) ? env->GetDirectBufferAddress(buffer) : nullptr;
    env->DeleteLocalRef(buffer);
    if (!addr) return -1;
    *pixels = addr;
    return ANDROID_BITMAP_RESULT_SUCCESS;
}
inline int AndroidBitmap_unlockPixels(JNIEnv*,jobject) {return 0;}
