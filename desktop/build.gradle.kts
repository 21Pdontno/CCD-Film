import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

plugins {
    kotlin("jvm") version "2.0.21"
    kotlin("plugin.serialization") version "2.0.21"
    id("org.jetbrains.kotlin.plugin.compose") version "2.0.21"
    id("app.cash.sqldelight") version "2.0.2"
    application
}
sqldelight {
    databases {
        create("DarkroomDatabase") {
            packageName.set("com.lx3.mfilm.db")
            srcDirs("../app/src/main/sqldelight")
        }
    }
}
repositories { mavenCentral(); google() }
dependencies {
    implementation("org.jetbrains.compose.desktop:desktop-jvm-windows-x64:1.7.3")
    implementation("org.jetbrains.compose.material3:material3-desktop:1.7.3")
    implementation("org.jetbrains.compose.material:material-icons-extended-desktop:1.7.3")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-swing:1.9.0")
    implementation("com.google.code.gson:gson:2.10.1")
    implementation("com.drewnoakes:metadata-extractor:2.19.0")
    // Official Model Context Protocol Kotlin SDK matching Kotlin 2.0.21 (replaces hand-rolled JSON-RPC stdio server)
    implementation("io.modelcontextprotocol:kotlin-sdk:0.4.0")
    implementation("org.slf4j:slf4j-nop:2.0.16")
    // TwelveMonkeys ImageIO plugins + Apache Commons Imaging (native JVM decode/encode & EXIF, eliminates Python bridge for JPEG/WebP/TIFF/BMP)
    implementation("com.twelvemonkeys.imageio:imageio-core:3.15.3")
    implementation("com.twelvemonkeys.imageio:imageio-jpeg:3.15.3")
    implementation("com.twelvemonkeys.imageio:imageio-tiff:3.15.3")
    implementation("com.twelvemonkeys.imageio:imageio-webp:3.15.3")
    implementation("com.twelvemonkeys.imageio:imageio-bmp:3.15.3")
    implementation("org.apache.commons:commons-imaging:1.0.0-alpha6")
    // Multiplatform DataStore & Coil 3 for Desktop
    implementation("androidx.datastore:datastore-preferences-core:1.1.4")
    implementation("io.coil-kt.coil3:coil-compose:3.1.0")
    // OpenCV native bindings for Windows x64 (replaces hand-rolled bilateral/denoise/resize/blur loops)
    implementation("org.openpnp:opencv:4.9.0-0")
    // Official ZXing core for standards-compliant QR codes on recipe share cards (Apache-2.0)
    implementation("com.google.zxing:core:3.5.3")
    // Mature open-source OpenAI/DeepSeek Kotlin SDK (streaming + reasoningContent + typed Function Calling) & Compose M3 Markdown
    implementation("com.aallam.openai:openai-client:4.1.0")
    implementation("io.ktor:ktor-client-okhttp:3.0.2")
    implementation("io.ktor:ktor-client-content-negotiation:3.0.2")
    implementation("io.ktor:ktor-serialization-kotlinx-json:3.0.2")
    // Official Ktor embedded server (replaces hand-rolled com.sun.net.httpserver.HttpServer in LiveCanvasBridge & LanRelayServer)
    implementation("io.ktor:ktor-server-cio:3.0.2")
    implementation("io.ktor:ktor-server-content-negotiation:3.0.2")
    implementation("io.ktor:ktor-server-rate-limit:3.0.2")
    // Official SQLDelight SQLite driver (shares exact schema with Android)
    implementation("app.cash.sqldelight:sqlite-driver:2.0.2")
    implementation("app.cash.sqldelight:coroutines-extensions:2.0.2")
    // Official JNA Platform for Windows DPAPI secret encryption (replaces plaintext Desktop API key storage)
    implementation("net.java.dev.jna:jna-platform:5.19.1")
    // Official AndroidX Collection LruCache (replaces hand-rolled O(n^2) Desktop LruCache)
    implementation("androidx.collection:collection:1.4.5")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")
    implementation("com.mikepenz:multiplatform-markdown-renderer-m3:0.29.0")
}
application { mainClass.set("DesktopKt") }
val shared = file("../app/src/main/java/com/lx3/mfilm")
kotlin.sourceSets.main {
    listOf("ui","model","settings","nativebridge","ai").forEach { kotlin.srcDir(shared.resolve(it)) }
    kotlin.exclude("AndroidLandmarks.kt", "DarkroomScanWorker.kt")
}
sourceSets.main { resources.srcDir("../app/src/main/assets") }
tasks.register<Sync>("bundle") {
    val rtFiles = configurations.runtimeClasspath
    from(rtFiles.map { cfg -> cfg.files.filterNot { it.name.startsWith("opencv-") } }, tasks.jar)
    into(layout.buildDirectory.dir("bundle"))
    doLast {
        // Strip unused Linux/macOS/x86_32/ARM native binaries from opencv-*.jar (~80 MB saved on Windows portable zip)
        val cvJar = rtFiles.get().files.firstOrNull { it.name.startsWith("opencv-") }
        if (cvJar != null) {
            val dst = layout.buildDirectory.file("bundle/${cvJar.name}").get().asFile
            ZipFile(cvJar).use { zin ->
                ZipOutputStream(dst.outputStream().buffered()).use { zout ->
                    val entries = zin.entries()
                    while (entries.hasMoreElements()) {
                        val e = entries.nextElement()
                        val n = e.name
                        if (n.startsWith("nu/pattern/opencv/linux/") ||
                            n.startsWith("nu/pattern/opencv/osx/") ||
                            n.startsWith("nu/pattern/opencv/windows/x86_32/") ||
                            n.startsWith("nu/pattern/opencv/windows/ARM")
                        ) continue
                        zout.putNextEntry(ZipEntry(n))
                        if (!e.isDirectory) zin.getInputStream(e).use { inp -> inp.copyTo(zout) }
                        zout.closeEntry()
                    }
                }
            }
        }
    }
}
tasks.register("resolveDesktop") { doLast { configurations.runtimeClasspath.get().files.forEach { println(it.name) } } }

