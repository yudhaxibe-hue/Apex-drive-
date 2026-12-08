#!/usr/bin/env node
/**
 * ETS2 controls.sii Verifier
 * Usage: node tools/ets2-sim/verify-controls.mjs <path-to-controls.sii> [keymap.json]
 */
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const KEY_TO_SII = {
    E: ['keyboard.e'],
    Space: ['keyboard.space'],
    B: ['keyboard.b'],
    NumpadPlus: ['keyboard.numplus', 'keyboard.num_plus'],
    NumpadMinus: ['keyboard.numminus', 'keyboard.num_minus'],
    ';': ['keyboard.semicolon'],
    "'": ['keyboard.apostrophe'],
    V: ['keyboard.v'],
    U: ['keyboard.u'],
    Y: ['keyboard.y'],
    LShift: ['keyboard.lshift'],
    LCtrl: ['keyboard.lcontrol', 'keyboard.lctrl'],
    L: ['keyboard.l'],
    K: ['keyboard.k'],
    F: ['keyboard.f'],
    O: ['keyboard.o'],
    J: ['keyboard.j'],
    N: ['keyboard.n'],
    H: ['keyboard.h'],
    P: ['keyboard.p'],
    '[': ['keyboard.lbracket'],
    ']': ['keyboard.rbracket'],
    C: ['keyboard.c'],
    PageUp: ['keyboard.pgup', 'keyboard.prior'],
    PageDown: ['keyboard.pgdn', 'keyboard.next'],
    Home: ['keyboard.home'],
    End: ['keyboard.end'],
    T: ['keyboard.t'],
    Insert: ['keyboard.insert'],
    Delete: ['keyboard.delete'],
    Numpad7: ['keyboard.num7'],
    Numpad1: ['keyboard.num1'],
    Numpad8: ['keyboard.num8'],
    Numpad2: ['keyboard.num2'],
    Numpad9: ['keyboard.num9'],
    Numpad3: ['keyboard.num3'],
    Numpad0: ['keyboard.num0'],
    NumpadDot: ['keyboard.numperiod', 'keyboard.numdecimal'],
    I: ['keyboard.i'],
    Enter: ['keyboard.enter', 'keyboard.return'],
    F2: ['keyboard.f2'],
    F3: ['keyboard.f3'],
    F4: ['keyboard.f4'],
    F5: ['keyboard.f5'],
    F6: ['keyboard.f6'],
    F7: ['keyboard.f7'],
    F8: ['keyboard.f8'],
    M: ['keyboard.m'],
    G: ['keyboard.g'],
    R: ['keyboard.r'],
    '1': ['keyboard.key1', 'keyboard.1'],
    '2': ['keyboard.key2', 'keyboard.2'],
    '3': ['keyboard.key3', 'keyboard.3'],
    '7': ['keyboard.key7', 'keyboard.7'],
    '8': ['keyboard.key8', 'keyboard.8'],
    Numpad4: ['keyboard.num4'],
    Numpad6: ['keyboard.num6']
};

export function parseMixLines(controlsSiiText) {
    const map = new Map();
    const re = /config_lines\[\d+\]:\s*"mix\s+([a-zA-Z0-9_]+)\s+`([^`]*)`"/g;
    let m;
    while ((m = re.exec(controlsSiiText)) !== null) {
        map.set(m[1].trim(), m[2].trim());
    }
    return map;
}

export function verifyControlsSii(controlsSiiText, keymapObj) {
    const mixMap = parseMixLines(controlsSiiText);
    const items = [];
    let matched = 0, mismatched = 0, unbound = 0, missing = 0;

    for (const [actionId, entry] of Object.entries(keymapObj.actions || {})) {
        if (!mixMap.has(entry.controlsSiiMix)) {
            missing++;
            items.push({ actionId, mixName: entry.controlsSiiMix, expectedKey: entry.key, actual: '', status: 'missing_mix' });
            continue;
        }
        const expr = mixMap.get(entry.controlsSiiMix);
        if (!expr || !expr.toLowerCase().includes('keyboard.')) {
            unbound++;
            items.push({ actionId, mixName: entry.controlsSiiMix, expectedKey: entry.key, actual: expr, status: 'unbound' });
            continue;
        }
        const tokens = KEY_TO_SII[entry.key] || [];
        const lower = expr.toLowerCase();
        if (tokens.some(t => lower.includes(t))) {
            matched++;
            items.push({ actionId, mixName: entry.controlsSiiMix, expectedKey: entry.key, actual: expr, status: 'matched' });
        } else {
            mismatched++;
            items.push({ actionId, mixName: entry.controlsSiiMix, expectedKey: entry.key, actual: expr, status: 'mismatch' });
        }
    }

    return { matched, mismatched, unbound, missing, items };
}

const isCli = process.argv[1] && path.resolve(process.argv[1]) === fileURLToPath(import.meta.url);
if (isCli) {
    const siiPath = process.argv[2];
    const keymapPath = process.argv[3] || path.resolve(path.dirname(fileURLToPath(import.meta.url)), '../../shared/ets2-keymap.json');
    if (!siiPath || !fs.existsSync(siiPath)) {
        console.error('Usage: node tools/ets2-sim/verify-controls.mjs <path-to-controls.sii> [keymap.json]');
        console.error('Windows path: %USERPROFILE%\\Documents\\Euro Truck Simulator 2\\profiles\\<profile>\\controls.sii');
        process.exit(1);
    }
    const siiText = fs.readFileSync(siiPath, 'utf8');
    const keymap = JSON.parse(fs.readFileSync(keymapPath, 'utf8'));
    const report = verifyControlsSii(siiText, keymap);

    console.log(`ETS2 controls.sii Verification Report`);
    console.log(`Matched: ${report.matched} | Mismatch: ${report.mismatched} | Unbound: ${report.unbound} | Missing: ${report.missing}`);
    for (const item of report.items) {
        if (item.status !== 'matched') {
            console.log(`  [${item.status.toUpperCase()}] ${item.actionId} (mix ${item.mixName}): expected ${item.expectedKey}, got "${item.actual}"`);
        }
    }
}
