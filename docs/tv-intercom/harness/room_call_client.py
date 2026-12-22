#!/usr/bin/env python3
"""
Conducted call client for Track A room-mic tests.

Acts as Mo's phone: connects the audio channel (8899 via forward
18899) + control channel (8900 via 18900), records ALL downlink audio
(TV -> phone) to a PCM file with a monotonic timeline, feeds uplink
PCM (zeros, or a 440 Hz tone with --tone-up) in real time, and sends
control commands on a timed script.

Script format: comma list of at=<sec>:<CMD>, e.g.
  --script "0:SPK_OFF,0:OUT_BT,0:MIC_ON,10:MIC_OFF,10:OUT_SPK,10:SPK_ON"
Commands at the same second are sent in order. Call ends at
--duration; sockets close audio-first (phone_end), like the real app.

Outputs: <out>.pcm (raw downlink), <out>.log (timestamped ctrl lines +
uplink/downlink byte counts). Timeline zero = audio auth OK.
"""
import argparse, math, socket, struct, sys, threading, time

CHUNK = 3200
ZERO = b"\x00" * CHUNK


def tone_chunk(start_sample, freq=440, amp=9000):
    out = bytearray()
    for i in range(CHUNK // 2):
        v = int(amp * math.sin(2 * math.pi * freq * (start_sample + i) / 16000))
        out += struct.pack("<h", v)
    return bytes(out)


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--host", default="127.0.0.1")
    ap.add_argument("--aport", type=int, default=18899)
    ap.add_argument("--cport", type=int, default=18900)
    ap.add_argument("--key", default="788043")
    ap.add_argument("--duration", type=float, default=20)
    ap.add_argument("--script", default="0:SPK_OFF,0:OUT_BT,0:MIC_ON")
    ap.add_argument("--tone-up", action="store_true",
                    help="feed 440 Hz amp-9000 uplink instead of zeros")
    ap.add_argument("--out", required=True)
    a = ap.parse_args()

    logf = open(a.out + ".log", "w")
    pcmf = open(a.out + ".pcm", "wb")

    def say(msg):
        line = "%s [call] %s" % (time.strftime("%H:%M:%S"), msg)
        print(line, flush=True)
        logf.write(line + "\n")
        logf.flush()

    steps = []
    for part in a.script.split(","):
        part = part.strip()
        if not part:
            continue
        at, cmd = part.split(":", 1)
        steps.append((float(at), cmd))
    steps.sort(key=lambda x: x[0])

    audio = socket.create_connection((a.host, a.aport), timeout=10)
    audio.sendall(("KEY " + a.key + "\n").encode())
    buf = b""
    while not buf.endswith(b"\n"):
        b = audio.recv(1)
        if not b:
            break
        buf += b
    resp = buf.decode(errors="replace").strip()
    if resp != "OK":
        say("auth rejected: %r" % resp)
        return 2
    say("audio auth OK")
    t0 = time.monotonic()
    down_bytes = [0]
    alive = [True]

    def reader():
        try:
            while alive[0]:
                data = audio.recv(65536)
                if not data:
                    say("audio EOF at +%.1fs" % (time.monotonic() - t0))
                    break
                pcmf.write(data)
                pcmf.flush()
                down_bytes[0] += len(data)
        except Exception as e:
            say("reader: %s" % e)

    threading.Thread(target=reader, daemon=True).start()

    ctrl = socket.create_connection((a.host, a.cport), timeout=10)

    def ctrl_reader():
        cbuf = b""
        try:
            while alive[0]:
                data = ctrl.recv(4096)
                if not data:
                    break
                cbuf += data
                while b"\n" in cbuf:
                    line, cbuf = cbuf.split(b"\n", 1)
                    txt = line.decode(errors="replace").strip()
                    if txt:
                        say("ctrl <- +%0.1fs %s" % (time.monotonic() - t0, txt))
        except Exception:
            pass

    threading.Thread(target=ctrl_reader, daemon=True).start()

    def send_ctrl(cmd):
        try:
            ctrl.sendall((cmd + "\n").encode())
            say("ctrl -> +%.1fs %s" % (time.monotonic() - t0, cmd))
        except Exception as e:
            say("ctrl send failed %s: %s" % (cmd, e))

    sample = 0
    nxt = time.monotonic()
    sent_steps = 0
    while time.monotonic() - t0 < a.duration:
        el = time.monotonic() - t0
        while sent_steps < len(steps) and steps[sent_steps][0] <= el:
            send_ctrl(steps[sent_steps][1])
            sent_steps += 1
        chunk = tone_chunk(sample) if a.tone_up else ZERO
        sample += CHUNK // 2
        try:
            audio.sendall(chunk)
        except Exception as e:
            say("audio send failed: %s" % e)
            break
        nxt += 0.1
        dt = nxt - time.monotonic()
        if dt > 0:
            time.sleep(dt)
        else:
            nxt = time.monotonic()
    while sent_steps < len(steps):
        send_ctrl(steps[sent_steps][1])
        sent_steps += 1
    say("call duration reached; downlink bytes=%d (%.1fs of PCM)"
        % (down_bytes[0], down_bytes[0] / 32000.0))
    alive[0] = False
    try:
        audio.close()
    except Exception:
        pass
    time.sleep(0.5)
    try:
        ctrl.close()
    except Exception:
        pass
    pcmf.close()
    logf.close()
    return 0


if __name__ == "__main__":
    sys.exit(main())
