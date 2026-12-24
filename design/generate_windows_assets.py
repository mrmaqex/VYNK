#!/usr/bin/env python3
"""VYNK 0.1.0 Windows (UWP) asset generator.

Draws the VYNK speech-bubble mark and the Windows Phone 8.1 style transparent tiles.
Requires Pillow (python3 -m pip install pillow).
Fonts (Lato, OFL) are optional: set VYNK_FONT_DIR to a folder that holds
Lato-Light.ttf / Lato-Regular.ttf / Lato-Bold.ttf. Without the fonts, tile text
is skipped. Run from the repository root:

    python3 design/generate_windows_assets.py
"""
import os
from PIL import Image, ImageDraw, ImageFont

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
OUT = os.path.join(ROOT, "windows", "Vynk.Windows", "Assets")
os.makedirs(OUT, exist_ok=True)

BLUE = (23, 107, 255, 255)
WHITE = (255, 255, 255, 255)
SOFT = (205, 211, 220, 255)

FONT_DIR = os.environ.get("VYNK_FONT_DIR", "/tmp/fonts")


def font(name, size):
    path = os.path.join(FONT_DIR, name)
    if os.path.exists(path):
        return ImageFont.truetype(path, max(6, int(round(size))))
    return None


def mark_mask(size, solid=True):
    """Speech-bubble mark mask (solid bubble for white tiles) or ring mask (blue logo)."""
    s = size / 1024.0
    cx, cy = 512 * s, 446 * s
    outer, inner = 326 * s, 262 * s
    mask = Image.new("L", (size, size), 0)
    md = ImageDraw.Draw(mask)
    md.ellipse([cx - outer, cy - outer, cx + outer, cy + outer], fill=255)
    md.polygon([(330 * s, 688 * s), (240 * s, 834 * s), (468 * s, 790 * s)], fill=255)
    if not solid:
        md.ellipse([cx - inner, cy - inner, cx + inner, cy + inner], fill=0)
    v = [(312, 350), (416, 350), (512, 512), (608, 350), (712, 350), (556, 616), (468, 616)]
    md.polygon([(x * s, y * s) for x, y in v], fill=0 if solid else 255)
    return mask


def white_mark(size):
    """White solid bubble with the V cut out (for transparent Windows tiles)."""
    img = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    img.paste(Image.new("RGBA", (size, size), WHITE), (0, 0), mark_mask(size, solid=True))
    return img


def blue_logo(size=512):
    """Blue ring bubble with a white V (same mark as the Android app)."""
    s = size / 1024.0
    cx, cy = 512 * s, 446 * s
    outer, inner = 326 * s, 262 * s
    mask = Image.new("L", (size, size), 0)
    md = ImageDraw.Draw(mask)
    md.ellipse([cx - outer, cy - outer, cx + outer, cy + outer], fill=255)
    md.polygon([(330 * s, 688 * s), (240 * s, 834 * s), (468 * s, 790 * s)], fill=255)
    md.ellipse([cx - inner, cy - inner, cx + inner, cy + inner], fill=0)
    img = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    img.paste(Image.new("RGBA", (size, size), BLUE), (0, 0), mask)
    d = ImageDraw.Draw(img)
    v = [(312, 350), (416, 350), (512, 512), (608, 350), (712, 350), (556, 616), (468, 616)]
    d.polygon([(x * s, y * s) for x, y in v], fill=WHITE)
    return img


def save(img, name):
    path = os.path.join(OUT, name)
    img.save(path)
    return path


def save_scales(base, logical_w, logical_h, draw_fn):
    for scale in (100, 200, 400):
        k = scale / 100.0
        w, h = int(round(logical_w * k)), int(round(logical_h * k))
        img = Image.new("RGBA", (w, h), (0, 0, 0, 0))
        draw_fn(img, k)
        save(img, "%s.scale-%d.png" % (base, scale))


def paste_mark(img, k, cx, cy, size):
    m = white_mark(int(round(size)))
    img.alpha_composite(m, (int(round(cx - size / 2.0)), int(round(cy - size / 2.0))))


def draw_text_centered(img, text, cx, cy, size, fill, font_name):
    f = font(font_name, size)
    if f is None:
        return
    d = ImageDraw.Draw(img)
    d.text((cx, cy), text, font=f, fill=fill, anchor="mm")


def draw_text_left(img, text, x, cy, size, fill, font_name):
    f = font(font_name, size)
    if f is None:
        return
    d = ImageDraw.Draw(img)
    d.text((x, cy), text, font=f, fill=fill, anchor="lm")


def main():
    # App UI logos (used by the login screen and settings)
    save(blue_logo(512), "LogoBlue.png")
    save(white_mark(512), "LogoWhite.png")

    # Square 44 (app list / small tile)
    save_scales("Square44x44Logo", 44, 44,
                lambda img, k: paste_mark(img, k, 22 * k, 22 * k, 33 * k))
    # Small tile 71
    save_scales("Square71x71Logo", 71, 71,
                lambda img, k: paste_mark(img, k, 35.5 * k, 35.5 * k, 55 * k))
    # Medium tile 150 (transparent, white glyph)
    save_scales("Square150x150Logo", 150, 150,
                lambda img, k: paste_mark(img, k, 75 * k, 75 * k, 104 * k))
    # Wide tile 310x150
    def wide(img, k):
        paste_mark(img, k, 62 * k, 75 * k, 88 * k)
        draw_text_left(img, "VYNK", 122 * k, 61 * k, 48 * k, WHITE, "Lato-Light.ttf")
        draw_text_left(img, "S T A Y   C O N N E C T E D .", 124 * k, 104 * k, 9.5 * k, SOFT, "Lato-Regular.ttf")
    save_scales("Wide310x150Logo", 310, 150, wide)
    # Large tile 310x310
    def large(img, k):
        paste_mark(img, k, 155 * k, 108 * k, 142 * k)
        draw_text_centered(img, "VYNK", 155 * k, 232 * k, 50 * k, WHITE, "Lato-Light.ttf")
        draw_text_centered(img, "S T A Y   C O N N E C T E D .", 155 * k, 272 * k, 10 * k, SOFT, "Lato-Regular.ttf")
    save_scales("Square310x310Logo", 310, 310, large)
    # Splash screen 620x300 (transparent; manifest background is black)
    save_scales("SplashScreen", 620, 300,
                lambda img, k: paste_mark(img, k, 310 * k, 150 * k, 176 * k))
    # Store logo 50
    save_scales("StoreLogo", 50, 50,
                lambda img, k: paste_mark(img, k, 25 * k, 25 * k, 38 * k))

    print("Windows assets written to", OUT)


if __name__ == "__main__":
    main()
