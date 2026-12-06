# HealthIndia360 — Source Code

A Material 3 Expressive Android health app built with **Jetpack Compose (Kotlin)** and an
embedded **Python** abstraction layer running inside the app via the **Chaquopy** bridge.

## Features

| Feature | Description |
|---|---|
| **Water Tracker** | Log water intake (time + amount), repeating hourly schedules, today's total in ml + glasses, goal progress. |
| **Step Counter** | Manual step entry + quick presets, distance from stride, walk-type estimates, daily step goal, gated sensor hook, daily log. |
| **Exercise Tracker** | Log sessions (Running / Walking / Cycling / Strength / Yoga / Custom) with dynamic per-type fields, saved routines with hydration timing, hero summary. |

## Architecture

```
app/src/main/
├── AndroidManifest.xml
├── java/com/healthindia360/app/
│   ├── HealthIndia360App.kt          # Application class
│   ├── MainActivity.kt               # 3-tab UI (Water / Steps / Exercise)
│   ├── PythonInitializer.kt         # App Startup: boots Chaquopy on a background thread
│   ├── cache/ViewCache.kt           # Bounded LruCache for UI state
│   ├── data/                        # Repositories + data models (Kotlin-first)
│   │   ├── Repository.kt            # Water tracker repository
│   │   ├── WaterEntry.kt            # Water entry data class
│   │   ├── StepsRepository.kt       # Steps repository
│   │   ├── StepModel.kt             # Steps data models
│   │   ├── ExerciseRepository.kt    # Exercise repository
│   │   ├── ExerciseModel.kt         # Exercise data models
│   │   └── TimeUtil.kt              # Date/time helpers
│   ├── python/                      # Chaquopy bridges (Kotlin ↔ Python)
│   │   ├── PythonBridge.kt          # Generic Python bridge + fallbacks
│   │   ├── StepsBridge.kt           # Steps Python bridge
│   │   └── ExerciseBridge.kt        # Exercise Python bridge
│   ├── sensor/
│   │   └── StepSensorController.kt  # Hardware step sensor (gated, optional)
│   └── ui/
│       ├── WaterTrackerViewModel.kt # Water UI state + IO-offloaded mutations
│       ├── StepsViewModel.kt        # Steps UI state
│       ├── ExerciseViewModel.kt     # Exercise UI state
│       ├── ExerciseContent.kt       # Exercise screen
│       └── components/              # Composable UI components
│           ├── Components.kt        # Water components (hero, presets, entries)
│           ├── StepsComponents.kt   # Steps components
│           └── ExerciseComponents.kt# Exercise components
└── python/                          # Python abstraction layer (runs inside the app)
    ├── cache.py                     # Summary caching
    ├── water_tracker.py             # Water tracker Python API
    ├── steps.py                     # Steps Python API
    └── exercise.py                  # Exercise Python API
```

### Kotlin ↔ Python bridge

1. Kotlin calls a Python function through a Bridge class (e.g. `StepsBridge.addSteps()`).
2. Python validates input, computes the result, returns a `dict`/`list`.
3. The bridge serialises with Python `json.dumps`, parses in Kotlin with `org.json`.
4. The Repository re-emits as a `StateFlow` → Compose UI updates instantly.
5. If Python is unavailable, the bridge returns `null`/empty and the Repository falls
   back to equivalent Kotlin logic — the app never crashes because of the bridge.

## Build

### Prerequisites

- **JDK 17+** (tested with JDK 21)
- **Android SDK** — platform 37, build-tools 35+
- **Gradle 8.11.1** (compatible with AGP 8.9.1)
- **Python 3** at `/usr/local/bin/python3` (for Chaquopy's `buildPython`)

### Build a Release APK

```bash
# 1. Set up environment
export JAVA_HOME=/path/to/jdk17+
export ANDROID_HOME=/path/to/Android/Sdk

# 2. Build release APK
cd HealthIndia360
./gradlew :app:assembleRelease

# 3. The signed APK is at:
#    app/build/outputs/apk/release/app-release.apk
```

### Build a Debug APK

```bash
./gradlew :app:assembleDebug
# → app/build/outputs/apk/debug/app-debug.apk
```

### Signing

The release APK is signed with the included keystore:

- **File:** `app/keystore/healthindia360.jks`
- **Alias:** `healthindia360`
- **Password:** `healthindia360`

No separate signing step is needed — `app/build.gradle.kts` wires the signing config
into the release build type automatically.

## R8 / Optimization Status

**R8 and resource shrinking are enabled** in the release build. The release build uses
the app-specific rules in `app/proguard-rules.pro` and is signed with the permanent
HealthIndia360 keystore.

The following optimizations remain active:

- **Splash screen** (`core-splashscreen`) — instant startup handoff
- **App Startup** (`startup-runtime`) — consolidated, lazy ContentProvider init
- **ProfileInstaller** — installs captured baseline profiles for faster cold start
- **In-process Kotlin compilation** — avoids a second JVM (Kotlin daemon)
- **Serial GC** — low-overhead garbage collection
- **material-icons-core** — minimal icon set (not the huge extended AAR)
- **IO-offloaded ViewModels** — all disk I/O on `Dispatchers.IO`
- **Bounded ViewCache** — prevents unbounded memory growth

## Notes

- The hardware step sensor is **optional** and gated behind the `ACTIVITY_RECOGNITION`
  permission. Manual entry is the reliable primary flow.
- All data is stored locally in **SharedPreferences (JSON)** — no network required.
- The embedded Python layer mirrors every tracker operation for desktop-testability.
