# Combo Sweep — every remote button combination, injected from our side

**Instruction:** Mo, 23 Dec 2026 07:27 AEST — «انت جرب من عندك كل الزراير combination»
(test all the button combinations from your side).
**Run:** 23 Dec 2026, 07:39–07:55 AEST, one pass over the matrix per route, no repetition.
**Device:** TCL "Smart TV (G10)", Google TV / Android TV 12, V545. BLE remote
`TCL_RC902V_A1 (70:FD:88:83:EE:92)` was connected (READY) for the whole sweep.
**Artefacts:** driver `proto/harness/combo_sweep.py`; raw evidence in
`proto/harness/combo-sweep/` (`driver.log`, `logcat.txt`, `results.json`,
`offline-analysis.json`).

## VERDICT — plain

**No injected combination — on either route, at any timing — produced a
remote-mic session, set the BLE remote as the active audio device, or held
anything open beyond the already-known patterns.** Across all 33 cells:

- The BLE remote's own counters in `tv.remote.service` never moved:
  **Mic Open stayed 14/15:14 and Frames received stayed 965/965** in the
  dumps taken before and after **every** cell. The remote never opened its
  mic and never streamed a single frame in response to any injection.
- **Zero** `BleRemoteDevice` / `VoiceOverBle` session lines, zero
  `ASSISTANT_PRESSED` / `DPAD_OK_PRESSED` lines, in the entire capture.
- On the adb route, the injected mic/assist keys repeatedly woke the
  Assistant path, and Katniss's own probe answered **"No active audio device
  available"** every time (25 probe lines across the adb cells, 10 of them in
  the rapid-fire cell alone) — the assistant itself confirms no device was
  ever made active by an injected key.
