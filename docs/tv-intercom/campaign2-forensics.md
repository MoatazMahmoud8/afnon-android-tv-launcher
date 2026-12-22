# Campaign 2 — Forensics (desk work only, no TV contact)

Source: `~/workspace/tv-intercom/proto/remote-press-test.log` (114 MB, logcat 12-22,
evening of 22 Dec 2026 AEST), plus `proto/harness/client-silent.log` and
`proto/harness/silent-session-5.log`. All timestamps are log timestamps on 12-22.
Established context (registration by `tv.remote.service` AudioBridgeX + submix track
⇒ gate open) is taken as given and not re-litigated.

---

## Q1 — RAMP TIMING (#2, 22:51 opening): the ramp STRADDLES call start and MIC_ON

**Verdict: none of the three exclusive options. The physical VOLUME+ ramp began
BEFORE the call, continued across call start, across MIC_ON, and its last press
landed AFTER MIC_ON and even after the AudioBridgeX registration — but before
GATE OPEN was detected. So "arming must be complete before the call" and "arming
must be complete before the config-add / MIC_ON" are both refuted as strict
requirements; what holds is that volume activity was already in progress before
the call and before MIC_ON.**

### Every `Tcl_AudioPolicyManager setStreamVolumeIndex` line, 22:50:30–22:51:30

Stream 3, device 2 unless noted. (Full grep: 27 lines in the window.)

```
12-22 22:50:32.450 I/Tcl_AudioPolicyManager(  807): setStreamVolumeIndex stream 3, index 6, device 2
12-22 22:50:32.464 I/Tcl_AudioPolicyManager(  807): setStreamVolumeIndex stream 3, index 3, device 2
12-22 22:50:57.342 I/Tcl_AudioPolicyManager(  807): setStreamVolumeIndex stream 3, index 2, device 2
12-22 22:50:57.745 I/Tcl_AudioPolicyManager(  807): setStreamVolumeIndex stream 3, index 0, device 2
12-22 22:50:57.755 I/Tcl_AudioPolicyManager(  807): setStreamVolumeIndex stream 3, index 0, device 2
12-22 22:50:57.760 I/Tcl_AudioPolicyManager(  807): setStreamVolumeIndex stream 3, index 0, device 128
12-22 22:50:57.783 I/Tcl_AudioPolicyManager(  807): setStreamVolumeIndex stream 3, index 0, device 1024
12-22 22:50:57.785 I/Tcl_AudioPolicyManager(  807): setStreamVolumeIndex stream 3, index 100, device 524288
12-22 22:50:57.790 I/Tcl_AudioPolicyManager(  807): setStreamVolumeIndex stream 3, index 0, device 1073741824
12-22 22:51:01.256 I/Tcl_AudioPolicyManager(  807): setStreamVolumeIndex stream 3, index 1, device 2
12-22 22:51:01.262 I/Tcl_AudioPolicyManager(  807): setStreamVolumeIndex stream 3, index 40, device 128
12-22 22:51:01.271 I/Tcl_AudioPolicyManager(  807): setStreamVolumeIndex stream 3, index 20, device 1024
12-22 22:51:01.275 I/Tcl_AudioPolicyManager(  807): setStreamVolumeIndex stream 3, index 100, device 524288
12-22 22:51:01.281 I/Tcl_AudioPolicyManager(  807): setStreamVolumeIndex stream 3, index 20, device 1073741824
12-22 22:51:01.284 I/Tcl_AudioPolicyManager(  807): setStreamVolumeIndex stream 3, index 1, device 2
12-22 22:51:02.295 I/Tcl_AudioPolicyManager(  807): setStreamVolumeIndex stream 3, index 2, device 2
12-22 22:51:03.407 I/Tcl_AudioPolicyManager(  807): setStreamVolumeIndex stream 3, index 3, device 2
12-22 22:51:04.421 I/Tcl_AudioPolicyManager(  807): setStreamVolumeIndex stream 3, index 4, device 2
12-22 22:51:05.586 I/Tcl_AudioPolicyManager(  807): setStreamVolumeIndex stream 3, index 5, device 2
12-22 22:51:06.254 I/Tcl_AudioPolicyManager(  807): setStreamVolumeIndex stream 3, index 6, device 2
12-22 22:51:06.853 I/Tcl_AudioPolicyManager(  807): setStreamVolumeIndex stream 3, index 7, device 2
12-22 22:51:07.206 I/Tcl_AudioPolicyManager(  807): setStreamVolumeIndex stream 3, index 10, device 2
12-22 22:51:07.631 I/Tcl_AudioPolicyManager(  807): setStreamVolumeIndex stream 3, index 11, device 2
12-22 22:51:07.927 I/Tcl_AudioPolicyManager(  807): setStreamVolumeIndex stream 3, index 11, device 2
12-22 22:51:08.213 I/Tcl_AudioPolicyManager(  807): setStreamVolumeIndex stream 3, index 12, device 2
12-22 22:51:17.823 I/Tcl_AudioPolicyManager(  807): setStreamVolumeIndex stream 3, index 11, device 2
12-22 22:51:19.354 I/Tcl_AudioPolicyManager(  807): setStreamVolumeIndex stream 3, index 12, device 2
```

