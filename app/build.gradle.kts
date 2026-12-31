import java.io.File

// Signing: CI secrets / env vars win; otherwise the keystore committed
// at keystore/zelvi-release.keystore (alias "zelvi") is used, so release
// APKs always carry a stable signature and install as updates.
val repoKeystore = File(rootDir, "keystore/zelvi-release.keystore")
val releaseKeystorePath = System.getenv("RELEASE_KEYSTORE_FILE")
    ?: repoKeystore.absolutePath
val hasReleaseKeystore =
    !releaseKeystorePath.isNullOrBlank() && File(releaseKeystorePath).exists()

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.zelvior.keyboard"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.zelvior.keyboard"
        // Android 5.0+. Pure framework Kotlin, zero AndroidX, zero native
        // libraries: one universal APK runs on armeabi-v7a, arm64-v8a and x86.
        minSdk = 21
        targetSdk = 35
        versionCode = 1
        versionName = "1.0.0"
    }

    signingConfigs {
        create("release") {
            if (hasReleaseKeystore) {
                storeFile = file(releaseKeystorePath)
                storePassword = System.getenv("RELEASE_STORE_PASSWORD")
                    ?: "zelvi-release"
                keyAlias = System.getenv("RELEASE_KEY_ALIAS") ?: "zelvi"
                keyPassword = System.getenv("RELEASE_KEY_PASSWORD")
                    ?: "zelvi-release"
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            signingConfig = signingConfigs.getByName(
                if (hasReleaseKeystore) "release" else "debug"
            )
        }
        debug {
            // Debug APKs shipped by CI are also universal (no ABI splits).
        }
    }

    splits {
        abi {
            isEnable = false
            isUniversalApk = true
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
}

dependencies {
    // Intentionally dependency-free at runtime (framework only) to stay
    // lightweight. JUnit is test-only.
    testImplementation("junit:junit:4.13.2")
}
