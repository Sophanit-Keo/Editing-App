# Trying the app on a phone

The tests that run on the JVM can't show what only a phone can: hardware decoders and encoders, Google Play
services, real sharing to other apps. The device tests in `app/src/androidTest` haven't run yet either, because
GitHub Actions doesn't start jobs for this repository. So this checklist is the app's first real run. Items marked
**(device only)** matter most.

## What you need

- An Android phone with Android 8.0 or later. Android 10 or later is best: on older versions, saving to the gallery
  asks for storage permission.
- The APK: `app-release.apk`, the one sent with this checklist, or built with `./gradlew :app:assembleRelease`. It's
  the optimized build, which runs much faster than the debug build, `app-debug.apk`.
- Footage to edit:
  - a few sports clips, ideally one in 4K or HDR and one in slow motion (120 or 240 fps);
  - a few photos with a person in them;
  - photos and videos from different months of this year, straight from the camera so they keep their dates, and a
    few videos of one race;
  - a song file, such as an MP3 or M4A;
  - for watch data: a run or a ride recorded with GPS on a Garmin watch while you filmed a few clips and took a
    photo, the Garmin Connect account it synced to, and the activity's file: on a computer, Export Original on the
    activity's page in Garmin Connect saves a ZIP; copy it to the phone.

## Installing

1. Copy the APK to the phone, or download it there, and open it.
2. Android asks you to allow installs from the app that opened it (Files, Chrome, …). Allow it, then tap Install.
   Google Play Protect may warn that it doesn't know the developer: this is a test build, so tap "Install anyway".
3. With a computer instead: `adb install -r app-release.apk`.

Every APK is signed with the test key in the project, whichever computer builds it, so each installs over the one
before, and the projects stay. Only an app installed before December 22, 2026 has another key: uninstall it first.
That deletes its projects; what it exported stays in the gallery.

The project is public, and its test key with it: anyone could make an APK that a phone takes for a newer version of
this app. So install only those you built yourself, or got from someone you trust.

## Checklist

### Home
- [ ] The app opens on Home. Tap a sport (Running, Cycling, Tennis, Other).
- [ ] New video opens the system's photo picker, with no storage permission asked. Pick 3 to 5 clips, including the
      4K or HDR clip and the slow-motion one. The editor opens with them on the timeline.
- [ ] Back on Home, the project is listed with its length and number of clips. Rename it, then delete a test project.

