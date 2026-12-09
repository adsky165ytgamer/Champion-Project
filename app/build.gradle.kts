plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.chaquo.python)
}

val configuredTargetSdk = (findProperty("down.targetSdk")?.toString()?.toIntOrNull() ?: 35)
    .also { require(it in 30..37) { "down.targetSdk must be between 30 and 37" } }
val configuredAbiMode = findProperty("down.abi")?.toString() ?: "universal"
val resolvedAbiFilters = when (configuredAbiMode) {
    "64bit" -> listOf("arm64-v8a", "x86_64")
    "32bit" -> listOf("armeabi-v7a", "x86")
    "universal" -> listOf("arm64-v8a", "armeabi-v7a", "x86_64", "x86")
    else -> error("Invalid down.abi='$configuredAbiMode'")
}

android {
    namespace = "com.healthindia360.app"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.healthindia360.app"
        minSdk = 26
        targetSdk = configuredTargetSdk
        versionCode = 1
        versionName = "1.0"

        ndk {
            abiFilters.addAll(resolvedAbiFilters)
        }
    }

    // Preserve the existing HealthIndia360 release signing identity.
    signingConfigs {
        create("debugConfig") {
            storeFile = file("${rootDir}/debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
        create("healthindia360") {
            storeFile = file("keystore/healthindia360.jks")
            storePassword = "healthindia360"
            keyAlias = "healthindia360"
            keyPassword = "healthindia360"
        }
    }

    buildTypes {
        release {
            isCrunchPngs = false
            isMinifyEnabled = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.getByName("healthindia360")
        }
        debug {
            // Do not remove or modify this signingConfig assignment. It is necessary for Android apps in
            // AI Studio.
            signingConfig = signingConfigs.getByName("debugConfig")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    lint {
        checkReleaseBuilds = false
        abortOnError = false
    }

    testOptions {
        unitTests {
            isIncludeAndroidResources = true
        }
    }

    androidResources {
        noCompress += listOf("litertlm", "task", "tflite", "bin", "onnx")
    }

    packaging {
        jniLibs {
            useLegacyPackaging = true
        }
        resources {
            excludes += "/META-INF/{DEPENDENCIES,LICENSE,LICENSE.txt,NOTICE,NOTICE.txt}"
        }
    }
}

chaquopy {
    defaultConfig {
        version = "3.11"
        buildPython(findProperty("down.buildPython")?.toString() ?: "/usr/bin/python3")
    }
}

dependencies {
    implementation(project(":down-stack-core"))
    implementation(project(":down-optimizer"))
    implementation(project(":down-adaptive"))
    implementation(project(":down-ai"))

    val composeBom = platform(libs.androidx.compose.bom)
    implementation(composeBom)
    androidTestImplementation(composeBom)

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.core)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.runtime.ktx)

    // Splash screen, Baseline profiles, and App Startup
    implementation("androidx.core:core-splashscreen:1.0.1")
    implementation(libs.androidx.profileinstaller)
    implementation(libs.androidx.startup.runtime)

    // On-device GenAI Prompt API (AICore / Gemini Nano) secondary path
    implementation("com.google.mlkit:genai-prompt:1.0.0-beta4")

    // CameraX + ML Kit Text Recognition for Medicine Strip OCR scanner
    implementation("androidx.camera:camera-core:1.4.1")
    implementation("androidx.camera:camera-camera2:1.4.1")
    implementation("androidx.camera:camera-lifecycle:1.4.1")
    implementation("androidx.camera:camera-view:1.4.1")
    implementation("com.google.mlkit:text-recognition:16.0.1")

    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.androidx.compose.ui.test.junit4)
    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}
