#!/usr/bin/env python3
"""Builds the one promo image from the app screenshots.

Writes docs/images/promo.png (2400x1350, for the README) and docs/assets/social.png
(1200x630, for link previews) from the same composition. The names in the screenshots
are invented demo data.

Needs Python with playwright and a Chrome or Chromium install (set CHROME to its path).

Usage: python3 scripts/brand/make-promo.py
"""

import base64
import os
import shutil
from pathlib import Path

from playwright.sync_api import sync_playwright

ROOT = Path(__file__).resolve().parents[2]


def data_uri(path, mime):
    return f"data:{mime};base64," + base64.b64encode((ROOT / path).read_bytes()).decode()


ICONS = {
    "clock": '<circle cx="12" cy="12" r="9" fill="none" stroke="#0b57d0" stroke-width="2.6"/>'
             '<path d="M12 7v5.4l3.6 2.2" fill="none" stroke="#0b57d0" stroke-width="2.6" stroke-linecap="round"/>',
    "lock": '<path d="M8 10V7.5a4 4 0 0 1 8 0V10" fill="none" stroke="#0b57d0" stroke-width="2.6"/>'
            '<rect x="4.5" y="9.5" width="15" height="12" rx="2.6" fill="#0b57d0"/>'
            '<circle cx="12" cy="15.5" r="1.8" fill="#fff"/>',
    "chat": '<path d="M5 4h14a2.5 2.5 0 0 1 2.5 2.5v8A2.5 2.5 0 0 1 19 17H9l-5 4V6.500A2.5 2.5 0 0 1 5 4z" fill="#0b57d0"/>'
            '<path d="M7.5 8.7h9M7.5 12.3h6" stroke="#fff" stroke-width="1.8" stroke-linecap="round"/>',
}


def icon(name, size):
    return f'<svg width="{size}" height="{size}" viewBox="0 0 24 24">{ICONS[name]}</svg>'


