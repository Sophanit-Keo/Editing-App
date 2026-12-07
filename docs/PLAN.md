# Plan: sports highlight editor for Android (video + photo)

## Goal

An Android app for editing videos and photos, built for sports.

- **Users:** athletes, parents and fans making highlight reels and photo posts for Instagram, TikTok and YouTube.
  Coaching analysis is out of scope.
- **Sports:** running, cycling and tennis. Other sports are covered by general-purpose tools such as a points
  scoreboard and custom stats.
- **Scope of the first version (MVP):** everything runs on the phone, with no accounts or servers.

## Status (December 2026)

| Milestone | State |
|---|---|
| M2 Core logic + tests | **Done.** The `:core` module and its JVM unit tests. |
| M1, M3–M9 (everything Android) | **Paused.** The build environment couldn't reach `dl.google.com`, where the Android SDK and Google's Maven repository live, so no Android code can be compiled there yet. |

### What exists
The plain-Kotlin core is its own Gradle module, `:core`, not packages inside `:app` as first sketched below. The
Android `:app` module will depend on it with `implementation(project(":core"))`. Some components were renamed while
they were built:

| Planned | Built (package `io.github.sophanitkeo.editingapp.core`) |
|---|---|
| `core/model` | `model`: `VideoProject`, `PhotoProject`, `Clip`, `OverlayItem` and its subtypes, `Look`, `CanvasSpec`, `MusicTrack`, `ExportSettings` |
| `TimelineMath` | `timeline.TimelineMath` |
| `EditOps` | `timeline.VideoEdits` (plus `timeline.OverlayFactory` for new overlays with good defaults) |
| `UndoStack` | `timeline.History` |
| `TennisScoring` reducer | `sports.TennisScore`, and `sports.ScoreTimeline` for the score at any moment |
| `StatFormatter` | `sports.StatFormatter`, `StatParser`, `StatMath`, `SportDefaults`, `SlowMotion` |
| `RaceClock` | `sports.RaceClock`, `sports.DurationFormat` |
| `ProjectRepository` (files) | `store.ProjectStore`, `store.ProjectJson`, `store.ProjectMigrations` |
| `LookMatrix` | `look.ColorMatrix`, `look.LookMatrix` |
| (new) | `render.RenderPlanner`: the project-to-composition decisions, ready for `CompositionFactory` to map onto Media3 |
| Photo geometry | `photo.PhotoGeometry`, `photo.PhotoEdits` |

Still to build, all on Android: `MediaProbe`, `SettingsRepository`, `OverlayRenderer` with fonts and icons, the
`CompositionFactory` and the preview and export pipeline, `PhotoDecoder`, `PhotoRenderer` and `SubjectMasker`, and all
the screens.

### How to resume
1. **Make the Android SDK reachable.** For the cloud environment, that means allowing `dl.google.com`
   (`maven.google.com` redirects there). Otherwise, build on a machine with Android Studio.
2. **Install the SDK packages** `platform-tools`, `platforms;android-36` and `build-tools;36.x`. Write their location
   to `local.properties`, which is gitignored.
3. **Set up the app module:**
   - Add `google()` to both repository blocks in `settings.gradle.kts`.
   - Add AGP, the Compose BOM, Media3, WorkManager, Coil, ML Kit, Robolectric and Roborazzi to
     `gradle/libs.versions.toml`, at their latest stable versions.
   - Create `:app` and include it in `settings.gradle.kts`.
4. **Check two things before building on them:**
   - `ColorMatrix.toMedia3RgbMatrix()` assumes Media3's `RgbMatrix` is a 4×4 column-major matrix applied to normalized
     `(r, g, b, 1)`, with the offsets in the fourth column. Confirm this against the Media3 sources.
   - Run the M3 timestamp probe: which presentation times Media3 passes to overlay effects for later clips and at
     changed speeds.
5. **Continue** with M1 and then M3 to M9 below.

### Build notes
- Gradle 9.9.3 through the wrapper, with its checksum pinned. Kotlin 2.5.0, kotlinx.serialization 1.13.0, JVM
  target 17. Compiler warnings fail the build.
- Run the tests with `./gradlew :core:test`.
- In the cloud environment used so far, Maven Central sometimes answers HTTP 429 because many users share one IP
  address. Running the build again is enough: Gradle caches every successful download, so each run gets further. Once
  everything is cached, `--offline` skips the network entirely.

---

## Decisions

