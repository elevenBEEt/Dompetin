plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "app.dompetin"
    compileSdk { version = release(37) { minorApiLevel = 1 } }
    defaultConfig {
        applicationId = "app.dompetin"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "0.1.0"
    }
    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // Signing config intentionally absent: keys are never committed (docs/ARCHITECTURE.md §9).
        }
    }
    buildFeatures { compose = true }
    packaging {
        // JNA's AAR ships dead ABIs; we support arm64-v8a, armeabi-v7a (+ x86_64 for emulators).
        jniLibs.excludes += setOf("lib/mips/**", "lib/mips64/**", "lib/armeabi/**", "lib/x86/**")
    }
}

dependencies {
    implementation(project(":core:bridge"))
    implementation(project(":core:database"))
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.activity.compose)
    debugImplementation(libs.androidx.compose.ui.tooling)
}
