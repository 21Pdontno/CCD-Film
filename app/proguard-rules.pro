# Keep JNI native bridge entry points and callbacks
-keep class com.lx3.mfilm.nativebridge.NativeFilmEngine { *; }
-keep class com.lx3.mfilm.nativebridge.PhotoEditor { *; }
-keep class com.lx3.mfilm.nativebridge.YuNetFaceDetector { *; }
-keep class com.lx3.mfilm.platform.** { *; }

# Keep kotlinx.serialization generated serializers and runtime
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** { *** Companion; }
-keepclasseswithmembers class kotlinx.serialization.json.** { kotlinx.serialization.KSerializer serializer(...); }
-keep,includedescriptorclasses class com.lx3.mfilm.**$$serializer { *; }
-keepclassmembers class com.lx3.mfilm.** {
    *** Companion;
}
-keepclasseswithmembers class com.lx3.mfilm.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# Keep OpenCV JNI / native classes
-keep class org.opencv.** { *; }
-dontwarn org.opencv.**

# Keep MediaPipe Tasks Vision & protobuf classes
-keep class com.google.mediapipe.** { *; }
-keep class com.google.protobuf.** { *; }
-dontwarn com.google.mediapipe.**
# MediaPipe shades auto-value/javapoet referencing compile-time javax.lang.model.*
-dontwarn javax.lang.model.**

# Keep libaums USB MSC classes
-keep class me.jahnen.libaums.** { *; }
-dontwarn me.jahnen.libaums.**

# Keep metadata-extractor, Adobe XMP Core, and ZXing
-keep class com.drew.** { *; }
-dontwarn com.drew.**
-keep class com.adobe.internal.xmp.** { *; }
-dontwarn com.adobe.internal.xmp.**
-keep class com.google.zxing.** { *; }

# Ktor / OkHttp / Coroutines / OpenAI client
-dontwarn io.ktor.**
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn java.lang.management.**
-keep class com.aallam.openai.** { *; }
-keep class io.ktor.** { *; }

# SQLDelight drivers
-keep class app.cash.sqldelight.** { *; }
-keep class com.lx3.mfilm.db.** { *; }

# Preserve source line numbers for readable crash traces
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
