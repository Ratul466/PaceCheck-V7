plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.me.focus"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.me.focus"
        minSdk = 29
        targetSdk = 35
        versionCode = 4
        versionName = "4.0"
    }

    // A fixed key that lives in the project, so every build is signed the same way and a new
    // build installs over the old one (keeping your data). Skipped automatically if the file is absent.
    val paceKey = file("pacecheck-debug.keystore")
    if (paceKey.exists()) {
        signingConfigs {
            getByName("debug") {
                storeFile = paceKey
                storePassword = "android"
                keyAlias = "pacecheck"
                keyPassword = "android"
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { compose = true }

    lint {
        abortOnError = false
    }
    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.10.01"))
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.animation:animation")
}
