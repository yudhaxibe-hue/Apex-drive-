/**
 * Widget: RPM / Shift LED Bar
 * Configurable LED count, color zones, fill direction (ltr | rtl | center-out),
 * and full-bar limiter flash.
 */
export const RpmLedBarWidget = {
    type: 'rpm-led-bar',
    title: 'RPM Shift Bar',
    defaultSize: { w: 360, h: 64 },
    defaultConfig: {
        ledCount: 16,
        direction: 'ltr', // 'ltr' | 'rtl' | 'center-out'
        amberStartPct: 68,
        redStartPct: 86,
        limiterPct: 93
    },
    configSchema: {
        ledCount: 'number',
        direction: 'ltr|rtl|center-out',
        amberStartPct: 'number',
        redStartPct: 'number',
        limiterPct: 'number'
    },
    dataBindings: ['rpm', 'rpmMax', 'rpmRedline'],
    telemetryFields: ['rpm', 'rpmMax', 'rpmRedline'],

    render({ container, widget }) {
        const cfg = { ...RpmLedBarWidget.defaultConfig, ...(widget.config || {}) };
        const count = Math.min(24, Math.max(6, Math.round(cfg.ledCount || 16)));

        const leds = [];
        const shell = document.createElement('div');
        shell.className = 'w-rpmbar-shell';
        for (let i = 0; i < count; i++) {
            const led = document.createElement('div');
            led.className = 'w-rpm-led';
            shell.appendChild(led);
            leds.push(led);
        }
        container.innerHTML = '';
        container.appendChild(shell);

        return {
            update(t) {
                if (!t.sdkActive) {
                    shell.classList.remove('limiter-flash');
                    for (const l of leds) l.className = 'w-rpm-led';
                    return;
                }
                const ratio = Math.min(1, Math.max(0, t.rpm / Math.max(1500, t.rpmMax || 2500)));
                const pct = ratio * 100;
                const limiter = Boolean(t.rpmRedline || pct >= Number(cfg.limiterPct || 93));
                shell.classList.toggle('limiter-flash', limiter);

                const litCount = Math.round(ratio * count);
                const dir = cfg.direction || 'ltr';

                for (let i = 0; i < count; i++) {
                    let posRatio = i / Math.max(1, count - 1);
                    let isLit = false;

                    if (dir === 'rtl') {
                        const revIdx = count - 1 - i;
                        isLit = revIdx < litCount;
                        posRatio = revIdx / Math.max(1, count - 1);
                    } else if (dir === 'center-out') {
                        const mid = (count - 1) / 2;
                        const dist = Math.abs(i - mid) / Math.max(1, mid);
                        isLit = dist <= ratio;
                        posRatio = dist;
                    } else {
                        isLit = i < litCount;
                    }

                    const zonePct = posRatio * 100;
                    const zoneCls = zonePct >= Number(cfg.redStartPct || 86)
                        ? 'zone-red'
                        : zonePct >= Number(cfg.amberStartPct || 68)
                            ? 'zone-amber'
                            : 'zone-green';

                    leds[i].className = isLit || limiter ? `w-rpm-led lit ${zoneCls}` : 'w-rpm-led';
                }
            }
        };
    }
};
