# Owner confirmations required

These items are intentionally marked in the policy (or left as placeholders)
because the exact production configuration is not yet confirmed. Nothing below
is invented — each point needs a decision or a fact only the owner can supply.

## 1. Contact address (section 9 of the policy)

The "Contact" line in `index.html` is a clearly marked placeholder:

```
[ contact email to be published here — placeholder pending ]
```

Required before the policy can be linked from the app / Play Console:
a real, monitored email address (e.g. a `rkdevstudios…` address).

## 2. Production advertising configuration (section 5 of the policy)

Section 5 states that Craggy Games itself operates no servers and collects no
personal data, and describes AdMob processing only at SDK-documentation level,
with an explicit note that the final picture depends on the production
advertising configuration. Before release, confirm:

- Production AdMob app ID + banner/interstitial unit IDs are registered.
- The Google Play **Data Safety** form matches what AdMob processes
  (advertising ID, approximate location from IP, app interactions, etc. —
  see the pre-production checklist in the app repo:
  `docs/ads-preproduction-checklist.md`).
- This page's wording is re-checked against the final Data Safety answers.

## 3. Provider permission for app-level ads (advisory)

The policy does not claim any provider permission. Before enabling ads with
CrazyGames/GameMonetize games, verify their publisher terms (same checklist as
above). If verification changes what the app does, update sections 2–3 here.

## 4. Effective date

Set to September 22, 2026 (today). Adjust if the policy is first published on
a different date.
