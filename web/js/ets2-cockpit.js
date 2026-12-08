/**
 * ETS2 Button Box behavior engine & wear/alert evaluator.
 * Supports: tap, toggle (telemetry-truth + pending debounce), momentary, long_press, confirm_required.
 */

export const ETS2_BUTTON_GROUPS = [
    {
        id: 'engine',
        title: 'Engine & Drivetrain',
        buttons: [
            { id: 'ignition_toggle', label: 'ELECTRICS', icon: '⚡', mode: 'tap', telemetryKey: 'electricOn' },
            { id: 'engine_crank', label: 'CRANK', icon: '🔑', mode: 'long_press', holdMs: 550, telemetryKey: 'engineOn' },
            { id: 'parking_brake', label: 'PARK BRK', icon: '🅿️', mode: 'toggle', telemetryKey: 'parkingBrake', warnColor: 'red' },
            { id: 'engine_brake_toggle', label: 'ENG BRK', icon: '🛑', mode: 'toggle', telemetryKey: 'motorBrake', warnColor: 'amber' },
            { id: 'engine_brake_up', label: 'ENG BRK +', icon: '▲', mode: 'tap' },
            { id: 'engine_brake_down', label: 'ENG BRK -', icon: '▼', mode: 'tap' },
            { id: 'retarder_up', label: 'RETARD +', icon: '⏫', mode: 'tap', telemetryCheck: t => (t.retarderLevel || 0) > 0 },
            { id: 'retarder_down', label: 'RETARD -', icon: '⏬', mode: 'tap' },
            { id: 'diff_lock', label: 'DIFF LOCK', icon: '⚙️', mode: 'toggle', telemetryKey: 'differentialLock', warnColor: 'amber' },
            { id: 'truck_axle_lift', label: 'TRUCK AXLE', icon: '🚛', mode: 'toggle', telemetryKey: 'liftAxle', warnColor: 'amber' },
            { id: 'trailer_axle_lift', label: 'TRLR AXLE', icon: '🚚', mode: 'toggle', telemetryKey: 'trailerLiftAxle', warnColor: 'amber' }
        ]
    },
    {
        id: 'lights',
        title: 'Lights, Signals & Wipers',
        buttons: [
            { id: 'light_mode', label: 'LIGHTS', icon: '💡', mode: 'tap', telemetryCheck: t => t.lightsParking || t.lightsBeamLow },
            { id: 'high_beam', label: 'HIGH BEAM', icon: '🔦', mode: 'toggle', telemetryKey: 'lightsBeamHigh' },
            { id: 'hazard', label: 'HAZARD', icon: '⚠️', mode: 'toggle', telemetryKey: 'lightsHazard', warnColor: 'amber' },
            { id: 'beacon', label: 'BEACON', icon: '🚨', mode: 'toggle', telemetryKey: 'lightsBeacon', warnColor: 'amber' },
            { id: 'light_horn', label: 'FLASH', icon: '✨', mode: 'momentary' },
            { id: 'air_horn', label: 'AIR HORN', icon: '📯', mode: 'momentary' },
            { id: 'wipers', label: 'WIPERS', icon: '🌧️', mode: 'tap', telemetryKey: 'wipersOn' }
        ]
    },
    {
        id: 'cruise',
        title: 'Cruise Control',
        buttons: [
            { id: 'cruise_toggle', label: 'CRUISE', icon: '🧭', mode: 'toggle', telemetryKey: 'cruiseControlOn' },
            { id: 'cruise_speed_up', label: 'CC +', icon: '➕', mode: 'tap' },
            { id: 'cruise_speed_down', label: 'CC -', icon: '➖', mode: 'tap' },
            { id: 'cruise_resume', label: 'RESUME', icon: '↩️', mode: 'tap' },
            { id: 'cruise_adaptive_dist', label: 'ACC DIST', icon: '📏', mode: 'tap' }
        ]
    },
    {
        id: 'cabin',
        title: 'Cabin, Trailer & Suspension',
        buttons: [
            { id: 'trailer_attach', label: 'DETACH', icon: '🔗', mode: 'confirm_required', telemetryKey: 'trailerAttached', warnColor: 'red' },
            { id: 'window_left_up', label: 'L WIN ▲', icon: '🪟', mode: 'momentary' },
            { id: 'window_left_down', label: 'L WIN ▼', icon: '🪟', mode: 'momentary' },
            { id: 'window_right_up', label: 'R WIN ▲', icon: '🪟', mode: 'momentary' },
            { id: 'window_right_down', label: 'R WIN ▼', icon: '🪟', mode: 'momentary' },
            { id: 'susp_front_up', label: 'F SUSP ▲', icon: '⬆️', mode: 'momentary' },
            { id: 'susp_front_down', label: 'F SUSP ▼', icon: '⬇️', mode: 'momentary' },
            { id: 'susp_rear_up', label: 'R SUSP ▲', icon: '⬆️', mode: 'momentary' },
            { id: 'susp_rear_down', label: 'R SUSP ▼', icon: '⬇️', mode: 'momentary' },
            { id: 'susp_reset', label: 'SUSP RST', icon: '⚖️', mode: 'tap' },
            { id: 'dashboard_mode', label: 'DASH MODE', icon: '📊', mode: 'tap' },
            { id: 'dashboard_map_zoom', label: 'MAP ZOOM', icon: '🔍', mode: 'tap' },
            { id: 'interact', label: 'ENTER / OK', icon: '⏎', mode: 'tap' }
        ]
    },
    {
        id: 'hud',
        title: 'Route Advisor, Map & Cameras',
        buttons: [
            { id: 'mirrors_toggle', label: 'MIRRORS', icon: '🪞', mode: 'tap' },
            { id: 'advisor_mode', label: 'ADVISOR', icon: '🗺️', mode: 'tap' },
            { id: 'light_mirror_adjust', label: 'F4 ADJ', icon: '🔧', mode: 'tap' },
            { id: 'advisor_nav', label: 'F5 NAV', icon: '🧭', mode: 'tap' },
            { id: 'advisor_job', label: 'F6 JOB', icon: '📦', mode: 'tap' },
            { id: 'advisor_diag', label: 'F7 DIAG', icon: '🩺', mode: 'tap' },
            { id: 'advisor_info', label: 'F8 INFO', icon: 'ℹ️', mode: 'tap' },
            { id: 'world_map', label: 'WORLD MAP', icon: '🌍', mode: 'tap' },
            { id: 'garage_manager', label: 'GARAGE', icon: '🏠', mode: 'tap' },
            { id: 'radio', label: 'RADIO', icon: '📻', mode: 'tap' },
            { id: 'cam_interior', label: '1 CAB', icon: '🎥', mode: 'tap' },
            { id: 'cam_chase', label: '2 CHASE', icon: '🎥', mode: 'tap' },
            { id: 'cam_top', label: '3 TOP', icon: '🎥', mode: 'tap' },
            { id: 'cam_wheel', label: '7 WHEEL', icon: '🎥', mode: 'tap' },
            { id: 'cam_exterior_cycle', label: 'CAM NEXT', icon: '📷', mode: 'tap' },
            { id: 'look_left', label: 'LOOK L', icon: '👀', mode: 'momentary' },
            { id: 'look_right', label: 'LOOK R', icon: '👀', mode: 'momentary' }
        ]
    }
];

