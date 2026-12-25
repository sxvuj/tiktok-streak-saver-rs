#!/usr/bin/env python3
"""Writes made-up app data for the website and promo screenshots.

Usage: make-demo-data.py OUT_DIR [--after-midnight UTC_OFFSET_HOURS]

Creates friends_list.json, run_history.json, settings.json and session_state.json in the same
format the Rust core stores them, with times relative to now so the screenshots always read
"2 h ago" rather than "34 days ago". Every name here is invented.

--after-midnight writes the state of a phone shortly after midnight: every turned-on chat got its
message about 19 hours ago (yesterday morning) and the daily run is 2 h 12 min away. The offset is
the device time zone in whole hours.
"""
import json
import os
import random
import sys
from datetime import datetime, timedelta, timezone

random.seed(7)
now = datetime.now(timezone.utc)
after_midnight = len(sys.argv) > 3 and sys.argv[2] == "--after-midnight"
utc_offset = timedelta(hours=int(sys.argv[3])) if after_midnight else timedelta()
# How long ago the latest run was.
last_run_age = timedelta(hours=19, minutes=18) if after_midnight else timedelta(hours=2)


def iso(t):
    return t.strftime("%Y-%m-%dT%H:%M:%S.%fZ")


FRIENDS = [
    ("raka.pratama", "Raka"),
    ("nadia.kirana", "Nadia"),
    ("dimas_ary", "Dimas"),
    ("sekar.ayu", "Sekar"),
    ("bimo.wk", "Bimo"),
    ("laras_sn", "Laras"),
    ("fajar.dzk", "Fajar"),
    ("tiara.mlti", "Tiara"),
    ("yoga.ap", "Yoga"),
    ("putri.anjani", "Putri"),
    ("galih.sp", "Galih"),
    ("citra.dw", "Citra"),
]
GROUPS = [("X-3 Squad", "X-3 Squad"), ("Mabar Delta", "Mabar Delta"), ("Kos Gang", "Kos Gang")]
NOT_FOUND = "User not found in chat list (checked 54 chats, end of list)"

chats = []
for i, (user, name) in enumerate(FRIENDS + GROUPS, start=1):
    group = i > len(FRIENDS)
    enabled = user not in ("galih.sp",)
    failing = user == "citra.dw"
    chats.append({
        "Id": str(i),
        "Username": user,
        "DisplayName": name,
        "IsEnabled": enabled,
        "LastMessageSent": iso(now - last_run_age - timedelta(minutes=i))
        if enabled and (after_midnight or not failing)
        else iso(now - timedelta(days=1, hours=3)),
        "SuccessCount": random.randint(18, 40),
        "FailureCount": 2 if failing else random.randint(0, 1),
        "ConsecutiveFailures": 1 if failing else 0,
        "IsGroup": group,
    })

history = []
for day in range(8):
    start = now - last_run_age - timedelta(days=day, minutes=random.randint(0, 20))
    results = []
    t = start
    for chat in chats:
        if not chat["IsEnabled"]:
            continue
        t += timedelta(seconds=random.randint(9, 25))
        failed = (chat["Username"] == "citra.dw" and day in (0, 3)) or (day == 5 and chat["Username"] == "yoga.ap")
        results.append({
            "FriendId": chat["Id"],
            "Username": chat["Username"],
            "DisplayName": chat["DisplayName"],
            "IsGroup": chat["IsGroup"],
            "Failed": failed,
            "ErrorMessage": NOT_FOUND if failed else None,
            "Timestamp": iso(t),
        })
    history.append({
        "RunTime": iso(start),
        "DurationMs": int((t - start).total_seconds() * 1000),
        "IsTargetedRetry": False,
        "FriendsErrorMessage": None,
        "FriendResults": results,
    })

settings = {
    "message_text": "api 🔥",
    "randomize_normal_messages": True,
    "interval_hours": 23,
    "last_run": iso(now - last_run_age),
    "is_scheduled": True,
    "skip_unreachable_users": True,
    "use_fixed_time": True,
    "fixed_time_hour": 7,
    "fixed_time_minute": 30,
    "last_run_failed": False,
    "send_on_battery_low": True,
    # Far enough ahead that opening the app never starts a catch-up run on the emulator.
    "next_run_utc": iso(now + timedelta(hours=5, minutes=12)),
}

if after_midnight:
    target = (now + utc_offset + timedelta(hours=2, minutes=12)).replace(second=0, microsecond=0)
    settings["fixed_time_hour"] = target.hour
    settings["fixed_time_minute"] = target.minute
    settings["next_run_utc"] = iso(target - utc_offset)

session = {
    "session_valid": True,
    "session_last_check": iso(now - timedelta(minutes=3)),
    "session_display_name": "Demo account",
}

out = sys.argv[1]
os.makedirs(out, exist_ok=True)
for name, data in [
    ("friends_list.json", chats),
    ("run_history.json", history),
    ("settings.json", settings),
    ("session_state.json", session),
]:
    with open(os.path.join(out, name), "w", encoding="utf-8") as f:
        json.dump(data, f, ensure_ascii=False, indent=2)
print(f"demo data written to {out}: {len(chats)} chats, {len(history)} runs")
