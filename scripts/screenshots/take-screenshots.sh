#!/usr/bin/env bash
# Takes the README screenshots on a running emulator.
#
# Installs a DEBUG build, loads made-up demo data into it (debug builds allow `adb shell run-as`),
# switches on screenshot mode (see DemoMode.kt; release builds can never enter it) and captures
# every screen in light and dark theme, plus wallpaper colors, the live log popup and the frosted
# glass shots (bar over text, popup opening and open, Friends menu). Then comes a motion check (the
# same app with animations switched on, pressed and swiped around) and an after-midnight check (what
# Today and the run notification say before the daily run).
#
# Usage: scripts/screenshots/take-screenshots.sh path/to/app-debug.apk
# Output: screenshots/*.png (override with SHOTS_OUT)
set -u
APK="$1"
PKG=com.sxvuj.streaksaver
HERE="$(cd "$(dirname "$0")" && pwd)"
OUT="${SHOTS_OUT:-screenshots}"
TMP="$(mktemp -d)"
mkdir -p "$OUT"

adb install -r "$APK" || { echo "install failed"; exit 1; }
adb shell pm grant "$PKG" android.permission.POST_NOTIFICATIONS || true

# The emulator's own launcher sometimes stops responding on a busy CI runner, and that system dialog
# would cover every shot. Keep error dialogs off the screen and close one that is already there.
adb shell settings put global hide_error_dialogs 1
adb shell am broadcast -a android.intent.action.CLOSE_SYSTEM_DIALOGS >/dev/null 2>&1 || true

# A tidy status bar: 10:30, full battery, full signal, no notification icons.
adb shell settings put global sysui_demo_allowed 1
demo() { adb shell am broadcast -a com.android.systemui.demo -e command "$@" >/dev/null; }
demo enter
demo clock -e hhmm 1030
demo battery -e level 100 -e plugged false
demo network -e wifi show -e level 4
demo network -e mobile show -e datatype none -e level 4
demo notifications -e visible false

