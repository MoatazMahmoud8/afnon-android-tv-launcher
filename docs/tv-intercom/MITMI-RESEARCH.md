# Mitmi / TV-Family / KnockTV — Desk Research (addendum-ready)

**Compiled:** 22 Dec 2026, ~23:31–23:45 AEST · **Scope:** read-only web + GitHub API only. No TV contact, no installs, no external messages.
**Companion to:** `GITHUB-DEEP-RESEARCH.md` (do not merge without review — this file is the addendum source).
**Question asked:** how does the one shipped TV-intercom product (Mitmi) capture TV-side audio — is there a built-in-mic method we have not tried?

---

## ⚠️ HEADLINE FLAGS (read first)

1. **NO new built-in-mic capture method was found — in any of the three repos.** Mitmi, the shipped product, **does not use a TV panel built-in mic at all**. Every documented Mitmi capture path is an *external* mic fed through the completely standard WebRTC stack:
   - **USB webcam mic** (UAC) — works on BuzzTV G Series, fails to even enumerate on Chromecast with Google TV HD; or
   - **Bluetooth SCO headset mic** — works on Google TV Streamer (uplink verified end-to-end).
   The `BUILTIN_MIC` device appears in Mitmi's own reporting only as a *suspect virtual/remote-mic HAL endpoint producing a constant near-clipped signal* — i.e. Mitmi hit the same wall we did, on different hardware, and its product works because its target hardware has **no panel mic to begin with** (dongles/boxes + a plug-in webcam). **There is no secret AudioSource, role, or bridge trick in the public Mitmi record.**
2. **One config delta vs our tried set (flagged per instructions, with a caveat): `VOICE_COMMUNICATION` (AudioSource 7) as the capture source.** Our tried set lists `VOICE_RECOGNITION`/`MIC`, `REMOTE_SUBMIX`/`ECHO_REFERENCE`, FGS-mic capture, accessibility/role routes. Mitmi's capture is WebRTC `JavaAudioDeviceModule`, whose AudioRecord source is **`VOICE_COMMUNICATION`** (confirmed in Issue Tracker 565863459's AudioFlinger dump: `Audio source: 7 (AUDIO_SOURCE_VOICE_COMMUNICATION)`). Caveat: this is the *default* source for any WebRTC voice call, not a built-in-mic technique — on Mitmi's devices it captured a USB/BT mic, never a panel mic. If our own prototype has never run a plain `VOICE_COMMUNICATION` capture against the TCL panel mic, it is a cheap line to add to the sweep matrix, but nothing in Mitmi's record predicts it opens a vendor far-field gate.
3. **Premise correction: `github.com/branches78/Mitmi` is NOT publicly mineable.** Unauthenticated web and API both return **404** (details §1.1). The repo is cited as Mitmi's issue tracker in its Play listing, so it presumably exists as a **private** repo (or issues-only private project). There is no public source and no public GitHub issue thread to extract `setAudioSource` / `setUseHardwareAec` calls from. This matches the earlier finding in `GITHUB-DEEP-RESEARCH.md` §5.1/§5.5/§6 ("no public repo found"). Everything below about Mitmi's internals comes from the developer's own two Google Issue Tracker reports, which are unusually detailed.

---

## 1. Mitmi — `branches78/Mitmi`, package `com.mitmi.tv`, dev "Richard Branches" (`branches78`)

### 1.1 Repo accessibility — verified 22 Dec 2026

