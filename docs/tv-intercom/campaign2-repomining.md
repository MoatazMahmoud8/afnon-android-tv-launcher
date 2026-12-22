# Campaign 2 — Repo Mining (desk research only)

Compiled 2026-12-22 (AEST) from public GitHub / tvdebloat / tidytv pages read via browser tools.
No TV contact, no downloads executed, no installs.
Access note: the browser service rate-limited (HTTP 429) part-way through; after it recovered,
every target was re-attempted. What remains unread is listed in §6 and stated as gaps, not
guesses.

Context under test: TCL TV (Realtek RTD2875P, Android 12) built-in mic returns digital zeros
(peak=1) to ordinary apps unless `tv.remote.service` AudioBridgeX registers an ad-hoc audio
policy after physical-remote activity.

---

## 1. impascab/localear — LocalEar (fork of ProjectM TV)

Repo: https://github.com/impascab/localear — default branch `main`, commit
`3c0a4d1afae060cf1b9b1d7b05eb883cd79258b8` at read time.
Author-tested hardware (README): "I tested it on a physical TCL 65M8L Pro (Mali-G52 GPU,
Android 14)".

README claims (quoted):

> "Automatic microphone gain with a noise gate, and **Mic sensitivity** | The TV's mic delivers
> music around -70 dBFS; without the gain, presets get silence"
>
> "Uses the microphone even when the TV doesn't declare one | My TCL 65M8L Pro has a working mic
> but doesn't list it, so the original said 'Unavailable'"
>
> "The microphone is only on while LocalEar is open on screen. Leave the app and it stops
> listening." (foreground-only capture)
>
> Troubleshooting: "No sound detected at all — Check the microphone permission in the TV's app
> settings; some TVs only have a mic in the remote, which apps can't use"

### 1.1 The capture class: `PhonePcmCapture.java`

File: `app/src/main/java/com/example/projectm/visualizer/PhonePcmCapture.java`
(the same package the task named; there is no separate TV-only capture class in that package —
`MainActivity.java` holds a `Visualizer` player-session path for TV playback and a
`PhoneAudioInput` for mic/playback capture).

Exact configuration (quoted, line-wrapped in the GitHub rendering; values verbatim):

```java
static final int SAMPLE_RATE = 44100;
```

```java
static AudioFormat format() {
    return new AudioFormat.Builder().setSampleRate(SAMPLE_RATE)
        .setChannelMask(AudioFormat.CHANNEL_IN_MONO).setEncoding(AudioFormat.ENCODING_PCM_16BIT).build();
}
```

Buffer size — computed, floor of 8192 bytes:

```java
static int bufferSize(int rate) {
    int minimum = AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO,
        AudioFormat.ENCODING_PCM_16BIT);
    return Math.max(minimum, 8192);
}
```

Creation — **legacy constructor, NOT `AudioRecord.Builder`**:

```java
static PhonePcmCapture microphone() {
    int rate = micRate();
    PhonePcmCapture capture = new PhonePcmCapture(() -> new AudioRecord(micSource(),
        rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, bufferSize(rate)), null, rate);
    return capture;
}
```

Input source — default `MIC`, with two diagnostic system-property overrides (this is the most
directly reusable detail in the repo for a source/rate sweep):

```java
/** Diagnostics: debug.projectmtv.micsource picks another AudioSource (e.g. 9 UNPROCESSED, 6 VOICE_RECOGNITION). */
private static int micSource() {
    ...
    String v = ProjectMJNI.getSystemProperty("debug.projectmtv.micsource");
    ...
    return MediaRecorder.AudioSource.MIC;
}
```

```java
/** Diagnostics: debug.projectmtv.micrate picks another capture rate (e.g. 16000). */
private static int micRate() { ... return SAMPLE_RATE; }   // SAMPLE_RATE = 44100
```

So the shipped defaults are: **source = `MediaRecorder.AudioSource.MIC` (1), sample rate =
44100 Hz, channel = `CHANNEL_IN_MONO`, encoding = `ENCODING_PCM_16BIT`, buffer =
`max(getMinBufferSize(44100, MONO, PCM_16BIT), 8192)` bytes**, legacy constructor.
Author-documented alternates he himself tested via the debug properties: source 9 =
`UNPROCESSED`, source 6 = `VOICE_RECOGNITION`, rate 16000.

Other capture facts from the same file:

- **No `setPreferredDevice`, no input-device enumeration** in the capture path (none in this
  file).
- **No audio effects attached**: no `AcousticEchoCanceler`, `NoiseSuppressor` or
  `AutomaticGainControl` anywhere in the file. All "gain" is software (see 1.2).
