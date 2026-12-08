/**
 * Widget: Telemetry-Truth Tell-Tale Bar
 * State comes strictly from live SDK telemetry.
 */
const TELLTALES = [
    { key: 'blinkerLeftOn', label: '◄ L', cls: 'on-green' },
    { key: 'blinkerRightOn', label: 'R ►', cls: 'on-green' },
    { key: 'lightsHazard', label: 'HAZ', cls: 'on-amber' },
    { key: 'parkingBrake', label: 'PARK', cls: 'on-red' },
    { key: 'lightsBeamLow', label: 'LOW', cls: 'on-green' },
    { key: 'lightsBeamHigh', label: 'HIGH', cls: 'on-cyan' },
    { key: 'lightsBeacon', label: 'BCN', cls: 'on-amber' },
    { key: 'differentialLock', label: 'DIFF', cls: 'on-amber' },
    { key: 'cruiseControlOn', label: 'CRUISE', cls: 'on-green' },
    { key: 'airWarn', label: 'LOW AIR', cls: 'on-red', check: t => Boolean(t.airPressureWarning || t.airPressureEmergency) },
    { key: 'liftAxle', label: 'T-AXLE', cls: 'on-amber' },
    { key: 'trailerLiftAxle', label: 'TRL-AXL', cls: 'on-amber' }
];

export const TelltaleBarWidget = {
    type: 'telltale-bar',
    title: 'Tell-Tale Bar',
    defaultSize: { w: 420, h: 64 },
    defaultConfig: {},
    configSchema: {},
    dataBindings: TELLTALES.map(item => item.key),
    telemetryFields: [
        'blinkerLeftOn', 'blinkerRightOn', 'lightsHazard', 'parkingBrake',
        'lightsBeamLow', 'lightsBeamHigh', 'lightsBeacon', 'differentialLock',
        'cruiseControlOn', 'airPressureWarning', 'airPressureEmergency',
        'liftAxle', 'trailerLiftAxle'
    ],

    render({ container }) {
        const strip = document.createElement('div');
        strip.className = 'w-telltale-strip';
        const els = new Map();
        for (const item of TELLTALES) {
            const pill = document.createElement('span');
            pill.className = 'telltale-pill';
            pill.textContent = item.label;
            strip.appendChild(pill);
            els.set(item.key, { item, pill });
        }
        container.innerHTML = '';
        container.appendChild(strip);

        return {
            update(t) {
                for (const { item, pill } of els.values()) {
                    pill.classList.remove('on-green', 'on-amber', 'on-red', 'on-cyan');
                    if (t.sdkActive) {
                        const on = item.check ? item.check(t) : Boolean(t[item.key]);
                        if (on) pill.classList.add(item.cls);
                    }
                }
            }
        };
    }
};
