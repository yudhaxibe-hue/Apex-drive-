import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import { TelemetryClient, computeStringCRC32 } from '../js/telemetry-client.js';
import { ButtonBoxBehaviorManager, evaluateWearSeverity } from '../js/ets2-cockpit.js';
import { verifyControlsSii } from '../../tools/ets2-sim/verify-controls.mjs';

test('TelemetryClient merges 30 Hz deltas onto 1 Hz snapshot and validates CRC32 button frames', () => {
    const client = new TelemetryClient({ autoConnect: false, sessionId: '777' });

    client.handleMessage(JSON.stringify({
        v: 1,
        type: 'telemetry',
        mode: 'snapshot',
        seq: 1,
        ts: 1000,
        data: { sdkActive: true, speedKmh: 72, gearLabel: 'A10', parkingBrake: false }
    }));
    assert.equal(client.telemetry.sdkActive, true);
    assert.equal(client.telemetry.speedKmh, 72);
    assert.equal(client.telemetry.gearLabel, 'A10');

    client.handleMessage(JSON.stringify({
        v: 1,
        type: 'telemetry',
        mode: 'delta',
        seq: 2,
        ts: 1033,
        data: { speedKmh: 75 }
    }));
    assert.equal(client.telemetry.speedKmh, 75);
    assert.equal(client.telemetry.gearLabel, 'A10'); // preserved from snapshot

    const frame = client.buildButtonFrame('air_horn', 'press');
    assert.equal(frame.v, 1);
    assert.equal(frame.sessionId, '777');
    assert.equal(frame.seq, 1);
    assert.equal(frame.crc32, computeStringCRC32('1|btn|777|1|air_horn|press'));
});

test('ButtonBoxBehaviorManager blocks trailer detach while moving and requires 2-step confirm when parked', () => {
    const sent = [];
    const mgr = new ButtonBoxBehaviorManager((id, act) => {
        sent.push({ id, act });
        return { sent: true };
    }, null);

    const detachBtn = { id: 'trailer_attach', mode: 'confirm_required', telemetryKey: 'trailerAttached' };

    const movingRes = mgr.handleClick(detachBtn, { sdkActive: true, speedKmh: 18 }, 1000);
    assert.equal(movingRes.blocked, true);
    assert.equal(sent.length, 0);

    const firstTap = mgr.handleClick(detachBtn, { sdkActive: true, speedKmh: 0 }, 2000);
    assert.equal(firstTap.armedConfirm, true);
    assert.equal(sent.length, 0);

    mgr.handleClick(detachBtn, { sdkActive: true, speedKmh: 0 }, 2500);
    assert.deepEqual(sent, [{ id: 'trailer_attach', act: 'tap' }]);
});

test('ButtonBoxBehaviorManager suppresses toggle double-taps until telemetry confirms', () => {
    const sent = [];
    const mgr = new ButtonBoxBehaviorManager((id, act) => {
        sent.push({ id, act });
        return { sent: true };
    }, null);

    const diffBtn = { id: 'diff_lock', mode: 'toggle', telemetryKey: 'differentialLock' };
    mgr.handleClick(diffBtn, { sdkActive: true, differentialLock: false }, 1000);
    assert.equal(sent.length, 1);

    // Rapid second tap before telemetry updates must be ignored
    const second = mgr.handleClick(diffBtn, { sdkActive: true, differentialLock: false }, 1100);
    assert.equal(second.ignoredPending, true);
    assert.equal(sent.length, 1);

    // Once telemetry reflects differentialLock=true, next tap is allowed
    mgr.handleClick(diffBtn, { sdkActive: true, differentialLock: true }, 1200);
    assert.equal(sent.length, 2);
});

test('evaluateWearSeverity classifies ok, amber, and red thresholds', () => {
    assert.equal(evaluateWearSeverity(20, 50, 80), 'ok');
    assert.equal(evaluateWearSeverity(50, 50, 80), 'amber');
    assert.equal(evaluateWearSeverity(80, 50, 80), 'red');
});

test('controls.sii verifier compares bindings against shared/ets2-keymap.json', () => {
    const root = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '../..');
    const keymap = JSON.parse(fs.readFileSync(path.join(root, 'shared/ets2-keymap.json'), 'utf8'));
    const sampleSii = `
        config_lines[10]: "mix engine \`keyboard.e?0\`"
        config_lines[11]: "mix parkingbrake \`keyboard.p?0\`"
        config_lines[12]: "mix horn \`\`"
    `;
    const report = verifyControlsSii(sampleSii, keymap);
    assert.equal(report.matched, 2); // ignition_toggle + engine_crank both share mix engine
    assert.equal(report.mismatched, 1);
    assert.equal(report.unbound, 1);
});
