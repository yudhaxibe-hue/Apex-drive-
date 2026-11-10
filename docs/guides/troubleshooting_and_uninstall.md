# ApexDrive Troubleshooting, Security Disclosures & Uninstall Guide

**Last Updated:** 2026-11-10

---

## 1. Troubleshooting

### Phone shows `UDP -> <IP>` instead of `MAC READY <X>ms`
- **Verify same Wi-Fi subnet:** Both Honor 200 and MacBook Air M4 must be on the same Wi-Fi LAN (avoid guest/AP-isolated networks).
- **Check Mac IPv4:** Open `ApexDrive.app → Connection` to verify your current active Wi-Fi interface IP (`en0`), then enter it in Honor 200 **⚙ CONFIG → Mac IPv4**.
- **Check macOS Firewall / Local Network permission:** If prompted by macOS Sequoia/27 ("Allow ApexDrive Companion to find devices on local networks?"), click **Allow**. Port is `UDP 53535`.
- **Fresh session needed:** In `ApexDrive.app → Connection`, click **Reset / Accept Fresh Session** if switching devices cleanly.

### Telemetry moves inside `ApexDrive.app → Input Monitor`, but games receive no keystrokes
1. Check `ApexDrive.app → Settings` for **Accessibility Permission**: it must read green **`GRANTED`**.
2. **Ad-Hoc Build Re-Toggle Quirk:** Because local builds use ad-hoc code signing (`codesign --sign -`), rebuilding `ApexDrive.app` changes the binary CDHash. If macOS still shows the toggle enabled but `ApexDrive.app` reports `DENIED / NEEDED`, remove ApexDrive from *System Settings → Privacy & Security → Accessibility* (`-` button) and re-add `/Users/yudha/Documents/ApexDrive/macos/build/ApexDrive.app`.
3. **Foreground Profile Check:** By design, `ApexDrive.app` stays safely silent when focused itself or when an unknown app/browser is active without an explicit bundle match or Manual Override (Spec §5.3 & §7.4). Check the status pill on **Home**.

### Analog Pedal / True Proportional Steering Unavailable Notice
- Per Engineering Spec **Milestone 5 Gate**, true macOS system-level Virtual Gamepad emulation (`CoreHID.HIDVirtualDevice` / `IOHIDUserDevice`) requires Apple's restricted entitlement `com.apple.developer.hid.virtual.device` issued under a paid Apple Developer Program certificate + DriverKit/HID approval.
- Until signed with that entitlement, [`KeyboardMouseAdapter`](file:///Users/yudha/Documents/ApexDrive/macos/Adapters/KeyboardMouse/KeyboardMouseAdapter.swift) provides digital key mapping (`WASD` / `Arrow` thresholds) cleanly and safely without falsely claiming analog game-pad output.

### Haptics feel too light / too strong on Android
- Open **⚙ CONFIG** on Honor 200 and adjust **Haptic Intensity (`25%–100%`)** or **Steering Detent Tick Interval (`5°/10°/15°/20°`)**, or toggle individual haptic channels off without affecting Wi-Fi steering telemetry.

### Corrupt `profiles.json` Safe Lockout
- If `profiles.json` (`~/Library/Application Support/ApexDrive/profiles.json`) is manually edited with invalid JSON or an incompatible `schemaVersion`, ApexDrive **fails closed** (blocks all key output) and displays a red recovery banner. Click **Reset Default Profiles** on **Home** or **Profiles** to restore defaults safely.

---

## 2. Privacy & Security Summary (Spec §6.4 & §11)

- **Local-Only Traffic:** Packets travel directly between Honor 200 and your MacBook over local Wi-Fi UDP (`53535`). Zero cloud servers, zero analytics SDKs, zero accounts.
- **Minimal Payload:** Only anonymized control axes (`steering`, `rawAngle`, `accelerator`, `brake`, flags, switches, 64-bit random `sessionId`, `sequence`, monotonic `timestampMs`, and `CRC32`) are transmitted. No location, camera, microphone, contacts, or raw sensor logs are transmitted.
- **Safety Interlocks:**
  - `200 ms` macOS watchdog immediately releases all held keys if phone telemetry drops.
  - Phone `onPause` / `onStop` neutralizes all controls and stops vibration cleanly.
  - Red **Disable Controller Output** button in `ApexDrive.app` halts all key events immediately.

---

## 3. Clean Uninstall Instructions

### macOS
1. Quit **ApexDrive Companion** (`⌘Q` or close its window).
2. *(Optional)* Remove Accessibility entry in *System Settings → Privacy & Security → Accessibility*.
3. Delete the built desktop app bundle and saved profiles directory:
   ```bash
   rm -rf /Users/yudha/Documents/ApexDrive/macos/build/ApexDrive.app
   rm -rf "$HOME/Library/Application Support/ApexDrive"
   ```
   No kernel extensions (`kext`), launch daemons, virtual HID drivers, or system-wide agents were installed.

### Android (Honor 200 5G)
- Long-press **ApexDrive** on your Honor 200 Home screen / App Drawer → **Uninstall**, or run via ADB:
  ```bash
  adb uninstall com.apexdrive
  ```
