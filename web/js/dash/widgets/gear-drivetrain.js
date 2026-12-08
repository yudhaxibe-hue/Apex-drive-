/**
 * Widget: Gear & Drivetrain Indicator (R, N, 1..max, range/splitter, retarder step, engine brake)
 */
export const GearDrivetrainWidget = {
    type: 'gear-drivetrain',
    title: 'Gear & Drivetrain',
    defaultSize: { w: 160, h: 160 },
    defaultConfig: {
        showRange: true,
        showRetarder: true,
        showEngineBrake: true
    },
    configSchema: {
        showRange: 'boolean',
        showRetarder: 'boolean',
        showEngineBrake: 'boolean'
    },
    dataBindings: ['gear', 'gearLabel', 'rangeText', 'retarderLevel', 'motorBrake'],
    telemetryFields: ['gear', 'gearLabel', 'rangeText', 'retarderLevel', 'motorBrake'],

    render({ container, widget }) {
        const cfg = { ...GearDrivetrainWidget.defaultConfig, ...(widget.config || {}) };
        container.innerHTML = `
            <div class="w-gear-shell">
                <div class="w-gear-big">--</div>
                <div class="w-gear-range"></div>
                <div class="w-gear-aux">
                    <span class="w-gear-pill w-ret-pill">RET 0</span>
                    <span class="w-gear-pill w-ebrk-pill">ENG BRK</span>
                </div>
            </div>
        `;
        const big = container.querySelector('.w-gear-big');
        const range = container.querySelector('.w-gear-range');
        const ret = container.querySelector('.w-ret-pill');
        const ebrk = container.querySelector('.w-ebrk-pill');
        if (!cfg.showRange) range.style.display = 'none';
        if (!cfg.showRetarder) ret.style.display = 'none';
        if (!cfg.showEngineBrake) ebrk.style.display = 'none';

        return {
            update(t) {
                if (!t.sdkActive) {
                    big.textContent = '--';
                    range.textContent = 'OFFLINE';
                    ret.classList.remove('active-amber');
                    ebrk.classList.remove('active-amber');
                    return;
                }
                big.textContent = t.gearLabel || 'N';
                range.textContent = t.rangeText || '';
                ret.textContent = `RET ${t.retarderLevel || 0}`;
                ret.classList.toggle('active-amber', (t.retarderLevel || 0) > 0);
                ebrk.classList.toggle('active-amber', Boolean(t.motorBrake));
            }
        };
    }
};
