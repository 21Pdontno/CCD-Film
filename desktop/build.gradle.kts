plugins {
    kotlin("jvm") version "2.0.21"
    id("org.jetbrains.kotlin.plugin.compose") version "2.0.21"
    application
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
}
application { mainClass.set("DesktopKt") }
val shared = file("../app/src/main/java/com/lx3/mfilm")
kotlin.sourceSets.main {
    listOf("ui","model","settings","nativebridge","ai").forEach { kotlin.srcDir(shared.resolve(it)) }
    kotlin.exclude("AndroidLandmarks.kt")
}
sourceSets.main { resources.srcDir("../app/src/main/assets") }
tasks.register<Sync>("bundle") {
    from(configurations.runtimeClasspath, tasks.jar)
    into(layout.buildDirectory.dir("bundle"))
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
