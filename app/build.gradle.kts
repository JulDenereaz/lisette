plugins {
    alias(libs.plugins.android.application)
}

// Release signing key, kept outside the repository. Without it, release builds are unsigned.
val signingDir = File(System.getProperty("user.home"), ".config/lisette-signing")

android {
    namespace = "app.lisette"
    compileSdk = 36

    defaultConfig {
        applicationId = "app.lisette"
        minSdk = 26
        targetSdk = 36
        versionCode = 4
        versionName = "1.3"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    if (File(signingDir, "lisette.p12").exists()) {
        signingConfigs.create("release") {
            storeFile = File(signingDir, "lisette.p12")
            storePassword = File(signingDir, "password.txt").readText().trim()
            keyAlias = "lisette"
            keyPassword = storePassword
        }
    }

    buildTypes {
        release {
            signingConfig = signingConfigs.findByName("release")
            // Phones only; the x86 libraries for emulators would double the native code.
            ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a") }
        }
    }

    buildFeatures { viewBinding = true }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation(libs.androidx.activity)
    implementation(libs.androidx.concurrent.futures)
    implementation(libs.camera.camera2)
    implementation(libs.camera.lifecycle)
    implementation(libs.camera.view)
    implementation(libs.mlkit.text)
    implementation(libs.mlkit.language.id)

    testImplementation(libs.junit)

    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.junit)
}
