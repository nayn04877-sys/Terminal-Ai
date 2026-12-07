# ForgeLab AI Terminal

ForgeLab AI Terminal is an Android development workspace that combines a real PTY-backed terminal, PRoot Linux userspace, Python tools, AI providers, file management, and SSH/VPS utilities.

## APK Download

The repository APK is available at [releases/ForgeLab_AI_Terminal.apk](./releases/ForgeLab_AI_Terminal.apk).

This repository copy is the verified debug build signed with the Android debug key. For a production installation, configure the release signing secrets and build the signed release variant.

| Project | Details |
| --- | --- |
| Team | ForgeLab Team |
| Developer | [@RED_M00N_LIG4T](https://t.me/RED_M00N_LIG4T) |
| Team channel | [https://t.me/ForgeLabTEAM](https://t.me/ForgeLabTEAM) |
| Application ID | `com.forgelab.aiterminal` |
| Version | `1.0.0` (version code `1`) |
| Minimum Android | Android 8.0 (API 26) |
| Target Android | Android 14 (API 34) |

## Project Overview

The project is an Android Studio/Gradle source application. The `app` module contains the Compose UI, Kotlin services and managers, Android manifest/resources, and native C++ PTY bridge. Linux and Python environments are installed as userspace filesystems on the device.

## Features

- **Linux terminal:** native PTY and terminal emulator with interactive IME and hardware keyboard input, terminal control keys, copy/paste, multiple sessions, and a foreground service for ongoing sessions.
- **Linux userspace:** Alpine and Ubuntu root filesystems run through PRoot without root access. Package databases stay distro-specific (`apk` for Alpine and `apt`/`dpkg` for Ubuntu).
- **Python workspace:** project editor, Python execution, virtual environments, `pip`, requirements files, and execution diagnostics.
- **AI tools:** configurable AI providers, encrypted credentials, model management, streaming responses, and reviewed AI-suggested terminal commands.
- **Files:** Linux workspace browsing and operations, import/export, and optional user-selected shared folders through Android's Storage Access Framework.
- **VPS Manager:** SSH profiles, encrypted credentials, connectivity checks, and remote system diagnostics.
- **Developer tools:** package manager, code editor, terminal settings, and diagnostics.

## Requirements

- Android Studio or GitHub Codespaces for IDE use.
- JDK 17.
- Android SDK Platform 34, Build Tools 34.0.0, NDK 26.3.11579264, and CMake 3.22.1.
- Network access to Google Maven, Maven Central, Termux package repositories, and selected Linux rootfs/package mirrors.
- Linux/PRoot runs on the device; a rooted device is not required.

The Android application packages native PRoot assets for `arm64-v8a`, `armeabi-v7a`, and `x86_64`. Device ABI support is determined by the Android build and device.

## Android Compatibility

The application supports Android 8.0+ (API 26). It targets API 34. The UI uses Compose and the terminal uses a native PTY bridge compiled with the Android NDK.

## Linux Environment

Choose Alpine or Ubuntu in **Packages** and install the matching root filesystem. Alpine uses the aarch64 `alpine-minirootfs-3.25.0-aarch64.tar.gz` image by default on 64-bit ARM. Ubuntu 24.04 uses the architecture-matched Ubuntu Base image. The Ubuntu ARM package mirror defaults to `http://ports.ubuntu.com/ubuntu-ports`; x86_64 uses the Ubuntu archive mirror.

Use the in-app base environment setup to install Python, pip, Git, Bash, and distro-specific development packages. Rootfs downloads are checked for download length and gzip format before extraction. No root access, Android storage bypass, or mixed Alpine/Ubuntu package databases are used.

## Python Environment

Python projects are stored in the Linux workspace under `/workspace/python_projects/`. Use the Packages screen to install Python and pip into the selected Linux distribution, then use the Python screen to create projects and virtual environments. Python tools are available only after a compatible rootfs and packages have been installed.

## Installation

Install a debug APK from a trusted build artifact, or build the project from source:

```bash
git clone https://github.com/nayn04877-sys/Terminal-Ai.git
cd Terminal-Ai
./gradlew assembleDebug
```

The debug APK is written to `app/build/outputs/apk/debug/`. It uses the `.debug` application ID suffix and is intended for testing.

## Build Instructions

The Gradle wrapper pins Gradle 8.9. Required Android SDK packages can be installed with `sdkmanager`:

```bash
sdkmanager "platform-tools" "platforms;android-34" \
  "build-tools;34.0.0" "ndk;26.3.11579264" "cmake;3.22.1"
bash scripts/fetch-native-assets.sh
./gradlew testDebugUnitTest
./gradlew assembleDebug
```

To build a signed release, configure the four signing variables listed below and run:

```bash
./gradlew assembleRelease exportReleaseApk
```

The exported artifact is `app/build/outputs/apk/release/ForgeLab_AI_Terminal.apk`. A release build without a configured signing key is not a distributable signed APK.

GitHub Codespaces setup is defined by `.devcontainer/devcontainer.json` and `.devcontainer/setup-android.sh`. The setup script installs compatible SDK packages, accepts SDK licenses, and stages verified PRoot runtime assets.

## GitHub Actions

`.github/workflows/android-build.yml` runs on pushes, pull requests, and manual dispatch. It restores the Gradle cache, stages checksum-verified PRoot packages, runs JVM unit tests, builds the debug APK, and uploads APK and test-report artifacts.

To enable signed release builds, add these Actions repository secrets:

- `SIGNING_KEYSTORE_BASE64`
- `SIGNING_STORE_PASSWORD`
- `SIGNING_KEY_ALIAS`
- `SIGNING_KEY_PASSWORD`

The workflow skips the release build unless all four secrets are present. Signing material is written only to the runner's temporary directory and is not included in the repository or artifacts.

## Permissions

- `INTERNET` is required for AI providers, SSH/VPS connectivity, rootfs downloads, and package repositories. `ACCESS_NETWORK_STATE` supports network diagnostics.
- `FOREGROUND_SERVICE` and Android 14's `FOREGROUND_SERVICE_SPECIAL_USE` support ongoing interactive terminal sessions.
- `POST_NOTIFICATIONS` is optional and requested only after the user chooses **Enable Notifications** in Settings. Denying it does not disable terminal use. Android App Settings provides a route to re-enable it.
- Shared files are accessed only through system document pickers and optional persistable SAF folder grants. ForgeLab does not request broad or all-files storage access.

## Configuration

Terminal shell, working directory, Linux distribution, package mirror, theme, and AI provider settings are managed in the application. AI credentials are stored using Android Keystore-backed encryption. For CI release signing, use the Actions secrets above; do not put signing files, passwords, API keys, or credentials in source control.

## Known Limitations

- PRoot is a userspace compatibility layer; it does not provide root privileges, kernel namespaces, or unrestricted access to Android files.
- The default Linux root filesystem and Python environment are downloaded/installed on the device and require network access and available device storage.
- SSH/remote diagnostics depend on reachable hosts and valid credentials. Raw ICMP and some privileged network operations are restricted by Android.
- The repository build validates compilation and JVM unit tests; interactive soft-keyboard behavior still requires device-level testing on Android keyboards and devices.
- A production release requires a developer-controlled signing key. Debug signing is not a substitute for release signing.

## Developer Contact

Developer: [@RED_M00N_LIG4T](https://t.me/RED_M00N_LIG4T)

## ForgeLab Team Channel

[https://t.me/ForgeLabTEAM](https://t.me/ForgeLabTEAM)
