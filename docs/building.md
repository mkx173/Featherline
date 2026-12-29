# Building

How to build Featherline from source. The app lives in the `:app` Gradle module under the root project `Featherline`, with the pure-Kotlin core it shares with the later iOS app in `:shared` (see [architecture.md](architecture.md#the-shared-module)).

## Prerequisites

- JDK 17. The build compiles for it ([`JavaVersion.VERSION_17`](https://github.com/mkx173/Featherline/blob/main/app/build.gradle.kts#L141-L144) and [`JvmTarget.JVM_17`](https://github.com/mkx173/Featherline/blob/main/app/build.gradle.kts#L229-L233)) but sets no `jvmToolchain`, so Gradle compiles with the JDK it runs on; a newer JDK works. ([`settings.gradle.kts`](https://github.com/mkx173/Featherline/blob/main/settings.gradle.kts) applies the `foojay-resolver-convention` plugin, which only provisions a JDK for a toolchain request.)
- A recent Android Studio (Panda 4 or newer). The Gradle wrapper pins everything else — the IDE just needs to recognize AGP 9.2.1.
- Xcode, with an iOS simulator runtime, to build or test `:shared`'s iOS targets. Nothing in `:app` needs it: an Android-only build never compiles them. It has to be at `/Applications/Xcode.app`: the CryptoKit library `:shared` uses on iOS links Swift's own libraries from there. Kotlin 2.4.21 is tested against Xcode up to 26.4 ([compatibility guide](https://kotlinlang.org/docs/multiplatform-compatibility-guide.html#version-compatibility)); newer Xcode releases usually work but are unverified.
- Android SDK with `compileSdk` 37.2 (`release(37) { minorApiLevel = 2 }`; Compose UI 1.13 needs 37.1 or later) and `targetSdk = 37` available (`minSdk = 26`). Read from [`app/build.gradle.kts`](https://github.com/mkx173/Featherline/blob/main/app/build.gradle.kts#L43-L70).
- Exact library and plugin versions live in [`gradle/libs.versions.toml`](https://github.com/mkx173/Featherline/blob/main/gradle/libs.versions.toml). Use this as the source of truth — never hand-edit version strings in `build.gradle.kts`.

## Development environment with devenv

With Nix and devenv installed, run:

```bash
devenv shell
./gradlew testPlayDebugUnitTest
./gradlew assemblePlayDebug
```

`devenv.nix` supplies JDK 17, Android SDK 37.2, build tools 36.0.0, Git and
the Android emulator with an API 36 system image for the host architecture.
`devenv.lock` pins the Nix inputs. Android Studio and the NDK are
not installed by this shell. The Gradle wrapper remains the source of truth
for the Gradle version; its dependency cache stays in `.devenv/gradle`.
Android SDK licenses are accepted by devenv when the environment is built.

You can also run `devenv shell test-unit` or `devenv shell build-debug` without
entering an interactive shell. To inspect dependencies and configuration,
use `devenv search android` or connect an MCP client to `devenv mcp`.

Android development tasks are also available:

```bash
devenv tasks run android:debug-build    # Produce the debug APK
devenv tasks run android:debug-install  # Build, then install with adb
devenv tasks run android:debug-run      # Build, start the emulator, install and launch
devenv tasks run android:e2e            # Start the emulator and run E2E tests
```

The APK is written to `app/build/outputs/apk/play/debug/`. Set `ANDROID_SERIAL`
for `android:debug-install` when multiple devices are connected. `android:debug-run`
creates a project-local API 36 emulator with 8 GiB of internal storage, 3 GiB of
RAM and SwiftShader rendering on first use and reuses it on later runs. These settings
are declared in `avdConfig` in `devenv.nix`. It uses port 5554 by default; set
`ANDROID_EMULATOR_PORT` to another even port if needed.
Emulator logs are saved to `.devenv/emulator.log`.

`android:e2e` reuses `android:debug-run` and runs only the instrumented tests in
`com.mkx.hrttracker.e2e`. Set `ANDROID_EMULATOR_PORT` to select a different project
emulator. The suite resets the Debug app's database and configures its settings.
It temporarily changes emulator time, timezone and time-format settings, then
restores those device settings afterwards.
See [testing.md](testing.md#end-to-end-tests) for coverage and reports.

## Quick start

```bash
./gradlew assemblePlayDebug
```

This produces a signed APK at `app/build/outputs/apk/play/debug/`. The debug build type installs as `com.mkx.hrttracker.debug`, is labeled `Featherline Debug`, and uses AGP's debug signing config, so it can live alongside the release app without touching release app data or requiring release signing keys.

## Flavors and build types

Flavor dimension `distribution` ([`app/build.gradle.kts:48`](https://github.com/mkx173/Featherline/blob/main/app/build.gradle.kts#L48)):

- `play` — App Bundle target. No ABI filter; all ABIs bundled. Used for Play Store submission.
- `arm64` — APK target. ABI filter `arm64-v8a` only. Used for the GitHub Releases sideload APK.
- `x64` — APK target. ABI filter `x86_64` only. Used for local emulator or x86_64-device sideload builds.

Only `play` carries what needs Google Play services: the blood test report scan (ML Kit and Gemini Nano, in `app/src/play/`) and the passkey bridge for Android 9–13 (`credentials-play-services-auth`).

The new backup (recovery key, passkeys, security keys, automatic backup) is off by default; add `-PnewBackup=true` to any Gradle command to build or test with it.

Build types ([`app/build.gradle.kts:108-139`](https://github.com/mkx173/Featherline/blob/main/app/build.gradle.kts#L108-L139)):

- `debug` — `applicationIdSuffix = ".debug"`, `versionNameSuffix = "-<short-sha>"`; uses AGP's debug signing config and the debug-only app name `Featherline Debug`.
- `release` — `isMinifyEnabled = true`, `isShrinkResources = true`, ProGuard rules applied.
- `benchmark` — release-equivalent (`initWith(release)`) but debug-signed, profileable, and `applicationIdSuffix = ".benchmark"`; the target the `:benchmark` macrobenchmark module (cold-start timing) runs against, installable alongside a production build without release keys.

Useful Gradle tasks:

- `./gradlew assemblePlayDebug` — debug APK for daily development.
- `./gradlew assembleArm64Release` — release APK for sideload (this is what CI builds).
- `./gradlew assembleX64Debug` — x86_64 debug APK for local emulator/device testing.
- `./gradlew assembleX64Release` — x86_64 release APK for sideload testing on x86_64 targets.
- `./gradlew bundlePlayRelease` — Play Store App Bundle (maintainer builds locally for submission).
- `./gradlew installPlayDebug` — install debug APK on a connected device.
- `./gradlew :shared:testAndroidHostTest :shared:iosSimulatorArm64Test` — the shared module's tests on the host JVM and the iOS simulator (what the `Shared KMP Tests` workflow runs).

Manual backup export/restore uses a stable backup app identity (`com.mkx.hrttracker`), not the installed package ID. Backups therefore remain portable between release and debug builds even though their app sandboxes are separate.

The output filename is set in the [`androidComponents`](https://github.com/mkx173/Featherline/blob/main/app/build.gradle.kts#L205-L227) block: `featherline-<abi>-<versionName>-<versionCode>.apk` (the root project is named `Featherline` in [`settings.gradle.kts:25`](https://github.com/mkx173/Featherline/blob/main/settings.gradle.kts#L25)). `<abi>` is `arm64-v8a` for the `arm64` flavor, `x86_64` for the `x64` flavor, and `all-abis` for `play`.

## Signing setup

The `release` build type assigns the `release` signing config explicitly. Contributors only need release signing material when building release variants; debug variants use AGP's debug signing config.

Maintainers populate signing one of two ways:

1. Create `keystore.properties` at the repo root (gitignored) with `storeFile`, `storePassword`, `keyAlias`, `keyPassword`.
2. Set the environment variables `RELEASE_KEYSTORE_PATH`, `RELEASE_KEYSTORE_PASSWORD`, `RELEASE_KEY_ALIAS`, `RELEASE_KEY_PASSWORD` (CI uses this path — see [release-process.md](release-process.md)).

The [`signingValue(...)` helper](https://github.com/mkx173/Featherline/blob/main/app/build.gradle.kts#L31-L34) checks `keystore.properties` first, falls back to env. If neither source supplies a `storeFile` path, the `release` signing config is *constructed* empty, but release variants still fail at packaging with the missing-`storeFile` error. The one unsigned release path is the `-Pfdroid` Gradle property, which skips the release signing config (F-Droid builds with it).

## See also

- [release-process.md](release-process.md) — versionCode derivation, the CI workflow, Play Store submission flow.
- [testing.md](testing.md) — how to run the test suites.
