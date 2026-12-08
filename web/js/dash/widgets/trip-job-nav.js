/**
 * Widget: Trip / Job / Navigation Computer
 * Displays cargo & mass, destination, remaining distance, ETA, rest-stop timer, and truck/trailer wear %.
 */
import { formatQuantity } from '../units.js';
import { evaluateWearSeverity, formatDurationMinutes } from '../../ets2-cockpit.js';

export const TripJobNavWidget = {
    type: 'trip-job-nav',
    title: 'Trip & Job Computer',
    defaultSize: { w: 320, h: 180 },
    defaultConfig: {
        amberWearPct: 50,
        redWearPct: 80
    },
    configSchema: {
        amberWearPct: 'number',
        redWearPct: 'number'
    },
    dataBindings: ['cargoName', 'cargoMassKg', 'destCity', 'navDistanceM', 'navEtaMinutes', 'nextRestStopMinutes', 'truckWearMaxPct', 'trailerWearPct'],
    telemetryFields: ['jobActive', 'cargoName', 'cargoMassKg', 'sourceCity', 'destCity', 'navDistanceM', 'navEtaMinutes', 'nextRestStopMinutes', 'truckWearMaxPct', 'trailerWearPct'],

    render({ container, widget }) {
        const cfg = { ...TripJobNavWidget.defaultConfig, ...(widget.config || {}) };
        container.innerHTML = `
            <div class="w-trip-shell">
                <div class="w-trip-cargo">No Active Job</div>
                <div class="w-trip-route">-- → --</div>
                <div class="w-trip-stats">
                    <span class="w-trip-mass">--</span>
                    <span class="w-trip-dist">--</span>
                    <span class="w-trip-eta">ETA --</span>
                    <span class="w-trip-rest">REST --</span>
                </div>
                <div class="w-trip-wear-row">
                    <span>Truck <b class="w-trk-wear">0%</b></span>
                    <span>Trailer <b class="w-trl-wear">0%</b></span>
                </div>
            </div>
        `;
        const cargo = container.querySelector('.w-trip-cargo');
        const route = container.querySelector('.w-trip-route');
        const massEl = container.querySelector('.w-trip-mass');
        const distEl = container.querySelector('.w-trip-dist');
        const etaEl = container.querySelector('.w-trip-eta');
        const restEl = container.querySelector('.w-trip-rest');
        const trkWear = container.querySelector('.w-trk-wear');
        const trlWear = container.querySelector('.w-trl-wear');

        return {
            update(t, units) {
                if (!t.sdkActive) {
                    cargo.textContent = 'ETS2 Offline';
                    route.textContent = '-- → --';
                    massEl.textContent = '--';
                    distEl.textContent = '--';
                    etaEl.textContent = 'ETA --';
                    restEl.textContent = 'REST --';
                    trkWear.textContent = '--';
                    trlWear.textContent = '--';
                    return;
                }

                cargo.textContent = t.jobActive ? t.cargoName : 'Free Roam (No Job)';
                route.textContent = t.jobActive ? `${t.sourceCity} → ${t.destCity}` : '-- → --';

                const mFmt = formatQuantity('mass', t.cargoMassKg, units);
                const dFmt = formatQuantity('distance', t.navDistanceM, units);
                massEl.textContent = t.jobActive ? `${mFmt.formatted} ${mFmt.unitLabel}` : '--';
                distEl.textContent = t.jobActive ? `${dFmt.formatted} ${dFmt.unitLabel}` : '--';
                etaEl.textContent = t.jobActive ? `ETA ${formatDurationMinutes(t.navEtaMinutes)}` : 'ETA --';
                restEl.textContent = `REST ${formatDurationMinutes(t.nextRestStopMinutes)}`;

                const trkPct = Number(t.truckWearMaxPct || 0);
                const trlPct = Number(t.trailerWearPct || 0);
                trkWear.textContent = `${trkPct.toFixed(1)}%`;
                trlWear.textContent = `${trlPct.toFixed(1)}%`;
                trkWear.dataset.sev = evaluateWearSeverity(trkPct, cfg.amberWearPct, cfg.redWearPct);
                trlWear.dataset.sev = evaluateWearSeverity(trlPct, cfg.amberWearPct, cfg.redWearPct);
            }
        };
    }
};
