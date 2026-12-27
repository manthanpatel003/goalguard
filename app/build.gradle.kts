plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}
android {
    namespace = "com.goalguard.app"
    compileSdk = 35
    buildToolsVersion = "35.0.0"
    defaultConfig {
        applicationId = "com.goalguard.app"
        minSdk = 29
        targetSdk = 35
        versionCode = 9
        versionName = "0.5.3"
    }
    // A release is signed with the project's own key when the GOALGUARD_ variables are set (docs/RELEASING.md).
    // Without them it is signed like a debug build: it installs, but cannot update an app signed with another key.
    val keystore = System.getenv("GOALGUARD_KEYSTORE")
    signingConfigs {
        if (keystore != null) create("release") {
            storeFile = file(keystore)
            storePassword = System.getenv("GOALGUARD_KEYSTORE_PASSWORD")
            keyAlias = System.getenv("GOALGUARD_KEY_ALIAS")
            keyPassword = System.getenv("GOALGUARD_KEY_PASSWORD")
        }
    }
    buildTypes {
        release {
            // R8 removes the code and resources the app never uses: the APK is about a tenth of the size and starts faster.
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
        }
    }
    // Android Lint must stay clean. What it is told not to report, and why, is in lint.xml.
    lint { lintConfig = file("lint.xml") }
    buildFeatures { compose = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}
dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.10.01"))
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.compose.ui:ui-tooling-preview")
    debugImplementation("androidx.compose.ui:ui-tooling")
    implementation("androidx.navigation:navigation-compose:2.8.5")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.core:core-ktx:1.13.1")
    testImplementation("junit:junit:4.13.2")
}
