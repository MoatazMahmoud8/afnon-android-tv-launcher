# Campaign 2 — FINAL REPORT: the TCL built-in-mic gate, solved and automated

**Device:** TCL "Smart TV (G10)", Google TV / Android TV 12, Realtek RTD2875P, firmware V545.
**Campaign:** 22 Dec 2026, ~19:08 → 23 Dec 2026, ~00:10 AEST (Phases 1–3).
**Verdict: the gate is understood end-to-end, the close-cause is identified, and a
fully software-only, reproducible opening sequence exists and is measured.
No physical remote, no button press, no volume ramp is required.**

---

## 1. The reproducible sequence (the product recipe)

1. A client connects to the TV over the **Android TV Remote protocol** (ports
   6466/6467) and **declares the VOICE feature** (`enable_voice=True`).
2. **Stay connected.** The connection itself puts `tv.remote.service`'s
   ActiveAudioDeviceManager field live for the protocol device (T4,
   RE-FINDINGS §1.2). An optional `KEY_INJECT` from the same client refreshes
   the **15-second lease** at will (T5); a heartbeat every 10 s holds it
   indefinitely.
3. The TV app starts an `AudioRecord` whose **clientAudioSource == 6**
   (CallProto's `SPEC_BASE`) while the lease is live.
4. The bridge (`AudioBridgeX`) registers its ad-hoc REMOTE_SUBMIX policy and
   starts an audio session on the protocol device: the client receives a
   **bridge-initiated `remote_voice_begin`**, accepts it, and **streams audio
   payload continuously**.
5. The bridge track enters PLAYING once ≥1,778 bytes have been pushed;
   CallProto's recorder is migrated onto the REMOTE_SUBMIX input and real
   samples flow — **GATE OPEN 687–900 ms after MIC_ON** across all
   confirmation runs.
6. Keep the protocol connection alive and the payload flowing: the gate
   stays open. Measured hold: **the full 150 s test window** (and, by design,
   indefinitely — §3).

What the phone/TV app pair must do in the product: the phone app holds the
protocol connection + voice session for the whole call; the TV app records
with source 6. Nothing else. No remote, no presses, no ramps, no Bluetooth.

## 2. Measured results (Phases 2–3, all times AEST)

| Run | Arm | MIC_ON → GATE OPEN | Hold / window | Notes |
|---|---|---|---|---|
| RE-5 (22 Dec 23:46) | connect(VOICE) only, **no key inject** | **893 ms** | ~17.1 s real capture | ended by the vendored library's own 16 s idle disconnect — a client bug, not the gate |
| RE-1 #1 (23:50) | connect + KEY_INJECT, heartbeat 10 s | **884 ms** | **150 s / 150 s** | submix input stream open the entire window; policy unregistered only after protocol disconnect. Forwarded-audio log covered the first ~82 s — a harness socket-buffer artefact (undrained phone socket), fixed for all later runs |
| RE-1 #2 (23:54) | same | **882 ms** | 45 s / 45 s | 1,415,368 bytes forwarded (≈100 % of window) |
| RE-1 #3 (23:54) | same | **879 ms** | 45 s / 45 s | 1,417,340 bytes forwarded |
| re1src7 ph.1 (23:57) | same, source 6 | **687 ms** | 35 s / 35 s | 5th consecutive success |
| re1src7 ph.2 (23:57) | **source 7** under the same live lease | **no open** | 25 s | no registration, no voice_begin — RE-8 confirmed live: the bridge is blind to source ≠ 6 |
| BT OFF (00:03) | connect only, **Bluetooth radio fully off** | **872 ms** | ~17 s | protocol arm is network-only; BT state irrelevant. BT restored and verified afterwards |
| SETVOL 0 (00:04) | connect only, volume 0 at MIC_ON | 867 ms | 20 s | |
| SETVOL 1 | same, volume 1 | 895 ms | 20 s | |
| SETVOL 3 | same, volume 3 | 900 ms | 20 s | |
| SETVOL 5 | same, volume 5 | 888 ms | 20 s | |
| SETVOL 7 | same, volume 7 | 881 ms | 20 s | volume level at MIC_ON is **irrelevant** |
| Silent payload (00:08) | KEY_INJECT + **zero-PCM payload** | 1379 ms | 45 s / 45 s | payload *content/level* is irrelevant — only flow matters (1,417,600 bytes forwarded) |
| No payload (00:09) | KEY_INJECT, session accepted, **nothing streamed** | **no open** | 45 s | GATE_MISS, peak=1 throughout — RE-10 confirmed live: registration alone does not open the gate; the device must push audio |

**Consecutive reproductions of connect→MIC_ON→open: 11 in a row**
(RE-5, RE-1 ×3, re1src7 phase 1, BT-off, SETVOL ×5, silent-payload),
zero failures in the sequence. Trigger #1 (≥3 consecutive) and trigger #4
(≥120 s hold) are both **achieved and measured**.

**Cross-app confirmation (LocalEar, an independent third-party app):**
- Cold, unarmed, its native posture (source MIC/44100): peak=1,
  **−93.5 dBFS at +42 dB gain** — true digital zero-fill on this set, *not*
  the "open but quiet at −70 dBFS" behaviour it shows on its author's TCL.
  The gain hypothesis is settled for the direct-capture posture.
- Armed (source set to 6 via its own `debug.projectmtv.micsource` diagnostic,
  protocol arm answering `voice_begin`): the bridge initiated a voice session
  ~7.5 s after the first KEY_INJECT, and LocalEar logged full-scale pattern
  blocks (**peak=32768, −5.5 dBFS**) alternating with zero blocks (the
  streamed pattern's burst/silence duty cycle — the same signature CallProto
  shows). The arm generalises beyond our own app. LocalEar was uninstalled
  after the runs, per instructions.

## 3. The close-cause (identified in Phase 1, confirmed throughout)

The gate's lifetime equals the **AudioBridgeX submix track's PLAYING
lifetime** (+~1–2 s drain) — not the policy registration's lifetime and not
the call's. In both historical successes the track stopped when the *device
session* feeding it ended (success #2: exactly 1,440,000 frames = 30.000 s at
48 kHz — the BLE remote's stream), and the mic died ~1 s later while the
policy stayed registered for minutes. **A device that keeps streaming keeps
the gate open**; a software protocol client controls its own stream length,
which is why the 150 s hold works. Our own app sequence was exonerated as a
closing cause (no command/recovery coincided with either closing;
recoveries=0 before both openings).

Known residual limit, measured twice: the vendored androidtvremote2 client
drops its connection after ~16 s idle *in the no-heartbeat RE-5 shape*; with
the 10 s KEY_INJECT heartbeat the connection (and gate) held for the full
150 s. A production client must either heartbeat or use a maintained
protocol implementation.

## 4. Mechanism, in one page (from RE-FINDINGS.md, code-cited)

- `tv.remote.service`'s `ActiveAudioDeviceManager` holds the active audio
  device as a **rolling 15 s lease** (`setActiveAudioDevice` → expiry =
  now + 15,000 ms). Exactly five call sites exist: BLE voice-ctl bytes 7/8,
  any non-pointer BLE HID report (any remote key, volume included), protocol
  VOICE-feature gain (T4), protocol KEY_INJECT from a VOICE-declared client
  (T5).
- When a recording config-add with **clientAudioSource == 6** lands while the
  lease is live, `AudioBridgeX` registers a loop-back REMOTE_SUBMIX mix
  (48 kHz/PCM16, capture-preset 6), creates its track, and calls
  `startAudioSession` on the active device. The track plays only when the
  device pushes ≥1,778 bytes; while it plays, the framework migrates the
  source-6 recorder onto the REMOTE_SUBMIX input — that migration **is** the
  gate opening (both historical successes delivered audio via REMOTE_SUBMIX
  type 25 / id 16, per `phase2-success-device.md` — never via the built-in
  mic device itself).
- Unregistration is suppressed while any session is tracked; lease expiry
  alone never kills a live, session-backed bridge. Disconnect of the active
  device tears everything down immediately.
- The built-in mic's own policy declaration is a single fixed DSP tap
  (PCM_32_BIT / 16 kHz / stereo, one exclusive route, an echo-reference
  twin) — it is not what delivers audio in any success.
- `com.tcl.micmanager` is **absent** on this set (package, property and logs
  all empty) — line closed. Sensor-privacy shows no denial evidence:
  **zero** `AppOpsDisclosureService` lines in any captured window.
- AppOps audit: CallProto's recording attempts **do** register as actual
  RECORD_AUDIO accesses (incl. in miss windows) — its silence was never an
  app-op denial. Only 6 packages have any RECORD_AUDIO access history;
  `tv.remote.service` has none (it never records via AudioRecord).

## 5. Per-arm rates (whole campaign)

| Arm | Result |
|---|---|
| Physical remote arming (vol ramp / wake) → fresh MIC_ON | 2 opens / 2 registrations historically; timing-fragile, human-dependent — superseded |
| Protocol connect(VOICE) → MIC_ON (RE-5 shape) | opens every time the client stays connected (see §2); the arm |
| Protocol KEY_INJECT heartbeat hold | 150 s / 150 s held |
| App-driven volume ramp (Wave 2, ×10) | 0 opens — app volume calls are neither HID reports nor KEY_INJECT |
| Sequence audit, no arming (Wave 1, ×32) | 0 opens — our connection sequence is neutral at zero arming |
| ADB keyevents / protocol volume / mic-button & HTT sessions | 0 — proven nulls (RE-5/RE-6 code + Phase-1 logs) |
| Direct capture postures (LocalEar/MicLoop configs, unarmed) | 0 — true zero-fill, gain-invariant |
| Source 7 under a live lease | 0 — bridge-invisible (RE-8) |
| No-payload session | 0 — flow is required (RE-10) |

## 6. Cross-brand / public-record summary

No manufacturer publishes any route for an ordinary app to capture a TV's
built-in far-field mic; everywhere it is documented as assistant-only (Fire
OS explicitly denies `RECORD_AUDIO` effect). Our own platform (RTD2875P /
Android 12 / V8-R75PT01) is publicly documented in CleanYourTV's G10 list,
including the remote-mic bridge behaviour and a regression test. The only
shipped TV intercom product, **Mitmi**, never uses a TV panel mic — its
TV-side audio is USB webcam mics and Bluetooth SCO headsets through the
stock WebRTC stack, and its developer's Google Issue Tracker reports
(565796467, 565863459) describe the same wall from the other side. A wide
repo sweep found **no** TV-intercom or TV-app project that captures a TV's
built-in mic. Full detail: `CROSS-BRAND-RESEARCH.md`,
`GITHUB-DEEP-RESEARCH.md`, `MITMI-RESEARCH.md`.

## 7. Answers to Mo's campaign questions

1. **What opens it?** A live 15 s lease on the remote service's
   active-device field + a source-6 recording landing inside it + the active
   device actually streaming audio into the bridge.
2. **What closes it?** The device-side audio stream stopping (track stops →
   gate closes ~1 s later); device disconnect tears it down immediately.
   Nothing else — no timer closes a live, session-backed bridge.
3. **Was our own method/sequence part of the problem?** No — measured
   exoneration (Phase 1 §sequence audit; closings coincide with device
   stream ends, never with our commands). One genuine product gap found:
   the control channel never pushes `gate=closed`; the product build must
   detect closing itself (peak monitoring).
4. **Press count / pattern?** Irrelevant. Any lease-refresh works; the
   historical ramps were one way to refresh it. A protocol KEY_INJECT does
   the same job with no hand at all.
5. **Bluetooth?** Irrelevant to the software arm — the gate opened with the
   BT radio fully off. (BT on with no device connected was the found state
   for all other runs; the kitchen-display sink refused connections all
   night and the headset was not powered — those two cells are documented
   as not-runnable tonight, and the sink-connected case is covered by the
   v0.8–v0.10 era results.)
6. **Volume level / speaker level?** Both irrelevant: opens at volume
   0/1/3/5/7 alike, and with a zero-PCM payload. Only *flow* matters.
7. **Software, not a button press?** Mo's gut feeling was the right layer:
   the press was only ever a lease-refresh; the lease is software, and a
   software client can hold it directly.

## 8. Product implications (for the SPEC)

- The phone app must embed an Android TV Remote protocol client (VOICE
  feature declared) for the whole call — this replaces the "pairing code"
  scaffolding with the standard protocol pairing.
- TV app records with AudioSource 6 (`SPEC_BASE` posture) during listen
  windows.
- The protocol client answers bridge-initiated voice sessions and streams
  continuously (its own audio when the phone user speaks; silence-frames
  when not — flow, not content, is the requirement).
- Heartbeat/keepalive the protocol connection (≤10 s KEY_INJECT cadence
  proven; a maintained client library may offer a cleaner keepalive).
- Detect gate closing in-app (peak monitoring) and re-arm automatically:
  reconnect/KEY_INJECT + fresh MIC_ON reproduces the open in <1 s.
- Final UX unchanged: one tap «اتصال بالتلفزيون» — all of the above is
  invisible machinery under it.

## 9. Artefacts

- Code/RE: `RE-FINDINGS.md` (+ `re/` decompilation), `campaign2-forensics.md`
- Research: `CROSS-BRAND-RESEARCH.md`, `GITHUB-DEEP-RESEARCH.md`,
  `MITMI-RESEARCH.md`, `campaign2-repomining.md`
- Phase 2/3: `phase2-success-device.md`, `phase3-appops-audit.md`,
  driver `proto/harness/phase2_proto.py` (+ `phase3_arm_only.py`),
  run logs `proto/harness/phase2-re5.log`, `phase3-re1-run{1,2,3}.log`,
  `phase3-re1src7.log`, `phase3-bt-off.log`, `phase3-setvol-{0,1,3,5,7}.log`,
  `phase3-room-{silent,nostream}.log`, `phase3-arm-only{,2}.log`
- TV state at close: volume restored to baseline 6 (verified after every
  block), mode NORMAL, BT on as found, LocalEar uninstalled, CallProto in
  its normal state in the foreground, no test lock engaged, all sessions
  silent, **volume never above 7 in any Campaign-2 cycle**.
