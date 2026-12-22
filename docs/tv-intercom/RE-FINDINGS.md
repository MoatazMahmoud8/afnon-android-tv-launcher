# Campaign 2 — REVERSE-ENGINEERING team findings: AudioBridgeX trigger & teardown, in code

**Date:** 22 Dec 2026 · **Device:** TCL "Smart TV (G10)", Android TV 12, V545 (same TV as v0.11 forensics).
**Method:** read-only. `adb pull` of our own TV's artefacts only — nothing written, installed or changed on the TV.
**Artefacts (in `~/workspace/tv-intercom/re/`):**
- `atvremote-base.apk` — pulled from the exact `pm path` result:
  `/data/app/~~RO9_bZ4fbG7X6ecQqO_OcA==/com.google.android.tv.remote.service-ZCTa3mXBP2xcCF3x98Pe0g==/base.apk` (4,525,801 bytes, running build 7.1.1035172387 per v0.11).
- Decompiled with **jadx 1.5.1** (downloaded from the official skylot/jadx GitHub release into `~/workspace/tools/jadx/`, run under the local Temurin JDK 17) → `re/jadx-out/` (3,844 classes). One method jadx could not structure (`caj.onCharacteristicChanged`) was recovered with `--show-bad-code` (`re/jadx-bad/`) and verified instruction-by-instruction in a **dexdump** disassembly of `classes2.dex`. The caller list for `Lbzs;` in §1 is **exhaustive**: every `invoke-* Lbzs;.[a-e]` in classes2.dex was enumerated from dexdump, and classes.dex / classes3.dex contain **zero** references to `Lbzs;`.
- Audio policy XMLs pulled from `/vendor/etc/` → `re/audio_policy_configuration.xml`, `re/tcl_audio_policy_configuration.xml`, `re/r_submix_audio_policy_configuration.xml`, `re/audio_policy_engine_product_strategies.xml`.

Obfuscated-name map (all classes2.dex, `defpackage`): `bzl` = `audio/AudioBridgeX`, `bzk` = `AudioBridgeX$LocalAudioRecordingCallback`, `bzn` = `audio/AudioTrackWrapper`, `bzj` = `AudioBridgeX$1` (the sink callback), `bzs` = `audio/device/ActiveAudioDeviceManager`, `bzr` = its Handler, `bzu` = the audio-device interface (single method `b(bzw):bzv` = startAudioSession), `bwp` = `EmoteDevice` (Android TV Remote **protocol** device), `cat` = the **BLE** device's `bzu` (wraps `cav` = `bleremote/BleRemoteDevice`), `cav`/`cal`/`caj`/`cbl`/`cbk` = BLE remote device / GATT connection / GATT callback / `VoiceOverBle` / `VoiceOverBle$MicSession`, `bzf`/`bze` = `VoiceFeature` / `VoiceFeature$ClientMessageHandler` (protocol side), `cab`/`bwv` = `audio/provider/AudioProviderService` + its binder stub.

---

## 0. Headlines

1. **The active-device field is a rolling 15-second lease, not a state.** Every `setActiveAudioDevice` call sets the expiry to `SystemClock.uptimeMillis() + 15000` (`bzs.c`). Nothing else about the device matters. Whoever calls it repeatedly keeps the gate armed; 15 s after the **last** call, `bzr.handleMessage` clears the field and calls `AudioBridgeX.e()` on every registered bridge.
2. **There are exactly five call sites of `setActiveAudioDevice` in the whole APK** (§1). Two of them are new and decisive:
   - **Any non-pointer HID report from the BLE remote** — i.e. *any* remote key, volume included — calls it (`caj.onCharacteristicChanged`, HID-report characteristic path).
   - **Any `KEY_INJECT` message from a network (protocol) remote** calls it, provided that remote declared the VOICE feature (`bze.d`, message type `KEY_INJECT`).
