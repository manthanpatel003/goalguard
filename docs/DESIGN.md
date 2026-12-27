# Design system

One system for the phone app, its widgets, GoalGuard Control and the project page.

## The idea: bars

Time is drawn as bars, and **a filled bar always means "still left"**. They empty from the right.

| Bars | Mean | Where |
|---|---|---|
| Five | The minutes of one session | Home, the brand mark, the app icon, GoalGuard Control |
| One block per session | Today's allowance | Home, Limits, the today widget, GoalGuard Control |
| Seven | The last 7 days, with the limit as a dashed line | Limits, the weekly widget, GoalGuard Control |
| Three | How strong the lock is | Protection, GoalGuard Control |

Nothing else decorates the app. The largest thing on any screen is the answer to "how much time do I have".

## What comes first

Home answers, in this order: whether protection is running, time left, the one next thing to do, today, your rules.
A break and the end of the day are their own states with their own words, never an error.

## Colour

A deep green scheme in light and dark (`ui/Theme.kt`). Android's wallpaper colours are optional in Settings.

| Role | Used for |
|---|---|
| Primary | Time that is left, the main action |
| Outline | A break refilling, and past days in the week |
| Warning (amber) | Under a minute left, something needs attention |
| Error | Over the limit, failures |
| Surface steps | Grouping; there are no borders or shadows |

Meaning never rests on colour alone: a state always has words, and an icon or a shape as well. Success and warning are
separate from the scheme (`StatusColors`) so wallpaper colours cannot change what they mean. `ThemeContrastTest` holds
every text pair to 4.5:1 and every bar to 3:1.

The warning screen is the one exception. It is always black, bone white and red (`ui/BrutalArt.kt`), in both themes,
and is meant to be hard to look at.

### The same colours on the web

`laptop/control/web/tokens.css` lists every colour as `light-dark(light, dark)`, with the same values once more for
browsers that do not know `light-dark`. `TokensTest` fails the build if a value differs from `Theme.kt`, and
`docs/assets/tokens.css` must be an exact copy, which the build checks too.

## Type

The device's own font, on the phone and on the web. Display: time left, light weight, tabular figures. Headline: the
state of a screen. Title: sections. Body: explanations. Label: controls. Sentence case everywhere. Numbers that change
use tabular figures so they do not jump.

## Space and shape

Steps of 4: 4, 8, 12, 16, 24, 32, 48 (`Space`). Screen margin 24. Corners 8, 12, 20 and 28. Touch targets are at least
48 high.

## Components

| Component | Rule |
|---|---|
| `MinuteBars`, `DayStrip`, `LevelBars` | The bars above. Each has a spoken description |
| `StatusLine` | A dot or icon plus words. The dot breathes only while monitoring is running |
| `Notice` | The one thing that needs action. At most one per screen |
| `RowGroup` and `GroupRow` | A container is used only for a list of rows. An icon on a row means it opens a page |
| `GuideSteps` | Numbered steps; only the next one is open, finished ones show a tick and "Done" |
| `Fact` | A plain statement of a limit or a promise, with an icon |

Avoid making everything a card. Open layout first; a container only when things belong together or need action.

## Words

Plain and short. Say what is on and what is not. Never blame. Technical names (Private DNS, Device Owner, adb) appear
only where the owner has to find that exact word in Android or on the laptop.

## Motion

Springs for size and position, short fades for colour (`Motion`). Bars move when time changes. Tabs fade; detail pages
slide. Everything follows Android's "Remove animations" setting and the browser's reduced-motion setting.

## Layout

Below 600dp wide: a navigation bar. From 600dp: a navigation rail, and Home shows a second column with the week
instead of stretching. Text width is capped. GoalGuard Control keeps the phone's live picture on the left and what can be
changed on the right, and becomes one column on a narrow window.

## Accessibility

Large text up to 200% is checked on every screen. Headings are marked for screen readers, each row is one spoken item,
custom drawings carry descriptions, and nothing depends on a gesture.

## Kept on purpose

- **No switch in the app for the limits.** Changing them takes a cable and a laptop. That distance is the feature.
- **A destructive button looks like one.** Remove GoalGuard is the only red button, and it asks first, with the safe
  answer already in focus.
- **The name of a blocked website is never shown on Home**, because other people see that screen.
- **The warning screen is harsh.** Its owner asked it to be.
