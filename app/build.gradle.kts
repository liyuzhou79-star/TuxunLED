plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.tuxunled.android"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.tuxunled.android"
        minSdk = 29
        targetSdk = 35
        versionCode = 10
        versionName = "0.10.0"
        // v0.9.0 slimming: drop every library's unneeded
        // translations (Material3 / Compose ship dozens of
        // languages). Keep only the twelve the app ships —
        // zh-rTW must be listed explicitly, "zh" does not
        // cover it. The default values/ (Simplified Chinese)
        // is the fallback and is always kept.
        resConfigs(
            "en", "zh", "zh-rTW", "ja", "ko", "es",
            "fr", "de", "ru", "pt", "it", "tr"
        )
    }

    // Pinned signing for every build: the keystore committed at
    // tools/test-signing.keystore is a throwaway TEST key (alias
    // "tuxuntest", shared with TuxunQR / TuxunChat). Pinning it
    // explicitly means every CI build is signed with the same
    // certificate, so versions can always be installed over each
    // other. The CI workflow asserts the built APK's certificate
    // SHA-256 against this key's fingerprint.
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
        compose = true
        buildConfig = true
    }
    packaging {
        resources {
            excludes += "DebugProbesKt.bin"
        }
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.09.00")
    implementation(composeBom)
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.activity:activity-compose:1.9.2")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    // v0.3.0: the extended icon set was checked against
    // material-icons-core first, and FlashlightOn /
    // PowerSettingsNew could not be confirmed to be in core —
    // the official docs say core holds only the most commonly
    // used icons and extended holds the full set. The swap was
    // therefore NOT made: release R8 (minify + shrinkResources,
    // already on) already strips every unused icon from the
    // release APK, so swapping would save no release size and
    // would only risk a red build. Kept deliberately.
    implementation(project(":shared"))

    debugImplementation("androidx.compose.ui:ui-tooling")
    testImplementation("junit:junit:4.13.2")
}
