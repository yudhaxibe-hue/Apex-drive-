# ApexDrive Game Compatibility Matrix & Evidence Ledger (Milestone 6)

**Last Updated:** 2026-11-10  
**Target Mac Configuration:** MacBook Air M4 (`arm64e`), macOS 27.2 (`Build 26B123`)  
**Target Phone Configuration:** Honor 200 5G (`ELI-NX9`), Android 16  
**Active System Input Adapter:** [`KeyboardMouseAdapter`](file:///Users/yudha/Documents/ApexDrive/macos/Adapters/KeyboardMouse/KeyboardMouseAdapter.swift) (`CGEventPost`, digital key fallback — Virtual Gamepad M5 Gate **BLOCKED**)

---

## 1. Compatibility Status Vocabulary (Spec §7.2)

- **Untested:** Profile exists or app is installed on host, but not yet verified end-to-end inside a real session.
- **Input Verified:** Mac companion receives expected phone telemetry and maps output actions cleanly (`ApexDriveCoreTests` / `InputMonitor` verified).
- **Game Verified:** Target game responds reliably to steering, pedals, menus/pause, and disconnect neutralization in a documented test on this actual Mac.
- **Limited:** Works with explicitly disclosed restrictions (e.g., digital WASD / Arrow key approximations without true analog throttle/steering).
- **Unsupported:** No legitimate working input path available under platform rules.

---

## 2. Host Game & Browser Compatibility Matrix (Spec §7.3 & §7.4)

> **Spec §7.3 Rule:** Do **not** mark *Car Parking Multiplayer 2*, *GTA Vice City*, *Bus Simulator Indonesia*, or any title as supported/verified until genuinely tested on this MacBook Air M4 configuration.

| Title / Target | Bundle ID | Source & Version | Input Adapter Mode | Status | Observed Evidence & Limitations |
|---|---|---|---|---|---|
| **Offline Browser Input & Focus Track** ([`browser_input_test_page.html`](file:///Users/yudha/Documents/ApexDrive/docs/testing/browser_input_test_page.html)) | Manual override (`com.apple.Safari`, `com.google.Chrome`, `com.brave.Browser`, `com.microsoft.edgemac`) | Local HTML5 Canvas (`v1.0`) | `keyboardMouse` (`Arrows` or `WASD` + `Space`) | **Input Verified (Limited — Digital Keys)** | Verified via unit/mock keystroke tests (`ApexDriveCoreTests`); real browser focus requires clicking canvas + TCC Accessibility grant on `ApexDrive.app`. No external script injection. |
| **Apple TextEdit** (Keystroke Target) | `com.apple.TextEdit` | Built-in macOS `1.21` | `keyboardMouse` (`WASD` + `Space`) | **Input Verified (Mock) / Pending Live TCC Grant** | `5/5` M4/M6 routing tests verify exact `A`/`D`/`W`/`S` KeyDown/KeyUp, reversal release, self-focus pause, and 200 ms watchdog release. Live GUI OS keystroke delivery waits for user toggle in *Privacy & Security > Accessibility*. |
| **Roblox Player** | `com.roblox.RobloxPlayer` | Installed `/Applications` (`0.726.0.7261140`) | `keyboardMouse` (`WASD` template) | **Untested** | App bundle detected on target M4 Mac; per-experience driving bindings differ and live session has not yet been run. |
| **Bus Simulator Indonesia** | `com.maleo.bussimulatorid.ios` | Installed `/Applications` (`4.4.3`, iOS-on-Mac WrappedBundle) | `keyboardMouse` | **Untested** | Spec §1.3 & §7.3 disclosure: iPadOS/iOS wrapped apps on Apple Silicon often ignore `CGEvent` WASD unless configured with Touch Alternatives or external keyboard support. |
| **Car Parking Multiplayer 2** | Uninstalled (Manual template) | N/A | `keyboardMouse` | **Untested** | Placeholder template only; not installed or verified on host. |
| **GTA Vice City** | Uninstalled (Manual template) | N/A | `keyboardMouse` | **Untested** | Placeholder template only; not installed or verified on host. |
| **Analog Gamepad / Racing Wheel Mode** | Any `.virtualGamepad` profile | Apple CoreHID / DriverKit | `virtualGamepad` | **Unsupported / BLOCKED (M5 Gate)** | Blocked on SIP-enabled macOS without Paid Apple Developer Program + Apple `com.apple.developer.hid.virtual.device` entitlement. [`InputRouter`](file:///Users/yudha/Documents/ApexDrive/macos/Core/Input/InputRouter.swift) fails closed (`adapterUnavailable`) with zero silent keyboard leakage. |

---

## 3. Manual Browser Testing Checklist (Spec §7.4)

1. Open **Game Detection** inside `ApexDrive.app` and click **Open Browser Input Test Track (.html)** (opens in Safari / Chrome / Brave / Edge).
2. Notice browsers remain in **Safe Unconfigured State** by default so normal web typing never gets hijacked by steering movements.
3. Under **Manual Profile Override**, choose **Browser Racing — Arrow Keys (Manual Profile)** or **Browser Racing — WASD**.
4. Ensure `ApexDrive.app` has macOS **Accessibility** access in *System Settings > Privacy & Security > Accessibility*.
5. Click inside the HTML5 track canvas until the badge turns green (`CANVAS FOCUSED — RECEIVING KEYS`) — steering tilt and analog pedal threshold (`>= 12%`) will drive the test car and release immediately on watchdog timeout (`200 ms`), canvas blur, or focus switch back to ApexDrive.
