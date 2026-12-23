#!/usr/bin/env python3
"""VYNK 0.1.0 brand asset generator.

Draws the VYNK chat-bubble logo (blue bubble, white V) and the small UI icons.
Requires Pillow:  python3 -m pip install pillow
Run from the repository root:  python3 design/generate_assets.py
"""
import math
import os
from PIL import Image, ImageDraw

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
RES = os.path.join(ROOT, "app", "src", "main", "res")
DOCS = os.path.join(ROOT, "docs", "assets")
os.makedirs(DOCS, exist_ok=True)

BLUE = (23, 107, 255, 255)
WHITE = (255, 255, 255, 255)
NAVY = (5, 12, 24, 255)
GREY = (143, 163, 191, 255)
GOLD = (245, 180, 40, 255)
RED = (239, 68, 68, 255)
SOFT = (169, 183, 204, 255)


def draw_mark(size, background=None):
    """Draw the VYNK bubble mark. background None -> transparent."""
    img = Image.new("RGBA", (size, size), background or (0, 0, 0, 0))
    s = size / 1024.0
    cx, cy = 512 * s, 446 * s
    outer, inner = 326 * s, 262 * s

    mask = Image.new("L", (size, size), 0)
    md = ImageDraw.Draw(mask)
    md.ellipse([cx - outer, cy - outer, cx + outer, cy + outer], fill=255)
    md.polygon([(330 * s, 688 * s), (240 * s, 834 * s), (468 * s, 790 * s)], fill=255)
    md.ellipse([cx - inner, cy - inner, cx + inner, cy + inner], fill=0)
    img.paste(Image.new("RGBA", (size, size), BLUE), (0, 0), mask)

    d = ImageDraw.Draw(img)
    v = [(312, 350), (416, 350), (512, 512), (608, 350), (712, 350), (556, 616), (468, 616)]
    d.polygon([(x * s, y * s) for x, y in v], fill=WHITE)
    return img


def save(img, *parts):
    path = os.path.join(RES, *parts)
    os.makedirs(os.path.dirname(path), exist_ok=True)
    img.save(path)
    return path


def make_logo():
    mark256 = draw_mark(1024).resize((256, 256), Image.LANCZOS)
    save(mark256, "drawable-nodpi", "ic_logo.png")
    save(mark256, "drawable-nodpi", "ic_logo_small.png") if False else None
    square = draw_mark(1024, NAVY)
    save(square.resize((384, 384), Image.LANCZOS), "drawable-nodpi", "ic_logo_square.png")
    square.resize((512, 512), Image.LANCZOS).save(os.path.join(DOCS, "logo.png"))
    # Launcher icons: full-bleed navy square with the mark centered
    for folder, px in (("drawable-mdpi", 48), ("drawable-hdpi", 72), ("drawable-xhdpi", 96), ("drawable-xxhdpi", 144)):
        icon = square.resize((px, px), Image.LANCZOS)
        save(icon, folder, "ic_launcher.png")


# ---------------------------------------------------------------------------
# UI icons (drawn at 128 then downscaled to 64)
# ---------------------------------------------------------------------------
W = 10


def new_icon():
    img = Image.new("RGBA", (128, 128), (0, 0, 0, 0))
    return img, ImageDraw.Draw(img)


def star_points(cx, cy, outer, inner, n=5):
    pts = []
    for i in range(n * 2):
        r = outer if i % 2 == 0 else inner
        a = -math.pi / 2 + i * math.pi / n
        pts.append((cx + r * math.cos(a), cy + r * math.sin(a)))
    return pts


