@file:Suppress("UnstableApiUsage")

pluginManagement {
    repositories {
        google()
        // Google's Maven Central mirror avoids HTTP 429 rate-limits on CI runners.
        maven("https://maven-central.storage-download.googleapis.com/maven2/") {
            name = "mavenCentralMirror"
        }
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        // Google's Maven Central mirror avoids HTTP 429 rate-limits on CI runners.
        maven("https://maven-central.storage-download.googleapis.com/maven2/") {
            name = "mavenCentralMirror"
        }
        mavenCentral()
        maven("https://jitpack.io")
    }
}

rootProject.name = "Tsubaky"
include(":app")
include(":desktop")