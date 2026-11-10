# Architecture Decision Records (ADRs)

## ADR-001: Architecture, Motion Mathematics, Transport, and Input Adapters

### Status
Accepted

### Context
ApexDrive transforms an Android smartphone (specifically Honor 200 5G) into a motion-sensing steering wheel controller for macOS games running on Apple Silicon (M4 MacBook Air). Games accept different input mechanisms (virtual gamepad or keyboard/mouse). Sensor data can suffer from drift, arbitrary holding angles, and network jitter.

### Decisions

1. **Relative Quaternion Calibration & Swing-Twist Decomposition**:
   - The user holds the phone at *any* comfortable angle in landscape orientation and taps "Calibrate Centre".
   - This records reference orientation $q_0$.
   - Live orientation $q$ is mapped to relative orientation $q_r = q_0^{-1} \cdot q$.
   - A swing-twist decomposition isolates the rotation around the device's steering axis (the landscape $Z$-axis perpendicular to the screen or $Y$-axis depending on sensor orientation).
   - The extracted twist angle is converted to normalized steering in $[-1.0, +1.0]$.
   - This prevents gimbal lock, eliminates tilt-axis contamination, and accommodates any initial holding position.

2. **Analog Pedals (Amendment 1.1)**:
   - Accelerator and brake are normalized floating point values in $[0.0, 1.0]$.
   - Mobile UI provides continuous vertical travel sliders.
   - Immediate safety return-to-zero occurs on touch-up, touch-cancellation, app backgrounding, or session loss.

3. **Dual-Channel Wireless Protocol**:
   - High-frequency telemetry (60–120 Hz) uses UDP with sequence numbering, timestamps, and watchdog timeout.
   - Low-frequency control (pairing, profile negotiation, calibration commands) uses reliable channel/handshake.
   - Bluetooth LE is treated as an optional secondary investigation, not an initial guarantee.

4. **Input Adapter Strategy**:
   - **Keyboard/Mouse Adapter**: Primary baseline fallback using macOS `CGEventPost` / Accessibility APIs.
   - **Virtual Gamepad Adapter**: Subject to M5 feasibility spike. If macOS system virtual gamepad creation requires unsigned kernel drivers or blocked entitlements, keyboard/mouse remains the working path without pretending a virtual gamepad is present.

### Consequences
- Modular separation ensures core steering math and transport work independently of whether a virtual gamepad is active.
- Safe-by-default behavior guarantees stuck inputs are prevented on disconnect.

---

## ADR-002: Controller Button State-Machine & Reference Cockpit UI Architecture

### Status
Accepted

### Context
During Milestone 4 UI audit against the user's reference dashboard, independent boolean toggles on UI composables allowed invalid concurrent indicator states (both Left and Right turn indicators active simultaneously), momentary controls (`D-Pad`, `Horn`) latched indefinitely, and secondary control mutations were not forwarded to `UdpSender.sendState`. Furthermore, Stitch MCP / Design Skills are not installed in this environment.

### Decisions
1. **Pure Finite-State-Machine Reducer (`ControllerStateMachine`)**: Replaced independent UI boolean mutations with typed `ControllerAction` events and `TurnIndicatorState` (`OFF | LEFT | RIGHT`) plus constructor invariant `require(!(turnIndicatorLeft && turnIndicatorRight))`, documented in [`docs/architecture/controller_state_machine.md`](docs/architecture/controller_state_machine.md).
2. **Cutout-Safe Native Canvas Cockpit**: Rebuilt Jetpack Compose cockpit components visually matching the reference dashboard directly inside Honor 200's `WindowInsets.displayCutout` safe arena, inspected via real ADB screencaps.
3. **Serialized UDP + `"ACK1"` Round-Trip + Randomized Session ID**: Added single-thread `UdpSender` dispatcher, per-session randomized `sessionId`, 50 Hz heartbeat ticker, and compact 12-byte macOS `"ACK1"` echo for genuine RTT connection status.

## ADR-003: macOS Companion Architecture & Accessibility Permission Gate (M4)

### Status
Accepted

### Context
Milestone 4 requires native macOS Companion views, foreground application monitoring, JSON profiles, and safe Keyboard/Mouse input translation without faking virtual gamepad hardware.