def make_icons():
    icons = {}

    img, d = new_icon()
    d.rounded_rectangle([16, 22, 112, 88], radius=20, outline=WHITE, width=9)
    d.polygon([(38, 84), (30, 112), (64, 88)], fill=WHITE)
    icons["ic_tab_chats"] = img

    img, d = new_icon()
    d.ellipse([44, 18, 84, 58], fill=WHITE)
    d.ellipse([22, 68, 106, 152], fill=WHITE)
    icons["ic_tab_contacts"] = img

    img, d = new_icon()
    d.ellipse([18, 18, 110, 110], outline=WHITE, width=10)
    d.ellipse([50, 50, 78, 78], fill=WHITE)
    icons["ic_tab_status"] = img

    img, d = new_icon()
    d.ellipse([36, 36, 92, 92], outline=WHITE, width=9)
    d.ellipse([56, 56, 72, 72], fill=WHITE)
    for i in range(8):
        a = i * math.pi / 4
        x1, y1 = 64 + 32 * math.cos(a), 64 + 32 * math.sin(a)
        x2, y2 = 64 + 44 * math.cos(a), 64 + 44 * math.sin(a)
        d.line([x1, y1, x2, y2], fill=WHITE, width=11)
    icons["ic_tab_settings"] = img

    img, d = new_icon()
    d.polygon([(12, 60), (116, 16), (70, 72)], fill=WHITE)
    d.polygon([(70, 72), (116, 16), (86, 116)], fill=WHITE)
    icons["ic_send"] = img

    img, d = new_icon()
    d.rounded_rectangle([48, 14, 80, 76], radius=16, fill=WHITE)
    d.arc([30, 34, 98, 92], 0, 180, fill=WHITE, width=9)
    d.line([64, 92, 64, 112], fill=WHITE, width=9)
    d.line([44, 112, 84, 112], fill=WHITE, width=9)
    icons["ic_mic"] = img

    img, d = new_icon()
    d.rounded_rectangle([38, 16, 90, 100], radius=26, outline=WHITE, width=10)
    d.rounded_rectangle([56, 34, 74, 84], radius=9, outline=WHITE, width=8)
    d.line([38, 74, 38, 92], fill=WHITE, width=10)
    d.line([90, 54, 90, 100], fill=WHITE, width=10)
    icons["ic_attach"] = img

    def handset(color):
        img, d = new_icon()
        d.arc([14, 22, 118, 126], 200, 340, fill=color, width=18)
        d.rounded_rectangle([20, 22, 50, 54], radius=10, fill=color)
        d.rounded_rectangle([82, 26, 112, 58], radius=10, fill=color)
        return img

    icons["ic_call"] = handset(WHITE)
    end = handset(RED).rotate(135, resample=Image.BICUBIC)
    icons["ic_end"] = end

    img, d = new_icon()
    d.rounded_rectangle([12, 38, 82, 92], radius=12, fill=WHITE)
    d.polygon([(84, 56), (116, 38), (116, 92), (84, 74)], fill=WHITE)
    icons["ic_video"] = img

    img, d = new_icon()
    d.line([(80, 22), (38, 64), (80, 106)], fill=WHITE, width=12, joint="curve")
    icons["ic_back"] = img

    img, d = new_icon()
    for y in (26, 64, 102):
        d.ellipse([55, y - 9, 73, y + 9], fill=WHITE)
    icons["ic_more"] = img

    img, d = new_icon()
    d.ellipse([16, 16, 84, 84], outline=WHITE, width=10)
    d.line([76, 76, 110, 110], fill=WHITE, width=12)
    icons["ic_search"] = img

    img, d = new_icon()
    d.line([64, 22, 64, 106], fill=WHITE, width=12)
    d.line([22, 64, 106, 64], fill=WHITE, width=12)
    icons["ic_add"] = img

    img, d = new_icon()
    d.line([(22, 66), (52, 96), (106, 34)], fill=WHITE, width=13, joint="curve")
    icons["ic_check"] = img

    img, d = new_icon()
    d.ellipse([14, 14, 114, 114], outline=WHITE, width=9)
    d.line([64, 64, 64, 34], fill=WHITE, width=9)
    d.line([64, 64, 88, 78], fill=WHITE, width=9)
    icons["ic_clock"] = img

    img, d = new_icon()
    d.polygon([(36, 20), (108, 64), (36, 108)], fill=WHITE)
    icons["ic_play"] = img

    img, d = new_icon()
    d.rounded_rectangle([30, 22, 54, 106], radius=6, fill=WHITE)
    d.rounded_rectangle([74, 22, 98, 106], radius=6, fill=WHITE)
    icons["ic_pause"] = img

    img, d = new_icon()
    d.polygon(star_points(64, 66, 50, 22), fill=GOLD)
    icons["ic_star"] = img

    img, d = new_icon()
    d.polygon(star_points(64, 66, 48, 21), outline=GREY, width=7)
    icons["ic_star_empty"] = img

    img, d = new_icon()
    d.rounded_rectangle([26, 56, 102, 110], radius=12, fill=WHITE)
    d.arc([40, 16, 88, 84], 180, 360, fill=WHITE, width=11)
    d.line([40, 50, 40, 62], fill=WHITE, width=11)
    d.line([88, 50, 88, 62], fill=WHITE, width=11)
    d.ellipse([56, 74, 72, 90], fill=BLUE)
    icons["ic_lock"] = img

    img, d = new_icon()
    d.line([64, 16, 64, 78], fill=WHITE, width=12)
    d.line([(34, 54), (64, 86), (94, 54)], fill=WHITE, width=12, joint="curve")
    d.line([22, 108, 106, 108], fill=WHITE, width=12)
    icons["ic_download"] = img

    img, d = new_icon()
    d.line([24, 24, 104, 104], fill=WHITE, width=12)
    d.line([104, 24, 24, 104], fill=WHITE, width=12)
    icons["ic_close"] = img

    img, d = new_icon()
    d.rounded_rectangle([14, 40, 114, 102], radius=14, outline=WHITE, width=9)
    d.line([44, 40, 52, 24, 76, 24, 84, 40], fill=WHITE, width=9, joint="curve")
    d.ellipse([48, 54, 80, 86], outline=WHITE, width=9)
    icons["ic_camera"] = img

    img, d = new_icon()
    d.rounded_rectangle([12, 20, 116, 106], radius=12, outline=WHITE, width=9)
    d.line([(24, 92), (52, 56), (72, 78), (88, 60), (106, 86)], fill=WHITE, width=9, joint="curve")
    d.ellipse([78, 32, 96, 50], fill=WHITE)
    icons["ic_gallery"] = img

    img, d = new_icon()
    d.line([(28, 14), (80, 14), (102, 38), (102, 116), (28, 116), (28, 14)], fill=WHITE, width=9, joint="curve")
    d.line([40, 62, 88, 62], fill=WHITE, width=8)
    d.line([40, 84, 88, 84], fill=WHITE, width=8)
    icons["ic_file"] = img

    img, d = new_icon()
    d.rounded_rectangle([26, 24, 102, 108], radius=8, outline=WHITE, width=9)
    d.line([16, 42, 112, 42], fill=WHITE, width=10)
    d.line([52, 24, 52, 14, 76, 14, 76, 24], fill=WHITE, width=9, joint="curve")
    icons["ic_trash"] = img

    img, d = new_icon()
    d.ellipse([16, 16, 112, 112], outline=WHITE, width=9)
    d.line([(34, 62), (88, 34), (70, 92), (58, 70), (34, 62)], fill=WHITE, width=7, joint="curve")
    icons["ic_reply"] = img

    img, d = new_icon()
    d.line([(30, 86), (96, 40)], fill=WHITE, width=12)
    d.line([(56, 36), (100, 36), (98, 80)], fill=WHITE, width=12, joint="curve")
    icons["ic_forward"] = img

    for name, img in icons.items():
        save(img.resize((64, 64), Image.LANCZOS), "drawable-nodpi", name + ".png")

    # Contact sheet for docs
    names = sorted(icons.keys())
    cols = 8
    rows = (len(names) + cols - 1) // cols
    sheet = Image.new("RGBA", (cols * 80, rows * 80), (7, 20, 38, 255))
    for i, name in enumerate(names):
        sheet.alpha_composite(icons[name].resize((64, 64), Image.LANCZOS), ((i % cols) * 80 + 8, (i // cols) * 80 + 8))
    sheet.save(os.path.join(DOCS, "icons.png"))
    print("generated %d icons" % len(icons))


if __name__ == "__main__":
    make_logo()
    make_icons()
    print("assets generated in", RES)