3. **Direct answers:** volume key on the **BLE remote: YES** (it is an HID report). Volume via the **protocol remote: NO** (volume travels as `SET_VOLUME_LEVEL`/`ADJUST_VOLUME_LEVEL` protocol messages, which never touch `bzs`). D-pad on BLE: **YES** (HID report; the voice-ctl byte `7` is even logged literally as `"DPAD_OK_PRESSED"`). Mere BLE connection/wake: **NO** — connection only calls `onDeviceConnected` (a counter). Protocol activity sets the field **identically** to BLE, but only through its VOICE-feature / KEY_INJECT paths (§1.4).
4. **Teardown is layered** (§2): 15 s lease expiry → field cleared; but `maybeUnregisterAudioPolicy` **refuses to unregister while any recording session is tracked** (`if (this.i == null || !this.d.isEmpty()) return;`). So a registration made inside the lease can outlive the lease for exactly as long as a VOICE_COMMUNICATION recording session stays open — and dies the moment the last such session is removed. This, plus lease refreshes, fits the 22:51 opening that lived ≥25 s inside a continuing call and closed on its own.
5. **The bridge only ever reacts to recordings whose `clientAudioSource == 6` (VOICE_COMMUNICATION)** (`bzk.b`). Other sources are invisible to it.
6. **com.tcl.micmanager: confirmed absent** (§3). Stop chasing it.
7. **Audio policy** (§4): the Built-In Mic is a single-purpose DSP tap — its own mixPort, PCM_32_BIT / 16000 Hz / stereo only, exactly one route, and it is **not** reachable from the multi-rate "primary input" mixPort. REMOTE_SUBMIX is a stock AOSP module; nothing in any pulled policy file references the built-in mic except its one dedicated route.

---

## 1. TRIGGER — every caller of `setActiveAudioDevice` (`bzs.c`) and every path to registration

### 1.0 The manager itself — `bzs` = ActiveAudioDeviceManager

```java
// bzs.c — setActiveAudioDevice(device)
public final synchronized void c(bzu bzuVar) {
    long uptimeMillis = SystemClock.uptimeMillis() + 15000;   // <-- THE 15 s LEASE
    long j = this.c;
    if (uptimeMillis < j) {
        if (j != Long.MAX_VALUE) { this.a.removeMessages(0); }
        Handler handler = this.a;
        handler.sendMessageAtTime(handler.obtainMessage(0, Long.valueOf(uptimeMillis)), uptimeMillis);
    }
    this.c = uptimeMillis;                                     // deadline overwritten on EVERY call
    bzu bzuVar2 = this.d;
    if (bzuVar2 != bzuVar) {
        if (bzuVar2 != null) { log("Changing focus to a new audio device: %s", bzuVar); }
        this.d = bzuVar;
        for (bzl bridge : this.b) bridge.b(bzuVar);            // AudioBridgeX.b(device): field j = device
    }
}
```

Notes that matter:
- The handler is only *rescheduled earlier* (`uptimeMillis < j`); a later call just overwrites `this.c`. When the pending message fires, `bzr.handleMessage` compares its stored time with the current `c`: if equal → clear; if smaller → re-post at `c`. Net effect: **expiry = last call + 15,000 ms**, exactly.
- If the same device is already active, `c()` refreshes the deadline but does **not** re-notify the bridges (the `bzuVar2 != bzuVar` guard) — it doesn't need to: `bzl.j` is already set.
- `bzl.b(device)` (AudioBridgeX side): `if (this.j != bzuVar) { if (SDK_INT < 29) g(); this.j = bzuVar; }` — on this TV (SDK 31) it only sets the field; registration is deferred to the recording-config callback.

The other manager methods (for the teardown section): `bzs.a(device)` = `onDeviceConnected` → `bzl.f()` (counter `k++` only, **field untouched**); `bzs.b(device)` = `onDeviceUnavailable` → `bzl.c(device)`; `bzs.d(device)` = clear-active → if `d == device`, `bzl.e()` on all bridges; `bzs.e(bzl)` = register a bridge instance.

### 1.1 Registration path — `bzl.d` = `processAudioConfigurationAdd`, gated by `bzk`

`bzk` (LocalAudioRecordingCallback) filters **before** the bridge ever sees a session:

```java
// bzk.b(list) — getIds()
clientAudioSource = m.getClientAudioSource();
if (clientAudioSource == 6) {              // 6 == AudioSource.VOICE_COMMUNICATION
    if (SDK_INT >= 29 && m.isClientSilenced()) { log("Ignoring silenced audio recording configuration %s", ...); }
    arraySet.add(m.getClientAudioSessionId());   // NOTE: added anyway — the "ignoring" log lies; silenced configs are still tracked
}
```

`bzl.d(list, removedIds, addedIds)` then, for a non-empty `addedIds`:

```java
bzu bzuVar = this.j;
AudioPolicy audioPolicy = this.i;
if (bzuVar != null) {
    if (audioPolicy == null) { log("Ad hoc audio policy is being registered"); g(); }  // g() = maybeRegisterAudioPolicy
    this.d = new ArraySet(addedIds);
    if (this.c == null) this.c = new bzn(this.m, this.i, this.g);        // AudioTrackWrapper(policy, mix)
    this.f++; this.l = this.j;
    this.e = bzuVar2.b(new bzj(this, clientUid, this.f));                // device.startAudioSession(sink)
} else if (audioPolicy != null) {
    log("Audio record requested without an active audio device");
    h(true);                                                             // maybeUnregisterAudioPolicy (no-op if sessions tracked)
}
```

The mix that gets registered (`bzl.<init>`), verbatim:

```java
new AudioMix.Builder(new AudioMixingRule.Builder()
    .addRule(new AudioAttributes.Builder().setCapturePreset(6).build(), 2)   // rule 2 = RULE_MATCH_ATTRIBUTE_CAPTURE_PRESET, preset 6 = VOICE_COMMUNICATION
    .build())
  .setFormat(new AudioFormat.Builder().setSampleRate(48000).setEncoding(2).setChannelMask(4).build())  // 48 kHz, PCM_16_BIT
  .setRouteFlags(2)                                                          // 2 = AudioMix.ROUTE_FLAG_LOOP_BACK
  .build();
```

So registration = **one record-type loop-back mix matching capture-preset VOICE_COMMUNICATION**, exactly the `Mix:0-Typ:r-Rul:1` AudioService logged in v0.11. The bridge track (`bzn`) is created in the same branch and enters PLAYING only when the device actually pushes audio: first packet is written non-blocking, and `play()` fires when cumulative written bytes `>= bzn.e` (**default 1778 bytes**, overridable by the `atvremoteservice:initial_audio_buffer_size` flag) or on a short write. (Consistent with v0.11/Team 2: first real sample 0.08–1.2 s after PLAYING.)

### 1.2 The five `setActiveAudioDevice` call sites (exhaustive)

| # | Call site | Exact condition (quoted/paraphrased from code) | Device set |
|---|---|---|---|
| T1 | `caj.onCharacteristicChanged` — BLE **voice-ctl** characteristic (`cal.p`, UUID `AB5E0001-…`), `BleRemoteDevice.onVoiceCtlNotification`, BleRemoteDevice.java:241 | ctl byte `== 7` → logs `"DPAD_OK_PRESSED"` → `cavVar.d.c(cavVar.h)` | BLE `cat` |
| T2 | same method, BleRemoteDevice.java:245–249 | ctl byte `== 8` → logs `"ASSISTANT_PRESSED"`, `cavVar.k = uptimeMillis()`, assistant-request bookkeeping → `cavVar2.d.c(cavVar2.h)` | BLE `cat` |
| T3 | `caj.onCharacteristicChanged` — BLE **HID report** characteristic (UUID `00002a4d-…` = `cal.g`, Report), BleRemoteDevice via `BleDeviceConnection$GattCallback` | `if (characteristic.getUuid().equals(cal.g)) { if (!calVar.C \|\| calVar.B.contains(Integer.valueOf(characteristic.getInstanceId()))) { cavVar.d.c(cavVar.h); } }` — i.e. **any HID report notification whose report instance is not filtered out as a pointer report** (`cal.C` = a phenotype flag gating the pointer-filter; `cal.B` = the set of report instances that survived `unsubscribeFromPointerReports`) | BLE `cat` |
| T4 | `bze.c` — `VoiceFeature$ClientMessageHandler.c(oldState, newState)` = onFeatureStateChanged (protocol) | `if (h(VOICE, old, new)) { /* VOICE bit changed */ if (i(VOICE, new)) bzs.c(this.c); else { this.c.e(true); bzs.d(this.c); } }` where `h(f,a,b) = ((a ^ b) & f.m) != 0`, `i(f,a) = (a & f.m) != 0`, `VOICE.m = 8` (`ceh`) | protocol `bwp` (EmoteDevice) |
| T5 | `bze.d` — `VoiceFeature$ClientMessageHandler.handleMessage`, message type ordinal 4 = **`KEY_INJECT`** (`cee`: CONFIGURE 0, SET_ACTIVE 1, PING_REQUEST 2, PING_RESPONSE 3, **KEY_INJECT 4**, MOTION_INJECT 5, IME_KEY_INJECT 6, …, VOICE_BEGIN 9, VOICE_PAYLOAD 10, VOICE_END 11, SET_VOLUME_LEVEL 12, ADJUST_VOLUME_LEVEL 13) | fall-through end of the KEY_INJECT case: `if (this.f) { this.e.c.c(this.c); }` where `this.f` was set in `bze.e(...)` (onFeatureStateInit) to `i(VOICE, initialFeatureState)` — **the protocol client must have declared the VOICE feature** | protocol `bwp` |