- Read loop: dedicated thread `"PhoneAudioCapture"`, `Process.setThreadPriority(
  Process.THREAD_PRIORITY_AUDIO)`; blocking reads of `short[1024]` (1024 samples = 2048 bytes
  per read); after `startRecording()` it verifies
  `created.getRecordingState() != AudioRecord.RECORDSTATE_RECORDING` → throws
  `"Audio input did not start"`.
- Optional level logging (`debug.projectmtv.miclog=1`), ~every 2 s (every 86 blocks):
  `"MIC peak=%d rms=%.1f (%.1f dBFS) floor=%.1f dBFS gain=%.0f (%.0f dB) rate=%d"`.

### 1.2 Mic-presence check — deliberately NOT a feature check

File: `app/src/main/java/com/example/projectm/visualizer/PhoneAudioInput.java` (quoted):

```java
} else if (microphone == null) {
    // Some TVs (e.g. TCL Google TV) have a working built-in mic without declaring
    // FEATURE_MICROPHONE, so try to record; PhonePcmCapture reports "Unavailable" on failure.
    microphone = PhonePcmCapture.microphone();
}
```

i.e. presence is established by **attempting capture and treating failure as "Unavailable"**,
never by `PackageManager.FEATURE_MICROPHONE` and never by enumerating input devices.

Lifecycle: activity-owned; `resume()` starts, `pause()` → `stop()`; README states the mic is
only on while the app is open on screen (foreground-only).

**Which build ships — resolved:** the README "For developers" section builds the LocalEar APK
with `./gradlew :app:assembleRelease -PandroidTouchscreen=true   # LocalEar APK`, and
`MainActivity.java` creates `PhoneAudioInput` only `if (BuildConfig.TOUCHSCREEN)`
(line 284: `if (BuildConfig.TOUCHSCREEN) phoneAudio = new PhoneAudioInput(this, prefs);`,
line 939: the "Audio input" row is likewise TOUCHSCREEN-gated). So the shipped LocalEar APK —
including the one tested on the TCL 65M8L Pro TV — is the touchscreen build, and
`PhonePcmCapture` (LE-1) **is** the TV-tested mic path. The non-touch TV flavour instead uses
the `android.media.audiofx.Visualizer` player-session path in `MainActivity` (no mic).

### 1.3 Software gain math: `PcmWaveform.Gain`

File: `app/src/main/java/com/example/projectm/visualizer/PcmWaveform.java`. Class doc (quoted):

> "A TV's built-in microphone delivers music at about **-65 dBFS over a -80 dBFS floor**: the
> plain `>> 8` turns that into a flat line."
> "Full gain (up to `MAX_GAIN`, +60 dB, bringing the recent peak to half scale) only when the
> signal is at least `GATE_OPEN_DB` above the floor; below `GATE_SHUT_DB` the gain keeps the
> floor under one 8-bit step… Gain falls fast (no clipping) and rises slowly; a tanh soft
> limiter catches overshoot. Loud inputs (peak at or above half scale) pass unchanged."

Exact constants (quoted):

```java
static final float MAX_GAIN = 1024f;          // = +60 dB ceiling
static final float GATE_SHUT_DB = 6f;
static final float GATE_OPEN_DB = 10f;
static final String[] SENSITIVITY_LABELS = {"Low", "Auto", "High", "Max"};
static final int SENSITIVITY_AUTO = 1;
// per level: gate shut dB, gate open dB (above the learned room noise), gain ceiling
private static final float[] SHUT_DB = {12f, GATE_SHUT_DB, 1f, 0f};
private static final float[] OPEN_DB = {16f, GATE_OPEN_DB, 5f, 0f};
private static final float[] CEILING = {256f, MAX_GAIN, MAX_GAIN, MAX_GAIN};
private static final float TARGET = 0.5f * 32767f;
private static final float QUIET_FLOOR = 128f; // floor x gain stays below half an 8-bit step
static final float FLOOR_SEED_MAX = (float) (32767 * Math.pow(10, -70 / 20.0)); // -70 dBFS seed
```

Algorithm per 1024-sample block (from `Gain.apply`, quoted lines):

