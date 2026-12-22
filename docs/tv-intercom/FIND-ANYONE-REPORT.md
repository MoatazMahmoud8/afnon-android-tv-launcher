# FIND-ANYONE — Has *anyone* publicly triggered the AudioBridgeX pipe, or captured a fenced TV mic as an ordinary app?

**Commissioned by:** Mo, 23 Dec 2026 (08:10) — «Find anyone on GitHub — any repo?»
**Compiled by:** عبدو's research desk, 23 Dec 2026. **Desk research only — nobody was contacted; no issues, comments or messages were sent.**
**Baseline:** `GITHUB-DEEP-RESEARCH.md` + `CROSS-BRAND-RESEARCH.md` (22 Dec 2026). This report goes beyond them: fresh term sweeps, the named authors' other work and recent (last-90-day) activity, and follow-ups on every known open thread.
**Our target:** TCL G10 — Realtek RTD2875P, Android TV 12, firmware V8-R75PT01 — where the built-in mic gives apps digital zero in every posture, the AudioBridgeX REMOTE_SUBMIX pipe carries only the active protocol device's own audio, and the BLE remote's mic session starts only from the remote's own firmware button.

---

## The plain answer

**No.** As of 23 Dec 2026, **no person or repo publicly known has triggered the AudioBridgeX pipe for capture, or captured a vendor-fenced TV microphone (built-in far-field array, or the TV's own BLE remote) from an ordinary on-TV app** — on our TCL platform or on any other. Every public success in this space is one of three different things:

1. **The firmware on that model simply doesn't fence the mic** (LocalEar's TCL, Sanju's Xiaomi, Home Assistant's Sony) — the app records because the door was never locked there. Nothing was "triggered."
2. **An external computer pairs directly with a BLE voice remote** and receives its ATVV audio, bypassing the TV entirely (the SayAll ecosystem — §2). Real, evidenced, productised — but it is the *remote talking to a PC*, not a TV pipe opened for an app.
3. **Audio flows the other way** — a phone's mic streamed *into* the TV over the remote protocol (androidtvremote2 and its descendants). The opposite direction from what we need.

