plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.tuxunled.android.legacy"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.tuxunled.android.legacy"
        minSdk = 21
        targetSdk = 35
        versionCode = 10
        versionName = "0.10.0"
        // v0.9.0 slimming: drop every library's unneeded
        // translations (AppCompat alone ships over a hundred
        // languages). Keep only the twelve the app ships —
        // zh-rTW must be listed explicitly, "zh" does not
        // cover it. The default values/ (Simplified Chinese)
        // is the fallback and is always kept.
        resConfigs(
            "en", "zh", "zh-rTW", "ja", "ko", "es",
            "fr", "de", "ru", "pt", "it", "tr"
        )
    }

    // Same pinned test signing as the modern module: the keystore
    // committed at tools/test-signing.keystore is a throwaway TEST
    // key (alias "tuxuntest", shared with TuxunQR / TuxunChat).
    // The CI workflow asserts both APKs' certificate SHA-256
    // against this key's fingerprint.
    signingConfigs {
        create("testPin") {
            storeFile = rootProject.file("tools/test-signing.keystore")
            storePassword = "tuxunqr"
            keyAlias = "tuxuntest"
            keyPassword = "tuxunqr"
        }
    }

    buildTypes {
        debug {
            signingConfig = signingConfigs.getByName("testPin")
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            signingConfig = signingConfigs.getByName("testPin")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    buildFeatures {
        buildConfig = true
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.appcompat:appcompat:1.7.0")
    // v0.3.0: shared pure-Kotlin logic (brightness mapping,
    // signature comparison) lives in :shared now.
    implementation(project(":shared"))

    testImplementation("junit:junit:4.13.2")
}
