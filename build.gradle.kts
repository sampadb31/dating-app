// Versions are declared in settings.gradle.kts. Loading the plugins once here (not applied) keeps
// Gradle from loading the Kotlin plugin separately in each module.
plugins {
    id("com.android.application") apply false
    id("org.jetbrains.kotlin.android") apply false
    id("org.jetbrains.kotlin.jvm") apply false
}