tasks.register<JavaExec>("mcp") {
    dependsOn(tasks.classes)
    classpath=sourceSets.main.get().runtimeClasspath
    mainClass.set("McpServerKt")
    standardInput=System.`in`
    val dist=layout.buildDirectory.get().asFile
    systemProperty("ccd.home",dist.absolutePath)
    systemProperty("ccd.data",dist.resolve("mcp-data").absolutePath)
    systemProperty("ccd.output",dist.resolve("mcp-output").absolutePath)
    systemProperty("java.library.path",dist.resolve("native").absolutePath)
    environment("PATH",dist.resolve("native").absolutePath+";"+System.getenv("PATH"))
    maxHeapSize="3g"
}

tasks.register<JavaExec>("guardrailTest") {
    dependsOn(tasks.testClasses)
    classpath = sourceSets.test.get().runtimeClasspath
    mainClass.set("GuardrailTestKt")
    val dist = layout.buildDirectory.get().asFile
    systemProperty("ccd.home", dist.absolutePath)
    systemProperty("ccd.data", dist.resolve("guardrail-data").absolutePath)
    systemProperty("ccd.output", dist.resolve("guardrail-output").absolutePath)
    systemProperty("java.library.path", dist.resolve("native").absolutePath)
    environment("PATH", dist.resolve("native").absolutePath + ";" + System.getenv("PATH"))
    jvmArgs("-Dfile.encoding=UTF-8")
    maxHeapSize = "2g"
}

tasks.register<JavaExec>("v21smoke") {
    dependsOn(tasks.testClasses)
    classpath = sourceSets.test.get().runtimeClasspath
    mainClass.set("V21SmokeKt")
    val dist = layout.buildDirectory.get().asFile
    systemProperty("ccd.home", dist.absolutePath)
    systemProperty("ccd.data", dist.resolve("v21smoke-data").absolutePath)
    systemProperty("ccd.output", dist.resolve("v21smoke-output").absolutePath)
    systemProperty("java.library.path", dist.resolve("native").absolutePath)
    environment("PATH", dist.resolve("native").absolutePath + ";" + System.getenv("PATH"))
    jvmArgs("-Dfile.encoding=UTF-8")
    maxHeapSize = "3g"
}

