export const MODERN_DIGITAL_TEMPLATE = {
    schemaVersion: 1,
    id: 'modern-digital-cockpit',
    name: 'Modern Digital Truck Cockpit',
    author: 'ApexDrive',
    gridSize: 16,
    pages: [
        {
            id: 'digital-cluster',
            name: 'Digital Cluster',
            backgroundTexture: 'carbon',
            widgets: [
                { id: 'md-rpmbar', type: 'rpm-led-bar', x: 16, y: 16, w: 720, h: 56, z: 1, config: { ledCount: 20, direction: 'center-out', amberStartPct: 68, redStartPct: 85, limiterPct: 93 } },
                { id: 'md-telltale', type: 'telltale-bar', x: 16, y: 80, w: 720, h: 52, z: 2, config: {} },
                { id: 'md-spd', type: 'digital-tile', x: 16, y: 144, w: 176, h: 112, z: 3, style: { accentColor: '#00e5ff' }, config: { title: 'SPEED', binding: 'speedMps', warnThreshold: 95, warnDirection: 'above', showMinMax: true } },
                { id: 'md-gear', type: 'gear-drivetrain', x: 208, y: 144, w: 160, h: 176, z: 4, config: { showRange: true, showRetarder: true, showEngineBrake: true } },
                { id: 'md-rpm', type: 'digital-tile', x: 384, y: 144, w: 160, h: 112, z: 5, config: { title: 'RPM', binding: 'rpm', warnThreshold: 2200, warnDirection: 'above', showMinMax: true } },
                { id: 'md-cons', type: 'digital-tile', x: 560, y: 144, w: 176, h: 112, z: 6, config: { title: 'FUEL CONS', binding: 'fuelAvgConsumptionLPerKm', showMinMax: true } },
                { id: 'md-fuel', type: 'digital-tile', x: 16, y: 272, w: 176, h: 96, z: 7, config: { title: 'FUEL', binding: 'fuelLiters', warnThreshold: 80, warnDirection: 'below', showMinMax: false } },
                { id: 'md-range', type: 'digital-tile', x: 384, y: 272, w: 160, h: 96, z: 8, config: { title: 'RANGE', binding: 'fuelRangeM', showMinMax: false } },
                { id: 'md-air', type: 'digital-tile', x: 560, y: 272, w: 176, h: 96, z: 9, config: { title: 'AIR BRAKE', binding: 'airPressureKpa', warnThreshold: 5.5, warnDirection: 'below', showMinMax: true } },
                { id: 'md-trip', type: 'trip-job-nav', x: 16, y: 384, w: 432, h: 160, z: 10, config: { amberWearPct: 50, redWearPct: 80 } },
                { id: 'md-water', type: 'digital-tile', x: 464, y: 384, w: 128, h: 96, z: 11, config: { title: 'COOLANT', binding: 'waterTempK', warnThreshold: 105, warnDirection: 'above', showMinMax: true } },
                { id: 'md-volt', type: 'digital-tile', x: 608, y: 384, w: 128, h: 96, z: 12, config: { title: 'BATTERY', binding: 'batteryVoltage', warnThreshold: 23.5, warnDirection: 'below', showMinMax: true } }
            ]
        }
    ]
};

export const CLASSIC_DUAL_DIAL_TEMPLATE = {
    schemaVersion: 1,
    id: 'classic-dual-dial',
    name: 'Classic Dual-Dial Analog Cluster',
    author: 'ApexDrive',
    gridSize: 16,
    pages: [
        {
            id: 'analog-main',
            name: 'Dual Dials',
            backgroundTexture: 'brushed-metal',
            widgets: [
                { id: 'cd-telltale', type: 'telltale-bar', x: 16, y: 16, w: 720, h: 52, z: 1, config: {} },
                { id: 'cd-speed', type: 'analog-dial', x: 16, y: 80, w: 224, h: 224, z: 2, style: { needleColor: '#ff334b' }, config: { title: 'SPEED', binding: 'speedMps', min: 0, max: 140, tickCount: 8, sweepAngle: 250, warnThreshold: 95, warnDirection: 'above' } },
                { id: 'cd-trip', type: 'trip-job-nav', x: 256, y: 80, w: 240, h: 160, z: 3, config: { amberWearPct: 50, redWearPct: 80 } },
                { id: 'cd-gear', type: 'gear-drivetrain', x: 256, y: 256, w: 240, h: 112, z: 4, config: { showRange: true, showRetarder: true, showEngineBrake: true } },
                { id: 'cd-rpm', type: 'analog-dial', x: 512, y: 80, w: 224, h: 224, z: 5, style: { needleColor: '#ff9900' }, config: { title: 'RPM', binding: 'rpm', min: 0, max: 2500, tickCount: 6, sweepAngle: 240, warnThreshold: 2200, warnDirection: 'above' } },
                { id: 'cd-air', type: 'analog-dial', x: 16, y: 320, w: 160, h: 160, z: 6, config: { title: 'AIR PSI/BAR', binding: 'airPressureKpa', min: 0, max: 12, tickCount: 7, sweepAngle: 210, warnThreshold: 5.5, warnDirection: 'below' } },
                { id: 'cd-fuel', type: 'analog-dial', x: 576, y: 320, w: 160, h: 160, z: 7, config: { title: 'FUEL', binding: 'fuelLiters', min: 0, max: 600, tickCount: 5, sweepAngle: 180, warnThreshold: 80, warnDirection: 'below' } },
                { id: 'cd-oil', type: 'digital-tile', x: 192, y: 384, w: 176, h: 96, z: 8, config: { title: 'OIL PRESS', binding: 'oilPressureKpa', showMinMax: true } },
                { id: 'cd-water', type: 'digital-tile', x: 384, y: 384, w: 176, h: 96, z: 9, config: { title: 'WATER TEMP', binding: 'waterTempK', warnThreshold: 105, warnDirection: 'above', showMinMax: true } }
            ]
        }
    ]
};

