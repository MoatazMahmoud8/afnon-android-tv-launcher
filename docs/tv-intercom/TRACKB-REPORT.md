# Track B — Can the BLE remote's voice session be started and HELD by software alone?

**Date:** Tue–Wed 22–23 Dec 2026 (desk RE + 3 bounded live probes, 23 Dec ~07:11 AEST)
**Device/artefact:** TCL "Smart TV (G10)", `com.google.android.tv.remote.service` 7.1.1035172387, decompiled in `~/workspace/tv-intercom/re/jadx-out/` (+ `re/jadx-bad/` for `caj.onCharacteristicChanged`).

## VERDICT: **BUTTON-ONLY — closed permanently**

No software-reachable path on this TV can (a) make the BLE remote (`cat`) the active audio device, or (b) start a `VoiceOverBle` MicSession that actually streams, without a GATT notification that originates in the remote's own firmware (a physical press / the remote's own session initiation). The only two software callers of the session-start path both sit **downstream** of that remote-originated gate. And even if a session were started, its lifetime is decided by the remote: the host code contains **no session timer at all** — the measured 30.000 s end is the remote firmware's own stop, delivered as an AUDIO_STOP frame. There is nothing in the host to hold, extend, or restart against the remote's will; a host "restart" is just another OPEN_MIC request the remote is free to end on the same schedule.

Per the hard-stop rule: no workarounds proposed (no bonded-remote impersonation, no GATT spoofing, no firmware ideas). Track closed.

---

## Q1 — Who can start a VoiceOverBle MicSession (`cbl.a` / `cat.b`)?

Exhaustive xref over all of `re/jadx-out/sources` (and `jadx-bad`):

**`cbl.a(bzw)` (`VoiceOverBle.startMicSession`, `sources/defpackage/cbl.java:28`) has exactly ONE caller in the whole APK:**

- `cat.b(bzw)` (`sources/defpackage/cat.java:17–33`) — the BLE device's `bzu.b()` = `startAudioSession(sink)`. It calls `cblVar.a(bzwVar)`, which creates a **pending** session (`cbl.c`) via the spec object (`cbg`/`cbi` `.d(bzw)`) and sends the OPEN_MIC request bytes (`cbk.h()`: byte `12`, +mode for Spec10 `cbh.h()` / codec short for Spec04 `cbf.h()`) to the remote through the `cbl.b` consumer = `car(cal,0)` → `cal`'s GATT command queue (`BleDeviceConnection.sendCommand`).

**The interface method `bzu.b()` itself has exactly TWO callers in the whole APK** (grep over every `bzu`-typed call site):

| # | Caller | File | Software event that reaches it |
|---|---|---|---|
| S1 | `bzl.d` — `AudioBridgeX.processAudioConfigurationAdd`, `this.e = bzuVar2.b(new bzj(this, clientUid, gen))` | `sources/defpackage/bzl.java:226` | A recording-config add with `clientAudioSource == 6` (VOICE_COMMUNICATION) landing **while `bzl.j` (the active device) is non-null**. The sink is the bridge's own `bzj`. |
| S2 | `bwv.z` — `AudioProviderService$1.provideAudioStream` (binder stub for `IAtvAudioProviderService`), `cafVar.j = bzuVar.b(cafVar)` | `sources/defpackage/bwv.java:51` | A binder call from **Katniss only** (caller gate, Q2), and only if `cab.f.d` (the active device) is already non-null — otherwise it logs `"No active audio device available"` and returns null. The sink is a `caf` (PfdAudioWrapper) feeding Katniss a pipe. |

**There is no third caller, and no assistant/other path that bypasses these two.** Both S1 and S2 read the active device from `bzs.d` / `bzl.j`; neither sets it. So every software start of a BLE MicSession is gated on the active-device field already being set to `cat` — and per RE-FINDINGS §1.2 (exhaustive `bzs.c` xref), the field is set to `cat` only by T1/T2/T3, all inside `caj.onCharacteristicChanged` processing **GATT notifications received from the remote** (voice-ctl bytes 7/8, or any non-pointer HID report).

One more path exists in the code, and it is also remote-originated: in `caj.onCharacteristicChanged` (`re/jadx-bad/sources/defpackage/caj.java`, ctl byte `4` = AUDIO_START), if the remote sends AUDIO_START **without** a matching pending OPEN_MIC session, the host creates the session itself (`cbl.e.e(cbe)` → `cbh(cbi, cbe)`) and supplies a sink by launching the Assistant (`cav.f.a(new cas(cbk,1), …)` = `caa` `AssistantServiceLauncher.prepareAssistantInternal`, `sources/defpackage/caa.java`). That is the remote-initiated PTT/HTT flow: the **remote** decided to open its mic; the host merely reacts and launches Katniss. No software event on the TV originates it.

