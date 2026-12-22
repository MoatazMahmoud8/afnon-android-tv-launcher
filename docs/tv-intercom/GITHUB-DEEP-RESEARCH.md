# GitHub Deep Research — TCL Built-in Mic, AudioBridgeX & the Remote-Submix Gate

**Commissioned by:** Mo, 22 Dec 2026 (23:14) · **Compiled:** 22 Dec 2026
**Scope:** Desk research only — GitHub repos, issues, debloat-list corpora and public issue trackers. No TV was touched. Installing/testing any candidate below is the campaign team's job.
**Target device:** TCL Google TV, Android TV 12, Realtek RTD2875P, firmware line V8-R75PT01 (build family `STT2.230203.001`).

**Problem recap:** the TV's built-in mic gives our app digital silence, except in rare moments when Google's `com.google.android.tv.remote.service` registers its AudioBridgeX remote-submix audio policy shortly after physical-remote activity. Two measured successes on our set both followed a held Volume+ ramp on the physical remote immediately before our app opened the mic; registration appeared ~300–600 ms after our mic opened.

---

## Top leads (summary)

1. **Our exact platform is publicly documented.** CleanYourTV's **G10 list is our exact SoC + firmware build** (Realtek RTD2875P, Android 12, `STT2.230203.001`) and proves on that hardware: a mic press starts `AtvSearchAssistantService` inside `com.google.android.tv.remote.service`, produces **no `/dev/input` key events** (voice goes over the Bluetooth audio channel), and with the bridge missing, katniss opens `AudioRecord` (`inputSource 6`, VOICE_RECOGNITION) and **records silence — "because the audio never leaves the remote"**. That is our symptom, with a named cause. (§4.1, §4.2)
2. **The trigger is generic remote wake, not the mic button and not volume.** The only public naming of AudioBridgeX anywhere (Stremio issue #3044, Xiaomi/Amlogic) says: leave the Bluetooth remote idle ~1 min until it sleeps, press **any** button (D-pad Right in the repro) → AudioBridgeX registers a remote-submix policy immediately. Our Volume+ ramp was probably just one way to wake a slept remote. (§4.3)
3. **`getprop odm.tcl.micmanager.enable` is the cheapest discriminator we have.** The only published value is `false` (MediaTek G05 set), glossed by that list's author as "no far-field mic on this set, the voice remote is the only mic". Our set *does* have a working built-in mic, so whatever our value is, it will either confirm the gate is firmware-configured per model or disprove the gloss. Nobody has published a `true` value. (§3)
4. **Working third-party capture configs are boring — and that's the point.** LocalEar (proven on a TCL built-in mic) and MicLoop both use plain `MediaRecorder.AudioSource.MIC`, PCM-16 mono, **no REMOTE_SUBMIX, no routing tricks, no retry loops**. The differentiators are: never gate on `FEATURE_MICROPHONE` (LocalEar), hold the mic from a `microphone`-type foreground service started *before* recording (MicLoop), and apply huge software gain because a working TV mic delivers ≈ −65…−70 dBFS. (§2)
5. **On TCL Realtek firmware the assist-recording gate is a firmware-mediated foreground chain.** BeyondTV2 (RTD2851 sibling) traced hop-by-hop: physical button → `KEYCODE_SEARCH` → `TclActivityManager` foregrounds the Home activity → `TclWinInjector` clicks its voice button → `ACTION_ASSIST` **in the foreground** → only then does katniss get audio. A background `ACTION_ASSIST` is refused with the log line **`Recording audio is not allowed for this invocation on R.`** — and `input keyevent 84` does not reproduce the physical path. (§4.2)
6. **Enumeration lies.** Kellie's Voice issue #71 (two Philips TVs) and Google Issue Tracker 565796467 (Chromecast HD, filed by the "Mitmi – Family Video Calls" intercom developer) both show a device *labelled* `BUILTIN_MIC` that is not a panel mic — on the Chromecast it behaves as a **virtual remote-mic HAL endpoint** whose content depends on whether the remote bridge feeds it; per-input probe fingerprints differ (zeros vs read error −4 vs constant near-clipped signal). Validating the *routed* device in `dumpsys media.audio_policy` beats trusting `getDevices()`. (§4.5, §5.1)
7. **OnlyTCL's headline "<200 ms direct mic activation" is asserted, not evidenced** — its own scripts say the durable mechanism was the **ASSISTANT role**, and the accessibility interceptor was abandoned. Its real value to us is a ready-made passive diagnostic script and two TCL logcat tags we weren't watching (`PuremicGlobal`, `Tcl_AudioPolicyManager`). (§1)

---

## 1. OnlyTCL — reverse engineering (Mo's priority)

Repo: https://github.com/Isllanrx/OnlyTCL — public, main @ `5a282be`, 5 commits, created 2026-10-25. Target: TCL BeyondTV4 (`Smart_TV_Pro`/`BeyondTV4`), Realtek **RTD2851M** (`rtd288o` family), Android TV 11, kernel 4.19 — sibling platform to our RTD2875P / Android TV 12.

*Retrieval gap (stated by the researcher):* `ClaudeTvAccessibilityService.java` (1,450 B) and `VoicePanel.java` (16,547 B) could not be raw-fetched (HTTP 429 on that batch). Their behaviour is reconstructed from the files that call them, which were read in full. Reconstructions are marked as inference in §1.4.

### 1.1 Realtek platform notes

From `docs/HARDWARE_REALTEK.md` and `.claude/context/device-tcl.md`:

- SoC RTD2851M, 4× Cortex-A55 @ 1.3 GHz, **32-bit `armeabi-v7a` userland**, Mali-G31 MP2, 1.5 GB RAM + 768 MB ZRAM, 1080p60.
- Media decoder `OMX.realtek.video.decoder` (AVC/HEVC/VP9/AV1).
- Display path: Realtek VSC/HWC2 promotes a MediaCodec-fed `SurfaceView` to composition type `DEVICE (2)` (GPU bypassed); the stock WebView/ImageReader path forces `CLIENT` composition and spikes decode latency to 119 ms (HARDWARE_REALTEK.md L32–L72).
- Claimed equivalent commercial lines: TCL S series (32S5295, 40S615, 43S6500), P series (43P615, 50P715, 55P715, P725), C715/C725, Semp TCL on BeyondTV (README L163–L177).
- **No audio HAL files, no `audio_policy_configuration.xml`, and no vendor/etc artefacts exist anywhere in the repo tree** (full recursive tree read via the GitHub API). Every audio finding in OnlyTCL is *dynamic* — obtained from `dumpsys`/`logcat` on the live set. Signal in itself: on this platform the audio policy is only observable at runtime.

### 1.2 The voice-button interceptor — full design

Components (README L148–L149, L181–L186; `apps/claude-tv/README.md` L10–L11):

- `ClaudeTvAccessibilityService` — an **AccessibilityService used as a key-event filter** ("hardware voice button interceptor").
- `ClaudeTvHelper.java` — routing logic the service and smali hooks call into (read in full).
- `VoicePanel.java` — voice UI/session panel; reads its session from a field of the Claude app's `BellModeService`.
- `libclaudetv_rtk.so` — native Rust module; `router.rs` is only a zero-token local command parser (Portuguese voice commands → launch/volume intents). **It does no audio work.**

Keycodes intercepted (`ClaudeTvHelper.java` L65–L69, L83–L85, L294–L328):

| Code | Constant | Note |
|---|---|---|
| 4139 | `KEYCODE_TCL_HOVRING` | TCL-proprietary keycode, defined locally in Helper |
| 219 | `KEYCODE_ASSIST` | Helper comment (L83): TCL can deliver **219 and 231/4139 for the same physical press** |
| 231 | `KEYCODE_VOICE_ASSIST` | |
| 84 | `KEYCODE_SEARCH` | |
| — | `KEYCODE_MEDIA_RECORD` | also in the switch |

- `handleKeyDown()` (L294–L314): only `ACTION_DOWN`, `repeatCount==0`; on any of the above returns `isBellModeRunning(activity) || startFullScreenVoice(activity)`.
- `handleAccessibilityVoiceKey(Context)` (L331–L349): accessibility entry point — if Bell mode or the overlay is already alive, do nothing; else foreground `MainActivity` → `startFullScreenVoice(main)`; else `launchClaudeOverlay(context)`.
- `launchClaudeOverlay()` (L373–L395): explicit intent, action `android.intent.action.VOICE_ASSIST`, class `AssistantOverlayActivity`, flags `NEW_TASK | CLEAR_TOP | SINGLE_TOP | NO_ANIMATION`.
- `startFullScreenVoice()` (L352–L370, L443–L457): intent to `MainActivity` with extras `EXTRA_START_CHAT_MODE="BELL_MODE"`, `EXTRA_VOICE_ENTRY_SOURCE="APP_INTENT"`.
- **Debounce 1,200 ms** (`VOICE_KEY_DEBOUNCE_MS`, L85, L428–L438) — needed precisely because one press can arrive as two/three different keycodes.
- Overlay handling (L140–L261): 72%×85% bottom card, `FLAG_DIM_BEHIND` cleared, BACK does `moveTaskToBack(true)` to keep the process warm "like Katniss" (L220); on configuration failure it falls back to full-screen voice.
- **The interceptor captures no audio itself.** It routes the *key* to Claude's own foreground voice UI; capture happens inside the Claude app's Bell-mode session. OnlyTCL does **not** demonstrate a third-party app silently opening the remote mic — it demonstrates key interception + foreground voice-activity launch.

Enabling the service (`scripts/enable_a11y.ps1` L16–L18):

```
settings put secure enabled_accessibility_services com.anthropic.claude/com.anthropic.claude.tv.ClaudeTvAccessibilityService
settings put secure accessibility_enabled 1
```

**Critical internal warning in the same script (L10–L12, dated 2026-10-05):** the accessibility service filters **ALL** TV keys through the Claude process; **the voice button works via the ASSISTANT role without it**; do not re-enable without measuring input latency. The author's own final position: the durable mechanism is the **Android ASSISTANT role** (`android.app.role.ASSISTANT`); the accessibility interceptor was an earlier, costly experiment.

### 1.3 Audio-path findings

All from `apps/claude-tv/scripts/diagnose_tv.ps1` — a **passive, read-only** diagnostic built to root-cause exactly three things: (1) the remote button (ASSISTANT role / `voice_interaction_service`), (2) **the microphone (physical switch, input devices, policy mixes of the Android TV Remote Service, active recording clients)**, (3) performance.

- **Dump set for audio** (L82–L88): `dumpsys audio`, `dumpsys media.audio_policy`, `dumpsys media.audio_flinger`.
- **Logcat tag filter** (L111–L114) — the author's own list of tags that matter on this platform: `VoiceIo`, **`AtvRemote.AudioBridgeX`**, `AtvRemote.AudioTrackWrapper`, `AudioRecord`, **`PuremicGlobal`**, **`Tcl_AudioPolicyManager`**, `ClaudeTV`, `ClaudeTvA11y`, `BMS-BlockMonitorManagerService`. Independently confirms, from a different Realtek TCL board, that AudioBridgeX is the component that carries remote-mic audio — and names two TCL-side tags we have not been watching: `PuremicGlobal` and `Tcl_AudioPolicyManager`.
- **Summary extraction** (L136–L149): greps `media.audio_policy` for `Policy Mix | remote_submix | REMOTE_SUBMIX | addr=` and the `Available input devices` block, and greps filtered logcat for `VoiceIo|AudioBridgeX|AudioTrackWrapper|PuremicGlobal|dead IAudioRecord`. The author's arming detector is exactly: **watch for a remote-submix policy mix to appear in `dumpsys media.audio_policy`, and watch for AudioBridgeX log lines**.
- Assistant-state dumps (L64–L76): full `getprop`, `settings get secure assistant`, `voice_interaction_service`, `enabled_accessibility_services`, `accessibility_enabled`, `dumpsys role` (ASSISTANT role check).
- `scripts/inspect_tv.ps1` adds: `voice_recognition_service` setting, `ps -A | grep -E 'anthropic|katniss|google'`, `dumpsys accessibility`, `cmd appops get … RUN_IN_BACKGROUND / RUN_ANY_IN_BACKGROUND`, deviceidle whitelist check.
- OnlyTCL's own debloat (`system/debloat/tv_debloat.sh` L6–L22) disables `com.tcl.assistant` and `com.tcl.smartalexa` but **does not touch `com.tcl.micmanager`, `com.google.android.katniss`, or `com.google.android.tv.remote.service`** — the author keeps the whole Google mic chain intact and coexists with Katniss "without input interference" (README L186).

### 1.4 Proven on Realtek hardware vs claimed / inferred — OnlyTCL

**(a) Demonstrated on the author's physical RTD2851M set, with evidence reproduced in the repo:**
- Realtek VSC `DEVICE (2)` composition: `docs/VALIDATION_EVIDENCE.md` L25–L42 quotes an actual `dumpsys SurfaceFlinger` layer dump; 59.988 FPS, 21 ms ping, 0.00% packet loss, 41/41 WebRTC regression tests (L12–L61).
- Debloat effect: 31 packages disabled, free RAM 79 MB → >510 MB, 380 MB ZRAM reclaimed (VALIDATION_EVIDENCE L100–L107).
- ZeusBR: 0 dropped frames over 6.5 min of 1080p60 (L67–L73).
- The §1.3 diagnostic method exists as runnable, internally dated code (2026-10-05 notes) — the author demonstrably ran this dumpsys/logcat workflow against a live TCL set.

**(b) Claimed in the repo but NOT evidenced there:**
- **"Voice Trigger Latency: microphone activation via ClaudeTvAccessibilityService within 200 ms"** (VALIDATION_EVIDENCE L78–L83), README's **"direct physical remote microphone activation"** (L181–L182), and "intercepts … and triggers the voice overlay in < 200 ms" (`apps/claude-tv/README.md` L10–L11). Unlike the video section, **no logcat excerpt, trace, or measurement is reproduced for voice**. Author-asserted, unverified.
- The claim is internally undercut by `enable_a11y.ps1` L10–L12 (§1.2): the working configuration is plausibly "ASSISTANT-role app + its own foreground voice UI", not "accessibility interceptor opens the mic".
- `ClaudeTvAccessibilityService.java` / `VoicePanel.java` internals: inferred from Helper/README/scripts only (retrieval gap above).

**(c) Extrapolation to our RTD2875P — not tested by OnlyTCL at all:**
- Nothing in OnlyTCL touches RTD2875P, Android TV 12, or Google TV. Keycode 4139, the 219/231 duplication, and the ASSISTANT-role behaviour are Android-TV-11 / RTD2851M observations — hypotheses to test on our set, not facts about it. (Proven RTD2875P facts are in §4.1.)

### 1.5 RE tooling & techniques — what OnlyTCL uses, and what each teaches us about our TV

| Technique / tool (source in repo) | What it would let us learn on our TV |
|---|---|
| **JADX** decompilation (README L211) | Decompile `com.google.android.tv.remote.service`, `com.tcl.micmanager`, `com.tcl.systemserver` → find `AtvSearchAssistantService`, AudioBridgeX registration triggers, and what micmanager actually gates. |
| **Ghidra** on NDK/native libs (README L211) | Disassemble Realtek/TCL native audio libs to find where the remote-submix route is created and under what condition. |
| **Apktool + smali hooks** (README L211; Helper L48–L57 hook entry points) | Patch a target app in place to log its own audio-session creation — e.g. hook katniss/remote-service smali to log every `AudioRecord` construction with source + caller. |
| **AccessibilityService key filtering** (ClaudeTvAccessibilityService; enable_a11y.ps1) | See which keycodes our remote's buttons actually deliver to a third-party service, and whether any key reaches a11y before TCL's policy layer eats it. |
| **ASSISTANT role inspection** — `dumpsys role`, `settings get secure assistant / voice_interaction_service / voice_recognition_service` (diagnose_tv.ps1 L71–L76; inspect_tv.ps1 L23–L29) | Identify who currently holds the assistant/voice-interaction slots on our set and what changes in the moments the mic works. |
| **Passive dumpsys audio triad** — `dumpsys audio` + `dumpsys media.audio_policy` + `dumpsys media.audio_flinger` (diagnose_tv.ps1 L82–L88) | Snapshot the exact moment a remote-submix mix appears/disappears; diff armed vs silent states. The single most transferable artefact in the repo — read-only and model-agnostic. |
| **Policy-mix grep pattern** — `Policy Mix\|remote_submix\|REMOTE_SUBMIX\|addr=` + `Available input devices` (diagnose_tv.ps1 L136–L144) | A ready-made detector for AudioBridgeX arming, and for whether a far-field/built-in input device exists in the policy at all. |
| **Targeted logcat tag filtering** — `VoiceIo, AtvRemote.AudioBridgeX, AtvRemote.AudioTrackWrapper, AudioRecord, PuremicGlobal, Tcl_AudioPolicyManager` (diagnose_tv.ps1 L111–L114) | Adds `PuremicGlobal` and `Tcl_AudioPolicyManager` to our watch list; `dead IAudioRecord` flags a record client whose HAL side died. |
| **REA + ADB socket monitoring via `/proc/net/tcp`** (README L213) | Watch which local sockets tv.remote.service opens when it arms — correlate the 6466/6467 ports with mic state. |
| **Kernel tracing: ftrace, perf, `/proc/net/tcp`** (README L197) | Below-framework timing: prove whether silence is produced in the HAL/policy layer or never leaves the Bluetooth link. |
| **SurfaceFlinger / HWC inspection** — `dumpsys SurfaceFlinger --list`, `dumpsys gfxinfo` (diagnose_tv.ps1 L91–L97) | Verify overlay/window state when a voice UI is (or isn't) foreground — the foreground condition is central to the assist-recording gate. |
| **Perfetto/atrace + scheduler analysis** — `apps/claude-tv/scripts/analyze_atrace.py`, `analyze_sched.py`, `capture_deep_trace.py` | Time-correlate a physical remote press with AudioFlinger activity to measure the arming window precisely. |
| **AppOps inspection** — `cmd appops get <pkg> RUN_IN_BACKGROUND/RUN_ANY_IN_BACKGROUND`, deviceidle whitelist (inspect_tv.ps1 L44–L53) | Check whether TCL's app-boot/appops gating (`TclAppBoot`, §4.6) is silently denying our recorder or the remote service. |
| **Full `getprop` dump as step 1 of every diagnosis** (diagnose_tv.ps1 L66) | Settles our set's `odm.tcl.micmanager.enable` value and any `persist.*`/`ro.*` mic properties in one shot. |
| **Native Rust in-process module** (`libclaudetv_rtk.so`, UniFFI-style) (README L148, L242) | A pattern for a low-overhead in-process probe/logging shim inside our own app, if native-level hooks are ever needed. |
| **ZeusRemote / `nScreen_srv` protocol work** (README L142–L143) | TCL exposes undocumented local control surfaces (a from-scratch client talks to TCL's local network daemon) — worth enumerating on our set. |


---

## 2. Exact capture configurations — the apps that get real audio

**Headline:** neither working app uses any exotic mic-opening trick. Both use plain `MediaRecorder.AudioSource.MIC` with PCM-16 mono — **no `REMOTE_SUBMIX`, no source fallback chain, no retry loop**. Their differences from a "silenced" app are: (1) LocalEar never checks whether a microphone is declared — it just tries `AudioRecord`; (2) MicLoop holds the mic from a `microphone`-type foreground service started *before* recording; (3) both apply large software gain, because a TV built-in mic delivers roughly −65…−70 dBFS even when it works.

### 2.1 impascab/localear — built-in-mic capture WORKING on a TCL

Repo: https://github.com/impascab/localear — music visualizer, fork of ProjectM TV. README and the 1.0 tag commit state the key architectural fact: *"It runs the phone build on a TV and listens through the TV's built-in microphone."* Tested **only** on a physical **TCL 65M8L Pro (Mali-G52, Android 14 / Google TV)**, with music from the TV and from a room speaker. All fork code written by Claude (per README). Issues: none (tracker empty); no Discussions content.

**Exact capture config — `PhonePcmCapture.java`**
Path: `app/src/main/java/com/example/projectm/visualizer/PhonePcmCapture.java`

| Parameter | Exact value (file line) |
|---|---|
| Input source | `MediaRecorder.AudioSource.MIC` — `micSource()` L97: `return MediaRecorder.AudioSource.MIC;` |
| Sample rate | `static final int SAMPLE_RATE = 44100;` (L25) |
| Channel config | `AudioFormat.CHANNEL_IN_MONO` (L40, L69) |
| Encoding | `AudioFormat.ENCODING_PCM_16BIT` (L40, L69) |
| Construction | Classic constructor, **not** `AudioRecord.Builder`: `new AudioRecord(micSource(), rate, CHANNEL_IN_MONO, ENCODING_PCM_16BIT, bufferSize(rate))` (L67–69) |
| Buffer size | `bufferSize(int rate)` L51–61: `minimum = AudioRecord.getMinBufferSize(...)`; throws if `minimum <= 0`; returns `Math.max(minimum, 8192)` bytes |
| Read block | `short[] pcm = new short[1024];` (L213); blocking `created.read(pcm, 0, pcm.length)` (L229) |
| Thread | `"PhoneAudioCapture"` (L179), `Process.THREAD_PRIORITY_AUDIO` (L185) |
| `setPreferredDevice` / routing | **None.** No `AudioManager`, no `getDevices`, no preferred-device call anywhere in the capture class |
| Audio effects (AGC/NS/AEC) | **None.** No platform `AutomaticGainControl`/`NoiseSuppressor`/`AcousticEchoCanceler` — gain is its own software gain (§2.1b) |
| Start validation | `getState() != STATE_INITIALIZED` → throw `"Audio input unavailable"` (L197); after `startRecording()`, `getRecordingState() != RECORDSTATE_RECORDING` → throw (L201–205); status becomes `"Listening"` (L207) |
| Failure behaviour | Any `count <= 0` from `read()` → throw `"Audio read failed: " + count` (L233). Catch sets status `"Unavailable"`, runs the `failed` callback (L285–295). **No retry, no recreate, no source/rate fallback in the capture class.** `finally` releases the recorder (L305) |

**The "mic not listed" trick — `PhoneAudioInput.java`**
Path: `app/src/main/java/com/example/projectm/visualizer/PhoneAudioInput.java`

- L161–168, verbatim comment: *"Some TVs (e.g. TCL Google TV) have a working built-in mic without declaring FEATURE_MICROPHONE, so try to record; PhonePcmCapture reports "Unavailable" on failure."* — then unconditionally `microphone = PhonePcmCapture.microphone();`
- **There is no `PackageManager.hasSystemFeature(FEATURE_MICROPHONE)` gate at all** on the capture path. This is the exact fix for the original ProjectM TV behaviour ("its microphone input said 'Unavailable'" — README "Why LocalEar exists").
- Manifest corroborates: `<uses-feature android:name="android.hardware.microphone" android:required="false"/>`; the only mic permission is `RECORD_AUDIO` (no `INTERNET` in the LocalEar build).
- Lifecycle: capture is **Activity-owned, foreground-only, no foreground service for the mic**. `resume()` creates it if null and permission granted (L141–169); `pause()` stops and nulls it (L173–185). Every pause/resume creates a **fresh** `AudioRecord`. README: *"The microphone is only on while LocalEar is open on screen."*
- (The separate TV-*playback* input uses `PhonePlaybackService` + MediaProjection consent — a different path, not the mic.)

**Gain / AGC — `PcmWaveform.java` (class `PcmWaveform.Gain`)**, applied to every mic block:
- `MAX_GAIN = 1024f` (L44) — up to **+60 dB**, bringing the recent peak to half scale (comment L28)
- `GATE_SHUT_DB = 6f`, `GATE_OPEN_DB = 10f` (L46–48) — full gain only when signal ≥ gate-open dB above the learned noise floor; below gate-shut the gain keeps the floor under one 8-bit step "so silence stays near 0" (L30–32)
- `TARGET = 0.5f * 32767f` (L78); `QUIET_FLOOR = 128f` (L80)
- `FLOOR_SEED_MAX = 32767 * 10^(−70/20)` (L90) — "Largest noise floor assumed from the first block: −70 dBFS (RMS ~10 of 32767). Quiet rooms read lower (a TV mic: −86..−90 dBFS)" (L84–87)
- Noise floor = slow minimum tracker of block RMS ("drops at once, rises ~0.08 dB/s", L26; code `floor * 1.0002f`, L147). Gain slew: falls fast, rises slowly (`gain = target < gain ? target : gain + (target − gain) * 0.02f`, L166). Soft limiter: linear below 0.5, `tanh` knee above (L181–185); if `gain <= 1.0001f` the block passes unmodified (L169–175).
- **Mic sensitivity setting** (L51–69): labels `{"Low", "Auto", "High", "Max"}`, default `SENSITIVITY_AUTO = 1`; per-level tables `SHUT_DB = {12f, 6f, 1f, 0f}`, `OPEN_DB = {16f, 10f, 5f, 0f}`, `CEILING = {256f, 1024f, 1024f, 1024f}` (L59–63); level 3 (Max) = "gate always open".

**Mic levels reported** (three distinct figures — keep them separate):
- README: *"The TV's mic delivers music around **−70 dBFS**; without the gain, presets get silence."*
- `PcmWaveform.Gain` javadoc (L20–22): *"A TV's built-in microphone delivers music at about **−65 dBFS over a −80 dBFS floor**."*
- Floor-seed comment: a quiet TV-mic room floor reads **−86…−90 dBFS**.
- README troubleshooting: *"some TVs only have a mic in the remote, which apps can't use."*

**Built-in diagnostics hooks (directly reusable):** in `PhonePcmCapture.java`, read via `ProjectMJNI.getSystemProperty(...)` once per capture:
- `debug.projectmtv.micsource` (L75–99): overrides the AudioSource int — comment examples *"9 UNPROCESSED, 6 VOICE_RECOGNITION"*; default `MIC` (1)
- `debug.projectmtv.micrate` (L144–162): overrides capture rate (example *"16000"*); default 44100
- `debug.projectmtv.miclog` = `1` (L127–141): every ~86 blocks (≈2 s) logs `MIC peak=%d rms=%.1f (%.1f dBFS) floor=%.1f dBFS gain=%.0f (%.0f dB) rate=%d` (L263–269) — distinguishes true digital silence from a merely quiet −70 dBFS signal
- `debug.projectmtv.testsignal` = `1` (L102–124): substitutes a synthetic test signal

**Releases:** 2, both shipping a ready `LocalEar.apk`. Latest-release direct link: `github.com/impascab/localear/releases/latest/download/LocalEar.apk`. Newest release's stated SHA-256: `e862fbb316d19eabd74449ce8e9bb769deccb4f621c1a3622a7964e0b3156ebb`; first release's: `9383e0b499508d56b25e70775f45207aca6d49e5c5278f8cc1a00678dcd59fbc`. Install per README: `adb install LocalEar.apk`, open, allow microphone. Requirements: Android 5.0+, OpenGL ES 3.0.

### 2.2 vipwil/micloop — minimal TV mic loopback

Repo: https://github.com/vipwil/micloop — real-time mic→speaker loopback for Android TV / boxes / projectors. Five Java classes, no AndroidX, no third-party deps; minSdk 23 / targetSdk 34; package `io.github.vipwil.micloop`; version 0.1.0. Docs largely Chinese; constants quoted exactly.

**Exact capture config — `AudioLoop.java`**
Path: `app/src/main/java/io/github/vipwil/micloop/AudioLoop.java`

| Parameter | Exact value (file line) |
|---|---|
| Sample rate | `private static final int SAMPLE_RATE = 48000;` (L41) |
| Input source | `MediaRecorder.AudioSource.MIC` — `new AudioRecord(MIC, SAMPLE_RATE, CHANNEL_IN_MONO, ENCODING_PCM_16BIT, inBufBytes)` (L124–128) |
| Buffer size | L114–121: `inMinBuf = AudioRecord.getMinBufferSize(48000, MONO, PCM_16BIT)`; `frames = Math.max(240, latencyMs * 48)`; `inBufBytes = Math.max(inMinBuf, frames * 2)` |
| Latency presets | `latencyMs` default **20** (L70); UI presets **5 / 10 / 20 / 40 / 200 / 400 / 600 ms**; read block `short[frames]`, `r.read(in, 0, frames)` (L171, L190) |
| `setPreferredDevice` | **Yes — USB only.** `preferUsbInput(r)` (L276–304), called right after construction (L130): if a `TYPE_USB_DEVICE`/`TYPE_USB_HEADSET` input exists, `r.setPreferredDevice(d)`. Exceptions swallowed ("some ROMs don't support specifying an input device"). **If no USB input exists, nothing is set and the system default (built-in) route is used.** |
| Source/rate fallback | **None** for input. (Fallback logic exists only on the output side.) |
| Start validation | `r.getState() != STATE_INITIALIZED \|\| t.getState() != STATE_INITIALIZED` → return (L162–168) |
| Error behaviour | `read()` returning `n < 0` breaks the loop (L220–224); `SecurityException`/`RuntimeException` caught and swallowed; `finally` stops and releases. **No retry/recreate inside AudioLoop.** |
| Gain | `float s = (in[i] / 32768f) * g;` (L200); `static volatile float gain = 2.0f` default (L62), range **0.8×–4.0×**, then DSP (HP 100 Hz, peaking EQ 2.5 kHz +4 dB / 5 kHz +3 dB, noise gate ≈ −44 dBFS, compressor −18 dB 4:1, optional reverb) and hard clamp |

**Foreground-service setup — `MonitorService.java`, manifest, `FgsCompat.java`:**
- Class comment (translated): *"Key point: call startForeground as soon as possible in onStartCommand, so that even if another app (e.g. KTV) returns to the foreground, the system still allows this service to record."* Code L61–90: on API ≥ 30, `startForeground(1001, n, FOREGROUND_SERVICE_TYPE_MICROPHONE)` **before** recording starts; `RuntimeException` → `stopSelf()`, `START_NOT_STICKY`; success path `START_STICKY` (L126).
- **Recreate pattern** (L110–122): every `onStartCommand` **unconditionally destroys the old `AudioLoop` and creates a new one** ("rebuild the audio thread on every start, to avoid a stale old thread causing no sound"). `docs/ARCHITECTURE.md` adds: the UI waits **600 ms after stopping the service before restarting it**, to give the system time to release the mic; reusing the old thread caused "stop → immediate start" to skip creation and produce silence.
- Manifest: permissions `RECORD_AUDIO`, `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_MICROPHONE`, `POST_NOTIFICATIONS`; `<uses-feature android:name="android.hardware.microphone" android:required="false"/>` (comment: some TVs only have a USB mic and don't report the feature); service declared `foregroundServiceType="microphone"`, `exported="false"`.
- `FgsCompat.java`: detects the blocked-FGS case without hidden APIs — scans `ActivityManager.getRunningServices(50)` for its own service's `foreground` flag (L37–71).

**Verified devices — exactly one:** OBE X7D Ultra projector, Android 12 — works, **requires the `START_FOREGROUND` ADB fix** (below). Compatibility by version (`docs/COMPATIBILITY.md`): 12 usable (needs `START_FOREGROUND` app op; concurrent recording limited); 14 needs `FOREGROUND_SERVICE_MICROPHONE` permission + type declaration.

**Known limitations (README + COMPATIBILITY.md + CLAUDE.md):**
1. **Concurrent recording:** *"Android 12+ allows only one foreground app to record audio. While MicLoop holds the microphone, karaoke apps may not be able to score or record. If the karaoke app starts first, MicLoop gets silenced."* CLAUDE.md constraint 1: *"Must hold the microphone with a foreground service. A plain background thread gets `silenced` on Android 12+."*
2. **Bluetooth mics:** *"Most TV audio policies do not expose SCO input, so a Bluetooth mic cannot be captured"* — TVs on Android 12 usually don't expose `AUDIO_DEVICE_IN_BLUETOOTH_SCO_HEADSET`.
3. **Blocked foreground service:** *"A few firmware builds default `START_FOREGROUND` to `ignore`."* Symptom: monitoring goes silent as soon as MicLoop leaves the foreground; log line: `rec update ... silenced pack=io.github.vipwil.micloop`. One-time fix (no root): `adb shell appops set --uid io.github.vipwil.micloop START_FOREGROUND allow` — or enable vendor "auto-start / background run". The app detects it at start-up and prompts.
4. Latency: software loopback typically 40–200 ms. Echo/feedback: keep gain ≤ 2.5×.
5. **USB mics are the recommended/tested path**; some ROMs don't support `setPreferredDevice` and fall back to the default route.
6. Install quirk (OBE): occasional reboot after `adb install`; use `adb push … /data/local/tmp/micloop.apk` + `adb shell pm install -r -g …` instead.
7. Privacy: no network permission; audio in memory only.

**Releases: NONE.** Repo metadata says Releases: 0 and the releases page states *"There aren't any releases here"* — contradicting the README's "Download an APK from Releases" line. Only prebuilt route: the **CI debug APK artifact** from its GitHub Actions build; otherwise build from source (JDK 17 + Android SDK 34, `./gradlew assembleDebug`). Issues: none (tracker empty).

### 2.3 Side-by-side

|  | LocalEar | MicLoop |
|---|---|---|
| Source | `MIC` | `MIC` |
| Rate / channels / encoding | 44100 Hz / MONO / PCM-16 | 48000 Hz / MONO / PCM-16 |
| Buffer | `max(getMinBufferSize(...), 8192)` B; reads of 1024 shorts | `max(getMinBufferSize(...), frames*2)` B, `frames = max(240, latencyMs*48)` |
| Device routing | None at all | `setPreferredDevice` to USB input only; default route otherwise |
| Mic-availability gate | **None — never checks `FEATURE_MICROPHONE`** (manifest `required="false"`) | Manifest `required="false"`; no hasSystemFeature gate in capture path |
| Holder | Foreground **Activity** only; fresh `AudioRecord` each resume | **`microphone`-type FGS**, `startForeground` before recording, `START_STICKY`; AudioLoop rebuilt every `onStartCommand` |
| Retry on silence/failure | None — failure = "Unavailable" | None — restart = service restart (UI waits 600 ms) |
| Gain | AGC + noise gate, up to **1024× (+60 dB)** | Fixed **0.8–4.0×** (default 2.0×) + DSP |
| Expected raw level | Music ≈ −65…−70 dBFS (floor −80…−90 dBFS) on author's TCL | Not stated (designed for close USB karaoke mics) |
| Ready APK | **Yes** — GitHub Releases | **No** — CI artifact or build |
| Verified hardware | TCL 65M8L Pro, Android 14 (built-in mic) | OBE X7D Ultra projector, Android 12 (USB-mic scenario) |

---

## 3. `com.tcl.micmanager` dossier

### 3.1 Every mention found

| Source | What it says |
|---|---|
| tvdebloat package page https://tvdebloat.com/packages/com.tcl.micmanager/ | Grouped under *"5. Voice assistant (off by choice on the 60C635; the 43C645 kept it, comment these out to keep voice)"*. **"Its individual function is not documented; keep it enabled unless you have model-specific evidence."** Risk: *caution*. Re-enable: `adb shell pm enable --user 0 com.tcl.micmanager`. Found on TCL 43C645, Android TV 11, firmware `V8-R51MT05-LF1V652`. |
| TV Slim encyclopedia https://tvslim.app/packages/ | "Microphone manager", category *Voice assistants and standby*, **Medium risk, Not tested**. |
| Debloat gist https://gist.github.com/0x4f53/27bee9a0069f7bd6a2aa9eb60bb10d1e | The one functional description: lists, commented out (i.e. keep): `# "com.tcl.micmanager" # Enables mic on TV remote` — paired with `com.google.android.tv.remote.service` as the two keep-enabled mic packages. |
| CleanYourTV G05 list (§3.2) | Listed under **"Unclear, left enabled"** — deliberately NOT disabled. |
| CleanYourTV app package inventories (udhaykumarbala/cleanyourtv-app issues #19202, #20316, #20001) | `com.tcl.micmanager` present alongside `com.google.android.tv.remote.service`, `com.tcl.tcl_bt_rcu_service`, `com.tcl.hearaid`, `com.tcl.guard` on TCL Smart TV Pro, TCL 55C645 / BeyondTV4 (Android 11), TCL G06 (Android 11) — a standard, always-present system app across BeyondTV / BeyondTV4 / G06, not a far-field-only extra. |
| TidyTV / CleanYourTV per-model lists (all sourced from Gathin23/cleanyourtv, MIT) | Recurs in the "Voice, off by choice" group on at least 18 TCL models. Glosses vary by model — the variance is itself the finding: **"TCL microphone manager"** (43P615, 55EP640, 50P615, BeyondTV2), **"remote microphone manager"** (43EP660, 55C715, 65X10, BeyondTV `~83 MB footprint`, SEMP 50P8M, 65P615, G03), **"TCL microphone manager for voice"** (BeyondTV2), **"microphone manager (karaoke)"** (MT9655 CN), **"your call"** (32S5400A, 43P725, 50EP660). URLs: https://tidytv.winkle.dev/tv/tcl-43p615/ · /tcl-beyondtv-rt2851/ · /tcl-mt9655-cn-android14/ · /tcl-32s5400a/ · /tcl-55c715/ · /tcl-beyondtv2-android-11/ |
| 43C645 list https://tidytv.winkle.dev/tv/tcl-43c645/ | Voice **kept by choice** on this model: "the TCL assistant and Google's voice service stay on" — FAQ: *"Will the voice button still work? Yes."* |
| 32S5400A list | micmanager is "your call… together with katniss"; the list does not turn off Google Assistant, "so the mic button is left as it is". |

**Net effect of disabling (consistent across every list):** it is always disabled *as part of a group* (katniss + `com.tcl.assistant` + micmanager ± `com.google.android.tv.assistant` ± `com.google.android.speech.pumpkin`), and the stated consequence is group-level: **"The mic button goes dead. Comment out to keep the assistant."** No source isolates an effect attributable to micmanager alone, and no source documents its internal function. Anyone claiming micmanager alone gates the built-in mic is going beyond every published list. The package existing on a no-far-field set, and the karaoke gloss on the China MT9655 list, both suggest micmanager is a broader mic-routing/management component (remote mic, karaoke mic, external mics) rather than a far-field-only switch.

### 3.2 The property `odm.tcl.micmanager.enable`

**Only one published value was found in all sources searched: `false`. No source publishes a `true` value or a model that has it true.**

Sole primary source — CleanYourTV list for TCL Smart TV Pro **G05** (US, device G05, product `G05_4K_US`, board C05, MediaTek MT5889/MT9615, Android 11 Google TV, firmware AR2101/AR68 + AR71; also sold as TCL 55Q750G), lines 181–200 of https://tvdebloat.com/data/sources/tcl-g05-google-tv.txt :

> `# Microphone (owner's choice): no far-field mic on this set (odm.tcl.micmanager.enable=false), so the voice remote is the only mic. With the assistants above disabled, also block RECORD_AUDIO:` … followed by a `pm revoke`/`appops set … RECORD_AUDIO ignore` loop over launcherx, gms, gsf, `com.google.android.sss.authbridge`, youtube.tv, plus `appops set --uid com.android.systemui RECORD_AUDIO ignore` ("system-fixed, revoke is refused"), `cmd appops write-settings`; undo via `pm grant`/`appops reset`.
> `# Unclear, left enabled: com.tcl.eva (EvaService, RemoterService), com.mediatek.backgrounddetection, com.tcl.micmanager, com.tcl.externaldevice.update (peripheral updater), smartconnect.tv`

Interpretation, carefully bounded:
- The list author's gloss is: **`false` ⇒ this set has no far-field (built-in, hands-free) microphone; the voice remote is the only mic.** That is an inference by the list author from the property name + the set's hardware, not a TCL document.
- On that same set the author still **left `com.tcl.micmanager` enabled as "unclear"** — even with the property false, he would not disable the package.
- Also on G05 (L66–L70): *"Input, Settings, Netflix, YouTube, Prime Video and the mic all worked with launcherx off and com.tcl.suspension kept, without INPUT_KEY_SERVICE or HOME_KEY_SERVICE"* — mic survival there did not depend on any accessibility key helper.
- **For our set:** the property's value on RTD2875P is unknown from published sources. Reading it is a one-command `getprop odm.tcl.micmanager.enable` — and note our TV *does* have a built-in mic that occasionally works, so if our value is `false`, the G05 gloss would be **wrong for our hardware**, which would itself prove the property means something narrower (e.g. "micmanager's far-field *service* enabled") than the gloss claims. Open question, not a conclusion.


---

## 4. The bridge — `com.google.android.tv.remote.service` and AudioBridgeX

### 4.1 Proven on RTD2875P — CleanYourTV's G10 list is our exact platform

- **G10 list header** (https://tvdebloat.com/data/sources/tcl-g10-google-tv.txt L0–L4): *"TCL 55" 4K Google TV, 2023, US (device G10, product G10_4K_US_NF, **Realtek RTD2875P**), **Android 12 (Google TV)**, firmware **STT2.230203.001**, software V8-R75PT01-LF1V499. Likely a good starting point for other 2023+ TCL Google TV sets on the Realtek G10 platform."* Confirmed unchanged on 55P6K, 43P69K, C69B, 55Q651G, 55Q6CS, 55C6KS — all `STT2.230203.001`.
- **The mic quirk, verbatim** (same file L242–L252): *"The remote's mic button needs com.google.android.tv.remote.service, which is commented out below: a press starts AtvSearchAssistantService inside that package, so with the package disabled the button does nothing (**no key on any /dev/input/event\***) and logcat says the service is 'not found'. `pm enable com.google.android.tv.remote.service` brings voice back **without a reboot**. Confirmed on a **43T6C (G10, Realtek, build STT2.230203.001)** and on the 55Q651G; the phone-remote app pairing needs it too. (#1441)"* — L305 keeps the package as: *"phone-app remote, and the remote mic's bridge"*.
- **Regression test pinning it**: `tests/test_g10_mic_bridge.py` (https://www.armgit.com/armgit/cleanyourtv/blob/main/tests/test_g10_mic_bridge.py L4–L28) records the logcat line `W ActivityManager: Unable to start service Intent { act=com.google.android.tv.remote.service.AtvSearchAssistantService pkg=com.google.android.tv.remote.service } U=0: not found`, states *"The press produces no key events on any /dev/input/event\* — the voice goes over the Bluetooth audio channel"*, and that re-enabling **only** that package restored the button on the real remote. A second unit (TCL 55Q651G, same product/AS50 build) had the same dead mic until re-enabled (#1547, via `tests/test_remote_mic_bridge_lists.py`).
- **TROUBLESHOOTING.md, mic bullet** (https://www.armgit.com/armgit/cleanyourtv/blob/main/docs/TROUBLESHOOTING.md L1317–L1349): two packages must both be enabled — katniss (the Assistant) **and** tv.remote.service ("the Google TV bridge for the physical remote, which carries the remote's Bluetooth microphone"). Diagnostic signature that maps directly onto our symptom: *"With only katniss back the Assistant opens, takes `AudioRecord` (`inputSource 6`, VOICE_RECOGNITION) and **records silence, because the audio never leaves the remote**."* Differential test: `dumpsys package <pkg> | grep enabled` (`enabled=3` = disabled), then `logcat -d | grep AudioRecord` after a press — *"a session that opens and closes with no recognition is the missing bridge, not a broken Assistant."*
- **Sensor-privacy gate** (same doc L1304–L1315, TCL 75Q7CXB/G08): a press logs `AtvRemote.BleRemoteDevice: HTT session initiated` (remote did send), then `AtvRemote.AppOpsDisclosureService: com.google.android.katniss doesn't have access to the on-remote mic` + a `SensorPrivacyService` line (katniss started using sensor 1 = microphone). **Turning on Microphone access in Settings → Privacy → Microphone fixed it and it survived reboot**; warning: `dumpsys sensor_privacy` read `state_type=1` both when broken and when working — do not judge it from that dump.
- **Ports/protocol** (G09 list, Android 12, https://tvdebloat.com/data/sources/tcl-g09-google-tv.txt L87–L93): tv.remote.service *"pairs phone remote apps (`_androidtvremote2._tcp`, **6466 pairing, 6467 remote**) and bridges the physical remote's mic (docs/TROUBLESHOOTING.md)"*; a phone's `virtual-remote.kl` lacks Settings/Info/Guide/Menu/channel keys (those arrive as `KEYCODE_UNKNOWN`).
- **C755 (G08, Android 14)** (https://tvdebloat.com/data/sources/tcl-c755-google-tv.txt): *"keep com.google.android.tv.remote.service: despite the name ('phone-app remote') it holds AtvSearchAssistantService, which carries the Bluetooth remote's mic button. Disabled, the mic did nothing."* Repeated on the 55C7K list.
- **Contrary data points (model variance is real):** the TCL 55S470G list (also G10 silicon) disables tv.remote.service with the note *"Google TV phone-app remote (the physical remote is unaffected)"* (https://cleanyourtv.site/tv/tcl-55s470g/), and the 40S5400A list likewise calls it *"phone-app remote (casting does not need it)"* while disabling it in its voice-off batch. So on some firmware the physical-remote mic survives without it; on G10/RTD2875P `STT2.230203.001` it demonstrably does not. Our set matches the second case's platform exactly.
- **Permission archaeology** (BAYTON system-app database, https://sysapps.bayton.org/packages/com.google.android.tv.remote.service): largest observed manifest for tv.remote.service has 38 permissions including signature/privileged **`CAPTURE_AUDIO_OUTPUT`**, **`MODIFY_AUDIO_ROUTING`**, `MODIFY_AUDIO_SETTINGS_PRIVILEGED`, `TV_VIRTUAL_REMOTE_CONTROLLER`, `com.google.android.tv.permission.FIND_MY_REMOTE`. Confirms the service holds exactly the privileges needed to register a dynamic audio policy that a normal app cannot — AudioBridgeX's policy registration is privilege-gated, not an API other apps can call.
- **CleanYourTV README / `docs/privacy.md`** (https://www.armgit.com/armgit/cleanyourtv/blob/main/docs/privacy.md): *"Which of these packages is listening?" has no honest one-line answer* — on many sets most packages share `android.uid.system`, so ~50 show `RECORD_AUDIO: granted=true` and record nothing; ACR clients see the screen with only `INTERNET`. Its `tools/privacy.py` reports per candidate: whether the firmware's own **`voice_interaction_service`** names it, whether it declares `RECORD_AUDIO`, whether it shares the system UID, and whether **AppOps history actually contains microphone access** ("a configured mode or a rejected attempt alone is not evidence of access"). A ready-made audit method for distinguishing which package on our TCL actually touches the mic.

### 4.2 The BeyondTV2 firmware assist chain (RTD2851 sibling, Android 11) — why foreground matters

From `tests/test_tcl_voice_after_home_install_note.py` (https://www.armgit.com/armgit/cleanyourtv/blob/main/tests/test_tcl_voice_after_home_install_note.py L4–L22) and TROUBLESHOOTING.md L1351–L1375 (issue #1869, TCL BeyondTV2, board `rtd285o`, Android TV 11, `PPR1.180610.011`/AR05):

- The owner traced the voice button hop by hop: button sends **`KEYCODE_SEARCH` (84)** → **`TclActivityManager`** brings the activity that owns Home to the front → **`TclWinInjector`** clicks that activity's own voice button → that fires **`ACTION_ASSIST` in the foreground** → only then does Android 11 hand katniss an audio stream.
- **A background `ACTION_ASSIST` — from a service, an accessibility remap, or `am start` — is refused**, with the log line: **`Recording audio is not allowed for this invocation on R.`** (pinned as a searchable constant in the test, L66–L68).
- Installing/updating the package that owns Home breaks the button **until the next reboot** (routing goes stale); changing which launcher owns Home (`cmd package set-home-activity`, both directions) does **not** break it. After one reboot, 3/3 presses recorded with a **16 kHz mono** stream and no denials.
- `input keyevent 84` goes through this firmware path, not the launcher's — **only the physical button is a valid test**.

This is the closest published explanation for our core observation (silence except in rare post-remote-activity windows): on TCL Realtek firmware the assist recording gate is a *firmware-mediated, foreground, Home-activity-mediated* chain, not a plain Android `AudioRecord` permission.

### 4.3 Stremio/stremio-bugs #3044 — the only public naming of AudioBridgeX

URL: https://github.com/Stremio/stremio-bugs/issues/3044 — *"Exo player stops with 'AudioTrack init failed' on 5.1 audio when the Bluetooth voice remote wakes (Android TV 9)"*, open, author `anihal`, occurrence logged 18 Dec 2026 10:27:45 local. A GitHub-wide sweep found **exactly one public hit in the entire corpus that literally names `AudioBridgeX`** — this issue. No GitHub code hit for the string exists.

**Device/firmware:** Xiaomi **MiTV-AXSO2 (Amlogic), Android TV 9, firmware PI.6432**, 2 GB RAM, 32-bit; Stremio 1.10.4 Android TV build; Exo (internal) player; audio out Bluetooth speaker (A2DP, SBC); stream MKV HEVC Main10 1080p, AAC 5.1. Not tested with TV speakers.

**Exact trigger description (quoted, step 1 of the log analysis):**

> "The D-pad press wakes the Bluetooth voice remote. Google's remote service (`com.google.android.tv.remote.service`, AtvRemote.AudioBridgeX) registers an audio policy, which adds a remote-submix output device."

Consequence chain in the issue: (2) Android invalidates the app's AudioTrack (`dead IAudioTrack, PCM, creating a new one from obtainBuffer()`); (3) AudioFlinger refuses the new track — the TV's shared audio memory is only 1.5 MB and still holds the old 5.1 track (`not enough memory for AudioTrack size=786656`, `createTrack_l() initCheck failed -12`); (4) Exo gives up with `AudioTrack init failed 0 Config(48000, 252, 2, 432000)`.

**Reproduction steps (verbatim structure):** play a 5.1 stream in Exo → **leave the remote untouched until it sleeps (about a minute)** → **press any button, for example D-pad Right** → player stops with the audio error. Note: *any* button suffices — no voice/search button, no volume key specifically.

**Linked threads add nothing about the trigger:** Stremio #2870 (DTS-HD passthrough, XGIMI/MediaTek + Google TV Streamer) is about unlicensed DTS in vendor policy/DSP; androidx/media #3207 and #3487 are about the *consequence* side (Media3's `buildAudioOutputWithRetry` minimum-buffer fix). #3044 stands alone as the published source on the trigger, and it says nothing about *how long* the registration persists or what deregisters it.

**Synthesis vs our TCL observations:**
1. Trigger is generic key activity after remote sleep, not voice-specific — consistent with our held Volume+ ramp preceding a successful mic open; *any* fresh physical-remote activity after idle is a candidate trigger, volume is not special.
2. Registration is an audio-policy event with system-wide side effects (it invalidated another app's AudioTrack), so its appearance in `dumpsys media.audio_policy` / logcat around a mic open is a reliable marker — matching our ~300–600 ms observation, and meaning a third-party app monitoring `AudioDeviceCallback` / policy changes could detect the window.
3. No source states the registration's lifetime/deregistration condition, whether a Bluetooth (vs IR) remote is required (Stremio's remote is explicitly a Bluetooth voice remote), or whether a v2-protocol `KEYCODE_SEARCH` from a network client produces the same on-TV registration as a physical press.

### 4.4 tronikos/androidtvremote2 — the protocol voice path (opposite direction)

Repo: https://github.com/tronikos/androidtvremote2 — Python implementation of the Android TV Remote protocol v2 ("the same protocol the Google TV mobile app is using"); requires only the pre-installed Android TV Remote Service, no ADB/developer mode. Ports: **6467 = pairing, 6466 = live remote session**, protobuf over TLS with a paired client certificate.

- **Audio format (README, verbatim):** "Voice commands can also be sent as PCM 16-bit mono 8 kHz audio data."
- **Protobuf** (`src/androidtvremote2/remotemessage.proto`): `RemoteVoiceBegin { int32 session_id = 1; string package_name = 2; }` (package name is sent by the TV in response to `KEYCODE_SEARCH`), `RemoteVoicePayload { int32 session_id = 1; bytes samples = 2; }` (16-bit PCM, 8 kHz, mono, split into 20 KB messages), `RemoteVoiceEnd { int32 session_id = 1; }` — top-level `RemoteMessage` oneof fields **30/31/32**. Also present: `RemoteSetPreferredAudioDevice` (field 60) and `RemoteResetPreferredAudioDevice` (field 61), both effectively empty/undocumented. `KEYCODE_SEARCH = 84`, `KEYCODE_VOICE_ASSIST = 231` ("Launches the global voice assist activity. Not delivered to applications.").
- **Session flow:** opt-in `AndroidTVRemote(..., enable_voice=True)` (default `False`); `Feature.VOICE` is a negotiated flag; `remote.is_voice_enabled` requires client request **and** device support. `RemoteProtocol.start_voice(timeout=2.0 s)`: **sends `KEYCODE_SEARCH`, waits for the TV's `remote_voice_begin`, echoes it back, stores the `session_id`**; raises `VoiceSessionInProgress` / `ConnectionClosed` / `asyncio.TimeoutError`. `demo.py`: `VOICE_FORMAT = paInt16`, `VOICE_CHANNELS = 1`, `VOICE_RATE = 8000`; rejects any WAV that isn't mono/16-bit/8 kHz.
- **Does anything here wake/register AudioBridgeX? Nothing in the repo mentions AudioBridgeX, audio policy registration, or remote-submix.** The direction is the opposite of what we need: the TV's remote service is the server; a voice session is TV-initiated in response to a client-sent `KEYCODE_SEARCH`; the client then streams *its own microphone's* audio *into* the TV. The protocol **bypasses the TV/remote microphone entirely** — it is not a mechanism by which an on-TV app gains the TV's mic. The one suggestive point for our timing findings: the remote service does respond to a SEARCH key event by standing up a voice session — consistent with key events being the stimulus that brings the remote voice path to life. Whether a protocol `KEYCODE_SEARCH` also produces the on-TV AudioBridgeX policy registration is inference, not documented (and §4.2 warns injected keys don't reproduce the physical path on TCL firmware).

### 4.5 chadakenn/Kellies-Voice — issue #71 and the "no normal-app workaround" verdict

Repo: https://github.com/chadakenn/Kellies-Voice — local-first AI voice assistant for Android TV (Home Assistant + Ollama). The closest published analogue to our app: a normal third-party TV app trying to record speech on the TV itself.

**Issue #71** (https://github.com/chadakenn/Kellies-Voice/issues/71), actual fetched title: **"Detect when the TV has no usable microphone instead of sending silent audio to Assist"** (the README shorthand is "Microphone access is hardware-dependent (#71)"). Published 2026-10-23; context: hardware mic diagnostics, v0.16.8, "Try unverified microphone" OFF, no USB mic connected.

- **Hardware:** two Philips TVs — **Philips 55OLED856/12** (fw `TPM211EA_R.101.001.005.115`) and **Philips 65PUS8507/12**.
- **Both report the same six inputs** via `AudioManager.getDevices(GET_DEVICES_INPUTS)`, all named "2021/22 Philips UHD Android TV", including: `id=20 type=25 (REMOTE_SUBMIX) [48000]` (48 kHz only); `id=16 type=15 (BUILTIN_MIC) [8000, 16000, 48000]`; `id=9/12 type=5 (LINE_ANALOG)`, `id=10/11 type=17 (TV_TUNER)`, `id=12 type=9 (HDMI)`; `id=18 type=26 [16000]`.
- **The BUILTIN_MIC is a phantom:** *"both report a phantom TYPE_BUILTIN_MIC (id 16), which explains the preflight passing. Neither TV has a microphone apps can use (`dumpsys media.audio_policy` lists only Remote Submix In + line_in on the 55OLED856, Echo Reference In + line_in on the 65PUS8507)."*
- **A second firmware trap:** id 18 / type 26 on the 65PUS8507 is the audio_policy "Echo Reference In" at 16 kHz only, but type 26 is `TYPE_BLE_HEADSET` on API 31+ — *"An allowlist that trusts BLE headsets would also be fooled."*
- **Capture test — `VOICE_RECOGNITION`, 10 s, speaking normally:** 55OLED856/12: **every sample peak=0/32768, RMS=0.000 (silence)** — our exact signature. 65PUS8507/12: **every sample peak=30702/32768, RMS≈0.635–0.645, flat for the whole 10 s** — a constant near-full-scale signal, not speech. Neither TV produced an "Actual capture route" line.
- **Conclusion in the issue:** a silence check alone catches the first TV but not the second; **validating the routed device** (or an explicit "no microphone on this TV" setting) is more reliable.

**How Kellie's Voice opens the mic:** the #71 test capture uses **`VOICE_RECOGNITION`**. Wake-word mode ("Okay Nabu", v0.16.14, opt-in, OFF by default): *"The listener needs a microphone that can record **16 kHz**"*; while LISTENING the mic stays open with Android's privacy indicator on; after the wake phrase the same recorder keeps the question "at most eight seconds". On Android 14+ a boot receiver cannot open the mic — listening resumes only when the app is opened in the foreground. Owner-tested successfully only on an **onn 4K Pro**. Normal use is user-triggered (open overlay → TALK → speak; audio goes to the user's Home Assistant Assist pipeline).

**Failures / workarounds elsewhere in the repo:**
- README "Compatibility and important limits": Kellie's Voice *"uses a user-controlled microphone; it **does not intercept the Google Assistant voice button** or promise access to the remote's Bluetooth microphone"*; known limitation: *"Google remote microphone interception is not implemented."* Tested hardware is essentially the onn 4K Pro only.
- **v0.16.5 release** (the fix shipped for #71): *"Detect when the TV only exposes non-microphone input routes and show actionable instructions. A diagnostic override is available when Android firmware reports microphone routing incorrectly."* Same release, verbatim limitation: **"Vendor-restricted Google TV remote microphones cannot be unlocked by a normal Android app"**; "USB microphone capture still need[s] physical tests."
- v0.16.12 release notes still list "Philips/mic detection #71" as in progress.

**Takeaway:** an independent project confirms (1) enumeration/preflight lies; (2) silence is one failure mode, a flat full-scale tone is another; (3) no published workaround unlocks a vendor-restricted remote mic from a normal app — their workaround is *detection + user messaging + a manual override*, not a capture fix.

---

## 5. Other cross-brand / mechanism evidence

### 5.1 Google Issue Tracker 565796467 — `BUILTIN_MIC` that is not a real mic (Mitmi intercom app)

URL: https://issuetracker.google.com/issues/565796467 — filed by the developer of **"Mitmi – Family Video Calls"** (an intercom/video-call app; Play Store testing phase, no public repo found) on a **Chromecast with Google TV HD (sabrina, Amlogic, Android 14)**:

> `getDevices(GET_DEVICES_INPUTS)` returns exactly: `7 | BUILTIN_MIC | top`, `13 | REMOTE_SUBMIX | 0`, `8 | TV_TUNER`, `10 | ECHO_REFERENCE`
> "Secondary observation (not verified): **recording from the `BUILTIN_MIC` ("top") returns a constant, very loud, almost clipped signal (RMS about 13,000, peak 32,767, over 99% non-zero samples) in a quiet room. This may be a virtual/remote-mic HAL rather than real capture. `TV_TUNER` returns only zeros. `REMOTE_SUBMIX` and `ECHO_REFERENCE` return read error -4.**"
> Device reports `android.hardware.microphone = false`.

Independent evidence that on Google TV hardware a device labelled `BUILTIN_MIC / top` can be a **virtual remote-mic HAL endpoint**, not a panel mic — its content depends entirely on whether the remote bridge is feeding it. Also gives a diagnostic fingerprint set (per-device probe: zeros vs −4 vs clipped constant) to compare against our RTD2875P's inputs.

### 5.2 Home Assistant Android issue #8161 — `FEATURE_MICROPHONE` ≠ mic works

URL: https://github.com/home-assistant/android/issues/8161 — **Sony BRAVIA XR-65A80K, Android 10**:

> "even though the app has just heard the wake word through the TV's built-in microphone… `adb shell pm list features` lists only `android.hardware.audio.output` from the audio/mic group, **yet `AudioRecord` with source `MIC` works**."
> Proposed fix: "detect input devices with `AudioManager.getDevices(GET_DEVICES_INPUTS)` instead of only `FEATURE_MICROPHONE`."

Wake-word (MicroWakeWord) capture from a TV built-in mic *does* work in a third-party app on at least some TVs, under foreground/assistant-role conditions. Also warns: any app that gates on `FEATURE_MICROPHONE` will falsely conclude "no mic" (cf. LocalEar §2.1).

### 5.3 REMOTE_SUBMIX mechanics — policy registration is the whole game

Almost all public REMOTE_SUBMIX work is about **playback capture (output)**, not mic input; its relevance is the *policy-registration mechanics* — the same `registerPolicyMixes` call AudioBridgeX makes.

- **AOSP** `AudioPolicyManager.cpp` (via /e/ OS mirror): `registerPolicyMixes()`: "When a mix is registered, corresponding input and output profiles are added to the remote submix hw module… The corresponding input remote submix device is also connected. When a remote submix device is connected, the address is checked to select the appropriate profile."
- **scrcpy** (https://github.com/Genymobile/scrcpy/blob/master/doc/audio.md): source table — `output` → `REMOTE_SUBMIX`, `mic` → `MIC`, plus `mic-unprocessed`, `mic-camcorder`, `mic-voice-recognition`, `mic-voice-communication`, `voice-performance`. Issue #4087: maintainer notes a linked patch sets the remote-submix device as **preferred device for the phone strategy** via hidden `AudioManager.setPreferredDevicesForStrategy` reflection — a concrete technique for holding a submix route.
- **tomkainz/sunus** (https://github.com/tomkainz/sunus) — NEW: "A small helper (`shell/SubmixRecorder`) runs with shell privileges and reads the `REMOTE_SUBMIX` source. The app starts it over an ADB connection to itself, so you need neither root nor a PC." A working pattern for a **non-system app to get a privileged AudioRecord via a self-ADB shell process** — the same privilege tier that could plausibly register/observe a dynamic policy or read a submix input a normal app gets silence from.
- **madkongo/CallVault** commit (https://github.com/madkongo/callvault/commit/e6d20d03829682944020bd2c3727cbf37ff06662) — NEW, best public articulation found of the dynamics: a dynamic audio policy (POLICY_LOOPBACK) is **"armed before the call's audio track exists"** (timing matters — policy must be armed *before* the target track/record exists); "`playback` (AudioPlaybackCaptureConfiguration) **hard-excludes** audio tagged `USAGE_VOICE_COMMUNICATION`… so it records silence no matter how privileged the caller is"; "Any **mic-class** source competes with the calling app's own microphone session, and Android **silences one of them for privacy**" (a plausible silence mechanism for our TCL: concurrent mic-class session arbitration); "`output` (REMOTE_SUBMIX) is a privileged system-mix tap gated on `CAPTURE_AUDIO_OUTPUT` rather than a microphone capture".
- **jitsi/jitsi-meet #16701**: a screen-recorder starting playback capture **exposes a `TYPE_REMOTE_SUBMIX` output route visible via `AudioManager.getDevices()` / `AudioDeviceCallback`**; a second app can `setPreferredDevice()` that device and render into the submix bus; "Third-party apps do not 'create' REMOTE_SUBMIX, but they can **trigger its activation and route audio into it** while playback capture is active."
- **jqssun/android-display-mirror**: quantifies the privilege wall — "Audio capture (remote submix) | Shizuku required | API 31 (`REMOTE_SUBMIX`)" vs playback capture API 29 no privilege. you-apps/recordyou-magisk-module: REMOTE_SUBMIX internal recording requires root + granting `CAPTURE_AUDIO_OUTPUT` via Magisk.

### 5.4 Far-field arrays — the signature-gate precedent

**No repo was found that captures a TV panel far-field array from a third-party app.** The closest documented analogue explains why:

- **meta-quest/agentic-tools (Portal TV)** (https://github.com/meta-quest/agentic-tools/blob/HEAD/skills/portal/resources/app-requirements.md): "The basic single-channel `handset-mic` input works for sideloaded apps with standard `RECORD_AUDIO`. **The privileged far-field / beamformed array does not.** … The HAL gates that path behind a native, signature-locked permission `com.facebook.alohasdk.permission.RECORD_AUDIO_PRIVILEGED`. Sideloaded apps can't access it — only Meta-signed first-party apps get it." A documented precedent for exactly the suspected TCL design: vendor far-field path = signature-locked; third parties silently fall back to a lesser/empty path.
- **TCL manuals** (web, not GitHub; e.g. https://www.manualslib.com/manual/4443996/Tcl-65qled850.html?page=14): "Turn the built-in MIC switch to on… Select General Settings > Device Preferences > Google Assistant… hands-free TV voice control is only available for selected models… recommended distance within 2 metres… Standby power consumption will increase because the built-in MIC is always listening." Same text in TCL 55Q6C / 65P8L / 50Q7C manuals. TCL's own docs route the built-in mic *exclusively* through Google Assistant enablement + a hardware MIC switch — no documented third-party path at all.
- **Android TV platform baseline** (https://developer.android.com/training/tv/get-started/hardware): Android TV officially lists Microphone (`android.hardware.microphone`) as *unsupported* TV hardware; "Some TV controllers have a microphone, which is not the same… The controller microphone is fully supported." `RECORD_AUDIO` implies the microphone feature unless declared `required=false`. Also (via MakeUseOf's summary of Google's developer docs): when the system-wide mic toggle is off, apps that request audio simply receive silence, no error — platform-documented behaviour for the privacy toggle (ours is ON).

### 5.5 Intercom / walkie apps — the category is empty in public code

**No repo was found that does TV-built-in-mic → phone intercom.** Every candidate either uses the remote's mic, a USB mic, or the phone's mic:

| Repo | URL | What it actually captures |
|---|---|---|
| Mitmi – Family Video Calls (non-GitHub) | https://issuetracker.google.com/issues/565796467 | The intercom app behind §5.1 — trying to use webcam/TV mics for family calls on Google TV, failing on the HAL/policy layer. Closest real-world analogue to our project. No public repo. |
| antomanc/remote-dictation (NEW) | https://github.com/antomanc/remote-dictation (URL as returned by search) | Fire TV Stick + LineageOS: "the ROM's kernel driver tells the remote to start streaming Opus audio while [KEYCODE_SEARCH] is held… The audio HAL decodes it to 16 kHz mono and exposes it to apps as a Bluetooth LE input. **Audio therefore only flows while the button is down**… always-listening voice keyboards stall." Push-to-talk state machine + `AudioRecord` capture module is reusable; also a possible explanation for why short remote activity opens our gate only briefly. |
| namila007/LanMic-Android | https://github.com/namila007/LanMic-Android/ | Phone-as-mic → TV speakers over Wi-Fi UDP (the opposite direction; our already-working direction). |
| canaflj/SonyRemoteWithVoice (NEW) | https://github.com/canaflj/SonyRemoteWithVoice | Phone-side remote speaking ATV Remote Protocol v2; recognition runs **on the phone**. TV mic not used. |
| FutureSpeakAI/agent-friday-tv (NEW) | https://github.com/FutureSpeakAI/agent-friday-tv | TV voice assistant: "voice **from the remote**: hold OK, ask a question" — remote mic, explicitly. |
| ScreenTinker (NEW, tangential) | https://git.chrischro.me/Archive/screentinker | "Voice intercom + PA broadcast… `remote.mic` (has a mic to send back)… 2-way audio… only offered when it declares remote.mic" — Android signage panels, not Google TV; capability-declaration pattern is interesting. |
| andrew-malitchuk/kite-aos roadmap (NEW, tangential) | https://github.com/andrew-malitchuk/kite-aos/blob/HEAD/ROADMAP.md | Planned (not built) acoustic presence detection on Android TV via AudioRecord amplitude; notes "USB mic or built-in mic" on TV boxes. |


---

## 6. Candidate apps — ready-made APKs to install and learn from

Each entry: where to get it, its exact mic config, and what installing it on our TV would prove. (Installation is the campaign team's call — this list is the menu, with the reasoning.)

| # | App | Where | Exact mic config | What it would prove |
|---|---|---|---|---|
| 1 | **LocalEar** (impascab/localear) | GitHub Releases — ready APK: `github.com/impascab/localear/releases/latest/download/LocalEar.apk` (newest release SHA-256 `e862fbb3…56ebb`, §2.1) | `MIC` source, **44100 Hz**, MONO, PCM-16, buffer `max(minBuffer, 8192)` B, classic `AudioRecord` constructor, **no device routing, no `FEATURE_MICROPHONE` check**, foreground Activity only, software AGC up to +60 dB; setprop diagnostics `debug.projectmtv.micsource` / `.micrate` / `.miclog` | **The single most informative install.** Whether a foreground, plain-`MIC`/44.1 kHz capture with no tricks produces non-silent samples on *our* RTD2875P / Android 12 (author's proof is Android 14, different SoC). Its `miclog` dBFS readout distinguishes true digital silence from a merely quiet −70 dBFS signal — i.e. it tells us whether our gate is "closed" or just "very quiet". Would NOT prove anything about background/FGS capture (it has none for the mic). |
| 2 | **MicLoop** (vipwil/micloop) | **No releases** — GitHub Actions CI debug artifact, or build from source (JDK 17 + SDK 34, `./gradlew assembleDebug`) | `MIC` source, **48000 Hz**, MONO, PCM-16, buffer `max(minBuffer, frames*2)`, `setPreferredDevice` to USB input only (default route otherwise), held by a **`microphone`-type foreground service** (`startForeground` before recording, `START_STICKY`, AudioLoop rebuilt every `onStartCommand`), gain 0.8–4.0× + DSP | A human-ear test: speak → hear yourself = the mic opened. Proves whether `MIC`/48 kHz held by a mic-type FGS captures real audio on our TV, **and** whether our firmware defaults `START_FOREGROUND` to `ignore` — its FgsCompat prompt + the `silenced pack=io.github.vipwil.micloop` log line diagnose exactly that. Caveats: verified only on a projector with a **USB** mic (Android 12); `preferUsbInput()` means a clean built-in-mic test needs **no USB audio device attached**. |
| 3 | **Kellie's Voice** (chadakenn/Kellies-Voice) | GitHub Releases — signed APK (repo README: "install the signed APK from the latest GitHub Release") | Test capture uses **`VOICE_RECOGNITION`**; wake-word listener requires a mic that can record **16 kHz**; user-triggered TALK capture to a Home Assistant pipeline; includes the #71 hardware mic diagnostics (per-input enumeration + capture probe) | Gives us a **second, independent diagnostic instrument**: its preflight/diagnostics would show how *it* reads our TV's inputs (does it also see a phantom `BUILTIN_MIC`? does its routed-device validation pass or fail?), and whether a `VOICE_RECOGNITION` capture in a foreground voice UI behaves differently from our `MIC` capture. Its shipped verdict logic ("only non-microphone routes → no usable mic") is a ready-made comparison baseline. |
| 4 | **OnlyTCL Claude TV app** (`claude-tv.apk`) | GitHub Releases — https://github.com/Isllanrx/OnlyTCL/releases/tag/v1.0.0 (suite APKs incl. `claude-tv.apk`, `zeusremote.apk`) | No capture config of its own in the interceptor path — routes the voice **key** to its own foreground voice UI (Bell mode); durable mechanism per its own scripts is the **ASSISTANT role** (§1.2, §1.4) | Would test the **ASSISTANT-role hypothesis on our set**: does an app holding/using the assistant path get a working mic where a plain recorder gets silence? Also its `diagnose_tv.ps1` (not an APK — a PC-side script) is directly reusable as our passive arming detector (§1.5). Caveats: built for RTD2851M / Android TV 11; its "<200 ms activation" claim is unverified (§1.4b); the accessibility interceptor filters ALL keys and its own author abandoned it. |
| 5 | **CleanYourTV `tools/privacy.py`** (not an APK — audit script) | https://github.com/Gathin23/cleanyourtv (`tools/privacy.py`, `docs/privacy.md`) | n/a — audits, per candidate package: firmware `voice_interaction_service` naming, declared `RECORD_AUDIO`, shared system UID, and **AppOps history containing actual microphone access** | Tells us **which package on our TV actually touches the mic** (vs merely holding the permission) — the cleanest way to confirm whether anything besides katniss/tv.remote.service ever records on our set, and whether our own app's attempts even register in AppOps. |

**Not candidates:** LanMic (phone→TV direction only), SonyRemoteWithVoice / agent-friday-tv (remote/phone mic), Mitmi (no public repo/APK found), androidtvremote2 (a library for injecting audio *into* the TV, not an on-TV recorder).

---

## 7. Newly discovered settings, properties & platform components

### 7.1 Properties & settings

| Item | Value / meaning | Source |
|---|---|---|
| `odm.tcl.micmanager.enable` | Only published value: **`false`** (MediaTek G05 set), glossed by the list author as "no far-field mic on this set, the voice remote is the only mic". No `true` value published anywhere. Value on RTD2875P unknown — one `getprop` answers it (§3.2). | https://tvdebloat.com/data/sources/tcl-g05-google-tv.txt L181–L200 |
| Settings → Privacy → Microphone (sensor privacy) | A real gate for the on-remote mic on TCL: broken state logs `AppOpsDisclosureService: com.google.android.katniss doesn't have access to the on-remote mic`; turning Microphone access ON fixed it and survived reboot. **`dumpsys sensor_privacy` is NOT a reliable readout** (read `state_type=1` both broken and working). | CleanYourTV TROUBLESHOOTING.md L1304–L1315 — https://www.armgit.com/armgit/cleanyourtv/blob/main/docs/TROUBLESHOOTING.md |
| `settings get secure assistant` / `voice_interaction_service` / `voice_recognition_service` | Who holds the assistant/voice slots — part of OnlyTCL's standard diagnosis; on TCL firmware these slots mediate the recording gate (§4.2). | OnlyTCL `diagnose_tv.ps1` L64–L76; `inspect_tv.ps1` L23–L29 |
| `enabled_accessibility_services` + `accessibility_enabled` | How OnlyTCL arms its key interceptor (`settings put secure …`, §1.2) — but note `input keyevent` skips a11y key filtering entirely, and on TCL an "enabled" service may never be **bound** (check `dumpsys accessibility` for `Bound services:{}` / `Crashed services`). | OnlyTCL `enable_a11y.ps1` L16–L18; CleanYourTV TROUBLESHOOTING.md L1801–L2044 |
| `appops set <pkg> APP_AUTO_START allow` **+ `appops write-settings`** | TCL's `TclAppBoot` **blocks third-party accessibility-service binds and boot receivers** unless the app holds AUTO_START: log line `[TclAppBoot] … calleeComponent='…', bootType='bind_service', isAllow='false', reason='callee_does't_have_OP_AUTO_START_permission'` (TCL 55S470G, **Google TV 12**). The fix that lasted: the appops grant **plus `appops write-settings`** (ops persist lazily; without it a quick reboot drops the grant). Op name varies by build (`APP_AUTO_START` vs `AUTO_START` — use what `appops get` prints). Also blocks CleanYourTV's launcher key services on G10 until granted. | TROUBLESHOOTING.md L2024–L2044; https://tvdebloat.com/data/sources/tcl-g10-google-tv.txt L234–L240 |
| `appops set --uid <pkg> START_FOREGROUND allow` | One-time fix when firmware defaults `START_FOREGROUND` to `ignore` and a mic FGS gets silenced on leaving the foreground (symptom log: `rec update ... silenced pack=<pkg>`). | MicLoop README + `docs/COMPATIBILITY.md` (§2.2) |
| `pm enable com.google.android.tv.remote.service` | Restores the remote-mic bridge **without a reboot** if the package was disabled — on G10/RTD2875P, re-enabling *only* this package restored the mic button. | CleanYourTV G10 list L242–L252; `tests/test_g10_mic_bridge.py` |
| `debug.projectmtv.micsource` / `.micrate` / `.miclog` / `.testsignal` | LocalEar's own diagnostic system properties (override AudioSource int / rate; enable per-2 s dBFS logging; synthetic test signal) — usable the moment LocalEar is installed (§2.1). | LocalEar `PhonePcmCapture.java` L75–162 |

**Absence finding:** the only TCL mic-related system property found in *any* assigned source is `odm.tcl.micmanager.enable`. No `persist.*`, `ro.*` or `vendor.*` mic property, no audio-policy XML, and no HAL service name for the mic appears in OnlyTCL, CleanYourTV, TidyTV, tvdebloat or TV Slim. The published RE/debloat corpus treats the TCL mic chain as **packages + framework policy classes + the remote-service bridge**, observable via `dumpsys media.audio_policy` / logcat tags (`AudioBridgeX`, `PuremicGlobal`, `Tcl_AudioPolicyManager`).

### 7.2 TCL packages in the mic/key chain (each with source)

| Package / component | What the sources say | Source |
|---|---|---|
| `com.tcl.micmanager` | "Microphone manager" / "remote microphone manager" / "(karaoke)"; individual function undocumented everywhere; keep enabled (§3). | §3.1 table |
| `com.tcl.assistant` | "TCL voice service" / "TCL's Google Assistant bridge". In the voice-off group on nearly every TCL list; disabling it (with katniss+micmanager) kills the mic button. OnlyTCL also disables it while keeping katniss. | https://tidytv.winkle.dev/tv/tcl-beyondtv2-android-11/ ; OnlyTCL `tv_debloat.sh` |
| `com.tcl.systemserver` | **Keep — "(mic hotkeys)"** on G09 (Android 12); on G10: *"Keep com.tcl.tvinput, com.tcl.dashboard, com.tcl.suspension, com.tcl.autopair and com.tcl.systemserver too"*. DebloatTV paraphrase: systemserver/dashboard/suspension *"run HDMI inputs, the source menu and the remote's mic keys"*. | https://tvdebloat.com/data/sources/tcl-g09-google-tv.txt L20–L24; G10 list L186–L188 |
| `com.tcl.system.server` | Distinct package (note the dot): TV Slim protected list — "Remote key handling". | https://tvslim.app/packages/ |
| `com.tcl.eva` | "EvaService, **RemoterService**" (G05, left enabled as unclear); kept on C755/C7K; TV Slim: "EVA assistant — Voice assistants and standby, Low risk". | G05 list L198–L200; https://tvslim.app/packages/ |
| `com.tcl.tcl_bt_rcu_service` | Bluetooth remote service — on G05's explicit **keep** list ("remote"). | G05 list L20–L22 |
| `com.tcl.autopair` | Remote pairing; keep list of G05, G09, G10, C755. TV Slim protected: "Remote pairing." | https://tvslim.app/packages/ |
| `com.tcl.globalkeyoverlay` | "Handles the remote's global keys" (TV Slim protected); kept on C755/C7K. | https://tvslim.app/packages/ |
| `com.tcl.framework.custom` | TV Slim protected: "Remote key receiver." | https://tvslim.app/packages/ |
| `com.tcl.keycustomfunctionservice` | TV Slim protected: "Remote keys and the fallback home screen." | https://tvslim.app/packages/ |
| `com.tcl.partnercustomizer` | Owns remote partner keys (`TKeyActivity`); on G10 the remote's YouTube button routes through it via `googletvcustomer://com.tcl.partnercustomizer/startapp?packagename=…`. | https://tvslim.app/packages/ ; G10 list L94–L96 |
| `com.tcl.suspension` | Source/Input panel the remote's Input button opens; TCL's input policy hands `KEYCODE_TV_INPUT` to it **before accessibility services see it**, so `INPUT_KEY_SERVICE=1` can't redirect it (C755, remote BT_RC833_A1). | https://cleanyourtv.site/tv/tcl-c755-google-tv/ |
| `com.tcl.smartalexa` | TCL's Alexa bridge/client; in voice-off groups; **firmware re-enables it at every boot** on G05/55Q750G. | G05 list L28–L30 |
| `com.google.android.katniss` | Google Assistant / voice search; the actual `AudioRecord` consumer (`inputSource 6` VOICE_RECOGNITION, 16 kHz mono in the traced cases). | TROUBLESHOOTING.md L1317–L1349 |
| `com.google.android.tv.assistant` | "Assistant LED service" — in voice-off groups (43P615, BeyondTV, 43EP660, BeyondTV2). | https://tidytv.winkle.dev/tv/tcl-43p615/ |
| `com.google.android.speech.pumpkin` | Offline speech recognition — in voice-off groups (55C715, BeyondTV, 43EP660). | https://tidytv.winkle.dev/tv/tcl-55c715/ |
| `com.audiocn.karaoke.micmanager` | "Karaoke microphone manager" — China MT9655 only, listed beside `com.tcl.micmanager` glossed "(karaoke)". | https://tidytv.winkle.dev/tv/tcl-mt9655-cn-android14/ |
| `voice_ap` (process) + `katniss:interactor` | On BeyondTV (rt2851, Android TV 9) and SEMP 50P8M: *"voice_ap and katniss:interactor used ~45% of one core all day"* — the stated reason that list turns voice off. | https://tidytv.winkle.dev/tv/tcl-beyondtv-rt2851/ |
| `TclPhoneWindowManager` | TCL's phone-window-manager logs every key: `handleKeyBeforeQueueing, key = <code>, down = true` (55C728, Google TV 11). Main logcat buffer there holds **well under a minute** — read it immediately after the press. Ground truth for what a helper receives: a temporary `Log.d` at the top of its `onKeyEvent` printing `getKeyCode()/getScanCode()/getDeviceId()`. | TROUBLESHOOTING.md L1880–L1887, L1801–L2044 |
| `com.android.server.policy.TclShortCutKeyManager` | On G10/RU-region 55P6K, the **framework itself** answers gear (83), TV (4001) and Input (178) with no key helper bound: 83→TV Settings, 4001→Live TV (`com.tcl.tv`) EPG, 178→input switcher (`com.tcl.suspension`); synthetic `KEYCODE_GUIDE` (172) goes to launcherx and dies. Verified by injecting 83/172/4001/178/166/167 over ADB. | G10 list L12–L38 |
| `TclActivityManager` + `TclWinInjector` | The BeyondTV2 assist chain of §4.2. | `tests/test_tcl_voice_after_home_install_note.py` |
| TCL custom keycodes (G10, BT_RC833 remotes) | Netflix 4062, YouTube 4065, Prime Video 4099, Web 4159, TV/Dashboard 4001, gear 83 (scancode 233), Input 4514 on one unit (scancode 139). All dead once launcherx is off unless a key helper is bound. | G10 list L68–L72, L124–L128 |
| `settings_key_keycodes`, `INPUT_KEY_SERVICE`, `HOME_KEY_SERVICE`, `APP_AUTO_START` | CleanYourTV launcher's own arming knobs for the above; e.g. C755 gear worked with `settings_key_keycodes 83 + 4077` and `HOME_KEY_SERVICE=1`. | https://tvdebloat.com/data/sources/tcl-c755-google-tv.txt |

---

## 8. Arming tricks & testable hypotheses (each with source)

1. **Wake a slept remote with ANY key, then open the mic immediately.** Repro: remote idle ~1 min (sleeps) → any press (D-pad Right) → AudioBridgeX registers a remote-submix policy at once. Our Volume+ ramp fits this pattern; volume is likely not special. *Source:* Stremio #3044 (§4.3).
2. **Detect the window, don't guess it.** Registration is a system-wide audio-policy event (it invalidated a playing AudioTrack in #3044); watch `dumpsys media.audio_policy` for a remote-submix mix / `Available input devices` changes, logcat tags `AtvRemote.AudioBridgeX`, `PuremicGlobal`, `Tcl_AudioPolicyManager`, or an `AudioDeviceCallback` in-app. *Sources:* OnlyTCL `diagnose_tv.ps1` L111–L149 (§1.3); Stremio #3044; jitsi-meet #16701 (§5.3).
3. **Arm the policy BEFORE the recorder exists.** CallVault's dynamic-policy design is "armed before the call's audio track exists" — consistent with our successes (remote activity *preceded* our mic open; registration landed ~300–600 ms after). Opening the recorder first and hoping the policy arrives may race the wrong way. *Source:* CallVault commit (§5.3).
4. **Foreground is part of the gate on TCL Realtek firmware.** The assist chain requires `ACTION_ASSIST` fired **in the foreground** via the Home activity; background invocations are refused (`Recording audio is not allowed for this invocation on R.`). A foreground voice UI is the proven shape (OnlyTCL's Bell mode, Kellie's TALK, LocalEar's foreground Activity). *Sources:* §4.2; §1.2; §4.5.
5. **Injected keys are not the physical button.** `input keyevent 84` takes a different firmware path; accessibility key filtering is skipped for injected keys; on G10 a real mic press produces **no `/dev/input` events at all**. Any test protocol that injects keys proves nothing about the physical path. *Sources:* §4.2; §4.1; TROUBLESHOOTING.md L1801–L2044.
6. **Don't gate on `FEATURE_MICROPHONE`.** Working apps declare `android.hardware.microphone` `required="false"` and just try `AudioRecord`; TVs with working mics routinely don't declare the feature (LocalEar's TCL, HA's Sony). *Sources:* §2.1, §2.2, §5.2.
7. **Expect −65…−70 dBFS when it works.** A "successful" open may look silent without gain: LocalEar applies up to +60 dB AGC with a noise gate; its `miclog` property gives a numeric dBFS readout to separate "gate closed" (true zeros) from "gate open but quiet". Also expect the *other* failure signature — a flat near-full-scale constant (Kellie's Philips #2, Mitmi's Chromecast) — which a silence check alone misses. *Sources:* §2.1; §4.5; §5.1.
8. **Hold the mic from a mic-type FGS started before recording; rebuild the recorder on restart; wait ~600 ms after stop.** MicLoop's pattern for Android 12+: `startForeground(TYPE_MICROPHONE)` first, `START_STICKY`, unconditional AudioLoop rebuild per `onStartCommand`, 600 ms settle after stop ("stop → immediate start" otherwise produces silence). If the FGS is silenced on backgrounding, check the `START_FOREGROUND` app-op. *Source:* §2.2.
9. **Check the two-package rule and the privacy toggle before deeper theories.** Katniss alone records silence when tv.remote.service is missing/disabled; the Settings → Privacy → Microphone toggle is a separate real gate whose state `dumpsys sensor_privacy` misreports. *Sources:* §4.1.
10. **Grant `APP_AUTO_START` (+ `appops write-settings`) to any helper that must bind at boot / as an accessibility service on TCL Google TV 12** — otherwise `TclAppBoot` silently refuses the bind. *Source:* §7.1.
11. **A shell-privileged helper is a published pattern** for reaching what normal apps can't: sunus's `SubmixRecorder` runs with shell privileges via a self-ADB connection (no root, no PC) and reads the `REMOTE_SUBMIX` source; scrcpy works on the same principle. This is the privilege tier that could plausibly observe/register around the submix where a normal app gets silence. *Source:* §5.3.
12. **Protocol `KEYCODE_SEARCH` stands up a voice session in the remote service** (androidtvremote2's `start_voice`) — an untested candidate trigger for the same registration a physical press produces; but per trick 5, injected/protocol keys may not reproduce the physical path on TCL firmware. Flagged as hypothesis, not fact. *Sources:* §4.4; §4.2.

---

## 9. Negative results & open gaps

- **"AudioBridgeX" has exactly one public hit** (Stremio #3044). No GitHub code, no other issue, no repo. The class is closed-source inside Google's remote service; the only RE route to its triggers is decompilation (JADX, §1.5), not literature.
- **No manufacturer publishes a mic-gate spec** — not TCL, not Sony (whose guides present the built-in MIC purely as an Assistant feature with a physical switch), not anyone. The behaviour is firmware/model-specific, not a documented industry standard.
- **No public code captures a TV panel far-field array from a third-party app**, and **no public intercom app records from a TV built-in mic** (§5.4, §5.5). LocalEar remains the only public proof of third-party room-audio capture from a TCL panel mic — foreground-only, −70 dBFS class.
- **micmanager's internal function is documented nowhere.** Every claim beyond "microphone manager, keep it enabled" is inference (§3).
- **Unknowns no source answers:** the AudioBridgeX registration's lifetime/deregistration condition; whether a Bluetooth remote is required for the trigger; whether our set's `odm.tcl.micmanager.enable` is true/false/absent; whether a protocol `KEYCODE_SEARCH` registers the policy on-TV; what `PuremicGlobal` and `Tcl_AudioPolicyManager` log in the armed vs silent states on RTD2875P.
- **Retrieval gaps in this research:** OnlyTCL's `ClaudeTvAccessibilityService.java` / `VoicePanel.java` (429; reconstructed from callers, marked as inference); CleanYourTV TROUBLESHOOTING.md's mic section beyond line ~487 in one mirror (covered via the armgit mirror and search extracts); MicLoop's `MainActivity.java` not read line-by-line (behaviour taken from its own ARCHITECTURE.md/CLAUDE.md, which agree with `MonitorService.java`); LocalEar's newer release tag name not visible (only that it succeeds 1.0.0).

*End of report. Prepared for the intercom campaign team; nothing in this document was tested on the TV.*
