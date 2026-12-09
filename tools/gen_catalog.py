"""One-off: convert recovered catalog TSV into Kotlin GameCatalog snippet.

Inputs (in the recovery temp dir): catalog.tsv, old_thumbs.txt, old_thumbs_new.txt
Output: catalog_snippet.kt next to the inputs.
"""
import re
import sys

SRC = sys.argv[1] if len(sys.argv) > 1 else "."

# slug -> old APK verified-live thumbnail (fallback)
old = {}
for line in open(f"{SRC}/old_thumbs.txt", encoding="utf-8"):
    u = line.strip().split("?")[0]
    if not u:
        continue
    m = re.match(r"https://imgs\.crazygames\.com/games/([^/]+)/", u)
    if m:
        old[m.group(1)] = u
for line in open(f"{SRC}/old_thumbs_new.txt", encoding="utf-8"):
    u = line.strip()
    if not u:
        continue
    m = re.match(r"https://imgs\.crazygames\.com/([^/]+?)(?:_16x9)?/\d+/[^/]+$", u)
    if m:
        slug = m.group(1)
        if slug not in old:
            old[slug] = u
# legacy format without _16x9 segment: imgs.crazygames.com/{slug}/{ts}/{slug}-cover
for line in open(f"{SRC}/legacy_thumbs.txt", encoding="utf-8"):
    u = line.strip().split("?")[0]
    if not u:
        continue
    m = re.match(r"https://imgs\.crazygames\.com/([a-z0-9-]+)/\d+/[^/]+-cover$", u)
    if m and m.group(1) != "games":
        slug = m.group(1)
        if slug not in old:
            old[slug] = u


def esc(s: str) -> str:
    return s.replace("\\", "\\\\").replace('"', '\\"').replace("$", "\\$")


def param(u: str, q=75, w=512, h=None, crop=True) -> str:
    if not u:
        return ""
    u = u.split("?")[0]  # strip any pre-existing query params
    p = f"metadata=none&quality={q}&width={w}"
    if h:
        p += f"&height={h}&fit=crop"
    elif crop:
        p += "&fit=crop"
    return u + "?" + p


def orient_code(o: str) -> str:
    return {
        "PORTRAIT": "Orientation.PORTRAIT",
        "LANDSCAPE": "Orientation.LANDSCAPE",
    }.get(o, "Orientation.UNSPECIFIED")


rows = []
for line in open(f"{SRC}/catalog.tsv", encoding="utf-8"):
    parts = line.rstrip("\n").split("\t")
    if len(parts) < 7:
        continue
    slug, name, orient, cat, hier, t16, t11 = parts
    if not name:
        continue
    thumb = t16
    if not thumb and slug in old:
        thumb = old[slug]
    rows.append(
        (
            name,
            slug,
            orient_code(orient),
            cat,
            hier,
            param(thumb),
            param(t11, w=640, h=640),
        )
    )

rows.sort(key=lambda r: r[0].lower())

lines = []
for name, slug, orient, cat, hier, th16, th11 in rows:
    lines.append(
        "    Game(\n"
        f'        title = "{esc(name)}",\n'
        f'        slug = "{slug}",\n'
        f'        thumbnailUrl = "{esc(th16)}",\n'
        f'        squareImageUrl = "{esc(th11)}",\n'
        f'        gameUrl = "https://www.crazygames.com/game/{slug}",\n'
        f'        category = "{esc(cat)}",\n'
        f'        tags = "{esc(hier)}",\n'
        f"        orientation = {orient},\n"
        '        provider = "crazygames",\n'
        "    ),"
    )

out = "private val allGames = listOf(\n" + "\n".join(lines) + "\n)\n"
open(f"{SRC}/catalog_snippet.kt", "w", encoding="utf-8").write(out)
print("games written:", len(lines))
