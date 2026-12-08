import { gsap } from 'gsap';

/**
 * ApexDrive Steering Physics Engine
 * Rotational PointerEvents with continuous multi-turn tracking, configurable lock
 * (180°, 360°, 450°), GSAP spring-damper self-centering, and dynamic specular lighting.
 */
export class SteeringEngine {
    constructor(wheelElement, haptics, stateMachine, options = {}) {
        this.wheel = wheelElement;
        this.haptics = haptics;
        this.stateMachine = stateMachine;

        // Configuration
        this.maxLockDegrees = options.maxLockDegrees || 450; // default ±450° (900° lock-to-lock)
        this.visualWheelMaxDegrees = options.visualWheelMaxDegrees || 450;
        this.deadzoneDegrees = options.deadzoneDegrees || 2.0;
        this.centerNotchRange = 3.0;

        // Runtime state
        this.currentAngle = 0.0;
        this.normalizedSteer = 0.0; // -1.0 .. +1.0
        this.isPointerDown = false;
        this.activePointerId = null;

        // Tracking variables for continuous multi-turn rotation
        this.centerX = 0;
        this.centerY = 0;
        this.lastRawAngleRad = 0;
        this.lastHapticTickAngle = 0;
        this.hasHitLockThud = false;
        this.hasHitCenterNotch = false;

        // Spring centering animation handle
        this.springAnim = null;

        // Callbacks
        this.onAngleChanged = options.onAngleChanged || (() => {});

        this.initPointerEvents();
        this.updateWheelVisuals(0);
    }

    setLockLimit(degrees) {
        this.maxLockDegrees = degrees;
        this.visualWheelMaxDegrees = degrees;
        if (Math.abs(this.currentAngle) > degrees) {
            this.currentAngle = Math.sign(this.currentAngle) * degrees;
            this.updateWheelVisuals(this.currentAngle);
        }
    }

    initPointerEvents() {
        this.wheel.style.touchAction = 'none';

        this.wheel.addEventListener('pointerdown', (e) => {
            this.isPointerDown = true;
            this.activePointerId = e.pointerId;
            try { this.wheel.setPointerCapture(e.pointerId); } catch (err) {}

            // Cancel any ongoing spring-centering animation
            if (this.springAnim) {
                this.springAnim.kill();
                this.springAnim = null;
            }

            const rect = this.wheel.getBoundingClientRect();
            this.centerX = rect.left + rect.width / 2;
            this.centerY = rect.top + rect.height / 2;

            this.lastRawAngleRad = Math.atan2(e.clientY - this.centerY, e.clientX - this.centerX);
        });

        this.wheel.addEventListener('pointermove', (e) => {
            if (!this.isPointerDown || e.pointerId !== this.activePointerId) return;

            const currentRawRad = Math.atan2(e.clientY - this.centerY, e.clientX - this.centerX);
            let deltaRad = currentRawRad - this.lastRawAngleRad;

            // Handle wrap-around across -PI / +PI boundary
            if (deltaRad > Math.PI) deltaRad -= 2 * Math.PI;
            else if (deltaRad < -Math.PI) deltaRad += 2 * Math.PI;

            this.lastRawAngleRad = currentRawRad;

            const deltaDeg = (deltaRad * 180) / Math.PI;
            this.applyAngleDelta(deltaDeg);
        });

        const onPointerUp = (e) => {
            if (e.pointerId !== this.activePointerId) return;
            this.isPointerDown = false;
            this.activePointerId = null;
            try { this.wheel.releasePointerCapture(e.pointerId); } catch (err) {}

            this.startSelfCentering();
        };

        this.wheel.addEventListener('pointerup', onPointerUp);
        this.wheel.addEventListener('pointercancel', onPointerUp);
    }