### Video editor
- [ ] Play and pause. Drag the timeline to scrub, pinch it to zoom, tap the ruler to jump. Thumbnails fill in.
- [ ] **(device only)** The HDR clip's colors look normal in the preview, not washed out or too dark.
- [ ] Select the slow-motion clip, then Speed: it says what frame rate it was filmed at ("Filmed at 240 fps: stays
      smooth down to …"). Set 0.25×: it plays smoothly.
- [ ] Trim a clip with its handles, Split at the playhead, long-press and drag a clip to move it, Duplicate, Delete.
- [ ] Replay right after a good moment: a slow copy of the last seconds follows, with a REPLAY badge.
- [ ] Freeze holds the frame at the playhead.
- [ ] Undo and Redo walk through the edits. Close the project and open it again: everything is still there.
- [ ] **(device only)** Make a video of 5 or more photos and videos mixed, with large photos straight from the camera.
      Play it from the start: it doesn't stall or stutter where a photo starts or ends. Scrub onto a photo: it shows
      at once.

### Easier editing
- [ ] The tools sit in two rows. With nothing selected, swipe them: both rows move together. Select a clip: all of its
      tools show at once.
- [ ] Open a text's panel and go through its tabs: the preview gets smaller at most once or twice, for a taller tab,
      and never grows back and forth. Tap Freeze: "Grabbing the frame…" shows over the picture, which stays where it is.
- [ ] Pull a corner of a text with one finger: it grows, shrinks and turns around its middle, the corner staying under
      your finger. Put a second finger down: it goes on as a pinch. The same with a sticker, a video layer, and a
      text on a photo.
- [ ] Tap a text on the preview, then tap it again: its words can be typed. Drag it instead: it moves, and nothing
      opens.
- [ ] Duplicate, by the bin in an overlay's panel: a copy shows a little lower or higher, selected, at the same time as
      the first. One Undo takes it away. A scoreboard has no Duplicate.
- [ ] Drag the end of a text's bar near a cut, then near another bar's end, then near the playhead: it catches on each,
      with a small buzz and a bright line down the timeline. Long-press a bar and drag it: its start and its end catch
      in the same way. So do voice-overs.

### Transitions
- [ ] Each cut between two clips has a small white button on the timeline. Tap one: the Transition panel opens, and
      the cut is ringed.
- [ ] **(device only)** Tap Fade, Flash, Zoom, Whip, Spin and Blur in turn. Each plays at once, from a little before
      the cut to a little after it, then pauses. Each looks smooth, with no flicker or black frame at the cut.
- [ ] Drag Length: the band over the two clips grows and shrinks, and the transition plays again when you let go.
      On a cut next to a very short clip, the panel says the transition plays shorter.
- [ ] Apply to all, then None and Apply to all again: every cut changes, and Undo brings them back.
- [ ] Select a clip: Transition is in its tools, and greyed out on the last clip.
- [ ] **(device only)** With Fit on the canvas and a vignette on a clip, the bars and the vignette look right through
      a transition.

### Sports overlays
- [ ] Text: try the five fonts in the Font tab. Drag, pinch and turn it on the preview. Drag the ends of its bar on
      the timeline to change when it shows.
- [ ] Score, tennis: while it plays, tap +1 for each player at different moments. The score changes at those moments,
      with deuce and advantage, and the serve dot moves. Undo point works.
- [ ] Stats: type a distance and a time. The pace appears. Switch Metric and Imperial.
- [ ] Clock: Set time here on a clip. Through a slow-motion clip the clock runs slower; on a freeze frame it stops.
- [ ] Stickers: add a badge (PB, FINISH, WIN) and a sport icon.

### Keyframes and animations
- [ ] Select a text on the video. By the time under the preview are three buttons: the keyframe before, a diamond
      with a plus, and the keyframe after. Tap the diamond with a plus at the text's start: a diamond appears on its
      bar on the timeline, and the button turns into a solid diamond.
- [ ] Move the playhead a second or two on, and drag the text to the other side of the preview, bigger and turned.
      A second diamond appears there. Play: the text moves, grows and turns from one to the other, smoothly.
- [ ] Drag the timeline past a diamond: the playhead catches on it, with a small buzz. The arrows by the time go
      from one keyframe to the next.
- [ ] On a keyframe, tap the solid diamond: try Linear, Ease in, Ease out and Hold, playing each time. Hold makes the
      text jump at the next keyframe. Remove keyframe, then Remove all keyframes: the text stays where it was.
- [ ] Drag the text's bar along the timeline: its diamonds move with it. Drag one of its ends: the diamonds stay
      where they were in the video.
- [ ] Animate tab, In: each choice is a tile whose name comes in as the choice does. Tap Pop: the preview plays the text
      popping in, then stops where it's in. Try Out, which plays from a little before the text goes, and Length.
- [ ] Loop: Pulse on a badge, then Shake, and Speed. Opacity: fade a sticker to half. With keyframes, Opacity sets
      the keyframe at the playhead: fade a text out between two keyframes.
- [ ] Undo and redo each change: one step each, and one for each drag.
- [ ] **(device only)** Play a video with several moving overlays: they move smoothly, without stutter.
- [ ] **(device only)** Export it: in the video, the overlays move and fade exactly as in the preview.

### Animated text styles
- [ ] Add a text of two or three words. Its panel opens on Styles: tiles named after the looks, each doing what its look
      does. **(device only)** They move smoothly, and so does the row when you swipe it.
- [ ] Tap Slam, Neon, Flip board, Fire, Glitch and Word by word in turn. Each time the text takes on the look, the
      preview plays it, and then stops where all of the text shows. One Undo goes back to the look before.
- [ ] **(device only)** Neon, Fire and Ice have a soft glow around the letters, with no hard edges or boxes in it. Gold,
      Fire and Ice go from one color at the top of the letters to another at the bottom. On a phone with Android 8, 9
      or 10, look twice: glows may come out differently there.
- [ ] Edit, in front of the tiles, or a tap on the selected text, changes the words. The look stays.
- [ ] Color: pick another color for a Neon text: its light changes color. Pick a gradient, then a plain color again.
      Format: turn Glow, Outline, Shadow and Box on and off.
- [ ] Animate, In: Typewriter, Wipe, Rise, Drop, Bubbles, Flip, Scatter, Spread, Word by word, Slam and Glitch come
      first. Pick a few, and set the Length. Loop: Wave, Hop, Jiggle, Light up, Shine, Rainbow, Flicker and Glitch.
      Stickers and scores don't have these.
- [ ] **(device only)** Write a long text in Khmer, Thai or another script you read. Give it Rise and Bubbles in the
      Animate tab: no letter loses its signs or falls apart, and nothing jumps once the text is in. Then the Word by
      word style: its words light up one at a time.
- [ ] **(device only)** Play a glowing text of 30 letters or more with Rise and Wave: the letters move smoothly, also
      slowly, and the video under them doesn't stutter.
- [ ] **(device only)** Export a video with a Neon, a Fire, a Glitch and a Word by word text: they look and move as in
      the preview, and exporting doesn't take much longer than without them.
- [ ] On a photo, a text has the same Styles, standing still, and no Animate tab.

### Zoom, pan and clip keyframes
- [ ] Select a video clip and tap Zoom. The playhead moves into the clip if it was outside. Pinch the picture on the
      preview: it zooms in under your fingers, with thirds drawn over it. Drag it: it moves, but never shows more of
      the background than before. The zoom in the panel follows; drag its slider back to 1×.
- [ ] Tap Zoom in: the clip plays from its start, slowly closing in, then stops at its start. Try Zoom out and the
      four pans. Two diamonds appear on the clip's bar, at its start and end. Reset puts the picture back.
- [ ] With the canvas on Fit and a clip that doesn't fill it, zoom in: the bars get thinner, then go.
- [ ] Add keyframes on a clip with the diamond with a plus, a second apart, and frame the picture differently at
      each. Play: the picture glides from one to the next. Try Hold and Linear on the first.
- [ ] Split the clip between its keyframes, trim it, and speed it up: the zoom stays with the same moments of the
      video. Freeze a frame halfway: the still is framed as the video was there.
- [ ] Look with a clip selected: add a keyframe, move the playhead, add another and pick a different filter. Play:
      the colors cross-fade between them. Apply to all gives every other clip the look at the playhead, and this
      clip keeps its keyframes.
- [ ] Volume: add a keyframe, then a second at half a second on with the volume down, and a third back up. Play: the
      sound dips and comes back without clicks. Mute sets the keyframe at the playhead to silent.
- [ ] Undo and redo: one step for each slider drag, pinch or drag on the preview, and camera move.
- [ ] **(device only)** Zoom a photo to 3× or more and lift your finger: within a moment it turns sharp again.
- [ ] **(device only)** Play a clip that zooms and pans while its look changes: smooth, without stutter. Export it:
      the zoom, look and volume change exactly as in the preview.

### Speed ramps
- [ ] Select a video clip and tap Speed. Drag the slider or tap 0.5×: the frame under the playhead stays on screen
      while the clip gets longer or shorter around it. The clip's bar shows its speed.
- [ ] Put the playhead on a moment worth slowing down and tap Hero: the clip plays from its start, slows to 0.3×
      around that moment and speeds back up, then stops at its start. Its bar reads 0.3×–1× and has four diamonds. Try
      Bullet time, Fast start, Fast end, Slow finish and Montage: each replaces the ramp before it.
- [ ] Make a ramp by hand: add a speed keyframe with the diamond with a plus, move the playhead on, and drag the slider
      down: a second keyframe appears there. Play: the speed eases from one to the next. Try Hold on the first.
- [ ] Reset (the round arrow): the clip plays at 1× again without its ramp, and the frame under the playhead stays.
- [ ] On a ramped clip, drag both trim handles: the edge follows your finger. Split the clip in its slow part: both
      parts keep their speeds. Make a replay of a ramped moment: the replay plays at its own speed.
- [ ] With a race clock or live watch stats over a ramped clip, scrub through its slow part: they show the moments
      filmed, counting slower as the video slows.
- [ ] Undo and redo: one step for each slider drag and each ramp.
- [ ] **(device only)** Play a hero ramp: the picture slows down and speeds up smoothly, and the sound with it, deeper
      when slow. Listen for clicks or crackle as the speed changes. Seek into the slow part and play from there: the
      picture and sound stay in step. Export it: the video is as long as the timeline says, and plays as the preview.

### Picture-in-picture
- [ ] With nothing selected, tap Layer and pick a video: it appears in the middle, its long side half the canvas's
      short side, from the playhead, selected, for as long as it lasts or to the end of the video. Its bar on the
      timeline is yellow and reads Video layer.
- [ ] Pause, then drag, pinch and turn it on the preview: the picture follows your fingers smoothly, with its frame.
      As you start, it may show at its old place too for a moment. Let go: it stays where you let go, with no jump or
      flicker, and after a moment it's sharp again if you made it bigger. Then do the same while it plays: the
      picture follows closely.
- [ ] Play: the layer plays in step with the video, its sound mixed in. Drag Volume to half while paused, then play.
- [ ] Shape: Rounded, then Circle, which shows the middle of the picture. Border: drag the slider and pick colors.
- [ ] Animate: give it a slide in and a fade out, and two keyframes that move it across: the preview plays them.
- [ ] Drag the start of its bar to the right: it starts later, and the footage at each moment of the video is the
      same as before. Drag its end past the end of its file: it stops there.
- [ ] Tap Layer and pick a photo: it shows for three seconds, with Shape, Border and Animate but no Volume. Pause,
      then drag and pinch it: its picture moves and grows smoothly as well.
- [ ] Tap Layer and pick an animated GIF: its bar reads GIF layer, three seconds long, or as long as the GIF if it's
      longer. Play: it animates at its own speed, over and over. Pause on it, then drag it: it moves smoothly, showing
      its frame of the moment. Export: the GIF animates in the video too, in step with the preview. A GIF with
      see-through parts shows the video through them; while you drag it, they may show what was under it before.
- [ ] While paused, change a layer's Shape and Border: the preview shows each change once you let go.
- [ ] Put text and stats over a layer: they stay on top of it.
- [ ] Undo and redo: one step for each slider drag, each shape and each border color.
- [ ] Delete a layer's video from the gallery and reopen the project: its bar reads Missing: Video layer, the preview
      plays without it, and Export says a file is missing. Delete the layer: the video exports.
- [ ] **(device only)** Play a video with two video layers: smooth, without stutter or sound out of step. Seek
      around while it plays and while paused: every layer shows its moment. Export it: the layers are where the preview
      shows them, the same size, shape and border, moving the same way, under the text.

### Voice-over
- [ ] With nothing selected, tap Voice: the record panel opens. Tap the red button: the phone asks for the
      microphone the first time. Allow it.
- [ ] Record: the video plays from the playhead without sound, the panel counts the time and the meter moves as you
      talk, and a red bar grows on a new lane under the music. Pause: the take stays on the lane, selected, where it
      started, and the video has its sound again.
- [ ] Record another take that overlaps the first, and one to the end of the video, which stops there. Tap Stop for
      one, and Back for another: both keep the take.
- [ ] Record for a moment and stop at once: "That recording was too short to keep."
- [ ] While recording, nothing else can be tapped: undo, the tools, the timeline.
- [ ] Tap a take on the lane: its panel sets its volume and deletes it. Long-press it and drag: it moves, and snaps
      to the playhead.
- [ ] With music, play over a take: the music goes down while you talk and comes back up after. Turn off Lower music
      while you talk, in the record panel or the music's Volume tab: it stays up.
- [ ] Undo and redo: one step for each take, drag, volume slider drag and delete.
- [ ] Deny the microphone, in the system settings: Record says to allow it.
- [ ] **(device only)** Play the takes back: each lines up with the picture it was recorded over. Export: the voices
      are where the preview plays them, as loud, with the music dipping the same way.

### Look, canvas and music
- [ ] **(device only)** Look: tap filters and drag Strength and the adjustments while the video is paused. The
      paused frame changes within a moment. Then try it while it plays.
- [ ] Canvas: switch 9:16, 4:5, 1:1 and 16:9, Fit and Fill, and the background color.
- [ ] Music: the song chooser lists the four built-in songs. Play a few: most start a little before their big
      moment, and a song stops when you play another or close the list. Choose one. Then Replace, From your phone, and pick a song
      file. Set its volume against the video's, where it starts, Repeat song, and the fades.

### Video templates
- [ ] On Home, under Templates, open Year in review. Play its songs in the sheet, choose one, then Pick photos and
      videos: choose 10 to 20 from different months. The editor opens on a video: oldest first, the year and "My
      year in sport" at the start, each new month named, and "See you in" next year at the end. Photos without a
      date, such as screenshots, come last.
- [ ] **(device only)** Play it: the cuts land on the song's beat, and the video ends on the end of a musical phrase.
- [ ] Race day, with the race videos: the event name and the date open it, the race clock runs from the start of the
      first video, and the end shows FINISH with a stats bar. The bar is faded until you tap it and type your numbers:
      without them, it's left out of the video. Put your race's name in the opening title and on the stats bar.
- [ ] Personal best: the last clip slows down and lands on the song's drop, under a PB badge. Type your time into the
      big number.
- [ ] **(device only)** Export a template video: the song plays in time with the cuts and fades out at the end.

### Export a video
- [ ] Export at 1080p, 30 fps, in 9:16. The notification shows progress. Leave the app: the export goes on.
- [ ] Start another export and cancel it from the notification.
- [ ] **(device only)** The finished video is in the gallery, in `Movies/Editing App`. It looks like the preview:
      overlays, looks, canvas, music, slow motion.
- [ ] **(device only)** Transitions in the video look and land as in the preview.
- [ ] **(device only)** Overlays show at the same moments as in the preview, also after the slow-motion clip. Watch
      when the score changes and when text appears. This checks how Media3 reports time to effects after a speed
      change, which the device tests would have checked. If overlays drift, `TimelineOverlay.timelineUsFor` is the
      one place to fix.
- [ ] **(device only)** Share opens the share sheet. Post it to Instagram Reels or TikTok (a private or draft post is
      enough): it uploads and plays.
- [ ] If the export sheet offers 4K or HEVC, try them.

### Photo editor
- [ ] New photo: pick a photo of an athlete.
- [ ] Crop to 4:5, then turn and flip it.
- [ ] Templates: Race result. Change its words.
- [ ] **(device only)** Focus, Blur background. The first time, the panel may say Google Play services is getting the
      tool ready, which can take a minute. Then the athlete stays sharp and the background blurs. Try Spotlight.
- [ ] Hold the compare button to see the original.
- [ ] Export a JPEG. It's in the gallery, in `Pictures/Editing App`. Share it.

### Photo layers
- [ ] On a photo with a template and a sticker or two, tap Layers (at the end of the tools). Everything on the photo
      is listed, the top one first, with the photo at the bottom.
- [ ] Drag a row by its handle (⠿) to the top of the list: on the photo, it's now drawn over the others. Undo puts it
      back.
- [ ] The eye hides a layer: it goes from the photo, can't be picked there, and isn't in the exported photo. Tap the
      eye again: it's back.
- [ ] The lock locks a layer: dragging on the photo where it is moves what's under it instead, or nothing. Tap its row
      in Layers: its panel opens and its frame is dashed; it can still change color or text, but it doesn't move.
- [ ] With TalkBack on, the rows read their name and whether they're hidden or locked, and Move up and Move down
      move them.

### Photos as layers
- [ ] On a photo, Photos (in the tools, after Stickers): pick three photos at once, one with a person in it. They're
      added a little apart from each other, and the top one is selected. One Undo takes all three away; Redo brings
      them back.
- [ ] Drag, pinch and turn one. In Layers, each photo has its picture in its row; Add photos there picks more.
- [ ] **(device only)** Select the photo with a person: Cut out person. The panel says it's finding the person (the
      first time, Google Play services may need a minute to get the tool ready). Then only the person shows, with a
      white outline around their shape. In Border, make the outline wider and pick another color. Whole photo brings
      the background back, and Cut out person again is instant.
