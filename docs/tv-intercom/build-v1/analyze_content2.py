#!/usr/bin/env python3
"""Analyse a content-test capture (16 kHz s16le mono PCM).
Per 100 ms block: peak + Goertzel energy ratio at 440 Hz and 880 Hz.
Prints per-second aggregates so the verdict (payload / room / both)
can be read off against the known tone window."""
import json, math, struct, sys

path = sys.argv[1]
data = open(path, "rb").read()
n = len(data) // 2
vals = struct.unpack("<%dh" % n, data[:n * 2])
RATE = 16000
BLOCK = RATE // 10  # 100 ms


def goertzel(block, freq):
    total = sum(v * v for v in block) / len(block)
    if total <= 1.0:
        return 0.0
    w = 2 * math.pi * freq / RATE
    coeff = 2 * math.cos(w)
    s1 = s2 = 0.0
    for v in block:
        s0 = v + coeff * s1 - s2
        s2, s1 = s1, s0
    power = s1 * s1 + s2 * s2 - coeff * s1 * s2
    return power / (len(block) * total)


rows = []
for i in range(0, len(vals) - BLOCK + 1, BLOCK):
    blk = vals[i:i + BLOCK]
    peak = max(abs(v) for v in blk)
    rows.append((peak, goertzel(blk, 440), goertzel(blk, 880)))

print("file=%s samples=%d duration=%.1fs blocks=%d" % (path, n, n / RATE, len(rows)))
print("sec  peak  g440max  g880max")
for s in range(0, len(rows), 10):
    seg = rows[s:s + 10]
    if not seg:
        break
    print("%3d  %5d  %7.3f  %7.3f" % (
        s // 10,
        max(r[0] for r in seg),
        max(r[1] for r in seg),
        max(r[2] for r in seg)))

# Segment verdicts: caller passes tone window [t1,t2] in capture seconds.
if len(sys.argv) >= 4:
    t1, t2 = float(sys.argv[2]), float(sys.argv[3])
    def seg_stats(a, b):
        seg = rows[int(a * 10):int(b * 10)]
        if not seg:
            return {}
        return {
            "peak": max(r[0] for r in seg),
            "g440_blocks>0.3": sum(1 for r in seg if r[1] > 0.3),
            "g880_blocks>0.3": sum(1 for r in seg if r[2] > 0.3),
            "blocks": len(seg),
        }
    print(json.dumps({
        "pre_tone": seg_stats(2, t1 - 1),
        "tone_window": seg_stats(t1 + 1, t2 - 1),
        "post_tone": seg_stats(t2 + 1, t2 + 8),
    }, indent=1))
