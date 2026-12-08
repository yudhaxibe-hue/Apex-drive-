import test from 'node:test';
import assert from 'node:assert/strict';
import { snapToGrid, computeAlignmentGuides, rectsOverlap, isInsideReservedZone } from '../js/dash/editor/grid-snap.js';

test('snapToGrid snaps coordinates magnetically to grid step', () => {
    assert.equal(snapToGrid(23, 16), 16);
    assert.equal(snapToGrid(25, 16), 32);
    assert.equal(snapToGrid(0, 16), 0);
});

test('computeAlignmentGuides snaps to sibling edges and emits x/y guide lines', () => {
    const siblings = [{ x: 100, y: 120, w: 160, h: 160 }];
    const res = computeAlignmentGuides({ x: 103, y: 117, w: 160, h: 160 }, siblings, { width: 1200, height: 700 }, 6, 16);
    assert.equal(res.snappedX, 100);
    assert.equal(res.snappedY, 120);
    assert.equal(res.guides.length, 2);
});

test('rectsOverlap and isInsideReservedZone protect steering/pedal zones', () => {
    assert.equal(rectsOverlap({ x: 0, y: 0, w: 100, h: 100 }, { x: 80, y: 80, w: 50, h: 50 }), true);
    assert.equal(rectsOverlap({ x: 0, y: 0, w: 100, h: 100 }, { x: 120, y: 0, w: 50, h: 50 }), false);

    const mockPedal = { getBoundingClientRect: () => ({ left: 600, right: 800, top: 200, bottom: 500 }) };
    assert.equal(isInsideReservedZone(650, 300, [mockPedal]), true);
    assert.equal(isInsideReservedZone(400, 300, [mockPedal]), false);
});
