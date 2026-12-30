import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.sqldelight)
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
    implementation(libs.compose.desktop.win64)
    implementation(libs.compose.material3.desktop)
    implementation(libs.compose.icons.desktop)
    implementation(libs.compose.splitpane.desktop)
    implementation(libs.kotlinx.coroutines.swing)
    implementation(libs.gson)
    implementation(libs.metadata.extractor)
    implementation(libs.mcp.kotlin.sdk)
    implementation(libs.slf4j.nop)
    implementation(libs.twelvemonkeys.core)
    implementation(libs.twelvemonkeys.jpeg)
    implementation(libs.twelvemonkeys.tiff)
    implementation(libs.twelvemonkeys.webp)
    implementation(libs.twelvemonkeys.bmp)
    implementation(libs.commons.imaging)
    implementation(libs.datastore.preferences.core)
    implementation(libs.coil.compose)
    implementation(libs.opencv.desktop)
    implementation(libs.zxing.core)
    implementation(libs.openai.client)
    implementation(libs.ktor.client.okhttp)
    implementation(libs.ktor.client.content.negotiation)
    implementation(libs.ktor.serialization.kotlinx.json)
    implementation(libs.ktor.server.cio)
    implementation(libs.ktor.server.content.negotiation)
    implementation(libs.ktor.server.rate.limit)
    implementation(libs.sqldelight.sqlite)
    implementation(libs.sqldelight.coroutines)
    implementation(libs.jna.platform)
    implementation(libs.androidx.collection)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.markdown.renderer.m3)

    // Official JUnit 5 + Coroutines Test suite
    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.junit.jupiter)
    testRuntimeOnly(libs.junit.platform.launcher)
    testImplementation(libs.kotlinx.coroutines.test)
}

tasks.test {
    useJUnitPlatform()
    val dist = layout.buildDirectory.get().asFile
    systemProperty("ccd.home", dist.absolutePath)
    systemProperty("ccd.data", dist.resolve("junit-data").absolutePath)
    systemProperty("ccd.output", dist.resolve("junit-output").absolutePath)
    systemProperty("java.library.path", dist.resolve("native").absolutePath)
    environment("PATH", dist.resolve("native").absolutePath + ";" + System.getenv("PATH"))
    jvmArgs("-Dfile.encoding=UTF-8")
    maxHeapSize = "3g"
    testLogging {
        events("passed", "skipped", "failed")
    }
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
