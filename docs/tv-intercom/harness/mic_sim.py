#!/usr/bin/env python3
"""
Simulated room-mic endpoint (Track A test harness).

Connects to the TV app's mic channel (default 127.0.0.1:18901, an adb
forward to TV:8901) with the pairing key, obeys STREAM_ON / STREAM_OFF
lines from the TV, and while streaming sends a 660 Hz sine (amp 9000,
16 kHz mono s16le, 3200-byte / 100 ms chunks in real time) — the
"known room sound" the phone-side recording is then checked for
(Goertzel 660).

Usage:
  mic_sim.py [--host 127.0.0.1] [--port 18901] [--key 788043]
             [--duration 120] [--log mic_sim.log]
Exit codes: 0 = ran full duration; 2 = auth rejected / connect failed.
"""
import argparse, math, socket, struct, sys, threading, time

RATE = 16000
CHUNK = 3200  # 100 ms


def sine_chunk(start_sample, freq=660, amp=9000):
    out = bytearray()
    for i in range(CHUNK // 2):
        v = int(amp * math.sin(2 * math.pi * freq * (start_sample + i) / RATE))
        out += struct.pack("<h", v)
    return bytes(out)


class MicSim:
    def __init__(self, host, port, key, logf):
        self.host, self.port, self.key = host, port, key
        self.logf = logf
        self.sock = None
        self.streaming = False
        self.alive = True
        self.events = []  # (monotonic, "STREAM_ON"/"STREAM_OFF")

    def say(self, msg):
        line = "%s [micsim] %s" % (time.strftime("%H:%M:%S"), msg)
        print(line, flush=True)
        self.logf.write(line + "\n")
        self.logf.flush()

    def _sender(self):
        sample = 0
        nxt = time.monotonic()
        while self.streaming and self.alive:
            try:
                self.sock.sendall(sine_chunk(sample))
            except Exception as e:
                self.say("send failed (socket death?): %s" % e)
                self.alive = False
                break
            sample += CHUNK // 2
            nxt += 0.1
            dt = nxt - time.monotonic()
            if dt > 0:
                time.sleep(dt)
            else:
                nxt = time.monotonic()
        self.say("sender stopped")

    def run(self, duration):
        self.sock = socket.create_connection((self.host, self.port), timeout=10)
        self.sock.sendall(("KEY " + self.key + "\n").encode())
        # Read the auth reply byte-wise so no PCM/line bytes are swallowed.
        buf = b""
        while not buf.endswith(b"\n"):
            b = self.sock.recv(1)
            if not b:
                self.say("auth: connection closed with no reply -> REJECTED")
                return 2
            buf += b
        resp = buf.decode(errors="replace").strip()
        if resp != "OK":
            self.say("auth rejected: %r" % resp)
            return 2
        self.say("auth OK; idle, waiting for STREAM_ON")
        self.sock.settimeout(0.5)
        t0 = time.monotonic()
        linebuf = b""
        while self.alive and time.monotonic() - t0 < duration:
            try:
                data = self.sock.recv(4096)
            except socket.timeout:
                continue
            except Exception as e:
                self.say("recv error: %s" % e)
                break
            if not data:
                self.say("TV closed the connection")
                break
            linebuf += data
            while b"\n" in linebuf:
                line, linebuf = linebuf.split(b"\n", 1)
                txt = line.decode(errors="replace").strip()
                if not txt:
                    continue
                self.say("tv -> " + txt)
                if txt == "STREAM_ON":
                    self.events.append((time.monotonic(), "STREAM_ON"))
                    if not self.streaming:
                        self.streaming = True
                        threading.Thread(target=self._sender, daemon=True).start()
                        self.say("streaming 660 Hz sine (amp 9000)")
                elif txt == "STREAM_OFF":
                    self.events.append((time.monotonic(), "STREAM_OFF"))
                    self.streaming = False
                    self.say("stream stopped")
        self.streaming = False
        try:
            self.sock.close()
        except Exception:
            pass
        self.say("done; events=%s" % [(round(t - t0, 1), e) for t, e in self.events])
        return 0


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--host", default="127.0.0.1")
    ap.add_argument("--port", type=int, default=18901)
    ap.add_argument("--key", default="788043")
    ap.add_argument("--duration", type=float, default=120)
    ap.add_argument("--log", default="mic_sim.log")
    a = ap.parse_args()
    with open(a.log, "a") as logf:
        sim = MicSim(a.host, a.port, a.key, logf)
        sim.say("=== mic_sim start key=%s ===" % ("***" if a.key == "788043" else a.key))
        try:
            return sim.run(a.duration)
        except Exception as e:
            sim.say("fatal: %r" % e)
            return 2


if __name__ == "__main__":
    sys.exit(main())
