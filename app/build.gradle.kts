plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
    id("app.cash.sqldelight")
}

sqldelight {
    databases {
        create("DarkroomDatabase") {
            packageName.set("com.lx3.mfilm.db")
            srcDirs("src/main/sqldelight")
        }
    }
}

android {
    namespace = "com.lx3.mfilm"
    compileSdk = 35
    ndkVersion = "28.2.13676358"

    defaultConfig {
        applicationId = "com.lx3.mfilm"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "1.0.0-alpha"
        testInstrumentationRunner = "com.lx3.mfilm.AdjustmentChecks"

        ndk {
            abiFilters += listOf("arm64-v8a", "armeabi-v7a", "x86_64")
        }

        externalNativeBuild {
            cmake {
                cppFlags += listOf("-std=c++17", "-O3", "-fexceptions")
                arguments += listOf("-DANDROID_STL=c++_static")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
        debug {
            isDebuggable = true
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        compose = true
    }

    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.22.1"
        }
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

dependencies {
    implementation("com.google.mediapipe:tasks-vision:0.10.21")
    val composeBom = platform("androidx.compose:compose-bom:2024.10.01")
    implementation(composeBom)

    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.6")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.6")
    implementation("androidx.activity:activity-compose:1.9.3")

    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")

    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    implementation("androidx.exifinterface:exifinterface:1.3.7")
    implementation("androidx.documentfile:documentfile:1.0.1")
    // Shared metadata parser (replaces hand-rolled TIFF tag 0x002E & JPEG marker slicing)
    implementation("com.drewnoakes:metadata-extractor:2.19.0")
    // Official OpenCV Android SDK (replaces hand-rolled bilateral/denoise/resize/blur loops)
    implementation("org.opencv:opencv:4.12.0")
    // Jetpack DataStore & Coil 3 (matches Desktop)
    implementation("androidx.datastore:datastore-preferences:1.1.4")
    implementation("io.coil-kt.coil3:coil-compose:3.1.0")

    // USB Mass Storage (MSC / FAT32) direct reader — upstream 0.10.0 AAR minus buggy ScsiBlockDevice (Issue #410 fixed in src/main/java)
    implementation(files("libs/libaums-0.10.0-patched.aar"))

    // Jetpack Media3 Transformer + OpenGL ES Effects for GPU video film grading
    implementation("androidx.media3:media3-transformer:1.4.1")
    implementation("androidx.media3:media3-effect:1.4.1")
    implementation("androidx.media3:media3-common:1.4.1")
    // Official ZXing core for standards-compliant QR codes on recipe share cards (Apache-2.0)
    implementation("com.google.zxing:core:3.5.3")
    // Mature open-source OpenAI/DeepSeek Kotlin SDK (streaming + reasoningContent + typed Function Calling) & Compose M3 Markdown
    implementation("com.aallam.openai:openai-client:4.1.0")
    implementation("io.ktor:ktor-client-okhttp:3.0.2")
    implementation("io.ktor:ktor-client-content-negotiation:3.0.2")
    implementation("io.ktor:ktor-serialization-kotlinx-json:3.0.2")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")
    implementation("com.mikepenz:multiplatform-markdown-renderer-m3:0.29.0")
    // Official SQLDelight cross-platform SQLite persistence (replaces flat JSON / SharedPreferences pseudo-DBs)
    implementation("app.cash.sqldelight:android-driver:2.0.2")
    implementation("app.cash.sqldelight:coroutines-extensions:2.0.2")
    // Official Jetpack WorkManager for resilient background darkroom scan/analysis jobs
    implementation("androidx.work:work-runtime-ktx:2.9.1")

    debugImplementation("androidx.compose.ui:ui-tooling")
}
