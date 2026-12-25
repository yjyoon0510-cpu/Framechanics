plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "org.framechanics.app"
    compileSdk = 36

    defaultConfig {
        applicationId = "org.framechanics.app"
        minSdk = 29
        targetSdk = 36
        versionCode = 42
        versionName = "0.9.0-release-candidate.9"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
    }

    buildFeatures {
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    testOptions {
        unitTests.isReturnDefaultValues = false
    }

    // The frozen validation manifest is packaged byte-for-byte for the Android-test-only
    // runner; keeping one source avoids a second, potentially divergent campaign copy.
    sourceSets {
        getByName("androidTest").assets.srcDir("../../validation/production_raw_like")
        getByName("androidTest").assets.srcDir("../../testdata/p8_e2e")
        getByName("androidTest").assets.srcDir("../../testdata/p12_e2e")
        getByName("androidTest").assets.srcDir("../../testdata/p22_e2e")
    }
}

dependencies {
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20250517")

    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test:runner:1.6.2")
}

// Keep the opt-in external-video test from reusing the prior sequence's report.
tasks.withType<org.gradle.api.tasks.testing.Test>().configureEach {
    System.getenv("FRAMECHANICS_DAVIS_SEQUENCE")?.let { sequence ->
        inputs.property("framechanicsDavisSequence", sequence)
    }
}