```java
peakEnv = peak > peakEnv ? peak : peakEnv * 0.977f + peak * 0.023f;
rmsEnv  = rms > rmsEnv ? rmsEnv * 0.5f + rms * 0.5f : rmsEnv * 0.95f + rms * 0.05f;
floor = floor < 0 ? Math.max(1f, Math.min(rms, FLOOR_SEED_MAX))
                  : Math.max(1f, Math.min(floor * 1.0002f, Math.max(rms, 1f)));  // rises ~0.08 dB/s, drops at once
float full  = clamp(TARGET / Math.max(peakEnv, 1f), 1f, CEILING[level]);
float quiet = clamp(QUIET_FLOOR / floor, 1f, full);
float snrDb = (float) (20 * Math.log10(Math.max(rmsEnv, 1f) / floor));
float open  = level == MAX ? 1f : clamp((snrDb - SHUT_DB[level]) / (OPEN_DB[level] - SHUT_DB[level]), 0f, 1f);
float target = (float) Math.exp(Math.log(quiet) + open * (Math.log(full) - Math.log(quiet))); // blend in dB
gain = target < gain ? target : gain + (target - gain) * 0.02f; // fast down, slow up
// per sample: linear below 0.5 FS, tanh knee above:
float x = pcm[i] * gain / 32767f;
float y = Math.abs(x) <= 0.5f ? x : Math.signum(x) * (0.5f + 0.5f * (float) Math.tanh((Math.abs(x) - 0.5f) / 0.5f));
out[i] = (short) Math.round(y * 32767f);
```

Relevance to Campaign 2: LocalEar's whole approach assumes the HAL **does** deliver a real,
merely very quiet signal (≈ -65…-70 dBFS) on a TCL set with plain `MIC` @ 44.1 kHz — it contains
no policy/property/device trick to un-gate a mic that returns exact zeros.

### 1.4 AGENTS.md

`AGENTS.md` exists at repo root (rendered 1,676 lines). The sections read describe the upstream
ProjectM TV architecture; the only AudioRecord mentions found by in-page search were:

> "Phone-only Audio input selects Microphone (activity-owned AudioRecord) or Phone playback
> (API29+ consented AudioPlaybackCapture in a mediaProjection foreground service); both stop on
> pause"
> "| Phone audio input | `AudioRecord` microphone or API29+ `AudioPlaybackCaptureConfiguration`
> / MediaProjection (`PhoneAudioInput`, `PhonePlaybackService`, `PhonePcmCapture`) → unsigned
> mono `ProjectMJNI.addWaveform` | … | Foreground-only"

GAP (narrowed): in-page searches of the rendered AGENTS.md for "AudioRecord" (2 hits, both
§1.4 above), "gain" (~19 hits, all shader/native-trails "gain", none about the microphone),
"dBFS", "noise gate", "FEATURE_MICROPHONE" and "MicCapture" returned **no LocalEar mic
section** — the rendered AGENTS.md is essentially the upstream ProjectM TV contributor file.
The authoritative mic documentation in this repo is the code + comments in §1.1–1.3 and the
README table.

---

## 2. vipwil/micloop — MicLoop

Repo: https://github.com/vipwil/micloop — commit `46ad5aa00bc146a03c55b76351cc5cb66957aabb`.
Five classes, no AndroidX. Architecture (README): `MainActivity ──start──▶ MonitorService
(foreground service) ──▶ AudioLoop (thread) ──▶ AudioRecord ──▶ Dsp ──▶ AudioTrack`.

### 2.1 Exact capture configuration — `AudioLoop.java` (quoted)

File: `app/src/main/java/io/github/vipwil/micloop/AudioLoop.java`

```java
private static final int SAMPLE_RATE = 48000;
...
int inMinBuf = AudioRecord.getMinBufferSize(
    SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
int frames = Math.max(240, latencyMs * 48); // per ms 48 samples, minimum 5 ms
int inBufBytes = Math.max(inMinBuf, frames * 2);
r = new AudioRecord(MediaRecorder.AudioSource.MIC,
    SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO,
    AudioFormat.ENCODING_PCM_16BIT, inBufBytes);
preferUsbInput(r);
```

So: **source = `MIC` (1), sample rate = 48000 Hz, `CHANNEL_IN_MONO`, `ENCODING_PCM_16BIT`,
legacy constructor (NOT Builder for capture), buffer = `max(getMinBufferSize(48000, MONO,
PCM_16BIT), frames*2)` bytes where `frames = max(240, latencyMs*48)` and `latencyMs` defaults
to 20 (presets 5/10/20/40/200/400/600 ms) → default frames = 960, default requested buffer =
max(minBuf, 1920) bytes.** Reads: `short[frames]`, `r.read(in, 0, frames)`.