### The physical presses behind the ramp (WindowManager KeyEvents, deviceId=50)

The ramp is **discrete VOLUME_UP presses, ~1 per second**, not a hold and not
CallProto:

```
12-22 22:50:57.336 D/WindowManager(  716): handleKeyBeforeQueueing event=KeyEvent { action=ACTION_DOWN, keyCode=KEYCODE_VOLUME_DOWN, scanCode=114, ... deviceId=50, source=0x301 ... }
12-22 22:51:00.186 D/WindowManager(  716): handleKeyBeforeQueueing event=KeyEvent { action=ACTION_UP, keyCode=KEYCODE_VOLUME_DOWN, ... downTime=354786006 ... }   <- ~2.85 s VOLUME_DOWN hold, index driven to 0 at 22:50:57.745
12-22 22:51:01.246 ... ACTION_DOWN, keyCode=KEYCODE_VOLUME_UP, scanCode=115 ...   -> index 1 at 22:51:01.256
12-22 22:51:02.286 ... ACTION_DOWN, keyCode=KEYCODE_VOLUME_UP ...                -> index 2 at 22:51:02.295
12-22 22:51:03.395 ... ACTION_DOWN, keyCode=KEYCODE_VOLUME_UP ...                -> index 3 at 22:51:03.407
12-22 22:51:04.416 ... ACTION_DOWN, keyCode=KEYCODE_VOLUME_UP ...                -> index 4 at 22:51:04.421
12-22 22:51:05.576 ... ACTION_DOWN, keyCode=KEYCODE_VOLUME_UP ...                -> index 5 at 22:51:05.586
12-22 22:51:06.246 ... ACTION_DOWN, keyCode=KEYCODE_VOLUME_UP ...                -> index 6 at 22:51:06.254
12-22 22:51:06.846 ... ACTION_DOWN, keyCode=KEYCODE_VOLUME_UP ...                -> index 7 at 22:51:06.853
12-22 22:51:07.625 ... ACTION_DOWN, keyCode=KEYCODE_VOLUME_UP ...                -> index 11 at 22:51:07.631
12-22 22:51:07.846 ... ACTION_UP,   keyCode=KEYCODE_VOLUME_UP ...
12-22 22:51:08.205 ... ACTION_DOWN, keyCode=KEYCODE_VOLUME_UP ...                -> index 12 at 22:51:08.213
12-22 22:51:08.315 ... ACTION_UP,   keyCode=KEYCODE_VOLUME_UP ...
```

### Timeline against the call landmarks

| Time | Event |
|---|---|
| 22:50:57.336–22:51:00.186 | VOLUME_DOWN held ~2.85 s; stream-3 index → 0 |
| **22:51:01.246** | **First VOLUME_UP press — ramp begins, 5.960 s BEFORE call start** |
| 22:51:01.256–06.853 | Index climbs 1→2→3→4→5→6→7 (seven physical presses) |
| **22:51:07.206** | **Call start.** The index 7→10 jump at this exact timestamp is CallProto's own raise, not a press: `12-22 22:51:07.206 I/CallProto(21512): call start (v0.10 leakguard+gaterecovery): volume 7 -> 10` — no KeyEvent exists at 07.206 |
| 22:51:07.625–07.846 | Physical VOLUME_UP press → index 11 at 07.631: after call start, press DOWN precedes the client's MIC_ON send (07.749) and press UP follows it — the press straddles MIC_ON |
| 22:51:07.749 | Client sends MIC_ON (harness log); TV: `ctrl cmd: MIC_ON` 07.962, `EXEC MIC_ON recorder state=1` 07.991 |
| 22:51:08.002 | `GATE_WINDOW_OPEN n=155` |
| 22:51:08.020 | AudioBridgeX registration (see Q2/Q5) |
| **22:51:08.205–08.315** | **Last physical VOLUME_UP press → index 12 at 08.213 — AFTER MIC_ON and AFTER registration** |
| 22:51:08.441 | `GATE OPEN latency=439ms (from MIC_ON) via=peak range=30142 peak=23830 window=155 recoveries=0` |