export class ButtonBoxBehaviorManager {
    constructor(sendFn, haptics) {
        this.sendFn = sendFn;
        this.haptics = haptics;
        this.pendingButtons = new Map(); // buttonId -> { untilMs, expectedState }
        this.confirmArmedUntil = new Map(); // buttonId -> timestamp
        this.longPressTimers = new Map(); // buttonId -> timerId
        this.activeMomentary = new Set();
    }

    isPending(buttonId, telemetry, nowMs = Date.now()) {
        const pending = this.pendingButtons.get(buttonId);
        if (!pending) return false;
        if (nowMs > pending.untilMs) {
            this.pendingButtons.delete(buttonId);
            return false;
        }
        if (pending.telemetryKey && telemetry && telemetry[pending.telemetryKey] === pending.expectedState) {
            this.pendingButtons.delete(buttonId);
            return false;
        }
        return true;
    }

    isConfirmArmed(buttonId, nowMs = Date.now()) {
        const until = this.confirmArmedUntil.get(buttonId);
        if (!until) return false;
        if (nowMs > until) {
            this.confirmArmedUntil.delete(buttonId);
            return false;
        }
        return true;
    }

    handlePress(btn, telemetry, nowMs = Date.now()) {
        if (btn.mode === 'momentary') {
            this.activeMomentary.add(btn.id);
            this.haptics?.switchToggleClick?.(true);
            return this.sendFn(btn.id, 'press');
        }

        if (btn.mode === 'long_press') {
            const holdMs = btn.holdMs || 550;
            const timer = setTimeout(() => {
                this.longPressTimers.delete(btn.id);
                this.haptics?.engineStart?.();
                this.sendFn(btn.id, 'tap');
            }, holdMs);
            this.longPressTimers.set(btn.id, timer);
            return { armedLongPress: true };
        }

        return null;
    }

