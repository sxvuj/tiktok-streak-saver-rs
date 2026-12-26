#!/usr/bin/env python3
"""Makes the small WebP copies of the screenshots that the website shows.

Needs Pillow. Usage: python3 scripts/brand/make-web-screens.py
"""

from pathlib import Path

from PIL import Image

ROOT = Path(__file__).resolve().parents[2]

SCREENS = [
    "home", "home-dark", "friends", "friends-dark", "history", "history-dark", "settings",
    "settings-dark", "settings-scrolled", "settings-diagnostics", "messages", "live-log",
    "dynamic-color", "menu", "popup-name", "popup-name-dark",
]


def main():
    for name in SCREENS:
        image = Image.open(ROOT / f"docs/screenshots/{name}.png").convert("RGB")
        image = image.resize((540, 1200), Image.LANCZOS)
        image.save(ROOT / f"docs/assets/{name}.webp", quality=84, method=6)


if __name__ == "__main__":
    main()
