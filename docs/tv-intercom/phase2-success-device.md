# Phase 2 — Which input device actually delivered the audio in the two mic-gate successes?

Desk-only log forensics, 22 Dec 2026 evening (AEST). No TV contact, no ADB.
Primary source: `proto/remote-press-test.log`. Device enumeration source:
`proto/campaign-arm1.log`. Client-side source: `proto/harness/silent-session-5.log`.
Context: `campaign2-forensics.md` (it does **not** name a delivering device for
either window — it establishes the AudioBridgeX registration / submix-track
correlation, which is a different question from the one answered here).

---

## ANSWER — both successes: the REMOTE_SUBMIX input device, NOT the built-in mic

| | Success #1 — 21:56 | Success #2 — 22:51 |
|---|---|---|
| Delivering device (framework) | **REMOTE_SUBMIX — type 25, id 16, address `0`, product name `Smart TV`** | **same device** |
| Delivering device (HAL) | `rtk_r_submix` input stream, address **`1204128379:ap:14mixr:0`** | `rtk_r_submix` input stream, address **`1204128379:ap:15mixr:0`** |
| CallProto recorder after migration | client port **4414** on input **4413** | client port **4888** on input **4887** |
| Live period on that device | 21:56:51.754 (GATE OPEN) → 21:57:05.547 (first `peak=1`) | 22:51:08.441 (GATE OPEN) → 22:51:39.483 (first `peak=1`) |

**Difference between the two successes: none in device identity.** Same type,
id, framework address and product name. Only the per-registration HAL instance
address differs (`ap:14mixr:0` vs `ap:15mixr:0` — the mix counter increments per
AudioBridgeX registration), plus the recorder's port IDs and how long the
remote service's submix track kept playing (~12.3 s vs exactly 30.0 s, per
`campaign2-forensics.md` Q2/Q3).

Note on product names: the raw enumeration on this TV reports the product name
as **`Smart TV` for every input device** — the devices are distinguished only
by type / id / address. ("Built-In Mic" is the descriptive name used in the
project docs, not the reported product string.)

```
12-22 20:10:16.308 15663 15685 I CallProto: SWEEP DEV [0] type=15 name=Smart TV addr=bottom id=12
12-22 20:10:16.308 15663 15685 I CallProto: SWEEP DEV [1] type=25 name=Smart TV addr=0 id=16
```
(`proto/campaign-arm1.log` — dev[0] = built-in mic, dev[1] = remote submix.)

---

## Why the obvious line is NOT the answer

At MIC_ON, CallProto logs its recorder's routed device as the built-in mic in
**both successes — and in every one of the 119 miss windows too** (all 155
`EXEC MIC_ON` lines that evening are identical). It is a creation-time snapshot
taken before `startRecording()` (`CallService.execMicOn()`), so it cannot be
what distinguishes success, and it is not the device that delivered the live
audio:

```
12-22 21:56:51.147 I/CallProto(21512): EXEC MIC_ON recorder state=1 routed=Smart TV/15
12-22 22:51:07.991 I/CallProto(21512): EXEC MIC_ON recorder state=1 routed=Smart TV/15
```
(`routed=Smart TV/15` = product `Smart TV` / type 15 = the built-in mic,
id 12, address `bottom`.) The harness STATE lines likewise show
`routed=none` throughout success #2 — they report the *output track's* routed
device, which is null in listen state, not the recorder's input.

## Evidence chain (identical in both windows)

### 1. The recorder starts on the built-in mic (HAL ground truth)

