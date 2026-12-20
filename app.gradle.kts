import java.util.Base64

plugins { id("com.android.application"); id("org.jetbrains.kotlin.android") }

// Fixed signing key (so every new APK installs over the old app) -- created automatically
val ksFile = rootProject.file("mimiko.jks")
if (!ksFile.exists()) ksFile.writeBytes(Base64.getDecoder().decode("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"))

// Accessibility service config (for controlling other apps) -- created automatically
val xmlDir = file("src/main/res/xml")
xmlDir.mkdirs()
file("src/main/res/xml/access_config.xml").writeText(
    """<?xml version="1.0" encoding="utf-8"?>
<accessibility-service xmlns:android="http://schemas.android.com/apk/res/android"
    android:accessibilityEventTypes="typeWindowStateChanged"
    android:accessibilityFeedbackType="feedbackGeneric"
    android:canRetrieveWindowContent="true"
    android:notificationTimeout="100" />
"""
)

android {
    namespace = "com.mimiko.app"
    compileSdk = 34
    defaultConfig {
        applicationId = "com.mimiko.app"
        minSdk = 27
        targetSdk = 34
        versionCode = System.getenv("GITHUB_RUN_NUMBER")?.toIntOrNull() ?: 1
        versionName = "2.0"
    }
    signingConfigs {
        create("mimiko") {
            storeFile = ksFile
            storePassword = "mimiko123"
            keyAlias = "mimiko"
            keyPassword = "mimiko123"
        }
    }
    buildTypes { getByName("debug") { signingConfig = signingConfigs.getByName("mimiko") } }
    buildFeatures { compose = true }
    composeOptions { kotlinCompilerExtensionVersion = "1.5.14" }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
    packaging { resources { excludes += "/META-INF/{AL2.0,LGPL2.1}" } }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.06.00"))
    implementation("androidx.activity:activity-compose:1.9.0")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.animation:animation")
    implementation("androidx.compose.material3:material3")
    implementation("com.alphacephei:vosk-android:0.3.47")
    implementation("net.java.dev.jna:jna:5.13.0@aar")
}
