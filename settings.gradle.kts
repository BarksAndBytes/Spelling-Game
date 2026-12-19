pluginManagement {
    repositories {
        google()
        gradlePluginPortal()
        mavenCentral()
    }
}

dependencyResolutionManagement {
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "SpellingGame"

// Pure Kotlin recognition core: builds and tests on any JVM, no Android SDK needed.
include(":recognizer")
// Game rules, word sets, saved data and backups: also plain Kotlin, tested without Android.
include(":core")
// Desktop tool that renders the letter templates bundled with the recognizer.
include(":template-gen")

// The Android app needs the Android SDK. Include it only when one is configured,
// so the recognizer can still be built and tested on machines without it.
val hasAndroidSdk = System.getenv("ANDROID_HOME") != null ||
    System.getenv("ANDROID_SDK_ROOT") != null ||
    file("local.properties").let { it.exists() && it.readText().contains("sdk.dir") }
if (hasAndroidSdk) {
    include(":app")
}
