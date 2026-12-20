plugins {
    id("com.android.application")
}

android {
    namespace = "uk.leostar.ceilingsky"
    compileSdk = 35

    defaultConfig {
        applicationId = "uk.leostar.ceilingsky"
        minSdk = 24
        targetSdk = 35
        versionCode = 1
        versionName = "1.0"
    }

    buildTypes {
        // The debug build is signed automatically, so "Build APK" gives a file that installs straight away.
        release { isMinifyEnabled = false }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}
// No libraries: just Android's own WebView.
