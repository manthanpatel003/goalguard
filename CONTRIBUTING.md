# Contributing to GoalGuard

Thank you for wanting to help. GoalGuard is small on purpose, so please read the principles before you write code.

## Principles a change must keep

1. **Local only.** The Android app has no `INTERNET` permission and must not get one. No accounts, no servers, no
   analytics, no crash reporting. GoalGuard Control listens on `127.0.0.1` only and uses the Python standard library only.
2. **The owner is the only user.** GoalGuard limits the person who installed it, at their own request. Nothing that
   watches, reports on or controls another person will be accepted.
3. **Honest and visible.** GoalGuard never hides itself, never pretends to be another kind of app, and never claims
   more protection than it gives. Every screen says what is on and what is not.
4. **There is always a way out.** Every lock must have a documented, tested way to remove it from the owner's computer.
   Never touch emergency calls, system updates, recovery or factory reset.
5. **Read as little as possible.** In a browser, only the address bar. In Instagram, nothing but whether it is open.
   No page content, messages, passwords or history, and no log of them.
6. **Easy on the battery.** No wake locks, and nothing more often than every five minutes while the screen is off.

## Set up

You need JDK 17, the Android SDK (platform 35, build-tools 35.0.0) and, for GoalGuard Control, Python 3.9 or newer.

    ./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
    python -m unittest discover -s laptop/control/tests

Install on a phone or emulator with `adb install -r -t app/build/outputs/apk/debug/app-debug.apk`. The `-t` is needed
because the app is marked `testOnly` (see [SECURITY.md](SECURITY.md) for why).

Try GoalGuard Control without a phone. Add a step's name to see one step of connecting; `--help` lists them.

    python laptop/control/goalguard_control.py --demo
    python laptop/control/goalguard_control.py --demo not_installed

## Before you open a pull request

- Both commands above pass, Lint included. New rules get a test: the rules live in plain Kotlin (`Rules.kt`,
  `LaptopLink.kt`) so they can be tested without a phone. GoalGuard Control's tests use a pretend `adb`, so they need
  no phone either.
- A change to what the phone answers the laptop is made on both sides, and in
  `laptop/control/tests/phone_status.json`, which both sides' tests read.
- `CHANGELOG.md` says what someone using GoalGuard will notice.
- Screens are checked in light and dark, at large text, and on a wide window. Debug builds can draw every screen with
  sample data (`ScreenRenderer`, see the README), so you do not have to reach each state by hand.
- The design rules in [docs/DESIGN.md](docs/DESIGN.md) are followed. Colours come from the theme, never from a hex
  value in a screen. The web colours in `laptop/control/web/tokens.css` must match `ui/Theme.kt`; a test checks it.
- Words on screen are plain: no jargon, no blame, sentence case.
- A new permission, or a change to how the services run, is explained in the pull request with what it is for and what
  the owner sees.
- Never test with a real adult website. Use `http://test.goalguard.invalid` for the lock and the blocking service's
  own test page for DNS blocking.
- No new dependency without a reason that outweighs its size. GoalGuard Control uses Python's standard library only,
  and its page loads nothing from outside.

## Where things are

| Path | What |
|---|---|
| `app/src/main/kotlin/` | The Android app. `Rules.kt` holds the limits, `Enforcer.kt` applies them, `ui/` holds the screens |
| `app/src/test/kotlin/` | Tests that run on the computer |
| `app/src/debug/kotlin/` | `ScreenRenderer`, which draws sample screens for review |
| `laptop/control/` | GoalGuard Control, the page that changes limits over USB |
| `laptop/GoalGuard Control.cmd`, `laptop/goalguard-control.sh` | Its start files for Windows, and for Mac and Linux |
| `laptop/goalguard.ps1`, `laptop/GoalGuard limits.cmd` | Limits and Instant lock from a terminal, plus Device Owner setup and release |
| `docs/` | Design, architecture and test notes, and the project page (`index.html`, served by GitHub Pages) |
| `.github/workflows/` | `build.yml` checks every change; `release.yml` publishes a version when its tag is pushed |

## Reporting problems

Use the issue templates. For anything that could be misused, follow [SECURITY.md](SECURITY.md) instead of opening a
public issue.
