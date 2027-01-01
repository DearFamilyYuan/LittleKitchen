#!/usr/bin/env python3
"""Generate the synthesized sound effects for Little Kitchen (小厨房做饭).

Outputs into app/src/main/res/raw/ (pure Python stdlib, reproducible):
  wipe.wav   - soft scrub swish ("唰") while wiping mud off vegetables
  water.wav  - gentle tap stream ("哗哗") while the faucet runs
  chop.wav   - wooden cut tick ("咔") on every cut slice
  crack.wav  - egg crack ("咕咚") when the egg drops into the bowl
  sizzle.wav - pan sizzle ("滋啦") when an ingredient lands in the pot
  stir.wav   - soft wobble ("哗啦") on every stir beat
  ding.wav   - bright two-note chime ("叮") for step completions
  pop.wav    - light bubble pop ("啵") for taps
  done.wav   - three-note fanfare ("叮咚") when a dish is finished
  boing.wav  - springy bounce when something springs back (never scary)

cheer.wav (applause at the dish finish) is inherited from the Small
Animals Bathing project - see the Sound credits table in README.md.
"""
import math
import os
import struct
import wave

SR = 44100
OUT = os.path.join(os.path.dirname(__file__), "..", "app", "src", "main", "res", "raw")


def write_wav(name, samples):
    """Synthesize to a temp wav, ship as ogg (aapt stores wav uncompressed,
    which blows up the APK)."""
    import subprocess
    import tempfile
    base = os.path.splitext(name)[0]
    with tempfile.TemporaryDirectory() as td:
        tmp = os.path.join(td, name)
        with wave.open(tmp, "wb") as w:
            w.setnchannels(1)
            w.setsampwidth(2)
            w.setframerate(SR)
            w.writeframes(
                b"".join(
                    struct.pack("<h", max(-32767, min(32767, int(s * 32767))))
                    for s in samples
                )
            )
        subprocess.run(
            ["ffmpeg", "-y", "-i", tmp,
             "-c:a", "libvorbis", "-q:a", "5",
             os.path.join(OUT, base + ".ogg")],
            check=True, capture_output=True)


def _noise(dur, seed=0x0C11CA7E):
    """Deterministic white noise in [-1, 1]."""
    n = int(SR * dur)
    rnd = seed

    def nxt():
        nonlocal rnd
        rnd = (rnd * 1103515245 + 12345) & 0x7FFFFFFF
        return rnd / 0x3FFFFFFF - 1.0

    return [nxt() for _ in range(n)], n


def wipe(dur=0.35):
    """Soft scrub swish: band-passed noise bursts with a slow swell."""
    samples, n = _noise(dur, 0x5EED1234)
    out = []
    hp = 0.0
    prev = 0.0
    for i in range(n):
        t = i / SR
        w = samples[i]
        hp = 0.55 * (hp + w - prev)  # crude band-ish shaping
        prev = w
        env = math.sin(math.pi * min(1.0, t / dur)) ** 1.5  # swell in/out
        out.append(0.55 * env * hp)
    peak = max(abs(s) for s in out) or 1.0
    return [s / peak * 0.7 for s in out]


def water(dur=1.1):
    """Gentle tap stream: filtered noise with light bubbling modulation."""
    samples, n = _noise(dur, 0x77A7E2)
    out = []
    lp = 0.0
    for i in range(n):
        t = i / SR
        lp = 0.45 * samples[i] + 0.55 * lp
        bub = 1.0 + 0.35 * math.sin(2 * math.pi * 7.3 * t + math.sin(2 * math.pi * 2.1 * t))
        fade = min(1.0, t / 0.12) * min(1.0, (dur - t) / 0.25)
        out.append(0.42 * fade * bub * lp)
    peak = max(abs(s) for s in out) or 1.0
    return [s / peak * 0.65 for s in out]


def chop(dur=0.16):
    """Wooden cut tick: short bright noise transient + mid body tone."""
    samples, n = _noise(dur, 0x0C11CA7E)
    out = []
    hp = 0.0
    prev = 0.0
    for i in range(n):
        t = i / SR
        hp = 0.72 * (hp + samples[i] - prev)
        prev = samples[i]
        body = math.sin(2 * math.pi * 900 * t) * 0.6 + math.sin(2 * math.pi * 1400 * t) * 0.4
        env = math.exp(-t * 40)
        tick = hp * math.exp(-t * 120)
        out.append(0.75 * env * body + 0.4 * tick)
    peak = max(abs(s) for s in out) or 1.0
    return [s / peak * 0.85 for s in out]


def crack(dur=0.45):
    """Egg crack + glug: sharp shell tick then a soft low '咕咚' drop."""
    samples, n = _noise(dur, 0x0E6612)
    out = []
    lp = 0.0
    phase = 0.0
    for i in range(n):
        t = i / SR
        lp = 0.3 * samples[i] + 0.7 * lp
        tick = samples[i] * math.exp(-t * 90)
        # low glug starting at 0.12 s
        if t > 0.12:
            u = t - 0.12
            f = 180 * math.exp(-u * 4) + 40
            phase += 2 * math.pi * f / SR
            glug = math.sin(phase) * math.exp(-u * 7)
        else:
            glug = 0.0
        out.append(0.5 * tick + 0.8 * glug + 0.12 * lp)
    peak = max(abs(s) for s in out) or 1.0
    return [s / peak * 0.85 for s in out]


