"""The app's two original songs, written as code: chords, bass lines, melodies and drum patterns, bar by bar.

Each song starts on its first downbeat at 0 s and keeps one tempo, so the app can cut video exactly on its beats.
"""
from dataclasses import dataclass, field
from functools import lru_cache

import numpy as np

import synth as s


@dataclass
class Song:
    id: str
    title: str
    bpm: float
    bars: int
    tail_s: float
    drops: list = field(default_factory=list)

    @property
    def beat(self):
        return 60.0 / self.bpm

    @property
    def bar(self):
        return 4 * self.beat

    def at(self, bar, beat=0.0):
        """Seconds from the start to [beat] (0-based, may be fractional) of [bar]."""
        return bar * self.bar + beat * self.beat

    @property
    def seconds(self):
        return self.bars * self.bar + self.tail_s


# Cached instruments: songs repeat their chords and notes, so each distinct sound is rendered once.
supersaw = lru_cache(maxsize=None)(lambda notes, secs, cutoff=5200.0, voices=7: s.supersaw(list(notes), secs, voices=voices, cutoff=cutoff))
pad = lru_cache(maxsize=None)(lambda notes, secs, cutoff=1800.0: s.pad(list(notes), secs, cutoff=cutoff))
lead = lru_cache(maxsize=None)(lambda note, secs: s.lead(note, secs))
pluck = lru_cache(maxsize=None)(lambda note, secs, brightness=1.0: s.pluck(note, secs, brightness))
marimba = lru_cache(maxsize=None)(lambda note, secs: s.marimba(note, secs))
epiano = lru_cache(maxsize=None)(lambda note, secs, vel=0.8: s.epiano(note, secs, vel))
sub_bass = lru_cache(maxsize=None)(lambda note, secs: s.sub_bass(note, secs))
saw_bass = lru_cache(maxsize=None)(lambda note, secs, cutoff=900.0: s.saw_bass(note, secs, cutoff))


def melody(mix, song, bus, bar, notes, voice, gain=1.0, transpose=0, position=0.0):
    """Plays [notes] (step, length in 16ths, MIDI note) in [bar] with [voice]."""
    sixteenth = song.beat / 4
    for step, length, note in notes:
        mix.add(bus, voice(note + transpose, round(length * sixteenth * 0.92, 4)), song.at(bar) + step * sixteenth, gain, position)