| Area | Choice |
|---|---|
| Language and UI | Kotlin and Jetpack Compose with Material 3. A dark "broadcast" theme with a volt-green accent. |
| Video engine | AndroidX Media3: `CompositionPlayer` for live preview, `Transformer` for export and `media3-effect` for effects. It is Google's own editing stack: it uses the phone's hardware codecs and avoids FFmpeg licensing. |
| Photo engine | Android `Canvas` and `Bitmap` with a color matrix, the same filter math as video. ML Kit Subject Segmentation for background blur. |
| Structure | A plain-Kotlin `:core` module with all the editing logic, unit-tested on the JVM, and an `:app` module organized by feature. |
| Storage | One JSON file per project (kotlinx.serialization) in app storage, with a `schemaVersion`. Settings in DataStore. |
| Dependency injection and background work | A hand-written `AppContainer` instead of Hilt. Export runs in a WorkManager foreground worker with a progress notification. |
| SDK levels | minSdk 26 (Android 8.0). Target and compile SDK 36, as Google Play requires in 2026. |
| Identity (placeholders) | App name "Editing App" and application ID `io.github.sophanitkeo.editingapp`. Both can change any time before the first Play Store release. |

## MVP features

### Video (highlight reels)
- **Import:** pick videos and photos with the system Photo Picker, which needs no storage permission. The app keeps
  persistent access to each file. If a file goes missing, its clip shows a placeholder with a "Relink" action.
- **Editor layout:** the preview on top. Below it, a timeline with a fixed center playhead, pinch-to-zoom, thumbnail
  strips, overlay lanes and a music lane. Undo, redo and autosave.
- **Clip tools:** trim with handles, split at the playhead, long-press drag to reorder, duplicate, delete, and
  volume or mute.
- **Speed:** 0.25× to 4×. The panel shows the source frame rate, for example "240 fps, stays smooth down to 0.125×".
  Samsung-style slow-motion files are flattened into normal clips.
- **Instant replay:** one tap re-inserts the last few seconds (3 s by default) at 0.5× or 0.25×, with a REPLAY badge.
- **Freeze frame:** holds the frame at the playhead for a few seconds, as a still grabbed from the video. Good for
  "PB!" or "FINISH" callouts.
- **Look:** sports filter presets with an intensity slider: Vivid, Stadium Lights, Golden Hour, Dawn Run, Clay Court,
  Grass Court, Night Ride, Mono Grit, Matte and Finish Line. Also brightness, contrast, saturation, warmth, tint and
  vignette sliders.
- **Canvas:** 9:16, 4:5, 1:1 or 16:9. Fit (with bars) or fill (cropped), and a background color.
- **Music:** pick an audio file, then set the start offset, volume, fade in and out, and looping. The clips' own
  audio has a separate level.

### Sports overlays (shared by the video and photo editors)
- **Text:** bundled sports fonts under the SIL Open Font License (Bebas Neue, Oswald, Anton, Teko, Barlow Condensed)
  and the system font. Options for color, outline, shadow and a background box. Any script, such as Khmer or Thai,
  renders through font fallback.
- **Tennis scoreboard:** a TV-style corner graphic with player names and colors, sets, games, points and a server dot.
  Tap "Point A" or "Point B" at the playhead and the score updates from that moment on. A generic two-sided
  scoreboard covers other sports.
- **Stats card (running and cycling):**
  - Fields: distance, time, pace, speed, elevation gain, heart rate, power, cadence, or a custom field.
  - Units: metric or imperial.
  - Styles: a bottom bar, a card, or one big number.
  - In the MVP the values are typed in. Importing them from GPX or FIT files comes in Phase 2.
- **Race clock:** the real race time, which stays right during slow motion. It comes from each clip's recording time
  minus the race start ("gun") time, or from a time set by hand.
- **Badges and stickers:** REPLAY, SLOW-MO, PB, FINISH and WIN, plus sport icons: run, bike, tennis, trophy, timer.
- **Placement:** drag and pinch overlays on the preview. Set when they start and end with handles on the timeline.

### Photo
- **Editing:** crop (free, 1:1, 4:5, 9:16, 16:9), rotate in 90° steps and flip. The same filter presets and sliders
  as video, plus vignette. Hold to compare with the original. Undo, redo and saved drafts.
- **Focus on the athlete:** blur the background, or spotlight the athlete by dimming and desaturating everything
  else. This uses ML Kit Subject Segmentation, which Google Play services downloads on first use. Where it's not
  available, the tool is turned off with a short explanation.