export const FULL_CAB_BUTTON_BOX_TEMPLATE = {
    schemaVersion: 1,
    id: 'full-cab-button-box',
    name: 'Full Cab Button Box (24 Switches)',
    author: 'ApexDrive',
    gridSize: 16,
    pages: [
        {
            id: 'cab-switches',
            name: '24 Cab Switches',
            backgroundTexture: 'carbon',
            widgets: [
                { id: 'bb-01', type: 'button-switch', x: 16, y: 16, w: 112, h: 80, z: 1, config: { actionId: 'ignition_toggle', label: 'IGNITION', icon: '⚡', mode: 'tap' } },
                { id: 'bb-02', type: 'button-switch', x: 144, y: 16, w: 112, h: 80, z: 2, config: { actionId: 'engine_crank', label: 'CRANK', icon: '🔑', mode: 'long_press', holdMs: 550 } },
                { id: 'bb-03', type: 'button-switch', x: 272, y: 16, w: 112, h: 80, z: 3, config: { actionId: 'parking_brake', label: 'PARK BRK', icon: '🅿️', mode: 'toggle' } },
                { id: 'bb-04', type: 'button-switch', x: 400, y: 16, w: 112, h: 80, z: 4, config: { actionId: 'engine_brake_toggle', label: 'ENG BRK', icon: '🛑', mode: 'toggle' } },
                { id: 'bb-05', type: 'button-switch', x: 528, y: 16, w: 112, h: 80, z: 5, config: { actionId: 'retarder_up', label: 'RETARD +', icon: '⏫', mode: 'tap' } },
                { id: 'bb-06', type: 'button-switch', x: 656, y: 16, w: 112, h: 80, z: 6, config: { actionId: 'retarder_down', label: 'RETARD -', icon: '⏬', mode: 'tap' } },
                { id: 'bb-07', type: 'button-switch', x: 16, y: 112, w: 112, h: 80, z: 7, config: { actionId: 'light_mode', label: 'LIGHTS', icon: '💡', mode: 'tap' } },
                { id: 'bb-08', type: 'button-switch', x: 144, y: 112, w: 112, h: 80, z: 8, config: { actionId: 'high_beam', label: 'HIGH BEAM', icon: '🔦', mode: 'toggle' } },
                { id: 'bb-09', type: 'button-switch', x: 272, y: 112, w: 112, h: 80, z: 9, config: { actionId: 'hazard', label: 'HAZARD', icon: '⚠️', mode: 'toggle' } },
                { id: 'bb-10', type: 'button-switch', x: 400, y: 112, w: 112, h: 80, z: 10, config: { actionId: 'beacon', label: 'BEACON', icon: '🚨', mode: 'toggle' } },
                { id: 'bb-11', type: 'button-switch', x: 528, y: 112, w: 112, h: 80, z: 11, config: { actionId: 'wipers', label: 'WIPERS', icon: '🌧️', mode: 'tap' } },
                { id: 'bb-12', type: 'button-switch', x: 656, y: 112, w: 112, h: 80, z: 12, config: { actionId: 'air_horn', label: 'AIR HORN', icon: '📯', mode: 'momentary' } },
                { id: 'bb-13', type: 'button-switch', x: 16, y: 208, w: 112, h: 80, z: 13, config: { actionId: 'diff_lock', label: 'DIFF LOCK', icon: '⚙️', mode: 'toggle' } },
                { id: 'bb-14', type: 'button-switch', x: 144, y: 208, w: 112, h: 80, z: 14, config: { actionId: 'truck_axle_lift', label: 'TRK AXLE', icon: '🚛', mode: 'toggle' } },
                { id: 'bb-15', type: 'button-switch', x: 272, y: 208, w: 112, h: 80, z: 15, config: { actionId: 'trailer_axle_lift', label: 'TRL AXLE', icon: '🚚', mode: 'toggle' } },
                { id: 'bb-16', type: 'button-switch', x: 400, y: 208, w: 112, h: 80, z: 16, config: { actionId: 'cruise_toggle', label: 'CRUISE', icon: '🧭', mode: 'toggle' } },
                { id: 'bb-17', type: 'button-switch', x: 528, y: 208, w: 112, h: 80, z: 17, config: { actionId: 'trailer_attach', label: 'DETACH', icon: '🔗', mode: 'confirm_required' } },
                { id: 'bb-18', type: 'button-switch', x: 656, y: 208, w: 112, h: 80, z: 18, config: { actionId: 'interact', label: 'ENTER', icon: '⏎', mode: 'tap' } },
                { id: 'bb-19', type: 'button-switch', x: 16, y: 304, w: 112, h: 80, z: 19, config: { actionId: 'susp_front_up', label: 'F SUSP ▲', icon: '⬆️', mode: 'momentary' } },
                { id: 'bb-20', type: 'button-switch', x: 144, y: 304, w: 112, h: 80, z: 20, config: { actionId: 'susp_front_down', label: 'F SUSP ▼', icon: '⬇️', mode: 'momentary' } },
                { id: 'bb-21', type: 'button-switch', x: 272, y: 304, w: 112, h: 80, z: 21, config: { actionId: 'window_left_up', label: 'L WIN ▲', icon: '🪟', mode: 'momentary' } },
                { id: 'bb-22', type: 'button-switch', x: 400, y: 304, w: 112, h: 80, z: 22, config: { actionId: 'window_left_down', label: 'L WIN ▼', icon: '🪟', mode: 'momentary' } },
                { id: 'bb-23', type: 'button-switch', x: 528, y: 304, w: 112, h: 80, z: 23, config: { actionId: 'advisor_mode', label: 'ADVISOR', icon: '🗺️', mode: 'tap' } },
                { id: 'bb-24', type: 'button-switch', x: 656, y: 304, w: 112, h: 80, z: 24, config: { actionId: 'world_map', label: 'MAP', icon: '🌍', mode: 'tap' } }
            ]
        }
    ]
};