There are **no other callers** — not in `RemoteService`, not in the Katniss-facing `AudioProviderService` (`cab`/`bwv` only *read* `bzs.d`: `provideAudioStream` returns "No active audio device available" if it is null, and is callable only by `com.google.android.katniss` per `cab.b = {"com.google.android.katniss"}` + RECORD_AUDIO app-op check), and not anywhere in classes.dex/classes3.dex.

### 1.3 The specific questions, answered from the code

- **Does a volume key event set the field?**
  - **BLE remote: YES.** Volume up/down are HID consumer-control reports; they arrive on the same HID Report characteristic as every other key and hit T3. There is no key-code discrimination in that path at all — the code never inspects the report bytes. (Caveat: the pointer-report filter — if the phenotype flag `cal.C` is on, reports from instances classified as *pointer* reports are excluded; keyboard/consumer reports are the ones retained in `cal.B` by `unsubscribeFromPointerReports`, whose log line is literally "Unsubscribed from **pointer** HID report".)
  - **Held volume (the 21:56 Volume+ ramp): YES, repeatedly.** Each auto-repeat is another HID notification → another `bzs.c()` → the 15 s lease is refreshed on every repeat. A held key is a lease-refresh machine.
  - **Protocol (network) remote: NO.** Volume there is not a key event: it is `SET_VOLUME_LEVEL` (ordinal 12) / `ADJUST_VOLUME_LEVEL` (ordinal 13) protocol messages. Neither message type, in any handler in the APK, calls `bzs.c` (exhaustive xref, §1.2). The separate `VOLUME` feature bit (`ceh.VOLUME.m = 64`) is likewise never consulted by `bze.c` — only `VOICE` (8) and, for bookkeeping, `PTT_ASSISTANT` (16).
- **Does a D-pad key set it?** **YES, twice over on BLE:** D-pad keys are HID reports (T3), and the voice-ctl channel even has a dedicated byte for it — ctl `7` is logged `"DPAD_OK_PRESSED"` (T1). On the protocol side, D-pad keys are injected as `KEY_INJECT` messages → T5 (if VOICE feature declared).
- **Does mere BLE connection / wake set it? NO.** GATT connect → services discovered → voice service prepared → `cav.d(...)` calls only `bzs.a(this.h)` = `onDeviceConnected`, whose entire bridge-side effect is `bzl.f()`: `this.k++; log("Total number of connected audio devices is %d", k)`. The field `j` is not touched. A connected-but-untouched remote arms nothing; a *wake* that produces no HID report and no voice-ctl byte also arms nothing.
- **Does the protocol remote's activity set it identically to the BLE remote's?** The *effect* is identical — same manager, same field, same 15 s lease, device object is the protocol's `bwp` (EmoteDevice) instead of the BLE `cat`. The *paths* differ: protocol sets it on (a) the VOICE feature bit appearing in a feature-state change (T4), and (b) every KEY_INJECT from a VOICE-feature client (T5). Protocol connection alone mirrors BLE: `bze.e` (feature-state init) creates the `bwp` and, `if (this.f)`, calls only `bzs.a(this.c)` (onDeviceConnected counter). And protocol VOICE_BEGIN/VOICE_PAYLOAD/VOICE_END (ordinals 9/10/11) do **not** call `bzs.c` directly — VOICE_BEGIN is handled against the session the bridge/device already requested; the lease is carried by T4/T5.

### 1.4 Trigger conditions list (consolidated)

A recording session is bridged ⟺ at the moment its config-change callback fires, **all** of:
1. The new session's `AudioRecordingConfiguration.getClientAudioSource() == 6` (VOICE_COMMUNICATION) — `bzk.b`.
2. `bzl.j != null`, i.e. `setActiveAudioDevice` was called within the last 15,000 ms (or a session is already bridged and this one joins it, SDK ≥ 29: "Joining in new recording sessions with the active one").
3. The caller of `setActiveAudioDevice` was one of T1–T5 (BLE ctl 7, BLE ctl 8, BLE non-pointer HID report, protocol VOICE-feature-gained, protocol KEY_INJECT from a VOICE-feature client).

