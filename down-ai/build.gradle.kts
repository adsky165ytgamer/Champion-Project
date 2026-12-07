plugins {
    id("org.jetbrains.kotlin.android")
    alias(libs.plugins.android.library)
}

android {
    namespace = "com.projectdown.stack.ai"
    compileSdk = 37

    defaultConfig {
        minSdk = 30
        consumerProguardFiles("consumer-rules.pro")
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
        freeCompilerArgs += "-Xskip-metadata-version-check"
    }

    testOptions {
        unitTests {
            isIncludeAndroidResources = true
            isReturnDefaultValues = true
        }
    }
}

dependencies {
    api(project(":down-stack-core"))
    api(project(":down-optimizer"))
    api(project(":down-adaptive"))
    api(libs.mediapipe.tasks.genai)

    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
}
