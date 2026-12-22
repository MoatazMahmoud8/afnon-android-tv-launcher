# VOICE TEST — decisive human-voice run (23 Dec 2026, 00:42–00:44 AEST)

**Question (Mo's, before he decides the product's TV→phone leg):** with the
phone-side protocol client as the active device streaming **zero-PCM
(silence)**, does a human voice speaking in the room next to the TV appear in
(a) the source-6 bridge capture, or (b) a simultaneous recorder pinned to the
Built-In Mic device (id 12)?

**Answer: NO in both captures. The tone-test verdict (CONTENT-TEST.md
Runs A/B + E3) holds for a real human voice.**

## Method

Same evening, one 120 s window, both captures live simultaneously:

- **Arm:** Campaign-2 protocol arm exactly as proven — protocol client
  connects (VOICE declared) → KEY_INJECT → KEY_INJECT heartbeat every 10 s →
  bridge-initiated `remote_voice_begin` answered → **zero-PCM payload**
  streamed. Driver: `proto/harness/content_test.py --payload zero`.
- **Capture (a):** CallProto v0.11-c2.2, SPEC_BASE (source 6), SETVOL 3,
  MIC_ON at 00:41:51 — **GATE_OPEN latency 1967 ms**, 3,817,340 bytes
  forwarded over the full 120 s, MIC_OFF 00:43:51, clean disconnect,
  volume restored to 6 by CallProto (`reason=phone_end`).
- **Capture (b):** purpose-built variant of the E3 app (`proto/mictestV/`,
  package com.jsm.mictest3, installed for this run, uninstalled after):
  AudioRecord, MIC source, `setPreferredDevice(Built-In Mic id 12)` → true,
  routed-device readback = id 12 at start **and** end. Started 00:42:04,
  recorded 130 s (4,153,600 bytes) — covers the whole bridge window.
- **The voice:** on the "RECORDING NOW" signal (sent the instant both
  captures were verified recording), Mo spoke at normal voice next to the
  TV for ~10 s, remote untouched. TV volume never above test index 3
  during the run (SETVOL 3); nothing was played on the speakers.

One process note: a first attempt (00:40) missed the gate — the built-in-mic
recorder had been launched *before* the protocol arm, and no `voice_begin`
ever arrived (capture saved as `bridge-run1-gatemiss.pcm`). The run was
restarted in the proven order (arm first, recorder second) and the gate
opened in 1967 ms. Both attempts are preserved in this folder.

## Results (PCM analysis: `analyze_voice.py`)

### (a) Bridge capture — `bridge.pcm` (119.3 s, gate open, zero payload)
- 99.68 % of samples are in {−1, 0, +1}; global RMS 146 is entirely due to
  one artefact family: **23 identical ~6-sample full-scale bursts, spaced
  exactly 8,188 samples (0.512 s — the driver's voice-chunk cadence),
  all inside the first 12.54 s** — chunk-boundary transients of the
  zero-PCM loopback, deterministic and periodic, not audio.
- From t = 12.54 s to the end (~107 s, covering the whole talk period):
  **zero samples above |1|** — pure zero-fill class.
- Max speech-band (500/1000/2000 Hz) Goertzel amplitude anywhere: 7.68,
  constant across seconds 1–12 (the artefact), i.e. no speech-shaped
  energy anywhere in the window.
- **Verdict (a): no voice. With a silent payload the open bridge delivers
  silence; the room does not enter it.**

### (b) Built-in-mic capture — `builtin.pcm` (129.8 s, pinned to id 12)
- 2,076,800 samples; **peak = 1, RMS = 0.699, exactly 2 distinct sample
  values {0, −1}**; zero samples above |1| in the entire file; max
  speech-band Goertzel 0.01.
- The app's own live log agrees: PEAK5S = 1 in every 5 s window, all 130 s.
- **Verdict (b): pure digital zero-fill. The built-in mic delivered
  nothing — including while Mo was speaking next to the TV with the
  bridge open.**

## Conclusion

The human-voice version of the test changes nothing: on this set there is
**no software path by which TV-room audio reaches an app** — not through
the AudioBridgeX pipe (which carries only the active device's own stream)
and not through the built-in mic device (which zero-fills every app
recorder, in every posture tried: Phase 0 ×6, LocalEar, E3 ×2, and now
this run). The product's TV→phone leg must therefore be sourced from
something other than the TV's own microphone. The option set is unchanged
from BUILD-REPORT.md (spare device at the TV as room-mic client, or a
one-way Phase 1) — the choice is Mo's.

## Artefacts (this folder)

`bridge.pcm` / `builtin.pcm` (the two captures), `driver.log` (arm +
CallProto control log, SUMMARY gate_open=true), `logcat-extract.txt`
(MicTestV + CallProto lines for the window), `analyze_voice.py`,
`bridge-run1-gatemiss.pcm` + `driver-run1-gatemiss.log` (the aborted first
attempt). Full 44 MB logcat retained locally only.

## TV state after

Test app uninstalled (package + data dir verified gone), CallProto
untouched in its normal state, STREAM_MUSIC speaker volume = 6 verified,
no test lock was engaged at any point in this run.
