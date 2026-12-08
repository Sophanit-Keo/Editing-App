# Trying the app on a phone

The tests that run on the JVM can't show what only a phone can: hardware decoders and encoders, Google Play
services, real sharing to other apps. The device tests in `app/src/androidTest` haven't run yet either, because
GitHub Actions doesn't start jobs for this repository. So this checklist is the app's first real run. Items marked
**(device only)** matter most.

## What you need

- An Android phone with Android 8.0 or later. Android 10 or later is best: on older versions, saving to the gallery
  asks for storage permission.
- The debug APK: the one sent with this checklist, or `app-debug.apk` built with `./gradlew :app:assembleDebug`.
- Footage to edit:
  - a few sports clips, ideally one in 4K or HDR and one in slow motion (120 or 240 fps);
  - a few photos with a person in them;
  - a song file, such as an MP3 or M4A.

## Installing

1. Copy the APK to the phone, or download it there, and open it.
2. Android asks you to allow installs from the app that opened it (Files, Chrome, …). Allow it, then tap Install.
   Google Play Protect may warn that it doesn't know the developer: this is a debug build, so tap "Install anyway".
3. With a computer instead: `adb install -r app-debug.apk`.

A newer debug APK built on another computer is signed with a different key: uninstall the old app first. That
deletes its projects.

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

### Sports overlays
- [ ] Text: try the five fonts. Drag, pinch and turn it on the preview. Drag the ends of its bar on the timeline to
      change when it shows.
- [ ] Score, tennis: while it plays, tap +1 for each player at different moments. The score changes at those moments,
      with deuce and advantage, and the serve dot moves. Undo point works.
- [ ] Stats: type a distance and a time. The pace appears. Switch Metric and Imperial.
- [ ] Clock: Set time here on a clip. Through a slow-motion clip the clock runs slower; on a freeze frame it stops.
- [ ] Stickers: add a badge (PB, FINISH, WIN) and a sport icon.

### Look, canvas and music
- [ ] **(device only)** Look: tap filters and drag Strength and the adjustments while the video is paused. The
      paused frame changes within a moment. Then try it while it plays.
- [ ] Canvas: switch 9:16, 4:5, 1:1 and 16:9, Fit and Fill, and the background color.
- [ ] Music: choose a song. Set its volume against the video's, where it starts, Repeat song, and the fades.

### Export a video
- [ ] Export at 1080p, 30 fps, in 9:16. The notification shows progress. Leave the app: the export goes on.
- [ ] Start another export and cancel it from the notification.
- [ ] **(device only)** The finished video is in the gallery, in `Movies/Editing App`. It looks like the preview:
      overlays, looks, canvas, music, slow motion.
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

### When something goes wrong
- [ ] Missing clip: with the gallery or a file manager, delete or move a clip a video project uses, then come back to
      the app. The clip shows as Missing on the timeline, the preview plays the rest, and a note offers Relink. Pick
      the file again (or another): it plays. Export says what's missing until then.
- [ ] Missing photo: the same with a photo project's photo. The editor says it's missing and offers Relink.
- [ ] If you have a clip this phone can't play, such as an 8K video from another phone: the preview says the clip's
      format is the problem, with Try again.
- [ ] Settings, then Open-source licenses: the list opens, and a license opens from it.

## Reporting a problem

- The phone's model and Android version (Settings, About phone).
- What you did, what you expected, and what happened. A screenshot or a screen recording helps a lot.
- For a crash or a failed export, with a computer at hand: right after it happens, run `adb logcat -d > log.txt` and
  send the file.
