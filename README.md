# Editing App

An Android app for editing sports videos and photos: highlight reels and photo posts for athletes, parents and fans.
It focuses on running, cycling and tennis, and works for other sports through general-purpose tools. Everything runs on
the phone, with no accounts or servers of its own. The one connection is optional: with your own Garmin Connect
personal API key, the app fetches your watch activities from Garmin to show their data over your footage.

"Editing App" and the application ID `io.github.sophanitkeo.editingapp` are placeholders until the first release.

## Status

| Part | State |
|---|---|
| Core editing logic (`:core`) | **Done and unit-tested.** Plain Kotlin with no Android dependencies. |
| App shell (`:app`) | **Done.** Home screen with recent projects and import, settings, project storage, theme, icon and navigation. |
| Media engine (Media3 preview and export) | **Built and unit-tested.** Its device tests are written and wait for a phone or the CI emulator. |
| Video editor | **Done.** Live preview, which stays smooth with photos and videos mixed; timeline with thumbnails, trim, split, reorder, speed, volume, instant replay, freeze frame, undo and redo, autosave. |
| Export | **Done.** 720p, 1080p or 4K, 30 or 60 fps, H.264 or HEVC, in the background with a progress notification. Saves to the gallery (`Movies/Editing App`), then share or open. |
| Sports overlays | **Done.** Text in five sports fonts, tennis and points scoreboards scored at the playhead, stats cards, a race clock, badges and stickers. Drag, pinch and turn them on the preview, and set when they show on the timeline. Exports draw them with the same code as the preview. |
| Looks, canvas and music | **Done.** Ten sports filters with a strength slider and six adjustments, shown live in the preview; 9:16, 4:5, 1:1 or 16:9 with fit or fill and a background color; a built-in song or one from the phone, with volume, start, repeat and fades, on its own timeline lane, and a separate level for the clips' own sound. |
| Video templates and built-in music | **Done.** Year in review, Race day and Personal best, on Home: pick up to 50 photos and videos, and the app puts them in order and cuts them on the beat of a built-in song, with titles, month names, a race clock and a finish card. Four built-in songs, two made for this app and two CC0 ones, which you can play before choosing; the video editor offers them too. |
| Transitions | **Done.** Fade, flash, zoom, whip, spin and blur, 0.2 to 2 s long. Tap the button on a cut in the timeline, or Transition on a selected clip: the preview plays a transition as soon as you pick it, and Apply to all puts it on every cut. Preview and export draw them on the GPU, in the same pass as the bars and vignettes. The templates use them for their big moments. |
| Photo editor | **Done.** Crop to a fixed shape or freely, turn and flip; the same filters and adjustments as video, plus vignette; Focus, which blurs the background or spotlights the athlete (found on the phone by ML Kit); four templates (race result, activity stats, match result, athlete spotlight); text, scores, stats, stickers and other photos; a Layers list to reorder, hide and lock them; hold to compare; undo, redo and autosave. Exports a JPEG or PNG of up to 4096 px to the gallery (`Pictures/Editing App`), then share or open. |
| When things go wrong | **Done.** Clips, songs and photos whose files were moved or deleted are marked, the rest still plays, and Relink picks the file again; a photo added on a photo that's gone says so, and Replace picks another. The preview tells a missing file from a clip this phone can't decode, with Try again. A full phone gets a message instead of a crash, and export checks for room first. Without Google Play services, Focus says why it's off. |
| Watch data (Garmin) | **Built and unit-tested.** Link a watch activity to a video or a photo: from Garmin Connect with your own personal API key (kept encrypted on the phone), or from a FIT file. Videos get live stats that follow the footage (distance, pace, speed, heart rate, power, cadence), a route map with a moving marker, and an elevation profile; photos get the activity's totals, the stats when the photo was taken, and the route. Footage lines up by its recording time, with a one-tap fix for a camera on another time zone, the watch timer typed in on one frame, or nudges of a second. Not yet tried against Garmin Connect itself, nor on a phone. |
| Route sticker and route GIF | **Built and unit-tested.** On a photo with a watch activity: a route sticker, the route in a thin line with distance, pace and time under it and no background, in white, black or an accent color; and an animated GIF of the route drawing itself with a dot where you were, the distance and time counting up, over the photo or as the sticker alone on a see-through background for stories. Not yet tried on a phone. |
| Photos as layers | **Built and unit-tested.** Add other photos from the gallery on a photo, several at once, and move, size, turn, reorder, hide and lock them like the rest. Cut the person out of one (found on the phone by ML Kit, as Focus finds the athlete), with an outline that follows their shape; frame one with square, rounded or round corners, a border and a soft shadow; make one see-through; and crop it with the same shapes as the photo. Not yet tried on a phone. |
| Keyframes and animations | **Built and unit-tested.** Every overlay on a video can move: add keyframes at the playhead with the button by the time, move, size, turn or fade the overlay there, and it goes from one to the next linearly, easing in, easing out, smoothly, or holding until the next. Keyframes show as diamonds on the timeline. An Animate tab on each overlay gives it an animation in and out (fade, slides, pop, zoom, spin), a movement that repeats (pulse, float, swing, shake) and its opacity; the preview plays them as you pick them. Texts have more of both: see Animated text styles. Exports draw them with the same code. Not yet tried on a phone. |
| Zoom, pan and clip keyframes | **Built and unit-tested.** Zoom on a selected clip: pinch and drag the picture on the preview, or use the slider, to zoom in up to 5× and choose what's in the middle; or tap Zoom in, Zoom out or a pan for a slow camera move across the whole clip. Keyframes make it move while the clip plays, and the look and the volume get keyframes the same way: a filter that changes partway through, or sound that fades down under a moment and back up. The keyframe buttons and the diamonds on the clip work as they do for overlays. The preview follows a finger on the picture without reloading. Not yet tried on a phone. |
| Speed ramps | **Built and unit-tested.** A clip's speed can change while it plays. Tap Hero or Bullet time to slow down around the moment at the playhead and speed back up, or Fast start, Fast end, Slow finish or Montage; or add speed keyframes and set a speed at each, from 0.125× to 4×, easing from one to the next. As the speed changes, the frame under the playhead stays put. The preview and exports play the same ramp, the sound slowing down and speeding up with the picture, and the clip's bar shows its range, such as 0.3×–1×. Not yet tried on a phone. |
| Picture-in-picture | **Built and unit-tested.** Tap Layer to put another video, photo or GIF over the video, from the playhead: a video for as long as it plays, a photo for three seconds, and an animated GIF for three seconds or once through if it's longer, playing over and over in the preview and in exports. Move, size and turn it with your fingers, and give it keyframes and animations as any overlay; frame it with square, rounded or round corners and a border; set its volume. Its bar on the timeline sets when it shows, and dragging the bar's start keeps its footage where it is in the video. The preview and exports lay it over the video with Media3's compositor, under the text, scores and stats. Not yet tried on a phone. |
| Voice-over | **Built and unit-tested.** Tap Voice, then the red button: the video plays from the playhead without sound while the microphone records you over it, with a level meter, until you pause, tap Stop or the video ends. Each take goes on a lane of its own under the music, where you can drag it to another moment, set its volume or delete it, and you can record as many as you like, over each other too. The music goes down while you talk and comes back up after, unless you turn that off. The preview and exports mix the voices in with the clips' sound and the music. Not yet tried on a phone. |
| Speed | **Improved.** The APK to try is the optimized build, shrunk and optimized by R8, which runs much faster than the debug build, and it tells the phone to compile the app's own code ahead of time. While the video plays, the editor draws again only what changes: the overlays when they look different, the time ten times a second, and the timeline without measuring its labels again at every frame. Not yet tried on a phone. |
| Paused preview | **Smoother; not yet tried on a phone.** On a phone, the second fix moved a layer's picture while paused, but in steps, not smoothly. Now, while the video is paused, dragging, pinching or turning a video, photo or GIF layer follows your fingers smoothly: the editor draws the layer itself, from a copy of the paused frame, while the preview leaves it out; when you let go, the preview draws the layer in its new place, and the copy goes once that frame is on screen. As a drag starts, the layer can show at its old place for a moment, until the preview has drawn the frame without it. Looks, zoom and transitions changed while paused show too. |
| Easier editing | **Built and unit-tested.** The video editor's tools sit in two rows, so nearly all of them show at once. The preview holds still while you work: an open panel doesn't get shorter as you go through its tabs, and notes such as "Grabbing the frame…" show over the picture instead of pushing it around. Pull a corner of a text, sticker or layer with one finger to size and turn it; tap a text that's already selected to change its words; and tap Duplicate in its panel for a copy beside it. Bars dragged on the timeline catch on the playhead, on cuts and on each other's ends, with a line where they caught and a small buzz. Not yet tried on a phone. |
| Animated text styles | **Built and unit-tested.** Tap a text and its panel opens on Styles: 16 ready-made looks, among them Neon, Slam, Fire, Gold, Glitch, Comic, Flip board and Word by word, each on a tile that does what the look does. One tap gives the text the look's font, colors, edges and animations, and the preview plays it; your words, their size and their place stay. In the Animate tab, letters and words can move on their own. They come in and go typed, wiped, rising, dropping, as bubbles, flipping, scattered, spread out, word by word, slammed down or as a glitch; and as they stay they can ride a wave, hop, jiggle, light up word by word, shine, run through the rainbow, flicker or glitch. Every font, color and edge can still be changed after; new are eight gradients in Color and a glow in Format. It works in any script: the letters of an Arabic word stay joined, and Khmer and Thai letters keep their signs. Photos get the same looks, standing still. The preview and exports draw them with the same code. Not yet tried on a phone. |
| Open-source licenses | **Done.** Settings lists every font, song, library and service the app ships, with its license. |
| Trying it on a phone | **Next.** The app hasn't run on a real phone yet: [docs/PHONE_TEST.md](docs/PHONE_TEST.md) is the checklist. |

