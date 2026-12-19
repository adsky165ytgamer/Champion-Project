# Project Down Stack — adaptive module consumer R8/ProGuard rules

-keep class com.projectdown.stack.adaptive.PreflightReport { *; }
-keep class com.projectdown.stack.adaptive.DeviceTuningDecision { *; }
-keep class com.projectdown.stack.adaptive.AdaptiveUiSpec { *; }
-keep class com.projectdown.stack.adaptive.DownAuthAdaptiveConfig { *; }
-keep class com.projectdown.stack.adaptive.DownAuthFeedbackEvent { *; }
-keep class com.projectdown.stack.adaptive.DownUiAuthFeedback { *; }
-keep class com.projectdown.stack.adaptive.NextStepAdvisor { *; }
-keepclassmembers class com.projectdown.stack.adaptive.** { *; }
