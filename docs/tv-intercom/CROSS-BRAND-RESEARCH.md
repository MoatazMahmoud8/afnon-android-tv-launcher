# Cross-Brand Research — Built-in TV Microphones: who may use them, and how they are gated

**Commissioned by:** Mo, 22 Dec 2026 (23:14) · **Compiled by:** عبدو's cross-brand research team (5 parallel desk-research agents) · **Desk research only — no device was touched.**

## Our problem (the reason for this research)

Our TCL Google TV (Android TV 12, Realtek platform) has a built-in far-field microphone. Our own app — an ordinary third-party app holding `RECORD_AUDIO` — receives pure digital silence from that mic almost all the time. Forensically we established that apps capture real audio only in rare moments when Google's `com.google.android.tv.remote.service` component **AudioBridgeX** registers an ad-hoc audio policy and its REMOTE_SUBMIX track plays; that registration historically followed physical remote activity (a held VOLUME+ ramp worked twice). This report looks for anything transferable from every other major TV brand/platform: a documented setting, a switch, a system property, a developer report, or a workaround.

**Legend:** DOCUMENTED FACT = stated in the cited source. INFERENCE = our reading of the sources, labelled as such. Every claim carries its source URL.

## Headline findings

1. **No major brand publishes any route for an ordinary third-party app to capture the TV's built-in far-field mic.** On every platform that has one, the array is documented only as the voice-assistant path (Google Assistant, Alexa, Bixby, Siri, Hey VIDAA). Fire OS goes furthest: `RECORD_AUDIO` is on Amazon's "should not use" list for Fire TV apps and is silently denied without a dialog on at least one device.
2. **Two published exceptions exist on the Google TV stack, and both matter to us:**
   - A third-party app (Home Assistant) demonstrably captured a **Sony** TV's built-in mic via plain `AudioRecord` source `MIC`, even though the TV does not declare `android.hardware.microphone` — https://github.com/home-assistant/android/issues/8161
   - An open-source app (**LocalEar**) continuously captures a **TCL** TV's built-in mic (TCL 65M8L Pro, Android 14) — but the signal is only ≈ −70 dBFS and needs large automatic gain — https://github.com/impascab/localear
3. **The AudioBridgeX mechanism is publicly documented exactly once outside our own logs** — on a Xiaomi TV, where it registers when the Bluetooth remote *wakes from sleep on any button press*, not on a mic press specifically — https://github.com/Stremio/stremio-bugs/issues/3044
4. **Every far-field brand uses the same two-gate pattern:** a physical mic switch on the TV (Panasonic's and Amazon's explicitly disconnect mic power) **plus** a software hands-free toggle. All are documented only as gating the assistant path; none is documented to open or block app capture.

---

## 1. Sony (Google TV / Android TV)

**1.1 Built-in far-field mic — yes.** Sony publishes a Help Guide page "Using the built-in MIC on the TV" for BRAVIA 9 / 8 / 8 II / 7 / 5 / A95L and others: face the TV and say "Hey Google", no remote press required. "The built-in MIC location is near the voice function LED," at the bottom of the TV. Availability varies by region/country/language. https://helpguide.sony.net/tv/musltn1/v1/en-003/contents/TP1001675560.html · 2021 far-field models listed: X94J, X95J, A84J, A90J, Z9J. https://www.whathifi.com/features/entertainment-you-love-with-a-little-help-from-google-tv-on-the-latest-sony-bravia-tvs

**1.2 Assistant-only or app capture? — App capture PROVEN on at least one model (strongest transferable evidence in this report).** Home Assistant Android issue #8161, Sony BRAVIA XR-65A80K (Android 10): the app heard its wake word "through the TV's built-in microphone", and "Saying the wake word a second time… does start recording, and the request then works end to end. So the microphone works." Crucially: "`adb shell pm list features` lists only `android.hardware.audio.output` from the audio/mic group, **yet `AudioRecord` with source `MIC` works**." Caveats from the same issue: the app's own bug was gating on `PackageManager.FEATURE_MICROPHONE` (the reporter's suggested fix: check `AudioManager.getDevices(GET_DEVICES_INPUTS)` instead), and the reproduction steps include granting mic permission **and making the app the system assistant** (`voice_interaction_service` + ASSISTANT role) — the wake-word engine, however, is described as hearing via the built-in mic before that gate. https://github.com/home-assistant/android/issues/8161
Sony's own documentation frames the mic only as an Assistant feature and says nothing about third-party access; no Sony statement was found saying apps are blocked. https://helpguide.sony.net/tv/musltn1/v1/en-003/contents/TP1001675560.html

**1.3 Switches/settings.** Physical built-in MIC switch on switch-models (bottom of TV, slide toward the tactile dot; "By default, the Mic switch is set to off" per a BRAVIA 7 retail summary); after switching on, setup still requires pressing the remote's MIC/Assistant button on some models. Software path: Settings → Privacy → Voice assistant → enable **Voice control** and **Hands-free mic**; software-only models use Settings → System → Google Assistant → "Ok Google" detection. **Built-in MIC sensitivity** lives at Settings → System; Sony documents it only as reducing unintended responses. None of these is documented to affect third-party capture. https://helpguide.sony.net/tv/musltn1/v1/en-003/contents/TP1001675560.html ; https://helpguide.sony.net/tv/naep2/v1/en/contents/TP1002006246.html ; https://www.crutchfield.com/p_158K75XR70/Sony-BRAVIA-7-K75XR70-75-in.html

**1.4 Silence reports.** No Sony-specific report found of a third-party app receiving digital silence from a Sony **built-in** mic, and no Sony-specific fix.

**1.5 AudioBridgeX on Sony.** No Sony-specific publication mentions AudioBridgeX or REMOTE_SUBMIX. Debloat references list `com.google.android.tv.remote.service` on BRAVIA models only generically. https://tvdebloat.com/devices/sony-xbr-x900e/

---

## 2. Philips (Google TV / Android TV)

**Brand split (documented fact):** North-American Philips TVs are made by **Funai**; European/global models by **TP Vision**. Their mic hardware differs completely.