Later volume lines (17.823 index 11, 19.354 index 12) are after the opening and
not part of the arming ramp.

**Discrimination:** arming activity does **not** need to be complete before the
call, nor before MIC_ON/config-add — the final press post-dates both. Arming
activity **was already under way** ~6 s before the call and was still under way
when the registration happened.

---

## Q2 — CLOSE-CAUSE (#2): the submix AudioTrack STOPPED at 22:51:38.236; mic died ~1.2 s later. No unregister, no CallProto event, no mode/BT event.

**Verdict: a discrete event DOES coincide — the stop of the AudioBridgeX submix
AudioTrack. It is the only candidate event in the window. The ad-hoc policy was
NOT unregistered at the closing (that happens only at 22:56:19.811, 72 s after
the call ended), CallProto issued no command, ran no recovery, and changed no
mode at the closing.**

### First dead sample

Last live sample and first `peak=1 rms=0` sample after the opening:

```
12-22 22:51:38.457 I/CallProto(21512): MIC peak=155 rms=36 [MIC_ON]
12-22 22:51:39.483 I/CallProto(21512): MIC peak=1 rms=0 [MIC_ON]
```

(Live samples ran 22:51:09.038 `MIC peak=23830 rms=2279` through 22:51:38.457,
including the speech bursts `22:51:18.148 peak=1984`, `22:51:19.151 peak=2259`,
`22:51:20.153 peak=1508`. Note this corrects the looser "back to peak=1 by
22:54:09": the mic actually died at **22:51:39.483**, only 31.042 s after GATE
OPEN — the remaining ~3.5 min of the session were already silent.)

### Every relevant event in the 10 s before the first dead sample (22:51:29.483–39.483)

Routine noise only, until 38.236:

- CallProto: `MIC peak=…` lines each ~1 s (486, 96, 288, 361, 348, 725, 492, 475,
  71, 155) and `CALL LOCK: re-foregrounding call screen during call` every ~2 s.
  **No** `ctrl cmd`, **no** `EXEC`, **no** `RECOVERY`, **no** `GATE_MISS`, **no**
  `GATE_WINDOW` line in this interval.
- Bluetooth: only the 1 Hz heartbeat pair, unchanged before and after the closing:
  ```
  12-22 22:51:37.698 D/bt_poll (  387): poll_timer_flush: state 1
  12-22 22:51:37.698 I/rtk_heartbeat(  387): rtkbt_heartbeat_cmpl_cback: @bbb Current SeqNum = 9138,should SeqNum=9138, status = 0
  ```
  plus continuous background `BTAudioHalStream: out_write: state=DISABLED …
  failed to resume` spam (present throughout the evening, not an A2DP
  connect/disconnect event). **No A2DP state event.**
- No `setMode`/audio-mode change lines; no `Total number of connected audio
  devices` line anywhere in 22:51–22:55 (the only such lines all evening are at
  22:47:30.549 `… is 0` and 22:47:34.113 `… is 1`).

The closing cluster, in order:

```
12-22 22:51:38.236 D/AudioTrack( 1402): stop(4884): called with 1440000 frames delivered
12-22 22:51:38.237 D/AtvRemote.AudioTrackWrapper( 1402): AudioTrack stopped in 0ms (underrun count: 0)
12-22 22:51:38.457 I/CallProto(21512): MIC peak=155 rms=36 [MIC_ON]
12-22 22:51:38.482 W/AudioRecord(21512): restoreRecord_l(4888): dead IAudioRecord, creating a new one from obtainBuffer()
12-22 22:51:38.511 D/Tcl_AudioPolicyManager(  807): getBTMicConnectedState: BT mic is not connected
12-22 22:51:38.512 D/APM::TclAudioPolicyEngine(  807): use ble mic or built-in mic
12-22 22:51:38.533 W/APM_AudioPolicyManager(  807): stopInput no input for client 4888
12-22 22:51:38.533 W/APM_AudioPolicyManager(  807): releaseInput no input for client 4888
12-22 22:51:38.774 D/AudioRecord(21512): releaseBuffer is no-op due to IAudioRecord sequence mismatch 2 != 3
12-22 22:51:39.483 I/CallProto(21512): MIC peak=1 rms=0 [MIC_ON]
```

