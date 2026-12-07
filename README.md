# Editing App

An Android app for editing sports videos and photos: highlight reels and photo posts for athletes, parents and fans.
It focuses on running, cycling and tennis, and works for other sports through general-purpose tools. Everything runs on
the phone, with no accounts or servers.

"Editing App" and the application ID `io.github.sophanitkeo.editingapp` are placeholders until the first release.

## Status

| Part | State |
|---|---|
| Core editing logic (`:core`) | **Done and unit-tested.** Plain Kotlin with no Android dependencies. |
| Android app: screens, Media3 playback and export, photo rendering | **Not started.** The build environment used so far could not download the Android SDK. |

[docs/PLAN.md](docs/PLAN.md) has the full plan, the milestones and how to pick the work up again.

## What the core does

- **Timeline:** clips play back to back on one track. The core converts between timeline time and source time, and
  handles trims and speed changes from 0.1× to 4×.
- **Video edits:** add, remove, duplicate, reorder, trim and split clips. Set speed, volume and look per clip.
  - *Instant replay* re-inserts the last seconds in slow motion with a REPLAY badge.
  - *Freeze frame* holds the current frame as a still.
  - Undo and redo work through an immutable history.
- **Overlays:** text, badges, stickers, scoreboards, stats cards and a race clock. Each has normalized placement and
  its own timing on the timeline.
- **Tennis scoring:**
  - deuce and advantage, or no-ad;
  - 7-point tiebreaks, a 10-point final-set tiebreak or a match tiebreak;
  - best of 1, 3 or 5;
  - the serve order, including in tiebreaks;
  - break-point, set-point and match-point callouts.

  Points are pinned to moments in the footage, so the score stays right when clips are trimmed or reordered.
- **Race clock:** shows real race time from each clip's recording time and the start ("gun") time, or from a time set
  by hand. The clock runs slower in slow motion, stops on a freeze frame and jumps back for a replay, just as the real
  moment did.
- **Stats:** distance, time, pace, speed, elevation, heart rate, power and cadence, in metric or imperial units, with
  a parser for typed-in values.
- **Looks:** ten sports filter presets and adjustment sliders, each built as one color matrix. Photos (Android color
  filters) and video (Media3 `RgbMatrix`) share the same matrix.
- **Render plan:** everything preview and export need is worked out in plain Kotlin before playback or export starts:
  segments, sizes, music fades, frame rate and bitrate. The Android layer then only translates it to Media3.
- **Photos:** crop with fixed or free ratios, rotate, flip, zoom, and work out the export size.
- **Project files:** versioned JSON with a migration hook. Saves are atomic, and fields the app doesn't know are
  ignored.

## Project layout

```
core/                       Plain-Kotlin editing logic (JVM library)
  src/main/kotlin/io/github/sophanitkeo/editingapp/core/
    model/                  Projects, clips, looks, overlays, scoreboard, stats, race clock
    timeline/               Timeline math, video edits, undo history, overlay defaults
    sports/                 Tennis scoring, score timeline, race clock, stat formatting and parsing
    look/                   Color matrices for filters and adjustments
    render/                 Render plan, canvas sizes, export bitrates
    photo/                  Photo crop, rotation and export geometry
    store/                  Project files: JSON, migrations, atomic saves
  src/test/kotlin/...       JVM unit tests
docs/PLAN.md                Product plan, architecture, milestones and status
```

## Building and testing

You need JDK 17 or newer. The Gradle wrapper downloads Gradle itself.

```sh
./gradlew :core:test
```

The test report is written to `core/build/reports/tests/test/index.html`.

Conventions in the core:

- Media times are microseconds in a `Long`, as in Media3, with names ending in `Us`.
- The model is immutable. Every edit is a pure function that returns a new project, which keeps undo simple and
  makes the edits easy to test.
- Compiler warnings fail the build.
