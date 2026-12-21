plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.ksp)
    alias(libs.plugins.room3)
}

android {
    namespace = "app.dompetin.database"
    compileSdk { version = release(37) { minorApiLevel = 1 } }
    defaultConfig {
        minSdk = 26
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    testOptions.unitTests.isIncludeAndroidResources = true
    testOptions.unitTests.all {
        // Host-built engine (scripts/build-native.sh): the ledger tests run the real Rust, no mocks.
        it.systemProperty("jna.library.path", rootProject.file("../rust/target/debug").absolutePath)
    }
}

room3 {
    // Exported schemas are committed: they are the migration-test inputs (docs/DATABASE.md).
    schemaDirectory("$projectDir/schemas")
}

dependencies {
    api(project(":core:bridge")) // domain types (Money, LedgerAccount, …) and the engine; Rust validates, Room stores
    api(libs.androidx.room3.runtime)
    ksp(libs.androidx.room3.compiler)
    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.jna.jvm)
    testImplementation(libs.kotlinx.coroutines.test)
    androidTestImplementation(libs.androidx.room3.testing)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.kotlinx.coroutines.test)
}
