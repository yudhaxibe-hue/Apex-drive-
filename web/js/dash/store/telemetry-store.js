/**
 * TelemetryStore: normalizes incoming :53537 telemetry into strict SI internal units
 * (m/s, K, kPa, L, kg, m, L/km), tracks min/max bounds, and publishes metadata
 * marking every field SDK-native, derived, or NOT AVAILABLE.
 */

export const PSI_TO_KPA = 6.894757293;
export const CELSIUS_TO_KELVIN = 273.15;

export const TELEMETRY_CATALOG = Object.freeze({
    speedMps: { key: 'speedMps', label: 'Speed', origin: 'SDK-native', sdkChannel: 'TruckValues.CurrentValues.DashboardValues.Speed', siUnit: 'm/s' },
    speedLimitMps: { key: 'speedLimitMps', label: 'Speed Limit', origin: 'SDK-native', sdkChannel: 'NavigationValues.SpeedLimit', siUnit: 'm/s' },
    cruiseControlMps: { key: 'cruiseControlMps', label: 'Cruise Target', origin: 'SDK-native', sdkChannel: 'DashboardValues.CruiseControlSpeed', siUnit: 'm/s' },
    rpm: { key: 'rpm', label: 'Engine RPM', origin: 'SDK-native', sdkChannel: 'DashboardValues.RPM', siUnit: 'rpm' },
    rpmMax: { key: 'rpmMax', label: 'Max RPM', origin: 'SDK-native', sdkChannel: 'ConstantsValues.MotorValues.EngineRpmMax', siUnit: 'rpm' },
    rpmRedline: { key: 'rpmRedline', label: 'Redline Active', origin: 'derived', sdkChannel: 'rpm >= rpmMax * 0.88', siUnit: 'bool' },
    gear: { key: 'gear', label: 'Displayed Gear', origin: 'SDK-native', sdkChannel: 'DashboardValues.GearDashboards', siUnit: 'int' },
    gearLabel: { key: 'gearLabel', label: 'Gear Label', origin: 'derived', sdkChannel: 'FormatGearLabel(gear)', siUnit: 'text' },
    rangeText: { key: 'rangeText', label: 'Range / Splitter', origin: 'derived', sdkChannel: 'Derived from GearDashboards', siUnit: 'text' },
    airPressureKpa: { key: 'airPressureKpa', label: 'Air Brake Pressure', origin: 'SDK-native', sdkChannel: 'WarningValues.AirPressure (psi -> kPa)', siUnit: 'kPa' },
    oilPressureKpa: { key: 'oilPressureKpa', label: 'Oil Pressure', origin: 'SDK-native', sdkChannel: 'DashboardValues.OilPressure (psi -> kPa)', siUnit: 'kPa' },
    oilTempK: { key: 'oilTempK', label: 'Oil Temperature', origin: 'SDK-native', sdkChannel: 'DashboardValues.OilTemperature (C -> K)', siUnit: 'K' },
    waterTempK: { key: 'waterTempK', label: 'Water Temperature', origin: 'SDK-native', sdkChannel: 'DashboardValues.WaterTemperature (C -> K)', siUnit: 'K' },
    batteryVoltage: { key: 'batteryVoltage', label: 'Battery Voltage', origin: 'SDK-native', sdkChannel: 'DashboardValues.BatteryVoltage', siUnit: 'V' },
    fuelLiters: { key: 'fuelLiters', label: 'Fuel Level', origin: 'SDK-native', sdkChannel: 'DashboardValues.FuelValue.Amount', siUnit: 'L' },
    fuelCapacityLiters: { key: 'fuelCapacityLiters', label: 'Fuel Capacity', origin: 'SDK-native', sdkChannel: 'CapacityValues.Fuel', siUnit: 'L' },
    fuelPercent: { key: 'fuelPercent', label: 'Fuel %', origin: 'derived', sdkChannel: 'fuelLiters / fuelCapacity * 100', siUnit: '%' },
    fuelRangeM: { key: 'fuelRangeM', label: 'Fuel Range', origin: 'SDK-native', sdkChannel: 'DashboardValues.FuelValue.Range (km -> m)', siUnit: 'm' },
    fuelAvgConsumptionLPerKm: { key: 'fuelAvgConsumptionLPerKm', label: 'Avg Fuel Consumption', origin: 'SDK-native', sdkChannel: 'DashboardValues.FuelValue.AverageConsumption', siUnit: 'L/km' },
    adBlueLiters: { key: 'adBlueLiters', label: 'AdBlue Level', origin: 'SDK-native', sdkChannel: 'DashboardValues.AdBlue', siUnit: 'L' },
    retarderLevel: { key: 'retarderLevel', label: 'Retarder Step', origin: 'SDK-native', sdkChannel: 'MotorValues.BrakeValues.RetarderLevel', siUnit: 'step' },
    motorBrake: { key: 'motorBrake', label: 'Engine Brake', origin: 'SDK-native', sdkChannel: 'MotorValues.BrakeValues.MotorBrake', siUnit: 'bool' },
    parkingBrake: { key: 'parkingBrake', label: 'Parking Brake', origin: 'SDK-native', sdkChannel: 'MotorValues.BrakeValues.ParkingBrake', siUnit: 'bool' },
    cargoMassKg: { key: 'cargoMassKg', label: 'Cargo Mass', origin: 'SDK-native', sdkChannel: 'JobValues.CargoValues.Mass', siUnit: 'kg' },
    navDistanceM: { key: 'navDistanceM', label: 'Remaining Distance', origin: 'SDK-native', sdkChannel: 'NavigationValues.NavigationDistance', siUnit: 'm' },
    navEtaMinutes: { key: 'navEtaMinutes', label: 'Navigation ETA', origin: 'derived', sdkChannel: 'NavigationValues.NavigationTime / 60', siUnit: 'min' },
    nextRestStopMinutes: { key: 'nextRestStopMinutes', label: 'Rest-Stop Timer', origin: 'SDK-native', sdkChannel: 'CommonValues.NextRestStop', siUnit: 'min' },
    truckWearMaxPct: { key: 'truckWearMaxPct', label: 'Truck Max Wear', origin: 'derived', sdkChannel: 'max(DamageValues.*) * 100', siUnit: '%' },
    trailerWearPct: { key: 'trailerWearPct', label: 'Trailer Wear', origin: 'derived', sdkChannel: 'max(TrailerValues[0].DamageValues.*) * 100', siUnit: '%' },
    turboBoost: { key: 'turboBoost', label: 'Turbo Boost', origin: 'NOT AVAILABLE', sdkChannel: 'NOT AVAILABLE (not exposed by SCS Telemetry SDK)', siUnit: 'kPa' },
    cabinWindows: { key: 'cabinWindows', label: 'Window Position', origin: 'NOT AVAILABLE', sdkChannel: 'NOT AVAILABLE (not exposed by SCS Telemetry SDK)', siUnit: '%' }
});