    handleRelease(btn) {
        if (btn.mode === 'momentary') {
            if (this.activeMomentary.has(btn.id)) {
                this.activeMomentary.delete(btn.id);
                return this.sendFn(btn.id, 'release');
            }
            return null;
        }

        if (btn.mode === 'long_press') {
            const timer = this.longPressTimers.get(btn.id);
            if (timer) {
                clearTimeout(timer);
                this.longPressTimers.delete(btn.id);
                // Short tap falls back to electrics ignition toggle
                this.haptics?.switchToggleClick?.(true);
                return this.sendFn('ignition_toggle', 'tap');
            }
        }
        return null;
    }

    handleClick(btn, telemetry, nowMs = Date.now()) {
        if (btn.mode === 'momentary' || btn.mode === 'long_press') return null;

        if (btn.mode === 'confirm_required') {
            // Trailer detach safety: blocked while truck is moving (> 1 km/h)
            if (btn.id === 'trailer_attach' && telemetry?.sdkActive && Math.abs(telemetry.speedKmh || 0) > 1.0) {
                this.haptics?.absPulse?.();
                return { blocked: true, reason: 'Stop truck (<= 1 km/h) before detaching trailer' };
            }
            if (!this.isConfirmArmed(btn.id, nowMs)) {
                this.confirmArmedUntil.set(btn.id, nowMs + 3000);
                this.haptics?.relayTick?.(true);
                return { armedConfirm: true };
            }
            this.confirmArmedUntil.delete(btn.id);
            this.haptics?.mechanicalLatchClick?.();
            return this.sendFn(btn.id, 'tap');
        }

        if (btn.mode === 'toggle') {
            if (this.isPending(btn.id, telemetry, nowMs)) {
                return { ignoredPending: true };
            }
            const curVal = btn.telemetryKey && telemetry ? Boolean(telemetry[btn.telemetryKey]) : false;
            if (btn.telemetryKey && telemetry?.sdkActive) {
                this.pendingButtons.set(btn.id, {
                    untilMs: nowMs + 1200,
                    expectedState: !curVal,
                    telemetryKey: btn.telemetryKey
                });
            }
            this.haptics?.switchToggleClick?.(!curVal);
            return this.sendFn(btn.id, 'toggle');
        }

        this.haptics?.switchToggleClick?.(true);
        return this.sendFn(btn.id, 'tap');
    }

    releaseAllActive() {
        for (const id of this.activeMomentary) {
            this.sendFn(id, 'release');
        }
        this.activeMomentary.clear();
        for (const timer of this.longPressTimers.values()) {
            clearTimeout(timer);
        }
        this.longPressTimers.clear();
    }
}

export function evaluateWearSeverity(pct, amberThreshold = 50, redThreshold = 80) {
    if (pct >= redThreshold) return 'red';
    if (pct >= amberThreshold) return 'amber';
    return 'ok';
}

export function formatMinutesAsClock(totalMinutes) {
    const mins = Math.max(0, Math.floor(totalMinutes || 0));
    const h = Math.floor((mins % 1440) / 60);
    const m = mins % 60;
    return `${String(h).padStart(2, '0')}:${String(m).padStart(2, '0')}`;
}

export function formatDurationMinutes(totalMinutes) {
    const mins = Math.max(0, Math.round(totalMinutes || 0));
    const h = Math.floor(mins / 60);
    const m = mins % 60;
    return h > 0 ? `${h}h ${m}m` : `${m}m`;
}
