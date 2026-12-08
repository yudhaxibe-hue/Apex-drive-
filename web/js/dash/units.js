/**
 * Shared SI-to-Display Unit Conversion Module & Global Unit Store
 * Internal SI units:
 *  - speed: m/s
 *  - temperature: K
 *  - pressure: kPa
 *  - volume: L
 *  - mass: kg
 *  - distance: m
 *  - fuel consumption: L/km
 */

export const DEFAULT_UNIT_SYSTEM = Object.freeze({
    speed: 'kmh',          // 'kmh' | 'mph'
    temp: 'C',             // 'C' | 'F' | 'K'
    pressure: 'bar',       // 'bar' | 'kPa' | 'psi'
    volume: 'L',           // 'L' | 'gal'
    mass: 'kg',            // 'kg' | 'lbs'
    distance: 'km',        // 'km' | 'mi'
    consumption: 'l100km'  // 'l100km' | 'mpg_us' | 'kml'
});

const VALID_OPTIONS = {
    speed: ['kmh', 'mph'],
    temp: ['C', 'F', 'K'],
    pressure: ['bar', 'kPa', 'psi'],
    volume: ['L', 'gal'],
    mass: ['kg', 'lbs'],
    distance: ['km', 'mi'],
    consumption: ['l100km', 'mpg_us', 'kml']
};

export function convertSpeed(mps, unit = 'kmh') {
    if (!Number.isFinite(mps)) return 0;
    if (unit === 'mph') return mps * 2.2369362920544;
    return mps * 3.6;
}

export function convertTemperature(kelvin, unit = 'C') {
    if (!Number.isFinite(kelvin)) return 0;
    if (unit === 'K') return kelvin;
    const celsius = kelvin - 273.15;
    if (unit === 'F') return (celsius * 9) / 5 + 32;
    return celsius;
}

export function convertPressure(kpa, unit = 'bar') {
    if (!Number.isFinite(kpa)) return 0;
    if (unit === 'kPa') return kpa;
    if (unit === 'psi') return kpa * 0.1450377377;
    return kpa / 100;
}

export function convertVolume(liters, unit = 'L') {
    if (!Number.isFinite(liters)) return 0;
    if (unit === 'gal') return liters * 0.2641720524;
    return liters;
}

export function convertMass(kg, unit = 'kg') {
    if (!Number.isFinite(kg)) return 0;
    if (unit === 'lbs') return kg * 2.2046226218;
    return kg;
}

export function convertDistance(meters, unit = 'km') {
    if (!Number.isFinite(meters)) return 0;
    if (unit === 'mi') return meters / 1609.344;
    return meters / 1000;
}

export function convertFuelConsumption(litersPerKm, unit = 'l100km') {
    if (!Number.isFinite(litersPerKm) || litersPerKm <= 0) return 0;
    if (unit === 'kml') return 1 / litersPerKm;
    if (unit === 'mpg_us') return 235.214583 / (litersPerKm * 100);
    return litersPerKm * 100;
}

export function unitLabelFor(kind, unitSystem = DEFAULT_UNIT_SYSTEM) {
    const u = { ...DEFAULT_UNIT_SYSTEM, ...unitSystem };
    switch (kind) {
        case 'speed': return u.speed === 'mph' ? 'MPH' : 'KM/H';
        case 'temp': return u.temp === 'K' ? 'K' : (u.temp === 'F' ? '°F' : '°C');
        case 'pressure': return u.pressure;
        case 'volume': return u.volume;
        case 'mass': return u.mass;
        case 'distance': return u.distance;
        case 'consumption': return u.consumption === 'mpg_us' ? 'MPG' : (u.consumption === 'kml' ? 'km/L' : 'L/100km');
        case 'voltage': return 'V';
        case 'rpm': return 'RPM';
        case 'percent': return '%';
        default: return '';
    }
}

export function convertByKind(kind, siValue, unitSystem = DEFAULT_UNIT_SYSTEM) {
    if (siValue === null || siValue === undefined || !Number.isFinite(siValue)) return null;
    const u = { ...DEFAULT_UNIT_SYSTEM, ...unitSystem };
    switch (kind) {
        case 'speed': return convertSpeed(siValue, u.speed);
        case 'temp': return convertTemperature(siValue, u.temp);
        case 'pressure': return convertPressure(siValue, u.pressure);
        case 'volume': return convertVolume(siValue, u.volume);
        case 'mass': return convertMass(siValue, u.mass);
        case 'distance': return convertDistance(siValue, u.distance);
        case 'consumption': return convertFuelConsumption(siValue, u.consumption);
        default: return siValue;
    }
}

export function formatQuantity(kind, siValue, unitSystem = DEFAULT_UNIT_SYSTEM, decimals = null) {
    const label = unitLabelFor(kind, unitSystem);
    const val = convertByKind(kind, siValue, unitSystem);
    if (val === null) {
        return { value: null, formatted: 'N/A', unitLabel: label };
    }
    let dec = decimals;
    if (dec === null) {
        if (kind === 'pressure' && (unitSystem.pressure || 'bar') === 'bar') dec = 1;
        else if (kind === 'voltage' || kind === 'consumption') dec = 1;
        else dec = 0;
    }
    return {
        value: val,
        formatted: val.toFixed(dec),
        unitLabel: label
    };
}

export class UnitStore {
    constructor(initialUnits = DEFAULT_UNIT_SYSTEM) {
        this.units = { ...DEFAULT_UNIT_SYSTEM, ...initialUnits };
        this.listeners = new Set();
        this.restore();
    }

    restore() {
        try {
            if (typeof localStorage !== 'undefined') {
                const raw = localStorage.getItem('apex_global_units');
                if (raw) {
                    const parsed = JSON.parse(raw);
                    for (const [k, allowed] of Object.entries(VALID_OPTIONS)) {
                        if (allowed.includes(parsed[k])) this.units[k] = parsed[k];
                    }
                }
            }
        } catch {}
    }

    persist() {
        try {
            if (typeof localStorage !== 'undefined') {
                localStorage.setItem('apex_global_units', JSON.stringify(this.units));
            }
        } catch {}
    }

    setUnit(kind, unit) {
        if (!VALID_OPTIONS[kind]?.includes(unit)) return false;
        this.units = { ...this.units, [kind]: unit };
        this.persist();
        this.notify();
        return true;
    }

    cycleUnit(kind) {
        const opts = VALID_OPTIONS[kind];
        if (!opts) return null;
        const idx = opts.indexOf(this.units[kind]);
        const next = opts[(idx + 1) % opts.length];
        this.setUnit(kind, next);
        return next;
    }

    setPreset(preset) {
        if (preset === 'imperial') {
            this.units = {
                speed: 'mph',
                temp: 'F',
                pressure: 'psi',
                volume: 'gal',
                mass: 'lbs',
                distance: 'mi',
                consumption: 'mpg_us'
            };
        } else {
            this.units = { ...DEFAULT_UNIT_SYSTEM };
        }
        this.persist();
        this.notify();
    }

    subscribe(fn) {
        this.listeners.add(fn);
        fn(this.units);
        return () => this.listeners.delete(fn);
    }

    notify() {
        for (const fn of this.listeners) {
            try { fn(this.units); } catch {}
        }
    }
}
