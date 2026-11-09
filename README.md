# ApexDrive 🏎️📱

**Universal Wireless Smartphone Racing Controller for Mac Games**  
Turn your Honor 200 into an intelligent steering wheel with progressive analog pedals and ultra-low latency wireless control for macOS.

---

## Target Devices
- **Mobile Device**: Honor 200 5G (Android 14 / MagicOS)
- **Desktop Companion**: MacBook Air M4 (macOS 15/27 Apple Silicon)

---

## Core Capabilities
1. **Intelligent Relative Calibration**: Calibrate at *any* comfortable physical holding pose as neutral center ($q_r = q_0^{-1} \cdot q$).
2. **Quaternion Swing-Twist Decomposition**: Isolate steering rotation along the device steering axis ($Z$-axis in landscape mode), eliminating unwanted tilt/pitch crosstalk.
3. **Progressive Proportional Response**: Configurable maximum lock angle, adjustable dead zone to suppress micro-tremors, progressive response curves, and time-aware exponential low-pass smoothing.
4. **Analog Accelerator & Brake Pedals (Amendment 1.1)**: Continuously variable vertical travel tracks ($0.0$ to $1.0$ float values) with multi-touch independent tracking and fail-safe return-to-zero.
5. **Fail-Safe Watchdog & Session Management**: Automatic input neutralization on packet loss, touch cancellation, app pause, or session disconnect.
6. **Modular macOS Input Adapters**: High-speed Keyboard/Mouse event posting and research-gated Virtual Gamepad adapter.

---

## Repository Structure
```
ApexDrive/
├── PROJECT_SPEC.md              # Engineering specification v1.1
├── IMPLEMENTATION_STATUS.md     # Feature and milestone status board
├── ARCHITECTURE_DECISIONS.md    # ADR records (ADR-001)
├── docs/                        # Architecture, Protocol, and UI documentation
├── shared/
│   ├── protocol-schema/         # JSON schema for high-frequency telemetry packets
│   └── test-vectors/            # Deterministic quaternion & steering test vectors
├── android/                     # Mobile controller (Kotlin / Jetpack Compose)
│   ├── core/
│   │   ├── motion/              # Quaternion math, sensor capability inspection
│   │   ├── steering/            # Calibration manager, progressive steering engine
│   │   └── model/               # Controller state data models
│   └── feature/                 # Onboarding, controller dashboard, settings
├── macos/                       # macOS Companion (SwiftUI / Network.framework)
└── tools/
    └── protocol-test/           # Mathematical verification harness and test runner
```

---

## Running Motion Engine Mathematical Verification
Run the self-contained mathematical test suite directly on macOS:
```bash
swift -module-cache-path /tmp/swift-cache tools/protocol-test/MotionEngineTests.swift
```
