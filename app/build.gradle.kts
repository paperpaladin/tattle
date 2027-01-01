// SPDX-License-Identifier: GPL-3.0-or-later
plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "io.github.paperpaladin.tattle"
    // The pinned Compose libraries need API 37.2 to compile against. targetSdk stays the major level.
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    // Pinned so the native build is repeatable. Both are installed offline; nothing is downloaded.
    ndkVersion = "29.0.14206865"

    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.31.6"
        }
    }

    defaultConfig {
        ndk {
            abiFilters += listOf("arm64-v8a", "armeabi-v7a", "x86_64", "x86")
        }
        applicationId = "com.paperpaladin.tattle"
        minSdk = 26
        targetSdk = 37
        versionCode = 1
        versionName = "0.1.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    // F-Droid signs its builds with its own key. A separate applicationId makes the F-Droid build
    // a separate app, so a phone can hold both and neither update is refused for a signature clash.
    flavorDimensions += "distribution"
    productFlavors {
        create("standard") {
            dimension = "distribution"
        }
        create("fdroid") {
            dimension = "distribution"
            applicationIdSuffix = ".fdroid"
        }
    }

    buildTypes {
        release {
            // Reproducible builds: this file records git state, so two builds of the same source
            // differed in it and nothing else.
            vcsInfo {
                include = false
            }
        }
        debug {
            // A second applicationId signed with the debug key. Installing it next to the
            // release build shows which identifiers differ per app and per signing key.
            // -Ptattle.idSuffix=.alt gives a third applicationId for that comparison.
            applicationIdSuffix = ".debug" + (providers.gradleProperty("tattle.idSuffix").orNull ?: "")
        }
    }

    buildFeatures {
        compose = true
        // The one AIDL file is the Shizuku user service in the elevated package.
        aidl = true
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
    // FileProvider, for sharing an export. Already resolved transitively at this version.
    implementation(libs.core)
    implementation(libs.serialization.json)
    // Home-screen widgets (Apache-2.0). Pulls in WorkManager and DataStore, which it needs for its own updates.
    // Its default theme is already Material 3 with wallpaper colours, so glance-material3 is not used.
    implementation(libs.glance.appwidget)
    // Optional elevated access through Shizuku (MIT, Maven Central). The api artifact is the client;
    // provider adds the ContentProvider that receives Shizuku's binder. Root needs no library: see ElevatedRunner.
    implementation(libs.shizuku.api)
    implementation(libs.shizuku.provider)

    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.test.junit)
    androidTestImplementation(libs.androidx.test.runner)
}
