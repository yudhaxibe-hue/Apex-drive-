# ApexDrive Mobile Cockpit UI/UX Specification

Conforming to Specification Version 1.1 and the User Reference Image.

## 1. Visual Design Architecture
The mobile dashboard transforms the Honor 200 5G display into an automotive racing instrument cluster:
- **Atmosphere**: Dark carbon/charcoal background (`#101216` to `#0A0C0E`), restrained neon accents (`#00E5FF` Cyan, `#00E676` Green, `#E53935` Red, `#FF9100` Amber).
- **Central Visual Anchor**: Realistic 3-spoke sports steering wheel with perforated leather rim, 12 o'clock center alignment stripe, center horn hub with hex bolts, live physical rotation, and paddle shifters.
- **Pedal Clusters**: Vertical brushed metallic pedals with traction grip grooves, hex corner fasteners, black rubber footrests, and glowing LED travel gauges.
- **Secondary Controls**: D-Pad, Headlights, Camera, Turn indicators, E-Brake / Handbrake module with status LED, and Gear selector (P, R, N, D).

## 2. Analog Pedals (Amendment 1.1 Mandatory Behavior)
- **Continuous Proportional Control**: Both accelerator and brake provide continuous values in `[0.0, 1.0]`.
- **Vertical Travel Tracks**:
  - Dragging upward increases value progressively.
  - Dragging downward decreases value.
  - Supports both drag-to-position and tap-at-position.
  - Live numeric percentage badges display the exact output transmitted to the Mac companion.
- **Independent Multi-Touch**:
  - Independent pointer tracking ensures left-foot braking and right-foot throttle operate simultaneously without pointer conflict.
- **Safety Neutralization**:
  - Touch release returns to `0.0` by default.
  - Touch cancellation, pointer interruption, incoming calls, screen sleep, or app pause immediately triggers `PedalState.RELEASED` and resets output to `0.0`.