```
#1  12-22 21:56:51.134 D/AudioHw (  386): openInputStream: flags=0x0, dev=0x80000004, fmt:3, sr:16000 chMsk:0xc, src=6
#1  12-22 21:56:51.134 I/AudioHw (  386): [000004aa][builtinmic] create audio stream: device=0x80000004 (AUDIO_DEVICE_IN_BUILTIN_MIC), format=0x00000003 (AUDIO_FORMAT_PCM_32_BIT), channel=0x0000000c (), rate=16000
#1  12-22 21:56:51.153 I/rtk_audio_hw_patch(  386): port: id:12, role:1, type:1, config_mask:7, sample_rate:16000, channel_mask:0xc, format:0x3, gain.index:0
#1  12-22 21:56:51.153 I/rtk_audio_hw_patch(  386): source[0]: port type:AUDIO_PORT_TYPE_DEVICE: device:0x80000004,address:bottom

#2  12-22 22:51:07.972 D/AudioHw (  386): openInputStream: flags=0x0, dev=0x80000004, fmt:3, sr:16000 chMsk:0xc, src=6
#2  12-22 22:51:07.972 I/AudioHw (  386): [0000050d][builtinmic] create audio stream: device=0x80000004 (AUDIO_DEVICE_IN_BUILTIN_MIC), format=0x00000003 (AUDIO_FORMAT_PCM_32_BIT), channel=0x0000000c (), rate=16000
#2  12-22 22:51:07.997 I/rtk_audio_hw_patch(  386): source[0]: port type:AUDIO_PORT_TYPE_DEVICE: device:0x80000004,address:bottom
```
Patch source port **id 12** = the built-in mic's AudioDeviceInfo id;
policy had selected it explicitly, BT mic absent:
`getForceDevice, inputSource=6, device=80000004 availableDevices is {type:0x80000004,@:bottom;type:0x80000100,@:0;type:0x84000000,@:;type:0x90000000,@:}` preceded by `use ble mic or built-in mic` / `getBTMicConnectedState: BT mic is not connected` (both windows).

### 2. AudioBridgeX registration creates the submix input device

```
#1  12-22 21:56:51.167 I/AtvRemote.AudioBridgeX( 1402): Ad hoc audio policy is being registered
#1  12-22 21:56:51.171 D/APM_AudioPolicyMix(  807): registerMix(): adding mix for dev=0x80000100 addr=1204128379:ap:14mixr:0
#2  12-22 22:51:08.020 I/AtvRemote.AudioBridgeX( 1402): Ad hoc audio policy is being registered
#2  12-22 22:51:08.021 D/APM_AudioPolicyMix(  807): registerMix(): adding mix for dev=0x80000100 addr=1204128379:ap:15mixr:0
```
`0x80000100` = `AUDIO_DEVICE_IN_REMOTE_SUBMIX` (framework type 25 / id 16 / addr `0`).

### 3. CallProto's recorder is torn down and recreated on a new input

