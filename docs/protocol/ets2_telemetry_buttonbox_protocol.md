# ApexDrive × ETS2 Telemetry & Button Box Protocol (:53537)

## 1. Transport Overview (Windows Single-PC Architecture)

| Channel | Port | Protocol | Direction | Purpose | Watchdog |
|---|---|---|---|---|---|
| Driving UDP | `:53535` | 56-byte `APEX` / 12-byte `ACK1` | Phone ↔ PC | 50 Hz steering, pedals, P/R/N/D, L/R, hazard, horn, E-brake | `200 ms` (neutralizes all driving axes & held keys) |
| Driving WS | `:53536` | 56-byte `APEX` / 12-byte `ACK1` | Web Cockpit ↔ PC | Same binary `APEX` packet from mobile browser | `200 ms` |
| **Telemetry & Button Box WS** | **`:53537`** | **JSON v1 (`v: 1`)** | **PC ↔ Phone** | **30 Hz delta-compressed telemetry (+ 1 Hz full snapshot) out; CRC32-checked button events + ACKs in** | **`1500 ms` separate button-box watchdog** (releases held button-box keys) |
| Static Web Host | `:5173` / `:3000` | HTTP | PC → Phone | Serves `web/dist` mobile cockpit & dashboard | N/A |

The 56-byte `APEX` packet and its IEEE 802.3 CRC32 are **unchanged**.

---

## 2. Channel `:53537` Message Formats

### 2.1 Client → PC: Button Event (`btn`)
```json
{
  "v": 1,
  "type": "btn",
  "sessionId": "849201",
  "seq": 42,
  "buttonId": "air_horn",
  "action": "press",
  "ts": 1733660000123,
  "crc32": 2918273645
}
```
- `action`: `"press" | "release" | "tap" | "toggle"`
- **Canonical CRC32 string** (IEEE 802.3 UTF-8 bytes):
  `1|btn|<sessionId>|<seq>|<buttonId>|<action>`
- **Session Lock**: Must match the active `sessionId` owning the live `:53535` / `:53536` stream (or claim if no active session exists yet). Events from other sessions are dropped and ACKed with `status: "ignored"`.
- **Idempotency**: Duplicate `seq <= lastButtonSeq` for the same session returns `status: "duplicate"` without re-injecting keys.

### 2.2 Client → PC: Emergency Release All (`release_all`)
```json
{
  "v": 1,
  "type": "release_all",
  "sessionId": "849201",
  "seq": 43,
  "ts": 1733660000500,
  "crc32": 1029384756
}
```
- Canonical CRC32 string: `1|release_all|<sessionId>|<seq>||`

### 2.3 PC → Client: Button ACK (`btn_ack`)
```json
{
  "v": 1,
  "type": "btn_ack",
  "sessionId": "849201",
  "seq": 42,
  "buttonId": "air_horn",
  "status": "ok",
  "reason": ""
}
```
- `status`: `"ok" | "duplicate" | "ignored" | "blocked" | "invalid"`

### 2.4 PC → Client: Telemetry (`telemetry`)
Sent at **30 Hz** using `mode: "delta"` (only changed top-level/nested keys) plus a **1 Hz** `mode: "snapshot"` full frame so newly joined/reconnected clients synchronize within 1 second:
```json
{
  "v": 1,
  "type": "telemetry",
  "mode": "snapshot",
  "seq": 101,
  "ts": 1733660000100,
  "data": { ... }
}
```

---

## 3. SCS SDK Channel Mapping (RenCloud `scs-sdk-plugin` vs Funbit `ets2-telemetry-server`)

Every field exposed in `:53537` telemetry is tagged below as **SDK-native** or **Derived**, noting availability in RenCloud (`Local\SCSTelemetry` via `SCSSdkClient`) vs Funbit (`http://localhost:25555/api/ets2/telemetry`):