export function normalizeRawTelemetryToSI(raw = {}) {
    const speedMps = Number.isFinite(raw.speedMps) ? raw.speedMps : (Number(raw.speedKmh || 0) / 3.6);
    const speedLimitMps = Number.isFinite(raw.speedLimitMps) ? raw.speedLimitMps : (Number(raw.speedLimitKmh || 0) / 3.6);
    const cruiseControlMps = Number.isFinite(raw.cruiseControlMps) ? raw.cruiseControlMps : (Number(raw.cruiseControlKmh || 0) / 3.6);
    const airKpa = Number.isFinite(raw.airPressureKpa) ? raw.airPressureKpa : (Number(raw.airPressurePsi || 0) * PSI_TO_KPA);
    const oilKpa = Number.isFinite(raw.oilPressureKpa) ? raw.oilPressureKpa : (Number(raw.oilPressurePsi || 0) * PSI_TO_KPA);
    const oilTempK = Number.isFinite(raw.oilTempK) ? raw.oilTempK : (Number(raw.oilTempC || 0) + CELSIUS_TO_KELVIN);
    const waterTempK = Number.isFinite(raw.waterTempK) ? raw.waterTempK : (Number(raw.waterTempC || 0) + CELSIUS_TO_KELVIN);

    return {
        sdkActive: Boolean(raw.sdkActive),
        paused: Boolean(raw.paused),
        gameName: raw.gameName || 'ETS2',
        gameTimeMinutes: Number(raw.gameTimeMinutes || 0),
        nextRestStopMinutes: Number(raw.nextRestStopMinutes || 0),

        speedMps,
        speedLimitMps,
        cruiseControlMps,
        cruiseControlOn: Boolean(raw.cruiseControlOn),

        rpm: Number(raw.rpm || 0),
        rpmMax: Math.max(1500, Number(raw.rpmMax || 2500)),
        rpmRedline: Boolean(raw.rpmRedline),

        gear: Number(raw.gear || 0),
        gearRaw: Number(raw.gearRaw || 0),
        gearLabel: raw.gearLabel || 'N',
        rangeText: raw.rangeText || '',

        airPressureKpa: airKpa,
        airPressureWarning: Boolean(raw.airPressureWarning),
        airPressureEmergency: Boolean(raw.airPressureEmergency),
        oilPressureKpa: oilKpa,
        oilPressureWarning: Boolean(raw.oilPressureWarning),
        oilTempK,
        waterTempK,
        waterTempWarning: Boolean(raw.waterTempWarning),
        batteryVoltage: Number(raw.batteryVoltage || 0),
        batteryWarning: Boolean(raw.batteryWarning),

        fuelLiters: Number(raw.fuelLiters || 0),
        fuelCapacityLiters: Math.max(1, Number(raw.fuelCapacity || raw.fuelCapacityLiters || 600)),
        fuelPercent: Number(raw.fuelPercent || 0),
        fuelRangeM: Number.isFinite(raw.fuelRangeM) ? raw.fuelRangeM : (Number(raw.fuelRangeKm || 0) * 1000),
        fuelAvgConsumptionLPerKm: Number.isFinite(raw.fuelAvgConsumptionLPerKm) ? raw.fuelAvgConsumptionLPerKm : 0,
        fuelWarning: Boolean(raw.fuelWarning),

        adBlueLiters: Number(raw.adBlueLiters || 0),
        adBlueCapacityLiters: Math.max(1, Number(raw.adBlueCapacity || 60)),
        adBlueWarning: Boolean(raw.adBlueWarning),

        parkingBrake: Boolean(raw.parkingBrake),
        motorBrake: Boolean(raw.motorBrake),
        retarderLevel: Number(raw.retarderLevel || 0),
        electricOn: Boolean(raw.electricOn),
        engineOn: Boolean(raw.engineOn),

        blinkerLeftActive: Boolean(raw.blinkerLeftActive),
        blinkerRightActive: Boolean(raw.blinkerRightActive),
        blinkerLeftOn: Boolean(raw.blinkerLeftOn),
        blinkerRightOn: Boolean(raw.blinkerRightOn),
        lightsHazard: Boolean(raw.lightsHazard),
        lightsParking: Boolean(raw.lightsParking),
        lightsBeamLow: Boolean(raw.lightsBeamLow),
        lightsBeamHigh: Boolean(raw.lightsBeamHigh),
        lightsBeacon: Boolean(raw.lightsBeacon),
        differentialLock: Boolean(raw.differentialLock),
        liftAxle: Boolean(raw.liftAxle),
        trailerLiftAxle: Boolean(raw.trailerLiftAxle),
        wipersOn: Boolean(raw.wipersOn),
        trailerAttached: Boolean(raw.trailerAttached),

        jobActive: Boolean(raw.jobActive),
        cargoName: String(raw.cargoName || ''),
        cargoMassKg: Number(raw.cargoMassKg || 0),
        sourceCity: String(raw.sourceCity || ''),
        sourceCompany: String(raw.sourceCompany || ''),
        destCity: String(raw.destCity || ''),
        destCompany: String(raw.destCompany || ''),
        navDistanceM: Number.isFinite(raw.navDistanceM) ? raw.navDistanceM : (Number(raw.navDistanceKm || 0) * 1000),
        navEtaMinutes: Number(raw.navEtaMinutes || 0),
        truckWearMaxPct: Number(raw.truckWearMaxPct || 0),
        trailerWearPct: Number(raw.trailerWearPct || 0),

        // Explicit NOT AVAILABLE markers
        turboBoost: null,
        cabinWindows: null
    };
}

