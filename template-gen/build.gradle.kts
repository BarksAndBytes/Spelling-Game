plugins {
    id("org.jetbrains.kotlin.jvm")
    application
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
    implementation(project(":recognizer"))
}

application {
    mainClass.set("TemplateGenKt")
}

tasks.named<JavaExec>("run") {
    workingDir = rootProject.projectDir
}
