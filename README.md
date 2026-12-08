# UltraPhoto Pro

Offline Android camera and classic photo editor. No AI, no account, no cloud upload, no analytics SDK.

## Current implementation

- CameraX live preview and still JPEG capture; JPEG encoder quality is set to 100.
- Automatic focus, exposure and white balance are delegated to the device camera pipeline.
- Tap-to-focus and metering, on-screen zoom, rear/front camera switching and torch control.
- Optional Pro panel with exposure compensation (EV).
- Saves photos to Pictures/UltraPhoto through Android MediaStore.
- Offline editor: brightness, contrast, saturation, warmth, vignette and 90-degree rotation.
- Deterministic classic pixel processing; no neural networks and no network requests.

## Camera capability limits

The app does not promise capabilities the phone firmware may not expose. Sensor resolution, multi-frame HDR, optical/electronic stabilization, RAW/DNG, manual shutter/ISO and additional lenses depend on the device camera HAL and supported CameraX use cases. This initial version does not claim RAW capture or computational multi-frame night/HDR processing. JPEG quality 100 is an encoder setting, not a guarantee of sensor-native quality.

## Build

Requirements: JDK 17, Android SDK Platform 36, Android Build Tools 36.0.0 and Gradle 8.13.

Run: gradle assembleDebug

APK output: app/build/outputs/apk/debug/app-debug.apk

Open the project in a recent Android Studio release if you prefer IDE builds. GitHub Actions builds the debug APK and uploads it as a 14-day artifact.

## Device target

Configured for Android 8.0+ (minSdk 26), intended for testing on POCO X5 Pro 5G. Camera capability checks on the actual phone are required; emulator success is not a substitute for device testing.

## Privacy

The manifest requests camera permission only. The editor uses Android's system document picker; media output uses MediaStore. No INTERNET permission is declared.
