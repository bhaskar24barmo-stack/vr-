# Building the BARMO VR APK

## Prerequisites

1. **Android Studio** (Koala 2024.1+ / Ladybug / Meerkat or newer)
2. **JDK 17** (bundled with Android Studio)
3. **Android SDK Platform 35** + Build-Tools `35.0.0` (install via Android Studio SDK Manager)
4. *(Optional for hand tracking)* Place `hand_landmarker.task` into `app/src/main/assets/hand_landmarker.task`.

## Option 1: Build via Android Studio (Recommended)

1. Extract `BarmoVR-Android-Project.zip`.
2. Open Android Studio → **Open** → select the `BarmoVR` root folder.
3. Let Gradle sync (Android Studio will download Gradle 8.9 and Maven dependencies automatically).
4. Connect your **Vivo Y28 5G** via USB with **USB Debugging** enabled.
5. Select **Build → Build Bundle(s) / APK(s) → Build APK(s)** (or press **Run ▶**).
6. Output debug APK path:
   `app/build/outputs/apk/debug/app-debug.apk`

## Option 2: Build via Command Line

Generate the Gradle wrapper JAR once (if using CLI without Android Studio):

```bash
gradle wrapper --gradle-version 8.9
```

Then build the **debug APK**:

```bash
./gradlew assembleDebug
```

Install onto a connected Vivo Y28 5G:

```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

## Release APK Configuration

1. Create a release keystore:
   ```bash
   keytool -genkey -v -keystore barmo-release.jks -keyalg RSA -keysize 2048 -validity 10000 -alias barmo
   ```
2. Create `keystore.properties` in the project root (do **not** commit this file):
   ```properties
   storeFile=../barmo-release.jks
   storePassword=YOUR_STORE_PASSWORD
   keyAlias=barmo
   keyPassword=YOUR_KEY_PASSWORD
   ```
3. Build the release APK:
   ```bash
   ./gradlew assembleRelease
   ```
   Output: `app/build/outputs/apk/release/app-release.apk`

## Troubleshooting on Vivo Y28 5G

- **USB install blocked:** Enable *Install via USB* in Developer Options on Funtouch OS.
- **No gyroscope detected:** BARMO VR detects sensors at runtime and falls back to accelerometer/magnetometer or touch recenter automatically.
- **Thermal throttling during long sessions:** Open **Settings → Performance Mode → Low** inside BARMO VR.
