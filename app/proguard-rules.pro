# =============================================================================
# HealthIndia360 — R8 / ProGuard keep rules
#
# Keep only what is reached by reflection or by name from the manifest.
# AndroidX / Compose / coroutines / Startup ship their own consumer rules, so the
# old blanket "-keep class androidx.compose.** { *; }" style rules are gone: they
# defeated shrinking and made the APK bigger and slower to load.
# =============================================================================

-keepattributes *Annotation*, Signature, SourceFile, LineNumberTable, Exceptions

# Referenced only by name from AndroidManifest <meta-data>, so R8 cannot see it
# and would otherwise strip it, silently disabling Python startup in release.
-keep class com.healthindia360.app.PythonInitializer { *; }

# ViewModelProvider's default factory builds ViewModels reflectively through
# their (Application) constructor.
-keepclassmembers class * extends androidx.lifecycle.ViewModel {
    <init>(...);
}

# Chaquopy (embedded Python) + the bridges that call into it.
-keep class com.chaquo.python.** { *; }
-keep class com.healthindia360.app.python.** { *; }

# MediaPipe Tasks GenAI includes optional multimodal helpers. HealthIndia360
# uses text-only LlmInference; these optional classes are not reachable here.
-dontwarn com.google.auto.value.**
-dontwarn com.google.mediapipe.framework.image.**
-keep class com.google.mediapipe.tasks.genai.** { *; }

# The sandbox API 37 platform package omits this API-23 framework stub even
# though AndroidX references it behind an API-level guard. The class exists on
# supported devices; suppress only this missing compile-stub warning.
-dontwarn android.hardware.fingerprint.FingerprintManager

# ---- ML Kit / AICore start-up hardening -------------------------------------
# ML Kit builds its components through Firebase-style ComponentRegistrar classes that are listed in
# the manifest and instantiated by reflection (no-arg constructor + getComponents()). If R8 strips or
# renames them the app force-closes at start-up.
-keep interface com.google.firebase.components.ComponentRegistrar { *; }
-keep class * implements com.google.firebase.components.ComponentRegistrar {
    public <init>();
    java.util.List getComponents();
}
-keep class com.google.firebase.components.** { *; }
-keep class com.google.mlkit.common.** { *; }
-keep class com.google.mlkit.genai.** { *; }
-keep class com.google.android.aicore.** { *; }
-dontwarn com.google.mlkit.common.**
-dontwarn com.google.android.aicore.**
