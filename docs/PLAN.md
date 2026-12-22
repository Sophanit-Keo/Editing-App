# Plan: sports highlight editor for Android (video + photo)

## Goal

An Android app for editing videos and photos, built for sports.

- **Users:** athletes, parents and fans making highlight reels and photo posts for Instagram, TikTok and YouTube.
  Coaching analysis is out of scope.
- **Sports:** running, cycling and tennis. Other sports are covered by general-purpose tools such as a points
  scoreboard and custom stats.
- **Scope of the first version (MVP):** everything runs on the phone, with no accounts or servers. Since M12 the app
  can also fetch the user's own watch activities from Garmin Connect, with a personal API key of theirs, when they ask
  it to.

## Status (December 2026)

| Milestone | State |
|---|---|
| M1 Scaffold | **Done.** The `:app` module: home screen, settings, project storage, theme, launcher icon, navigation, and CI. |
| M2 Core logic + tests | **Done.** The `:core` module and its JVM unit tests. |
| M3 Media foundation | **Built and unit-tested; the device tests haven't run yet** (see below). |
| M4 Video editor basics | **Done; unit- and screenshot-tested.** Needs a try on a phone (see below). |
| M5 Export end-to-end | **Done; unit- and screenshot-tested.** The first debug APK went out for a try on a phone. |
| M6 Sports overlays | **Done; unit- and screenshot-tested.** Needs a try on a phone, and the device tests (see below). |
| M7 Look, canvas and music | **Done; unit- and screenshot-tested.** Needs a try on a phone: live looks redraw a paused frame by seeking a millisecond away from it and back, as ExoPlayer skips a seek to where it already is (a video with layers shows it on a new player instead: see Paused preview fix); only a device can confirm it. |
| M8 Photo editor | **Done; unit- and screenshot-tested.** Needs a try on a phone: Focus depends on Google Play services downloading ML Kit's model, which only a device can show. |
| M9 Polish and handoff | **Done; unit- and screenshot-tested.** Missing files with Relink, clearer errors, the licenses screen, and a checklist for the first run on a phone: [PHONE_TEST.md](PHONE_TEST.md). That run is what's next. |
| M10 Video templates and built-in music | **Done; unit- and screenshot-tested.** Year in review, Race day and Personal best, cut on the beat of four built-in songs, and a song chooser in the editor. Needs a try on a phone: how the songs sound, and whether cuts land on the beat in the preview and in exports. |
| M11 Smooth preview and transitions | **Done; unit- and screenshot-tested.** The preview no longer stalls where photos and videos meet, and clips can hand over with six transitions. Needs a try on a phone: how smooth the preview is can only be judged there, and the transitions' shader has only run in a browser's WebGL so far. |
| M12 Watch data from Garmin | **Built; unit- and screenshot-tested.** A Garmin activity, from Garmin Connect or a FIT file, linked to a video or a photo: live stats that follow the footage, a route map with a moving marker, an elevation profile, and the activity's numbers on photos. Needs a try with a real key and on a phone: the client follows what Garmin publishes about its Personal API, but hasn't talked to Garmin yet. |
| M13 Photo layers, route sticker and route GIF | **Built; unit- and screenshot-tested.** A Layers list in the photo editor to reorder, hide and lock what's on the photo; a route sticker, the activity's route with its stats under it and nothing behind them, as running apps share an activity; and an animated GIF of the route drawing itself, over the photo or as the sticker alone on a see-through background. Needs a try on a phone: how long a GIF takes to make, and how it looks once shared. |
| M14 Photos as layers | **Built; unit- and screenshot-tested.** Other photos from the gallery, several at once, added on a photo as layers: moved, sized, turned, reordered, hidden and locked like the rest; the person cut out of one, found on the phone; a frame with square, rounded or round corners, a border or an outline, and a soft shadow; see-through; and cropped like the photo itself. Needs a try on a phone: the cut-out depends on Google Play services, as Focus does, and how fast pictures follow a slider can only be judged there. |
| M15 Keyframes and animations for video overlays | **Built; unit- and screenshot-tested.** Keyframes on any overlay of a video: where it is, its size, its turn and how solid it is, with five ways to ease from one to the next; diamonds on the timeline, and buttons by the time to add one, open it, or go to the one before or after. Animations in and out (fade, four slides, pop, zoom, spin, and typewriter for text), a movement that repeats (pulse, float, swing, shake), and opacity, in an Animate tab on every overlay's panel. Exports draw them as the preview does. Needs a try on a phone: how smooth they look as the preview plays. |
| M16 Keyframes for clips: zoom and pan, look, volume | **Built; unit- and screenshot-tested.** A Zoom tool for clips: pinch and drag the picture on the preview, a zoom slider up to 5×, and six one-tap camera moves (zoom in or out, pan left, right, up or down) over the whole clip. Keyframes for a clip's framing, look and volume, with the same buttons, easing and diamonds as overlays; the Zoom, Look and Volume panels show and set the value at the playhead. Exports draw and mix them as the preview does. Needs a try on a phone: how smooth a zoom looks as the preview plays, and how sharp a zoomed photo is. |
| M17 Speed ramps | **Built; unit- and screenshot-tested.** Speed keyframes on videos: the Speed panel sets the speed at the playhead (at its keyframe when the clip has some, else for the whole clip), with six one-tap ramps (hero, bullet time, fast start, fast end, slow finish, montage) and a way back to normal speed. The frame under the playhead stays put as the speed changes. The preview and exports play a ramp as the same spans of one speed, so timings match to the microsecond; the sound follows the speed, its pitch with it. Needs a try on a phone: how smooth a ramp looks and sounds as it plays, and whether the sound clicks where the speed changes. |
| M18 Picture-in-picture | **Built; unit- and screenshot-tested.** Videos, photos and GIFs from the gallery laid over the video, from the playhead, with the Layer tool (an animated GIF plays over and over): moved, sized, turned, keyframed and animated as any overlay; framed with square, rounded or round corners and a border; their sound mixed in at a volume of their own. Media3's compositor lays them over the main video, in the preview and in exports, each in a track of its own. Needs a try on a phone: whether a phone plays the main video and a layer at once smoothly, and whether exports place the layers exactly where the preview does. |
| M19 Voice-over | **Built; unit- and screenshot-tested.** Voice-overs recorded in the video editor with the Voice tool: the video plays from the playhead without sound while the microphone records, until it's paused, stopped or at its end. Each take sits where it was recorded on a lane under the music, to drag, set the volume of or delete; takes can overlap. The music dips under voices unless that's turned off. The preview and exports mix them in, each in a sound track of its own. Needs a try on a phone: whether a voice lines up with the picture it was recorded over, and how the dip sounds. |
| Performance | **Built; unit- and screenshot-tested.** The APK to try is now the optimized build: shrunk and optimized by R8, not debuggable, carrying baseline profiles (the libraries' and, since Easier editing, one that covers the app's own code, for the phone to compile it ahead of time), and signed with a test key that's part of the project, so it installs over any other test build, whichever computer made it. While the video plays, the editor draws again only what changes: the overlays when they look different, the time ten times a second, and the timeline without measuring its labels again at every frame. Needs a try on a phone: whether playback, scrolling and editing feel smooth. |
| Paused preview fix | **Built in three steps; unit-tested.** A paused preview draws its frame again when a layer moves, or a look, framing or transition changes. It used to seek to where it was, which ExoPlayer skips. The first fix seeks a millisecond away and back, which is enough for a video without layers, but on a phone a moved layer's picture still stayed where it was. With layers, Media3's compositor (`MultipleInputVideoGraph`, in 1.11.1 and still in 1.12) keeps the frames it has already made through a seek, each with the layers where they were when it was made, and a paused player goes on showing them. So a paused video with layers now shows its frame again on a new player, at the same moment: while a finger moves a layer, each time the last new player has shown its frame (at most every 250 ms), and once more when the finger lifts. Each new layered composition gets a new player too (after a layer's shape or border changes, or a trim), and so does a paused seek outside scrubbing. On a phone this moved the picture, but in steps. So the third step makes paused dragging smooth: as fingers start moving a video, photo or GIF layer over a paused frame, the editor copies the frame on screen (`PixelCopy`), the preview leaves that layer out of its frames, and the editor draws the layer's pixels from the copy under the overlays, where the fingers put it, as often as the screen draws. When the fingers let go, the layer goes back into the frames, and the copy stays until a frame drawn after that is on screen: the controller counts the frames it asks for and the ones the player shows. Needs a try on a phone: whether dragging feels smooth, how long the layer shows at its old place as a drag starts, and that it doesn't jump or flicker when the fingers let go. |
| Easier editing | **Built; unit- and screenshot-tested.** What got in the way of quick edits: the tool bar was one long row, so half the tools were out of sight; the preview changed size each time a panel's tab was taller or a note appeared; sizing or turning an overlay took two fingers; changing a text's words, or making another like it, took a trip through its panel; and bars on the timeline snapped to the playhead only. Now the tools sit in two rows; an open panel never gets shorter, and notes show over the preview; one finger pulls an overlay's corner to size and turn it; a tap on a selected text opens its words; Duplicate copies an overlay; and bars snap to cuts, to each other's ends and to the playhead, with a line and a tick. Each step of a drag on the preview also takes about a third less work, measured on a computer, as the timeline and the tools aren't composed again for it. Needs a try on a phone: whether each gesture feels right under a finger. |
| M20 Animated text styles | **Built; unit- and screenshot-tested.** Sixteen ready-made looks on the first tab of a text's panel, each a tile that does what the look does; a tap gives the text its font, colors, edges and animations in one undo step, and the preview plays it. Ten more animations in and out, next to the typewriter, and eight more movements that repeat, which move letters and words on their own, break the text up or light it; the Animate tab's choices are moving tiles too, for every overlay. Gradients and a glow. Any script comes apart where a reader would take it apart. Photos get the looks without the motion. Exports draw it all with the preview's code, and draw a frame again only when something on it has changed. Needs a try on a phone: how smoothly a glowing text with many letters plays, and whether glows look the same on Android 8 to 10. |

### What exists
The plain-Kotlin core is its own Gradle module, `:core`, not packages inside `:app` as first sketched below. The
Android `:app` module depends on it with `implementation(project(":core"))`. Some components were renamed while they
were built:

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

In `:app` (package `io.github.sophanitkeo.editingapp`):

| Part | Built |
|---|---|
| App shell | `EditingApp`, `AppContainer` (hand-written dependencies), `MainActivity`, `navigation.AppNavigation` (Navigation 3) |
| Data | `data.ProjectRepository` (wraps `ProjectStore`), `SettingsRepository` (DataStore), `MediaProbe`, `MediaAccess` (persisted file access), `ProjectFactory`, `ProjectNames` |
| Screens | `feature.home` (import, recent projects, rename, delete, sport choice), `feature.settings` (units, default sport, about, licenses), `feature.licenses`, and the editors described below |
| Theme | `ui.theme`: an always-dark Material 3 theme with the volt accent, and sport icons in `ui.SportUi` |

Checked before building on it: `ColorMatrix.toMedia3RgbMatrix()` matches how Media3's `RgbMatrix` shader applies the
matrix (4×4, column-major, applied to `(r, g, b, 1)` in the input's own gamma-encoded colors, alpha kept).

The media layer (`media` package in `:app`), built in M3:

| Part | What it does |
|---|---|
| `CompositionFactory` | Maps a `RenderPlan` onto a Media3 `Composition`, the same way for preview and export: clipping, speed, volume, scaling to the canvas, looks, bars and vignette, music, HDR to SDR, and a timeline overlay. |
| `effects.FrameDecor` | A clip's bars in the background color, and its vignette, drawn once per clip. Replaced in M11 by `effects.ClipFinish`, which draws them on the GPU. |
| `effects.TimelineOverlay` | Draws a `TimelineLayer` (scores, clocks, text, from M6) over the finished frames. It redraws only when what's visible changes. |
| `audio.ConstantGain`, `audio.MusicGain` | Clip volume, and music volume with fades that follow the timeline across repeats of the song. |
| `PreviewController` | Wraps Media3's `CompositionPlayer` for the editor. |
| `VideoExporter` | Runs Media3's `Transformer` with the plan's codec and bitrate, with progress and cancelling. |
| `FrameGrabber` | Saves a video frame as a JPEG, for freeze frames. |

Two things learned from the Media3 sources:
- Media3's `DefaultGainProvider` replaces the base volume during a fade instead of scaling it, so music at half volume
  would jump to full volume while fading. `MusicGain` scales instead, and the core's `MusicPlan` works out the
  pieces and the volume at every moment.
- Music plays as explicit back-to-back pieces of the song rather than a looping sequence, so that preview and export
  match and the fade-out lands at the end of the video.

The video editor (`feature.videoeditor` in `:app`), built in M4:

| Part | What it does |
|---|---|
| `VideoEditorViewModel` | Holds the project in an undo `History`. Each edit is a core `VideoEdits` function. Drags (trim handles, sliders) change the project live and become one undo step when the finger lifts. Saves 0.8 s after the last change and when the editor closes; reloads the preview 0.25 s after the last change, so a quick series of edits costs one reload. |
| `media.ProjectPreview` | What the editor needs from the preview. `PlayerPreview` plans the project at 720p and plays it with `PreviewController`, reloading only when the plan changed. Tests use a fake. |
| `timeline.Timeline` | A fixed playhead in the middle, a ruler, and thumbnails from Coil. Drag to scrub (with fling), pinch to zoom, tap the ruler to jump. Tap a clip to select it, drag its handles to trim, long-press and drag to reorder. Thumbnails are frames on a grid of round source times, so zooming and trimming reuse loaded frames; only tiles near the screen are composed. Playback moves the strip during drawing and layout, without recomposing it. |
| `timeline.TimelineGeometry` | The timeline's pixel math, in plain Kotlin: positions, hit tests, thumbnail tiles, ruler steps, reorder slots. |
| `SpeedPanel`, `VolumePanel` | Speed from 0.125× to 4× on a slider that works in doublings and snaps to 1×, presets, and how slow the footage stays smooth at its frame rate. Clip volume with mute. |
| `EditorToolbar` | Add clips, split, replay and freeze frame; with a clip selected also speed, volume, duplicate and delete (the last clip can't be deleted). In two rows since Easier editing. |

Trimming a clip's start keeps the footage under the playhead still: the playhead moves back by as much as the clip
got shorter, so the handle follows the finger and nothing else on screen moves.

Export (`export` package in `:app`, plus the sheet in `feature.videoeditor`), built in M5:

| Part | What it does |
|---|---|
| `ExportSheet` | Resolution (720p, 1080p, and 4K when the footage is 4K and the phone's encoder can make it), 30 or 60 fps, Standard or High quality, and H.264 or HEVC when the phone has an HEVC encoder. Shows the output size, length and estimated file size. Then progress with Cancel and Hide, and the result with Share and Open. |
| `ExportQueue`, `WorkExportQueue` | Exports run in WorkManager as unique work per project (`export-<projectId>`), expedited, so they go on when the editor closes or the app leaves the screen. The editor shows the result of an export it started or saw running; older results stay in the notifications. |
| `ExportWorker` | Loads the saved project, plans it with the project's export settings, checks for room for two copies (counting cache Android can clear), renders to the cache with `VideoExporter`, copies the file into the gallery and deletes it. Runs as a foreground service: `mediaProcessing` on Android 15 and later, `dataSync` on 10 to 14. Failures carry a reason: missing project or media, decoder, encoder, storage. |
| `GallerySaver` | Saves to `Movies/Editing App`: through MediaStore with a pending entry on Android 10 and later (no permission needed), and through the public folder and the media scanner before that (with storage permission, asked for on Export). |
| `ExportNotifications` | Progress with a Cancel action; when done, a notification that opens the video, with a Share action. Notifications need permission from Android 13; the editor asks once, and exports work without it. |
| `ExportChoices` | Which settings this phone and project can use, from Media3's `EncoderUtil`. Settings outside them fall back to the nearest that works. |

Export settings belong to the project but aren't edits: changing them doesn't add an undo step, and undo doesn't
change them back (`History.map`). While the sheet shows a running export, the preview frees its decoders (phones have
only a few, and 4K footage needs several); hiding the sheet brings the preview back. The preview also prepares the
player again after a playback error, as Media3 requires, so removing a broken clip makes it play again.

Sports overlays, built in M6:

| Part | What it does |
|---|---|
| `core.render.OverlayTimeline`, `OverlayScene` | What shows over the video at any moment: the visible overlays, bottom to top, each with what changes in it (the score of a scoreboard, the time of a race clock), and the clip's badge. Two moments with equal scenes look the same, which is how preview and export know when to draw again. |
| `core.render.OverlayPlacement` | Keeps overlays on the canvas and in a sensible size (center 0–1, scale 0.2× to 5×, any turn), snaps dragged overlays to the middle lines and turns to quarter turns, and moves a new overlay fully onto the canvas. |
| `core.timeline.OverlayLanes` | Sorts overlays into timeline lanes, each in the first lane where it overlaps nothing. |
| `render.OverlayRenderer` | Draws overlays with Android's canvas, at any canvas size: text (`TextLayout`), tennis and points scoreboards (`ScoreboardLayout`), stats as a bar, a card or one big number (`StatsLayout`), the race clock (`ClockLayout`), badges and stickers (`BadgeLayout`). Layouts are kept for the scenes drawn last, so playback doesn't lay out text on every frame. `OverlayFonts` loads the five bundled fonts; `OverlayIcons` turns Material icons into canvas paths; `OverlayStrings` holds the words drawn into videos, in the app's language. |
| `feature.videoeditor.overlay.OverlayLayer` | The overlays over the preview, drawn by the same renderer at the playhead. Tap to select, drag to move, pull a corner to size and turn, or pinch and turn with two fingers; each gesture is one undo step. Playback redraws it without recomposing. |
| `media.effects.OverlayTimelineLayer` | The overlays in an export, through M3's `TimelineOverlay`: the same renderer, drawing a frame again only when its scene changed. |
| `OverlayPanel`, `OverlayDialogs` | A panel per kind of overlay in place of the tool bar. Text: words, font, color, outline, shadow, box, capitals, alignment (M20 adds ready-made styles, gradients and a glow). Scoreboard: +1 for either side at the playhead (playback can go on meanwhile), undo the last point, players' names and colors, tennis rules or a points board. Stats: values typed in the overlay's units and kept in metric, up to six stats, title, layout, units, accent. Race clock: "set the time here", a label, the format. Badges and stickers: which one, and its color. |
| `timeline.OverlayBars`, `Timeline` | Overlay lanes under the clips, a colored bar per overlay with its name, and each point of a scoreboard as a dot in the color of the side that won it. Tap a bar to select it, drag the selected bar's ends to change when it shows, long-press to move it; it snaps to the playhead, cuts and other bars' ends. Beyond four lanes, lanes get thinner rather than the timeline taller. |
| `StickerSheetContent`, `OverlayPlacer` | The sheet of badges and sport icons, and the placement of new overlays: measured as a 1080p export draws them, then moved onto the canvas if they stick out. |

Looks, canvas and music, built in M7:

| Part | What it does |
|---|---|
| `media.effects.LiveLooks`, `PreviewChange` | Live looks (`LiveLooks` became `LiveClips` in M11, and carries transitions too). In the preview, every clip's color matrix and vignette are read from `LiveLooks` on each frame instead of being fixed when the composition is built. `PreviewChange.between` compares the plan on screen with the new one: when only looks differ, `PlayerPreview.update` hands them to `LiveLooks` and redraws a paused frame (a seek a millisecond away and back, at most every 100 ms; with layers, a new player: see Paused preview fix), with no reload. Export still builds fixed effects. |
| `panels.LookPanel` | Filters as tiles that show a frame of the clip with the filter applied (a sample scene until it loads), the strength of the chosen one, and the adjustments one slider at a time; sliders snap back to "no change" near it, a dot marks the ones in use, and Reset clears one. Apply to all copies the clip's look to every clip in one step. |
| `panels.CanvasPanel` | The frame's shape (9:16 for Reels and TikTok, 4:5 for the feed, 1:1, 16:9 for YouTube), fit or fill, and the color around pictures that don't fill the frame. A new shape moves overlays back onto the canvas. |
| `panels.MusicPanel`, `timeline.MusicLane` | A song chosen with the system's file picker (no permission needed; the app keeps access). Its volume next to the clips' own sound, where in the song the video starts (in whole seconds), whether it repeats, and fades of up to 5 s; a new song keeps the old one's settings. The timeline's bottom lane shows the song with its volume over time, fades included, and a line where it repeats, or "Add music" when there's none. |
| `EditorPanel` | Speed, volume and look work on a clip: they follow the selection, and pick the clip under the playhead when none is selected. Canvas and music work on the whole project and close when a clip is selected. |

The look, canvas and music tools sit on the main tool bar; Look is also on a selected clip's tool bar. Slider drags
are one undo step each, as elsewhere.

Overlays aren't part of the `RenderPlan`, so editing them never reloads the player: the preview draws them in
Compose over the video, and only export puts them into the Media3 composition. A race clock that can't know the race
time (footage without a recording time, before it's set by hand) shows faded in the editor and is left out of videos.
New text shows for a few seconds from the playhead; scoreboards, stats and race clocks cover the whole video.

The photo editor, built in M8:

| Part | What it does |
|---|---|
| `core.photo.PhotoGeometry`, `Affine`, `CropDrag` | The photo as shown: turned in quarter turns, then mirrored, then cropped, with crop boxes in the coordinates of the photo as shown. One affine transform takes the decoded bitmap onto the canvas, for the preview and the export alike. Decode plans read only the part of the original that's kept, with no more pixels than needed. Dragging the crop box moves it, or one of its edges or corners, keeps fixed shapes and keeps it on the photo. |
| `core.photo.PhotoTemplates`, `PhotoOverlays`, `PhotoScene` | Race Result, Activity Stats, Tennis Match Result and Athlete Spotlight, as plain overlays laid out in the renderer's units (1% of the photo's short edge), so they fit a tall 9:16 crop and a wide 16:9 one alike; their words suit the photo's sport. Scoreboards on photos show results typed in by hand. |
| `photo.PhotoDecoder` | Reads photos upright, as the camera's orientation tag says, downsampled to the size needed, and only the region asked for. |
| `photo.PhotoRenderer`, `FocusPainter`, `PixelEffects` | Draws an edited photo as the preview shows it: geometry, then focus, look, vignette and overlays. The blur cuts the athlete out first and fills the gap from the background around it, so the athlete doesn't smear into a dark halo. |
| `photo.SubjectMasker` | Finds the athlete with ML Kit's subject segmentation, on the phone, as a soft mask over the whole photo. The editor looks once, when focus is first needed, and tries again every 5 s for 2 minutes while Google Play services downloads the model. Without Play services, without anyone in the photo, or after a failure (with Try again), the Focus panel says why its effects are off. |
| `photo.PhotoExporter` | Draws the photo again from the original at its export size, with the athlete's mask for focus, encodes a JPEG at the chosen quality or a PNG, and saves it to `Pictures/Editing App` with `GallerySaver`. Short of memory, it tries once more at 2048 px. |
| `PhotoEditorViewModel`, `PhotoEditorScreen` | Undo and redo, autosave 0.8 s after the last change, and the tool bar: templates, crop (turn, flip, shapes), look, focus, text, score, stats and stickers. The overlay layer, overlay panels, look panel and placer are the video editor's. Hold the compare button to see the photo without its look, focus and overlays. |
| `PhotoCanvas` | The preview: the whole photo decoded once at up to 2048 px, turned and cropped on the GPU, with its look as a color filter (the export's math). Focus works on a copy made in the background, one at a time, so slider drags stay smooth. |
| `PhotoExportSheet` | JPEG with a quality from 60 to 100, or PNG; the output size; then Open and Share, or what went wrong. |

Photo projects are saved and listed on the home screen like video projects, so a photo is a draft until it's
exported. As for video, export settings belong to the project but aren't edits.

Polish and handoff, built in M9:

| Part | What it does |
|---|---|
| `core.timeline.MissingMedia`, `VideoEdits.relink`, `VideoEditorViewModel` | Missing files in a video project. The editor checks them when the project opens, when the app comes back to the front, and when undo brings a clip back. Missing clips show as striped gaps marked Missing, and the preview plays a flat stand-in of the same length (`media.StandInImages`), so the rest still plays; a missing song is left out and marked on its lane. Relink picks the file again for every clip that played it, keeping trims as far as the new file allows, with the freeze frames taken from it and the race clock's setting for it, in one undo step. Export doesn't start while files are missing. |
| `core.photo.PhotoEdits.relink`, `PhotoEditorViewModel` | A missing photo. The editor says whether the file is gone or can't be decoded, and Relink points the whole undo history at the new file: on a photo of the same shape the crop stays, on another it starts again and templates are laid out anew. The photo is checked again when the app comes back to the front. |
| `media.PreviewProblem` | Sorts the preview's errors by what people can do about them: a file that can't be read (the editor checks its files at once), a format, size or frame rate the phone can't decode or a damaged file, or anything else. Each comes with Try again. |
| `HomeViewModel`, `SettingsRepository` | A project or a setting that can't be saved, as on a full phone, gets a message or stays as it was, instead of crashing the app. |
| `feature.licenses` | Settings, then Open-source licenses: the fonts, libraries and Google services the app ships (`Notices`). Bundled texts are laid out for a phone by `LicenseText`: lines wrapped by hand join into paragraphs, while headings, dividers and list items keep their shape. Google Play services' and ML Kit's terms open in the browser. `google-notices.txt` holds the notices Google's libraries carry, collected by `tools/licenses/google_notices.py`. |
| [PHONE_TEST.md](PHONE_TEST.md) | The checklist for the first run on a phone, starting with what only a device can show. |

Some of M9's list was already in place: export checks for room before it starts (M5), and Focus explains itself
without Google Play services (M8).

Video templates and built-in music, built in M10:

| Part | What it does |
|---|---|
| `core.music.MusicLibrary` | The four built-in songs: title, artist, where they come from, mood, length, tempo and drops. They play from the app's assets (`asset:///music/<id>.m4a`), and every song's first beat is at the start of its file, so a beat's time is simple math. Previews start two bars before the first drop. |
| `core.template.VideoTemplates` | Turns picked photos and videos into a project in a template's shape. Footage goes oldest first; files without a date keep their order, after the rest. Each shot lasts a whole number of beats: long videos play their middle, short ones play whole beats, a little slower if they must, and the last shot ends on a bar. Then the template's titles and overlays go on, in the phone's language and time zone, with 9:16 fill, a look, the song and a lower level for the clips' own sound. |
| `tools/music/` | Makes the songs: a small synthesizer in numpy and scipy renders the two original ones from code, and the two CC0 ones are downloaded and checked against pinned SHA-256s. All are brought to the same loudness and encoded to AAC with an exact edit list. [tools/music/README.md](../tools/music/README.md) has the details. |
| `media.SongPreview` | Plays a song before it's chosen, with audio focus, and stops when headphones come out, when the app goes to the background, or when the sheet closes. |
| `feature.music` | The song chooser: the built-in songs, each with play and stop, and a song from the phone. The editor's Music tool opens it. A built-in song replaces the old one with its settings kept. |
| `feature.templates`, `HomeViewModel.makeFromTemplate` | Home's Templates row, with a poster for each template drawn in its own type, and the sheet that offers its songs and picks the footage (up to 50 items, with the system photo picker). The project is made from what was picked, with access kept only to the files it uses, and opens in the editor. |
| `render.StatsLayout`, `render.FadedLayout` | Stats with no numbers yet, like a template's finish card, show faded in the editors, as an unset race clock does, and are left out of videos and saved photos. |

A smooth preview with photos and videos mixed, and transitions, built in M11:

| Part | What it does |
|---|---|
| `media.PreviewImages` | Media3 on its own decodes a photo at full size (48 MB for 12 megapixels) whenever its clip starts or the playhead moves onto it, which stalled the preview at every photo. The preview now decodes each photo once, only as large as it shows it, while the clip before it plays, and keeps it for next time. Exports still decode at full size through Media3. `PreviewController` also reads only a few seconds ahead instead of Media3's 50, which bounds how many photos are decoded ahead. |
| `media.effects.ClipFrames`, `SegmentTimes`, `LiveClips` | One list of effects for all the clips of a composition, so Media3 doesn't build them again, compiling their GPU programs, at every cut. Where clips differ, as in looks and transitions, an effect finds a frame's clip from its time, using the clip lengths Media3 works out (`CompositionFactory.presentationDurationUs`). In the preview, looks, vignettes and transitions are read live, so changing them doesn't reload the player. |
| `media.effects.ClipFinish`, `res/raw/clip_finish_*.glsl` | One GPU pass finishes every frame: the bars around a picture that doesn't fill the frame, the clip's vignette, and transitions. It replaces the vignette and bars that were drawn as a bitmap on the CPU for each frame. |
| `core.model.Transition`, `core.render.TransitionMath` | A clip's transition into the next one: fade, flash, zoom, whip, spin or blur, 0.2 to 2 s. It plays across the cut, half on each clip, strongest at the cut, so the timeline, overlays, score points and music don't move. Its length is cut to what both clips allow. |
| `VideoEdits.setTransition`, `setTransitionForAll` | One cut's transition, or every cut's. Splits, replays and freeze frames add plain cuts and leave the transition at the end of the clip it leads out of; a deleted or moved clip takes its own along, and the last clip never has one. |
| `feature.videoeditor.panels.TransitionPanel`, `timeline.Timeline` | A button on each cut of the timeline, white for a plain cut and in the accent color for a transition, whose length is marked over the two clips. It opens the panel: a tile for each transition and for none, the length, and Apply to all. A picked transition plays at once, from a little before it to a little after it. |
| `core.template.VideoTemplates` | Year in review flashes into each new month and fades into its closing shot; Race day zooms into the finish; Personal best flashes into the PB. |

The shader was checked by rendering it with WebGL in a headless browser, which showed every transition along its way,
and tests check that the program sets exactly the uniforms the shader has. Only a phone can show it on Media3.

Watch data from Garmin, built in M12:

| Part | What it does |
|---|---|
| `core.activity.FitReader`, `FitActivity` | Reads FIT files as Garmin watches write them, without Garmin's SDK: definitions and data messages, developer fields (skipped), compressed timestamps, and the scaled fields of records, sessions, events, the sport and the activity (its time-zone offset). A damaged file reads up to the damage, or fails with `ActivityFileException`; nothing in it can make the reader allocate more than the file's size. |
| `core.activity.ActivityFiles` | Opens what a user picks or Garmin hands out: a FIT file, or the ZIP archive holding one, read in memory only and within a size limit. Names the copy kept with the project, and makes the project's `ActivityLink`. |
| `core.activity.ActivityTrack` | The activity second by second: distance, speed, heart rate, power, cadence and altitude, interpolated between records, with the timer's pauses. The route and the elevation profile as shapes (`TrackShape`), simplified for drawing, and where the athlete is on them at any moment. |
| `core.activity.ActivitySync` | Where footage falls in the activity: a clip's recording time plus the link's offset, or a time set by hand for its file, as the race clock does; so the data follows slow motion, freeze frames and replays. Suggests a whole time-zone shift when the footage misses the activity by that much, and lines everything up from the watch's timer read on one frame. |
| `core.activity.ActivityStats`, `ActivityEdits` | Fields filled from the activity: live, as of a moment, or its totals. Linking keeps the sync of the activity linked before; unlinking takes the overlays that show the activity with it, in one undo step. |
| `core.model.RouteOverlay`, `StatsOverlay.source` | A route map or an elevation profile, in two colors, the part already done in the accent color; stats typed in or live from the activity. `OverlayTimeline` and `PhotoScene` work out what they show at each moment, and `render.RouteLayout` draws them. |
| `garmin.GarminClient` | Garmin Connect's Personal API with the user's own key: the key is exchanged for a short-lived token, kept in memory only; activities are listed a page at a time, for the footage's days or all; an activity's original file is downloaded, following redirects without the token, and only over HTTPS. Problems become messages people can act on, and never carry the key. |
| `garmin.AndroidGarminKeyStore` | The key, encrypted with AES-GCM under a key that never leaves the Android Keystore, in the app's no-backup folder. A key that can't be read any more counts as not saved. |
| `data.ActivityStore` | Keeps an activity's original file in its project's folder, so the project never needs the network again, and the tracks of the open projects in memory. Files nothing uses are pruned when a project opens. |
| `feature.activity` | The Watch tool in both editors: a sheet that lists Garmin activities from the days the footage was filmed, marking those going on at the time, or opens a FIT file; the key dialog; and the panels that add the data and sync it. Settings connects and disconnects Garmin. |

Photo layers, the route sticker and route GIFs, built in M13:

| Part | What it does |
|---|---|
| `core.photo.PhotoLayers`, `PhotoProject.hiddenOverlayIds`, `lockedOverlayIds` | A photo's overlays are its layers, bottom to top in drawing order. A layer can move to any place in that order, be hidden (not drawn, not picked, left out of exports) or be locked (it stays where it is, and fingers on the photo pass through it to what's under it). Each change is one undo step; deleting an overlay or unlinking an activity drops its marks. Older project files read with every layer shown and free. |
| `feature.photoeditor.LayersPanel` | The Layers tool: every layer, top first, with its kind and name, above the photo, which is always the bottom row. A row is dragged by its handle to another place, the others making room; the eye hides it and the lock locks it; a tap opens its own panel. Screen readers move rows with Move up and Move down. A locked layer, picked from the list, has a dashed frame with no corners to pull. |
| `core.model.RouteStickerOverlay`, `render.RouteStickerLayout` | The route sticker: the route's outline in a thin line, and up to four of the activity's stats in a row under it, each value over its name, all in one color (white, black or an accent) with nothing behind them. It starts with distance, pace and time for a run, and distance, climb (or speed) and time for a ride. A soft shadow keeps light colors readable on bright photos, except in a GIF of the sticker alone, whose see-through background can't keep one. Its panel picks which of the activity's stats show, the units and the color. |
| `core.activity.ActivityReplay`, `PhotoScene.of(…, replay)` | The activity replayed in a few seconds: frames evenly spaced in the watch's timer time, so pauses are skipped. At each frame a route marking the athlete and a route sticker show the way covered so far and where the athlete is; the sticker's distance, time and climb count up from zero, while averages such as the pace stay as they are. The stats keep the room their totals take, so the row doesn't move. |
| `core.gif` | GIF89a written in plain Kotlin, with no library: a palette by median cut, Bayer dithering where the photo shows, LZW compression, a loop forever, and frames that store only what changed since the one before, or that clear themselves on a see-through background. Tests read every GIF back with Java's own decoder. |
| `core.photo.PhotoGif`, `photo.RouteGifExporter` | The GIF: 61 frames, half a second at the start, the route drawing itself in three seconds, three more on the finish, then again. Over the photo it's the photo as exported, at most 1080 px on its long edge: the photo is drawn once and its layers over it in each frame, routes marking the athlete and route stickers moving. The sticker alone is the photo's top route sticker (or one made for the GIF) on a see-through background just big enough for it, in a color picked for the GIF. The export sheet offers GIF only when the linked activity has a route, says what to add when nothing would move, and counts the frames as they're drawn. |

Photos added as layers, built in M14:

| Part | What it does |
|---|---|
| `core.model.ImageOverlay`, `core.photo.ImageLayers` | A photo added on the photo: the photo picked (its address and upright size, never copied), the part of it shown, whether the person is cut out of it (and where they are, so the frame fits them), its frame's shape, a border or an outline in any overlay color, a soft shadow, and its opacity. Pure edits: photos added together are placed a little apart so each can be seen; crops take the same shapes as the photo's own, and a circle crops square; another photo in its place keeps the frame, and the crop's shape where it can. |
| `photo.LayerMasks` | The person in a layer's photo, found with ML Kit's subject segmentation, as Focus finds the athlete, then kept with the project as a PNG: found once, and read back when the project opens again or is saved, without Google Play services. |
| `photo.LayerPictures`, `photo.LayerPictureMaker` | A layer's picture: the part of its photo shown, read with just enough pixels, cut out around the person or clipped to its frame, with its border or outline (traced around the person's shape) and its shadow. |
| `feature.photoeditor.LayerPictureCache`, `render.ImageLayout` | The editor makes pictures in the background as layers are added or change, keeping the last one on screen until the next is ready, so a slider being dragged is followed as fast as pictures can be made; moving or fading a layer needs no new one. Exports and GIFs make each picture at the size it's saved, and let it go after. Until a picture is ready, the editor shows where the layer goes; saved photos leave it out. |
| `feature.photoeditor` (`ImageLayerPanel`, `LayerCropPanel`, `LayersPanel`) | Photos, in the tool bar and as Add photos in Layers, opens the photo picker for up to 10: they're added in one undo step, and the top one is selected. Its panel: Whole photo or Cut out person, Crop (on its whole photo, in the preview's place) and Replace; Shape and Shadow; Border, or Outline for a cut-out, and its color; Opacity, down to a tenth. Layers shows each photo's picture. Files that aren't photos are left out with a message; photos that went missing are told of together, once, and are read again when the app comes back to the front. |

Keyframes and animations on video overlays, built in M15:

| Part | What it does |
|---|---|
| `core.model.Motion`, `Keyframe`, `Animation`, `LoopAnimation` | How an overlay moves, saved with it: keyframes (a time from the overlay's start, where it is, its size and turn, how solid it is, and how it eases on to the next: linear, ease in, ease out, smooth or hold), an animation in and one out with their lengths, a movement it repeats and how fast, and how solid it is without keyframes. Overlays that don't move write nothing more to the project file, and older files read as overlays that don't move. Moving an overlay on the timeline takes its keyframes with it; dragging one of its ends keeps them where they are in the video. |
| `core.render.OverlayMotion` | Where an overlay is drawn at any moment: between keyframes as they ease, turning the short way round, holding the first before it and the last after it; then changed by its animations: a fade, a slide from 15% of the frame away, a pop that grows past its size and settles, a zoom, a half-turn spin, or text typing itself in, letter by letter; and a pulse, float, swing or shake that repeats. Animations in and out shrink together to fit a short overlay. |
| `core.timeline.MotionEdits` | Keyframes added at the playhead, holding the overlay where it is; moved, sized, turned or faded there (a keyframe is added if there's none); eased, removed one by one or all at once, the overlay staying where the last one held it; and animations and movements set. Each is one undo step, or one per gesture. |
| `render.OverlayRenderer`, `render.TextLayout` | Draws each overlay where its motion has it, as solid as it is then, and text only as far as it has typed, its box already there. Picking an overlay and its frame on the preview follow where it's drawn. A layout serves every frame of a move, and exports draw a frame again only when something on it has moved. |
| `feature.videoeditor` (`KeyframeTools`, `overlay.MotionTab`, the timeline) | Buttons by the time when an overlay is selected: the keyframe before, add one (or, on one, a menu to remove it, change how it eases on, or remove them all), and the keyframe after. Diamonds on the overlay bars; the selected overlay's light up at the playhead and catch it as the timeline is dragged past them. An Animate tab on every overlay's panel: In, Out, Loop and Opacity, each with its length or speed; the preview plays an animation as it's picked or let go, then shows the overlay where it has come in. |

Keyframes for clips, built in M16:

| Part | What it does |
|---|---|
| `core.model.Framing`, `Key`, `ClipKeyframes` | How a clip's picture fills the frame (a zoom of 1 to 5 and the point in the middle), and its keyframes: a track each for the framing, the look and the volume, at moments of the source, so they stay with what was filmed through trims, splits and speed changes; a photo's count from when it starts showing. Both are left out of the project file until they're used, and older files read as clips without them. |
| `core.render.ClipMotion`, `FramingMath`, `LookTrack` | A clip's framing, look and volume at any moment, easing from keyframe to keyframe and holding the first before it and the last after it. Where a framed picture lands in the frame: zooming and moving never uncover more of the background than the canvas's fit does, and a pinch keeps the point under the fingers in place. Two different filters cross-fade by mixing their color matrices. |
| `core.timeline.ClipKeyEdits`, `FramingPreset` | Keyframes added at the playhead, holding the value there; the framing, look or volume set at the playhead (at its keyframe when the track has some, else for the whole clip); eased, removed one by one or all at once, the clip keeping the value the last one gave it; the look at the playhead applied to every other clip, replacing their look keyframes; and camera moves as two keyframes, at the clip's start and end. |
| `media.effects.ClipFraming`, `ClipFrames`, `LiveClips`, `audio.KeyedGain` | Media3's Presentation replaced with one matrix per frame, which also zooms and moves the picture; it merges with the color matrix into one GPU pass. The bars of a fitted picture shrink as it zooms in. Look keyframes give each frame its colors and vignette, and volume keyframes a gain per sample after the clip's speed. In the preview, framing and looks change without a reload; a photo zoomed further than it was read is read again, sharper, when the finger lifts. |
| `feature.videoeditor` (`FramingPanel`, `FramingLayer`, `KeyframeTools`, the timeline) | Zoom in the clip tools: drag and pinch the picture on the preview, with thirds drawn while a finger is on it, and its panel: the zoom and a slider, Reset, and the camera moves, which play the clip. Zoom, Look and Volume move the playhead into the selected clip, show the keyframe buttons by the time, and set the value there; the clip's bar shows its diamonds for the open panel's property, or for all three. |

Speed ramps, built in M17:

| Part | What it does |
|---|---|
| `core.model.ClipKeyframes.speed`, `ClipProperty.SPEED` | A fourth keyframe track for videos: how fast they play, at moments of the source like the others. Photos have none, and older files read as clips without it. |
| `core.render.SpeedRamp` | How a clip with speed keyframes plays its source: in spans of one speed on a grid of a thirtieth of a second of the source, each at the speed its middle has, to a thousandth, eased in doublings; neighbors at the same speed make one span. Its length, and where each moment of the source plays, are worked out as Media3 works them out, span by span. The last ramps used are kept, as clips are measured often. |
| `core.timeline.TimelineMath`, `ClipMotion`, `VideoEdits` | Clip lengths and moments follow the ramp, so does everything built on them: keyframes, overlays tied to moments of the footage, the race clock, watch data and splits. Trims allow for the fastest part of a ramp; a replay plays at its own speed. |
| `core.timeline.ClipKeyEdits`, `SpeedRampPreset` | The speed set at the playhead, at its keyframe when the clip has some, else for the whole clip, never so fast the clip gets too short; six ramps; and back to normal speed. Each keeps overlays within a timeline that may now be shorter. |
| `media.RampSpeed`, `CompositionFactory`, `audio.KeyedGain` | A ramp handed to Media3 as a speed provider, in the preview and in exports: Media3 times the frames and the sound by its spans. Volume keyframes follow the ramp too. |
| `feature.videoeditor` (`SpeedPanel`, the timeline) | The Speed panel: the speed at the playhead, its slider and speeds, Ramps, and Reset; keyframe buttons and diamonds as for the other clip panels. Speed changes keep the frame under the playhead. On the timeline a ramped clip shows its range, its thumbnails are spaced by how fast each part plays, and trim handles follow the finger through it. |

Picture-in-picture, built in M18:

| Part | What it does |
|---|---|
| `core.model.MediaOverlay` | A video or photo over the video: its file and what's known of it, where in a video it starts, its volume, its frame's shape and border, and the place and motion every overlay has. Dragging its start keeps its footage in place; a video's can't show past the end of its file. Older files read as before. |
| `core.render.MediaLayers`, `LayerPlan` | A layer's size (its long edge half the canvas's short edge at scale 1, border included), the size to draw its frames at, no larger than its file, how its picture is framed in them, and where it goes at every moment, in the terms of Media3's compositor. The plan has a layer for each that shows, bottom to top. |
| `core.timeline` (`VideoEdits`, `OverlayFactory`, `MissingMedia`) | Adding a layer at the playhead; timing edits that keep a video layer to its file; a layer whose file is missing is left out of the preview and keeps the video from exporting, as a missing clip does. |
| `media.CompositionFactory`, `effects.LayerCompositor`, `effects.LayerFrame` | A composition with layers has a track for each: silent until it starts, then its video or photo, framed and bordered on the GPU, then silent to the end. A clear still as long as the video comes first, as Media3's compositor draws its first track on top and times the video by it. The compositor puts each layer where its motion says at each frame; the main video goes at the bottom, as it is, and the text, scores and stats over everything. |
| `media.PreviewController`, `ProjectPreview` | The preview swaps to a player that composites several videos when the first layer comes, and back when the last goes. Moving a layer or changing its keyframes shows without a reload; its shape, border, volume and timing reload the preview when the finger lifts. Media3's compositor keeps frames it has made through a seek, so a paused layered frame, a reload and a paused seek each show on a new player (see Paused preview fix). |
| `feature.videoeditor` (the Layer tool, `MediaLayerPanel`, the timeline) | Layer in the tools picks a video, photo or GIF; its panel has Volume for a video with sound, Shape, Border and Animate. Its bar on the timeline is yellow, and says so when its file is missing. |
| `core.gif.GifFile`, `GifPlayer`, `media.GifFiles`, `effects.GifOverlay` | Animated GIF layers. A GIF is read in plain Kotlin: its frames' timing (delays under 20 ms count as 100 ms, as browsers do) and, on demand, each frame's picture, with the GIF's own ways of clearing and keeping what's under each frame, and snapshots every few frames so jumping around stays quick. Probing a picture records how long an animated GIF plays; it's a GIF layer from then on, three seconds long or once through if longer. In the preview and in exports, its track is a clear still, stretched to the GIF's size, with the GIF's frame for each moment drawn over it, so it plays over and over; then it's framed and placed as any layer. A GIF that can't be read shows its first frame, as a photo. |
| `feature.videoeditor.overlay.LayerLifts`, `FrameCopies`, `ProjectPreview.liftLayer` | Smooth dragging of layers over a paused frame (see Paused preview fix): a copy of the frame on screen from the player's surface, the layer left out of the preview's frames while fingers move it, its pixels drawn from the copy where they put it, cut to its frame's shape, and the copy kept until the frame that shows the layer back is on screen. |

Voice-over, built in M19:

| Part | What it does |
|---|---|
| `core.model.VoiceOver`, `MusicTrack.duckUnderVoice` | A recording over the video: its file, where on the timeline it starts, how long it is and its volume. Voice-overs stay at their moment of the timeline, not of a clip, as they were recorded over what played there. Whether the music goes down under them, on by default. Older files read as before. |
| `core.render.VoiceMix`, `RenderPlan.voiceTracks`, `MusicPlan` | What of each voice-over plays (none past the end of the video), takes that overlap put in tracks of their own, and where the music dips: to 30 % over 0.3 s, one dip for voices less than a second apart. The music's volume at any moment includes the dips, and so do the points the timeline draws it through. |
| `core.timeline` (`VoiceEdits`, `MissingMedia`) | Adding a take, moving it within the video, its volume, deleting it, and the music's dip on or off. A take whose file is missing is left out of the preview and keeps the video from exporting. |
| `media.audio.VoiceRecorder`, `MicRecorder` | Records the microphone as AAC in an `.m4a` file in the project's folder, mono at 44.1 kHz, and says how long the take is, or that there's nothing to keep. Files no version of the project uses are deleted when it opens. |
| `media.CompositionFactory`, `PreviewController` | A sound-only track for each track of takes: silence, then a take, cut to what plays, and so on to the end. The preview can play without sound while a take records. |
| `feature.videoeditor` (the Voice tool, `VoiceRecordPanel`, `VoicePanel`, the voice-over lane) | The record button asks for the microphone the first time, seeks to the playhead, plays without sound and starts the microphone once the video plays, so the take lines up with the picture. A red bar grows on the timeline while it records. Pausing, Stop, Back or the end of the video keeps the take, in one undo step; a take too short to keep is let go. Nothing else changes while it records. A take on the lane is selected with a tap and moved with a long press; its panel sets its volume or deletes it. |

Easier editing, in the video editor:

| Part | What it does |
|---|---|
| `EditorToolbar` | Two rows of tools of one width, what you add on top and what you do at the playhead below it; with a clip selected, its tools. They fill the screen's width when they fit; when they don't, both rows scroll together and half a tool shows at the edge. |
| `VideoEditorScreen` (`BottomTools`, `WorkNote`) | Keeps the preview still: an open panel keeps the height of the tallest tab opened so far, the timeline's lanes come and go in one step, and what the editor is busy with shows in a note over the preview. |
| `overlay.OverlayLayer`, `core.render.OverlayPlacement.pulled` | One finger on a corner of the selected overlay sizes and turns it around its middle, the corner staying under the finger; a second finger turns the pull into a pinch. A tap on a text that's already selected opens its words, in the photo editor too. |
| `core.timeline.VideoEdits.duplicateOverlay` | A copy of an overlay on top, showing at the same time, a little lower or higher than the first, its keyframes and animations with it. Not for scoreboards: their points belong to one. |
| `timeline.SnapMoments`, `Timeline` | What a dragged bar or voice-over snaps to: the playhead, the cuts, the video's start and end, and where the other bars and voices start and end. A line shows where it caught, and the phone ticks. While a bar is dragged, its lanes don't shrink away under the finger. |

Animated text styles, built in M20:

| Part | What it does |
|---|---|
| `core.model` (`AnimationKind`, `LoopKind`, `TextStyle`) | The animations and movements that only text has, each with the time it usually takes; picking another keeps a length that was chosen. A second color a text fades into, and the color of its glow. Both are left out of the project file until they're used, and older files read as before. |
| `core.render.TextPieces` | Takes a text apart into letters and words, by rules of its own so it's the same on every phone. What a reader sees as one letter stays whole: with its accents and vowel signs, consonants joined below one another as in Khmer, an emoji with its skin tone or its family, a flag. Letters written joined up, as in Arabic, make one piece. Words keep their punctuation, and in scripts without spaces they're found with the phone's dictionaries. |
| `core.render.TextMotion`, `TextPose` | Where a text is in those animations at a moment, as a part of its pose, and what that does to each letter and word (moved, sized, turned, faded or lit up), to the box behind it, and to the text as a whole: wiped, broken up in strips and colors, or with light or a rainbow passing through it. Letters start one after another and overlap more the more there are, so any text takes the same time. Chance is worked out from the letter's number, so it's the same in the preview and in the export. A movement that rests, or goes in steps, leaves the pose as it is, and nothing is drawn again. |
| `core.template.TextPresets`, `TextColors` | The sixteen looks, and giving one to a text: its words, size, alignment, place, times, keyframes and opacity stay. A look counts as the text's own until something about it is changed. Colors and gradients take the outline and the glow along, and a neon sign stays one in another color. |
| `render.TextLayout`, `render.LooseText` | Draws a text in passes: glows and the shadow, the outline, the letters, and light over them. Taken apart, its letters are exactly where the layout has them, kerned and joined, in both reading directions. A see-through letter with an outline gets a layer of its own, so the outline doesn't show through it. A word too long for the canvas makes the text smaller instead of being cut in two. |
| `feature.videoeditor.overlay` (`TextPanel`, `MotionTiles`, `MotionTab`) | The text's panel: Styles, with Edit for its words in front, then Animate on videos, Font, Color and Format. Tiles drawn by the overlays' renderer that show a choice by doing it, 30 times a second and one after another; they stand still while the video plays, and where the phone's animations are turned off. Picking a look plays it on the preview, one showing of its movement included, then shows the text where it's all there. |

**Waiting on a device:** the tests in `app/src/androidTest` (`TimestampProbeTest`, `ExportSmokeTest`,
`FrameGrabberTest`, `MediaProbeDeviceTest`, `GallerySaverTest`, which saves photos as well as videos) need an emulator
or a phone. The CI job runs them, but GitHub hasn't started any job for this repository yet: it reports that the
account is locked because of a billing issue. Until then, `TimelineOverlay.timelineUsFor` assumes, from reading the
Media3 sources, that effects on the whole composition see timeline time at any clip speed, in both preview and export.
The probe checks exactly that; if it fails, that function is the one place to change.

### Build notes
- Gradle 9.9.3 through the wrapper, with its checksum pinned. Android Gradle Plugin 9.5.3, which compiles Kotlin
  itself (no separate `kotlin-android` plugin). Kotlin 2.5.0 and JVM target 17. Compiler warnings fail the build.
- SDK levels: `minSdk` 26, `targetSdk` 36, and `compileSdk` 37 with minor version 2, because the latest AndroidX
  libraries (Compose UI 1.13, for example) need the Android 17 QPR2 SDK to compile against.
- Main libraries: Compose BOM 2026.12.00, Media3 1.11.1, Navigation 3 1.2.2, Lifecycle 2.11.1, DataStore 1.3.0,
  WorkManager 2.12.0, Coil 3.6.3, ML Kit subject segmentation 16.0.0-beta1. Tests: Robolectric 4.18.1 and Roborazzi
  1.81.0. All versions live in `gradle/libs.versions.toml`.
- SDK packages: `platforms;android-37.2` and `build-tools;37.0.0`. Without Android Studio, the `android` command-line
  tool installs them: `android sdk install platform-tools platforms/android-37.2 build-tools/37.0.0`. Then point
  `sdk.dir` in `local.properties` (gitignored) or `ANDROID_HOME` at the SDK.
- Licenses: the README's "Fonts, music and licenses" says what to update when a dependency or a song changes.
- Screenshot tests render with Robolectric's native graphics. After an intended UI change, run
  `./gradlew :app:recordRoborazziDebug`, look at the new images in `app/src/test/screenshots/`, and commit them. CI
  runs `verifyRoborazziDebug`, which fails when a screen no longer matches its image, and uploads the comparison.
- Android draws the letters of an upright text on whole pixels up and down, so a letter or a text that moves slowly
  goes in steps. Turned by a thirtieth of a degree or more, it doesn't. So what's on its way is drawn turned by 0.08°
  (`GLIDING_DEGREES`), which is too little to see, and what rests is drawn upright, as sharp as ever.
- In the cloud environment used so far, Maven Central sometimes answers HTTP 429 because many users share one IP
  address. Running the build again is enough: Gradle caches every successful download, so each run gets further. If
  one file keeps failing, stop the Gradle daemon (`./gradlew --stop`) before trying again.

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
| SDK levels | minSdk 26 (Android 8.0). Target SDK 36, as Google Play requires from August 2026. Compile SDK 37.2, which the latest AndroidX libraries need. |
| Identity (placeholders) | App name "Editing App" and application ID `io.github.sophanitkeo.editingapp`. Both can change any time before the first Play Store release. |
| Watch data | Garmin Connect's Personal API, with a key each user makes for their own account, rather than Garmin's partner programs, which need an approved app and a server. The app reads the original FIT file itself, so it needs no Garmin SDK and works the same for files from other watches. The internet permission is used for nothing else. |
| Photo layers | The overlays' own order is the drawing order, so layers needed no new structure; hidden and locked layers are sets of overlay IDs next to them. Only overlays move: the photo itself stays at the bottom. |
| Animated GIFs | A GIF encoder of our own in `:core`, rather than a library: GIF is a small, stable format, and this way the palette, dithering and frame differencing suit route animations, and everything is tested on the JVM. GIFs are at most 1080 px, as stories and chats show them, which keeps them small and quick to make. |

## MVP features

### Video (highlight reels)
- **Import:** pick videos and photos with the system Photo Picker, which needs no storage permission. The app keeps
  persistent access to each file. If a file goes missing, its clip shows a placeholder with a "Relink" action.
- **Editor layout:** the preview on top. Below it, a timeline with a fixed center playhead, pinch-to-zoom, thumbnail
  strips, overlay lanes and a music lane, then two rows of tools. Undo, redo and autosave.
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
- **Placement:** drag and pinch overlays on the preview, or pull a corner with one finger. Set when they start and end
  with handles on the timeline, which snap to cuts and to other overlays. Duplicate copies one.
- **Motion (M15, video):** keyframes for where an overlay is, its size, its turn and how solid it is, with easing;
  animations in and out, typewriter text, and movements that repeat.
- **Animated text styles (M20):** ready-made looks with their own animations, letters and words that come in, go and
  move one by one, gradients and glows. On photos, the looks stand still.
- **Clip keyframes (M16, video):** zoom and pan on the preview with camera-move presets, and keyframes for a clip's
  framing, look and volume.
- **Speed ramps (M17, video):** speed keyframes on a clip, set at the playhead, and six one-tap ramps.
- **Picture-in-picture (M18, video):** videos, photos and animated GIFs laid over the video, framed and bordered, moving as
  overlays do.
- **Voice-over (M19, video):** takes recorded over the video as it plays, moved and set on a lane of their own, with
  the music dipping under them.

### Photo
- **Editing:** crop (free, 1:1, 4:5, 9:16, 16:9), rotate in 90° steps and flip. The same filter presets and sliders
  as video, plus vignette. Hold to compare with the original. Undo, redo and saved drafts.
- **Focus on the athlete:** blur the background, or spotlight the athlete by dimming and desaturating everything
  else. This uses ML Kit Subject Segmentation, which Google Play services downloads on first use. Where it's not
  available, the tool is turned off with a short explanation.
- **Templates:** Race Result (race, distance, time, pace, PB), Activity Stats (a row of key stats), Tennis Match Result
  (players, set scores, WIN) and Athlete Spotlight (name, sport icon, tagline). Templates are defined as data, so new
  ones are cheap to add.
- **Layers (M13):** a list of everything on the photo, top first, to reorder, hide or lock; the photo is the bottom row.
- **Route sticker and GIF (M13):** with a watch activity linked, its route with distance, pace and time under it and
  no background; and an animated GIF of the route drawing itself, over the photo or as the sticker alone.
- **Photos as layers (M14):** other photos from the gallery on the photo, several at once, each its own layer: the
  person cut out of it, or framed with square, rounded or round corners; a border or an outline, and a shadow;
  see-through; and cropped with the same shapes as the photo.

### Export and share
- **Video:**
  - Resolution: 720p or 1080p, or 4K when both the source and the phone's encoder support it.
  - Frame rate capped at 30 or 60 fps, in Standard or High quality.
  - H.264 by default, with HEVC as an option. HDR footage is converted to SDR.
  - A progress notification with a cancel button.
  - The video is saved to `Movies/Editing App`, then the share sheet opens.
- **Photo:** JPEG (with a quality setting) or PNG, up to 4096 px on the long edge. Saved to `Pictures/Editing App`,
  then the share sheet opens. Since M13, with an activity's route linked, an animated GIF of up to 1080 px too.

## Architecture

```
core/   (Gradle module, plain Kotlin; done)
  model/  timeline/  sports/  look/  render/  photo/  store/

app/src/main/java/io/github/sophanitkeo/editingapp/   (Android)
  EditingApp.kt · AppContainer.kt · MainActivity.kt · navigation/AppNavigation.kt
  data/      ProjectRepository (wraps core's ProjectStore; filesDir/projects/<id>/project.json + cover.jpg),
             SettingsRepository, MediaProbe (duration, size, rotation, fps, audio, HDR, recording time),
             MediaAccess, ProjectFactory, ProjectNames
  render/    OverlayRenderer (Android Canvas) and its layouts, OverlayFonts, OverlayIcons, OverlayStrings
  media/     CompositionFactory, PreviewController (CompositionPlayer), PreviewImages, ProjectPreview,
             FrameGrabber, VideoExporter, audio/,
             effects/ (TimelineOverlay, ClipFrames, ClipFinish, LiveClips, SegmentTimes)
  export/    ExportWorker, ExportQueue, GallerySaver, ExportNotifications, ExportChoices, MediaIntents
  photo/     PhotoDecoder (downsampling + EXIF rotation), PhotoRenderer, FocusPainter, PixelEffects,
             SubjectMasker (ML Kit), PhotoExporter
  ui/        theme and sport icons
  feature/   home · videoeditor (screen, ViewModel, timeline/, panels/, overlay/) · photoeditor · settings · licenses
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

- **M1 Scaffold:** done (see Status).
  - Build: the app module.
  - App shell: theme, adaptive launcher icon and navigation.
  - Home screen: new video, new photo, recent projects, and sport chips (Running, Cycling, Tennis, Other).
  - A settings stub.
  - A CI workflow for build, unit tests, screenshots and lint, with the APK as a downloadable artifact, plus device
    tests on an emulator.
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
- **M6 Sports overlays:** done (see Status).
  - `OverlayRenderer` and the fonts (OFL font files with their licenses bundled).
  - The preview layer with drag and pinch, and overlay lanes on the timeline.
  - Panels for text, the tennis and generic scoreboards, the stats card, the race clock and badges.
  - Export support for all of them.
- **M7 Look, canvas and music:** done (see Status). Filter presets and live adjustments, vignette, canvas ratio and
  fit or fill, the music track and clip volume.
- **M8 Photo editor:** done (see Status). Decoder, crop, rotate and flip, look, text and badges, the four templates,
  Focus (ML Kit), export and drafts.
- **M9 Polish and handoff:** done (see Status), except the run on a phone.
  - Error and empty states: missing media, no Google Play services, low storage, unsupported codecs.
  - A licenses screen, and a README with screenshots.
  - A checklist for a full check on a phone, which comes next.
- **M10 Video templates and built-in music:** done (see Status).
  - Four built-in songs, two made for the app in code and two CC0 ones, with their beats and drops.
  - The song chooser, with a preview of each song.
  - Year in review, Race day and Personal best, cut on the beat, from photos and videos picked on Home.
- **M11 Smooth preview and transitions:** done (see Status).
  - Photos decoded for the preview at the size it shows them, ahead of time; effects shared by all clips.
  - Six transitions in the core, drawn on the GPU in preview and export, with a panel and buttons on the timeline's
    cuts. The templates use them.
- **M12 Watch data from Garmin:** built (see Status); a try with a real Garmin key comes next.
  - A FIT reader and activity tracks in the core, with syncing, live stats, routes and elevation profiles.
  - The Garmin Connect client, the key kept encrypted, and the activity files kept with their projects.
  - The Watch tool in both editors, the route overlays, and Garmin in Settings.
- **M13 Photo layers, route sticker and route GIF:** built (see Status); a try on a phone comes next.
  - Layers in the core (order, hidden, locked) and the Layers panel, with dragging and screen-reader moves.
  - The route sticker, its layout and its panel, added from the Watch panel.
  - Replays of the activity, a GIF encoder in the core, and GIFs over the photo or of the sticker alone from the
    export sheet.
- **M14 Photos as layers:** built (see Status); a try on a phone comes next.
  - Photo layers in the core: placing, cropping, framing, cutting out and replacing.
  - People found in layers' photos and kept with the project; layers' pictures drawn in the editor's background, and
    at full size for exports and GIFs.
  - Photos and Add photos to pick them, the photo layer's panel and crop, and pictures in the Layers list.
- **M15 Keyframes and animations for video overlays:** built (see Status); a try on a phone comes next.
  - Motion in the core: keyframes, easing, animations in and out, repeating movements, and their edits.
  - Overlays drawn where their motion has them, in the preview and in exports, typewriter text included.
  - The keyframe buttons, diamonds on the timeline, and the Animate tab.
- **M16 Keyframes for clips: zoom and pan, the look, and the volume:** built (see Status); a try on a phone comes next.
  - Clip keyframes in the core: framing, look and volume tracks, framing limits, camera moves and their edits.
  - Framing, keyed looks and keyed volume drawn and mixed in the preview and in exports.
  - The Zoom tool and panel, gestures on the preview, and keyframe buttons and diamonds for clips.
- **M17 Speed ramps:** built (see Status); a try on a phone comes next.
  - Speed keyframes in the core: the ramp's spans, timeline math that follows them, presets and edits.
  - Ramps played by Media3 in the preview and in exports, with volume keyframes in step.
  - The Speed panel with ramps and reset, and ramped clips on the timeline.
- **M18 Picture-in-picture:** built (see Status); a try on a phone comes next.
  - Media layers in the core: the model, sizes, framing, places at every moment, timing edits and missing files.
  - Layers composited by Media3 in the preview and in exports, each in a track of its own, with their sound.
  - The Layer tool, the layer panel, and layers on the timeline.
- **M19 Voice-over:** built (see Status); a try on a phone comes next.
  - Voice-overs in the core: the model, what plays of each, tracks for takes that overlap, the music's dip, and edits.
  - Takes recorded from the microphone, and mixed in by Media3 in the preview and in exports.
  - The Voice tool, the record and voice-over panels, and the voice-over lane on the timeline.
- **Performance:** built (see Status); a try on a phone comes next.
  - The optimized build, installable for trying: R8 with names kept, and one test key for every build.
  - Playback draws again only what changes: overlays, the time, and the timeline's labels, measured once.
- **Paused preview fix:** built in three steps (see Status). On a phone the first didn't move a layer's picture; the second, a new player for a paused video with layers, moved it, but in steps; the third, smooth dragging, is next to try.
  - A paused frame drawn again for real, after a layer moves or a look changes: a seek away and back, one at a time.
  - A paused frame with layers drawn again on a new player.
  - A layer being moved over a paused frame drawn by the editor from a copy of the frame, until the preview has it.
- **GIF layers:** built (see Status, M18); a try on a phone comes next.
  - GIFs read in the core, and played as layers in the preview and in exports.
- **Easier editing:** built (see Status); a try on a phone comes next.
  - Tools in two rows, and a preview that holds still.
  - One-finger sizing and turning, a tap to change a text's words, and copies of overlays.
  - Snapping to cuts and to other bars on the timeline.
- **M20 Animated text styles:** built (see Status); a try on a phone comes next.
  - Letters and words in the core: taking any script apart, what each animation does to them, and the ready-made looks.
  - Letters drawn on their own in the preview and in exports, with glows, gradients, passing light and glitches.
  - The Styles tab, and moving tiles for styles and animations.
- **Next:** trying M12 to M20 on a phone, with [PHONE_TEST.md](PHONE_TEST.md), in the optimized build.

## Verification
- **JVM unit tests:** edge cases of timeline edits (split, trim, speed, replay, freeze), tennis scoring (deuce,
  tiebreaks, match tiebreak, no-ad), stat formatting and units, the race clock across speed changes, JSON round trips
  including unknown fields, and the render plan. These exist for `:core` today.
- **Robolectric and Roborazzi on the JVM:** reference images of every overlay and template, of `PhotoRenderer` output
  (filters, crop, vignette), and of the main screens: home, both editors with a fake preview, and the export sheet.
- **CI:** build, unit tests, lint, and both APKs as artifacts. An emulator job (API 34, x86_64) runs the Media3
  timestamp probe and real exports, then checks the output's duration, resolution, frame rate and audio track with
  `MediaMetadataRetriever` and `MediaExtractor`.
- **On a phone, with `app-release.apk`:**
  - Video: import 4K/HDR and 120/240 fps clips; try replay and freeze frame; score tennis points; add a stats card
    and the race clock; apply a filter and music; export 1080p 9:16 and share it to Instagram.
  - Photo: crop to 4:5, apply the Race Result template and background blur, then export.
  - Photo with an activity: reorder, hide and lock layers; add a route sticker; save a GIF over the photo and one of
    the sticker alone, and post them to a story.
  - Photos as layers: add three photos at once, cut the person out of one, frame another in a circle with a border,
    make one see-through, crop one, then export.
  - Keyframes: move a text across the video with three keyframes, fade a sticker out with opacity, give a title a
    typewriter animation in and a slide out, make a badge pulse, then export and compare with the preview.
  - Animated text: give a title the Neon, Fire and Flip board styles, light up a caption word by word, let a long text
    in Khmer or Thai rise letter by letter, then export and compare with the preview.
  - Clip keyframes: zoom slowly into a video with Zoom in, pan across a photo, change the filter halfway through a
    clip, dip the volume under a moment, then export and compare with the preview.
  - Speed ramps: a hero ramp on a sprint finish, bullet time on a tennis shot, a ramp made by hand with three
    keyframes, then export and compare with the preview, sound included.
  - Picture-in-picture: a reaction video in a round frame over a match point, a photo of the scoreboard that slides
    in, a layer that moves across with keyframes, then export and compare with the preview, sound included.
  - Voice-over: talk over a highlight with music under it, record a second take over part of the first, move one,
    then export and compare with the preview, listening for the voice in step with the picture and the music's dip.

## Risks and mitigations
- **No device or emulator in the build container:** video behavior is checked by the CI emulator tests and on a real
  phone. Expect a round of fixes after the first test on a phone.
- **Media3 API changes and unclear timing behavior:** check them against the Media3 sources and the timestamp probe
  before building on them. `TimelineOverlay` keeps the time conversion in one function, so switching between the two
  possible behaviors is a one-line change.
- **`CompositionPlayer` can't preview something in the pinned version** (for example a speed change): preview that
  clip with ExoPlayer's playback speed instead. Export is unaffected.
- **ML Kit needs Google Play services:** without them, Focus is turned off with an explanation, and cutting a person
  out of a photo layer says why it can't.
- **Memory:**
  - The preview renders at screen size.
  - Photo export is capped at 4096 px.
  - Photo layers are read with just the pixels they're drawn with: at most 2048 px in the editor, and the size they
    take in the saved photo when it's exported.
  - 4K export is offered only when the phone's encoder supports it.

## Roadmap after the MVP
- **Phase 2, power features:**
  - GPX and TCX activity files (from Strava, for example), next to the FIT files and Garmin Connect of M12, for the
    same live data overlays.
  - Automatic highlight suggestions from audio peaks such as ball strikes or crowd noise.
  - Drawing or spotlights on freeze frames. Templates already cut on the beat (M10); beat marks on the timeline would
    bring that to editing by hand. Transitions came in M11.
  - Side-by-side comparison, more video templates, a logo watermark, and more languages.
- **Phase 3, release:** release signing with a key of its own, kept out of the project, a baseline profile measured on
  a phone, Play Console setup (including the foreground-service declaration), the store listing, and optional crash
  reporting.
