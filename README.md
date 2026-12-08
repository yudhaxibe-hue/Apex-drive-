<p align="center">
  <img src="shared/assets/apexdrive-logo.png" alt="ApexDrive" width="160" />
</p>

# ApexDrive

**Wireless Smartphone Racing & ETS2 Cockpit Controller + Modular Telemetry Dashboard**  
Turn an Android smartphone (**Honor 200 5G**) or mobile browser into a low-latency wireless steering wheel, pedal set, tactile button box, and customizable instrument cluster for **Windows PC** (ETS2/ATS) and **macOS (Apple Silicon)**.

---

## Direct Install Packages (Click to Download → Double-Click / Tap to Install)

| Platform | Package | Install |
|---|---|---|
| **Windows (x64)** | [`ApexDrive-Windows-x64-Setup.exe`](https://github.com/yudhaxibe-hue/Apex-drive-/releases/latest/download/ApexDrive-Windows-x64-Setup.exe) | Double-click `.exe` installer (includes self-contained companion, web cockpit & firewall helper) |
| **Windows (Portable)** | [`ApexDrive-Windows-x64-Portable.zip`](https://github.com/yudhaxibe-hue/Apex-drive-/releases/latest/download/ApexDrive-Windows-x64-Portable.zip) | Extract and double-click `ApexDrive.Windows.exe` |
| **macOS (Apple Silicon)** | [`ApexDrive-macOS-arm64.dmg`](https://github.com/yudhaxibe-hue/Apex-drive-/releases/latest/download/ApexDrive-macOS-arm64.dmg) · [`ApexDrive-macOS-arm64.pkg`](https://github.com/yudhaxibe-hue/Apex-drive-/releases/latest/download/ApexDrive-macOS-arm64.pkg) | Open `.dmg` & drag to Applications, or double-click `.pkg` |
| **Android (APK)** | [`ApexDrive-Android.apk`](https://github.com/yudhaxibe-hue/Apex-drive-/releases/latest/download/ApexDrive-Android.apk) | Download on phone & tap to install |

All release installers are published on the [GitHub Releases](https://github.com/yudhaxibe-hue/Apex-drive-/releases/latest) page via `.github/workflows/release.yml`.

---

## Key Features
1. **Quaternion Motion Steering (`SteeringEngine`)**: Relative neutral calibration ($q_r = q_0^{-1} \cdot q$), swing-twist Z-axis isolation, continuous phase unwrapping, `±45°` physical tilt lock, `±2°` center deadzone, progressive curves, and `±135°` synchronized wheel visualization.
2. **Universal PS5 DualSense-Inspired Haptics (`HapticEngine`)**: Non-blocking off-UI vibrator architecture with `5–10 ms` wheel detent ticks, `8 ms` center notch at `0°`, `30–40 ms` double-pulse steering lock bump stops, `5–18 ms` progressive pedal resistance + `100%` bump, `25–35 ms` PRND/E-Brake mechanical clunks, and `10–15 ms` switch tactile clicks.
3. **Brushed-Metal Multi-Touch Analog Pedals**: Independent `0.0–1.0` floating-point travel tracks for Brake & Gas with safe immediate return-to-zero on release/pause/disconnect.
4. **Low-Latency Wireless Telemetry & Watchdog (`APEX` 56B / `ACK1` 12B)**: `~5–7 ms` local Wi-Fi RTT, CRC32 integrity, NaN/Inf wire sanitization, random session IDs, and `200 ms` dead-man watchdog key neutralization.
5. **macOS Companion (`ApexDrive.app`)**: Real-time input monitor, Accessibility-gated `CGEvent` [`KeyboardMouseAdapter`](file:///Users/yudha/Documents/ApexDrive/macos/Adapters/KeyboardMouse/KeyboardMouseAdapter.swift), fail-closed JSON v1 [`ProfileStore`](file:///Users/yudha/Documents/ApexDrive/macos/Core/Profiles/ProfileStore.swift), offline browser focus test track, and empirically probed [`VirtualGamepadAdapter`](file:///Users/yudha/Documents/ApexDrive/macos/Adapters/VirtualGamepad/VirtualGamepadAdapter.swift) boundary (`BLOCKED` in M5 pending Apple HID entitlement).

---

## Documentation & Guides
- **Setup, Pairing & First Live Test Guide (incl. *Bus Simulator Indonesia*):** [`docs/guides/setup_and_pairing.md`](file:///Users/yudha/Documents/ApexDrive/docs/guides/setup_and_pairing.md)
- **Troubleshooting, Privacy & Uninstall:** [`docs/guides/troubleshooting_and_uninstall.md`](file:///Users/yudha/Documents/ApexDrive/docs/guides/troubleshooting_and_uninstall.md)
- **M7 Hardening, Performance Benchmarks & Release Report:** [`docs/testing/m7_hardening_and_performance_report.md`](file:///Users/yudha/Documents/ApexDrive/docs/testing/m7_hardening_and_performance_report.md)
- **Game Compatibility Matrix:** [`docs/compatibility/game_compatibility_matrix.md`](file:///Users/yudha/Documents/ApexDrive/docs/compatibility/game_compatibility_matrix.md)
- **M5 Virtual Gamepad Feasibility Evaluation:** [`docs/decisions/m5_virtual_gamepad_feasibility.md`](file:///Users/yudha/Documents/ApexDrive/docs/decisions/m5_virtual_gamepad_feasibility.md)
- **Architecture Decisions & Status Board:** [`ARCHITECTURE_DECISIONS.md`](file:///Users/yudha/Documents/ApexDrive/ARCHITECTURE_DECISIONS.md) • [`IMPLEMENTATION_STATUS.md`](file:///Users/yudha/Documents/ApexDrive/IMPLEMENTATION_STATUS.md)

---

## Building & Verifying

### macOS Companion & Core Tests
```bash
cd /Users/yudha/Documents/ApexDrive/macos
CLANG_MODULE_CACHE_PATH=/tmp/clang-cache SWIFTPM_MODULECACHE_OVERRIDE=/tmp/swift-cache \
  swift test -Xswiftc -module-cache-path -Xswiftc /tmp/swift-cache --scratch-path /tmp/apexdrive-swift-build
/Users/yudha/Documents/ApexDrive/macos/scripts/build_app.sh
swift -module-cache-path /tmp/swift-cache /Users/yudha/Documents/ApexDrive/tools/protocol-test/MotionEngineTests.swift
```

### Android Controller (`Honor 200 5G`)
```bash
cd /Users/yudha/Documents/ApexDrive/android
export JAVA_HOME=/opt/homebrew/opt/openjdk@17
/opt/homebrew/bin/gradle testDebugUnitTest installDebug --no-daemon
```
