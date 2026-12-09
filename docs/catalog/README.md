# Refreshable Game Catalog

The game catalog is no longer baked into the APK only. On every app start
the app refreshes every configured provider and merges the results into
one deduplicated list. The list bundled in the APK (`GameCatalog.kt`)
stays as the offline / first-launch fallback.

## Providers

| Provider id | Source | Fallback | WebView hosts (`ProviderConfig.kt`) |
|---|---|---|---|
| `crazygames` | Hosted `games.json` (this document) | 65 bundled games | `crazygames.com` |
| `gamemonetize` | GameMonetize publisher RSS/JSON feed | Last cached GameMonetize copy (none on first launch) | `html5.gamemonetize.co`, `html5.gamemonetize.games` |

Provider ids are constants on `ProviderConfigs` (`ProviderConfig.kt`) and
travel on every `Game` (`Game.provider`). The WebView allowlist is
host-specific per provider — for GameMonetize only the two `html5.*`
game-embed hosts are navigable; the portal hosts (`gamemonetize.com`)
are deliberately NOT allowed, and top-level navigations to anything else
open in the external browser.

## How it works

1. App starts with the merged catalog (bundled CrazyGames games + any
   previously cached GameMonetize games) so the home screen is never empty.
2. `CatalogRemoteSource` fetches the hosted `games.json` over HTTPS and
   `GameMonetizeRemoteSource` fetches the GameMonetize feed, in parallel
   (10s timeouts each).
3. Both responses are validated entry-by-entry (see schemas below); a
   valid catalog is cached to internal storage — **each provider to its
   own separate cache file** (`cached_games.json` /
   `cached_games_gamemonetize.json`). A provider's cache is never
   overwritten with an empty response, so the bundled CrazyGames fallback
   can never be clobbered by a bad fetch.
4. `GameRepository` normalizes categories across the batch (below), then
   `CatalogMerger` merges and deduplicates the two lists (below), and
   publishes the result to `gamesFlow`; the home screen recomputes
   featured / popular / categories / grid automatically.
5. The sources fail independently: if GameMonetize is offline or returns
   malformed data, the CrazyGames catalog is unaffected (and vice versa).
   A failed provider simply contributes its cache, or nothing if there is
   no cache yet. The app never crashes or blanks on a provider failure.

## Category normalization

Providers style the same category differently, which would otherwise
produce duplicate chips (`.IO` vs `.io`) and filters that miss games.
`GameCategories` (`data/GameCategories.kt`) normalizes every category at
the data layer, before the UI sees the catalog:

- The **key** of a category is its trimmed, lowercased name with internal
  whitespace collapsed (`" .IO "` and `".io"` share the key `".io"`;
  `"  Action  "`, `"Action"`, and `"ACTION"` share `"action"`).
- One **display name** is chosen per key: the first variant seen during the
  merge, with the CrazyGames contribution normalized first — so curated
  spellings (`.io`, `Puzzle`) win over provider spellings (`.IO`,
  `Puzzles`).
- Filtering is key-based: `byCategory(".IO")` and `byCategory(".io")`
  return the same games from both providers. Chips therefore can never
  show two spellings of one category, and any future provider (or a
  sloppy hosted edit like `" Action "`) cannot introduce duplicates.
- Only category strings are rewritten. Titles, tags, slugs, provider ids,
  and URLs are untouched. Case-only twins of *different* categories
  (e.g. a hypothetical `Card` vs `card`) would also merge — that is the
  intended trade for a duplicate-free chip bar.
- **Synonyms**: spellings that differ by more than case/whitespace but
  mean the same category are merged through the config-driven `SYNONYMS`
  table in `GameCategories.kt` — one `"their-spelling" to
  "our-spelling"` line per pair, applied to the normalized key:

  | Provider spelling | Canonical key | Display name shown |
  |---|---|---|
  | `Puzzles` (GameMonetize) | `puzzle` | `Puzzle` |

  This is the extension point for future providers: merge a new spelling
  by adding one line, with no other code change. Entries must already be
  lowercase with single spaces; chains (`a -> b -> c`) are not resolved —
  point every spelling directly at its canonical key.

The bundled catalog is normalized with the same rules when it seeds the
repository, so the first frame already shows canonical chips. On the
current catalogs, normalization collapses 29 raw provider spellings into
27 categories (`.IO`+`.io`, `Puzzles`+`Puzzle`).

## The JSON schema

```json
{
  "version": "20260919183000",
  "games": [
    {
      "title": "Paint the Flag",
      "slug": "paint-the-flag",
      "thumbnailUrl": "https://imgs.crazygames.com/...?metadata=none&quality=75&width=512&fit=crop",
      "squareImageUrl": "https://imgs.crazygames.com/...?metadata=none&quality=75&width=640&height=640&fit=crop",
      "gameUrl": "https://www.crazygames.com/game/paint-the-flag",
      "category": "Puzzle",
      "tags": "Puzzle/Logic",
      "orientation": "PORTRAIT",
      "provider": "crazygames"
    }
  ]
}
```

