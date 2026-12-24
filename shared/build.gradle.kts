import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.library)
    alias(libs.plugins.sqldelight)
}

kotlin {
    androidTarget {
        compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
    }
    // Plain JVM target: runs the whole core test suite in seconds (./gradlew :shared:jvmTest).
    jvm()

    listOf(iosArm64(), iosSimulatorArm64()).forEach { target ->
        target.binaries.framework {
            baseName = "KuberLekhCore"
            isStatic = true
        }
    }

    sourceSets {
        all {
            languageSettings.optIn("kotlin.uuid.ExperimentalUuidApi")
        }
        commonMain.dependencies {
            implementation(libs.kotlinx.coroutines.core)
            // Runtime JSON only (no serialization compiler plugin needed): parser templates are read as JsonElement.
            implementation(libs.kotlinx.serialization.json)
            // Generated, type-safe SQL. The encrypted driver is created by each app (SQLCipher on Android).
            implementation(libs.sqldelight.runtime)
        }
        commonTest.dependencies {
            implementation(libs.kotlin.test)
        }
        iosMain.dependencies {
            implementation(libs.sqldelight.native.driver)
            // DatabaseConfiguration (SQLCipher key) for the iPhone driver; see core/ios/IosCore.kt.
            implementation(libs.sqliter)
        }
        jvmTest.dependencies {
            // In-memory SQLite for the storage tests.
            implementation(libs.sqldelight.sqlite.driver)
        }
    }
}

android {
    namespace = "com.chamansahu.kuberlekh.core"
    compileSdk = 36
    defaultConfig { minSdk = 26 }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

sqldelight {
    // iPhone: don't link the system SQLite. The app links SQLCipher (Swift Package) instead, which
    // provides the same sqlite3 functions plus encryption. Android is unaffected (it uses SQLCipher too).
    linkSqlite.set(false)
    databases {
        create("KuberLekhDb") {
            packageName.set("com.chamansahu.kuberlekh.core.db")
        }
    }
}
