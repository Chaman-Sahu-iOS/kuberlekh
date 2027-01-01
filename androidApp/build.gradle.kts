import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import java.util.Properties

// Release signing: read from keystore.properties in the repo root (git-ignored), which points at a
// keystore kept OUTSIDE the repo. No key, password or path is ever committed. Without the file, the
// release build is left unsigned (debug builds are unaffected).
val signing = Properties().apply {
    val f = rootProject.file("keystore.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}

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
        versionCode = 2
        versionName = "0.1.1"
        manifestPlaceholders["appLabel"] = "KuberLekh"
        // Tester tools (notification sample collector + Share samples): only the QA build has them.
        resValue("bool", "qa_tools", "false")
    }

    signingConfigs {
        if (signing.getProperty("storeFile") != null) create("release") {
            storeFile = file(signing.getProperty("storeFile"))
            storePassword = signing.getProperty("storePassword")
            keyAlias = signing.getProperty("keyAlias")
            keyPassword = signing.getProperty("keyPassword")
        }
    }

    buildTypes {
        // SAFETY: test builds install as a separate app ("KuberLekh Dev", id ….debug), so installing a
        // test build never forces you to uninstall (and lose the data of) the app you use every day.
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
            manifestPlaceholders["appLabel"] = "KuberLekh Dev"
        }
        release {
            signingConfig = signingConfigs.findByName("release")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
        // For testers only (Firebase App Distribution, never Play): the release app plus tester tools.
        // Same application id and signing key as release, so it installs over a tester's release app and
        // keeps their data; "-qa" in the version and "KuberLekh QA" as the name show which one it is.
        create("qa") {
            initWith(getByName("release"))
            versionNameSuffix = "-qa"
            manifestPlaceholders["appLabel"] = "KuberLekh QA"
            resValue("bool", "qa_tools", "true")
            matchingFallbacks += listOf("release")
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
    implementation(libs.zxing.core) // split pairing: draw and read the QR code on the phone
    implementation(libs.androidx.camera.camera2) // split pairing: camera preview for scanning
    implementation(libs.androidx.camera.lifecycle)
    implementation(libs.androidx.camera.view)
    debugImplementation(libs.androidx.compose.ui.tooling)
}
