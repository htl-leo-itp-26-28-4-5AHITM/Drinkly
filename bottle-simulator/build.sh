#!/bin/bash
# Builds "Drinkly Bottle.app". macOS only lets apps with a Bluetooth usage description use
# Bluetooth, so the bare executable from `swift build` isn't enough.
set -euo pipefail
cd "$(dirname "$0")"

swift build -c release
app="Drinkly Bottle.app"
rm -rf "$app"
mkdir -p "$app/Contents/MacOS"
cp "$(swift build -c release --show-bin-path)/BottleSimulator" "$app/Contents/MacOS/"
cp Info.plist "$app/Contents/"
codesign --force --sign - "$app"
echo "Built $app. Start it with: open \"$PWD/$app\""