[docs/PLAN.md](docs/PLAN.md) has the full plan and the milestones.

## Screenshots

From the screenshot tests, on a Pixel 7 profile. In the video editor, a green stand-in takes the place of the video,
which the tests can't play.

| Home | Tennis scoreboard | Looks |
|---|---|---|
| <img src="app/src/test/screenshots/home_projects.png" width="240" alt="Home: sports and recent projects"> | <img src="app/src/test/screenshots/video_editor_scoreboard.png" width="240" alt="Video editor with a tennis scoreboard scored at the playhead"> | <img src="app/src/test/screenshots/video_editor_look.png" width="240" alt="Video editor with the filters panel"> |

| Race result photo | Photo templates | Export |
|---|---|---|
| <img src="app/src/test/screenshots/photo_editor.png" width="240" alt="Photo editor with a race result"> | <img src="app/src/test/screenshots/photo_editor_templates.png" width="240" alt="Photo editor with the templates panel"> | <img src="app/src/test/screenshots/export_sheet.png" width="240" alt="Export settings"> |

| Video template | Template videos | Built-in songs |
|---|---|---|
| <img src="app/src/test/screenshots/template_sheet.png" width="240" alt="The Year in review template with its songs"> | <img src="app/src/test/screenshots/template_frames.png" width="240" alt="Moments from the three template videos: titles, months, race clock and finish cards"> | <img src="app/src/test/screenshots/song_chooser.png" width="240" alt="The song chooser with the built-in songs"> |

