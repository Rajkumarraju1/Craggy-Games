#!/usr/bin/env python3
"""Export the bundled game catalog to a hosted-catalog JSON file.

Parses app/src/main/java/com/rkdevstudios/craggygames/data/GameCatalog.kt
and writes docs/catalog/games.json in the schema documented in
docs/catalog/README.md. Upload that file to your HTTPS host so installed
apps can refresh their catalog without an app update.

Usage:
    python tools/export_catalog.py
"""

import json
import re
import sys
from datetime import datetime, timezone
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
CATALOG_KT = ROOT / "app/src/main/java/com/rkdevstudios/craggygames/data/GameCatalog.kt"
OUTPUT_JSON = ROOT / "docs/catalog/games.json"


def main() -> int:
    text = CATALOG_KT.read_text(encoding="utf-8")

    # Split into Game(...) constructor blocks and pull out the named args.
    pattern = re.compile(
        r'Game\(\s*'
        r'title\s*=\s*"(?P<title>[^"]*)"\s*,\s*'
        r'slug\s*=\s*"(?P<slug>[^"]*)"\s*,\s*'
        r'thumbnailUrl\s*=\s*"(?P<thumbnailUrl>[^"]*)"\s*,\s*'
        r'squareImageUrl\s*=\s*"(?P<squareImageUrl>[^"]*)"\s*,\s*'
        r'gameUrl\s*=\s*"(?P<gameUrl>[^"]*)"\s*,\s*'
        r'category\s*=\s*"(?P<category>[^"]*)"\s*,\s*'
        r'tags\s*=\s*"(?P<tags>[^"]*)"\s*,\s*'
        r'orientation\s*=\s*Orientation\.(?P<orientation>[A-Z]+)\s*,\s*'
        r'(?:provider\s*=\s*"(?P<provider>[^"]*)"\s*,\s*)?'
        r'\)',
        re.DOTALL,
    )

    games = [m.groupdict() for m in pattern.finditer(text)]
    if not games:
        print("ERROR: no games parsed from GameCatalog.kt — did the format change?")
        return 1

    # Fill the default for entries generated before the provider field
    # existed; the app parses the field the same way (see Game.kt).
    for game in games:
        if not game["provider"]:
            game["provider"] = "crazygames"

    document = {
        "version": datetime.now(timezone.utc).strftime("%Y%m%d%H%M%S"),
        "games": games,
    }

    OUTPUT_JSON.parent.mkdir(parents=True, exist_ok=True)
    OUTPUT_JSON.write_text(
        json.dumps(document, indent=2, ensure_ascii=False) + "\n",
        encoding="utf-8",
    )
    print(f"Exported {len(games)} games -> {OUTPUT_JSON.relative_to(ROOT)}")
    print("Next: upload it to the HTTPS URL set in CatalogRemoteSource.catalogUrl.")
    return 0


if __name__ == "__main__":
    sys.exit(main())
