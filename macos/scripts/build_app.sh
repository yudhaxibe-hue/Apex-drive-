#!/usr/bin/env zsh
set -euo pipefail

SCRIPT_DIR="${0:A:h}"
MACOS_DIR="${SCRIPT_DIR:h}"
ROOT_DIR="${MACOS_DIR:h}"
SCRATCH_DIR="/tmp/apexdrive-swift-build"
BUILD_DIR="$MACOS_DIR/build"
APP_BUNDLE="$BUILD_DIR/ApexDrive.app"
DMG_STAGING="$BUILD_DIR/dmg-staging"
DMG_PATH="$BUILD_DIR/ApexDrive-macOS-arm64.dmg"
PKG_PATH="$BUILD_DIR/ApexDrive-macOS-arm64.pkg"
LOGO_PNG="$ROOT_DIR/shared/assets/apexdrive-logo.png"

mkdir -p /tmp/swift-cache /tmp/clang-cache "$BUILD_DIR"
cd "$MACOS_DIR"

echo "Building ApexDriveDesktop (arm64 macOS release)..."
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

# Generate AppIcon.icns from clean shared logo if present
ICON_PLIST_ENTRY=""
if [[ -f "$LOGO_PNG" ]] && command -v iconutil >/dev/null 2>&1; then
    ICONSET_DIR="/tmp/ApexDriveAppIcon.iconset"
    rm -rf "$ICONSET_DIR"
    mkdir -p "$ICONSET_DIR"
    sips -z 16 16     "$LOGO_PNG" --out "$ICONSET_DIR/icon_16x16.png"      >/dev/null
    sips -z 32 32     "$LOGO_PNG" --out "$ICONSET_DIR/icon_16x16@2x.png"   >/dev/null
    sips -z 32 32     "$LOGO_PNG" --out "$ICONSET_DIR/icon_32x32.png"      >/dev/null
    sips -z 64 64     "$LOGO_PNG" --out "$ICONSET_DIR/icon_32x32@2x.png"   >/dev/null
    sips -z 128 128   "$LOGO_PNG" --out "$ICONSET_DIR/icon_128x128.png"    >/dev/null
    sips -z 256 256   "$LOGO_PNG" --out "$ICONSET_DIR/icon_128x128@2x.png" >/dev/null
    sips -z 256 256   "$LOGO_PNG" --out "$ICONSET_DIR/icon_256x256.png"    >/dev/null
    sips -z 512 512   "$LOGO_PNG" --out "$ICONSET_DIR/icon_256x256@2x.png" >/dev/null
    sips -z 512 512   "$LOGO_PNG" --out "$ICONSET_DIR/icon_512x512.png"    >/dev/null
    sips -z 1024 1024 "$LOGO_PNG" --out "$ICONSET_DIR/icon_512x512@2x.png" >/dev/null
    iconutil -c icns "$ICONSET_DIR" -o "$APP_BUNDLE/Contents/Resources/AppIcon.icns"
    rm -rf "$ICONSET_DIR"
    ICON_PLIST_ENTRY=$'    <key>CFBundleIconFile</key>\n    <string>AppIcon</string>'
fi

APP_VERSION="${APEXDRIVE_VERSION:-2.2.2}"
cat > "$APP_BUNDLE/Contents/Info.plist" << PLIST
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
    <string>${APP_VERSION}</string>
    <key>CFBundleVersion</key>
    <string>20202</string>
    <key>NSHumanReadableCopyright</key>
    <string>Antigravity • ApexDrive</string>
$ICON_PLIST_ENTRY
    <key>LSMinimumSystemVersion</key>
    <string>13.0</string>
    <key>NSHighResolutionCapable</key>
    <true/>
    <key>NSLocalNetworkUsageDescription</key>
    <string>ApexDrive listens on local Wi-Fi UDP port 53535 to receive motion steering and pedal telemetry from your phone.</string>
</dict>
</plist>
PLIST

SIGN_IDENTITY="${MACOS_SIGN_IDENTITY:--}"
echo "Signing app bundle with identity: $SIGN_IDENTITY..."
codesign --force --deep --sign "$SIGN_IDENTITY" "$APP_BUNDLE" >/dev/null 2>&1 || true

# Build drag-and-drop .dmg
if command -v hdiutil >/dev/null 2>&1; then
    echo "Packaging DMG at: $DMG_PATH"
    rm -rf "$DMG_STAGING" "$DMG_PATH"
    mkdir -p "$DMG_STAGING"
    cp -R "$APP_BUNDLE" "$DMG_STAGING/ApexDrive Companion.app"
    ln -s /Applications "$DMG_STAGING/Applications"
    hdiutil create -volname "ApexDrive Companion" -srcfolder "$DMG_STAGING" -ov -format UDZO "$DMG_PATH" >/dev/null
    rm -rf "$DMG_STAGING"
fi

# Build double-click .pkg installer
if command -v pkgbuild >/dev/null 2>&1; then
    echo "Packaging PKG at: $PKG_PATH"
    rm -f "$PKG_PATH"
    pkgbuild \
      --component "$APP_BUNDLE" \
      --install-location "/Applications" \
      --identifier "com.apexdrive.Desktop.pkg" \
      --version "${APP_VERSION}" \
      "$PKG_PATH" >/dev/null
fi

echo "Built bundle: $APP_BUNDLE"
echo "Built DMG:    $DMG_PATH"
echo "Built PKG:    $PKG_PATH"
