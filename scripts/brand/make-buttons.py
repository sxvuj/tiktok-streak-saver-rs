#!/usr/bin/env python3
"""Renders the two README buttons, in English and Indonesian, as Material style pills.

Needs Python with playwright and a Chrome or Chromium install (set CHROME to its path).

Usage: python3 scripts/brand/make-buttons.py
"""

import base64
import os
import shutil
from pathlib import Path

from playwright.sync_api import sync_playwright

ROOT = Path(__file__).resolve().parents[2]

FILLED = "background:#0b57d0;color:#fff;border:1px solid #0b57d0"
OUTLINED = "background:#fff;color:#0b57d0;border:1px solid #747775"
BUTTONS = [
    ("button-download", "Download the APK", FILLED),
    ("button-download-id", "Unduh APK", FILLED),
    ("button-website", "Visit the website", OUTLINED),
    ("button-website-id", "Buka situs web", OUTLINED),
]


def main():
    font = base64.b64encode((ROOT / "docs/assets/fonts/google-sans-flex.woff2").read_bytes()).decode()
    chrome = os.environ.get("CHROME") or shutil.which("google-chrome") or shutil.which("chromium")
    with sync_playwright() as p:
        browser = p.chromium.launch(executable_path=chrome)
        page = browser.new_page(device_scale_factor=3)
        for name, label, style in BUTTONS:
            page.set_content(
                f"<style>@font-face{{font-family:GSF;src:url(data:font/woff2;base64,{font});"
                "font-weight:100 1000}body{margin:0}b{display:inline-flex;align-items:center;"
                "height:40px;box-sizing:border-box;padding:0 26px;border-radius:99px;"
                f"font:600 15px GSF;{style}}}</style><b>{label}</b>")
            page.evaluate("document.fonts.ready")
            page.locator("b").screenshot(path=ROOT / f"docs/images/{name}.png", omit_background=True)
        browser.close()


if __name__ == "__main__":
    main()
