plugins {
    alias(libs.plugins.androidLibrary)
    alias(libs.plugins.jetbrainsKotlinAndroid)
    alias(libs.plugins.ksp)
    id("kotlin-parcelize")
}

ksp {
    arg("ModuleName", "conversation")
}

android {
    namespace = "io.mosavi.android.home"
    compileSdk = 36
    viewBinding.isEnabled = true

    defaultConfig {
        minSdk = 26

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        consumerProguardFiles("consumer-rules.pro")
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
}

kotlin {
    compilerOptions {
        jvmTarget = org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_11
    }
}

dependencies {
    ksp(libs.router.ksp)
    ksp(libs.moshi.codegen)
    api(project(":base"))
    api(project(":toolkit"))
    api(project(":search"))
    api(libs.androidx.telecom)
    api(libs.androidx.emoji2.emojipicker)
}