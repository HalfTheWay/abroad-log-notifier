plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}
android {
    namespace = "com.abroadlog.notifier"
    compileSdk = 35
    defaultConfig {
        applicationId = "com.abroadlog.notifier"
        minSdk = 26
        targetSdk = 35
        versionCode = 6
        versionName = "2.3.0"
    }
    signingConfigs {
        if (file("release.p12").exists()) {
            create("release") {
                storeFile = file("release.p12")
                storeType = "PKCS12"
                val pw = System.getenv("KS_PASS")?.ifBlank { null } ?: "abroadlog123"
                storePassword = pw
                keyAlias = "abroadlog"
                keyPassword = pw
            }
        }
    }
    buildTypes {
        getByName("release") {
            if (file("release.p12").exists()) signingConfig = signingConfigs.getByName("release")
            isMinifyEnabled = false
        }
    }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
}
