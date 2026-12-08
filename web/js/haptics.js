/**
 * ApexDrive Haptic & Audio Synthesizer (PS5 DualSense-Inspired)
 * Uses navigator.vibrate() where supported (Android/Honor 200) with
 * low-latency Web Audio API synthesis fallback (iOS Safari / Mac browsers).
 */
export class HapticController {
    constructor() {
        this.enabled = true;
        this.audioCtx = null;
        this.audioUnlocked = false;
        this.lastPedalRumbleTime = 0;
        this.hornOscillator = null;
        this.hornGain = null;
    }

    initAudio() {
        if (this.audioUnlocked) return;
        try {
            const AudioContext = window.AudioContext || window.webkitAudioContext;
            if (AudioContext) {
                this.audioCtx = new AudioContext();
                if (this.audioCtx.state === 'suspended') {
                    this.audioCtx.resume();
                }
                this.audioUnlocked = true;
            }
        } catch (e) {
            console.warn('[Haptics] Web Audio init failed:', e);
        }
    }

    vibrate(pattern) {
        if (!this.enabled) return;
        if ('vibrate' in navigator) {
            try {
                navigator.vibrate(pattern);
            } catch (e) {}
        }
    }

    // Play micro synthetic click via Web Audio (frequencies tailored to tactile clicks)
    playMicroTone(freq, durationMs, gainLevel = 0.15, type = 'sine') {
        if (!this.audioCtx || !this.audioUnlocked) return;
        try {
            const osc = this.audioCtx.createOscillator();
            const gain = this.audioCtx.createGain();
            const now = this.audioCtx.currentTime;

            osc.type = type;
            osc.frequency.setValueAtTime(freq, now);

            gain.gain.setValueAtTime(gainLevel, now);
            gain.gain.exponentialRampToValueAtTime(0.0001, now + (durationMs / 1000));

            osc.connect(gain);
            gain.connect(this.audioCtx.destination);

            osc.start(now);
            osc.stop(now + (durationMs / 1000));
        } catch (e) {}
    }

    /**
     * 1. Universal Steering Feedback:
     * - Subtle micro-tick (8ms) every 15° of rotation
     * - Faint center-notch detent (12ms) at 0°
     * - Firm double-pulse bump-stop thud (35ms + 25ms gap + 40ms) at max steering lock
     */
    steeringTick() {
        this.vibrate(8);
        this.playMicroTone(220, 10, 0.08, 'triangle');
    }

    steeringCenterNotch() {
        this.vibrate([10, 15, 12]);
        this.playMicroTone(350, 15, 0.12, 'sine');
    }

    steeringLockThud() {
        this.vibrate([35, 25, 40]);
        this.playMicroTone(85, 45, 0.25, 'square');
    }

    /**
     * 2. Mechanical Relays & Rockers:
     * - Relay tick-tock for turn signals and hazard lights
     * - Sharp two-stage mechanical latch click [18, 25, 12] for bonnet & toggles
     */
    relayTick(isTick = true) {
        this.vibrate(10);
        this.playMicroTone(isTick ? 440 : 330, 12, 0.10, 'triangle');
    }

    mechanicalLatchClick() {
        this.vibrate([18, 25, 12]);
        this.playMicroTone(160, 25, 0.18, 'sawtooth');
    }

    switchToggleClick(stateOn = true) {
        this.vibrate(14);
        this.playMicroTone(stateOn ? 380 : 260, 14, 0.12, 'sine');
    }

    /**
     * 3. Shifter & Engine Start
     * - Mechanical clunk on gear shift (28ms)
     * - Engine start ignition rumble
     */
    shifterClunk() {
        this.vibrate([28, 15, 20]);
        this.playMicroTone(110, 35, 0.22, 'triangle');
    }

    engineStart() {
        this.vibrate([20, 20, 30, 20, 45, 15, 60]);
        this.playMicroTone(90, 80, 0.30, 'sawtooth');
    }

    /**
     * 4. Pedals & ABS
     * - Progressive resistance vibration pulses scaling with pedal travel
     * - Rapid ABS shudder pulse when brake > 85%
     */
    pedalProgressive(pressure) {
        const now = performance.now();
        const interval = Math.max(30, 120 - pressure * 80); // higher pressure = faster pulses
        if (now - this.lastPedalRumbleTime >= interval) {
            this.lastPedalRumbleTime = now;
            const ms = Math.round(5 + pressure * 12);
            this.vibrate(ms);
            this.playMicroTone(70 + pressure * 60, ms, 0.05 + pressure * 0.10, 'sine');
        }
    }

    absPulse() {
        this.vibrate([22, 18, 22, 18, 22]);
        this.playMicroTone(65, 40, 0.28, 'sawtooth');
    }

    /**
     * 5. Horn:
     * - Continuous sustained buzz while held
     */
    startHorn() {
        this.vibrate([80, 20, 80, 20, 80]);
        if (!this.audioCtx || !this.audioUnlocked) return;
        try {
            if (this.hornOscillator) return;
            const now = this.audioCtx.currentTime;
            this.hornOscillator = this.audioCtx.createOscillator();
            this.hornGain = this.audioCtx.createGain();

            this.hornOscillator.type = 'sawtooth';
            this.hornOscillator.frequency.setValueAtTime(370, now);

            this.hornGain.gain.setValueAtTime(0.20, now);

            this.hornOscillator.connect(this.hornGain);
            this.hornGain.connect(this.audioCtx.destination);
            this.hornOscillator.start();
        } catch (e) {}
    }

    stopHorn() {
        if (this.hornOscillator) {
            try {
                this.hornOscillator.stop();
                this.hornOscillator.disconnect();
            } catch (e) {}
            this.hornOscillator = null;
            this.hornGain = null;
        }
    }
}
