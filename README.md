# RustPlayer for Android

This repository builds a release APK using GitHub Actions. The APK is not included in this source archive because it must be compiled with the Android SDK/NDK.

## Build the APK in the cloud

1. Create a repository on GitHub.
2. Extract this ZIP and upload the **contents** of the extracted folder to the repository's `main` branch. Keep the hidden `.github` folder and its `workflows/apk.yml` file; do not upload the ZIP as a single file.
3. Open the repository on GitHub and select **Actions**.
4. Choose **Build RustPlayer APK**.
5. Select **Run workflow** and confirm.
6. Open the completed workflow run. Under **Artifacts**, download `RustPlayer-apk`.
7. Extract the downloaded artifact ZIP. It contains `app-release.apk`.

A push to `main` or `master` also starts a build automatically.

## Install on Android

1. Copy `app-release.apk` to the Android phone.
2. Open the APK and approve installation when Android asks.
3. Open RustPlayer and grant audio access when prompted.

The release build is signed with the debug signing key so it can be installed for testing. It is not a Play Store production signing setup. Each cloud build uses a new debug key; uninstall the previous test build before installing a newly built APK if Android reports a signature conflict.

## Build contents

- Kotlin Android UI and playback service.
- Rust native library for queue navigation logic.
- Android MediaPlayer and MediaSession integration.
- GitHub Actions workflow installs Java, Android SDK/NDK, Rust targets, and Gradle before building.

## Important limitations

The project has not been built or tested on a physical Android device from this archive. A successful GitHub Actions build confirms compilation and APK packaging, but device playback and compatibility still need to be tested on the target phone.

## Reliability update in this archive

- Media-session PLAY now resumes playback instead of toggling it.
- Player preparation is asynchronous, reducing the chance that slow file loading blocks the playback service.
- Stale preparation callbacks and player errors are handled without replacing a newer player instance.

These changes have not yet been verified by an Android build or on a physical device. Run the included GitHub Actions workflow before installing the APK.
