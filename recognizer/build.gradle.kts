plugins {
    id("org.jetbrains.kotlin.jvm")
}

// Target Java 17 bytecode so the Android app can use this module directly.
java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) }
}

dependencies {
    testImplementation(kotlin("test"))
}

tasks.test {
    useJUnitPlatform()
    // Optional: point at a full-size photo to run the extra photo test, e.g.
    // ./gradlew :recognizer:test -PtilePhoto=/path/to/photo.jpg -PtileWord=LINCOLN
    findProperty("tilePhoto")?.let { systemProperty("tilePhoto", it) }
    findProperty("tileWord")?.let { systemProperty("tileWord", it) }
    testLogging { showStandardStreams = true }
}
