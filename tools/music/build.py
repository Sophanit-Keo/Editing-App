"""Makes the songs that come with the app: renders the original ones, prepares the CC0 ones, and encodes all of
them as loudness-matched AAC files in the app's assets.

Usage, from the repository root, with Python 3, numpy, scipy and ffmpeg:
    python3 tools/music/build.py                 # every song
    python3 tools/music/build.py golden-days     # just the songs named
Downloads and intermediate files go to build/music. The songs' timing (tempo, first beat, drops) is in the app's
`core/music/MusicLibrary.kt`; check it there when a song changes.
"""
import hashlib
import os
import re
import subprocess
import sys
import urllib.request

import numpy as np
from scipy.io import wavfile

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import songs  # noqa: E402
import synth  # noqa: E402

ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), "..", ".."))
OUT = os.path.join(ROOT, "app", "src", "main", "assets", "music")
WORK = os.path.join(ROOT, "build", "music")

# Every song plays at the same loudness, under the same ceiling.
TARGET_LUFS = -12.0
CEILING_DB = -1.0
BITRATE = "160k"

# Songs by other people, dedicated to the public domain (CC0 1.0) on their pages.
CC0 = {
    "elevate": {
        "title": "Elevate",
        "artist": "Fupi",
        "page": "https://opengameart.org/node/109773",
        "url": "https://opengameart.org/sites/default/files/elevate.flac",
        "sha256": "2fad7d52144e287f95788f03a37a8fbb8501f1ecadec931923701bae746c3383",
    },
    "bravery-run": {
        "title": "Bravery Run",
        "artist": "MintoDog",
        "page": "https://opengameart.org/content/bravery-run",
        "url": "https://opengameart.org/sites/default/files/bravery_run_bpm170.flac",
        "sha256": "1ec058f1c5dcc553493e7ee25c4fd6116d4544ac4542293ada8ac96f33382a69",
    },
}


def measure(path):
    """Integrated loudness (LUFS) and true peak (dBTP) of an audio file, from ffmpeg's EBU R128 meter."""
    log = subprocess.run(
        ["ffmpeg", "-hide_banner", "-nostats", "-i", path, "-af", "ebur128=peak=true", "-f", "null", "-"],
        check=True, capture_output=True, text=True,
    ).stderr
    summary = log[log.rindex("Summary:"):]
    lufs = float(re.search(r"I:\s+(-?[\d.]+) LUFS", summary).group(1))
    peak = float(re.search(r"Peak:\s+(-?[\d.]+) dBFS", summary).group(1))
    return lufs, peak


def decode(path):
    raw = subprocess.run(
        ["ffmpeg", "-v", "error", "-i", path, "-ac", "2", "-ar", str(synth.SR), "-f", "f32le", "-"],
        check=True, capture_output=True,
    ).stdout
    return np.frombuffer(raw, dtype=np.float32).reshape(-1, 2).T.astype(np.float64)


def write_wav(path, audio):
    wavfile.write(path, synth.SR, audio.T.astype(np.float32))


def finish(song_id, title, artist, audio):
    """Brings [audio] to the target loudness under the ceiling and encodes it into the assets."""
    os.makedirs(WORK, exist_ok=True)
    os.makedirs(OUT, exist_ok=True)
    raw = os.path.join(WORK, f"{song_id}-raw.wav")
    write_wav(raw, audio)
    lufs, _ = measure(raw)
    audio = audio * 10 ** ((TARGET_LUFS - lufs) / 20)
    # Nothing above 16 kHz: the encoder drops it, and peaks rise when it does.
    audio = synth.lowpass(audio, 16000, order=4)
    final = os.path.join(WORK, f"{song_id}.wav")
    out = os.path.join(OUT, f"{song_id}.m4a")
    # The encoder's output peaks a little higher than its input, by an amount that depends on the music: limit,
    # encode, and limit harder while the encoded file still peaks above the ceiling. Its noise substitution and
    # intensity stereo stay off: on these songs they made loud bursts of hiss. The movie's clock counts samples, so
    # the edit list that skips the encoder's first 1024 says exactly where the song ends, not to the nearest ms.
    ceiling = CEILING_DB - 0.6
    for _ in range(4):
        write_wav(final, synth.limiter(audio, ceiling_db=ceiling))
        subprocess.run(
            ["ffmpeg", "-v", "error", "-y", "-i", final, "-map_metadata", "-1", "-fflags", "+bitexact",
             "-c:a", "aac", "-b:a", BITRATE, "-aac_pns", "0", "-aac_is", "0", "-metadata", f"title={title}", "-metadata", f"artist={artist}",
             "-movflags", "+faststart", "-movie_timescale", str(synth.SR), out],
            check=True,
        )
        lufs, peak = measure(out)
        if peak <= CEILING_DB:
            break
        ceiling -= peak - CEILING_DB + 0.2
    else:
        raise SystemExit(f"{song_id}: still peaks at {peak:.1f} dBTP")
    duration = float(subprocess.run(
        ["ffprobe", "-v", "error", "-show_entries", "format=duration", "-of", "csv=p=0", out],
        check=True, capture_output=True, text=True,
    ).stdout)
    print(f"{song_id}: {duration:.3f} s, {lufs:.1f} LUFS, true peak {peak:.1f} dBTP, "
          f"{os.path.getsize(out) / 1e6:.2f} MB -> {os.path.relpath(out, ROOT)}")


def download(song_id, info):
    os.makedirs(WORK, exist_ok=True)
    path = os.path.join(WORK, f"{song_id}-source{os.path.splitext(info['url'])[1]}")
    if not os.path.exists(path):
        print(f"{song_id}: downloading {info['url']}")
        urllib.request.urlretrieve(info["url"], path)
    digest = hashlib.sha256(open(path, "rb").read()).hexdigest()
    if digest != info["sha256"]:
        raise SystemExit(f"{song_id}: the download's SHA-256 is {digest}, not {info['sha256']}")
    return path


def main(names):
    wanted = names or list(songs.SONGS) + list(CC0)
    for song_id in wanted:
        if song_id in songs.SONGS:
            song, render = songs.SONGS[song_id]
            print(f"{song_id}: rendering {song.bars} bars at {song.bpm:g} BPM")
            finish(song_id, song.title, "Editing App", render())
        elif song_id in CC0:
            info = CC0[song_id]
            finish(song_id, info["title"], info["artist"], decode(download(song_id, info)))
        else:
            raise SystemExit(f"No song called {song_id}")


if __name__ == "__main__":
    main(sys.argv[1:])
