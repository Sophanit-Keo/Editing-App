"""A small synthesizer for the app's original music: instruments, effects and a mixer, in numpy.

Every sound is made from sine waves and noise, so the tracks are entirely the project's own work. Noise comes from
seeded generators, so the same code always renders the same audio.
"""
import numpy as np
from scipy import signal

SR = 44100


def midi_hz(note):
    """The frequency of a MIDI note number (A4 = 69 = 440 Hz)."""
    return 440.0 * 2.0 ** ((np.asarray(note, dtype=float) - 69.0) / 12.0)


def times(seconds):
    return np.arange(int(round(seconds * SR))) / SR


def rng(seed):
    return np.random.default_rng(seed)


# ---- Filters ------------------------------------------------------------------------------------------------------


def lowpass(x, hz, order=2):
    sos = signal.butter(order, min(hz, SR * 0.45), "low", fs=SR, output="sos")
    return signal.sosfilt(sos, x, axis=-1)


def highpass(x, hz, order=2):
    sos = signal.butter(order, hz, "high", fs=SR, output="sos")
    return signal.sosfilt(sos, x, axis=-1)


def bandpass(x, lo, hi, order=2):
    sos = signal.butter(order, [lo, min(hi, SR * 0.45)], "band", fs=SR, output="sos")
    return signal.sosfilt(sos, x, axis=-1)


def swept_lowpass(x, cutoffs, block=256, order=2):
    """A lowpass whose cutoff follows [cutoffs] (one value per sample), changed every [block] samples."""
    x = np.atleast_2d(x)
    out = np.zeros_like(x)
    zi = None
    for start in range(0, x.shape[-1], block):
        hz = float(np.clip(cutoffs[min(start, len(cutoffs) - 1)], 40, SR * 0.45))
        sos = signal.butter(order, hz, "low", fs=SR, output="sos")
        if zi is None:
            zi = np.zeros((x.shape[0], sos.shape[0], 2))
        seg = x[:, start:start + block]
        for ch in range(x.shape[0]):
            out[ch, start:start + block], zi[ch] = signal.sosfilt(sos, seg[ch], zi=zi[ch])
    return out


# ---- Oscillators --------------------------------------------------------------------------------------------------


