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
