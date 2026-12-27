# Lock strengths

GoalGuard can hold its limit in three ways. The app shows which one is on, as three bars, under Settings, Protection.
Start with the weakest that works for you.

| | Reminder only | Instant lock | Full lock |
|---|---|---|---|
| When your time is up | The reminder covers Instagram | The screen locks | Instagram cannot open at all |
| Adult websites | Not blocked | Blocked in nearly every browser and app | A short built-in list, in Chrome and Brave |
| Stopping GoalGuard on the phone | One tap | Force stop and Uninstall are greyed out | Not possible |
| Set up from | The phone | The laptop, one click | The laptop, on a phone with no accounts |
| Undo | Uninstall | The laptop, one click | The laptop, one command |

This page also says, for each strength, how it can be got around. That is on purpose. GoalGuard adds friction between
an urge and Instagram; it does not pretend to be a cage, and you should know exactly what you are relying on.

## Reminder only

Install the app and allow what it asks for. Nothing else is needed.

When your time is up the reminder opens over Instagram. Closing it, or stopping GoalGuard, takes one tap, and the app
says so.

## Instant lock (recommended)

In GoalGuard Control, under Websites, choose **Turn blocking on**. This does two things:

1. Makes GoalGuard a device admin with a single power: locking the screen. Android then also greys out Force stop
   and Uninstall for it.
2. Lets GoalGuard write one Android setting, Private DNS, and sets it to a blocking service (Cloudflare for Families
   by default). If the setting is changed on the phone, GoalGuard puts it back.

Things to know:

- After GoalGuard locks the screen, Android asks for your PIN or pattern once, not your fingerprint.
- On a network that does not work with Private DNS, GoalGuard notices within about 20 seconds and pauses blocking so
  the phone keeps its internet. It tries again every 10 minutes, and at once on any other network. The app and the
  laptop page both say "paused" while this lasts.
- The blocking service sees the names of the websites the phone looks up.
- Android requires a small permanent notification for the service that counts the time.

### How Instant lock can be got around

Each of these is a deliberate trip into Android's Settings, which is the friction GoalGuard is there to add.

| On the phone | What happens |
|---|---|
| Switch off usage access for GoalGuard | Instagram time is no longer counted, so the limit stops. GoalGuard shows a notification saying so, and Home says it too. |
| Switch GoalGuard off under Device admin apps | Force stop and Uninstall work again, and the screen no longer locks. |
| Change the phone's date or time | A new day starts when the phone's clock says 3 AM. |
| Use a VPN, or a browser's own secure DNS | Website lookups go around Private DNS, so blocking does not apply. |
| Open Instagram in a browser, or use another Instagram app | Only the app `com.instagram.android` is timed. |
| Use a second copy of Instagram (another user, a work profile, a cloned app) | GoalGuard sees only the copy in the profile it is installed in. |
| Reset the phone | Everything is removed, GoalGuard included. |

Full lock closes the first three. Nothing closes the last one, and nothing should.

### Leaving Instant lock

**Turn blocking off** in GoalGuard Control puts your own DNS setting back. **Remove GoalGuard**, at the bottom of the
same page, does that, takes back the permission to lock the screen and uninstalls the app.

By hand:

    adb shell am broadcast -f 32 -n com.goalguard.app/.LaptopReceiver -a com.goalguard.app.FILTER_OFF
    adb shell dpm remove-active-admin com.goalguard.app/.AdminReceiver
    adb uninstall com.goalguard.app

If the app is uninstalled while blocking is still on, the Private DNS setting stays behind and some websites stay
blocked. Set Private DNS to Automatic in the phone's Settings.

### The Accessibility variant

On the phone, the Websites page also offers website blocking through Accessibility access, and with it the screen
lock. It needs no laptop and no notification. It reads only the address bar of Chrome and Brave, closes a tab that
shows a blocked address, and keeps no log. Its list is short and built in: one adult website, and Instagram's own
website so that a browser is not a way around the timer.

Some banking and payment apps refuse to work while any Accessibility service is on. That is why the Private DNS way
above is the default, and why GoalGuard never asks for Accessibility access by itself.

## Full lock (Device Owner)

Here Android itself enforces the rules: Instagram is suspended during a break and after the daily limit, GoalGuard
cannot be stopped, cleared or uninstalled, and the date cannot be changed to get a new day.

**Read this before you try it.**

- Android only allows it on a phone with **no accounts at all**, which in practice means straight after a factory
  reset. Back up first.
- Banking and work apps may refuse to run on a managed phone.
- The phone will say it is "managed by your organisation". That is GoalGuard.
- It has been tested on a virtual phone only. Try it on a spare phone before the one you rely on.
- Websites are refused by Chrome and Brave from the same short built-in list as the Accessibility variant. Other
  browsers are not covered. Turn Instant lock's blocking on as well if you want every browser.

Set it up and release it from a terminal (Windows PowerShell):

    laptop\goalguard.ps1 setup
    laptop\goalguard.ps1 release

`setup` lists accounts that are in the way and changes nothing while there are any. Always leave with `release`: it
undoes every rule and then gives the role up. GoalGuard Control refuses to remove the app while Full lock is on, and
points here.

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
| Blocking switched off by hand | Put back at once | |
| Network that does not work with Private DNS | Paused after about 20 s, back later | |
| Force stop, uninstall, clear data | Greyed out | Refused |
| Leaving | Old DNS setting back, permission removed | Everything undone, can be uninstalled |
| Battery | Too little processor time to measure with Instagram closed; no wake lock | The same |

Not proven by these tests: the behaviour of a particular phone maker's Android (pop-up windows and split screen
included), payment and banking apps, and real browsers on a managed phone.
