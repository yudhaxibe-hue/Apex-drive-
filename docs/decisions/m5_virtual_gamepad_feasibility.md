# Milestone 5 Feasibility Spike: Virtual Gamepad on macOS

**Date:** 2026-11-10  
**Target Host:** MacBook Air M4 (`arm64e`), macOS 27.2 (`Build 26B123`), Xcode 27.2 (`Build 27B52`)  
**Decision:** **BLOCKED** for system-wide virtual gamepad creation on the current unentitled local build; retain isolated [`VirtualGamepadAdapter`](file:///Users/yudha/Documents/ApexDrive/macos/Adapters/VirtualGamepad/VirtualGamepadAdapter.swift) boundary and proceed with [`KeyboardMouseAdapter`](file:///Users/yudha/Documents/ApexDrive/macos/Adapters/KeyboardMouse/KeyboardMouseAdapter.swift) fallback (`CGEventPost` + Accessibility).

---

## 1. Host Environment & Security Baseline Audit

Measured directly on the target Apple Silicon development machine:

| Property | Observed Value |
|---|---|
| Operating System | `macOS 27.2` (`Build 26B123`) |
| Architecture | `arm64e` (Apple Silicon M4) |
| Xcode / SDKs | `Xcode 27.2` (`27B52`), `MacOSX27.2.sdk`, `DriverKit27.2.sdk`, Swift `6.4.2` |
| System Integrity Protection | `csrutil status`: **enabled** |
| Code-Signing Identities | `security find-identity -v -p codesigning`: **0 valid identities found** |
| Provisioning Profiles | `~/Library/MobileDevice/Provisioning Profiles` & Xcode `UserData`: **None** |
| Active DriverKit Extensions | `systemextensionsctl list`: Only Samsung Mobile USB extensions (`EZ5B6482X4`); no virtual HID gamepad/joystick extension present |
| Installed Third-Party Virtual HID | `/Library/Application Support/org.pqrs/Karabiner-DriverKit-VirtualHIDDevice`: **Not installed** |

---

## 2. Candidate Technology Evaluation Matrix

| Candidate | Mechanism | License | Apple Silicon / macOS 27.2 | Signing / Entitlements Required | Verdict |
|---|---|---|---|---|---|
| **Apple CoreHID (`HIDVirtualDevice`)** | Swift actor in `CoreHID.framework` (`macOS 15+`) creating system HID device from descriptor | Apple Proprietary SDK | Native arm64 (`MacOSX27.2.sdk`) | Restricted entitlement `com.apple.developer.hid.virtual.device` + Paid Apple Developer Program (\$99/yr) + Apple approval + Provisioning Profile | **BLOCKED** (empirically returned `nil` on host) |
| **Legacy IOKit `IOHIDUserDevice`** | `_IOHIDUserDeviceCreateWithProperties` in `IOKit.tbd` (public headers deprecated in `MacOSX27.2.sdk`) | Apple Proprietary SDK | Present dynamically in `IOKit.tbd` | Restricted entitlement `com.apple.developer.hid.virtual.device` + Apple Provisioning Profile | **BLOCKED** (empirically returned `NULL` on host) |
| **Custom `HIDDriverKit` `.dext`** | Embedded System Extension subclassing `IOUserHIDDevice` / `IOUserHIDEventService` + `OSSystemExtensionManager` | Apple Proprietary SDK | Native (`DriverKit27.2.sdk`) | Paid Apple Developer Program (\$99/yr) + Apple approval (`com.apple.developer.driverkit.family.hid.device`, `userclient-access`, `system-extension.install`) + Notarization + macOS System Settings approval | **BLOCKED** (requires paid account, Apple approval & system-level install consent per Spec §13) |
| **`OpenJoystickDriver` (`xsyetopz`)** | Open-source macOS app + DriverKit bridge supporting virtual Xbox/SDL/GC profiles | **MIT License** | Apple Silicon macOS 12+ | Requires paid Apple Developer Program signing & Apple virtual-HID entitlements (or installing external third-party signed release + user System Extension approval; daemon built for USB/BT hardware passthrough) | **BLOCKED** as embedded adapter without entitlements (documented as primary open-source MIT reference architecture) |
| **`Karabiner-DriverKit-VirtualHIDDevice` (`pqrs-org`)** | Signed DriverKit `.dext` (`VirtualHIDKeyboard` / `VirtualHIDPointing`) | **The Unlicense** (public domain) | Native arm64 | External pre-signed installer + System Extension approval; exposes **keyboard & pointing devices only** (virtual gamepad Issue #22 unimplemented) | **UNSUITABLE** (no analog gamepad/joystick support; duplicates `CGEvent` keyboard role) |
| **Legacy KEXTs (`foohid`, `360Controller`)** | Kernel-space `.kext` drivers | MIT / GPLv2 | Deprecated / Blocked under default arm64 security | Requires lowering Apple Silicon boot security & disabling SIP (`csrutil disable`) | **REJECTED / FORBIDDEN** (violates Spec §0 & Appendix B) |
| **`SDL2`/`SDL3` Virtual Joystick & `GCController` Snapshot** | Process-local `SDL_AttachVirtualJoystick` / `GCController.capture()` | zlib / Apple Proprietary | Process-local only | None | **REJECTED** (invisible to external Mac games, browsers, and system test utilities; Spec §0 forbids fake virtual devices) |

> **Side Note on Hardware Bluetooth HID (`BluetoothHidDevice`):** Android 9+ (Honor 200 Android 16) exposes `BluetoothHidDevice`, which pairs at the hardware Bluetooth Classic L2CAP HID layer rather than requiring macOS virtual-HID entitlements. However, per Spec §6.1 & §9 M5, Classic Bluetooth HID is an external device-side transport experiment (subject to OEM SDP restrictions and separate disconnect/reconnection testing), not a macOS `VirtualGamepadAdapter`, and remains outside M5 scope.

---

## 3. Empirical Probe Verification on Target Host

Executed non-destructive runtime probes via [`SystemVirtualGamepadProbe`](file:///Users/yudha/Documents/ApexDrive/macos/Adapters/VirtualGamepad/VirtualGamepadProbe.swift) (standalone probe + `ApexDriveCoreTests`) using a compliant USB HID GamePad descriptor (`Usage Page 0x01`, `Usage 0x05 Game Pad` in [`HIDGamepadDescriptor`](file:///Users/yudha/Documents/ApexDrive/macos/Adapters/VirtualGamepad/VirtualGamepadProbe.swift)):

- `SecTaskCopyValueForEntitlement("com.apple.developer.hid.virtual.device")` -> **`false`**
- `SecTaskCopyValueForEntitlement("com.apple.developer.driverkit.family.hid.device")` -> **`false`**
- `CoreHID.HIDVirtualDevice(properties:)` -> **`nil`** (`blockedReturnedNil`)
- `IOHIDUserDeviceCreateWithProperties(...)` -> **`NULL`** (`blockedReturnedNil`)
- `GCController.controllers().count` -> **`0`**
- `GCRacingWheel.connectedRacingWheels.count` -> **`0`**
- Read-only IORegistry `IOHIDDevice` GamePad/Joystick scan (`UsagePage 0x01`, `Usage 0x04/0x05/0x08`) -> **`0` controllers**
- `ApexDriveCoreTests`: **`8/8` tests pass**, explicitly verifying both real-host entitlement denial and fail-closed `InputRouter` rejection (`adapterUnavailable`, zero digital keyboard leakage when `.virtualGamepad` profile is selected).

---

## 4. Gate Decision & Legitimate Recovery Path

Per Specification Sections 5.5, 9 (M5), and 13:
1. **Virtual Gamepad Creation Status:** **`BLOCKED`** — No fake virtual controller or security bypass was created. [`VirtualGamepadAdapter`](file:///Users/yudha/Documents/ApexDrive/macos/Adapters/VirtualGamepad/VirtualGamepadAdapter.swift) returns `.blocked(...)` backed live by [`SystemVirtualGamepadProbe`](file:///Users/yudha/Documents/ApexDrive/macos/Adapters/VirtualGamepad/VirtualGamepadProbe.swift).
2. **Active Production Control Path:** [`KeyboardMouseAdapter`](file:///Users/yudha/Documents/ApexDrive/macos/Adapters/KeyboardMouse/KeyboardMouseAdapter.swift) (`CGEventPost` + `AXIsProcessTrusted()`) remains the active input adapter with explicit disclosure that keyboard keys cannot preserve analog 10%/50%/100% throttle/steering fidelity.
3. **Unblocking Path (Requires Explicit User Approval per Spec §13):**
   - Enroll in a paid Apple Developer Program account (\$99/yr),
   - Request Apple's restricted `com.apple.developer.hid.virtual.device` (for `CoreHID.HIDVirtualDevice`) and/or DriverKit HID entitlements (`com.apple.developer.driverkit.family.hid.device` + `com.apple.developer.system-extension.install`),
   - Re-sign `ApexDrive.app` with an Apple provisioning profile carrying that entitlement and validate `GCController.controllers()` recognition in both a macOS controller test utility and a real target racing game.
