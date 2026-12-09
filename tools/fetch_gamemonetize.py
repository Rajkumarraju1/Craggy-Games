#!/usr/bin/env python3
"""Fetch the GameMonetize feed and preview the app-side import result.

Applies exactly the same validation, normalization, and deduplication
rules as the Android code (GameMonetizeRemoteSource /
gameMonetizeGamesFromJsonArray + CatalogMerger) so the numbers printed
here match what the app will do with the same feed:

  - slug = "gamemonetize-{id}"
  - require id, title, https url (direct playable embed), https thumbnail
  - dimensions must be paired (both present or both absent)
  - orientation derived from width/height
  - title normalization: lowercase, non-alphanumerics -> spaces, trim
  - CrazyGames entries first, always win duplicates

Usage:
    python tools/fetch_gamemonetize.py [--num 100] [--out FILE]
"""

from __future__ import annotations

import argparse
import json
import re
import sys
import urllib.request

# Direct upstream feed host (the documented rss.php endpoint 301-redirects
# here and mangles query params). Upstream ignores `num` and serves the
# full catalog (~5000 entries, ~4 MB).
DEFAULT_FEED = "https://rss.gamemonetize.com/rssfeed.php?format=json"

CRAZYGAMES_SLUGS: set[str] = set()
CRAZYGAMES_TITLES: set[str] = set()
CRAZYGAMES_TITLES_INITIAL: set[str] = set()


def load_bundled_crazygames(path: str) -> int:
    """Load the bundled CrazyGames slugs/titles from GameCatalog.kt."""
    text = open(path, encoding="utf-8").read()
    slugs = re.findall(r'slug\s*=\s*"([^"]+)"', text)
    titles = re.findall(r'title\s*=\s*"([^"]+)"', text)
    for s in slugs:
        CRAZYGAMES_SLUGS.add(s)
    for t in titles:
        CRAZYGAMES_TITLES.add(normalize_title(t))
    CRAZYGAMES_TITLES_INITIAL.update(CRAZYGAMES_TITLES)
    return len(slugs)


def normalize_title(title: str) -> str:
    return re.sub(r"[^a-z0-9]+", " ", title.lower()).strip()


def entry_is_rejected(item: dict) -> str:
    """Return a rejection reason, or "" if the entry is importable."""
    game_id = (item.get("id") or "").strip()
    title = (item.get("title") or "").strip()
    play_url = (item.get("url") or "").strip()
    thumb = ((item.get("thumb") or item.get("thumbnail")) or "").strip()
    if not game_id:
        return "no id"
    if not title:
        return "no title"
    if not play_url.startswith("https://"):
        return "non-https or missing url"
    if not thumb.startswith("https://"):
        return "non-https or missing thumbnail"
    width = int(item.get("width") or 0)
    height = int(item.get("height") or 0)
    if (width > 0) != (height > 0):
        return "half-specified dimensions"
    return ""


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--num", type=int, default=100)
    parser.add_argument("--out", default="", help="optional path to dump imported games as JSON")
    args = parser.parse_args()

    catalog_path = "app/src/main/java/com/rkdevstudios/craggygames/data/GameCatalog.kt"
    bundled = load_bundled_crazygames(catalog_path)
    print(f"Bundled CrazyGames entries: {bundled}")

    feed_url = DEFAULT_FEED
    req = urllib.request.Request(feed_url, headers={"User-Agent": "craggygames-catalog-tool/1.0"})
    try:
        with urllib.request.urlopen(req, timeout=15) as resp:
            feed = json.loads(resp.read().decode("utf-8"))
    except Exception as exc:  # noqa: BLE001 - report and fail like the app's UNAVAILABLE
        print(f"FEED FAILED: {exc}")
        return 1

    print(f"Feed entries received: {len(feed)}")

    imported: list[dict] = []
    rejected: list[tuple[str, str]] = []
    deduped: list[tuple[str, str]] = []

    for item in feed:
        reason = entry_is_rejected(item)
        if reason:
            rejected.append(((item.get("title") or "?"), reason))
            continue
        slug = f"gamemonetize-{(item.get('id') or '').strip()}"
        title_key = normalize_title(item["title"])
        if slug in CRAZYGAMES_SLUGS:
            deduped.append((item["title"], "slug collision with bundled CrazyGames"))
            continue
        if title_key in CRAZYGAMES_TITLES:
            reason = (
                "duplicate of bundled CrazyGames"
                if title_key in CRAZYGAMES_TITLES_INITIAL
                else "duplicate of another GameMonetize entry"
            )
            deduped.append((item["title"], reason))
            continue
        CRAZYGAMES_SLUGS.add(slug)
        CRAZYGAMES_TITLES.add(title_key)
        width = int(item.get("width") or 0)
        height = int(item.get("height") or 0)
        orientation = (
            "LANDSCAPE" if width > height
            else "PORTRAIT" if height > width
            else "UNSPECIFIED"
        )
        imported.append(
            {
                "title": item["title"],
                "slug": slug,
                "thumbnailUrl": item["thumb"],
                "gameUrl": item["url"],
                "category": (item.get("category") or "").strip(),
                "tags": (item.get("tags") or "").strip(),
                "orientation": orientation,
                "provider": "gamemonetize",
            }
        )

    print(f"\nImported GameMonetize games: {len(imported)}")
    print(f"Rejected:                    {len(rejected)}")
    for title, reason in rejected:
        print(f"  - {title!r}: {reason}")
    print(f"Deduplicated vs CrazyGames:  {len(deduped)}")
    for title, reason in deduped:
        print(f"  - {title!r}: {reason}")
    print(f"Merged total:                {bundled + len(imported)}")

    if args.out:
        with open(args.out, "w", encoding="utf-8") as fh:
            json.dump(imported, fh, indent=2)
        print(f"\nImported games written to {args.out}")

    return 0


if __name__ == "__main__":
    sys.exit(main())
