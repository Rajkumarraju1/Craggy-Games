# Craggy Games — Ads Pre-Production Checklist

Status date: 2026-09-22 · Code state frozen: Phases A–D complete, 66/66 tests passing.

**Legend**
- ✅ COMPLETED — done in the current build, no further action.
- 🔎 VERIFY — requires checking external terms/documentation (not a code task).
- ⚠️ BEFORE RELEASE — required immediately before shipping; do not skip.

The ad implementation is frozen at the tested state (Google test IDs only, kill switch
working, UMP consent flow working, banner + gated interstitial working). Nothing in
this checklist changes code. Source of truth for current behavior:
`ads/AdConfig.kt`, `ads/InterstitialPolicy.kt`, `ads/AdsController.kt`,
`ads/AdsSdk.kt`, `ads/ConsentManager.kt`, `ads/ui/AdBanner.kt`.

---

## 1. CrazyGames terms — VERIFY before enabling app-level ads

Status: **🔎 VERIFY — not verified. No assumption made either way.**

The app embeds 65 CrazyGames games in a WebView (`provider = "crazygames"`,
hosts allowlisted in `ProviderConfig`). Our own AdMob interstitials/banners are
**app-level** — they are not CrazyGames' in-game ads. What must be confirmed from
CrazyGames' *current, official* materials (read the pages; do not rely on memory or
on this document):

- [ ] Developer/publisher terms at `https://developer.crazygames.com/` and site
      terms at `https://www.crazygames.com/terms-and-conditions`: is embedding their
      games inside a third-party **native Android app WebView** permitted at all?
      (Their docs are written for websites; native-app embedding may be unaddressed
      or explicitly restricted.)
- [ ] Whether their distribution/embedding terms allow the **embedding host** (us)
      to run its **own advertising** around the embedded game (interstitials on
      game→home transitions, banners on the home screen), or whether ads around
      the game must be theirs exclusively.
- [ ] Their SDK/ads model: CrazyGames games normally show ads through the
      CrazyGames SDK inside the game. Confirm our app-level interstitial does not
      violate an exclusivity clause or break their ad waterfall.
- [ ] Attribution/branding requirements (any required logo, "powered by", or
      game-source labeling when embedding outside their site).
- [ ] Any traffic-source or revenue-share obligations that a native app triggers.

**Decision rule:** if native WebView embedding + surrounding app-level ads are not
clearly permitted, add `"crazygames"` to `AdConfig.interstitialBlockedProviders`
(and consider whether the provider can remain in the catalog at all).

## 2. GameMonetize terms — VERIFY before enabling app-level ads

Status: **🔎 VERIFY — not verified. No assumption made either way.**

The app embeds ~5,000 GameMonetize games (`provider = "gamemonetize"`, playable
hosts `html5.gamemonetize.co` / `html5.gamemonetize.games`). Check current official
pages: `https://gamemonetize.com/` (publisher/developer), `https://gamemonetize.com/faq`,
`https://gamemonetize.com/games-to-embed-on-website`, and the RSS/JSON feed terms at
`https://gamemonetize.com/rss-builder`:

- [ ] Is the RSS/JSON feed licensed for use inside a **native mobile app**, or
      website-only? (Their embedding story is iframe/website-oriented; confirm
      native app distribution is allowed.)
- [ ] Does GameMonetize's revenue model assume **their** ads run inside the games?
      If so, confirm our app-level interstitial/banner does not breach their
      monetization terms or revenue-share agreement.
- [ ] Feed usage rules: refresh frequency, caching, metadata redistribution limits
      (our app caches the normalized catalog locally — confirm that is permitted).
- [ ] Attribution requirements for embedded games.
- [ ] Payout/account prerequisites if any GameMonetize-side revenue is expected.

**Decision rule:** same as above — unresolved terms → add `"gamemonetize"` to
`interstitialBlockedProviders` (or hold the whole ad launch).

## 3. Provider restrictions configuration — depending on findings

Status: **⚠️ BEFORE RELEASE (config only, no code changes needed).**

The mechanism already exists and is tested (fail-closed):
`AdConfig.interstitialBlockedProviders: Set<String>` — default `emptySet()`
(i.e., **no speculative restrictions** are currently applied to either provider;
`InterstitialPolicy` enforces the list and treats an unknown provider as blocked
whenever a non-empty list exists).

| Findings from §1/§2 | Configuration to set |
|---|---|
| Both providers permit app-level ads | Keep `emptySet()` |
| Only CrazyGames permits | `setOf("gamemonetize")` |
| Only GameMonetize permits | `setOf("crazygames")` |
| Neither permits / unresolved | Hold ads launch entirely (`adsEnabled = false`) or keep both blocked |
| Provider not listed (future/unknown) | Automatically blocked whenever the list is non-empty (fail-closed — already implemented and tested) |

