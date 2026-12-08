/**
 * ApexDrive Controller Finite State Machine
 * Enforces strict mutual exclusion, indicator auto-cancel, hazard overrides,
 * 4-state headlight rotary, bonnet latch, and gear transmission logic.
 */
export class ControllerStateMachine {
    constructor(haptics) {
        this.haptics = haptics;

        // Transmission
        this.gear = 'P'; // 'P', 'R', 'N', 'D'
        this.eBrake = false;

        // Indicators & Hazards
        this.indicatorState = 'OFF'; // 'OFF', 'LEFT', 'RIGHT'
        this.hazardActive = false;
        this.indicatorBlinkOn = false;
        this.blinkInterval = null;
        this.autoCancelArmed = false;
        this.autoCancelDirection = null; // 'LEFT' or 'RIGHT'

        // Lighting & Aux Switches
        this.headlightMode = 0; // 0: OFF, 1: PARKING, 2: LOW_BEAM, 3: HIGH_BEAM
        this.bonnetOpen = false;
        this.engineRunning = false;
        this.cameraToggle = false;
        this.hornActive = false;

        // Paddles
        this.paddleMinus = false;
        this.paddlePlus = false;

        this.listeners = new Set();
        this.startBlinkCycle();
    }

    subscribe(fn) {
        this.listeners.add(fn);
        fn(this.getStateSnapshot());
        return () => this.listeners.delete(fn);
    }

    notify() {
        const snap = this.getStateSnapshot();
        for (const fn of this.listeners) {
            try { fn(snap); } catch (e) {}
        }
    }

    getStateSnapshot() {
        return {
            gear: this.gear,
            eBrake: this.eBrake,
            indicatorState: this.indicatorState,
            hazardActive: this.hazardActive,
            blinkOn: this.indicatorBlinkOn,
            headlightMode: this.headlightMode,
            bonnetOpen: this.bonnetOpen,
            engineRunning: this.engineRunning,
            cameraToggle: this.cameraToggle,
            hornActive: this.hornActive,
            paddleMinus: this.paddleMinus,
            paddlePlus: this.paddlePlus
        };
    }

    startBlinkCycle() {
        if (this.blinkInterval) clearInterval(this.blinkInterval);
        this.blinkInterval = setInterval(() => {
            if (this.hazardActive || this.indicatorState !== 'OFF') {
                this.indicatorBlinkOn = !this.indicatorBlinkOn;
                this.haptics.relayTick(this.indicatorBlinkOn);
                this.notify();
            } else {
                this.indicatorBlinkOn = false;
            }
        }, 400); // 75-80 blinks per minute (automotive standard SAE J590)
        if (typeof this.blinkInterval?.unref === 'function') {
            this.blinkInterval.unref();
        }
    }

    destroy() {
        if (this.blinkInterval) {
            clearInterval(this.blinkInterval);
            this.blinkInterval = null;
        }
        this.listeners.clear();
    }

    // --- Turn Indicators (Strict Mutual Exclusion) ---
    toggleLeftIndicator() {
        if (this.hazardActive) return; // Hazard overrides individual indicators
        if (this.indicatorState === 'LEFT') {
            this.indicatorState = 'OFF';
            this.autoCancelArmed = false;
            this.haptics.switchToggleClick(false);
        } else {
            this.indicatorState = 'LEFT';
            this.indicatorBlinkOn = true;
            this.autoCancelArmed = false;
            this.autoCancelDirection = 'LEFT';
            this.haptics.switchToggleClick(true);
        }
        this.notify();
    }

    toggleRightIndicator() {
        if (this.hazardActive) return;
        if (this.indicatorState === 'RIGHT') {
            this.indicatorState = 'OFF';
            this.autoCancelArmed = false;
            this.haptics.switchToggleClick(false);
        } else {
            this.indicatorState = 'RIGHT';
            this.indicatorBlinkOn = true;
            this.autoCancelArmed = false;
            this.autoCancelDirection = 'RIGHT';
            this.haptics.switchToggleClick(true);
        }
        this.notify();
    }

    toggleHazard() {
        this.hazardActive = !this.hazardActive;
        this.indicatorBlinkOn = true;
        this.haptics.mechanicalLatchClick();
        this.notify();
    }

    // Automotive stalk auto-cancel: arm when turning past 60°, cancel when returning past 15°
    checkSteeringAutoCancel(angleDegrees) {
        if (this.indicatorState === 'OFF' || this.hazardActive) return;

        if (this.indicatorState === 'LEFT') {
            if (angleDegrees <= -60) {
                this.autoCancelArmed = true;
            } else if (this.autoCancelArmed && angleDegrees >= -15) {
                this.indicatorState = 'OFF';
                this.autoCancelArmed = false;
                this.haptics.relayTick(false);
                this.notify();
            }
        } else if (this.indicatorState === 'RIGHT') {
            if (angleDegrees >= 60) {
                this.autoCancelArmed = true;
            } else if (this.autoCancelArmed && angleDegrees <= 15) {
                this.indicatorState = 'OFF';
                this.autoCancelArmed = false;
                this.haptics.relayTick(false);
                this.notify();
            }
        }
    }

    // --- Transmission & EBrake ---
    selectGear(gear) {
        if (['P', 'R', 'N', 'D'].includes(gear) && this.gear !== gear) {
            this.gear = gear;
            this.haptics.shifterClunk();
            this.notify();
        }
    }

    shiftUp() {
        const order = ['P', 'R', 'N', 'D'];
        const idx = order.indexOf(this.gear);
        if (idx < order.length - 1) {
            this.selectGear(order[idx + 1]);
        }
    }

    shiftDown() {
        const order = ['P', 'R', 'N', 'D'];
        const idx = order.indexOf(this.gear);
        if (idx > 0) {
            this.selectGear(order[idx - 1]);
        }
    }

    toggleEBrake() {
        this.eBrake = !this.eBrake;
        this.haptics.mechanicalLatchClick();
        this.notify();
    }

    // --- Bonnet / Hood Release ---
    toggleBonnet() {
        this.bonnetOpen = !this.bonnetOpen;
        this.haptics.mechanicalLatchClick();
        this.notify();
    }

    // --- Headlights (0: OFF, 1: PARKING, 2: LOW BEAM, 3: HIGH BEAM) ---
    cycleHeadlights() {
        this.headlightMode = (this.headlightMode + 1) % 4;
        this.haptics.switchToggleClick(this.headlightMode > 0);
        this.notify();
    }

    // --- Engine Start / Stop ---
    toggleEngineStart() {
        this.engineRunning = !this.engineRunning;
        if (this.engineRunning) {
            this.haptics.engineStart();
        } else {
            this.haptics.mechanicalLatchClick();
        }
        this.notify();
    }

    // --- Horn (Momentary) ---
    pressHorn() {
        if (!this.hornActive) {
            this.hornActive = true;
            this.haptics.startHorn();
            this.notify();
        }
    }

    releaseHorn() {
        if (this.hornActive) {
            this.hornActive = false;
            this.haptics.stopHorn();
            this.notify();
        }
    }

    // --- Camera View ---
    toggleCamera() {
        this.cameraToggle = !this.cameraToggle;
        this.haptics.switchToggleClick(this.cameraToggle);
        this.notify();
    }
}