| Transitions | Music | Stats card |
|---|---|---|
| <img src="app/src/test/screenshots/video_editor_transition.png" width="240" alt="Video editor with the transition panel open on a cut, and a fade marked on the timeline"> | <img src="app/src/test/screenshots/video_editor_music.png" width="240" alt="Video editor with the music panel and the song on its lane"> | <img src="app/src/test/screenshots/video_editor_stats.png" width="240" alt="Video editor with a stats card over the video"> |

| Watch data over video | Linking an activity | Syncing to the watch |
|---|---|---|
| <img src="app/src/test/screenshots/overlays_activity.png" width="240" alt="Live pace, distance and heart rate, a route map with the runner's place, and an elevation profile over footage"> | <img src="app/src/test/screenshots/activity_sheet.png" width="240" alt="Garmin Connect activities on the days the footage was filmed, one marked as going on at the same time"> | <img src="app/src/test/screenshots/activity_panel_video.png" width="240" alt="The activity panel: how much footage the activity covers, and the watch timer at the playhead"> |

| Photo layers | Route sticker | Route GIF |
|---|---|---|
| <img src="app/src/test/screenshots/photo_editor_layers.png" width="240" alt="The Layers panel: the route sticker locked on top, a stats card hidden, and the photo at the bottom"> | <img src="app/src/test/screenshots/photo_editor_route_sticker.png" width="240" alt="A route sticker over the sky of a race photo, with its stats panel"> | <img src="app/src/test/screenshots/photo_export_gif.png" width="240" alt="Exporting a GIF of the route sticker alone, picking its color"> |

