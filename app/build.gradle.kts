import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "local.smartclock"
    compileSdk = 35

    // Release signing key: kept outside the repo, in ~/.config/bedside-clock/signing.properties
    // (storeFile, storePassword, keyAlias, keyPassword). The clock only accepts updates signed with
    // the key it was installed with. Without the file, release builds use the debug key.
    // BEDSIDE_CLOCK_SIGNING points at another properties file (clock/reset-signing-key.sh tests).
    val signingFile = file(System.getenv("BEDSIDE_CLOCK_SIGNING")
        ?: (System.getProperty("user.home") + "/.config/bedside-clock/signing.properties"))
    signingConfigs {
        if (signingFile.exists()) create("release") {
            val p = Properties().apply { signingFile.inputStream().use(::load) }
            storeFile = file(p.getProperty("storeFile"))
            storePassword = p.getProperty("storePassword")
            keyAlias = p.getProperty("keyAlias")
            keyPassword = p.getProperty("keyPassword")
        }
    }

    defaultConfig {
        applicationId = "local.smartclock"
        minSdk = 33
        targetSdk = 35
        versionCode = 12
        versionName = "1.10"
        // Where Nastavenia → Aktualizácie looks for new versions (GitHub Releases, see release.sh).
        buildConfigField("String", "UPDATE_REPO", "\"VoidCast00/Mi-Clock_rooted\"")
    }

    buildTypes {
        release {
            // Compose debug builds are noticeably slow on the Cortex-A35; daily use runs R8 release
            // builds signed with the debug key (installed over USB, no store distribution).
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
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
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.media:media:1.7.0") // reads the Bluetooth speaker's media session
    implementation("androidx.media3:media3-exoplayer:1.5.1") // internet radio
    implementation("org.bouncycastle:bcprov-jdk18on:1.78.1") // HomeKit crypto for the desk lamp
}
