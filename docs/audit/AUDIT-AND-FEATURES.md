# Afnon — Security & Best-Practice Audit + Feature Survey

- **Repo audited:** upstream `egyjs/afnon-android-tv-launcher` (fresh anonymous clone, commit `17935e5`, app v0.10 / versionCode 16), read-only static review on 18 Dec 2026. Mo's fork was **not** touched.
- **Scope:** the TV app (`app/`), the phone installer (`installer/`), and the setup scripts (`tools/`).
- **Method:** manual read of manifests, Gradle files and the security-relevant Java sources (Updates, SetupProvider, PrayerWatch, RemoteKeys, Radio, PrayerDay, installer Setup/Cert/Adb). No code was built or run.

**Overall verdict:** Afnon is unusually well-built for a one-developer open-source project — one dependency in the TV app, every permission commented with its reason, no ads, no analytics, no trackers, no WebView, backups off. There is **no spyware-style behaviour anywhere**. The real risks are all in the **update/install supply chain**, and they matter *more* for Mo's fork than for upstream users, because as shipped the code still trusts and downloads from the **upstream developer's** repo. Those are fixable in the fork before install — see Part 1A.

---

# PART 1 — Best practice & security audit

## 1.1 Permissions (app/src/main/AndroidManifest.xml)

| Permission | Needed? | Judgement |
|---|---|---|
| `INTERNET` | Yes — Quran radio streams + user-triggered update check | Justified |
| `ACCESS_WIFI_STATE` | Yes — shows Wi-Fi network name/status in Settings | Justified |
| `WAKE_LOCK` | Yes — radio playback with screen off; brief screen wake for the call | Justified, scoped (see §1.8) |
| `RECORD_AUDIO` | **Only for the radio's animated level bars** (Visualizer) — `Radio.java:338-343` | ⚠️ Overreach for eye-candy. It is never used to record or transmit (no AudioRecord/MediaRecorder anywhere), but it is a microphone permission on a TV. **Low severity** — drop the `pm grant` if the bars are not wanted |
| `MODIFY_AUDIO_SETTINGS` | Yes — raises volume for the Adhan if the TV is muted, restores after | Justified, core feature |
| `WRITE_SECURE_SETTINGS` | Yes for its features, but **powerful** — see §1.6 | ⚠️ Accept consciously |
| `REQUEST_INSTALL_PACKAGES` + `UPDATE_PACKAGES_WITHOUT_USER_ACTION` | Self-update, silent on Android 12+ | ⚠️ Powerful — safe only if Part 1A item 1 is fixed |
| `REQUEST_DELETE_PACKAGES` | "Uninstall" entry in All Apps (Android still asks the user to confirm) | Justified |
| `ACCESS_FINE_LOCATION` | **Only to read the Wi-Fi SSID** (Android 9+ requires it; manifest comment, lines 24–26). Prayer location is a fixed city list — GPS is never read and no coordinates ever leave the device | Justified, privacy-positive design |

Installer app permissions (`installer/src/main/AndroidManifest.xml`): `INTERNET`, `ACCESS_NETWORK_STATE`, `ACCESS_WIFI_STATE`, `CHANGE_WIFI_MULTICAST_STATE` (mDNS discovery of the TV) — all proportionate for a phone app that finds a TV on the LAN and talks ADB to it.

## 1.2 Network behaviour — does it phone home?

**No analytics, no trackers, no ads, no crash reporting** — grep for Firebase/Analytics/Crashlytics/Sentry/Mixpanel/AdMob across all Java, Gradle and XML: zero hits. The complete list of hosts the code can contact:

- **TV app:** Quran radio stream hosts only when the user plays the radio (`Radio.java`): `backup.qurango.net`, `stream.radiojar.com`, `quran-radio.org:8899`, `streaming.zaytonatube.com`, `live.kwikmotion.com`, `partwota.cdn.mgmlcdn.com`, `jrtv-live.ercdn.net` — all HTTPS except the one cleartext exception in §1.5.
- **TV app:** `github.com` — **only** when someone presses the "Afnon updates" row in Settings (`Updates.java:38,148`). No background/auto update check.
- **Installer (phone):** `github.com` + `raw.githubusercontent.com` (APK + setup files, §1.4), plus raw sockets to the TV on the local network (ADB).
- **No weather, no location, no prayer-time API calls.**