### Decisions
1. **SwiftPM Modular Split (`ApexDriveCore` + `ApexDriveDesktop`) + App Bundle (`build_app.sh`)**: Keeps networking, session/watchdog state, foreground-app detection (`NSWorkspace`), profile store, and input adapters independently testable via `swift test` while producing a standalone `ApexDrive.app` (`com.apexdrive.Desktop`) compatible with macOS Accessibility TCC prompts.
2. **Deterministic DispatchSource Watchdog**: Uses `DispatchSourceTimer` with synchronous lock-safe timeout neutralization (`releaseAllInputs`) rather than Main-thread `Timer` loops, eliminating async key-release latency.
3. **Self-Focus Safety Suspension**: `InputRouter` automatically releases held keys when `ApexDrive` itself is frontmost or an unconfigured app is active, preventing accidental keystrokes inside configuration screens.

---

## ADR-004: Milestone 5 — Virtual Gamepad Feasibility Evaluation & Gate Decision

### Status
Accepted — Gate Outcome: **BLOCKED** (Retain `VirtualGamepadAdapter` boundary; continue with `KeyboardMouseAdapter` fallback)

### Context
Spec Sections 5.5 and 9 (M5) require an empirical feasibility spike before writing or enabling virtual gamepad event emission on Apple Silicon macOS (`MacBook Air M4`, `macOS 27.2 Build 26B123`, SIP enabled, `0` code-signing identities, `0` provisioning profiles). No fake gamepad device or macOS security bypass may be used.

### Evaluated Options (Full Matrix in [`docs/decisions/m5_virtual_gamepad_feasibility.md`](file:///Users/yudha/Documents/ApexDrive/docs/decisions/m5_virtual_gamepad_feasibility.md))
1. **`CoreHID.HIDVirtualDevice` (`macOS 15+` user-space Swift actor)** & **Legacy `IOKit.IOHIDUserDeviceCreateWithProperties`**: Empirically tested on target M4 host using a compliant HID GamePad descriptor (`0x01 / 0x05`); both returned `nil` / `NULL` because the host binary lacks Apple's restricted `com.apple.developer.hid.virtual.device` entitlement and provisioning profile (requires paid Apple Developer Program + Apple approval).
2. **Custom `HIDDriverKit` `.dext`** & **`OpenJoystickDriver` (MIT)**: Require paid Apple Developer Program membership, restricted DriverKit + virtual-device entitlement approvals, notarization, and user System Settings approval for kernel/driver extensions.
3. **`Karabiner-DriverKit-VirtualHIDDevice` (The Unlicense)**: Not installed on host and exposes only Virtual Keyboard / Virtual Pointing devices (`VirtualHIDKeyboard`, `VirtualHIDPointing`), not gamepads or analog joysticks.
4. **Legacy KEXTs (`foohid`, `360Controller`)** & **Process-Local APIs (`SDL_AttachVirtualJoystick`, `GCController.capture()`)**: Rejected — legacy kexts require weakening Apple Silicon boot security/SIP, while process-local APIs are invisible to external macOS games.

