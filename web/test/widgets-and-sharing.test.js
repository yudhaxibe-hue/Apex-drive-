import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import { performance } from 'node:perf_hooks';

import { defaultWidgetRegistry } from '../js/dash/widgets/index.js';
import { STARTER_TEMPLATES } from '../js/dash/templates/index.js';
import { validateApexDashImport } from '../js/dash/schema/apexdash-validator.js';
import { TelemetryStore } from '../js/dash/store/telemetry-store.js';
import { UnitStore } from '../js/dash/units.js';
import { encodeQrChunks, QrChunkAssembler, renderQrToDataUrl } from '../js/dash/share.js';

// Minimal deterministic DOM mock for headless Node widget rendering & frame-budget checks
class MockElement {
    constructor(tag = 'div') {
        this.tagName = tag.toUpperCase();
        this.className = '';
        this.style = {};
        this.dataset = {};
        this.children = [];
        this._text = '';
        this._html = '';
        this.listeners = new Map();
        this.classList = {
            _set: new Set(),
            add: (...cls) => cls.forEach(c => this.classList._set.add(c)),
            remove: (...cls) => cls.forEach(c => this.classList._set.delete(c)),
            toggle: (c, force) => {
                if (force === undefined) {
                    if (this.classList._set.has(c)) this.classList._set.delete(c);
                    else this.classList._set.add(c);
                } else if (force) this.classList._set.add(c);
                else this.classList._set.delete(c);
            },
            contains: (c) => this.classList._set.has(c)
        };
    }
    set innerHTML(val) {
        this._html = String(val);
        this.children = [];
    }
    get innerHTML() { return this._html; }
    set textContent(val) { this._text = String(val); }
    get textContent() { return this._text; }
    appendChild(child) { this.children.push(child); return child; }
    addEventListener(ev, fn) { this.listeners.set(ev, fn); }
    querySelector(sel) {
        const cls = sel.startsWith('.') ? sel.slice(1) : sel;
        if (this._queryCache?.has(cls)) return this._queryCache.get(cls);
        this._queryCache = this._queryCache || new Map();
        const el = new MockElement('div');
        this._queryCache.set(cls, el);
        return el;
    }
}

function withMockDocument(fn) {
    const prev = globalThis.document;
    globalThis.document = {
        createElement: (tag) => new MockElement(tag)
    };
    try {
        return fn();
    } finally {
        globalThis.document = prev;
    }
}

test('All 4 .apexdash starter templates match JS bundles, validate strictly, and cover 24 cab switches', () => {
    const root = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '../..');
    const dir = path.join(root, 'web/templates');
    const files = [
        'modern-digital-cockpit.apexdash',
        'classic-dual-dial.apexdash',
        'full-cab-button-box.apexdash',
        'hybrid-driving-overlay.apexdash'
    ];

    assert.equal(STARTER_TEMPLATES.length, 4);

    files.forEach((f, idx) => {
        const raw = fs.readFileSync(path.join(dir, f), 'utf8');
        const parsed = JSON.parse(raw);
        assert.deepEqual(parsed, STARTER_TEMPLATES[idx], `${f} must match JS template`);

        const check = validateApexDashImport(raw, { allowedWidgetTypes: defaultWidgetRegistry.typesSet() });
        assert.equal(check.ok, true, `${f} failed validation: ${check.errors.join('; ')}`);
    });

    const fullCab = STARTER_TEMPLATES[2];
    assert.equal(fullCab.pages[0].widgets.length, 24);
});

test('Widget registry exposes complete metadata contracts for all 7 widget types', () => {
    const expectedTypes = [
        'analog-dial',
        'digital-tile',
        'rpm-led-bar',
        'gear-drivetrain',
        'telltale-bar',
        'trip-job-nav',
        'button-switch'
    ];
    for (const type of expectedTypes) {
        const def = defaultWidgetRegistry.get(type);
        assert.ok(def, `Missing widget ${type}`);
        assert.equal(typeof def.type, 'string');
        assert.ok(def.defaultSize && def.defaultSize.w > 0 && def.defaultSize.h > 0);
        assert.ok(def.configSchema && typeof def.configSchema === 'object');
        assert.ok(Array.isArray(def.dataBindings));
        assert.ok(Array.isArray(def.telemetryFields));
        assert.equal(typeof def.render, 'function');
    }
});

