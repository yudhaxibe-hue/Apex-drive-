/**
 * Widget: Digital Tile with unit conversion, min/max tracking, threshold colors,
 * and explicit SDK-native / derived / NOT AVAILABLE labeling.
 */
import { TELEMETRY_CATALOG } from '../store/telemetry-store.js';
import { formatQuantity } from '../units.js';

const BINDING_KINDS = {
    speedMps: 'speed',
    speedLimitMps: 'speed',
    cruiseControlMps: 'speed',
    rpm: 'rpm',
    airPressureKpa: 'pressure',
    oilPressureKpa: 'pressure',
    oilTempK: 'temp',
    waterTempK: 'temp',
    fuelLiters: 'volume',
    fuelRangeM: 'distance',
    fuelAvgConsumptionLPerKm: 'consumption',
    adBlueLiters: 'volume',
    batteryVoltage: 'voltage',
    truckWearMaxPct: 'percent',
    trailerWearPct: 'percent',
    turboBoost: 'pressure',
    cabinWindows: 'percent'
};

export const DigitalTileWidget = {
    type: 'digital-tile',
    title: 'Digital Tile',
    defaultSize: { w: 160, h: 96 },
    defaultConfig: {
        title: 'BATTERY',
        binding: 'batteryVoltage',
        warnThreshold: 23.5,
        warnDirection: 'below',
        showMinMax: true
    },
    configSchema: {
        title: 'string',
        binding: 'telemetryKey',
        warnThreshold: 'number',
        warnDirection: 'above|below',
        showMinMax: 'boolean'
    },
    dataBindings: Object.keys(BINDING_KINDS),
    telemetryFields: Object.keys(BINDING_KINDS),

    render({ container, widget }) {
        const cfg = { ...DigitalTileWidget.defaultConfig, ...(widget.config || {}) };
        const meta = TELEMETRY_CATALOG[cfg.binding];
        const originTag = meta?.origin || 'NOT AVAILABLE';

        container.innerHTML = `
            <div class="w-tile-shell">
                <div class="w-tile-top">
                    <span class="w-tile-title">${cfg.title || meta?.label || cfg.binding}</span>
                    <span class="w-origin-badge">${originTag}</span>
                </div>
                <div class="w-tile-main">
                    <span class="w-tile-val">--</span>
                    <span class="w-tile-unit"></span>
                </div>
                <div class="w-tile-minmax"></div>
            </div>
        `;

        const shell = container.querySelector('.w-tile-shell');
        const valEl = container.querySelector('.w-tile-val');
        const unitEl = container.querySelector('.w-tile-unit');
        const mmEl = container.querySelector('.w-tile-minmax');

        return {
            update(t, units, store) {
                const kind = BINDING_KINDS[cfg.binding] || 'raw';
                if (!meta || meta.origin === 'NOT AVAILABLE') {
                    valEl.textContent = 'NOT AVAILABLE';
                    valEl.classList.add('na-text');
                    unitEl.textContent = '';
                    mmEl.textContent = 'Not exposed by SCS SDK';
                    shell.classList.remove('warn-flash');
                    return;
                }
                valEl.classList.remove('na-text');

                if (!t.sdkActive) {
                    const fmtOff = formatQuantity(kind, null, units);
                    valEl.textContent = '--';
                    unitEl.textContent = fmtOff.unitLabel;
                    mmEl.textContent = 'SDK Offline';
                    shell.classList.remove('warn-flash');
                    return;
                }

                const fmt = formatQuantity(kind, t[cfg.binding], units);
                valEl.textContent = fmt.formatted;
                unitEl.textContent = fmt.unitLabel;

                if (cfg.showMinMax && store) {
                    const mm = store.getMinMax(cfg.binding);
                    if (mm) {
                        const lo = formatQuantity(kind, mm.min, units);
                        const hi = formatQuantity(kind, mm.max, units);
                        mmEl.textContent = `MIN ${lo.formatted} • MAX ${hi.formatted}`;
                    } else {
                        mmEl.textContent = '';
                    }
                }

                let warn = false;
                if (cfg.warnThreshold !== undefined && cfg.warnThreshold !== '' && fmt.value !== null) {
                    const thr = Number(cfg.warnThreshold);
                    warn = cfg.warnDirection === 'below' ? fmt.value <= thr : fmt.value >= thr;
                }
                shell.classList.toggle('warn-flash', warn);
            }
        };
    }
};
