# ApexDrive Engineering Specification (Version 1.1)

Universal Wireless Smartphone Racing Controller for Mac Games.
Target Devices: Honor 200 5G (Android) + MacBook Air M4 (macOS).

## 1. System Vision & Scope
ApexDrive converts an Android smartphone into a wireless motion-controlled racing controller for macOS games with zero cloud dependency.
- **ApexDrive Mobile (Android)**: Motion sensing, relative quaternion orientation math, steering swing-twist decomposition, touch analog pedals (vertical travel tracks), pairing, diagnostics.
- **ApexDrive Desktop (macOS)**: Discovery/pairing, packet reception & watchdog, foreground-app detection, game profile matching, input translation (Keyboard/Mouse fallback & verified Virtual Gamepad).

## 2. Core Architecture
- **Orientation Mathematics**: Android Rotation Vector sensor fused to quaternion `q`. On calibration, reference pose `q0` is captured. Relative orientation `qr = q0^-1 * q`. Twist angle extracted along device steering axis using quaternion swing-twist decomposition.
- **Analog Pedals (Amendment 1.1)**: Progressive analog accelerator and brake with vertical travel tracks (0.0 to 1.0 float values). Multi-touch independent pointers. Safe return-to-zero on release, touch cancellation, or app pause.
- **Transport**: Low-latency UDP state channel (~60 Hz) + reliable pairing/session control channel over local Wi-Fi. Watchdog timeout resets simulated controls to neutral.
- **macOS Adapters**: Modular input adapter interface. Primary fallback: Keyboard/Mouse event posting. Research gate: Virtual Gamepad via legitimate macOS HID mechanisms.

## 3. Vocabulary for Feature Status
- `IMPLEMENTED & TESTED`
- `IMPLEMENTED BUT NOT DEVICE-VERIFIED`
- `BLOCKED`
- `NOT STARTED`