### Why the track stop is the cause, not a coincidence

- Track lifecycle for #2: registered 22:51:08.020 → created 08.144 → playing
  08.348 → **stopped 38.237**. Frames delivered at stop: **1,440,000 =
  exactly 30.000 s at 48 kHz**; wall time playing→stop is 29.888 s. The submix
  track played a fixed ~30 s of audio and stopped.
- Mic death follows 1.246 s after the stop (with the recorder's `IAudioRecord`
  dying in between, at 38.482) — the same signature as opening #1 (Q3).
- The policy registration outlived the mic by minutes:
  ```
  12-22 22:55:07.743 D/AtvRemote.AudioTrackWrapper( 1402): AudioTrack paused in 1ms (underrun count: 0)
  12-22 22:55:07.756 I/CallProto(21512): EXEC MIC_OFF (recorder released)
  12-22 22:56:19.811 D/AtvRemote.AudioBridgeX( 1402): AudioPolicy is being unregistered
  12-22 22:56:19.812 I/AS.AudioService(  716): unregisterAudioPolicyAsync for android.os.BinderProxy@3d6b064
  ```
  So registration alone does not keep the gate open — **the playing track does.**

---

## Q3 — CLOSE-CAUSE (#1, 21:56): REFUTED as stated — the mic died ~5.4 s BEFORE the call teardown, on the same track-stop signature

**Verdict: the call teardown was NOT the only closing event, and it was not the
first. Opening #1 closed the same way as #2: submix track stopped
(21:57:03.908) → recorder died (21:57:04.107) → first `peak=1` at 21:57:05.547 →
only then the watchdog call end at 21:57:10.912 and the policy unregister at
21:57:11.027. The teardown/unregister is the LAST event in the chain, not the
cause of the mic closing.**

Evidence, 21:56:51–21:57:15:

```
12-22 21:56:51.167 I/AtvRemote.AudioBridgeX( 1402): Ad hoc audio policy is being registered
12-22 21:56:51.289 I/AS.AudioService(  716): registerAudioPolicy for android.os.BinderProxy@8e3dd2a u/pid:10049/1402 with config:reg:1204128379:ap:14 Mix:0-Typ:r-Rul:1
12-22 21:56:51.328 D/AtvRemote.AudioTrackWrapper( 1402): Created Audio Track in 36ms
12-22 21:56:51.666 D/AtvRemote.AudioTrackWrapper( 1402): Playing Audio Track in 97ms
12-22 21:56:51.754 I/CallProto(21512): GATE OPEN latency=588ms (from MIC_ON) via=peak range=7294 peak=4683 window=57 recoveries=0
12-22 21:57:02.987 I/CallProto(21512): BT_CONNECT timeout latency=12071ms state=0
12-22 21:57:03.359 I/CallProto(21512): MIC peak=7336 rms=849 [MIC_ON]
12-22 21:57:03.907 D/AudioTrack( 1402): stop(4410): called with 591360 frames delivered
12-22 21:57:03.908 D/AtvRemote.AudioTrackWrapper( 1402): AudioTrack stopped in 1ms (underrun count: 0)
12-22 21:57:04.092 W/APM::AudioInputDescriptor(  807): close client with port ID 4414 still active on input 4413
12-22 21:57:04.107 W/AudioRecord(21512): restoreRecord_l(4414): dead IAudioRecord, creating a new one from obtainBuffer()
12-22 21:57:04.463 I/CallProto(21512): MIC peak=24560 rms=1864 [MIC_ON]
12-22 21:57:05.547 I/CallProto(21512): MIC peak=1 rms=0 [MIC_ON]
12-22 21:57:10.912 I/CallProto(21512): CALL END reason=phone_lost (no data for 20006 ms)
12-22 21:57:10.913 I/CallProto(21512): GATE_WINDOW n=57 result=open latency=588 recoveries=0
12-22 21:57:11.019 I/CallProto(21512): EXEC MIC_OFF (recorder released)
12-22 21:57:11.027 D/AtvRemote.AudioBridgeX( 1402): AudioPolicy is being unregistered
12-22 21:57:11.029 I/AS.AudioService(  716): unregisterAudioPolicyAsync for android.os.BinderProxy@8e3dd2a
```