Device selection — the one place in any target repo that calls `setPreferredDevice`
(quoted; comment translates as "Prefer the USB microphone. A TV box may also have a built-in
mic; without specifying, the system may pick the wrong one"):

```java
private void preferUsbInput(AudioRecord r) {
    try {
        AudioManager am = (AudioManager) context.getSystemService(Context.AUDIO_SERVICE);
        if (am == null) return;
        for (AudioDeviceInfo d : am.getDevices(AudioManager.GET_DEVICES_INPUTS)) {
            int type = d.getType();
            if (type == AudioDeviceInfo.TYPE_USB_DEVICE
                    || type == AudioDeviceInfo.TYPE_USB_HEADSET) {
                if (r.setPreferredDevice(d)) return;
            }
        }
    } catch (Throwable ignored) {
        // some ROMs don't support specifying the input device; keep the default route
    }
}
```

Note: it prefers USB only; it never enumerates/selects `TYPE_BUILTIN_MIC`.

Other facts:

- **No audio effects** (no AEC/NS/AGC attach calls in AudioLoop.java). DSP is its own software
  chain (`Dsp`: high-pass, noise gate, presence EQ, compressor, reverb per README).
- Software gain: `public static volatile float gain = 2.0f;` (range 0.8×–4.0×, soft limiting);
  per sample `float s = (in[i] / 32768f) * g;`.
- Playback side uses `AudioTrack.Builder` (USAGE_MEDIA / CONTENT_TYPE_MUSIC, mono, 48 kHz,
  `PERFORMANCE_MODE_LOW_LATENCY` on API 26+) — capture does not use a Builder.
- Capture runs **inside a foreground service** (`MonitorService`), explicitly so monitoring
  survives another app coming to the front — the opposite lifecycle choice from LocalEar.
- README known limitations (quoted): "Android 12+ allows only one foreground app to record
  audio… If the karaoke app starts first, MicLoop gets silenced." / "Most TV audio policies do
  not expose SCO input, so a Bluetooth mic cannot be captured."
- README firmware note: some TVs block app-started foreground services (`START_FOREGROUND`
  appop defaults to ignore; symptom = "monitoring goes silent as soon as MicLoop leaves the
  foreground"); fix `adb shell appops set --uid io.github.vipwil.micloop START_FOREGROUND allow`.
- Verified device (README): OBE X7D Ultra projector, Android 12, "Works (requires the
  `START_FOREGROUND` ADB fix)". No TCL/Realtek device is listed as verified.

Service details — `MonitorService.java` (read in full after the rate-limit cleared; quoted):
comment: "Foreground service: holds the microphone and plays the sound to the speaker in real
time… Key point: must call startForeground as soon as possible in onStartCommand, so that even
if another app (e.g. KTV) returns to the foreground, the system still allows this service to
record." Code:

```java
// the microphone foreground-service type only exists from Android 11 (API 30)
if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
    startForeground(NOTIFY_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE);
} else {
    startForeground(NOTIFY_ID, n);
}
// startForeground is called BEFORE the AudioLoop thread is created/started
loop = new AudioLoop(this); loop.start(); isRunning = true;
return START_STICKY;
```

On (re)start it restores persisted settings with clamps: gain `Math.max(0.8f, Math.min(4.0f,
…))`, latencyMs clamped 5–600, effectMode clamped 0–3. If startForeground throws (permission
or FGS type not allowed) it `stopSelf()`s and returns `START_NOT_STICKY`.

---

## 3. Isllanrx/OnlyTCL

Repo: https://github.com/Isllanrx/OnlyTCL — commit `5a282be1d889fc9117c77dc9acda6236d8f4f311`.
Target platform (README, quoted): "TCL Smart TV (BeyondTV4 platform / Realtek RTD2851M SoC /
Android TV 11)"; SoC "Realtek RTD2851M (`rtd288o` / RTD2851 / RTD2880) Quad-Core ARM Cortex-A55
@ 1.3 GHz (32-bit `armeabi-v7a` userland)"; models incl. TCL 43P615 / 50P715 / 55P715 / P725,
C715 / C725 — i.e. the RTD2851M sibling line of our RTD2875P, but Android TV 9–11, kernel 4.19.

Mic-relevant findings from the README (quoted):

> "**Claude TV System Modules:** Native Rust intent router (`libclaudetv_rtk.so`), **hardware
> voice button interceptor (`ClaudeTvAccessibilityService`)**, and navigation scaling helpers
> built from scratch."
>
> "Claude (Anthropic): Claude TV implementation for Android TV 11 supporting Claude 3.5 Sonnet
> and Haiku with **direct physical remote microphone activation
> (`ClaudeTvAccessibilityService`)**."
>
> "`claude-tv.apk` (Claude AI for TV with **physical remote voice trigger**)."
>
> "Google Assistant / Katniss (`com.google.android.katniss`): Standard platform voice
> assistant, configured to coexist without input interference."
>
> Repo layout: "`apps/claude-tv/`: Accessibility service source, UI navigation helper, and Rust
> token optimization module." / "`system/debloat/`: Automated scripts to disable 31 factory
> bloatware packages" / RE method: "Dynamic Tracing & Forensics: REA…, ADB socket monitoring
> (`/proc/net/tcp`), SurfaceFlinger hardware fence inspection (`RHWC2`), and **audio/video
> pipeline tracking**."

