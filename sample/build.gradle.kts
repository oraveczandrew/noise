@file:Suppress("PropertyName")

import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.application)
}

val VERSION_NAME = "1.1"
val VERSION_CODE = 4

android.apply {
    namespace = "com.paramsen.noise.sample"

    signingConfigs.apply {
        getByName("debug").apply {
            keyAlias = "qqqqqq"
            keyPassword = "qqqqqq"
            storeFile = file("debug.jks")
            storePassword = "qqqqqq"
        }
    }

    compileSdk = 37
    buildToolsVersion = "37.0.0"

    defaultConfig.apply {
        applicationId = "com.paramsen.noise.sample"
        minSdk = 26
        targetSdk = 37
        versionCode = VERSION_CODE
        versionName = VERSION_NAME

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            setProguardFiles(
                listOf(
                    getDefaultProguardFile("proguard-android-optimize.txt"),
                    "proguard-rules.pro"
                )
            )
        }
    }

    flavorDimensions.add("sample")

    productFlavors.apply {
        create("devel").apply {
            signingConfig = signingConfigs.getByName("debug")
            versionNameSuffix = "-devel"
            dimension = "sample"
        }
        create("prod").apply {
            versionNameSuffix = "-prod"
            dimension = "sample"
        }
    }

    buildFeatures.apply {
        viewBinding = true
        buildConfig = true
    }

    compileOptions.apply {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
}

kotlin.apply {
    compilerOptions.apply {
        jvmTarget.set(JvmTarget.JVM_11)
        freeCompilerArgs.add("-Xfull-value-classes")
        freeCompilerArgs.add("-Xcompanion-blocks-and-extensions")
    }
}

dependencies.apply {
    implementation(libs.kotlin.stdlib)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.constraintlayout)
    implementation(libs.androidx.collection)

    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.androidx.lifecycle.common)

    implementation(project(":noise"))
}
