plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}
val ciVersionCode = providers.environmentVariable("MYR_VERSION_CODE").orNull?.toIntOrNull() ?: 1
val ciVersionName = providers.environmentVariable("MYR_VERSION_NAME").orNull ?: "0.1.0"
val extensionPublicKey = providers.environmentVariable("MYR_EXTENSION_PUBLIC_KEY").orNull?.trim().orEmpty()
require(extensionPublicKey.all { it.isLetterOrDigit() || it in "+/=" }) { "MYR_EXTENSION_PUBLIC_KEY must be base64" }

android {
    namespace = "app.myr.reader"
    compileSdk = 35
    defaultConfig {
        applicationId = "app.myr.reader"
        minSdk = 26
        targetSdk = 35
        versionCode = ciVersionCode
        versionName = ciVersionName
        buildConfigField("String", "EXTENSION_PUBLIC_KEY", "\"$extensionPublicKey\"")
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
    buildFeatures {
        compose = true
        buildConfig = true
    }
    sourceSets["main"].kotlin.srcDir("../core/extension-api/src/main/kotlin")
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}

val verifyReleaseSigning = tasks.register("verifyReleaseSigning") {
    doLast {
        val required = listOf("MYR_STORE_FILE", "MYR_STORE_PASSWORD", "MYR_KEY_ALIAS", "MYR_KEY_PASSWORD")
        val missing = required.filter { providers.environmentVariable(it).orNull.isNullOrBlank() }
        if (missing.isNotEmpty()) {
            throw GradleException("Missing release signing configuration: ${missing.joinToString(", ")}")
        }
    }
}
tasks.matching { it.name == "packageRelease" }.configureEach { dependsOn(verifyReleaseSigning) }

dependencies {
    implementation(platform("androidx.compose:compose-bom:2025.02.00"))
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    debugImplementation("androidx.compose.ui:ui-tooling")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
}