Notes:

- One live sample (`peak=24560` at 04.463) lands after the track stop — a
  ~1.6 s drain/lag, mirroring #2's one last live sample at 38.457. First dead
  sample follows 1.639 s after the track stop (#2: 1.246 s).
- Track #1 delivered 591,360 frames before stopping (12.32 s at 48 kHz;
  playing→stop wall time 12.242 s) — a shorter play than #2's exactly-30 s,
  consistent with the track playing whatever audio was queued for it, then
  stopping; in both cases the gate survives only ~1–2 s past the stop.
- The `BT_CONNECT timeout` at 21:57:02.987 precedes the track stop by 0.92 s and
  also occurs in #2 (22:51:19.294) **without** closing that opening, so it is
  not the closing cause in either case.
- What the teardown did close was everything else: MIC_OFF, recorder release,
  and the policy unregister all happen only at 21:57:11.0x, ~5.5 s after the
  mic was already dead.

**Combined Q2+Q3 conclusion: in both successes the gate's lifetime equals the
submix track's playing lifetime (+~1–2 s drain), not the registration's
lifetime and not the call's lifetime.**

---

## Q4 — WINDOW STATS (whole evening, windows n=35–155)

Method: paired each `GATE_WINDOW_OPEN n=N` with its `GATE_WINDOW n=N result=…`
line; duration = difference of the two timestamps. 121 windows total:
**119 miss, 2 open.**

### Open windows (n=2)

| n | Opened | GATE_WINDOW line at | "Duration" | Latency (time-to-open) |
|---|---|---|---|---|
| 57 | 21:56:51.165 | 21:57:10.913 | 19.748 s | 588 ms |
| 155 | 22:51:08.002 | 22:55:07.597 | 239.595 s | 439 ms |

Caution: for open windows the `GATE_WINDOW` line is emitted at **call teardown**,
so its "duration" is just the rest of the session — it is not a detection
window. The meaningful number is `latency`: both openings were detected
**439 ms and 588 ms after MIC_ON**.

### Miss windows (n=119)

- Min 0.001 s, **median 0.714 s**, max 239.519 s.
- Distribution: <1 s: 77 · 1–2 s: 23 · 2–5 s: 12 · 5–10 s: 0 · 10–20 s: 3 ·
  20–60 s: 1 · 60–200 s: 1 · ≥200 s: 2.
- **Miss windows ≥25 s: YES — four of them:**
  - n=150: 239.458 s (22:14:28.694 → 22:18:28.152)
  - n=151: 239.519 s (22:28:22.536 → 22:32:22.055)
  - n=153: 52.545 s (22:46:25.924 → 22:47:18.469)
  - n=154: 179.446 s (22:47:32.775 → 22:50:32.221)
  (plus n=152 at 15.575 s, n=58 at 19.774 s, n=59 at 11.049 s in the 10–25 s band.)

### Could a slow opening have been missed by short windows?

- **For the typical short window, yes in principle:** 100 of 119 miss windows
  lasted <2 s, so an opening arriving, say, 5–25 s after MIC_ON would have been
  invisible to them.
- **But duration alone is exonerated as the missing ingredient:** four miss
  windows ran 52–240 s — as long as or longer than the successful #2 window —
  and never opened, because no AudioBridgeX registration occurred in them (the
  only registrations all evening are 21:56:51.167 and 22:51:08.020). Conversely,
  both real openings fired within 0.6 s of MIC_ON. There is no evidence in this
  log of a "slow" (>2 s latency) opening at all: openings are either immediate
  (registration present) or absent (registration absent), regardless of how
  long the window stays open.

---

## Q5 — Control-channel view of the 22:51 opening (harness logs)

`proto/harness/silent-session-5.log` is exactly the 22:51 session (it is also
the last session in `proto/harness/client-silent.log`; the two files agree
line-for-line). Quoted in full for that session:

