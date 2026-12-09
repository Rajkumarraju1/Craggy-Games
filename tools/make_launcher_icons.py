#!/usr/bin/env python3
"""Generate Craggy Games launcher icon assets from the approved logo PNG.

Layered adaptive-icon approach (see docs + task):
  - background layer: dark navy base with the logo's subtle corner glows
  - foreground layer: joystick+mountain emblem + "CRAGGY" text only, inside
    the adaptive safe zone (no outer ring, no "GAMES" line)
  - monochrome layer: emblem-only white silhouette (Android 13+ themed icons)
  - legacy webps for API 24-25 (square + round)
  - Play Store 512 PNG kept separately with the full logo

Usage: python tools/make_launcher_icons.py <source_png>
"""
import os
import sys
from PIL import Image, ImageDraw, ImageFilter

SRC = sys.argv[1] if len(sys.argv) > 1 else r"C:\Users\LENOVO\Downloads\Craggy_games_logo.png"
RES = os.path.join(os.path.dirname(__file__), "..", "app", "src", "main", "res")
BRANDING = os.path.join(os.path.dirname(__file__), "..", "docs", "branding")

# 108dp adaptive canvas; the launcher mask shows the center ~66dp (safe zone).
CANVAS = 432  # px for the master layers (108dp @ xxxhdpi), downscaled per density
SAFE_ZONE = CANVAS * 66 // 108  # 264px circle that must contain critical content

NAVY = (7, 13, 28)          # app-consistent dark navy base
DENSITIES = {"mdpi": 1, "hdpi": 1.5, "xhdpi": 2, "xxhdpi": 3, "xxxhdpi": 4}

# Content crop of the source (fractions of the 1254px image), determined from
# the approved composition: inside the outer ring, from joystick ball top to
# just above the "GAMES" line.
CROP = (0.115, 0.125, 0.885, 0.770)
# Emblem-only crop for the monochrome layer (mountain + joystick, no text).
EMBLEM_CROP = (0.115, 0.125, 0.885, 0.600)


def canvas_bg() -> Image.Image:
    """Adaptive background: the source scaled to the canvas and heavily blurred.

    Blurring melts the ring/text into a smooth dark-navy field that keeps the
    logo's own cyan/purple glow placement — and guarantees the feathered
    foreground crop (same source colors) blends in with no visible seam."""
    im = Image.open(SRC).convert("RGB").resize((CANVAS, CANVAS), Image.LANCZOS)
    bg = im.filter(ImageFilter.GaussianBlur(CANVAS // 9))
    return Image.blend(bg, Image.new("RGB", (CANVAS, CANVAS), NAVY), 0.25)


def content_layer(crop_box: tuple, fit: int, feather_frac: float = 0.10) -> Image.Image:
    """Transparent canvas with the cropped logo content, edge-feathered.

    The crop keeps its own dark backdrop (keying would punch holes in the
    dark artwork), so the crop edges fade out over ~10% of its size instead:
    the foreground melts into the blurred-source background with no visible
    square edge under any launcher mask."""
    im = Image.open(SRC).convert("RGB")
    w, h = im.size
    box = tuple(int(f * w) for f in crop_box)
    content = im.crop(box)
    scale = fit / max(content.size)
    content = content.resize(
        (max(1, int(content.width * scale)), max(1, int(content.height * scale))),
        Image.LANCZOS,
    ).convert("RGBA")
    f = max(6, int(min(content.size) * feather_frac))
    mask = Image.new("L", content.size, 0)
    ImageDraw.Draw(mask).rectangle((f, f, content.width - f, content.height - f), fill=255)
    mask = mask.filter(ImageFilter.GaussianBlur(f // 1.5))
    content.putalpha(mask)
    layer = Image.new("RGBA", (CANVAS, CANVAS), (0, 0, 0, 0))
    layer.alpha_composite(content, ((CANVAS - content.width) // 2, (CANVAS - content.height) // 2))
    return layer


def monochrome_layer() -> Image.Image:
    """White emblem silhouette: luminance threshold, no text."""
    im = Image.open(SRC).convert("RGB")
    w, h = im.size
    box = tuple(int(f * w) for f in EMBLEM_CROP)
    emblem = im.crop(box).convert("L")
    scale = (SAFE_ZONE * 0.96) / max(emblem.size)
    emblem = emblem.resize(
        (int(emblem.width * scale), int(emblem.height * scale)), Image.LANCZOS
    )
    mask = emblem.point(lambda p: 255 if p > 60 else 0)
    layer = Image.new("RGBA", (CANVAS, CANVAS), (0, 0, 0, 0))
    white = Image.new("RGBA", emblem.size, (255, 255, 255, 255))
    layer.paste(white, ((CANVAS - emblem.width) // 2, (CANVAS - emblem.height) // 2), mask)
    return layer


def write_webp(img: Image.Image, path: str) -> None:
    os.makedirs(os.path.dirname(path), exist_ok=True)
    img.save(path, "WEBP", quality=92)


def main() -> None:
    bg = canvas_bg()
    fg = content_layer(CROP, fit=int(CANVAS * 0.60))   # critical content ≈ safe zone
    mono = monochrome_layer()

    # Per-density adaptive layers (108dp canvas at each density).
    for name, mult in DENSITIES.items():
        size = int(108 * mult)
        d = os.path.join(RES, f"mipmap-{name}")
        write_webp(bg.resize((size, size), Image.LANCZOS), os.path.join(d, "ic_launcher_background.webp"))
        write_webp(fg.resize((size, size), Image.LANCZOS), os.path.join(d, "ic_launcher_foreground.webp"))
        write_webp(mono.resize((size, size), Image.LANCZOS), os.path.join(d, "ic_launcher_monochrome.webp"))

    # Legacy API 24-25 icons: square + circle-masked.
    for name, mult in DENSITIES.items():
        size = int(48 * mult)
        flat = bg.copy().convert("RGBA")
        flat.alpha_composite(fg.resize(flat.size, Image.LANCZOS))
        write_webp(flat.convert("RGB"), os.path.join(RES, f"mipmap-{name}", "ic_launcher.webp"))
        mask = Image.new("L", (CANVAS, CANVAS), 0)
        ImageDraw.Draw(mask).ellipse((0, 0, CANVAS, CANVAS), fill=255)
        rnd = flat.copy()
        rnd.putalpha(mask)
        rnd = rnd.resize((size, size), Image.LANCZOS)
        write_webp(rnd, os.path.join(RES, f"mipmap-{name}", "ic_launcher_round.webp"))

    # Branding: full logo (uncropped) + Play Store 512.
    os.makedirs(BRANDING, exist_ok=True)
    full = Image.open(SRC).convert("RGB")
    full.save(os.path.join(BRANDING, "craggy-games-logo-full.png"))
    full.resize((512, 512), Image.LANCZOS).save(os.path.join(BRANDING, "play-store-icon-512.png"))

    # Sanity report.
    corners = [fg.getpixel(p)[3] for p in [(4, 4), (CANVAS - 5, 4), (4, CANVAS - 5), (CANVAS - 5, CANVAS - 5)]]
    center = fg.getpixel((CANVAS // 2, int(CANVAS * 0.62)))
    print(f"foreground corner alpha (want 0): {corners}")
    print(f"foreground sample near CRAGGY line (want non-transparent): {center}")
    print("done")


if __name__ == "__main__":
    main()
