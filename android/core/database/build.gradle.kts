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
}

room3 {
    // Exported schemas are committed: they are the migration-test inputs (docs/DATABASE.md).
    schemaDirectory("$projectDir/schemas")
}

dependencies {
    api(libs.androidx.room3.runtime)
    ksp(libs.androidx.room3.compiler)
    androidTestImplementation(libs.androidx.room3.testing)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.kotlinx.coroutines.test)
}
