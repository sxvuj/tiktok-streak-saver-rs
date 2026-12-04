"""Builds the README showcase images from the screenshots in docs/screenshots.

The three images follow the look of the Nothing OS 5.0 promo pictures: a pale gray page, big soft
corners, a dot-matrix title, short centered captions, and phones that are only a screen with a thin
black frame.

  docs/images/showcase.png         bento grid of rounded tiles, each with a caption
  docs/images/showcase-tilt.png    five phones leaning on a diagonal, cropped by the edges
  docs/images/showcase-lineup.png  five phones in a row on a grid, the middle one the tallest

Usage: python3 scripts/screenshots/make-showcase.py REPO_ROOT
"""
import os
import sys

from PIL import Image, ImageChops, ImageDraw, ImageFilter, ImageFont

REPO = sys.argv[1]
SHOTS = f"{REPO}/docs/screenshots"
OUT = f"{REPO}/docs/images"
FONT = f"{REPO}/android/app/src/main/res/font"

PAGE = (233, 233, 236)
INK = (24, 25, 28)


def app_version():
    """The app version from the Cargo workspace, so the banner never shows an old number."""
    with open(f"{REPO}/Cargo.toml", encoding="utf-8") as f:
        for line in f:
            if line.startswith("version"):
                return line.split('"')[1]
    return ""


def font(weight, size):
    return ImageFont.truetype(f"{FONT}/google_sans_flex_{weight}.ttf", size)


def shot(name):
    return Image.open(f"{SHOTS}/{name}.png").convert("RGBA")


def rounded_mask(size, radius, ss=4):
    big = Image.new("L", (size[0] * ss, size[1] * ss), 0)
    ImageDraw.Draw(big).rounded_rectangle(
        (0, 0, size[0] * ss - 1, size[1] * ss - 1), radius=radius * ss, fill=255
    )
    return big.resize(size, Image.LANCZOS)


def screen(img, width, radius_frac=0.085):
    """The screenshot alone, scaled to width, with the rounded corners of a phone display."""
    height = round(img.height * width / img.width)
    scaled = img.resize((width, height), Image.LANCZOS)
    out = Image.new("RGBA", (width, height), (0, 0, 0, 0))
    out.paste(scaled, (0, 0), rounded_mask((width, height), round(width * radius_frac)))
    return out


def phone(img, width, bezel_frac=0.02, radius_frac=0.09):
    """A screen with a thin black frame and a punch hole camera."""
    bezel = max(3, round(width * bezel_frac))
    inner = screen(img, width - 2 * bezel, radius_frac * 0.92)
    w, h = width, inner.height + 2 * bezel
    body = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    body.paste((16, 16, 18, 255), (0, 0), rounded_mask((w, h), round(w * radius_frac)))
    body.alpha_composite(inner, (bezel, bezel))
    d = ImageDraw.Draw(body)
    r = max(3, round(w * 0.0125))
    cx, cy = w // 2, bezel + round(w * 0.032)
    d.ellipse((cx - r, cy - r, cx + r, cy + r), fill=(8, 8, 10, 255))
    return body


def drop_shadow(canvas, layer, pos, blur=40, dy=28, opacity=0.28):
    pad = blur * 3
    mask = Image.new("L", (layer.width + 2 * pad, layer.height + 2 * pad), 0)
    mask.paste(layer.getchannel("A"), (pad, pad))
    mask = mask.filter(ImageFilter.GaussianBlur(blur)).point(lambda a: int(a * opacity))
    canvas.paste((0, 0, 0), (pos[0] - pad, pos[1] - pad + dy), mask)


def place(canvas, layer, pos, shadow=True, **kw):
    if shadow:
        drop_shadow(canvas, layer, pos, **kw)
    canvas.paste(layer, pos, layer)


def blobs(size, base, spots, blur=120):
    """A soft color field: a base color with blurred ellipses (cx, cy, rx, ry, color) on top."""
    img = Image.new("RGB", size, base)
    for cx, cy, rx, ry, color in spots:
        layer = Image.new("L", size, 0)
        ImageDraw.Draw(layer).ellipse((cx - rx, cy - ry, cx + rx, cy + ry), fill=255)
        layer = layer.filter(ImageFilter.GaussianBlur(blur))
        img = Image.composite(Image.new("RGB", size, color), img, layer)
    return img


