import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl

plugins {
    kotlin("multiplatform")
    kotlin("plugin.compose")
    kotlin("plugin.serialization")
    id("org.jetbrains.compose")
}

// Compile the same Kotlin and Compose resources as the installed clients.
// Overdub currently instruments only the native app module.
val sharedSources = rootProject.layout.projectDirectory.dir("shared/src/commonMain")
kotlin {
    @OptIn(ExperimentalWasmDsl::class)
    wasmJs {
        outputModuleName.set("takt")
        browser { commonWebpackConfig { outputFileName = "takt.js" } }
        binaries.executable()
    }
    sourceSets {
        commonMain {
            kotlin.srcDir(sharedSources.dir("kotlin"))
            dependencies {
                implementation("org.jetbrains.compose.material3:material3:1.13.0")
                implementation("org.jetbrains.compose.foundation:foundation:1.13.0")
                implementation("org.jetbrains.compose.ui:ui:1.13.0")
                implementation("org.jetbrains.compose.components:components-resources:1.13.0")
                implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.13.0")
                implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.11.0")
            }
        }
    }
}

compose.resources {
    packageOfResClass = "at.quickme.takt.resources"
    customDirectory("commonMain", provider { sharedSources.dir("composeResources") })
}
