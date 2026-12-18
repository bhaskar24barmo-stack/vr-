# BARMO VR — Native Android Spatial Workspace

BARMO VR is a native Kotlin Android application designed for smartphone VR headsets (such as the **VR Shinecon**) and tuned for the **Vivo Y28 5G** (MediaTek Dimensity 6020, 8GB RAM).

> **Note:** Third-party Android apps (WhatsApp, YouTube, Instagram, Chrome, etc.) are launched externally via standard Android `Intent`s and Android 11+ `<queries>` package visibility. BARMO VR does **not** claim to embed third-party native app UIs inside virtual windows; web equivalents can be opened inside BARMO VR's internal multi-window WebView browser.

## Core Modules (`com.barmo.vr`)

- `core/` — Runtime device/sensor capability detection, Vivo Y28 5G performance profiles (Standard / Low), permission helper, Room database (favorites, recents, workspaces, calibration), and official `MediaProjection` screen capture foreground service.
- `camera/` — CameraX rear-camera passthrough with lifecycle binding, graceful failure fallback, and low-latency preview + frame analyzer routing.
- `launcher/` — `PackageManager` discovery of launchable apps, search, favorites, recents, and external launching.
- `browser/` — Native multi-window Android `WebView` browser with URL/search bar, back/forward/refresh, loading progress, shortcuts (YouTube, WhatsApp Web, Instagram, Google), and external-browser fallback for incompatible pages.
- `windows/` — Floating virtual desktop window manager supporting drag, resize, z-ordering, minimize/close, and touch or pinch-drag interaction.
- `tracking/` — MediaPipe `HandLandmarker` live-stream integration with graceful touch-mode fallback if the `.task` model file is absent.
- `gestures/` — Pinch-select, pinch-drag, open-palm menu gesture recognition derived from hand landmarks.
- `rendering/` — OpenGL ES 2.0 stereoscopic left-eye/right-eye renderer, adjustable IPD/distance/panel size, recenter, and sensor-aware head tracking (gyroscope rotation vector with accelerometer+magnetometer fallback; zero ARCore assumption).
- `workspace/` — Room-backed save/restore/delete of virtual window layouts.
- `keyboard/` — Native floating virtual keyboard targeting the active window input field.
- `settings/` — Persistent DataStore + Room preferences (performance mode, IPD, panel distance, panel size, passthrough toggle, hand tracking toggle).

## Architecture & Device Notes (Vivo Y28 5G)

- **Target Hardware:** Vivo Y28 5G · Dimensity 6020 · 8GB RAM · VR Shinecon headset
- **SDK Levels:** `minSdk = 26` (Android 8.0) · `compileSdk = 35` · `targetSdk = 35` (Android 15)
- **Runtime Adaptation:** `DeviceCapabilities` inspects the actual `Build.VERSION.SDK_INT`, gyroscope/accelerometer/magnetometer availability, and thermal/memory pressure at startup.
- **Performance Modes:**
  - `LOW` — 480x360 analyzer resolution, capped 30 FPS hand tracking interval, reduced GL overdraw, ideal for extended VR sessions or warm thermal states.
  - `STANDARD` — 640x480 analyzer resolution, balanced MediaPipe cadence, full stereoscopic HUD panels.

## Optional MediaPipe Model File

To enable live camera hand tracking, download the official `hand_landmarker.task` (float16) model from Google MediaPipe and place it at:

```
app/src/main/assets/hand_landmarker.task
```

If this file is not present, BARMO VR automatically stays stable and uses **touch controls** as a fallback.

## Build & Install

See [BUILD_APK.md](BUILD_APK.md) for full Android Studio and Gradle CLI instructions, including release keystore signing.
