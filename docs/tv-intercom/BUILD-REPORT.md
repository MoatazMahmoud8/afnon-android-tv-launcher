# INTERCOM PRODUCT BUILD v1.0 — Coordinator Report (main build run)

**Night of Tue–Wed 22–23 Dec 2026. Status: BUILD PAUSED at the
architecture gate — a premise of the mandated Phase-1 design is falsified
by measurement. Nothing has been shown to Mo. TV left clean.**

## What I did before building

The Phase-1 design (BUILD-PLAN / CAMPAIGN2-REPORT §8) rests on one
assumption that the campaign never actually measured: that the TV app's
source-6 capture — the designated TV→phone audio leg — carries the TV
room (the kids). The campaign proved the gate *opens* and that *samples
flow*; every content check in its own artefacts pointed the other way
(the capture carried the streamed test pattern). Before spending the
build on it, I measured the content directly. Full evidence:
**`CONTENT-TEST.md`** (artefacts in `proto/harness/`: `content_test.py`,
`tone_only.py`, `analyze_content2.py`, `contentA/B.pcm`, `rec*.pcm`,
driver/logcat logs).

## The measurement (three runs, all tonight, volume ≤3 throughout)

1. **Run A** — protocol arm streaming the 440 Hz pattern; CallProto
   source-6 recording; 880 Hz tone bursts played on the TV speakers
   mid-capture. Capture = the pattern, full-scale, throughout. No
   separable 880 component.
2. **Run B** — same, payload = zero-PCM. Capture = **digital silence**
   (isolated click artefacts only). The 880 Hz tone, verifiably on the
   TV speakers for 15 s, left **zero trace** in the capture.
3. **E3** — while a source-6 recorder held the bridge open (in-run
   proof: its capture contains the pattern), a second recorder pinned
   to the Built-In Mic device recorded **peak=1 zero-fill for 2×25 s**,
   in both MIC-source and VOICE_RECOGNITION + preferred-device
   postures, with the speaker tone playing.

## Verdict

**The AudioBridgeX path delivers the active device's audio — with the
phone as protocol device, the TV app receives the phone's own streamed
audio. The TV's built-in mic gives apps nothing under every posture
ever tried (Phase 0 ×6, LocalEar, E3 ×2).** The mandated Phase-1
architecture therefore cannot produce a two-way call: Mo would hear his
own voice returned; the kids at the TV would be inaudible. Building it
as specified would fail the testers gate by construction, so I stopped
at the gate instead of building the wrong product. The campaign's
machinery itself is real and reusable — arming, 11 reproductions,
150 s hold, re-arm <1 s all stand; what fails is only the assumption
about *whose* audio the pipe carries. (This also retro-explains both
historical "successes": the active device was the BLE remote, a
mic-bearing device in the room, in Mo's hand.)

## Options for the TV→phone leg (for Mo's decision — not mine)

1. **BLE remote as the room mic via the bridge.** Mechanically proven
   (the two historical openings). Blockers: arming needs a physical
   remote press (Mo's standing requirement: nobody presses the remote);
   the one measured device stream ended at exactly 30.000 s; the remote
   mic is near-field, wherever the remote lies. Not viable as designed.
2. **A device at the TV acting as the room-mic client** (e.g. a spare
   Android phone on the TV stand running a mic-mode client): streams
   room audio to Mo's phone over the call channel; the bridge machinery
   is then unnecessary for this leg. No new hardware if a spare phone
   exists. Untested; needs Mo's appetite.
3. **USB mic on the TV.** The only app-accessible room-mic input ever
   verified on this set. **Recorded for completeness only — Mo has
   firmly rejected USB-mic purchases and ordered the topic not
   re-raised; this is not a recommendation.**
4. **Ship a one-way Phase 1** (Mo→TV hail/talk only; TV→phone leg
   deferred). A product change — Mo's call.

Phone→TV direction is NOT in question: two transports are proven
(call-socket PCM → TV speakers since v0.2; bridge payload → TV app at
full scale tonight).

## Recommendation

عبدو takes this finding + the option set to Mo before any further build
spend. The Java protocol-client port and both product apps should NOT
start until Mo picks the TV→phone source — the payload policy and half
the call design depend on it. If he picks (2) or (4), most of the
campaign machinery and the existing CallProto call channel carry over.

## Artefacts & TV state

- New tonight: `CONTENT-TEST.md`, this report, `proto/harness/
  content_test.py`, `tone_only.py`, `analyze_content2.py`, captures
  `contentA.pcm` / `contentB.pcm` / `rec1-p1.pcm` / `rec2-p1.pcm` /
  `rec2-p2.pcm` (+ driver/logcat logs), `proto/mictest3/` (test app
  source; the app itself was uninstalled after the run, verified).
- TV left clean: STREAM_MUSIC speaker volume = 6 (baseline, verified),
  Bluetooth on as found, no test lock engaged, MicTest3 removed
  (package + data dir verified gone), CallProto untouched in its
  normal state. All test audio at volume index 3; the pattern existed
  only inside the submix pipe.
- Minor open artefact (prototype harness only, not product): in runs
  A/B the CallProto drainer logged PLAY peak=32761 while fed an
  amp-9000 tone (E3 logged the correct 9000). Unexplained; immaterial
  to every verdict above, which rests on the captured PCM itself.
