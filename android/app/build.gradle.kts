plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.chaquo.python")
}

val appVersionCode = (findProperty("appVersionCode") as String?)?.toInt() ?: 1
val appVersionName = (findProperty("appVersionName") as String?) ?: "1.0.0-dev"

android {
    namespace = "com.sahatanas.reavideo"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.sahatanas.reavideo"
        minSdk = 24
        targetSdk = 34
        versionCode = appVersionCode
        versionName = appVersionName
        ndk { abiFilters += listOf("arm64-v8a") }
    }

    signingConfigs {
        create("release") {
            // Same key every build, so a new release installs over the old one.
            storeFile = file(System.getenv("REA_KEYSTORE") ?: "reavideo.keystore")
            storePassword = System.getenv("REA_KEYSTORE_PASSWORD") ?: "reavideo123"
            keyAlias = System.getenv("REA_KEY_ALIAS") ?: "reavideo"
            keyPassword = System.getenv("REA_KEY_PASSWORD") ?: "reavideo123"
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("release")
        }
        debug {
            signingConfig = signingConfigs.getByName("release")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { compose = true }

    lint {
        checkReleaseBuilds = false
        abortOnError = false
    }

    packaging {
        // ffmpeg / ffprobe ship as lib*.so executables: they must be extracted to disk to run.
        jniLibs { useLegacyPackaging = true }
    }
}

chaquopy {
    defaultConfig {
        version = "3.10"
        System.getenv("CHAQUOPY_BUILD_PYTHON")?.let { buildPython(it) }
        pip {
            install("numpy")
            install("opencv-python-headless")
            install("Pillow")
            install("PyYAML")
        }
        // rea_video reads its capability YAML files next to its modules
        extractPackages("rea_video")
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.10.01")
    implementation(composeBom)
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.media3:media3-exoplayer:1.4.1")
    implementation("androidx.media3:media3-ui:1.4.1")
}
