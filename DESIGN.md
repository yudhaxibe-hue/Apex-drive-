# ApexDrive v2.0 Design System & Architecture

> Single source of truth for the tactile European Truck Cockpit visual craft, adaptive input curves, cross-platform companion architecture, and layout invariants.

## 1. Visual Language — European Truck Instrument Cabin

ApexDrive preserves the signature matte-graphite physical driving cockpit (`#17181B` grid canvas, sculpted leather 3-spoke wheel, brushed aluminum pedals, amber P/R/N/D selector, and E-brake lever) across `DashboardCockpitScreen`, while organizing gauges, 58 ETS2 switches, and presets into dedicated drawers and tabbed menus.

### Palette (`ApexPalette`)
| Token | Hex | Role |
|---|---|---|
| `BgGraphite` / `MatteGridBg` | `#17181B` | Primary cockpit calibration canvas background |
| `BgPanel` / `DeepCharcoal` | `#111318` | Panel trays, embedded dashboard backing |
| `SurfaceCard` / `SlateSurface` | `#1A1E26` | Modular switch, dial, and card bezels |
| `SurfaceElevated` | `#222833` | Selected/hovered switch state |
| `BorderHairline` / `BrushedBezel` | `#2C3444` | 1–1.5 dp tactile instrument bezels |
| `AmberGlow` | `#FF9E2C` | European instrument backlight, active gears, mode indicators |
| `CyanAccent` / `CyanTelemetry` | `#00E5FF` | Live digital telemetry values, gas pedal accent |
| `EmeraldActive` / `GreenOk` | `#00E676` | Linked host, turn signals, active toggle state |
| `CriticalRed` / `RedAlert` | `#FF3B30` | Brake pedal accent, E-brake engaged, armed trailer detach |

### Iconography Rules
- Zero emojis across all 58 ETS2 cab actions (`Ets2VectorIcons.iconFor(actionId)` maps every action to `Icons.Rounded.*` vectors).
- All Canvas strokes use density-independent `.dp.toPx()` units.

## 2. Steering Physics & Mutually Exclusive Modes

### Steering Input Modes (`SteeringInputMode`)
Exactly one input source controls steering at any time:
- **`GYRO`**: Hardware rotation vector (`±maxAngleDegrees`). On-screen wheel rim drag is locked; center horn remains active.
- **`TOUCH_WHEEL`**: Circular drag directly on the sculpted wheel rim with smooth self-centering release (`touchSelfCenterOnRelease`); gyro orientation is ignored.
- **`STEER_BUTTONS`**: Dedicated tactile Left / Right pads ramping smoothly while held; gyro & wheel rim drag are disabled.

### 180° ETS2 Handheld Adaptive Curve (`ResponseCurveType.ETS2_ADAPT`)
- Default phone lock: **`maxAngleDegrees = 90°`** (`180°` total sweep) for comfortable handheld ergonomics.
- Concave rational mapping (`evaluateEts2Adapt`):
  $$f(x) = \frac{(1 + k)x}{1 + kx}$$
  calibrated so **`x = 0.20` (20% phone turn) -> `f(0.20) = 0.40` (40% ETS2 wheel turn)** by default (`adaptRatioAt20Percent = 0.40f`), adjustable smoothly via slider with live curve plot in Settings, plus optional `speedAdaptiveDamping` above 40 km/h.

## 3. Landscape Layout & Zero-Overlap Invariants

Validated automatically via Robolectric Compose `boundsInRoot` tests (`UiLayoutAndBoundsTest`) across `820x369dp` (Honor 200 5G), `820x369dp @ 1.3x fontScale`, and `760x350dp` (`STEER_BUTTONS`):
- Proportional layout scale `s = minOf(maxWidth / 800.dp, maxHeight / 348.dp)`.
- Flank Brake (`[cx - 388s..cx - 314s]`) and Gas (`[cx + 314s..cx + 388s]`) stay separated from inner D-Pad / Aux / Gear (`[cx + 162s..cx + 304s]`) / Mode Pill / E-Brake columns with pairwise zero overlap.
- Single `42dp` top Cab Header Strip + Slide-Out Cab Menu Drawer prevent stacked chrome collisions.

## 4. Cross-Platform Companion Mesh

- **Ports**: UDP `:53535` (APEX driving stream), UDP `:53538` (LAN Auto-Discovery `APEX_DISCOVER_V1`), WebSocket `:53536` (binary fallback), WebSocket `:53537` (ETS2 Telemetry + CRC32 Button Box + `.apexdash` push), HTTP `:5173` (local companion web & `/api/dash`).
- **Pairing**: Zero hardcoded OS labels or LAN IPs; automatic UDP `:53538` scan + `_apexdrive._udp.` mDNS + `apexdrive://pair` QR deep link supported on both Windows (`UdpDiscoveryResponder.cs`) and macOS (`UdpDiscoveryResponder.swift` + `TelemetryButtonBoxServer.swift`).
- **OTA & Cloud**: Cloudflare Worker (`apexdrive-api.apexdrive-yudha.workers.dev`) + GitHub Releases `latest.json` verified via SHA-256 and `PackageManager` signing certificate match (`AppUpdateManager`).
