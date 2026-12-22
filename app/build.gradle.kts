import java.time.Instant
import java.time.format.DateTimeFormatter

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.droidshift"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.droidshift"
        minSdk = 29
        targetSdk = 35
        versionCode = 1
        versionName = "0.1.0"

        val gitSha = System.getenv("GITHUB_SHA")?.take(7) ?: "dev"
        val buildTs = DateTimeFormatter.ISO_INSTANT.format(Instant.now())
        val buildNum = System.getenv("GITHUB_RUN_NUMBER")?.toIntOrNull() ?: 0
        buildConfigField("int", "BUILD_NUM", "$buildNum")
        buildConfigField("String", "GIT_SHA", "\"$gitSha\"")
        buildConfigField("String", "BUILD_TS", "\"$buildTs\"")

        ndk {
            abiFilters += listOf("arm64-v8a")
        }
    }

    buildFeatures {
        buildConfig = true
    }

    buildTypes {
        release {
            isMinifyEnabled = false
        }
    }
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
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("com.google.android.material:material:1.12.0")
}