| Photos on a photo | A cut-out's outline | Cropping an added photo |
|---|---|---|
| <img src="app/src/test/screenshots/photo_editor_photo_layers.png" width="240" alt="A photo of a medal framed with rounded corners and a white border over the sky of a race photo, and a runner cut out of another photo in front, with the added photo's panel"> | <img src="app/src/test/screenshots/photo_editor_photo_layer_outline.png" width="240" alt="The cut-out runner selected, with its outline's width and color"> | <img src="app/src/test/screenshots/photo_editor_photo_layer_crop.png" width="240" alt="The medal photo's whole picture with a square crop box on it, and the crop shapes"> |

The frames a photo layer can have, on a checkerboard that shows where they're see-through: <img src="app/src/test/screenshots/photo_layer_frames.png" width="720" alt="The same photo plain with a shadow, with a white border, with rounded corners and a green border, in a circle, and with the runner cut out and outlined">

Three frames of a route GIF, read back from the saved file: <img src="app/src/test/screenshots/route_gif_over_photo.png" width="720" alt="The route sticker drawing itself over a photo: the start, halfway, and the finish, the distance counting up to 2.05 km">

| Keyframes | Animations | Zoom and pan |
|---|---|---|
| <img src="app/src/test/screenshots/video_editor_keyframes.png" width="240" alt="MATCH POINT selected on its second keyframe, grown and higher than at its first: diamonds on its timeline bar, and the keyframe buttons by the time"> | <img src="app/src/test/screenshots/video_editor_animate.png" width="240" alt="The Animate tab of the text's panel: In set to Pop, with Out, Loop and Opacity, a tile for each animation that moves as it does, and its length"> | <img src="app/src/test/screenshots/video_editor_framing.png" width="240" alt="The Zoom and pan panel of a photo that closes in over its three seconds: 1.3 times halfway, two diamonds on its timeline bar, and the camera moves"> |

| Text styles | Fonts |
|---|---|
| <img src="app/src/test/screenshots/video_editor_text_styles.png" width="240" alt="MATCH POINT in the Fire style over the video, glowing from yellow to red, its letters on a wave; under the timeline, the Styles tab with Edit and tiles of the ready-made looks, Fire chosen"> | <img src="app/src/test/screenshots/video_editor_text_font.png" width="240" alt="The Font tab of the text's panel, each font's name written in it, between the Styles, Animate, Color and Format tabs"> |