| JSON Field | Type | Origin | RenCloud (`SCSSdkClient`) | Funbit JSON |
|---|---|---|---|---|
| `sdkActive` | bool | **SDK-native** | `SdkActive` | `game.connected` |
| `paused` | bool | **SDK-native** | `Paused` | `game.paused` |
| `gameName` | string | **SDK-native** | `Game` (`ETS2`/`ATS`) | `game.gameName` |
| `gameTimeMinutes` | uint | **SDK-native** | `CommonValues.GameTime.Value` | `game.time` |
| `nextRestStopMinutes` | int | **SDK-native** | `CommonValues.NextRestStop.Value` | `game.nextRestStopTime` (ISO date) |
| `speedMps` | float | **SDK-native** | `TruckValues.CurrentValues.DashboardValues.Speed.Value` | `truck.speed` |
| `speedKmh` | float | **Derived** (`speedMps * 3.6`) | derived | derived |
| `speedMph` | float | **Derived** (`speedMps * 2.23694`) | derived | derived |
| `speedLimitKmh` | float | **Derived** (`NavigationValues.SpeedLimit.Value * 3.6`) | `NavigationValues.SpeedLimit.Value` | `navigation.speedLimit` |
| `rpm` | float | **SDK-native** | `TruckValues.CurrentValues.DashboardValues.RPM` | `truck.engineRpm` |
| `rpmMax` | float | **SDK-native** | `TruckValues.ConstantsValues.MotorValues.EngineRpmMax` | `truck.engineRpmMax` |
| `rpmRedline` | bool | **Derived** (`rpm >= rpmMax * 0.88`) | derived | derived |
| `gear` | int | **SDK-native** | `TruckValues.CurrentValues.DashboardValues.GearDashboards` | `truck.displayedGear` |
| `gearRaw` | int | **SDK-native** | `TruckValues.CurrentValues.MotorValues.GearValues.Selected` | `truck.gear` |
| `gearLabel` | string | **Derived** (`R1..`, `N`, `A1..` / `1..`) | derived | derived |
| `rangeText` | string | **Derived** | `GearDashboards` + H-shifter slot/selector | `truck.displayedGear` |
| `cruiseControlOn` | bool | **SDK-native** | `TruckValues.CurrentValues.DashboardValues.CruiseControl` | `truck.cruiseControlOn` |
| `cruiseControlKmh` | float | **Derived** | `CruiseControlSpeed.Value * 3.6` | `truck.cruiseControlSpeed * 3.6` |
| `fuelLiters` | float | **SDK-native** | `TruckValues.CurrentValues.DashboardValues.FuelValue.Amount` | `truck.fuel` |
| `fuelCapacity` | float | **SDK-native** | `TruckValues.ConstantsValues.CapacityValues.Fuel` | `truck.fuelCapacity` |
| `fuelPercent` | float | **Derived** | derived | derived |
| `fuelRangeKm` | float | **SDK-native** | `TruckValues.CurrentValues.DashboardValues.FuelValue.Range` | `truck.fuelRange` (fork-dependent) |
| `fuelWarning` | bool | **SDK-native** | `DashboardValues.WarningValues.FuelW` | `truck.fuelWarning` |
| `airPressurePsi` | float | **SDK-native** | `DashboardValues.WarningValues.AirPressure` | `truck.airPressure` |
| `airPressureWarning` | bool | **SDK-native** | `DashboardValues.WarningValues.AirPressureWarning` | `truck.airPressureWarning` |
| `airPressureEmergency` | bool | **SDK-native** | `DashboardValues.WarningValues.AirPressureEmergency` | `truck.airPressureEmergency` |
| `oilPressurePsi` | float | **SDK-native** | `DashboardValues.OilPressure` | `truck.oilPressure` |
| `oilPressureWarning` | bool | **SDK-native** | `DashboardValues.WarningValues.OilPressure` | `truck.oilPressureWarning` |
| `oilTempC` | float | **SDK-native** | `DashboardValues.OilTemperature` | `truck.oilTemperature` |
| `waterTempC` | float | **SDK-native** | `DashboardValues.WaterTemperature` | `truck.waterTemperature` |
| `waterTempWarning` | bool | **SDK-native** | `DashboardValues.WarningValues.WaterTemperature` | `truck.waterTemperatureWarning` |
| `batteryVoltage` | float | **SDK-native** | `DashboardValues.BatteryVoltage` | `truck.batteryVoltage` |
| `batteryWarning` | bool | **SDK-native** | `DashboardValues.WarningValues.BatteryVoltage` | `truck.batteryVoltageWarning` |
| `adBlueLiters` | float | **SDK-native** | `DashboardValues.AdBlue` | `truck.adblue` |
| `adBlueCapacity` | float | **SDK-native** | `ConstantsValues.CapacityValues.AdBlue` | `truck.adblueCapacity` |
| `adBlueWarning` | bool | **SDK-native** | `DashboardValues.WarningValues.AdBlue` | `truck.adblueWarning` |
| `parkingBrake` | bool | **SDK-native** | `MotorValues.BrakeValues.ParkingBrake` | `truck.parkBrake` |
| `motorBrake` | bool | **SDK-native** | `MotorValues.BrakeValues.MotorBrake` | `truck.motorBrake` |
| `retarderLevel` | uint | **SDK-native** | `MotorValues.BrakeValues.RetarderLevel` | `truck.retarderBrake` |
| `electricOn` | bool | **SDK-native** | `TruckValues.CurrentValues.ElectricEnabled` | `truck.electricOn` |
| `engineOn` | bool | **SDK-native** | `TruckValues.CurrentValues.EngineEnabled` | `truck.engineOn` |
| `blinkerLeftActive` | bool | **SDK-native** (switch) | `LightsValues.BlinkerLeftActive` | `truck.blinkerLeftActive` |
| `blinkerRightActive` | bool | **SDK-native** (switch) | `LightsValues.BlinkerRightActive` | `truck.blinkerRightActive` |
| `blinkerLeftOn` | bool | **SDK-native** (bulb flash) | `LightsValues.BlinkerLeftOn` | `truck.blinkerLeftOn` |
| `blinkerRightOn` | bool | **SDK-native** (bulb flash) | `LightsValues.BlinkerRightOn` | `truck.blinkerRightOn` |
| `lightsHazard` | bool | **SDK-native** | `LightsValues.HazardWarningLights` (or both blinkers) | `truck.lightsHazard` |
| `lightsParking` | bool | **SDK-native** | `LightsValues.Parking` | `truck.lightsParkingOn` |
| `lightsBeamLow` | bool | **SDK-native** | `LightsValues.BeamLow` | `truck.lightsBeamLowOn` |
| `lightsBeamHigh` | bool | **SDK-native** | `LightsValues.BeamHigh` | `truck.lightsBeamHighOn` |
| `lightsBeacon` | bool | **SDK-native** | `LightsValues.Beacon` | `truck.lightsBeaconOn` |
| `differentialLock` | bool | **SDK-native** | `TruckValues.CurrentValues.DifferentialLock` | `truck.differentialLock` (fork-dependent) |
| `liftAxle` | bool | **SDK-native** | `TruckValues.CurrentValues.LiftAxle` | `truck.liftAxle` (fork-dependent) |
| `trailerLiftAxle` | bool | **SDK-native** | `TruckValues.CurrentValues.TrailerLiftAxle` | `truck.trailerLiftAxle` (fork-dependent) |
| `wipersOn` | bool | **SDK-native** | `TruckValues.CurrentValues.DashboardValues.Wipers` | `truck.wipersOn` |
| `windowsExposed` | bool | **Derived** (`false`) | Not exposed by SCS Telemetry SDK | Not exposed |
| `trailerAttached` | bool | **SDK-native** | `TrailerValues[0].Attached` | `trailer.attached` |
| `jobActive` | bool | **Derived** (`!string.IsNullOrEmpty(Cargo)`) | `JobValues.CargoValues.Name` | `job.income > 0` |
| `cargoName` | string | **SDK-native** | `JobValues.CargoValues.Name` | `trailer.name` |
| `cargoMassKg` | float | **SDK-native** | `JobValues.CargoValues.Mass` | `trailer.mass` |
| `sourceCity` / `sourceCompany` | string | **SDK-native** | `JobValues.CitySource` / `CompanySource` | `job.sourceCity` / `sourceCompany` |
| `destCity` / `destCompany` | string | **SDK-native** | `JobValues.CityDestination` / `CompanyDestination` | `job.destinationCity` / `job.destinationCompany` |
| `navDistanceKm` | float | **Derived** | `NavigationValues.NavigationDistance / 1000` | `navigation.estimatedDistance / 1000` |
| `navEtaMinutes` | float | **Derived** | `NavigationValues.NavigationTime / 60` | `navigation.estimatedTime` |
| `truckWearMaxPct` | float | **Derived** (`max(engine,trans,cabin,chassis,wheels)*100`) | `TruckValues.CurrentValues.DamageValues` | `truck.wear*` |
| `trailerWearPct` | float | **Derived** | `TrailerValues[0].DamageValues.Cargo/Chassis * 100` | `trailer.wear * 100` |

