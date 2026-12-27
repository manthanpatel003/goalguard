# Lock strengths

GoalGuard can hold its limit in three ways. The app shows which one is on, as three bars, under Settings, Protection.
Start with the weakest that works for you.

| | Reminder only | Instant lock | Full lock |
|---|---|---|---|
| When your time is up | The reminder covers Instagram | The screen locks | Instagram cannot open at all |
| Adult websites | Not blocked | Blocked in nearly every browser and app | A short built-in list, in Chrome and Brave |
| Stopping GoalGuard on the phone | One tap | Force stop and Uninstall are greyed out | Not from Android's Settings |
| Set up from | The phone | The laptop, one click | The laptop, on a phone with no accounts |
| Undo | Uninstall | The laptop: **Remove GoalGuard from this phone** | The laptop, one command |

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
2. Gives GoalGuard Android's permission to change protected settings. GoalGuard uses it for one, Private DNS, which
   it sets to a blocking service (Cloudflare for Families by default). If the setting is changed on the phone,
   GoalGuard puts it back.

Things to know:

- After GoalGuard locks the screen, Android asks for your PIN or pattern once, not your fingerprint.
- When a network gives the phone no internet for about 20 seconds, GoalGuard pauses blocking, because some networks
  do not work with Private DNS and blocking may be the cause. Blocking returns a few seconds after the internet is
  back, but not within about a minute of its going: when Android could not reach the blocking service, it does not
  look again for a minute, however good the network is, and an earlier try would only cost the internet a second time. A network is
  taken to refuse blocking when the internet goes within seconds of blocking returning and is back right after it is
  paused again. There blocking stays paused and is tried again after 10 minutes, then 20, then 40, then once an hour.
  All this is remembered for Wi-Fi and for mobile data separately, and only while the phone stays connected: every new
  connection starts with blocking on. The app and GoalGuard Control both say "paused" while it lasts.
- With the screen off GoalGuard does not wait. Blocking is paused the moment a network loses its internet, or after
  four seconds on a new connection that has not had any yet, and is tried again when the screen is on. So a sleeping
  phone is not left without internet, and its messages still arrive. Nothing that happens while the phone sleeps counts
  against a network. Those four seconds are counted while the phone is awake, as it is for some seconds after it
  connects. A phone that falls into deep sleep sooner finishes them when it next wakes.
- If a Wi-Fi does not work with blocking and mobile data does, Android uses mobile data when blocking is tried, and
  blocking stays on. When mobile data then drops out, the phone goes back to that Wi-Fi, and blocking can stay paused
  there until the Wi-Fi's next try, even if mobile data is back sooner.
- During a phone call the screen is not locked. The reminder still opens.
- The blocking service sees the names of the websites the phone looks up.
- Android requires a small permanent notification for the service that counts the time.

### How Instant lock can be got around

Each of these is a deliberate trip into Android's Settings, which is the friction GoalGuard is there to add.

| On the phone | What happens |
|---|---|
| Switch GoalGuard off under Device admin apps | Force stop and Uninstall work again, and the screen no longer locks. |
| Change the phone's date or time | A new day starts when the phone's clock says 3 AM. |
| Clear GoalGuard's storage, once it is no longer a device admin | The limits go back to 60, 5 and 10, and setup starts again. |
| Switch off usage access for GoalGuard | Instagram time is no longer counted, so the limit stops. GoalGuard shows a notification saying so, and Home says it too. |
| Use a VPN, or a browser's own secure DNS | Website lookups go around Private DNS, so blocking does not apply. |
| Open Instagram in a browser, or use another Instagram app | Only the app `com.instagram.android` is timed. |
| Use a second copy of Instagram (another user, a work profile, a cloned app) | GoalGuard sees only the copy in the profile it is installed in. |
| Switch on Wireless debugging and use an adb app on the phone, or use any computer the phone trusts | Every laptop command works from there: new limits, blocking off, leaving Full lock. |
| Reset the phone | Everything is removed, GoalGuard included. |

Full lock closes the first three. Usage access stays a switch in Settings under every strength, and so does the
debugging connection, because it is also the way to rescue a phone; switching USB debugging off in Developer options
shuts it until it is switched on again. Nothing closes a reset, and nothing should.

### Leaving Instant lock

**Turn blocking off** in GoalGuard Control puts your own DNS setting back and leaves the screen lock as it is.
**Remove GoalGuard from this phone**, at the bottom of the same page, does that, takes back the permission to lock the
screen and uninstalls the app. To give up only the screen lock and keep the app, use the second command below, or
switch GoalGuard off under Device admin apps on the phone.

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
above is the default, and why the app points to the laptop first and says this before it opens the Accessibility
switch. Android lets an Accessibility service read the screens of the apps it is set up for; GoalGuard's code uses
only which of the three apps is open and, in the two browsers, the address bar.

