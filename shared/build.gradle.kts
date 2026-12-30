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
    keep = """Deployment\.kt|Updates\.kt|Sync\.kt|Store\.kt|Main\.kt"""
}

// Empty settings keep native builds local. Only a public verification key belongs in the app.
val origin = providers.gradleProperty("taktOrigin").orElse("").map { it.trim().trimEnd('/') }
val updateKey = providers.gradleProperty("taktUpdateKey").orElse("").map { it.trim() }
val settingsDir = layout.buildDirectory.dir("generated/taktSettings")
val generateTaktSettings by tasks.registering {
    inputs.property("origin", origin)
    inputs.property("updateKey", updateKey)
    outputs.dir(settingsDir)
    doLast {
        val url = origin.get()
        val key = updateKey.get()
        require(url.isEmpty() || url.matches(Regex("https://[a-zA-Z0-9.-]+(:[0-9]+)?"))) {
            "taktOrigin must be an HTTPS origin without a path"
        }
        require(key.isEmpty() || (url.isNotEmpty() && key.matches(Regex("[A-Za-z0-9+/]+=*")))) {
            "taktUpdateKey requires taktOrigin and a Base64 public key"
        }
        settingsDir.get().file("Deployment.kt").asFile.writeText(
            "package at.quickme.takt\n\ninternal const val taktOrigin = \"$url\"\n" +
                "internal const val taktUpdateKey = \"$key\"\n"
        )
    }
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
        androidMain {
            kotlin.srcDir("src/portable/kotlin")
            kotlin.srcDir(generateTaktSettings)
        }
        named("desktopMain") {
            kotlin.srcDir("src/portable/kotlin")
            kotlin.srcDir(generateTaktSettings)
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
