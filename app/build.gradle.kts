plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.amazonfast.app"
    compileSdk { version = release(37) { minorApiLevel = 2 } }
    defaultConfig {
        applicationId = "com.amazonfast.app"
        minSdk = 26
        targetSdk = 37
        versionCode = 32
        versionName = "0.8.10"
    }
    buildFeatures { compose = true }
    buildTypes {
        release { // unsigned: sign it with your own key
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard.pro")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2026.12.00"))
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.activity:activity-compose:1.13.1")
    implementation("androidx.webkit:webkit:1.18.0")
    implementation("androidx.photopicker:photopicker-embedded-compose:1.0.0-beta01") // the phone's photo picker inside our own sheet, needs no permission
    implementation("com.google.android.gms:play-services-code-scanner:16.1.0") // Google's own barcode window, needs no camera permission
    implementation("io.coil-kt.coil3:coil-compose:3.7.0")
    implementation("io.coil-kt.coil3:coil-network-okhttp:3.7.0")
}
