# ApexDrive Implementation Status & Task Board

Last Updated: Steering Inversion Fix + Milestone 5 Feasibility Spike Complete (`BLOCKED` Gate Recorded)

## Milestone Status Overview

| Milestone | Description | Status | Evidence / Blockers |
|---|---|---|---|
| **M0** | Environment audit & repository foundation | **IMPLEMENTED & TESTED** | Clean repository tree, docs, ADRs, test vectors, schema created. |
| **M1** | Motion Engine (Quaternion, Calibration, Steering, Curves, Smoothing) | **IMPLEMENTED & TESTED** | 27/27 Swift mathematical test vectors + 6/6 JUnit `MotionEngineTest` cases pass (including Android `+Z` polarity fix `ANDROID_DEVICE_AXIS_Z = -1.0f` and antipodal quaternion hemisphere canonicalization). Honor 200 sensors verified via ADB. |
| **M2** | Mobile Dashboard & Audited Cockpit UI (Compose, Brushed Analog Pedals, State-Machine) | **IMPLEMENTED & TESTED** | 17/17 Android JUnit tests pass (`ControllerStateMachineTest`: 5, `MotionEngineTest`: 6, `PacketCodecTest`: 1, `PedalModelTest`: 5). Edge-to-edge Honor 200 display (`2664x1200`), zero overlaps, mutually exclusive turn indicators, live brushed analog pedals, and "Invert Steering Direction" setting toggle. |
| **M3** | Wireless Protocol & Bi-Directional UDP Telemetry (`APEX` + `ACK1`) | **IMPLEMENTED & TESTED** | 12/12 M3 unit tests pass + 1,293 live Wi-Fi UDP packets verified between Honor 200 (`10.167.84.54`) and Mac (`10.167.84.208:53535`) with verified `ACK1` 5–6ms RTT. |
| **M4** | macOS Companion (`ApexDrive.app`) & Keyboard/Mouse Adapter | **IMPLEMENTED & TESTED** *(GUI Cross-App `CGEvent`: IMPLEMENTED BUT NOT DEVICE-VERIFIED until user Accessibility grant)* | `ApexDriveCore` & `ApexDriveDesktop` build cleanly into `macos/build/ApexDrive.app`; unit/integration tests pass. Live OS keystroke injection into `TextEdit.app` awaits manual TCC Accessibility toggle for `com.apexdrive.Desktop`. |
| **M5** | Virtual Gamepad Feasibility Spike & Adapter | **BLOCKED** *(Feasibility Spike, Empirical Probe & Isolated Boundary: IMPLEMENTED & TESTED)* | System-wide virtual gamepad creation is **BLOCKED** on `macOS 27.2` (`MacBook Air M4`, SIP enabled, 0 signing identities): empirical probe proves `CoreHID.HIDVirtualDevice` returns `nil` and `IOHIDUserDeviceCreateWithProperties` returns `NULL` without Apple's restricted `com.apple.developer.hid.virtual.device` entitlement (requires paid Apple Developer Program + Apple approval). [`docs/decisions/m5_virtual_gamepad_feasibility.md`](docs/decisions/m5_virtual_gamepad_feasibility.md) & `ADR-004` completed; `8/8` `ApexDriveCoreTests` pass verifying empirical probe & fail-closed adapter boundary. |
| **M6** | Profiles & Game Compatibility Catalogue | **NOT STARTED** | Scheduled next using verified Keyboard & Mouse fallback + compatibility matrix (initial JSON schema & `ProfileStore` scaffolded in M4; game titles remain marked `untested`). |
| **M7** | Hardening, Performance & Release Readiness | **NOT STARTED** | Scheduled for Milestone 7. |

## Feature-Level Status

| Module / Feature | Status | Notes |
|---|---|---|
| Quaternion Math & Steering Pipeline (`ANDROID_DEVICE_AXIS_Z = -1.0f`) | IMPLEMENTED & TESTED | 27/27 vector tests + 6/6 JUnit tests pass; antipodal double-cover safe; UI/telemetry polarity aligned (left=CCW/-, right=CW/+). |
| Controller Finite State Machine (`controller_state_machine.md`) | IMPLEMENTED & TESTED | Pure reducer (`ControllerStateMachine`) enforces mutually exclusive turn indicators, gear clamping, and momentary button neutralization. |
| Reference-Aligned Mobile Cockpit UI | IMPLEMENTED & TESTED | Rebuilt wheel, `-`/`+` paddles, D-Pad, Turn Indicators, 2×2 Aux matrix, `PRND` pod, articulated E-Brake card, brushed pedals; installed on physical Honor 200. |
| Dual-Side UDP (`APEX` 56B + `ACK1` 12B) & Session Watchdog | IMPLEMENTED & TESTED | Randomized 64-bit `sessionId`, CRC32 validation, 50 Hz heartbeat transmit, 200 ms Watchdog expiration immediately releasing all keys. |
| macOS SwiftUI Companion App (6 Views + Emergency Stop) | IMPLEMENTED & TESTED | `ApexDrive.app` compiles cleanly for Apple Silicon (`arm64`) with live M5 OS Virtual Gamepad Probe & Controller Scanner inside Settings. |
| Keyboard/Mouse Adapter (`CGEvent` / `AXIsProcessTrusted`) | IMPLEMENTED BUT NOT DEVICE-VERIFIED | Tested deterministically in `ApexDriveCoreTests` via `MockKeyEventSink`, permission-denial guard, watchdog release; requires user Accessibility grant on `ApexDrive.app` for live `TextEdit.app` keystroke test. |
| Virtual Gamepad Feasibility Spike & Probe (`SystemVirtualGamepadProbe`) | IMPLEMENTED & TESTED | Empirically audits `SecTask` entitlements, `CoreHID.HIDVirtualDevice`, `IOHIDUserDeviceCreateWithProperties`, `GCController`, `GCRacingWheel`, and read-only IORegistry game HIDs. |
| System-Wide Virtual Gamepad Driver / Emission (`VirtualGamepadAdapter`) | BLOCKED | Blocked without paid Apple Developer Program enrollment + Apple restricted virtual-HID/DriverKit entitlement approval. Adapter stays `.blocked(...)` and never simulates fake gamepads. |
