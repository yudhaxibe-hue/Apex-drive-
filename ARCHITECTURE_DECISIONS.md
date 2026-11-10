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
