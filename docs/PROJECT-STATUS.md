# Afnon TV Launcher — Project Status

_Last updated: 19 Dec 2026, ~01:00 AEST (Brisbane). Maintained by عبدو._

## What this project is

A fork of Afnon (open-source Android TV prayer launcher) customised for Mo's family
TCL Google TV in Greenbank, Brisbane: prayer-times home screen + screensaver,
standby Adhan, week weather, important-dates rail, ABC news ticker, family-safe
app layout.

- **TV:** TCL "Smart TV (G10)", Android TV OS 12, home Wi-Fi SSID "Mizo",
  Tailscale name `hall-tv`.
- **Repo (public fork):** https://github.com/MoatazMahmoud8/afnon-android-tv-launcher
- **Package:** `tv.afnon.home` — Home activity `.MainActivity`, dream `.AfnonDream`,
  accessibility `.RemoteKeys`.
- **Settings on TV:** city Brisbane, method Muslim World League, Standard (Shafi'i) Asr.
- **Adhan wake volumes (standby):** adhan 3/100, Friday Al-Kahf 3/100 (Mo's final word, 19 Dec).

## Builds

| Build | Version | State |
|---|---|---|
| 6–10 | 0.10–0.14 | Superseded; APKs kept as GitHub release assets |
| 11 | 0.15 | Superseded by 12 (colourful redesign, world clocks Cairo/Madinah/Amman/Dubai/Perth, compact dates rail) |
| 12 | commit `87fff1d` | **Installed on TV 19 Dec ~00:40** — curated tile colours, scrollable dates rail, rain-window strip, prayer-card one-shot mute, 15-min pre-prayer reminder, UV+AQI (defective on device — see below), ABC ticker |
| 13 | in flight | Bigger ticker (~64px/~30px), UV/AQI + weather-refresh diagnosis/fix, dates rail reachable from anywhere (RIGHT at right edge), truncation fixes, single focus ring in rail mode |

## Known open items (19 Dec)

- Weather fetch does not refresh on device (cache stayed on Friday's data into
  Saturday; no `wx_uv_*` keys written) — diagnosed/fixed in build-13.
- Review panel (Testing/UX/UI) build-14 list: hero next-prayer element, one
  focus language, child-proof grid (Settings/Play Store behind All apps),
  calmer colours, demote world clocks.
- YouTube Kids not yet installed (goes to favourites position 3 when installed).
- SmartTube 32.99 configured 19 Dec: Shorts + Music sections OFF,
  "Hide shorts everywhere" ON. No keyword filter exists in SmartTube;
  channel blocking is per-channel. Child Mode not yet enabled (Mo's password).
- Dedicated TV Google account `mahmoudfamilytv@gmail.com` being created
  (19 Dec) — SmartTube will move off Mo's personal account; kids' educational
  subscriptions curated on the TV account.
- TV content rules: `docs/tv-filter/blocklist.md`.
- Security audit of upstream: `docs/audit/AUDIT-AND-FEATURES.md` (clean).
- Monthly crons: SmartTube update check (18th), Afnon upstream update check (18th).
- Play Protect scanning on the TV is OFF (turned off for sideloading) — re-enable pending.
- Pre-change TV snapshot (18 Dec 21:22) and per-build prefs backups are in the
  OneDrive copy of this archive (not in this public repo — they contain family data).

## Where things live

- Code + releases: the GitHub fork above.
- Full project archive (docs, build working files, screenshots, prefs backups,
  TV snapshot): OneDrive → «business tasks» → «Afnon TV Launcher».
- Nothing is kept only on the assistant's machine (Mo's rule, 19 Dec 2026).
