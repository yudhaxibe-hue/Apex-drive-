/**
 * Widget: Modular Button-Box Switch
 * - Strictly references actionId from ets2-keymap.json (never hardcodes raw keys)
 * - Supports momentary, toggle, long_press, tap, confirm_required
 * - LED rim lights ONLY when telemetry confirms the function is active; shows pending spinner until confirmed
 */
import { ALLOWED_ETS2_ACTION_IDS } from '../keymap-catalog.js';

const ACTION_TELEMETRY_BINDINGS = {
    ignition_toggle: t => Boolean(t.electricOn),
    engine_crank: t => Boolean(t.engineOn),
    parking_brake: t => Boolean(t.parkingBrake),
    engine_brake_toggle: t => Boolean(t.motorBrake),
    retarder_up: t => (t.retarderLevel || 0) > 0,
    diff_lock: t => Boolean(t.differentialLock),
    truck_axle_lift: t => Boolean(t.liftAxle),
    trailer_axle_lift: t => Boolean(t.trailerLiftAxle),
    light_mode: t => Boolean(t.lightsParking || t.lightsBeamLow),
    high_beam: t => Boolean(t.lightsBeamHigh),
    hazard: t => Boolean(t.lightsHazard),
    beacon: t => Boolean(t.lightsBeacon),
    wipers: t => Boolean(t.wipersOn),
    blinker_left: t => Boolean(t.blinkerLeftActive),
    blinker_right: t => Boolean(t.blinkerRightActive),
    cruise_toggle: t => Boolean(t.cruiseControlOn),
    trailer_attach: t => Boolean(t.trailerAttached)
};

const ACTION_TELEMETRY_KEYS = {
    ignition_toggle: 'electricOn',
    engine_crank: 'engineOn',
    parking_brake: 'parkingBrake',
    engine_brake_toggle: 'motorBrake',
    diff_lock: 'differentialLock',
    truck_axle_lift: 'liftAxle',
    trailer_axle_lift: 'trailerLiftAxle',
    high_beam: 'lightsBeamHigh',
    hazard: 'lightsHazard',
    beacon: 'lightsBeacon',
    wipers: 'wipersOn',
    blinker_left: 'blinkerLeftActive',
    blinker_right: 'blinkerRightActive',
    cruise_toggle: 'cruiseControlOn',
    trailer_attach: 'trailerAttached'
};

export const ButtonSwitchWidget = {
    type: 'button-switch',
    title: 'Button Switch',
    defaultSize: { w: 100, h: 76 },
    defaultConfig: {
        actionId: 'parking_brake',
        label: 'PARK BRK',
        icon: '🅿️',
        mode: 'toggle',
        holdMs: 550
    },
    configSchema: {
        actionId: 'ets2KeymapActionId',
        label: 'string',
        icon: 'string',
        mode: 'tap|toggle|momentary|long_press|confirm_required',
        holdMs: 'number'
    },
    dataBindings: Object.keys(ACTION_TELEMETRY_KEYS),
    telemetryFields: Object.values(ACTION_TELEMETRY_KEYS),

    render({ container, widget, commandQueue, telemetryStore, isEditMode }) {
        const cfg = { ...ButtonSwitchWidget.defaultConfig, ...(widget.config || {}) };
        const actionAllowed = ALLOWED_ETS2_ACTION_IDS.has(cfg.actionId);
        const telemetryKey = ACTION_TELEMETRY_KEYS[cfg.actionId] || null;

        const btn = document.createElement('button');
        btn.className = 'bbox-btn dash-widget-interactive w-switch-btn';
        btn.style.width = '100%';
        btn.style.height = '100%';
        btn.innerHTML = `<span class="bbox-icon">${cfg.icon || '🔘'}</span><span class="bbox-label">${actionAllowed ? (cfg.label || cfg.actionId) : 'INVALID ACTION'}</span>`;

        if (!isEditMode && actionAllowed && commandQueue) {
            btn.addEventListener('pointerdown', (e) => {
                e.stopPropagation();
                commandQueue.triggerPress({ ...cfg, telemetryKey }, telemetryStore.state);
            });
            const rel = (e) => {
                e.stopPropagation();
                commandQueue.triggerRelease(cfg);
            };
            btn.addEventListener('pointerup', rel);
            btn.addEventListener('pointercancel', rel);
            btn.addEventListener('pointerleave', rel);
            btn.addEventListener('click', (e) => {
                e.stopPropagation();
                const res = commandQueue.triggerClick({ ...cfg, telemetryKey }, telemetryStore.state);
                if (res?.blocked) {
                    btn.classList.add('led-red');
                    setTimeout(() => btn.classList.remove('led-red'), 500);
                }
                telemetryStore.forceNotify?.();
            });
        }

        container.innerHTML = '';
        container.appendChild(btn);

        return {
            update(t) {
                btn.classList.remove('led-green', 'led-amber', 'led-red', 'pending', 'confirm-armed');
                if (!actionAllowed) return;
                const check = ACTION_TELEMETRY_BINDINGS[cfg.actionId];
                const confirmed = Boolean(t.sdkActive && check && check(t));
                if (confirmed) {
                    const isDanger = cfg.actionId === 'parking_brake' || cfg.actionId === 'hazard';
                    btn.classList.add(isDanger ? 'led-red' : 'led-green');
                }
                if (commandQueue) {
                    btn.classList.toggle('pending', commandQueue.isPending(cfg.actionId, t));
                    btn.classList.toggle('confirm-armed', commandQueue.isConfirmArmed(cfg.actionId));
                }
            }
        };
    }
};
