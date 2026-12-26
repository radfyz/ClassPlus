plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("com.google.devtools.ksp")
}

// The built APK is named ClassPlus-debug.apk (instead of app-debug.apk)
base.archivesName.set("ClassPlus")

android {
    namespace = "com.example.classplus"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.example.classplus"
        minSdk = 24
        targetSdk = 34
        // Semantic Versioning: MAJOR.MINOR.PATCH
        //   MAJOR: changes that break compatibility (e.g. saved data can no longer be read)
        //   MINOR: new features that keep everything working as before
        //   PATCH: bug fixes only
        // versionCode must always go up; it is MAJOR*10000 + MINOR*100 + PATCH (1.3.0 -> 10300).
        versionCode = 29101
        versionName = "2.91.1"
    }

    // The same key on every build, so a new version installs over the old one
    signingConfigs {
        getByName("debug") {
            storeFile = file("classplus.p12")
            storeType = "pkcs12"
            storePassword = "classplus"
            keyAlias = "classplus"
            keyPassword = "classplus"
        }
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
    buildFeatures {
        compose = true
    }
    composeOptions {
        kotlinCompilerExtensionVersion = "1.5.14"
    }
}

dependencies {
    implementation("androidx.room:room-runtime:2.6.1")
    ksp("androidx.room:room-compiler:2.6.1")
    implementation(platform("androidx.compose:compose-bom:2024.06.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.animation:animation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.9.0")
    implementation("androidx.core:core:1.13.1")
}