def dot_text(text, weight, font_px, step, cell, dot, color):
    """Text drawn with round dots, like the Nothing dot-matrix font. `step` font pixels become one dot."""
    f = font(weight, font_px)
    probe = Image.new("L", (10, 10))
    box = ImageDraw.Draw(probe).textbbox((0, 0), text, font=f)
    w, h = box[2] + 8, box[3] + 8
    mask = Image.new("L", (w, h), 0)
    ImageDraw.Draw(mask).text((4, 4), text, font=f, fill=255)
    gw, gh = max(1, w // step), max(1, h // step)
    grid = mask.resize((gw, gh), Image.BOX)
    ss = 4
    out = Image.new("RGBA", (gw * cell * ss, gh * cell * ss), (0, 0, 0, 0))
    d = ImageDraw.Draw(out)
    for gy in range(gh):
        for gx in range(gw):
            v = grid.getpixel((gx, gy))
            if v > 90:
                r = dot * ss * (0.55 + 0.45 * v / 255)
                cx, cy = (gx + 0.5) * cell * ss, (gy + 0.5) * cell * ss
                d.ellipse((cx - r, cy - r, cx + r, cy + r), fill=color + (255,))
    return out.resize((gw * cell, gh * cell), Image.LANCZOS)


def tile(size, bg, radius=46):
    t = bg.convert("RGBA")
    t.putalpha(rounded_mask(size, radius))
    return t


def caption(t, text, color=INK, y_from_bottom=64, size=34):
    d = ImageDraw.Draw(t)
    f = font("medium", size)
    d.text((t.width / 2, t.height - y_from_bottom), text, font=f, fill=color, anchor="mm")


def pill_label(canvas, x, y, text, fill=(255, 255, 255, 235), ink=INK, size=30):
    """A small rounded label, like the caption chips in the Nothing images."""
    d0 = ImageDraw.Draw(canvas)
    f = font("semibold", size)
    w = int(d0.textlength(text, font=f)) + 44
    h = size + 28
    chip = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    chip.paste(fill, (0, 0), rounded_mask((w, h), h // 2))
    ImageDraw.Draw(chip).text((w / 2, h / 2), text, font=f, fill=ink, anchor="mm")
    canvas.paste(chip, (x, y), chip)


# --------------------------------------------------------------------------------------- bento --

BAND = 120  # height of the caption band at the bottom of a tile


def finish(body, label, ink, radius=46, band=BAND, size=34, band_bg=None):
    """Clears the caption band (so art never runs under the caption), writes the caption, rounds the corners."""
    body = body.convert("RGB")
    if band_bg is not None:
        body.paste(band_bg.crop((0, body.height - band, body.width, body.height)), (0, body.height - band))
    d = ImageDraw.Draw(body)
    d.text((body.width / 2, body.height - band / 2), label, font=font("medium", size), fill=ink, anchor="mm")
    t = body.convert("RGBA")
    t.putalpha(rounded_mask(body.size, radius))
    return t


def phone_tile(size, bg, name, label, ink=INK, width=500, top=80, radius_frac=0.07):
    body = bg.copy().convert("RGB")
    place(body, screen(shot(name), width, radius_frac), ((size[0] - width) // 2, top), blur=30, dy=18)
    return finish(body, label, ink, band_bg=bg)


def crop_tile(size, bg, name, box, scale_to_width, offset, label, ink=(255, 255, 255)):
    body = bg.copy().convert("RGB")
    crop = shot(name).crop(box)
    z = crop.resize((scale_to_width, round(crop.height * scale_to_width / crop.width)), Image.LANCZOS)
    body.paste(z, offset, z)
    return finish(body, label, ink, band_bg=bg)


def build_bento():
    W, H, M, G = 2400, 1400, 24, 24
    col_w = (W - 2 * M - 3 * G) // 4
    row1_h = 640
    row2_h = H - 2 * M - G - row1_h
    cx = [M + i * (col_w + G) for i in range(4)]
    y1, y2 = M, M + row1_h + G
    canvas = Image.new("RGBA", (W, H), PAGE + (255,))

    def put(t, x, y):
        canvas.paste(t, (x, y), t)

    # 1. Today gauge.
    size = (col_w, row1_h)
    bg = blobs(size, (196, 217, 244), [(col_w * 0.8, 120, 220, 200, (178, 228, 214))], 90)
    put(phone_tile(size, bg, "home", "Daily gauge"), cx[0], y1)

    # 2. Dot-matrix title, the way the NOS 5.0 tile reads.
    wide_w = 2 * col_w + G
    base = blobs(
        (wide_w, row1_h),
        (226, 232, 236),
        [
            (260, 180, 360, 260, (176, 214, 168)),
            (wide_w - 260, 150, 380, 240, (196, 182, 236)),
            (wide_w // 2, row1_h - 60, 460, 200, (172, 200, 246)),
            (wide_w - 120, row1_h - 80, 240, 180, (246, 200, 170)),
        ],
        110,
    )
    body = base.copy()
    title = dot_text("STREAK SAVER", "black", 150, 12, 11, 4.3, (252, 252, 254))
    sub = dot_text(f"RS {app_version()}", "black", 150, 8, 8, 3.1, (252, 252, 254))
    top = (row1_h - BAND - title.height - 24 - sub.height) // 2
    body.paste(title, ((wide_w - title.width) // 2, top), title)
    body.paste(sub, ((wide_w - sub.width) // 2, top + title.height + 24), sub)
    put(finish(body, "Keeps your TikTok streaks alive. Rust core, no root.", (255, 255, 255), band_bg=base, size=36), cx[1], y1)

    # 3. Frosted popup over the blurred page.
    size = (col_w, row1_h)
    bg = Image.new("RGB", size, (28, 30, 34))
    put(crop_tile(size, bg, "popup-name-dark", (0, 560, 1080, 1760), col_w + 120, (-60, 10), "Frosted glass popups"), cx[3], y1)

    # 4. Friends.
    size = (col_w, row2_h)
    bg = blobs(size, (255, 226, 122), [(col_w * 0.2, 80, 200, 160, (255, 205, 160))], 80)
    put(phone_tile(size, bg, "friends", "Friends and groups"), cx[0], y2)

    # 5. The floating bar over scrolled text, zoomed in.
    bg = Image.new("RGB", size, (24, 26, 30))
    put(crop_tile(size, bg, "settings-scrolled-dark", (110, 1930, 970, 2330), col_w + 40, (-20, 260), "Floating glass bar"), cx[1], y2)

    # 6. Colors.
    bg = blobs(size, (214, 200, 244), [(col_w * 0.7, 120, 220, 180, (244, 190, 220))], 80)
    put(phone_tile(size, bg, "colors", "Material You colors"), cx[2], y2)

    # 7a. Live log, 7b. Rust core.
    half = (row2_h - G) // 2
    size = (col_w, half)
    bg = Image.new("RGB", size, (20, 66, 72))
    t = crop_tile(size, bg, "live-log", (0, 560, 1080, 1560), col_w + 40, (-20, 10), "Live log")
    put(t, cx[3], y2)

    bg = blobs(size, (240, 226, 214), [(col_w * 0.5, half * 0.4, 260, 120, (250, 204, 176))], 70)
    body = bg.copy()
    rs = dot_text("RUST", "black", 120, 12, 10, 3.8, (60, 40, 30))
    body.paste(rs, ((col_w - rs.width) // 2, (half - BAND - rs.height) // 2 + 6), rs)
    put(finish(body, "Rust core, Compose UI", INK, band_bg=bg), cx[3], y2 + half + G)

    canvas.convert("RGB").save(f"{OUT}/showcase.png", optimize=True)


# ---------------------------------------------------------------------------------------- tilt --

def build_tilt():
    W, H = 2400, 1300
    canvas = Image.new("RGBA", (W, H), (244, 244, 246, 255))
    # A faint wash so the page is not flat.
    wash = blobs((W, H), (244, 244, 246), [(W * 0.15, H * 0.9, 600, 300, (226, 236, 250)), (W * 0.9, H * 0.1, 600, 300, (240, 230, 246))], 200)
    canvas = wash.convert("RGBA")

    names = ["home", "friends-dark", "settings", "history-dark", "popup-name"]
    width = 600
    angle = 17
    spots = [(-70, 520), (390, 330), (850, 140), (1310, -50), (1770, -240)]
    # Draw back to front: the ones on the left sit lower and in front.
    for name, pos in reversed(list(zip(names, spots))):
        layer = phone(shot(name), width).rotate(angle, resample=Image.BICUBIC, expand=True)
        place(canvas, layer, pos, blur=46, dy=34, opacity=0.30)
    canvas.convert("RGB").save(f"{OUT}/showcase-tilt.png", optimize=True)


# ------------------------------------------------------------------------------------- lineup --

def build_lineup():
    W, H = 2400, 1100
    canvas = Image.new("RGB", (W, H), (238, 238, 241))
    d = ImageDraw.Draw(canvas)
    for x in range(0, W, 48):
        d.line((x, 0, x, H), fill=(222, 222, 226), width=2)
    for y in range(0, H, 48):
        d.line((0, y, W, y), fill=(222, 222, 226), width=2)
    canvas = canvas.convert("RGBA")

    # (screenshot, phone width). Heights follow from the aspect ratio; the middle one is the biggest.
    items = [
        ("history-dark", 420),
        ("home", 470),
        ("settings-scrolled-dark", 520),
        ("menu", 470),
        ("colors", 420),
    ]
    gap = 54
    total = sum(w for _, w in items) + gap * (len(items) - 1)
    x = (W - total) // 2
    for name, w in items:
        layer = phone(shot(name), w, bezel_frac=0.024)
        y = (H - layer.height) // 2 + 60
        place(canvas, layer, (x, y), blur=36, dy=26, opacity=0.22)
        x += w + gap
    canvas.convert("RGB").save(f"{OUT}/showcase-lineup.png", optimize=True)


if __name__ == "__main__":
    os.makedirs(OUT, exist_ok=True)
    build_bento()
    build_tilt()
    build_lineup()
    print("wrote", ", ".join(sorted(os.listdir(OUT))))
