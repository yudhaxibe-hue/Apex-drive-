# ApexDrive Implementation Status & Task Board

Last Updated: Steering Lock Calibration + Milestone 6 (Profiles & Compatibility Catalogue) Complete

## Milestone Status Overview

| Milestone | Description | Status | Evidence / Blockers |
|---|---|---|---|
| **M0** | Environment audit & repository foundation | **IMPLEMENTED & TESTED** | Clean repository tree, docs, ADRs, test vectors, schema created. |
| **M1** | Motion Engine (Quaternion, Calibration, Steering, Curves, Smoothing) | **IMPLEMENTED & TESTED** | 27/27 Swift vectors + 7/7 JUnit `MotionEngineTest` pass (continuous phase unwrapping, `±45°` physical tilt lock, `±2°` deadzone, `±135°` visual wheel lock, Android `+Z` polarity fix). |
| **M2** | Mobile Dashboard & Audited Cockpit UI (Compose, Brushed Analog Pedals, State-Machine) | **IMPLEMENTED & TESTED** | 18/18 Android JUnit tests pass (`ControllerStateMachineTest`: 5, `MotionEngineTest`: 7, `PacketCodecTest`: 1, `PedalModelTest`: 5). Installed & running on Honor 200 (`2664x1200`). |
| **M3** | Wireless Protocol & Bi-Directional UDP Telemetry (`APEX` + `ACK1`) | **IMPLEMENTED & TESTED** | 12/12 M3 unit tests pass + live Wi-Fi UDP telemetry & `5ms` RTT `ACK1` verified on Honor 200 -> MacBook Air M4. |
| **M4** | macOS Companion (`ApexDrive.app`) & Keyboard/Mouse Adapter | **IMPLEMENTED & TESTED** *(Live Cross-App `CGEvent`: IMPLEMENTED BUT NOT DEVICE-VERIFIED until user Accessibility grant)* | `ApexDriveCore` & `ApexDriveDesktop` build cleanly into `macos/build/ApexDrive.app`. Live OS keystroke delivery into external apps/games awaits manual TCC Accessibility toggle for `com.apexdrive.Desktop`. |
| **M5** | Virtual Gamepad Feasibility Spike & Adapter | **BLOCKED** *(Feasibility Spike, Empirical Probe & Isolated Boundary: IMPLEMENTED & TESTED)* | Empirical host probe on `macOS 27.2` confirms `CoreHID.HIDVirtualDevice` (`nil`) and `IOHIDUserDeviceCreateWithProperties` (`NULL`) require restricted entitlement `com.apple.developer.hid.virtual.device` (paid Apple Developer Program + Apple approval). Full evaluation in [`docs/decisions/m5_virtual_gamepad_feasibility.md`](file:///Users/yudha/Documents/ApexDrive/docs/decisions/m5_virtual_gamepad_feasibility.md). |
| **M6** | Profiles & Game Compatibility Catalogue | **IMPLEMENTED & TESTED** *(Live Game Play Verification: IMPLEMENTED BUT NOT DEVICE-VERIFIED until user grants Accessibility & tests installed titles)* | Schema v1 ([`game-profile.schema.json`](file:///Users/yudha/Documents/ApexDrive/shared/protocol-schema/game-profile.schema.json)), full [`ProfileStore`](file:///Users/yudha/Documents/ApexDrive/macos/Core/Profiles/ProfileStore.swift) validation + corrupt-store fail-closed safeguard, [`ProfilesView`](file:///Users/yudha/Documents/ApexDrive/macos/App/ApexDriveApp.swift) editor/filter/file JSON import-export, D-Pad/paddle key routing, offline [`browser_input_test_page.html`](file:///Users/yudha/Documents/ApexDrive/docs/testing/browser_input_test_page.html), and truthful [`game_compatibility_matrix.md`](file:///Users/yudha/Documents/ApexDrive/docs/compatibility/game_compatibility_matrix.md). |
| **M7** | Hardening, Performance & Release Readiness | **NOT STARTED** | Scheduled next. |

## Feature-Level Status

| Module / Feature | Status | Notes |
|---|---|---|
| Physical `±45°` Tilt Lock, `±2°` Deadzone & `±135°` Visual Wheel Lock | IMPLEMENTED & TESTED | Prevents 360°/180° wraparound; keeps UI wheel synchronized with `[-1.0, +1.0]` normalized telemetry. |
| Controller Finite State Machine (`controller_state_machine.md`) | IMPLEMENTED & TESTED | Pure reducer enforces mutually exclusive turn indicators, gear clamping, and momentary safety release. |
| Dual-Side UDP (`APEX` 56B + `ACK1` 12B) & 200ms Watchdog | IMPLEMENTED & TESTED | Randomized 64-bit `sessionId`, CRC32 validation, 50 Hz heartbeat, watchdog key neutralization. |
| Keyboard/Mouse Adapter (`CGEvent` / D-Pad / Paddles) | IMPLEMENTED BUT NOT DEVICE-VERIFIED | Tested deterministically (`10/10` `ApexDriveCoreTests` via `MockKeyEventSink`); awaits user Accessibility toggle on `ApexDrive.app` for live external app injection. |
| Virtual Gamepad Adapter (`VirtualGamepadAdapter`) | BLOCKED | Honestly isolated `.blocked(...)` pending Paid Apple Developer Program + Apple HID/DriverKit entitlement approval. |
| Profile Editor, JSON Import/Export & Fail-Closed Validation | IMPLEMENTED & TESTED | Full SwiftUI editor sheet, filter chips, `NSSavePanel`/`NSOpenPanel`, corrupt JSON fail-closed banner & recovery, schema v1 check. |
| Game Compatibility Matrix & Offline Browser Focus Track | IMPLEMENTED & TESTED | Catalogue grounded in installed host apps (`TextEdit`, `Roblox`, `Bus Simulator Indonesia`, browsers); untested titles honestly marked `untested`. |