Reminder: this gate only restricts **interstitials tied to the game just played**
(`lastEndedSessionProvider`). Home-screen banners are global — if either provider
objects to banners too, the answer is the master `adsEnabled` switch or banner
removal, not this list.

## 4. AdMob account / app registration

Status: **⚠️ BEFORE RELEASE.**

- [ ] Create/sign in to an AdMob account; add the app (Android, package
      `com.rkdevstudios.craggygames`). It can be added as "not yet published" first.
- [ ] Create two ad units: **adaptive banner** and **interstitial**. Do not create
      rewarded/native units (not implemented).
- [ ] Set app/ad-unit content ratings consistent with the catalog (casual games,
      non-adult). Keep the app out of the Play "Families" program (catalog is not
      families-certified) and design ads accordingly.
- [ ] Link the AdMob app to the Play listing once published (AdMob → App settings).
- [ ] Note the IDs produced — these feed §7 (replacement procedure).

## 5. UMP / privacy policy

Status: implementation ✅ COMPLETED (UMP 3.2.0 wired, consent form, re-openable
privacy entry point on the settings gear). The remaining items are content/admin:

- [ ] ⚠️ Write and host a **privacy policy URL** (required by Play and AdMob). It
      must disclose: collection/use of advertising ID and device identifiers,
      approximate location/IP for ad purposes, third-party ad serving (Google/
      AdMob), and that third-party games (CrazyGames/GameMonetize hosts) are
      loaded in a WebView and may set their own cookies/storage.
- [ ] ⚠️ In AdMob: Privacy & messaging → create a GDPR message (and any other
      required messages) under the **same AdMob app ID** used in production, so
      UMP actually finds a published form for our app.
- [ ] 🔎 Confirm the UMP flow on a device in an EEA/UK geography (form must appear)
      vs. a non-regulated geography (no form, consent auto-NOT_REQUIRED).
- [ ] ✅ In-app: users can re-open choices anytime via the settings gear
      (`AdsController.showPrivacyOptions()`), and revoking consent drops the
      banner/ready ads mid-session (implemented + verified).

## 6. Google Play Data Safety — to confirm before publishing

Status: **⚠️ BEFORE RELEASE — currently NOT declared; do not publish before
configuring.** Expected disclosures once production ads are on:

- **Data collected / shared with third parties (Google ad serving):**
  - Device or other IDs (advertising ID) — Analytics, Advertising/Marketing, Developer communications not applicable; shared.
  - Approximate location (IP-derived) — Advertising/Marketing; shared.
  - App interactions / ad interactions (views, clicks, conversions) — Analytics; shared.
  - Diagnostics (crash/security logs from the ad SDK) — Analytics; shared.
- **Data NOT collected by the app itself:** no name/email/account, no user content,
  no health/finance, no precise location, no contacts/photos. The app's own
  storage (favorites, recently played, catalog cache) stays on-device and is not
  transmitted.
- [ ] Confirm the final form against AdMob's published Google Play Data-safety
      disclosures for the Mobile Ads SDK version shipped (re-check at release time
      — Google updates these).
- [ ] Confirm the Play listing's Ads declaration ("contains ads") and ad content
      rating match the AdMob configuration.
- [ ] Complete the Data-safety form *after* §4/§5 so IDs and messaging exist.

## 7. Production AdMob ID replacement procedure

Status: **⚠️ BEFORE RELEASE — procedure only; no IDs exist yet.**

Current state (audited 2026-09-22): exactly three Google test IDs, all in
`ads/AdsSdk.kt` + one in `app/src/main/AndroidManifest.xml` line 25
(`ca-app-pub-3940256099942544~3347511713`). Zero production IDs anywhere.

1. Register the app in AdMob (§4); note: production **app ID**, production
   **banner unit ID**, production **interstitial unit ID**.
2. Replace the `android:value` of `APPLICATION_ID` meta-data in
   `AndroidManifest.xml` with the production **app ID** (the SDK refuses to init
   with a mismatched app ID — this one is mandatory at release).
3. Replace `TEST_BANNER_AD_UNIT_ID` and `TEST_INTERSTITIAL_AD_UNIT_ID` in
   `ads/AdsSdk.kt` with production unit IDs (rename constants or add a
   production pair; keep the test values available for tests/debug builds).
4. Preferred shape: keep production IDs **out of source control** — e.g.
   `local.properties`/CI-injected manifest placeholder + `BuildConfig` fields, or
   a debug/release source-set split. Do not commit real IDs.
5. Keep your own devices registered as **AdMob test devices** for post-swap QA so
   you never generate accidental impressions on production IDs before launch.
6. Rebuild, re-run the full test suite, re-run the §9 device checklist.

## 8. Release build / R8 verification

