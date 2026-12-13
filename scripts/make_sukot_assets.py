#!/usr/bin/env python3
"""Sukot's brand assets, generated from the crowned-king artwork.

Every launcher, splash, monochrome, status-bar, desktop-window and Linux-menu
icon is produced from assets/images/sukot_avatar.png (the crowned Sukot king):
the artwork itself for the colourful marks, and a crowned white "S" glyph for
the Android 13+ monochrome/themed and the status-bar marks. Run from the
repository root:

    python3 scripts/make_sukot_assets.py

Needs Pillow (``pip install pillow``).
"""
from __future__ import annotations

from pathlib import Path

from PIL import Image, ImageDraw, ImageFilter, ImageFont

ROOT = Path(__file__).resolve().parent.parent
AVATAR = ROOT / "assets" / "images" / "sukot_avatar.png"
BLUE = (61, 139, 255)        # #3D8BFF — Sukot Blue
CYAN = (125, 211, 252)       # #7DD3FC — the avatar's cyan glow
BG_DARK = (10, 16, 32)       # #0A1020
FONT_PATHS = [
    "/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf",
    "/usr/share/fonts/truetype/liberation/LiberationSans-Bold.ttf",
]


def font(size: int) -> ImageFont.FreeTypeFont | None:
    for p in FONT_PATHS:
        if Path(p).is_file():
            return ImageFont.truetype(p, size)
    return None


def save(image: Image.Image, path: Path) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    image.save(path, optimize=True)


def avatar(size: int) -> Image.Image:
    """The artwork, square, at the requested size."""
    src = Image.open(AVATAR).convert("RGBA")
    return src.resize((size, size), Image.LANCZOS)


def glow_ring(size: int, ring: float = 0.045) -> Image.Image:
    """A blue neon circle drawn as an alpha ring (to overlay around the avatar)."""
    d = ring * size
    img = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    dr = ImageDraw.Draw(img)
    dr.ellipse([d * 0.6, d * 0.6, size - d * 0.6, size - d * 0.6], outline=(*BLUE, 255), width=max(2, int(d)))
    # bloom pass
    bloom = img.filter(ImageFilter.GaussianBlur(size * 0.035))
    out = Image.alpha_composite(bloom, img)
    return out


def circle_avatar(size: int, ring: bool = True) -> Image.Image:
    """The artwork masked to a circle, optionally framed in the neon ring."""
    base = avatar(size)
    if not ring:
        return base
    mask = Image.new("L", (size, size), 0)
    ImageDraw.Draw(mask).ellipse([0, 0, size, size], fill=255)
    base.putalpha(mask)
    ring_img = glow_ring(size)
    out = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    # keep the artwork fully inside the ring: shrink it a little
    inner = int(size * 0.94)
    inner_img = base.resize((inner, inner), Image.LANCZOS)
    off = (size - inner) // 2
    out.alpha_composite(inner_img, (off, off))
    out.alpha_composite(ring_img)
    return out


def adaptive_background(size: int) -> Image.Image:
    """Pure-black field with a deep navy radial glow, matching the artwork's
    own black background so the foreground pastes seamlessly."""
    img = Image.new("RGBA", (size, size), (0, 0, 0, 255))
    glow = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    dr = ImageDraw.Draw(glow)
    dr.ellipse([-size * 0.15, -size * 0.15, size * 1.15, size * 1.15], fill=(13, 26, 56, 255))
    glow = glow.filter(ImageFilter.GaussianBlur(size * 0.18))
    return Image.alpha_composite(img, glow)


def adaptive_foreground(size: int) -> Image.Image:
    """The artwork centred at ~72% so the king stays inside the 66dp safe zone."""
    img = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    inner = int(size * 0.72)
    art = avatar(inner)
    off = (size - inner) // 2
    img.alpha_composite(art, (off, off))
    return img


