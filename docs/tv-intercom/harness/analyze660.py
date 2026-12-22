#!/usr/bin/env python3
"""Goertzel-660 analysis of a phone-side recording (16 kHz s16le mono).

Per-second table: peak + max Goertzel-660 ratio over the second's ten
100 ms blocks (same Goertzel normalisation as analyze_content2.py).
Optionally judges caller-specified windows:
  --window name:start:end:expect   expect = present|absent
present = >=50% of the window's blocks have g660 > 0.3
absent  = <=10% of blocks have g660 > 0.3
Prints a JSON verdict line at the end; exit 0 iff all windows pass.
"""
import json, math, struct, sys

RATE = 16000
BLOCK = RATE // 10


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


def main():
    path = sys.argv[1]
    windows = []
    for arg in sys.argv[2:]:
        if arg.startswith("--window="):
            name, s, e, expect = arg[len("--window="):].split(":")
            windows.append((name, float(s), float(e), expect))
    data = open(path, "rb").read()
    n = len(data) // 2
    vals = struct.unpack("<%dh" % n, data[: n * 2])
    rows = []
    for i in range(0, len(vals) - BLOCK + 1, BLOCK):
        blk = vals[i:i + BLOCK]
        rows.append((max(abs(v) for v in blk), goertzel(blk, 660)))
    print("file=%s duration=%.1fs blocks=%d" % (path, n / RATE, len(rows)))
    print("sec  peak  g660max  blocks>0.3")
    for s in range(0, len(rows), 10):
        seg = rows[s:s + 10]
        if not seg:
            break
        print("%3d  %5d  %7.3f  %d/%d" % (
            s // 10, max(r[0] for r in seg), max(r[1] for r in seg),
            sum(1 for r in seg if r[1] > 0.3), len(seg)))
    verdicts = {}
    ok = True
    for name, s, e, expect in windows:
        seg = rows[int(s * 10):int(e * 10)]
        if not seg:
            verdicts[name] = {"error": "no blocks in window"}
            ok = False
            continue
        frac = sum(1 for r in seg if r[1] > 0.3) / len(seg)
        passed = frac >= 0.5 if expect == "present" else frac <= 0.1
        verdicts[name] = {"expect": expect, "frac660": round(frac, 2),
                          "peak": max(r[0] for r in seg), "pass": passed}
        ok = ok and passed
    print("VERDICT " + json.dumps(verdicts))
    print("OVERALL " + ("PASS" if ok else "FAIL"))
    return 0 if ok else 1


if __name__ == "__main__":
    sys.exit(main())
