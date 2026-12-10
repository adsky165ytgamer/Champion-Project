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
-keep class com.google.android.recaptcha.** { *; }
-dontwarn com.google.firebase.ai.**
-dontwarn com.google.android.recaptcha.**