tasks.register<JavaExec>("aiStress") {
    dependsOn(tasks.testClasses)
    classpath = sourceSets.test.get().runtimeClasspath
    mainClass.set("MultiTurnStressTestKt")
    val dist = layout.buildDirectory.get().asFile
    systemProperty("ccd.home", dist.absolutePath)
    systemProperty("ccd.data", dist.resolve("aistress-data").absolutePath)
    systemProperty("ccd.output", dist.resolve("aistress-output").absolutePath)
    systemProperty("java.library.path", dist.resolve("native").absolutePath)
    environment("PATH", dist.resolve("native").absolutePath + ";" + System.getenv("PATH"))
    jvmArgs("-Dfile.encoding=UTF-8")
    maxHeapSize = "3g"
}

tasks.register<JavaExec>("v2LiveTest") {
    dependsOn(tasks.testClasses)
    classpath = sourceSets.test.get().runtimeClasspath
    mainClass.set("V2LiveTestKt")
    val dist = layout.buildDirectory.get().asFile
    systemProperty("ccd.home", dist.absolutePath)
    systemProperty("ccd.data", dist.resolve("v2live-data").absolutePath)
    systemProperty("ccd.output", dist.resolve("v2live-output").absolutePath)
    systemProperty("java.library.path", dist.resolve("native").absolutePath)
    environment("PATH", dist.resolve("native").absolutePath + ";" + System.getenv("PATH"))
    jvmArgs("-Dfile.encoding=UTF-8")
    maxHeapSize = "3g"
}

tasks.register<JavaExec>("v22LiveTest") {
    dependsOn(tasks.testClasses)
    classpath = sourceSets.test.get().runtimeClasspath
    mainClass.set("V22LiveTestKt")
    val dist = layout.buildDirectory.get().asFile
    systemProperty("ccd.home", dist.absolutePath)
    systemProperty("ccd.data", dist.resolve("v22live-data").absolutePath)
    systemProperty("ccd.output", dist.resolve("v22live-output").absolutePath)
    systemProperty("java.library.path", dist.resolve("native").absolutePath)
    environment("PATH", dist.resolve("native").absolutePath + ";" + System.getenv("PATH"))
    jvmArgs("-Dfile.encoding=UTF-8")
    maxHeapSize = "3g"
}

tasks.register<JavaExec>("sliderTest") {
    dependsOn(tasks.testClasses)
    classpath = sourceSets.test.get().runtimeClasspath
    mainClass.set("SliderSensitivityTestKt")
    val dist = layout.buildDirectory.get().asFile
    systemProperty("ccd.home", dist.absolutePath)
    systemProperty("ccd.data", dist.resolve("slider-data").absolutePath)
    systemProperty("ccd.output", dist.resolve("slider-output").absolutePath)
    systemProperty("java.library.path", dist.resolve("native").absolutePath)
    environment("PATH", dist.resolve("native").absolutePath + ";" + System.getenv("PATH"))
    jvmArgs("-Dfile.encoding=UTF-8")
    maxHeapSize = "3g"
}

tasks.register<JavaExec>("smoke") {
    dependsOn(tasks.testClasses)
    classpath=sourceSets.test.get().runtimeClasspath
    mainClass.set("SmokeKt")
    val dist=layout.buildDirectory.get().asFile
    systemProperty("ccd.home",dist.absolutePath)
    systemProperty("ccd.data",dist.resolve("smoke").absolutePath)
    systemProperty("java.library.path",dist.resolve("native").absolutePath)
    environment("PATH",dist.resolve("native").absolutePath+";"+System.getenv("PATH"))
    args(project.findProperty("samples") ?: "../../scratch/check-raw",
        project.findProperty("portrait") ?: "../../scratch/pexels_samples/01_portrait.jpg")
    project.findProperty("cardIndexOnly")?.let { args(it) }
    maxHeapSize="3g"
}
