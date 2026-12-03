plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.amiitdev.termuxkeyboard"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.amiitdev.termuxkeyboard"
        minSdk = 26
        targetSdk = 35
        versionCode = 4
        versionName = "1.3.0"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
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

// Native Views + Kotlin. ML Kit Translate runs fully on-device inside the IME.
dependencies {
    implementation("com.google.mlkit:translate:17.0.3")
}
