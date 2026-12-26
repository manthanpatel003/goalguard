# GoalGuard

GoalGuard keeps your Instagram time to the limit you set, blocks adult websites, and shows you your own words when
your time is up. It runs only on your phone. The limits can be changed only from your laptop, through a USB cable.

No account. No server. The app cannot use the internet at all.

<p align="center">
  <img src="docs/screenshots/home.png" width="23%" alt="Home: time left in this session, shown as five bars">
  <img src="docs/screenshots/limits.png" width="23%" alt="Limits: one hour a day, five minutes at a time, then a break">
  <img src="docs/screenshots/websites.png" width="23%" alt="Websites: adult websites are blocked">
  <img src="docs/screenshots/warning.png" width="23%" alt="The warning screen with the owner's own reminder">
</p>

## What it does

- **A daily limit and a session limit.** By default one hour of Instagram a day, five minutes at a time, with a break
  after each session. A new day starts at 3 AM, so staying up past midnight does not buy a fresh hour.
- **A stop you feel.** When time is up the screen locks, and behind the lock waits your own reminder with a harsh
  picture. One button: put the phone down.
- **Adult websites blocked**, in nearly every browser and app, using Android's own Private DNS setting.
- **Limits you cannot change on the phone.** They are changed from a page on your laptop, with the phone on a cable.
  That distance is the feature.
- **Two home-screen widgets**: today, and the last 7 days.
- **Easy on the battery.** It rests while Instagram is closed and never keeps the phone awake.

## The laptop page

GoalGuard Control runs on your own computer and talks to the phone through the cable. It shows the phone live and is
the only place where the limits, the reminder and the website filter are changed.

<p align="center">
  <img src="docs/screenshots/control.png" width="92%" alt="GoalGuard Control: live time left, today, the last 7 days, and the limits as a sentence with editable numbers">
</p>

If the phone is not connected yet, the page walks you through it. The phone shows the same steps.

<p align="center">
  <img src="docs/screenshots/control-connect.png" width="56%" alt="GoalGuard Control: the four steps of connecting a phone">
  <img src="docs/screenshots/laptop.png" width="24%" alt="The same steps on the phone">
</p>

## Get started

You need an Android phone (Android 10 or newer), a computer with [Python](https://www.python.org/downloads/) 3.9 or
newer, and Google's [Android platform-tools](https://developer.android.com/tools/releases/platform-tools).

1. Download **GoalGuard-Control** from this repository's Releases page and unzip it. Put the `platform-tools` folder
   inside its `control` folder.
2. Start it: on Windows double-click `GoalGuard Control.cmd`; elsewhere run `python control/goalguard_control.py`.
3. Follow the steps on the page. It installs the app for you.
4. Open GoalGuard on the phone and go through its three short setup screens.
5. On the laptop page, under Websites, choose **Turn blocking on**. This also lets GoalGuard lock the screen.

To look around without a phone: `python control/goalguard_control.py --demo`

The app is installed from a computer, not by tapping the APK. Why is explained in [SECURITY.md](SECURITY.md).

## More screens

<p align="center">
  <img src="docs/screenshots/home-break.png" width="23%" alt="Home during a break, with a countdown">
  <img src="docs/screenshots/home-dark.png" width="23%" alt="Home in the dark theme">
  <img src="docs/screenshots/settings.png" width="23%" alt="Settings, grouped by purpose">
  <img src="docs/screenshots/protection.png" width="23%" alt="Permissions and monitoring, starting with how strong the lock is">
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
| Adult websites | Not blocked | Blocked | Blocked in Chrome and Brave |
| Set up from | The phone | The laptop, one click | The laptop, on a phone with no accounts |

Instant lock is the one to use. Full lock makes GoalGuard the phone's Device Owner and has only been tested on a
virtual phone. Everything about the three, including how to leave each, is in [docs/PROTECTION.md](docs/PROTECTION.md).

## Private by design

- The app has no internet permission. Nothing can leave the phone.
- Of Instagram it knows only when it is open. Today's times are kept on the phone; nothing older is stored.
- With the website filter on, the filter service (Cloudflare for Families by default) sees the names of the websites
  your phone looks up. That is how DNS filtering works, and it is the only outside party involved.
- The laptop page is served to your own computer only and stores nothing.

## What it does not do

GoalGuard is a promise to yourself with some friction added, not a cage.

- A factory reset always removes it. So does anyone with your unlocked phone and a computer.
- A VPN or a browser's own secure DNS goes around the website filter.
- It never touches calls, emergency calls, updates or recovery.
- It limits you, on your phone, at your request. It is not for watching anyone else.

## Build from source

JDK 17 and the Android SDK (platform 35) are needed.

    ./gradlew :app:testDebugUnitTest :app:assembleDebug
    python -m unittest discover -s laptop/control/tests
    adb install -r -t app/build/outputs/apk/debug/app-debug.apk

Debug builds can draw every screen with sample data on a hidden display, which is how the pictures above were made.
GoalGuard must be running. Wait until `files/shots/done` exists, then copy the images:

    adb shell am broadcast -n com.goalguard.app/.ScreenRenderer
    adb exec-out run-as com.goalguard.app tar cf - -C files shots > shots.tar

## Documents

| | |
|---|---|
| [docs/PROTECTION.md](docs/PROTECTION.md) | The three lock strengths, their limits, and how to undo each |
| [docs/LAPTOP_CONTROL.md](docs/LAPTOP_CONTROL.md) | GoalGuard Control, the terminal commands, and the commands underneath |
| [docs/DESIGN.md](docs/DESIGN.md) | The design system shared by the app, the widgets and the laptop page |
| [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) | How the parts fit together |
| [docs/RELEASING.md](docs/RELEASING.md) | Signing and publishing a version |
| [CONTRIBUTING.md](CONTRIBUTING.md), [SECURITY.md](SECURITY.md), [CHANGELOG.md](CHANGELOG.md) | Taking part, reporting problems, what changed |

The project page is [docs/index.html](docs/index.html). To publish it with GitHub Pages, choose the `docs` folder of
the main branch under Settings, Pages.

## Licence

[MIT](LICENSE)
