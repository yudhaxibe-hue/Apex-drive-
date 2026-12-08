import test from 'node:test';
import assert from 'node:assert/strict';
import {
    convertSpeed,
    convertTemperature,
    convertPressure,
    convertVolume,
    convertMass,
    convertDistance,
    convertFuelConsumption,
    formatQuantity,
    UnitStore
} from '../js/dash/units.js';

test('Speed conversion from SI m/s to km/h and mph', () => {
    assert.ok(Math.abs(convertSpeed(25, 'kmh') - 90) < 1e-6);
    assert.ok(Math.abs(convertSpeed(25, 'mph') - 55.9234) < 1e-3);
});

test('Temperature conversion from SI Kelvin to C, F, and K', () => {
    assert.ok(Math.abs(convertTemperature(373.15, 'C') - 100) < 1e-6);
    assert.ok(Math.abs(convertTemperature(373.15, 'F') - 212) < 1e-6);
    assert.ok(Math.abs(convertTemperature(273.15, 'K') - 273.15) < 1e-6);
});

test('Pressure conversion from SI kPa to bar, kPa, and psi', () => {
    assert.ok(Math.abs(convertPressure(800, 'bar') - 8.0) < 1e-6);
    assert.ok(Math.abs(convertPressure(800, 'kPa') - 800) < 1e-6);
    assert.ok(Math.abs(convertPressure(689.4757, 'psi') - 100) < 1e-2);
});

test('Volume, mass, distance, and fuel consumption conversions', () => {
    assert.ok(Math.abs(convertVolume(100, 'L') - 100) < 1e-6);
    assert.ok(Math.abs(convertVolume(100, 'gal') - 26.4172) < 1e-3);
    assert.ok(Math.abs(convertMass(1000, 'kg') - 1000) < 1e-6);
    assert.ok(Math.abs(convertMass(1000, 'lbs') - 2204.6226) < 1e-3);
    assert.ok(Math.abs(convertDistance(1609.344, 'mi') - 1) < 1e-5);
    assert.ok(Math.abs(convertFuelConsumption(0.32, 'l100km') - 32) < 1e-6);
    assert.ok(Math.abs(convertFuelConsumption(0.32, 'kml') - 3.125) < 1e-6);
    assert.ok(Math.abs(convertFuelConsumption(0.32, 'mpg_us') - 7.3504) < 1e-3);
});

test('formatQuantity returns N/A for unavailable SDK values and notifies UnitStore listeners', () => {
    const na = formatQuantity('pressure', null, { pressure: 'psi' });
    assert.equal(na.formatted, 'N/A');
    assert.equal(na.unitLabel, 'psi');

    const store = new UnitStore();
    let seen = null;
    store.subscribe((u) => { seen = u; });
    store.setPreset('imperial');
    assert.equal(seen.speed, 'mph');
    assert.equal(seen.pressure, 'psi');
    assert.equal(store.cycleUnit('temp'), 'K');
});