Interpretation (labelled as such): OnlyTCL's voice path does **not** open the mic from a plain
app context — it intercepts the **physical remote voice button** via an AccessibilityService
and rides the remote-triggered activation, which is consistent with Campaign 2's premise that
remote activity is what arms the audio policy on Realtek TCL sets. The README contains **no**
AudioRecord configuration, no audio-HAL parameters, no `getprop`/property names, and no
mic-gating analysis.

Folder README — `apps/claude-tv/` (read after the rate-limit cleared; quoted):

> "Remote Voice Button Interception: `ClaudeTvAccessibilityService` intercepts physical remote
> microphone keys (**`KEYCODE_VOICE_ASSIST` / `KEYCODE_SEARCH`**) and triggers the voice
> overlay in < 200 ms."
> "D-Pad Focus Scaling: Bytecode injection via `ClaudeTvHelper`…"
> "Native Rust Module: `libclaudetv_rtk.so` for local intent routing and network token
> optimization."

`docs/HARDWARE_REALTEK.md` was also read in full: it covers only platform specs and the
video/VSC pipeline — **no audio, mic, HAL or property content**. The repo's `AGENTS.md` /
`CLAUDE.md` are 5-rule contributor guideline stubs with no technical content.

GAP (remaining): the `ClaudeTvAccessibilityService` **source file itself** was not read — the
`apps/claude-tv/` tree page rendered only its README, so whether the service (or the overlay it
triggers) then calls AudioRecord, and with what configuration, is still unmined. No audio-HAL
parameters, mic-gating analysis or system properties were found in any OnlyTCL document read
(README, apps/claude-tv README, docs/HARDWARE_REALTEK.md, AGENTS.md, CLAUDE.md).

---

## 4. chadakenn/Kellies-Voice — issue #71 and mic discussion

Repo: https://github.com/chadakenn/Kellies-Voice

### 4.1 Issue #71 — "Microphone access is hardware-dependent"

Actual issue title as published: **"Detect when the TV has no usable microphone instead of
sending silent audio to Assist"** (issue #71, published 2026-10-23). Body quoted in full
substance:

> "Hardware microphone diagnostics, v0.16.8, 'Try unverified microphone' OFF, no USB mic
> connected. Both sets report the same six inputs through
> `AudioManager.getDevices(GET_DEVICES_INPUTS)`, all named '2021/22 Philips UHD Android TV':
>
> Philips 55OLED856/12 (fw TPM211EA_R.101.001.005.115):
> id=20 type=25 (REMOTE_SUBMIX) [48000]; id=9 type=5 (LINE_ANALOG) [8000, 16000, 48000];
> id=10 type=17 (TV_TUNER) [8000, 16000, 48000]; id=18 type=26 [16000];
> id=12 type=9 (HDMI) [8000, 16000, 48000]; **id=16 type=15 (BUILTIN_MIC) [8000, 16000, 48000]**
>
> Philips 65PUS8507/12: (same six, ids permuted; BUILTIN_MIC id=16, type=15)
>
> So both report a **phantom TYPE_BUILTIN_MIC (id 16)**, which explains the preflight passing.
> **Neither TV has a microphone apps can use** (`dumpsys media.audio_policy` lists only Remote
> Submix In + line_in on the 55OLED856, Echo Reference In + line_in on the 65PUS8507).
>
> Also note id 18 / type 26: on the 65PUS8507 the audio_policy 'Echo Reference In' is id 18 at
> 16 kHz only, so this firmware appears to report its echo reference as type 26
> (TYPE_BLE_HEADSET on API 31+). An allowlist that trusts BLE headsets would also be fooled.
>
> Test VOICE_RECOGNITION (10 s, speaking normally):
> - 55OLED856/12: **every sample peak=0 /32768 RMS=0.000 (silence)**.
> - 65PUS8507/12: **every sample peak=30702 /32768 RMS≈0.635–0.645, flat for the whole 10 s
>   (constant near-full-scale signal, not speech)**.
> - Actual capture route: / [or: No 'Actual capture route' line appears in the output on either
>   TV.]
>
> So a silence check alone would catch the 55OLED856 but not the 65PUS8507; **validating the
> routed device (or offering an explicit 'no microphone on this TV' setting) looks more
> reliable** on these sets. Minor: the diagnostics header reads 'onn / Google TV' on both
> Philips sets."