The 16 text styles, a moment after each has come in: <img src="app/src/test/screenshots/text_styles.png" width="720" alt="Plain, Slam, Neon, Volt, Flip board, Broadcast, Gold, Fire, Glitch, Comic, Word by word, Typewriter, Cinematic, Rainbow, Ice and Bounce, each written in its own style">

How letters and words come in, from left to right: <img src="app/src/test/screenshots/text_animations.png" width="720" alt="Six moments each of Typewriter, Wipe, Rise, Drop, Bubbles, Flip, Scatter, Spread, Word by word, Slam and Glitch, from the first letter to the whole word">

How they move while they stay: <img src="app/src/test/screenshots/text_movements.png" width="720" alt="Six moments each of Wave, Hop, Jiggle, Light up, Shine, Rainbow, Flicker and Glitch">

| Speed | Speed ramp |
|---|---|
| <img src="app/src/test/screenshots/video_editor_speed.png" width="240" alt="The Speed panel of a clip at a quarter of its speed: the slider, the speeds, the ramps, and how slow it stays smooth"> | <img src="app/src/test/screenshots/video_editor_speed_ramp.png" width="240" alt="A hero ramp on a rally: 0.3 times at the playhead, four diamonds on the clip's bar, which reads 0.3× to 1×"> |

| Picture-in-picture | Voice-over | Recording a voice-over |
|---|---|---|
| <img src="app/src/test/screenshots/video_editor_layer.png" width="240" alt="A video layer selected over the rally, top right: its box with handles (on a phone its video plays inside it), a yellow Video layer bar on the timeline, and its panel open on Volume, with Shape, Border and Animate"> | <img src="app/src/test/screenshots/video_editor_voice.png" width="240" alt="Voice 1 selected on the voice-over lane under the music: its Volume panel open, and the music's green volume dipping under both voices"> | <img src="app/src/test/screenshots/video_editor_voice_recording.png" width="240" alt="Recording a voice-over: a red bar growing on the voice-over lane from where it started to the playhead, the time recorded, a level meter and the Stop button"> |

Every reference screenshot is in [app/src/test/screenshots](app/src/test/screenshots).

## What the core does

- **Timeline:** clips play back to back on one track. The core converts between timeline time and source time, and
  handles trims, speeds from 0.1× to 4×, and speed ramps within a clip.
- **Video edits:** add, remove, duplicate, reorder, trim and split clips. Set speed, volume, look and zoom per clip.
  - *Instant replay* re-inserts the last seconds in slow motion with a REPLAY badge.
  - *Freeze frame* holds the current frame as a still.
  - Undo and redo work through an immutable history.
- **Transitions:** each clip can hand over to the next with a fade, flash, zoom, whip, spin or blur. A transition
  plays across the cut, half on each clip, so nothing moves on the timeline: overlays, score points and the music stay
  where they were. Between short clips it's shortened to fit. Splits, replays and freeze frames add plain cuts, and
  the clip still hands over at its end.
- **Overlays:** text, badges, stickers, scoreboards, stats cards and a race clock. Each has normalized placement and
  its own timing on the timeline. The core works out what every overlay shows at any moment (the score, the clock's
  time), keeps overlays on the canvas, and sorts them into timeline lanes that never overlap.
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
- **Watch activities:** reads FIT files, and the ZIP archives Garmin Connect hands them out in, into a track: the GPS
  route, distance, speed, heart rate, power, cadence and altitude second by second, with the timer's pauses.
  - Footage finds its moment in the activity from its recording time, corrected for a camera clock that's off (a
    whole time-zone shift is suggested when that's what it takes), or exactly from the watch's timer read on one
    frame. Like the race clock, the data follows slow motion, freeze frames and replays.
  - Live stats show the values at each moment of the video. The route map and elevation profile mark where the athlete
    is, and color the part already done.
  - On photos, the activity's totals, or its values when the photo was taken, fill a stats card, and the route marks
    the photo's place.
  - A route sticker shows the route with up to four totals under it. Replays run through the activity in a few
    seconds, skipping pauses: the route draws itself and its distance, time and climb count up.
