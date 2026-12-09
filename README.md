# UltraPhoto Pro 1.1.0

A local-first Android camera and classic photo editor. No AI models, cloud upload, account, analytics SDK, or network permission.

## Camera

- CameraX 1.7.0, using the device's Camera2 camera pipeline.
- Quality-first full-resolution ImageCapture selection: CameraX defaults to the largest supported still-image resolution for the chosen camera/use-case combination.
- Automatic autofocus, auto exposure and auto white balance managed by the camera HAL.
- Tap-to-focus, pinch-to-zoom, on-screen lens/zoom stops, front/rear camera switching.
- Device-provided Camera Extensions: Night, HDR and Auto. Each mode is queried before binding; unsupported OEM modes are not offered as active features.
- Still output capability query for RAW/DNG and Ultra HDR JPEG_R. These are enabled only when the active camera reports support.
- Exposure compensation, three flash modes, composition grid and Android low-light boost when the device/API supports it.
- Video capture uses CameraX Recorder, preferring UHD/4K and automatically falling back to a supported lower quality.
- Optional microphone permission is requested only when the user starts recording. Video can proceed without audio after denying it.

## Editor

- Offline editing with deterministic pixel operations: brightness, contrast, saturation, warmth and vignette.
- Open images with Android's system document picker and save into Pictures/UltraPhoto.

## Device notes

Xiaomi lists the POCO X5 Pro 5G with a 108 MP main camera, 8 MP ultra-wide camera, 2 MP macro camera, and rear-camera video recording up to 4K/30 fps. This describes the phone's hardware and stock-camera feature set, not a guarantee that every lens or resolution is exposed to third-party CameraX apps.

CameraX queries capabilities from the active camera/HAL. RAW/DNG, Ultra HDR, Night/HDR extensions, Low Light Boost, the available lens list, video quality and stabilization are not guaranteed: they depend on the phone's OS build, camera vendor implementation, and active camera. CameraX chooses the highest still size exposed for the currently bound use-case combination; it cannot force the HAL to expose a proprietary 108 MP mode.

## Build

- JDK 17
- Android SDK Platform 36 and Build Tools 36.0.0
- Gradle 8.13
- Android Gradle Plugin 8.13.2
- Kotlin 2.2.21

Run `gradle assembleDebug`. Output: `app/build/outputs/apk/debug/app-debug.apk`.

GitHub Actions runs the build on pushes to `main` and uploads the debug APK as a 14-day artifact.

## Privacy and permissions

The application requests Camera permission for photography and optionally Microphone permission when the user starts video recording. The editor uses Android's system picker. The manifest does not declare INTERNET permission.
