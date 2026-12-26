# Security

## Reporting a vulnerability

Please do not open a public issue. Use **Report a vulnerability** on the repository's Security tab, which opens a
private report to the maintainers. Say what you found, how to reproduce it and which version you used. You will get an
answer as soon as a maintainer has read it. Only the newest release is supported.

## What GoalGuard is, and is not, protecting

GoalGuard protects its owner from their own impulses. It is not a defence against another person: anyone who holds the
unlocked phone and a computer can remove it, and that is on purpose.

## What the app can do on the phone

| Access | Used for | Not used for |
|---|---|---|
| Usage access | Seeing when Instagram is open | Any other app's use is not stored |
| Appear on top | Opening the reminder when time is up | |
| Device admin, lock screen only | Locking the screen, and greying out Force stop and Uninstall | No wipe, no password rules |
| `WRITE_SECURE_SETTINGS`, granted only from the owner's computer | One setting: Private DNS, for the website filter | Nothing else is written |
| Accessibility (optional mode) | Knowing Instagram or a blocked address is on screen in Chrome or Brave | It reads the address bar only, and keeps no log |
| Device Owner (optional mode) | Suspending Instagram, a browser blocklist | See the limits in `docs/LAPTOP_CONTROL.md` |

The app has **no internet permission**. It cannot send anything anywhere. With the website filter on, the phone's DNS
lookups go to the filter service (Cloudflare for Families by default), which therefore sees the names of websites.

## Commands from the laptop

`LaptopReceiver` is exported so that `adb` can reach it, and guarded by `android.permission.DUMP`. The adb shell holds
that permission; apps installed from a store cannot. Every command checks its values on the phone, whatever the laptop
sent. USB debugging itself is Android's own trust boundary: only computers the owner approved on the phone can use it.

## GoalGuard Control on the computer

- Listens on `127.0.0.1` only. It is not reachable from the network.
- Every request to `/api/` must carry a secret made when the program starts, and the `Host` header must be this
  computer. Another website open in the same browser can do neither, which stops cross-site requests and DNS rebinding.
- Changes must be `POST` with a JSON body. The page allows scripts and styles from itself only.
- Values are passed to `adb` as separate arguments, never through a shell. The reminder travels as base64.
- It stores nothing. The optional `settings.json` holds only where `adb` is.

## Why the app is marked testOnly

`android:testOnly="true"` keeps one recovery command working: Android lets a computer remove a Device Owner only if the
app is test-only. The cost is that the APK must be installed with `adb install -t`. Please do not remove the flag
without a tested replacement for that recovery path.
