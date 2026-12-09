# ApexDrive — Future Scope & v2.3+ Roadmap

Logged from live testing & user review after `v2.2.2`:

## 1. Analog Gauges in `HYBRID` & `DRIVE` (Without Clutter)
- **Goal**: Replace or augment plain numeric readouts (`-- KM/H`, `-- L`) with compact analog/arc dials for **Speedometer (KM/H)**, **RPM (Tacho)**, and **Fuel** inside both **HYBRID** and **DRIVE** modes.
- **How to fit cleanly without making it clumsy**:
  - **HYBRID**: The center telemetry row already has a 3-card header (`Gear/Retarder`, `Speed`, `Fuel`). Converting the `Speed` and `Fuel` cards into compact semi-circular/arc mini-dials (with crisp digital readout centered inside the arc and an integrated thin **RPM** outer ring or bar) keeps the exact same footprint while giving true instrument-cluster visuals.
  - **DRIVE**: The central `TelemetryHud` banner can use a **twin-arc cockpit pod** (Speed arc on the left, RPM/Fuel arc on the right, Gear badge centered) so thumbs stay clear of the controls below.
  - **Larger Steering Wheel & Pointers**: Slightly increase the steering wheel diameter and thicken/enlarge the top-center orange marker & needle pointers across `HYBRID` and `DRIVE` for better visibility at a glance.

## 2. Complete 58-Key ETS2 Bindings on macOS & Windows
- Currently, **35** ETS2 actions are mapped in [Ets2Keymap.cs](file:///Users/yudha/Documents/ApexDrive/windows/src/ApexDrive.Core/Keymap/Ets2Keymap.cs) (Windows) and **17** core cab actions are mapped in [KeyboardMouseAdapter.swift](file:///Users/yudha/Documents/ApexDrive/macos/Adapters/KeyboardMouse/KeyboardMouseAdapter.swift) (macOS), compared to the **58** cab actions displayed in [Ets2KeymapCatalog.kt](file:///Users/yudha/Documents/ApexDrive/android/core/model/Ets2KeymapCatalog.kt).
- Expand both macOS and Windows keymaps to cover all remaining secondary cab keys (cameras `1`–`8`, Route Advisor pages, window lift, suspension height, trailer attach/detach, etc.) and let users customize bindings in-app.

## 3. De-clutter `DRIVE` Canvas by Moving `GYRO | WHEEL | KEYS` Out
- **Observation**: The `GYRO | WHEEL | KEYS` switcher is already accessible via the top-left Menu (Quick Controls drawer), making the on-canvas pill in `DRIVE` redundant.
- **Benefit**: Removing the on-canvas `GYRO | WHEEL | KEYS` pill frees up the center-bottom area for:
  - Larger `KM/H`, `RPM`, and `FUEL` analog arc dials + bigger steering wheel & pointers.
  - Game-adaptive quick actions (e.g., **GTA V**: Radio, Camera, Horn, Handbrake, Boost/Nitro; **ETS2**: Retarder, Diff Lock, Axle Lift, Advisor).

## 4. Recommended Missing Features & UI Refinements (`v2.3+`)
1. **Live Interactive Game Mode Switching (ETS2 vs GTA V)**:
   - Auto-switch Android's default tab/action bar based on the detected game (`ETS2` -> `HYBRID` / truck controls, `GTA V` -> `DRIVE` / car controls) and sync the active game profile badge (`ETS2` / `GTA V`) cleanly in real time.
2. **Per-Game Steering Sensitivity & Deadzone Presets**:
   - Separate steering curve / `180°` vs `900°` lock-to-lock presets for **Trucks (ETS2/ATS)** vs **Cars (GTA V / Racing)** so switching games doesn't require manual sensitivity tuning.
3. **Custom Keybinding & Button Box Editor (Desktop + Android)**:
   - Let users remap any of the 58 cab buttons or GTA V keys directly in the macOS/Windows companion UI without editing JSON/code.
4. **Telemetry Recording & Trip Summary**:
   - Optional session stats card (top speed, distance driven, fuel used, average latency `ms`) in `SIM DASH` / `CLUSTER`.
5. **UI Polish Refinements**:
   - Subtle shift-light LED bar across the top of `TelemetryHud` (green -> amber -> redline RPM).
   - High-contrast night/day cockpit theme toggle and smoother haptic feedback profiles (gear clunk, cruise engage, ABS/brake rumble).
   - Auto-reconnecting companion banner with a 1-tap `Reconnect` button if Wi-Fi drops briefly.
