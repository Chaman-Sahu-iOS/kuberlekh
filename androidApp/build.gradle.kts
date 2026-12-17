import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "com.chamansahu.kuberlekh"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.chamansahu.kuberlekh"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "0.1.0"
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures { compose = true }
}

kotlin {
    compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
}

dependencies {
    implementation(project(":shared"))
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.activity.compose)
    // Encrypted on-device database: SQLDelight's Android driver on top of SQLCipher.
    implementation(libs.sqldelight.android.driver)
    implementation(libs.sqlcipher.android)
    // App lock: fingerprint / face, or the phone's PIN / pattern.
    implementation(libs.androidx.biometric)
    implementation(libs.androidx.fragment) // newer FragmentActivity; see libs.versions.toml
    debugImplementation(libs.androidx.compose.ui.tooling)
}
