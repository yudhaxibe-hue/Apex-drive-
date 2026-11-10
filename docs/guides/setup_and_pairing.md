# ApexDrive Setup, Pairing & First Live Drive Guide

**Last Updated:** 2026-11-10  
**Supported Devices:** Honor 200 5G (Android) + MacBook Air M4 (macOS Apple Silicon)  
**Transport:** Local-Only Wi-Fi UDP (Port `53535`, zero cloud / zero ADB dependency during play)

---

## 1. Launching the macOS Companion (`ApexDrive.app`)

1. Open `/Users/yudha/Documents/ApexDrive/macos/build/ApexDrive.app` (or run `open /Users/yudha/Documents/ApexDrive/macos/build/ApexDrive.app`).
2. Confirm the sidebar status indicator reads **UDP Socket Listening (Local-Only)** on port `53535` and check your Mac's Wi-Fi IPv4 address under **Connection** (e.g., `en0: 10.167.84.208`).
3. **Grant macOS Accessibility Permission (Required for Cross-App Control):**
   - Go to the **Settings** tab inside `ApexDrive.app` and click **Request / Open Accessibility Prompt**.
   - macOS opens *System Settings → Privacy & Security → Accessibility*.
   - Enable the toggle next to **ApexDrive Companion**.
   - Return to `ApexDrive.app` — the badge changes from `DENIED / NEEDED` to green **`GRANTED`**.
   - *(Note: Without Accessibility granted, telemetry still streams into ApexDrive's **Input Monitor**, but `CGEvent` keystrokes are blocked by macOS before reaching games.)*

---

## 2. Launching & Pairing on Honor 200 5G (Android)

1. Ensure your Honor 200 and MacBook Air are on the **same Wi-Fi network** (USB cable is *not* required during play).
2. Launch **ApexDrive** on your Honor 200 (locks automatically to full-screen edge-to-edge landscape).
3. Tap **⚙ CONFIG** at the top-center telemetry pill if you need to update **Mac IPv4** or **UDP Port (`53535`)**.
4. Once packets flow, the phone's top pill switches from amber `UDP -> ...` to green **`MAC READY <X>ms`** (typically `~5–8 ms` RTT over local Wi-Fi), and `ApexDrive.app` displays **`Honor 200 — Connected`**.
5. **Calibrate Centre Before Steering:**
   - Hold the phone comfortably level at your natural driving grip.
   - Tap the **↺** green recalibrate circle under the steering wheel (or **↺ Calibrate Centre** inside **⚙ CONFIG**).
   - Verify the steering trim dot sits dead-center and the `↺` button border turns green.

---

## 3. Tuning Universal Steering, Pedals & DualSense-Style Haptics

Tap **⚙ CONFIG** in the top-center bar on Android to adjust settings globally across every game:
- **Physical Tilt Limit (Full Lock):** Default **`±45°`** (range `25°–90°`). Turning further saturates cleanly at ±100% without 360° wheel spin.
- **Visual Wheel Lock:** Default **`±135°`** (matches realistic in-game wheel lock synchronization).
- **Center Dead Zone:** Default **`±2.0°`** (eliminates hand-tremor drift when driving straight).
- **Steering & Pedal Curves:** Independent **Linear / Progressive** curves + Sensitivity sliders for Steering, Accelerator (`GAS`), and Brake (`BRAKE`).
- **Universal Haptic Feedback (All Games):**
  - Steering angle detent ticks (`5–10 ms` every `10°`, configurable `5°/10°/15°/20°`).
  - `0°` Center-notch tick (`8 ms`) when passing dead center.
  - Firm double-pulse thud (`30–40 ms` pulses) at the `±45°` lock boundary.
  - Progressive pedal travel pulses (`5–18 ms`) + bottom-out bump at `100%` Gas/Brake.
  - Mechanical clunks (`25–35 ms`) for **P/R/N/D** shifts & **E-Brake**, plus crisp clicks (`10–15 ms`) for D-Pad, Horn, Lights, Camera, Turn Signals, Diff Locks, and Paddles.

---

## 4. First Live End-to-End Test: Bus Simulator Indonesia (Plus Verification Sanity Check)

We strongly recommend doing a **30-second sanity check** first, followed immediately by **Bus Simulator Indonesia**:

### Step A — Quick Live Sanity Check (Optional, 30 sec)
1. Click **Game Detection → Open Browser Input Test Track (.html)** inside `ApexDrive.app`, pick **Browser Racing — Arrow Keys (Manual Profile)** or **WASD**, click inside the track canvas, and steer/press Gas on your Honor 200.
2. Confirm car steering, braking, E-Brake (`Space`), Paddles, and Turn Indicators respond cleanly, and release immediately when releasing controls or clicking back into `ApexDrive.app`.

### Step B — Running Bus Simulator Indonesia (`com.maleo.bussimulatorid.ios`)
1. Confirm **Accessibility** is **`GRANTED`** in `ApexDrive.app` (**Settings** tab).
2. Launch `/Applications/BusSimulatorIndonesia.app` on your MacBook Air and bring it to the foreground.
   - `ApexDrive.app` automatically detects bundle ID `com.maleo.bussimulatorid.ios` and selects the **`Bus Simulator Indonesia (iOS App on Mac — Untested)`** profile (`WASD` + `Space` + `Q/E` + `[`/`]` + `L/C/H`).
3. **Important iOS-on-Mac Control Note (Spec §1.3 & §7.3):**
   - *Bus Simulator Indonesia* on Apple Silicon Macs is an **iOS/iPadOS WrappedBundle (`v4.4.3`)**.
   - **If the bus steers/accelerates directly via `WASD`**: check responsiveness on straights and turns, tweak **Steer Threshold** / **Pedal Threshold** in `ApexDrive.app → Profiles → Edit`, and adjust Android **Sensitivity / Dead Zone**.
   - **If the bus ignores raw keyboard `WASD`:** iPad apps running under macOS *Touch Alternatives* often require opening **Bus Simulator Indonesia → Menu bar → Settings (`⌘,`) → Touch Alternatives** (or Keyboard Controls in macOS app menu) and enabling key-to-touch mappings for **`A / D`** (steering) and **`W / S`** (gas/brake) before iOS UI touch zones react to `CGEvent` keys.
4. **Safety Disconnect Test:** During driving, tap **Disable Controller Output** in `ApexDrive.app` (or background ApexDrive on Honor 200) — all held keys (`W/A/S/D/Space`) must release within `<= 200 ms` with zero stuck acceleration.
5. **Honest Recording:** Record your exact findings (`Game Version`, `Touch Alternatives` setting used, latency, steering/pedal behavior, issues) in the Manual Test Report table inside [`docs/testing/m7_hardening_and_performance_report.md`](file:///Users/yudha/Documents/ApexDrive/docs/testing/m7_hardening_and_performance_report.md).
