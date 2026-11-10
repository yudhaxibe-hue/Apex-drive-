# Milestone 7 — Hardening, Performance Benchmarks & Release Readiness Report

**Report Date:** 2026-11-10  
**Hardware Under Test:**
- **Mobile Controller:** Honor 200 5G (`ELI-NX9`, Android 16 / API 36, Snapdragon octa-core, `2664×1200` landscape)
- **Desktop Companion:** MacBook Air M4 (`arm64e`, macOS 27.2 Build `26B123`, `16 GB` Unified Memory)
- **Network:** Local Wi-Fi LAN (`UDP :53535`, `10.167.84.54 ↔ 10.167.84.208`)

---

## 1. Empirical Performance & Optimization Benchmarks (Spec §10.1)

During live testing of the M6 build, profiling revealed a SwiftUI main-actor invalidation hotspot caused by unconditional `@Published` property writes on every UDP frame (~50–120 Hz) alongside duplicate Compose sensor transmissions (~170 Hz peak). Milestone 7 hardened both pipelines while keeping input routing latency at `0 ms` UI throttle:

| Metric | Pre-M7 Baseline | Post-M7 Hardened | Optimization Applied |
|---|---|---|---|
| **macOS `ApexDrive.app` CPU (Foreground Active)** | `82.9%` | `10.3% – 25.0%` | Differential `@Published` updates + `20 Hz` active UI gauge throttle; `0 ms` delay on `InputRouter.routePacket` |
| **macOS `ApexDrive.app` CPU (Backgrounded Behind Game)** | `~82.9%` | **`3.5%`** *(23.7× lower)* | `NSApp.isActive` gate throttles gauge counters to `2 Hz` during active gameplay while routing keys at full `50 Hz` |
| **macOS `ApexDrive.app` Resident Memory (RSS)** | `~94 MB` | `~104 – 114 MB` | Pooled `UdpReceiver.receiveBuffer` (`2048 B`), cached `resolvedProfile` lookup |
| **Wi-Fi UDP `ACK1` Round-Trip Latency** | `5 ms` | **`5 – 7 ms`** | Measured end-to-end on Honor 200 live telemetry pill (`MAC READY`) |
| **Android Cockpit CPU (`com.apexdrive`)** | Full 200 Hz sensor redraw | `~13.4%` (`107 / 800%` `top` cores) | `15 ms` (~66 Hz) UI sensor cadence cap + single coordinated `50 Hz` TX scheduler |
| **Android Memory & Battery Temp (`Honor 200`)** | N/A | `184 MB` PSS / `37.0°C` | Measured via `dumpsys meminfo` & `dumpsys battery` after active driving & haptics |
| **Honor 200 Vibrator Execution (`HapticEngine`)** | N/A | `0` dropped/rejected HAL calls | Dedicated daemon executor + `Step` waveforms verified `status: finished` in `dumpsys vibrator_manager` (`5 ms – 38 ms`) |

---

## 2. Security, Privacy & Reliability Hardening Audit (Spec §6.3, §6.4, §11)