The one-sentence version for Mo: **nobody in the world has published a way — the path does not exist in public work, and the closest crowds (CleanYourTV's 549-model corpus, the TV-voice-assistant projects, the intercom builders) all independently document the same wall.**

---

## 1. The pipe itself — AudioBridgeX / `tv.remote.service`

| Candidate | Link | What they actually achieved | Evidenced / claimed | Transfers to our TCL G10? |
|---|---|---|---|---|
| Stremio issue #3044 (author `anihal`) | https://github.com/Stremio/stremio-bugs/issues/3044 | The **only public naming of AudioBridgeX anywhere**: a log analysis showing a D-pad press waking a slept BLE remote makes `AtvRemote.AudioBridgeX` register a remote-submix policy (a side effect that crashed their player). **Re-checked 23 Dec: the issue has zero comments and no follow-up** since 18 Dec 2026. | Evidenced (logcat in the issue) — as a *bug report*, not a capture method | It is the same registration our own campaign measured and learned to reproduce. It names no way to make the pipe carry room audio, and nobody has added one. |
| Fresh sweep, 23 Dec: `AudioBridgeX`, `AtvRemote`, `PuremicGlobal`, `Tcl_AudioPolicyManager`, `VoiceOverBle`, `setActiveAudioDevice` | — | **No new code, issue, gist or fork surfaced for any of these strings** beyond the baseline corpus. (The `AtvRemote` sweep returns only Apple-TV remote apps — a different "ATV".) | Negative result, verified across 4 search passes | Confirms the baseline's count: the string `AudioBridgeX` has exactly **one** public hit in the world, and it is a bug report. |
| Google Voice-over-BLE spec v1.0 (leaked/public PDF) | https://wangefan.github.io/linux_kernel_driver/resources/Google_Voice_over_BLE_spec_v1.0.pdf | Documents the ATVV GATT service a TV uses to receive a remote's voice (capabilities, MIC_OPEN, audio frames). It is the *remote-firmware-facing* spec: the TV is the host; sessions are remote-initiated. | Evidenced (spec document) | Explains *why* the remote side is firmware-gated. Offers no host-side trigger an app could use. |

## 2. NEW since the baseline — the direct-to-remote ATVV ecosystem (people who *did* trigger a remote's mic — from a computer, not through a TV)

This whole scene exploded in 2026 around using cheap Xiaomi voice remotes as dictation mics for AI coding tools. Every one of them **pairs a computer directly with the remote over BLE** and speaks ATVV (GET_CAPS → MIC_OPEN → ADPCM frames). The TV is not involved at all.

| Who / repo | Link | Achieved | Evidenced / claimed | Transfers? |
|---|---|---|---|---|
| **HD838A — SayAll (`remote-mic-app`)** | https://github.com/hd838a/remote-mic-app · coverage: https://stringers.io/en/github/gh_HD838A__remote-mic-app.html | Mac app (~3.3k stars, last push 21 Dec 2026, release v2.0.22 on 13 Dec 2026) that pairs with a Xiaomi Bluetooth Remote 2 / 2 Pro, receives its mic audio while the voice key is held, and exposes it as a Mac virtual microphone. Full public technical doc (`TECHNICAL.en.md`: `ATVVProtocol.swift`, `XiaomiBluetoothBridge.swift`). | **Evidenced, productised** — signed/notarised product, ~32k Windows-installer downloads reported for the sibling build, tutorials across Bilibili/Sspai/X | **No** — it triggers the *remote's* mic from an external BLE host. Our product is an app *on the TV*; the TV is the ATVV host, and our app cannot become the remote's BLE peer. It does prove the remote-side protocol is exactly as fenced as our RE found: audio only while the remote's own key is physically held. |
| fanxeon/mi-ao (14 Jul 2026 — the first) | https://github.com/fanxeon/mi-ao | Same ATVV capture to macOS + local Whisper; ~81 stars. | Evidenced (working open-source app) | No — same external-host pattern. |
| nijez/open-voice-bridge (17 Jul 2026) | named in https://stringers.io/en/github/gh_HD838A__remote-mic-app.html | Same idea, earlier; ~61 stars. | Evidenced | No — same pattern. |
| wyuzhi/MiVibe-Remote (Windows) | https://deepwiki.com/wyuzhi/MiVibe-Remote/3-windows-application-(mivibe-remote) | Windows bridge: `atvv_record.py` decodes ATVV GATT audio from Xiaomi RC001/RC003 remotes, routes via VB-CABLE. | Evidenced (documented code) | No — same pattern. |
| patdelphi/t1-remote | https://deepwiki.com/patdelphi/t1-remote/4-voice-and-audio-pipeline | Windows capture from a third-party "T1" air-mouse remote: full ATVV v0.4 implementation incl. `MIC_OPEN` sequencing, keepalive, virtual-mic injection. | Evidenced (extensive generated docs from real code, Nov 2026) | No — same pattern, different remote. |
| zfdang — Remote Buddy (commercial) | https://remote.zfdang.com/device_en.html | Commercial macOS/Windows support for the T1 remote's ATVV voice; documents the real-world limits: press-to-toggle, ~60 s voice cap on some batches with `MIC_EXTEND` ignored, keepalive every 10 s. | Evidenced (shipping product + per-batch test notes) | No — and its notes corroborate our Track B finding from the other side: **session length is the remote firmware's decision**, even for a legitimate ATVV host. |
| Cadenza (dragonkingio) | https://dragonkingio.github.io/cadenza-site/developers/hardware-integration/ | Mac dictation app with built-in ATVV support for the Xiaomi remote: "while the voice key is held, the remote streams 16 kHz IMA ADPCM." | Evidenced (shipped feature, measured on Remote 2) | No — same pattern. |
| tokenzz-vip/RcHarness; tiiime/MyRemote; Nyx0uf/Shinobu | via https://www.repo.uno/l/swift/remote-control/1/ | More of the same family (RcHarness also lists the Chromecast remote). | Evidenced as a family | No — same pattern. |

**Net:** yes, "someone triggered the mic" is true *only* in this sense — a remote streaming to a computer that paired with it directly, while a human holds its voice key. Nobody has made a TV's remote (or a TV) stream to an app on the TV.

## 3. The named authors — other repos, filed issues, last-90-day activity

| Person | Checked | Anything newer on triggering/capturing? |
|---|---|---|
| **impascab** (LocalEar) | Profile + repos + CleanYourTV discussions. LocalEar created 2 Dec 2026 (fork of ProjectM TV); he also maintains a CleanYourTV *launcher* fork and offered LocalEar's mic-gain/check back upstream (ProjectM TV issue #95). | **No.** LocalEar still works the same way — plain `AudioRecord` on a TCL 65M8L Pro (Android 14) whose firmware exposes the panel mic. No trigger, no bridge work, no second TV model added ("Tested only on a TCL 65M8L Pro… Tell us if it works"). |
| **Isllanrx** (OnlyTCL) | Repo updated **21 Dec 2026**; other repos (status_cli, Bullet) are unrelated. | **No.** Still RTD2851M / Android TV 11; the voice path is unchanged — key interception + ASSISTANT role, capture inside his own foreground voice UI. Nothing for RTD2875P, nothing that opens the pipe for an app. |
| **Gathin23 / CleanYourTV maintainers** | Repo activity through 21 Dec 2026 (64.7k stars, 549 models); README now carries a dedicated section "The microphone, and what can be said about it"; the G10 list (our exact platform) is unchanged in substance. | **No.** The corpus's position remains the two-package rule (katniss + tv.remote.service) and "the audio never leaves the remote" when the bridge is absent. No model list, issue or PR describes an app capturing through the bridge. |
| **branches78 / Richard Branches** (Mitmi) | App updated on Play **17–19 Dec 2026**; site mitmi.net; issue tracker link (github.com/branches78/Mitmi) now printed in the store listing; both Issue Tracker reports re-read. | **No.** Mitmi still requires a USB webcam or BT headset; report 565796467 (USB UAC mics not exposed on Chromecast/Google TV) and 565863459 (BT SCO playback discarded by the Google TV Streamer's MediaTek HAL) are both *defect reports against the platform*, unresolved, with no app-side workaround found by their author — the most motivated intercom developer in public is routing around the TV's mics, exactly as we are. |
| **Sanju Sivalingam** (Wall-E) | sanju.sh/tv-voice re-read in full; blog's last post 19 Oct 2026; no newer TV-voice writing or repo found. | **No follow-up.** His published result stands: on his Xiaomi the HAL passes the remote to apps as a wired-headset mic, so a plain `AudioRecord` *while Google holds the session* captured his voice (he heard himself in a 5 s WAV) — then an accessibility race dismisses Google's overlay. That is an unfenced-HAL model + a physical button press + Google's own session: three ingredients our TCL does not offer. |
| **chadakenn** (Kellie's Voice) | Repo now at v0.17.x (past the baseline's 0.16.14); issue #71 follow-up checked. | **No unlock.** #71 remains open/in-progress; the shipped stance is unchanged and now printed in release notes verbatim: **"Vendor-restricted Google TV remote microphones cannot be unlocked by a normal Android app."** Their workaround is detection + user messaging, not capture. |
| **Home Assistant reporter** (Sony #8161) | Issue re-read: active again in Dec 2026 (app 2026.12.2); proposed fix is to stop gating on `FEATURE_MICROPHONE` (use `getDevices(GET_DEVICES_INPUTS)` / treat wake-word-launched sessions as mic-capable). | **No new mechanism.** The Sony BRAVIA XR-65A80K's built-in mic was *already* app-accessible (that's why the wake word worked); the bug is the app's own feature check. A firmware that gives — not a fence defeated. |

## 4. Remaining baseline candidates — status unchanged

| Candidate | Link | Verdict today |
|---|---|---|
| vipwil/micloop | https://github.com/vipwil/micloop | Plain `MIC` capture + mic-type FGS; verified only with a **USB** mic on a projector. No TV built-in-mic success reported since. |
| antomanc/remote-dictation | (baseline §5.5) | Fire TV + LineageOS: the ROM's driver streams the remote's Opus **only while KEYCODE_SEARCH is physically held**. Confirms the firmware-side gate from a second platform. |
| tronikos/androidtvremote2 + descendants (e.g. the new Dart `androidtv_direct`, pub.dev) | https://pypi.org/project/androidtvremote2/ · https://pub.dev/packages/androidtv_direct | Voice still flows **phone → TV** only. New implementations change nothing about direction. |
| RatherAsif04/A4-TV-Bridge (new, Dec 2026) | https://github.com/RatherAsif04/A4-TV-Bridge | "Dual voice assistant mics" = the *phone's* mic streamed to the TV. Opposite direction. |
| VesperTV, nahom-eri-tv, assorted Dec-2026 TV voice features | https://github.com/NoXqc/VesperTV | All use the phone as the mic or the system's own voice service. None captures a TV mic. |
| yidan-jiang/tv-voice-key (Nov 2026) | https://github.com/yidan-jiang/tv-voice-key | Uses only the remote's key *press* (via logcat) to trigger a PC app — and states why: "The remote's mic sends its audio to the TV, and that audio never reaches the PC, so sit within earshot of the PC['s microphone]." Independent confirmation of the fence. |
| tomkainz/sunus `SubmixRecorder` | https://github.com/tomkainz/sunus | Reads `REMOTE_SUBMIX` — the **playback** submix — from a shell-privileged helper on a *phone*. Different submix, different privilege tier, not a TV mic. |

## 5. Search coverage (what makes the "no" meaningful)

Swept 23 Dec 2026, GitHub-wide (repos, issues, releases, discussions) plus linked write-ups (blogs, DeepWiki, Issue Tracker, app-store mirrors), all terms from the brief and their variants:

`AudioBridgeX` · `AtvRemote` · `REMOTE_SUBMIX` capture · `remote_submix AudioRecord` · `VoiceOverBle` · `setActiveAudioDevice` · katniss AudioRecord silence · `com.tcl.micmanager` · `odm.tcl.micmanager.enable` · `PuremicGlobal` · `Tcl_AudioPolicyManager` · built-in/far-field mic + AudioRecord + TV · `RTD2875P` · `R75PT01` · TCL G10 mic · "remote mic" app capture Android TV · ATVV MIC_OPEN.

Plus per-person sweeps for impascab, Isllanrx, Gathin23/CleanYourTV, branches78/Mitmi, Sanju Sivalingam, chadakenn — including activity in the **last 90 days** (the window containing Stremio #3044, LocalEar's creation, SayAll's rise, Kellie's v0.17, Mitmi's December updates and OnlyTCL's 21 Dec push). Nothing in that window changes the picture; the field's December movement is all in the direct-to-remote dictation scene (§2).

**Known limits of this negative:** GitHub code search is not perfectly enumerable from outside; private repos (e.g. Mitmi's) can't be read; vendor-internal work (Google/TCL/Realtek) is by definition unpublished. The claim is therefore precise: **no *publicly known* person or repo** — which is what Mo asked.

## 6. Bottom line

- **Triggered the AudioBridgeX pipe for capture as an app?** Nobody. The pipe has exactly one public mention (a bug report), and our own campaign remains the deepest public work on it.
- **Captured a fenced TV mic (built-in or the TV's remote) as an ordinary app?** Nobody. Every capture success is on hardware whose firmware never fenced the mic (different TCL model, Xiaomi, Sony), or is an external host talking ATVV to a remote directly.
- **Transfer to our TCL G10 (RTD2875P / Android 12 / V8-R75PT01)?** Nothing found transfers. The platform-specific corpus for our exact firmware (CleanYourTV G10) documents the fence itself.
- The room-mic endpoint built on 23 Dec (Track A) remains, as far as public knowledge goes, **the only working architecture for this TV** — the same conclusion the one shipped TV-intercom product (Mitmi) reached independently.
