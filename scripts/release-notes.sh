#!/usr/bin/env bash
# Builds the GitHub Release text for one version, in the style of the PixelBoard releases:
# a title, a one line summary, short emoji section headings, a Downloads table and Requirements.
#
# The summary and the sections come from the matching entry in CHANGELOG.md; the Downloads table
# is filled from the files in the APK directory, so the sizes are always the real ones.
#
# Usage: scripts/release-notes.sh VERSION [APK_DIR] > release-notes.md
set -euo pipefail

VERSION="${1:?usage: release-notes.sh VERSION [APK_DIR]}"
DIST="${2:-dist}"
REPO="${GITHUB_REPOSITORY:-sxvuj/tiktok-streak-saver-rs}"
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"

entry="$(awk -v v="$VERSION" '
  $0 ~ "^## \\[?" v "\\]?" { found = 1; next }
  found && /^## / { exit }
  found { print }
' "$ROOT/CHANGELOG.md")"

human_size() {
  local bytes
  bytes="$(stat -c %s "$1" 2>/dev/null || echo 0)"
  awk -v b="$bytes" 'BEGIN { if (b >= 1048576) printf "%.1f MB", b / 1048576; else if (b >= 1024) printf "%.0f KB", b / 1024; else printf "%d bytes", b }'
}

apk="$(ls "$DIST"/*.apk 2>/dev/null | head -n1 || true)"
sum="$(ls "$DIST"/*.sha256 2>/dev/null | head -n1 || true)"

if [ -n "$entry" ]; then
  # The CHANGELOG headings become the short emoji headings used on the release page.
  printf '%s\n' "$entry" | cat -s | sed '1{/^$/d}' | sed \
    -e "s/^### Added/### ✨ What's new/" \
    -e "s/^### Changed/### 🔄 Changed/" \
    -e "s/^### Fixed/### 🐛 Fixes/" \
    -e "s/^### Removed/### 🗑️ Removed/" \
    -e "s/^### Security/### 🔒 Security/"
else
  echo "Release v${VERSION}."
fi
echo

echo "### 📥 Downloads"
echo
echo "| File | What it is | Size |"
echo "|---|---|---|"
if [ -n "$apk" ]; then
  echo "| \`$(basename "$apk")\` | Signed APK, recommended | $(human_size "$apk") |"
fi
if [ -n "$sum" ]; then
  echo "| \`$(basename "$sum")\` | SHA-256 checksum of the APK | $(human_size "$sum") |"
fi
echo
echo "### 📋 Requirements"
echo
echo "- Android 7.0 (API 24) or later"
echo "- arm64-v8a, armeabi-v7a or x86_64"
echo "- A TikTok account to log in with inside the app"
echo
echo "### 🚀 Install"
echo
echo "1. Download the APK above and open it. Allow installing from your browser or file manager if Android asks."
echo "2. Installing over an earlier release signed with the same key keeps your friends, messages and settings."
echo "3. To check the download, compare its SHA-256 with the \`.sha256\` file."
echo
echo "**Full changelog:** https://github.com/${REPO}/blob/main/CHANGELOG.md"
