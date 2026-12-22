#!/usr/bin/env python3
"""E3 tone-only CallProto client: playback ONLY (no MIC_ON).
Connects the call socket, SETVOL 3, OUT_SPK, SPK_ON, then feeds zero PCM
except 880 Hz bursts during the given windows (seconds since start,
matching MicTest3's phases), so the room contains a known signal while
the test app records. Keeps feeding (watchdog) for --secs."""
import argparse, math, socket, struct, sys, time

KEY = "788043"
CHUNK = 3200
ZERO = b"\x00" * CHUNK


def tone_chunk_stream(win):
    """Yield 100 ms chunks forever; 880 Hz bursts inside windows."""
    i = 0
    while True:
        t = i * 0.1
        on = any(a <= t < b for a, b in win)
        if on:
            out = bytearray()
            base = i * 1600
            for k in range(1600):
                pos = (base + k) % 9600
                if pos < 4800:
                    out += struct.pack("<h", int(9000 * math.sin(2 * math.pi * 880 * (base + k) / 16000)))
                else:
                    out += b"\x00\x00"
            yield bytes(out)
        else:
            yield ZERO
        i += 1


def readline(s):
    buf = b""
    while not buf.endswith(b"\n"):
        b = s.recv(1)
        if not b:
            break
        buf += b
    return buf.decode(errors="replace").strip()


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--secs", type=float, default=70.0)
    ap.add_argument("--win", action="append", default=[],
                    help="tone window a,b in seconds (repeatable)")
    args = ap.parse_args()
    win = [tuple(float(x) for x in w.split(",")) for w in args.win]

    audio = socket.create_connection(("127.0.0.1", 18899), timeout=10)
    audio.sendall(("KEY " + KEY + "\n").encode())
    assert readline(audio) == "OK"
    ctrl = socket.create_connection(("127.0.0.1", 18900), timeout=10)
    for cmd in ("SETVOL 3", "OUT_SPK", "SPK_ON"):
        ctrl.sendall((cmd + "\n").encode())
        print("ctrl ->", cmd, flush=True)
    time.sleep(0.3)
    gen = tone_chunk_stream(win)
    t0 = time.monotonic()
    nxt = t0
    while time.monotonic() - t0 < args.secs:
        audio.sendall(next(gen))
        nxt += 0.1
        dt = nxt - time.monotonic()
        if dt > 0:
            time.sleep(dt)
        else:
            nxt = time.monotonic()
    audio.close()
    time.sleep(0.5)
    ctrl.close()
    print("tone client done", flush=True)
    return 0


if __name__ == "__main__":
    sys.exit(main())