### Decisions
1. **Honest M5 Gate Closure (`BLOCKED`)**: Keep [`VirtualGamepadAdapter`](file:///Users/yudha/Documents/ApexDrive/macos/Adapters/VirtualGamepad/VirtualGamepadAdapter.swift) strictly fail-closed (`availability` returns `.blocked(...)`, `apply` is a no-op) until a paid Apple Developer certificate + restricted virtual-HID entitlement approval enables a real OS-recognized controller in `GCController.controllers()`.
2. **Empirical Runtime Probe & Controller Scanner**: Implement [`SystemVirtualGamepadProbe`](file:///Users/yudha/Documents/ApexDrive/macos/Adapters/VirtualGamepad/VirtualGamepadProbe.swift) (using `Security.SecTask`, `CoreHID`, `IOKit`, `GameController`, and read-only IORegistry `IOHIDDevice` metadata — avoiding `IOHIDManagerOpen` Input Monitoring prompts) and expose live probe diagnostics in [`SettingsPermissionsView`](file:///Users/yudha/Documents/ApexDrive/macos/App/ApexDriveApp.swift).
3. **Continue M6 on Verified Adapter Path**: Continue game-profile work using [`KeyboardMouseAdapter`](file:///Users/yudha/Documents/ApexDrive/macos/Adapters/KeyboardMouse/KeyboardMouseAdapter.swift) while preserving exact analog vs. digital disclosures in profiles and UI.

---

## ADR-005: Milestone 6 — Game Profile Schema v1, Corrupt-Store Fail-Closed Guard, and Safe Browser Matching

### Status
Accepted

### Context
Spec §7.1–§7.4 and §11 require persistent game profiles with schema versioning, import/export, strict compatibility evidence tracking, browser game profiles without website script injection, and fail-closed safety if `profiles.json` is corrupt or schema-mismatched.

### Decisions
1. **Backwards-Compatible Schema v1 Validation (`shared/protocol-schema/game-profile.schema.json`)**: Extended [`GameProfile`](file:///Users/yudha/Documents/ApexDrive/macos/Core/Profiles/GameProfile.swift) with D-Pad, shift paddle mappings, and structured Spec §7.3 test-matrix evidence metadata while preserving backward-compatible `Codable` decoding defaults for M4 v1 files. Enforced strict key-name, threshold range, and `schemaVersion == 1` validation inside [`ProfileStore`](file:///Users/yudha/Documents/ApexDrive/macos/Core/Profiles/ProfileStore.swift).
2. **Fail-Closed Corrupt Store Protection**: If on-disk `profiles.json` fails JSON decoding or schema validation, [`ProfileStore`](file:///Users/yudha/Documents/ApexDrive/macos/Core/Profiles/ProfileStore.swift) enters `storeFailureReason != nil` and [`InputRouter`](file:///Users/yudha/Documents/ApexDrive/macos/Core/Input/InputRouter.swift) immediately neutralizes outputs (`.profileCorruptOrIncompatible`) until the user explicitly recovers via `resetToBuiltInProfiles()`.
3. **Browser Safe-by-Default Policy & Local Test Screen**: Safari, Chrome, Brave, and Edge never auto-trigger blind keyboard strokes by bundle ID; browser profiles are activated explicitly via Manual Override and verified against [`docs/testing/browser_input_test_page.html`](file:///Users/yudha/Documents/ApexDrive/docs/testing/browser_input_test_page.html) without script injection into third-party websites.
4. **Physical Steering Lock & Visual Synchronization Curve**: Updated mobile [`SteeringEngine`](file:///Users/yudha/Documents/ApexDrive/android/core/steering/SteeringEngine.kt) with continuous phase unwrapping across `±180°`, `±45°` comfortable physical tilt clamp, `±2°` level deadzone, and `±135°` synchronized visual wheel lock.

---

## ADR-006: Universal DualSense-Inspired Haptics & M7 Performance Hardening

### Status
Accepted

### Context
The universal mobile controller must provide tactile feedback across every driving game (steering progression detents, `0°` center notch, `±45°` lock double-pulse thud, progressive pedal feedback, and mechanical switch clunks/clicks) without adding input latency to UDP telemetry or triggering unsupported primitive drops on Honor 200's vibrator HAL. Furthermore, live telemetry profiling identified SwiftUI redraw CPU overhead on macOS (`82.9%`) and excess `SENSOR_DELAY_GAME` Compose redraw churn on Android.

### Decisions
1. **Pure Planner + Non-Blocking Step/Waveform Executor (`android/core/haptics/`)**: Isolated deterministic cue planning ([`HapticEngine`](file:///Users/yudha/Documents/ApexDrive/android/core/haptics/HapticEngine.kt)) from Android's dedicated single-thread vibrator executor ([`AndroidHapticFeedbackManager`](file:///Users/yudha/Documents/ApexDrive/android/core/haptics/AndroidHapticFeedbackManager.kt)). Empirically verified Honor 200 (`ELI-NX9`) drops `VibrationEffect.Composition` primitives (`ignored_unsupported`) while executing `VibrationEffect.createOneShot` and `createWaveform` reliably (`finished`); used capability-aware amplitude/duration scaling with priority protection so low-priority micro-ticks never cancel lock thuds or shifter clunks.
2. **UI-Decoupled Zero-Latency Routing & Sensor Pacing**: Decoupled macOS `InputRouter.routePacket` (`0 ms` delay on all arriving frames) from SwiftUI `@Published` diffing in [`CompanionCoordinator`](file:///Users/yudha/Documents/ApexDrive/macos/App/CompanionCoordinator.swift) (`20 Hz` when active, `2 Hz` when backgrounded behind external games) and capped Android Compose IMU updates to `15 ms` (`~66 Hz`) with coordinated `50 Hz` UDP scheduling, cutting macOS backgrounded gameplay CPU from `82.9%` down to `3.5%`.
3. **NaN/Infinity Wire Hardening**: Added explicit `.isFinite()` sanitization in [`PacketCodec.kt`](file:///Users/yudha/Documents/ApexDrive/android/core/transport/PacketCodec.kt) before range clamping (complementing receiver-side checks in [`PacketCodec.swift`](file:///Users/yudha/Documents/ApexDrive/macos/Core/Transport/PacketCodec.swift)).
