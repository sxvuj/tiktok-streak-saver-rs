#!/usr/bin/env bash
# Installs the APK on a running emulator, opens every tab and checks the screens render,
# which also proves the native library loads and the JNI calls behind each screen work.
# Usage: scripts/smoke-test.sh path/to/app.apk
set -u
APK="$1"
PKG=com.sxvuj.streaksaver
OUT="${SMOKE_OUT:-smoke-out}"
mkdir -p "$OUT"
fail=0

adb install -r "$APK" || { echo "install failed"; exit 1; }
# The runtime permission dialog would cover the first screen.
adb shell pm grant "$PKG" android.permission.POST_NOTIFICATIONS
adb logcat -c
adb shell am start -W -n "$PKG/.ui.MainActivity" >/dev/null
sleep 8

dump() {
  adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1
  adb pull /sdcard/ui.xml "$OUT/$1.xml" >/dev/null 2>&1
}

# Prints what is on screen so a failing run can be diagnosed from the job log alone.
show() { # name
  echo "--- screen '$1' shows:"
  python3 - "$OUT/$1.xml" <<'PY'
import re, sys
xml = open(sys.argv[1], encoding="utf-8").read()
seen = []
for m in re.finditer(r'(?:text|content-desc)="([^"]+)"', xml):
    if m.group(1) not in seen:
        seen.append(m.group(1))
print("; ".join(t[:60] for t in seen) or "(nothing)")
PY
}

expect() { # name text
  # Compose may still be loading data, so look for up to ~20 seconds.
  for _ in 1 2 3 4 5 6 7 8; do
    grep -q "$2" "$OUT/$1.xml" && { echo "ok   $1: found '$2'"; return; }
    sleep 2
    dump "$1"
  done
  echo "FAIL $1: '$2' not on screen"
  show "$1"
  fail=1
}

tap_text() { # xml-name text
  # Tab names also appear higher up (screen titles, stat tiles), so tap the lowest match on screen.
  # Tabs that are not selected show only an icon, so their name is a content description.
  python3 - "$OUT/$1.xml" "$2" <<'PY' | { read -r x y && adb shell input tap "$x" "$y"; }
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

dump home
expect home "Today"
expect home "Not logged in to TikTok"
expect home "Run now"

tap_text home "Friends"; sleep 2; dump chats
expect chats "No friends or groups yet"
expect chats "Import list"

tap_text chats "History"; sleep 2; dump history
expect history "No runs yet"
expect history "Export log"

tap_text history "Settings"; sleep 2; dump settings
expect settings "Background automation"
expect settings "Random messages"

# The message editor opens from Settings and hides the tab bar while it is open.
adb shell input swipe 540 1700 540 900 300; sleep 1; dump settings_low
tap_text settings_low "Edit messages"; sleep 2; dump messages
expect messages "Single message"
expect messages "Random list"
tap_text messages "Random list"; sleep 2; dump messages_random
expect messages_random "Add a message"
expect messages_random "Edit as text"
adb shell input keyevent 4; sleep 2; dump back_to_settings
expect back_to_settings "Settings"

adb logcat -d > "$OUT/logcat.txt"
if grep -E "FATAL EXCEPTION|UnsatisfiedLinkError|AndroidRuntime: Process: $PKG" "$OUT/logcat.txt"; then
  echo "FAIL: crash found in logcat"; fail=1
fi
if [ "$fail" -ne 0 ]; then
  echo "--- logcat (app, runtime and errors):"
  grep -E "streaksaver|StreakService|AndroidRuntime: (Process|FATAL|Shutting down VM.*streak)|libstreak| E " "$OUT/logcat.txt" | grep -v "uiautomator\|RuntimeInit\|boot image\|lock profiling\|Shutting down VM" | tail -60
fi
exit $fail
