plugins {
    // The Android Gradle plugin is declared in app/build.gradle.kts, so this
    // root build works on machines without Google's Maven repository or an SDK.
    id("org.jetbrains.kotlin.jvm") version "2.2.0" apply false
}
