#!/usr/bin/env python3
"""
CONTENT TEST (build v1.0 architecture decider, 23 Dec 2026).

Question: when the gate is open under the protocol arm, WHAT does the TV
app's source-6 capture contain?
  (a) only the protocol device's streamed payload,
  (b) only the TV room (built-in mic),
  (c) a mix of both.

Method: protocol arm streams a 440 Hz burst PATTERN (or ZERO) as voice
payload. Simultaneously the call client feeds 880 Hz bursts on the call
audio socket -> CallProto plays them on the TV SPEAKERS at SETVOL 3 ->
the room contains a known 880 Hz signal. All forwarded capture is saved
and analysed per 100 ms (Goertzel 440 vs 880).

Modes:
  --payload pattern : stream 440 pattern; tone window on speakers
  --payload zero    : stream zero-PCM;  tone window on speakers
"""
import argparse, asyncio, json, math, os, socket, struct, sys, threading, time
from datetime import datetime

try:
    from zoneinfo import ZoneInfo
    AEST = ZoneInfo("Australia/Brisbane")
except Exception:
    AEST = None

HERE = os.path.dirname(os.path.abspath(__file__))
ARM5 = os.path.join(HERE, "arm5")
sys.path.insert(0, os.path.join(ARM5, "pylib"))

KEY = "788043"
CHUNK = 3200            # 100 ms of 16 kHz mono s16le (call audio socket)
ZERO = b"\x00" * CHUNK
RATE_P = 8000           # protocol voice payload rate