## Q2 — Any software-reachable path to making `cat` the active device without a remote-originated GATT notification?

**No.** Checked surface by surface:

1. **Manifest / exported components** (decoded from `re/atvremote-base.apk` with `aapt2 dump xmltree`): the package's components are `RemoteService` (exported=true, actions `com.android.athome.START_SERVICE`, `…AtvSearchAssistantService`, `…VIRTUAL_REMOTE_IME`, `…OnscreenRemoteService`), `DiscoveryService` (exported=false), `ImeBridgeService` (exported=false, BIND_INPUT_METHOD), `AtvRemoteProviderService` (exported=false, BIND_TV_REMOTE_SERVICE), `AtvSearchAssistantService` (exported=true but permission BIND_TV_REMOTE_SERVICE), `SearchAssistantSupportedKeyCodesProvider` (exported=true — keycodes only), boot/package receivers (exported=false). **No component, intent action, or provider exposes "request mic session", "set active device", or any voice-ctl write.** `AudioProviderService` (`cab`) is not a manifest component at all — it is an internal object whose binder (`bwv`) is only vended by `RemoteService.onBind` when the bind action equals `IAtvAudioProviderService`'s class name (`sources/com/google/android/tv/remote/service/RemoteService.java:343`).

2. **The one binder that can start a session is double-gated** (`bwv.z`, `sources/defpackage/bwv.java:29–51`): (i) caller's packages must equal `cab.b = {"com.google.android.katniss"}` or it throws `SecurityException("Permission denied: unknown calling package")`, plus a RECORD_AUDIO app-op check; (ii) it only **reads** `cab.f.d` — if no device is active it returns null. It can never make `cat` active. An ordinary app (or shell) cannot satisfy (i), and even Katniss cannot satisfy (ii) on its own (proven live, P1 below).

3. **No method on `cav` is invocable from outside the process.** `cav` (`sources/defpackage/cav.java`) is a plain internal object (constructed per BLE connection). Its public methods are: `d()` onDeviceReady (internal GATT flow; only calls `bzs.a` = onDeviceConnected counter), `e()` disconnect teardown, `h()` `sendCapabilityRequest` — and `h()` is the closest thing to a "software trigger" in the BLE stack: it is called by `cau` (feature observers: assistant-package change / setup-complete change, `sources/defpackage/cau.java`) and merely sends a **capabilities request** (byte `10`, `cbg.h()`/`cbi.h()`) and selects the spec from the remote's reply. It does not set the active device, does not open a mic, and is not exposed to any other component anyway.

4. **Phenotype/flag-gated paths:** the only flag in the trigger path is `cal.C`, which gates the **pointer-report filter** on T3 (RE-FINDINGS §1.2) — it can only *narrow* which HID reports count, never create one. No phenotype flag, property, or settings key anywhere in `cav`/`cal`/`cbl`/`cbk`/`bzs` starts a session or sets the active device.

5. **Katniss interaction — does a software-triggered Assistant session make the remote send ctl byte 8?** **No, in code and in the live probe.** In code, ctl byte 8 is only ever **received**: `caj.onCharacteristicChanged` case `8` → logs `"ASSISTANT_PRESSED"` (`BleRemoteDevice.java:245`), sets `cav.k`, increments the request counter `cav.j` (only if `cav.g(false)` — mic-privacy/setup/assistant checks — passes), and calls `bzs.c(cat)`. Nothing in the APK **writes** byte 8 (or 7) to the remote; the host's outbound voice-ctl vocabulary is exactly: capabilities request `10`, OPEN_MIC `12` (`cbk.h()`), mic-close `13` (`cbk.g()`, sent by `cbk.i()` when the sink closes via `cas.a()` → `cav.a(cbk)`). Byte 8 is generated by the remote's firmware on its mic/Assistant button press. A software Assistant launch (`caa.c`: `SearchManager.launchAssist` / `ACTION_ASSIST`) goes the other direction — Katniss then calls `provideAudioStream` (S2) and finds whatever `bzs.d` already is.

## Q3 — What ends a MicSession? The 30.000 s explanation

