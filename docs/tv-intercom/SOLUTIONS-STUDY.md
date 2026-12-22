# INTERCOM — SOLUTIONS STUDY

**Prepared 23 Dec 2026 for Mo and عبدو to walk through together.**
Built only from the verified project record (SPEC.md, CAMPAIGN2-REPORT.md,
BUILD-REPORT.md, CONTENT-TEST.md, TRACKB-REPORT.md, TRACKC-INVENTORY.md,
ROOMMIC-REPORT.md, COMBO-SWEEP-REPORT.md, FIND-ANYONE-REPORT.md).
In Mo's order: **Part 1 — opening the call at all. Part 2 — opening it
from outside the house.**

---

# Part 1 — The call itself

A call has two legs. One is solved. The other is the whole problem.

## 1.1 The outgoing leg — Mo's voice → TV speakers: PROVEN

This leg works and has worked since the early prototype. Evidence:

- **Call-socket audio → TV speakers** has worked since prototype v0.2.
  On 22 Dec the family heard Mo live from another room through the TV.
- **Bridge payload → TV speakers at full scale**, re-measured on the
  content-test night (23 Dec): the TV played the streamed audio exactly
  in-window, at the levels sent.
- **Regression test, 23 Dec (Track A Test 4):** with no return-leg
  device connected, a normal call ran start to finish — the uplink tone
  played on the speakers every second, state clean, TV volume restored
  to 6 afterwards.
- Pairing and security on this leg work as designed: the TV rejects a
  wrong pairing key and logs it (seen in testing and in the SPEC
  record — three wrong-code attempts rejected, the right code
  connected).

**Nothing in Part 1 is waiting on this leg.**

## 1.2 The return leg — the room → Mo's phone: every option

The TV's own microphones cannot feed an app on this set (rows 1–2 are
the proof). Every remaining way to get the room's sound back to Mo's
phone is in this table.

| # | Option | Status | What it needs | What it costs | Which of Mo's rules it touches |
|---|--------|--------|---------------|---------------|-------------------------------|
| 1 | **Built-in TV mic** (the TV hears the room itself) | **CLOSED — with evidence** | Nothing. It cannot be done on this TV's firmware. | — | None |
| 2 | **Remote mic, started by software** (no one touches the remote) | **CLOSED — with evidence** | Nothing. The code has no software start; 33 injected button combinations also produced nothing. | — | None |
| 3 | **Remote press-to-answer** — a kid presses the remote's mic button to answer; the remote's audio rides the bridge to the TV app, then to Mo's phone | **IN BUILD (v0.13)** — the mechanism is proven; the product flow is being built and tested now | The v0.13 build finished and tested, then one real end-to-end test with a physical press at home | $0 | The "kids press nothing" rule — **Mo relaxed it himself on 23 Dec (09:38): the kids may press the remote button to answer.** Everything else in the rule stands |
| 4 | **Room-mic endpoint** — a spare Android phone/tablet parked at the TV, running the «مايك الأوضة» app; it streams room audio to Mo's phone only during listen windows | **BUILT — not placed.** TV side (v0.12-mic) and the mic app are built; all 5 tests pass | **One spare Android device in the house.** The house inventory found none in any record — only Mo's and Sahar's phones exist, and both are callers, not spares | $0 if a spare exists. If one must be bought, that is a purchase decision for Mo (no price checked yet) | None. No presses; the mic streams only while Mo is listening, and the device shows a full red screen while it streams |
| 5 | **Eufy wired indoor camera** — its network stream (RTSP) carries sound (AAC audio, per Eufy's own spec); our software would listen to that stream. Receive-only — Mo's voice still goes out through the TV speakers | **NOT OWNED** | Buying a wired Eufy indoor cam. The E30 unit watched since 17 Dec was never bought. The owned Eufy doorbell (E340) cannot do this — Eufy offers no RTSP on any doorbell — and the owned HomeBase 3 exposes no audio and no local API | A camera purchase (the watched E30 was A$100, no receipt) — Mo's decision | None of the call rules. It does put a camera-with-mic in the room, which is a family privacy choice, not a technical one |
| 6 | **Direct-to-remote pairing** — a computer pairs with the TV remote itself over Bluetooth and takes its audio, bypassing the TV (the "ATVV" scene found on GitHub: SayAll and others) | **CLOSED for this product — outside Mo's rules** | A computer paired to the remote instead of the TV; the remote leaves the TV; a human holds the remote's voice key the whole time anyone speaks | $0 in software | Breaks the product's shape: kids holding a button continuously, the TV loses its remote, and a computer sits in the middle. Recorded because it exists and is real — it is not a fit |
| 7 | **Ship one-way now** — Mo → TV talk/hail only; the return leg is added when Mo picks one of rows 3–5 | **READY** — the outgoing leg is proven (§1.1) | Mo's word to ship it as Phase 1 | $0 | None |

### Why rows 1 and 2 are closed (the evidence, briefly)

- **Row 1 — built-in mic.** On the content-test night (23 Dec): with the
  bridge held open, a recorder pinned to the built-in mic recorded pure
  digital silence (peak = 1, zero-fill) for 2 × 25 seconds, in both
  recording postures, while a tone played on the TV speakers. The
  speaker tone also left zero trace in the bridge capture — the pipe
  carries only the connected device's own audio, never the room. Mo's
  own voice test the same night closed it from the other side: he
  talked next to the TV for over two minutes; the built-in-mic recorder
  read peak = 1 for the full 130 seconds. Earlier rounds agree
  (Phase 0 ×6 postures; the LocalEar app itself, run on this TV, read
  −93.5 dBFS = true zero-fill).
- **Row 2 — remote by software.** The decompiled remote service has
  exactly one caller chain that can start a remote mic session, and
  both of its software callers sit *downstream* of a signal that only
  the remote's own firmware sends when its button is physically
  pressed. No setting, intent, or service call starts it (TRACKB
  verdict: button-only, closed permanently). The combination sweep
  then tried 33 injected button combinations over both routes
  (protocol + adb) — 33/33 negative; the remote's own counters never
  moved.
- **The 30-second fact (matters for row 3).** The one measured remote
  stream ended at exactly 30.000 seconds. The TV's code contains no
  30-second timer anywhere — that limit is the remote firmware's own
  stop. The TV cannot hold a session open past it and cannot extend
  it; after it ends, continuing means a fresh press (a fresh
  remote-originated start). Row 3's design has to live with
  press-per-answer, in ~30-second turns.
- **Nobody else has solved rows 1–2 either.** The FIND-ANYONE sweep
  (23 Dec, GitHub-wide, including the named authors' last-90-days
  activity) found no person or repo that has triggered this pipe for
  capture or captured a fenced TV mic from an ordinary app — on any
  brand. Every public "success" is a TV whose firmware never fenced
  the mic, a computer paired straight to a remote (row 6), or audio
  flowing phone → TV. The one shipped TV-intercom product (Mitmi)
  reached the same wall and routes around it with an external mic —
  the same shape as row 4.

---

# Part 2 — Opening the call from outside the house

## 2.1 What is verified (23 Dec 2026)

- **The TV answers from outside.** This morning عبدو connected to the
  TV over its Tailscale address (100.85.163.84) from outside the home
  network: **all three call ports (8899 audio, 8900 control, 8901 mic
  endpoint) accepted connections.** The outside door is open on the
  TV side. This matches the SPEC record: the prototype already answers
  on the TV's Tailscale IP, so the same build works off-LAN.
- **Mo's phone joined the same network today.** Mo installed Tailscale
  on his phone and logged in successfully (~09:40). His status bar
  shows the VPN key icon — Tailscale is up.
- **Why this morning's outside call failed — found and explained.** It
  was not the network. The phone app, after pairing, hides the address
  field by design and dials the address saved at pairing time. That
  address is the home Wi-Fi one (192.168.86.187) — found in the phone
  app's source (`proto/phone` MainActivity.java, lines 89 and 131:
  the saved-address default and the already-paired path). From outside,
  that address goes nowhere; the app sat at «بنتصل...» on 5G.
