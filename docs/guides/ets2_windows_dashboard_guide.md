# ApexDrive × ETS2 Windows Companion & Modular Dashboard Guide

## 1. Windows PC Setup Checklist
1. **Install Telemetry Plugin (`RenCloud/scs-sdk-plugin`)**:
   - Place the 64-bit `scs-telemetry.dll` inside `<ETS2_DIR>\bin\win_x64\plugins\` (create `plugins` if missing).
   - Launch ETS2 and accept the **"SDK activated"** prompt.
   - **VERIFY**: Confirm `SdkActive == true` in the ApexDrive Windows companion against your installed ETS2 patch.
   - Alternative Stage-1 source: Funbit `ets2-telemetry-server` (`http://127.0.0.1:25555/api/ets2/telemetry`) — `FunbitRelayReader.cs` polls this automatically if `Local\SCSTelemetry` is inactive.
2. **Analog Driving Input (`ViGEmBus` or PWM fallback)**:
   - Install signed `ViGEmBus` drivers on Windows 10/11 (upstream Nefarius repo was archived Nov 2, 2023; signed installers remain functional).
   - **VERIFY**: Confirm Xbox 360 virtual controller connects in `ApexDrive.Windows` and appears in ETS2 Controls (`Controller`).
   - If `ViGEmBus` is unavailable, `PwmKeyboardFallbackAdapter` automatically falls back to 40 ms PWM `SendInput` scan codes.
3. **Firewall Rules (Private Network Profile)**:
   - Run [setup-firewall.ps1](file:///Users/yudha/Documents/ApexDrive/windows/scripts/setup-firewall.ps1) as Administrator (`netsh advfirewall` rules for UDP `53535`, TCP `53536`, TCP `53537`, TCP `5173`).
4. **Build & Run Windows Companion (`windows/ApexDrive.sln`)**:
   ```powershell
   cd windows
   dotnet test
   dotnet run --project src/ApexDrive.Windows
   ```
   - **UIPI Note**: If ETS2 (`eurotrucks2.exe`) runs as Administrator, run `ApexDrive.Windows` as Administrator too; otherwise Windows UIPI blocks `SendInput`.
5. **Verify `controls.sii` Keybindings**:
   ```bash
   node tools/ets2-sim/verify-controls.mjs "%USERPROFILE%\Documents\Euro Truck Simulator 2\profiles\<profile>\controls.sii"
   ```

## 2. Offline Testing on macOS / Linux / Windows (No Game Required)
```bash
node tools/ets2-sim/server.mjs
npm --prefix web run dev -- --host 0.0.0.0
```
Open `http://<host-ip>:5173` on the phone (or desktop browser) to test 30 Hz delta telemetry, `DASH` modular editor, `BUTTONS`, and `HYBRID` overlay.

## 3. Known Limitations & `VERIFY` Items
- **NOT AVAILABLE in SCS Telemetry SDK**: `turboBoost` (turbo/manifold boost pressure) and `cabinWindows` (left/right window position) are not exposed by `scs-sdk-plugin`; widgets bound to them display `NOT AVAILABLE` rather than fabricated values.
- **Uncompiled on this macOS host**: `dotnet` SDK is not installed on this macOS machine, so [ApexDrive.sln](file:///Users/yudha/Documents/ApexDrive/windows/ApexDrive.sln) (`ApexDrive.Core`, `ApexDrive.Windows`, `ApexDrive.Core.Tests`) has not yet been compiled or executed with `dotnet test` / `dotnet build` on Windows.
- **VERIFY on Windows PC**:
  - `SCSSdkClient` NuGet v1.0.15 property reflections in [RenCloudSharedMemoryReader.cs](file:///Users/yudha/Documents/ApexDrive/windows/src/ApexDrive.Windows/Telemetry/RenCloudSharedMemoryReader.cs) against live `Local\SCSTelemetry`.
  - Exact `controls.sii` mix names for custom bindings (`motorbrakeup`, `motorbrakedown`, `win_open_l`, `susp_f_up`, etc.) in your ETS2 profile folder.
  - USB tethering subnet / `adb reverse tcp:53536 tcp:53536` + `tcp:53537` + `tcp:5173` if Wi-Fi LAN is unavailable.
- **Legacy test script note**: [controller.test.js](file:///Users/yudha/Documents/ApexDrive/web/test/controller.test.js) instantiates `ControllerStateMachine` whose `setInterval(..., 400)` keeps the Node process open after its 5 assertions pass unless the process exits.