Stop conditions, all in `caj.onCharacteristicChanged` + `cbk`/`cbl` (`re/jadx-bad/sources/defpackage/caj.java`; `sources/defpackage/cbk.java`; `sources/defpackage/cbl.java`):

| Stop | Path | Origin |
|---|---|---|
| AUDIO_STOP frame | ctl byte `0` → `cblVar.d = null; cbkVar6.k(reasonByte)` — `cbk.k` = `MicSession.onStop`: *"Received audio stop command (reason: %d, …)"*, closes sink (`d.b(false)`) | **Remote** |
| Mic-open error | ctl byte `12` with a short ≠ 3841/3968 → pending session `cbk.j(code)` = `onError` (*"Received mic open error"*); code 3841/3968 = "Ongoing audio session cannot be interrupted" | **Remote** |
| AUDIO_START eviction | ctl byte `4` → previous ongoing session `cbk.k(4)` | **Remote** |
| Sync/data frames | ctl byte `10` → `cbk.e()`; voice-data characteristic (`cal.q`) → `cbk.d()` — these *feed*, never time out | Remote |
| BLE disconnect | `cav.e()` → `cbl.c()` `closeAllSessions` → `cbk.j((short)4)` on pending+ongoing | Host, but only on disconnect |
| Host sink close | bridge/Katniss closes `bzv` (`cas.a()` → `cav.a(cbk)` → `cbk.i()`) → sends mic-close byte `13` to the remote; session object itself is only finally closed when the remote's stop/error frame returns (`cbk.k`/`cbk.j`) | Host can *ask* |
| Session replacement | `cbl.a` while one is pending → old pending's sink closed (`d.b(false)`), *"Pending audio session is replaced"* | Host, start-path side effect |

**There is no host-side timeout, byte-count cap, frame cap, or duration constant anywhere in `cbk`, `cbl`, `cbf` (Spec04 session), `cbh` (Spec10 session), `cav`, or `cal`.** `cbk` records `SystemClock.uptimeMillis()` timestamps (`b`, `h`) purely for metrics/delay logging in `k()`/`j()`. A full-tree grep for duration constants near the voice stack finds nothing at 30 s (the only hits are unrelated: clearcut `cbw.b = 300000`, wake-lock 30 000 in `byy`, etc.). The bridge-side constants remain as in RE-FINDINGS §2.5 (15 000 ms lease, 250 ms, 1 778 bytes) — none of them is 30 s, and the lease does not stop a live session anyway.

**The 30.000 s was the remote's own constant.** The measured stream (1,440,000 frames @ 48 kHz at the submix track = exactly 30.000 s) ended because the **remote firmware ended its mic stream and sent the AUDIO_STOP frame** (ctl byte `0`), which is the only in-session terminator the host implements for a healthy session (`cbk.k`). The host then closed the sink, the bridge track stopped, and the gate closed ~1 s later (CAMPAIGN2-REPORT §3). A round 30.000 s to the frame, with zero 30 s constant on the host side, is a firmware-side session limit in the remote.

**Can the host hold or restart it?** Hold: **no mechanism exists** — there is no keep-alive, no "extend" command in the host's outbound vocabulary (only caps `10`, open `12`, close `13`), and the host cannot prevent or defer the remote's AUDIO_STOP. Restart: the host *can* issue a fresh OPEN_MIC — but only through S1/S2, i.e. only while `cat` is still the active device (15 s lease from the last remote-originated trigger, RE-FINDINGS §1) — and the new session is again a **pending request** that only becomes a streaming session when the remote answers with AUDIO_START (ctl byte `4`, `caj` case 4: pending promoted via `cbk.f(cbe)`, else *"AUDIO_START response received without matching OPEN_MIC request"*). Whether the remote re-opens, and for how long, is the remote firmware's decision each time. That is a request, not a hold — and reaching even the request requires a fresh remote-originated trigger once the lease lapses. **Software alone cannot sustain a BLE-remote mic session.**

## Q4 — If a MicSession could be started, would its audio reach an app via source 6?

**Confirmed — the plumbing is identical to the protocol device's; the block is purely at session start, not at delivery.**

