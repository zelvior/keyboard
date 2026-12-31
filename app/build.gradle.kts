import java.io.File

// Release signing is opt-in via CI secrets / local env vars. When no keystore
// is configured the release build falls back to the debug key so that APKs
// built by GitHub Actions remain installable for testing. For Play Store,
// set the four RELEASE_* environment variables (see README).
val releaseKeystorePath = System.getenv("RELEASE_KEYSTORE_FILE")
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
                storeFile = file(releaseKeystorePath!!)
                storePassword = System.getenv("RELEASE_STORE_PASSWORD") ?: ""
                keyAlias = System.getenv("RELEASE_KEY_ALIAS") ?: ""
                keyPassword = System.getenv("RELEASE_KEY_PASSWORD") ?: ""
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
