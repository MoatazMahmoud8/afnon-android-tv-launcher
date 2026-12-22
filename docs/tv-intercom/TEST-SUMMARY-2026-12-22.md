# TV Intercom — Full Test Summary
**Date:** 22 December 2026 · **Device:** TCL "Smart TV (G10)", Google TV, Android TV OS 12, platform R75PT01 / Realtek RTD2875P, firmware V545 · **Project:** two-way intercom between Mo's phone and Hall TV (inside the Afnon launcher project)

---

## 1. The goal

A live two-way call between Mo's phone and the family TV: Mo calls from his phone, the kids hear him on the TV speakers, and he hears them back through a microphone at the TV — no extra hardware, using the TV's built-in far-field microphone. Safety gates set by Mo from the start: pairing key + phone whitelist only, no open ports, encrypted transport in the final product, mic closed by default and only open inside an authenticated call with a visible on-screen indicator.

## 2. What the issue is

**The TV's built-in microphone is gated below the app layer, and the gate is a privacy design, not a fault.**

- The mic exists for one job: talking to the TV's voice Assistant. It sits in a family living room, so the platform only lets it capture inside a voice session that a human in the room starts with the physical remote.
- Measured proof that the gate is not in Android's framework: during failing captures, `AudioRecordingConfiguration.isClientSilenced()` returned **false** in every poll while the audio stream delivered pure digital zeros (peak = 1). The muting happens in the vendor HAL/DSP layer, which no app, ADB shell, or developer-mode setting on this production build can reach (no root, locked bootloader, TCL-signed firmware only).
- **The trigger was identified and proven in bytecode + timing (v0.11 forensics):** in every historical capture success, the signature-privileged system service `com.google.android.tv.remote.service` → **AudioBridgeX** registered an "ad hoc audio policy", connected a **REMOTE_SUBMIX** device, and started an AudioTrack playing into it — and the first real mic sample landed **0.08–1.2 s later**. In every closed window, AudioBridgeX engagement was exactly zero.
- The precondition for that registration: the remote service's *active-audio-device* field must be non-null. Bytecode shows it is set only by a real Android TV Remote protocol / BLE-HID remote device — i.e. **a human physically using the remote**. No audio parameter an app can set (mode, source, routing, volume, mute) substitutes for it.

## 3. The tests we ran (all on 22 Dec 2026 unless noted)

### Phase 0 — microphone feasibility (standalone test app, Afnon untouched)
- 12+ controlled recording attempts (5 s, VOICE_RECOGNITION / MIC sources, foreground/background, quiet/loud). Built-in mic captured real speech in attempts 9 and 12; failed in 10 and 11 under near-identical conditions — state-dependent from the start.
- **Remote mic verdict (decisive, 7 attempts + HAL evidence):** the RC833A remote mic feeds only the system voice-search recogniser (text out), never the AudioRecord path. Not usable for a call.
- Input enumeration inside a live call session: exactly **3 app-visible inputs** — Built-In Mic, Remote Submix (virtual), Echo Reference (reference feed). No Bluetooth input exists on this TV (A2DP only), no USB device attached.
- TV audio facts: mic mute = false from every framework angle; `ro.feature.audio_farvoice=true`; no AEC/NS effects exist on this TV (`AcousticEchoCanceler.isAvailable()` = false).

### The headset test (15:50) — the day's turning point
Mo's daughter wore the Sony WH-CH520 headset and spoke; **Mo heard her**. Log truth: the headset mic captured nothing (no BT input stream exists). The headset was connected as **output** — the HAL muted the TV speaker device, and the built-in mic gate opened within ~1 s (3/3 calls, peaks to 23,328). **Conclusion: the gate follows the speaker path being genuinely inactive, and the successful ingredient was an A2DP output state — manufactured accidentally.**

