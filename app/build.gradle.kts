plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "com.bin624.reeds"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.ayou.gm"
        minSdk = 26
        targetSdk = 36
        versionCode = 23
        versionName = "0.4.9"
    }

    // The CI APK is a debug build: shrink it with R8 so its size stays close to a release build.
    // Keep rules for reflective code live in app/proguard-rules.pro.
    buildTypes.getByName("debug") {
        isMinifyEnabled = true
        isShrinkResources = true
        proguardFiles(
            getDefaultProguardFile("proguard-android-optimize.txt"),
            "proguard-rules.pro"
        )
    }

    // Use the repository's long-lived signing key when the CI workflow provides it.
    // Local builds without the keystore continue to use Android's default debug key.
    val stableKeystore = rootProject.file("app/guangmu-release.jks")
    if (stableKeystore.exists()) {
        signingConfigs.create("stable") {
            storeFile = stableKeystore
            storePassword = System.getenv("GM_SIGNING_STORE_PASSWORD")
            keyAlias = System.getenv("GM_SIGNING_KEY_ALIAS")
            keyPassword = System.getenv("GM_SIGNING_KEY_PASSWORD")
        }
        buildTypes.getByName("debug") {
            signingConfig = signingConfigs.getByName("stable")
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }
}

dependencies {
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.core.ktx)
    implementation("androidx.core:core-splashscreen:1.2.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.4")

    // Match dsh's Compose toolchain so the copied Backdrop effects use the same API level.
    implementation("org.jetbrains.compose.animation:animation-core:1.12.0")
    implementation("org.jetbrains.compose.foundation:foundation:1.12.0")
    implementation("org.jetbrains.compose.ui:ui:1.12.0")
    implementation("org.jetbrains.compose.ui:ui-graphics:1.12.0")
    implementation("org.jetbrains.compose.ui:ui-text:1.12.0")
    implementation("org.jetbrains.compose.material:material:1.12.0")
    implementation("androidx.compose.material:material-icons-extended:1.7.6")

    implementation(libs.backdrop)
    implementation(libs.haze)
    implementation("com.caverock:androidsvg-aar:1.4")
    implementation(libs.kyant.shapes)
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("com.google.zxing:core:3.5.3")

    // Media3 playback for HLS / IPTV live channels.
    implementation("androidx.media3:media3-exoplayer:1.11.1")
    implementation("androidx.media3:media3-exoplayer-hls:1.11.1")
    implementation("androidx.media3:media3-exoplayer-dash:1.11.1")
    implementation("androidx.media3:media3-ui:1.11.1")
}
