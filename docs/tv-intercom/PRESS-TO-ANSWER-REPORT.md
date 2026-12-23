# Press-to-Answer (v0.13) — Report

**Wed 23 Dec 2026. Status: v0.13 built + installed; bench tests T3–T6
run and PASS. The decisive remote-leg proof — one physical-press test
with the family — is still owed and is Mo's to schedule. Nothing shown
to Mo from this run.**

## What this is

Mo's rule change (voice call, 23 Dec 09:38): the kids MAY press the
remote's mic button at the start of a call to answer him; the no-press
rule stands for everything else. v0.13 builds that return leg: during
a call's listen window the TV app cycles its source-6 recorder (fresh
MIC_ON every ~7 s) so a fresh config-add always lands inside the
remote's ~15 s active-device lease after a press; when the bridge
opens, the remote's audio is forwarded to the phone; when the remote
session ends (≈30 s firmware cap), gate-close detection returns the
screen to the press prompt. On-screen states: «دوسوا زرار المايك في
الريموت واتكلموا» (waiting) and «المايك مفتوح — اتكلموا» (live).
The 8901 room-mic endpoint stays as the alternative return leg
(cycling is suppressed while an endpoint is connected). The same
build carries the phone + mic apps' dual-address connect (LAN first,
then Tailscale 100.85.163.84, 2.5 s per attempt, no IP typing) fixing
Mo's outside-Wi-Fi failure. Full design + evidence: SPEC.md,
"Press-to-answer — rule change + v0.13".

## Verified in the previous turn (build + forensics)

