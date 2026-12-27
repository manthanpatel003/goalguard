# Changelog

All notable changes, newest first. What a version means for someone using it comes before what changed inside.

## 0.5.1

A round of fixes after four independent reviews of 0.5.0, and a much smaller download.

### Fixed
- The warning screen could still be showing after the break was over. It now closes itself.
- Switching off usage access quietly ended the limit. GoalGuard now tells you with a notification, and Home says it.
- GoalGuard Control said "Not running" whenever the phone's screen was off.
- A second tap on Back could leave an empty screen.
- A full day read at the stroke of 3 AM could lock the new day as well.
- "Used" and "Left" for today now add up to the daily limit, on the phone and on the laptop.
- GoalGuard Control no longer overwrites what you are typing when it refreshes.
- A reminder with emoji is counted the same way on the phone, on the page and in between.
- If Android refuses to start GoalGuard in the background, it says "GoalGuard has stopped" instead of failing silently.
- After leaving Full lock, the limit keeps running at the next strength down.
- On a new install, the "GoalGuard is watching your limits" notification never appeared, because it was posted before
  notifications were allowed. It now appears as soon as you allow them.
- Removing GoalGuard could switch off a Private DNS setting you had chosen yourself. It now leaves the setting exactly
  as GoalGuard found it.
- GoalGuard Control said it had stopped while it was only waiting for the phone, for instance during an install that
  needs a tap on the phone.
- GoalGuard Control started in the background of a terminal could not reach the phone.
- In GoalGuard Control the keyboard focus now follows the page when it changes from connecting to the live view.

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