**2.1 Built-in far-field mic.** Funai models — yes: 5800 series (50PFL5806/F7) leaflet headline "Hands Free Android TV with Built-in far-field microphones", "Integrated far-field, echo-cancelling microphones"; the manual labels "Far Field Mic" and "Mic switch" on the TV's bottom. The 6000-series kitchen TV (24PFL6704/F7) likewise. https://www.documents.philips.com/assets/20230824/cd8f7242fd8042bf97bdb06800491d36.pdf ; https://www.manualowl.com/m/Phillips/50PFL5806/Manual/643668?page=12
TP Vision Google TV models — generally **no chassis mic at all**: e.g. OLED808's official product sheet says "Voice recognition sensor available: No", voice control is "RC with Mic." only; the same pattern holds across OLED806/859/720 and PUT lines. https://optoutof.com/tv/philips/oled808-2023/

**2.2 App capture.** No published evidence — for Funai or TP Vision models — of a third-party app capturing a Philips built-in mic, nor any official statement allowing or blocking it. All documentation frames the mic solely as Google Assistant input. https://www.documents.philips.com/assets/20230824/cd8f7242fd8042bf97bdb06800491d36.pdf

**2.3 Switches/settings.** Funai 5806: slide the mic switch (bottom-center) to off and four LEDs turn solid orange; the leaflet describes it as disabling "the Google Assistant from listen mode". 6704: front "Mic Off" button plus Settings → enable "OK Google detection". No sensitivity setting found. TP Vision models document no built-in-mic switch or toggle (remote push-to-talk only, mic active ~10 s). https://www.manualslib.com/manual/2418695/Philips-5806-Series.html?page=6 ; https://tv-sound-monitors.philips.com/s/article/How-to-use-the-voice-search-function-on-a-Philips-remote-control-1712917751036?language=en_US

**2.4 Silence reports.** None found for a Philips built-in mic.

