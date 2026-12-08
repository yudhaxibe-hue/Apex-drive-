import { gsap } from 'gsap';

/**
 * ApexDrive Knurled-Aluminum Pedals Engine
 * Continuous vertical travel compression, progressive resistance rumble,
 * and high-pressure ABS shudder haptics.
 */
export class PedalController {
    constructor(element, type, haptics, onValueChanged) {
        this.element = element;
        this.plate = element.querySelector('.pedal-plate') || element;
        this.fill = element.querySelector('.pedal-fill');
        this.type = type; // 'accel' or 'brake'
        this.haptics = haptics;
        this.onValueChanged = onValueChanged || (() => {});

        this.value = 0.0; // 0.0 .. 1.0
        this.isPointerDown = false;
        this.activePointerId = null;
        this.startY = 0;
        this.maxTravelPx = 120;
        this.hasHitMaxHaptic = false;

        this.initPointer();
    }

    initPointer() {
        this.element.style.touchAction = 'none';

        this.element.addEventListener('pointerdown', (e) => {
            this.isPointerDown = true;
            this.activePointerId = e.pointerId;
            try { this.element.setPointerCapture(e.pointerId); } catch (err) {}

            const rect = this.element.getBoundingClientRect();
            this.startY = rect.top;
            this.updateFromPointer(e.clientY);
        });

        this.element.addEventListener('pointermove', (e) => {
            if (!this.isPointerDown || e.pointerId !== this.activePointerId) return;
            this.updateFromPointer(e.clientY);
        });

        const onPointerUp = (e) => {
            if (e.pointerId !== this.activePointerId) return;
            this.isPointerDown = false;
            this.activePointerId = null;
            this.hasHitMaxHaptic = false;
            try { this.element.releasePointerCapture(e.pointerId); } catch (err) {}

            this.animateReturn();
        };

        this.element.addEventListener('pointerup', onPointerUp);
        this.element.addEventListener('pointercancel', onPointerUp);
    }

    updateFromPointer(clientY) {
        const rect = this.element.getBoundingClientRect();
        // Top is 0.0, bottom is 1.0
        const delta = clientY - rect.top;
        const normalized = Math.max(0.0, Math.min(1.0, delta / (rect.height * 0.85)));

        this.setValue(normalized);
    }

    setValue(val) {
        this.value = Math.max(0.0, Math.min(1.0, val));

        // Visual travel compression & fill bar
        const travel = this.value * 28; // 28px downward physical compression
        const scale = 1.0 - this.value * 0.05; // slight perspective scale
        this.plate.style.transform = `translateY(${travel}px) scale(${scale})`;

        if (this.fill) {
            this.fill.style.height = `${this.value * 100}%`;
        }

        // Haptic feedback
        if (this.value > 0.02) {
            this.haptics.pedalProgressive(this.value);

            if (this.type === 'brake' && this.value >= 0.85) {
                this.haptics.absPulse();
            }

            if (this.value >= 0.98 && !this.hasHitMaxHaptic) {
                this.haptics.switchToggleClick(true);
                this.hasHitMaxHaptic = true;
            } else if (this.value < 0.95) {
                this.hasHitMaxHaptic = false;
            }
        }

        this.onValueChanged(this.value);
    }

    animateReturn() {
        if (window.gsap) {
            const proxy = { val: this.value };
            window.gsap.to(proxy, {
                val: 0,
                duration: 0.22,
                ease: 'power2.out',
                onUpdate: () => this.setValue(proxy.val),
                onComplete: () => this.setValue(0)
            });
        } else {
            this.setValue(0);
        }
    }
}