---

## 2. TEARDOWN — what unregisters the policy, stops the track, clears the field

### 2.1 Field clearing (the lease and its early terminators)

| # | Path | Exact condition |
|---|---|---|
| D1 | **Lease expiry** — `bzr.handleMessage(what == 0)` | Fires at the time stored in the message; `if (longValue == bzs.c) { device = bzs.d; bzs.d = null; bzs.c = Long.MAX_VALUE; if (device != null) for (bridge : bzs.b) bridge.e(); }` else if `longValue < bzs.c` re-post at `bzs.c`. `bzl.e()`: `this.j = null; h(false);` |
| D2 | **Protocol VOICE feature lost** — `bze.c` | VOICE bit changed and now absent → `bwp.e(true)` (close session, forced) + `bzs.d(bwp)` → if it was the active device: remove pending expiry, `d = null`, `bzl.e()` on all bridges (immediate, no 15 s grace) |
| D3 | **Device unavailable** — `bzs.b(device)` → `bzl.c(device)` (`onDeviceUnavailable`) | Callers: `bze.b` (protocol client disconnect handler: `bwp.e(true); bzs.b(bwp)`) and `cav.e` (BLE disconnect: `cbl.c()` closeAllSessions, then `bzs.b(this.h)`). In `bzl.c`: `k--`; `if (this.l == device) { a(true); return; }` (this device owns the live bridged session → full teardown, §2.2); `if (this.j == device \|\| this.k == 0) { this.j = null; h(this.k == 0); }` |

### 2.2 Policy unregistration — `bzl.h(z)` = maybeUnregisterAudioPolicy

```java
private final void h(boolean z) {
    if (this.i == null || !this.d.isEmpty()) { return; }        // <-- NO-OP while any session is tracked
    bzn bznVar = this.c;
    if (bznVar != null) {
        queue.add(bzn.d);                                        // RELEASE token
        synchronized (queue) { queue.wait(250L); }               // <-- 250 ms wait for the writer thread
        if (bznVar.h != null && bznVar.l.compareAndSet(false, true)) {
            log("AudioTrack.write is hanging, releasing the track");
            queue.clear(); queue.add(bzn.d); bznVar.h.release(); metrics(1002, 0);
        }
        this.c = null;
    }
    if (Build.VERSION.SDK_INT <= 26 && !z) { log("AudioPolicy unregistration skipped"); return; }  // not this TV (SDK 31)
    log("AudioPolicy is being unregistered");
    this.b.unregisterAudioPolicyAsync(this.i);
    this.i = null;
}
```

Callers of `h(...)`: `bzl.e()` → `h(false)` (lease expiry / active cleared); `bzl.c()` → `h(k == 0)`; `bzl.a(true)` → `h(true)`; `bzl.d` remove-path → `h(false)` **only if `this.j == null`**; `bzl.d` add-path with `j == null && i != null` → `h(true)`.

### 2.3 Session-remove handling — the tail of `bzl.d` = processAudioConfigurationRemove

```java
if (this.d.removeAll(removedIds)) {
    if (this.d.isEmpty()) {
        this.c.a(false);                       // AudioTrackWrapper.a(false): queue.clear(); queue.add(PAUSE token) -> track pause() + flush()
        if (this.e != null) { this.e.a(); this.e = null; this.l = null; }   // bzv.close() on the device session
        if (this.j == null) { h(false); }      // unregister ONLY if the field is already clear
    } else {
        log("Removing stale audio sessions");
    }
}
```

Note the asymmetry: when the last recording session ends **while the lease is still live** (`j != null`), the track is paused and the device session closed, but **the policy stays registered** until the lease expires (D1 then calls `h(false)` with `d` empty → unregister). The AudioService log's `register … unregisterAudioPolicyAsync` pairs therefore trail the lease, not the recording.

### 2.4 Track stop conditions — `bzn` (AudioTrackWrapper writer thread)