| Field | Required | Notes |
|---|---|---|
| `title` | yes | Display name shown on cards. |
| `slug` | yes | Unique, URL-safe id. Used by favorites/recents storage and the `game/{slug}` route — **never change a slug once published**, or players lose that game's favorite/recent state. |
| `thumbnailUrl` | yes | 16:9 image, must start with `https://`. |
| `squareImageUrl` | no | 1:1 image for hero cards; empty string means not available. |
| `gameUrl` | yes | Page the WebView loads; must start with `https://`. |
| `category` | no | Primary category; feeds the category chips. |
| `tags` | no | Slash-separated path, e.g. `Puzzle/Logic`; the last segment becomes the card chip. |
| `orientation` | no | `UNSPECIFIED` (default), `PORTRAIT`, or `LANDSCAPE`. Locks the game screen. |
| `provider` | no | Which provider serves the game. Must match an entry in `ProviderConfigs.kt`; entries with an unregistered provider get a locked-down WebView (all in-page navigation goes to the browser). Older files without the field are treated as `crazygames`. |

Adding a third provider later means: one `ProviderConfig` entry (allowed
hosts), one remote source class implementing the same
`load(): FetchResult` shape, a `provider` constant, a slot in
`GameRepository`'s merge, and this document. No UI or WebView changes.

Entries that are missing required fields or use non-HTTPS URLs are
silently skipped, so a bad hand-edit can't break the whole catalog
(as long as the JSON itself still parses).

## GameMonetize provider

`GameMonetizeRemoteSource` consumes the provider's public publisher feed
(the one generated by their [RSS Builder](https://gamemonetize.com/rss-builder)):

```
https://rss.gamemonetize.com/rssfeed.php?format=json
```

This URL is the provider's single configuration point, declared once on
`GameMonetizeRemoteSource.feedUrl` — no publisher credentials or API keys
are involved (and none may be committed; if a publisher-account feed is
ever adopted, its URL belongs in that one property).

**Feed mechanics (verified against the live feed):** the documented
`gamemonetize.com/rss.php` endpoint 301-redirects to the host above but
mangles query params on the way, so the app calls the upstream host
directly. The upstream endpoint serves the **full catalog** (~5000
games, ~4.3 MB) and ignores `num` — there is no server-side paging.
Because of that, the source is cache-first with a 24-hour freshness
window: the feed is fetched at most once per day per install, and the
cached copy is used otherwise. A fresh cache short-circuits the network
entirely on most launches.

Feed entry fields and how they map to our `Game` model:

| Feed field | Used for | Notes |
|---|---|---|
| `id` | `slug` = `gamemonetize-{id}` | Stable unique id — **never the title**, which collides and changes. |
| `title` | `title` | Required, non-blank. |
| `url` | `gameUrl` | Must be HTTPS. This is the provider's **direct playable embed URL** (`https://html5.gamemonetize.co/{gameId}/…`); the GameMonetize game-info page is never loaded in the WebView. |
| `thumb` | `thumbnailUrl` | Must be HTTPS (512×384). The feed field is named `thumb` (`thumbnail` accepted as an alias). No square art in the feed, so `squareImageUrl` stays empty. |
| `category` | `category` | Provider's own taxonomy, joins the shared category chips. |
| `tags` | `tags` | Comma-separated tags from the feed. |
| `width`, `height` | `orientation` | Derived: wider than tall → `LANDSCAPE`, taller → `PORTRAIT`, square/missing → `UNSPECIFIED`. Both-or-neither: half-specified dimensions reject the entry. |
| `description`, `instructions` | (validated, not stored) | No counterpart in the current `Game` model. |

**Entry rejection rules** (a rejected entry never fails the feed):
no id, blank title, non-HTTPS `url` or `thumbnail`, half-specified
dimensions. The same rules are mirrored in `tools/fetch_gamemonetize.py`
for offline analysis.

**Merging:** `CatalogMerger` normalizes titles (lowercase, strip all
non-alphanumerics, collapse whitespace) and keeps one game per normalized
title and per slug. CrazyGames entries are added first and always win
collisions — they are the curated, hand-verified original catalog whose
slugs players already have in favorites/recents. Unique GameMonetize
games always pass through; only duplicates are dropped. Per-provider
counts are logged (`GameRepository`) and exposed via
`GameRepository.lastMergeStats`.

**GameMonetize failure behavior:** network error or a feed with zero
valid games → the last cached GameMonetize copy is used; no cache → the
GameMonetize contribution is empty for this session. CrazyGames games
are always unaffected.

**Offline analysis:** `python tools/fetch_gamemonetize.py` fetches the
live feed and applies exactly the same validation/normalization/dedup
rules as the app, printing the import/reject/dedup numbers (useful to
preview what an app refresh will import).

## Updating the catalog (no app update needed)

1. Edit `games.json` — add, remove, or reorder games, or refresh
   thumbnail URLs. Keep the schema above.
2. Upload it to your HTTPS host at the URL configured in
   `CatalogRemoteSource.catalogUrl` (currently
   `https://rkdevstudios.com/craggygames/games.json`).
   Any static host works — GitHub Pages, S3, your own server. HTTPS is
   mandatory; the app rejects cleartext.
3. Users get the new catalog on their next app launch. No cache-busting
   is needed for adds/edits; if a CDN caches aggressively, bump
   `version` (and/or use short CDN TTLs) and consider hosting
   `games.json?v=<date>` style URLs.

## Regenerating the bundled export

`games.json` is generated from the bundled catalog so the two never drift:

```
python tools/export_catalog.py
```

This parses `GameCatalog.kt` and rewrites `docs/catalog/games.json`
(including a fresh `version` timestamp). Run it after changing the
bundled list, then upload the result.

## Hosting checklist

- [ ] HTTPS URL reachable from mobile networks
- [ ] Small file (~65 games ≈ 25 KB) — no special hosting requirements
- [ ] `CatalogRemoteSource.catalogUrl` points at the uploaded file
- [ ] After first upload, cold-start the app once with the network on and
      confirm a newly added game appears on the home screen
