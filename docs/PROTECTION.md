# Lock strengths

GoalGuard can hold its limit in three ways. The app shows which one is on, as three bars, under Settings, Permissions
and monitoring. Start with the weakest that works for you.

| | Reminder only | Instant lock | Full lock |
|---|---|---|---|
| When your time is up | The reminder covers Instagram | The screen locks | Instagram cannot open at all |
| Adult websites | Not blocked | Blocked | Blocked in Chrome and Brave |
| Stopping GoalGuard on the phone | One tap | Force stop and Uninstall are greyed out | Not possible |
| Set up from | The phone | The laptop, one click | The laptop, on a phone with no accounts |
| Undo | Uninstall | The laptop, one click | The laptop, one command |

## Reminder only

Install the app and allow what it asks for. Nothing else is needed. It is honest about being easy to dismiss.

## Instant lock (recommended)

In GoalGuard Control, under Websites, choose **Turn blocking on**. This does two things:

1. Makes GoalGuard a device admin with a single power: locking the screen. Android then also greys out Force stop
   and Uninstall for it.
2. Lets GoalGuard write one Android setting, Private DNS, and sets it to a filter service (Cloudflare for Families by
   default). If the setting is changed on the phone, GoalGuard puts it back.

Things to know:

- After GoalGuard locks the screen, Android asks for your PIN or pattern once, not your fingerprint.
- A VPN, or a browser's own secure DNS setting, goes around the filter.
- On a network that blocks Private DNS the filter steps aside so the phone keeps its internet, and tries again later.
- The filter service sees the names of the websites the phone looks up.
- Android requires a small permanent notification for the service that counts the time.

**Turn blocking off** in GoalGuard Control puts your own DNS setting back and takes the permission away. Do this before
uninstalling. To remove the device admin as well:

    adb shell dpm remove-active-admin com.goalguard.app/.AdminReceiver

### The Accessibility variant

On the phone, the Websites page also offers website blocking through Accessibility access, and with it the screen
lock. It needs no laptop and no notification, and reads only the address bar of Chrome and Brave. Some banking and payment apps refuse
to work while any Accessibility service is on, which is why the Private DNS way above is the default.

## Full lock (Device Owner)

Here Android itself enforces the rules: Instagram is suspended during a break and after the daily limit, GoalGuard
cannot be stopped, cleared or uninstalled, and the date cannot be changed to get a new day.

**Read this before you try it.**

- Android only allows it on a phone with **no accounts at all**, which in practice means straight after a factory
  reset. Back up first.
- Banking and work apps may refuse to run on a managed phone.
- The phone will say it is "managed by your organisation". That is GoalGuard.
- It has been tested on a virtual phone only. Try it on a spare phone before the one you rely on.

Set it up and release it from a terminal:

    laptop\goalguard.ps1 setup
    laptop\goalguard.ps1 release

`setup` lists accounts that are in the way and changes nothing while there are any. Always leave with `release`: it
undoes every rule and then gives the role up.

### If GoalGuard no longer answers

    adb shell dpm remove-active-admin com.goalguard.app/.AdminReceiver

This works because the app is marked `testOnly`. Used on its own it can leave Instagram suspended; removing and
reinstalling Instagram clears that.

## What is never blocked

Calls, emergency calls, system updates, safe mode, recovery mode, factory reset and USB debugging. A factory reset
always removes GoalGuard. "Only from the laptop" means there is no easy way out on the phone, not an absolute
guarantee, and it is not a defence against another person.

## Test results

On a virtual phone running plain Android 16 with a stand-in Instagram.

| Test | Instant lock | Full lock |
|---|---|---|
| 1-minute session | Screen off after about 60 s, reminder after unlocking | Screen off after about 60 s, Instagram suspended |
| Opened again while blocked | Screen off within 3 s | Cannot open |
| End of a break, daily limit, new day | Correct | Correct |
| Restart of the phone | Correct | Rules kept |
| GoalGuard's process killed | Back within seconds | Back within 2 s |
| Filter switched off by hand | Put back at once | |
| Network that blocks the filter | Steps aside after about 20 s, returns later | |
| Force stop, uninstall, clear data | Greyed out | Refused |
| Leaving | Old DNS setting back, permission removed | Everything undone, can be uninstalled |
| Battery | Too little processor time to measure with Instagram closed; no wake lock | The same |

Not proven by these tests: the behaviour of a particular phone maker's Android, payment and banking apps, and real
browsers on a managed phone.
