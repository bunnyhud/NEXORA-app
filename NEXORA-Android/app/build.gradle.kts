plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.nexora.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.nexora.app"
        minSdk = 26
        targetSdk = 35
        versionCode = 16
        versionName = "0.6.0"
        buildConfigField("String", "NEXORA_FIREBASE_APP_ID", "\"${project.findProperty("NEXORA_FIREBASE_APP_ID") ?: ""}\"")
        buildConfigField("String", "NEXORA_FIREBASE_API_KEY", "\"${project.findProperty("NEXORA_FIREBASE_API_KEY") ?: ""}\"")
        buildConfigField("String", "NEXORA_FIREBASE_PROJECT_ID", "\"${project.findProperty("NEXORA_FIREBASE_PROJECT_ID") ?: ""}\"")
        buildConfigField("String", "NEXORA_FIREBASE_SENDER_ID", "\"${project.findProperty("NEXORA_FIREBASE_SENDER_ID") ?: ""}\"")
        buildConfigField("String", "NEXORA_CLOUD_URL", "\"${project.findProperty("NEXORA_CLOUD_URL") ?: ""}\"")
    }

    buildFeatures { buildConfig = true }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("com.google.firebase:firebase-messaging:24.1.0")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("io.coil-kt:coil-compose:2.7.0")
    implementation("com.google.zxing:core:3.5.3")
}
