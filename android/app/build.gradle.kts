plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

val youtubedlAndroid = "0.18.1"

android {
    namespace = "com.bajanbob.videodownloader"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.bajanbob.videodownloader"
        minSdk = 26          // Android 8+
        targetSdk = 35
        versionCode = 1
        versionName = "1.0"
        ndk {
            // Phones and tablets. Leaves out x86 (emulators) to keep the APK smaller.
            abiFilters += listOf("arm64-v8a", "armeabi-v7a")
        }
    }

    // A fixed signing key kept in the repo, so each new APK installs over the old one.
    signingConfigs {
        create("sideload") {
            storeFile = file("../videodownloader-sideload.keystore")
            storePassword = "vdl-sideload"
            keyAlias = "vdl"
            keyPassword = "vdl-sideload"
        }
    }
    buildTypes {
        getByName("debug") { signingConfig = signingConfigs.getByName("sideload") }
        getByName("release") {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("sideload")
        }
    }
    packaging {
        jniLibs { useLegacyPackaging = true }  // yt-dlp's Python runtime must be extracted on install
    }
    buildFeatures { viewBinding = false }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}

dependencies {
    implementation("io.github.junkfood02.youtubedl-android:library:$youtubedlAndroid")
    implementation("io.github.junkfood02.youtubedl-android:ffmpeg:$youtubedlAndroid")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")
}