| Control / Safeguard | Implementation Evidence | Verification |
|---|---|---|
| **NaN / Infinity Wire Clamping** | [`PacketCodec.kt`](file:///Users/yudha/Documents/ApexDrive/android/core/transport/PacketCodec.kt) & [`PacketCodec.swift`](file:///Users/yudha/Documents/ApexDrive/macos/Core/Transport/PacketCodec.swift) sanitize non-finite IEEE floats before/after wire serialization | `ProtocolHardeningTest.testPacketCodecSanitizesNonFiniteAndExtremeValuesSafely` (**PASS**) |
| **High-Rate Stress + Corrupt Burst Immunity** | `4,000` valid + `1,000` corrupt/truncated/CRC + `500` intruder-session + `500` out-of-order packets tested with `200 ms` watchdog expiry & reconnect handoff | `ApexDriveCoreTests.testHighRateStressCorruptBurstsAndSessionHandoffAfterWatchdog` (**PASS**) |
| **Zero Stuck Keys on Focus Switch & Emergency Stop** | Rapid switches (`TextEdit` → `ApexDrive` → `Finder`) and `isEmergencyDisabled = true` verify empty `currentlyHeldKeyCodes` | `ApexDriveCoreTests.testRapidForegroundSwitchAndEmergencyToggleLeavesZeroStuckKeys` (**PASS**) |
| **10,000-Frame Steering & Haptic Stability** | 10,000 continuous ±80° sweep samples verify `[-1, +1]` clamp, `±45°` lock, `±135°` wheel lock, bounded ticks & double-pulse lock thuds | `ProtocolHardeningTest.testHighFrequency10kFrameSteeringAndHapticsStressStability` (**PASS**) |
| **Corrupt Profile Store Fail-Closed** | Bad JSON or unsupported `schemaVersion` locks routing (`storeFailureReason != nil`) until explicit user reset | `ApexDriveCoreTests.testCorruptProfileStoreFailsClosedUntilResetToBuiltInDefaults` (**PASS**) |
| **Local-Only Privacy** | Socket binds `UDP :53535` locally only; zero cloud SDKs/endpoints, no raw IMU exfiltration, one-click `Clear Diagnostics Log` & `Reset Session` | Audited in source (`MainActivity.kt`, `CompanionCoordinator.swift`, `UdpSender.kt`, `UdpReceiver.swift`) |

---

## 3. Automated Test Suite Verification Summary (Clean Pass)

- **macOS `ApexDriveCoreTests` (`swift test`):** **12 / 12 PASSED**
- **Shared Math Verification (`MotionEngineTests.swift`):** **27 / 27 PASSED**
- **Android JVM Suite (`gradle testDebugUnitTest`):** **25 / 25 PASSED**
  - `ControllerStateMachineTest`: **5 / 5**
  - `HapticEngineTest`: **5 / 5**
  - `MotionEngineTest`: **7 / 7**
  - `PacketCodecTest`: **1 / 1**
  - `PedalModelTest`: **5 / 5**
  - `ProtocolHardeningTest`: **2 / 2**

---

## 4. Release Readiness Checklist (Spec §9 M7 & §12)

- [x] Android builds cleanly & installs on Honor 200 5G (`app-debug.apk`).
- [x] macOS Release bundle builds & signs (`macos/build/ApexDrive.app`) and runs on MacBook Air M4.
- [x] Shared 56-byte binary `APEX` + 12-byte `ACK1` UDP protocol with CRC32 & `200 ms` watchdog.
- [x] Relative quaternion calibration (`±45°` lock, `±2°` deadzone, `±135°` visual lock) verified on Honor 200.
- [x] Dual multi-touch analog pedals (`0%–100%`) with safe zero return on release/pause/disconnect.
- [x] Universal DualSense-inspired non-blocking haptics (`micro-ticks`, `0°` center notch, `±45°` double-pulse lock thud, progressive pedals, PRND/E-Brake clunks, tactile clicks) verified on Honor 200 hardware.
- [x] Game Profile schema v1 editor, JSON import/export, fail-closed validation & compatibility ledger.
- [x] M5 Virtual Gamepad Gate honestly investigated, probed empirically, documented & isolated as `BLOCKED`.
- [x] User guides ([`setup_and_pairing.md`](file:///Users/yudha/Documents/ApexDrive/docs/guides/setup_and_pairing.md), [`troubleshooting_and_uninstall.md`](file:///Users/yudha/Documents/ApexDrive/docs/guides/troubleshooting_and_uninstall.md)) complete.
- [ ] **Remaining Live User Verification Step (Outside Non-Interactive Agent Scope):** Toggle macOS Accessibility ON for `ApexDrive.app` and execute the live test drive in *Bus Simulator Indonesia* / Offline Browser Test Track (record result below per Spec §10.2).

---

## 5. Manual E2E Live Test Report Template — *Bus Simulator Indonesia* (Spec §10.2)

| Field | Record |
|---|---|
| **Builds** | Android `1.0.0` + macOS `1.0.0` (`Protocol v1`) |
| **Hardware / OS** | Honor 200 5G (`Android 16`) ↔ MacBook Air M4 (`macOS 27.2 Build 26B123`) |
| **Network** | Local Wi-Fi UDP (`:53535`, `5–7 ms` RTT) |
| **Game** | *Bus Simulator Indonesia* `v4.4.3` (`com.maleo.bussimulatorid.ios` — iOS App on Mac) |
| **Input Adapter** | `Keyboard & Mouse Fallback` (`WASD` + `Space` + `Q/E` + `[`/`]` — digital keys; Accessibility required) |
| **Results** | *(Fill after live drive: Touch Alternatives enabled? Steering smoothness? Pedals? Haptics? Disconnect neutralization <= 200ms?)* |
| **Status** | `Not tested` *(Update to `Pass` / `Pass with limitations` / `Fail` after user verification)* |
