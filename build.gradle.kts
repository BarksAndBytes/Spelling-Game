buildscript {
    // The Android Gradle plugin is only put on the classpath when the app module is
    // included (see settings.gradle.kts), so the recognizer can be built and tested on
    // machines without an Android SDK or access to Google's Maven repository.
    val hasAndroidSdk = System.getenv("ANDROID_HOME") != null ||
        System.getenv("ANDROID_SDK_ROOT") != null ||
        file("local.properties").let { it.exists() && it.readText().contains("sdk.dir") }
    repositories {
        google()
        mavenCentral()
    }
    dependencies {
        if (hasAndroidSdk) classpath("com.android.tools.build:gradle:8.11.1")
    }
}

plugins {
    id("org.jetbrains.kotlin.jvm") version "2.2.0" apply false
    id("org.jetbrains.kotlin.android") version "2.2.0" apply false
    id("org.jetbrains.kotlin.plugin.serialization") version "2.2.0" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.2.0" apply false
}
