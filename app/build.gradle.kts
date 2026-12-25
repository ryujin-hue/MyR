plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}
val ciVersionCode = providers.environmentVariable("MYR_VERSION_CODE").orNull?.toIntOrNull() ?: 1
val ciVersionName = providers.environmentVariable("MYR_VERSION_NAME").orNull ?: "0.1.0"
android {
    namespace = "app.myr.reader"
    compileSdk = 35
    defaultConfig {
        applicationId = "app.myr.reader"
        minSdk = 26
        targetSdk = 35
        versionCode = ciVersionCode
        versionName = ciVersionName
    }
    signingConfigs {
        create("release") {
            val storePath = providers.environmentVariable("MYR_STORE_FILE").orNull
            if (!storePath.isNullOrBlank()) storeFile = file(storePath)
            storeType = "PKCS12"
            storePassword = providers.environmentVariable("MYR_STORE_PASSWORD").orNull
            keyAlias = providers.environmentVariable("MYR_KEY_ALIAS").orNull
            keyPassword = providers.environmentVariable("MYR_KEY_PASSWORD").orNull
        }
    }
    buildTypes {
        getByName("release") {
            signingConfig = signingConfigs.getByName("release")
        }
    }
    buildFeatures { compose = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}
dependencies {
    implementation(platform("androidx.compose:compose-bom:2025.02.00"))
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    debugImplementation("androidx.compose.ui:ui-tooling")
    testImplementation("junit:junit:4.13.2")
}