## Full lock (Device Owner)

Here Android itself enforces the rules: Instagram is suspended during a break and after the daily limit, GoalGuard
cannot be stopped, cleared or uninstalled, and the date cannot be changed to get a new day. Counting the time still
needs usage access, as in every strength.

**Read this before you try it.**

- Android only allows it on a phone with **no accounts at all**, which in practice means straight after a factory
  reset. Back up first.
- Banking and work apps may refuse to run on a managed phone.
- The phone will say it is "managed by your organisation". That is GoalGuard.
- It has been tested on a virtual phone only. Try it on a spare phone before the one you rely on.
- Websites are refused by Chrome and Brave from the same short built-in list as the Accessibility variant. Other
  browsers are not covered. Turn Instant lock's blocking on as well if you want every browser.

Set it up and release it from a terminal (Windows PowerShell), in the unzipped `GoalGuard-Control` folder:

    & ".\GoalGuard limits.cmd" setup
    & ".\GoalGuard limits.cmd" release

`setup` lists accounts that are in the way and changes nothing while there are any. Always leave with `release`: it
undoes every rule and then gives the role up. GoalGuard Control refuses to remove the app while Full lock is on, and
names this command.

### If GoalGuard no longer answers

    adb shell dpm remove-active-admin com.goalguard.app/.AdminReceiver

This works because the app is marked `testOnly`. Used on its own it can leave Instagram suspended; removing and
reinstalling Instagram clears that.

## What is never blocked

Calls, emergency calls, system updates, safe mode, recovery mode, factory reset, and USB and wireless debugging. A
factory reset always removes GoalGuard. "Only from the laptop" means there is no easy way out on the phone, not an absolute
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
| Network that does not work with Private DNS | Paused after 25 s. Tried once more 70 s after the start, which cost the internet for 15 s, then left alone | |
| Wi-Fi and mobile data that both do not work with it | Paused after 25 s. Tried once more at 70 s, paused again 5 s later, then left alone. The next try, ten minutes later, cost the internet for 16 s | |
| A new Wi-Fi connection where mobile data does not work with it, and that Wi-Fi does not either | Paused after 30 s. Tried once more at 75 s, paused again 12 s later, then left alone | |
| Wi-Fi that does not work with it, mobile data that does | Android moved to mobile data after 5 s, and blocking stayed on | |
| Leaving a Wi-Fi that does not work with it for mobile data that does, 30 s after blocking failed on the Wi-Fi | Blocking came back on with the move, and stayed | |
| The blocking service out of reach for one second while Android checked it, on a network with nothing wrong | Paused after 25 s, blocking back 70 s after the failure, and it stayed | |
| The same with the screen off | Paused in the same second. Blocking back 70 s after the failure, with the screen on by then, and it stayed | |
| A connection made while the screen is off, on a network with nothing wrong | Had internet a second later, and blocking stayed on | |
| A connection made while the screen is off, on a network that does not work with Private DNS | Paused 4 s after connecting. Tried once more at 69 s, with the screen on by then, paused again 12 s later, then left alone | |
| A try that comes due while the screen is off | Waited, and came the moment the screen went on | |
| The screen going off just after blocking was tried | Paused within a second, and tried again the moment the screen went on | |
| A healthy network, screen off and on | Nothing changes | |
| Blocking turned off and on from the laptop while paused | On at once | |
| No network at all | Blocking stays on, nothing is paused | |
| Instagram open across 3 AM | One session: the lock came 2 minutes after opening, not 2 minutes after 3 AM | |
| Handing the count over without the battery exemption | Counting went on after blocking was turned on from the laptop | Counting went on after leaving Full lock |
| Force stop, uninstall, clear data | Greyed out | Refused |
| Leaving | Old DNS setting back, permission removed | Everything undone, can be uninstalled |
| Battery | Too little processor time to measure with Instagram closed; no wake lock | The same |

Not proven by these tests: the behaviour of a particular phone maker's Android (pop-up windows and split screen
included), payment and banking apps, and real browsers on a managed phone. A virtual phone does not fall into deep
sleep either, so what a sleeping phone does was tested with the screen off and the processor awake.

Known gaps in pausing and returning, found by review and left as they are:

- A network that does not work with blocking costs its first minute again after every new connection, because
  nothing is remembered across connections.
- When the phone first meets Wi-Fi and mobile data that both do not work with blocking, the setting can change
  several times in the first minutes before it settles.
- If the blocking service cannot be reached for a moment, and the phone changes networks and comes back within the
  next minute, blocking can be paused for ten minutes on a network with nothing wrong with it. It returns by itself.
- Turning blocking off and on again from the laptop within a minute of the internet going can cost the internet once
  more, for about 25 seconds.