def saw(freq, t, phase=0.0, max_hz=16000.0):
    """A band-limited sawtooth: its harmonics up to [max_hz], so it doesn't alias."""
    k_max = max(1, int(min(max_hz, SR * 0.45) // freq))
    out = np.zeros_like(t)
    for k in range(1, k_max + 1):
        out += np.sin(2 * np.pi * k * (freq * t + phase)) / k
    return out * (2 / np.pi)


def square(freq, t, phase=0.0, max_hz=12000.0):
    k_max = max(1, int(min(max_hz, SR * 0.45) // freq))
    out = np.zeros_like(t)
    for k in range(1, k_max + 1, 2):
        out += np.sin(2 * np.pi * k * (freq * t + phase)) / k
    return out * (4 / np.pi)


def triangle(freq, t, max_hz=8000.0):
    k_max = max(1, int(min(max_hz, SR * 0.45) // freq))
    out = np.zeros_like(t)
    for i, k in enumerate(range(1, k_max + 1, 2)):
        out += (-1) ** i * np.sin(2 * np.pi * k * freq * t) / (k * k)
    return out * (8 / np.pi ** 2)


# ---- Envelopes ----------------------------------------------------------------------------------------------------


def adsr(n, attack, decay, sustain, release, hold):
    """An envelope [n] samples long: attack, decay to [sustain], held until [hold] seconds, then released."""
    t = np.arange(n) / SR
    env = np.empty(n)
    a = max(attack, 1e-4)
    env[:] = sustain + (1 - sustain) * np.exp(-np.maximum(t - a, 0) / max(decay, 1e-4))
    env[t < a] = t[t < a] / a
    rel = t >= hold
    if rel.any():
        level = env[~rel][-1] if (~rel).any() else 0.0
        env[rel] = level * np.exp(-(t[rel] - hold) / max(release, 1e-4))
    return env


def release_tail(env, hold, release):
    """[env] faded out from [hold] seconds on, over about [release] seconds."""
    t = np.arange(len(env)) / SR
    fade = np.where(t < hold, 1.0, np.exp(-(t - hold) / max(release, 1e-4)))
    return env * fade


# ---- Drums --------------------------------------------------------------------------------------------------------


def kick(punch=1.0, length=0.42, low=47.0):
    t = times(length)
    freq = low + 115 * np.exp(-t / 0.032) + 260 * np.exp(-t / 0.0035)
    body = np.sin(2 * np.pi * np.cumsum(freq) / SR) * np.exp(-t / 0.26)
    body *= np.minimum(1, t / 0.0012)
    click = highpass(rng(1).standard_normal(len(t)), 2500) * np.exp(-t / 0.0025) * 0.35
    k = np.tanh(1.8 * punch * (body + click)) / np.tanh(1.8 * punch)
    return k * np.minimum(1, (length - t) / 0.02)


def clap(seed=2, length=0.45):
    t = times(length)
    noise = rng(seed).standard_normal((2, len(t)))
    env = np.zeros(len(t))
    for i, start in enumerate((0.0, 0.0095, 0.019, 0.029)):
        m = t >= start
        env[m] += np.exp(-(t[m] - start) / (0.0065 if i < 3 else 0.11)) * (0.8 if i < 3 else 1.0)
    out = bandpass(noise * env, 850, 5200)
    return out / np.abs(out).max()


def snare(seed=3, length=0.35, tone_hz=185.0):
    t = times(length)
    noise = bandpass(rng(seed).standard_normal((2, len(t))), 1500, 9500) * np.exp(-t / 0.12)
    tone = np.sin(2 * np.pi * tone_hz * t) * np.exp(-t / 0.07) * 0.9
    out = noise * 0.8 + tone
    return out / np.abs(out).max()


def hat(seed=4, decay=0.035, length=None, bright=7500.0):
    length = length or max(0.06, decay * 6)
    t = times(length)
    noise = rng(seed).standard_normal((2, len(t)))
    # A touch of metallic ring from inharmonic square waves, like an analog hat.
    ring = sum(np.sign(np.sin(2 * np.pi * f * t)) for f in (5100, 7300, 8550, 10200)) * 0.15
    out = highpass(noise + ring, bright, order=4) * np.exp(-t / decay)
    return out / np.abs(out).max()


def shaker(seed=5, length=0.12):
    t = times(length)
    env = np.minimum(1, t / 0.012) * np.exp(-np.maximum(t - 0.012, 0) / 0.04)
    out = bandpass(rng(seed).standard_normal((2, len(t))), 4500, 12000) * env
    return out / np.abs(out).max()


def crash(seed=6, length=2.6):
    t = times(length)
    noise = highpass(rng(seed).standard_normal((2, len(t))), 3200, order=2)
    partials = sum(
        np.sin(2 * np.pi * f * t + p) * np.exp(-t / d)
        for f, p, d in zip((3120, 4570, 5310, 6830, 8110), (0, 1, 2, 3, 4), (1.1, 0.9, 0.8, 0.6, 0.5))
    ) * 0.12
    env = np.exp(-t / 0.75) * np.minimum(1, t / 0.002)
    out = (noise + partials) * env
    return out / np.abs(out).max()


def riser(seconds, seed=7, top_hz=9000.0):
    """White noise that opens up and swells over [seconds]: the build before a drop."""
    t = times(seconds)
    ramp = (t / seconds) ** 2
    noise = rng(seed).standard_normal((2, len(t)))
    out = swept_lowpass(noise, 300 + ramp * top_hz) * (0.15 + 0.85 * ramp)
    return out / np.abs(out).max()


def impact(length=2.2):
    """A deep boom for the first beat of a drop."""
    t = times(length)
    freq = 34 + 40 * np.exp(-t / 0.15)
    boom = np.sin(2 * np.pi * np.cumsum(freq) / SR) * np.exp(-t / 0.7)
    air = lowpass(rng(8).standard_normal(len(t)), 900) * np.exp(-t / 0.25) * 0.4
    out = np.tanh(1.5 * (boom + air))
    return out / np.abs(out).max()


def downlifter(length=1.6, seed=9):
    """Noise that falls and fades: the end of a section."""
    t = times(length)
    fall = 1 - t / length
    out = swept_lowpass(rng(seed).standard_normal((2, len(t))), 200 + 7000 * fall ** 2) * fall ** 1.5
    return out / np.abs(out).max()


# ---- Tonal instruments --------------------------------------------------------------------------------------------


def sub_bass(note, seconds, drive=1.3):
    f = float(midi_hz(note))
    t = times(seconds + 0.03)
    tone = np.sin(2 * np.pi * f * t) + 0.18 * np.sin(4 * np.pi * f * t)
    env = adsr(len(t), 0.004, 0.2, 0.9, 0.025, seconds)
    return np.tanh(drive * tone * env) / np.tanh(drive)


def saw_bass(note, seconds, cutoff=900.0):
    f = float(midi_hz(note))
    t = times(seconds + 0.04)
    tone = saw(f, t, max_hz=6000) * 0.7 + np.sin(2 * np.pi * f * t)
    env = adsr(len(t), 0.003, 0.12, 0.75, 0.03, seconds)
    return lowpass(tone * env, cutoff, order=2)


def supersaw(notes, seconds, voices=7, detune_cents=22.0, cutoff=5200.0, seed=10, attack=0.01, release=0.12):
    """Chords from several detuned sawtooth waves per note, spread across the stereo field."""
    t = times(seconds + release * 4)
    r = rng(seed)
    out = np.zeros((2, len(t)))
    for note in np.atleast_1d(notes):
        f0 = float(midi_hz(note))
        for v in range(voices):
            spread = (v / (voices - 1) - 0.5) * 2 if voices > 1 else 0.0
            f = f0 * 2 ** (spread * detune_cents / 1200)
            wave = saw(f, t, phase=r.random(), max_hz=12000)
            pan = 0.5 + 0.45 * spread
            out[0] += wave * np.cos(pan * np.pi / 2)
            out[1] += wave * np.sin(pan * np.pi / 2)
    env = adsr(len(t), attack, 0.3, 0.85, release, seconds)
    out = lowpass(out * env, cutoff, order=2)
    return out / max(1.0, np.abs(out).max())


def pad(notes, seconds, cutoff=1800.0, seed=11):
    """Soft, slow chords: detuned saws through a gentle lowpass, swelling in and out."""
    return supersaw(notes, seconds, voices=3, detune_cents=9.0, cutoff=cutoff, seed=seed, attack=0.45, release=0.7)


def epiano(note, seconds, velocity=0.8):
    """An electric piano from two-operator FM: a bright bell-like attack that mellows as it rings."""
    f = float(midi_hz(note))
    t = times(seconds + 1.2)
    index = (1.6 * velocity + 0.4) * np.exp(-t / 0.45) + 0.25
    mod = np.sin(2 * np.pi * f * t) * index
    body = np.sin(2 * np.pi * f * t + mod)
    tine = np.sin(2 * np.pi * 14 * f * t) * np.exp(-t / 0.012) * 0.25 if 14 * f < SR * 0.45 else 0
    decay = 1.6 * (261.6 / f) ** 0.35
    env = np.minimum(1, t / 0.002) * np.exp(-t / decay)
    env = release_tail(env, seconds, 0.09)
    tone = (body + tine) * env * velocity
    # A slow stereo tremolo, like the classic suitcase piano.
    trem = 0.5 + 0.18 * np.sin(2 * np.pi * 4.2 * t)
    return np.vstack([tone * trem, tone * (1 - trem)])


def pluck(note, seconds, brightness=1.0, seed=12):
    """A plucked synth: bright harmonics that die away quickly, leaving the fundamental."""
    f = float(midi_hz(note))
    t = times(seconds + 0.6)
    k_max = max(1, int(min(11000 * brightness, SR * 0.45) // f))
    tone = np.zeros_like(t)
    for k in range(1, k_max + 1):
        tone += np.sin(2 * np.pi * k * f * t) / k ** 1.1 * np.exp(-t / (0.42 / (1 + 0.55 * (k - 1))))
    env = np.minimum(1, t / 0.0015)
    env = release_tail(env, seconds, 0.08)
    return tone * env


def marimba(note, seconds):
    """A wooden mallet: a fundamental with two fast-fading inharmonic partials and a soft click."""
    f = float(midi_hz(note))
    t = times(min(seconds, 1.2) + 0.5)
    scale = (440.0 / f) ** 0.4
    tone = np.sin(2 * np.pi * f * t) * np.exp(-t / (0.38 * scale))
    tone += 0.32 * np.sin(2 * np.pi * 3.93 * f * t) * np.exp(-t / (0.08 * scale))
    tone += 0.1 * np.sin(2 * np.pi * 9.2 * f * t) * np.exp(-t / (0.03 * scale)) if 9.2 * f < SR * 0.45 else 0
    click = lowpass(rng(13).standard_normal(len(t)), 3000) * np.exp(-t / 0.002) * 0.15
    return (tone + click) * np.minimum(1, t / 0.001)


def lead(note, seconds, seed=14):
    """A singing lead: three detuned saws, slightly filtered, with vibrato that comes in after the attack."""
    f = float(midi_hz(note))
    t = times(seconds + 0.25)
    vib = 1 + 0.004 * np.sin(2 * np.pi * 5.5 * t) * np.clip((t - 0.15) / 0.3, 0, 1)
    phase_t = np.cumsum(vib) / SR
    r = rng(seed)
    tone = sum(saw(f * 2 ** (c / 1200), phase_t, phase=r.random(), max_hz=10000) for c in (-9, 0, 9)) / 3
    env = adsr(len(t), 0.008, 0.2, 0.8, 0.07, seconds)
    return lowpass(tone * env, 4200, order=2)


# ---- Effects ------------------------------------------------------------------------------------------------------


def reverb_ir(seconds=2.2, damping_hz=6000.0, seed=20, predelay=0.012):
    """A stereo impulse response: decorrelated noise that fades out over [seconds] and darkens as it does."""
    t = times(seconds)
    noise = rng(seed).standard_normal((2, len(t)))
    early = np.exp(-t / (seconds / 6.9))
    ir = noise * early
    ir = 0.6 * ir + 0.4 * lowpass(ir, damping_hz * 0.3)
    ir = lowpass(ir, damping_hz)
    pad_n = int(predelay * SR)
    ir = np.concatenate([np.zeros((2, pad_n)), ir], axis=1)
    return ir / np.sqrt((ir ** 2).sum(axis=1, keepdims=True))


def reverb(x, ir):
    x = np.atleast_2d(x)
    if x.shape[0] == 1:
        x = np.vstack([x, x])
    wet = np.vstack([signal.fftconvolve(x[ch], ir[ch])[:x.shape[1]] for ch in range(2)])
    return wet


def echo(x, delay_s, feedback=0.35, taps=5, pingpong=True):
    """A tempo-synced echo: each repeat quieter, alternating sides when [pingpong]."""
    x = np.atleast_2d(x)
    if x.shape[0] == 1:
        x = np.vstack([x, x])
    d = int(round(delay_s * SR))
    out = np.zeros_like(x)
    for i in range(1, taps + 1):
        g = feedback ** i
        shifted = np.zeros_like(x)
        shifted[:, i * d:] = x[:, :x.shape[1] - i * d]
        if pingpong and i % 2 == 1:
            shifted = shifted[::-1]
        out += g * lowpass(shifted, 5000)
    return out


def duck(n, beat_times, depth=0.6, release=0.16, attack=0.004):
    """A gain curve that dips on each of [beat_times] and recovers: the "pumping" of sidechain compression."""
    t = np.arange(n) / SR
    gain = np.ones(n)
    for bt in beat_times:
        i0 = int(bt * SR)
        if i0 >= n:
            break
        i1 = min(n, i0 + int((release * 6) * SR))
        tt = t[i0:i1] - bt
        dip = depth * np.exp(-tt / release) * np.minimum(1, tt / attack + 0.3)
        gain[i0:i1] = np.minimum(gain[i0:i1], 1 - dip)
    return gain


def true_peaks(x, oversample=4):
    """The peak of [x] at each sample, including the peaks between samples that a player's reconstruction makes."""
    up = signal.resample_poly(x, oversample, 1, axis=-1)
    return np.abs(up).max(axis=0).reshape(-1, oversample).max(axis=1)[: x.shape[1]]


def limiter(x, ceiling_db=-1.0, lookahead=0.004, release=0.08):
    """A lookahead peak limiter: no peak of the result, between samples included, goes above [ceiling_db]."""
    ceiling = 10 ** (ceiling_db / 20)
    need = np.minimum(1.0, ceiling / np.maximum(true_peaks(x), 1e-12))
    la = max(1, int(lookahead * SR))
    # Start reducing [la] samples ahead of each peak: the lowest gain needed in the next [la] samples.
    from scipy.ndimage import minimum_filter1d
    ahead = minimum_filter1d(need, size=la, origin=-(la // 2))
    # Smooth the attack over the lookahead, and let the gain recover slowly.
    smooth = np.convolve(ahead, np.ones(la) / la, mode="same")
    coeff = np.exp(-1.0 / (release * SR))
    gain = signal.lfilter([1 - coeff], [1, -coeff], smooth - 1.0) + 1.0
    gain = np.minimum(gain, smooth)
    gain = np.minimum(gain, need)
    return x * gain


def peaking(x, hz, gain_db, q=1.0):
    """A bell EQ: boosts or cuts [gain_db] around [hz] (the RBJ cookbook's peaking filter)."""
    a = 10 ** (gain_db / 40)
    w0 = 2 * np.pi * hz / SR
    alpha = np.sin(w0) / (2 * q)
    b = [1 + alpha * a, -2 * np.cos(w0), 1 - alpha * a]
    den = [1 + alpha / a, -2 * np.cos(w0), 1 - alpha / a]
    return signal.lfilter(np.array(b) / den[0], np.array(den) / den[0], x, axis=-1)


def pan(mono, position):
    """[mono] placed between left (-1) and right (1) with equal power."""
    angle = (position + 1) * np.pi / 4
    return np.vstack([mono * np.cos(angle), mono * np.sin(angle)])


def high_shelf(x, hz, gain_db, slope=0.8):
    """Raises or lowers everything above about [hz] by [gain_db] (the RBJ cookbook's high shelf)."""
    a = 10 ** (gain_db / 40)
    w0 = 2 * np.pi * hz / SR
    alpha = np.sin(w0) / 2 * np.sqrt((a + 1 / a) * (1 / slope - 1) + 2)
    cos = np.cos(w0)
    b = [a * ((a + 1) + (a - 1) * cos + 2 * np.sqrt(a) * alpha),
         -2 * a * ((a - 1) + (a + 1) * cos),
         a * ((a + 1) + (a - 1) * cos - 2 * np.sqrt(a) * alpha)]
    den = [(a + 1) - (a - 1) * cos + 2 * np.sqrt(a) * alpha,
           2 * ((a - 1) - (a + 1) * cos),
           (a + 1) - (a - 1) * cos - 2 * np.sqrt(a) * alpha]
    return signal.lfilter(np.array(b) / den[0], np.array(den) / den[0], x, axis=-1)


# ---- Mixer --------------------------------------------------------------------------------------------------------


class Mix:
    """Named stereo buses as long as a song. Sounds are added at times in seconds."""

    def __init__(self, seconds):
        self.n = int(round(seconds * SR))
        self.buses = {}

    def bus(self, name):
        if name not in self.buses:
            self.buses[name] = np.zeros((2, self.n))
        return self.buses[name]

    def add(self, name, sound, at, gain=1.0, position=0.0):
        sound = np.asarray(sound, dtype=float)
        if sound.ndim == 1:
            sound = pan(sound, position)
        i0 = int(round(at * SR))
        if i0 >= self.n:
            return
        i1 = min(self.n, i0 + sound.shape[1])
        self.bus(name)[:, i0:i1] += gain * sound[:, :i1 - i0]