```
22:51:07.076 === silent_client v0.13 session ===
22:51:07.748 audio auth OK
22:51:07.749 ctrl -> SPK_OFF
22:51:07.749 ctrl -> OUT_BT
22:51:07.749 ctrl -> MIC_ON
22:51:07.749 listen state set: SPK_OFF, OUT_BT, MIC_ON — phone now SILENT
22:51:07.749 silent feed start: planned 240s, hard cap 300s (zero PCM only, state never changes)
22:51:08.309 ctrl <- STATE spk=off mic=off gate=closed out=spk routed=none
22:51:08.670 ctrl <- STATE spk=off mic=off gate=closed out=spk routed=none
22:51:08.670 ctrl <- STATE spk=off mic=off gate=closed out=spk routed=none
22:51:08.670 ctrl <- STATE spk=off mic=off gate=closed out=bt routed=none
22:51:08.670 ctrl <- STATE spk=off mic=off gate=closed out=bt routed=none
22:51:08.670 ctrl <- STATE spk=off mic=on gate=closed out=bt routed=none
22:51:08.670 ctrl <- STATE spk=off mic=on gate=closed out=bt routed=none
22:51:08.965 ctrl <- GATE_OPEN latency=439
22:51:08.966 *** GATE_OPEN seen at +1.2s into call ***
22:51:09.224 ctrl <- STATE spk=off mic=on gate=open out=bt routed=none
22:55:07.749 session summary: elapsed=240s gate_open=True max_peak=23830 max_range=30142 loud_seconds(peak>800)=4 mic_bytes=7638140
22:55:07.867 audio socket error: [Errno 9] Bad file descriptor
22:55:08.253 sockets closed by client (phone_end)
```

Findings:

- **Push timing:** the client sent MIC_ON at 22:51:07.749; the TV pushed
  `GATE_OPEN latency=439` at **22:51:08.965** (client clock), and the first
  `STATE … gate=open` line followed at 22:51:09.224. The TV-side GATE OPEN line
  is timestamped 22:51:08.441 — the ~0.5 s offset is client/TV clock and
  reporting lag; the `latency=439` value matches exactly in both logs.
- **No closing signal on the control channel:** after 22:51:09.224 the client
  log contains **no further STATE lines at all** for this session — no
  `gate=closed` push when the mic died at 22:51:39.483 (Q2). The client only
  learns the outcome from the end-of-session summary at 22:55:07.749
  (`gate_open=True max_peak=23830 … loud_seconds(peak>800)=4`), which reflects
  the early live period, not the 3.5 silent minutes that followed. The control
  channel therefore **cannot detect a mid-session closing** — consistent with
  the established fact that CallProto's recovery only runs while the gate is
  closed at window level, and this window had already reported `open`.
- Contrast with the other silent sessions in `client-silent.log` (22:14, 22:28,
  22:46, 22:47): identical command sequence, every STATE line `gate=closed`,
  summaries `gate_open=False max_peak=1`.

---

## Headline verdicts

1. **Ramp timing:** physical VOLUME_UP presses ran 22:51:01.246 → 22:51:08.205,
   straddling call start (07.206) and MIC_ON (07.749 client / 07.962 TV). Arming
   need not complete before the call or before MIC_ON; it must apparently be
   *in progress across* them. The 7→10 jump at call start is CallProto's own.
2. **Close-cause #2:** the AudioBridgeX submix **AudioTrack stopped at
   22:51:38.237 after delivering exactly 1,440,000 frames (30.000 s @ 48 kHz)**;
   recorder died 38.482; first `peak=1 rms=0` at **22:51:39.483**. No unregister
   (not until 22:56:19.811), no CallProto command/recovery, no mode or A2DP event.
3. **Close-cause #1:** premise refuted — mic died at **21:57:05.547**, 5.365 s
   *before* the watchdog call end (21:57:10.912) and 5.480 s before the
   unregister (21:57:11.027), on the identical track-stop signature
   (stop 21:57:03.908, 591,360 frames). Teardown was the last event, not the cause.
4. **Windows:** 121 windows, 119 miss / 2 open. Miss median 0.714 s; **four miss
   windows ≥25 s exist** (52.5 s, 179.4 s, 239.5 s, 239.5 s) and still never
   opened — long windows don't substitute for registration; both real openings
   had latency ≤588 ms, so no "slow opening" phenomenon is visible in this log.
5. **Control channel:** GATE_OPEN pushed to the client at 22:51:08.965
   (`latency=439`, matching TV side); **no gate=closed push ever followed** —
   the mid-session death at 22:51:39.483 is invisible on the control channel;
   only the session summary records `gate_open=True max_peak=23830`.

**Unifying finding: gate lifetime = submix track playing lifetime (+~1–2 s
drain), in both successes. Registration without a playing track (22:51:38 →
22:56:19) leaves the mic dead.**
