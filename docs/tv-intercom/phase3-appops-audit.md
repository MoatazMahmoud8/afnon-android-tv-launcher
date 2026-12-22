# Phase 3 — CleanYourTV remainder checks (22 Dec 2026, ~23:58 AEST)

## 1. AppOpsDisclosureService grep (success vs failure windows)
Searched `proto/phase2-live.log`, `proto/campaign2-live.log`, `proto/remote-press-test.log`:
**0 occurrences** of `AppOpsDisclosureService` in any log — the CleanYourTV
broken-state signature ("com.google.android.katniss doesn't have access to
the on-remote mic") never appears on this set, in success or failure windows.
The sensor-privacy gate shows no denial evidence here.

## 2. AppOps RECORD_AUDIO history audit (`dumpsys appops --op RECORD_AUDIO`)
Only **6 packages** have any RECORD_AUDIO op state; **10 actual Access events**
in total history. Packages with real Access events:

| Package | Access evidence |
|---|---|
| com.google.android.apps.tv.launcherx | 2026-12-18, via TTS proxy |
| com.android.vending | 2026-12-18, via TTS proxy |
| com.google.android.katniss | 2026-12-22 22:57:17 (+2.0 s) and 22:57:39 (+1.9 s) — the "Hey Google" test era |
| com.google.android.tts | 2026-12-18 / 12-22 15:58 |
| org.smarttube.stable | 2026-12-22 15:58, via TTS proxy |
| **com.jsm.callproto** | **2026-12-22 23:57:58 [top-s] duration 24.9 s (the source-7 control run); 22:50:29 [fgsvc-s] 889 ms (inside the success-#2 call); 20:25:16 [cch-s] 3 ms; one Reject 15:58:02** |

Verdicts:
- **CallProto's recording attempts DO register in AppOps as actual accesses** —
  its silence was never an app-op denial; the op was granted and the access
  recorded even in miss windows.
- `com.google.android.tv.remote.service` has **no** RECORD_AUDIO accesses —
  consistent with the RE findings: it never records via AudioRecord; it
  receives audio over the BLE/protocol voice path and re-injects it via the
  REMOTE_SUBMIX policy.
