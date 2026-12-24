#!/usr/bin/env python3
"""Makes the clock's calm alarm sounds (app/src/main/res/raw/alarm_*.ogg) from scratch.

Every sound is synthesised here (no samples, no recordings), so they are ours to ship. Each one is
a seamless loop of 25–35 s; the app loops it and can fade it in. Needs numpy, scipy and ffmpeg:

    ~/ai/smartclock/server/.venv/bin/python tools/make_alarm_sounds.py
"""
import subprocess
import sys
import tempfile
import wave
from pathlib import Path

import numpy as np
from scipy.signal import butter, fftconvolve, sosfilt

SR = 44100
OUT = Path(__file__).resolve().parent.parent / "app/src/main/res/raw"
rng = np.random.default_rng(7)


def midi(n: float) -> float:
    return 440.0 * 2 ** ((n - 69) / 12)


def t_of(seconds: float) -> np.ndarray:
    return np.arange(int(seconds * SR)) / SR


def lowpass(x, hz, order=2):
    return sosfilt(butter(order, hz, "low", fs=SR, output="sos"), x)


def highpass(x, hz, order=2):
    return sosfilt(butter(order, hz, "high", fs=SR, output="sos"), x)


def reverb(x, seconds=2.6, mix=0.28, tone=5000):
    """A soft room: convolution with exponentially decaying, darkened noise."""
    t = t_of(seconds)
    ir = rng.standard_normal(len(t)) * np.exp(-t * 6.9 / seconds)
    ir = lowpass(ir, tone)
    ir /= np.sqrt(np.sum(ir ** 2))
    wet = fftconvolve(x, ir)
    dry = np.concatenate([x, np.zeros(len(wet) - len(x))])
    return (1 - mix) * dry + mix * wet * 0.6


def place(track, sound, at):
    i = int(at * SR)
    end = min(len(track), i + len(sound))
    track[i:end] += sound[: end - i]


def loop(x, body_seconds, fade=2.0):
    """Folds the tail (reverb, release) back onto the start, so the loop has no gap or click."""
    n = int(body_seconds * SR)
    out = x[:n].copy()
    tail = x[n:]
    out[: len(tail)] += tail[: n]
    f = int(fade * SR)  # a tiny crossfade at the seam for anything still sounding
    out[:f] *= np.linspace(0.9, 1, f)
    return out


def finish(x, name, rms_db=-19.0):
    x = x - np.mean(x)
    x *= 10 ** (rms_db / 20) / (np.sqrt(np.mean(x ** 2)) + 1e-12)
    peak = np.max(np.abs(x))
    if peak > 0.89:  # soft limit instead of clipping
        x = np.tanh(x / peak * 1.2) / np.tanh(1.2) * 0.89
    OUT.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory() as tmp:
        wav = Path(tmp) / "x.wav"
        with wave.open(str(wav), "wb") as w:
            w.setnchannels(1)
            w.setsampwidth(2)
            w.setframerate(SR)
            w.writeframes((x * 32767).astype("<i2").tobytes())
        target = OUT / f"alarm_{name}.ogg"
        subprocess.run(["ffmpeg", "-y", "-loglevel", "error", "-i", str(wav), "-c:a", "libvorbis", "-q:a", "3", str(target)], check=True)
    print(f"{target.name}: {len(x) / SR:.1f} s, {target.stat().st_size // 1024} kB")


# --- instruments -------------------------------------------------------------------------------

def bell(f, dur=5.0, bright=1.0):
    t = t_of(dur)
    partials = [(1.0, 1.0, 3.6), (2.0, 0.45, 2.4), (2.76, 0.28 * bright, 1.6), (5.40, 0.12 * bright, 0.9), (8.93, 0.05 * bright, 0.45)]
    out = sum(a * np.sin(2 * np.pi * f * r * t + rng.uniform(0, 6)) * np.exp(-t / d) for r, a, d in partials)
    return out * np.minimum(1, t / 0.004)


def tine(f, dur=2.4):
    """Kalimba: a warm fundamental, a quick metallic overtone, a soft knock."""
    t = t_of(dur)
    out = np.sin(2 * np.pi * f * t) * np.exp(-t / 0.9)
    out += 0.18 * np.sin(2 * np.pi * f * 5.95 * t) * np.exp(-t / 0.07)
    out += 0.10 * np.sin(2 * np.pi * f * 2.0 * t) * np.exp(-t / 0.35)
    return out * np.minimum(1, t / 0.002)