export const HYBRID_DRIVING_OVERLAY_TEMPLATE = {
    schemaVersion: 1,
    id: 'hybrid-driving-overlay',
    name: 'Hybrid Driving Overlay (Center Safe Zone)',
    author: 'ApexDrive',
    gridSize: 16,
    pages: [
        {
            id: 'hybrid-center',
            name: 'Hybrid Center',
            backgroundTexture: 'none',
            widgets: [
                { id: 'hy-rpmbar', type: 'rpm-led-bar', x: 8, y: 8, w: 256, h: 48, z: 1, config: { ledCount: 12, direction: 'ltr', amberStartPct: 70, redStartPct: 86 } },
                { id: 'hy-spd', type: 'digital-tile', x: 8, y: 64, w: 128, h: 80, z: 2, config: { title: 'SPEED', binding: 'speedMps', showMinMax: false } },
                { id: 'hy-gear', type: 'gear-drivetrain', x: 144, y: 64, w: 120, h: 80, z: 3, config: { showRange: false, showRetarder: true, showEngineBrake: false } },
                { id: 'hy-telltale', type: 'telltale-bar', x: 8, y: 152, w: 256, h: 48, z: 4, config: {} },
                { id: 'hy-ebrk', type: 'button-switch', x: 8, y: 208, w: 124, h: 64, z: 5, config: { actionId: 'engine_brake_toggle', label: 'ENG BRK', icon: '🛑', mode: 'toggle' } },
                { id: 'hy-cruise', type: 'button-switch', x: 140, y: 208, w: 124, h: 64, z: 6, config: { actionId: 'cruise_toggle', label: 'CRUISE', icon: '🧭', mode: 'toggle' } },
                { id: 'hy-beacon', type: 'button-switch', x: 8, y: 280, w: 124, h: 64, z: 7, config: { actionId: 'beacon', label: 'BEACON', icon: '🚨', mode: 'toggle' } },
                { id: 'hy-wipers', type: 'button-switch', x: 140, y: 280, w: 124, h: 64, z: 8, config: { actionId: 'wipers', label: 'WIPERS', icon: '🌧️', mode: 'tap' } }
            ]
        }
    ]
};

export const STARTER_TEMPLATES = Object.freeze([
    MODERN_DIGITAL_TEMPLATE,
    CLASSIC_DUAL_DIAL_TEMPLATE,
    FULL_CAB_BUTTON_BOX_TEMPLATE,
    HYBRID_DRIVING_OVERLAY_TEMPLATE
]);

export function getStarterTemplateById(id) {
    return STARTER_TEMPLATES.find(t => t.id === id) || STARTER_TEMPLATES[0];
}
