#!/usr/bin/env python3
"""Phase 3 — protocol-arm-only driver for the LocalEar armed run.
Connects (VOICE declared), KEY_INJECT immediately, heartbeat every 10 s
for --secs. No CallProto call: an independent app (LocalEar, source 6 via
debug.projectmtv.micsource) does its own recording in the foreground."""
import argparse, asyncio, math, os, struct, sys, time
from datetime import datetime
try:
    from zoneinfo import ZoneInfo
    AEST = ZoneInfo("Australia/Brisbane")
except Exception:
    AEST = None

HERE = os.path.dirname(os.path.abspath(__file__))
ARM5 = os.path.join(HERE, "arm5")
sys.path.insert(0, os.path.join(ARM5, "pylib"))

def wall():
    now = datetime.now(AEST) if AEST is not None else datetime.now()
    return now.strftime("%H:%M:%S.") + ("%03d" % (now.microsecond // 1000))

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

async def main_async(secs):
    from androidtvremote2 import AndroidTVRemote
    remote = AndroidTVRemote("Muse Campaign",
                             os.path.join(ARM5, "cert.pem"),
                             os.path.join(ARM5, "key.pem"), "127.0.0.1",
                             api_port=16466, pair_port=16467,
                             enable_ime=False, enable_voice=True)
    await remote.async_generate_cert_if_missing()
    print("%s [arm] connecting..." % wall(), flush=True)
    await remote.async_connect()
    print("%s [arm] connected voice_enabled=%s" % (wall(), remote.is_voice_enabled), flush=True)
    proto = remote._remote_message_protocol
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
            print("%s [arm] stream loop ended: %r" % (wall(), e), flush=True)

    def on_voice_begin(session_id):
        print("%s [arm] EXTERNAL voice_begin session_id=%s (bridge-initiated)" % (wall(), session_id), flush=True)
        try:
            accepted = proto.accept_external_voice_session(session_id)
            nonlocal_stream = asyncio.get_event_loop().create_task(stream_loop(accepted))
            assign(nonlocal_stream)
            print("%s [arm] accepted session %s; streaming pattern" % (wall(), accepted), flush=True)
        except Exception as e:
            print("%s [arm] accept failed: %r" % (wall(), e), flush=True)

    def assign(task):
        nonlocal stream_task
        stream_task = task

    def on_voice_end(session_id):
        print("%s [arm] voice_end session_id=%s" % (wall(), session_id), flush=True)
        if stream_task is not None:
            stream_task.cancel()

    proto.on_external_voice_begin = on_voice_begin
    proto.on_external_voice_end = on_voice_end
    t0 = time.monotonic()
    n = 0
    while time.monotonic() - t0 < secs:
        remote.send_key_command("KEYCODE_DPAD_RIGHT")
        n += 1
        print("%s [arm] KEY_INJECT #%d" % (wall(), n), flush=True)
        await asyncio.sleep(10)
    if stream_task is not None:
        stream_task.cancel()
    try:
        if proto._voice_session_id is not None:
            proto.end_voice(proto._voice_session_id)
    except Exception:
        pass
    await asyncio.sleep(1.0)
    remote.disconnect()
    print("%s [arm] disconnected after %d injects" % (wall(), n), flush=True)
    return 0

if __name__ == "__main__":
    ap = argparse.ArgumentParser()
    ap.add_argument("--secs", type=float, default=70.0)
    args = ap.parse_args()
    sys.exit(asyncio.run(main_async(args.secs)))
