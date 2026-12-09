# UltraPhoto Pro 1.1.1

Offline Android camera and classic photo editor for POCO X5 Pro 5G and other CameraX-compatible Android devices.

**Privacy:** no AI models, account, cloud upload, analytics SDK, or `INTERNET` permission. Camera processing stays on the device.

## Camera

- CameraX 1.7.0 backed by the device Camera2 implementation.
- Quality-first full-resolution still capture. CameraX uses the largest still-image resolution exposed for the active camera and bound use-case combination.
- Automatic autofocus, auto exposure and auto white balance managed by the camera HAL.
- Tap-to-focus, pinch-to-zoom, available zoom stops, front/rear camera switching.
- OEM Camera Extensions: Night, HDR and Auto, but only where the active camera firmware reports the extension as supported.
- RAW/DNG and Ultra HDR JPEG_R output, enabled only when the active camera reports the format as supported.
- Exposure compensation, Auto/Off/On flash, composition grid and Android Low Light Boost when supported.
- Video capture prefers UHD/4K and uses CameraX fallback to a supported lower quality when UHD is unavailable.
- Microphone permission is requested only when video recording starts. The user can record without audio if microphone permission is denied.

## Editor

- Quick looks: Natural, Cinema, Warm and true Black & White.
- Classic deterministic image processing: exposure, contrast, highlights, shadows, saturation, vibrance, temperature, sharpening and vignette.
- Rotate by 90 degrees, reset adjustments, open from Android's system document picker, and save to `Pictures/UltraPhoto`.
- Image editing preview/export is currently capped at a maximum 3000-pixel side to limit memory use on mobile devices. Camera originals remain saved separately.

## POCO X5 Pro camera notes

Xiaomi lists a 108 MP main camera, 8 MP ultra-wide camera and 2 MP macro camera, with rear video recording up to 4K/30 fps. This describes the phone hardware and stock-camera feature set; it does not guarantee that each physical module or proprietary high-resolution mode is exposed to third-party CameraX apps.

CameraX queries capabilities from the active camera/HAL. RAW/DNG, Ultra HDR, Night/HDR extensions, Low Light Boost, available zoom, video quality and stabilization depend on the phone's OS build and vendor camera implementation. CameraX cannot force the HAL to expose a proprietary 108 MP mode.

This version does **not** yet implement manual shutter-time/ISO controls, guaranteed direct switching among all three physical rear modules, custom multi-frame HDR stacking, or video stabilization. These require additional Camera2/vendor capability work and verification on the physical phone.

## Build

- JDK 17
- Android SDK Platform 36 and Build Tools 36.0.0
- Gradle 8.13
- Android Gradle Plugin 8.13.2
- Kotlin 2.2.21

Run `gradle assembleDebug`. Output: `app/build/outputs/apk/debug/app-debug.apk`.

GitHub Actions builds on pushes to `main` and stores a debug APK artifact for 14 days. The downloaded debug APK is suitable for testing; it is not a Play Store production-signed release.

## Permissions

The app requests Camera permission. Microphone permission is requested only when the user explicitly starts video recording. The editor uses Android's system document picker. The manifest does not declare `INTERNET` permission.
