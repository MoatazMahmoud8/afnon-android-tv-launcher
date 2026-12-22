#!/usr/bin/env python3
"""
COMBO SWEEP — Mo's instruction 23 Dec 07:27: test ALL remote button
combinations FROM OUR SIDE (injection only, no physical presses).

Routes:
  P = Android TV Remote protocol KEY_INJECT (vendored androidtvremote2,
      patched; START_LONG/END_LONG give true holds and chords)
  A = adb shell input keyevent (framework long-press for holds;
      chords are near-simultaneous sequential dispatch — noted per cell)

Per cell, measured: ActiveAudioDeviceManager focus lines (device identity),
AudioBridgeX policy registration, BleRemoteDevice/VoiceOverBle lines,
Katniss "No active audio device available" probes, protocol voice_begin
events (session requested on WHICH device is inferred: a voice_begin can
only arrive at our client if the bridge called startAudioSession on the
PROTOCOL device), CallProto GATE_OPEN / STATE peaks, RemoteService dump
counters (BLE Mic Open / Frames received / Streams), volume before/after.

Combo cells NEVER stream protocol payload (RE-10 shape): if the gate opens
in a combo cell, something other than our payload fed the bridge.
Control cells (P00/P17) DO stream the pattern (RE-1 shape) and must open.

Volume discipline: baseline 6; volume keys are single SHORT taps inside
chords (never held — no auto-repeat); ramp cells oscillate 6<->7 only;
volume verified after every cell and restored to 6.
No test lock (morning; family may be present).
"""
import asyncio, json, math, os, re, socket, struct, subprocess, sys, threading, time
from datetime import datetime

try:
    from zoneinfo import ZoneInfo
    AEST = ZoneInfo("Australia/Brisbane")
except Exception:
    AEST = None

HERE = os.path.dirname(os.path.abspath(__file__))
ARM5 = os.path.join(HERE, "arm5")
sys.path.insert(0, os.path.join(ARM5, "pylib"))
ADB = os.path.expanduser("~/workspace/tools/platform-tools/adb")
S = "127.0.0.1:5556"
KEY = "788043"
CHUNK = b"\x00" * 3200
OUT = os.path.join(HERE, "combo-sweep")
os.makedirs(OUT, exist_ok=True)
LOGPATH = os.path.join(OUT, "driver.log")
LOGF = open(LOGPATH, "w")
RESULTS = []


