plugins {
    id("org.jetbrains.kotlin.android")
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
    id("com.chaquo.python")
    id("com.google.gms.google-services")
}

val configuredTargetSdk = (findProperty("down.targetSdk")?.toString()?.toIntOrNull() ?: 35)
    .also { require(it in 30..37) { "down.targetSdk must be between 30 and 37" } }
val configuredAbiMode = findProperty("down.abi")?.toString() ?: "64bit"
val resolvedAbiFilters = when (configuredAbiMode) {
    "64bit" -> listOf("arm64-v8a", "x86_64")
    "32bit" -> listOf("armeabi-v7a", "x86")
    "universal" -> listOf("arm64-v8a", "armeabi-v7a", "x86_64", "x86")
    else -> error("Invalid down.abi='$configuredAbiMode'")
}
val suiteKeystoreFile = findProperty("suiteKeystoreFile")?.toString()
    ?: System.getenv("SUITE_KEYSTORE_FILE")
val suiteKeystorePassword = findProperty("suiteKeystorePassword")?.toString()
    ?: System.getenv("SUITE_KEYSTORE_PASSWORD")
val suiteKeyAlias = findProperty("suiteKeyAlias")?.toString()
    ?: System.getenv("SUITE_KEY_ALIAS")
val suiteKeyPassword = findProperty("suiteKeyPassword")?.toString()
    ?: System.getenv("SUITE_KEY_PASSWORD")
// Comma-separated SHA-256 signing certificate digests for the external SuperCore APK (com.supercore.app).
// Leave empty until the real fingerprint is extracted; SuperCoreTrustGuard fails closed when empty.
val superCoreTrustedSha256 = (findProperty("superCoreTrustedSha256")?.toString()
    ?: System.getenv("SUPERCORE_TRUSTED_SHA256")
    ?: "")
    .trim()

android {
    namespace = "com.healthindia360.app"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.healthindia360.app"
        minSdk = 26
        targetSdk = configuredTargetSdk
        versionCode = 3
        versionName = "3"

        buildConfigField(
            "String",
            "SUPERCORE_TRUSTED_SHA256",
            "\"${superCoreTrustedSha256.replace("\\", "\\\\").replace("\"", "\\\"")}\""
        )

        // Chaquopy: bundle Python 3.11 inside the APK for the target ABIs
        ndk {
            abiFilters.addAll(resolvedAbiFilters)
        }
    }

    // Permanent keystore for signing every APK with a stable certificate.
    signingConfigs {
        create("debugConfig") {
            storeFile = file("${rootDir}/debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
        create("healthindia360") {
            storeFile = file(suiteKeystoreFile ?: "keystore/healthindia360.jks")
            storePassword = suiteKeystorePassword ?: "healthindia360"
            keyAlias = suiteKeyAlias ?: "healthindia360"
            keyPassword = suiteKeyPassword ?: "healthindia360"
        }
    }

    buildTypes {
        debug {
            signingConfig = signingConfigs.getByName("debugConfig")
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            signingConfig = signingConfigs.getByName("healthindia360")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures {
        compose = true
        buildConfig = true
        aidl = true
    }
    // Lint vital runs during release assembly but is a heavy task that exceeds
    // the sandbox's metaspace cap. It does not affect the produced APK, so skip
    // release-build lint vitals (lint still runs on the IDE/CI if desired).
    lint {
        checkReleaseBuilds = false
        abortOnError = false
    }
    packaging {
        jniLibs {
            // Compress huge native libs (Chaquopy Python + MediaPipe/LiteRT) in debug
            // APKs so streaming emulator installs succeed cleanly (~60-75 MB vs ~248 MB),
            // while keeping release/AAB builds uncompressed for 16 KB page alignment.
            useLegacyPackaging = gradle.startParameter.taskNames.none {
                it.contains("Release", ignoreCase = true) || it.contains("Bundle", ignoreCase = true)
            }
        }
        resources {
            excludes += "/META-INF/{DEPENDENCIES,LICENSE,LICENSE.txt,NOTICE,NOTICE.txt}"
        }
    }
    testOptions {
        unitTests {
            isIncludeAndroidResources = true
            isReturnDefaultValues = true
        }
    }
}

// Kotlin 2.3+ compiler DSL (kotlinOptions is removed)
kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

// Chaquopy 15+ top-level DSL: configure embedded Python
chaquopy {
    defaultConfig {
        version = "3.11"
        buildPython(System.getenv("CHAQUOPY_BUILD_PYTHON") ?: "/usr/bin/python3")
    }
}

dependencies {
    implementation(project(":down-stack-core"))
    implementation(project(":down-optimizer"))
    implementation(project(":down-adaptive"))
    implementation(project(":down-ui"))
    implementation(project(":down-ai"))

    implementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(platform(libs.androidx.compose.bom))

    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.activity:activity-compose:1.9.2")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation(libs.androidx.compose.material3)
    implementation("androidx.compose.material:material-icons-core")
    implementation(libs.androidx.glance.appwidget)
    implementation(libs.androidx.glance.material3)
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.4")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.4")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.4")

    // Splash screen: instant startup handoff, avoids a blank frame on cold start.
    implementation("androidx.core:core-splashscreen:1.0.1")

    // Baseline / startup profiles: install captured profiles to speed cold start.
    implementation("androidx.profileinstaller:profileinstaller:1.3.1")

    // Jetpack App Startup: consolidated, lazy ContentProvider initialisation.
    implementation("androidx.startup:startup-runtime:1.1.1")

    // On-device GenAI Prompt API (AICore / Gemini Nano) with safe local fallback.
    implementation("com.google.mlkit:genai-prompt:1.0.0-beta4")

    // Firebase AI Logic (Gemini API), Remote Config (SDUI Spark plan), & App Check
    implementation(platform(libs.firebase.bom))
    implementation(libs.firebase.ai)
    implementation(libs.firebase.auth)
    implementation(libs.firebase.firestore)
    implementation(libs.firebase.storage)
    implementation(libs.firebase.messaging)
    implementation(libs.firebase.config)
    implementation(libs.firebase.appcheck)
    releaseImplementation(libs.firebase.appcheck.playintegrity)
    debugImplementation(libs.firebase.appcheck.debug)
    implementation(libs.kotlinx.coroutines.play.services)

    debugImplementation("androidx.compose.ui:ui-tooling")
    debugImplementation("androidx.compose.ui:ui-test-manifest")

    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
    testImplementation("androidx.compose.ui:ui-test-junit4")
}