- **Motion:** overlays on a video can have keyframes, each holding where the overlay is, its size, its turn and how
  solid it is, and how it eases on to the next; in between, it moves along, turning the short way round. Animations in
  and out (fade, slides, pop, zoom and spin) and movements that repeat change that as it's drawn, shrinking to fit a
  short overlay. Keyframes are added, moved and faded at the playhead; moving an overlay on the timeline takes them
  along, and dragging one of its ends leaves them where they are in the video.
- **Animated text:** a text comes apart into its letters and words, in any script. What a reader sees as one letter
  stays whole, with its accents and vowel signs, and so does an emoji; letters written joined up, as in Arabic, move
  together; and words are found in Thai, Khmer, Japanese and Chinese too, which don't put spaces between them. For
  every moment, the core says what an animation does to each letter and word: where it is, how large, how far turned,
  how solid, and whether it's lit up. They start one after another and overlap more the more there are, so a long text
  comes in as fast as a short one. What looks random is worked out, and always the same, so the preview and exports
  match. 16 ready-made looks go together with their animations, and a text's words, size and place stay as they are
  when it gets one.
- **Clip keyframes:** a clip's framing (how far it's zoomed in and what's in the middle), look and volume can each
  have keyframes. They're kept at moments of what was filmed, so they stay with it when the clip is trimmed, split
  or sped up; a photo's count from when it starts showing. Between keyframes the framing glides, a look's settings
  slide, two filters cross-fade and the volume ramps. Zooming and moving never show more of the background than the
  canvas's fit already does. A freeze frame keeps the framing and look of its moment, and a muted replay drops the
  volume keyframes.
- **Speed ramps:** a video's speed can have keyframes too, easing from one to the next in doublings, so halfway from
  0.25× to 4× is 1×. The clip plays in short spans of one speed, a thirtieth of a second of what was filmed each, as
  Media3 plays a changing speed, so its length on the timeline and every moment of it match what plays, to the
  microsecond. Keyframes, overlays tied to moments of the footage, the race clock, watch data, splits, trims and
  freeze frames all follow the ramp. Six ramps come ready-made: hero and bullet time slow down around a moment and
  speed back up, fast start and fast end, a slow finish, and a montage that goes fast and slow by turns. A ramp can't
  make a clip shorter than the shortest a clip can be, and a replay plays at its own speed.
- **Picture-in-picture layers:** a video or photo over the video that moves, turns, fades and animates as the other
  overlays do. A video layer plays the part of its file from where it starts, for no longer than the rest of the file;
  dragging its start on the timeline leaves its footage where it is in the video. At scale 1 its long edge is half the
  canvas's short edge, as a photo layer's is, and its frame can be square, rounded or round, with a border. The plan
  gives each layer the size to draw it at, no larger than its file, and where it goes at every moment, in the terms of
  Media3's compositor. A layer whose file is missing is left out until it's back.
- **Voice-overs:** recordings that stay at the moment of the video they were recorded over when clips change, and
  stop where the video ends. Takes that overlap play in tracks of their own. Under them the music goes down to 30 % in
  0.3 s and comes back up after, one dip for voices less than a second apart; the plan gives the music's volume at
  every moment, for the player and for drawing it on the timeline. A take whose file is missing is left out until
  it's back.
- **Photo layers:** a photo's overlays in drawing order, each of which can move to another place, be hidden or be
  locked in place, in one undo step. Other photos added as layers are placed a little apart when several come at once,
  cropped with the photo's own crop shapes (a circle crops square), framed or cut out to the person in them, and keep
  their frame when another photo takes their place.
- **Animated GIFs:** an encoder of its own: a palette by median cut, ordered dithering, LZW, loops, and frames that
  store only what changed, or clear themselves on a see-through background.
- **Looks:** ten sports filter presets and adjustment sliders, each built as one color matrix. Photos (Android color
  filters) and video (Media3 `RgbMatrix`) share the same matrix.