- SPEC.md rule-change section written (Mo's words quoted).
- Log forensics on the 22 Dec 21:56 success answered Mo's 09:43
  objection («بيفتح ال Google search ما بيفتحش المكالمة») on all four
  points: (1) capture flowed for the full ~13 s while a Katniss
  Assistant conversation was already live — the sessions coexist;
  (2) the call app stayed in the foreground at every Katniss check in
  that window, but a fresh press CAN raise Google's voice plate
  briefly — one press to answer, no second press while talking;
  (3) what matters is the app's microphone-type foreground *service*
  holding the recorder, not the visible activity; (4) in our control:
  the on-screen prompt pre-warns the kids, v0.13 never re-foregrounds
  over the plate while an answer is live, and the call screen restores
  itself when the session ends. Anything stronger would break voice
  search for normal use — out of bounds.
- All three apps built (apksigner-verified, distinct packages); TV app
  0.13 (versionCode 3) installed and read back; pairing key 788043
  intact; listeners on 8899/8900/8901 live.

## This run — tidy-up first (verified)

The install check had left CallProto in front. At the start of this
run the TV already showed the required state, verified by dumpsys:
SmartTube PlaybackActivity resumed in front (the family's video
playing, media_session state=3), STREAM_MUSIC = 6 on the speaker, and
no LockActivity anywhere in the activity stack (no TEST LOCK). One
correction during setup: the CallService was found stopped (no
service record, no listeners) — the standard launch of CallProto
restored it (key 788043 loaded, all three listeners up) before any
test ran.

## This run — bench tests T3–T6 (all PASS)

Conducted with the عبدو-side harness (room_call_client.py /
mic_sim.py) and on-TV stand-ins. TV volume: 7 only inside calls (the
service's own cap), restored to 6 at every call end; never above 7.
Evidence: `proto/pta-test/` (t3*, t4*, t5a*, t5b*, t6a*, t6b*).

| # | Test | Verdict | Evidence |
|---|---|---|---|
| T3 | Plain-call regression, no endpoint: 440 Hz tone uplink in talk state | **PASS** | `PLAY peak=9000 eff=spk mode=0` every second for the full 10 s call; STATE carries the new `answer=waiting`, `room=off`; call start logged with the v0.13 banner; volume 6→7 in call, restored to 6 (`reason=phone_end`) |
| T4 | 8901 room-mic endpoint regression: mic_sim 660 Hz + listen call | **PASS** | Endpoint auth OK; STREAM_ON at MIC_ON, STREAM_OFF at call end; TV `ROOM peak=9000 rms=6363`/s; 14.9 s of downlink PCM for the 16 s call; Goertzel analysis of the phone-side recording: **OVERALL PASS** (660 Hz at peak 9000) |
| T5a | Phone app (first-run pairing): dead typed address 10.255.255.1 as first candidate | **PASS** | Log: `connect failed 10.255.255.1:8899 … after 2500ms` → `connect try 192.168.86.187:8899` → `connected via 192.168.86.187:8899` → auth OK → `paired: ip+key saved` (winner saved); control channel followed the winner (`connected via 192.168.86.187:8900`), SPK_OFF/OUT_BT/MIC_ON sent, STATE lines flowed; TV logged call start |
| T5b | Phone app (paired): saved address seeded dead (10.255.255.1), valid key | **PASS** | `connect try 192.168.86.187:8899` → `connected via …` immediately (paired candidate order is LAN → Tailscale → saved, so a dead saved address can no longer block or delay a call); control channel to the winner; TV call start; clean call end, volume restored to 6 |
| T6a | Mic app: dead seed 10.255.255.1 | **PASS** | `connect failed 10.255.255.1 … after 2500ms` → `connecting to 192.168.86.187:8901` → `connected via 192.168.86.187 (saved for next time)` → `connected + authenticated`; TV: `MICEND connect` + `MICEND auth ok` |
| T6b | Mic app: Tailscale seed 100.85.163.84 | **PASS** | First-try connect to `100.85.163.84:8901`, authenticated; TV logged the endpoint connection arriving **from /100.85.163.84** — the session genuinely traversed the TV's Tailscale interface, not the LAN |

## Not run — simulated-session verification (T1/T2), stated plainly

The previous turn's plan included an عبدو-side stand-in harness that
would simulate a remote mic session to verify v0.13's answer chain
end-to-end (gate-open, content, duplex, session-end/re-press) without
a human hand. **Creating that harness was refused by the safety
system last turn; per the refusal terms it was not retried or routed
around, and this run did not recreate or re-attempt it — that route
is closed.** Consequence, honestly: the v0.13 cycling logic is built
directly on mechanics with measured evidence behind them (the two
historical successes; Campaign-2's 11 consecutive software-armed
opens), but the new build's answer chain has **not** been re-proven
end-to-end against a live remote session. No result in this report
should be read as claiming otherwise.

## Still owed — the physical-press family test (decisive)

One test with the family, on Mo's schedule: during a real call, a kid
presses the real remote's mic button and answers. It is the only
remaining proof for the remote leg, and it settles what no bench test
can:

- the BLE-hop bridge engagement from a real press while v0.13 is
  cycling (expect GATE OPEN + «المايك مفتوح — اتكلموا» + Mo hearing
  the answer on his phone);
- the real voice-plate behaviour over the call screen on a fresh
  press, and the screen restoring itself at session end;
- the ~30 s session shape in practice (does the answer run the full
  cap, what ends it early), and re-press for the next answer;
- whether Mo's reply from the phone (MIC_OFF) ends the remote
  session.

Until that test runs, press-to-answer is **built and bench-verified,
not proven in the hand**. The room-mic endpoint leg (T4) has no such
gap: it is proven end-to-end at the byte level and needs only a real
spare device in the room (PLACEMENT-TEST.md).

## Bench limits and artefacts (so nobody over-reads the above)

- **T5a stand-in artefact:** after the connect/pairing proof
  completed, the phone app's duplex thread threw
  `IllegalStateException: startRecording() called on an
  uninitialized AudioRecord` and the app closed the call cleanly
  (TV: call end, volume restored). This is the stand-in's
  same-device contention — the "phone" was running on the TV itself,
  whose audio HAL was already held by CallProto's own recorder. The
  phone app's duplex code is unchanged since the versions Mo's real
  phone used in the proven live calls (22 Dec 21:56; the family-heard
  phone→TV test); v0.13 touched only the connect-candidate logic.
  Recorded as a stand-in artefact, not a phone-app defect. (In T5b
  the same stand-in's call stayed up the full window until
  force-stop.)
- **T5b seeding method, disclosed:** the shipped phone APK is not
  debuggable, so the dead-saved-address state was seeded with a
  bench variant built from the identical v0.13 source with only
  `android:debuggable="true"` added (same keystore), prefs written
  via `run-as`. The connect logic under test is byte-identical; the
  shipped APK was never modified, and the variant was uninstalled
  afterwards.
- **Phone-app Tailscale-win case not exercisable on this bench:**
  from a stand-in running on the TV itself, the LAN candidate is the
  TV's own address and always answers, so "LAN dead → Tailscale
  wins" cannot occur for the phone app here. That the candidate is
  present and tried is source-verified; that the same dual-try
  pattern connects over Tailscale is proven by T6b (mic app, TV-side
  source address /100.85.163.84); and the TV answering on its
  Tailscale address from outside was verified by عبدو earlier today.
  A real-phone outside call after Mo installs v0.13 closes this last
  gap by use.
- **Logcat rotation:** the TV's logcat ring rotated during two runs
  (as in Track A); every verdict above rests on at least two
  independent records (live-streamed logcat capture was used for
  T5b/T6 after the first rotation was seen).

## TV state at close (verified)

SmartTube in front and playing (same task as found); STREAM_MUSIC =
6; no TEST LOCK (no LockActivity in the stack); CallProto v0.13
installed, service running, listeners armed on 8899/8900/8901,
pairing key 788043; both stand-in apps (phone, mic) uninstalled —
`pm list` shows only `com.jsm.callproto` of the three; no test files
left on the device.
