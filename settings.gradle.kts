pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
    plugins {
        id("com.android.application") version "8.13.2"
        id("org.jetbrains.kotlin.android") version "2.3.21"
        id("org.jetbrains.kotlin.jvm") version "2.3.21"
    }
}

dependencyResolutionManagement {
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "wingman-android"

// `core` is plain Kotlin (prompts, screen-to-text, Claude calls) and builds anywhere.
// `app` is the Android app and needs the Android SDK. Pass -PcoreOnly=true to
// build and test just `core` on a machine without the Android SDK.
include(":core")
if (providers.gradleProperty("coreOnly").orNull != "true") {
    include(":app")
}
