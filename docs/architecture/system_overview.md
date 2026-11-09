# ApexDrive System Architecture Overview

```mermaid
flowchart TD
    subgraph MobileApp ["ApexDrive Mobile (Honor 200 5G)"]
        Sensors["Hardware Sensors (Rotation Vector / Gyro + Accel)"]
        OrientationMath["Orientation Normalization & Calibration (q_rel = q0^-1 * q)"]
        SwingTwist["Swing-Twist Twist Angle Extractor (Z-Axis)"]
        CurvesSmoothing["Deadband, Progressive Curves & Exponential Smoothing"]
        TouchPedals["Analog Pedals (Multi-Touch Vertical Tracks [0.0 - 1.0])"]
        PacketPacker["Packet Assembler & Integrity Check"]
    end

    subgraph TransportLayer ["Local Wi-Fi Network Transport"]
        UDPState["UDP Controller-State Channel (~60 Hz)"]
        TCPControl["Reliable Session & Pairing Handshake"]
    end

    subgraph macOSCompanion ["ApexDrive Desktop (macOS Apple Silicon M4)"]
        Receiver["Network.framework Receiver & Validator"]
        Watchdog["Session Watchdog & Stale Packet Detector"]
        AppDetector["NSWorkspace Foreground App Detector"]
        ProfileManager["Game Profile Manager & Mapping Engine"]
        InputRouter{"Input Adapter Switcher"}
        KMAdapter["Keyboard / Mouse Adapter (CGEventPost)"]
        GamepadAdapter["Virtual Gamepad Adapter (Feasibility Gated)"]
    end

    subgraph Games ["Mac Games"]
        GameInstance["Active Game (Native, Browser, Arcade)"]
    end

    Sensors --> OrientationMath
    OrientationMath --> SwingTwist
    SwingTwist --> CurvesSmoothing
    CurvesSmoothing --> PacketPacker
    TouchPedals --> PacketPacker
    PacketPacker --> UDPState

    UDPState --> Receiver
    Receiver --> Watchdog
    Watchdog --> ProfileManager
    AppDetector --> ProfileManager
    ProfileManager --> InputRouter
    InputRouter -->|Fallback Mode| KMAdapter
    InputRouter -->|Verified HID Mode| GamepadAdapter
    KMAdapter --> GameInstance
    GamepadAdapter --> GameInstance
```

## Data Flow Pipeline
1. **Sensor Ingestion**: Android SensorManager provides rotation vector quaternion $q$.
2. **Relative Frame Transformation**: Using calibrated neutral pose $q_0$, relative quaternion $q_r = q_0^{-1} \cdot q$ is computed.
3. **Swing-Twist Decomposition**: Isolates the rotation angle around the phone's steering axis ($Z$-axis in landscape mode).
4. **Pedal Processing**: Continuous pointer tracking measures vertical drag travel on accelerator and brake tracks ($0.0$ to $1.0$).
5. **State Transmission**: Packed into a 64-byte binary or JSON packet and transmitted via UDP to the Mac companion.
6. **Watchdog Protection**: If telemetry drops for more than $200\text{ ms}$, all game inputs instantly reset to neutral center ($0.0$) and all simulated keys are released.
