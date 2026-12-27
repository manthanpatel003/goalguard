# Changelog

All notable changes, newest first. What a version means for someone using it comes before what changed inside.

## 0.5.3

One more fix to website blocking, found by the same review and reproduced on a virtual phone.

### Fixed
- If the blocking service could not be reached for a moment, and the phone changed networks and came back within the
  next minute, website blocking could be paused for ten minutes on a network with nothing wrong with it. It now
  returns when that minute is over.

## 0.5.2

One small fix to website blocking, found by a review of 0.5.1 after it was published.

### Fixed
- A network joined in the seconds before the screen was switched on could lose website blocking for about a minute,
  when it was slow to show that it has internet. With the screen on it now gets the usual twenty seconds.
- Release notes no longer break lines in the middle of a sentence, and say how to update only once.

## 0.5.1

Fixes from independent reviews of 0.5.0, each one checked on a virtual phone, and a much smaller download.

### Fixed

**The limit and the reminder**
- The warning screen could still be showing after the break was over. It now closes itself.
- Switching off usage access quietly ended the limit. GoalGuard now tells you with a notification, and Home says it.
- Instagram left open across 3 AM started a new session at 3 AM. It is now one session, so the break comes when it
  should.
- A full day read at the stroke of 3 AM could lock the new day as well.
- "Used" and "Left" for today now add up to the daily limit, on the phone and on the laptop.
- On a new install, the "GoalGuard is watching your limits" notification never appeared, because it was posted before
  notifications were allowed. It now appears as soon as you allow them.
- If Android refuses to start GoalGuard in the background, it says "GoalGuard has stopped" instead of failing
  silently. A phone that was set up from the terminal is told as well.
- Turning website blocking on from the laptop while Accessibility access did the work, or leaving Full lock, could
  leave nothing counting on a phone that may close GoalGuard in the background. The hand-over now happens before the
  old way is given up, and the limit keeps running at the next strength down.
- The widgets show the new day at 3 AM even when GoalGuard was closed.
- After the phone was switched off suddenly, today's bar in the 7-day chart and in the weekly widget could show less
  than Today. They now agree.
- The today widget's last line was cut off at its narrowest size. It now shrinks to fit.
- Where the reminder may not open over Instagram, its notification goes away when the break is over.
- A second tap on Back could leave an empty screen.
- "Your phone is on silent" under the voice button stayed after one try.

**Website blocking**
- When blocking had stepped aside on a network, for a sign-in page or a weak signal, it stayed off for up to ten
  minutes after the internet was back. It now returns a few seconds after the internet, though not within a minute of
  its going: for that long Android does not check the blocking service again, and a try would fail on any network.
- On a network that refuses private DNS, the internet dropped for twenty seconds every ten minutes. Tries are now
  shorter, and rarer each time: after ten minutes, twenty, forty, then once an hour. A weak signal is not mistaken
  for such a network, and neither is a blocking service that could not be reached for a moment.
- What GoalGuard has learned about a network is kept while the phone moves between Wi-Fi and mobile data. Before,
  every move started from nothing, and two networks that both refuse private DNS could send blocking on and off.
- With the screen off, blocking no longer waits before it steps aside, and is tried again only when the screen is
  on. Before, a network that does not work with it could leave a sleeping phone without internet, and without its
  messages, until the phone was next used.
- Turning blocking off and on again from the laptop starts fresh. A pause that was running used to carry over.
- Removing GoalGuard could switch off a Private DNS setting you had chosen yourself. It now leaves the setting exactly
  as GoalGuard found it.
- With Accessibility blocking, an address with a second "://" in it could get a blocked page past the check, or get
  a harmless page closed.

**GoalGuard Control**
- It said "Not running" whenever the phone's screen was off.
- It said it had stopped while it was only waiting for the phone, for instance during an install that needs a tap on
  the phone.
- It no longer overwrites what you are typing when it refreshes.
- Started in the background of a terminal, it could not reach the phone.
- The keyboard focus follows the page when it changes from connecting to the live view.
- A reminder with emoji is counted the same way on the phone, on the page and in between.

### Added
- **Remove GoalGuard** in GoalGuard Control: turns website blocking off, takes back the permission to lock the screen
  and uninstalls the app, after asking.
- **Update the app on the phone** from the page, with a plain explanation when Android refuses the update, and a way
  to remove an older GoalGuard that cannot be updated.
- A start file for Mac and Linux, `goalguard-control.sh`, and `--version`.
- The page explains more of what can go wrong while connecting: phone tools that do not run, a Linux computer that
  may not use the phone yet, an app on the phone that is too old.
- "Paused on this network" on the phone and the laptop when a network does not work with website blocking.
- The reminder editor asks before throwing away words you have not saved.
- The project page has a Questions section and a preview picture for links.

### Changed
- The app download is 2.6 MB instead of 19.5 MB. Unused code is now removed from release builds.
- Settings has a **Protection** page in place of "Permissions and monitoring", and says in each lock strength what
  happens when your time is up.
- GoalGuard writes to the phone's storage only when something changes, not on every check.
- With the screen off GoalGuard waits for the screen. It used to look every five minutes whenever the phone was awake,
  for instance while charging.
- Nothing GoalGuard stores is included in Android's cloud backup or in a transfer to a new phone.
- The warning screen and Home fit at large text sizes and on short screens.
- On wide screens the side rail keeps showing where you are, and stays clear of a camera cutout.
- GoalGuard Control's zip unpacks into one folder, with the licence inside.
- Every build is checked to make sure the app still cannot use the internet.
- The guides say plainly how each lock strength can be got around, including through Android's wireless debugging.

### Updating from an earlier version
Release builds are still signed with a one-time key, so Android will not install 0.5.1 over an older GoalGuard. Start
the new GoalGuard Control and connect the phone. When the update is refused, choose **Remove GoalGuard from this
phone** on the page, then install. Set your limits and reminder again afterwards; it takes a minute.

## 0.5.0

### Added
- **GoalGuard Control**, a page on your own computer for the phone on the USB cable: live time left, limits, reminder,
  website filter with a test, lock strength, and step-by-step connecting. Local only, no account.
- **Limits** tab: your rules in plain words, the on and off rhythm, today and the last 7 days.
- **Laptop control** screen on the phone: the steps to connect, live, and the last change made from the laptop.
- Laptop commands `STATUS` and `MESSAGE`.
- Project page, contributor documents and build and release workflows.

### Changed
- One look for the phone app and the laptop page. Bars always show what is left: five for a session, one block per
  session for the day, seven for the week, three for lock strength.
- Home shows the break or the end of the day as its own state, with when Instagram opens again.
- Settings is grouped by purpose. Permissions and monitoring starts with how strong the lock is.
- The warning screen says when the wait ends, and long reminders keep their paragraphs.
- The today widget draws one block per session.
- The step that was called "Instant lock" is now "Website blocking", which is what it switches on. The Websites page
  points to the laptop first and offers Accessibility access as the other way.
- A day over the limit is marked in the week chart.

## 0.4.1
- A new day starts at 3 AM.

## 0.4.0
- Website filter through Private DNS and screen lock as device admin, so Accessibility access is no longer needed.

## Earlier
- Instagram limits per day and per session with breaks, the warning screen with pictures, widgets, Device Owner mode,
  limits changed only from the laptop.
