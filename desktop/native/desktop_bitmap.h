#pragma once
#include <cstdint>
// Desktop pixels live in a direct RGBA buffer owned by the JVM bitmap.
struct AndroidBitmapInfo { uint32_t width,height; int format; };
constexpr int ANDROID_BITMAP_RESULT_SUCCESS=0, ANDROID_BITMAP_FORMAT_RGBA_8888=1;
inline int AndroidBitmap_getInfo(JNIEnv* env,jobject bitmap,AndroidBitmapInfo* info) {
    auto cls=env->GetObjectClass(bitmap);
    info->width=env->GetIntField(bitmap,env->GetFieldID(cls,"width","I"));
    info->height=env->GetIntField(bitmap,env->GetFieldID(cls,"height","I"));
    info->format=1;
    return 0;
}
inline int AndroidBitmap_lockPixels(JNIEnv* env,jobject bitmap,void** pixels) {
    auto cls=env->GetObjectClass(bitmap);
    auto buffer=env->GetObjectField(bitmap,env->GetFieldID(cls,"pixels","Ljava/nio/ByteBuffer;"));
    AndroidBitmapInfo info;
    AndroidBitmap_getInfo(env,bitmap,&info);
    if(env->GetDirectBufferCapacity(buffer)<4LL*info.width*info.height) return -1;
    *pixels=env->GetDirectBufferAddress(buffer);
    return *pixels ? 0 : -1;
}
inline int AndroidBitmap_unlockPixels(JNIEnv*,jobject) {return 0;}
