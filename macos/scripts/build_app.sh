#!/usr/bin/env zsh
set -euo pipefail

SCRIPT_DIR="${0:A:h}"
MACOS_DIR="${SCRIPT_DIR:h}"
SCRATCH_DIR="/tmp/apexdrive-swift-build"
APP_BUNDLE="$MACOS_DIR/build/ApexDrive.app"

mkdir -p /tmp/swift-cache /tmp/clang-cache
cd "$MACOS_DIR"

echo "Building ApexDriveDesktop (arm64 macOS)..."
CLANG_MODULE_CACHE_PATH=/tmp/clang-cache \
SWIFTPM_MODULECACHE_OVERRIDE=/tmp/swift-cache \
swift build -c release --product ApexDriveDesktop \
  -Xswiftc -module-cache-path -Xswiftc /tmp/swift-cache \
  --scratch-path "$SCRATCH_DIR"

BIN_PATH="$SCRATCH_DIR/release/ApexDriveDesktop"
rm -rf "$APP_BUNDLE"
mkdir -p "$APP_BUNDLE/Contents/MacOS" "$APP_BUNDLE/Contents/Resources"

cp "$BIN_PATH" "$APP_BUNDLE/Contents/MacOS/ApexDriveDesktop"
chmod +x "$APP_BUNDLE/Contents/MacOS/ApexDriveDesktop"

cat > "$APP_BUNDLE/Contents/Info.plist" << 'PLIST'
<?xml version="1.0" encoding="UTF-8"?>
<!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">
<plist version="1.0">
<dict>
    <key>CFBundleDevelopmentRegion</key>
    <string>en</string>
    <key>CFBundleExecutable</key>
    <string>ApexDriveDesktop</string>
    <key>CFBundleIdentifier</key>
    <string>com.apexdrive.Desktop</string>
    <key>CFBundleInfoDictionaryVersion</key>
    <string>6.0</string>
    <key>CFBundleName</key>
    <string>ApexDrive Companion</string>
    <key>CFBundleDisplayName</key>
    <string>ApexDrive Companion</string>
    <key>CFBundlePackageType</key>
    <string>APPL</string>
    <key>CFBundleShortVersionString</key>
    <string>1.0.0</string>
    <key>CFBundleVersion</key>
    <string>1</string>
    <key>LSMinimumSystemVersion</key>
    <string>13.0</string>
    <key>NSHighResolutionCapable</key>
    <true/>
    <key>NSLocalNetworkUsageDescription</key>
    <string>ApexDrive listens on local Wi-Fi UDP port 53535 to receive motion steering and pedal telemetry from your Honor 200 phone.</string>
</dict>
</plist>
PLIST

echo "Ad-hoc signing app bundle..."
codesign --force --deep --sign - "$APP_BUNDLE" >/dev/null 2>&1 || true

echo "Built bundle at: $APP_BUNDLE"
