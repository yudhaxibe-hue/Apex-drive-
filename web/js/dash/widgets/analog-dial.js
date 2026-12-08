/**
 * Widget: Analog Dial Gauge (speed, RPM, air brake pressure, oil pressure/temp, water temp, fuel level)
 * Explicitly renders "NOT AVAILABLE" if bound to a channel missing from SCS SDK (e.g. turboBoost).
 */
import { TELEMETRY_CATALOG } from '../store/telemetry-store.js';
import { convertByKind, unitLabelFor } from '../units.js';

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
    adBlueLiters: 'volume',
    turboBoost: 'pressure'
};

export const AnalogDialWidget = {
    type: 'analog-dial',
    title: 'Analog Dial',
    defaultSize: { w: 180, h: 180 },
    defaultConfig: {
        title: 'SPEED',
        binding: 'speedMps',
        min: 0,
        max: 140,
        tickCount: 8,
        sweepAngle: 240,
        warnThreshold: 110,
        warnDirection: 'above'
    },
    configSchema: {
        title: 'string',
        binding: 'telemetryKey',
        min: 'number',
        max: 'number',
        tickCount: 'number',
        sweepAngle: 'number',
        warnThreshold: 'number',
        warnDirection: 'above|below'
    },
    dataBindings: ['speedMps', 'rpm', 'airPressureKpa', 'oilPressureKpa', 'oilTempK', 'waterTempK', 'fuelLiters', 'turboBoost'],
    telemetryFields: ['speedMps', 'rpm', 'rpmMax', 'airPressureKpa', 'oilPressureKpa', 'oilTempK', 'waterTempK', 'fuelLiters', 'turboBoost'],

    render({ container, widget }) {
        const cfg = { ...AnalogDialWidget.defaultConfig, ...(widget.config || {}) };
        const sweep = Math.min(320, Math.max(90, Number(cfg.sweepAngle || 240)));
        const startDeg = -sweep / 2;
        const ticksCount = Math.min(16, Math.max(3, Number(cfg.tickCount || 8)));

        let ticksSvg = '';
        for (let i = 0; i < ticksCount; i++) {
            const frac = i / Math.max(1, ticksCount - 1);
            const deg = startDeg + frac * sweep;
            const rad = ((deg - 90) * Math.PI) / 180;
            const x1 = 60 + Math.cos(rad) * 43;
            const y1 = 60 + Math.sin(rad) * 43;
            const x2 = 60 + Math.cos(rad) * 49;
            const y2 = 60 + Math.sin(rad) * 49;
            ticksSvg += `<line x1="${x1.toFixed(1)}" y1="${y1.toFixed(1)}" x2="${x2.toFixed(1)}" y2="${y2.toFixed(1)}" stroke="rgba(255,255,255,0.45)" stroke-width="2" />`;
        }

        container.innerHTML = `
            <div class="w-dial-shell">
                <div class="w-dial-title">${cfg.title || TELEMETRY_CATALOG[cfg.binding]?.label || cfg.binding}</div>
                <div class="w-dial-stage">
                    <svg class="w-dial-svg" viewBox="0 0 120 120">
                        <circle cx="60" cy="60" r="46" fill="none" stroke="rgba(255,255,255,0.08)" stroke-width="6" />
                        ${ticksSvg}
                    </svg>
                    <div class="w-dial-needle"></div>
                    <div class="w-dial-cap"></div>
                    <div class="w-dial-readout">
                        <span class="w-dial-val">--</span>
                        <span class="w-dial-unit"></span>
                    </div>
                </div>
            </div>
        `;

        const shell = container.querySelector('.w-dial-shell');
        const needle = container.querySelector('.w-dial-needle');
        const valEl = container.querySelector('.w-dial-val');
        const unitEl = container.querySelector('.w-dial-unit');

        return {
            update(t, units) {
                const meta = TELEMETRY_CATALOG[cfg.binding];
                const kind = BINDING_KINDS[cfg.binding] || 'raw';
                if (!meta || meta.origin === 'NOT AVAILABLE') {
                    valEl.textContent = 'NOT AVAILABLE';
                    valEl.classList.add('na-text');
                    unitEl.textContent = meta?.sdkChannel ? 'NO SDK' : '';
                    needle.style.transform = `translate(-50%, -100%) rotate(${startDeg}deg)`;
                    shell.classList.remove('warn-flash');
                    return;
                }
                valEl.classList.remove('na-text');
                unitEl.textContent = unitLabelFor(kind, units);

                if (!t.sdkActive) {
                    valEl.textContent = '--';
                    needle.style.transform = `translate(-50%, -100%) rotate(${startDeg}deg)`;
                    shell.classList.remove('warn-flash');
                    return;
                }

                const rawVal = t[cfg.binding];
                const disp = convertByKind(kind, rawVal, units);
                const min = Number(cfg.min ?? 0);
                const max = Math.max(min + 1, Number(cfg.max ?? (cfg.binding === 'rpm' ? t.rpmMax : 140)));
                const ratio = Math.min(1, Math.max(0, ((disp ?? 0) - min) / (max - min)));
                const deg = startDeg + ratio * sweep;
                needle.style.transform = `translate(-50%, -100%) rotate(${deg.toFixed(1)}deg)`;
                valEl.textContent = disp === null ? 'N/A' : (kind === 'pressure' && units.pressure === 'bar' ? disp.toFixed(1) : String(Math.round(disp)));

                let warn = false;
                if (cfg.warnThreshold !== undefined && cfg.warnThreshold !== '' && disp !== null) {
                    const thr = Number(cfg.warnThreshold);
                    warn = cfg.warnDirection === 'below' ? disp <= thr : disp >= thr;
                }
                if (cfg.binding === 'rpm' && t.rpmRedline) warn = true;
                if (cfg.binding === 'airPressureKpa' && (t.airPressureWarning || t.airPressureEmergency)) warn = true;
                if (cfg.binding === 'fuelLiters' && t.fuelWarning) warn = true;
                shell.classList.toggle('warn-flash', warn);
            }
        };
    }
};