def wall():
    now = datetime.now(AEST) if AEST is not None else datetime.now()
    return now.strftime("%H:%M:%S.") + ("%03d" % (now.microsecond // 1000))


def make_pattern():
    out = bytearray()
    for _ in range(3):
        for i in range(int(RATE_P * 0.3)):
            out += struct.pack("<h", int(12000 * math.sin(2 * math.pi * 440 * i / RATE_P)))
        out += bytes(int(RATE_P * 0.3) * 2)
    return bytes(out)


PATTERN = make_pattern()
STREAM_BUF = PATTERN + bytes(len(PATTERN))


def make_tone_feed(seconds):
    """16 kHz s16: 880 Hz bursts 300 ms on / 300 ms off, amp 9000."""
    total = int(16000 * seconds)
    out = bytearray()
    for i in range(total):
        pos = (i % 9600)  # 600 ms cycle
        if pos < 4800:
            out += struct.pack("<h", int(9000 * math.sin(2 * math.pi * 880 * i / 16000)))
        else:
            out += b"\x00\x00"
    return bytes(out)


class Call(threading.Thread):
    def __init__(self, out_path, hold_s, tone_delay, tone_len):
        super().__init__(daemon=True)
        self.out_path = out_path
        self.hold_s = hold_s
        self.tone_delay = tone_delay
        self.tone_len = tone_len
        self.arm_event = threading.Event()
        self.gate_open_at = None
        self.t_micon = None
        self.recv_bytes = 0
        self.errors = []

    def log(self, msg):
        print("%s [call] %s" % (wall(), msg), flush=True)

    def _readline(self, s):
        buf = b""
        while not buf.endswith(b"\n"):
            b = s.recv(1)
            if not b:
                break
            buf += b
        return buf.decode(errors="replace").strip()

    def send(self, cmd):
        try:
            self.ctrl.sendall((cmd + "\n").encode())
            self.log("ctrl -> " + cmd)
            return True
        except Exception as e:
            self.log("ctrl send failed %s: %s" % (cmd, e))
            return False

    def _drain(self):
        f = open(self.out_path, "wb")
        try:
            while True:
                data = self.audio.recv(65536)
                if not data:
                    break
                f.write(data)
                self.recv_bytes += len(data)
        except Exception:
            pass
        finally:
            f.close()

    def _ctrl_reader(self):
        try:
            buf = b""
            while True:
                data = self.ctrl.recv(4096)
                if not data:
                    break
                buf += data
                while b"\n" in buf:
                    line, buf = buf.split(b"\n", 1)
                    txt = line.decode(errors="replace").strip()
                    if txt:
                        self.log("ctrl <- " + txt)
                        if "GATE_OPEN" in txt and self.gate_open_at is None:
                            self.gate_open_at = time.monotonic()
        except Exception:
            pass

    def run(self):
        try:
            self.audio = socket.create_connection(("127.0.0.1", 18899), timeout=10)
            self.audio.sendall(("KEY " + KEY + "\n").encode())
            resp = self._readline(self.audio)
            if resp != "OK":
                raise RuntimeError("auth rejected: %r" % resp)
            self.log("audio auth OK")
            threading.Thread(target=self._drain, daemon=True).start()
            self.ctrl = socket.create_connection(("127.0.0.1", 18900), timeout=10)
            threading.Thread(target=self._ctrl_reader, daemon=True).start()
            # SETVOL 3 BEFORE any playback: duplex() raised volume to 7 on
            # connect; nothing non-zero is fed before this lands.
            self.send("SPEC_BASE")
            self.send("SETVOL 3")
            self.send("OUT_SPK")
            self.send("SPK_ON")
            self.log("waiting for arm event before MIC_ON")
            self.arm_event.wait(timeout=30)
            self.send("MIC_ON")
            self.t_micon = time.monotonic()
            self.log("MIC_ON sent; hold %.1fs, tone at +%.1fs for %.1fs"
                     % (self.hold_s, self.tone_delay, self.tone_len))
            tone = make_tone_feed(self.tone_len)
            t0 = time.monotonic()
            nxt = t0
            while time.monotonic() - t0 < self.hold_s:
                el = time.monotonic() - t0
                if self.tone_delay <= el < self.tone_delay + self.tone_len:
                    off = int((el - self.tone_delay) * 32000)
                    chunk = tone[off:off + CHUNK]
                    if len(chunk) < CHUNK:
                        chunk = chunk + ZERO[:CHUNK - len(chunk)]
                else:
                    chunk = ZERO
                try:
                    self.audio.sendall(chunk)
                except Exception as e:
                    self.log("audio send failed: %s" % e)
                    break
                nxt += 0.1
                dt = nxt - time.monotonic()
                if dt > 0:
                    time.sleep(dt)
                else:
                    nxt = time.monotonic()
        except Exception as e:
            self.log("call thread error: %r" % e)
            self.errors.append(repr(e))
        finally:
            try:
                self.send("MIC_OFF")
            except Exception:
                pass
            try:
                self.audio.close()
            except Exception:
                pass
            time.sleep(0.5)
            try:
                self.ctrl.close()
            except Exception:
                pass
            self.log("done; received %d bytes of forwarded capture" % self.recv_bytes)


async def main_async(args):
    from androidtvremote2 import AndroidTVRemote

    remote = AndroidTVRemote("Muse Campaign",
                             os.path.join(ARM5, "cert.pem"),
                             os.path.join(ARM5, "key.pem"), "127.0.0.1",
                             api_port=16466, pair_port=16467,
                             enable_ime=False, enable_voice=True)
    await remote.async_generate_cert_if_missing()
    print("%s [proto] connecting..." % wall(), flush=True)
    await remote.async_connect()
    proto = remote._remote_message_protocol
    print("%s [proto] connected voice_enabled=%s" % (wall(), remote.is_voice_enabled), flush=True)

    stream_task = None

    async def stream_loop(session_id):
        off = 0
        try:
            while True:
                if args.payload == "zero":
                    chunk = bytes(8192)
                else:
                    chunk = STREAM_BUF[off:off + 8192]
                    if len(chunk) < 8192:
                        chunk = chunk + STREAM_BUF[:8192 - len(chunk)]
                    off = (off + 8192) % len(STREAM_BUF)
                proto.send_voice_chunk(chunk, session_id)
                await asyncio.sleep(0.512)
        except asyncio.CancelledError:
            pass
        except Exception as e:
            print("%s [proto] stream loop ended: %r" % (wall(), e), flush=True)

    def on_voice_begin(session_id):
        print("%s [proto] EXTERNAL voice_begin session_id=%s" % (wall(), session_id), flush=True)
        try:
            accepted = proto.accept_external_voice_session(session_id)
            print("%s [proto] accepted session %s; streaming %s" % (wall(), accepted, args.payload), flush=True)
            nonlocal_assign(asyncio.get_event_loop().create_task(stream_loop(accepted)))
        except Exception as e:
            print("%s [proto] accept failed: %r" % (wall(), e), flush=True)

    def nonlocal_assign(task):
        nonlocal stream_task
        stream_task = task

    def on_voice_end(session_id):
        print("%s [proto] voice_end session_id=%s" % (wall(), session_id), flush=True)
        if stream_task is not None:
            stream_task.cancel()

    proto.on_external_voice_begin = on_voice_begin
    proto.on_external_voice_end = on_voice_end

    call = Call(args.out, args.hold, args.tone_delay, args.tone_len)
    call.start()
    await asyncio.sleep(2.0)

    remote.send_key_command("KEYCODE_DPAD_RIGHT")
    print("%s [proto] KEY_INJECT DPAD_RIGHT (arm)" % wall(), flush=True)
    call.arm_event.set()

    async def heartbeat():
        while True:
            await asyncio.sleep(10)
            remote.send_key_command("KEYCODE_DPAD_RIGHT")
            print("%s [proto] heartbeat KEY_INJECT" % wall(), flush=True)

    hb = asyncio.get_event_loop().create_task(heartbeat())
    t_start = time.monotonic()
    while call.is_alive() and time.monotonic() - t_start < args.hold + 25:
        await asyncio.sleep(0.5)
    hb.cancel()
    if stream_task is not None:
        stream_task.cancel()
    try:
        if proto._voice_session_id is not None:
            proto.end_voice(proto._voice_session_id)
    except Exception:
        pass
    await asyncio.sleep(1.0)
    remote.disconnect()
    print("%s [proto] disconnected" % wall(), flush=True)
    print("SUMMARY " + json.dumps({
        "payload": args.payload,
        "gate_open": call.gate_open_at is not None,
        "micon_to_gate_ms": None if (call.gate_open_at is None or call.t_micon is None)
            else round((call.gate_open_at - call.t_micon) * 1000),
        "recv_bytes": call.recv_bytes,
        "errors": call.errors,
    }), flush=True)
    return 0


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--payload", choices=["pattern", "zero"], required=True)
    ap.add_argument("--out", required=True)
    ap.add_argument("--hold", type=float, default=45.0)
    ap.add_argument("--tone-delay", type=float, default=12.0)
    ap.add_argument("--tone-len", type=float, default=15.0)
    args = ap.parse_args()
    return asyncio.run(main_async(args))


if __name__ == "__main__":
    sys.exit(main())
