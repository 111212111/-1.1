plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.example.stockocr.demo"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.example.stockocr.demo"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "0.1.0"
    }
}

dependencies {
    implementation(project(":ocr-sdk"))
    implementation("androidx.activity:activity-ktx:1.10.1")
}
