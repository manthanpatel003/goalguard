# Changing things from the laptop

Limits, the reminder and the website filter are changed from a computer, through the USB cable. The phone app has no
control for the limits on purpose: a cable and a laptop are far enough away to stop a weak moment.

## GoalGuard Control

A page that runs on your own computer.

**You need** Python 3.9 or newer, and `adb` from Google's Android platform-tools.

**Start it**

- Windows: double-click `laptop\GoalGuard Control.cmd`.
- Any system: `python laptop/control/goalguard_control.py`

It opens `http://127.0.0.1:4747` in your browser. If the phone is not connected yet, the page shows the next step.
The phone shows the same steps under Settings, Laptop control.

| Step | What to do |
|---|---|
| Phone tools on this laptop | Put the `platform-tools` folder next to `goalguard_control.py`, or start with `--adb <path>`, or set `GOALGUARD_ADB` |
| USB debugging on your phone | About phone, Software information, tap Build number seven times. Then Developer options, USB debugging |
| Allow this laptop | Plug in, unlock, tap Allow on the phone |
| GoalGuard on the phone | With `GoalGuard.apk` next to the program, the page offers to install it |

**What the page does**

- Shows the phone live: time left in this session, today, the last 7 days, and how strong the lock is.
- Limits: minutes a day, minutes at a time, and the break. Saving new limits ends a break that is running.
- Reminder: the words on the warning screen, with a preview.
- Websites: turn the filter on or off, and test that it refuses the filter service's own test page.

**Options**

    --port 4747        another port
    --adb PATH         where adb is
    --serial SERIAL    which phone, if several are connected
    --no-browser       do not open the page
    --demo [STEP]      a pretend phone, to look around; STEP shows one step of connecting

A file `laptop/control/settings.json` with `{"adb": "C:\\path\\to\\adb.exe"}` is read too.

**Safety.** The page is served to this computer only (`127.0.0.1`). Each start makes a secret that the page must send
with every request, so no other website open in your browser can give orders. Nothing is stored and nothing is sent
over the internet. More in [SECURITY.md](../SECURITY.md).

## From a terminal

`laptop\goalguard.ps1` (Windows PowerShell) does the same and a little more. Without arguments it shows a menu;
`laptop\GoalGuard limits.cmd` opens that menu with a double-click.

    laptop\goalguard.ps1 show
    laptop\goalguard.ps1 set -Daily 60 -Session 5 -Break 30
    laptop\goalguard.ps1 easy        # website filter and screen lock on
    laptop\goalguard.ps1 easyoff     # and off again
    laptop\goalguard.ps1 setup       # Full lock (Device Owner), see PROTECTION.md
    laptop\goalguard.ps1 release     # leave Full lock

Full lock is only offered here, not on the page, because it needs a phone without accounts and deserves a slower hand.

## The commands underneath

Each is one broadcast to `com.goalguard.app/.LaptopReceiver`. Only a caller with `android.permission.DUMP` can send
it, which the adb shell is. The answer comes back as `data="..."`.

    adb shell am broadcast -f 32 -n com.goalguard.app/.LaptopReceiver -a com.goalguard.app.STATUS

| Action | Extras | Answer |
|---|---|---|
| `STATUS` | `--ez week true` adds the last 7 days | One line of JSON, see below |
| `LIMITS` | `--ei daily N --ei session N --ei break N`, any of them; none just reads | `daily=60 session=5 break=30` |
| `MESSAGE` | `--es text64 <reminder as URL-safe base64 of UTF-8>`, 1 to 2000 characters | `message=<length>` |
| `FILTER_ON` | `--es host <DNS host>`, optional | `filter=<host>` |
| `FILTER_OFF` | | `filter=off` |
| `RELEASE` | | What was undone |

A refused command answers `error: <reason>`. The phone checks every value itself.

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
| `counting`, `watching` | Usage access is on; the monitor has looked recently |
| `mode` | `basic`, `filter`, `guard` or `owner` |
| `filter`, `admin` | The filter's DNS host or null; whether GoalGuard can lock the screen |
| `missing` | Permissions still to turn on, by name |
| `message` | The reminder |
| `week` | Minutes for each of the last 7 days, oldest first, null where Android has no record; null unless asked for |
| `error` | The last problem applying a rule, or null |