The writer thread consumes tokens from `bzn.g` (LinkedBlockingQueue):
- **PAUSE token** (`bzn.b`): `h.pause(); h.flush();` — used by session-remove (§2.3, `a(false)`).
- **STOP token** (`bzn.c`): `h.stop();` — used by `bzl.a(false)` via `c.a(!z)`.
- **RELEASE token** (`bzn.d`): break the loop → `h.release()` — used by `h()` (§2.2).
- Data packets: written (blocking once PLAYING); a negative `write()` result is only logged ("Failed writing %d bytes of data to AudioTrack…") — **there is no underrun-triggered teardown**: underruns are merely counted (`getUnderrunCount()` delta reported as metric 1001 on pause/stop) and never stop, unregister or clear anything.
- `bzj.b(z)` (device-side sink close, `AudioBridgeX$1.close`): if the sink's session generation is current and `bzl.e != null` → `bzl.a(z)`: `e = null; l = null; c.a(!z); if (z) { d.clear(); h(true); }` — i.e. a device-initiated session close with `z == true` force-clears all tracked sessions and unregisters immediately, bypassing the lease.

### 2.5 Teardown conditions list (consolidated)

1. **T-1 (lease):** 15,000 ms after the last `setActiveAudioDevice` (constant in `bzs.c`: `SystemClock.uptimeMillis() + 15000`) → field cleared (`bzl.e`); policy unregistered **iff** no recording sessions are tracked at that moment.
2. **T-2 (VOICE feature lost, protocol):** immediate field clear + session force-close (`bze.c` → `bzs.d`).
3. **T-3 (device disconnect):** BLE GATT disconnect (`cav.e` → `bzs.b`) or protocol client disconnect (`bze.b` → `bzs.b`) → if the device owned the live session (`bzl.l == device`), full teardown incl. `h(true)`; else field cleared if it was active / count reached 0.
4. **T-4 (last recording session removed):** track pause+flush, device session closed; policy unregistered only if field already null — otherwise deferred to T-1.
5. **T-5 (device sink close):** `bzj.b(true)` → sessions force-cleared, `h(true)` immediate unregister.
6. **Constants:** lease **15,000 ms** (`bzs.c`); unregister wait **250 ms** (`bzl.h`: `linkedBlockingQueue.wait(250L)`); play threshold **1,778 bytes** (`bzn.e = 1778`); bridge mix **48 kHz / PCM_16 / capture-preset 6 / ROUTE_FLAG_LOOP_BACK (2)**. No other timeout exists anywhere in `bzl`/`bzs`/`bzn`/`bzj` — no idle timer, no session TTL, no underrun kill.

### 2.6 The 22:51 opening (≥25 s at low level inside a continuing call, closed on its own) — which path fits

Two code facts combine to make a ≥25 s opening unremarkable, and both were plausibly in play (22 Dec evening, Mo at the TV, remote in hand — v0.11 §1.2 already correlated that window with remote activity):

1. **Lease refresh:** every HID report from the BLE remote during those 25 s (any key, incl. volume repeats) re-ran `bzs.c()` and pushed the expiry to *that press + 15 s* (T3). The field therefore never expired while the remote was being touched at least once per 15 s.
2. **Unregister suppression:** once CallProto's VOICE_COMMUNICATION session was tracked (`d` non-empty), even if the lease *had* expired, `bzl.e()` → `h(false)` is a **no-op** (§2.2 guard). The policy — and with it the REMOTE_SUBMIX connection — survives until the recording session itself is removed, at which point §2.3 runs: track pause, session close, and (field by then null) `h(false)` unregisters. "Closed on its own" = the call's recording session ended / was paused by the app, not any timer in the bridge. There is **no** code path in the bridge that closes a live, session-backed registration on a timer.

---

## 3. MICMANAGER — absence confirmed, line closed

Verified once, 22 Dec 2026, read-only:
- `adb shell pm path com.tcl.micmanager` → **no output, exit code 1** (package not installed).
- `adb shell getprop odm.tcl.micmanager.enable` → **empty** (property absent).
- `pm list packages | grep -i mic` → no micmanager (no mic-related package at all).
- `logcat -d | grep -ci micmanager` → **0**.

`com.tcl.micmanager` is **absent on this TV** by every check. Documented and closed per brief — not chased further.

---

## 4. AUDIO POLICY — the built-in mic declaration (from the pulled XMLs)

