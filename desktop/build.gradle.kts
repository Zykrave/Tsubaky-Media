import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.serialization)
    alias(libs.plugins.compose.compiler)
    alias(libs.plugins.compose.multiplatform)
}

kotlin {
    jvmToolchain(21)
}

dependencies {
    implementation(compose.desktop.currentOs)
    implementation(compose.material3)
    implementation(compose.materialIconsExtended)
    implementation(libs.okhttp)
    implementation(libs.serialization.json)
    implementation(libs.coroutines.core)
    implementation("net.java.dev.jna:jna:5.14.0")
    implementation("net.java.dev.jna:jna-platform:5.14.0")
    implementation("org.graalvm.polyglot:polyglot:24.1.2")
    implementation("org.graalvm.js:js-language:24.1.2")
    implementation("org.jsoup:jsoup:1.18.3")
}

val stagedAppResourcesDir = layout.buildDirectory.dir("app-resources")

val stageWindowsNativeLibs by tasks.registering(Sync::class) {
    from(layout.projectDirectory.dir("libs")) {
        include("*.dll")
    }
    into(stagedAppResourcesDir.map { it.dir("windows/libs") })
}

compose.desktop {
    application {
        mainClass = "MainKt"

        nativeDistributions {
            targetFormats(TargetFormat.Exe, TargetFormat.Msi)
            packageName = "Tsubaky-Media"
            packageVersion = "1.1.6"
            modules("java.instrument", "java.net.http", "jdk.httpserver", "jdk.unsupported")
            appResourcesRootDir.set(stagedAppResourcesDir)

            windows {
                iconFile.set(project.file("src/main/resources/icon.ico"))
                menu = true
                menuGroup = "Tsubaky Media"
                shortcut = true
                dirChooser = true
                perUserInstall = true
            }
        }
    }
}

tasks.matching { it.name == "prepareAppResources" }.configureEach {
    dependsOn(stageWindowsNativeLibs)
}