- **Templates:** Race Result (race, distance, time, pace, PB), Activity Stats (a row of key stats), Tennis Match Result
  (players, set scores, WIN) and Athlete Spotlight (name, sport icon, tagline). Templates are defined as data, so new
  ones are cheap to add.

### Export and share
- **Video:**
  - Resolution: 720p or 1080p, or 4K when both the source and the phone's encoder support it.
  - Frame rate capped at 30 or 60 fps, in Standard or High quality.
  - H.264 by default, with HEVC as an option. HDR footage is converted to SDR.
  - A progress notification with a cancel button.
  - The video is saved to `Movies/Editing App`, then the share sheet opens.
- **Photo:** JPEG (with a quality setting) or PNG, up to 4096 px on the long edge. Saved to `Pictures/Editing App`,
  then the share sheet opens.

## Architecture

```
core/   (Gradle module, plain Kotlin; done)
  model/  timeline/  sports/  look/  render/  photo/  store/

app/src/main/java/io/github/sophanitkeo/editingapp/   (Android; to do)
  EditingApp.kt · AppContainer.kt · MainActivity.kt · AppNavHost.kt
  data/      ProjectRepository (wraps core's ProjectStore; filesDir/projects/<id>/project.json + cover.jpg),
             SettingsRepository, MediaProbe (duration, size, rotation, fps, audio, HDR, recording time)
  render/    OverlayRenderer (Android Canvas), FontRegistry, IconRenderer
  media/     CompositionFactory, PreviewController (CompositionPlayer), ThumbnailLoader, FrameGrabber,
             effects/ (TimelineOverlay, LiveLookMatrix)
  export/    ExportWorker, ExportRepository, MediaStoreSaver
  photo/     PhotoDecoder (downsampling + EXIF rotation), PhotoRenderer, SubjectMasker, Blur
  ui/        theme and shared components (tool bar, sliders, bottom sheets, color picker)
  feature/   home · videoeditor (screen, ViewModel, timeline/, panels/) · photoeditor · export · settings
```

Design rules:
1. **One overlay renderer for preview and export.** `OverlayRenderer.draw(canvas, items, timelineUs, size)` draws
   every overlay (text, scoreboard, stats, clock, badges) with Android Canvas.
   - In the preview, a Compose layer above the player calls it.
   - In export, a Media3 `BitmapOverlay` calls it. It redraws only when what's visible changes, alternating between
     two bitmaps.
   - What you see is what you export, and editing overlays never reloads the player.
2. **Sports events stick to their footage.** Tennis points store a clip and a source time, and race-clock settings
   are keyed by media file. Both stay right when clips are trimmed or reordered. Text overlays are placed on the
   timeline instead.
3. **The same color math for photos and video.** A look becomes one 4×5 color matrix (`look.LookMatrix`), used for:
   - the photo preview, as a Compose `ColorFilter`;
   - photo export, as a `ColorMatrixColorFilter`;
   - video, as a Media3 `RgbMatrix` that reads live values, so sliders update without rebuilding the composition.

   The vignette is drawn as a gradient overlay.
4. **One `CompositionFactory` turns a project into a Media3 `Composition`**, following the core's `RenderPlan`.
   - Each clip becomes an `EditedMediaItem` with its clipping, speed, look, volume and a `Presentation` that scales
     it to the canvas. Images get a duration and frame rate.
   - The main sequence plays the clips. An optional looping sequence plays the music.
   - A silent audio track is forced so image clips have audio, and HDR is converted to SDR.
   - Export adds the output size, a `FrameDropEffect` frame-rate cap and the encoder settings. The preview uses the
     same factory at a smaller size.
5. **How edits flow:** the editor state is an immutable `VideoProject` in a ViewModel `StateFlow`. Every edit is a
   pure function from `VideoEdits` that returns a new state. Each new state goes on the `History` and triggers a
   debounced autosave and a debounced `setComposition` on the player.

## Milestones
After each milestone, `assembleDebug`, the unit tests and lint must pass before the work is committed.

- **M1 Scaffold:**
  - Build: the app module.
  - App shell: theme, adaptive launcher icon and navigation.
  - Home screen: new video, new photo, recent projects, and sport chips (Running, Cycling, Tennis, Other).
  - A settings stub.
  - A CI workflow for build, unit tests and lint, with the APK as a downloadable artifact.
