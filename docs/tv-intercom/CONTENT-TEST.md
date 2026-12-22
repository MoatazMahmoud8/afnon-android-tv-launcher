# CONTENT TEST — what does the source-6 capture actually contain?
**23 Dec 2026, 00:22–00:25 AEST. Build v1.0 architecture decider.**

## Method
Protocol arm exactly as Campaign 2 (connect VOICE → KEY_INJECT → heartbeat
10 s → answer bridge `remote_voice_begin` → stream payload). CallProto
(v0.11-c2.2) call in parallel: SPEC_BASE, SETVOL 3, OUT_SPK, SPK_ON,
MIC_ON. The call client feeds **880 Hz bursts** (300 ms on/off, amp 9000,
16 kHz) on the call audio socket during capture seconds ~12–27; CallProto
plays them on the TV speakers (PLAY log: eff=spk, routed=Smart TV,
non-zero peaks exactly in the tone window). All forwarded capture saved
and analysed (per-100 ms Goertzel at 440/880 Hz + sample inspection).
Driver: `proto/harness/content_test.py`; analysis:
`proto/harness/analyze_content2.py`.

## Run A — payload = 440 Hz pattern (`contentA.pcm`, GATE_OPEN 853 ms)
Capture is dense, full-scale (peaks pinned 32768, rms ~10k) and 440-rich
throughout (Goertzel-440 up to 19.5 vs a 2.2 click floor): **the capture
carries the streamed pattern**. Goertzel-880 never rises above the
constant click floor (2.158) — no separable 880 component during the
speaker-tone window.

## Run B — payload = zero-PCM (`contentB.pcm`, GATE_OPEN 1689 ms)
Capture is **digital silence**: ~12 samples/sec above 1000, 2–3 isolated
full-scale samples/sec (click artefacts; they produce the constant
Goertzel floor 2.218/2.158 at every frequency). Sample dumps show pure
zeros. The 880 Hz speaker tone — verifiably playing on the TV speakers
for 15 s (PLAY windows, eff=spk) — **leaves no trace whatsoever in the
capture**.

## Verdict (measured, decisive for the mandated product configuration)
**The source-6 / REMOTE_SUBMIX capture contains ONLY the active protocol
device's streamed payload. The TV's built-in mic and room audio do not
enter it.** With the phone as the protocol device (BUILD-PLAN Phase 1),
the TV app would receive the phone's own audio back — the kids at the TV
cannot be heard through this path. This matches the code (RE-FINDINGS:
the bridge is a loop-back of the device session's sink; the built-in mic
has exactly one dedicated route, to its own DSP sink, unreachable from
the submix) and all prior evidence (Phase-0 zero-fill; LocalEar cold
−93.5 dBFS; both historical successes had the BLE remote — a mic-bearing
device in the room — as the active device).

## E3 — dual-recorder test (23 Dec 2026, 00:28–00:29 AEST) — RESULT: NO

Test app `com.jsm.mictest3` (built for this test, run once, uninstalled,
deletion verified). While rec1 (source 6, default device) held the bridge
open — proven in-run: rec1-p1.pcm contains the streamed pattern (96,976
samples >1000, peak 32768) and the arm log shows voice_begin accepted at
00:28:34 with pattern streaming — a second recorder pinned to the
Built-In Mic (id 12, type 15, addr "bottom"; setPreferredDevice → true;
getRoutedDevice at start = id 12) recorded, in two 25 s phases, while an
880 Hz tone played on the TV speakers (CallProto PLAY peak=9000,
eff=spk, exactly in-window):

- Phase 1 — rec2 = MIC source + preferred built-in mic: **pure zero-fill,
  peak=1, all 24.8 s** (rec2-p1.pcm).
- Phase 2 — rec2 = VOICE_RECOGNITION + preferred built-in mic: **pure
  zero-fill, peak=1, all 25.0 s** (rec2-p2.pcm).

**The built-in mic delivers nothing to any app posture, even with the
bridge live.** There is no software source for TV-room audio on this set:
the TV→phone leg cannot be built on the built-in mic. Full coordinator
assessment and the option set: `BUILD-REPORT.md`.
