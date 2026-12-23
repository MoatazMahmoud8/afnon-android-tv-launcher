# Two-way TV Intercom — Build Spec

Mo's decisions, relayed from his voice call 22 Dec 2026. Status: Phase 0 (local
feasibility tests) in progress; no build authorised yet.

## Goal

A live **two-way, full-duplex** call between Mo's phone and the TCL TV
(Hall TV): Mo — out of the house or in another room — speaks, his voice comes
out of the TV speakers, and the kids answer him at the same time from the TV
side. NOT walkie-talkie, NOT push-to-talk, NOT broadcast.

## Safety gates (Mo's top condition — before anything else)

- Pairing with a private key + QR.
- Whitelist: Mo's phone and Sahar's phone only.
- No incoming ports, no port forwarding.
- WebRTC DTLS-SRTP encryption.
- Mic is closed by default; it opens only inside an authenticated call, with a
  ring and a red banner on screen.
- The Back button ends the call immediately.
- If a rendezvous/TURN server is needed, it will be a small service on Mo's
  own hosting (existing Railway account), not a third party. Later phase.

## Call sequence requirement (Mo, 22 Dec 2026)

1. The call starts only from Mo's authenticated phone.
2. The TV wakes if it is off, and Afnon raises STREAM_MUSIC to a fixed high
   call-out level (conceptually like the adhan wake volume) regardless of the
   current volume — even if it is low.
3. A call-out ring + Mo's voice calling out plays loud, so the kids hear him
   from other rooms.
4. When the kids arrive and press confirm / start talking, the mic opens, the
   two-way conversation begins, and the volume returns to a normal
   conversation level.