> **Note on Truck Windows**: The official SCS Telemetry SDK (`scs-sdk-plugin` / Funbit) does **not** expose left/right window open percentage. `windowsExposed` is explicitly `false`, so window buttons operate as momentary key senders (`win_open_l`, `win_close_l`, `win_open_r`, `win_close_r`) with local press feedback rather than false telemetry LEDs.

---

## 4. Hardware Split & ETS2 Automatic P/R/N/D Mapping

| ApexDrive Gear | ETS2 Target (Real Automatic) | Action Taken on Transition |
|---|---|---|
| `P` (0) | Neutral + Parking Brake ON | Shift to Neutral + engage `parkingBrake` if telemetry reports `parkingBrake == false` |
| `R` (1) | Reverse (`gear < 0`) | Disengage parking brake if needed; step `Shift Down` until `gear < 0` |
| `N` (2) | Neutral (`gear == 0`) | Step `Shift Up` / `Shift Down` toward `0` |
| `D` (3) | Drive (`gear > 0`) | Step `Shift Up` from `N` or `R` until `gear > 0` |

**E-Brake vs Parking Brake Owner**: ApexDrive E-Brake and Button Box Parking Brake both map to `parkingBrake` (`Space`). The Button Box LED reflects **telemetry truth (`parkingBrake`)** so both controls stay synchronized without conflict.

---

## 5. Windows Firewall Setup (`netsh`)

Run in an elevated PowerShell (`Run as Administrator`) or via `windows/scripts/setup-firewall.ps1`:

```powershell
netsh advfirewall firewall add rule name="ApexDrive UDP 53535" dir=in action=allow protocol=UDP localport=53535 profile=private
netsh advfirewall firewall add rule name="ApexDrive WS 53536" dir=in action=allow protocol=TCP localport=53536 profile=private
netsh advfirewall firewall add rule name="ApexDrive Telemetry WS 53537" dir=in action=allow protocol=TCP localport=53537 profile=private
netsh advfirewall firewall add rule name="ApexDrive Web Cockpit 5173" dir=in action=allow protocol=TCP localport=5173 profile=private
```
