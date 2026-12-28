import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    kotlin("multiplatform")
    kotlin("plugin.compose")
    kotlin("plugin.serialization")
    id("org.jetbrains.compose")
    id("com.android.kotlin.multiplatform.library")
    id("at.quickme.overdub")
}

overdub {
    release = "0.1.0"
    keep = """Updates\.kt|Sync\.kt|Store\.kt|Main\.kt"""
}

kotlin {
    jvm("desktop")
    android {
        namespace = "at.quickme.takt.shared"
        compileSdk { version = release(37) { minorApiLevel = 1 } }
        minSdk = 34
        compilerOptions { jvmTarget = JvmTarget.JVM_17 }
        androidResources.enable = true
    }
    sourceSets {
        commonMain.dependencies {
            api("org.jetbrains.compose.material3:material3:1.13.0")
            implementation("org.jetbrains.compose.foundation:foundation:1.13.0")
            implementation("org.jetbrains.compose.components:components-resources:1.13.0")
            implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.13.0")
            api("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.11.0")
        }
        androidMain { kotlin.srcDir("src/portable/kotlin") }
        named("desktopMain") {
            kotlin.srcDir("src/portable/kotlin")
            dependencies { implementation(compose.desktop.currentOs) }
        }
        named("desktopTest").dependencies { implementation(kotlin("test")) }
    }
}

compose.resources { packageOfResClass = "at.quickme.takt.resources" }

compose.desktop.application {
    mainClass = "at.quickme.takt.MainKt"
    nativeDistributions {
        packageName = "Takt"
        packageVersion = "1.0.0"
        modules("java.net.http", "java.logging", "jdk.crypto.ec")
        macOS {
            bundleID = "at.quickme.takt"
            iconFile.set(rootProject.file("brand/icon.icns"))
        }
    }
}
