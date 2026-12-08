/**
 * CommandQueue: mediates modular button-switch widget interactions against :53537
 * TelemetryClient + ets2-keymap actionId allowlist + telemetry confirmation state.
 */
import { ALLOWED_ETS2_ACTION_IDS } from '../keymap-catalog.js';
import { ButtonBoxBehaviorManager } from '../../ets2-cockpit.js';

export class CommandQueue {
    constructor(telemetryClient, haptics) {
        this.telemetryClient = telemetryClient;
        this.haptics = haptics;
        this.behavior = new ButtonBoxBehaviorManager(
            (buttonId, action) => this.dispatchAllowed(buttonId, action),
            haptics
        );
    }

    dispatchAllowed(actionId, action) {
        if (!ALLOWED_ETS2_ACTION_IDS.has(actionId)) {
            return { blocked: true, reason: `Unauthorized actionId '${actionId}' rejected.` };
        }
        return this.telemetryClient.sendButtonEvent(actionId, action);
    }

    triggerPress(config, telemetryState) {
        if (!ALLOWED_ETS2_ACTION_IDS.has(config.actionId)) return null;
        return this.behavior.handlePress({
            id: config.actionId,
            mode: config.mode || 'tap',
            holdMs: config.holdMs || 550
        }, telemetryState);
    }

    triggerRelease(config) {
        if (!ALLOWED_ETS2_ACTION_IDS.has(config.actionId)) return null;
        return this.behavior.handleRelease({
            id: config.actionId,
            mode: config.mode || 'tap'
        });
    }

    triggerClick(config, telemetryState) {
        if (!ALLOWED_ETS2_ACTION_IDS.has(config.actionId)) {
            return { blocked: true, reason: `Unauthorized actionId '${config.actionId}'` };
        }
        return this.behavior.handleClick({
            id: config.actionId,
            mode: config.mode || 'tap',
            telemetryKey: config.telemetryKey || null
        }, telemetryState);
    }

    isPending(actionId, telemetryState) {
        return this.behavior.isPending(actionId, telemetryState);
    }

    isConfirmArmed(actionId) {
        return this.behavior.isConfirmArmed(actionId);
    }

    releaseAll() {
        this.behavior.releaseAllActive();
        return this.telemetryClient.sendReleaseAll();
    }
}