**Offline claim — VERIFIED TRUE.** Prayer times are computed on-device by the open-source `com.batoulapps.adhan:adhan:1.2.1` library (the app's *only* dependency, `app/build.gradle`): `PrayerDay.java` builds `CalculationParameters`/`Coordinates` locally and calls the library; the Hijri date comes from Android's built-in `IslamicCalendar`. With Wi-Fi off, times, countdowns and the Adhan still work; only radio and update checks fail.

## 1.3 Exported components

Well locked down — a positive finding:

- `MainActivity` — exported (mandatory for a HOME launcher).
- `AfnonDream` (screensaver) — exported **but** protected by `android.permission.BIND_DREAM_SERVICE` (system-only).
- `SetupProvider` — exported **but** read *and* write protected by `android.permission.DUMP`, a signature/privileged permission only the ADB shell holds (manifest lines ~155–160). This is the channel the phone installer uses to read/set city, favourites and Adhan voice. Ordinary apps cannot reach it. It exposes settings and app icons only — no credentials exist to leak.
- Everything else — `AllAppsActivity`, `PrayerDayActivity`, `SettingsActivity`, `NowActivity`, `ScreenOffActivity`, the `Updates$Result` receiver, and the `RemoteKeys` accessibility service — is `exported="false"` (the service also carries `BIND_ACCESSIBILITY_SERVICE`).

**No unprotected exported component was found** that would let another app or a network attacker drive the launcher, play audio or change settings.

## 1.4 Update & install mechanism — the weak spot

- Self-update (`Updates.java`): on user request, HEAD-checks `github.com/egyjs/afnon-android-tv-launcher/releases/latest`, downloads `afnon.apk` over **HTTPS** and streams it straight into a `PackageInstaller` session, installing **without a confirmation dialog** on Android 12+.
- **No checksum or signature pinning of its own.** The only integrity check is Android's built-in rule that an update's signing key must match the installed app. That protects upstream users; it does **not** protect a fork (see 1A-1), and the **first** install (via the installer) has no published checksum to verify against at all.
- Installer (`installer/.../Setup.java:26-28`): downloads the APK from GitHub releases — **and downloads `tools/setup-steps.txt`, a list of shell commands, from GitHub at runtime and executes them on the TV over ADB** (an embedded fallback copy exists for offline use). Whoever controls that file on that repo controls shell commands on the TV. By design, but a real supply-chain surface.
- No `http://` downloads anywhere; all fetches are HTTPS.

## 1.5 Cleartext, debuggable, signing, secrets

- `network_security.xml`: cleartext **off** globally, with one exception — `radiojar.com` (incl. subdomains) may use HTTP because that one radio stream redirects to plain HTTP. **Low severity**: a LAN attacker could tamper with one radio stream. Fix: drop that station or find its HTTPS endpoint, then delete the exception.
- `android:debuggable` — not set anywhere (release builds are non-debuggable by default). ✅
- **No signing config, no keystore, no passwords in the repo** (`app/build.gradle`, `installer/build.gradle` contain none; grep clean). ✅ — but it means the fork team must create Mo's own release keystore, keep it **out of Git**, and sign every build with it, or self-update breaks.
- **No secrets/credentials in code.** ✅
- `android:allowBackup="false"` in **both** apps — settings are never backed up to Google. ✅

## 1.6 The powerful combination: WRITE_SECURE_SETTINGS + accessibility + silent update

Individually justified, together they give Afnon deep control of the TV, which is why the supply-chain fixes in 1A matter:

- With `WRITE_SECURE_SETTINGS`, Afnon can **enable its own accessibility service** (`RemoteKeys.java:146-166` writes `enabled_accessibility_services`), change the TV sleep timeout (so the radio can play screen-off, `Radio.java:301-329`), and rewrite TCL's custom remote-key list (`TclKeys.java:69`, `Settings.Global "CustomKeyList"`).
- The accessibility service itself is **well scoped**: `res/xml/remote_keys.xml` listens only to `typeWindowStateChanged`, requests key-event filtering (`canRequestFilterKeyEvents="true"` — it sees remote button presses, its whole purpose), and does **not** request window-content retrieval, so it cannot read what is on screen. This is about as restrained as a key-intercepting service can be. (Play-policy risk is moot — this is sideloaded for private use, not Play-distributed. Practical risk: a TCL firmware update may toggle it off.)
- Silent self-update (`UPDATE_PACKAGES_WITHOUT_USER_ACTION`) means a bad update needs no on-screen tap. Combined with 1A-1, this is the one combination to fix before install.

## 1.7 Data stored

- One SharedPreferences file, `"afnon"`, `MODE_PRIVATE` (`Prefs.java:18-19`): city id, language, favourites, Adhan/reminder voices, per-prayer minute adjustments, Hijri offset, night mode, radio sleep settings, and "last reminded/called" markers. **Plaintext, but there is nothing sensitive in it** — no accounts, no credentials, no location history, no viewing data. Nothing is transmitted anywhere. ✅

## 1.8 Code quality / Android 12 behaviour

- **SDK levels:** minSdk 26, targetSdk 34, compileSdk 34, AGP 8.5.2, Java 17 — current and fine on Mo's Android 12 (API 31) TV.
- **Adhan timing design (important to understand, not a bug):** there is **no `BOOT_COMPLETED` receiver and no `AlarmManager` at all**. The accessibility service runs `PrayerWatch`, which polls the clock every 15 s (`PrayerWatch.java` `CHECK_MS = 15_000`) and fires the reminder/call. Pros: no `SCHEDULE_EXACT_ALARM` permission needed (sidesteps Android 12's exact-alarm restrictions entirely), immune to alarm quotas. Cons: **if the accessibility service is killed or switched off, there is no Adhan** — TCL's background manager is exactly the kind of thing that kills services; the installer mitigates with TCL auto-start appops (`tools/setup-steps.txt`). This must be *tested on Mo's TV* (reboot test + a real prayer) rather than assumed.
- Wake locks: partial wake lock only while the radio plays (`Radio.java:198`); a 5-second screen-bright wake lock to show the call screen (uses the deprecated `SCREEN_BRIGHT_WAKE_LOCK` flag — still works on Android 12, minor). Mains-powered TV, so battery impact is a non-issue.
- No WebView in either app — the entire WebView risk class (JavaScript bridges, file access, mixed content) is absent. ✅
- Dependencies: TV app has exactly **one** (adhan-java, no transitive deps). Installer adds libadb-android + Conscrypt via JitPack (repo-scoped in `settings.gradle`) — standard for ADB-over-Wi-Fi with pairing codes; its self-signed ADB cert (`Cert.java`) is the normal wireless-debugging pairing mechanism.

## 1A. MUST FIX before installing on Mo's TV

1. **Repoint the update/install trust from upstream to Mo's fork — HIGH.**
   `Updates.java:38` and `installer/.../Setup.java:26` hardcode `REPO = "egyjs/afnon-android-tv-launcher"`. A fork build would offer and silently install **the upstream developer's APKs** (they would actually be *rejected* by Android because Mo's build will be signed with a different key — so updates would fail confusingly — and the installer would install upstream's APK, not Mo's Brisbane build, in the first place). Fix: change `REPO` to `MoatazMahmoud8/afnon-android-tv-launcher` in both places; create Mo's own release keystore (kept private, out of Git); publish fork releases only there.
2. **Add a published checksum for the fork's APK — MEDIUM.**
   Publish the SHA-256 next to each fork release and have the installer (or the install checklist) verify the download against it before installing. Android's signature rule covers updates only, not first install.
3. **Stop executing remotely-fetched setup commands, or pin them — MEDIUM.**
   The installer runs `tools/setup-steps.txt` fetched from GitHub at runtime over ADB. For the fork: use the copy embedded in the installer / bundled at the release tag of Mo's own fork only, never a moving `main` branch.
4. **Verify the Adhan survives TCL reality — MEDIUM (test, not code).**
   After install: reboot the TV and confirm Afnon/Adhan recover (auto-start appops), then witness one real Adhan end-to-end with the TV in its normal standby state. If the accessibility service does not survive, the fork should add a `BOOT_COMPLETED` receiver + `AlarmManager.setAlarmClock` scheduling as a belt-and-braces path.

## 1B. Nice to fix (not blockers)

- Remove the `radiojar.com` cleartext exception (drop/replace that one station).
- Skip the `RECORD_AUDIO` grant if the radio level-bars are not wanted — removes a microphone permission from the TV.
- Replace deprecated `SCREEN_BRIGHT_WAKE_LOCK` with the modern window-flags approach.
- Add a `BOOT_COMPLETED` receiver that re-opens Home after reboot (launcher mostly covers this; cheap insurance).
- Keep an eye on upstream: single-maintainer project — the fork should not auto-follow upstream releases; review, then merge deliberately.

---

# PART 2 — Feature survey: making it beautiful and more useful

**Already in Afnon** (so not proposed again): six prayer times + next-prayer countdown, automatic Adhan (16 voices + separate Fajr), reminder card/voice before each prayer, screensaver, Hijri date (prominent, turns at Maghrib, ±2-day adjustment), a fixed crown verse (An-Nisa 4:103) in the mihrab arch, Qibla, Quran radio, Friday and Ramadan modes, night mode, per-prayer minute adjustments, Arabic/English, favourites row, Inputs panel with the TV's own channels first.

**Effort key:** Small = settings/config or a few days of one developer's work in the fork · Medium = a new screen/component · Large = new subsystem or depends on another app.

| # | Feature | Source | What it adds | Effort | Recommendation |
|---|---|---|---|---|---|
| 1 | **Channels / Watch Next rows** — surface content from apps (e.g. Ultra XP Player's new shows) as poster rows on Home | From another repo: **Projectivy Launcher** (https://github.com/spocky/miproja1 — app is closed-source/proprietary, Premium ≈A$7.50; channels since v4.20) | The only way IPTV "new content out front" can happen — **but only if Ultra XP Player publishes an Android TV channel** (a `TvProvider` preview channel). No launcher can invent a row the IPTV app doesn't publish; Afnon itself has no TvProvider channel support (only tuner Inputs). First step is a 5-minute check on the TV once ADB is connected | Large (in Afnon); zero if Mo instead ran Projectivy *alongside* — not recommended, two launchers fight | **Ask Mo** — check the IPTV app first, then decide |
| 2 | **Iqama countdown + after-prayer adhkar screens** — after the Adhan, a calm countdown to praying together, then the post-prayer adhkar on screen, page by page | From another repo: **MAWAQIT for TV** (https://play.google.com/store/apps/details?id=com.mawaqit.androidtv; open-source project at github.com/mawaqit/android-tv-app — check licence before copying code) and **Mawqet** (https://mawqet.com/en/guide.html, free) | Turns the TV from a clock into the family's prayer rhythm; adhkar after prayer is something the whole family reads together | Medium | **Adopt** (write our own code; borrow the flow, not the code) |
| 3 | **Day/night living background** — wallpaper and colours shift with the sun through the day; frosted-glass dock that sinks away so the picture shows | From another repo: **tv-vibehack** (https://github.com/congbnvn0709/tv-vibehack — CleanYourTV fork, licence "Other" on repo — treat as inspiration only) | The single biggest "beautiful" upgrade: the screen feels alive instead of static | Medium | **Adopt** (inspiration only) |
| 4 | **Set it up from your phone by QR code** — scan a code on the TV, change city/voices/favourites from the phone | From another repo: **NextNamaz** (https://github.com/nextnamaz/nextnamaz — AGPL; idea only, do not copy code) | No more typing with a TV remote; Sahar could change settings too | Medium | Ask Mo |
| 5 | **Daily verse / hadith card** — a short rotating verse or hadith of the day under the clock (Afnon has one fixed verse only) | From another repo: **Islamic TV OS** (https://github.com/Islamicdevcoder/islamic-tv-os — 851 attributed daily readings; check licence) | Fresh, gentle content every day for the whole family | Small–Medium (needs a small bundled, sourced text set) | **Adopt** |
| 6 | **Phone remote / control from phone** | From another repo: Projectivy / Islamic TV OS | Handy when the remote is lost | Medium | Skip — Google Home / TV remote apps already cover this |
| 7 | **Parental PIN per app and time window** | From another repo: Projectivy Launcher (proprietary) | Lock apps/settings behind a PIN, kids-safe hours | Medium | Ask Mo (YouTube Kids is already in the favourites; a settings PIN may matter more) |
| 8 | **Home Assistant prayer dashboard as an alternative screensaver** (HomeCanvas-style) with weather etc. | From another project: Home Assistant Islamic Prayer Times + HomeCanvas (per earlier research) | A second display style; but a whole second system to maintain | Large | Skip — Afnon fork already does this job natively |
| 9 | **Family photo ambient mode** — when idle, the screensaver slowly rotates *Mo's own family photos* (from a folder/USB) with a slim prayer strip (next prayer + countdown) always at the bottom | **Original idea** | The most beautiful and most *his* option: the TV becomes a family picture frame that still always shows the next prayer. No other repo above does photos + prayer strip together | Medium | **Adopt — top pick** |
| 10 | **Five-prayer colour grading** — the whole screen's palette breathes through the day: Fajr soft gold → morning clear blue → Dhuhr bright → Asr warm → Maghrib amber → Isha deep night | **Original idea** (day/night wallpapers exist elsewhere; grading by the five prayers is ours) | Beauty that also *tells the time of prayer* at a glance from across the room | Small–Medium (palette work on existing night mode) | **Adopt** |
| 11 | **Kids' prayer stars** — a small, gentle star chart on the home screen: each daughter earns a star when she prays, tapped in from the remote or Mo's phone; weekly row of stars | **Original idea** | Made for Jumana, Jacinda and Jamila — turns the prayer screen into something the girls look for and are proud of. Nothing in any repo surveyed does this | Medium | **Adopt — ask Mo first** (his call on gamifying prayer) |
| 12 | **Brisbane weather strip** — today's Brisbane weather (now, max, rain chance) beside the clock, so the family sees it before going out | **Original idea** (as an Afnon feature; weather cards exist in HA dashboards) | Genuinely useful daily in Greenbank; small strip, no clutter | Small–Medium (needs one weather API — the app's first non-radio network use; use a free keyless source, cache daily) | Ask Mo |
| 13 | **Jumu'ah leave-by card** — on Fridays, a card: "Jumu'ah 1:30pm, North Maclean — leave by 1:05pm" counting down to leave-by time | **Original idea** (Afnon has Friday mode; a leave-by countdown is ours) | Practical for a 5.9 km / ~10 min drive; prevents the Friday rush | Small | **Adopt** |
| 14 | **Quiet-hours auto-dim** — after Isha the screensaver dims right down and the pre-Adhan reminder voice drops, so the house winds down | **Original idea** (night dimming exists in Mawqet; tying it to Isha is ours) | Calmer evenings, no bright TV glowing all night | Small | Ask Mo |
| 15 | **"Now on" family line** — one short line the family can set from the phone (e.g. "Baba back Friday", "Grandma visiting Sunday") shown under the date | **Original idea** (announcement images exist in NextNamaz/MAWAQIT; a one-line family note is ours) | Small, warm, very used-in-real-homes touch | Small–Medium (needs the phone-settings path, #4) | Ask Mo |

## Top-5 shortlist — plain yes/no questions for Mo

1. **Family photos:** "Do you want the TV, when it's idle, to show your own family photos slowly, one after another, with the next prayer time always written at the bottom of the screen?"
2. **Pray together countdown:** "After the Adhan plays, do you want the TV to show a calm countdown — like 10 minutes — for everyone to get ready and pray, and then show the adhkar (the words we say after prayer) on the screen?"
3. **Colours of the day:** "Do you want the screen's colours to change with the prayers — gold at Fajr, bright in the day, orange at Maghrib, and dark blue at night — so you can feel the time just by looking at the TV?"
4. **Stars for the girls:** "Do you want a small star chart for the girls on the screen, where each daughter gets a star when she prays, so they get excited about prayer?"
5. **Brisbane weather:** "Do you want today's Brisbane weather — hot or cold, and will it rain — written small next to the clock on the TV?"

---

*Prepared for Mo — survey items are recommendations only; nothing above has been adopted into the fork. The Part 1A items are the only changes recommended before the fork is installed on the TV.*