    applyAngleDelta(deltaDeg) {
        let newAngle = this.currentAngle + deltaDeg;

        // Enforce hard lock stop
        if (Math.abs(newAngle) >= this.maxLockDegrees) {
            newAngle = Math.sign(newAngle) * this.maxLockDegrees;
            if (!this.hasHitLockThud) {
                this.haptics.steeringLockThud();
                this.hasHitLockThud = true;
            }
        } else {
            this.hasHitLockThud = false;
        }

        this.currentAngle = newAngle;

        // Center notch haptic feedback
        if (Math.abs(newAngle) < this.centerNotchRange) {
            if (!this.hasHitCenterNotch) {
                this.haptics.steeringCenterNotch();
                this.hasHitCenterNotch = true;
            }
        } else {
            this.hasHitCenterNotch = false;
        }

        // 15° micro-tick haptic feedback
        if (Math.abs(newAngle - this.lastHapticTickAngle) >= 15.0) {
            this.haptics.steeringTick();
            this.lastHapticTickAngle = newAngle;
        }

        // Indicator auto-cancel check
        this.stateMachine.checkSteeringAutoCancel(newAngle);

        this.updateWheelVisuals(newAngle);
    }

    updateWheelVisuals(angleDeg) {
        // Calculate normalized steering (-1.0 to +1.0) with center deadzone
        let norm = 0.0;
        if (Math.abs(angleDeg) > this.deadzoneDegrees) {
            const sign = Math.sign(angleDeg);
            const activeRange = this.maxLockDegrees - this.deadzoneDegrees;
            norm = sign * Math.min(1.0, (Math.abs(angleDeg) - this.deadzoneDegrees) / activeRange);
        }
        this.normalizedSteer = norm;

        // Rotate wheel DOM
        this.wheel.style.transform = `rotate(${angleDeg}deg)`;

        // Dynamic specular lighting: shift lighting highlight gradient as the wheel turns
        const lightAngle = (angleDeg % 360);
        this.wheel.style.setProperty('--wheel-rot', `${angleDeg}deg`);
        this.wheel.style.setProperty('--light-shift', `${-lightAngle}deg`);

        this.onAngleChanged({
            angle: angleDeg,
            normalized: norm
        });
    }

    startSelfCentering() {
        if (Math.abs(this.currentAngle) < 0.1) {
            this.currentAngle = 0;
            this.updateWheelVisuals(0);
            return;
        }

        // Hardware-accelerated GSAP spring-damper physics return
        const gsapEngine = gsap || window.gsap;
        if (gsapEngine) {
            const proxy = { angle: this.currentAngle };
            this.springAnim = gsapEngine.to(proxy, {
                angle: 0,
                duration: 0.42,
                ease: 'elastic.out(1, 0.45)', // realistic spring snap with damped oscillation
                onUpdate: () => {
                    this.currentAngle = proxy.angle;
                    if (Math.abs(proxy.angle) < this.centerNotchRange && !this.hasHitCenterNotch) {
                        this.haptics.steeringCenterNotch();
                        this.hasHitCenterNotch = true;
                    }
                    this.updateWheelVisuals(proxy.angle);
                },
                onComplete: () => {
                    this.currentAngle = 0;
                    this.hasHitCenterNotch = false;
                    this.updateWheelVisuals(0);
                    this.springAnim = null;
                }
            });
        } else {
            // High-precision RAF spring fallback if GSAP not loaded yet
            const startTime = performance.now();
            const startAngle = this.currentAngle;
            const duration = 350;

            const step = (time) => {
                if (this.isPointerDown) return;
                const elapsed = time - startTime;
                const t = Math.min(1.0, elapsed / duration);
                // Damped spring formula: 1 - e^(-5t) * cos(6t)
                const spring = 1.0 - Math.exp(-5 * t) * Math.cos(6 * t);
                this.currentAngle = startAngle * (1.0 - spring);
                this.updateWheelVisuals(this.currentAngle);

                if (t < 1.0) {
                    requestAnimationFrame(step);
                } else {
                    this.currentAngle = 0;
                    this.updateWheelVisuals(0);
                }
            };
            requestAnimationFrame(step);
        }
    }
}
