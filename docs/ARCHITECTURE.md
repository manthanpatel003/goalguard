# Architecture

GoalGuard is two programs that talk through a USB cable and nothing else.

    Phone                                        Your computer
    +--------------------------------+           +--------------------------------+
    | GoalGuard app                  |   adb     | GoalGuard Control              |
    |  counts Instagram time         | <-------> |  goalguard_control.py          |
    |  locks, reminds, blocks        |   USB     |  http://127.0.0.1:4747         |
    |  no internet permission        |           |  page in your browser          |
    +--------------------------------+           +--------------------------------+

Neither side has an account, a server or analytics. The app cannot open a network connection at all.

## The app

All sources are in `app/src/main/kotlin`, package `com.goalguard.app`.

### Rules (plain Kotlin, tested on the computer)

| File | Holds |
|---|---|
| `Rules.kt` | `Limits`, the day that starts at 3 AM (`RESET_HOUR`), `LimitPolicy` (sessions, breaks, how long the monitor may rest), `FilterFallback` (when blocking steps aside on a network and when it returns), `DomainRules`, the words for times |
| `LaptopLink.kt` | The connection steps, the status answer for the laptop (`PhoneStatus`), reminder decoding |
| `SetupStep.kt` | Each permission: what it is for, what is lost without it, and the Android screen that grants it |

### Counting and enforcing

| File | Does |
|---|---|
| `UsageReader.kt` | Reads Instagram's foreground time from Android's usage events. Today's spans are also kept in `Store`, because Android loses its latest minutes on a sudden power-off |
| `MonitorService.kt` | `Monitor` is the loop that counts and applies the limit. It runs inside whichever service the lock strength uses, and never holds the phone awake |
| `Enforcer.kt` | Decides whether Instagram is locked now. Locks the screen as device admin, or suspends Instagram as Device Owner. Holds `release`, which undoes everything |
| `Reminder.kt`, `InterventionActivity.kt` | The warning screen, or a notification when Android will not let it open |
| `WebFilter.kt` | Website blocking: sets Android's Private DNS, puts it back if changed, and follows `FilterFallback` on networks that do not work with it |
| `GuardService.kt` | Optional Accessibility mode: sees Instagram or a blocked address open in Chrome or Brave, closes the tab, locks |
| `OwnerService.kt` | Device Owner mode: Android keeps this service running without a notification |
| `Store.kt` | SharedPreferences: limits, reminder, today's Instagram spans, locks, the last laptop change. No history of anything else, and written only when a value changes |

### Three lock strengths

| Strength | Runs in | When time is up | Websites |
|---|---|---|---|
| Reminder only | `MonitorService` (foreground, with a notification) | The reminder covers Instagram | Not blocked |
| Instant lock | `MonitorService` plus device admin, or `GuardService` | The screen locks, the reminder waits behind the lock | Private DNS blocking, or the address bar in Chrome and Brave |
| Full lock | `OwnerService` (Device Owner) | Android suspends Instagram itself | The browsers' own managed blocklist |

How to reach each one, and how to leave it, is in [PROTECTION.md](PROTECTION.md).

### Screens

`ui/` is Jetpack Compose with Material 3. `MainViewModel` turns the store and the usage reader into one immutable
`AppState`; screens only draw it. `AppRoot` holds four tabs (Home, Limits, Websites, Settings) and three detail pages
(Reminder, Protection, Laptop control). The design rules are in [DESIGN.md](DESIGN.md).

`UsageWidget.kt` draws two home-screen widgets with RemoteViews. They are redrawn when the numbers change, never on a
timer.

### Commands from the computer

`LaptopReceiver` is a broadcast receiver that only a caller holding `android.permission.DUMP` can reach. The adb
shell holds it; an app holds it only if a computer gave it over adb. It answers in the broadcast's result. The commands are listed in
[LAPTOP_CONTROL.md](LAPTOP_CONTROL.md). Limits can only be changed this way: the app has no control for them, which is
the point.

## GoalGuard Control

`laptop/control/goalguard_control.py` is one file using only Python's standard library.

- `Adb` runs `adb` with separate arguments (no shell) and returns its output.
- `Phone` turns each thing the page can ask into one or two adb commands, and works out which step of connecting comes
  next (`snapshot`).
- `make_handler` serves the page from `web/` and a small JSON API under `/api/`. It answers only to this computer and
  only to requests carrying the secret made at start.
- `DemoPhone` stands in for a phone (`--demo`), for trying the page and for pictures.

It never opens a connection to anything but `adb` on this computer.

`web/` is plain HTML, CSS and JavaScript with nothing loaded from outside. `tokens.css` carries the app's colours.

## Tests

| Where | What |
|---|---|
| `app/src/test/kotlin` | Limits, sessions and breaks, the 3 AM day, domain matching, screen state, connection steps, the status answer, colour contrast, and that the web colours equal the app's |
| `laptop/control/tests` | Parsing adb's answers, every connection step, each command, removing and updating, that the versions in the project agree, and the server's refusal of requests that are not its own page |
| `laptop/control/tests/phone_status.json` | The phone's answer, checked from both sides so they cannot drift apart |
| `app/src/debug/kotlin/ScreenRenderer.kt` | Draws every screen with sample data for review, in debug builds only |
