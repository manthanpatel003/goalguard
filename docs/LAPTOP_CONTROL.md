# Changing things from the laptop

The limits are changed from a computer, through the USB cable, and website blocking is switched on and off there. The
reminder can be rewritten there or in the app. The phone app has no control for the limits on purpose: a cable and a
laptop are far enough away to outlast a weak moment.

## GoalGuard Control

A page that runs on your own computer.

**You need** Python 3.9 or newer, and `adb` from Google's
[Android platform-tools](https://developer.android.com/tools/releases/platform-tools).

**Start it**

- Windows: double-click `GoalGuard Control.cmd`.
- Mac and Linux: `./goalguard-control.sh`
- Any system: `python control/goalguard_control.py`

It opens `http://127.0.0.1:4747` in your browser. If the phone is not connected yet, the page shows the next step.
The phone shows its own side of the steps under Settings, Laptop control.

| Step | What to do |
|---|---|
| Phone tools on this laptop | Put the `platform-tools` folder inside `control`, or start with `--adb <path>`, or set `GOALGUARD_ADB` |
| USB debugging on your phone | About phone, Software information, tap Build number seven times. Then Developer options, USB debugging |
| Allow this laptop | Plug in, unlock, tap Allow on the phone |
| GoalGuard on the phone | With `GoalGuard.apk` inside `control`, which the release zip has, the page installs it |

The page also says what is wrong when a step cannot finish: phone tools that do not run, a Linux computer whose user
may not use USB devices yet, a phone that stopped answering, several phones to choose from, or an app on the phone
that is too old for this page.

**What the page does**

- Shows the phone live: time left in this session, today, the last 7 days, and how strong the lock is.
- **Limits:** minutes a day, minutes at a time, and the break. New limits count for today from its start, so the time
  already used is measured against them.
- **Reminder:** the words on the warning screen, with a preview. Up to 2000 characters.
- **Websites:** turn blocking on or off, and test that the phone refuses the blocking service's own test page. If the
  network the phone is on does not work with it, the page says blocking is paused there.
- **Protection:** the lock strength, each permission, and **Update the app on the phone** when the phone's app is
  older than this page.
- **Remove GoalGuard from this phone:** turns blocking off, takes back the permission to lock the screen and
  uninstalls the app. It asks first.

**Options**

    --port 4747        another port
    --adb PATH         where adb is
    --serial SERIAL    which phone, if several are connected
    --no-browser       do not open the page
    --demo [STEP]      a pretend phone, to look around; STEP shows one step of connecting
    --version          print the version and stop

A file `control/settings.json` with `{"adb": "C:\\path\\to\\adb.exe"}` is read too.

**Safety.** The page is served to this computer only (`127.0.0.1`). Each start makes a secret that the page must send
with every request, so no other website open in your browser can give orders. The program talks to the phone and to
nothing else: it downloads nothing, stores nothing and sends nothing over the internet. More in
[SECURITY.md](../SECURITY.md).

## From a terminal

`goalguard.ps1` is a smaller tool for Windows PowerShell. It reads and sets the limits, turns Instant lock on, turns
website blocking off, and sets up and leaves Full lock. The reminder, installing, updating, removing and the blocking
test are on the page only.

Start it through `GoalGuard limits.cmd`, in the same folder, which also works where Windows refuses to run scripts.
A double-click on that file shows a menu for the limits.

    & ".\GoalGuard limits.cmd" show
    & ".\GoalGuard limits.cmd" set -Daily 60 -Session 5 -Break 10
    & ".\GoalGuard limits.cmd" easy        # website blocking and screen lock on
    & ".\GoalGuard limits.cmd" easyoff     # website blocking off; the screen lock stays
    & ".\GoalGuard limits.cmd" setup       # Full lock (Device Owner), see PROTECTION.md
    & ".\GoalGuard limits.cmd" release     # leave Full lock

Full lock is only offered here, not on the page, because it needs a phone without accounts and deserves a slower hand.

## The commands underneath

Each is one broadcast to `com.goalguard.app/.LaptopReceiver`. Only a caller that holds `android.permission.DUMP` can
send it. The adb shell does. The answer comes back as `data="..."`.

    adb shell am broadcast -f 32 -n com.goalguard.app/.LaptopReceiver -a com.goalguard.app.STATUS

| Action | Extras | Answer |
|---|---|---|
| `STATUS` | `--ez week true` adds the last 7 days | One line of JSON, see below |
| `LIMITS` | `--ei daily N --ei session N --ei break N`, any of them; none just reads | `daily=60 session=5 break=10` |
| `MESSAGE` | `--es text64 <reminder as URL-safe base64 of UTF-8>`, 1 to 2000 characters | `message=<length>` |
| `FILTER_ON` | `--es host <DNS host>`, optional | `filter=<host>` |
| `FILTER_OFF` | | `filter=off` |
| `RELEASE` | | `Released` |

A refused command answers `error: <reason>`. The phone checks every value itself: a day of 1 to 1440 minutes, a
session of 1 minute up to the day, a break of 1 to 720 minutes, and a host that is a valid DNS name.

`STATUS` answers with these names. The file `laptop/control/tests/phone_status.json` is a real example that both
sides' tests read.

| Name | Meaning |
|---|---|
| `app` | GoalGuard's version |
| `now`, `resetAt`, `breakUntil` | The phone's clock, the next 3 AM, and the end of a running break, in milliseconds |
| `daily`, `session`, `break` | The limits in minutes |
| `resetHour` | The hour a new day starts |
| `usedMs`, `sessionUsedMs`, `inUse` | Instagram today, in this session, and whether it is open right now |
| `block` | `NONE`, `BREAK` or `DAY` |
| `counting`, `watching` | Usage access is on; the monitor is running, and has looked recently if the screen is on |
| `mode` | `basic`, `filter`, `guard` or `owner` |
| `filter`, `paused` | The blocking service's DNS host or null; whether blocking has stepped aside on this network |
| `admin` | Whether GoalGuard can lock the screen |
| `missing` | Permissions still to turn on, by name |
| `message` | The reminder |
| `week` | Minutes for each of the last 7 days, oldest first, null where Android has no record; null unless asked for |
| `error` | The last problem applying a rule, or null |
