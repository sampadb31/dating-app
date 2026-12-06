import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "app.wingman"
    compileSdk = 36

    defaultConfig {
        applicationId = "app.wingman"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "1.0"
    }

    buildTypes {
        release {
            // Not shrunk: the Claude SDK reads its own classes by reflection, and a full build is the
            // safest choice for an app installed by hand. Signed with the debug key so it installs directly.
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    packaging {
        resources {
            excludes += setOf(
                "META-INF/DEPENDENCIES",
                "META-INF/LICENSE*",
                "META-INF/NOTICE*",
                "META-INF/INDEX.LIST",
                "META-INF/versions/9/module-info.class",
                "META-INF/*.md",
            )
        }
    }

    lint {
        abortOnError = true
        checkReleaseBuilds = true
    }

    // Robolectric smoke tests: run the real screens and the accessibility service on the JVM.
    testOptions {
        unitTests {
            isIncludeAndroidResources = true
            all { it.systemProperty("robolectric.graphicsMode", "LEGACY") }
        }
    }
}

kotlin {
    compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
}

dependencies {
    implementation(project(":core"))

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.18.1") {
        // Native graphics libraries: only needed for pixel screenshots, which these tests don't take.
        exclude(group = "org.robolectric", module = "nativeruntime-dist-compat")
    }
}
