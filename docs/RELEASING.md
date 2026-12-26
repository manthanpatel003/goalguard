# Releasing

A release is one APK and one zip of the laptop program, built by `.github/workflows/release.yml` when a version tag is
pushed.

## Once: a signing key

Android only updates an app with an APK signed by the same key. Make one key, keep it safe, and never commit it.

    keytool -genkeypair -v -keystore goalguard.jks -alias goalguard -keyalg RSA -keysize 4096 -validity 10000

Add four secrets to the repository (Settings, Secrets and variables, Actions):

| Secret | Value |
|---|---|
| `GOALGUARD_KEYSTORE_BASE64` | The key file as base64: `base64 -w0 goalguard.jks` |
| `GOALGUARD_KEYSTORE_PASSWORD` | The keystore password |
| `GOALGUARD_KEY_ALIAS` | `goalguard` |
| `GOALGUARD_KEY_PASSWORD` | The key password |

Without the secrets the workflow still publishes an APK, with a warning. It is then signed with a key made for that one
build, so it installs on a phone without GoalGuard but cannot update an earlier install.

If you lose the key, users must remove GoalGuard and install it again. Their limits and reminder are then reset.

## Each release

1. Set `versionCode` (one higher) and `versionName` in `app/build.gradle.kts`, and `VERSION` in
   `laptop/control/goalguard_control.py`.
2. Add the version's section at the top of `CHANGELOG.md`. It becomes the release notes.
3. Check locally:

       ./gradlew :app:testDebugUnitTest :app:assembleRelease
       python -m unittest discover -s laptop/control/tests

4. Commit, then tag and push:

       git tag v0.5.0
       git push origin v0.5.0

The workflow refuses a tag that does not match `versionName`.

## What gets published

| File | What |
|---|---|
| `GoalGuard-<version>.apk` | The app |
| `GoalGuard-Control-<version>.zip` | The laptop program, with the APK beside it so its page can install it |
| `SHA256SUMS.txt` | Checksums of both |

## Installing a release

The APK is marked `testOnly`, which keeps a recovery command working (see [SECURITY.md](../SECURITY.md)). Android will
not install such an APK by tapping it. Install it from a computer:

    adb install -r -t GoalGuard-0.5.0.apk

or start GoalGuard Control from the zip and follow its steps.

## Building a signed release on your own computer

    GOALGUARD_KEYSTORE=/path/to/goalguard.jks GOALGUARD_KEYSTORE_PASSWORD=... \
    GOALGUARD_KEY_ALIAS=goalguard GOALGUARD_KEY_PASSWORD=... ./gradlew :app:assembleRelease

The APK is written to `app/build/outputs/apk/release/app-release.apk`.
