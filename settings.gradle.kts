rootProject.name = "compose-richeditor"
enableFeaturePreview("TYPESAFE_PROJECT_ACCESSORS")

pluginManagement {
    includeBuild("convention-plugins")
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    @Suppress("UnstableApiUsage")
    repositories {
        google()
        mavenCentral()
    }
}

plugins {
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}

include(
    ":richeditor-compose",
    ":richeditor-compose-foundation",
    ":richeditor-compose-material",
    ":richeditor-compose-coil3",
    ":richeditor-compose-json",

    ":sample:android",
    ":sample:desktop",
    ":sample:web",
    ":sample:common",
)