- The only audio sessions injection ever created were the **known protocol
  ones**: in the protocol cells where the measurement chain was fully live
  (P00–P06, P17), the bridge registered and sent `remote_voice_begin` **to
  our own protocol client** — the session is always requested from the
  injecting device, never from the BLE remote. Those sessions live exactly
  as long as we hold them (we ended each at the cell boundary; the 35 s hold
  cell's session ran 47 s under our control) and carry only what we stream:
  with no payload streamed, the gate stayed shut in every combo cell
  (RE-10, re-confirmed 16 times).

**The class of combination injection cannot reach:** any combination whose
meaning is decided **inside the remote's own firmware** — simultaneous
physical presses, holds, and double-presses *on the remote's buttons*. Those
reach the TV only as GATT notifications the remote chooses to emit
(voice-ctl bytes 7/8, HID reports), and per RE-FINDINGS §1.2 / TRACKB those
notifications are the **only** triggers (T1–T3) that can set the BLE remote
as the active device or start a `VoiceOverBle` session. Injection enters at
the TV's framework: a protocol KEY_INJECT can only refresh the 15 s lease
**for the injecting device** (T5), and an adb keyevent only dispatches a key
to apps. Neither can emit a GATT notification from the remote, set the
active device to `cat`, start the remote's mic, or extend a session the
remote has timed out (the 30.000 s cap is the remote firmware's own
AUDIO_STOP — TRACKB §Q3). This sweep is the measured counterpart of that
code verdict: 33/33 cells, both routes, all negative on every BLE channel.

## Controls — the measurement chain was live

| Cell | Shape | Result |
|---|---|---|
| B00 baseline | MIC_ON only, no injection, 15 s | No registration, GATE_MISS, peak=1 — clean null |
| P00 control | RE-1 arm (connect VOICE → KEY_INJECT DPAD_RIGHT → MIC_ON → pattern payload) | **Registration 07:39:41.182; GATE OPEN latency 965 ms, peak 32526** — the Campaign-2 result reproduced inside this sweep |
| P17 closing control | Same as P00 | Registration + `voice_begin` + pattern streamed again (bridge side identical to P00); gate scored a miss at the app — see the confound note |

## Per-combination results

BLE column is identical for every cell — **no session, counters Δ[0,0,0],
frames Δ[0,0]** — and is not repeated per row. "Session" = a bridge audio
session requested from a device; its device is named. Combo cells never
streamed payload (by design), so a gate opening in a combo cell would have
meant a foreign audio source; none occurred.

### Route 1 — Android TV Remote protocol (KEY_INJECT via the paired client)

| Cell | Combination | Timing | Active device set | Bridge registered | Mic session | Gate |
|---|---|---|---|---|---|---|
| P01 | VOICE_ASSIST single | SHORT; MIC_ON +0.7 s; obs 18 s | Protocol client (T4+T5) | Yes | On protocol client (`voice_begin` sid 1, +0.5 s after MIC_ON); accepted, no payload; ended at disconnect | Miss, peak=1 |
| P02 | ASSIST single | SHORT; same | Protocol client | Yes | Same as P01 | Miss, peak=1 |
| P03 | VOICE_ASSIST hold 5 s | START_LONG; MIC_ON +1 s; END_LONG +5 s; obs +15 s | Protocol client | Yes | Same as P01 | Miss, peak=1 |
| P04 | VOICE_ASSIST hold 10 s | START_LONG; END_LONG +10 s; obs +15 s | Protocol client | Yes | Same as P01 | Miss, peak=1 |
| P05 | VOICE_ASSIST hold 35 s | START_LONG; END_LONG delivered at exactly +35.0 s; obs +13 s | Protocol client | Yes | Same as P01 (session held 47 s under our control, ended by our disconnect) | Miss, peak=1 |
| P06 | VOICE_ASSIST double-press | SHORT, +300 ms, SHORT | Protocol client | Yes | Same as P01 | Miss, peak=1 |
| P07 | VOICE_ASSIST + DPAD_CENTER | Chord: START_LONG both 0.8 s, END_LONG both | (arm actions identical to P01; registration not observable — confound note) | Not observable | None requested | Miss |
| P08 | VOICE_ASSIST + BACK | Chord as P07 | Same as P07 | Not observable | None | Miss |
| P09 | VOICE_ASSIST + HOME | Chord as P07 | Same as P07 | Not observable | None | Miss |
| P10 | VOICE_ASSIST + VOLUME_UP | Mic START_LONG + VolUp SHORT tap + END_LONG (tap, not hold — no auto-repeat; vol 6→7 in-cell, restored) | Same as P07 | Not observable | None | Miss |
| P11 | VOICE_ASSIST + VOLUME_DOWN | Mic START_LONG + VolDown SHORT tap + END_LONG (vol →5, restored) | Same as P07 | Not observable | None | Miss |
| P12 | VOLUME_UP + VOLUME_DOWN | VolUp SHORT, +250 ms VolDown SHORT | Same as P07 | Not observable | None | Miss |
| P13 | DPAD_CENTER + BACK | Chord START_LONG both 0.8 s, END_LONG both | Same as P07 | Not observable | None | Miss |
| P14 | HOME + BACK | Chord as P13 | Same as P07 | Not observable | None | Miss |
| P15 | VOICE_ASSIST rapid ×10 | 10× SHORT @150 ms | Same as P07 | Not observable | None | Miss |
| P16 | Volume-ramp (KEY_INJECT) | VolUp/VolDown SHORT ×3 @400 ms, 6↔7 only | Same as P07 | Not observable | None | Miss |

### Route 2 — adb `input keyevent` (no protocol connection)

Chords on this route are near-simultaneous **sequential** dispatch
(`input keyevent` has no true-chord primitive); the hold is the framework
long-press (`--longpress`), not a timed hold — exact-duration holds exist
only on Route 1 (P03–P05). Neither limitation affects the BLE channels,
which are the decisive ones for Mo's question.

| Cell | Combination | Timing | Active device set | Bridge registered | Mic session | Gate |
|---|---|---|---|---|---|---|
| A00 | Volume-ramp: VOLUME_UP/DOWN ×3 | Keyevents @400 ms, 6↔7; MIC_ON; obs 18 s | None (Katniss probe ×1: "No active audio device available") | No | None | Miss |
| A01 | VOICE_ASSIST (231) single | keyevent 231 | None (probes ×2) | No | None | Miss |
| A02 | ASSIST (219) single | keyevent 219 | None (probes ×2) | No | None | Miss |
| A03 | VOICE_ASSIST long-press | `keyevent --longpress 231` | None (probes ×2) | No | None | Miss |
| A04 | VOICE_ASSIST double | 231, +300 ms, 231 | None (probes ×2) | No | None | Miss |
| A05 | VOICE_ASSIST + DPAD_CENTER | `keyevent 231 23` | None (probe ×1) | No | None | Miss |
| A06 | VOICE_ASSIST + BACK | `keyevent 231 4` | None (probes ×2) | No | None | Miss |
| A07 | VOICE_ASSIST + HOME | `keyevent 231 3` | None (probe ×1) | No | None | Miss |
| A08 | VOICE_ASSIST + VOLUME_UP | `keyevent 231 24` (vol →7, restored) | None (probe ×1) | No | None | Miss |
| A09 | VOICE_ASSIST + VOLUME_DOWN | `keyevent 231 25` (vol →5, restored) | None (probe ×1) | No | None | Miss |
| A10 | VOLUME_UP + VOLUME_DOWN | `keyevent 24 25` | None (no probe) | No | None | Miss |
| A11 | DPAD_CENTER + BACK | `keyevent 23 4` | None | No | None | Miss |
| A12 | HOME + BACK | `keyevent 3 4` | None | No | None | Miss |
| A13 | VOICE_ASSIST rapid ×10 | 10× keyevent 231 | None (probes ×10 — one per press) | No | None | Miss |

## Confound note (stated plainly)

The sweep ran all 33 MIC_ON cycles on **one persistent CallProto call**
(Campaign 2 used a fresh call per run). From gate window 34 onward (cell
P07), CallProto's recorder stopped emitting samples entirely — zero in-window
`MIC peak=` lines in P07–P16 and in P17, with peaks flushing only at call
teardown — and its recovery machinery reported a BT cycle state change
(`bt_cycle done conn=1` from window 33 on, vs `conn=0` and a 12 s timeout in
the baseline window). Consequences, exactly bounded:

- **P07–P16, registration column only:** with the recorder no longer
  producing a live source-6 session, the bridge had nothing to register, so
  those cells cannot separate "combo didn't arm" from "recorder didn't
  ask". Their arm actions were byte-identical to P01–P06, which registered
  every time.
- **P17's gate score:** registration + `voice_begin` + pattern streaming all
  recurred identically to P00, but the app's dead read loop could not
  observe a migration — a CallProto-side miss, not a bridge-side one.
- **Nothing else is affected.** The BLE channels (service counters per cell,
  BLE log tags, Katniss probes) do not pass through CallProto's recorder and
  are complete and negative for all 33 cells; the protocol-session channel
  (voice_begin at our client) is likewise independent and was live in every
  cell where registration was observable.

Two further measurement notes: (1) the `ActiveAudioDeviceManager`
"Changing focus" line never fired during the sweep — device identity is
therefore read from registration + `voice_begin` (which device the bridge
asked), the channels that did fire. (2) The protocol client's connection
dropped on its own at ~16 s in both control cells (the RE-5 idle-drop
behaviour) — in P00 after the gate had already opened at 965 ms; it does not
touch any combo cell's first seconds, where every effect is decided.

## Method & discipline

- Fresh protocol connection per protocol cell (VOICE feature declared);
  combo injected, then MIC_ON (CallProto, source 6, `SPEC_BASE`) inside the
  lease; observation 18 s (holds: hold duration + 13–15 s). Combo cells
  accepted any bridge voice session but streamed **no payload**, so any gate
  opening would have required a non-our-payload source (none occurred).
- Per cell: filtered logcat (`AtvRemote.*`, `CallProto`, `AudioService`,
  `ActivityManager`, `InputDispatcher`), CallProto control lines,
  RemoteService dumps before/after (BLE line, Mic Open, Frames, Streams),
  STREAM_MUSIC volume before/after. Cell windows were re-anchored offline
  on the 33/33 paired MIC_ON timestamps in both logs (skew 0 to −1 s,
  ±2 s pads) after a `date`-format bug in the driver voided its own
  tv_start/tv_end fields — all raw logs are preserved and the analysis is
  reproducible from them (`offline-analysis.json`).
- **Volume discipline held:** STREAM_MUSIC never exceeded **7** at any
  reading. CallProto raises its in-call level to 7 on connect (observed);
  volume-touching cells were pre-stepped to ≤6, used single SHORT taps
  (never held — no auto-repeat), and every cell ended at volume 6.
- **No test lock** was engaged (morning; family may be present). CallProto's
  own in-call foreground lock was active during calls, as in normal product
  use; it does not gate any measured channel.
- Route note: the protocol ports are reached via socat relays
  (127.0.0.1:26466/26467 → TV Tailscale :6466/6467, the Campaign-2 path —
  the TV sees the client as 100.71.140.21). The adb-forward copies of those
  ports reset the TLS handshake and were removed; CallProto's ports
  (18899–18901) continued via adb forward as before.

## TV state at close (verified)

STREAM_MUSIC = **6**; call ended (`phone_end`); no protocol client connected
(Emote clients: 44 connected / 44 disconnected, 0 errors); BLE remote line
unchanged (`READY … Mic Open: 14/15:14, Frames received: 965/965`); no test
lock; foreground = Afnon home. Nothing installed, nothing removed.

*Sources: `proto/harness/combo_sweep.py`, `proto/harness/combo-sweep/driver.log`,
`proto/harness/combo-sweep/logcat.txt`, `proto/harness/combo-sweep/results.json`,
`proto/harness/combo-sweep/offline-analysis.json`; RE-FINDINGS.md §1–§2;
TRACKB-REPORT.md; CAMPAIGN2-REPORT.md §2–§3.*
