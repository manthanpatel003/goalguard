# Releasing

A release is one APK and one zip of GoalGuard Control, built by `.github/workflows/release.yml` when a version tag is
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

Without the secrets the workflow still publishes an APK, with a warning, and the release notes say so. It is then
signed with a key made for that one build, so it installs on a phone without GoalGuard but cannot update an earlier
install: the owner removes GoalGuard first (GoalGuard Control has a button for it) and installs the new one.

If you lose the key, users must remove GoalGuard and install it again. Their limits and reminder are then reset.

## Each release

1. Set `versionCode` (one higher) and `versionName` in `app/build.gradle.kts`, and `VERSION` in
   `laptop/control/goalguard_control.py`. Set the same version in the sample answer the phone and the laptop are
   both tested against: `laptop/control/tests/phone_status.json`, `STATUS` in `laptop/control/tests/test_control.py`
   and `LaptopLinkTest.kt`. The tests fail while these disagree.
2. Add the version's section at the top of `CHANGELOG.md`, with a heading of exactly `## <version>`. It becomes the
   release notes.
3. Check locally:

       ./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleRelease
       python -m unittest discover -s laptop/control/tests

4. Commit, wait for the Build workflow to pass on `main`, then tag and push:

       git tag v0.5.2
       git push origin v0.5.2

The workflow refuses a tag that does not match `versionName`, GoalGuard Control's `VERSION` or a section of the
changelog. It runs the tests again, and refuses an APK that asks for the `INTERNET` permission.

## What gets published

| File | What |
|---|---|
| `GoalGuard-<version>.apk` | The app |
| `GoalGuard-Control-<version>.zip` | A `GoalGuard-Control` folder: GoalGuard Control with its start files for Windows, Mac and Linux, the terminal script `goalguard.ps1` with `GoalGuard limits.cmd`, the licence, and the APK inside `control` so the page can install it |
| `SHA256SUMS.txt` | Checksums of both |

Google's platform-tools are not in the zip. Their licence does not allow passing them on, so the owner downloads them
from Google.

## Installing a release

The APK is marked `testOnly`, which keeps a recovery command working (see [SECURITY.md](../SECURITY.md)). Android will
not install such an APK by tapping it. Install it from a computer:

    adb install -r -t GoalGuard-0.5.2.apk

or start GoalGuard Control from the zip and follow its steps.

## Building a signed release on your own computer

    GOALGUARD_KEYSTORE=/path/to/goalguard.jks GOALGUARD_KEYSTORE_PASSWORD=... \
    GOALGUARD_KEY_ALIAS=goalguard GOALGUARD_KEY_PASSWORD=... ./gradlew :app:assembleRelease

The APK is written to `app/build/outputs/apk/release/app-release.apk`. The release build is shrunk with R8; names are
kept readable (`-dontobfuscate`), so a crash report still points at real code.

## The project page

`docs/index.html` is served by GitHub Pages from the `docs` folder of `main`. It changes as soon as a change to that
folder is merged; no release is needed.
