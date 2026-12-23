// Standalone JVM build of the shared analysis code (no Android SDK needed).
// The Android app compiles the same sources from src/main/kotlin.
rootProject.name = "putt-analysis"
val centralMirror = "https://maven-central.storage-download.googleapis.com/maven2/"
pluginManagement {
    repositories {
        maven("https://maven-central.storage-download.googleapis.com/maven2/")
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositories {
        maven(centralMirror)
        mavenCentral()
    }
}