def page_html():
    font = data_uri("docs/assets/fonts/google-sans-flex.woff2", "font/woff2")
    home = data_uri("docs/screenshots/home.png", "image/png")
    logo = data_uri("docs/icon.png", "image/png")
    flame = ("M57,19 C60,31 83,40 83,61 C83,77 70,88 54,88 C38,88 25,77 25,62 "
             "C25,53 29,46 35,41 C36,47 39,51 43,52 C41,38 46,27 57,19 Z")
    back = f'<svg class="giant" viewBox="25 19 58 69" preserveAspectRatio="none"><path d="{flame}"/></svg>'

    def row(initial, name, handle, color):
        return (f'<div class="row"><i style="background:{color}">{initial}</i>'
                f'<span><b>{name}</b><small>@{handle}</small></span><em></em></div>')

    return f"""<!doctype html><meta charset="utf-8"><style>
@font-face {{ font-family: GSF; src: url({font}); font-weight: 100 1000; }}
* {{ margin:0; padding:0; box-sizing:border-box; }}
body {{ width:1200px; height:675px; overflow:hidden; background:#fff; color:#1f1f1f;
  font-family:GSF; font-variation-settings:'ROND' 40; }}
.stage {{ position:relative; width:1200px; height:675px; }}
.abs, .giant, .tile, .card, .phone, .frost {{ position:absolute; }}
.giant {{ left:462px; top:-46px; width:700px; height:780px; fill:#eaf2fd; }}
.right {{ position:absolute; left:776px; top:0; width:424px; height:675px; overflow:hidden; background:#f4f8fe; }}
.right .giant {{ left:-314px; fill:#e3eefc; }}
.tile {{ width:92px; height:92px; border-radius:22px; background:#e9f1fe; display:grid; place-items:center; }}
.card {{ border-radius:18px; background:#f5f8fe; box-shadow:0 1px 2px rgba(11,87,208,.08), 0 10px 30px rgba(11,87,208,.07); }}
.time {{ left:192px; top:118px; width:218px; padding:22px 18px 18px; text-align:center; }}
.time h3 {{ font-size:17px; font-weight:600; margin:8px 0 4px; }}
.time p {{ font-size:11.5px; color:#5f6368; }}
.time .big {{ margin:16px 0 14px; padding:18px 0; border:2px solid #0b57d0; border-radius:16px; background:#fff;
  font-size:46px; font-weight:700; color:#0b57d0; }}
.btn {{ display:block; padding:9px 0; border-radius:99px; background:#0b57d0; color:#fff; font-size:13px; font-weight:600; }}
.chats {{ left:396px; top:386px; width:262px; padding:18px; }}
.chats h3 {{ font-size:18px; font-weight:700; margin-bottom:12px; }}
.row {{ display:flex; align-items:center; gap:10px; margin-top:10px; }}
.row i {{ width:36px; height:36px; border-radius:50%; display:grid; place-items:center; font-style:normal; font-weight:700; font-size:15px; }}
.row span {{ flex:1; line-height:1.2; }}
.row b {{ display:block; font-size:14px; font-weight:600; }}
.row small {{ font-size:11px; color:#5f6368; }}
.row em {{ width:36px; height:22px; border-radius:99px; background:#0b57d0; position:relative; }}
.row em::after {{ content:""; position:absolute; right:3px; top:3px; width:16px; height:16px; border-radius:50%; background:#fff; }}
.phone {{ left:706px; top:30px; width:281px; height:608px; padding:8px; border-radius:40px; background:#17181b;
  box-shadow:0 0 0 2px #c9ccd1, 0 30px 70px rgba(16,40,90,.20); }}
.phone img {{ width:265px; height:592px; border-radius:32px; display:block; }}
.cam {{ position:absolute; left:134px; top:17px; width:13px; height:13px; border-radius:50%; background:#000; }}
.frost {{ left:684px; top:10px; width:92px; height:648px; border-radius:38px 0 0 38px;
  backdrop-filter:blur(9px) saturate(1.2); background:rgba(255,255,255,.28);
  border-right:1.500px solid rgba(255,255,255,.9); }}
.sent {{ left:926px; top:214px; width:238px; padding:18px; background:#fff; box-shadow:0 18px 50px rgba(16,40,90,.20); }}
.sent .bar {{ width:44px; height:4px; border-radius:9px; background:#1f1f1f; margin:-6px auto 12px; opacity:.75; }}
.sent h3 {{ font-size:18px; font-weight:700; }}
.run {{ margin-top:10px; padding:11px 12px; border-radius:14px; background:#f1f4fb; display:flex; justify-content:space-between; align-items:center; }}
.run b {{ display:block; font-size:13px; font-weight:600; }}
.run small {{ font-size:11px; color:#5f6368; }}
.chip {{ padding:5px 9px; border-radius:99px; background:#c4eed0; color:#0f5223; font-size:10.5px; font-weight:700; white-space:nowrap; }}
</style>
<div class="stage">
  {back}
  <div class="right">{back}</div>
  <div class="tile" style="left:56px;top:88px">{icon("clock", 44)}</div>
  <div class="tile" style="left:146px;top:502px">{icon("lock", 44)}</div>
  <div class="tile" style="left:470px;top:190px"><img src="{logo}" width="62" height="62"></div>
  <div class="tile" style="left:1040px;top:78px">{icon("chat", 46)}</div>

  <div class="card time">{icon("clock", 22)}<h3>Send at a fixed time</h3><p>Uses your phone's local time.</p>
    <div class="big">07:30</div><span class="btn">Change</span></div>

  <div class="card chats"><h3>Friends</h3>
    {row("R", "Raka", "raka.pratama", "#d3e3fd")}
    {row("N", "Nadia", "nadia.kirana", "#c4eed0")}
    {row("D", "Dimas", "dimas_ary", "#ffdfa0")}
  </div>

  <div class="phone"><img src="{home}"><span class="cam"></span></div>
  <div class="frost"></div>

  <div class="card sent"><div class="bar"></div><h3>History</h3>
    <div class="run"><span><b>Dec 5, 8:52 PM</b><small>14 sent in 4m 28s</small></span><span class="chip">All sent</span></div>
    <div class="run"><span><b>Dec 4, 8:43 PM</b><small>14 sent in 4m 1s</small></span><span class="chip">All sent</span></div>
    <div class="run"><span><b>Dec 2, 8:48 PM</b><small>14 sent in 4m 9s</small></span><span class="chip">All sent</span></div>
  </div>
</div>"""


def main():
    chrome = os.environ.get("CHROME") or shutil.which("google-chrome") or shutil.which("chromium")
    html = page_html()
    with sync_playwright() as p:
        browser = p.chromium.launch(executable_path=chrome)
        page = browser.new_page(viewport={"width": 1200, "height": 675}, device_scale_factor=2)
        page.set_content(html)
        page.evaluate("document.fonts.ready")
        page.screenshot(path=ROOT / "docs/images/promo.png")
        page.close()

        # Link previews are a little wider than 16:9, so scale to the width and crop evenly.
        page = browser.new_page(viewport={"width": 1200, "height": 630})
        page.set_content(html + "<style>body{height:630px}.stage{top:-22px}</style>")
        page.evaluate("document.fonts.ready")
        page.screenshot(path=ROOT / "docs/assets/social.png")
        browser.close()


if __name__ == "__main__":
    main()
