# Expert Panel — Why did the bridge open at 21:56 and nowhere else?

**Date:** Tue 22 Dec 2026 (night session, AEST) · **Commissioned by:** Mo
**Panel:** TV remote-service internals · Wireless/BLE voice flow · TCL/Realtek
platform & far-field hardware · Android audio framework/policy · Log forensics
**Scope:** desk research + log forensics only. No live TV changes, no new
on-TV tests, no installs were made for this report.
**Device:** TCL "Smart TV (G10)", R75PT01 / Realtek RTD2875P, Android TV 12,
firmware V8-0008T01-LF1V545. **Evidence log:** `proto/remote-press-test.log`.

---

## 1. The question

Forensics (v0.11, proven in bytecode) established that every historical
opening of the TV's built-in far-field mic coincided with
`com.google.android.tv.remote.service` → `AtvRemote.AudioBridgeX` registering
an ad-hoc audio policy with a REMOTE_SUBMIX device and its AudioTrack
entering PLAYING; the first real mic sample landed 0.08–1.2 s later. The
registration branch (`processAudioConfigurationAdd`) does nothing unless the
service's **active-audio-device field** is non-null.

Tonight produced exactly one new opening (21:56) and ~15 failed controlled
attempts, including the 22:28 عبدو-side silent session in which Mo
pressed/held the physical remote mic button repeatedly inside a live listen
call. The panel was asked: what differed?

---

## 2. Forensic differential (this panel's own log mining)

Windows compared in `remote-press-test.log`: **S** = success
21:56:20–21:57:15; **F1** = 21:52:00–21:54:59; **F2** = 22:07:30–22:09:30;
**F3** = 22:28:00–22:32:30.

### 2.1 The success sequence (S), to the millisecond