const TRACKED_MINMAX_KEYS = ['speedMps', 'rpm', 'airPressureKpa', 'oilPressureKpa', 'oilTempK', 'waterTempK', 'batteryVoltage', 'fuelAvgConsumptionLPerKm'];

export class TelemetryStore {
    constructor() {
        this.state = normalizeRawTelemetryToSI({});
        this.minMax = new Map();
        this.listeners = new Set();
        this.lastNotifyMs = 0;
        this.minNotifyIntervalMs = 30; // cap redraw notifications around ~33 Hz max
    }

    ingest(rawTelemetry) {
        this.state = normalizeRawTelemetryToSI(rawTelemetry);
        if (this.state.sdkActive) {
            for (const key of TRACKED_MINMAX_KEYS) {
                const v = this.state[key];
                if (!Number.isFinite(v)) continue;
                const entry = this.minMax.get(key);
                if (!entry) {
                    this.minMax.set(key, { min: v, max: v });
                } else {
                    if (v < entry.min) entry.min = v;
                    if (v > entry.max) entry.max = v;
                }
            }
        }
        const now = Date.now();
        if (now - this.lastNotifyMs >= this.minNotifyIntervalMs) {
            this.lastNotifyMs = now;
            this.notify();
        }
    }

    forceNotify() {
        this.lastNotifyMs = Date.now();
        this.notify();
    }

    getMinMax(key) {
        return this.minMax.get(key) || null;
    }

    resetMinMax() {
        this.minMax.clear();
        this.notify();
    }

    subscribe(fn) {
        this.listeners.add(fn);
        fn(this.state, this);
        return () => this.listeners.delete(fn);
    }

    notify() {
        for (const fn of this.listeners) {
            try { fn(this.state, this); } catch {}
        }
    }
}