- [ ] Another photo: Shape, Circle, then Shadow; Border, pick white and widen it. Opacity: slide it down, and the
      photo under shows through.
- [ ] Crop: the layer's whole photo shows with a crop box. Try 1:1 and 4:5 and drag the box; ✓ goes back to the
      photo, with the layer showing only that part. Reset brings the whole photo back.
- [ ] Replace picks another photo for the layer: it keeps its place, size, shape and border.
- [ ] **(device only)** Export a JPEG: the added photos, the cut-out and its outline, the borders, shadows and
      opacity look as in the editor, and sharp.
- [ ] Delete one of the added photos from the gallery, then come back to the app: a message says an added photo
      can't be read, the layer shows only where it goes, and its panel offers Replace. Replace it.
- [ ] Close the project and open it again, in airplane mode: the cut-out is still there, without finding the person
      again.

### Watch data (Garmin)
Your Garmin key works like a password: keep it out of screenshots, screen recordings and problem reports.

- [ ] Settings, Garmin Connect. "Get a key in Garmin Connect" opens Garmin's page in the browser: create a personal
      API key there and copy it. First paste it with one letter changed and Connect: the app says Garmin didn't
      accept it. Then paste it as it is: Settings says it's connected.
- [ ] **(device only)** A video with clips filmed during the activity: Watch. The sheet lists the activities from the
      days the footage was filmed, and marks the one recorded while you filmed as Same time. Link it.