| Time | Line |
|---|---|
| 21:56:28.028 / 21:56:36.642 | Calls 1 and 2 start (Mo's phone app); MIC_ON at .270 / .852 — **no registration** |
| 21:56:41.110 | Call 2 ends, volume restored to 20 |
| **21:56:43.867 → 21:56:45.591** | **STREAM_MUSIC index steps 21→22→…→29, one step every ~210–240 ms** (`Tcl_AudioPolicyManager: setStreamVolumeIndex stream 3, index N, device 2`) — the signature of a **held / auto-repeating VOLUME+ key on the remote**; the only TV-side input source |
| 21:56:50.908 | Call 3 starts — `volume 29 -> 10` (the ramp's 29 is the call's found volume) |
| 21:56:51.147 | `CallProto: EXEC MIC_ON recorder state=1 routed=Smart TV/15` |
| **21:56:51.167** | **`AtvRemote.AudioBridgeX: Ad hoc audio policy is being registered`** — **20 ms after MIC_ON** |
| 21:56:51.328 | `AtvRemote.AudioTrackWrapper: Created Audio Track in 36ms` |
| 21:56:51.572 | `MediaRouter (pid 1402): onRestoreRoute() … Selecting route: TV` |
| 21:56:51.666 | `AtvRemote.AudioTrackWrapper: Playing Audio Track in 97ms` |
| 21:56:51.754 | `CallProto: GATE OPEN latency=588ms … peak=4683 range=7294` |
| 21:56:52.244 → 21:57:04.463 | 13 s of real capture, peaks to 24,560 |
| 21:57:03.907 | `AudioTrack(1402): stop(4410): 591360 frames delivered` (≈12.3 s @ 48 kHz — the bridge track played continuously) |
| 21:57:10.912 / 21:57:11.027 | Call ends `reason=phone_lost` (Mo's phone was in the Muse voice call); bridge policy unregistered |

### 2.2 Signals present ONLY in S

- The **volume ramp** (21:56:43.867–45.591). F1/F2/F3 contain **no volume
  ramps at all** — only the 10↔baseline toggles of call start/end restores.
- `AtvRemote.AudioTrackWrapper` lines (4) and the pid-1402 `MediaRouter`
  route-restore lines (2) — the bridge's own machinery; zero occurrences in
  F1/F2/F3.
- The registration itself: across the **entire 73 MB log**, `AudioBridgeX`
  appears exactly **twice** — the 21:56:51.167 registration and the
  21:57:11.027 unregistration.

### 2.3 Signals present in ALL windows (non-discriminators — ruled out)

- **HTT voice sessions**: S=2 (at 21:57:03.988 and 21:57:09.186 — both
  **after** the registration), F1=9, F2=1, F3=5. In the success window **no
  HTT session and no Katniss `#launchVoiceInteraction` precedes the
  registration at all.**
- `AtvRemote.PfdAudioWrapper` (the remote-voice audio pipe): present in
  every window, ~1 per HTT session.
- `KatnissVoiceInteractionUtilsImpl: Mic button press count: 0` — identical
  in every window, success included.
- Foreground app `com.jsm.callproto` (confirmed in Katniss's own
  foreground-app fetch in S) and the BT kitchen-display sink state do not
  differ materially between S and the failed windows.

### 2.4 The failed windows, against the decompiled logic

- **F1:** A Katniss interaction began 21:54:27.264 (press) with
  `START_QUERY_RECORDING` at 21:54:28.454. The running call's gate-recovery
  produced fresh MIC_ON config-adds at **21:54:27.929, 21:54:31.127,
  21:54:34.936, 21:54:37.993 — during the live Katniss recording phase** —
  and a further MIC_ON at 21:56:28.270 with `QUERY_RECOGNIZED` landing at
  21:56:30.035. **No registration.** A mic-button voice session, even while
  actively recording, does not set the field the bridge checks.
- **F2 (22:08):** Call start 22:08:19.284, MIC_ON 22:08:19.491, HTT press
  22:08:22.087, then **~15 further MIC_ON recreations** (22:08:23.489 …
  22:09:00.072) — config-adds landing *after* the press, repeatedly.
  **No registration.** Ordering alone cannot explain F2; the press left the
  field null.
- **F3 (22:28):** One عبدو-side silent call (22:28:21.772–22:32:22.312),
  **one** MIC_ON at 22:28:22.526 — before every press. Presses fired HTT at
  22:28:27.898, 22:31:03.372, 22:31:04.778, 22:31:45.841. No new
  config-add ever followed a press, and the bridge never retro-joins an
  open stream (attempt-10 finding). Session summary (client log):
  `elapsed=240s gate_open=False max_peak=1 max_range=1 loud_seconds=0`;
  call ended cleanly `reason=phone_end`, volume restored to 29.

### 2.5 Named trigger difference (panel's forensic verdict)

**The single most probable trigger difference:** in S, a recording-config
ADD (call 3's MIC_ON, 21:56:51.147) was processed **while the remote
service's active-audio-device field was live — the field having been
(re)set ~5.5 s earlier by non-voice remote activity, the held VOLUME+
sequence of 21:56:43.867–45.591.** Registration followed in 20 ms. In every
failed window, one of the two factors was missing: either the config-add
found the field null (F1, F2 — including config-adds fired *during* a live
Katniss recording and *after* an HTT press), or no config-add followed the
remote activity at all (F3). **Mic-button HTT sessions demonstrably do not
set the field; a held non-voice key, seconds before a fresh MIC_ON,
apparently does.**

---

## 3. Desk research, by expert lens

### 3.1 TV remote-service internals

- `com.google.android.tv.remote.service` is a Google-signed privileged
  component holding `CAPTURE_AUDIO_OUTPUT` and `MODIFY_AUDIO_ROUTING` — the
  exact privileges dynamic-policy registration requires; in the field it is
  "the actual carrier of the remote's microphone audio", and disabling it
  makes the mic button do nothing. (bayton.org package analysis;
  ellsinger.me debloat write-up; cleanyourtv.tools)
- **The only public source naming `AudioBridgeX`** is a forensic report on a
  Xiaomi Android TV 9 set (Stremio bug #3044): its trigger is **not a voice
  session — it is the Bluetooth voice remote waking up**: "The D-pad press
  wakes the Bluetooth voice remote. Google's remote service
  (…AtvRemote.AudioBridgeX) registers an audio policy, which adds a
  remote-submix output device." Reproduction: let the remote sleep
  (~1 minute), press any button (e.g. D-pad Right) → registration follows.
- Mechanically (AOSP `AudioPolicyManager::registerPolicyMixes`): registering
  a mix adds input/output profiles to the remote-submix HW module and
  **connects the complementary submix device** — for a PLAYERS mix the
  `AUDIO_DEVICE_IN_REMOTE_SUBMIX` input is made available. The device/profile
  a capturing client needs simply does not exist before registration.
- **Searched-and-empty:** `AudioBridgeX` anywhere else on the public web;
  AOSP source for the remote service (closed Google app); any decompilation
  write-up; any source tying the v2 protocol's
  `remote_set_preferred_audio_device` message to bridge registration.

### 3.2 Wireless / BLE voice flow (Google Voice over BLE spec v1.0)

- Three **negotiated** interaction models (GET_CAPS/CAPS_RESP): **On-request**
  (mandatory default), **Press-to-Talk**, **Hold-to-Talk** — different flows,
  not one behaviour.
- **On-request:** a press sends only `START_SEARCH` + a HID `KEYCODE_ASSIST`.
  **No audio is sent.** "It is up to the Android TV Device to decide whether
  the audio data will be requested from remote or not using MIC_OPEN
  command." An HTT/START_SEARCH line therefore proves a session was
  *requested*, not that a frame moved — matching tonight's logs exactly.
- **Hold-to-Talk:** `AUDIO_START` on press, `AUDIO_STOP` on release; a hold
  is additionally capped by the Audio Transfer Timeout (spec 15 s–1 min;
  OEM firmware hard-codes 15 s). A clean 15 s hold is not a way to hold a
  session open.
- Streaming requires BLE connected + notifications enabled on the ATVV audio
  characteristic + a stream trigger. Failure modes producing *a session
  with no audio* include: host never sends `MIC_OPEN`; `MIC_OPEN_ERROR
  0x0F02` (remote outside its **Active Remote Timeout**, recommended
  ~1 minute, reset by button activity); `0x0F80` (PTT/HTT in progress —
  MIC_OPEN cannot interrupt). A `MIC_CLOSE` with a non-matching stream_id
  is silently ignored, so overlapping sessions can outlive their closes.
- The v2 network protocol is the same shape: `start_voice()` sends
  `KEYCODE_SEARCH` and waits for the TV to send `remote_voice_begin` — **the
  TV is the gatekeeper in both transports**; a client cannot force the
  audio path open by pressing, holding, or sending more keys.
  (tronikos/androidtvremote2 source)
- Independent field corroboration (CleanYourTV, G10 hardware): with Katniss
  enabled but the remote-service bridge disabled, "the Assistant opens,
  takes AudioRecord (inputSource 6, VOICE_RECOGNITION) and records silence,
  because the audio never leaves the remote."
- **Panel inference (labelled):** the bridge has a purpose only while
  (i) a voice/audio session is in the audio-flowing state and (ii) a
  consumer is recording. Tonight's success — rapid repeated activity plus
  continuous speech — fits overlapping/restarted sessions keeping an audio
  path alive across presses (§4.7.4) and host session extension under
  continuous speech (MIC_EXTEND every 5–10 s).

### 3.3 TCL / Realtek platform & far-field hardware

- **Every TCL document scopes the built-in mic to Assistant use only**:
  manuals (C655 = R75PT01) describe it solely as "Hands-free TV Voice
  Control" — physical MIC switch ON + "Hey Google", ≤2 m, always-listening
  standby note. TCL's support page: hands-free voice is separate from the
  remote mic and must be enabled independently. Spec sheets: "Hands-free
  voice input via built-in MIC" — listed only as a voice-input feature.
  No source offers any other consumer of the far-field mic; "third-party
  apps are blocked" is never stated as a quote — the scoping is total, the
  exclusion is inference.
- On this exact platform (CleanYourTV's tested G10 / RTD2875P unit): the
  remote mic press produces **no `/dev/input/event*` key events**; voice
  goes over the Bluetooth audio channel; the press starts the search
  assistant service inside `com.google.android.tv.remote.service`;
  disabling that package killed the mic, re-enabling only it restored it.
- **Searched-and-empty:** any public documentation of the Realtek HAL
  parameters (`persist.vendor.rtk.audio.zero`, `mic_property`, `selectMic`)
  — the HAL is closed, names exist only as binary strings; any
  mic/voice/Assistant change in firmware V548 or V618 (TCL publishes no
  per-version changelogs; community listings carry build metadata only);
  `ro.feature.audio_farvoice` documentation; and **any verified report,
  anywhere, of a third-party app capturing this platform's built-in
  far-field mic** (near-misses are all remote-mic captures on other brands,
  or USB-mic requirements — e.g. Google Meet on Android TV expects USB).

### 3.4 Android audio framework / policy

- **Stock AOSP contains no mechanism by which submix playback un-silences
  another app's capture.** Dynamic-policy devices are deliberately isolated
  from normal routing and capture arbitration; virtual sources are exempt
  from and invisible to the concurrent-capture competition; a playback
  client never enters `mAudioRecordClients` at all. Framework silencing
  would also have set `isClientSilenced()=true` — measured **false**
  throughout — and produces exact zeros, not a peak=1 floor.
- Registration *is* a device-connection event in the APM
  (`setDeviceConnectionStateInt(REMOTE_SUBMIX, AVAILABLE)`), which forces
  re-evaluation of outputs/inputs and patch re-creation.
- **Most plausible framework-level explanation (ranked):** (1) a **vendor
  custom policy manager / HAL re-route** triggered by the registration +
  `startOutput` events belatedly applying the app's input patch / mic
  route; (2) a **vendor voice-DSP front-end power-gate** woken by an active
  output session originated by the TV's own remote/voice service, taking
  ~1 s to open — matching the observed 0.08–1.2 s lag. Both are vendor-layer
  hypotheses; neither is an AOSP mechanism.
- **Discriminators for any future opening** (log-side, no app change):
  whether the app's input descriptor/patch changes at the boundary
  (candidate 1) vs. nothing in the policy dump changing while HAL data
  starts ~1 s after `startOutput` (candidate 2); and whether capture onset
  tracks the registration line or the PLAYING line across openings.

---

## 4. Joint verdict

1. **The 21:56 opening was not caused by the mic button.** No HTT session
   or Katniss launch precedes it in the log; the two HTT sessions in the
   window came after. The registration followed call 3's MIC_ON by 20 ms,
   and the only fresh remote activity before that MIC_ON was the held
   VOLUME+ ramp. The panel's single most probable trigger: **a fresh
   recording-config add landing while the remote service's
   active-audio-device field was live, the field having been set by
   non-voice remote interaction seconds earlier** — consistent with the
   decompiled precondition (v0.11), with the BLE spec's ~1-minute Active
   Remote window, and with the only public AudioBridgeX sighting, whose
   trigger is the remote *waking/becoming active* (any button), not a
   voice session.
2. **Mic-button presses are the wrong lever.** In the On-request model a
   press only *requests*; the TV decides whether audio flows at all. F1
   and F2 prove the point on-device: config-adds during a live Katniss
   recording, and ~15 config-adds after an HTT press, all found the field
   null. Press duration and press count are not inputs to the bridge's
   decision.
3. **The un-gating itself is a vendor-layer side effect** of the bridge's
   registration + track playback (custom APM/HAL re-route or voice-DSP
   wake). Stock Android neither documents nor permits the observed
   behaviour; `isClientSilenced()=false` already excluded the framework.
4. **Nothing in the public record contradicts the on-device findings** —
   and nothing in it offers a documented route: TCL scopes the far-field
   mic to the Assistant in every document; the Realtek HAL parameters are
   undocumented; no firmware changelog mentions the mic; no third party
   anywhere is verified capturing this platform's built-in mic.
5. **Status unchanged in kind, sharpened in target:** there is still no
   reproduced case and nothing to implement as automatic behaviour — but
   the search space has collapsed from "any audio parameter" to **one
   testable sequence: arm the remote (non-voice activity) → fresh MIC_ON
   inside the active window.** Section 5 ranks the tests.

*Exclusions honoured throughout: the TCL factory/diagnostics door was not
touched or re-delegated; no background mic-watcher/soak was deployed; the
telecom-ConnectionService, voice-session-piggyback and shell-knob avenues
were not executed in any form; no USB purchase is proposed; Afnon
untouched; no live TV changes were made.*

---

## 5. Ranked next testable hypotheses (app/usage layer only)

Each test is judged on the TV log: `AudioBridgeX … registered`,
`AudioTrackWrapper … Playing`, and CallProto `GATE OPEN` / MIC peaks.

**H1 — Non-voice arming (the 21:56 recipe, isolated).** Hold VOLUME+ (or
press D-pad repeatedly) for ~2 s, ending ≤10 s before starting a listen
call. *Confirm:* registration within ~100 ms of the call's MIC_ON + GATE
OPEN, on 3 consecutive attempts. *Refute:* 3 consecutive armed attempts
with no registration.

**H2 — Active-window lifetime.** Same arming as H1, but delay the call
start by 30 s / 90 s / 180 s across attempts. *Confirm:* registration at
short delays, absent at ≥90 s → the window is ~1 min (BLE spec's Active
Remote Timeout). *Refute:* registration at 180 s, or failure at 5 s.

**H3 — Config-add must follow the arming (no retro-join).** Start the
listen call first, then arm with the remote, then force a fresh MIC_ON
(recorder recreation / second call) with no further remote activity.
*Confirm:* registration only at the post-arming config-add, never at the
arming moment itself. *Refute:* registration at the arming moment with no
new config-add. (F2/F3 already support the negative half; a positive
instance closes it.)

**H4 — Wake-from-sleep is the arming event (the Stremio trigger).** Leave
the remote untouched ≥2 min, then a single D-pad press, then the listen
call within 10 s. *Confirm:* registration at MIC_ON — distinguishing
"wake" from H1's "activity on an already-awake remote". *Refute:* H1
works but H4 never does.

**H5 — A completed voice search arms differently from an abandoned one.**
Complete a full voice search (spoken query, results rendered), then start
the listen call within 10 s; compare against press-and-dismiss.
*Confirm:* registration in exactly one arm. *Refute:* both or neither.

**H6 — Bridge persistence across calls.** After any successful arming,
start a second listen call with no new remote activity. *Confirm:* the
second call captures via the still-active bridge ("Joining in new
recording sessions with the active one", the 15:50 pattern) — one arm
serves multiple calls. *Refute:* the second call is silent and needs
re-arming.

**Standing measurement rule for all six:** log the registration, PLAYING
and GATE OPEN timestamps of every attempt — their relative timing is the
discriminator between the framework team's two vendor-layer candidates
(§3.4).

---

## 6. Sources (selection)

- Google Voice over BLE spec v1.0 (ATVV; interaction models, MIC_OPEN,
  Active Remote Timeout): https://wangefan.github.io/linux_kernel_driver/resources/Google_Voice_over_BLE_spec_v1.0.pdf
- Stremio issue #3044 — the only public AudioBridgeX sighting (remote-wake
  trigger): https://github.com/Stremio/stremio-bugs/issues/3044
- AOSP `AudioPolicyManager::registerPolicyMixes` (submix device connection
  on registration): https://gitlab.e.foundation/e/os/android_frameworks_av/-/blame/91ece572fd4f3015e656b6a2b631941e39654838/services/audiopolicy/managerdefault/AudioPolicyManager.cpp
- AOSP concurrent-capture policy (`updateUidStates_l`, virtual-source
  exemption): https://android.googlesource.com/platform/frameworks/av/+/382a9eaf46/services/audiopolicy/service/AudioPolicyService.cpp
- Remote-service package privileges: https://sysapps.bayton.org/packages/com.google.android.tv.remote.service
- Android TV Remote v2 voice flow (`start_voice` waits for the TV):
  https://raw.githubusercontent.com/tronikos/androidtvremote2/main/src/androidtvremote2/remote.py
- CleanYourTV G10 mic-bridge test + troubleshooting (this platform;
  bridge-off ⇒ Assistant records silence): https://www.armgit.com/armgit/cleanyourtv/blob/main/tests/test_g10_mic_bridge.py ·
  https://git.hancloud.top:8443/repo_clone/cleanyourtv/src/commit/18c244124e85b2c24ea56912539f136b6c5062c9/docs/TROUBLESHOOTING.md
- TCL C655 manual (hands-free voice control scope):
  https://www.manualslib.com/manual/3471950/Tcl-C655-Series.html?page=15
- TCL support — hands-free voice setup: https://tcl.helpjuice.com/set-up-and-use-the-google-assistant-on-your-tcl-google-tv
- Firmware listings (no changelogs): https://github.com/eliotcougar/tcl-guard-manager/blob/HEAD/docs/tcl-tv-firmware-compatibility.md ·
  https://github.com/FaserF/TCL-Discussion-Telegram/blob/HEAD/docs/firmwares.md
- Xiaomi TV remote-mic gating (analogy; remote mic, not far-field):
  https://sanju.sh/tv-voice
- On-device evidence: `proto/remote-press-test.log` (this report, §2);
  `v011-forensics.md`, `v011-timelines.md`, `MIC-GATE-INVESTIGATION.md`,
  SPEC.md v0.11–v0.12.
