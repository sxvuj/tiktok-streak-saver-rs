"""Builds docs/images/showcase.png from the screenshots in docs/screenshots.

Usage: python3 scripts/screenshots/make-showcase.py REPO_ROOT
"""
import sys
from PIL import Image, ImageDraw, ImageFilter, ImageFont

REPO = sys.argv[1]
SHOTS = f"{REPO}/docs/screenshots"
FONT = f"{REPO}/android/app/src/main/res/font"
W, H = 2400, 1410

# Indigo gradient, matching the launcher icon.
top, bottom = (52, 36, 120), (22, 18, 62)
bg = Image.new("RGB", (W, H))
px = bg.load()
for y in range(H):
    for x in range(W):
        t = min(1.0, (0.65 * y / H + 0.35 * x / W))
        px[x, y] = tuple(int(top[i] + (bottom[i] - top[i]) * t) for i in range(3))

# Soft orange glow behind the centre phone.
glow = Image.new("L", (W, H), 0)
ImageDraw.Draw(glow).ellipse((W // 2 - 520, 380, W // 2 + 520, 1250), fill=120)
glow = glow.filter(ImageFilter.GaussianBlur(160))
bg = Image.composite(Image.new("RGB", (W, H), (255, 120, 50)), bg, glow)

d = ImageDraw.Draw(bg)

# Header: icon, name, tagline.
icon = Image.open(f"{REPO}/docs/icon.png").convert("RGB").resize((112, 112), Image.LANCZOS)
im = Image.new("L", icon.size, 0)
ImageDraw.Draw(im).rounded_rectangle((0, 0, 111, 111), radius=26, fill=255)
title_f = ImageFont.truetype(f"{FONT}/google_sans_flex_bold.ttf", 76)
tag_f = ImageFont.truetype(f"{FONT}/google_sans_flex_medium.ttf", 36)
title = "Streak Saver RS"
tag = "Keeps your TikTok streaks alive. Rust core, Material 3 app, no root."
tw = d.textlength(title, font=title_f)
gx = int((W - (112 + 32 + tw)) / 2)
bg.paste(icon, (gx, 64), im)
d.text((gx + 112 + 32, 120), title, font=title_f, fill="white", anchor="lm")
d.text((W / 2, 222), tag, font=tag_f, fill=(214, 206, 255), anchor="mm")


def phone(name, height):
    shot = Image.open(f"{SHOTS}/{name}.png").convert("RGB")
    sw = int(shot.width * height / shot.height)
    shot = shot.resize((sw, height), Image.LANCZOS)
    bez = max(10, height // 70)
    r = height // 18
    fw, fh = sw + 2 * bez, height + 2 * bez
    frame = Image.new("RGBA", (fw, fh), (0, 0, 0, 0))
    fd = ImageDraw.Draw(frame)
    fd.rounded_rectangle((0, 0, fw - 1, fh - 1), radius=r + bez, fill=(14, 14, 20, 255))
    m = Image.new("L", (sw, height), 0)
    ImageDraw.Draw(m).rounded_rectangle((0, 0, sw - 1, height - 1), radius=r, fill=255)
    frame.paste(shot, (bez, bez), m)
    return frame


def place(frame, cx, top_y):
    x = int(cx - frame.width / 2)
    # Drop shadow.
    sh = Image.new("L", (W, H), 0)
    ImageDraw.Draw(sh).rounded_rectangle(
        (x + 10, top_y + 26, x + frame.width + 10, top_y + frame.height + 26), radius=60, fill=150)
    sh = sh.filter(ImageFilter.GaussianBlur(28))
    bg.paste(Image.new("RGB", (W, H), (6, 4, 20)), (0, 0), sh)
    bg.paste(frame, (x, top_y), frame)


small, big = 920, 1010
layout = [
    ("friends", small, W * 0.115),
    ("settings", small, W * 0.307),
    ("history-dark", small, W * 0.693),
    ("nerd-overlay", small, W * 0.885),
]
for name, h, cx in layout:
    place(phone(name, h), cx, 330 + (big - h) // 2 + 30)
place(phone("home", big), W / 2, 310)

bg.save(f"{REPO}/docs/images/showcase.png", optimize=True)
print("saved", bg.size)
