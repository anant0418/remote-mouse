#!/bin/bash
# Builds "Phone Mouse.app" next to this script and opens it.
# With --release it builds for Apple silicon and Intel and makes the zip for the release.
set -euo pipefail
cd "$(dirname "$0")"
if ! xcrun --find swift >/dev/null 2>&1; then
  echo "Install Xcode's command line tools first: xcode-select --install"
  exit 1
fi
VERSION="$(cat ../VERSION)"
ARGS=(-c release --product PhoneMouse)
RELEASE=no
if [ "${1:-}" = "--release" ]; then
  RELEASE=yes
  ARGS+=(--arch arm64 --arch x86_64)
fi
swift build "${ARGS[@]}"
APP="Phone Mouse.app"
rm -rf "$APP"
mkdir -p "$APP/Contents/MacOS" "$APP/Contents/Resources"
cp AppIcon.icns "$APP/Contents/Resources/"
cp "$(swift build "${ARGS[@]}" --show-bin-path)/PhoneMouse" "$APP/Contents/MacOS/"
cat > "$APP/Contents/Info.plist" <<PLIST
<?xml version="1.0" encoding="UTF-8"?>
<!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">
<plist version="1.0"><dict>
<key>CFBundleExecutable</key><string>PhoneMouse</string>
<key>CFBundleIconFile</key><string>AppIcon</string>
<key>CFBundleIdentifier</key><string>local.phonemouse</string>
<key>CFBundleName</key><string>Phone Mouse</string>
<key>CFBundlePackageType</key><string>APPL</string>
<key>CFBundleShortVersionString</key><string>$VERSION</string>
<key>CFBundleVersion</key><string>$VERSION</string>
<key>LSMinimumSystemVersion</key><string>13.0</string>
<key>LSUIElement</key><true/>
<key>NSHighResolutionCapable</key><true/>
<key>NSLocalNetworkUsageDescription</key><string>Lets your phone find this Mac on your Wi-Fi.</string>
<key>NSBonjourServices</key><array><string>_phonemouse._tcp</string></array>
</dict></plist>
PLIST
# Signing with your own identity, if there is one, lets macOS remember permissions between builds.
IDENTITY="$(security find-identity -v -p codesigning 2>/dev/null | awk '/Apple Development/ {print $2; exit}' || true)"
codesign --force --sign "${IDENTITY:--}" "$APP"
if [ "$RELEASE" = yes ]; then
  rm -f Phone-Mouse-Mac.zip
  ditto -c -k --keepParent "$APP" Phone-Mouse-Mac.zip
  exit
fi
pkill -x PhoneMouse || true
open "$APP"
echo "Done: $(pwd)/$APP"
