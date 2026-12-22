#!/usr/bin/env python3
"""
Campaign 2 PHASE 2 — protocol arm driver (RE-5 / RE-1 / RE-1+SRC7).

Holds an Android TV Remote protocol connection (vendored androidtvremote2
0.3.3, patched to surface bridge-initiated remote_voice_begin) AND a
CallProto silent-client call (zero PCM only on the call audio socket) in
one process, so the ordering KEY_INJECT -> MIC_ON inside the 15 s lease
(RE-FINDINGS T5) is exact.

Modes:
  re5     control: connect (VOICE declared), NO key inject, fresh MIC_ON
          (SPEC_BASE, source 6), 30 s window. Expect: closed.
  re1     KEY_INJECT (DPAD_RIGHT) -> MIC_ON <=1 s later; answer any
          bridge-initiated voice session and stream the 440 Hz burst
          pattern (inaudible: it exists only inside the submix pipe);
          KEY_INJECT heartbeat every 10 s; hold --hold seconds.
  re1src7 like re1 (35 s source-6 phase), then under the SAME live lease
          (heartbeat continues): MIC_OFF -> SPEC_VC -> MIC_ON, 25 s
          source-7 control window. Expect: no gate, no new voice session.

All events are timestamped (AEST wall + monotonic). A final line
"SUMMARY {json}" carries the measured quantities.
"""
import argparse, asyncio, json, math, os, re, socket, struct, sys, threading, time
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
CHUNK = 3200  # 100 ms of 16 kHz mono s16le (call audio socket)
ZERO = b"\x00" * CHUNK
RATE = 8000   # protocol voice payload: 8 kHz s16 mono


