# =============================================================================
# HealthIndia360 — R8 / ProGuard keep rules
#
# Keep only what is reached by reflection, JNI, or by name from the manifest.
# AndroidX / Compose / coroutines / Startup ship their own consumer rules.
# =============================================================================

-keepattributes *Annotation*, Signature, InnerClasses, EnclosingMethod, SourceFile, LineNumberTable, Exceptions

# Referenced only by name from AndroidManifest <meta-data>, so R8 cannot see it
# and would otherwise strip it, silently disabling startup initializers in release.
-keep class com.healthindia360.app.PythonInitializer { *; }
-keep class com.projectdown.stack.core.DownStackInitializer { *; }

# ViewModelProvider's default factory builds ViewModels reflectively through
# their (Application) constructor.
-keepclassmembers class * extends androidx.lifecycle.ViewModel {
    <init>(...);
}

# Local app models & cache used across bridges/JSON serialization.
-keep class com.healthindia360.app.data.** { *; }
-keep class com.healthindia360.app.cache.** { *; }

# Jetpack Glance ActionCallback subclasses are instantiated via reflection with a zero-arg constructor.
-keep class * implements androidx.glance.appwidget.action.ActionCallback {
    public <init>();
}

# Chaquopy (embedded Python) + the bridges that call into it.
-keep class com.chaquo.python.** { *; }
-keep class com.healthindia360.app.python.** { *; }

# Project Down Stack (:down-stack-core, :down-optimizer, :down-adaptive, :down-ai)
-keep class com.projectdown.stack.** { *; }

# MediaPipe Tasks GenAI + protobuf reflection rules for release R8 builds.
-dontwarn com.google.auto.value.**
-dontwarn com.google.mediapipe.framework.image.**
-dontwarn com.google.mediapipe.**
-keep class com.google.mediapipe.tasks.genai.** { *; }
-keep class com.google.mediapipe.framework.** { *; }
-keepclassmembers class * extends com.google.protobuf.GeneratedMessageLite { *; }
-dontwarn com.google.protobuf.**
-dontwarn sun.misc.Unsafe
-dontwarn javax.annotation.**

# The sandbox API platform package omits this API-23 framework stub even though
# AndroidX references it behind an API-level guard.
-dontwarn android.hardware.fingerprint.FingerprintManager

# ---- ML Kit / AICore / Text Recognition start-up hardening --------------------
# ML Kit builds its components through Firebase-style ComponentRegistrar classes
# that are listed in the manifest and instantiated by reflection.
-keep interface com.google.firebase.components.ComponentRegistrar { *; }
-keep class * implements com.google.firebase.components.ComponentRegistrar {
    public <init>();
    java.util.List getComponents();
}
-keep class com.google.firebase.components.** { *; }
-keep class com.google.mlkit.common.** { *; }
-keep class com.google.mlkit.genai.** { *; }
-keep class com.google.mlkit.vision.** { *; }
-keep class com.google.android.aicore.** { *; }
-dontwarn com.google.mlkit.common.**
-dontwarn com.google.mlkit.genai.**
-dontwarn com.google.android.aicore.**

# ---- Firebase AI Logic & App Check release hardening ------------------------
-keep class com.google.firebase.ai.** { *; }
-keep class com.google.firebase.appcheck.** { *; }
-keep class com.google.android.play.core.integrity.** { *; }
-dontwarn com.google.firebase.ai.**
-dontwarn com.google.android.play.core.integrity.**

# ---- Cloud Sync, kotlinx.serialization, Credential Manager, Google ID & Firebase Auth/Sync ----
-keep class com.healthindia360.app.sync.** { *; }
-keepclassmembers class com.healthindia360.app.sync.** {
    *;
}
-keepattributes *Annotation*, InnerClasses
-keepclassmembers class kotlinx.serialization.json.** { *; }
-if @kotlinx.serialization.Serializable class **
-keepclassmembers class <1> {
    static <1>$Companion Companion;
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class **$$serializer { *; }

-keep class androidx.credentials.** { *; }
-keep class com.google.android.libraries.identity.googleid.** { *; }
-dontwarn androidx.credentials.**
-dontwarn com.google.android.libraries.identity.googleid.**

-keep class com.google.firebase.auth.** { *; }
-keep class com.google.firebase.firestore.** { *; }
-keep class com.google.firebase.storage.** { *; }
-keep class com.google.firebase.messaging.** { *; }
-dontwarn com.google.firebase.auth.**
-dontwarn com.google.firebase.firestore.**
-dontwarn com.google.firebase.storage.**
-dontwarn com.google.firebase.messaging.**

# ---- SDUI Schema & Firebase Remote Config (Spark plan fallback-first) --------
-keep class com.healthindia360.app.sdui.** { *; }
-keepclassmembers class com.healthindia360.app.sdui.** { *; }
-keep class com.google.firebase.remoteconfig.** { *; }
-keep class com.google.firebase.abt.** { *; }
-dontwarn com.google.firebase.remoteconfig.**
-dontwarn com.google.firebase.abt.**
