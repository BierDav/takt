plugins {
    kotlin("multiplatform") version "2.5.0" apply false
    kotlin("jvm") version "2.5.0" apply false
    kotlin("plugin.compose") version "2.5.0" apply false
    kotlin("plugin.serialization") version "2.5.0" apply false
    id("com.android.kotlin.multiplatform.library") version "9.5.3" apply false
    id("com.android.application") version "9.5.3" apply false
    id("org.jetbrains.compose") version "1.13.0" apply false
    id("com.google.devtools.ksp") version "2.3.16" apply false
    id("at.quickme.overdub") version "0.1.0-beta.5" apply false
}