Directly relevant to Campaign 2:
- A TV can **enumerate a BUILTIN_MIC device that does not exist in `dumpsys media.audio_policy`**
  — enumeration/preflight is not evidence of a usable mic; the policy dump is.
- `VOICE_RECOGNITION` capture on a phantom route yields either exact digital silence (peak=0)
  or a constant near-full-scale non-speech signal — i.e. "not zeros" is not proof of a working
  mic either; flatness/RMS-stability checks matter.
- The rendered issue page showed the body only (51 lines); no comment thread was present in the
  fetched copy.

### 4.2 Release/README discussion of #71

- v0.16.5 release notes (quoted): "**#71:** Detect when the TV only exposes non-microphone
  input routes and show actionable instructions. **A diagnostic override is available when
  Android firmware reports microphone routing incorrectly.**" Known limitations in the same
  notes: "Philips Android TV hardware compatibility… and **USB microphone capture still need
  physical tests. Vendor-restricted Google TV remote microphones cannot be unlocked by a normal
  Android app.**"
- v0.16.12 notes: "**Still in progress:** Philips/mic detection #71…"
- README (quoted): "**Known limitations:** Microphone access is hardware-dependent (#71), Fire
  TV testing is incomplete (#41)… **Google remote microphone interception is not implemented.**"
  Confirmed working hardware is the **onn 4K Pro / Google TV** (voice overlay, wake word etc.);
  Philips sets are the failing case. v0.16.14 adds "opt-in Okay Nabu" wake word under
  SETTINGS → Voice & microphone → Wake word (OFF by default).

README "Compatibility and important limits" (quoted): "Kellie's Voice uses a user-controlled
microphone; it **does not intercept the Google Assistant voice button** or promise access to
the remote's Bluetooth microphone." Tested column: voice conversation, overlay, HA control,
Frigate popups all "**Tested** on onn 4K Pro"; "Other Google TV and Android TV brands — Not
comprehensively tested". The Okay Nabu wake-word section adds a capture-rate datum: "**The
listener needs a microphone that can record 16 kHz**", the wake listener keeps the mic open
while LISTENING (privacy indicator on), and on Android 14+ a reboot cannot directly start mic
capture — reopening the app resumes an explicitly remembered ON choice.

Summary of configurations/conditions reported: capture source used in the #71 test =
`VOICE_RECOGNITION`; working = onn 4K Pro (Google TV) built-in/remote mic path; failing =
Philips TPM211EA sets where the only real policy inputs are Remote Submix / Echo Reference /
line_in despite a declared BUILTIN_MIC; USB mic capture = untested; vendor-restricted Google TV
remote mics = explicitly stated to be beyond a normal app's reach.

GAP: other mic-related issues beyond #71/#41 mentions were not individually read; the README
compatibility section (§4.2) was read in full.

---

## 5. Gathin23/cleanyourtv + tvdebloat / tidytv — `com.tcl.micmanager` & `odm.tcl.micmanager.enable`

The cleanyourtv per-model lists are mirrored with glosses at tvdebloat.com and
tidytv.winkle.dev ("Source: the … list in cleanyourtv by Gathin (MIT), tested on this model").

Every gloss found for the package:

| Source list | Gloss for `com.tcl.micmanager` | Grouping / consequence stated |
|---|---|---|
| TCL 43EP660 (tidytv) | "remote microphone manager" | "Off by choice"; FAQ: with the list applied the mic button will not work by default — "The list turns off Google voice search, the mic button and TCL's Assistant bridge." |
| TCL 43P725 (tidytv) | "your call — TCL microphone manager" | optional |
| SEMP TCL 50P8M (tidytv) | "remote microphone manager (~83 MB footprint)" | off-by-choice group |
| TCL 65EP68 (tidytv) | listed with `com.tcl.assistant` | group headed "the voice assistant and its microphone. Comment out to keep the remote's voice button working." |
| TCL 43P615 (tidytv) | "TCL microphone manager" | group "Voice, off by choice. The mic button goes dead. Comment out to keep the assistant." FAQ: "It turns off Google Assistant, the TCL voice service and the microphone manager." |
| TCL 55EP640 (tidytv) | "TCL microphone manager" | same "mic button goes dead" voice group |
| TCL 55C715 (tidytv) | "remote microphone manager" | "Voice, off by choice: the mic button and home-screen search go with it"; FAQ ties it to "Google voice search, speech recognition and the remote microphone manager" |
| TCL BeyondTV (RT2851) (tidytv) | "remote microphone manager (~83 MB footprint)" | voice off-by-choice group |
| TCL G06 Google TV (Indonesia) (tidytv) | (name only) | group headed "Voice assistant, off by choice (comment out all three to keep the remote's mic)" |
| TCL 43C645 / 60C635 (tvdebloat package page) | function "not documented" | grouped under "5. Voice assistant (off by choice on the 60C635; the 43C645 kept it…)"; advice: "keep it enabled unless you have model-specific evidence" / "Its individual function is not documented; keep it enabled…" |
| TCL G07 (tvdebloat) | — | field note: "`com.tcl.micmanager` and `com.google.android.apps.nbu.smartconnect.tv` were disabled for four days with no effect noticed (**voice was off by choice, so the mic was not used**)" — and the same list elsewhere classes it "Unclear, left enabled". |

The property — only one occurrence found anywhere (tvdebloat, TCL Smart TV Pro "G05", US;
MediaTek MT5889/MT9615, Google TV/Android 11), quoted verbatim from the list comments:

> "# Microphone (owner's choice): **no far-field mic on this set (odm.tcl.micmanager.enable=false),
> so the voice remote is the only mic.** With the assistants above disabled, also block
> RECORD_AUDIO: …"
>
> and in the same list's "Unclear, left enabled" tail: "com.tcl.eva…, com.mediatek.backgrounddetection,
> **com.tcl.micmanager**, com.tcl.externaldevice.update (peripheral updater), smartconnect.tv"

Cross-model reading (analysis, labelled):
- On every set where it appears, `com.tcl.micmanager` is glossed as the **remote** microphone
  manager and is grouped with the voice-assistant stack (`com.tcl.assistant`, Google voice
  search/Katniss): disabling it kills the **remote's mic button**, per the FAQs. No list
  describes it as a far-field/built-in-mic gatekeeper for third-party apps.
- The single `odm.tcl.micmanager.enable` data point ties the property to **far-field mic
  presence** on a MediaTek-based G05: `=false` ⇔ "no far-field mic on this set", with the
  voice remote as the only mic. Nothing in these lists says the property gates app capture
  where a far-field mic exists.
- Therefore, for Campaign 2's set (RTD2875P, no `com.tcl.micmanager` package, property absent):
  the cleanyourtv corpus gives **no evidence that micmanager is the gatekeeper on our set** —
  on the models that have it, it belongs to the remote-mic/assistant stack, and the far-field
  question is expressed by the ODM property only on the MediaTek G05. Our set's gatekeeper
  remains the remote-service audio-policy behaviour already identified; micmanager's absence is
  consistent with a different (Realtek/TCL remote-service) implementation rather than a missing
  far-field manager. This is inference from glosses, not a documented statement in any list.

---

## 6. Gaps (stated plainly)

The browser service returned HTTP 429 for a stretch mid-task; every item below was re-attempted
after it recovered. Remaining unread items:

1. OnlyTCL `ClaudeTvAccessibilityService` source file — the `apps/claude-tv/` tree page
   rendered only its folder README (§3), so the interceptor's internals and any AudioRecord
   call it makes are unmined. All OnlyTCL *documents* were read.
2. micloop `docs/ARCHITECTURE.md` (Chinese) and `docs/COMPATIBILITY.md` — not opened; all five
   source classes' relevant files (`AudioLoop.java`, `MonitorService.java`) were read in full.
3. Kellies-Voice issues other than #71 — only release-note/README references were read.
4. LocalEar `MainActivity.java` — GitHub's blob rendering compresses/reorders this very large
   file; the sections bearing on mic input (TOUCHSCREEN gating, sensitivity row) were read and
   are quoted in §1.2, but a line-complete read of the file was not achieved.

---

## 7. Matrix variants — every distinct capture configuration found

### LE-1 — LocalEar shipped default (`PhonePcmCapture.microphone()`)
- Source: `MediaRecorder.AudioSource.MIC` (1)
- Sample rate: 44100 Hz
- Channel: `AudioFormat.CHANNEL_IN_MONO`
- Encoding: `AudioFormat.ENCODING_PCM_16BIT`
- Buffer: `max(AudioRecord.getMinBufferSize(44100, CHANNEL_IN_MONO, ENCODING_PCM_16BIT), 8192)` bytes
- Construction: legacy `new AudioRecord(source, rate, channel, encoding, buffer)` — no Builder
- Preferred device: none; no device enumeration; presence = try-capture (ignores FEATURE_MICROPHONE)
- Effects: none attached; software AGC+noise gate = `PcmWaveform.Gain` (max 1024×/+60 dB,
  gate shut/open 6/10 dB above learned floor in Auto, floor seed −70 dBFS, tanh soft limiter)
- Read: blocking, `short[1024]`, THREAD_PRIORITY_AUDIO thread; verifies RECORDSTATE_RECORDING
- Lifecycle: foreground/activity only (stopped on pause)

### LE-2 — LocalEar author-documented diagnostic alternates (same class, via `debug.projectmtv.*`)
- Source: 9 = `UNPROCESSED`, or 6 = `VOICE_RECOGNITION` (property `debug.projectmtv.micsource`)
- Sample rate: 16000 Hz (property `debug.projectmtv.micrate`)
- All other parameters identical to LE-1. (Documented in code comments as values the author
  used for diagnostics; not the shipped defaults.)

### ML-1 — MicLoop shipped (`AudioLoop.run()`)
- Source: `MediaRecorder.AudioSource.MIC` (1)
- Sample rate: 48000 Hz
- Channel: `AudioFormat.CHANNEL_IN_MONO`
- Encoding: `AudioFormat.ENCODING_PCM_16BIT`
- Buffer: `max(AudioRecord.getMinBufferSize(48000, CHANNEL_IN_MONO, ENCODING_PCM_16BIT), frames*2)`
  bytes, `frames = max(240, latencyMs*48)`, latencyMs default 20 → frames 960 → 1920 bytes floor
- Construction: legacy `new AudioRecord(...)` — no Builder for capture (Builder used only for
  the AudioTrack playback side)
- Preferred device: **yes** — enumerates `GET_DEVICES_INPUTS`, `setPreferredDevice()` on first
  `TYPE_USB_DEVICE` / `TYPE_USB_HEADSET`; silently keeps default route on failure; never selects
  BUILTIN_MIC explicitly
- Effects: none attached; own software DSP + gain 0.8×–4.0× (default 2.0×, soft limiting)
- Read: blocking, `short[frames]`
- Lifecycle: **foreground service** (`MonitorService`) — `startForeground(…,
  ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)` on API 30+ (plain `startForeground` below),
  called **before** the capture thread starts; `START_STICKY`; capture continues while another
  app is in front; subject to OEM `START_FOREGROUND` appop blocking on some firmware

### KV-1 — Kellie's Voice #71 test configuration (diagnostic, Philips sets)
- Source: `VOICE_RECOGNITION`
- Duration/conditions: 10 s, speaking normally, "Try unverified microphone" OFF, no USB mic
- Result on Philips 55OLED856/12 & 65PUS8507/12: peak=0/RMS=0 (silence) on one; constant
  peak=30702, RMS≈0.64 flat (non-speech) on the other; no "Actual capture route" reported
- Lesson recorded by the project: validate the **routed device / `dumpsys media.audio_policy`**
  (only Remote Submix In / Echo Reference In / line_in present), do not trust
  `GET_DEVICES_INPUTS` (phantom `TYPE_BUILTIN_MIC` id=16, rates [8000, 16000, 48000]; echo
  reference masquerading as type 26 BLE_HEADSET at 16000 only)

### OT-1 — OnlyTCL Claude TV (no AudioRecord configuration published in the docs read)
- Not an AudioRecord variant: voice activation via `ClaudeTvAccessibilityService` **hardware
  voice-button interceptor** — folder README: intercepts physical remote microphone keys
  **`KEYCODE_VOICE_ASSIST` / `KEYCODE_SEARCH`**, triggers the voice overlay in < 200 ms — plus
  Rust intent router (`libclaudetv_rtk.so`); "direct physical remote microphone activation" on
  BeyondTV4 / RTD2851M / Android TV 11, coexisting with Katniss
  (`com.google.android.katniss`). Whether the overlay then captures via AudioRecord, and with
  what parameters, is in the unread service source (GAP §6.1).

### Cross-cutting conclusions for the matrix
- Both working mic apps (LE-1, ML-1) use plain `MIC`, mono PCM16, legacy constructor, and a
  `max(getMinBufferSize, floor)` buffer; they differ in rate (44100 vs 48000), lifecycle
  (foreground-only vs FGS) and device preference (none vs USB-only).
- **No repo found uses `setPreferredDevice` to select a built-in mic, none sets any audio-policy
  parameter or system property to un-gate a mic, and none attaches platform AEC/NS/AGC.**
  The only "open the mic by another route" pattern in the set is OT-1's physical-remote-button
  interception, and KV-1 documents that on some sets no app-side configuration works at all
  because the input simply isn't in the audio policy.
