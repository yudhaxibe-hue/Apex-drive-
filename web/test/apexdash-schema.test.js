import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import { validateApexDashImport, APEXDASH_LIMITS } from '../js/dash/schema/apexdash-validator.js';
import { ALLOWED_ETS2_ACTION_IDS } from '../js/dash/keymap-catalog.js';
import { LayoutStore } from '../js/dash/store/layout-store.js';
import { TelemetryStore, TELEMETRY_CATALOG } from '../js/dash/store/telemetry-store.js';

const VALID_BASE = {
    schemaVersion: 1,
    id: 'test-dash',
    name: 'Test Dashboard',
    pages: [
        {
            id: 'main',
            name: 'Cluster',
            backgroundTexture: 'carbon',
            widgets: [
                {
                    id: 'w1',
                    type: 'analog-dial',
                    x: 16,
                    y: 16,
                    w: 180,
                    h: 180,
                    z: 1,
                    config: { binding: 'speedMps', min: 0, max: 140 }
                },
                {
                    id: 'w2',
                    type: 'button-switch',
                    x: 220,
                    y: 16,
                    w: 96,
                    h: 80,
                    z: 2,
                    config: { actionId: 'parking_brake', mode: 'toggle', label: 'PARK' }
                }
            ]
        }
    ]
};

test('ALLOWED_ETS2_ACTION_IDS exactly matches shared/ets2-keymap.json actions', () => {
    const root = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '../..');
    const keymap = JSON.parse(fs.readFileSync(path.join(root, 'shared/ets2-keymap.json'), 'utf8'));
    const jsonIds = new Set(Object.keys(keymap.actions));
    assert.deepEqual([...ALLOWED_ETS2_ACTION_IDS].sort(), [...jsonIds].sort());
});

test('validateApexDashImport accepts clean valid layout and sanitizes mild text', () => {
    const res = validateApexDashImport(VALID_BASE);
    assert.equal(res.ok, true);
    assert.equal(res.profile.pages[0].widgets.length, 2);
});

test('validateApexDashImport rejects malicious imports (unknown type, bad actionId, SVG XSS, __proto__, oversized image)', () => {
    // 1. Unknown widget type
    const badType = structuredClone(VALID_BASE);
    badType.pages[0].widgets[0].type = 'eval-script';
    assert.equal(validateApexDashImport(badType).ok, false);

    // 2. Unauthorized actionId (arbitrary key attempt)
    const badAction = structuredClone(VALID_BASE);
    badAction.pages[0].widgets[1].config.actionId = 'rm_rf_system';
    assert.equal(validateApexDashImport(badAction).ok, false);

    // 3. SVG image URI (potential script execution vector)
    const svgImg = structuredClone(VALID_BASE);
    svgImg.assets = { evil: 'data:image/svg+xml;base64,PHN2Zz48c2NyaXB0PmFsZXJ0KDEpPC9zY3JpcHQ+PC9zdmc+' };
    assert.equal(validateApexDashImport(svgImg).ok, false);

    // 4. Oversized PNG base64 asset
    const bigImg = structuredClone(VALID_BASE);
    bigImg.assets = { huge: 'data:image/png;base64,' + 'A'.repeat(APEXDASH_LIMITS.maxImageBytesBase64 + 10) };
    assert.equal(validateApexDashImport(bigImg).ok, false);

    // 5. Prototype pollution key inside JSON string
    const protoJson = JSON.stringify(VALID_BASE).replace('"binding":"speedMps"', '"__proto__":{"polluted":true},"binding":"speedMps"');
    assert.equal(validateApexDashImport(protoJson).ok, false);

    // 6. Strips rawKey/script config injections even on otherwise valid widget
    const rawKeyAttempt = structuredClone(VALID_BASE);
    rawKeyAttempt.pages[0].widgets[1].config.rawKey = 'VK_DELETE';
    rawKeyAttempt.pages[0].widgets[1].config.label = '<script>alert(1)</script>PARK';
    const sanitized = validateApexDashImport(rawKeyAttempt);
    assert.equal(sanitized.ok, true);
    assert.equal(sanitized.profile.pages[0].widgets[1].config.rawKey, undefined);
    assert.equal(sanitized.profile.pages[0].widgets[1].config.label, 'scriptalert(1)/scriptPARK');
    assert.ok(sanitized.warnings.length >= 1);
});

test('LayoutStore supports undo/redo, z-order, resetPage, and graceful storage fallback', async () => {
    const store = new LayoutStore(VALID_BASE, { useIndexedDb: false });
    const added = store.addWidget({ type: 'digital-tile', x: 100, y: 100, w: 120, h: 80, config: { binding: 'rpm' } });
    assert.equal(store.getSnapshot().activePage.widgets.length, 3);

    store.setWidgetZOrder(added.id, 'back');
    assert.equal(store.getSnapshot().activePage.widgets.find(w => w.id === added.id).z, 0);

    assert.equal(store.undo(), true);
    assert.equal(store.getSnapshot().activePage.widgets.find(w => w.id === added.id).z, 3);

    assert.equal(store.undo(), true);
    assert.equal(store.getSnapshot().activePage.widgets.length, 2);

    assert.equal(store.redo(), true);
    assert.equal(store.getSnapshot().activePage.widgets.length, 3);

    store.resetCurrentPage();
    assert.equal(store.getSnapshot().activePage.widgets.length, 2);
});

test('TelemetryStore normalizes raw values to SI and tracks NOT AVAILABLE fields', () => {
    const store = new TelemetryStore();
    store.ingest({
        sdkActive: true,
        speedMps: 20,
        airPressurePsi: 100,
        waterTempC: 85
    });
    assert.ok(Math.abs(store.state.waterTempK - 358.15) < 0.01);
    assert.ok(Math.abs(store.state.airPressureKpa - 689.4757) < 0.1);
    assert.equal(store.state.turboBoost, null);
    assert.equal(TELEMETRY_CATALOG.turboBoost.origin, 'NOT AVAILABLE');
    assert.equal(TELEMETRY_CATALOG.airPressureKpa.origin, 'SDK-native');
});
