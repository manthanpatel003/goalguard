# Security

## Reporting a vulnerability

Please do not open a public issue. Use **Report a vulnerability** on the repository's
[Security tab](https://github.com/manthanpatel003/goalguard/security/advisories/new), which opens a private report to
the maintainers. Say what you found, how to reproduce it and which version you used. You will get an answer as soon as
a maintainer has read it. Only the newest release is supported.

A way to get around your own limit on your own phone is not a vulnerability: the known ones are listed in
[docs/PROTECTION.md](docs/PROTECTION.md). A way for **another app, website or person** to read GoalGuard's data, give
it orders, or use it against its owner is, and is what this page is for.

## What GoalGuard is, and is not, protecting

GoalGuard protects its owner from their own impulses. It is not a defence against another person: anyone who holds the
unlocked phone and a computer can remove it, and that is on purpose.

## What the app can do on the phone

| Access | Used for | Not used for |
|---|---|---|
| Usage access | Seeing when Instagram is open | Any other app's use is not stored |
| Appear on top | Opening the reminder when time is up | |
| Device admin, lock screen only | Locking the screen, and greying out Force stop and Uninstall | No wipe, no password rules |
| `WRITE_SECURE_SETTINGS`, granted only from the owner's computer | One setting: Private DNS, for website blocking | Nothing else is written |
| Accessibility (optional mode) | Knowing Instagram or a blocked address is on screen in Chrome or Brave | It reads the address bar only, and keeps no log |
| Device Owner (optional mode) | Suspending Instagram, a blocklist for Chrome and Brave, fixing the date | See the limits in [docs/PROTECTION.md](docs/PROTECTION.md) |

The app has **no internet permission**, and every build is checked for that before it is published. It cannot send
anything anywhere. With website blocking on, the phone's DNS lookups go to the blocking service (Cloudflare for
Families by default), which therefore sees the names of websites.

Android's backup is switched off for GoalGuard, so the reminder and the day's times are not copied to a cloud account
or to another phone.

## Commands from the laptop

`LaptopReceiver` is exported so that `adb` can reach it, and guarded by `android.permission.DUMP`. The adb shell holds
that permission; apps installed from a store cannot. Every command checks its values on the phone, whatever the laptop
sent. USB debugging itself is Android's own trust boundary: only computers the owner approved on the phone can use it.

## GoalGuard Control on the computer

- Listens on `127.0.0.1` only. It is not reachable from the network.
- Every request to `/api/` must carry a secret made when the program starts, and the `Host` header must be this
  computer. Another website open in the same browser can do neither, which stops cross-site requests and DNS rebinding.
- Changes must be `POST` with a JSON body of limited size. The page allows scripts and styles from itself only.
- Values are passed to `adb` as separate arguments, never through a shell. The reminder travels as base64.
- It talks to the phone and to nothing else. It downloads nothing and has no update check.
- It stores nothing. The optional `settings.json` holds only where `adb` is.

## Checking a download

Each release carries `SHA256SUMS.txt` with the checksum of the APK and of the zip. Compare before you install:

    sha256sum -c SHA256SUMS.txt

Until the project has a permanent signing key, each release's APK is signed with a key made for that one build. The
release notes say so. Such an APK cannot update an earlier install; see [docs/RELEASING.md](docs/RELEASING.md).

## Why the app is marked testOnly

`android:testOnly="true"` keeps one recovery command working: Android lets a computer remove a Device Owner only if the
app is test-only. The cost is that the APK must be installed with `adb install -t`. Please do not remove the flag
without a tested replacement for that recovery path.
