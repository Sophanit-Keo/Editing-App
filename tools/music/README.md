# Built-in music

The songs that come with the app, for its video templates and its song chooser. They live in
`app/src/main/assets/music/` and play from `asset:///music/<id>.m4a`. Their tempo, first beat and drops are in
`core/src/main/kotlin/io/github/sophanitkeo/editingapp/core/music/MusicLibrary.kt`, which templates use to cut on the
beat.

| Song | By | Terms | Tempo | Drops (bar) | Length |
|---|---|---|---|---|---|
| Golden Days | Made for this app | Part of this project | 112 BPM | 16, 44 | 2:20 |
| Victory Lap | Made for this app | Part of this project | 128 BPM | 16, 48 | 2:18 |
| [Elevate](https://opengameart.org/node/109773) | Fupi | CC0 1.0 (public domain) | 174 BPM | 38, 90 | 2:41 |
| [Bravery Run](https://opengameart.org/content/bravery-run) | MintoDog | CC0 1.0 (public domain) | 170 BPM | none | 1:51 |

Every song's first beat is at the very start of its file, and bars are four beats.

## What's here

- `synth.py`: a small synthesizer in numpy and scipy. Drums, bass, chords, plucks, pads, risers, reverb, echo,
  sidechain ducking, EQ and a true-peak limiter.
- `songs.py`: the two original songs, written as notes and sections, and their mix and master.
- `build.py`: renders the original songs and downloads the CC0 ones. It checks each download against a pinned SHA-256
  and brings every song to the same loudness. Then it encodes them into the assets.

The original songs are made entirely from code in this folder. They use no samples or recordings by anyone.

## Rebuilding

You need Python 3 with numpy and scipy, and ffmpeg. From the repository root:

```
python3 tools/music/build.py                 # every song
python3 tools/music/build.py golden-days     # just the songs named
```

A full build takes about two minutes. Downloads and intermediate WAV files go to `build/music/`. The build is
repeatable: the same sources give the same decoded audio.

Each song is encoded the same way:

- Loudness of −12 LUFS, and true peaks no higher than −1 dBTP after encoding. The build limits, encodes and measures,
  and limits harder while the encoded file still peaks too high.
- AAC-LC at 160 kb/s, in an MP4 file with its metadata stripped apart from title and artist.
- The encoder's noise substitution and intensity stereo are off. On these songs they made loud bursts of hiss.
- The movie timescale is the sample rate. That makes the edit list, which skips the encoder's first 1024 samples,
  end exactly where the song ends.

## After changing a song

1. Update its entry in `MusicLibrary.kt`: its tempo, first beat and drops, and its length in microseconds (its
   length in samples × 1,000,000 / 44,100).
2. Run the tests. `BundledMusicTest` checks that every library song is in the assets, at the length the library
   says. `VideoTemplatesTest` checks that templates cut on its beats.
3. Listen to it on a phone, at the drops especially.

## Adding a song by someone else

Use only songs whose terms allow shipping them in an app without conditions you can't meet; CC0 is simplest. Add it to
`CC0` in `build.py` with its page, download URL and SHA-256. Add it to `MusicLibrary.kt` with its `page`, and to the
Music section of the licenses screen (`feature/licenses/Notices.kt`).