- **M2 Core logic + tests:** done (see Status).
- **M3 Media foundation:**
  - `MediaProbe`, `ThumbnailLoader`, `FrameGrabber`, `CompositionFactory` and `PreviewController`.
  - Instrumented tests in an emulator job:
    - a timestamp probe that records the presentation times Media3 gives overlay effects for the second clip of a
      sequence, at normal speed, at 0.5×, and for composition-level effects;
    - an export smoke test covering trim, speed, an overlay, a look and music.
  - Fix the overlay time mapping from the probe's results before building UI on top of it.
  - Test clips are tiny files generated with ffmpeg and stored under `androidTest/assets`.
- **M4 Video editor basics:** preview with play controls; the timeline (zoom, thumbnails, playhead, scrubbing); the
  clip tools; replay and freeze frame; undo, redo and autosave.
- **M5 Export end to end:**
  - The export sheet and the `ExportWorker`. Its foreground-service type is `mediaProcessing` on Android 15 and
    later, and `dataSync` on Android 10 to 14.
  - `Transformer` configuration, saving to MediaStore, and a result screen with sharing.
  - Asking for notification permission.
  - A first APK to try on a real phone.
- **M6 Sports overlays:**
  - `OverlayRenderer` and the fonts (OFL font files with their licenses bundled).
  - The preview layer with drag and pinch, and overlay lanes on the timeline.
  - Panels for text, the tennis and generic scoreboards, the stats card, the race clock and badges.
  - Export support for all of them.
- **M7 Look, canvas and music:** filter presets and live adjustments, vignette, canvas ratio and fit or fill, the
  music track and clip volume.
- **M8 Photo editor:** decoder, crop, rotate and flip, look, text and badges, the four templates, Focus (ML Kit),
  export and drafts.
- **M9 Polish:**
  - Error and empty states: missing media, no Google Play services, low storage, unsupported codecs.
  - A licenses screen, and a README with screenshots.
  - A final full check on a phone.

## Verification
- **JVM unit tests:** edge cases of timeline edits (split, trim, speed, replay, freeze), tennis scoring (deuce,
  tiebreaks, match tiebreak, no-ad), stat formatting and units, the race clock across speed changes, JSON round trips
  including unknown fields, and the render plan. These exist for `:core` today.
- **Robolectric and Roborazzi on the JVM:** reference images of every overlay and template, of `PhotoRenderer` output
  (filters, crop, vignette), and of the main screens: home, both editors with a fake preview, and the export sheet.
- **CI:** build, unit tests, lint and the debug APK as an artifact. An emulator job (API 34, x86_64) runs the Media3
  timestamp probe and real exports, then checks the output's duration, resolution, frame rate and audio track with
  `MediaMetadataRetriever` and `MediaExtractor`.
- **On a phone, with `app-debug.apk`:**
  - Video: import 4K/HDR and 120/240 fps clips; try replay and freeze frame; score tennis points; add a stats card
    and the race clock; apply a filter and music; export 1080p 9:16 and share it to Instagram.
  - Photo: crop to 4:5, apply the Race Result template and background blur, then export.

## Risks and mitigations
- **No device or emulator in the build container:** video behavior is checked by the CI emulator tests and on a real
  phone. Expect a round of fixes after the first test on a phone.
- **Media3 API changes and unclear timing behavior:** check them against the Media3 sources and the timestamp probe
  before building on them. `TimelineOverlay` keeps the time conversion in one function, so switching between the two
  possible behaviors is a one-line change.
- **`CompositionPlayer` can't preview something in the pinned version** (for example a speed change): preview that
  clip with ExoPlayer's playback speed instead. Export is unaffected.
- **ML Kit needs Google Play services:** without them, Focus is turned off with an explanation.
- **Memory:**
  - The preview renders at screen size.
  - Photo export is capped at 4096 px.
  - 4K export is offered only when the phone's encoder supports it.

## Roadmap after the MVP
- **Phase 2, power features:**
  - Import GPX, TCX and FIT activity files (from Garmin or Strava, for example) to drive live data overlays synced
    to the video: pace, speed, heart rate, power, an elevation profile, and a route trace with a moving dot. Also a
    route sticker for photos.
  - Automatic highlight suggestions from audio peaks such as ball strikes or crowd noise.
  - Transitions, cuts synced to the music's beat, and drawing or spotlights on freeze frames.
  - Side-by-side comparison, a template gallery, a logo watermark, and more languages.
- **Phase 3, release:** release signing, R8 and baseline profiles, Play Console setup (including the foreground-service
  declaration), the store listing, and optional crash reporting.