Status: **⚠️ BEFORE RELEASE — R8 is currently DISABLED** (`isMinifyEnabled = false`
in `app/build.gradle.kts` release block; versionCode 2 / versionName 2.0).

- [ ] Decide ship size vs. safety: the current GMA/UMP stack is known to work
      without R8 in debug; enabling R8 is optional but recommended (smaller APK,
      Play requires targetSdk-sane release builds either way).
- [ ] If enabling: set `isMinifyEnabled = true` (+ `isShrinkResources = true`),
      then verify GMA/UMP keep rules — current consumer rules usually suffice;
      add `-keep` only if release crashes show obfuscated ad classes.
- [ ] Run `assembleRelease` (signed) and perform the §9 checklist **on the release
      build**, not only debug: ad load, consent form, banner render, interstitial
      show/block paths, WebView games from both providers.
- [ ] Confirm no debug/test leftovers in release: test IDs must be gone, kill
      switch position reviewed (`AdConfig.adsEnabled`), gate diagnostics logging
      reviewed (`AdsController` logs) and quieted if too chatty.
- [ ] Re-audit IDs on the release artifact (§9 last item).

## 9. Final physical-device checklist (registered test devices)

Status: **⚠️ BEFORE RELEASE** (debug-build version already executed in Phase D;
repeat after §7/§8 with production IDs + test-device registration).

1. [ ] Fresh install → first launch: banner renders between content and bottom
       nav; no interstitial before any gameplay.
2. [ ] Consent: EEA-simulated run shows the UMP form; privacy gear re-opens it;
       revoked consent stops the banner mid-session; restored consent re-arms it.
3. [ ] Abandoned game (open, back within ~2–3 s) → return home → **no interstitial**.
4. [ ] Meaningful game (> 10 s threshold) → back to home → interstitial shows
       (ad available) — confirm Home is visible *behind* the ad flow, WebView gone.
5. [ ] Immediate second meaningful game → **blocked** (120 s cooldown / min-games).
6. [ ] Frequency cap: 3rd interstitial allowed, 4th blocked within one session;
       force-stop → relaunch resets the session cap.
7. [ ] Ad unavailable path (airplane mode): game→home works normally, no crash,
       no wait, no deadlock; recovers when the network returns (bounded retry).
8. [ ] Rapid back-presses / repeat game opens → no duplicate shows, no crash.
9. [ ] Rotation + background/foreground during a game and during ad display →
       no crash, policy stays correct (no double count).
10. [ ] WebView purity: interstitial never appears over/inside a game; verify for
      at least one CrazyGames and one GameMonetize game.
11. [ ] Kill switch: flip `adsEnabled = false` in a local build → app identical to
      pre-ads behavior (no consent traffic, no banner, no events).
12. [ ] Scroll performance spot-check of the 5,000+ catalog with the banner active
      (no new jank vs. Phase C measurements).
13. [ ] Final audit: `grep -rn "ca-app-pub"` on the release source/artifact → only
      production IDs (post-§7) or only test IDs (pre-swap); nothing else.

## 10. Status summary

**✅ Already completed (in the frozen build):**
- Ad policy layer (Phase A): meaningful-play threshold (10 s), cooldown 120 s,
  min-games 1, session cap 3 — all centralized in `AdConfig`, unit-tested.
- AdMob SDK 24.5.0 + UMP 3.2.0 integration (Phase B/C): consent flow, adaptive
  banner (correct slot, never in the grid), gated interstitial (test IDs only),
  bounded retry, main-thread load fix, no-SDK leakage past `AdsController`.
- Hardening (Phase D): privacy entry point on the settings gear, consent-revocation
  re-sync, provider-restriction config point (`interstitialBlockedProviders`,
  fail-closed), session semantics documented (one process lifetime = one session),
  lifecycle/leak audit, 66/66 tests passing, on-device A–F verification.

**🔎 Still requiring verification (external, not code):**
- CrazyGames terms: native-app WebView embedding + surrounding app-level ads (§1).
- GameMonetize terms: native-app feed/embedding use + our ads vs. their monetization (§2).
- UMP form behavior in a real EEA/UK geography (§5).
- Final Data-safety wording vs. the SDK version shipped (§6).

**⚠️ Required immediately before release:**
- Set `interstitialBlockedProviders` per §3 findings (or hold the ad launch).
- AdMob app + 2 ad-unit registration; GDPR message published (§4/§5).
- Privacy policy written and hosted (§5).
- Production ID swap per §7 (manifest app ID + two unit IDs, out of VCS).
- R8 decision + signed `assembleRelease` pass with the §9 checklist re-run (§8).
- Play Console: Data-safety form, "contains ads" declaration, content rating (§6).

Nothing in this document was implemented; the codebase remains frozen at the
Phase D tested state.
