pluginManagement {
    repositories { google(); mavenCentral(); gradlePluginPortal() }
}
dependencyResolutionManagement {
    repositories { google(); mavenCentral() }
}
apply(from = "gradle/overdub.settings.gradle.kts")
rootProject.name = "takt"
include(":web", ":shared", ":android", ":server")
