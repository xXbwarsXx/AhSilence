# AhSilence

AhSilence is an experimental Android application for narrow-band, low-frequency acoustic noise control. It analyses the microphone input for a persistent tone and uses a native Oboe audio callback with an adaptive two-coefficient controller to generate an anti-noise signal.

> IMPORTANT: This is an experimental proof of concept, not a replacement for commercial ANC earbuds. The current build tracks one dominant tone and uses a placeholder secondary-path delay estimate; it does not yet measure the actual speaker-to-microphone path. Results therefore depend heavily on the phone, USB-C audio adapter, microphone location, fit and latency. It may provide little or no reduction, and can make a tone louder if the acoustic path is unsuitable. Stop immediately if you hear whistling, unexpected loudness or feedback. Do not use it as hearing protection.

## What you need

- An Android device with microphone permission.
- Wired earphones or headphones connected through the device's supported audio output.
- For best chances, an audio adapter/headset whose microphone is also exposed to Android. The microphone needs to be acoustically close to the ear; a remote inline or phone microphone cannot reliably cancel sound at the eardrum.
- On phones without a 3.5 mm socket (including the Galaxy S25), a compatible USB-C audio adapter is required.

No custom circuit or Raspberry Pi build is needed for the Android app.

## Download an APK (no Android Studio required)

Every push to master or main, and every manual workflow run, builds an installable debug APK with GitHub Actions. The default branch in this fork is master, and it is included in the CI triggers.

1. Open the repository's Actions tab.
2. Select Android CI and open the latest successful run.
3. In Artifacts, download AhSilence-debug-apk.
4. Extract the ZIP and install app-debug.apk on the phone. Android may ask you to allow installation from the app used to open the APK.

The APK is debug-signed, so it is suitable for testing and sideloading. It is not a Play Store release.

## Build locally

Requirements: Android Studio, JDK 21, Android SDK 36, NDK 27.1.12297006 and CMake 3.22.1.

~~~bash
./gradlew clean test lint assembleDebug
~~~

APK output: app/build/outputs/apk/debug/app-debug.apk.

## Architecture

- Kotlin + Jetpack Compose dashboard.
- AudioRecord performs a short ambient scan after microphone permission is granted.
- A native C++ engine uses Oboe shared low-latency input/output streams.
- A narrow-band FxNLMS controller adapts to one detected tonal component.
- A foreground service keeps the microphone/audio pipeline alive while the screen is off.

## Known limitations

- Single-tone / narrow-band control only; broadband noise and speech are not cancelled.
- The secondary-path model currently uses a fixed placeholder delay (200 samples at 48 kHz), not a measured calibration.
- The microphone may be routed to the phone rather than the headset, depending on the USB-C adapter and Android device.
- Bluetooth is not recommended because its buffering latency is generally too variable for this experimental controller.

## License

Apache License 2.0. See LICENSE.