| Check | Result |
|---|---|
| `GET api.github.com/repos/branches78/Mitmi` | **404 Not Found** |
| `GET api.github.com/repos/branches78/Mitmi/issues?state=all` | **404** |
| `https://github.com/branches78/Mitmi` (web) | **404** |
| GitHub Search API scoped to the repo | **422** — "The listed users and repositories cannot be searched either because the resources do not exist or you do not have permission to view them" |
| `branches78` account itself | Public, exists; **8 public repos, none named Mitmi** (Bit-Perfect-Audio-Detector, Bit-Perfect-Audio-Detector-Server, Bit-Perfect-Music-Player, decent-player-usb-driver, LiveTV, Network-Speed, PlayRetro, PlayRetroCores — all audio-player/retro/LiveTV projects, pushed Nov–Dec 2026) |
| Where the URL is cited | Play Store listing (mirrored at AppBrain, `com.mitmi.tv`): *"Found a bug or have a feature request? write to mitmi-app@outlook.com or open an issue at https://github.com/branches78/Mitmi"* |

**Conclusion:** source code and GitHub issues are not public. No `JavaAudioDeviceModule.Builder` calls (`setAudioSource`, `setUseHardwareAec`, `setUseHardwareNs`, sample-rate setters) can be quoted for Mitmi — anyone claiming otherwise is guessing. What *is* public is enumerated in §1.2–§1.5.

### 1.2 What Mitmi is (public record)

- Play Store app "Mitmi – Family Video Calls", developer Richard Branches, released 29 Oct 2026 (AppBrain), 100+ installs by 9 Nov 2026; site `mitmi.net`. Free, no ads/analytics (per site + listing).
- Android TV / Google TV, **Android 10+** (mitmi.net FAQ — the *only* platform claim; **no TV-model list and no built-in-mic claim anywhere on the site or listing**).
- 1:1 + group calls up to 5 (mesh), WebRTC with SRTP/DTLS, hardware H.264/H.265 (AV1 claimed on site), adaptive bitrate/resolution, PiP, incoming-call banner, optional user-supplied TURN (ExpressTURN / Metered / Turnix / custom; none by default), local-only contacts/groups, "Camera Preview" screen *"to check if the camera and microphone are detected correctly"* — i.e. the product expects an attachable camera/mic to detect.
- Versions referenced in the Issue Tracker reports: **0.1.5** (Sep 2026, testing phase) and **0.1.32** (build under test in 565863459).

### 1.3 How Mitmi captures TV-side audio — the evidence

**Stack:** WebRTC via `io.github.webrtc-sdk:android:144.7559.15`, `JavaAudioDeviceModule` → `AudioRecord` / `AudioTrack` (565863459, "App under test" + layer table). No custom ADM, no direct `AudioRecord` code, no native capture is mentioned in either report.

**Capture devices actually used (all external):**

