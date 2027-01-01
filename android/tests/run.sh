#!/bin/bash
# Tests the phone's connection and gesture code without Android: ./run.sh, or ./run.sh interop on a Mac.
set -euo pipefail
cd "$(dirname "$0")"
if ! command -v kotlinc >/dev/null; then
  [ -d /tmp/kotlinc ] || { curl -fsSLo /tmp/kotlin.zip https://github.com/JetBrains/kotlin/releases/download/v2.0.21/kotlin-compiler-2.0.21.zip; unzip -q /tmp/kotlin.zip -d /tmp; }
  export PATH="/tmp/kotlinc/bin:$PATH"
fi
kotlinc ../app/src/main/java/com/phonemouse/core/*.kt CoreTest.kt Interop.kt -include-runtime -d /tmp/mouse-tests.jar
if [ "${1:-}" != interop ]; then java -cp /tmp/mouse-tests.jar CoreTestKt; exit; fi
(cd ../../mac && swift build --product PhoneMouseProbe)
FOLDER="$(mktemp -d)"
"$(cd ../../mac && swift build --show-bin-path)/PhoneMouseProbe" 47999 482915 "$FOLDER" > "$FOLDER/log" &
trap 'kill %1' EXIT
sleep 2
java -cp /tmp/mouse-tests.jar InteropKt 47999 482915 || { cat "$FOLDER/log"; exit 1; }
cat "$FOLDER/log"
for want in 'got move(1.5, -2.0)' 'got button(right: true, down: true, clicks: 1)' 'got type(deletes: 3, text: "हाँ 👋")' 'got zoom(-2)' 'speed: 8, tap: false, natural: true' knock; do
  grep -qF "$want" "$FOLDER/log" || { echo "The Mac didn't get: $want"; exit 1; }
done
echo "The phone's code and the Mac's code agree."