**2.5 AudioBridgeX on Philips.** Nothing Philips-specific published. (One adjacent report documents a Philips Google TV *remote's* mic audio being received directly over BLE in Home Assistant — a remote-mic protocol report, not a TV mic or submix report.) https://github.com/sabaatworld/ha-bt-remote-voice/issues/2

---

## 3. Samsung (Tizen)

**3.1 Built-in far-field mic — yes, tier-dependent.** Samsung: "Q8F and above support far-field mics. Q7F and above support TV remotes." Its mic-switch support page lists TV-mic hardware across QN8**C/QN9**C/Q7*C/Q8*C/S8*C/S9*C and later generations incl. The Frame. https://www.samsung.com/nz/tvs/qled-tv/qn90f-75-inch-neo-qled-4k-mini-led-smart-tv-qa75qn90fasxnz/ ; https://www.samsung.com/us/support/troubleshoot/TSG10002200/

**3.2 Who can use it — assistants only; documented capture surfaces exclude the built-in mic.** Samsung's W3C/HTML5 reference lists `getUserMedia` as Partial with the **`audio` member of MediaStreamOptions explicitly NOT supported** — the standard web capture path is documented video-only. https://developer.samsung.com/smarttv/develop/api-references/w3chtml5-api-references.html
The Samsung Product **Microphone API** is only for "a microphone **connected to** the TV" (its own tutorial's use case is a USB karaoke mic); it offers `play()` (mic → TV speakers) and voice/silence events — no method returns raw PCM to the app. https://developer.samsung.com/smarttv/develop/api-references/samsung-product-api-references/microphone-api.html
What apps get instead is recognised **commands/text only**: Tizen VoiceControl ("recognizes the sound data… and sends the result as a predefined command") and Samsung VoiceInteraction (assistant calls app callbacks; the app never sees audio). https://developer.samsung.com/smarttv/develop/api-references/tizen-web-device-api-references/voicecontrol-api.html ; https://developer.samsung.com/smarttv/develop/api-references/samsung-product-api-references/voiceinteraction-api.html
No Samsung document found states a third-party TV app can capture the built-in far-field mic.

**3.3 Switches/settings.** Physical mic on/off switch at the bottom/rear-bottom of the TV on the listed series — "If the microphone is turned off, all voice and sound features using the microphone are not available." Software: Voice (Hands-free) Wake-up on/off + wake-up sensitivity under Settings → … → Voice → Bixby Settings. https://www.samsung.com/us/support/troubleshoot/TSG10002200/ ; https://www.samsung.com/au/support/tv-audio-video/how-to-use-bixby-on-a-samsung-smart-tv/

**3.4 Silence/restriction reports.** Samsung Developer Forum (Sep 2024): a .NET app detecting a USB mic via `AudioManager.GetConnectedDevices()` with the microphone privilege set crashes in `AudioCapture.Prepare()`/`AsyncAudioCapture.Prepare()` with no error, on Tizen 6.0 and 6.5 — no workaround in thread. No published report of silence specifically from the built-in far-field mic, and no workaround for it. https://forum.developer.samsung.com/t/detail?id=16507-Audio-capture-with-USB-microphone-on-Tizen-TV

**3.5 Submix equivalent.** None documented. INFERENCE: on Tizen the mic audio plane terminates in Samsung's voice service / the connected-mic playback path; there is no documented app-facing submix to tap.

---

## 4. LG (webOS)

**4.1 Built-in far-field mic — yes.** LG OLED C2/G2 retail specs: "There is a built-in microphone on the TV and Magic Remote. Using the farfield microphone on the TV, you can simply say 'Hi LG'…" (range 9.84 ft); LG's spec sheet lists "Hands-free Voice Control: Yes". On the M3 the far-field mic sits in the Zero Connect Box. https://www.crutchfield.com/S-lcm0f8SrwIu/p_68983C2P/LG-83C2PUA.html ; https://content.abt.com/documents/160469/lg-tv-OLED42C2A-specs.pdf

**4.2 Who can use it — explicitly NOT ordinary apps (official LG forum statements).** LG developer-forum staff: "**Currently, getting media from camera and microphone devices connected to webOS TV is not allowed.**" Mic-permission prompts belong to "LG apps and LG partner apps [which] may have different specifications, but we do not disclose the details." https://forum.webostv.developer.lge.com/t/focus-restoration-after-mic-permissions/27445
Second thread: "On webOS TV 2024, **direct access to the microphone input from the remote is not available in a web app**. The TV manages voice input itself and typically provides **only the spoken words as text** to the application." https://forum.webostv.developer.lge.com/t/how-to-access-microphone-input-and-voice-recognition-on-webos-tv/28117
Third: for webOS TV, "**Currently, no APIs are provided for system-level voice control**" outside partner contracts. LG's current Luna API list for TV apps has an Audio API (volume only) and a Camera API deprecated from webOS TV 4.x–26; no mic-capture API is listed. https://forum.webostv.developer.lge.com/t/listen-subscribe-to-os-level-voice-assistant-inside-hosted-web-application/4812 ; https://webostv.developer.lge.com/develop/references/luna-service-introduction

**4.3 Switches/settings.** Physical microphone switch under the device must be On for hands-free control (LG e-guide). Software: Use Hands-free Voice Control, Set Sensitivity, wake-word choice under General → AI Service → Voice Recognition Settings; standby listening needs Always Ready / Quick Start+. Voice recognition is off by default and requires accepting the Voice Information Agreement (per LG's privacy statement as summarised in secondary coverage). https://kr.eguide.lgappstv.com/manual/w24_mr1/global/Contents/control/voicefarfield_k_u_b_e_c_a_t/enga/w24__control__voicefarfield_k_u_b_e_c_a_t__enga.html ; https://www.lg.com/uk/support/product-support/troubleshoot/help-library/cs-CT00008386-20155410117247/

**4.4 Reports/workarounds.** The documented failure mode on webOS is outright denial/no API, not a silent stream. The only demonstrated tap is privileged: homebrew (rooted) CleanYourTV reads 16 kHz mono from LG's `voiceinput` service socket and pauses LG's `voiceconductor` to avoid collision; it also documents that "On some TVs (the 65UR91, webOS 25…) **LG's service opens the microphone only while the mic button is held**." https://lasharor.github.io/cleanyourtv-WebOS/voice/

**4.5 Submix equivalent — the closest structural analogue to our TCL case.** webOS routes voice through privileged Luna services reverse-documented from a real TV: `com.webos.service.voiceinput.hidraw` (starts/stops mic streaming **from the remote**), `com.webos.service.voiceinput` (streams audio for recognition), `.preprocessor` (beamforming, trigger point), `.sound` (enumerates mic devices, streams mic audio, reports mic-switch status), and `com.webos.service.voiceconductor` (orchestration). The audio hand-off is a local Unix socket (`/var/voiceinput/voiceinput_remote1.soc`). None of these is in LG's public TV-app API list. https://ohmybahgosh.dev/luna-atlas/categories/input/ ; https://lasharor.github.io/cleanyourtv-WebOS/voice/
INFERENCE: same pattern as TCL — a privileged system service is the sole registered consumer of the mic and gates opening on a physical trigger; ordinary apps cannot tap it.

---

## 5. Hisense (Google TV + VIDAA)

**5.1 Built-in far-field mic — yes on both lines.** Google TV spec pages list "Far Field Mic/Hands Free: Yes" (U78QG, U68SG, U7SG, U88QG). VIDAA reviews (U8QAU, U7NAU/U8NAU) note at the bottom bezel "a microphone, and a mic on/off switch (for use with Hey VIDAA)"; the U7NAU has "dual mics on the TV (switchable)". Hisense **Roku** TVs have **no** built-in mic (manual states so verbatim). https://www.hisense.com/ca/en/tv/u78qg-series/hisense-85-mini-led-qled-ai-tv-165hz-google-tv ; https://im.com.au/av/hisense-u7nau-4k-mini-led-tv-value-without-compromise-av-review/ ; https://www.manualslib.com/manual/4030621/Hisense-Roku-Tv-43r6g.html?page=94

**5.2 App capture.** No Hisense document, developer report or app describes a third-party app capturing the built-in far-field mic; every official description frames it exclusively as the Google Assistant path (the U8QG manual's "Hands-free Voice Control" section is entirely about Assistant, gated on Google sign-in). VIDAA models are not Android, so `AudioRecord` does not exist there. https://manuals.plus/m/c9b368dfe2efd46cd34f8e197baeb4a2be08e90260309b1c73fa41bda9e48bf8_optim.pdf

**5.3 Switches/settings.** Two gates, both required: (1) physical switch on the bottom of the TV ("Switch the control button on the bottom of the TV to [on] to turn on the microphone"); (2) Settings → Accounts & Profiles → Google Assistant → **Hands-free Mic**. VIDAA: bottom-bezel switch (blue = on, red = off) plus Settings → System → Voice Service. "Screenless Mode" (Assistant with screen off) is "only for models with far-field Google Assistant". https://manuals.plus/m/c9b368dfe2efd46cd34f8e197baeb4a2be08e90260309b1c73fa41bda9e48bf8_optim.pdf ; https://www.manualowl.com/m/Hisense/85U7K/Manual/708874?page=20

**5.4 Silence reports.** Nothing published found for Hisense built-in mics.

**5.5 AudioBridgeX on Hisense.** Nothing published naming Hisense.

---

## 6. Xiaomi (Google TV / MiTV) — richest published evidence after TCL itself

**6.1 Built-in far-field mic — yes, extensively.** Mi TV 5X: "dedicated microphones for far-field voice control (up to 3 meters)… by simply saying 'OK Google'"; specs list "Far-Field Mics". Same on OLED Vision TV and the Google TV X Pro series ("Far-field mic | Hey Google"). https://www.mi.com/in/product/mi-tv-5x-series/faq/ ; https://www.mi.com/in/product/xiaomi-tv-x-pro-series/specs/

**6.2 App capture — split answer.** Built-in far-field array: no published evidence of any third-party app capturing it; all Xiaomi documentation describes it solely as the Assistant hands-free path. **Remote mic: third-party capture PROVEN.** Developer Sanju Sivalingam's Wall-E app on a Xiaomi TV: "The logs showed Google's voice search records it with a plain `AudioRecord`, 16 kHz mono, the same API any app can use. Xiaomi's audio driver reads the remote and passes it off as a wired headset mic. But the same logs had a line that checks if the app recording is Google's." He recorded a 5-second WAV with his own app and "heard myself. Good, my app can use the remote's mic." https://sanju.sh/tv-voice

**6.3 Switches/settings.** Physical switch at the bottom of the screen to mute the far-field microphone (Mi TV 5X, OLED Vision — Xiaomi FAQ and reviews agree; sliding switch just below the logo). https://www.mi.com/in/product/mi-tv-5x-series/faq/ ; https://www.gadgets360.com/tv/reviews/xiaomi-mi-tv-5x-55-inch-ultra-hd-led-smart-tv-review-price-in-india-2591185

**6.4 Silence reports and fixes — three distinct citable cases:**
- **(a) Bridge package disabled → AudioRecord records silence (Xiaomi TV Box S 3rd gen, Google TV 14).** CleanYourTV troubleshooting: `com.google.android.katniss` is the Assistant and `com.google.android.tv.remote.service` "is the Google TV bridge for the physical remote, which carries the remote's Bluetooth microphone. With both disabled the button does nothing. With only `katniss` back the Assistant opens, takes `AudioRecord` (`inputSource 6`, VOICE_RECOGNITION) and records silence, because the audio never leaves the remote." **Fix: `pm enable` on BOTH packages** (one per command) "restores the button without a reboot". Diagnostic: `dumpsys package … | grep enabled` (`enabled=3` = disabled); "a session that opens and closes with no recognition is the missing bridge, not a broken Assistant." https://git.hancloud.top:8443/repo_clone/cleanyourtv/src/branch/bot-v4-context/docs/TROUBLESHOOTING.md — independently restated at https://tvdebloat.com/devices/xiaomi-mitv-afmu0/
- **(b) "Mic opens but sends nothing" right after Google releases the mic (Wall-E, remote mic).** Verbatim: "Right after Google lets go of the remote's mic, the mic sometimes opens but sends nothing. My code waited forever for sound." **Fix that worked: non-blocking reads; if nothing arrives in 1.5 s, close the mic and open it again.** Also: dismissing Google's overlay too early left Google listening in the background — fixed by pressing Back until Google's windows stayed gone 0.5 s. https://sanju.sh/tv-voice
- **(c) Assistant-key gating:** "On Android TV the system handles the assistant key itself, before accessibility services get a look… only an app that came with the TV can be that assistant. A normal app like mine can't sign up for it." https://sanju.sh/tv-voice

**6.5 AudioBridgeX on Xiaomi — direct hit.** Stremio issue #3044 (Xiaomi MiTV-AXSO2, Amlogic, Android TV 9): "The D-pad press wakes the Bluetooth voice remote. Google's remote service (`com.google.android.tv.remote.service`, AtvRemote.AudioBridgeX) registers an audio policy, which adds a remote-submix output device. Android invalidates the app's AudioTrack…" Reproduction requires leaving "the remote untouched until it sleeps (about a minute)", then pressing "any button, for example D-pad Right" — i.e. **registration is tied to the Bluetooth remote waking, not to a mic press**. https://github.com/Stremio/stremio-bugs/issues/3044
INFERENCE (transferable): the bridge policy appears/disappears with remote wake/sleep, so an `AudioRecord` opened while the remote is asleep has no bridge device to draw from — consistent with silence outside the post-activity window on our TCL.

---

## 7. Panasonic

**7.1 Built-in far-field mic — yes, concentrated in Fire TV models.** 2026 European line-up: W97C/W95C Mini-LED "also includes a far-field microphone, designed for hands-free voice assistant use"; W92C (**Google TV**) — "A far-field microphone supports hands-free voice assistant use." 2024 Fire TV OLEDs (Z95A/Z93A/Z90A/Z85A/Z80A) offer "hands-free Amazon Alexa voice control via an in-built, far-field microphone". Many models have none (Z85A, W95B, W85B — voice via remote only). My Home Screen manuals document voice only via the paired remote's mic. https://www.panasonic.com/uk/corporate/news/articles/brighter-rooms-bigger-screens-smarter-choice-panasonic-launches-its-2026-european-tv-line-up-led-by-flagship-oled-and-advanced-mini-led.html ; https://www.expertreviews.co.uk/technology/tvs-home-cinema/panasonic-debuts-fire-tv-and-tivo-os-options

**7.2 App capture.** Every Panasonic source describes the built-in mic solely as hands-free Alexa. No published evidence of third-party capture; on Fire TV / My Home Screen models there is no Android `AudioRecord` for apps at all. For the Google TV W92C, nothing published either way.

**7.3 Switches/settings — strongest hardware kill-switch wording found.** Z95A/Z95B manual: a "Microphone on/off switch" on the bottom of the TV; set to OFF, "**power will be disconnected from the microphones**, you will see a red LED on the front of your TV, and the TV cannot record or stream audio requests to the cloud even if you say the wake word" (a paired Alexa remote still works). https://www.richersounds.com/content/product_files/PanasonicZ95series.pdf

**7.4 Silence reports.** Nothing published found.

**7.5 AudioBridgeX on Panasonic.** Nothing published. INFERENCE: most far-field Panasonics are Fire TV, where the Google mechanism does not exist.

---

## 8. Sharp (Google TV / Roku)

**8.1 Built-in far-field mic — yes on AQUOS Google TV, no on Roku.** Sharp's official Quick Start Guide (4T-C55/65/75GN7000X) documents a "Hands free MIC" in the TV ("keep yourself within 3 meters"); AQUOS XLED spec tables list "Mic: Yes", "Far Field Mic". Sharp Roku TV manual: "Your Roku TV does not have a built-in microphone." https://sg.sharp/sites/default/files/products/documents/4T-C65GN7000X%20Quick%20Start%20Guide%202024-0403.pdf ; https://www.my.sharp/products/tvav/aquos-xled-85-inch-4k-uhd-tv-4tc85hu8500x ; https://manualstech.ams3.cdn.digitaloceanspaces.com/html/nl/sharp/1t-c24gd2225k/html/1t-c24gd2225k56.page

**8.2 App capture.** Sharp's guide ties the Hands-free MIC exclusively to Google Assistant (requires network + Google sign-in + hotword). No published evidence of third-party `AudioRecord` capture.

**8.3 Switches/settings.** Both gates again: physical "Switch of Hands free MIC… on TV bottom", plus ACCOUNT → Manage accounts → Google Assistant → "Hands-free MIC". Indicator LED: white = on/in use, orange = off. https://sg.sharp/sites/default/files/products/documents/4T-C65GN7000X%20Quick%20Start%20Guide%202024-0403.pdf

**8.4 Silence reports.** None for Sharp's built-in mic. Adjacent: the CleanYourTV troubleshooting doc lists `sharp-aquos-tve21f` among debloat lists that still disable `tv.remote.service`, warning such sets "may show the same symptom" (the Xiaomi remote-bridge silence case, §6.4a) — that source's inference about the *remote* bridge, not a measured Sharp built-in report. https://git.hancloud.top:8443/repo_clone/cleanyourtv/src/branch/bot-v4-context/docs/TROUBLESHOOTING.md

**8.5 AudioBridgeX on Sharp.** Nothing published naming Sharp.

---

## 9. TCL's other platforms (Roku TV, Fire TV editions)

**9.1 TCL Roku TV — no built-in mic at all.** Manual verbatim: "Your TCL Roku TV does not have a built-in microphone. However streaming channel providers can use the microphone on the Roku voice remotes (only on select models) or on your mobile device when the Roku mobile app is running." Unusually, Roku is **not** assistant-only: channels (apps) *can* be granted the remote/mobile mic under a formal per-channel permission system — Settings → Privacy → Microphone → Channel microphone access: **Prompt** (default) / **Always allow** / **Never allow**, plus "Reset channel permissions". No physical switch (no mic). No published reports of Roku channels receiving silent mic audio; Roku OS has no AudioBridgeX equivalent. https://www.manualslib.com/manual/3883918/Tcl-Roku-Tv-65q825.html?page=92 ; https://optoutof.com/tv/tcl/6-series-r655-2022/

**9.2 TCL Fire TV editions — far-field on higher tiers, Alexa-only.** QM64L (2026): "built-in far-field microphone"; Amazon's spec page lists "Mic: 2 Mic", hands-free Alexa "Supported". S5/75S551F (2024): a fabric bar under the bottom bezel "houses the TV's far-field microphones" for hands-free Alexa. Budget tiers (V6D, SF560) have no TV mic ("Voice recognition sensor available: No"). The array is documented only as feeding Alexa; Fire TV's platform restriction (§11.2) applies. Physical mic On/Off button on hands-free models — Amazon states the off control cuts power to the microphones; TCL's switch is "a small button on the underside, at the edge of the far-field mic array" (Engadget). No TCL-Fire-TV-specific silence reports; Fire OS does not ship `tv.remote.service`. https://optoutof.com/tv/tcl/qm64l-2026/ ; https://sarlt.com/tcl-75s551f-review/ ; https://www.pryv.ai/guides/is-my-smart-tv-listening-to-me ; https://www.engadget.com/2337944/settings-stop-smart-tv-spying-guide/

---

## 10. Google TV Streamer / Chromecast with Google TV

**10.1 No mic in the device — remote only.** Google's official specs list a microphone only for the remotes (Chromecast Voice Remote; Google TV Streamer Voice Remote — "Integrated microphone for voice assistant"). The remote flow is push-to-talk (hold the Assistant button). No physical mic switch exists on the devices. https://support.google.com/chromecast/answer/3046409?hl=en ; https://www.itechguides.com/how-to-use-voice-commands-with-the-google-tv-streamer-remote/

**10.2 App capture.** Google's developer guidance: TV apps using the internal SpeechRecognizer "must declare RECORD_AUDIO", and Google recommends Leanback's `SpeechRecognitionCallback`/`RecognizerIntent`, under which the system voice service listens and the app receives **recognised text, not raw audio**. Android's TV hardware docs list `android.hardware.microphone` as an **unsupported** TV feature, noting "Some TV controllers have a microphone… The controller microphone is fully supported." https://android-developers.googleblog.com/2015/09/new-permissions-requirements-for.html ; https://developer.android.com/training/tv/get-started/hardware

**10.3 Device-enumeration trap (directly relevant to us).** A Google Issue Tracker report on Chromecast with Google TV HD (Android 14): `getDevices(GET_DEVICES_INPUTS)` returns only BUILTIN_MIC, REMOTE_SUBMIX, TV_TUNER and ECHO_REFERENCE; the device "reports android.hardware.microphone = false"; "REMOTE_SUBMIX and ECHO_REFERENCE return read error -4"; and recording from that BUILTIN_MIC gave "a loud, almost clipped signal (RMS about 13,000…) in a quiet room. This may be a virtual/remote-mic HAL rather than real capture." https://issuetracker.google.com/issues/565796467

**10.4 Silence reports/fixes.** The Xiaomi bridge-disabled case (§6.4a) is on this same Google TV stack. AOSP's audio-policy docs confirm the framework deliberately hands some clients silent samples: "In the following situations, a client gets silent audio samples: A privacy-sensitive use case (for example, VOICE_COMMUNICATION) is active…" https://source.android.com/docs/core/audio/implement-policy

**10.5 AudioBridgeX.** This is the platform family where the mechanism lives — see §6.5 and §14.

---

## 11. Amazon Fire TV (sticks, Cube, Fire TV Edition TVs)

**11.1 Far-field mic.** Sticks: no (near-field via remote; far-field only via linked Echo or mic'd hardware). Fire TV Cube: yes — "an array of eight individual microphones" with noise reduction, AEC and barge-in. Fire TV Edition TVs: model-dependent (Omni/Omni QLED have built-in mics; 2-Series and 4-Series 2025 list "Mic: Not Supported"). https://www.itechguides.com/how-to-disable-alexa-on-an-amazon-fire-tv-stick-quick-guide/ ; https://Www.Dummies.com/article/how-to-set-up-fire-tv-cube-268650 ; https://optoutof.com/tv/amazon/fire-tv-2-series-2025/

**11.2 App capture — the clearest documented "no" of any platform.** Amazon's official Appstore test criteria list `android.permission.RECORD_AUDIO` among permissions a Fire OS app "should not use". https://developer.amazon.com/docs/app-testing/test-criteria
Amazon's docs state the remote mic button "is a system event and cannot be intercepted" / "cannot be captured in your app". https://developer.amazon.com/docs/fire-tv/remote-input ; https://developer.amazon.com/docs/fire-tv/controller-behavior-guidelines
Amazon developer-community staff: "generally and per our policies, Amazon does not provide third party apps access to certain system level permissions on our Fire tablets and Fire TV devices" (exceptions only via internal policy review). Fire OS offers no app-callable SpeechRecognizer-equivalent either. https://community.amazondeveloper.com/t/echo-show-15-microphone-and-camera-access/27746 ; https://community.amazondeveloper.com/t/which-fire-tv-devices-support-keyboard-dictation-mic-key-in-third-party-text-fields/29808/2

**11.3 Switches.** Cube: top-panel "Microphone Off" button (glows red). Omni TVs: "a switch that electronically disconnects the microphones". Amazon's stated behaviour: the off control "disconnects power to the built-in microphones… the device cannot record and stream audio to the cloud… even if it hears the wake word." https://Www.Dummies.com/article/how-to-set-up-fire-tv-cube-268650 ; https://computers.woot.com/offers/amazon-fire-tv-omni-qled-series-4k-uhd-smart-tv-16

**11.4 Silence reports.** Echo Show 15 as a Fire TV app target: camera worked, mic hardware enumerated, "However, RECORD_AUDIO permission is silently denied by Fire OS without displaying a permission dialog to the user." Amazon staff offered only a policy-exception route — **no fix or opening method**. A GitHub project gets the Alexa remote working for dictation only by replacing Fire OS with LineageOS (the remote streams Opus while its key is held; the HAL exposes it as a BLE input) — INFERENCE: the audio path exists in hardware but is gated by Fire OS. https://community.amazondeveloper.com/t/echo-show-15-microphone-and-camera-access/27746 ; https://github.com/antomanc/remote-dictation

**11.5 AudioBridgeX.** Does not exist on Fire OS (Google component); no Fire-OS-internal equivalent is documented.

---

## 12. Nvidia Shield TV

**12.1 No mic in the box.** "since the Shield TV box doesn't have its own mic, it relies on the one built into its bundled game pad." NVIDIA's specs place the microphone under the Remote section; hands-free "OK Google" comes from the 2017 SHIELD Controller's always-on mic — in the controller, not the box. No physical mic switch; hands-free is toggled per controller in Settings → SHIELD accessories. https://gizmodo.com/nvidia-adds-google-assistant-to-shield-tv-making-it-a-1818862089 ; https://www.nvidia.com/en-us/shield/shield-tv ; https://nvidia.custhelp.com/app/answers/detail/a_id/4543

**12.2 App capture.** Standard Android TV model (§10.2): system voice search returns text; no Shield-specific source documents a third-party app capturing raw audio from the remote/controller mic. No Shield-specific silent-AudioRecord report found; it ships the same `tv.remote.service` stack documented in §6/§10.

---

## 13. Apple TV (tvOS) — contrast case

**13.1 Mic.** All models through Apple TV 4K 3rd gen (2022): no mic in the box (Siri Remote only, push-to-talk). Apple TV 4K 4th gen (2026): tech specs list a "Three-microphone array with voice isolation" in the box, for hands-free Siri. https://support.apple.com/en-ie/149359 ; https://www.macrumors.com/guide/apple-tv-4k-2022-vs-2026/

**13.2 App capture.** Before tvOS 17, tvOS exposed **no** microphone capture to third-party apps at all (no input devices). tvOS 17 added Continuity Camera/Mic: apps get the full AVFoundation capture stack, but "on tvOS, the only capture device is a Continuity Camera" (iPhone/iPad) or Bluetooth devices — **the Siri Remote's mic is not exposed to apps**, and no Apple documentation exposes the 2026 box's built-in array to third-party capture (documented as Siri-only). No physical mic switch on any model. No "silent capture" failure mode arises — without a paired input there is simply no device to open. https://nonstrict.eu/wwdcindex/wwdc2023/10256/ ; https://apple-docs.everest.mt/docs/wwdc/wwdc2023-10256/

---

## 14. The mechanism itself — AudioBridgeX / REMOTE_SUBMIX / tv.remote.service (cross-brand)

**14.1 What the package is.** Google's Android TV Remote Service: pairs phone remote apps (`_androidtvremote2._tcp`, ports 6466 pairing / 6467 remote) "and bridges the physical remote's mic" (cleanyourtv). Its Play listing: "Tap the mic to start a voice search." The Android TV Remote protocol v2 also carries phone voice as "PCM 16-bit mono 8 kHz audio data". https://play.google.com/store/apps/details/?id=com.google.android.tv.remote.service&hl=en_US ; https://www.armgit.com/armgit/cleanyourtv/blob/main/examples/tcl-g09-google-tv/debloat.txt ; https://pypi.org/project/androidtvremote2/

**14.2 The one public log naming AudioBridgeX** is the Xiaomi Stremio issue (§6.5): registration on remote wake-from-sleep, adding a remote-submix output device, invalidating other apps' AudioTracks. https://github.com/Stremio/stremio-bugs/issues/3044
No public AOSP source, GitHub repo, XDA or Reddit thread documenting AudioBridgeX internals or its "active audio device" state was found — that Stremio issue is the sole public log naming it.

**14.3 AOSP REMOTE_SUBMIX facts.** `MediaRecorder.AudioSource.REMOTE_SUBMIX` (value 8) is documented in AOSP as: "This permission is reserved for use by system components and is not available to third-party applications" (`CAPTURE_AUDIO_OUTPUT`). AOSP AudioPolicy code auto-enables the remote-submix input/output as a virtual device tied to registered mixes. `AudioDeviceInfo.TYPE_REMOTE_SUBMIX` (25) is "a device type for rerouting audio within the Android framework between mixes and system applications… Typically created when using AudioPolicy for mixes created with AudioMix#ROUTE_FLAG_LOOP_BACK". https://os.unplugged.com/werunplugged/unplugged-vendor/src/branch/main/frameworks/base/media/java/android/media/MediaRecorder.java ; https://gitlab.e.foundation/e/os/android_frameworks_av/-/raw/b63d63b8afa25694d1973988d7acdfebcd01a18d/services/audiopolicy/AudioPolicyManager.cpp ; https://cnb.cool/aosp/monorepo/-/git/raw/0b0217bce1893d56c2a541a081347e17764c736e/frameworks/base/media/java/android/media/AudioDeviceInfo.java
INFERENCE: on the public evidence, AudioBridgeX's policy is a *remote-mic / voice-input bridge* (physical Bluetooth remote mic and phone-as-remote voice), not a documented far-field TV-mic path — every public description of the service's mic role says "remote's Bluetooth microphone" or phone voice search. https://git.hancloud.top:8443/repo_clone/cleanyourtv/src/branch/agents-md/docs/TROUBLESHOOTING.md

**14.4 Google's documented silence behaviours (all framework-level, all detectable).** Developer documentation: on supported Android 12+ devices, when the user turns off microphone access via the sensor toggle, "your app receives silent audio". Since Android 9, an app without a visible activity or a foreground service receives silence when capturing; foreground-service capture requires the `microphone` FGS type. AOSP concurrent-capture policy: "The audio framework implements the policy allowing only certain privileged apps to capture concurrently with regular apps… implemented by silencing its captured audio rather than by preventing an application from starting capturing." The diagnostic API for exactly this is `AudioRecordingConfiguration.isClientSilenced()`. https://archive.fekir.info/pages/developer.android.com/training/permissions/explaining-access/ ; https://otukan.co/how-to-detect-unauthorized-microphone-access-in-mobile-apps/ ; https://source.android.com/docs/core/audio/concurrent ; https://developer.android.com/reference/android/media/AudioRecordingConfiguration
INFERENCE: a capture that is silent while `isClientSilenced()` is **false** and the sensor toggle is on points *below* the framework (HAL / vendor gate / bridge state) — consistent with, not proof of, the AudioBridgeX mechanism.

**14.5 Google's TV hardware policy.** The TV developer guide lists `android.hardware.microphone` among hardware features *not supported* on TV devices, with the controller-mic footnote (§10.2). Far-field on Google TV is announced by Google purely as an Assistant/Gemini feature of new hardware (CES 2025: "Upcoming Google TVs… will have far-field microphones built directly into them… allowing you to talk to your TV's voice assistant without picking up your remote", with "Hisense and TCL… lined up as launch partners"). No Google developer documentation offers third-party apps a far-field mic API on Google TV. https://developer.android.com/training/tv/get-started/hardware ; https://www.androidpolice.com/google-tv-getting-gemini

**14.6 TCL's `com.tcl.micmanager` and `odm.tcl.micmanager.enable`.** The single published occurrence of the property: on a TCL G05 (55Q750G, MediaTek, Google TV/Android 11), a debloat source notes "Microphone (owner's choice): no far-field mic on this set (odm.tcl.micmanager.enable=false), so the voice remote is the only mic". tvdebloat's package page is explicit that micmanager's "individual function is not documented; keep it enabled unless you have model-specific evidence". Across TCL debloat lists it is grouped with the voice stack under shifting labels ("TCL microphone manager", "remote microphone manager", "microphone manager (karaoke)" — including on a Realtek RT2851 BeyondTV list), and disabling the voice group including micmanager kills the voice button on several models. Newer TCL sets have a hardware far-field switch per their manuals ("HANDS-FREE VOICE CONTROL MIC SWITCH — Toggle switch to enable or disable the TV's integrated microphone", 75QM6K Pro). Realtek-platform Android TV audio-HAL mic-gating documentation: **none found**. https://tvdebloat.com/data/sources/tcl-g05-google-tv.txt ; https://tvdebloat.com/packages/com.tcl.micmanager/ ; https://tidytv.winkle.dev/tv/tcl-beyondtv-rt2851/ ; https://www.manua.ls/tcl/75qm6k-pro/manual?p=13&file=5454187
INFERENCE: `odm.tcl.micmanager.enable` reads as a build-time (odm partition) declaration of whether that SKU *has* a far-field mic at all — `false` ⇒ remote is the only mic; where `true`, micmanager is plausibly TCL's far-field mic manager. Not stated anywhere published.

**14.7 The two working third-party TV-mic apps — how they open the mic.**
- **LocalEar** (TCL 65M8L Pro, Android 14): "A music visualizer for your TV that listens to the room… through the TV's built-in microphone… I tested it on a physical TCL 65M8L Pro". Level: "The TV's mic delivers music around -70 dBFS; without the gain, presets get silence" — its fix is "Automatic microphone gain with a noise gate, and Mic sensitivity (Low, Auto, High, Max)". Feature-flag bypass: "Uses the microphone even when the TV doesn't declare one — My TCL 65M8L Pro has a working mic but doesn't list it". Capture is foreground-only, `RECORD_AUDIO` only. Its README does **not** publish its exact AudioRecord source/rate/device config. https://github.com/impascab/localear
- **MicLoop**: architecture `MainActivity → MonitorService (foreground service) → AudioLoop → AudioRecord → Dsp → AudioTrack`; exact config from its docs: `startForeground(type=microphone)`, then `AudioRecord(48k, MONO, 16bit)`. It **unconditionally destroys and recreates** the AudioLoop/AudioRecord on every start (reusing a stopped one produced "no sound after switching"). It prefers USB input devices and falls back to the default route. Verified hardware is narrow (an OBE projector, Android 12) and its target is USB karaoke mics — no TCL/built-in far-field verification. Transferable fix: on TVs that block app-started foreground services (symptom: silence as soon as the app leaves the foreground), `adb shell appops set --uid <pkg> START_FOREGROUND allow`. https://github.com/vipwil/micloop ; https://github.com/vipwil/micloop/blob/main/docs/ARCHITECTURE.md ; https://github.com/vipwil/micloop/blob/main/docs/COMPATIBILITY.md
INFERENCE: neither app defeats a vendor HAL gate; both succeed by (1) not gating on the declared microphone feature, (2) foreground / microphone-type foreground service, (3) large software gain for a very quiet mic, (4) recreating the recorder rather than reusing it.

---

## 15. Transferable leads for our TCL — ranked by promise

**Lead 1 — The LocalEar recipe, proven on TCL hardware: ignore the feature flag, capture in the foreground, and apply very large gain.**
LocalEar continuously captures a TCL TV's *built-in* mic as an ordinary app — the only published case of exactly what we need — by (a) not gating on `FEATURE_MICROPHONE`/the declared device list (its TCL "has a working mic but doesn't list it"), (b) foreground-only capture with plain `RECORD_AUDIO`, and (c) automatic gain + noise gate, because the mic delivers only ≈ −70 dBFS and "without the gain, presets get silence". Corroborated on Sony by Home Assistant issue #8161 (`AudioRecord` source `MIC` works despite the missing feature flag; check `getDevices(GET_DEVICES_INPUTS)`, not the flag). **Test on our set:** run our capture with LocalEar's posture — foreground, no feature gate, enumerate input devices explicitly, apply +40–60 dB gain and *measure* — our "digital silence" verdict should be re-checked at high gain before concluding the samples are truly zero.
Sources: https://github.com/impascab/localear ; https://github.com/home-assistant/android/issues/8161

**Lead 2 — Recorder-state fixes: non-blocking reads with close-and-reopen after 1.5 s of no data, and recreate the recorder on every start, inside a microphone-type foreground service.**
Wall-E (Xiaomi, third-party app, working capture): "the mic sometimes opens but sends nothing… Now it reads without blocking, and if nothing arrives in a second and a half it closes the mic and opens it again" — after which "the mic never got stuck". MicLoop independently converged on unconditional recorder recreation per start, plus `startForeground(type=microphone)`, plus the `START_FOREGROUND` appops fix for TVs that silently block app-started foreground services. Our app already recreates per listen window (v0.6+), but the 1.5 s no-data reopen loop *during* a window and the appops check are not yet in our matrix.
Sources: https://sanju.sh/tv-voice ; https://github.com/vipwil/micloop/blob/main/docs/ARCHITECTURE.md ; https://github.com/vipwil/micloop/blob/main/docs/COMPATIBILITY.md

**Lead 3 — Time the capture to the remote's wake: AudioBridgeX registers when the Bluetooth remote wakes from sleep (~1 min idle) on ANY button press — so the arming variable may be remote-sleep state, not the press type.**
The Xiaomi Stremio issue is the only public log of the exact component that gates us, and its trigger is remote wake-from-sleep (D-pad example), with the policy then adding the remote-submix device. This reframes our two successes (both followed remote activity after idle periods) and our failures (sessions run back-to-back while the remote was already awake). **Test:** enforce ≥2 min of total remote idleness before each arm attempt, then a single ordinary press, then MIC_ON at the swept gaps — and conversely test whether *preventing* remote sleep (periodic harmless key events from the TV side are proven NOT to substitute — they don't reach the physical remote) changes anything. Also verify on our TV that both `com.google.android.katniss` and `com.google.android.tv.remote.service` are enabled (`pm enable` both is the published fix for the identical silence symptom when the bridge is disabled).
Sources: https://github.com/Stremio/stremio-bugs/issues/3044 ; https://git.hancloud.top:8443/repo_clone/cleanyourtv/src/branch/bot-v4-context/docs/TROUBLESHOOTING.md ; https://tvdebloat.com/devices/xiaomi-mitv-afmu0/

**Lead 4 — Instrument `isClientSilenced()` and enumerate every input device, to prove which layer is silencing us.**
Google documents three framework silence mechanisms (sensor toggle, background capture, concurrent-capture policy) — all report through `AudioRecordingConfiguration.isClientSilenced()`. Our campaign's earlier finding was `isClientSilenced()=false` during failures; logging it on *every* cycle, alongside `getDevices(GET_DEVICES_INPUTS)` enumeration and a per-device capture attempt (the Chromecast issue shows REMOTE_SUBMIX/ECHO_REFERENCE can return read error -4 and a "BUILTIN_MIC" can be a virtual/remote-mic HAL), converts each failure from anecdote to layer attribution.
Sources: https://developer.android.com/reference/android/media/AudioRecordingConfiguration ; https://source.android.com/docs/core/audio/concurrent ; https://issuetracker.google.com/issues/565796467

**Lead 5 — Read back `odm.tcl.micmanager.enable` and micmanager's state on our set.**
The property's one published context says `=false` means the SKU has no far-field mic at all ("the voice remote is the only mic"). Our TV *has* produced real far-field captures (the two GATE OPEN events), so it should read `true` — but verifying it, plus micmanager's enabled state and any logcat presence during success/failure windows, either eliminates a whole branch of the search or names the TCL component in the gate path. No published source documents micmanager's function; this is a cheap read-only check, ranked last because it is diagnostic rather than an opening method.
Sources: https://tvdebloat.com/data/sources/tcl-g05-google-tv.txt ; https://tvdebloat.com/packages/com.tcl.micmanager/

**Explicitly ruled out by this research:** no published setting, property, or API on any brand lets an ordinary app force the far-field mic open; Samsung/LG/Fire OS document the opposite (text-only or denial). Roku's per-channel mic permission system is the only formal app-mic grant found anywhere — and it covers a remote mic on a TV with no built-in mic, so nothing there transfers.
