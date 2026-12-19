# Project Down Stack — core module consumer R8/ProGuard rules
# App-specific Firestore paths, DB IDs, and UI screens must NEVER live here.

-keep class com.projectdown.stack.core.SdkPolicy { *; }
-keep class com.projectdown.stack.core.DownRecordEntity { *; }
-keep class com.projectdown.stack.core.DownStackInitializer { *; }

# Keep normalized Credential Manager / OIDC / Auth contracts for R8 full mode
-keep class com.projectdown.stack.core.credentials.** { *; }
-keepclassmembers class com.projectdown.stack.core.credentials.** { *; }
-keep interface com.projectdown.stack.core.credentials.** { *; }

# Keep service interfaces & telemetry hooks
-keep interface com.projectdown.stack.core.DownPlatformServices { *; }
-dontwarn androidx.credentials.**
-dontwarn com.google.android.libraries.identity.googleid.**
