# Product

<!-- impeccable:product-schema 1 -->

## Platform

android

## Users

Sim-truck and driving game players running Euro Truck Simulator 2 (or other PC/Mac driving titles) full-screen on a Windows PC or MacBook while holding an Android phone (e.g., Honor 200 5G, `820x360dp` landscape) in two hands as a gyroscope steering wheel, or mounting the phone on a stand as a dedicated instrument cluster and cab switchboard.

## Product Purpose

Deliver the entire driving controller, live truck instrument cluster, 58-control cab switchboard, and SIM Dashboard-style customizable layout deck inside a single cohesive native Android application — paired automatically over Wi-Fi or 1-scan QR code and updated seamlessly in-app without repetitive manual GitHub downloads.

## Positioning

Unlike web-only telemetry dashboards (which lack native low-latency gyroscope steering and multi-touch pressure pedals) or generic controller apps (which show basic buttons with zero truck instruments), ApexDrive unifies:
1. Hardware 6-axis sensor-fused gyroscope steering wheel (`:53535` UDP) and multi-touch pressure Brake/Gas pedals.
2. Live RenCloud SCS SDK truck telemetry (`:53537` WS) driving backlit European truck gauges, tell-tales, drivetrain, and trip computer.
3. All 58 ETS2 cab/engine/lights/cruise/suspension/advisor/camera switches with physical press feedback and emergency key release.
4. Responsive customizable `.apexdash` dashboards synced live from the laptop or cloud without reinstalling the APK.

## Operating Context

- Full-screen ETS2 gameplay on Windows laptop (with Windows companion reading `Local\SCSTelemetry` and injecting scan codes) or driving games on macOS (with macOS companion forwarding driving input and `:53537` keyboard actions).
- Landscape two-handed phone posture (high thumb reachability, clear separation between pedals, gears, E-brake, and cab switches) and stand-mounted landscape mode.
- Variable Wi-Fi LAN environments and Android system accessibility (`fontScale` up to `1.3x`, dark theme, notch/cutout/gesture insets).

## Capabilities and Constraints

- Zero emojis in UI controls; crisp vector ISO cab symbols and Material 3 components throughout.
- Steering & pedal state MUST remain uninterrupted when switching to switches, cluster, or custom dash views (configurable or active continuous control).
- No hardcoded private IP defaults; zero-typing LAN auto-discovery (`_apexdrive._udp.` + UDP `:53538`) and 1-scan `apexdrive://pair` QR pairing.
- In-app 1-tap APK self-updater (`latest.json` via Cloudflare Worker + GitHub Releases fallback) paired with persistent CI release signing.
- Honest telemetry provenance (`SDK-native` vs `Derived` vs explicitly `Unavailable`, never fabricating missing channels like `turboBoost` or `cabinWindows`).

## Brand Commitments

- **Product name**: ApexDrive (`com.apexdrive`)
- **Pinned Aesthetic Direction**: Authentic European Truck Instrument Cabin — brushed dark slate/graphite surfaces, backlit amber/cyan automotive gauges, custom vector ISO dashboard symbols (no emojis), tactile physical rocker switches.
- **Navigation Philosophy**: "Best of all three" — focused uncluttered Drive cockpit with a 4-slot customizable thumb dock, smooth auto-enrichment when ETS2 connects, 1-tap access to Full Cluster, Organized Switchboard, and Responsive Custom Dash without overlapping chrome or duplicate header bars.
- **Logo**: `/Users/yudha/Documents/ApexDrive/shared/assets/apexdrive-logo.png`

## Evidence on Hand

- Confirmed device target: Honor 200 5G (`ELI-NX9`, ~`820x369dp` landscape, tested with hardware screenshots and ADB).
- Confirmed SCS SDK source: RenCloud `scs-sdk-plugin` (`Local\SCSTelemetry`) and 58-action catalog (`shared/ets2-keymap.json`).
- Cloud/DevOps connected accounts: Cloudflare (`yudha.xibe@gmail.com`), Spacefast (`Yudha's Team`), GitHub Releases (`yudhaxibe-hue/Apex-drive-`), Linear (`yudhajit`).

## Product Principles

1. **Drive First, Zero Clutter**: Never double-stack headers or bury the wheel and pedals behind cramped rows. Every pixel in Drive earns its space.
2. **Physical Cabin Truth**: Gauges, needles, rocker switches, and ISO tell-tales look and behave like authentic European cab hardware (amber/cyan illumination, instant tactile response).
3. **Continuity Across Modes**: Switching tabs to toggle beacons, suspension, or check trip fuel never drops steering lock or snaps pedals to zero.
4. **Zero-Friction Pairing & Updates**: Pair in 1 QR scan or automatic LAN discovery; receive dashboard templates live over the air and update the app in 1 tap.
5. **Verified Craft**: No release ships without automated Compose layout/overlap/touch-target assertions across phone sizes and `fontScale = 1.3x`.
