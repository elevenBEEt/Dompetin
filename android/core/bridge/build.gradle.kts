plugins {
    alias(libs.plugins.android.library)
}

android {
    namespace = "app.dompetin.bridge"
    compileSdk { version = release(37) { minorApiLevel = 1 } }
    defaultConfig {
        minSdk = 26
        consumerProguardFiles("consumer-rules.pro")
    }
    sourceSets.getByName("main").kotlin.directories.add("src/main/generated-kotlin")
    testOptions.unitTests.all {
        // Host-built engine (scripts/build-native.sh builds target/debug); real Rust, no mocks.
        it.systemProperty("jna.library.path", rootProject.file("../rust/target/debug").absolutePath)
    }
}

dependencies {
    api(libs.kotlinx.coroutines.core)
    implementation(variantOf(libs.jna.aar) { artifactType("aar") })
    testImplementation(libs.jna.jvm)
    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
}