def pluck(f, dur=3.2):
    """Harp-like string: harmonics that die away faster the higher they are."""
    t = t_of(dur)
    out = np.zeros_like(t)
    for k in range(1, 14):
        if f * k > 9000:
            break
        amp = np.sin(np.pi * k * 0.18) / k ** 1.1
        out += amp * np.sin(2 * np.pi * f * k * t) * np.exp(-t * (0.9 + 0.55 * k))
    return out * np.minimum(1, t / 0.003)


def comb(f, dur=2.2):
    """Music box tooth."""
    t = t_of(dur)
    out = np.sin(2 * np.pi * f * t) * np.exp(-t / 0.75)
    out += 0.22 * np.sin(2 * np.pi * f * 2.0 * t) * np.exp(-t / 0.3)
    out += 0.07 * np.sin(2 * np.pi * f * 5.2 * t) * np.exp(-t / 0.08)
    return out * np.minimum(1, t / 0.0015)


def pad_voice(f, dur):
    t = t_of(dur)
    out = np.zeros_like(t)
    for detune in (-0.18, 0.0, 0.21):
        ff = f + detune
        out += np.sin(2 * np.pi * ff * t + rng.uniform(0, 6))
        out += 0.28 * np.sin(2 * np.pi * 2 * ff * t + rng.uniform(0, 6))
        out += 0.08 * np.sin(2 * np.pi * 3 * ff * t + rng.uniform(0, 6))
    return out / 3


# --- sounds -------------------------------------------------------------------------------------

def zvoncheky():
    """Slow bells on a D major pentatonic, wandering up and down."""
    scale = [62, 64, 66, 69, 71, 74, 76, 78, 81, 83]
    steps = [0, 2, 4, 3, 5, 7, 6, 4, 5, 3, 2, 4, 1, 3, 5, 8, 7, 5, 6, 4, 3, 1, 2, 0]
    beat = 1.15
    body = len(steps) * beat
    track = np.zeros(int((body + 6) * SR))
    for i, s in enumerate(steps):
        place(track, bell(midi(scale[s]), bright=0.8) * rng.uniform(0.75, 1.0), i * beat + rng.uniform(0, 0.03))
        if i % 6 == 0:  # a low, quiet bell under the phrase
            place(track, 0.35 * bell(midi(scale[s] - 12), dur=6, bright=0.4), i * beat)
    return loop(reverb(track, 3.0, 0.32), body)


def kalimba():
    """A light, swaying kalimba figure in C major pentatonic."""
    pattern = [(0, 72), (1, 76), (2, 79), (3, 76), (4, 81), (5, 79), (6, 76), (7, 74),
               (8, 72), (9, 74), (10, 76), (11, 79), (12, 84), (13, 81), (14, 79), (15, 76)]
    eighth = 0.34
    bars = 4
    body = bars * 16 * eighth
    track = np.zeros(int((body + 4) * SR))
    bass = [48, 45, 41, 43]  # C, A, F, G under each bar
    for b in range(bars):
        for pos, note in pattern:
            n = note + (2 if b == 1 and note in (72, 79) else 0) - (3 if b == 2 and note in (76,) else 0)
            place(track, tine(midi(n)) * rng.uniform(0.6, 0.9), (b * 16 + pos) * eighth + rng.uniform(0, 0.012))
        place(track, 0.7 * tine(midi(bass[b]), dur=3.5), b * 16 * eighth)
        place(track, 0.5 * tine(midi(bass[b] + 7), dur=3.0), (b * 16 + 8) * eighth)
    return loop(reverb(track, 2.2, 0.25), body)


