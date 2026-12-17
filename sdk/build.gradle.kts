plugins {
    alias(libs.plugins.androidLibrary)
    alias(libs.plugins.jetbrainsKotlinAndroid)
    alias(libs.plugins.ksp)
    id("kotlin-parcelize")
}

android {
    namespace = "io.mosavi.android.sdk"
    compileSdk = 36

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

    packaging {
        resources {
            excludes.addAll(
                arrayListOf(
                    "META-INF/CONTRIBUTORS.md",
                    "META-INF/LICENSE.md",
                )
            )
            jniLibs.pickFirsts.add("lib/**/libc++_shared.so")
        }
    }
}

kotlin {
    compilerOptions {
        jvmTarget = org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_11
    }
}

dependencies {
    api(libs.wcdb)
    api(libs.wcdb.annotation)
    api(libs.androidx.annotation.jvm)
    ksp(libs.wcdb.ksp)
    ksp(libs.moshi.codegen)
    api(libs.mmkv)
    api(libs.kotlin.coroutines)

    api(platform(libs.okhttp))
    api(libs.okhttp.log)
    api(libs.retrofit)
    api(libs.retrofit.moshi)

    api(libs.secp256k1.kmp.jni.android)
    api(libs.moshi.kotlin)
    api(libs.moshi.adapter)
    api(libs.toast)
    api(libs.lazysodium.android) {
        exclude(group = "net.java.dev.jna", module = "jna")
    }
    api(libs.jna) {
        artifact {
            type = "aar"
        }
    }
    api(libs.androidx.core.ktx)
    api(libs.relinker)

    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
}