Files: `audio_policy_configuration.xml` (primary module, halVersion 3.0), `r_submix_audio_policy_configuration.xml` (module `r_submix`, halVersion 2.0), `tcl_audio_policy_configuration.xml` (module `tcl` — output only: one 44.1 kHz PCM_16 mixPort to an `AUDIO_DEVICE_OUT_TELEPHONY_TX` device; **no input anything**), `audio_policy_engine_product_strategies.xml` (stock AOSP **output** product strategies — PHONE/SONIFICATION/ACCESSIBILITY/…; it contains no input-device selection and no reference to the built-in mic).

### 4.1 How the built-in mic is declared (primary module)

```xml
<attachedDevices>
    <item>Speaker</item>
    <item>Built-In Mic</item>
    <item>Echo Reference</item>
</attachedDevices>
…
<mixPort name="built-in mic" role="sink">
    <profile name="" format="AUDIO_FORMAT_PCM_32_BIT"
        samplingRates="16000"
        channelMasks="AUDIO_CHANNEL_IN_STEREO"/>
</mixPort>
<mixPort name="echo reference" role="sink">
    <profile name="echo_reference" format="AUDIO_FORMAT_PCM_32_BIT"
        samplingRates="16000"
        channelMasks="AUDIO_CHANNEL_IN_STEREO"/>
</mixPort>
…
<devicePort tagName="Built-In Mic" role="source" type="AUDIO_DEVICE_IN_BUILTIN_MIC">
    <profile name="" format="AUDIO_FORMAT_PCM_32_BIT"
        samplingRates="16000"
        channelMasks="AUDIO_CHANNEL_IN_STEREO"/>
</devicePort>
<devicePort tagName="Echo Reference" role="source" type="AUDIO_DEVICE_IN_ECHO_REFERENCE">
    <profile name="echo_reference" format="AUDIO_FORMAT_PCM_32_BIT"
        samplingRates="16000"
        channelMasks="AUDIO_CHANNEL_IN_STEREO"/>
</devicePort>
…
<route type="mix" sink="built-in mic" sources="Built-In Mic"/>
<route type="mix" sink="echo reference" sources="Echo Reference"/>
<route type="mix" sink="primary input" sources="Wired Headset Mic"/>
```

(The `address="bottom"` seen in v0.11 came from the live `dumpsys media.audio_policy` device dump, not from this XML — the XML devicePort carries **no address attribute**.)

### 4.2 What is unusual vs a normal capture path

1. **Single fixed profile:** PCM_32_BIT, **16000 Hz only, IN_STEREO only** — on both the devicePort and its mixPort. No 8/44.1/48 kHz, no mono, no 16-bit. A normal capture device (compare "primary input": PCM_16_BIT, 8000–48000 Hz, MONO/STEREO/FRONT_BACK) offers a rate/format ladder; this offers exactly one DSP-shaped tap.
2. **Dedicated, exclusive routing:** the Built-In Mic appears in exactly **one** route in the entire policy set — `sink="built-in mic" sources="Built-In Mic"` — and the generic `"primary input"` mixPort's only source is `Wired Headset Mic`. There is no route by which the built-in mic can feed the primary input mixPort, and no other mixPort can source it. Whatever an app gets from the built-in mic comes through this one 16 kHz/32-bit/stereo sink, full stop.
3. **A twin echo-reference port** with the identical profile (named profile `echo_reference`) exists solely alongside it — the signature of a voice-DSP/AEC feed pair, not a general-purpose microphone.
4. **Nothing else references it:** no other module (tcl, r_submix, a2dp_in, usb, mvs — per the include list) declares a route or mixPort touching `Built-In Mic` / `AUDIO_DEVICE_IN_BUILTIN_MIC`, and the engine strategies file never selects input devices.

### 4.3 REMOTE_SUBMIX declaration

Stock AOSP `r_submix` module, halVersion 2.0, included via `<xi:include href="r_submix_audio_policy_configuration.xml"/>`:
- attachedDevice: `Remote Submix In` only.
- mixPorts: `r_submix output` (source) and `r_submix input` (sink), both **PCM_16_BIT / 48000 Hz / stereo** — matching the bridge mix format in §1.1 (48 kHz PCM_16) exactly.
- devicePorts: `Remote Submix Out` (`AUDIO_DEVICE_OUT_REMOTE_SUBMIX`, sink) and `Remote Submix In` (`AUDIO_DEVICE_IN_REMOTE_SUBMIX`, source), same single profile.
- routes: `Remote Submix Out ← r_submix output`; `r_submix input ← Remote Submix In`.
- **The static policy declares the ports/devices only.** The `…:ap:3mixr:0` REMOTE_SUBMIX *device instance* that appears during an opening is created dynamically by the ad-hoc policy registration (§1.1) — it is in no XML, which is why the idle policy dump (v0.11) shows the module present but no device connected.

