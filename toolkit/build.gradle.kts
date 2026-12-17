plugins {
    alias(libs.plugins.androidLibrary)
    alias(libs.plugins.jetbrainsKotlinAndroid)
    alias(libs.plugins.ksp)
    alias(libs.plugins.navigation.safeargs)
    alias(libs.plugins.kotlin.parcelize)
}

ksp {
    arg("ModuleName", "toolkit")
}

android {
    namespace = "io.mosavi.android.toolkit"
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
    api(project(":base"))
    api(project(":media-preview"))
    api(libs.barcode.scanning)
    api(libs.barcode.generate)
    api(libs.picture.selector)
    api(libs.picture.compress)
    api(libs.picture.ucrop)
    api(libs.androidx.webkit)
    api(libs.androidx.fragment.ktx)
    api(libs.androidx.camera.core)
    api(libs.androidx.camera.view)
    api(libs.androidx.camera.lifecycle)
    api(libs.androidx.camera.camera2)
//    api(libs.pdf)
    api(libs.pickerview){
        exclude(group = "org.jetbrains.kotlin")
    }

    // Navigation library
    implementation(libs.androidx.navigation.fragment.ktx)
    implementation(libs.androidx.navigation.ui.ktx)

    // Kotlin Core & Coroutines
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.androidx.concurrent.futures.ktx)

    implementation(libs.androidx.media3.common)
    implementation(libs.androidx.media3.transformer)
}