- Session audio arrives on the voice-data characteristic (`cal.q`) → `caj.onCharacteristicChanged` → ongoing session `cbk.d(value)` → codec decode (`cbk.e` = `caz`) → `cbk.m(bzt)` → `bzw.c(bzt)` on **whatever sink was passed to `cat.b()`** (`cbk.m`, `sources/defpackage/cbk.java:… write()`; guarded only by "session not closed" and the not-yet-started flag).
- With the bridge as caller (S1), that sink is `bzj` (`AudioBridgeX$1`, `sources/defpackage/bzj.java`): `c(bzt)` enqueues the packet onto `bzl.c.g` (the `AudioTrackWrapper` queue) when the generation matches and sessions are tracked — byte-for-byte the same sink interface and queue that the protocol device `bwp.b()` (`sources/defpackage/bwp.java:130`) feeds when `bwp` is the active device. From there the path is the one already proven live in Campaign 2: bridge track PLAYING → REMOTE_SUBMIX → source-6 recorder migrated onto it.
- With Katniss as caller (S2), the same `cbk.m` output goes to the `caf` PFD sink instead — same session, different consumer.

So a remote-sourced session **would** feed the bridge exactly as the protocol payload does. It simply can never be started (Q1/Q2) or held (Q3) by software.

---

## Live probes (all three run, 23 Dec 2026 ~07:11 AEST; TV volume 6 before and after, never raised; foreground restored to `tv.afnon.home` MainActivity, verified via `dumpsys activity activities`)

Route was already up (`adb connect 127.0.0.1:5556` → "already connected", device present) — no rebuild needed.

**P1 — keyevent 84 (KEYCODE_SEARCH) + 219 (KEYCODE_ASSIST), no arm, logcat watch.**
Keyevent 219 launched Katniss's keyboard search (`ASSIST_INPUT_HINT_KEYBOARD=true`, `KEY_EVENT=219` in the assist extras; `KeyboardSearchActivity` resumed). **No** `AudioBridgeX`, `VoiceOverBle`, `ASSISTANT_PRESSED`, `DPAD_OK_PRESSED`, or policy-registration lines appeared. The one remote-service line in the window, verbatim:

```
12-23 07:11:44.779  1402 30446 D AtvRemote.AudioProviderService: No active audio device available
```

i.e. Katniss itself called `provideAudioStream` during the software-triggered Assistant invocation and found `bzs.d == null` — a software Assistant session neither sets the BLE device active nor induces ctl byte 8. Matches the code exactly. (Katniss UI backed out afterwards; Afnon home re-verified as resumed activity.)

**P2 — AudioProviderService binder reachability / caller check.**
The binder is not a published system service, verbatim:

```
$ adb shell service check com.google.android.tv.remote.service.IAtvAudioProviderService
Service com.google.android.tv.remote.service.IAtvAudioProviderService: not found
```

(`service list` contains no AtvAudio entry.) It is reachable only by binding `RemoteService` (exported) with that action (`RemoteService.onBind`, RemoteService.java:343), and the transaction itself enforces the caller gate in `bwv.z` (`sources/defpackage/bwv.java:36–39`): any calling UID whose packages ≠ `{"com.google.android.katniss"}` gets, verbatim from code, `throw new SecurityException("Permission denied: unknown calling package")` — plus the RECORD_AUDIO app-op check. A shell/app caller cannot pass; and per P1, even the legitimate Katniss caller gets "No active audio device available" without a prior remote-originated trigger.

**P3 — dumpsys state exposure.**
`dumpsys bluetooth_manager`: no voice/mic/session/ATVV lines at all. `dumpsys activity service com.google.android.tv.remote.service/.RemoteService` (the service's own dump, `RemoteService.dump` incl. `cap.a()` per-BLE-remote lines and `cab` counters), verbatim tail:

```
    BLE remotes:
    Audio Provider Service: Streams 8/10
```

No BLE remote is listed, no voice-session state (pending/ongoing, counters from `cbl.b()`) is shown for any device, and dumpsys exposes **no settable** voice-session control of any kind — it is a read-only printf. Nothing in dumpsys can start, hold, or configure a MicSession.

---

## Product implication (one line)

The BLE remote can never be the product's room mic — its mic session is firmware-gated at both ends (remote-originated start **and** remote-timed 30 s stop); the Campaign-2 protocol-client arm remains the only software-only audio source for the intercom.

*Sources: `re/jadx-out/sources/defpackage/{cat,cbl,cbk,cbf,cbh,cas,cav,caa,caf,cab,bwv,bzl,bzj,bwp,bzs,car,cau,cck}.java`, `re/jadx-bad/sources/defpackage/caj.java`, `re/jadx-out/sources/com/google/android/tv/remote/service/RemoteService.java`, manifest decoded from `re/atvremote-base.apk` via aapt2; RE-FINDINGS.md §1–§2; CAMPAIGN2-REPORT.md §3. No TV state changed (volume 6 throughout, foreground restored and verified).*