def sizzle(dur=0.9):
    """Pan sizzle: crackly high-passed noise with a quick attack tail."""
    samples, n = _noise(dur, 0x512211E)
    out = []
    hp = 0.0
    prev = 0.0
    for i in range(n):
        t = i / SR
        hp = 0.85 * (hp + samples[i] - prev)
        prev = samples[i]
        crackle = hp * (1.0 + 0.6 * math.sin(2 * math.pi * 23 * t))
        env = math.exp(-t * 2.8) * min(1.0, t / 0.02)
        out.append(0.5 * env * crackle)
    peak = max(abs(s) for s in out) or 1.0
    return [s / peak * 0.7 for s in out]


def stir(dur=0.30):
    """Soft stir wobble: low sine sweep with noise shimmer ('哗啦')."""
    samples, n = _noise(dur, 0x571234)
    out = []
    phase = 0.0
    for i in range(n):
        t = i / SR
        f = 260 + 120 * math.sin(2 * math.pi * 6 * t)
        phase += 2 * math.pi * f / SR
        env = math.sin(math.pi * min(1.0, t / dur)) ** 1.2
        out.append(env * (0.5 * math.sin(phase) + 0.25 * samples[i]))
    peak = max(abs(s) for s in out) or 1.0
    return [s / peak * 0.7 for s in out]


def ding(dur=0.9):
    """Two-note chime (C6 -> E6): step-complete reward."""
    out = [0.0] * int(SR * dur)

    def strike(start, freq, amp):
        s0 = int(start * SR)
        for i in range(s0, len(out)):
            t = (i - s0) / SR
            env = math.exp(-t * 6.0)
            v = (
                math.sin(2 * math.pi * freq * t)
                + 0.40 * math.sin(2 * math.pi * freq * 2.76 * t)
                + 0.20 * math.sin(2 * math.pi * freq * 5.4 * t)
            )
            out[i] += amp * env * v

    strike(0.0, 1046.5, 0.42)   # C6
    strike(0.14, 1318.5, 0.44)  # E6
    peak = max(abs(s) for s in out) or 1.0
    return [s / peak * 0.85 for s in out]


def pop(dur=0.12):
    """Light bubble pop: fast pitch-up sine blip."""
    n = int(SR * dur)
    out = []
    phase = 0.0
    for i in range(n):
        t = i / SR
        f = 520 + 620 * t / dur
        phase += 2 * math.pi * f / SR
        env = math.exp(-t * 32)
        out.append(0.85 * env * math.sin(phase))
    peak = max(abs(s) for s in out) or 1.0
    return [s / peak * 0.8 for s in out]


def done(dur=1.4):
    """Three-note fanfare (C6 -> E6 -> G6): a dish is finished!"""
    out = [0.0] * int(SR * dur)

    def strike(start, freq, amp):
        s0 = int(start * SR)
        for i in range(s0, len(out)):
            t = (i - s0) / SR
            env = math.exp(-t * 5.0)
            v = (
                math.sin(2 * math.pi * freq * t)
                + 0.35 * math.sin(2 * math.pi * freq * 2.76 * t)
                + 0.15 * math.sin(2 * math.pi * freq * 5.4 * t)
            )
            out[i] += amp * env * v

    strike(0.0, 1046.5, 0.40)   # C6
    strike(0.16, 1318.5, 0.42)  # E6
    strike(0.32, 1568.0, 0.46)  # G6
    peak = max(abs(s) for s in out) or 1.0
    return [s / peak * 0.9 for s in out]


def boing(dur=0.55):
    """Springy bounce-back: pitch-swept sine (up then wobble), never scary."""
    n = int(SR * dur)
    out = []
    phase = 0.0
    for i in range(n):
        t = i / SR
        f = 240 + 420 * math.exp(-t * 7) + 60 * math.sin(2 * math.pi * 9 * t)
        phase += 2 * math.pi * f / SR
        env = math.exp(-t * 5.5)
        out.append(0.9 * env * math.sin(phase))
    peak = max(abs(s) for s in out) or 1.0
    return [s / peak * 0.85 for s in out]


os.makedirs(OUT, exist_ok=True)
write_wav("wipe.wav", wipe())
write_wav("water.wav", water())
write_wav("chop.wav", chop())
write_wav("crack.wav", crack())
write_wav("sizzle.wav", sizzle())
write_wav("stir.wav", stir())
write_wav("ding.wav", ding())
write_wav("pop.wav", pop())
write_wav("done.wav", done())
write_wav("boing.wav", boing())
print("wrote: wipe water chop crack sizzle stir ding pop done boing (.wav)")