def wall():
    now = datetime.now(AEST) if AEST is not None else datetime.now()
    return now.strftime("%H:%M:%S.") + ("%03d" % (now.microsecond // 1000))


def make_pattern():
    """3 bursts of 440 Hz, 300 ms on / 300 ms off, amplitude 12000 (arm5)."""
    out = bytearray()
    for _ in range(3):
        for i in range(int(RATE * 0.3)):
            out += struct.pack("<h", int(12000 * math.sin(2 * math.pi * 440 * i / RATE)))
        out += bytes(int(RATE * 0.3) * 2)
    return bytes(out)


PATTERN = make_pattern()
STREAM_BUF = PATTERN + bytes(len(PATTERN))  # pattern, then equal silence, looped
if os.environ.get("P3_SILENT_PAYLOAD"):
    STREAM_BUF = bytes(len(STREAM_BUF))     # phase 3 room-sound arm: zero payload
NO_STREAM = bool(os.environ.get("P3_NO_STREAM"))  # phase 3: accept session, send nothing


class Shared:
    def __init__(self):
        self.lock = threading.Lock()
        self.arm_event = threading.Event()
        self.stop_event = threading.Event()
        self.t_key = None            # monotonic of first KEY_INJECT
        self.t_micon = None          # monotonic of MIC_ON send
        self.t_voice_begin = None    # monotonic of bridge voice_begin arrival
        self.t_gate_open = None      # monotonic of first GATE_OPEN/state-open
        self.t_gate_closed = None    # monotonic of first gate closed after open
        self.voice_session_id = None
        self.voice_end_at = None
        self.gate_events = []        # (mono, kind, line)
        self.peaks = []              # (mono, peak) parsed from STATE? (app logs peaks to logcat only)
        self.errors = []


class CallProto(threading.Thread):
    """Silent client: zero PCM only; drives SPEC/MIC_ON/MIC_OFF."""

    def __init__(self, sh, spec_cmds, window_s, phase2_spec_cmds=None, window2_s=0.0):
        super().__init__(daemon=True)
        self.sh = sh
        self.spec_cmds = spec_cmds            # sent before first MIC_ON
        self.window_s = window_s
        self.phase2_spec_cmds = phase2_spec_cmds  # if set: MIC_OFF, these, MIC_ON again
        self.window2_s = window2_s
        self.audio = None
        self.ctrl = None
        self.alive = True
        self.phase = 1
        self.phase_results = {}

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

    def _audio_drain(self):
        """Drain TV->phone forwarded audio; count bytes + last-arrival time.
        (Phase 3 fix: without a drain, the socket buffer filled at ~82 s
        and stalled CallProto's forward/recorder thread.)"""
        self.drain_bytes = 0
        self.drain_last = None
        try:
            while self.alive:
                data = self.audio.recv(65536)
                if not data:
                    break
                self.drain_bytes += len(data)
                self.drain_last = time.monotonic()
        except Exception:
            pass

    def _ctrl_reader(self):
        try:
            buf = b""
            while self.alive:
                data = self.ctrl.recv(4096)
                if not data:
                    break
                buf += data
                while b"\n" in buf:
                    line, buf = buf.split(b"\n", 1)
                    txt = line.decode(errors="replace").strip()
                    if not txt:
                        continue
                    self.log("ctrl <- " + txt)
                    now = time.monotonic()
                    with self.sh.lock:
                        if "GATE_OPEN" in txt and "latency" in txt:
                            if self.sh.t_gate_open is None:
                                self.sh.t_gate_open = now
                            self.sh.gate_events.append((now, "open", txt))
                        elif txt.startswith("STATE"):
                            if re.search(r"gate[=_ ]open|gate=open", txt, re.I):
                                if self.sh.t_gate_open is None:
                                    self.sh.t_gate_open = now
                                self.sh.gate_events.append((now, "open", txt))
                            elif re.search(r"gate[=_ ]closed|gate=closed", txt, re.I):
                                if self.sh.t_gate_open is not None and self.sh.t_gate_closed is None:
                                    self.sh.t_gate_closed = now
                                self.sh.gate_events.append((now, "closed", txt))
        except Exception:
            pass

    def _feed(self, seconds):
        deadline = time.monotonic() + seconds
        nxt = time.monotonic()
        while self.alive and not self.sh.stop_event.is_set() and time.monotonic() < deadline:
            try:
                self.audio.sendall(ZERO)
            except Exception as e:
                self.log("audio send failed: %s" % e)
                self.alive = False
                break
            nxt += 0.1
            dt = nxt - time.monotonic()
            if dt > 0:
                time.sleep(dt)
            else:
                nxt = time.monotonic()

    def run(self):
        try:
            self.audio = socket.create_connection(("127.0.0.1", 18899), timeout=10)
            self.audio.sendall(("KEY " + KEY + "\n").encode())
            resp = self._readline(self.audio)
            if resp != "OK":
                raise RuntimeError("auth rejected: %r" % resp)
            self.log("audio auth OK")
            threading.Thread(target=self._audio_drain, daemon=True).start()
            self.ctrl = socket.create_connection(("127.0.0.1", 18900), timeout=10)
            threading.Thread(target=self._ctrl_reader, daemon=True).start()
            for c in self.spec_cmds:
                self.send(c)
            self.log("waiting for arm event before MIC_ON")
            self.sh.arm_event.wait(timeout=30)
            self.send("MIC_ON")
            with self.sh.lock:
                if self.sh.t_micon is None:
                    self.sh.t_micon = time.monotonic()
            self.log("MIC_ON sent; window %.1fs" % self.window_s)
            self._feed(self.window_s)
            if self.phase2_spec_cmds:
                p1_open = self.sh.t_gate_open is not None
                self.phase_results["phase1_gate_open"] = p1_open
                with self.sh.lock:
                    self.sh.t_gate_open = None
                    self.sh.t_gate_closed = None
                    self.sh.gate_events = []
                self.phase = 2
                self.send("MIC_OFF")
                time.sleep(1.0)
                for c in self.phase2_spec_cmds:
                    self.send(c)
                self.send("MIC_ON")
                self.log("phase2 MIC_ON sent; window %.1fs" % self.window2_s)
                self._feed(self.window2_s)
                self.phase_results["phase2_gate_open"] = self.sh.t_gate_open is not None
        except Exception as e:
            self.log("call thread error: %r" % e)
            with self.sh.lock:
                self.sh.errors.append("call: %r" % e)
        finally:
            try:
                self.send("MIC_OFF")
            except Exception:
                pass
            try:
                if self.audio:
                    self.audio.close()
            except Exception:
                pass
            time.sleep(0.5)
            try:
                if self.ctrl:
                    self.ctrl.close()
            except Exception:
                pass
            self.alive = False
            self.log("audio drain: %d bytes received from TV" % getattr(self, "drain_bytes", 0))
            self.log("sockets closed (phone_end)")


async def main_async(args):
    from androidtvremote2 import AndroidTVRemote

    sh = Shared()
    remote = AndroidTVRemote("Muse Campaign",
                             os.path.join(ARM5, "cert.pem"),
                             os.path.join(ARM5, "key.pem"), "127.0.0.1",
                             api_port=16466, pair_port=16467,
                             enable_ime=False, enable_voice=True)
    await remote.async_generate_cert_if_missing()
    print("%s [proto] connecting..." % wall(), flush=True)
    await remote.async_connect()
    proto = remote._remote_message_protocol
    print("%s [proto] connected is_on=%s voice_enabled=%s device=%s"
          % (wall(), remote.is_on, remote.is_voice_enabled, remote.device_info), flush=True)

    stream_task = None

    async def stream_loop(session_id):
        off = 0
        try:
            while True:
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
        with sh.lock:
            if sh.t_voice_begin is None:
                sh.t_voice_begin = time.monotonic()
            sh.voice_session_id = session_id
        print("%s [proto] EXTERNAL voice_begin session_id=%s (bridge-initiated)"
              % (wall(), session_id), flush=True)
        try:
            accepted = proto.accept_external_voice_session(session_id)
            print("%s [proto] accepted external session %s; streaming pattern"
                  % (wall(), accepted), flush=True)
            if NO_STREAM:
                print("%s [proto] P3_NO_STREAM: session accepted, sending NO payload" % wall(), flush=True)
            else:
                nonlocal_stream = asyncio.get_event_loop().create_task(stream_loop(accepted))
                nonlocal_assign(nonlocal_stream)
        except Exception as e:
            print("%s [proto] accept failed: %r" % (wall(), e), flush=True)
            with sh.lock:
                sh.errors.append("accept: %r" % e)

    def nonlocal_assign(task):
        nonlocal stream_task
        stream_task = task

    def on_voice_end(session_id):
        with sh.lock:
            sh.voice_end_at = time.monotonic()
            if sh.voice_session_id == session_id:
                sh.voice_session_id = None
        print("%s [proto] voice_end session_id=%s (device closed session)"
              % (wall(), session_id), flush=True)
        if stream_task is not None:
            stream_task.cancel()

    proto.on_external_voice_begin = on_voice_begin
    proto.on_external_voice_end = on_voice_end

    # --- start the CallProto call thread ---
    if args.mode == "re5":
        cmds = ["SPEC_BASE"]
        if args.setvol is not None:
            cmds.append("SETVOL %d" % args.setvol)
        call = CallProto(sh, cmds, window_s=args.window)
    elif args.mode == "re1":
        call = CallProto(sh, ["SPEC_BASE"], window_s=args.hold)
    elif args.mode == "re1src7":
        call = CallProto(sh, ["SPEC_BASE"], window_s=35.0,
                         phase2_spec_cmds=["SPEC_VC"], window2_s=25.0)
    else:
        raise ValueError(args.mode)
    call.start()
    await asyncio.sleep(2.0)  # let the call connect + auth + SPEC land

    heartbeat_task = None

    async def heartbeat():
        while True:
            await asyncio.sleep(args.heartbeat)
            remote.send_key_command("KEYCODE_DPAD_RIGHT")
            print("%s [proto] heartbeat KEY_INJECT DPAD_RIGHT" % wall(), flush=True)

    if args.mode == "re5":
        # No key inject at all. Release the call to MIC_ON now.
        print("%s [proto] RE-5: no key inject; releasing MIC_ON" % wall(), flush=True)
        sh.arm_event.set()
        total = args.window + 10
    else:
        remote.send_key_command("KEYCODE_DPAD_RIGHT")
        with sh.lock:
            sh.t_key = time.monotonic()
        print("%s [proto] KEY_INJECT DPAD_RIGHT sent (arming the 15 s lease)" % wall(), flush=True)
        sh.arm_event.set()
        heartbeat_task = asyncio.get_event_loop().create_task(heartbeat())
        total = (args.hold if args.mode == "re1" else 35.0 + 1.0 + 25.0) + 12

    # wait for the call thread to finish (it owns the windows)
    t_start = time.monotonic()
    while call.is_alive() and time.monotonic() - t_start < total:
        await asyncio.sleep(0.5)
    sh.stop_event.set()
    if heartbeat_task is not None:
        heartbeat_task.cancel()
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

    with sh.lock:
        t_key, t_micon = sh.t_key, sh.t_micon
        t_vb, t_go, t_gc = sh.t_voice_begin, sh.t_gate_open, sh.t_gate_closed
        summary = {
            "mode": args.mode,
            "key_to_micon_s": None if (t_key is None or t_micon is None) else round(t_micon - t_key, 3),
            "micon_to_voice_begin_s": None if (t_vb is None or t_micon is None) else round(t_vb - t_micon, 3),
            "micon_to_gate_open_s": None if (t_go is None or t_micon is None) else round(t_go - t_micon, 3),
            "gate_open_seen": t_go is not None,
            "gate_closed_after_open_s": None if (t_gc is None or t_go is None) else round(t_gc - t_go, 3),
            "voice_begin_seen": t_vb is not None,
            "voice_end_seen": sh.voice_end_at is not None,
            "phase_results": call.phase_results,
            "errors": sh.errors,
        }
    print("SUMMARY " + json.dumps(summary), flush=True)
    return 0


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--mode", choices=["re5", "re1", "re1src7"], required=True)
    ap.add_argument("--window", type=float, default=30.0, help="re5 window")
    ap.add_argument("--hold", type=float, default=150.0, help="re1 window")
    ap.add_argument("--heartbeat", type=float, default=10.0)
    ap.add_argument("--setvol", type=int, default=None, help="re5: SETVOL n before MIC_ON")
    args = ap.parse_args()
    return asyncio.run(main_async(args))


if __name__ == "__main__":
    sys.exit(main())