def wall():
    now = datetime.now(AEST) if AEST is not None else datetime.now()
    return now.strftime("%H:%M:%S.") + ("%03d" % (now.microsecond // 1000))


def log(msg):
    line = "%s %s" % (wall(), msg)
    print(line, flush=True)
    LOGF.write(line + "\n")
    LOGF.flush()


def adb(*args, timeout=40):
    r = subprocess.run([ADB, "-s", S] + list(args), capture_output=True,
                       text=True, timeout=timeout)
    return r.stdout, r.stderr, r.returncode


def tv_time():
    out, _, _ = adb("shell", "date", "+%m-%d %H:%M:%S")
    return out.strip()


def get_volume():
    out, _, _ = adb("shell", "dumpsys", "audio")
    m = re.search(r"- STREAM_MUSIC:.*?streamVolume:(\d+)", out, re.S)
    return int(m.group(1)) if m else None


def restore_volume(target=6):
    v = get_volume()
    for _ in range(14):
        if v is None or v == target:
            return v
        adb("shell", "input", "keyevent", "25" if v > target else "24")
        time.sleep(0.4)
        v = get_volume()
    return v


def ensure_vol_le6():
    """Guard for volume-touching cells: CallProto raises its in-call level
    to 7 on connect; a VolUp tap must never land while volume is already 7.
    Step down (re-reading after each step) until <= 6 before injecting."""
    v = get_volume()
    for _ in range(4):
        if v is None or v <= 6:
            return v
        adb("shell", "input", "keyevent", "25")
        time.sleep(0.4)
        v = get_volume()
    return v


def remotesvc():
    out, _, _ = adb("shell", "dumpsys", "activity", "service",
                    "com.google.android.tv.remote.service/.RemoteService")
    d = {}
    m = re.search(r"(TCL_RC902V\S* \([0-9A-F:]+\)[^\n]*)", out)
    d["ble_line"] = m.group(1).strip() if m else None
    m = re.search(r"Mic Open: (\d+)/(\d+):(\d+)", out)
    d["mic_open"] = [int(x) for x in m.groups()] if m else None
    m = re.search(r"Frames received: (\d+)/(\d+)", out)
    d["frames"] = [int(x) for x in m.groups()] if m else None
    m = re.search(r"Audio Provider Service: Streams (\d+)/(\d+)", out)
    d["streams"] = [int(x) for x in m.groups()] if m else None
    return d


# ---------------------------------------------------------------- CallProto
class CallClient:
    """Persistent silent call: zero PCM feed; MIC_ON/MIC_OFF per cell."""

    def __init__(self):
        self.lock = threading.Lock()
        self.ctrl_lines = []          # (mono, text)
        self.alive = True
        self.audio = None
        self.ctrl = None

    def _readline(self, s):
        buf = b""
        while not buf.endswith(b"\n"):
            b = s.recv(1)
            if not b:
                break
            buf += b
        return buf.decode(errors="replace").strip()

    def connect(self):
        self.audio = socket.create_connection(("127.0.0.1", 18899), timeout=10)
        self.audio.sendall(("KEY " + KEY + "\n").encode())
        resp = self._readline(self.audio)
        if resp != "OK":
            raise RuntimeError("audio auth rejected: %r" % resp)
        self.ctrl = socket.create_connection(("127.0.0.1", 18900), timeout=10)
        threading.Thread(target=self._drain, daemon=True).start()
        threading.Thread(target=self._ctrl_reader, daemon=True).start()
        threading.Thread(target=self._feeder, daemon=True).start()
        self.send("SPEC_BASE")
        log("[call] connected, SPEC_BASE sent")

    def _drain(self):
        try:
            while self.alive:
                data = self.audio.recv(65536)
                if not data:
                    break
        except Exception:
            pass

    def _feeder(self):
        nxt = time.monotonic()
        while self.alive:
            try:
                self.audio.sendall(CHUNK)
            except Exception:
                self.alive = False
                break
            nxt += 0.1
            dt = nxt - time.monotonic()
            if dt > 0:
                time.sleep(dt)
            else:
                nxt = time.monotonic()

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
                    if txt:
                        with self.lock:
                            self.ctrl_lines.append((time.monotonic(), txt))
        except Exception:
            pass

    def send(self, cmd):
        try:
            self.ctrl.sendall((cmd + "\n").encode())
            log("[call] ctrl -> " + cmd)
            return True
        except Exception as e:
            log("[call] ctrl send failed %s: %s" % (cmd, e))
            return False

    def mic_on(self):
        self.send("MIC_ON")

    def mic_off(self):
        self.send("MIC_OFF")

    def lines_since(self, mono):
        with self.lock:
            return [t for (m, t) in self.ctrl_lines if m >= mono]

    def close(self):
        try:
            self.mic_off()
        except Exception:
            pass
        time.sleep(0.6)
        self.alive = False
        for s in (self.audio, self.ctrl):
            try:
                if s:
                    s.close()
            except Exception:
                pass
        log("[call] closed (phone_end)")


CALL = CallClient()

# ---------------------------------------------------------------- logcat
LOGCAT_PROC = None
LOGCAT_PATH = os.path.join(OUT, "logcat.txt")
LOGCAT_TAGS = [
    "AtvRemote.AudioBridgeX:V", "AtvRemote.ActiveAudioDeviceManager:V",
    "AtvRemote.BleRemoteDevice:V", "AtvRemote.VoiceOverBle:V",
    "AtvRemote.AudioProviderService:V", "AtvRemote.RemoteService:V",
    "CallProto:V", "AudioService:V", "ActivityManager:V",
    "InputDispatcher:V", "*:S",
]


def logcat_start():
    global LOGCAT_PROC
    adb("logcat", "-c")
    f = open(LOGCAT_PATH, "w")
    LOGCAT_PROC = subprocess.Popen(
        [ADB, "-s", S, "logcat", "-v", "threadtime", "-s"] + LOGCAT_TAGS,
        stdout=f, stderr=subprocess.STDOUT)
    log("[logcat] capture started -> " + LOGCAT_PATH)


def logcat_stop():
    global LOGCAT_PROC
    if LOGCAT_PROC:
        LOGCAT_PROC.terminate()
        try:
            LOGCAT_PROC.wait(timeout=5)
        except Exception:
            LOGCAT_PROC.kill()
        LOGCAT_PROC = None
    log("[logcat] capture stopped")


def logcat_slice(tv_start, tv_end):
    """Return logcat lines whose MM-DD HH:MM:SS falls in [start-2s, end+2s]."""
    def parse(ts):
        m = re.match(r"(\d\d)-(\d\d) (\d\d):(\d\d):(\d\d)", ts)
        if not m:
            return None
        mo, dd, hh, mm, ss = (int(x) for x in m.groups())
        return (mo, dd, hh, mm, ss)

    lo = parse(tv_start)
    hi = parse(tv_end)
    if lo is None or hi is None or not os.path.exists(LOGCAT_PATH):
        return []
    lo_s = lo[2] * 3600 + lo[3] * 60 + lo[4] - 2
    hi_s = hi[2] * 3600 + hi[3] * 60 + hi[4] + 2
    out = []
    with open(LOGCAT_PATH, errors="replace") as f:
        for line in f:
            p = parse(line[:20])
            if p is None or (p[0], p[1]) != (lo[0], lo[1]):
                continue
            s = p[2] * 3600 + p[3] * 60 + p[4]
            if lo_s <= s <= hi_s:
                out.append(line.rstrip())
    return out


# ---------------------------------------------------------------- cell frame
def begin_cell(cid, route, keys, timing):
    rec = {"id": cid, "route": route, "keys": keys, "timing": timing,
           "tv_start": tv_time(), "vol_before": get_volume(),
           "dump_before": remotesvc(), "mono_start": time.monotonic(),
           "notes": []}
    log("=== CELL %s [%s] %s | %s | vol=%s dump=%s" %
        (cid, route, keys, timing, rec["vol_before"], rec["dump_before"]))
    return rec


def end_cell(rec, extra=None):
    time.sleep(1.2)
    rec["tv_end"] = tv_time()
    rec["vol_after_raw"] = get_volume()
    if rec["vol_after_raw"] != 6:
        rec["notes"].append("volume restored from %s" % rec["vol_after_raw"])
        restore_volume(6)
    rec["vol_final"] = get_volume()
    rec["dump_after"] = remotesvc()
    lines = CALL.lines_since(rec["mono_start"])
    rec["ctrl_lines"] = lines
    rec["gate_open"] = any("GATE_OPEN" in t for t in lines)
    peaks = [int(m.group(1)) for t in lines
             for m in [re.search(r"peak=(\d+)", t)] if m]
    rec["max_peak"] = max(peaks) if peaks else None
    sl = logcat_slice(rec["tv_start"], rec["tv_end"])
    rec["logcat"] = sl
    rec["focus"] = [l for l in sl if "Changing focus" in l]
    rec["focus_ids"] = [re.search(r"device: (.+)$", l).group(1).strip()
                        for l in rec["focus"] if re.search(r"device: (.+)$", l)]
    rec["bridge_registered"] = any("Ad hoc audio policy is being registered" in l for l in sl)
    rec["bridge_unregistered"] = any("AudioPolicy is being unregistered" in l for l in sl)
    rec["ble_lines"] = [l for l in sl if ("BleRemoteDevice" in l or "VoiceOverBle" in l)]
    rec["ble_session_lines"] = [l for l in rec["ble_lines"]
                                if ("HTT session" in l or "MicSession" in l
                                    or "ASSISTANT_PRESSED" in l or "DPAD_OK_PRESSED" in l
                                    or "mic open" in l.lower() or "AUDIO_START" in l
                                    or "audio session" in l.lower())]
    rec["katniss_probe"] = [l for l in sl if "No active audio device available" in l]
    db, da = rec["dump_before"], rec["dump_after"]
    rec["mic_open_delta"] = None
    if db.get("mic_open") and da.get("mic_open"):
        rec["mic_open_delta"] = [da["mic_open"][i] - db["mic_open"][i] for i in range(3)]
    rec["frames_delta"] = None
    if db.get("frames") and da.get("frames"):
        rec["frames_delta"] = [da["frames"][i] - db["frames"][i] for i in range(2)]
    if extra:
        rec.update(extra)
    RESULTS.append(rec)
    log("--- CELL %s done: gate=%s peak=%s reg=%s focus=%s ble_sess=%d "
        "mic_open_delta=%s frames_delta=%s vol=%s->%s" %
        (rec["id"], rec["gate_open"], rec["max_peak"], rec["bridge_registered"],
         rec["focus_ids"], len(rec["ble_session_lines"]), rec["mic_open_delta"],
         rec["frames_delta"], rec["vol_before"], rec["vol_final"]))
    return rec


# ---------------------------------------------------------------- protocol
RATE = 8000


def make_pattern():
    out = bytearray()
    for _ in range(3):
        for i in range(int(RATE * 0.3)):
            out += struct.pack("<h", int(12000 * math.sin(2 * math.pi * 440 * i / RATE)))
        out += bytes(int(RATE * 0.3) * 2)
    return bytes(out)


PATTERN = make_pattern()
STREAM_BUF = PATTERN + bytes(len(PATTERN))


class ProtoEvents:
    def __init__(self):
        self.voice_begins = []   # (mono, session_id)
        self.voice_ends = []     # (mono, session_id)
        self.disconnect_at = None


async def proto_connect(ev, stream_payload=False):
    from androidtvremote2 import AndroidTVRemote
    remote = AndroidTVRemote("Muse ComboSweep",
                             os.path.join(ARM5, "cert.pem"),
                             os.path.join(ARM5, "key.pem"), "127.0.0.1",
                             api_port=26466, pair_port=26467,
                             enable_ime=False, enable_voice=True)
    await remote.async_generate_cert_if_missing()
    await remote.async_connect()
    proto = remote._remote_message_protocol
    state = {"task": None}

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
            log("[proto] stream loop ended: %r" % e)

    def on_voice_begin(session_id):
        ev.voice_begins.append((time.monotonic(), session_id))
        log("[proto] EXTERNAL voice_begin session_id=%s" % session_id)
        try:
            accepted = proto.accept_external_voice_session(session_id)
            if stream_payload:
                state["task"] = asyncio.get_event_loop().create_task(stream_loop(accepted))
                log("[proto] accepted + streaming pattern (control)")
            else:
                log("[proto] accepted, NO payload (combo shape)")
        except Exception as e:
            log("[proto] accept failed: %r" % e)

    def on_voice_end(session_id):
        ev.voice_ends.append((time.monotonic(), session_id))
        log("[proto] voice_end session_id=%s" % session_id)
        if state["task"] is not None:
            state["task"].cancel()
            state["task"] = None

    proto.on_external_voice_begin = on_voice_begin
    proto.on_external_voice_end = on_voice_end
    log("[proto] connected voice_enabled=%s" % remote.is_voice_enabled)
    return remote, proto


async def proto_disconnect(remote, proto):
    try:
        if proto._voice_session_id is not None:
            proto.end_voice(proto._voice_session_id)
    except Exception:
        pass
    await asyncio.sleep(0.6)
    try:
        remote.disconnect()
    except Exception:
        pass
    log("[proto] disconnected")


def key(remote, name, direction="SHORT"):
    remote.send_key_command(name, direction)
    log("[proto] KEY_INJECT %s %s" % (name, direction))


async def p_cell(cid, keys, timing, body, stream_payload=False):
    rec = begin_cell(cid, "protocol", keys, timing)
    ev = ProtoEvents()
    remote, proto = await proto_connect(ev, stream_payload=stream_payload)
    try:
        await body(remote, proto, ev)
    except Exception as e:
        rec["notes"].append("body error: %r" % e)
        log("[cell] body error: %r" % e)
    CALL.mic_off()
    await proto_disconnect(remote, proto)
    extra = {"voice_begins": [(round(m - rec["mono_start"], 2), s) for m, s in ev.voice_begins],
             "voice_ends": [(round(m - rec["mono_start"], 2), s) for m, s in ev.voice_ends]}
    return end_cell(rec, extra)


async def std_body(remote, proto, ev, inject, observe_s=18.0, micon_delay=0.7):
    res = inject(remote)
    if asyncio.iscoroutine(res):
        await res
    await asyncio.sleep(micon_delay)
    CALL.mic_on()
    await asyncio.sleep(observe_s)


# --- protocol cell bodies -------------------------------------------------
async def b_control(remote, proto, ev):
    key(remote, "KEYCODE_DPAD_RIGHT")
    await asyncio.sleep(0.7)
    CALL.mic_on()
    await asyncio.sleep(20.0)


async def b_single_mic(remote, proto, ev):
    await std_body(remote, proto, ev, lambda r: key(r, "KEYCODE_VOICE_ASSIST"))


async def b_single_assist(remote, proto, ev):
    await std_body(remote, proto, ev, lambda r: key(r, "KEYCODE_ASSIST"))


def hold_body(hold_s, observe_after):
    async def body(remote, proto, ev):
        key(remote, "KEYCODE_VOICE_ASSIST", "START_LONG")
        await asyncio.sleep(1.0)
        CALL.mic_on()
        await asyncio.sleep(max(0.0, hold_s - 1.0))
        key(remote, "KEYCODE_VOICE_ASSIST", "END_LONG")
        await asyncio.sleep(observe_after)
    return body


async def b_double_mic(remote, proto, ev):
    async def inj(r):
        key(r, "KEYCODE_VOICE_ASSIST")
        await asyncio.sleep(0.3)
        key(r, "KEYCODE_VOICE_ASSIST")
    await std_body(remote, proto, ev, inj)


def chord_body(second, second_is_volume=False):
    async def body(remote, proto, ev):
        if second_is_volume:
            ensure_vol_le6()
        key(remote, "KEYCODE_VOICE_ASSIST", "START_LONG")
        if second_is_volume:
            await asyncio.sleep(0.25)
            key(remote, second)  # SHORT tap while mic held (no vol auto-repeat)
            await asyncio.sleep(0.55)
        else:
            key(remote, second, "START_LONG")
            await asyncio.sleep(0.8)
            key(remote, second, "END_LONG")
        key(remote, "KEYCODE_VOICE_ASSIST", "END_LONG")
        await asyncio.sleep(0.7)
        CALL.mic_on()
        await asyncio.sleep(18.0)
    return body


def pair_body(k1, k2, vol_pair=False):
    async def body(remote, proto, ev):
        if vol_pair:
            ensure_vol_le6()
        if vol_pair:
            key(remote, k1)
            await asyncio.sleep(0.25)
            key(remote, k2)
            await asyncio.sleep(0.45)
        else:
            key(remote, k1, "START_LONG")
            key(remote, k2, "START_LONG")
            await asyncio.sleep(0.8)
            key(remote, k2, "END_LONG")
            key(remote, k1, "END_LONG")
            await asyncio.sleep(0.7)
        CALL.mic_on()
        await asyncio.sleep(18.0)
    return body


async def b_rapid_mic(remote, proto, ev):
    async def inj(r):
        for _ in range(10):
            key(r, "KEYCODE_VOICE_ASSIST")
            await asyncio.sleep(0.15)
    await std_body(remote, proto, ev, inj)


async def b_ramp(remote, proto, ev):
    ensure_vol_le6()

    async def inj(r):
        for _ in range(3):
            key(r, "KEYCODE_VOLUME_UP")
            await asyncio.sleep(0.4)
            key(r, "KEYCODE_VOLUME_DOWN")
            await asyncio.sleep(0.4)
    await std_body(remote, proto, ev, inj)


async def proto_phase():
    await p_cell("P00-CONTROL", "DPAD_RIGHT (RE-1 arm) + pattern payload",
                 "connect(VOICE) -> KEY_INJECT -> MIC_ON, stream pattern 20 s",
                 b_control, stream_payload=True)
    await p_cell("P01", "VOICE_ASSIST single", "SHORT press, MIC_ON +0.7 s, observe 18 s",
                 b_single_mic)
    await p_cell("P02", "ASSIST single", "SHORT press, MIC_ON +0.7 s, observe 18 s",
                 b_single_assist)
    await p_cell("P03", "VOICE_ASSIST hold 5 s", "START_LONG, MIC_ON +1 s, END_LONG +5 s, observe +15 s",
                 hold_body(5.0, 15.0))
    await p_cell("P04", "VOICE_ASSIST hold 10 s", "START_LONG, MIC_ON +1 s, END_LONG +10 s, observe +15 s",
                 hold_body(10.0, 15.0))
    await p_cell("P05", "VOICE_ASSIST hold 35 s", "START_LONG, MIC_ON +1 s, END_LONG +35 s, observe +13 s",
                 hold_body(35.0, 13.0))
    await p_cell("P06", "VOICE_ASSIST double-press", "SHORT, +300 ms, SHORT; MIC_ON, observe 18 s",
                 b_double_mic)
    await p_cell("P07", "VOICE_ASSIST+DPAD_CENTER", "chord START_LONG both 0.8 s, END_LONG both",
                 chord_body("KEYCODE_DPAD_CENTER"))
    await p_cell("P08", "VOICE_ASSIST+BACK", "chord START_LONG both 0.8 s, END_LONG both",
                 chord_body("KEYCODE_BACK"))
    await p_cell("P09", "VOICE_ASSIST+HOME", "chord START_LONG both 0.8 s, END_LONG both",
                 chord_body("KEYCODE_HOME"))
    await p_cell("P10", "VOICE_ASSIST+VOLUME_UP", "mic START_LONG + VolUp SHORT tap + mic END_LONG",
                 chord_body("KEYCODE_VOLUME_UP", second_is_volume=True))
    await p_cell("P11", "VOICE_ASSIST+VOLUME_DOWN", "mic START_LONG + VolDown SHORT tap + mic END_LONG",
                 chord_body("KEYCODE_VOLUME_DOWN", second_is_volume=True))
    await p_cell("P12", "VOLUME_UP+VOLUME_DOWN", "VolUp SHORT, +250 ms VolDown SHORT (no hold: no auto-repeat)",
                 pair_body("KEYCODE_VOLUME_UP", "KEYCODE_VOLUME_DOWN", vol_pair=True))
    await p_cell("P13", "DPAD_CENTER+BACK", "chord START_LONG both 0.8 s, END_LONG both",
                 pair_body("KEYCODE_DPAD_CENTER", "KEYCODE_BACK"))
    await p_cell("P14", "HOME+BACK", "chord START_LONG both 0.8 s, END_LONG both",
                 pair_body("KEYCODE_HOME", "KEYCODE_BACK"))
    await p_cell("P15", "VOICE_ASSIST rapid x10", "10x SHORT @150 ms; MIC_ON, observe 18 s",
                 b_rapid_mic)
    await p_cell("P16", "volume-ramp (KEY_INJECT)", "VolUp/VolDown SHORT x3 @400 ms (6<->7); MIC_ON, observe 18 s",
                 b_ramp)


async def closing_control():
    await p_cell("P17-CONTROL", "DPAD_RIGHT (RE-1 arm) + pattern payload",
                 "closing control, stream pattern 15 s",
                 b_control, stream_payload=True)


# ---------------------------------------------------------------- adb route
def a_key(*codes, longpress=False):
    args = ["shell", "input", "keyevent"]
    if longpress:
        args.append("--longpress")
    args += [str(c) for c in codes]
    out, err, rc = adb(*args)
    log("[adb] input keyevent %s -> rc=%d %s" %
        (" ".join(str(c) for c in codes) + (" --longpress" if longpress else ""),
         rc, (err or "").strip()[:120]))


def a_cell(cid, keys, timing, body, observe_s=18.0, micon_delay=0.7):
    rec = begin_cell(cid, "adb", keys, timing)
    try:
        body()
    except Exception as e:
        rec["notes"].append("body error: %r" % e)
        log("[cell] body error: %r" % e)
    time.sleep(micon_delay)
    CALL.mic_on()
    time.sleep(observe_s)
    CALL.mic_off()
    return end_cell(rec)


def adb_phase():
    def ramp():
        ensure_vol_le6()
        for _ in range(3):
            a_key(24)
            time.sleep(0.4)
            a_key(25)
            time.sleep(0.4)
    a_cell("A00-RAMP", "VOLUME_UP/VOLUME_DOWN x3 (adb keyevents)",
           "oscillate 6<->7 @400 ms; MIC_ON, observe 18 s", ramp)

    a_cell("A01", "VOICE_ASSIST(231) single", "input keyevent 231; MIC_ON, observe 18 s",
           lambda: a_key(231))
    a_cell("A02", "ASSIST(219) single", "input keyevent 219; MIC_ON, observe 18 s",
           lambda: a_key(219))

    def longpress():
        a_key(231, longpress=True)
    a_cell("A03", "VOICE_ASSIST(231) long-press",
           "input keyevent --longpress 231 (framework long-press timeout, not a timed hold); MIC_ON, observe 18 s",
           longpress)

    def double():
        a_key(231)
        time.sleep(0.3)
        a_key(231)
    a_cell("A04", "VOICE_ASSIST(231) double", "231, +300 ms, 231; MIC_ON, observe 18 s", double)

    a_cell("A05", "VOICE_ASSIST+DPAD_CENTER", "input keyevent 231 23 (sequential dispatch)",
           lambda: a_key(231, 23))
    a_cell("A06", "VOICE_ASSIST+BACK", "input keyevent 231 4 (sequential dispatch)",
           lambda: a_key(231, 4))
    a_cell("A07", "VOICE_ASSIST+HOME", "input keyevent 231 3 (sequential dispatch)",
           lambda: a_key(231, 3))
    def a08():
        ensure_vol_le6()
        a_key(231, 24)
    a_cell("A08", "VOICE_ASSIST+VOLUME_UP", "input keyevent 231 24 (sequential); restore after",
           a08)
    a_cell("A09", "VOICE_ASSIST+VOLUME_DOWN", "input keyevent 231 25 (sequential); restore after",
           lambda: a_key(231, 25))
    def a10():
        ensure_vol_le6()
        a_key(24, 25)
    a_cell("A10", "VOLUME_UP+VOLUME_DOWN", "input keyevent 24 25 (sequential)",
           a10)
    a_cell("A11", "DPAD_CENTER+BACK", "input keyevent 23 4 (sequential)",
           lambda: a_key(23, 4))
    a_cell("A12", "HOME+BACK", "input keyevent 3 4 (sequential)",
           lambda: a_key(3, 4))

    def rapid():
        for _ in range(10):
            a_key(231)
            time.sleep(0.15)
    a_cell("A13", "VOICE_ASSIST(231) rapid x10",
           "10x input keyevent 231 (per-call dispatch latency applies); MIC_ON, observe 18 s",
           rapid)


# ---------------------------------------------------------------- main
def baseline():
    rec = begin_cell("B00-BASELINE", "none", "(no keys)", "MIC_ON only, no injection, observe 15 s")
    CALL.mic_on()
    time.sleep(15.0)
    CALL.mic_off()
    end_cell(rec)


def main():
    log("=== COMBO SWEEP start ===")
    try:
        socket.create_connection(("127.0.0.1", 26466), timeout=5).close()
        log("pre-flight: socat relay 26466 reachable")
    except Exception as e:
        log("pre-flight FAILED: protocol relay 26466 unreachable: %r" % e)
        return 2
    log("pre: vol=%s dump=%s" % (get_volume(), remotesvc()))
    CALL.connect()
    time.sleep(2.0)
    logcat_start()
    time.sleep(1.0)
    baseline()
    asyncio.run(proto_phase())
    adb_phase()
    asyncio.run(closing_control())
    CALL.close()
    time.sleep(2.0)
    logcat_stop()
    v = restore_volume(6)
    out, _, _ = adb("shell", "dumpsys", "activity", "activities")
    m = re.search(r"mResumedActivity: ActivityRecord\{[^}]* (\S+?)/(\S+?) ", out)
    log("post: vol=%s resumed=%s dump=%s" %
        (v, (m.group(1) + "/" + m.group(2)) if m else "?", remotesvc()))
    with open(os.path.join(OUT, "results.json"), "w") as f:
        json.dump(RESULTS, f, indent=1, default=str)
    log("=== COMBO SWEEP done: %d cells -> %s" %
        (len(RESULTS), os.path.join(OUT, "results.json")))
    return 0


if __name__ == "__main__":
    sys.exit(main())