# Copies every file in $1 into the app's private files folder.
load_data() { # dir
  local f name
  adb shell run-as "$PKG" mkdir -p files
  for f in "$1"/*; do
    name="$(basename "$f")"
    adb push "$f" "/data/local/tmp/$name" >/dev/null
    adb shell chmod 644 "/data/local/tmp/$name"
    adb shell run-as "$PKG" cp "/data/local/tmp/$name" "files/$name"
  done
  adb shell run-as "$PKG" ls -l files
}

# Demo data goes in before the first launch, so the app starts with it.
python3 "$HERE/make-demo-data.py" "$TMP/data"
: > "$TMP/data/demo_mode"
load_data "$TMP/data"

launch() {
  adb shell am force-stop "$PKG"
  adb shell am start -W -n "$PKG/.ui.MainActivity" >/dev/null
  sleep 6
  if dump && grep -q "responding" "$TMP/ui.xml"; then
    echo "closing a not responding dialog"
    tap "Close app" || tap "Wait" || true
    adb shell am start -W -n "$PKG/.ui.MainActivity" >/dev/null
    sleep 3
  fi
  # Shows in the job log what is on screen, which is how a failed tap gets diagnosed.
  dump && python3 - "$TMP/ui.xml" <<'PY'
import re, sys
xml = open(sys.argv[1], encoding="utf-8").read()
seen = []
for m in re.finditer(r'(?:text|content-desc)="([^"]+)"', xml):
    if m.group(1) not in seen:
        seen.append(m.group(1))
print("on screen:", "; ".join(t[:40] for t in seen[:30]) or "(nothing)")
PY
}

dump() {
  local out
  rm -f "$TMP/ui.xml"
  for _ in 1 2 3; do
    adb shell rm -f /sdcard/ui.xml
    out="$(adb shell uiautomator dump /sdcard/ui.xml 2>&1)"
    adb pull /sdcard/ui.xml "$TMP/ui.xml" >/dev/null 2>&1 && return 0
    sleep 1
  done
  echo "uiautomator dump failed: $out"
  echo "focused window: $(adb shell dumpsys window | grep -m1 mCurrentFocus)"
  : > "$TMP/ui.xml"
  return 1
}

# Screen size, for the tab bar fallback below.
read -r SCREEN_W SCREEN_H <<<"$(adb shell wm size | sed -n 's/.*: \([0-9]*\)x\([0-9]*\).*/\1 \2/p' | tail -n1)"
echo "screen ${SCREEN_W}x${SCREEN_H}"

# Opens tab $1 (0 to 3) by its label, or by its position in the bottom bar when the UI tree
# cannot be read.
tab() { # index label
  tap "$2" && return 0
  local x=$(( SCREEN_W * (2 * $1 + 1) / 8 ))
  local y=$(( SCREEN_H * 93 / 100 ))
  echo "tapping tab $1 at $x,$y"
  adb shell input tap "$x" "$y"
  sleep 1.5
}

shot() { # name
  sleep 1.5
  adb exec-out screencap -p > "$OUT/$1.png"
  echo "shot $1 ($(wc -c < "$OUT/$1.png") bytes)"
}

# Prints the middle of the lowest element whose text (or content-desc) is exactly $1. Tab names also
# appear in titles higher up, so the lowest match is the tab itself.
locate() { # text
  dump >&2
  python3 - "$TMP/ui.xml" "$1" <<'PY'
import re, sys
xml = open(sys.argv[1], encoding="utf-8").read()
# Content scrolls behind the floating bar and stays in the UI tree, so a plain text "Friends" can sit
# lower than the tab. Prefer clickable nodes, then nodes that carry the name as content-desc
# (a tab icon does), then take the lowest.
best = None
for m in re.finditer(r'<node\b[^>]*?>', xml):
    node = m.group(0)
    if not re.search(r'(?:text|content-desc)="%s"' % re.escape(sys.argv[2]), node):
        continue
    b = re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', node)
    if not b:
        continue
    x1, y1, x2, y2 = map(int, b.groups())
    # The icon of a tab carries the tab name as content-desc, while content has it as text.
    key = ('clickable="true"' in node, 'content-desc="%s"' % sys.argv[2] in node, y1)
    if best is None or key > best[0]:
        best = (key, (x1 + x2) // 2, (y1 + y2) // 2)
if best:
    print(best[1], best[2])
PY
}

# Taps what locate() finds. Returns 1 if nothing matched.
tap() { # text
  local xy
  xy="$(locate "$1")"
  if [ -z "$xy" ]; then echo "not on screen: $1"; return 1; fi
  # shellcheck disable=SC2086
  adb shell input tap $xy
  sleep "${TAP_SETTLE:-1.5}"
}

# Scrolls down until $1 is on screen (up to 8 swipes).
scroll_to() { # text
  for _ in 1 2 3 4 5 6 7 8; do
    dump
    grep -q "text=\"$1\"" "$TMP/ui.xml" && return 0
    adb shell input swipe 540 1700 540 1000 400
    sleep 1
  done
  echo "could not find: $1"
  return 1
}

capture_tabs() { # suffix
  launch
  shot "home$1"
  tab 1 "Friends"; shot "friends$1"
  tab 2 "History"; shot "history$1"
  tab 3 "Settings"; shot "settings$1"
}

# The frosted glass: the bottom bar over page text, a popup that is open, one caught while it is
# still growing out of its button, and the Friends menu.
capture_glass() { # suffix
  launch
  tab 3 "Settings"
  sleep 1
  adb shell input swipe 540 1700 540 1250 400
  shot "settings-scrolled$1"
  adb shell input swipe 540 1250 540 1900 400
  sleep 1
  # Caught about a third of a second into the opening animation (the screenshot itself takes time).
  TAP_SETTLE=0.12 tap "Edit name" && adb exec-out screencap -p > "$OUT/popup-opening$1.png"
  shot "popup-name$1"
  adb shell input keyevent 4
  sleep 1
  tab 1 "Friends"
  tap "More" && shot "menu$1"
  adb shell input keyevent 4
  sleep 1
}

adb shell cmd uimode night no
capture_tabs ""
capture_glass ""

# The message editor, on its random list page.
launch
tab 3 "Settings"
scroll_to "Edit messages" && tap "Edit messages" && tap "Random list" && shot "messages"

# The Diagnostics card in Settings and the live log popup that grows out of it.
launch
tab 3 "Settings"
scroll_to "Live log"
shot "settings-diagnostics"
tap "Live log" && sleep 2 && shot "live-log"
adb shell input keyevent 4
sleep 1

# Wallpaper colors, the one color setting. A green system palette makes the change easy to see.
adb shell "settings put secure theme_customization_overlay_packages '{\"android.theme.customization.system_palette\":\"3A7D44\",\"android.theme.customization.accent_color\":\"3A7D44\",\"android.theme.customization.color_source\":\"preset\"}'"
sleep 5
# Flips the switch. The extra swipe lifts its row clear of the floating bottom bar.
flip_dynamic() {
  tab 3 "Settings"
  scroll_to "System (Dynamic)" && adb shell input swipe 540 1500 540 1150 400 && sleep 1 && tap "System (Dynamic)"
}
launch
flip_dynamic
tab 0 "Today"; shot "dynamic-color"
# Back to the built-in palette so the dark shots keep it.
flip_dynamic
adb shell settings delete secure theme_customization_overlay_packages
sleep 5

adb shell cmd uimode night yes
sleep 2
capture_tabs "-dark"
capture_glass "-dark"
adb shell cmd uimode night no

# --- Motion check --------------------------------------------------------------------------------
# Everything above runs with animations switched off, where the springs are critically damped and
# much of the motion code hardly runs. This switches them on, holds and taps buttons, flips toggles,
# expands cards and drives the back gesture, so a crash in the motion code fails the job below.
# The motion-*.png files show things mid-press. They are not README screenshots.
for scale in window_animation_scale transition_animation_scale animator_duration_scale; do
  adb shell settings put global "$scale" 1
done
adb shell cmd overlay enable-exclusive --category com.android.internal.systemui.navbar.gestural || true
sleep 3

# Puts a finger on $1, takes a shot while it is down, then lifts it.
hold() { # text shot-name
  local xy
  xy="$(locate "$1")"
  if [ -z "$xy" ]; then echo "not on screen: $1"; return 1; fi
  # shellcheck disable=SC2086
  adb shell input motionevent DOWN $xy
  sleep 0.8
  adb exec-out screencap -p > "$OUT/$2.png"
  echo "shot $2 (held $1)"
  # shellcheck disable=SC2086
  adb shell input motionevent UP $xy
  sleep 1.5
}

# The back gesture from the left edge, held part way for a shot. "commit" lets go there, "cancel"
# slides back to the edge first.
back_gesture() { # commit|cancel shot-name
  local y=$(( SCREEN_H / 2 )) x
  adb shell input motionevent DOWN 2 "$y"
  for x in 40 100 180 280 400; do adb shell input motionevent MOVE "$x" "$y"; done
  sleep 0.8
  adb exec-out screencap -p > "$OUT/$2.png"
  echo "shot $2 (back gesture held)"
  if [ "$1" = cancel ]; then
    for x in 200 80 20 3; do adb shell input motionevent MOVE "$x" "$y"; done
    adb shell input motionevent UP 3 "$y"
  else
    adb shell input motionevent UP 400 "$y"
  fi
  sleep 1.5
}

launch
tab 3 "Settings"
hold "Edit name" "motion-edit-name-held"
back_gesture cancel "motion-back-cancel"
back_gesture commit "motion-back-commit"
shot "motion-after-back"
tap "Random messages"
tap "Random messages"
# The hour stepper only exists while "Send at a fixed time" is off.
if tap "Send at a fixed time" && scroll_to "+"; then
  hold "+" "motion-stepper-held"
  tap "+"
  tap "-"
  tap "-"
  tap "Send at a fixed time"
fi
if scroll_to "Live log" && tap "Live log"; then
  tap "Follow"
  hold "Warnings and errors" "motion-filter-held"
  tap "Warnings and errors"
  tap "Follow"
  adb shell input keyevent 4
  sleep 1
fi
if scroll_to "System (Dynamic)"; then
  hold "System (Dynamic)" "motion-color-held"
  tap "System (Dynamic)"
fi

# Flips the switch at the right end of the row that shows $1. Tapping the name would open the editor.
row_switch() { # text
  local x y
  read -r x y <<<"$(locate "$1")"
  if [ -z "${y:-}" ]; then echo "not on screen: $1"; return 1; fi
  adb shell input tap $(( SCREEN_W * 855 / 1000 )) $(( y + 40 ))
  sleep 0.6
}

launch
tab 1 "Friends"
hold "Turn all off" "motion-chip-held"
tap "Turn all on"
row_switch "Raka"
shot "motion-switch-off"
row_switch "Raka"
if tap "More"; then
  back_gesture commit "motion-menu-back"
  shot "motion-menu-closed"
fi

launch
tab 2 "History"
hold "All sent" "motion-card-held"
shot "motion-card-open"
tap "All sent"

# Quick tab hopping, so transitions get interrupted half way.
for _ in 1 2; do
  for name in Today Friends History Settings; do TAP_SETTLE=0.1 tap "$name"; done
done
tap "Today"
shot "motion-end"

# Opens a popup from $1 with animations slowed ten times and takes shots on the way there and back.
# The tapped element has to be gone, turning into the popup, and turn back into itself on close.
slow_morph() { # text name
  local xy
  xy="$(locate "$1")"
  if [ -z "$xy" ]; then echo "not on screen: $1"; return 1; fi
  adb shell settings put global animator_duration_scale 10
  sleep 1
  # shellcheck disable=SC2086
  adb shell input tap $xy
  adb exec-out screencap -p > "$OUT/morph-$2-1.png"
  sleep 0.7
  adb exec-out screencap -p > "$OUT/morph-$2-2.png"
  sleep 7
  adb exec-out screencap -p > "$OUT/morph-$2-3-open.png"
  adb shell input keyevent 4
  adb exec-out screencap -p > "$OUT/morph-$2-4.png"
  sleep 0.7
  adb exec-out screencap -p > "$OUT/morph-$2-5.png"
  # Late in the close the shape is nearly the element again and must show the element's own picture.
  sleep 0.4
  adb exec-out screencap -p > "$OUT/morph-$2-5b.png"
  sleep 8
  adb exec-out screencap -p > "$OUT/morph-$2-6-closed.png"
  echo "shot morph-$2"
  adb shell settings put global animator_duration_scale 1
  sleep 1
}

launch
tab 3 "Settings"
slow_morph "Edit name" "name"
launch
tab 1 "Friends"
slow_morph "More" "menu"
slow_morph "Raka" "row"
# A dialog opened from a menu item belongs to the menu's button. Only the menu item is tapped.
if tap "More" && tap "Remove all"; then
  shot "morph-menu-dialog-open"
  adb shell input keyevent 4
  sleep 1.5
  shot "morph-menu-dialog-closed"
fi

# Rows that popups grow from must still scroll: a swipe that starts on a friend has to move the list.
top_of() { locate "$1" 2>/dev/null | awk '{print $2}'; }
launch
tab 1 "Friends"
before="$(top_of "Nadia")"
adb shell input swipe 540 1600 540 1000 400
sleep 1.5
after="$(top_of "Nadia")"
echo "scroll check: Nadia at y=${before:-gone} before, y=${after:-gone} after"
shot "scroll-friends"
if [ -n "$before" ] && [ "$before" = "$after" ]; then
  echo "FAIL: the friends list did not scroll"; exit 1
fi

# --- After midnight ------------------------------------------------------------------------------
# Past midnight and before the daily run, no chat has had a message "today", yet none is due:
# yesterday's still counts. Today and the notification of a Run now have to say the same thing,
# with the same time as the fixed daily time (not a minute earlier).
adb shell am force-stop "$PKG"
# A time zone in which it is now between 1 and 2 in the morning. Etc/GMT names have the sign flipped.
hour=$(( 10#$(date -u +%H) ))
offset=$(( (1 - hour + 24) % 24 ))
if [ "$offset" -gt 12 ]; then offset=$(( offset - 24 )); fi
if [ "$offset" -gt 0 ]; then zone="Etc/GMT-$offset"
elif [ "$offset" -lt 0 ]; then zone="Etc/GMT+$(( -offset ))"
else zone="Etc/GMT"; fi
adb shell settings put global auto_time_zone 0
adb shell cmd alarm set-timezone "$zone"
sleep 3
echo "time zone $(adb shell getprop persist.sys.timezone), device time $(adb shell date)"
if [ "$(adb shell getprop persist.sys.timezone | tr -d '\r')" != "$zone" ]; then
  echo "FAIL: could not set the time zone to $zone"; exit 1
fi
demo clock -e hhmm "$(date -u -d "$offset hour" +%H%M)"
python3 "$HERE/make-demo-data.py" "$TMP/night" --after-midnight "$offset"
: > "$TMP/night/demo_mode"
load_data "$TMP/night"
# The fixed daily time, the way a 12 hour clock writes it, as a pattern (the space before AM varies).
daily="$(python3 -c 'import json, sys
s = json.load(open(sys.argv[1], encoding="utf-8"))
h, m = s["fixed_time_hour"], s["fixed_time_minute"]
print("%d:%02d\\s*%s" % (h % 12 or 12, m, "AM" if h < 12 else "PM"))' "$TMP/night/settings.json")"

# Fails the job unless the text in file $1 matches pattern $2. UI dumps are read attribute by
# attribute, so escaped characters compare like the real ones.
expect() { # file pattern what
  python3 - "$1" "$2" <<'PY' && { echo "ok: $3"; return 0; }
import re, sys
import xml.etree.ElementTree as ET
text = open(sys.argv[1], encoding="utf-8", errors="replace").read()
if sys.argv[1].endswith(".xml"):
    text = "\n".join(n.get("text", "") for n in ET.fromstring(text).iter("node"))
found = re.search(sys.argv[2], text)
if found:
    print("found:", found.group(0))
sys.exit(0 if found else 1)
PY
  echo "FAIL: $3 (pattern: $2)"
  grep -aE "android\.(title|text)=|text=\"[^\"]" "$1" | head -c 4000
  exit 1
}

launch
shot "home-after-midnight"
dump
expect "$TMP/ui.xml" "14 go out at $daily" "Today says when the waiting chats go out"
expect "$TMP/ui.xml" "Run now has nothing to send yet" "Today says why Run now sends nothing"
tap "Run now"
sleep 5
adb shell dumpsys notification --noredact > "$TMP/notifications.txt"
expect "$TMP/notifications.txt" "Nothing to send now\. All 14 are due at the $daily run\." "the notification says the same"
# The run armed the next run itself. It has to be on the daily time, not a minute before it. A fresh
# start reads the time the run stored.
launch
dump
expect "$TMP/ui.xml" "$daily \\(in " "the next run armed after the run is on the daily time"
shot "home-after-run"

demo exit
adb shell cmd statusbar expand-notifications
sleep 1
shot "notification-after-midnight"
adb shell cmd statusbar collapse

adb logcat -d > "$OUT/logcat.txt" 2>/dev/null || true
if grep -E "FATAL EXCEPTION|AndroidRuntime: Process: $PKG" "$OUT/logcat.txt"; then
  echo "FAIL: crash while taking screenshots"; exit 1
fi
ls -l "$OUT"
