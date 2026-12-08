# Android Cockpit Surface Brief

Scope: Native Android Jetpack Compose cockpit (`android/`) — Operate mode.

## Direction contract

- **THESIS**: Unify precision gyroscope steering and an authentic European heavy-truck cabin dashboard in a single uncluttered landscape shell with a customizable 4-slot quick dock and 1-tap Cluster, 58-Switchboard, and Responsive Custom Dash workspaces — eliminating duplicate top bars, crammed pills, and forced horizontal/vertical overflows.
- **OWN-WORLD**: European Truck Cabin on dark matte graphite (`#0D1015`) ground, brushed slate instrument bezels (`#161B24`), recessed switch pods (`#1E2430`), subtle 1dp machined hairlines (`#2A3242`), amber Scania/Volvo backlight (`#F59E0B`), cool cyan telemetry numerals (`#22D3EE`), emerald engage indicators (`#22C55E`), critical air/redline warning (`#EF4444`), tabular monospace instrumentation figures, and custom ISO vector pictograms with zero emojis.
- **STORY**: The driver pairs their laptop once via auto-discovery or 1-scan QR, sets wheel center in seconds, drives immediately with realistic physical feedback, and either glances at live cab vitals beside the wheel or flips cleanly into full dual-dial Cluster, grouped 58-action Switchboard, or custom SIM Dash without losing steering control.
- **FIRST VIEWPORT**: Single sleek `44dp`-tall top cab strip (`Connection + ETS2 status` pill on left, 4 clean Material segmented destinations `Drive / Cluster / Switches / Custom Dash` in center, `Quick Unit / Scan QR / Settings` icons on right). Beneath it (`820x369dp` landscape safe area): centered 3-spoke steering wheel + paddle shifters + centered trim bar; full-height brushed-metal Brake (left) & Gas (right) pedals with explicit `>=16dp` clearance from interior P/R/N/D & E-Brake pods; customizable 4-slot cab dock tucked cleanly on upper flanks.
- **FORM**: Operate-mode Material 3 Native Truck Cockpit — explicitly pinned European Truck Cabin aesthetic; code-led native Jetpack Compose with 48dp minimum touch targets and instant (`<=140ms` ease-out / critically damped spring) tactile press feedback.
- **FINISH**: unreviewed and undocumented is unfinished; this build ends with the finish review, the verdict, DESIGN.md, and every shipping raster carrying its provenance.
