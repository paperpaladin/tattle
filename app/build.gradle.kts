// SPDX-License-Identifier: GPL-3.0-or-later
plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "io.github.paperpaladin.tattle"
    // The pinned Compose libraries need API 37.2 to compile against. targetSdk stays the major level.
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        applicationId = "io.github.paperpaladin.tattle"
        minSdk = 26
        targetSdk = 37
        versionCode = 1
        versionName = "0.1.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildTypes {
        debug {
            // A second applicationId signed with the debug key. Installing it next to the
            // release build shows which identifiers differ per app and per signing key.
            applicationIdSuffix = ".debug"
        }
    }

    buildFeatures {
        compose = true
    }

    lint {
        // The app calls restricted APIs without their permission on purpose, to show the
        // refusal. Every such call sits inside field(), which catches the exception.
        disable += "MissingPermission"
        // One SharedPreferences call does not justify a core-ktx dependency.
        disable += "UseKtx"
    }

    // Reproducible builds: no Google-encrypted dependency blob in the APK.
    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }
}

dependencies {
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.material3)
    implementation(libs.activity.compose)

    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.test.junit)
    androidTestImplementation(libs.androidx.test.runner)
}