- [ ] Sync says how much of the footage was filmed during the activity. Find a frame where the watch is on camera,
      or one whose watch time you know, such as the start, then Set watch timer here and type the time the watch
      shows. Watch timer here now says the same. Try −1 s, +1 s and Reset.
- [ ] If the camera was set to another time zone than the watch, Sync offers a Shift button (like "Shift +1:00 h").
      Tap it, and the footage falls into the activity.
- [ ] Add Live stats, Route map and Elevation. Play: the numbers follow the footage, and the marker moves along the
      route and the elevation profile. Through the slow-motion clip they go slower; on a freeze frame they stop. Try
      the Route, Line and Progress tabs, and Metric and Imperial in Settings.
- [ ] **(device only)** Export: the stats, the route and the elevation profile in the video match the preview.
- [ ] Unlink activity: its stats and route go with it. Undo brings them back.
- [ ] A photo taken during the activity: Watch, then link the same activity. It says when the photo was taken on the
      watch timer; if that's off, Set watch timer. Add Totals, At photo time and Route map: Totals shows the whole
      activity, the other two show the moment of the photo.
- [ ] On that photo, Watch, then Route sticker: the route appears with distance, pace and time under it, with no
      background. Drag, pinch and turn it. In its panel, add Heart rate or Elev gain (four at most), take Pace away,
      switch to Imperial, and try black and a few colors.
