plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
}

// CI'da sabit anahtarla imzalanir ki yeni surum eskisinin uzerine kurulabilsin.
val ksFile = System.getenv("ASME_KEYSTORE")?.let { file(it) }?.takeIf { it.exists() }

// Sunucu adresi dosyada yaziliysa APK'ya gomulur; kullanicilar adres girmeden baglanir.
val sunucuAdresi = rootProject.file("sunucu-adresi.txt").takeIf { it.exists() }?.readText()?.trim() ?: ""

android {
    namespace = "com.tacettin.asmedenetim"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.tacettin.asmedenetim"
        minSdk = 26
        targetSdk = 35
        versionCode = (System.getenv("GITHUB_RUN_NUMBER") ?: "1").toInt()
        versionName = "1.0." + (System.getenv("GITHUB_RUN_NUMBER") ?: "0")
        buildConfigField("String", "SUNUCU", "\"$sunucuAdresi\"")
    }

    signingConfigs {
        if (ksFile != null) {
            create("sabit") {
                storeFile = ksFile
                storePassword = System.getenv("ASME_KS_PASS")
                keyAlias = "asme"
                keyPassword = System.getenv("ASME_KS_PASS")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = if (ksFile != null) signingConfigs.getByName("sabit")
            else signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    lint {
        abortOnError = false
        checkReleaseBuilds = false
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.work:work-runtime-ktx:2.10.0")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
}