| Device / path | Hardware | Result (developer's own reports) |
|---|---|---|
| USB webcam mic — Logitech C615 (UAC) | BuzzTV G Series, Android 14 | **Works** — "appears as a USB input and records real audio with the same app" (565796467, comparison section) |
| USB webcam mics — Logitech C925e (046d:085b), generic "HD Web Camera" (05a3:9331), via USB-C hub | Chromecast with Google TV HD (`sabrina`, Amlogic, Android 14) | **Fail at enumeration** — UVC video works via Camera2 (EXTERNAL cameras, 720p15 streaming OK), but no `TYPE_USB_DEVICE`/`TYPE_USB_HEADSET` input is ever created; `setPreferredDevice()` "cannot help because the device simply does not exist" (565796467) |
| BT headset mic — JBL Tour One (HFP/SCO) | Google TV Streamer (`kirkwood`/`mt8696`, MediaTek, Android 14) | **Capture works end-to-end** — HAL `AudioALSACaptureHandlerBTSCO`, AudioFlinger input `AUDIO_DEVICE_IN_BLUETOOTH_SCO_HEADSET`, 505,280 frames read, WebRTC REC level 1,949–7,437, heard normally at far end (565863459) |
| TV panel / built-in mic | — | **Never used, never claimed.** No Mitmi report, page or listing describes capturing from a television's own far-field/panel microphone on any model |

**The `BUILTIN_MIC` observation (565796467, "Secondary observation (not verified)"):** on the Chromecast, `getDevices(GET_DEVICES_INPUTS)` returns exactly `7 | BUILTIN_MIC | top`, `13 | REMOTE_SUBMIX`, `8 | TV_TUNER`, `10 | ECHO_REFERENCE`; the device reports `android.hardware.microphone = false`. Recording from `BUILTIN_MIC` ("top") returned *"a constant, very loud, almost clipped signal (RMS about 13,000, peak 32,767, over 99% non-zero samples) in a quiet room. This may be a virtual/remote-mic HAL rather than real capture. `TV_TUNER` returns only zeros. `REMOTE_SUBMIX` and `ECHO_REFERENCE` return read error -4."*
→ Same family of fingerprints as our RTD2875P (digital silence instead of a clipped constant; read-error on submix/echo-reference in both). Mitmi's developer reached the same conclusion we did: the labelled built-in endpoint is a remote-mic HAL facade whose content depends on the remote bridge, not a panel mic.

**Diagnostics built into Mitmi (worth copying):** its Debug export attaches, per device, USB vendor/product IDs, audio/camera capabilities, and a **0.5 s recording probe per input device** plus a filtered app log (565796467, Attachments). Per-input probe fingerprinting is exactly how the clipped-constant `BUILTIN_MIC` was caught.

### 1.4 Mitmi WebRTC audio configuration — reference table (only what is publicly evidenced)

| Parameter | Value | Source |
|---|---|---|
| WebRTC SDK | `io.github.webrtc-sdk:android:144.7559.15` | 565863459 |
| Audio module | `JavaAudioDeviceModule` (stock) | 565863459 |
| Capture source | **`VOICE_COMMUNICATION` (7)** — AudioFlinger in-call dump: `Audio source: 7 (AUDIO_SOURCE_VOICE_COMMUNICATION)` | 565863459, Evidence §2 |
| Playout usage (headset route) | `USAGE_VOICE_COMMUNICATION`, **only when SCO is truly active** (checked via `communicationDevice`); otherwise `USAGE_MEDIA` | 565863459, "What was ruled out" |
| Communication-device routing | `audioManager.setCommunicationDevice(<TYPE_BLUETOOTH_SCO from getAvailableCommunicationDevices()>)`; app **waits for `OnCommunicationDeviceChangedListener` before opening capture** | 565863459 |
| Requested sample rate | **48 kHz** (WebRTC playout stats `[PLAY: 10000msec, 48kHz]`) | 565863459 |
| Delivered capture rate (Streamer, BT SCO) | **~32–33 kHz for a 48 kHz request — 26–32 % capture-rate deviation** reported by WebRTC; audio still intelligible | 565863459, Evidence §4 |
| Audio mode during call | `MODE_NORMAL` requested/actual, with `SCO_MODE_VIRTUAL_CALL` (recorded as an observation, not claimed as cause) | 565863459 |
| `setAudioSource` / `setUseHardwareAec` / `setUseHardwareNs` / ADM sample-rate setters | **NOT PUBLIC** — no source available (§1.1). Do not fill these in by inference. The `VOICE_COMMUNICATION` source above is the stock `JavaAudioDeviceModule` default, which is consistent with — but does not prove — an uncustomised builder. | — |
| Video | Hardware H.264/H.265 confirmed on real devices; AV1 claimed on site; adaptive bitrate/resolution from camera's real maximum | Play listing / mitmi.net |
| Signalling/relay | P2P WebRTC (SRTP/DTLS); TURN optional and user-configured only, none by default | mitmi.net FAQ |

**Playback-side lesson that maps onto our v0.8/v0.9 A2DP-sink work:** Mitmi's second report is a *downlink* failure with the same shape as our sink experiments — every app/API layer reported success while the vendor HAL silently discarded the stream (`AudioALSAPlaybackHandlerDummy`, `output_devices = 0x2`, 15,709 dummy-write lines in one call, on MediaTek `android.hardware.audio.service.mediatek`). Mitmi's mitigations are routing hygiene, not HAL fixes: select the communication device from `getAvailableCommunicationDevices()`, wait for the changed-listener before opening capture, and gate `USAGE_VOICE_COMMUNICATION` on the *actual* active communication device, falling back to `USAGE_MEDIA`. The developer's conclusion, verbatim in substance: *"All app-side API calls succeed and report no error, so an app cannot detect or work around this"* — the fix was requested from Google/the vendor, not worked around in-app.

### 1.5 Silence cases in Mitmi's record — what was concluded/done

- **No thread exists where a TV's built-in mic delivered silence to Mitmi** — because Mitmi never targets a panel mic. The two silence-class failures it *did* ship against are: (a) USB mic never enumerating (Chromecast HD) — concluded to be a platform/HAL omission (`snd-usb-audio`/USB audio HAL in the audio policy config), filed to Google with the question of whether it is intentional; no app-side workaround exists or was attempted beyond ruling out `setPreferredDevice()`; (b) BT SCO downlink discarded by a Dummy HAL handler (Google TV Streamer) — concluded vendor-HAL, filed to Google, no workaround. In both cases the developer's remedy was **detection + filing upstream**, exactly the posture of Kellie's Voice in our earlier research.
- No TCL model appears anywhere in Mitmi's public record. Its working-hardware evidence is: BuzzTV G Series (USB webcam mic ✓), Google TV Streamer (BT SCO mic ✓ / SCO playback ✗), Chromecast HD (USB mic ✗).

---

## 2. TV-Family — `github.com/ericsotoca/TV-Family`

**Verdict: no TV-side capture code exists, no device has ever been tested, and it has not hit the mic wall — it has not reached the wall. It is a 1-day-old, docs-only feasibility project.**

- Repo facts (GitHub API, 22 Dec 2026): created **2026-12-21T12:59Z**, last push 2026-12-21T13:22Z, 51 KB, 0 stars, no licence chosen. `main` tree = **12 files, all Markdown** (`README.md`, `SECURITY.md`, `CONTRIBUTING.md`, `CODE_OF_CONDUCT.md`, `docs/{VISION,ROADMAP,ARCHITECTURE,TECHNICAL_SPEC,THREAT_MODEL,PRIVACY,COMPATIBILITY}.md`). No Android project, no `AudioRecord`, no WebRTC native code anywhere.
- Its stated capture plan is the same external-hardware assumption as Mitmi's: README — *"USB UVC cameras and microphones only where the target hardware and operating system support them"*; `docs/ARCHITECTURE.md` open question #1 — *"Which Android TV versions and devices expose USB UVC cameras and microphones reliably?"* `docs/COMPATIBILITY.md` contains only a blank test-report template (device/camera/microphone fields all empty). **No model is claimed supported; no built-in-mic support is claimed or even proposed.**
- **Issues (all 8, all open, all filed 2026-12-21 by the owner, 0 comments on every one):** #1 `[Feasibility] Validate Android TV / Google TV camera and microphone support` — asks exactly our questions (which models expose USB camera/mic to third-party apps, foreground-only?, background/sleep behaviour, vendor restrictions) with acceptance criteria "at least two candidate devices tested" — **unanswered, no test results**; #3 `[WebRTC] Establish a minimal browser-to-TV proof of concept` — open; #2 incoming-call screen prototype; #4 pairing/authorisation spec; #5 signalling/TURN comparison; #6 QA acceptance tests; #7 licence. Nothing in any issue reports a capture attempt, a silence result, or a workaround.
- **The only code: PR #8 (open, unmerged)** — branch `prototype/browser-webrtc-mvp`, `prototype/browser-webrtc/`: a **browser-to-browser** PoC (Node `ws` signalling server on 127.0.0.1:4173 + static page, French UI). TV-side "capture" is plain browser `getUserMedia` in `public/app.js`:
  - `const rtcConfig = { iceServers: [] };` — LAN/host candidates only, no STUN/TURN.
  - `acquireMedia()`: `navigator.mediaDevices.getUserMedia({ audio: true, video: { width: { ideal: 1280 }, height: { ideal: 720 } } })` — **no audio constraints at all** (no echoCancellation/noiseSuppression/deviceId selection), called only after the TV-role user clicks Accept (`startAcceptedCall(false)` → `send("accepted")`).
  - The PR body states its own limits verbatim: *"Does not prove Android TV browser, remote-control, camera or USB microphone compatibility"* and the prototype README adds that an HTTP-IP page on a TV generally can't even get `getUserMedia` (needs HTTPS/localhost secure context). `TEST-PLAN.md` lists every real-device test (Android TV + D-pad, USB UVC webcam/mic per device, runtime permissions, standby) as **still to do, all unchecked**.
- Useful-by-accident: its `docs/TECHNICAL_SPEC.md` §11 independently restates the Android 11+ rule our project already works under — starting a foreground service from background grants no camera/mic access; capture must hang off a user-visible foreground accept flow.

---

## 3. KnockTV — `github.com/abuzeid66/KnockTV` (skim, one paragraph)

KnockTV (repo = README + screenshots + APK releases v1.0.0–v1.2.0 only; **no source code published, 0 issues**) is an Android TV IP-camera viewer whose "two-way talk" never touches the TV's built-in mic: the TV sends the **TV remote's microphone** out to the camera over the **ONVIF Profile T / RTSP backchannel (`PCMA`/`PCMU`)** — or TP-Link Tapo's native port-8800 full-duplex path — to the *camera's* speaker (Reolink/Hikvision/Dahua/Amcrest/Axis etc., or via go2rtc), while the camera's own mic returns as the normal RTSP stream to the TV speakers; its README install steps even grant `RECORD_AUDIO` via `adb shell pm grant`, i.e. it is another remote-mic data point, not a panel-mic capture method, and with no source available there is nothing to mine beyond the protocol choice (RTSP backchannel with G.711) if a camera-as-intercom-endpoint design is ever wanted.

---

## 4. Bottom line for our TCL RTD2875P problem

1. The one shipped TV video-call product solves "TV-side audio" by **not using the TV's mic**: USB webcam mic where the platform enumerates it, BT SCO headset mic where it doesn't. Its developer's two public bug reports are both *vendor-HAL* failures with **no app-side workaround** — the same conclusion class as our AudioBridgeX gate.
2. Nothing in Mitmi, TV-Family or KnockTV contains a built-in-mic capture method outside our tried set. The single untried-by-name item is the stock WebRTC **`VOICE_COMMUNICATION`** source (Flag 2) — worth one sweep line for completeness, with no supporting evidence that it opens a panel far-field path.
3. Transferable, already-evidenced practices: Mitmi's **per-input 0.5 s recording probe** in its debug export (fingerprint every input: real signal vs zeros vs clipped constant vs read-error), and its **communication-device hygiene** (resolve from `getAvailableCommunicationDevices()`, wait for `OnCommunicationDeviceChangedListener` before opening capture, `USAGE_VOICE_COMMUNICATION` only when that device is truly active else `USAGE_MEDIA`) — directly applicable to our A2DP-sink listen-window design.
4. Gaps that cannot be closed from public sources: Mitmi's exact `JavaAudioDeviceModule` builder settings (AEC/NS/sample-rate) — repo private (404). If those are ever needed, the only routes are the developer's public contact on his site/listing or inspecting the shipped APK — both outside this task's read-only web/API scope, and neither is recommended without Mo's word.

**Sources:** GitHub API (`api.github.com/repos/branches78/*`, `/repos/ericsotoca/TV-Family` incl. issues + PR #8 files, `/repos/abuzeid66/KnockTV` incl. README) · https://issuetracker.google.com/issues/565796467 · https://issuetracker.google.com/issues/565863459 · https://mitmi.net/en/ · AppBrain listing mirror for `com.mitmi.tv` (Play description text).
