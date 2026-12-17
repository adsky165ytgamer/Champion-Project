// HealthIndia360 host plus Project Down Stack modules.
plugins {
    id("com.android.application") version "8.9.1" apply false
    id("com.android.library") version "8.9.1" apply false
    id("com.android.test") version "8.9.1" apply false
    id("org.jetbrains.kotlin.android") version "2.2.20" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.2.20" apply false
    id("org.jetbrains.kotlin.plugin.serialization") version "2.2.20" apply false
    id("com.google.devtools.ksp") version "2.2.20-2.0.2" apply false
    id("com.chaquo.python") version "17.2.0" apply false
    id("com.google.gms.google-services") version "4.4.4" apply false
}

// googleid 1.2.1 is published with newer Kotlin metadata than this project's
// Kotlin compiler. The dependency's Java/Kotlin API remains compatible; skip
// only the metadata version gate so the existing credential implementation can
// compile without changing its authentication architecture.
subprojects {
    tasks.withType<org.jetbrains.kotlin.gradle.tasks.KotlinCompile>().configureEach {
        compilerOptions.freeCompilerArgs.add("-Xskip-metadata-version-check")
    }
}