```
#1  12-22 21:56:51.589 W/APM::AudioInputDescriptor(  807): close client with port ID 4403 still active on input 4402
#1  12-22 21:56:51.591 W/AudioRecord(21512): restoreRecord_l(4403): dead IAudioRecord, creating a new one from obtainBuffer()
#2  12-22 22:51:08.264 W/APM::AudioInputDescriptor(  807): close client with port ID 4877 still active on input 4876
#2  12-22 22:51:08.276 W/AudioRecord(21512): restoreRecord_l(4877): dead IAudioRecord, creating a new one from obtainBuffer()
```
The recreated recorders are the ones later seen dying at each closing —
port **4414 / input 4413** (#1, at 21:57:04.092/.107) and port **4888 /
input 4887** (#2, at 22:51:38.479/.482). (This corrects a loose reading of
the forensics doc: the `restoreRecord_l` signature occurs at the *opening*
migration as well as at the closing, in both windows.)

### 4. The built-in HAL stream closes; the submix input stream is what opens

```
#1  12-22 21:56:51.657 I/AudioHw (  386): [000004aa][builtinmic] close audio stream: device=0x80000004 (AUDIO_DEVICE_IN_BUILTIN_MIC), format=0x00000003 (AUDIO_FORMAT_PCM_32_BIT), channel=0x0000000c (), rate=16000
#1  12-22 21:56:51.679 D/rtk_r_submix(  386): adev_open_input_stream(addr=1204128379:ap:14mixr:0)
#1  12-22 21:56:51.754 I/CallProto(21512): GATE OPEN latency=588ms (from MIC_ON) via=peak range=7294 peak=4683 window=57 recoveries=0

#2  12-22 22:51:08.338 I/AudioHw (  386): [0000050d][builtinmic] close audio stream: device=0x80000004 (AUDIO_DEVICE_IN_BUILTIN_MIC), format=0x00000003 (AUDIO_FORMAT_PCM_32_BIT), channel=0x0000000c (), rate=16000
#2  12-22 22:51:08.362 D/rtk_r_submix(  386): adev_open_input_stream(addr=1204128379:ap:15mixr:0)
#2  12-22 22:51:08.441 I/CallProto(21512): GATE OPEN latency=439ms (from MIC_ON) via=peak range=30142 peak=23830 window=155 recoveries=0
```
(Each window shows two submix input opens ~90–110 ms apart — 51.574→51.679
and 08.254→08.362; the first closes immediately, the second stays open for
the whole live period. Both are the same device/address.)
GATE OPEN follows the submix input open by **75 ms (#1)** and **79 ms (#2)**,
and the built-in close by 97 ms / 103 ms.

### 5. During the live period, the submix input is the ONLY input stream in the system

Exhaustive inventory of input-stream opens from MIC_ON to mic death — there
are no others in either window (verified by grep over the full raw log):

- #1: builtin open 21:56:51.134 → submix opens 51.574 / 51.679 → **next input
  open of any kind is the built-in reopening at 21:57:04.162, at the death.**
  Zero input opens between 21:56:52 and 21:57:03 while CallProto logged live
  samples every second (`MIC peak=23085 rms=2533` … `peak=24560 rms=1864`).
- #2: builtin open 22:51:07.972 → submix opens 08.254 / 08.362 → **next input
  open is the built-in reopening at 22:51:38.512, at the death**, while
  CallProto logged live samples (`MIC peak=23830 rms=2279` … incl. the speech
  bursts at 22:51:18–20).

Contrast — a miss window (n=55, 21:56:28): the builtin stream opens at
21:56:28.260 and stays open until call teardown (close at 21:56:33.275);
no registration, no migration, `peak=1 rms=0` throughout.

### 6. At each closing, the swap runs in reverse

```
#1  12-22 21:57:04.107 W/AudioRecord(21512): restoreRecord_l(4414): dead IAudioRecord, creating a new one from obtainBuffer()
#1  12-22 21:57:04.129 D/rtk_r_submix(  386): adev_close_input_stream()
#1  12-22 21:57:04.162 D/AudioHw (  386): openInputStream: flags=0x0, dev=0x80000004, fmt:3, sr:16000 chMsk:0xc, src=6
#2  12-22 22:51:38.482 W/AudioRecord(21512): restoreRecord_l(4888): dead IAudioRecord, creating a new one from obtainBuffer()
#2  12-22 22:51:38.500 D/rtk_r_submix(  386): adev_close_input_stream()
#2  12-22 22:51:38.512 D/AudioHw (  386): openInputStream: flags=0x0, dev=0x80000004, fmt:3, sr:16000 chMsk:0xc, src=6
```
The recorder falls back onto the built-in mic — and is silent again
(`peak=1 rms=0` from 21:57:05.547 / 22:51:39.483).

---

## Caveats (what the logs do NOT record)

- **No single line literally binds the recreated client port to the submix
  device.** There are **zero** `setInputDevice` lines in the entire
  167 MB log, and no `AudioRecordingConfiguration` dump in either window
  (searched explicitly). The attribution above rests on: (a) the recorder's
  documented death-and-recreation at exactly the transition, in both
  windows and in both directions; (b) the exhaustive stream inventory —
  during the live periods the submix input stream is the only input stream
  open anywhere in the HAL, and the built-in stream demonstrably does not
  exist. There is no other candidate device in the log.
- This answers which **device delivered the samples to CallProto**: the
  remote-submix input fed by the remote service's (`tv.remote.service`,
  pid 1402) playing AudioTrack. What physical source fed that submix pipe
  upstream is a separate question and is not settled by these lines.
- Secondary logs add nothing for these windows: `from-abdo-session.log`
  starts at 21:59:16 (after #1) and `campaign2-live.log` at 22:54:26
  (after #2's opening); both were checked.