- **Render plan:** everything preview and export need is worked out in plain Kotlin before playback or export starts:
  segments, sizes, transitions, music fades, frame rate and bitrate. The Android layer then only translates it to Media3.
- **Photos:** crop with fixed or free ratios, including dragging the crop box by its edges and corners; rotate,
  flip and zoom; the transform from the decoded photo to the screen; decode plans that read only the part that's
  kept; and the export size. Four templates are plain overlays laid out to fit any crop shape, and scoreboards on
  photos show results typed in by hand.
- **Video templates:** Year in review, Race day and Personal best turn picked photos and videos into a ready-made
  project. Footage goes oldest first, and every shot lasts a whole number of beats of the song, so cuts land on the
  music and the video ends on a bar. Long videos play their middle; short ones play whole beats, a little slower if
  they must.
  - *Year in review* opens on the year, names each new month and closes with the next year.
  - *Race day* opens on the event and the date, runs the race clock from the first video, and ends on a finish card.
  - *Personal best* slows down the finish and lands it on the song's drop, with a PB card.
- **Music library:** the built-in songs with their tempo, first beat and drops, which templates cut to. Previews start
  just before a song's first drop.
- **Project files:** versioned JSON with a migration hook. Saves are atomic, and fields the app doesn't know are
  ignored.

## Project layout

```
core/                       Plain-Kotlin editing logic (JVM library)
  src/main/kotlin/io/github/sophanitkeo/editingapp/core/
    model/                  Projects, clips, looks, overlays, scoreboard, stats, race clock
    timeline/               Timeline math, video edits, undo history, overlay defaults
    sports/                 Tennis scoring, score timeline, race clock, stat formatting and parsing
    activity/               Watch activities: FIT files, tracks, routes, syncing footage, live stats
    look/                   Color matrices for filters and adjustments
    render/                 Render plan, canvas sizes, bitrates, transitions, overlay scenes, placement and motion,
                            letters and words that move on their own
    photo/                  Photo geometry, crop dragging, overlays, layers, templates and route GIFs
    gif/                    Animated GIFs: palettes, dithering, LZW, frames that store only what changed
    music/                  Built-in songs: tempo, beats and drops
    template/               Video templates: shots cut on the beat, titles, overlays and settings; text styles
    store/                  Project files: JSON, migrations, atomic saves
  src/test/kotlin/...       JVM unit tests
  src/testFixtures/kotlin/  Activity files written like a watch writes them, and a GIF reader, for the tests of both modules
app/                        The Android app (Jetpack Compose)
  src/main/java/io/github/sophanitkeo/editingapp/
    data/                   Project and settings storage, media probing, file access
    media/                  Media3 preview and export: compositions, effects, audio, frame grabs
    export/                 Background exports: the worker, the gallery, notifications, encoder choices
    garmin/                 Garmin Connect: the Personal API client, and the user's key, encrypted on the phone
    render/                 Drawing shared by preview, export and photos: overlays, fonts, icons
    photo/                  Photos: decoding, drawing, focus on the athlete (ML Kit), photo layers and their
                            cut-outs, export and route GIFs
    feature/                Screens: home, video templates, video editor, song chooser, photo editor, watch activities,
                            settings, licenses
    navigation/             Routes between screens
    ui/                     Theme and shared components
  src/main/assets/          Built-in songs and license texts
  src/main/res/raw/         GPU shaders that finish each frame: bars, vignettes and transitions
  src/test/...              Robolectric unit tests and Roborazzi screenshot tests
  src/test/screenshots/     Reference screenshots
  src/androidTest/...       Tests that run on a device or emulator
docs/PLAN.md                Product plan, architecture, milestones and status
docs/PHONE_TEST.md          Checklist for trying the app on a phone
tools/licenses/             Collects the open-source notices of Google's libraries for the licenses screen
tools/music/                Makes the built-in songs: the original ones from code, and the CC0 ones, downloaded and checked
.github/workflows/          CI: build, tests, lint, APK, and device tests on an emulator
```

