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
        versionCode = (System.getenv("GITHUB_RUN_NUMBER")?.toIntOrNull() ?: 1)
        versionName = "0.1.${System.getenv("GITHUB_RUN_NUMBER") ?: "0"}"

        val gitSha = System.getenv("GITHUB_SHA")?.take(7) ?: "dev"
        val buildNum = System.getenv("GITHUB_RUN_NUMBER")?.toIntOrNull() ?: 0
        buildConfigField("String", "GIT_SHA", "\"$gitSha\"")
        buildConfigField("int", "BUILD_NUM", "$buildNum")

        externalNativeBuild {
            cmake {
                cppFlags += "-std=c++17 -O3"
            }
        }
        ndk {
            abiFilters += listOf("arm64-v8a")
        }
    }

    signingConfigs {
        create("persistent") {
            storeFile = file("droidshift.p12")
            storePassword = "droidshift123"
            keyAlias = "droidshift"
            keyPassword = "droidshift123"
        }
    }

    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
        }
    }
    buildFeatures {
        buildConfig = true
    }

    buildTypes {
        debug {
            signingConfig = signingConfigs.getByName("persistent")
            isMinifyEnabled = false
        }
        release {
            signingConfig = signingConfigs.getByName("persistent")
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
