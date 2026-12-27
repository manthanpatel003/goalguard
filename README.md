# GoalGuard

[![Build](https://github.com/manthanpatel003/goalguard/actions/workflows/build.yml/badge.svg)](https://github.com/manthanpatel003/goalguard/actions/workflows/build.yml)
[![Latest release](https://img.shields.io/github/v/release/manthanpatel003/goalguard?label=release)](https://github.com/manthanpatel003/goalguard/releases/latest)
[![Licence: MIT](https://img.shields.io/badge/licence-MIT-blue.svg)](LICENSE)

**Five minutes of Instagram. Then your own words.**

GoalGuard is an Android app that holds the Instagram app to the limit you set, blocks adult websites, and stops you
with a reminder you wrote yourself. The app has no switch for the limits: changing them takes your laptop and a cable.

No account. No server. The app cannot use the internet at all.

**[Project page](https://manthanpatel003.github.io/goalguard/)** ·
**[Download](https://github.com/manthanpatel003/goalguard/releases/latest)** ·
**[Questions](https://manthanpatel003.github.io/goalguard/#questions)**

<p align="center">
  <img src="docs/screenshots/home.png" width="23%" alt="Home: time left in this session, shown as five bars">
  <img src="docs/screenshots/limits.png" width="23%" alt="Limits: one hour a day, five minutes at a time, then a break">
  <img src="docs/screenshots/websites.png" width="23%" alt="Websites: adult websites are blocked">
  <img src="docs/screenshots/warning.png" width="23%" alt="The warning screen with the owner's own reminder">
</p>

## Is it for you?

| It is | It is not |
|---|---|
| For Android 10 and newer | For iPhone |
| A timer for the Instagram app, with a break after every session | A limit for other apps, or for Instagram in a browser |
| A block on adult websites in nearly every browser and app | A block you cannot get around: a VPN goes past it |
| Something you put on your own phone | A way to watch or limit someone else |
| Set up once with a computer and a USB cable | Installed from an app store or by tapping a file |

## What it does

- **A daily limit and a session limit.** By default one hour of Instagram a day, five minutes at a time, with a
  ten-minute break after each session. A new day starts at 3 AM, so staying up past midnight does not buy a fresh hour.
- **A stop you feel.** When time is up the screen locks, and behind the lock waits your own reminder with a harsh
  picture. One button: put the phone down.
- **Adult websites blocked**, in nearly every browser and app, using Android's own Private DNS setting.
- **No switch for the limits in the app.** They are changed from a page on your laptop, with the phone on a cable.
  That distance is the feature.
- **Two home-screen widgets**: today, and the last 7 days.
- **Easy on the battery.** It never keeps the phone awake, and while the phone sleeps it does nothing but start the
  new day at 3 AM. With the screen on it looks at Android's own usage record a few times a minute, and every few
  seconds while Instagram is open, during a break and after the daily limit.

## The laptop page

GoalGuard Control runs on your own computer and talks to the phone through the cable. It shows the phone live, and it
is where the limits are changed and website blocking is switched on and off. The reminder can be rewritten there or in
the app. It can also update the app and take it off the phone again.

<p align="center">
  <img src="docs/screenshots/control.png" width="92%" alt="GoalGuard Control: live time left, today, the last 7 days, and the limits as a sentence with editable numbers">
</p>

If the phone is not connected yet, the page walks you through it. The phone shows its own side of the steps.

<p align="center">
  <img src="docs/screenshots/control-connect.png" width="56%" alt="GoalGuard Control: the four steps of connecting a phone">
  <img src="docs/screenshots/laptop.png" width="24%" alt="The phone's side of connecting, under Settings, Laptop control">
</p>

## Get started

You need an Android phone (Android 10 or newer), a computer with [Python](https://www.python.org/downloads/) 3.9 or
newer, and a USB cable that carries data. It takes about ten minutes.

1. Download **GoalGuard-Control** from the [Releases page](https://github.com/manthanpatel003/goalguard/releases/latest)
   and unzip it.
2. Download Google's [Android platform-tools](https://developer.android.com/tools/releases/platform-tools), unzip them,
   and put the `platform-tools` folder inside the `control` folder.
3. Start GoalGuard Control. On Windows, double-click `GoalGuard Control.cmd`. On a Mac or Linux, run
   `./goalguard-control.sh` in a terminal. It opens a page in your browser.
4. Follow the steps on the page. You will switch on **USB debugging** on the phone (About phone, Software information,
   tap Build number seven times, then Developer options, USB debugging), allow this computer, and the page installs
   the app.
5. Open GoalGuard on the phone and go through its three short setup screens. On the last one, do the first four steps
   and leave **Website blocking** and **Can't be stopped** to the laptop.
6. In GoalGuard Control, under Websites, choose **Turn blocking on**. That is [Instant lock](docs/PROTECTION.md), and
   the phone now says **You're protected**.

Switch USB debugging off again afterwards. The limits keep working without it, and it shuts the door they are changed
through.

To look around without a phone, start it with `--demo`.

The app is installed from a computer, not by tapping its file (the APK). That is deliberate: it keeps a recovery command working,
so a computer can always take GoalGuard off again. [SECURITY.md](SECURITY.md) explains it.

### Checking the download

Every release lists the SHA-256 checksum of its files in `SHA256SUMS.txt`.

    sha256sum -c --ignore-missing SHA256SUMS.txt       # Linux
    shasum -a 256 GoalGuard-Control-0.5.1.zip          # Mac, then compare by eye
    Get-FileHash GoalGuard-Control-0.5.1.zip           # Windows PowerShell, then compare by eye

### Updating

Download the new GoalGuard-Control, start it and connect the phone. Under Protection the page offers **Update the app
on the phone** when the phone's app is older.

Releases are signed with a one-time key until the project has a permanent one, and Android refuses to install such a
build over an older one. The page says so when it happens. Choose **Remove GoalGuard from this phone**, then install:
the limits and the reminder are set again in a minute.

### Removing

In GoalGuard Control, at the bottom, choose **Remove GoalGuard from this phone**. It turns website blocking off, takes
back GoalGuard's permission to lock the screen and uninstalls the app. Nothing of GoalGuard stays on the phone.

The same by hand:

    adb shell am broadcast -f 32 -n com.goalguard.app/.LaptopReceiver -a com.goalguard.app.FILTER_OFF
    adb shell dpm remove-active-admin com.goalguard.app/.AdminReceiver
    adb uninstall com.goalguard.app

If the app was uninstalled while website blocking was still on, some websites stay blocked. Set Private DNS back to
Automatic in the phone's Settings (search for "Private DNS").

Under Full lock, leave it first: in the unzipped folder, in Windows PowerShell, run `& ".\GoalGuard limits.cmd" release`.
See [docs/PROTECTION.md](docs/PROTECTION.md).

## If something does not work

| What you see | What to do |
|---|---|
| The start file closes at once, or says Python is missing | Install [Python](https://www.python.org/downloads/) 3.9 or newer. On Windows tick "Add python.exe to PATH" in its installer. |
| "Phone tools on this laptop" stays open | The `platform-tools` folder is not inside `control`. Or start with `--adb` and the path to `adb`. |
| No phone is found | Use a cable that carries data, not a charging-only one. Unlock the phone. On the phone, set the USB mode to File transfer. |
| "Allow this laptop" stays open | Unlock the phone and tap **Allow** on the question it shows. If there is no question, unplug, switch USB debugging off and on, and plug in again. |
| Linux says there is no permission for the phone | Your user may not use USB devices yet. Install your system's `android-udev-rules` package or add yourself to the `plugdev` group, then plug in again. |
| "Turn blocking on" is refused | Some phones need one more switch in Developer options: **Disable permission monitoring** (Xiaomi and others call it "USB debugging (Security settings)"). Then try again. |
| The update is refused | The new build has a different key. Choose **Remove GoalGuard from this phone**, then install. |
| The screen locks, and Android wants the PIN or pattern, not the fingerprint | That is Android's rule after an app locks the screen. It asks once. |
| Websites stopped loading on one Wi-Fi | That network does not work with Private DNS. GoalGuard pauses blocking there after about 20 seconds, tries once more a minute later, and then leaves that network alone for a while. The app says "paused". |
| A banking app refuses to open | Some refuse while USB debugging is on. Switch it off when you are done; GoalGuard does not need it day to day. |
| The limit stopped by itself | The phone closed GoalGuard to save battery. Open GoalGuard, go to Settings, Protection, and turn on **Keep running**. |

## More screens

<p align="center">
  <img src="docs/screenshots/home-break.png" width="23%" alt="Home during a break, with a countdown">
  <img src="docs/screenshots/home-dark.png" width="23%" alt="Home in the dark theme">
  <img src="docs/screenshots/settings.png" width="23%" alt="Settings, grouped by purpose">
  <img src="docs/screenshots/protection.png" width="23%" alt="Protection, starting with how strong the lock is">
</p>
<p align="center">
  <img src="docs/screenshots/warning-break.png" width="23%" alt="The warning screen at the start of a break">
  <img src="docs/screenshots/widgets.png" width="30%" alt="The today widget and the weekly widget">
  <img src="docs/screenshots/control-dark.png" width="40%" alt="GoalGuard Control in the dark theme">
</p>
<p align="center">
  <img src="docs/screenshots/home-tablet.png" width="72%" alt="Home on a wide screen, with the week beside it">
</p>

## How strong the lock is

| | Reminder only | Instant lock | Full lock |
|---|---|---|---|
| When your time is up | The reminder covers Instagram | The screen locks | Instagram cannot open at all |
| Adult websites | Not blocked | Blocked in nearly every browser and app | A short built-in list, in Chrome and Brave |
| Stopping GoalGuard on the phone | One tap | Force stop and Uninstall are greyed out | Not from Android's Settings |
| Set up from | The phone | The laptop, one click | The laptop, on a phone with no accounts |

Instant lock is the one to use. Full lock makes GoalGuard the phone's Device Owner and has only been tested on a
virtual phone. [docs/PROTECTION.md](docs/PROTECTION.md) has everything about the three: what each one cannot stop, and
how to leave it.

## Private by design

- The app has no internet permission. Nothing leaves the phone except to your own laptop, over the cable.
- About Instagram it knows one thing: when the app is open. It never reads what you do inside it.
- GoalGuard keeps only today's times. The 7-day chart is read from Android's own record each time it is shown.
- With website blocking on, the service that does the blocking (Cloudflare for Families unless you choose another)
  sees the names of the websites your phone looks up. That is how DNS blocking works, and it is the only outside party.
- GoalGuard Control's page is served to your own computer only, and stores nothing.

## What it will not do

GoalGuard is a promise to yourself with friction added, not a cage.

- A factory reset always removes it. So does anyone with your unlocked phone and a computer.
- Only the Instagram app is timed. Instagram in a browser, and other apps, are not.
- A VPN or a browser's own secure DNS goes around website blocking.
- Under Instant lock there are ways out on the phone itself, each a deliberate trip into Settings.
  [docs/PROTECTION.md](docs/PROTECTION.md) lists them. Full lock closes some of them.
- Anything that can use Android's debugging connection can change the limits: a computer the phone trusts, and, with
  Wireless debugging on, an adb app on the phone itself. Switching USB debugging off shuts that door.
- It never touches calls, emergency calls, updates or recovery.
- It limits you, on your phone, at your request. It is not for watching anyone else.

## Build from source

JDK 17 and the Android SDK (platform 35) are needed.

    ./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
    python -m unittest discover -s laptop/control/tests
    adb install -r -t app/build/outputs/apk/debug/app-debug.apk

Debug builds can draw every screen with sample data on a hidden display, which is how the pictures above were made.
GoalGuard must be running. Wait until `files/shots/done` exists, then copy the images:

    adb shell am broadcast -n com.goalguard.app/.ScreenRenderer
    adb exec-out run-as com.goalguard.app tar cf - -C files shots > shots.tar

## Documents

| | |
|---|---|
| [docs/PROTECTION.md](docs/PROTECTION.md) | The three lock strengths, what each cannot stop, and how to undo each |
| [docs/LAPTOP_CONTROL.md](docs/LAPTOP_CONTROL.md) | GoalGuard Control, the terminal commands, and the commands underneath |
| [docs/DESIGN.md](docs/DESIGN.md) | The design system shared by the app, the widgets and GoalGuard Control |
| [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) | How the parts fit together |
| [docs/RELEASING.md](docs/RELEASING.md) | Signing and publishing a version |
| [CONTRIBUTING.md](CONTRIBUTING.md), [SECURITY.md](SECURITY.md), [CHANGELOG.md](CHANGELOG.md) | Taking part, reporting problems, what changed |

## Licence

[MIT](LICENSE). GoalGuard is not affiliated with Instagram or Meta.
