# Track A — Room-Mic Endpoint: Report

**Night of Tue–Wed 22–23 Dec 2026. Status: BUILT + TESTED on the TV.
All five tests pass. TV left clean. Nothing shown to Mo.**

## Why this exists

`CONTENT-TEST.md` / `BUILD-REPORT.md` proved the TV's built-in mic
gives apps digital zero in every posture, and the AudioBridgeX pipe
carries only the active protocol device's own audio. The TV→phone leg
therefore needs a real mic on a device whose mic apps can use. Track A
builds that endpoint: a spare Android device at the TV running a
mic-mode client. The phone→TV speaker leg is untouched and
regression-tested (Test 4).

## Design

**TV app — CallProto v0.12-mic** (`proto/tv`, versionName bumped from
0.11-c2.2, versionCode 2; installed with `adb install -r`, pairing key
788043 verified surviving in prefs):

- New listener on **TCP 8901**, same `KEY <pairkey>` handshake as 8899
  (bad key → close + `MICEND auth reject` log). The endpoint may
  connect at any time; one endpoint at a time (a fresh authenticated
  connection replaces a stale one).
- Protocol on 8901: TV→endpoint text lines `STREAM_ON` / `STREAM_OFF`;
  endpoint→TV raw PCM16/16000/mono, sent only while streaming.
- **Gating (the echo property):** the TV sends `STREAM_ON` exactly when
  a call is active AND the conductor is in a listen window
  (`inCall && micOn`) — including immediately on endpoint connect if
  that state already holds — and `STREAM_OFF` on MIC_OFF and on call
  end. Forwarding is double-gated: endpoint bytes are written to the
  phone's `callOut` only while `roomLive` is set on the TV side.
  Consequence, by construction: room audio flows only in listen
  windows, so Mo's own speaker playback (talk windows, MIC_OFF) is
  never picked up and echoed back, and room bytes can never enter the
  TV speaker play queue at all (they only ever write to `callOut`).
- **Forwarding rule:** while `roomLive`, endpoint bytes REPLACE the TV
  recorder's bytes toward the phone. `recLoop` keeps running and
  logging (MIC peak lines, gate observability) but does not forward.
  When no endpoint is connected/streaming, behaviour is byte-for-byte
  the old one.
- Logs: `MICEND connect/auth ok/auth reject/stream_on/stream_off/
  disconnect`, per-second `ROOM peak/rms` while streaming, and
  `room=on|off` added to the control channel's `STATE` line
  (on = endpoint connected + authenticated).
- Untouched, as mandated: LEAKGUARD, gate recovery, test lock, BT
  lifecycle, volume cap 7.

**Mic app — new** (`proto/mic`, package `com.jsm.callprotomic`,
APK at `proto/mic/callprotomic.apk`, apksigner-verified):

- Pairing UI copied from the phone app: TV IP + key shown once, saved
  to SharedPreferences, hidden after first success; auth rejection
  un-pairs and stops the service so the fields return. (Prototype
  scaffolding: `tv_ip`/`pair_key` intent extras can seed pairing —
  used by Test 5 to pair on the TV without typing.)
- Foreground service (microphone type): keeps the 8901 connection
  with auto-reconnect (backoff 1 s → 15 s cap), reads lines while
  idle; on `STREAM_ON` captures its own mic
  (`VOICE_COMMUNICATION`, 16000 Hz mono PCM16, buffer
  max(min, 6400)) and streams it; on `STREAM_OFF` stops capture and
  resumes line-reading. Duplicate `STREAM_ON`, `STREAM_OFF` while
  idle, and socket death mid-stream (write failure → connection loop
  reconnects) are all handled.
- Screen: «مايك الأوضة» with three unmistakable states — غير متصل
  (grey) / متصل — واقف (dark green) / **بيبث دلوقتي on a full red
  background** — plus a live level meter (last chunk peak, bar +
  number) for placement testing. `FLAG_KEEP_SCREEN_ON` while in front.
  RECORD_AUDIO requested at runtime like the phone app.

**Simulated endpoint** (`proto/harness/mic_sim.py`): connects to 8901
with the key, obeys STREAM_ON/OFF, streams a 660 Hz sine (amp 9000)
while on. Analysis: `proto/harness/analyze660.py` (Goertzel-660 per
100 ms block, same normalisation as `analyze_content2.py`). Conducted
calls used `proto/harness/room_call_client.py` (records the full
downlink, timed control script). Logs + recordings: `proto/mic-test/`
(summary in `proto/mic-test/RESULTS.md`).

## Tests (all run tonight, TV volume never above 7)

| # | Test | Verdict | Evidence |
|---|---|---|---|
| 1 | Content path: mic_sim 660 Hz + listen call | **PASS** | Phone recording: 660 Hz in 100% of blocks 4–16 s, peak 9000; TV `ROOM peak=9000 rms=6363`/s; STREAM_OFF at call end (`test1*`) |
| 2 | Gating: listen→talk→listen | **PASS** | Endpoint log: STREAM_ON/OFF exactly at the state switches; 24 s call produced only 12.8 s of downlink (listen windows only), 660 in 99% of blocks; zero non-zero PLAY lines — no room audio to the speakers (`test2*`) |
| 3 | Auth: wrong key on 8901 | **PASS** | Connection closed, no reply; TV logged `MICEND auth reject (bad key)` (`test3*`) |
| 4 | Regression: no endpoint, tone uplink in talk | **PASS** | `PLAY peak=9000 eff=spk mode=0` every second; STATE `room=off`; clean start/end; volume restored to 6 (`test4*`) |
| 5 | Real mic APK on the TV as stand-in device | **PASS** (byte-flow + state machine) | APK paired to 127.0.0.1 (`MICEND auth ok`), STREAM_ON received, capture ran, 13.1 s of PCM reached the phone-side recording, STREAM_OFF handled, capture stopped cleanly. Content peak ≤ 1 zero-fill — **expected on this device** (its built-in mic is the proven dead one) and reported as such, not as failure. APK uninstalled afterwards, verified gone (`test5*`) |

Caveat on evidence: the TV's logcat ring buffer rotated during Tests 2
and 5, so a few early TV-side lines survive only in the endpoint/client
logs. Every verdict above rests on at least two independent records
(endpoint log + phone-side PCM analysis, or TV log + client log).

## TV state at close (verified)

CallProto v0.12-mic installed and idle in the foreground; pairing key
still 788043; STREAM_MUSIC speaker volume = 6; Bluetooth enabled as
found; no test lock engaged (never used in this track); mic APK
uninstalled (package list shows only `com.jsm.callproto`); 8901
listener armed with no endpoint connected.

## Honest limits — what still needs a physical device

- **Real phone-mic capture quality/levels in the actual room.** Test 5
  proved the APK's connect → STREAM_ON → capture → stream → STREAM_OFF
  machine end-to-end, but its "mic" was the TV's own dead built-in
  (zero-fill by design of this set). Whether a real spare phone at
  1–3 m gives clear, well-levelled room speech — and whether its
  VOICE_COMMUNICATION processing (AEC/NS on that device) colours the
  kids' voices — can only be measured with the physical device in the
  room. `PLACEMENT-TEST.md` is the 60-second script for that day,
  including meter targets and pass/fail criteria.
- The mic app's on-device UI (red streaming screen, meter) was
  verified by code + service logs on the TV, not eyeballed on a phone
  screen; the placement test covers that too.
- Rollback is trivial: uninstall the mic app; the TV change is
  backward-compatible (no endpoint → original behaviour, `room=off`).
