plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "org.framechanics.fixture"
    compileSdk = 36

    defaultConfig {
        applicationId = "org.framechanics.fixture"
        minSdk = 29
        targetSdk = 36
        versionCode = 1
        versionName = "p8-fixture-1"
    }

    sourceSets {
        getByName("main").assets.srcDir("../../testdata/p8_e2e")
        getByName("main").assets.srcDir("../../testdata/p12_e2e")
        getByName("main").assets.srcDir("../../testdata/p22_e2e")
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }
}