---

## 5. Testable conditions → matrix factors

Every condition below is stated in code above and is observable/testable from an app or a controlled remote action. (RE-1…RE-3 are the highest-value: they are *manufacturable* triggers.)

- **RE-1 — Protocol KEY_INJECT lease refresh:** a paired Android TV Remote protocol client that declared the VOICE feature sends any `KEY_INJECT` → `bzs.c(EmoteDevice)` fires (T5) and the field is set/refreshed for 15 s. Test: start a VOICE_COMMUNICATION recording within 15 s of a protocol key injection (no voice session opened) → bridge should register. Also testable as a *sustainer*: KEY_INJECT every <15 s should keep the field alive indefinitely.
- **RE-2 — Protocol VOICE-feature gain:** a protocol client whose feature-state change adds the VOICE bit (8) → `bzs.c` fires once (T4); removing the bit clears the field **immediately** (D2), not after 15 s. Test both edges.
- **RE-3 — BLE HID lease refresh (any key):** any non-pointer HID report from the paired BLE remote — explicitly including **volume keys and D-pad** — fires `bzs.c(BLE device)` (T3). Test: single volume press on the physical remote, then start recording ≤15 s later (expect open) vs ≥16 s later (expect closed). This is the cleanest timing test of the 15,000 ms constant.
- **RE-4 — BLE voice-ctl bytes:** ctl byte `7` ("DPAD_OK_PRESSED", T1) and byte `8` ("ASSISTANT_PRESSED", T2) on the voice-ctl characteristic each fire `bzs.c` independently of the HID path.
- **RE-5 — Connection alone is a null condition:** BLE GATT connect / protocol connect with VOICE feature but no key, no ctl byte, no feature *change* → only `onDeviceConnected` (counter). Expect: recording started after a fresh connect with zero further remote activity stays closed. (Negative control for RE-1/RE-3.)
- **RE-6 — Protocol volume is a null condition:** `SET_VOLUME_LEVEL`/`ADJUST_VOLUME_LEVEL` from a protocol remote never fire `bzs.c`. Expect closed. (Negative control distinguishing BLE-volume (RE-3, opens) from protocol-volume (never opens) — a sharp, falsifiable contrast.)
- **RE-7 — Lease expiry mid-recording does not close an open bridge:** if the field expires while a VOICE_COMMUNICATION session is tracked, `h()` no-ops (§2.2); the bridge persists until the session is removed (§2.3). Test: trigger RE-3, start recording, touch nothing for 60 s → expect samples continue past the 15 s mark; then stop the recording → policy unregisters (AudioService log) only then.
- **RE-8 — Source filter:** recordings with `clientAudioSource != 6` (e.g. MIC=1, CAMCORDER=5) never engage the bridge even inside a live lease (`bzk.b`). Test inside an RE-3 window with a MIC-source recorder → expect no registration.
- **RE-9 — Disconnect kills the live session, not just the lease:** BLE disconnect (or protocol disconnect) while bridged → `bzl.c` with `l == device` → `a(true)`: sessions cleared + `h(true)` immediate unregister (T-3/D3), vs lease expiry's deferred behaviour (RE-7). Test by disconnecting the remote mid-recording.
- **RE-10 — Track PLAYING requires device audio:** registration alone doesn't move samples; the bridge track plays only after the device pushes ≥1,778 cumulative bytes (`bzn.e`) through the sink. A trigger that sets the field but whose device never starts an audio session (e.g. RE-3's HID press — the BLE `cat.b()` path runs `cbl.a(...)` = startMicSession on the remote) — observe whether the *remote* opening its mic is what supplies those bytes, i.e. whether RE-3 alone produces PLAYING or only registration.

---

*Sources: jadx 1.5.1 decompilation + dexdump disassembly of the pulled `com.google.android.tv.remote.service` base.apk (7.1.1035172387), both in `~/workspace/tv-intercom/re/`; pulled `/vendor/etc` policy XMLs in the same folder; v0.11 forensics (`~/workspace/tv-intercom/v011-forensics.md`) for the live-log correlations. No TV state was changed.*
