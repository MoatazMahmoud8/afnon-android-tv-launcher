# PLACEMENT TEST — the day a real spare device goes at the TV

**Purpose:** prove the last thing the prototype tests could not — a real
phone/tablet microphone capturing the actual room at speech level. The
whole wire path (TV app v0.12-mic + mic app + gating) is already proven
with a simulated endpoint and with the mic APK itself; only the physical
capture quality in the real room remains.

## Kit

- The spare Android phone/tablet (charged, Wi-Fi on the home network).
- Its charger + cable — the device stays plugged in permanently.
- The mic APK: `proto/mic/callprotomic.apk` (already built + signed with
  the prototype keystore).

## Install + pair (once)

1. Install the APK on the spare device (sideload; allow installs from
   the file manager if asked). Open **مايك الأوضة**.
2. Allow the microphone permission when asked.
3. First run shows two fields: TV IP (the TV's address on the home
   network — shown on the TV's CallProto waiting screen) and the
   pairing key (also on the TV screen, «رمز الاقتران»). Type both,
   tap **اقتران**. The fields disappear and never come back — pairing
   is permanent, exactly like Mo's phone app.
4. The screen should settle on **متصل — واقف** (dark green). If it says
   the key changed, re-check the key on the TV screen and re-enter it.

## Placement

- On the TV stand / unit, next to the TV — not behind it.
- The device's mic edge facing INTO the room, toward where the kids sit.
- Roughly 1–3 m from the kids' usual seats; not right against a speaker,
  not inside a closed cabinet.
- Plugged into power (USB charger) — it must never die mid-evening.
- Screen can face the wall if the glow bothers anyone; the app keeps
  working. (For this test, keep the screen visible — you need the meter.)

## The 60-second test call

1. **Before the call:** mic app shows متصل — واقف. Clap once near the
   device — nothing should happen yet (it is NOT streaming; the meter
   stays at 0). That is correct: it only streams during a call.
2. From Mo's phone, start a call as usual («اتصال بالتلفزيون»). Stay
   silent for the first seconds (listen state).
3. **Watch the mic app:** within ~2 s its screen must turn **RED —
   بيبث دلوقتي**. Have someone at the TV talk normally from the kids'
   seats for ~20 s.
   - Level meter: normal speech should peak in the healthy middle —
     roughly 2,000–15,000. Occasional higher peaks are fine; pinned at
     32767 constantly = too close / too loud; never above ~500 =
     too far or the mic edge is covered.
   - On Mo's phone: the room must be clearly audible.
4. **Talk window:** Mo speaks a sentence. Check BOTH:
   - His voice comes out of the TV speakers as before.
   - The mic app screen leaves the red state while he speaks (the TV
     stops the room stream in talk windows) — and Mo does NOT hear his
     own voice echo back on his phone.
5. Mo stops talking → mic app goes red again → room audible again.
6. End the call from the phone. Mic app returns to متصل — واقف.

## Pass / fail

PASS = all of: red streaming state during listen windows only; room
speech clear on the phone at 1–3 m; meter peaks healthy (not pinned,
not dead); Mo's voice on the TV speakers with no echo of himself;
mic app reconnects by itself if Wi-Fi is toggled off/on once.

FAIL examples + first move:
- Meter dead during a red window → check the device's mic permission
  and that nothing covers the mic edge; move the device closer.
- Meter pinned → move it 0.5 m further from the seats / off the speaker.
- Echo of Mo's voice → should be impossible by design (talk windows
  never stream); if heard, note the exact moment and stop — report it.
- App shows غير متصل → check Wi-Fi + that the TV IP hasn't changed.

## Roll back

- Remove the endpoint: uninstall **مايك الأوضة** from the spare device.
  Nothing else changes — with no endpoint connected the TV app behaves
  exactly as it did before (STATE shows room=off).
- The TV app change (v0.12-mic) is backward-compatible: the 8901
  listener simply sits idle, and calls run the original recorder path.
  No TV-side rollback is needed; if ever wanted, reinstall the previous
  TV APK with `adb install -r`.