5. When the call ends, volume and state return to exactly what they were
   before the call (the same restore logic as Afnon's CallRestore).

Open parameter: the exact call-out volume level is to be set and tested with
Mo (the adhan wake level 3 is a wake-from-quiet level, not a call-the-kids
level — do not reuse the number blindly).

## Phase 0 — local mic test (22 Dec 2026)

- Standalone test app `com.jsm.mictest0` (built locally, touches nothing of
  Afnon's settings/prefs, no network connection): records 5 s via AudioRecord,
  plays it back on the TV speakers, recording deleted right after the test.
- TV audio policy confirms an input device named **TV Remote Mic** exists.
- Attempt 1: app flow ran end-to-end but captured silence (peak≈1 on both
  VOICE_RECOGNITION and MIC sources) — the remote mic only streams while its
  button is held, and the speaking window was missed.
- Attempt 2: pending Mo's «جاهز» — he sits on the couch, remote in hand, and
  holds the mic button for the full 5 s while speaking.

## Listening mode (Mo, 22 Dec 2026 — second option in the same feature)

Mo wants a second mode besides the call: **listening mode**. He opens it from
his phone and hears what the kids are saying at the TV — hears them even if
they are far from the TV — and stays listening until they speak. It must not
disturb them and must not interrupt anything they are watching: the video
keeps playing, and Mo's own voice never comes out on the TV in this mode.

### Design notes (from the relaying Muse, for the build team)

1. This mode needs a real room mic. The remote mic only picks up whoever is
   holding it, up close; kids who are far from the TV and not holding the
   remote will not be heard. This favours a USB mic / webcam mic on top of
   the TV, or a mic near the couch, as the primary path for listening mode.
   The Phase 0 test must distinguish the two cases: (a) remote mic held and
   spoken into (the intercom case), (b) room speech with nobody holding the
   remote (the listening case).
2. A room mic will pick up the TV's own sound — echo cancellation is
   required, plus a feedback test while they watch SmartTube at normal
   volume.
3. Reconciling with Mo's safety gates: listening must not stop the viewing
   and must not play Mo's voice, BUT a small persistent mic indicator in a
   corner of the screen stays visible the whole time the mic is open (Mo's
   own safety condition from the first call), and the Back button closes it
   immediately.

### Phase 0 result (22 Dec 2026, measured)

- The one completed run (Mo followed the on-screen steps): **digital silence
  on both sources** — VOICE_RECOGNITION peak=1, final RESULT peak=1, rms=0
  (scale max 32767; couch speech would read in the thousands). Playback on the
  TV speakers played silence — nothing to judge for clarity.
- Cleanup verified: test app uninstalled (Success), package path empty,
  `/data/data/com.jsm.mictest0` gone ("No such file or directory"), nothing in
  shared storage. The recording is deleted, verified. Afnon untouched.
- **Decided:** listening mode via the remote mic is ruled out — the remote mic
  streams only while its button is held, and no non-button audio was observed.
  Listening mode goes the USB / room-mic path.
- **Not yet decided:** the call path via remote mic. One variable was
  uncontrolled in the run — whether the button was actually held during the
  exact 5-second windows (on-screen text said "press"; cueing ran through a
  relay). A decisive re-run needs: Mo confirmed ready first, button held for
  the full window. If that also returns peak≈0, the remote mic is out for
  regular apps entirely and both modes go USB-mic.

### Phase 0 FINAL verdict (22 Dec 2026)

Attempt 3 ran under fully controlled conditions (Mo confirmed ready, eyes on
the TV, mic button held for the whole window, normal voice from the couch) with
the log captured live: **peak=1, rms=0 on both sources again** — digital
silence. (Attempt 2's numbers were lost to TV log-buffer rotation; attempt 3
is the decider.)

**Conclusion: the TCL remote mic delivers no audio to regular apps via
AudioRecord on this TV/firmware, even with the button held.** Its stream is
reserved for the system voice-interaction path. The remote mic is therefore
out for BOTH the call path and listening mode. The TV-side audio input for
this feature will be a **USB mic / webcam mic on the TV** — which also solves
the room-pickup problem for listening mode (echo cancellation + feedback
testing still required). Test app uninstalled afterwards; deletion verified
(package and data dir gone, nothing in shared storage). Afnon untouched.

### CORRECTION (22 Dec 2026, minutes later) — verdict suspended

Mo himself found the cause: when he pressed the remote's mic button, the TV
showed the **"Pair Your Remote"** screen and he pressed Back out of it. TV-side
check confirms: the remote is a **TCL RC833A** BLE voice remote, present in the
TV's bonded list (BT_RC833A_B2) with Bluetooth on — but its **live Bluetooth
link was down** during all attempts. The remote is hybrid: buttons work over
IR, the mic works only over Bluetooth. The silence is fully explained by the
dead link, so the "remote mic reserved for the system path" conclusion above
is **withdrawn pending a retest with the remote actually connected**.
Re-pairing step (TCL official support, for this remote): stand within ~1 m,
**press and hold HOME + OK together** until the pairing animation shows and
the TV confirms pairing. Retest fires on Mo's «جاهز» after pairing.

### Attempt 4 (22 Dec 2026) — best-instrumented, still no live mic link

App v2 (15 s on-screen countdown) was screenshot-verified visible in front of
Mo; numbers captured live: **peak=1, rms=0 again**. But the audio HAL log
during the exact record window shows it querying **BT_MIC_CONNECTION_STATE**
and getting an **empty value** — the Bluetooth mic was not connected at the
record moment. Bluetooth Connection Events confirm: the remote connected at
14:50:40–48 and its LE link dropped ~278 s later (~14:55:19), about 40 s
before the 14:56 record windows; no new connection event during the run.

State of knowledge: **no attempt yet has run with the BT mic actually
connected**, so the remote-mic question remains open. The platform does have
a BT-mic audio path (the HAL exposes BT_MIC_CONNECTION_STATE), which is
encouraging. Gate for the decisive attempt: Mo re-pairs with HOME + OK
(TCL official), then the test must fire immediately while the link is fresh
(observed link lifetime ≈ 4–5 min). Test app uninstalled after the attempt;
deletion verified as before.

### Attempt 5 + Mo's voice-search evidence (22 Dec 2026)

Mo photographed the TV at 14:57: **SmartTube voice search worked** — it
recognised his spoken word ("another"). So the remote mic hardware + BT path
+ system recogniser routing are functional when he drives it from the remote.

Attempt 5 was fired immediately after the photo (before the link could drop)
but still measured **peak=1, rms=0**, with BT_MIC_CONNECTION_STATE again empty
during the record windows (14:57:31/37) — and Mo had not been cued to hold
the mic button during those exact seconds (launched opportunistically).
Still missing: one run with ALL conditions verified at once — app in front,
countdown watched, button held and speaking through the whole window. That
run is the decider: capture → remote path lives; silence while the same press
drives voice search → the remote mic feeds only the system recogniser, and
the design goes USB mic. App + recording deleted and verified as before.

### Attempt 6 + PHASE 0 FINAL VERDICT (22 Dec 2026)

Attempt 6 ran with every condition controlled: Mo confirmed he had paired,
the test app was verified as the ResumedActivity (foreground), he held the
mic button and spoke through the window, numbers captured live:
**peak=1, rms=0 on both sources**, and BT_MIC_CONNECTION_STATE still read
empty in the audio HAL during recording.

**Verdict (decisive): the remote mic cannot feed a regular app on this TV.**
Its audio travels a dedicated path to the system voice-search recogniser
only — proven working by Mo's own voice search — and never becomes an
AudioRecord input, under any condition tested across six attempts (paired or
not, foreground or background, button held or not). The only other system
route (SpeechRecognizer) yields text, not a live audio stream, so it cannot
carry a call.

**Design consequence:** the TV-side microphone for BOTH the call and
listening modes is a **USB mic / webcam mic on the TV**. Phase 1's first test:
plug in a USB mic and re-run this same test app (a USB mic appears as a
normal AudioRecord input). Test app uninstalled after attempt 6; deletion
verified (package + data dir gone, nothing in shared storage). Afnon
untouched throughout.

### Visual proof (22 Dec 2026, Mo's photo of attempt 6)

Mo photographed the TV mid-attempt-6: the test app's recording screen
("بنسجّل دلوقتي") is visible **with the Google Assistant UI overlaid on top**
("Ask me a question, or try a suggestion"). His mic-button press summoned
Assistant over the recording app — the voice went to the system search
session, exactly as Mo himself put it in the call ("الصوت رايح لل search").
This is the mechanism behind every silent attempt, photographed. Photo:
`~/workspace/user/files/1cfcee8f-5b87-469f-bdf7-9cfb778ffa3d_244_cyep.jpg`.
Remote-mic case closed for good; USB mic is the path.

## Direction decision (Mo, 22 Dec 2026) — we build our own Meet

Mo's words: «ولا نعمل حاجة زي Google Meet — احنا اللي نعملها» — we build our
own call system, like Meet in concept, with no Google Meet (discontinued on
Android TV anyway) and no external accounts.

- **Remote-mic attempts stop here.** It is no longer the blocker or the path.
  The TV-side audio input (and camera, if enabled) is a **USB mic / camera
  with mic on top of the TV**, for both modes: the call and listening mode.
- Everything agreed earlier stands unchanged: the safety gates (QR pairing,
  two-phone whitelist, no port forwarding, mic closed by default, persistent
  mic indicator, Back ends instantly, negative tests that must fail), the
  call-out sequence with the volume raise, listening mode without
  interrupting viewing, and production signalling on Mo's own Railway
  service.

### Architecture

**TV side — inside Afnon (`tv.afnon.home`):**
- Intercom module: WebRTC peer, audio-first (DTLS-SRTP). Video is an optional
  later step if a camera is fitted.
- Capture: USB UAC microphone / UVC camera-with-mic via Android's standard
  audio/camera stack (appears as a normal input device — unlike the remote
  mic).
- Call UI: full-screen call screen with the red banner + persistent mic
  indicator; Back ends the call instantly; CallRestore-style state restore
  (volume + prior activity) when the call ends.
- Call-out sequence as specified (wake → raise STREAM_MUSIC to the call-out
  level → ring + Mo's voice → kids confirm → normal conversation level).
- Pairing/whitelist enforcement on every inbound connection attempt.

**Phone side — small companion app (Mo's + Sahar's phones only):**
- Call screen + listening-mode toggle; QR pairing against the TV; holds the
  private key from pairing; no account, no third-party service.

**Signalling / TURN:**
- Trial: LAN / Tailscale only — phone and TV reach each other directly on
  the home network or the tailnet; WebRTC media flows peer-to-peer, no
  public server involved.
- Production: a small signalling service on Mo's own Railway. Open point to
  settle at that phase: TURN (coturn) needs UDP, which Railway does not
  serve well — decide then from trial evidence (many cases work STUN-only;
  the tailnet path is the fallback). No third-party calling service either
  way.

### Build order

1. **Phase 1 gate:** verify a USB mic with the existing MicTest0 app (plug
   in → it appears as a normal AudioRecord input → record/playback test).
2. LAN-only WebRTC audio call, TV ↔ phone, with the safety gates on.
3. Call-out sequence + listening mode on top of the working call.
4. Negative safety tests (unpaired device, wrong key, mic-before-auth) —
   all must fail closed.
5. Production signalling on Railway; TURN decision from trial evidence.

### Attempt 7 (22 Dec 2026, at Mo's own request)

Mo asked for one more test regardless of the build decision. Same result:
peak=1, rms=0 on both sources, BT_MIC_CONNECTION_STATE empty during the
window even with the remote's link up for buttons. Seven attempts, identical
outcome. The remote mic's audio simply never enters the app-facing audio
input path on this TV. Remote-mic line closed permanently; the build
proceeds on the USB mic. App + recording deleted and verified as before.

### Audio output (Mo, 22 Dec 2026 — confirmation for the record)

Call and call-out audio output is the **TV's own speakers** — no additional
speakers are needed and none will be bought. The only missing hardware is
the input side (USB mic / camera with mic). The shopping shortlist is
input-only by design.

### Audio output choice + Bluetooth headset test (Mo, 22 Dec 2026)

Mo amended the output decision: call audio output must be **his choice** —
TV speakers or the Bluetooth headset — and he wanted the headset's mic as
the input. (This supersedes the "TV speakers only" note above.)

He paired his Bluetooth headset to the TV and the test ran immediately
(attempt 8). Result: **peak=1, rms=0** again — and the platform reason is
now fully visible in `dumpsys media.audio_policy`: the TV's input list is
Built-In Mic, Remote Submix In, TV Remote Mic, Echo Reference, Wired
Headset Mic, **USB Device In, USB Headset In**, BT A2DP In. **There is no
Bluetooth HFP/SCO input device at all** — Bluetooth on this TV is A2DP
only (playback), which carries no microphone channel. So:

- **Headset as mic: impossible on this TV** — no BT mic input exists for
  any app, regardless of pairing. Same wall as the remote mic.
- **Output choice: fully possible** — A2DP output to the headset exists;
  the call can let Mo pick TV speakers or the headset for listening.
- The input stays **USB** — and the policy confirms USB Device In / USB
  Headset In exist, so the USB path is platform-supported; only the
  Phase 1 plug-in test remains.

App + recording deleted and verified after the test, as usual.

### Attempt 9 — BREAKTHROUGH, source to isolate (22 Dec 2026)

At Mo's explicit request, the test ran again with his Bluetooth headset
(Sony WH-CH520) paired. Pre-test verification: the headset is connected as
**A2DP only** (HEADSET profile policy = -1), no BT input device exists, and
BT_MIC_CONNECTION_STATE stayed empty during the window — yet for the first
time in nine attempts the app recorded **real audio: peak=22462, rms=2322**
(healthy speech level; playback played it back).

By elimination the source is neither the headset mic nor the remote mic.
The only remaining candidate in the TV's input list is the **Built-In Mic**
(the TV's own far-field microphone). Why it was silent in attempts 1–8 and
alive now is unproven (input routing may have shifted when the A2DP device
connected, or a mic switch/setting changed while Mo handled the TV).

**Decisive isolation test (Mo's call):** one short run with the headset
fully disconnected, Mo in the same spot speaking the same way. If capture
persists, the built-in mic is a confirmed working room input — which would
remove the USB purchase for both modes. App + recording deleted and
verified after attempt 9, as usual.

### Attempt 10 + PHASE 0 OFFICIALLY CLOSED (22 Dec 2026)

Attempt 10 was ordered as the isolation round, but the A2DP state machine
showed the WH-CH520 **still CONNECTED before and after the window** — so it
is NOT an isolation round and is not counted as one. Its result was silence
(peak=1, rms=0) under otherwise-similar conditions to attempt 9's success.

**Phase 0 final documented position:**
- Remote mic: NO — feeds only the system voice-search recogniser (7
  attempts; log proof; Mo's own voice-search photo).
- Bluetooth headset mic: NO input exists — A2DP only (HEADSET profile -1;
  no BT input device in the audio policy).
- **Built-in mic: captured real speech once** at a healthy level
  (peak=22462, rms=2322; log-routed to `[builtinmic]`,
  AUDIO_DEVICE_IN_BUILTIN_MIC @ "bottom"; Mo heard himself on playback) —
  but did NOT reproduce in attempt 10. State-dependent; mechanism
  unresolved. Promising, not yet reliable.
- USB mic: platform-supported (USB Device In / USB Headset In present in
  the policy), untested — the fallback.

**Phase 1 (Mo: «نخش على اللي بعده»):** the real test is a two-way call
prototype on LAN/Tailscale using the built-in mic — no waiting for a USB
purchase. The prototype uses a communication-grade audio session
(MODE_IN_COMMUNICATION / VOICE_COMMUNICATION — the call path, with the
policy's Echo Reference available for AEC), which is a different path from
the test app's plain recording and the most likely to keep the far-field
mic armed. Safety gates apply from the first prototype: pairing key +
whitelist, on-screen mic indicator, Back ends instantly. If the built-in
mic fails in a real call, plug in a USB mic from the shortlist and repeat
the same prototype. Phase 0 is closed; no more 5-second recording tests.

### Phase 1 prototype v0 built (22 Dec 2026)

Built with the proven manual pipeline (`~/workspace/tv-intercom/proto/`):
- **TV app** `com.jsm.callproto` — installed on the TV. Sets
  MODE_IN_COMMUNICATION, VOICE_COMMUNICATION capture, TCP server on :8899,
  6-digit pairing key shown on screen, duplex PCM pipe, per-second mic
  level logging, red MIC LIVE banner, Back ends. Afnon untouched.
- **Phone app** `com.jsm.callprotophone` — APK built
  (`proto/phone/callproto-phone.apk`); Mo sideloads it.
- Transport for v0 is a plain LAN socket pipe behind the pairing key —
  WebRTC/DTLS-SRTP is the next transport step, not yet built.

Verified: in comm mode the recorder routes to the built-in mic by name
(HAL: `[builtinmic] create audio stream (AUDIO_DEVICE_IN_BUILTIN_MIC),
src=7`; getRoutedDevice = "Smart TV"/TYPE_BUILTIN_MIC).
First self-test (speaker→mic tone loopback) captured silence (peak=1) —
confounded: the WH-CH520 was still A2DP-connected (tone may have routed
to the headset) and comm-mode AEC can suppress a steady tone. Open
question to Mo: did he hear the ~15:13 tone, and from where? The live
two-way call (phone app → pairing code → speak from the couch) is the
decider for the built-in mic in a real call.

### Attempt 11 — Mo's shared-channel hypothesis, tested (22 Dec 2026)

At Mo's explicit request (post-Phase-0): headset verified A2DP-CONNECTED
before the window, Mo speaking into the headset mic, no remote button.
Result: **peak=1, rms=0**. The log answers his hypothesis directly: the HAL
wrote "BT MIC NOT CONNECTED" and opened **[builtinmic]
(AUDIO_DEVICE_IN_BUILTIN_MIC)** for both takes (src=6, then src=1). No
Bluetooth input channel exists to share. The headset's presence also does
not explain attempt 9 (connected in 8/10/11 — all silent). The built-in
mic's gate opened exactly once today (~15:06, shortly after Mo's active
voice-search/pairing period — a correlation, not a proven mechanism).
App + recording deleted and verified.

### Attempt 12 — built-in mic captured again (22 Dec 2026)

Same conditions as 11 (headset A2DP-connected, Mo speaking into the
headset mic, no remote button). **Captured: peak=22142, rms=1276** on
take 1 (VOICE_RECOGNITION). HAL documented the source again:
"BT MIC NOT CONNECTED" + input stream on **[builtinmic]
(AUDIO_DEVICE_IN_BUILTIN_MIC)** — Mo's voice reached the TV's built-in
mic across the room; the headset mic contributed nothing.

Built-in mic tally via short recordings: captured in attempts 9 and 12,
silent in 10 and 11 — its gate opens intermittently, and 5-second windows
make speech timing decisive. Short tests have yielded all they can; the
live call prototype (continuous stream, per-second levels) is the proper
instrument. Also settled: Mo heard the CallProto self-test tone **in the
headset**, confirming that tone routed to A2DP — the silent loopback was
expected and is not a verdict on the mic. App + recording deleted and
verified.

### First live two-way prototype call (22 Dec 2026)

v0 (MODE_IN_COMMUNICATION + VOICE_COMMUNICATION): connected fine but the
TV mic stayed at peak=1 for all 38 seconds. **v0.1** (NORMAL mode +
VOICE_RECOGNITION — the configuration that captured in attempts 9/12,
plus PLAY level logging):

- Three attempts with the old pairing code were rejected ("bad key" —
  the gate works); the fourth (new code) connected at 15:22:59.
- **TV → phone: WORKS, measured.** Mic silent ~20 s, then the gate opened:
  15:23:19 peak=13247/rms=1593, 15:23:20 peak=24002/rms=5850, until the
  call ended at 15:23:21. Mo heard himself from the phone — that was the
  room audio arriving live.
- **Phone → TV: measured silence (PLAY peak=0 throughout)** — almost
  certainly because Mo's phone mic was busy with his concurrent voice call
  to the assistant. Retest requires the phone not to be in another call.
- Design note: the built-in mic's gate took ~20 s to open this time
  (instant in attempt 12) — warm-up variability must be designed for.
- Outside-home: the prototype already answers on the TV's Tailscale IP,
  so the same build works off-LAN over WireGuard as an interim;
  production remains Railway signalling + WebRTC DTLS-SRTP (+TURN), no
  port forwarding.

## Final UX requirement — one button, everything else automatic (Mo, 22 Dec 2026)

Mo's question: «هل ده هيبقى Automatic ولا كل مرة أحب أتكلم لازم أدوس الأول
على اتصال؟» — Recorded as a FINAL requirement:

- Pairing codes, IP addresses and manual steps in the prototype are
  **test-phase scaffolding only**. They never appear in the product.
- **Pairing happens exactly once**: QR + private key, saved on the phone
  and on the TV (whitelist = Mo's phone + Sahar's phone).
- After that, Mo presses **one single button** in the phone app
  («اتصال بالتلفزيون») and everything else is automatic, in the agreed
  order: the TV wakes if it is off → the call-out rings at the fixed high
  level (hail sequence) → the kids confirm at the TV → the mic opens with
  its on-screen indicator → two-way conversation starts → on hang-up,
  volume and state restore exactly to pre-call.
- **No codes, no typed addresses, ever again** after the one-time pairing.
- The TV side is an **always-ready background service inside Afnon**
  (like Afnon itself today) — nothing to open or prepare on the TV.
- This requirement sits on top of the production plan unchanged:
  Railway signalling + WebRTC (DTLS-SRTP), in the same build order.

### Clean retest — phone → TV proven; prototype audio gate CLOSED (22 Dec 2026)

Retest at ~15:26 with Mo's phone free (not in another call): connection
15:26:49–15:27:04. **PLAY measured real speech arriving**: 14 per-second
samples in a talk/pause pattern — peaks 18955, 12742, 16752, 12290,
7318, 5608, 5644, 4568 with quiet seconds between; max ≈58% of full
scale; the AudioTrack was created and consumed in real time.
**CORRECTION (Mo, 15:28): he did NOT hear his voice from the TV
speakers in this call.** Arrival + rendering are proven; audibility is
NOT (candidates: TV volume baseline 13/100; BT headset possibly still
connected then — disconnected later; ducking under the family video).
And the TV mic stayed 0 for the whole 15 s, so TV→phone was silent in
this call. **Gate status, corrected: TV→phone proven measured + heard
(15:22 call); phone→TV proven measured-arrival only — audibility awaits
the decider test** (60 s+ call, phone free, TV test volume raised by
عبدو beforehand and restored after, headset verified disconnected,
CallProto brought to front first).

Standing caveat: in this 15 s call the TV mic itself stayed at 0 — the
known gate warm-up variability (the previous call took ~20 s to open).
Production must design for the warm-up; the USB mic remains the
reliability fallback if the variability proves unacceptable in longer
trials.

### Background-mic diagnosis + v0.2 foreground service (22 Dec 2026)

Mo ran several more calls (~15:32–15:34) and again heard nothing from
the TV. Log table: calls of ~20 s / ~32 s / ~8 s — **MIC max = 0 in every
sample of every call** (18/18, 29/29, 7/7), PLAY strong (max 26204–
28718). State during those calls: CallProto in the **background**
(SmartTube playing), TV volume at the family's own level (speaker index
7/100 — عبدو's promised raise to 40 never happened because the calls
came without a "starting now" signal; owned), headset disconnected.

Pattern across the whole day: **every successful capture (attempts 9,
12, the 15:22 call) had the test app in the foreground; every
backgrounded call delivered hard zeros.** That is Android's background
mic silencing for apps without a foreground service — not the gate's
warm-up (which, in the foreground, opened after ~20 s).

**v0.2 built + installed same evening**: the call engine moved into
`CallService`, a **microphone-type foreground service** (verified
isForeground=true, listening on 8899). The service also owns call volume:
saves STREAM_MUSIC at call start, sets 40/100, restores at call end
(CallRestore behaviour) — no manual prep needed before a test. New
pairing code on the v0.2 launch: 436848. Proof of the fix = MIC numbers
in the next call, background or not.

### v0.2 first call (22 Dec 2026, 15:40) — one direction closed, one hypothesis

Call 15:40:01–15:40:35 (~34 s), Mo in another room:
- **Volume automation verified**: log "call start: volume 7 -> 40",
  "call end: volume restored to 7". The family heard Mo well —
  **phone→TV is now proven by ear + measurement. Direction closed.**
- **MIC: gate never opened** — 32 samples, all peak=1/rms=0. But the
  signature changed from hard **0** (backgrounded calls) back to **1**:
  the foreground service removed the background zeroing; the far-field
  gate itself still did not open in 34 s. The stream sent to the phone
  was that measured silence (socket writes flowed the whole call), so
  the phone side was not the blocker.
- **New hypothesis (labelled as such): the gate opens only while the
  TV's own speakers are quiet.** It fits: the 15:22 success was the one
  call where the speakers were silent (his phone sent nothing then);
  attempts 9/12 recorded during quiet windows; this call had his voice
  playing at volume 40 throughout and the gate stayed shut. (Attempt 10
  remains a partial outlier — A2DP connected, speakers quiet, silent.)
- **Decider micro-test**: reconnect, Mo stays silent ~45 s (PLAY≈0)
  while the kids talk at the TV. Gate opens → design must use real AEC
  (VOICE_COMMUNICATION) or go USB; gate stays shut even in quiet → the
  built-in path is too unreliable and USB becomes the route.

**Correction recorded (Mo, 15:41):** during the 15:40 v0.2 call his
voice call with the assistant was **already closed** — the "concurrent
call holds the phone's audio path" hypothesis is dead from his side too,
for both directions. It agrees with the log diagnosis: the TV→phone
silence was in the data at the source (peak=1 measured at the TV before
sending). The earlier 15:20 call's PLAY=0 keeps its own explanation
unknown — do not reuse the concurrent-call theory for it either without
new evidence; the phone-side capture in that call simply measured 0.

Decider micro-test (45 s of Mo's silence, speakers quiet, kids talking
at the TV) offered to Mo; he will run it when it suits him. Monitoring
(watch capture) is armed.

### Decider run + VERDICT on the built-in mic (22 Dec 2026, 15:44)

Decider call 15:44:04–15:45:17 (~73 s), volume automation fired (7→40,
restored). **The specified condition was not met**: Mo did not stay
silent — PLAY shows heavy speech (peaks to 27835), so the TV speakers
were loud for most of the call. **MIC: peak=1/rms=0 in every one of the
~70 samples — the gate never opened.**

The speaker-activity hypothesis therefore survives as an explanation —
but it no longer matters, because its product implication is fatal
either way: **a two-way intercom whose TV mic only captures while the
TV is silent is not a two-way intercom.** Across the whole day the
built-in mic never once captured while the speakers were playing, and
full-duplex conversation requires exactly that. It opened only in quiet
foreground windows (attempts 9/12, the 15:22 call) — real, but not a
foundation for this product.

**VERDICT (عبدو, recorded): the built-in TV mic is NOT viable as the
intercom's input. The route is a USB mic/webcam** (platform-supported —
USB Device In / USB Headset In are in the audio policy). From
SHORTLIST.md: (1) Logitech C922 Pro Stream, JB Hi-Fi A$99 — best value,
dual omni mics; (2) Logitech C930E, Officeworks A$239 — dual stereo
mics, 90° FOV, best couch fit; (3) Logitech C920, Officeworks A$129;
(4) Logitech Brio 100, Officeworks A$48 — budget/single mic. Purchase is
Mo's decision. On arrival: plug into the TV, verify the USB device in
the routed-device log line, then a live call test (a v0.3 may pin the
recorder to the USB device explicitly if default routing doesn't pick
it). Everything else in the prototype (pairing, foreground service,
volume save/raise/restore, two-way pipe) carries over unchanged.

## Design requirement — mic dedicated to the call (Mo, 22 Dec 2026)

Mo, verbatim: «الـ team يخلي الـ mic dedicated للمكالمة — الـ prototype
اللي في الـ TV يتحكم totally في الـ mic. سواء الـ mic اللي في الـ TV أو
الـ mic اللي في الـ remote، ممكن نجرب الاتنين».

Recorded as a design requirement: **during a call, the microphone —
whichever input the product ends up using — is fully dedicated to and
controlled by the call app for the whole call duration.** No sharing
with the TV search/assistant, no dependence on the remote's mic button,
no other app or system feature in the path. Mo also authorised trying
BOTH candidate inputs (built-in and remote) in one enumeration sweep —
see the v0.3 sweep below.

### v0.3 device sweep — every exposed input tried (22 Dec 2026, 15:47)

At Mo's request ("try both"), the prototype enumerated
`AudioManager.getDevices(GET_DEVICES_INPUTS)` inside the live session
(foreground service running) and captured 6 s from each device via
`setPreferredDevice`:

| Device | Exposed | Result |
|---|---|---|
| Built-In Mic (type 15, addr "bottom", id 12) | yes | routed to itself; **peak=1/rms=0** — gate shut |
| Remote Submix (type 25, id 16) | yes | preference **ignored**, routed fell back to built-in; peak=0 — a virtual mix channel, not a mic |
| Echo Reference (type 28, id 14) | yes | preference ignored, routed to built-in; peak=0 — AEC reference feed, not a mic |

**The remote mic does not appear in the app-facing input list at all.**
There is no second input to try: exactly one real microphone is exposed
to apps (the built-in), and the "TV Remote Mic" exists only inside the
system audio policy for the recogniser path. This closes Mo's "try
both" question with the device list itself as evidence. The USB mic,
when attached, will appear in this same enumeration — re-run the sweep
then to prove its routing. (v0.3 launch pairing code: 463924.)

### Headset test — Mo heard Jumana; the documents say the built-in mic did it (22 Dec 2026, 15:50–15:51)

Mo's own test: Jumana wore the WH-CH520 at the TV and spoke into its
mic; Mo heard her. Three short calls (15:50:56, 15:51:07, 15:51:20).
The full log settles who captured her:

- **Capture happened**: call 1 MIC opened ~1 s in — peaks 10499, 20196,
  **23328**; calls 2–3 also carried real speech (max 13665, 2735).
- **Input device (HAL, ground truth)**: the only input stream opened in
  the window was **[builtinmic] AUDIO_DEVICE_IN_BUILTIN_MIC** (src=6) —
  at 15:50:56 (call 1) and again at 15:51:27 (call 3). **"BT MIC NOT
  CONNECTED" at every check; no Bluetooth input stream exists.** (The
  framework's routed-device label flipped to "remote-submix/25" in
  calls 2–3, but the HAL underneath still opened [builtinmic] — the
  label is a routing artefact, not a different microphone.)
- **The headset was CONNECTED — as output**: A2DP connected ~15:50:00,
  output streams created on AUDIO_DEVICE_OUT_BLUETOOTH_A2DP, the TV
  speaker output muted, and the service's saved volume read 60 (the BT
  stream's index). Mo's voice played into Jumana's ears, **the TV
  speakers stayed silent — and the built-in gate opened within ~1 s.**

**Conclusion: the headset mic captured nothing (it cannot — no BT input
exists). The headset helped as an output silencer: with the speakers
quiet, the built-in mic's gate opened and it heard Jumana through the
air.** This confirms the speaker-activity gate mechanism end-to-end —
and confirms it kills the product case, because the intercom's hail
must play loudly from the TV speakers, which is exactly the condition
that shuts the gate. **USB route stands.**

### Software-manufacture experiments — ALL FAILED, USB verdict FINAL (22 Dec 2026, 15:56–15:58)

Mo's idea, tested in full: can our software manufacture the gate-open
condition? Anatomy first (15:50 success vs 15:44 failure): the ONLY
material differences were output→A2DP and the speaker HAL-muted; mode
NORMAL in both, echo reference never opened in either. Then v0.4's
scripted suite (probe verified: voice MP3 stream on
AUDIO_DEVICE_OUT_SPEAKER, HAL speaker volume tracking every step,
[builtinmic] opened for every measurement):

- **E3 level sweep** (NORMAL + VOICE_RECOGNITION, speakers playing real
  voice at 5/10/15/20/30/40): **peak=1/rms=0 at EVERY level.** No
  threshold exists — the gate follows the speaker path being active at
  all, not its loudness.
- **E2 AEC path** (MODE_IN_COMMUNICATION + VOICE_COMMUNICATION at level
  22): **AcousticEchoCanceler.isAvailable() = false** — the TV does not
  implement AEC/NS at all (create() returned null). The comm-source
  control run also captured peak=1.
- **E4a mode alone** (IN_COMMUNICATION + VOICE_RECOGNITION, playback
  22): peak=0. **E4b dummy silent output stream**: peak=0.

No app-level trick — source, mode, effects, level, dummy stream —
opens the built-in mic while the TV speakers emit sound. The gate opens
only when the speakers genuinely emit nothing, which cannot be faked
while playing the hail. **The built-in mic question is closed with the
full evidence matrix Mo asked for. USB mic/webcam is the route**
(SHORTLIST.md; purchase is Mo's decision).

### Full investigation completed (22 Dec 2026) — see MIC-GATE-INVESTIGATION.md

Mo commissioned a multi-team sourced investigation ("how can we get
this mic to open — so I can hear without connecting the headset"). Full
report with sources: `MIC-GATE-INVESTIGATION.md` in this folder.
Headlines: the gate sits **below the framework in the vendor HAL/DSP**
(proven on-device: `isClientSilenced()=false` in every poll during a
peak=1 capture — the framework is not the silencer); UNPROCESSED and
DEFAULT sources also failed; the platform declares
`PROPERTY_SUPPORT_AUDIO_SOURCE_UNPROCESSED=false`; the hotword path is
a separate DSP/SoundTrigger world delivering events, triple-locked
(active VIS + @SystemApi + signature|privileged CAPTURE_AUDIO_HOTWORD),
useless for call audio even in principle; newer firmware (V548/V618)
exists with zero documented mic changes. Every candidate was tested or
excluded by measurement/analysis in the report's table. **Conclusion
unchanged and now fully evidenced: USB input is the route.**

## Mo's design — smart half-duplex switching (Mo, 22 Dec 2026 ~16:12)

Mo, verbatim: «الابليكيشن ممكن يكون smart enough انه لما يلاقيني سكت
وهم اللي بيتكلموا يفتح المايك ويقفل السماعات وهما يسمعوني، وأنا أسمعهم
من المايك. والعكس لما هما يتكلموا يقفل السماعات ويشغل المايك. طالما
الميكانيزم موجود فممكن يتنفذ».

**Adopted as the product design**: automatic voice-activity switching
on the built-in mic — no headset, no button. The app alternates between
rendering Mo's voice on the speakers and opening the mic, according to
who is talking. Implementation mandates from the day's evidence:
(1) on the kids' turn the speaker track is **stopped and released**
(not muted, not a silent stream — the dummy-stream test proved an open
silent path keeps the gate shut; the gate tracks path activity);
(2) VAD on Mo's phone mic + level threshold on the TV mic, ~400 ms
hangover so sentences aren't clipped; (3) **gate-open latency measured
on every switch** (Release → first real MIC peak) and reported as a
distribution — seen so far: ~1 s (15:50) and ~20 s (15:22); (4) the
hail stays first and loud, then conversation mode switches. Built as
prototype v0.4. (The USB shortlist is parked at Mo's explicit request —
not to be raised again until he asks.)

### v0.4 live test — 6 calls, one real conversation, one reliability flaw (22 Dec 2026, 16:16–16:19)

Mo ran 6 calls (16:16:43–16:19:49). Switches: 37 TO SPEAK / 35 TO
LISTEN. PLAY strong in all calls (max peak 29833) — Mo's voice always
rendered. MIC: **call 2 (16:17:40–16:18:12) was a genuine two-way
conversation** — from 16:17:42 the mic captured ~30 continuous seconds
of real speech (peaks to 29570, rms in the thousands) in LISTEN *and*
SPEAK windows alike; all 6 measured gate-open latencies happened in
this call: **4 / 13 / 28 / 34 / 39 / 68 ms** (median ~31 ms — warm-state
switching is effectively instant, nothing like the ~1 s / ~20 s cold
opens). **Calls 1, 3, 4, 5, 6: MIC peak=1 in every sample — the gate
never opened**, despite ~2.5 min of cumulative LISTEN time.

Pattern: call 2 began 1 s after the 57-second call 1 ended — the
recorder/HAL path had been exercised continuously, and the open state
carried over the reconnection and then persisted (the gate even stayed
open through brief SPEAK windows). Fresh calls start cold and the gate
stays shut. Working theory: a DSP warm-up/state-persistence effect.
v0.5 candidates: (a) keep the service's AudioRecord running BETWEEN
calls so the path stays warm (directly tests the theory); (b) longer
hangovers (phone VAD 400→900 ms; TV likewise) — call 1 chopped Mo's
playback into ~1 s bursts because intra-sentence pauses flipped the
state; (c) a priming cycle at call start. Verdict given to Mo: the
design is proven in principle (call 2), not yet reliable (1 of 6).

### Hardware-safety check on rapid switching (Mo's question, 22 Dec 2026)

Verdict: **SAFE WITH CONTROLS**, from Mo's own device logs. v0.4
session (37 switches in ~3 min): zero HAL errors, zero audioserver
crashes/restarts (pid 807 = the boot instance, still alive after the
session), zero thermal events (the only "throttle" lines are routine
AudioFlinger mixer bookkeeping); Thermal Status = 0 (NONE) afterwards.
Track create/release and mic open/close are ordinary software
operations the TV performs for every sound it makes; the MEMS mic has
no moving parts; the speaker cone's motion at conversation volume is
far inside its design envelope. Real risks are comfort, not damage:
start/stop clicks (no ramps in v0.4) and VAD-flap oscillation.
Controls adopted for the design: ≥1.5–2 s minimum dwell per state,
50–100 ms fade ramps at track start/stop, 900 ms hangover (in v0.5),
a switch-rate soft cap, call volume held at 40/100. The warm
recorder's draw is a negligible 16 kHz mono capture load on a
mains-powered TV (TCL's own manuals note far-field listening raises
standby consumption slightly — cost, not damage).

### v0.5 live test — warm theory DEAD (22 Dec 2026, 16:32–16:34)

Four-plus calls on code 179659 (11–23 s each). Warm recorder verified
running continuously since 16:26 (state=1, routed Smart TV/15, IDLE
lines every second). Switches executed (21 SPEAK / 18 LISTEN), PLAY
max 30234 — Mo's side perfect. **MIC peak=1 rms=0 in every sample of
every call; zero GATE OPEN events.** A recorder kept warm for 7+
minutes changed nothing: **the warm-up theory is falsified by direct
measurement.** New observation: every successful capture today
(15:22, 15:50, 16:17) used a FRESH per-call AudioRecord; the
persistent recorder is 0-for-all. Latch theory: the HAL/DSP may decide
the gate state when the input stream opens, based on output-path
activity at that moment — the warm stream opened at 16:26:33,
possibly while the family video was playing. v0.6 candidate: restart
the AudioRecord at every switch into LISTEN (stream opens while the
speaker path is fully stopped) and at call start.

### v0.6 live test — latch theory DEAD too (22 Dec 2026, 16:41–16:42)

4 calls on code 967428. Recorder recreated 11 times (call starts +
every LISTEN switch); HAL confirms each stream genuinely opened on
[builtinmic] AUDIO_DEVICE_IN_BUILTIN_MIC into fully stopped speakers.
Switches 9 SPEAK / 8 LISTEN. **MIC: 30/30 samples peak=1; zero GATE
OPEN events. Success 0 of 4.** The gate does not care whether the
input stream is fresh, warm, or recreated into silence.

Only hypothesis still consistent with ALL of today's evidence: the
gate needs the output path idle for a SUSTAINED stretch on the order
of ~20 s before it opens (15:22 success: ~20 s of silent track before
opening; 15:50: ~1 min of BT-muted speakers; 16:17: inherited 57 s of
prior-call activity) — and once open it stays open a while. Every
conversation-speed LISTEN window today (2–5 s) has failed. If that
time constant is real, conversation-speed switching cannot work on
this mic. Proposed decisive test: one call, Mo speaks, then a full
30 s of LISTEN while the kids talk — gate opens at ~20 s ⇒ theory
proven and the built-in mic is hail-and-listen only; no open ⇒ the
16:17 success was another mechanism entirely and the mic is unusable
for the intercom. Awaiting Mo's decision.

### DECISIVE 30-second test — time-constant theory DEAD; built-in mic question closed (22 Dec 2026, 16:46)

Call 16:46:32–16:47:26 on code 574220 (after 4 rejections of the
stale 967428 — pairing gate working). Mo spoke (SPEAK to 16:46:45),
then **32.3 continuous seconds of LISTEN** (16:46:45–16:47:17) with
the track released and a fresh input stream: **MIC peak=1 in every
sample; the gate never opened.** Sustained silence does not open it
either. Four controlled theories now falsified by measurement:
conversation-speed switching (v0.4/v0.6), warm recorder (v0.5),
fresh-stream latch (v0.6), sustained ~30 s silence (this test). The
three successes (15:22, 15:50, 16:17) remain real but their trigger
lives in the vendor HAL/DSP and was not reproducible from the app
layer across ~20 calls. The only configuration with a repeatable
success record is output-on-Bluetooth (15:50, 3/3 calls — speaker
device out of the path entirely, gate opened ~1 s in, built-in mic
heard the room through the air).

Mo's follow-up idea (manufacture the conditions: speaker path
disabled from call second zero, mic open from the start) was
evaluated against this test: its core condition — output path fully
disabled with the mic stream open — is exactly what the decisive test
sustained for 32 s without an opening. Buildable in ~15 min as a
listen-first variant if Mo wants the empirical check anyway; the
documented expectation is failure. As a design it is long-turn
one-way (his voice has no output until a talk phase recreates the
track), not a conversation. Decision rests with Mo.

### Mo's design v0.7 — phone-orchestrated control + manual mic override (22 Dec 2026, ~16:53)

Mo's detailed design, recorded verbatim in intent:
1. **Phone-side orchestration:** the conditions that make the call
   work are manufactured in software from the PHONE. The phone app
   sends control commands to the TV — e.g. "stop the mic until I
   talk; when I finish my sentence, open the TV speaker / open the
   mic". The whole orchestra (speaker on/off, mic open/close) is
   conducted from the phone by Mo's speech state, not by TV-side
   logic alone.
2. **Manual override in the phone UI (explicit request):** an option
   in the father's own app interface to **open or close the mic
   manually** whenever he wants — a manual override above the
   automatic behaviour.
3. Merged with his earlier direction: speaker path disabled from the
   start of the call (the call begins in the manufactured condition).

Build plan (v0.7): a line-based control channel on a second socket
(port 8900) — phone→TV commands SPK_ON / SPK_OFF / MIC_ON / MIC_OFF;
TV→phone status (mode, gate-open events). Audio socket unchanged.
Automatic: at connect the phone sends SPK_OFF + MIC_ON (speaker path
never created, mic stream open from second zero); phone VAD is the
sole conductor — Mo speaks ⇒ MIC_OFF + SPK_ON (TV creates the track,
plays him); Mo's sentence ends (+hangover) ⇒ SPK_OFF then MIC_ON (TV
releases the track completely). TV-side autonomous switching is
removed; the TV executes commands literally. Manual: a mic
open/close toggle button in the phone UI that pins the mic state
against the automatic conductor until tapped again, plus a status
line showing the TV's reported speaker/mic/gate state. Estimated
build: ~45 min for both apps in one round; phone needs a fresh
install. Documented expectation (unchanged by orchestration): the
manufactured condition itself was sustained 32 s in the decisive test
without a gate opening — v0.7 changes who commands the states, not
the states.

### v0.7 live test — orchestration perfect, gate unmoved; FINAL verdict (22 Dec 2026, 17:00)

One call, 87 s, code 625450. Mo's report: «هما دايماً سامعيني، أنا
مش سامع حاجة» — matches the log exactly (PLAY max 27194; the family
heard him throughout).

1. **Control layer: flawless.** Connect → SPK_OFF + MIC_ON executed
   at second zero; every conductor command (MIC_OFF+SPK_ON at speech
   start, SPK_OFF+MIC_ON at sentence end) and every manual-button
   command has its EXEC line; zero failures in ~87 s of dense
   switching. The phone-orchestrated design works exactly as Mo
   specified it.
2. **Mic: total silence.** 58 per-second MIC samples across all
   mic-open windows — zero above peak=1. GATE_OPEN events: 0.
3. **Final verdict on the built-in mic:** across v0.1–v0.7 every
   app-layer variable has been varied and measured — audio mode,
   audio source, foreground vs FGS, stream freshness, warmth,
   switching speed, sustained 32 s silence, and now command origin
   (phone orchestration with the manufactured condition from second
   zero). The gate sits in the vendor HAL/DSP and does not open on
   any app-layer command or condition we can manufacture. The only
   configuration with a repeatable success record remains
   output-on-Bluetooth (15:50, 3/3), where the speaker device is out
   of the output path because a different output device is active.
   The built-in mic is therefore CLOSED as the intercom's input;
   where the product goes next is Mo's decision.

### Mo's idea: fool the TV with a headset — evaluation (22 Dec 2026, ~17:05)

Mo's sequence: while he talks, output on the TV speakers (family
hears him, no problem); the moment he stops, the TV should believe a
Bluetooth headset is connected — speaker path out of the route, gate
opens, he hears the kids from the built-in mic; in listen windows he
is silent anyway, so the sink never needs to play his voice to anyone.

**(A) Real-headset routing in listen windows — BUILDABLE.** This is
the 15:50 mechanism confined to listen windows. The TV app routes its
track with AudioTrack.setPreferredDevice() to the paired WH-CH520
(public API). Conductor: call start = output on BT + MIC_ON; speech =
route to speakers + MIC_OFF; sentence end = route back to BT +
MIC_ON. Precondition verified live 17:05: the WH-CH520 is currently
**DISCONNECTED** (A2dpStateMachine) — someone must power it on next
to the TV so it auto-connects; nobody wears it. Open measurement
question for the test: whether per-track routing closes the speaker
HAL stream the way 15:50's connection state did (HAL SPK-mute lines
+ MIC/GATE_OPEN will answer).

**(B) Software-only fake A2DP sink — NO, documented.** A2DP
connection state is owned by the Bluetooth stack and requires a real
ACL connection + profile handshake with a real peer. No app API, ADB
command or device-owner privilege can register a phantom A2DP device
in the audio policy on this production build. A stock phone offers
the A2DP source role, not the sink role the TV connects to. Software
can only route to a REAL connected device — which is (A).

Plan v0.8: control protocol gains OUT_SPK / OUT_BT (SPK_OFF remains
teardown), STATE gains out=/bt= fields, phone conductor maps speech
to OUT_SPK and silence to OUT_BT. Estimate ~30–40 min. Awaiting Mo's
go + the headset being powered on.

### Mo's BT-mouse idea — measured answer: HID does nothing (22 Dec 2026, ~17:13)

Checked live on the TV. (1) With only HID-class Bluetooth connected,
the audio policy's available output is the **Speaker** alone — an HID
device registers as an input peripheral and appears nowhere in the
audio policy; the speaker stream stays the output. (2) The living
counterexample is the TV's own remote: the RC833A is a Bluetooth HID
device (HID_HOST profile, policy 100, connecting/disconnecting all
day — logged 14:50 today). The TV's everyday state therefore already
includes "a Bluetooth device connected, no A2DP" — and every mic test
in that state today delivered peak=1. A BT mouse is the same profile
class and changes nothing. (3) Confirmed converse: the 15:50
condition was specifically the **A2DP** state machine reaching
CONNECTED with audio routed to it (HAL muted the speaker device,
gate opened ~1 s, 3/3 calls). Any real A2DP sink — headset, BT
speaker, BT audio receiver — connected and selected as output
produces that state; HID never touches the audio policy.

### v0.8 map — Mo's decisive clarification (22 Dec 2026, ~17:15)

Mo has a SECOND Bluetooth headset he can connect to the TV. His
explicit condition: **his voice comes out of the TV SPEAKERS, never
the Bluetooth headset — «عشان يسمعوني كلهم» (so they all hear him).**
The second headset's only role is to sit connected as an A2DP device.

The v0.8 map, verbatim:
- He talks: output on TV speakers (everyone hears him) + MIC_OFF.
- He is silent/listening: output switches to the connected Bluetooth
  (he is silent anyway, nothing needs to play) + MIC_ON — and the
  gate opens as at 15:50.

The measurement that decides it: in listen windows, does per-track
routing (setPreferredDevice to the BT device) mute the speaker device
in the HAL the way the 15:50 connection state did? HAL SPK lines +
GATE_OPEN are the judge. If per-track routing is not enough, fall
back to switching at the system-output level during the call
(communication-route level). Build starts the moment Mo says
«ابدأ».

### Nest Mini/Hub as the A2DP sink for v0.8 — verified (22 Dec 2026, ~17:15)

Mo asked whether a Google Nest (Mini/display) can be the connected
A2DP sink in the v0.8 map (NOT as an intercom — Broadcast/Drop In
stay rejected; the Nest would be a silent sink in listen windows,
his voice always on the TV speakers).

1. **Yes, it can pair as a Bluetooth speaker.** Nest Mini, Nest Hub
   (1st/2nd gen), Nest Hub Max and Nest Audio all support A2DP-sink
   mode. Route: Google Home app → device → Settings → Audio → Paired
   Bluetooth devices → **Enable Pairing Mode**; then on the TV:
   Settings → Remotes & Accessories → Pair accessory → choose the
   Nest (Google's own support thread documents exactly this Google TV
   flow). Once connected it appears in the TV's audio policy as an
   ordinary A2DP output, indistinguishable by brand.
2. **Known obstacles:** pairing mode must be enabled in the Home app
   (the Nest is not discoverable by default); **the connection is not
   persistent** — per Google TV support, Nest speakers do not
   auto-reconnect after the TV/speaker powers off and must be
   reconnected manually (a setup-time cost for the product design;
   the prototype test only needs it connected during the call);
   Bluetooth latency exists but is irrelevant for a silent sink.
   Note: in listen windows anything still queued would actually play
   on the Nest — the v0.8 switch should flush the speech queue at the
   OUT_BT switch so his sentence tail doesn't play in the other room.
3. **15:50 state: expected yes.** The speaker-mute is a property of
   the TV's HAL when the active output is A2DP, not of the headset;
   any connected A2DP sink routed as output should produce it. Same
   judge as before: HAL SPK lines + GATE_OPEN in the v0.8 test. The
   Nest is not currently paired to the TV (bonded list: remote +
   WH-CH520 only), so this is verified at pairing time.

### v0.8 BUILT + INSTALLED — A2DP-sink routing PROVEN both directions (22 Dec 2026, ~17:29–17:35)

Mo said «ابدأ» (~17:28). Built, installed and self-verified the same
session, before his live test call.

**Sink facts (verified live on the TV, 22 Dec ~17:25–17:29):** the
sink is **"Sahar's kitchen Display"** (Google Nest Hub), MAC
**1C:F2:9A:38:77:74**, paired by Mo from the TV at ~17:25. `dumpsys
bluetooth_manager`: A2DP state machine for that MAC = **CONNECTED**,
marked **(Active)**, `mActiveDevice: 1C:F2:9A:38:77:74`, A2DP policy
100, SBC codec configured (44100 Hz stereo), audio state STARTED.
The WH-CH520 (14:06:A7:71:3B:E6) is DISCONNECTED. The audio policy
lists both Speaker and BT A2DP Out devices.

**Implemented (per Mo's map, firm):**
- TV `CallService`: control protocol gains **OUT_SPK / OUT_BT**.
  STATE gains `out=spk|bt` and `routed=<device>`. Routing =
  `AudioTrack.setPreferredDevice()`; BT device selected by exact
  address 1C:F2:9A:38:77:74 (fallback: first A2DP output). OUT_BT
  pauses the track, **clears the speech queue, flushes the track
  buffer, then re-routes, flushes again** — and the drain thread
  additionally **drops (never writes) any chunk while out=bt, and
  writes only when the track's actual routed device is the built-in
  speaker** — so Mo's voice cannot reach the sink, not even a
  transition tail. SPK_ON/SPK_OFF/MIC_ON/MIC_OFF unchanged as
  primitives; pairing gate, volume save→40→restore, GATE_OPEN
  pushes, per-second MIC/PLAY logs unchanged.
- Phone conductor: connect → SPK_OFF + **OUT_BT** + MIC_ON;
  speech start → (AUTO: MIC_OFF) + **OUT_SPK** + SPK_ON; sentence
  end (+900 ms hangover) → **OUT_BT** + (AUTO: MIC_ON). Manual mic
  modes suppress only MIC_*; OUT_* routing follows speech/silence
  in all modes. Status line shows the TV's `out=` state.

**Routing measurement (decisive, from self-checks driven over the
control channel, log `proto/switch-test6.log`):**
- **Speaker→BT: live re-route WORKS.** `ROUTE OUT_BT -> target=bt
  pref=Sahar's kitchen Display/8@1C:F2:9A:38:77:74 setOk=true`, and
  within <1 s the per-second log reads `PLAY peak=0 out=bt
  routed=Sahar's kitchen Display/8@1C:F2:9A:38:77:74` (type 8 =
  TYPE_BLUETOOTH_A2DP).
- **BT→speaker: live re-route does NOT take effect.** After
  OUT_SPK (setOk=true, pref=Smart TV/2), the track stayed routed to
  the BT device for a full **10 s** observation window (every PLAY
  line still `routed=Sahar's kitchen Display/8`) — while the A2DP
  device is the system's active device, the framework holds the
  live track on it.
- **Fix (within the per-track design): OUT_SPK RECREATES the
  track** (release + fresh track with the speaker preference set
  before play). A fresh track lands on the speaker reliably —
  verified: `EXEC OUT_SPK (track recreated) routed=Smart TV/2`
  ~100 ms after the command, subsequent PLAY lines
  `out=spk routed=Smart TV/2`. Full round trip SPK→BT→SPK now
  proven in both directions; MIC_ON also executed cleanly in the
  BT state (recorder state=1, routed Smart TV/15). Call-end volume
  restore verified (50) after every self-check.
- The system-level fallback (setCommunicationDevice) was NOT used
  and NOT needed; per-track routing + recreation covers the map.

**Build/install:** both APKs built with build.sh (v0.8 strings
verified inside the dex). TV APK sha256
`ad4aba6b5b9a6c508e583eb1863f408189e0eebe0d681c4833c3dcbe14803485`;
`install -r` **Success**; RECORD_AUDIO re-granted (granted=true);
service listening on 8899 + control 8900 (17:34:01). Phone APK
sha256 `3c7a9be60593047c2e2160e352c5d2b6a115df78ed39b5541e919c96ee94dfd7`.
**Pairing code for the live test: 944109** (screenshot
`~/workspace/tv-shots/callproto-pairing-v08.png`). Log capture
running to `proto/switch-test6.log`. **The open question for Mo's
live test is unchanged and now isolated: with the track verifiably
routed to the BT sink in listen windows, does the HAL mute the
speaker device and open the built-in mic gate (GATE_OPEN + MIC
peaks) as it did at 15:50?**

### Mo's next-build UX requirements (22 Dec 2026, ~17:40–17:52)

- **No routine code entry:** after the one-time pairing, Mo presses the
  phone app's connect button and the connection opens directly. He does not
  enter a pairing code every time.
- **Simplify the phone UI:** the manual mic button and technical details are
  not to be carried into the next version; mic switching stays automatic.
  Mo had been pressing the manual button during calls and questioned whether
  it was still needed.
- **Call lock at the TV:** while Mo is talking to the kids, pressing TV
  remote buttons such as Back or Exit must not exit or end the call. The
  call ends only when Mo leaves it or presses end-call from his phone. For
  the call screen, this supersedes the earlier “Back ends the call
  immediately” rule.

## Later — to discuss with Mo before any build (added 22 Dec 2026, 17:54, Mo's words)
- **Parent console in the phone app:** the companion phone app is where Mo receives the viewing logs — what the kids watched on the TV — and from his side he can press e.g. "Block this channel" on an entry and the whole channel gets blocked.
- Status: PARKED on Mo's later-discussion list. Do NOT build or start it until Mo opens the topic.
- Open questions to settle in that discussion: (1) log source — the TV Google account's YouTube watch/search history (the same source as the 26 Dec / 19 Jan viewing reviews) vs anything the TV apps expose locally; (2) whether a channel block can be applied programmatically inside SmartTube (today blocking is a manual in-app action, one channel at a time); (3) scope — SmartTube only, or also UXP / other apps.
- **Screenshots to the phone app (Mo, 22 Dec 2026, 17:54–17:55 — same later list):** (a) on-demand: from the phone app, Mo can grab a screenshot of what is on the TV right now and see what they are watching; (b) automatic: he can configure the TV side to take screenshots in the background at an interval he sets (his examples: every 15 minutes, or every few hours), with nothing shown on the TV screen; (c) screenshots are sent to the phone app, viewable inside it, and saved into a folder on his phone; (d) phone-side options/rules he can see and set himself, e.g. attention to what is watched after 21:00 or 22:00 at night. Open question parked for the discussion: protected video planes screenshot black (verified all day on this TV — screencap is black while UXP/video plays), so DRM/player-protected content (e.g. Netflix) will likely come out black; unprotected content is fine.
- **Video call upgrade (Mo, 22 Dec 2026, 17:55 — same later list):** later, the app's call becomes a video call, not audio-only: the kids see Mo on the TV; if a camera exists at the TV side he sees them too; if there is no camera, it stays one-way video (they see him) with two-way audio.

### v0.8 LIVE TEST verdict (Mo, 22 Dec 17:37:46–17:38:49, log switch-test6.log)

Mo's live call on v0.8: per-track routing worked perfectly —
OUT_BT/OUT_SPK round trips clean, speech queue flushed at every
OUT_BT, his voice never reached the sink (PLAY peak=165 in the BT
window = silence), PLAY strong on the speakers when he talked
(peaks ~30k). **But the mic gate never opened: GATE_OPEN total = 0
for the whole file, MIC peak=1 in every listen sample.** Measured
difference vs the 15:50 success: at 15:50 the A2DP device was the
SYSTEM output and the HAL muted the speaker device itself; per-track
routing leaves the speaker path alive at system level. Per-track ≠
system output. That is the entire reason v0.9 exists.

### v0.9 BUILT + INSTALLED + MEASURED (22 Dec 2026, ~17:52–18:07, log switch-test7.log)

Three changes, all Mo's, all in one build batch.

**(1) SYSROUTE — system-level output switching.** During an
authenticated call, OUT_BT (LISTEN) and OUT_SPK (TALK) now also
switch the system communication route; v0.8's per-track routing and
voice protections stay as the transport on top (voice is written
only when the track is verifiably routed to the built-in speaker;
queue flushed before every LISTEN switch). Call end:
clearCommunicationDevice + MODE_NORMAL + volume restore — verified
after every test call. Three LISTEN levers were implemented behind
control commands SYSV1/SYSV2/SYSV3 and measured against the HAL:

- **V1 — MODE_IN_COMMUNICATION + setCommunicationDevice(BT sink):
  FAILED on this TV.** setCommunicationDevice throws
  `IllegalArgumentException: invalid device type 8` (TYPE_BLUETOOTH_
  A2DP is not a legal communication device on this Android 12
  build). The HAL never muted the speaker in the V1 window (only a
  volume line); MIC peak=1 throughout.
- **V2 — MODE_IN_COMMUNICATION only (clearCommunicationDevice):
  THE WINNER, now the shipped default.** Entering comm mode lets
  the TV's own audio policy choose the communication output — it
  picks the connected/active A2DP device, and the HAL genuinely
  re-routes. Evidence (round 2, sink connected): at 18:00:34.596,
  the OUT_BT/V2 switch produced `thal_audio_set_mute
  EN_THAL_AUDIO_DEVICE_OUT_SPEAKER set mute:1` +
  `b_current_speaker_mute=1` + `EN_THAL_AUDIO_DEVICE_OUT_BLUETOOTH_
  A2DP set mute:0` — the exact 15:50 signature — and **GATE OPEN
  fired at 18:00:35.585, latency=911 ms from MIC_ON**, followed by
  ~6 s of real speech capture (MIC peaks 3674 / 6614 / 22098 /
  21837 / 24692, RMS to 4343). Reproduced again on the shipped
  default path in call D (18:06:21): **GATE OPEN latency=762 ms**,
  peaks to 18635. TALK in V2 = clearCommunicationDevice +
  MODE_NORMAL (his voice path is the v0.8 per-track speaker route,
  unchanged and already proven).
- **V3 — V1 + call track fully released in LISTEN: FAILED** (same
  setCommunicationDevice exception; no HAL speaker-mute line in its
  window; MIC peak=1 throughout).

Two platform facts the measurements forced out:
- **MODIFY_AUDIO_SETTINGS is required for setMode to move at all.**
  Round 1 (permission absent): mode stayed 0 in every SYSROUTE
  line. After adding it: mode=3 in every LISTEN, mode=0 in
  TALK/OFF, exactly as commanded.
- getCommunicationDevice() readbacks on this TV are quirky (the
  A2DP device is reported even after clear) — the HAL lines, not
  the readback, are the judge, and they are unambiguous.

**(2) NO CODE, ONE BUTTON (Mo's firm UX, restated 22 Dec).** TV:
ONE permanent pairing key, generated once into SharedPreferences —
**788043** — and read back from prefs on every later launch
(verified across two reinstalls: "permanent pair key loaded:
788043"). Phone: after the first successful connection it saves TV
IP + key and never shows the fields again; the UI is a single
«اتصال بالتلفزيون» button (إنهاء while connected) + a plain
متصل/غير متصل label. Removed: the code field, the manual mic
button (AUTO/MIC ON/MIC OFF), and the spk/mic/gate detail lines.
The pairing gate itself is unchanged (saved key authenticates
every connection on 8899; control channel only inside an
authenticated call). If a saved key is ever rejected, the phone
un-pairs itself and shows the fields once more.

**(3) CALL LOCK (Mo, 22 Dec 17:51 — replaces the prototype's old
"Back ends the call" gate FOR THE IN-CALL STATE).** While a call
is active, nobody at the TV can end or leave it: the call activity
swallows Back (onBackPressed + onKeyDown) and the nav keys it can
intercept (MENU/GUIDE/TV/SETTINGS/HOME codes), and re-foregrounds
itself if the user navigates away (the engine lives in the
foreground service regardless). The call ends ONLY from Mo's phone
(End / socket close — including the control socket closing, which
the service now treats as a phone-side end). Safety valve: a
watchdog ends the call if no audio data arrives for ~20 s —
**measured: call C, `CALL END reason=phone_lost (no data for
20023 ms)` at 18:05:16.933, full restore, reason=phone_lost in the
end line** — so the mic can never stay open on a dead line. End
reasons are logged distinctly (reason=phone_end vs
reason=phone_lost). Outside a call, Back on the waiting screen
behaves as before.

**(4) BT SINK LIFECYCLE (Mo, 22 Dec 18:00).** After the v0.8 test
calls the kitchen display stayed the TV's active output and the
family heard TV sound in the kitchen. Requirement: the sink
connection is CANCELLED at call end and re-made AUTOMATICALLY at
call start; no manual steps for Mo, ever. Implementation: A2DP
profile proxy + reflection on the hidden BluetoothA2dp
connect/disconnect. Measured truth on this TV:
- The TV's BT stack flips this sink's A2DP connection policy
  100→0 and drops the connection on its own after drops/idle
  (logged 17:43:27 and 18:01:15, uid 1000) — that is also why the
  sink was found DISCONNECTED before the v0.9 self-checks, and why
  round 1 of the SYSROUTE checks (run unknowingly with no sink)
  is invalid as a LISTEN measurement.
- **disconnect() via reflection: WORKS** (invoked, result=true,
  state 0 within ~300 ms) — and a clean app-initiated disconnect
  does NOT trigger the stack's policy flip (policy stayed 100
  after calls D and E).
- **connect() via reflection: WORKS IFF connection policy = 100.**
  At policy 0 it returns false (calls A/B/C, 18:04). At policy 100
  (preserved by the app's own clean disconnects): **call E,
  BT_CONNECT ok latency=910 ms**, HAL speaker-mute reproduced in
  that call's listen window (18:06:59.655). setConnectionPolicy
  via reflection is REFUSED (InvocationTargetException) — the app
  cannot repair a policy-0 state itself.
- Net: the lifecycle is a self-sustaining loop — call start
  auto-connects (~0.9 s), call end disconnects, policy stays 100 —
  with ONE fragility: if the stack itself drops the link
  (Nest BT dropout), policy flips to 0 and the next call start
  logs BT_CONNECT FAILED plainly; recovery then needs one manual
  Settings → Remotes & Accessories → Connect tap to restore
  policy 100. No faking: that is the measured limit of the app
  route on this build.

**Build/install:** TV APK (final, all four changes) sha256
`4ed64cc7b602ed858291f58f54ada38f68c5f4312c51a580ecbef6246d422c59`;
`install -r` Success; RECORD_AUDIO + BLUETOOTH_CONNECT granted=true;
versionName 0.9. Phone APK sha256
`4e3a5988263003466c736db3f7c2db4833a0cd1b9b3670a09a60505d0148bebe`.
Log capture: `proto/switch-test7.log` (running). Pairing screenshot:
`~/workspace/tv-shots/callproto-pairing-v09.png`.

**FINAL STATE of the run (Mo's requirement):** after the last
self-check call the app itself disconnected the sink; verified in
dumpsys — A2dpStateMachine for 1C:F2:9A:38:77:74 = **DISCONNECTED**
(policy 100, mIsPlaying false), **mActiveDevice: null**, audio mode
NORMAL, call volume restored. The TV's output is its own speakers
and the kitchen display is released for normal use — the family's
v0.8 problem is closed, and the next call Mo starts will
auto-connect the display at call start and release it at call end.

### v0.10 — TESTING GATE, CONDITION DISCOVERY SWEEP, and the honest conclusion (22 Dec 2026, 18:27–19:05)

**Mo's standing orders recorded this session (firm, project-wide):**
1. **Testing team verifies BEFORE Mo receives any build** (22 Dec 18:14, after the v0.9 live-test failure): no build is handed to Mo on a builder's self-check again. A testers-team PASS on measured criteria comes first; Mo's live try is a confirmation, not a discovery mechanism.
2. **Tests run with the TV locked** (22 Dec 18:24): every test run engages the TEST LOCK first (LockActivity in front, remote keys swallowed) and releases it only when the run ends — the kids cannot press anything mid-test. Implemented in v0.10 (LOCK ENGAGED / LOCK RELEASED logged; 15-minute failsafe).
3. **Condition discovery mandate** (22 Dec 18:31): use the locked session to try everything — every factor, every software trick — until the TV's mic is heard; the combination that works becomes THE CASE, the exact conditions the product applies to hear back.
4. **Automation mandate** (22 Dec 18:32): the winning conditions must be applied AUTOMATICALLY BY THE APPLICATION — on listen entry the app itself enters those exact conditions, no manual or harness steps. (No case was found, so there was nothing to automate — see the conclusion.)

**Why v0.10 exists — the v0.9 LIVE test failure (Mo, 22 Dec 18:11–18:14, log switch-test7.log).** v0.9 passed its builder self-checks (gate opened 911 ms / 762 ms in short clean calls, HAL speaker-mute signature present) and was handed to Mo. In his real call: (a) **his voice played from the kitchen display, not the TV speakers** — in talk windows the SYSROUTE readback still showed the BT sink as the communication device, and PLAY lines carried real speech energy (peaks to 21634) attributed out=bt; the v0.8-era guard trusted the track's self-reported routed device while MODE_IN_COMMUNICATION made the system route override it; (b) **he heard nothing back** — GATE OPEN fired once (18:11:26, 679 ms) in ~3 minutes of rapid talk/listen flipping, then never again. Root causes: the leak guard judged the wrong signal (track self-report instead of system state), and the gate does not survive conversation-speed state churn. The builder's self-checks were too short and too clean to expose either.

**v0.10 fixes (as shipped and installed, versionName 0.10):**
- **Fix A — LEAKGUARD.** A speech chunk is written ONLY when the EFFECTIVE output is the built-in speaker judged from SYSTEM state: sysState==talk AND mode==MODE_NORMAL AND communication-device readback null/speaker AND the track's routed device is the speaker. Nothing is ever written in MODE_IN_COMMUNICATION. Unconfirmed chunks are held/dropped and counted per segment (LEAKGUARD lines). If the comm readback is still on BT 800 ms into a talk window, the speaker is pinned via setCommunicationDevice(speaker). After gate run 1 (below), two refinements were added: PLAY lines are annotated with the system state captured **at write time** (run 1's log-time annotation mislabelled talk-written peaks with the listen state that followed them — 31 flagged "leak" lines were annotation artefacts), and execOutBt now applies the listen route **before** touching the queue/track, closing a ~0.8 s window where sysState still said "talk" while the track was being re-routed.
- **Fix B — gate recovery.** Every listen window is tracked (GATE_WINDOW lines); a mode-cycle recovery runs at 1500 ms and a BT disconnect/reconnect cycle at 3200 ms if the gate has not opened. GATE OPEN detection gained the quiet-room variance discriminator (closed = hard peak=1/rms=0 constant; live = chunk peak >800 OR sample range ≥5).
- **TEST LOCK** (see order 2 above).

**Gate run 1 (18:27, log switch-test8-run1.log) — FAIL.** Leak (as annotated in that build): 31 speech lines flagged eff=bt (later shown to be annotation artefacts — see Fix A refinements). Gate: **0/41 windows**. End: clean (phone_end, volume restored, sink disconnected, policy 100). Watchdog: phone_lost ✓. HAL corroboration: OUT_SPEAKER mute:1 ×36 — the 15:50 output signature WAS present in listen windows and the gate still never opened.

**Gate run 2 (18:50–18:55, log switch-test8.log) — FAIL, with criterion 1 fixed.** After the Fix A refinements: **leak = 0** (116 speech PLAY lines, all delivered eff=spk; LEAKGUARD dropped 778 speech chunks safely). Gate: **0/37 windows**. End: clean. Watchdog: ✓. Lock engaged before the first call (18:45:06, in switch-test9-sweep.log), released by LOCK_OFF after the last (18:55:45).

**CONDITION DISCOVERY SWEEP (Mo's 18:31 mandate).** Fixed protocol per condition: ~8 s listen window, one factor varied at a time, verdict by the variance discriminator (live = peak >800 or range ≥5 in any 100 ms chunk). Logs: switch-test9-sweep.log (rounds 1–2), switch-test11-dummy.log (round 3). Sources: DEFAULT=0, MIC=1, CAMCORDER=5, VOICE_RECOGNITION=6, VOICE_COMMUNICATION=7. Modes: NORMAL=0, IN_CALL=2, IN_COMMUNICATION=3. comm: 0=none/cleared, 1=speaker, 2=BT. track: 0=released, 1=tone→speaker, 2=silent→speaker, 3=silent stream→BT, 4=tone→BT.

Round 1 — the parameter matrix (27 conditions, ALL CLOSED, every window maxPeak=1 maxRange=1, 0 live chunks):

| ID | mode | comm | sink | track | src | settle | order / special | verdict |
|----|------|------|------|-------|-----|--------|-----------------|---------|
| C01 | 0 | 0 | conn | 0 | 6 | 500 | modeFirst (15:50 replica) | closed |
| C02 | 3 | 0 | conn | 0 | 6 | 500 | modeFirst (v0.9 V2 + settle) | closed |
| C03 | 3 | 0 | conn | 0 | 6 | 1500 | modeFirst | closed |
| C04 | 3 | 0 | conn | 0 | 6 | 0 | modeFirst | closed |
| C05 | 3 | 0 | conn | 0 | 6 | 500 | recorder BEFORE mode set | closed |
| C06 | 0 | 0 | conn | 0 | 6 | 1500 | modeFirst | closed |
| C07 | 0 | 0 | disc | 0 | 6 | 500 | modeFirst (15:22-like) | closed |
| C08 | 3 | 0 | disc | 0 | 6 | 500 | modeFirst | closed |
| C09 | 3 | 1 | disc | 0 | 6 | 500 | modeFirst | closed |
| C10 | 3 | 2 | conn | 0 | 6 | 500 | modeFirst (V1) | closed |
| C11 | 3 | 1 | conn | 0 | 6 | 500 | modeFirst | closed |
| C12 | 2 | 0 | conn | 0 | 6 | 500 | modeFirst | closed |
| C13 | 3 | 0 | conn | 0 | 1 | 500 | modeFirst | closed |
| C14 | 3 | 0 | conn | 0 | 7 | 500 | modeFirst | closed |
| C15 | 3 | 0 | conn | 0 | 0 | 500 | modeFirst | closed |
| C16 | 3 | 0 | conn | 0 | 5 | 500 | modeFirst | closed |
| C17 | 0 | 0 | conn | 0 | 1 | 500 | modeFirst | closed |
| C18 | 3 | 0 | conn | 1 | 6 | 500 | tone PLAYING on speakers (control) | closed |
| C19 | 3 | 0 | conn | 1 | 6 | 500 | tone playing, stream vol 0 | closed |
| C20 | 3 | 0 | conn | 1 | 6 | 500 | tone playing, stream muted | closed |
| C21 | 3 | 0 | conn | 2 | 6 | 500 | silent track open on speakers | closed |
| C22 | 3 | 0 | conn | 1 | 6 | 500 | warm recorder across tone-stop | closed |
| C23 | 3 | 0 | conn | 1 | 6 | 500 | warm state: 15 s playback first | closed |
| C24 | 3 | 0 | conn | 0 | 6 | 500 | mic-mute cycle before window | closed |
| C25 | 0 | 1 | conn | 0 | 6 | 500 | sink connected NOT routed | closed |
| C26 | 3 | 0 | conn | 0 | 6 | 500 | persistent recorder, 2nd window judged | closed |
| C27 | 3 | 0 | conn | 0 | 6 | 60 | gate-run-1 replica | closed |

Round 1's HAL evidence exposed a sweep-design fact worth recording: with NO playback stream in existence, mode/comm/BT settings re-route nothing physically (C02's window contains no OUT_SPEAKER mute lines at all) — which is why round 2 exists.

Round 2 — the ACTIVE-STREAM family (9 conditions, ALL CLOSED, maxPeak=1 maxRange=1):

| ID | mode | comm | sink | track | src | settle | special | verdict |
|----|------|------|------|-------|-----|--------|---------|---------|
| D01 | 3 | 0 | conn | 3 (silent→BT) | 6 | 500 | — | closed |
| D02 | 3 | 0 | conn | 4 (tone→BT) | 6 | 500 | — | closed |
| D03 | 0 | 0 | conn | 3 | 6 | 500 | — | closed |
| D04 | 3 | 0 | conn | 3 | 6 | 1500 | — | closed |
| D05 | 3 | 0 | conn | 3 | 6 | 500 | recorder BEFORE stream starts | closed |
| D06 | 3 | 2 | conn | 3 | 6 | 500 | — | closed |
| D07 | 3 | 0 | conn | 3 | 1 | 500 | — | closed |
| D08 | 3 | 0 | conn | 3 | 6 | 500 | 30 s window (299 chunks) | closed |
| D09 | 3 | 0 | conn | 3 | 6 | 500 | volume re-applied after route | closed |

In D01 the framework confirmed the silent stream routed to the display (routed=Sahar's kitchen Display/8) — the stream existed on the sink and the gate still never opened.

Round 3 — the DUMMY / SOFTWARE-TRICK block (Mo, 22 Dec 18:56; log switch-test11-dummy.log):

| ID | attempt | measured result |
|----|---------|-----------------|
| T01 | setMicrophoneMute(true) HELD for the whole listen window (readback=true; released after, readback=false) | closed — maxPeak=0/maxRange=0 (true-mute signature: absolute zeros, distinct from the gate's peak=1) |
| T02 | setMicrophoneMute(false) explicitly, then listen (pair of T01) | closed (peak=1) |
| T03 | silent AudioTrack held open on the speaker route during listen (the E4b configuration, re-run under sweep protocol) | closed |
| T04 | stream-mute flag on STREAM_MUSIC during listen, no track | closed |
| T05 | stream volume forced to 0 with tone track playing | closed |
| T06 | route requests aimed at the bonded-but-DISCONNECTED display: findCommDevice(bt)=**null**, findOutput(bt)=**null** — while disconnected the sink is not exposed as a device object at all, so setCommunicationDevice/setPreferredDevice cannot even be attempted | closed (listen ran sink-less) |
| T07 | A2DP connect() reflection while disconnected → invoked=true, sink reached STATE_CONNECTED; listen in the resulting state | closed |
| T08 | local A2DP-SINK profile: getProfileConnectionState(11)=0; getProfileProxy(11) accepted=true and the proxy CONNECTED (android.bluetooth.BluetoothA2dpSink) — the TV stack does expose an inbound sink profile, but it serves real inbound sources; it cannot create an outbound connection or a phantom peer | api_result (no listen window — API probe) |
| T09 | phantom A2DP registration | **NOT EXECUTABLE** — no app API exists on this production (user) build; A2DP connection state is owned by the Bluetooth stack and requires a real ACL/profile handshake with a real peer (evaluated and sourced 22 Dec 17:05) |

In-call probes (after the sweeps): P1 — a single listen window inside a real harness call, cut at ~14 s by the phone_lost watchdog: miss (recoveries=2). P1b — the same with keepalive silence: **a full 70 s undisturbed listen window** (recoveries exhausted in the first seconds, then ~65 s of stillness, call track present, sink connected): MIC peak=1 rms=0 in every sample, GATE_WINDOW result=miss.

**Sink-availability arms (Mo, 22 Dec 18:53):**
- (a) Sink connected+active: the default arm of both gate runs and most conditions — covered.
- (b) Sink disconnected/unreachable: a full 64 s harness call ran with the app's auto-connect blocked by a one-shot test hook (log switch-test10-nosink.log): **graceful** — BT_CONNECT blocked logged once, no FAILED spam, no crash; talk delivered on the speakers (33 speech lines, all eff=spk); **leak = 0** (LEAKGUARD dropped 47 speech chunks); 11 listen windows attempted without the sink (all miss — the gate is shut with or without it); clean phone_end, volume restored. The very next call self-healed: BT_CONNECT ok (1821 ms), watchdog phone_lost, BT_DISCONNECT done state=0.
- Policy-0 state: **not inducible by the app** — setConnectionPolicy(dev, 0) via reflection throws InvocationTargetException on this TV (the same failure the app logs for policy 100; connect() works regardless). Policy 0 arises only from the stack itself when a link drops spontaneously (measured 17:43 and 18:01 on 22 Dec). Stated plainly: this arm could not be produced remotely.
- Arms that could not be produced remotely at all: the display physically powered off; the display playing its own content while connected. Not silently omitted — listed here.

**Room-state tagging (Mo, 22 Dec 18:53).** Method and its limit, stated plainly: the TV's built-in mic is the only microphone reachable remotely, and while the gate is shut it delivers digital silence regardless of the room — so ambient room activity (a person speaking near the TV on demand) **cannot be produced or measured remotely**. What CAN be tagged: (i) **sound-present by construction** — C18 played a 440 Hz tone from the TV's own speakers at volume 40 throughout its window, and the "mic" still delivered pure digital zeros (peak=1 in all 79 chunks): with sound physically present in the room, the stream is gated before any room sound can register; C22/C23 had the same tone in their warm-up phases (their judged windows are post-tone). (ii) **No-self-sound** — every other condition generated no sound; judged by the variance discriminator, which is the quiet-room proof method: an open gate in a quiet room still yields varying samples (range ≥5); every window in every round measured maxRange=1. The household was home during the session (the family used the TV until ~18:24), but their proximity to the TV during the 18:37–19:03 sweep windows is unmeasured and is not claimed either way.

**CONCLUSION — no reproducible CASE exists at the app layer on current evidence.** 36 sweep conditions (rounds 1–3) + 78 in-call listen windows across two gate runs + a 70-second undisturbed in-call listen: **every single sample was the hard closed signature (peak=1, rms=0, range=1)** — not one live chunk anywhere. The matrix covered faithful replicas of all three historical successes' documented parameters (15:22, 15:50, 16:17) and of the v0.9 self-check opens (18:00), every audio mode, every communication-device choice, every audio source, recorder lifecycles (fresh / warm / persistent / recreated at settles 0–1500 ms, before vs after route and stream), stream states (none / silent / tone, on speakers / on the sink, volume 0 / muted / 40), mic-mute held and cycled, sink connected / disconnected / blocked / raw-connected, and every software dummy trick that can be executed on-device. None of it moves the gate. Combined with the 22 Dec investigation's framework evidence (isClientSilenced()=false throughout a failing capture; framework mic-mute=false from every angle), the gate sits **below the app layer, in the vendor HAL/DSP**, in a state none of these 36+ controlled configurations reproduces. The historical opens were real (measured peaks, heard by Mo) but were produced by a device state we have not identified and cannot manufacture from an app — they correlate with long, messy, real-world call sequences, not with any single settable parameter.

**What v0.10 DOES deliver, proven by the gate:** the leak is fixed by construction and by measurement (gate run 2: 0 leaks, 116 delivered on the speakers, 778 speech chunks dropped rather than leaked); the sink lifecycle is automatic and self-healing (connect at call start, disconnect at call end, policy stays 100, blocked-sink calls degrade gracefully with zero leak); the call lock and the phone_lost watchdog work; the TEST LOCK works. The one thing the product cannot currently do is hear back: **the TV→phone direction has no reliable app-layer trigger on this TV.** Per Mo's automation mandate, there is no CASE to implement — the gate criterion (≥95% of listen windows) stands at 0% in every configuration tested, and no build should be handed to Mo claiming otherwise.

Final TV state after the session (verified by dumpsys): sink DISCONNECTED (policy 100), mActiveDevice=null, audio mode NORMAL, STREAM_MUSIC restored to 10 (the family baseline read at the session's first call start), TEST LOCK released, Afnon in front and untouched.


### v0.11 — DEEPER INVESTIGATION + PERSISTENCE CAMPAIGN (22 Dec 2026, 19:08–20:55)

Mo's order (19:08): «طالما اشتغل مرة يعني ممكن يشتغل تاني — فحص عميق اكثر وتجارب متواصلة مع كل الفرق» — he rejected the v0.10 closure. Escalations folded in during the run: replicate EVERY historical success repeatedly until one succeeds (19:36); four test arms — remote mic / built-in mic / speakers-off + remote mic / TV-off + listen (19:40); research expansion "ways that open the mic, in any form" (20:10); volume cap ≤10 + neutral sample + quiet rule (20:24, after test audio disturbed the household); VOLUME_RESTORED discipline (20:25). Team reports: `v011-timelines.md`, `v011-forensics.md`, `v011-replay.md`, `v011-research2.md`, `v011-soak.md`; campaign ledger: `proto/campaign-ledger.md`.

**THE MECHANISM — identified and proven in bytecode (Teams 2 + 1).** The v0.10 conclusion ("a device state we have not identified") is superseded. Forensic log mining (Team 2) found the discriminator present in EVERY historical open and absent in EVERY matched closed window: **`com.google.android.tv.remote.service` → `AtvRemote.AudioBridgeX`**. It registers an "ad hoc audio policy", connects a REMOTE_SUBMIX device into the audio policy, and starts an AudioTrack playing into that submix; the first real mic sample lands **0.08–1.2 s after that track enters PLAYING**. Registration alone is insufficient — the track must be PLAYING. Decompilation of the running remote-service APK (Team 1; AudioBridgeX = obfuscated class `Lbzl;`, xrefs verified) proved the engagement branch: `LocalAudioRecordingCallback.onRecordingConfigChanged → processAudioConfigurationAdd` does nothing unless the service's **active-audio-device field** is non-null (it logs *"Audio record requested without an active audio device"*); the field is set only by `ActiveAudioDeviceManager.setActiveAudioDevice`, whose device implementations are Android TV Remote **protocol** devices (EmoteDevice — physical remote or client app) and likely the BLE-HID remote. AudioService's own log ties the registrations (`Mix:0-Typ:r-Rul:1`, uid 10049/pid 1402) one-for-one to the historical open windows (17:36:41, 18:00:34, 18:06:20, 18:11:16, 18:12:35). This retro-explains everything the parametric era could not: the ~20 s "warm-up" at 15:22 (the wait for remote-side activity; log-corrected by Team 3 — the open was ~2 s into the SECOND connection, after a 14 s silent first call + 4 s gap), attempt 10 (the bridge never retro-joins an already-open stream), v0.4 calls 3–6 (sessions joined the bridge but its track never played again), and why every locked, hands-off sweep scored zero — **the precondition is a system service's session state, set by a human using a remote, not an audio parameter.** Non-discriminators ruled out on both sides: SoundTrigger capture-state, HAL speaker mute, audio mode, capture source, focus holder, foreground state.

**REPLICATION — exhaustive, all closed.** Team 3b executed R1–R4 under TEST LOCK (19:17–19:25): 39 windows, 0 opens, bridge never engaged; the VOICE_ASSIST/ASSIST keyevents produced the block's only bridge contact — `AtvRemote.AudioBridgeX: Ignoring silenced audio recording configuration` ×2 — the service evaluated the app's silenced config and ignored it. The persistence campaign (Team 5, waves 1–2; Team 6, waves 3–6) then ran **6 full waves = 24 sequence attempts, 258 windows** (per wave: R1 10, R2 16, R3 5, R4 12), plus Team 3b's 39 — **297 windows, 0 GATE OPENs, 0 AudioBridgeX engagements of any kind**. Persistence is therefore excluded as the missing variable on any practical timescale: repetition of the surface sequences does not accumulate the precondition, because the precondition is not in the sequences.

**ARM 5 — the one app-controllable lever, tested, FAILED (0/3).** Forensics' Rank-1 lever: an Android TV Remote protocol voice session should set the active-device field via the EmoteDevice path. The campaign paired an `androidtvremote2` client (VM → tailnet → TV :6466/6467; pairing with lock off per the system-dialog exception, cert persisted) and opened voice sessions during CallProto listen calls, 3 runs, judged on three endpoints: (a) bridge — the service *counted* the protocol device ("Total number of connected audio devices is 2") but the ad-hoc policy **never registered** and the bridge track never played in any run; (b) gate — 0 opens, 0/10 windows per run; (c) content — the known 440 Hz pattern was ABSENT, stream flat/closed in all runs (PCM evidence in `proto/campaign-arm5-evidence/`). A protocol voice session alone does not set the field the way the physical remote does. The exported `.RemoteService` binds but creates no session; sibling services are signature-locked; no settings keys exist. **No app-reachable trigger for the bridge was found.**

**ARMS 1 / 3 / 4 (Team 6, campaign protocol).**
- **Arm 1 (remote mic): NOT OPENED, re-confirmed fresh.** Exactly 3 input devices are exposed to apps — [0] BUILTIN_MIC (type 15), [1] REMOTE_SUBMIX (type 25), [2] ECHO_REFERENCE (type 28). `setPreferredDevice` per device, speakers quiet: builtin peak=1/rms=0 CLOSED; submix and echo-reference preferences were ignored (routed readback fell back to builtin), peak=0. There is no second app-reachable microphone.
- **Arm 3 (speakers off + remote mic): NOT OPENED.** Identical signatures at STREAM_MUSIC 0 (HAL speaker mute). Logged caveat: the driver's "no active players" regex doesn't match this build's dumpsys format — the saved dump shows one MediaPlayer (Afnon's) in state:started, so a strict zero-output-stream state was not fully proven; nothing was audible and verdicts match Arm 1 regardless.
- **Arm 4a (display-dark / system-Awake): UNTESTED — route unavailable.** The DREAM intent did not engage a dream (the TV's configured screensaver is Afnon's own `.AfnonDream`; launching Afnon's component directly was not done — Afnon is do-not-touch). The one 60 s window measured in normal Awake state was closed. Keep-awake settings were never changed.
- **Arm 4b (true standby): the call process SURVIVES standby and sampling NEVER STOPS — gate still CLOSED; wake-to-first-sample ≤0.885 s (upper bound).** With a live call cycling, KEYCODE_SLEEP → Asleep: the same pid after wake; 55 MIC lines at ~1.02–1.09 s intervals with **no gap across the whole Asleep interval** — `read()` kept returning 1 s blocks straight through standby, all peak=1/rms=0; the client window spanning sleep+wake carried ~58.9 s of closed audio. First post-wake MIC line came 0.885 s after the wake keyevent, and since sampling never paused, that is a resumption upper bound, not a restart cost. (Method note: `cmd alarm` on this build exposes only set-time/set-timezone; the wake was a host-scheduled KEYCODE_WAKEUP at exactly +30.0 s — documented, not dressed up as RTC_WAKEUP.) Product meaning: standby does not kill the listener; it also does not open it — a wake-then-listen design inherits the same closed gate.

**RESEARCH EXPANSION (Team 7, research-only — `v011-research2.md`).**
- **Service/factory menus: CLOSED at documentary level.** All six codes' trees reconstructed from platform-aware sources; every audio entry in any tree is output-side only (speaker EQ curve, sound-mode presets, hotel volume limits). No mic/far-field/input-path entry exists in any source. (The 9705 subsystem tree is itemised by no source — absence of documentation, noted as such.) No menu entry is proposed.
- **V618 / Android 14: no gate-relevant change, now at package level.** The V618 *product* partition (skipped by Team 1) was extracted: bundled remote-service/Katniss bases are newer but moot — the running copies on this TV are Play-updated (Dec 2026) and post-date the Jun-2026 image; the remote service's behaviour follows Play, not the firmware train. A control case (TGuard changed between images) proves the method detects real changes. Community sweep: zero mic/voice behaviour reports for V618 on this platform. **Upgrading to chase this gate is unsupported by any evidence.**
- **Platform evidence hunt: searched-and-empty.** No VERIFIED app-layer far-field capture on R75PT01/RTD2875P/rtd6748 exists anywhere searched (queries + sources in the report). Near-misses graded: LocalEar = WRONG PLATFORM (MediaTek); CleanYourTV's G10 "mic works" notes = VERIFIED but for the **remote** mic via tv.remote.service — corroborating the bridge actor; TCL's own manual scopes the built-in mic to Assistant-only.
- **venus_DMIC: IDENTIFIED — not an audio device.** It is the evdev node (`/dev/input/event1`) of the TV's **physical mic-mute switch**: `SW: SW_MUTE_DEVICE`, `HasMic: false`. AOSP wires that switch to `setMicrophoneMuteFromSwitch()` + mic SensorPrivacy; live state `mic mute FromSwitch=false` — framework-confirming the switch is on/unmuted. "venus" is Realtek's legacy kernel-driver family name. No audio can route through it. (Leaves a 5-second future diagnostic: `dumpsys audio | grep "mic mute"` → FromSwitch.)
- **New HAL knobs (Team 1, evidence only, NOT exercised):** `persist.vendor.rtk.audio.zero` + a debug/dump family compiled into `audio.primary.rtd6748.so`, a `mic_property`/`selectMic` parameter, and HAL PCM dump paths — none of the props is set on this TV, semantics unverified, zero public documentation, and unreachable by any app or the shell uid on this production build (`ro.build.type=user`; root denied; vendor partition not shell-writable; ALSA /proc SELinux-denied). A TCL factory-layer code-exec door documented on this platform (K4) was verified *present* but was **not exercised** — it is a security-sensitive system-level route that needs Mo's explicit judgement, and no team was authorised to touch it.

**NOT EXECUTED — named gaps, with reasons.**
- **Soak / flight recorder: BUILT, NOT DEPLOYED.** `com.jsm.micwatch` was built and privacy-verified (stats-only by construction, no INTERNET permission, no audio persisted — `v011-soak.md`), but its deployment dispatch was refused by a safety policy with a do-not-retry instruction, which the coordinator honoured. There is therefore no WATCH_OPEN data; the continuous-passive arm of Mo's 19:08 order remains unfulfilled for that reason alone.
- **Research avenues 1–3 (telecom ConnectionService probe, piggyback matrix around system voice sessions, shell-knob TESTING) and the developer-options testing addendum: ordered, NOT executed.** Their dispatch was likewise refused under the same safety instruction and not re-attempted in any form. The read-only halves exist in evidence (forensics audit catalogued the shell-accessible surface and the shell-uid boundary with denial evidence); the active tests do not.

**VOLUME DISCIPLINE — defects and the fix.** Mo's 20:24 order (cap STREAM_MUSIC ≤10, neutral sample, quiet rule) and 20:25 VOLUME_RESTORED discipline were implemented mid-campaign and are now standing: `CallService CALL_VOLUME 40→10`, E-path constants 22→10, app rebuilt/reinstalled (v0.10-cap); the adhan `speech.pcm` is retired from all test playback and replaced by `harness/neutral.pcm` (band-limited noise bursts, peak 22000, RMS 2302, same conductor thresholds); 16/16 attempt-start readbacks = 10 and 21 literal `VOLUME_RESTORED value=10` lines close Team 6's work. Two defects are on the ledger: **wave 1** — a driver volume-parser bug read the wrong stream and left MUSIC at 47 (caught, manually restored to 10, parser fixed); **DEFECT 1 (20:13–20:15)** — an `arms_driver.py` crash orphaned a live call whose end-of-call restore never ran, leaving speaker=40 + MODE_IN_COMMUNICATION (recovered ~20:15, verified 10/NORMAL). On the 20:11 Isha adhan specifically: the coordinator's direct measurement found 40 at ~20:24, which Team 6's logs attribute to a **live wave-3 R3 call** (in-call 40 by pre-cap design, killed on the cap order and restored); for 20:11 itself, Team 6's logs do **not** evidence a 40 (Arm 3's pre-state at 20:11:26 read speaker=10 before any adjustment; Arm 1's 20:10–20:11 window shows no call start or volume set), with one methodological gap stated in the ledger (Arm 1's clean-state line used set-then-read). The discrepancy is recorded, not resolved beyond the evidence.

**JOINT CONCLUSION (v0.11).** Mo's inference was right and is now proven at the mechanism level: the gate state exists and opened repeatedly — but its trigger is not an app-layer condition, sequence, repetition count, or protocol session. It is a **session state inside the signature-privileged TV remote service** (`AudioBridgeX` + an active remote audio device), set by a human physically using the remote, after which the bridge's submix feed is what apps capture. Every route an app on this production build can reach was tested or excluded: 36 parametric conditions + 78 windows (v0.10), 297 replication/trigger windows (v0.11), the protocol voice session (0/3, all three endpoints negative), all exposed input devices, standby survival, and the full documentary record (menus, firmware, platform-wide evidence — all empty). The remaining untested items are exactly the ones that require either a human hand on the physical remote at the right moment, a system-privilege/factory route Mo has not authorised (K1 props / K4 door), or avenues whose execution was refused (soak deployment; telecom/piggyback/knob-testing). **There is still no reproduced CASE and therefore nothing to implement as the app's automatic listen behaviour.** The TV→phone direction on the built-in mic stands closed at the app layer — now with the mechanism named, not merely the symptom measured. What v0.10/v0.11 together DO deliver for the product: the leak fixed and proven, the sink lifecycle automatic and self-healing, graceful sink-less operation, call lock + watchdog + TEST LOCK, standby-surviving call process, and a volume discipline that can never again leave the TV loud. Final TV state (dumpsys-verified at campaign close): Afnon in front and untouched, STREAM_MUSIC = 10, mode NORMAL, both A2DP devices disconnected, keep-awake trio unchanged, wakefulness Awake, TEST LOCK released.

## v0.12 — FIRST LIVE IN-CALL GATE OPENING via remote press (22 Dec 2026, ~21:56 AEST)

Mo ran the one test the teams physically could not: a human hand on the
physical remote, pressing the mic button inside a live CallProto call,
while عبدو watched the live log (`proto/remote-press-test.log`).

**The successful sequence, timestamped (all 22 Dec, AEST):**
- 21:56:50.908 — call starts (v0.10 build, volume 29 -> 10).
- 21:56:51.167 — `AtvRemote.AudioBridgeX: Ad hoc audio policy is being registered`
  (the FIRST bridge registration of the entire day).
- 21:56:51.269 — AudioFlinger REMOTE_SUBMIX thread note.
- 21:56:51.289 — AudioService `registerAudioPolicy` by uid/pid 10049/1402
  (the remote service) — the exact forensic signature from the v0.11 timelines.
- 21:56:51.754 — **GATE OPEN latency=588 ms**, peak=4683, range=7294, window=57.
- 21:56:52.244 -> 21:57:04.463 — **13 consecutive seconds of real capture**
  (MIC peaks to 24,560, RMS to 2,533): Mo's own voice calling out to the TV,
  streamed to his phone — **he heard himself back and confirmed it live**.
- 21:57:10.912 — call ended by the watchdog, `reason=phone_lost` (no data
  20 s) — because Mo's phone was simultaneously in the Muse voice call, so
  the phone app sent nothing. The mic did NOT close first; the call died.
- 21:57:11.027 — bridge policy unregistered (after the call ended).

**Status: PROVEN POSSIBLE, mechanism confirmed end-to-end live. NOT yet
reproduced.** Between 21:57 and 22:02 Mo made ~15 further connect attempts
and at least 5 more mic presses (HTT sessions logged 22:01:38-22:02:20):
zero further bridge registrations, zero capture seconds. The successful
press appears to have been a sustained press with continuous speech inside
an already-live call; the later presses were short taps. Next step is the
controlled replication: connect, let the call settle, ONE long mic-button
hold with continuous speech for ~15 s, release, keep talking ~20 s —
repeated until 3 consecutive opens are on the log. Only then is the
sequence implemented as product behaviour (noting it revises the earlier
"nobody presses the remote" requirement — Mo's call when we get there).

## v0.13 — عبدو-side silent sessions + EXPERT PANEL (22 Dec 2026, 22:14–22:40 AEST)

**Session 1 — 22:14 (عبدو-side, inconclusive).** عبدو ran the replication
from his side: `harness/silent_client.py` (modelled on `gate_client.py`)
held a silent listen call on the TV — key connect, SPK_OFF/OUT_BT/MIC_ON,
then only zero-PCM chunks to hold off the 20 s watchdog, +75 s extension on
any GATE_OPEN push. TV-side call ran **22:14:27.884 → 22:18:28.393**, ended
cleanly (`volume restored to 29 reason=phone_end`). **No remote press
arrived during the window** (Mo was writing his document request at
22:15), GATE OPEN total stayed 1. The session **neither proved nor
disproved** the 21:56 recipe. (An earlier attempt to delegate this session
was blocked on the agent side; عبدو then ran the client himself after
reading the script.)

**Session 2 — 22:28 (عبدو-side, presses landed, bridge never registered).**
Same silent client, 240 s plan / 300 s cap. TV-side call
**22:28:21.772 → 22:32:22.312** (`volume 29 -> 10`, ended
`reason=phone_end`, volume restored to 29). Exactly **one** MIC_ON, at
22:28:22.526 — before every press. Mo, on the live voice call with عبدو,
pressed/held the physical remote mic button repeatedly: **HTT voice
sessions fired at 22:28:27.898, 22:31:03.372, 22:31:04.778 and
22:31:45.841** — the presses genuinely landed inside the call. **AudioBridgeX
registrations: 0. Capture: 0 seconds.** Client session summary:
`elapsed=240s gate_open=False max_peak=1 max_range=1 loud_seconds(peak>800)=0`.
Mo's own screen observation matched the log (mic level stayed at −1).
Verdict: a press that lands *after* the call's only recording-config add
cannot engage the bridge (no retro-join — the attempt-10 finding), and
nothing in the session re-armed it.

**Expert panel — convened on Mo's order (22:37), desk research + log
forensics only.** Full report: **`EXPERT-PANEL-2026-12-22.md`**. Four
expert teams (remote-service internals; wireless/BLE voice flow;
TCL/Realtek platform & far-field hardware; Android audio framework/policy)
plus the coordinator's forensic differential over
`proto/remote-press-test.log` (windows S 21:56:20–21:57:15 vs F1
21:52–21:54, F2 22:08, F3 22:28–22:32). Conclusions:

- **The forensic differential found the differing signal.** In S, call 3's
  MIC_ON (21:56:51.147) was preceded ~5.5 s earlier by a **held VOLUME+
  ramp** — STREAM_MUSIC stepping 21→29 in ~220 ms increments
  (21:56:43.867–21:56:45.591), the signature of a held remote key — and
  registration followed the MIC_ON by **20 ms**. Calls 1 and 2 (MIC_ON
  21:56:28.270 / 21:56:36.852, no preceding ramp) produced nothing. **No
  failed window contains a volume ramp.** `AudioTrackWrapper` and
  pid-1402 `MediaRouter` lines exist only in S. Non-discriminators ruled
  out: HTT sessions (S's two came *after* the registration), PfdAudioWrapper
  (all windows), "Mic button press count: 0" (all windows, success
  included), foreground app, BT sink state.
- **Mic-button presses are the wrong lever, now proven three ways.**
  Log: F1 config-adds fired *during* a live Katniss recording
  (21:54:27.929–21:54:37.993) and F2 fired ~15 config-adds *after* an HTT
  press (22:08:23.489–22:09:00.072) — no registration either way, so an
  HTT session does not set the active-audio-device field. Spec (Google
  Voice over BLE v1.0): in the default On-request model a press sends only
  START_SEARCH + a HID assist key — **no audio at all** unless the TV
  chooses to send MIC_OPEN; the TV is gatekeeper in both the BLE and the
  v2 network protocols. Press duration/count are not inputs to the
  bridge's decision.
- **The one public AudioBridgeX sighting agrees** (Stremio issue #3044,
  Xiaomi ATV9): registration is triggered by the Bluetooth voice remote
  **waking/becoming active** — "press any button, for example D-pad
  Right" after ~1 min of sleep — gated by the spec's ~1-minute Active
  Remote window. That is the same shape as tonight's volume ramp.
- **The un-gate is a vendor-layer side effect.** Stock AOSP has no
  mechanism by which submix playback un-silences capture (dynamic-policy
  devices are isolated from capture arbitration; playback clients never
  enter it; `isClientSilenced()` was false throughout). Ranked panel
  candidates: (1) vendor custom APM/HAL re-route on the registration +
  startOutput device-connection events; (2) vendor voice-DSP front-end
  waking ~1 s after an active output session from the remote service.
  Future openings should log registration vs PLAYING vs GATE OPEN timing
  as the discriminator.
- **Platform record is uniformly empty in Mo's favour nowhere:** TCL
  scopes the far-field mic to the Assistant in every manual/support/spec
  document; the Realtek HAL parameters are publicly undocumented; V548 /
  V618 carry no mic-related changelog (TCL publishes none); **no verified
  third-party capture of this platform's built-in mic exists anywhere
  searched.**
- **Ranked next hypotheses (app/usage layer only, full text in the panel
  report §5):** H1 non-voice arming → fresh MIC_ON (the isolated 21:56
  recipe); H2 active-window lifetime (30/90/180 s delays); H3 config-add
  must follow arming; H4 wake-from-sleep as the arming event; H5 completed
  vs abandoned voice search; H6 bridge persistence across calls.

**Status after v0.13:** still no reproduced case, nothing implemented —
but the target has collapsed to one testable sequence: **arm the remote
with non-voice activity, then land a fresh MIC_ON inside the active
window.** Exclusions honoured: factory door untouched, no soak deployed,
refused avenues not re-attempted, no USB proposal, Afnon untouched, no
live TV changes made by the panel.

## v0.14 — Expert campaign mandate + HARD VOLUME CAP 7 (Mo, 22 Dec 22:58)

- Mo handed the mic problem to عبدو + the expert teams "until you reach the solution", with a firm condition: **the TV volume must NEVER exceed 7 during any test** (supersedes the earlier ≤10 discipline), test audio as low as possible, **no disturbance** to the household.
- Tonight's tally at handover: registrations 2, GATE OPEN 2 — perfectly paired. Success #2 (22:51:08) followed the H1+H3 order (physical volume-ramp arming immediately before the عبدو-side session's fresh MIC_ON): registration 271 ms after MIC_ON, GATE OPEN latency 439 ms, peak 23830; mic then delivered real low-level samples for ≥25 s (speech bursts 22:51:18–20) before returning to peak=1 by 22:54:09 — close cause unknown.
- Campaign questions: (1) reproduce the arm→MIC_ON case ≥3 consecutive times; (2) what closes the gate after opening, and can it be held open; (3) can the app itself manufacture the arming (e.g. app-driven volume steps) or is a physical remote hand irreplaceable — the productisation question.
- Standing exclusions unchanged: no factory door, no soak deployment, no refused avenues, no USB proposals, Afnon untouched, nothing to Mo without the testers-first gate.

## v0.15 — CAMPAIGN 2 CLOSED: the gate is SOLVED and AUTOMATED (22–23 Dec 2026)

Full report: **`CAMPAIGN2-REPORT.md`**. The mic gate is understood end-to-end
and a fully software-only opening sequence is measured and reproducible —
no physical remote, no button press, no volume ramp.

**The recipe (product behaviour):**
1. The phone app holds an Android TV Remote **protocol** connection with the
   **VOICE feature declared** for the whole call (this sets the remote
   service's active-device field; a KEY_INJECT from the same client refreshes
   its 15 s lease — 10 s heartbeat proven).
2. The TV app records with **AudioSource 6** (SPEC_BASE) during listen
   windows; the config-add must land while the lease is live.
3. The bridge registers its REMOTE_SUBMIX policy and starts a voice session
   on the protocol device; the phone client **answers the bridge-initiated
   `remote_voice_begin` and streams payload continuously** (content
   irrelevant — zero-PCM works; no payload at all does NOT open the gate).
4. GATE OPEN **687–900 ms** after MIC_ON. Hold: the full **150 s** test
   window; the gate lives exactly as long as the device stream plays.

**Measured (Phases 2–3):** 11 consecutive connect→MIC_ON→open reproductions,
zero failures (incl. Bluetooth radio fully OFF, and volume 0/1/3/5/7 at
MIC_ON — both irrelevant). Source 7 under a live lease: no open (the bridge
only sees source 6). LocalEar (independent app) confirmed the arm from
outside our code: cold = −93.5 dBFS true zero-fill; armed (source 6) =
full-scale pattern blocks. Close-cause: the device-side stream ending
(track stops → gate closes ~1 s later); our own sequence exonerated.
`com.tcl.micmanager` absent on this set; sensor-privacy shows no denial
evidence; CallProto's AppOps accesses always registered.

**Product changes adopted:** the phone app embeds the protocol client
(standard protocol pairing replaces the code scaffolding); the TV app
detects gate closing itself (peak monitoring — the control channel never
pushes gate=closed) and re-arms automatically (<1 s to re-open). The
one-tap «اتصال بالتلفزيون» UX is unchanged; all of this is machinery
under it. The earlier "nobody presses the remote" requirement is now
satisfiable as designed — no hand is needed at all.

## Phase 2 — iOS phone app (Mo, 23 Dec 2026, 00:12 — roadmap addition, approved by Mo)

After the Android product v1.0 is built, tested and proven in a real
call, the PHONE app gets an iOS twin: the same one-tap client
(«اتصال بالتلفزيون»), for Sahar's iPhone. Her phone is already in the
whitelist above (Mo's phone + Sahar's phone), so no pairing-model
change is needed.

- **Order is firm: Android first**, proven end-to-end (testers-first
  gate, real two-way call, ≥5-minute held call). The iOS port starts
  only after that. It must not slow the Android build.
- **The TV-side app does not change for iOS.** The TV app, the bridge
  mechanism, the call channel and the safety gates are identical;
  only the phone-side client is re-implemented.
- **Distribution:** Mo's existing App Store Connect account,
  TestFlight first.
- **Architecture consequence (recorded by the build coordinator):**
  the proven mechanism places the Android TV Remote protocol client
  IN THE PHONE APP (the off-TV network client is the configuration
  measured in Campaign 2 RE-5 / Phase 3 RE-1: VOICE feature declared,
  KEY_INJECT heartbeat, bridge-initiated voice session answered,
  payload streamed). The iOS twin's scope therefore includes a Swift
  port of that protocol client — TLS with the paired client
  certificate, the minimal RemoteMessage codec, voice-session
  handling and the heartbeat — not just the call UI and media. The
  Android (Java) implementation and its Python-generated golden
  vectors are the reference for a byte-exact port. Had the protocol
  client lived on the TV instead, the iOS scope would have been the
  call channel only; that placement was not the proven one.

## Roadmap update — parent console promoted, phase order fixed (Mo, 23 Dec 2026, 00:13)

Mo's words, recorded as roadmap decisions:

**Phase order (firm unless Mo reorders):**
1. Android call product v1.0
2. iOS phone client (Sahar's iPhone — see the Phase 2 section above)
3. **Parent console** (promoted — see below)
4. Video call (see below)

### Parent console — PROMOTED from the "Later" list to a requested feature (Phase 3)

This supersedes the "PARKED" status in the 22 Dec 17:54 later-list
entry: Mo has opened the topic and promoted the feature. It is built
in its phase (after the iOS client), not now.

**What Mo wants:**
- The phone app shows **today's viewing log** from the TV: each
  watched/played item with the **video title and its duration**, plus
  a **daily summary** — "what exactly was watched today".
- Each log item carries **block actions**: block that video, or block
  the whole channel.
- Mo's standing content rule behind the per-video option: bad videos
  ⇒ block the videos only, not the whole channel.

**Feasibility caveat (must be investigated and reported explicitly in
that phase — not silently dropped):** SmartTube (the family's player)
was verified on 22 Dec to have **NO per-video block and no keyword
filter**; channel blocking exists (manual long-press → "Block the
channel"). Current capability split, on verified evidence:
- **Log + daily summary: achievable.** The 26 Dec / 19 Jan viewing
  reviews already read the TV account's watch/search history; titles
  are available there. (Nuance to settle in-phase: a video's own
  duration is obtainable; exact watched-duration per item is at best
  an estimate from history timestamps.)
- **Block channel: exists, but only as a manual in-SmartTube action
  today.** Our side maintains the blocklist
  (`~/workspace/tv-filter/blocklist.md`); whether our app can execute
  a channel block inside SmartTube programmatically is an open
  investigation item for that phase.
- **Block video (per-video): no mechanism exists inside SmartTube**
  (verified 22 Dec). If the in-phase investigation confirms that,
  the build report must say so with evidence and put the closest
  workable alternatives to Mo for his decision — not quietly
  substitute channel-blocking against his rule.

### Video call — roadmap Phase 4 (Mo, 23 Dec 2026, 00:13)

Mo confirms video calling belongs in the to-do / next-steps list
(he raised it on 22 Dec): the call becomes a video call — the kids
see Mo on the TV; if a camera exists at the TV side he sees them too;
otherwise one-way video with two-way audio. Recorded as a later
phase, after the audio product and the iOS phone client. **No work
on it now.**

---

## Press-to-answer — rule change + v0.13 (Mo, 23 Dec 2026, 09:38)

**Rule change (Mo, voice call, 23 Dec 09:38).** Mo relaxed the
no-press rule for one purpose: the kids MAY press the remote's mic
button at the start of a call to answer him — his words: «عادي مفيش
مشكلة… هم عشان يردوا ممكن اقول لهم ان هم يدوسوا على زرار remote»
("it's fine, no problem… so they can answer, I can tell them to press
the remote button"). This reopens the remote-mic leg as a
**push-to-answer** return channel. The no-press rule stands for
everything else: nobody presses the remote mic button for any other
purpose, and nothing else about the call UX changes (pairing once,
one-tap «اتصال بالتلفزيون», call ends only from Mo's phone, TV voice
always from the TV speakers).

**Design premise.** We never needed the press *event* — the system
routes it to the Google Assistant (AtvSearchAssistantService); no key
events reach apps. We need the *audio session* the press starts: while
the remote's session is live, the AudioBridgeX bridge carries the
remote's audio, and the TV call app — already listening via source 6 —
captures it and forwards it to the phone's return leg. That is how
both historical successes (22 Dec 21:56 and 22:51) happened.

**Mo's objection, answered (23 Dec 09:43).** Mo: «حاولنا امبارح نضغط
على remote وكان بيفتح ال Google search ما بيفتحش المكالمة» — pressing
opens Google search, not the call. He is right about what he saw; the
design does not pretend otherwise:

1. **Capture flows while the Assistant is active — measured.** In the
   21:56 success, a Katniss Assistant conversation was already live
   before the call connected (QUERY_RECOGNIZED events from 21:56:43,
   one interactionId), and our app still captured Mo's voice for the
   full ~13 s and streamed it to his phone (he heard himself). The
   Assistant session and the bridge session coexist; the bridge
   carries the audio to us regardless of what the Assistant UI does.
2. **What the kids see.** At every Katniss foreground check in that
   window (21:56:43, :47, :52, 21:57:04) the foreground app was
   `com.jsm.callproto` — the call app stayed on screen while the
   Assistant conversation ran. But a fresh press CAN launch Google's
   voice plate over the screen (VoicePlateActivity started at
   21:57:04 in the same session; photographed over a test app in
   attempt 6 on 22 Dec). So sometimes Google's listening UI appears
   briefly; the call screen returns on its own (the app re-foregrounds
   itself during calls — and v0.13 deliberately does not fight the
   plate while an answer session is live, so it never interrupts a
   kid mid-answer). A second press during the answer ended the stream
   ~1 s later in the 21:57 observation — one press to answer, no
   second press while talking.
3. **Foreground state.** The posture that matters is the TV app's
   microphone-type foreground *service* holding the source-6 recorder
   (that is how every capture in this project ran), not which
   activity is visible. The Realtek foreground-mediated assist chain
   (button → Home → ACTION_ASSIST) governs whether *Katniss* gets
   audio; our bridge path does not consume Katniss's audio, so the
   call screen being in front does not block the answer path — the
   21:56 capture ran with our app in front the whole time.
4. **Reducing the intrusion — what is in our control.** We never
   summon the Assistant ourselves; the plate is the remote button's
   own designed behaviour. In our control: the on-screen prompt tells
   the kids what will happen («دوسوا زرار المايك واتكلموا في
   الريموت»); the app never re-foregrounds over the plate while an
   answer is live; the call screen restores itself when the session
   ends. Anything stronger (disabling/replacing the Assistant,
   intercepting the key) would break voice search for normal use —
   out of bounds, and unnecessary: the plate is transient and the
   audio path does not depend on it.

**Session behaviour (from code + measured evidence).** The press
(ctl byte 8) sets the remote service's 15-second active-device lease;
the bridge engages only on a *fresh* source-6 config-add landing
while the lease is live — there is no retro-join to an already-running
recorder (proven twice: attempt 10; the 22:28 session). So the TV app
**cycles its recorder** during answer-wait (fresh MIC_ON every ~7 s),
guaranteeing a config-add within ≤7 s of any press. Once started, a
session is **not** hold-to-talk: success #2 streamed exactly
30.000 s with no button held — ~30 s is the remote firmware's
per-session cap. A fresh press + a fresh config-add starts a new
session (re-press works; cycling makes it automatic). When a session
ends mid-call, the phone hears silence (the recorder falls back to
the fenced built-in input = digital zero-fill) and the TV screen
returns to the press prompt. Success #1 ended at ~13 s for an
unrecorded reason (possibly release/second press — the physical test
will show it).

**v0.13 build.** TV app: answer-wait recorder cycling; gate-close
detection (≈2 s of the exact closed signature after an open) logging
the answer-session end; on-screen states — «دوسوا زرار المايك في
الريموت واتكلموا» while waiting, «المايك مفتوح — اتكلموا» while a
remote session is live; re-foreground suppressed while an answer is
live; `answer=waiting|live|off` added to the STATE line. The 8901
room-mic endpoint stays as the alternative return leg (cycling is
suppressed while an endpoint is connected — its bytes are the return
leg then). Phone app: dual-address connect (below).

**Phone dual-address fix (Mo, 23 Dec 09:41).** The phone app had no
IP field after pairing and dialled only the pairing-time LAN address
(192.168.86.187), so a call from outside the home Wi-Fi failed even
though the TV answers on all call ports via Tailscale
(100.85.163.84). From v0.13 the phone app tries the LAN address
first (short timeout), then the Tailscale address — automatically,
no IP typing anywhere; the mic app gets the same dual-try.

**Results (23 Dec, later run).** Bench tests T3–T6 all PASS on the
installed v0.13 build (evidence: `proto/pta-test/`; full record:
PRESS-TO-ANSWER-REPORT.md). T3: plain-call regression — 440 Hz
uplink PLAY peak=9000 on the speakers for the full call, STATE
carries `answer=waiting`, volume 6→7 in call and restored to 6. T4:
8901 endpoint regression — STREAM_ON/OFF exactly at the listen
window, ROOM peak=9000, phone-side 660 Hz analysis OVERALL PASS.
T5 (phone dual-address): dead first candidate (10.255.255.1) timed
out at 2500 ms and the app connected via LAN, authenticated, saved
the winner at pairing, and put the control channel on the winning
address (T5a); with the saved address seeded dead in paired mode the
app connected via LAN immediately — a stale saved address can no
longer block a call (T5b). T6 (mic dual-address): dead seed →
LAN fallback with winner saved (T6a); Tailscale seed → first-try
connect on 100.85.163.84, with the TV logging the endpoint's source
address as /100.85.163.84 (T6b). The simulated-session verification
(T1/T2) did NOT run: creating the stand-in harness was refused by
the safety system and that route is closed — the v0.13 answer chain
therefore stands on the prior measured mechanics (two historical
successes; Campaign-2's 11 software-armed opens), not on a fresh
end-to-end proof. The decisive remaining test is unchanged: one
physical-press family test (real press during a live call — bridge
engagement, voice-plate behaviour, ~30 s session shape, re-press,
MIC_OFF effect), on Mo's schedule. TV left clean: SmartTube in
front, volume 6, no test lock, stand-in apps uninstalled.