- **The fix is already tasked** into the v0.13 build (the same build as
  press-to-answer): the phone app will try **both** addresses by
  itself — home Wi-Fi first (fast at home), then the Tailscale address
  (works from anywhere) — with no typing, ever. That preserves Mo's
  standing rule: one tap, no codes, no addresses.

## 2.2 What is NOT yet verified

- **A complete outside call from Mo's phone has not happened yet.**
  TV side: proven reachable. Phone side: Tailscale installed and
  logged in. The middle — his phone app actually connecting over
  mobile data and a call running both legs — can only be proven with
  the v0.13 dual-address build in his hand (or a one-off re-pair at
  the Tailscale address). Until that test runs, "calling from outside"
  is *ready and explained*, not *demonstrated*.

## 2.3 Alternatives to Tailscale for outside access

Tailscale is what is set up now, on both ends, at no cost. The
alternatives, honestly:

| Route | How it works | Upside | Downside |
|-------|--------------|--------|----------|
| **Tailscale (current)** | Both devices join one private encrypted network (WireGuard underneath); the phone dials the TV's private 100.x address from anywhere | Already working on the TV; phone joined today; no ports opened on the home router; call traffic is encrypted and direct between devices | An app Mo keeps installed and logged in on his phone; the initial sign-in goes through Tailscale's service (call traffic itself does not) |
| **The production plan already in SPEC** — Railway signalling + WebRTC (DTLS-SRTP, +TURN relay when needed) | The product's long-term design: phones and TV find each other via a signalling service, media flows encrypted peer-to-peer, no VPN app on the phone | No Tailscale needed on anyone's phone; this is the design the finished product ships with | It is the Phase-1 product build — not built yet, so it cannot carry a call today; a TURN relay, when needed, is a running cost |
| **Home router port forwarding** | Open the TV's call ports to the whole internet on the home router | No extra app or account anywhere | The worst security of the three: the call ports face the entire internet, protected only by the pairing key. May not even be available if the home connection sits behind carrier-grade NAT (not checked). **Not recommended** |
| **Self-hosted VPN at home** (own WireGuard on home hardware) | Same idea as Tailscale, but the middle is Mo's own hardware instead of Tailscale's service | No third-party service at all | Needs an always-on device at home to run it plus setup and upkeep; no such spare hardware is in the house record. A bigger project than the call itself |

No new external service has been signed up for or adopted. Choosing
anything beyond the current Tailscale setup is Mo's decision.

---

# Open decisions for Mo

1. **Return leg:** accept the remote press-to-answer (v0.13, in build) as the way the kids reply — yes or no?
2. **Spare device:** is there any old Android phone or tablet in the house for the room-mic endpoint? (No record of one exists.)
3. **If no spare exists:** buy a cheap used Android to be the endpoint — yes or no?
4. **Eufy wired indoor cam** for its RTSP audio — buy one, or drop the idea?
5. **One-way now:** ship the proven Mo → TV leg as Phase 1 while the return leg is decided — yes or no?
6. **Outside access:** stay on Tailscale (free, already set up on both ends), with the production WebRTC route as the long-term replacement — or change direction?
7. **TCL enquiry:** the drafted question to TCL about the mic (written 22 Dec, zero personal details) is still unsent — send it, or drop it?