def harfa():
    """Rolling harp arpeggios over Fmaj7 – Em7 – Dm7 – Cmaj9."""
    chords = [[53, 57, 60, 64, 65, 69], [52, 55, 59, 62, 64, 67], [50, 53, 57, 60, 62, 65], [48, 52, 55, 59, 62, 64]]
    step = 0.27
    order = [0, 1, 2, 3, 4, 5, 4, 3, 2, 3, 4, 5, 4, 3, 2, 1]
    body = len(chords) * len(order) * step * 2
    track = np.zeros(int((body + 5) * SR))
    t = 0.0
    for rep in range(2):
        for chord in chords:
            for i in order:
                place(track, pluck(midi(chord[i] + 12)) * rng.uniform(0.55, 0.8), t + rng.uniform(0, 0.01))
                t += step
            place(track, 0.6 * pluck(midi(chord[0]), dur=4), t - len(order) * step)
    return loop(reverb(track, 2.8, 0.3), body)


def skrinka():
    """A small waltz on a music box (our own tune)."""
    tune = [  # (beat, midi) in 3/4, 8 bars
        (0, 79), (1, 83), (2, 86), (3, 84), (4, 83), (5, 81),
        (6, 79), (7, 81), (8, 83), (9, 79), (10.5, 76), (11, 74),
        (12, 76), (13, 79), (14, 83), (15, 81), (16, 79), (17, 76),
        (18, 74), (19, 76), (20, 79), (21, 79),
    ]
    beat = 0.48
    body = 24 * beat * 2
    track = np.zeros(int((body + 4) * SR))
    bass = [55, 52, 48, 50, 55, 52, 50, 55]
    for rep in range(2):
        off = rep * 24 * beat
        for b, n in tune:
            place(track, comb(midi(n + (12 if rep else 0) * 0)) * rng.uniform(0.7, 0.9), off + b * beat)
        for bar, n in enumerate(bass):
            place(track, 0.45 * comb(midi(n), dur=2.6), off + bar * 3 * beat)
            place(track, 0.25 * comb(midi(n + 12)), off + (bar * 3 + 1.5) * beat)
    return loop(reverb(track, 2.0, 0.27, tone=6500), body)


def akordy():
    """Warm, slow chords with a bell now and then: Dmaj9 – Bm7 – Gmaj7 – Asus4."""
    chords = [[50, 57, 61, 64, 66], [47, 54, 57, 62, 66], [43, 50, 54, 59, 62], [45, 52, 57, 62, 64]]
    each = 7.0
    body = len(chords) * each
    track = np.zeros(int((body + 8) * SR))
    for i, chord in enumerate(chords):
        dur = each + 3.5
        t = t_of(dur)
        env = np.minimum(1, t / 2.2) * np.minimum(1, (dur - t) / 3.0)
        voices = sum(pad_voice(midi(n), dur) * (0.6 if n < 50 else 0.45) for n in chord)
        place(track, voices * env, i * each)
        place(track, 0.22 * bell(midi(chord[-1] + 12), dur=6, bright=0.5), i * each + 2.5)
    track = lowpass(track, 2400)
    track *= 1 + 0.06 * np.sin(2 * np.pi * 0.21 * np.arange(len(track)) / SR)  # a slow breath
    return loop(reverb(track, 3.5, 0.3), body, fade=3.0)


def vlny():
    """Sea waves on a quiet beach, with a wind chime far away."""
    body = 32.0
    total = body + 6
    n = int(total * SR)
    white = rng.standard_normal(n)
    surf = lowpass(highpass(white, 120), 900, order=2)
    hiss = lowpass(highpass(white, 1500), 5000)
    t = np.arange(n) / SR
    # Four waves in 32 s, each a slow rise and a longer wash out (exactly periodic, so it loops).
    phase = (t % 8.0) / 8.0
    wave_env = np.where(phase < 0.35, (phase / 0.35) ** 2, np.exp(-(phase - 0.35) * 5.5))
    track = surf * (0.25 + 1.0 * wave_env) + hiss * (0.05 + 0.5 * wave_env ** 2)
    chime_notes = [86, 90, 93, 95, 98]
    for at in np.arange(1.5, body, 3.7):
        place(track, 0.07 * bell(midi(rng.choice(chime_notes)), dur=4, bright=0.6), at)
    return loop(reverb(track, 2.0, 0.15), body, fade=3.0)


SOUNDS = {"zvoncheky": zvoncheky, "kalimba": kalimba, "harfa": harfa, "skrinka": skrinka, "akordy": akordy, "vlny": vlny}

if __name__ == "__main__":
    for name in sys.argv[1:] or SOUNDS:
        finish(SOUNDS[name](), name)