def crowned_s(size: int, color=(255, 255, 255, 255)) -> Image.Image:
    """The monochrome mark: a bold crowned S inside a ring."""
    img = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    dr = ImageDraw.Draw(img)
    ring_w = max(2, int(size * 0.055))
    pad = ring_w
    dr.ellipse(
        [pad, pad, size - pad, size - pad],
        outline=color,
        width=ring_w,
    )
    # The S glyph.
    f = font(int(size * 0.52))
    if f is not None:
        # measure and centre
        bbox = dr.textbbox((0, 0), "S", font=f)
        tw, th = bbox[2] - bbox[0], bbox[3] - bbox[1]
        tx = (size - tw) / 2 - bbox[0]
        ty = (size - th) / 2 - bbox[1] + size * 0.055
        dr.text((tx, ty), "S", font=f, fill=color)
    else:
        dr.text((size * 0.5, size * 0.58), "S", fill=color, anchor="mm")
    # The little crown above the S.
    cx = size * 0.5
    cy = size * 0.26
    cw = size * 0.20
    ch = size * 0.085
    pts = [
        (cx - cw, cy + ch),
        (cx - cw * 0.55, cy + ch * 0.15),
        (cx - cw * 0.22, cy + ch * 0.75),
        (cx, cy - ch * 0.35),
        (cx + cw * 0.22, cy + ch * 0.75),
        (cx + cw * 0.55, cy + ch * 0.15),
        (cx + cw, cy + ch),
    ]
    dr.polygon(pts, fill=color)
    return img


def splash_icon(size: int) -> Image.Image:
    """The artwork with the neon ring and an outer glow halo, for the splash."""
    halo = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    ImageDraw.Draw(halo).ellipse(
        [size * 0.02, size * 0.02, size * 0.98, size * 0.98], fill=(*BLUE, 90)
    )
    halo = halo.filter(ImageFilter.GaussianBlur(size * 0.06))
    out = Image.new("RGBA", (size, size), (0, 0, 0, 255))
    out.alpha_composite(halo)
    out.alpha_composite(_centered(size, circle_avatar(int(size * 0.86))))
    return out


def _centered(canvas: int, layer: Image.Image) -> Image.Image:
    img = Image.new("RGBA", (canvas, canvas), (0, 0, 0, 0))
    off = (canvas - layer.width) // 2
    img.alpha_composite(layer, (off, off))
    return img


def main() -> None:
    res = ROOT / "android" / "app" / "src" / "main" / "res"
    densities = {"mdpi": 1, "hdpi": 1.5, "xhdpi": 2, "xxhdpi": 3, "xxxhdpi": 4}

    for name, scale in densities.items():
        folder = res / f"mipmap-{name}"
        save(avatar(int(48 * scale)), folder / "ic_launcher.png")
        save(circle_avatar(int(48 * scale)), folder / "ic_launcher_round.png")
        save(adaptive_foreground(int(108 * scale)), folder / "ic_launcher_foreground.png")
        save(adaptive_background(int(108 * scale)), folder / "ic_launcher_background.png")
        save(crowned_s(int(108 * scale)), folder / "ic_launcher_monochrome.png")
        save(splash_icon(int(160 * scale)), res / f"drawable-{name}" / "splash_icon.png")
        save(crowned_s(int(24 * scale)), res / f"drawable-{name}" / "ic_stat_vpn.png")

    # The Flutter asset copies of the status-bar icon (used by the home title).
    icons = ROOT / "assets" / "icons"
    save(crowned_s(24), icons / "ic_stat_vpn.png")
    for folder, scale in (("1.5x", 1.5), ("2.0x", 2.0), ("3.0x", 3.0), ("4.0x", 4.0)):
        save(crowned_s(int(24 * scale)), icons / folder / "ic_stat_vpn.png")

    # Windows: the multi-size .ico for the executable and shortcuts.
    ico_sizes = [(16, 16), (24, 24), (32, 32), (48, 48), (64, 64), (128, 128), (256, 256)]
    circle_avatar(256).save(
        ROOT / "windows" / "runner" / "resources" / "app_icon.ico",
        format="ICO",
        sizes=ico_sizes,
    )

    # Linux: the menu icon.
    save(circle_avatar(256), ROOT / "linux" / "sukot.png")

    # The round preview.
    save(circle_avatar(512), ROOT / "images" / "icon" / "preview.png")
    print("Sukot brand assets generated.")


if __name__ == "__main__":
    main()
