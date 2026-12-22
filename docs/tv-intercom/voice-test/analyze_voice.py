#!/usr/bin/env python3
"""Voice-test PCM analysis: per-capture verdicts.
For each capture: duration, global peak/RMS, sample-value histogram
(zero-fill test: all samples in {-1,0,+1}?), per-1s peak/RMS series,
and speech-band (300-3400 Hz) Goertzel energy per 1 s at 500/1000/2000 Hz
to detect any human-voice-like energy anywhere in the window.
"""
import math, struct, sys

RATE = 16000

def goertzel(samples, freq, rate=RATE):
    n = len(samples)
    if n == 0:
        return 0.0
    k = 2.0 * math.pi * freq / rate
    coeff = 2.0 * math.cos(k)
    s1 = s2 = 0.0
    for x in samples:
        s0 = x + coeff * s1 - s2
        s2 = s1
        s1 = s0
    power = s1 * s1 + s2 * s2 - coeff * s1 * s2
    return math.sqrt(max(power, 0.0)) / n  # ~amplitude at freq

def analyse(path):
    raw = open(path, "rb").read()
    n = len(raw) // 2
    s = struct.unpack("<%dh" % n, raw[: n * 2])
    dur = n / RATE
    peak = max((abs(x) for x in s), default=0)
    rms = math.sqrt(sum(x * x for x in s) / n) if n else 0.0
    from collections import Counter
    hist = Counter(s)
    zero_fill = all(v in (-1, 0, 1) for v in hist)
    nz = sum(c for v, c in hist.items() if abs(v) > 1)
    big = sum(c for v, c in hist.items() if abs(v) > 1000)
    print("== %s" % path)
    print("samples=%d dur=%.1fs peak=%d rms=%.3f distinct_values=%d" % (n, dur, peak, rms, len(hist)))
    print("zero_fill{-1,0,+1}=%s  samples|v|>1: %d (%.4f%%)  samples|v|>1000: %d"
          % (zero_fill, nz, 100.0 * nz / max(n, 1), big))
    print("top values:", hist.most_common(6))
    # per-second series
    print("per-second: t, peak, rms, goertzel500, goertzel1000, goertzel2000")
    worst = []
    for t in range(int(dur)):
        seg = s[t * RATE:(t + 1) * RATE]
        if not seg:
            break
        pk = max(abs(x) for x in seg)
        rm = math.sqrt(sum(x * x for x in seg) / len(seg))
        g5 = goertzel(seg, 500)
        g1 = goertzel(seg, 1000)
        g2 = goertzel(seg, 2000)
        worst.append((pk, t, rm, g5, g1, g2))
        if pk > 1 or rm > 1.0:
            print("  t=%3ds peak=%6d rms=%8.2f g500=%7.2f g1000=%7.2f g2000=%7.2f" % (t, pk, rm, g5, g1, g2))
    worst.sort(reverse=True)
    print("loudest 5 seconds (by peak):", [(t, pk) for pk, t, *_ in worst[:5]])
    band_max = max((max(g5, g1, g2) for _, _, _, g5, g1, g2 in worst), default=0.0)
    print("max speech-band goertzel amplitude anywhere: %.2f" % band_max)
    print()

for p in sys.argv[1:]:
    analyse(p)
