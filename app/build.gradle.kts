plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.focus.lock"
    compileSdk = 34

    // 固定签名：保证每次构建的 APK 签名一致，覆盖安装不丢数据
    signingConfigs {
        create("fixed") {
            storeFile = file("focuslock.keystore")
            storePassword = "FocusLock2026Key"
            keyAlias = "focuslock"
            keyPassword = "FocusLock2026Key"
            storeType = "PKCS12"
        }
    }

    defaultConfig {
        applicationId = "com.focus.lock"
        minSdk = 27
        targetSdk = 34
        versionCode = 10
        versionName = "1.9"
    }

    buildTypes {
        debug {
            signingConfig = signingConfigs.getByName("fixed")
            isMinifyEnabled = false
        }
        release {
            signingConfig = signingConfigs.getByName("fixed")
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
    implementation("androidx.core:core-ktx:1.12.0")
    implementation("androidx.appcompat:appcompat:1.6.1")
    implementation("com.google.android.material:material:1.11.0")
}