### Software-manufacture experiments (v0.4-exp suite)
- **E3 level sweep:** real voice playing on the speakers at volumes 5/10/15/20/30/40 → peak = 1 at **every** level. No loudness threshold; any speaker emission closes the gate.
- **E2 AEC path:** comm mode + VOICE_COMMUNICATION → peak = 1 (and no AEC exists to use).
- **E4a/E4b:** comm mode during playback → 0. A dummy *silent* AudioTrack held open on the speakers → 0. An open-but-silent stream does not manufacture the condition.

### The switching design (Mo's design) — v0.4 → v0.7
Half-duplex voice-activity switching: speakers fully stopped/released while listening, mic open; reverse while Mo talks.
- **v0.4:** 6 calls, 37 speak / 35 listen switches. **Call 2 was a genuine two-way conversation** (~30 s of real capture, peaks to 29,570; gate-open latencies 4–68 ms). The other 5 calls: gate never opened. Design proven in principle, not reliable.
- **Hardware-safety check (Mo's question):** SAFE WITH CONTROLS — zero HAL errors, zero audioserver crashes (same boot pid throughout), zero thermal events across rapid switching; adopted controls: ≥1.5 s dwell, fade ramps, hangover 900 ms, switch-rate cap.
- **v0.5 (warm/persistent recorder):** FAILED — 0 opens in 4+ calls. The warm-up theory died by measurement.
- **v0.6 (fresh AudioRecord at every listen entry):** FAILED — 0 opens in 4 calls, 11 stream recreations. The stream-latch theory died.
- **Decisive 30-second silent test:** 32.3 s of continuous listen, fresh stream, total silence → peak = 1 throughout. The sustained-silence theory died. Four controlled theories falsified in one day.
- **v0.7 (phone-side orchestration + manual mic switch):** control layer flawless (~87 s of dense switching, zero command failures); gate opened **0 times** in 58 mic-open samples.

### Alternative sink ideas — evaluated and measured
- **Software-only fake A2DP sink:** impossible — A2DP connection state is owned by the Bluetooth stack and needs a real peer; no app/ADB/device-owner route on a production build. (Re-confirmed in v0.10's dummy block as NOT_EXECUTABLE.)
- **Bluetooth mouse / any BT device:** measured NO — HID devices never appear in the audio policy. The TV's own remote is a BT HID device connected all day, and every test in that state scored peak = 1. The 15:50 condition was specifically **A2DP connected and routed**.
- **Google Nest display as the A2DP sink:** verified supported (A2DP-sink mode), paired and connected on the TV ("Sahar's kitchen Display"). Caveats measured/researched: connection is not persistent across power cycles; anything playing on the display stops when the TV connects and does not auto-resume (accepted by Mo).
- **v0.8 (per-track routing to the real sink in listen windows):** routing worked, but the gate opened **0 times** — only our track moved; the *system-level* speaker path stayed live, so the 15:50 condition was never truly manufactured.
- **v0.9 (system-level route via MODE_IN_COMMUNICATION):** builder self-checks opened the gate 3 times (HAL speaker-mute signature + GATE OPEN at 762–911 ms). **Mo's live test FAILED:** the talk state never re-took the speakers (`setOk=false`), the leak guard judged by the track's target label instead of its actual routed device, and **Mo's voice leaked to the kitchen display** while he heard nothing back. v0.9 rejected. This failure produced Mo's standing rule: **testers test fully first; Mo is not the tester.**

### v0.10 — the full gate (testers-first, simulated phone client)
- **Leak: FIXED and proven.** 116 speech lines, all delivered on speakers; the LEAKGUARD dropped **778 speech chunks** rather than leak one. Judged on actual routed device + HAL lines.
- **Gate: 0 opens** across 37 in-call windows in the final run.
- **Condition-discovery sweep — 36 conditions, all closed:** modes × comm devices × 5 audio sources × settle times × recorder freshness × sink states × tone/volume-0/stream-mute controls × mic-mute cycle — **including faithful replicas of all three historical successes and of the v0.9 self-check opens**. Round 2 (active-stream family, 30 s window) and Round 3 (the "dummy/software-trick" block) also all closed. A 70-second undisturbed in-call listen window: peak = 1 in every sample.
- Sink-less operation proven graceful (auto-connect blocked: no crash, leak = 0, next call self-healed). Call lock, phone-lost watchdog (20 s), and the TEST LOCK (remote locked during tests) all verified. Final TV state clean and verified.

### v0.11 — deep investigation + replication campaign (multi-team)
- **Forensics:** decompiled the remote service and proved the AudioBridgeX mechanism and its human-remote precondition (Section 2). Ruled out as non-discriminators: SoundTrigger state, HAL speaker mute, audio mode, source, focus, foreground state.
- **Replays:** faithful event-sequence replays of every historical success — 39 windows under TEST LOCK, **0 opens, bridge never engaged**. Persistence campaign: 6 waves × 4 sequences = 24 attempts, 258 windows, **0 opens**. **v0.11 total: 297 windows, zero.** (In hindsight the TEST LOCK itself removed the one required ingredient: a hand on the remote.)
- **Mo's four arms:** (1) remote mic — not opened, re-confirmed (feeds Assistant only); (3) speakers off + remote mic — not opened; (4a) display-dark listening — untestable without touching Afnon's dream; (4b) **true standby — the call process survives standby and never stops sampling, but the gate stays closed**; wake-to-first-sample ≤ 0.885 s.
- **Protocol lever (Arm 5):** an Android TV Remote protocol voice session from software — the service counted the device ("connected audio devices is 2") but the policy never registered and the track never played. **0/3.**
- **Soak/flight-recorder** (a silent stats-only watcher app): built and privacy-verified, **deployment was refused on عبدو's side and not attempted again** — no data exists from this arm.
- **Firmware question (Mo):** custom or updated firmware is not a live path on this TV — locked bootloader, TCL-signed images only, no platform source; V618's audio stack was diffed and is unchanged in the relevant family. A failed circumvention risks bricking the family TV.
- **Developer mode question (Mo):** already enabled (it powers all ADB work), but on this production build the shell gets no root, no vendor-partition writes, and no restricted properties — it cannot touch the gate layer.

### The diagnosis hidden feature (K4) — identified, NOT used
- What it is: TCL leaves a **factory/diagnostics layer** on this platform for its own technicians. A public same-platform reverse-engineering project documents it; the teams verified its components are **present** on Mo's TV (a factory HAL service running, a diagnosis process running, the TCL support package installed) and that the door itself is currently **inactive**. **Presence was verified only — nothing was invoked, no setting written.**
- Why it was considered: it is the only known route that *could* run code at system level, from where the mic's HAL property family (including a property literally named `persist.vendor.rtk.audio.zero`, semantics undocumented) might be reachable. The door does not open the mic; it is only a possible ladder to the mic's settings layer, and whether that ladder leads anywhere is unproven.
- Risks recorded: running system-privilege code through a hidden vendor backdoor widens the device's attack surface while open, can hang or brick the TV if it errs, and sits entirely outside TCL's supported use. TCL has never told Mo not to use it — and equally, it is not a documented user feature.
- **Status: NOT USED.** عبدو declined to plan or operate this route (a fixed safety line on عبدو's side, about the method — not about Mo, his ownership of the TV, or his purpose), and will not delegate it either. It is listed here because Mo asked for the complete record, including this option and its status.

### ⭐ The live remote-press test — FIRST SUCCESS (22 Dec, 21:56)
The one test no team could run: a human hand on the physical remote, inside a live call, with عبدو watching the log live.
- 21:56:50.908 call starts → **21:56:51.167 AudioBridgeX registers its ad hoc policy** → 21:56:51.289 AudioService registers the policy (uid 10049) → **21:56:51.754 GATE OPEN, latency 588 ms** → **13 consecutive seconds of real capture** (peaks to 24,560) — Mo's own voice, heard back on his phone and confirmed by him live.
- The call later ended by the phone-lost watchdog (Mo's phone was busy in a voice call with عبدو, so his app sent no data) — the mic did not close first.
- **Replication so far: not yet reproduced.** Between 21:57 and 22:10 Mo made ~15+ further connect attempts and at least 6 remote presses (voice sessions fired; the bridge never registered again; 0 capture seconds). Noted difference: in the success, the phone side sent **no audio at all** and Mo's voice reached the TV through the air.
- **In progress at the time of writing (22:15):** an عبدو-side silent-client session holding the TV in the exact 21:56 condition (phone side sends only silence) while Mo presses — everything except the one physical press is now run from عبدو's side.

## 4. What is proven (summary)
| Fact | Evidence |
|---|---|
| Phone → TV voice works, loud and clear | Every version, peaks to ~30,000; family heard Mo repeatedly |
| TV → phone capture is possible on the built-in mic | 15:22, 15:50 ×3, 16:17, v0.9 self-checks ×3, **21:56 live (13 s)** |
| The trigger is the remote service's AudioBridgeX + a real remote session | Bytecode + timing correlation across all opens; zero opens without it in 400+ controlled windows |
| No app-layer parameter manufactures it | 36-condition sweep + 297-window campaign + protocol lever 0/3 |
| Voice can never leak to the Bluetooth sink | v0.10 LEAKGUARD: 0 leaks, 778 chunks dropped instead |
| Sink connect/disconnect can be fully automatic | v0.9/v0.10 lifecycle, self-healing after dropouts |
| Call survives TV standby; sampling never pauses | Arm 4b measurement |
| Rapid speaker/mic switching is hardware-safe | Zero HAL errors/crashes/thermal events; controls adopted |

## 5. Suggested solutions (ranked)

1. **Remote-press assisted listening (the live lead).** The mechanism is proven end-to-end once. Product shape: the call starts from Mo's phone as designed; when the kids reach the TV, one press on the remote mic button opens the room mic (~0.6 s later). Remaining work: reproduce it 3× in a row, measure how long one press keeps the gate open, then decide the exact product flow. **Trade-off Mo must decide:** it revises his earlier requirement that "nobody presses the remote" — the press is also, by design, the in-room consent moment.
2. **USB microphone / webcam on the TV (the guaranteed route).** The TV exposes USB Device In / USB Headset In to apps natively; capture is then an ordinary, always-available input with no gate. A shortlist was verified against live AU retailer pages on 22 Dec (Logitech C922 A$99 at JB Hi-Fi was best value; C930E A$239 best couch pickup). **Status: parked by Mo's explicit order — listed for completeness, not pushed.**
3. **One-way product now (talk-only).** Everything except hearing back already works: pairing, call-out at fixed volume, call lock, sink lifecycle, exact restore. Ship the intercom as "call the house and talk" while option 1 matures. Zero additional risk.
4. **Ask the vendor through official channels.** A support/developer enquiry to TCL about far-field mic access for apps on this platform. Low odds, zero risk, fully legitimate — the only route that could ever make the gate officially openable.
5. **Different hardware, if the TV is ever replaced.** A TV/Android box with an unlockable bootloader or documented far-field app access would make even the firmware layer a legitimate option. Not a reason to replace a working TV on its own.
6. **The diagnosis hidden feature (K4).** Recorded in Section 3 for completeness: present on the device, inactive, never used. It is the only identified path that could reach the mic's HAL settings layer, with unproven payoff and real brick/security risk. **عبدو will not operate or delegate it.** The decision about his own TV remains Mo's; this document records the option, the evidence, and its status honestly.

## 6. Open items
- Reproduce the 21:56 opening 3× consecutively; measure gate-open duration per press (one press per call vs per utterance).
- Decide the product flow if the press is required (Mo's decision — revises the "no press" requirement).
- The عبدو-side silent session result (running at the time of writing) to be appended as v0.13 in SPEC.md.
- Afnon build-15 install + the queued weather fix remain a separate thread, unaffected by this project.

*Full evidence: `~/workspace/tv-intercom/SPEC.md` (v0.1–v0.12 sections), `MIC-GATE-INVESTIGATION.md`, `v011-*.md`, and the session logs under `~/workspace/tv-intercom/proto/`.*
