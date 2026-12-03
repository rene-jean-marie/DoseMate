# DoseMate

A dose clock for the two substances where timing actually matters. One screen tells you what you
last took, how much, how long ago, and when you may go again — with the arithmetic visible so you
can argue with it.

GBL is the priority, because its window closes. Meth gets the same card, minus the urgency.

## The idea

- **Last dose, and how long ago.** Never "was that 40 minutes or two hours?" again.
- **When the next one is fine.** Window 1h → 1h30m. Amber at one hour, red at ninety minutes.
- **Stacking, because that is where the trouble is.** The clock anchors on the newest unsettled
  dose, shows how much is still active, and pushes the target out while the last one is still
  climbing.
- **Logging is one tap.** "Same again" repeats the last amount. Anything else is a spinner that
  starts at your usual.

It describes; it does not advise. No accounts, no scores, no internet permission.

## Model

Every dose carries a route, and every route has an absorption shape
(`clock/RouteTimings.kt`): onset, expected peak, settled, active. The clock is a pure function of
the logged doses and the current time (`clock/ClockEngine.kt`), which is why it is unit-tested.

| | GBL (oral, diluted) | Meth (booty bump) | Meth (smoked) |
|---|---|---|---|
| Expected peak | 35m | 20m | 10m |
| Settled after | 45m | 30m | 20m |
| Active for | 3h | 10h | 8h |

Statuses: `clear` · `waiting` · `open` · `past window` · `stacked`.

## Build

```bash
./gradlew :app:assembleDebug
./gradlew :app:testDebugUnitTest
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

`gradle.properties` pins JDK 25: the JDK 27 `jlink` cannot build the android-36 JDK image.

## State

Milestone 1: schema, route timings, stack engine, the single screen, repeat-last with undo,
long-press to delete a stack entry, seeded first run.

Milestone 2: persistent countdown notification with a one-tap log action, 4x1 widget, exact
alarms on the window opening and closing, rebuild after reboot or update.

Milestone 3: per-substance profiles in the database (window range, usual dose, default route)
with a settings sheet reachable from the card, and deterministic pattern memory — usual amount,
usual gap, week-on-week drift, and a flag when you take well over your usual.

Pattern memory is deliberately simple arithmetic, with thresholds so it never quotes a number
off one dose: five doses before a usual amount, three gaps of at least 30 minutes before a usual
gap (shorter gaps are stack pile-ups, not rhythm), and two comparable weeks before drift.

Milestone 4: history and stats screens. History lists sessions (a run of doses with no gap over
8h, midnight-crossing included) and opens one into a ladder of overlapping doses, an active-amount
curve, tonight's gaps against the window band, clear-by time, route split and autopilot count,
with per-dose time nudging and delete. Stats covers gaps inside/early/late, doses per session,
session totals, weekly median gap, dose-hour heatmap, session start drift, amount-by-position and
recovery between sessions. Every dose records how it was logged. Long-press the title or use the
button on an empty history to load demo data.

Milestone 5: CSV crossover. Reads an old PillMate `[HISTORY]` export or this app's own export,
with a review screen that shows the row count, date range and per-name substance mapping before
anything is written; unmapped names are skipped, unreadable rows are counted. Notes are carried.
Export writes the same re-importable format. Imports are additive, so the same file twice doubles
the data. A clear section deletes every dose (or every dose and the profiles) behind a
confirmation that says what is derived and lost.

`legacy/` holds the previous PillMate-based app, kept for reference and not part of the build.

## Licence

GPL-3.0-or-later, inherited from PillMate.