def snare_roll(mix, song, bus, first_bar, bars, sound, gain=0.5):
    """A roll that speeds up over [bars]: quarters, eighths, sixteenths, then thirty-seconds, getting louder."""
    divisions = [1, 2, 4, 8]
    for i in range(bars):
        div = divisions[min(len(divisions) - 1, i * len(divisions) // bars)]
        hits = 4 * div
        for h in range(hits):
            progress = (i + h / hits) / bars
            mix.add(bus, sound, song.at(first_bar + i, h / div), gain * (0.35 + 0.65 * progress))


# ---- Victory Lap: 128 BPM, A minor, driving electronic --------------------------------------------------------------

VICTORY = Song(id="victory-lap", title="Victory Lap", bpm=128.0, bars=72, tail_s=3.0, drops=[16, 48])

# Am - F - C - G
V_CHORDS = [(57, 60, 64, 69), (57, 60, 65, 69), (55, 60, 64, 67), (55, 59, 62, 67)]
V_ROOTS = [33, 29, 36, 31]

# The hook: eight bars, a 3-3-4-2-4 rhythm over each chord.
V_HOOK = [
    [(0, 3, 76), (3, 3, 76), (6, 4, 81), (10, 2, 79), (12, 4, 76)],
    [(0, 3, 77), (3, 3, 77), (6, 4, 81), (10, 2, 79), (12, 4, 77)],
    [(0, 3, 79), (3, 3, 79), (6, 4, 84), (10, 2, 83), (12, 4, 79)],
    [(0, 3, 79), (3, 3, 74), (6, 4, 79), (10, 2, 81), (12, 4, 83)],
    [(0, 3, 84), (3, 3, 83), (6, 4, 81), (10, 2, 79), (12, 4, 76)],
    [(0, 3, 81), (3, 3, 79), (6, 4, 77), (10, 2, 76), (12, 4, 72)],
    [(0, 3, 76), (3, 3, 79), (6, 4, 84), (10, 2, 83), (12, 4, 79)],
    [(0, 6, 79), (6, 4, 83), (10, 6, 86)],
]


def victory_lap():
    song = VICTORY
    mix = s.Mix(song.seconds)
    kick, clap, snare = s.kick(), s.clap(), s.snare()
    hat_c, hat_o = s.hat(decay=0.03), s.hat(seed=41, decay=0.16)
    crash = s.crash()
    bar_s = song.bar

    def section(first, last):
        return range(first, last)

    kick_bars = list(section(0, 15)) + list(section(16, 32)) + list(section(40, 47)) + list(section(48, 70))
    for b in kick_bars:
        for beat in range(4):
            if b in (15, 47) and beat >= 2:
                continue
            if 40 <= b < 44 and beat % 2 == 1:
                continue  # Half-time feel as the second build starts.
            mix.add("kick", kick, song.at(b, beat), 1.0)
    for b in list(section(8, 15)) + list(section(16, 32)) + list(section(44, 47)) + list(section(48, 68)):
        for beat in (1, 3):
            mix.add("clap", clap, song.at(b, beat), 0.55)
    for b in list(section(4, 15)) + list(section(16, 32)) + list(section(40, 47)) + list(section(48, 70)):
        for beat in range(4):
            mix.add("hats", hat_o, song.at(b, beat + 0.5), 0.32)
        if b >= 16:
            for sixteenth in range(16):
                accent = 0.16 if sixteenth % 2 else 0.09
                mix.add("hats", hat_c, song.at(b, sixteenth / 4), accent, position=0.25)
    for b in (16, 24, 48, 56, 64):
        mix.add("fx", crash, song.at(b), 0.45)
    for drop in song.drops:
        mix.add("fx", s.impact(), song.at(drop), 0.9)
    snare_roll(mix, song, "fx", 12, 4, snare, 0.42)
    snare_roll(mix, song, "fx", 44, 4, snare, 0.42)
    mix.add("fx", s.riser(4 * bar_s), song.at(12), 0.32)
    mix.add("fx", s.riser(4 * bar_s, seed=71), song.at(44), 0.32)
    mix.add("fx", s.downlifter(), song.at(32), 0.35)

    # Bass: offbeat eighths over a sub, from the second half of the intro.
    for b in list(section(4, 15)) + list(section(16, 32)) + list(section(40, 47)) + list(section(48, 68)):
        root = V_ROOTS[b % 4]
        for beat in range(4):
            mix.add("bass", saw_bass(root + 12, round(song.beat * 0.42, 4), 1100.0), song.at(b, beat + 0.5), 0.5)
            mix.add("sub", sub_bass(root, round(song.beat * 0.45, 4)), song.at(b, beat + 0.5), 0.6)
    for b in section(32, 40):
        mix.add("sub", sub_bass(V_ROOTS[b % 4], round(bar_s * 0.98, 4)), song.at(b), 0.42)

    # Chords: filtered in the intro, open in the drops, soft pads in the break.
    for b in section(0, 16):
        cutoff = 500 + 2600 * (b / 16) ** 1.6
        mix.add("chords", supersaw(V_CHORDS[b % 4], round(bar_s, 4), round(cutoff, -1), 5), song.at(b), 0.5)
    for b in list(section(16, 32)) + list(section(48, 64)):
        mix.add("chords", supersaw(V_CHORDS[b % 4], round(bar_s, 4)), song.at(b), 0.55)
    for b in section(32, 48):
        mix.add("pad", pad(V_CHORDS[b % 4], round(bar_s, 4)), song.at(b), 0.8)
    for b in section(64, 72):
        cutoff = 5000 - 4300 * ((b - 64) / 8) ** 0.8
        mix.add("chords", supersaw(V_CHORDS[b % 4], round(bar_s, 4), round(cutoff, -1), 5), song.at(b), 0.5)
    mix.add("chords", supersaw(V_CHORDS[0], 2.5, 3000.0, 5), song.at(72), 0.55)
    mix.add("fx", crash, song.at(72), 0.4)
    mix.add("kick", kick, song.at(72), 1.0)

    # Melody: a quiet pluck teaser in the build, the hook in both drops, the hook again softly in the break.
    for b in section(8, 16):
        melody(mix, song, "pluck", b, V_HOOK[b % 8], lambda n, d: pluck(n, d, 0.5), gain=0.22)
    for b in list(section(16, 32)) + list(section(48, 64)):
        melody(mix, song, "lead", b, V_HOOK[b % 8], lead, gain=0.3)
        melody(mix, song, "pluck", b, V_HOOK[b % 8], pluck, gain=0.22, transpose=-12)
    for b in section(32, 40):
        melody(mix, song, "pluck", b, V_HOOK[b % 8], lambda n, d: pluck(n, d, 0.7), gain=0.25)
    # Second drop: a sixteenth-note arpeggio on top.
    for b in section(48, 64):
        chord = V_CHORDS[b % 4]
        for i in range(16):
            note = chord[[0, 1, 2, 3, 2, 1][i % 6]] + 12
            mix.add("arp", pluck(note, round(song.beat / 4 * 0.8, 4), 0.8), song.at(b, i / 4), 0.11)

    beats = [song.at(b, beat) for b in kick_bars for beat in range(4)]
    return master(song, mix, beats, {
        "kick": -17, "clap": -21, "hats": -25, "fx": -23, "bass": -21, "sub": -21,
        "chords": -17, "pad": -18, "lead": -17.5, "pluck": -22, "arp": -24,
    }, ducked={"bass": 0.45, "sub": 0.6, "chords": 0.55, "pad": 0.3, "lead": 0.25, "arp": 0.35},
        reverb_send={"clap": 0.25, "chords": 0.18, "pad": 0.35, "lead": 0.22, "pluck": 0.3, "arp": 0.25, "fx": 0.2},
        echo_send={"lead": 0.18, "pluck": 0.22})


# ---- Golden Days: 112 BPM, D major, warm and uplifting --------------------------------------------------------------

GOLDEN = Song(id="golden-days", title="Golden Days", bpm=112.0, bars=64, tail_s=3.0, drops=[16, 44])

# D - A - Bm - G
G_CHORDS = [(57, 62, 66, 69), (57, 61, 64, 69), (59, 62, 66, 71), (59, 62, 67, 71)]
G_ROOTS = [38, 33, 35, 31]

G_HOOK = [
    [(0, 2, 78), (2, 2, 81), (4, 3, 78), (7, 1, 76), (8, 4, 74), (12, 2, 76), (14, 2, 78)],
    [(0, 2, 76), (2, 2, 81), (4, 3, 76), (7, 1, 73), (8, 6, 69), (14, 2, 73)],
    [(0, 2, 74), (2, 2, 78), (4, 3, 83), (7, 1, 81), (8, 4, 78), (12, 2, 76), (14, 2, 74)],
    [(0, 3, 79), (3, 3, 78), (6, 2, 76), (8, 6, 74), (14, 2, 76)],
    [(0, 2, 78), (2, 2, 81), (4, 3, 86), (7, 1, 85), (8, 4, 81), (12, 2, 78), (14, 2, 81)],
    [(0, 2, 85), (2, 2, 81), (4, 3, 76), (7, 1, 78), (8, 6, 76), (14, 2, 73)],
    [(0, 3, 74), (3, 3, 78), (6, 2, 83), (8, 4, 81), (12, 4, 78)],
    [(0, 4, 79), (4, 4, 76), (8, 8, 74)],
]

# Piano chords on a syncopated rhythm: (step, length) in 16ths.
G_COMP = [(0, 6), (6, 4), (10, 6)]


def golden_days():
    song = GOLDEN
    mix = s.Mix(song.seconds)
    kick = s.kick(punch=0.8, low=50.0)
    clap, snare = s.clap(seed=22), s.snare(seed=23, tone_hz=200.0)
    hat_c, shake = s.hat(seed=24, decay=0.045), s.shaker()
    crash = s.crash(seed=26)
    bar_s = song.bar
    sixteenth = song.beat / 4

    def section(first, last):
        return range(first, last)

    verse, chorus1, chorus2 = section(4, 12), section(16, 32), section(44, 60)
    kick_bars = list(verse) + list(chorus1) + list(section(40, 43)) + list(chorus2)
    for b in kick_bars:
        beats = (0, 1, 2, 3) if b >= 16 else (0, 2, 2.75)
        for beat in beats:
            mix.add("kick", kick, song.at(b, beat), 0.95)
    for b in list(verse) + list(chorus1) + list(chorus2):
        for beat in (1, 3):
            mix.add("clap", clap, song.at(b, beat), 0.5)
            mix.add("clap", snare, song.at(b, beat), 0.18)
    for b in list(section(0, 16)) + list(chorus1) + list(section(32, 44)) + list(chorus2) + list(section(60, 63)):
        for i in range(16):
            level = 0.2 if i % 4 == 2 else (0.12 if i % 2 else 0.07)
            mix.add("perc", shake, song.at(b, i / 4), level, position=-0.3)
    for b in list(chorus1) + list(chorus2):
        for beat in range(4):
            mix.add("perc", hat_c, song.at(b, beat + 0.5), 0.22, position=0.3)
    for b in (16, 24, 44, 52):
        mix.add("fx", crash, song.at(b), 0.4)
    for drop in song.drops:
        mix.add("fx", s.impact(), song.at(drop), 0.7)
    snare_roll(mix, song, "fx", 12, 4, snare, 0.35)
    snare_roll(mix, song, "fx", 40, 4, snare, 0.35)
    mix.add("fx", s.riser(4 * bar_s, seed=72, top_hz=7000), song.at(12), 0.28)
    mix.add("fx", s.riser(4 * bar_s, seed=73, top_hz=7000), song.at(40), 0.28)
    mix.add("fx", s.downlifter(seed=74), song.at(32), 0.3)

    # Bass: a dotted rhythm in the verse and choruses, long notes in the break.
    for b in list(verse) + list(chorus1) + list(chorus2):
        root = G_ROOTS[b % 4]
        for step, length in ((0, 6), (6, 2), (8, 6), (14, 2)):
            mix.add("sub", sub_bass(root, round(length * sixteenth * 0.9, 4)), song.at(b) + step * sixteenth, 0.75)
    for b in list(section(12, 16)) + list(section(40, 44)):
        for i in range(8):
            mix.add("sub", sub_bass(G_ROOTS[b % 4], round(sixteenth * 1.7, 4)), song.at(b, i / 2), 0.6)
    for b in section(32, 40):
        mix.add("sub", sub_bass(G_ROOTS[b % 4], round(bar_s * 0.97, 4)), song.at(b), 0.45)

    # Piano chords throughout, softer under the choruses.
    for b in range(0, 64):
        level = 0.16 if (b in chorus1 or b in chorus2) else 0.24
        for step, length in G_COMP:
            for note in G_CHORDS[b % 4]:
                mix.add("keys", epiano(note, round(length * sixteenth * 0.95, 4), 0.7), song.at(b) + step * sixteenth, level)
    for note in G_CHORDS[0]:
        mix.add("keys", epiano(note, 2.6, 0.8), song.at(64), 0.26)
    # Warm pads: rising through the builds, under the choruses.
    for b in list(section(12, 16)) + list(chorus1) + list(section(32, 44)) + list(chorus2) + list(section(60, 64)):
        mix.add("pad", pad(tuple(n - 12 for n in G_CHORDS[b % 4]), round(bar_s, 4), 2200.0), song.at(b), 0.55)
    for b in list(chorus1) + list(chorus2):
        mix.add("pad", supersaw(G_CHORDS[b % 4], round(bar_s, 4), 3800.0, 5), song.at(b), 0.22)

    # The hook: marimba with a soft pluck an octave down in the choruses, alone and softer in the break.
    for b in list(chorus1) + list(chorus2):
        melody(mix, song, "hook", b, G_HOOK[(b - 16) % 8], marimba, gain=0.5)
        melody(mix, song, "hook", b, G_HOOK[(b - 16) % 8], lambda n, d: pluck(n, d, 0.6), gain=0.16, transpose=-12)
    for b in chorus2:
        if (b - 44) >= 8:
            melody(mix, song, "hook", b, G_HOOK[(b - 44) % 8], lambda n, d: pluck(n, d, 0.9), gain=0.1, transpose=12)
    for b in section(32, 40):
        melody(mix, song, "hook", b, G_HOOK[(b - 32) % 8], marimba, gain=0.32)
    # A few marimba notes answer the piano in the verse.
    for b in verse:
        chord = G_CHORDS[b % 4]
        melody(mix, song, "hook", b, [(10, 2, chord[3] + 12), (12, 2, chord[2] + 12), (14, 2, chord[1] + 12)], marimba, gain=0.22)

    beats = [song.at(b, beat) for b in kick_bars for beat in ((0, 1, 2, 3) if b >= 16 else (0, 2))]
    return master(song, mix, beats, {
        "kick": -18, "clap": -20, "perc": -24, "fx": -24, "sub": -20,
        "keys": -19, "pad": -20, "hook": -20.5,
    }, ducked={"sub": 0.5, "pad": 0.45, "keys": 0.2, "hook": 0.15},
        reverb_send={"clap": 0.3, "keys": 0.22, "pad": 0.3, "hook": 0.3, "fx": 0.2, "perc": 0.1},
        echo_send={"hook": 0.2}, presence_db=2.5)


# ---- Mastering ----------------------------------------------------------------------------------------------------


def active_rms_db(x, frame_s=0.05, floor_db=-50.0):
    """The level of [x] while it plays (RMS over its frames above [floor_db]), so sparse parts compare fairly."""
    n = int(frame_s * s.SR)
    frames = x[:, : (x.shape[1] // n) * n].reshape(2, -1, n)
    power = (frames ** 2).mean(axis=(0, 2))
    db = 10 * np.log10(power + 1e-20)
    active = power[db > floor_db]
    return 10 * np.log10(active.mean() + 1e-20) if len(active) else -120.0


def master(song, mix, beats, levels, ducked, reverb_send, echo_send, presence_db=0.0):
    """Sums the buses, each brought to its level in [levels] (dBFS while it plays), with sidechain pumping from the
    kick, shared reverb and echo, then a gentle saturation."""
    n = mix.n
    out = np.zeros((2, n))
    sends = np.zeros((2, n))
    echoes = np.zeros((2, n))
    ducks = {}
    for name, bus in mix.buses.items():
        x = bus
        if name in ducked:
            key = ducked[name]
            if key not in ducks:
                ducks[key] = s.duck(n, beats, depth=key, release=song.beat * 0.4)
            x = x * ducks[key]
        x = x * 10 ** ((levels[name] - active_rms_db(x)) / 20)
        out += x
        if name in reverb_send:
            sends += x * reverb_send[name]
        if name in echo_send:
            echoes += x * echo_send[name]
    out += s.reverb(s.highpass(sends, 200), s.reverb_ir(2.4))
    out += s.echo(s.highpass(echoes, 300), song.beat * 0.75, feedback=0.4)
    out = s.highpass(out, 28, order=2)
    # Less low-mid build-up, where stacked chords and bass get muddy.
    out = s.peaking(out, 380, -2.5, q=0.9)
    out = s.high_shelf(out, 9000, -2.0)
    if presence_db:
        out = s.peaking(out, 2600, presence_db, q=0.8)
    out = np.tanh(out * 1.1) / 1.1
    # Nothing above 16 kHz: AAC drops it anyway, and peaks rise when it does.
    out = s.lowpass(out, 16000, order=4)
    # Fade out the last few milliseconds so the file ends in silence.
    fade = int(0.05 * s.SR)
    out[:, -fade:] *= np.linspace(1, 0, fade)
    return out


SONGS = {VICTORY.id: (VICTORY, victory_lap), GOLDEN.id: (GOLDEN, golden_days)}