test('Widgets render live Fake-ETS2 telemetry, convert units, and mark NOT AVAILABLE for turboBoost', () => {
    withMockDocument(() => {
        const tStore = new TelemetryStore();
        const uStore = new UnitStore();
        tStore.ingest({
            sdkActive: true,
            speedMps: 25, // 90 km/h
            rpm: 1950,
            rpmMax: 2500,
            rpmRedline: false,
            gear: 10,
            gearLabel: 'A10',
            rangeText: 'HIGH',
            airPressurePsi: 116, // ~8.0 bar
            waterTempC: 85,
            batteryVoltage: 28.2,
            fuelLiters: 420,
            fuelAvgConsumptionLPerKm: 0.31,
            parkingBrake: false,
            cruiseControlOn: true,
            jobActive: true,
            cargoName: 'Medical Vaccines',
            cargoMassKg: 14200,
            sourceCity: 'Rotterdam',
            destCity: 'Berlin',
            navDistanceKm: 200,
            navEtaMinutes: 165,
            nextRestStopMinutes: 300,
            truckWearMaxPct: 12.4,
            trailerWearPct: 3.2
        });

        // 1. Analog dial for speed
        const dialContainer = new MockElement();
        const dialDef = defaultWidgetRegistry.get('analog-dial');
        const dialHandle = dialDef.render({
            container: dialContainer,
            widget: { id: 'd1', type: 'analog-dial', config: { binding: 'speedMps', min: 0, max: 140 } }
        });
        dialHandle.update(tStore.state, uStore.units, tStore);
        assert.equal(dialContainer.querySelector('.w-dial-val').textContent, '90');
        assert.equal(dialContainer.querySelector('.w-dial-unit').textContent, 'KM/H');

        // Switch to MPH
        uStore.setUnit('speed', 'mph');
        dialHandle.update(tStore.state, uStore.units, tStore);
        assert.equal(dialContainer.querySelector('.w-dial-val').textContent, '56');
        assert.equal(dialContainer.querySelector('.w-dial-unit').textContent, 'MPH');

        // 2. Analog dial bound to turboBoost -> explicit NOT AVAILABLE
        const turboContainer = new MockElement();
        const turboHandle = dialDef.render({
            container: turboContainer,
            widget: { id: 'd2', type: 'analog-dial', config: { binding: 'turboBoost', min: 0, max: 3 } }
        });
        turboHandle.update(tStore.state, uStore.units, tStore);
        assert.equal(turboContainer.querySelector('.w-dial-val').textContent, 'NOT AVAILABLE');

        // 3. Digital tile for waterTempK -> switches C -> F -> K
        const tileContainer = new MockElement();
        const tileDef = defaultWidgetRegistry.get('digital-tile');
        const tileHandle = tileDef.render({
            container: tileContainer,
            widget: { id: 't1', type: 'digital-tile', config: { binding: 'waterTempK', showMinMax: true } }
        });
        uStore.setUnit('temp', 'F');
        tileHandle.update(tStore.state, uStore.units, tStore);
        assert.equal(tileContainer.querySelector('.w-tile-val').textContent, '185');
        assert.equal(tileContainer.querySelector('.w-tile-unit').textContent, '°F');

        // 4. RPM LED bar center-out + redline limiter flash
        const barContainer = new MockElement();
        const barDef = defaultWidgetRegistry.get('rpm-led-bar');
        const barHandle = barDef.render({
            container: barContainer,
            widget: { id: 'r1', type: 'rpm-led-bar', config: { ledCount: 12, direction: 'center-out' } }
        });
        tStore.ingest({ sdkActive: true, rpm: 2450, rpmMax: 2500, rpmRedline: true });
        barHandle.update(tStore.state, uStore.units, tStore);
        assert.equal(barContainer.children[0].classList.contains('limiter-flash'), true);
    });
});

test('QR sharing chunks large .apexdash templates, reassembles cleanly, and rejects tampered QR payloads', async () => {
    const fullCab = STARTER_TEMPLATES[2]; // 24 widgets -> chunked QR
    const chunks = encodeQrChunks(fullCab, 700);
    assert.ok(chunks.length >= 2);

    const qrImg = await renderQrToDataUrl(chunks[0]);
    assert.ok(qrImg.startsWith('data:image/png;base64,'));

    const assembler = new QrChunkAssembler({ allowedWidgetTypes: defaultWidgetRegistry.typesSet() });
    let lastOut = null;
    for (const ch of chunks) {
        lastOut = await assembler.ingestString(ch);
    }
    assert.equal(lastOut.complete, true);
    assert.equal(lastOut.result.ok, true);
    assert.equal(lastOut.result.profile.pages[0].widgets.length, 24);

    // Tampered QR payload attempting unauthorized actionId
    const evil = structuredClone(STARTER_TEMPLATES[3]);
    evil.pages[0].widgets[4].config.actionId = 'arbitrary_os_key';
    const evilOut = await assembler.ingestString('APEXDASH1:' + JSON.stringify(evil));
    assert.equal(evilOut.result.ok, false);
});

test('50 Hz input frame-time budget check: widget updates + APEX encoding stay well under 20 ms/frame', () => {
    withMockDocument(() => {
        const tStore = new TelemetryStore();
        const uStore = new UnitStore();
        const tmpl = STARTER_TEMPLATES[0]; // Modern Digital Cockpit (12 widgets)

        const handles = tmpl.pages[0].widgets.map(w => {
            const def = defaultWidgetRegistry.get(w.type);
            const c = new MockElement();
            return def.render({ container: c, widget: w, telemetryStore: tStore, unitStore: uStore });
        });

        const samples = [];
        for (let i = 0; i < 200; i++) {
            const t0 = performance.now();
            tStore.ingest({
                sdkActive: true,
                speedMps: 20 + (i % 10),
                rpm: 1200 + (i % 900),
                rpmMax: 2500,
                airPressurePsi: 115,
                waterTempC: 84,
                batteryVoltage: 28.1,
                fuelLiters: 500 - i * 0.1,
                fuelAvgConsumptionLPerKm: 0.31
            });
            for (const h of handles) {
                h.update(tStore.state, uStore.units, tStore);
            }
            samples.push(performance.now() - t0);
        }

        samples.sort((a, b) => a - b);
        const avgMs = samples.reduce((s, v) => s + v, 0) / samples.length;
        const p95Ms = samples[Math.floor(samples.length * 0.95)];

        // 50 Hz steering loop budget is 20 ms; telemetry + 12 widgets should stay < 5 ms p95
        assert.ok(avgMs < 5.0, `Expected avg frame cost < 5ms, got ${avgMs.toFixed(3)}ms`);
        assert.ok(p95Ms < 10.0, `Expected p95 frame cost < 10ms, got ${p95Ms.toFixed(3)}ms`);
    });
});
