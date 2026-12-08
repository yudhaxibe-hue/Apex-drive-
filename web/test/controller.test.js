import test from 'node:test';
import assert from 'node:assert/strict';
import { ControllerStateMachine } from '../js/state-machine.js';

// Mock Haptic controller for Node testing
class MockHaptics {
    constructor() { this.calls = []; }
    relayTick(b) { this.calls.push(`relay:${b}`); }
    switchToggleClick(b) { this.calls.push(`switch:${b}`); }
    mechanicalLatchClick() { this.calls.push('latch'); }
    shifterClunk() { this.calls.push('shifter'); }
    engineStart() { this.calls.push('engine'); }
}

test('Turn Indicators enforce strict mutual exclusion', () => {
    const haptics = new MockHaptics();
    const sm = new ControllerStateMachine(haptics);

    assert.equal(sm.indicatorState, 'OFF');

    sm.toggleLeftIndicator();
    assert.equal(sm.indicatorState, 'LEFT');

    // Toggling Right while Left is active MUST turn Right ON and cancel Left
    sm.toggleRightIndicator();
    assert.equal(sm.indicatorState, 'RIGHT');

    // Toggling Right again turns it OFF
    sm.toggleRightIndicator();
    assert.equal(sm.indicatorState, 'OFF');
});

test('Hazard lights override individual turn indicators', () => {
    const haptics = new MockHaptics();
    const sm = new ControllerStateMachine(haptics);

    sm.toggleLeftIndicator();
    assert.equal(sm.indicatorState, 'LEFT');

    // Engage Hazard
    sm.toggleHazard();
    assert.equal(sm.hazardActive, true);

    // Turn indicator toggles must be blocked while Hazard is active
    sm.toggleRightIndicator();
    assert.equal(sm.indicatorState, 'LEFT'); // remains unchanged, suppressed by hazard

    sm.toggleHazard();
    assert.equal(sm.hazardActive, false);
});

test('Steering auto-cancel arms past 60° and cancels returning past 15°', () => {
    const haptics = new MockHaptics();
    const sm = new ControllerStateMachine(haptics);

    sm.toggleRightIndicator();
    assert.equal(sm.indicatorState, 'RIGHT');

    // Turn wheel right to 40° (not yet armed)
    sm.checkSteeringAutoCancel(40);
    assert.equal(sm.autoCancelArmed, false);
    assert.equal(sm.indicatorState, 'RIGHT');

    // Turn wheel right to 75° (armed!)
    sm.checkSteeringAutoCancel(75);
    assert.equal(sm.autoCancelArmed, true);
    assert.equal(sm.indicatorState, 'RIGHT');

    // Returning wheel back to 30° (armed, but hasn't crossed 15°)
    sm.checkSteeringAutoCancel(30);
    assert.equal(sm.indicatorState, 'RIGHT');

    // Returning wheel past 15° to 10° -> auto-canceled!
    sm.checkSteeringAutoCancel(10);
    assert.equal(sm.indicatorState, 'OFF');
    assert.equal(sm.autoCancelArmed, false);
});

test('Headlights cycle through 4 states: OFF -> PARKING -> LOW -> HIGH -> OFF', () => {
    const haptics = new MockHaptics();
    const sm = new ControllerStateMachine(haptics);

    assert.equal(sm.headlightMode, 0); // OFF
    sm.cycleHeadlights();
    assert.equal(sm.headlightMode, 1); // PARKING
    sm.cycleHeadlights();
    assert.equal(sm.headlightMode, 2); // LOW BEAM
    sm.cycleHeadlights();
    assert.equal(sm.headlightMode, 3); // HIGH BEAM
    sm.cycleHeadlights();
    assert.equal(sm.headlightMode, 0); // OFF
});

test('Bonnet release latches and unlatches', () => {
    const haptics = new MockHaptics();
    const sm = new ControllerStateMachine(haptics);

    assert.equal(sm.bonnetOpen, false);
    sm.toggleBonnet();
    assert.equal(sm.bonnetOpen, true);
    sm.toggleBonnet();
    assert.equal(sm.bonnetOpen, false);
});
