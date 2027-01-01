#!/bin/bash
# Installs the newest Phone Mouse from GitHub. Run it again to update.
set -euo pipefail
REPO="anant0418/remote-mouse"
WORK="$(mktemp -d)"
trap 'rm -rf "$WORK"' EXIT
echo "Downloading Phone Mouse…"
curl -fL --progress-bar -o "$WORK/app.zip" "https://github.com/$REPO/releases/latest/download/Phone-Mouse-Mac.zip"
ditto -x -k "$WORK/app.zip" "$WORK"
codesign --verify --deep --strict "$WORK/Phone Mouse.app"
TARGET="/Applications"
if [ ! -w "$TARGET" ]; then
  TARGET="$HOME/Applications"
  mkdir -p "$TARGET"
fi
pkill -x PhoneMouse || true
rm -rf "$TARGET/Phone Mouse.app"
mv "$WORK/Phone Mouse.app" "$TARGET/"
open "$TARGET/Phone Mouse.app"
echo "Installed in $TARGET. Look for the mouse icon in the menu bar."
