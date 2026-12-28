plugins {
    id("com.android.application")
    kotlin("plugin.compose")
    id("com.google.devtools.ksp")
}
android {
    namespace = "at.quickme.takt"
    compileSdk { version = release(37) { minorApiLevel = 1 } }
    val signing = File(System.getProperty("user.home"), ".config/takt-signing")
    if (signing.resolve("release.p12").exists()) {
        val owner = signingConfigs.create("owner") {
            storeFile = signing.resolve("release.p12")
            storePassword = signing.resolve("storepass").readText().trim()
            keyAlias = "takt"
            keyPassword = storePassword
        }
        buildTypes.getByName("release") { signingConfig = owner }
    }
    defaultConfig {
        applicationId = "at.quickme.takt"
        minSdk = 34
        targetSdk = 37
        versionCode = 1
        versionName = "0.1.0"
    }
}
dependencies {
    implementation(project(":shared"))
    implementation("androidx.activity:activity-compose:1.13.1")
    implementation("androidx.health.connect:connect-client:1.1.0")
    implementation("androidx.appfunctions:appfunctions:1.0.0")
    ksp("androidx.appfunctions:appfunctions-compiler:1.0.0")
}