## Building and testing

You need:

- JDK 17 or newer. The Gradle wrapper downloads Gradle itself.
- For the app, the Android SDK with `platforms;android-37.2` and `build-tools;37.0.0`. Android Studio installs these
  for you; otherwise set `ANDROID_HOME`, or write `sdk.dir=/path/to/sdk` to `local.properties`.

| Command | What it does |
|---|---|
| `./gradlew :core:test` | Core unit tests. Needs only the JDK. |
| `./gradlew :app:testDebugUnitTest` | App unit tests, on the JVM with Robolectric. |
| `./gradlew :app:verifyRoborazziDebug` | The same tests, also comparing screens with the reference screenshots. |
| `./gradlew :app:recordRoborazziDebug` | Updates the reference screenshots after an intended UI change. |
| `./gradlew :app:lintDebug` | Android lint. Any error fails the build. |
| `./gradlew :app:assembleDebug` | Builds `app/build/outputs/apk/debug/app-debug.apk`. |
| `./gradlew :app:assembleRelease` | Builds the optimized `app/build/outputs/apk/release/app-release.apk`, the one to try on a phone. Signed with the test key in the project, `app/test.keystore`, as the debug build is, so each build installs over the one before. A release for a store will need a key of its own. |
| `./gradlew :app:connectedDebugAndroidTest` | Tests on a connected phone or a running emulator. |

Every push runs all of these on GitHub Actions, including the device tests on an emulator. Each run keeps both APKs
as downloadable artifacts, named `app-release-apk` and `app-debug-apk`. So far, though, GitHub hasn't started any
job for this repository: it reports that the account is locked because of a billing issue.

Conventions:

- Media times are microseconds in a `Long`, as in Media3, with names ending in `Us`.
- The model is immutable. Every edit is a pure function that returns a new project, which keeps undo simple and
  makes the edits easy to test.
- Compiler warnings fail the build, in both modules.
- `:core` has no Android code, and `:app` holds no editing logic: its screens and media code translate the core's
  decisions to Android.
- Tests that type into a dialog run on Robolectric's default screen, not the Pixel 7 profile of the screenshot tests:
  there, a dialog with a focused text field never lets a test go idle.

## Fonts, music and licenses

Overlays use five fonts under the SIL Open Font License 1.1: Bebas Neue, Oswald, Anton, Teko and Barlow Condensed,
plus the phone's own font. Letters these fonts lack, such as Khmer or Thai ones, come from the phone's fonts. The font
files are Google Fonts releases, taken from the `@expo-google-fonts` npm packages; they live in
`app/src/main/res/font/`.

The built-in songs are in `app/src/main/assets/music/`. Golden Days and Victory Lap were made for this app, entirely
in code, in `tools/music/`. Elevate (by Fupi) and Bravery Run (by MintoDog) come from OpenGameArt.org, dedicated to the
public domain under CC0 1.0. [tools/music/README.md](tools/music/README.md) says how the songs are made, and what to
do when one changes or another is added.

The app shows every license it must pass on in Settings, under Open-source licenses: the fonts, the songs by others,
the libraries and Google's services. The texts are in `app/src/main/assets/licenses/`, and the list is
`feature/licenses/Notices.kt`. When a dependency is added or updated:

1. Check `./gradlew :app:dependencies --configuration releaseRuntimeClasspath` against `Notices.kt`, and add what's new.
2. If a Google Play services or ML Kit library changed, collect the notices those libraries carry again:

   ```
   ./gradlew :app:dependencies --configuration releaseRuntimeClasspath > build/release-deps.txt
   python3 tools/licenses/google_notices.py build/release-deps.txt app/src/main/assets/licenses/google-notices.txt
   ```

`NoticesTest` fails when a bundled text isn't listed, or a listed one isn't bundled.
