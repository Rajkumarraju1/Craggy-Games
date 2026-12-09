"""One-off measurement: category count before/after normalization.

Mirrors GameCategories.keyOf + the repository's first-seen (CrazyGames-first)
display rule against the real catalog inputs.
"""
import json
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]

# Optional override: `python tools/measure_categories.py <path-to-gm_imported.json>`
# (needed on Windows, where Git Bash's /tmp is invisible to python)
gm_file = Path(sys.argv[1]) if len(sys.argv) > 1 else Path("/tmp/gm_imported.json")


# Mirrors GameCategories.SYNONYMS (data/GameCategories.kt) - keep in sync.
SYNONYMS = {"puzzles": "puzzle"}


def key(c):
    c = c.strip().lower()
    if not c:
        return None
    k = re.sub(r"\s+", " ", c)
    return SYNONYMS.get(k, k)


# CrazyGames: bundled catalog (raw, pre-normalization source strings)
src = (ROOT / "app/src/main/java/com/rkdevstudios/craggygames/data/GameCatalog.kt").read_text(encoding="utf-8")
cg = list(dict.fromkeys(re.findall(r'category = "([^"]+)"', src)))
cg_counts = {}
for m in re.findall(r'category = "([^"]+)"', src):
    cg_counts[m] = cg_counts.get(m, 0) + 1

# GameMonetize: the imported-games dump produced by tools/fetch_gamemonetize.py
gm = json.loads(gm_file.read_text(encoding="utf-8"))
gm_counts = {}
for g in gm:
    gm_counts[g["category"]] = gm_counts.get(g["category"], 0) + 1

raw = sorted(set(cg) | set(gm_counts), key=str.lower)
print("BEFORE  CrazyGames distinct:", len(cg), "| GameMonetize distinct:", len(gm_counts))
print("BEFORE  merged distinct spellings:", len(raw))
for c in raw:
    print(f"    {c!r:15} cg={cg_counts.get(c, 0):3}  gm={gm_counts.get(c, 0):5}")

# After: first-seen display map, CrazyGames contribution first
display = {}
for c in cg:
    display.setdefault(key(c), c.strip())
for c in gm_counts:
    display.setdefault(key(c), c.strip())

after = sorted(display.values(), key=str.lower)
print()
print("AFTER   merged distinct categories:", len(after))
for c in after:
    k = key(c)
    print(f"    {c!r:15} cg={cg_counts.get(c, 0):3}  gm={gm_counts.get(c, 0):5}")

print()
print(".IO spellings remaining after:", [c for c in after if key(c) == ".io"])
io_cg = cg_counts.get(".io", 0)
io_gm = sum(n for c, n in gm_counts.items() if key(c) == ".io")
print(f".io group total games: cg={io_cg} + gm={io_gm} = {io_cg + io_gm}")