- [ ] Save GIF, at the end of the Watch panel, opens Export with GIF picked. Over the photo: export it. In the GIF in
      the gallery, the route sticker draws the route with a dot where you were and its distance and time count up,
      the route map's marker goes round with it, the finish holds a moment, and it starts again. Everything else
      stays still.
- [ ] **(device only)** Note how long the GIF takes to make (the sheet counts the frames) and how big the file is.
      Send it in a chat and post it to a story: it plays and loops.
- [ ] Sticker only: pick a color, export it. Put it on an Instagram story over another photo or video: there's no
      background behind the sticker, and its edges look clean.
- [ ] In Layers, hide the route sticker and the route map: Over the photo now says to add a route or a route sticker,
      and Export is off. Show them again.
- [ ] Open a FIT file, from the Watch sheet of another project: pick the ZIP you copied. It links like an activity
      from Garmin Connect. A file that isn't an activity, like a photo, gets a message that says so.
- [ ] Turn on airplane mode and open the projects again: their watch data is all still there.
- [ ] Settings, Garmin Connect, Disconnect, and confirm. The Watch sheet now asks to connect again, and the linked
      projects keep their data.

### Smoothness
- [ ] **(device only)** Open a project with several clips, a scoreboard, stats and a race clock. Play it: the video,
      the timeline and the time move smoothly, without stutters, and the clock and the score change when they should.
- [ ] **(device only)** Scrub the timeline back and forth fast, pinch it to zoom, and drag an overlay on the preview:
      each follows the finger without lagging behind.
- [ ] Note anything that feels slow: where, and with how many clips and overlays. A screen recording shows it best.

### When something goes wrong
- [ ] Missing clip: with the gallery or a file manager, delete or move a clip a video project uses, then come back to
      the app. The clip shows as Missing on the timeline, the preview plays the rest, and a note offers Relink. Pick
      the file again (or another): it plays. Export says what's missing until then.
- [ ] Missing photo: the same with a photo project's photo. The editor says it's missing and offers Relink.
- [ ] If you have a clip this phone can't play, such as an 8K video from another phone: the preview says the clip's
      format is the problem, with Try again.
- [ ] Settings, then Open-source licenses: the list opens, with the two CC0 songs under Music, and a license opens
      from it.

## Reporting a problem

- The phone's model and Android version (Settings, About phone).
- What you did, what you expected, and what happened. A screenshot or a screen recording helps a lot.
- For a crash or a failed export, with a computer at hand: right after it happens, run `adb logcat -d > log.txt` and
  send the file.
