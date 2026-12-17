plugins {
    alias(libs.plugins.androidLibrary)
    alias(libs.plugins.jetbrainsKotlinAndroid)
    id("kotlin-parcelize")
    alias(libs.plugins.composeCompiler)
    alias(libs.plugins.ksp)
    alias(libs.plugins.kotlinx.serialization)
}

android {
    namespace = "io.mosavi.android.base"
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
    buildFeatures {
        compose = true
    }
}

kotlin {
    compilerOptions {
        jvmTarget = org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_11
    }
}

dependencies {
    ksp(libs.moshi.codegen)
    api(project(":interface"))
    api(project(":resource"))
    api(project(":sdk"))

    api(libs.router)
    api(libs.coil)
    api(libs.coil.gif)
    api(libs.coil.video)
    api(libs.brv)
    api(libs.refresh.header)
    api(libs.refresh.kernel)
    api(libs.refresh.material)
    api(libs.lottie)

    api(libs.androidx.core.ktx)
    api(libs.androidx.appcompat)
    api(libs.material)

    api(libs.androidx.activity)
    api(libs.androidx.constraintlayout)
    api(libs.androidx.viewbinding)
    api(libs.androidx.viewmodel)
    api(libs.androidx.fragment.ktx)
    api(libs.toast)
    api(libs.crowdin)
    api(libs.spannable)
    api(libs.dialog)
    api(libs.exoplayer)
    api(libs.exoplayer.ui)
    api(libs.androidx.webkit)
    api(libs.browser)

    api(platform(libs.firebase.bom))
    api(libs.firebase.messaging)
    api(libs.gms.base)
    api(libs.gsy.java)
    api(libs.gsy.exo) {
        exclude(group = "androidx.media3")
    }
    api(libs.spyglass)
    api(libs.coil3)
    api(libs.coil3.gif)
    api(libs.coil3.okhttp)
    api(libs.coil3.network.cache.control)
    // Compose
    api(platform(libs.compose.bom))
    api(libs.compose.ui)
    api(libs.compose.ui.tooling.preview)
    api(libs.compose.material3)
    api(libs.compose.activity)
    api(libs.compose.viewmodel)
    api(libs.androidx.navigation3.ui)
    api(libs.androidx.navigation3.runtime)
    api(libs.kotlinx.serialization.json)
    debugApi(libs.compose.ui.tooling)

    testImplementation(libs.junit)
}
