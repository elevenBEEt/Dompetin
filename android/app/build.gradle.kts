plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.roborazzi)
}

android {
    namespace = "app.dompetin"
    compileSdk { version = release(37) { minorApiLevel = 1 } }
    defaultConfig {
        applicationId = "io.github.elevenbeet.dompetin"
        minSdk = 26
        targetSdk = 36
        versionCode = 38
        versionName = "0.10.0"
    }
    // Shared test-build key so updates install over the previous build (Android rejects a different signer).
    // The keystore is never in git: CI/local export these variables. Without them the normal debug key is used.
    val sharedKeystore = System.getenv("DOMPETIN_KEYSTORE_FILE")
    if (sharedKeystore != null) {
        signingConfigs.create("shared") {
            storeFile = file(sharedKeystore)
            storePassword = System.getenv("DOMPETIN_KEYSTORE_PASSWORD")
            keyAlias = System.getenv("DOMPETIN_KEY_ALIAS")
            keyPassword = System.getenv("DOMPETIN_KEY_PASSWORD")
        }
    }
    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            if (sharedKeystore != null) signingConfig = signingConfigs.getByName("shared")
        }
        // What the user tests on their phone: the same app, id and signing key as debug, but not debuggable. Android runs
        // debuggable apps without its usual speed-ups, which makes Compose animations stutter. Shrunk the same way as release.
        create("preview") {
            initWith(getByName("debug"))
            isDebuggable = false
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            matchingFallbacks += "release"
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // Signing config intentionally absent: keys are never committed (docs/ARCHITECTURE.md §9).
        }
    }
    // One APK for each kind of processor, so a phone only carries its own code. Phones are arm64-v8a (older 32-bit ones
    // armeabi-v7a); x86_64 is for emulators.
    splits.abi {
        isEnable = true
        reset()
        include("arm64-v8a", "armeabi-v7a", "x86_64")
        isUniversalApk = false
    }
    // The app speaks English and Indonesian ("in" to Android resources), so the libraries' other ~90 languages stay out.
    androidResources { localeFilters += listOf("en", "in") }
    // Only Kotlin reflection and the coroutine debugger read these; neither ships.
    packaging { resources.excludes += setOf("kotlin/**", "DebugProbesKt.bin", "META-INF/*.version") }
    buildFeatures { compose = true }
    testOptions.unitTests.isIncludeAndroidResources = true
    testOptions.unitTests.all {
        // Host-built engine (scripts/build-native.sh): the controller tests run the real Rust and real Room.
        it.systemProperty("jna.library.path", rootProject.file("../rust/target/debug").absolutePath)
    }
}

dependencies {
    implementation(project(":core:bridge"))
    implementation(project(":core:database"))
    implementation(project(":core:designsystem"))
    implementation(libs.kotlinx.coroutines.core)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.activity.compose)
    implementation(libs.mlkit.text.recognition)
    debugImplementation(libs.androidx.compose.ui.tooling)
    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.jna.jvm)
    testImplementation(libs.roborazzi)
    testImplementation(libs.roborazzi.compose)
    testImplementation(libs.androidx.compose.ui.test.junit4)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}
