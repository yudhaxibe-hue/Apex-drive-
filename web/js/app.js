import { HapticController } from './haptics.js';
import { ControllerStateMachine } from './state-machine.js';
import { SteeringEngine } from './steering.js';
import { PedalController } from './pedals.js';
import { NetworkClient } from './network.js';
import { TelemetryClient } from './telemetry-client.js';
import {
    ETS2_BUTTON_GROUPS,
    ButtonBoxBehaviorManager,
    evaluateWearSeverity,
    formatMinutesAsClock,
    formatDurationMinutes
} from './ets2-cockpit.js';
import { UnitStore } from './dash/units.js';
import { TelemetryStore } from './dash/store/telemetry-store.js';
import { LayoutStore } from './dash/store/layout-store.js';
import { CommandQueue } from './dash/store/command-queue.js';
import { defaultWidgetRegistry } from './dash/widgets/index.js';
import { CanvasEditor } from './dash/editor/canvas-editor.js';
import { StyleInspector } from './dash/editor/style-inspector.js';
import { STARTER_TEMPLATES, getStarterTemplateById, HYBRID_DRIVING_OVERLAY_TEMPLATE } from './dash/templates/index.js';
import {
    encodeQrChunks,
    renderQrToDataUrl,
    publishShortLink,
    fetchShortLink,
    QrChunkAssembler,
    downloadApexDashFile
} from './dash/share.js';

const DIAL_CIRCUMFERENCE = 282.74;
const DIAL_ARC = 212.06; // 270 deg of 360 deg

document.addEventListener('DOMContentLoaded', () => {
    const haptics = new HapticController();
    const stateMachine = new ControllerStateMachine(haptics);
    const unitStore = new UnitStore();
    const telemetryStore = new TelemetryStore();

    // Preferences (persisted locally)
    let speedUnit = localStorage.getItem('apex_unit') || 'kmh';
    let amberWear = Number(localStorage.getItem('apex_wear_amber') || 50);
    let redWear = Number(localStorage.getItem('apex_wear_red') || 80);
    let ets2Mode = localStorage.getItem('apex_ets2_mode') !== 'false';
    let currentView = 'driving';

    const hostInput = document.getElementById('mac-host-input');
    const savedHost = localStorage.getItem('apex_pc_host');
    const initialHost = savedHost || window.location.hostname || '127.0.0.1';
    if (hostInput) hostInput.value = initialHost;

    // Audio & Wake Lock unlock on first touch
    const unlockAudio = () => {
        haptics.initAudio();
        requestWakeLock();
        document.removeEventListener('pointerdown', unlockAudio);
    };
    document.addEventListener('pointerdown', unlockAudio);

    let wakeLock = null;
    async function requestWakeLock() {
        try {
            if ('wakeLock' in navigator) {
                wakeLock = await navigator.wakeLock.request('screen');
            }
        } catch {}
    }
    document.addEventListener('visibilitychange', () => {
        if (document.visibilityState === 'visible') requestWakeLock();
    });

    // 1. Driving 50 Hz WebSocket (:53536)
    const network = new NetworkClient({
        host: initialHost,
        port: 53536,
        onStatusChanged: (status) => {
            const pill = document.getElementById('status-pill');
            if (!pill) return;
            if (status.connected) {
                pill.textContent = `PC OK (${status.host})`;
                pill.classList.remove('disconnected');
            } else {
                pill.textContent = `PC Offline`;
                pill.classList.add('disconnected');
            }
        },
        onLatencyUpdated: (rtt) => {
            const pingLabel = document.getElementById('hud-ping-val');
            if (pingLabel) pingLabel.textContent = `${rtt} ms RTT`;
        }
    });

    // 2. ETS2 Telemetry & Button Box WebSocket (:53537) sharing exact sessionId
    const telemetryClient = new TelemetryClient({
        host: initialHost,
        port: 53537,
        sessionId: network.sessionId.toString(),
        onStatusChanged: (status) => {
            const pill = document.getElementById('telemetry-pill');
            if (!pill) return;
            if (status.connected) {
                pill.textContent = 'ETS2: LINKED';
                pill.classList.remove('disconnected');
            } else {
                pill.textContent = 'ETS2: --';
                pill.classList.add('disconnected');
            }
        },
        onTelemetryUpdated: (t) => {
            latestTelemetry = t;
            telemetryStore.ingest(t);
            scheduleTelemetryRender();
        },
        onButtonAck: () => {
            scheduleTelemetryRender();
        }
    });

    let latestTelemetry = telemetryClient.telemetry;
    let renderScheduled = false;
    function scheduleTelemetryRender() {
        if (renderScheduled) return;
        renderScheduled = true;
        requestAnimationFrame(() => {
            renderScheduled = false;
            renderTelemetry(latestTelemetry);
        });
    }

    const buttonBoxMgr = new ButtonBoxBehaviorManager(
        (buttonId, action) => telemetryClient.sendButtonEvent(buttonId, action),
        haptics
    );

    // 3. Steering Engine & Analog Pedals (50 Hz loop untouched)
    const wheelElem = document.getElementById('steering-wheel');
    const angleLabel = document.getElementById('hud-angle-val');

    const steering = new SteeringEngine(wheelElem, haptics, stateMachine, {
        maxLockDegrees: 450,
        onAngleChanged: ({ angle, normalized }) => {
            if (angleLabel) {
                angleLabel.textContent = `${angle >= 0 ? '+' : ''}${Math.round(angle)}° STEER`;
            }
            network.updateTelemetry({ steering: normalized, rawAngle: angle });
        }
    });

    new PedalController(document.getElementById('pedal-accel'), 'accel', haptics, (val) => {
        network.updateTelemetry({ accel: val });
    });

    new PedalController(document.getElementById('pedal-brake'), 'brake', haptics, (val) => {
        network.updateTelemetry({ brake: val });
    });

    // 4. Driving Switchboard Controls
    const turnLeftBtn = document.getElementById('btn-turn-left');
    const turnRightBtn = document.getElementById('btn-turn-right');
    const hazardBtn = document.getElementById('btn-hazard');
    const bonnetBtn = document.getElementById('btn-bonnet');
    const headlightsBtn = document.getElementById('btn-headlights');
    const cameraBtn = document.getElementById('btn-camera');
    const engineStartBtn = document.getElementById('btn-engine-start');
    const eBrakeBtn = document.getElementById('btn-ebrake');
    const hornPad = document.getElementById('horn-pad');
    const gearBtns = document.querySelectorAll('.gear-btn');

    turnLeftBtn.addEventListener('click', () => stateMachine.toggleLeftIndicator());
    turnRightBtn.addEventListener('click', () => stateMachine.toggleRightIndicator());
    hazardBtn.addEventListener('click', () => stateMachine.toggleHazard());
    bonnetBtn.addEventListener('click', () => stateMachine.toggleBonnet());
    headlightsBtn.addEventListener('click', () => stateMachine.cycleHeadlights());
    cameraBtn.addEventListener('click', () => stateMachine.toggleCamera());
    engineStartBtn.addEventListener('click', () => {
        if (ets2Mode && telemetryClient.isConnected) {
            telemetryClient.sendButtonEvent('ignition_toggle', 'tap');
            haptics.switchToggleClick(true);
        } else {
            stateMachine.toggleEngineStart();
        }
    });
    eBrakeBtn.addEventListener('click', () => stateMachine.toggleEBrake());

    hornPad.addEventListener('pointerdown', (e) => {
        e.stopPropagation();
        stateMachine.pressHorn();
    });
    const stopHornHandler = () => stateMachine.releaseHorn();
    hornPad.addEventListener('pointerup', stopHornHandler);
    hornPad.addEventListener('pointercancel', stopHornHandler);

    gearBtns.forEach(btn => {
        btn.addEventListener('click', () => stateMachine.selectGear(btn.getAttribute('data-gear')));
    });

    function syncBonnetVisibility() {
        bonnetBtn.style.display = ets2Mode ? 'none' : '';
    }
    syncBonnetVisibility();

    stateMachine.subscribe((state) => {
        const useTelemetryTruth = ets2Mode && latestTelemetry?.sdkActive;
        const hudLeft = document.getElementById('hud-turn-left');
        const hudRight = document.getElementById('hud-turn-right');

        const leftActive = useTelemetryTruth
            ? (latestTelemetry.blinkerLeftOn || latestTelemetry.lightsHazard)
            : ((state.hazardActive || state.indicatorState === 'LEFT') && state.blinkOn);
        const rightActive = useTelemetryTruth
            ? (latestTelemetry.blinkerRightOn || latestTelemetry.lightsHazard)
            : ((state.hazardActive || state.indicatorState === 'RIGHT') && state.blinkOn);

        if (hudLeft) hudLeft.classList.toggle('active', Boolean(leftActive));
        if (hudRight) hudRight.classList.toggle('active', Boolean(rightActive));

        turnLeftBtn.classList.toggle('active', useTelemetryTruth ? latestTelemetry.blinkerLeftActive : state.indicatorState === 'LEFT');
        turnRightBtn.classList.toggle('active', useTelemetryTruth ? latestTelemetry.blinkerRightActive : state.indicatorState === 'RIGHT');
        hazardBtn.classList.toggle('active-amber', useTelemetryTruth ? latestTelemetry.lightsHazard : state.hazardActive);

        const hudBonnet = document.getElementById('hud-bonnet');
        const bonnetLabel = document.getElementById('hud-bonnet-status');
        if (!ets2Mode) {
            if (hudBonnet) hudBonnet.classList.toggle('open', state.bonnetOpen);
            if (bonnetLabel) bonnetLabel.textContent = `HOOD: ${state.bonnetOpen ? 'OPEN' : 'CLOSED'}`;
            bonnetBtn.classList.toggle('active-red', state.bonnetOpen);
        }

        const beamLeft = document.getElementById('beam-left');
        const beamRight = document.getElementById('beam-right');
        const lightLabel = document.getElementById('hud-headlight-mode');
        const modes = ['OFF', 'PARKING', 'LOW BEAM', 'HIGH BEAM'];
        const lightLevel = useTelemetryTruth
            ? (latestTelemetry.lightsBeamHigh ? 3 : latestTelemetry.lightsBeamLow ? 2 : latestTelemetry.lightsParking ? 1 : 0)
            : state.headlightMode;
        if (lightLabel) lightLabel.textContent = `LIGHTS: ${modes[lightLevel]}`;

        [beamLeft, beamRight].forEach(b => {
            if (!b) return;
            b.className.baseVal = 'headlight-beam';
            if (lightLevel === 1) b.classList.add('parking');
            else if (lightLevel === 2) b.classList.add('low-beam');
            else if (lightLevel === 3) b.classList.add('high-beam');
        });
        headlightsBtn.classList.toggle('active', lightLevel > 0);
        engineStartBtn.classList.toggle('running', useTelemetryTruth ? latestTelemetry.engineOn : state.engineRunning);
        eBrakeBtn.classList.toggle('active-red', useTelemetryTruth ? latestTelemetry.parkingBrake : state.eBrake);

        gearBtns.forEach(b => b.classList.toggle('active', b.getAttribute('data-gear') === state.gear));

        const gearMap = { P: 0, R: 1, N: 2, D: 3 };
        network.updateTelemetry({
            gear: gearMap[state.gear] || 0,
            handbrake: state.eBrake,
            headlights: state.headlightMode,
            camera: state.cameraToggle,
            turnLeft: state.indicatorState === 'LEFT',
            turnRight: state.indicatorState === 'RIGHT',
            hazard: state.hazardActive,
            bonnet: ets2Mode ? false : state.bonnetOpen,
            horn: state.hornActive
        });
    });

    // 5. Build ETS2 Button Box Grid (>= 64px targets)
    const bboxContainer = document.getElementById('bbox-container');
    const buttonElements = new Map();

    for (const group of ETS2_BUTTON_GROUPS) {
        const section = document.createElement('div');
        const title = document.createElement('div');
        title.className = 'bbox-group-title';
        title.textContent = group.title;
        const grid = document.createElement('div');
        grid.className = 'bbox-grid';

        for (const btn of group.buttons) {
            const el = document.createElement('button');
            el.className = 'bbox-btn';
            el.dataset.buttonId = btn.id;
            el.innerHTML = `<span class="bbox-icon">${btn.icon}</span><span class="bbox-label">${btn.label}</span>`;

            el.addEventListener('pointerdown', (e) => {
                e.preventDefault();
                buttonBoxMgr.handlePress(btn, latestTelemetry);
            });
            const release = () => buttonBoxMgr.handleRelease(btn);
            el.addEventListener('pointerup', release);
            el.addEventListener('pointercancel', release);
            el.addEventListener('pointerleave', release);

            el.addEventListener('click', () => {
                const res = buttonBoxMgr.handleClick(btn, latestTelemetry);
                if (res?.blocked) {
                    const banner = document.getElementById('ets2-offline-banner');
                    if (banner) {
                        banner.textContent = res.reason;
                        banner.classList.add('visible');
                    }
                }
                scheduleTelemetryRender();
            });

            buttonElements.set(btn.id, { btn, el });
            grid.appendChild(el);
        }

        section.appendChild(title);
        section.appendChild(grid);
        bboxContainer.appendChild(section);
    }

    // 6. Render ETS2 Telemetry Across Cluster, Job & Nav, Button Box & Shared HUD
    function renderTelemetry(t) {
        const sdkLive = Boolean(t?.sdkActive);
        const paused = Boolean(t?.paused);

        const banner = document.getElementById('ets2-offline-banner');
        const panelCluster = document.getElementById('panel-cluster');
        const panelJob = document.getElementById('panel-job');
        const hudStatus = document.getElementById('hud-bonnet-status');

        panelCluster.classList.toggle('offline-dim', !sdkLive);
        panelJob.classList.toggle('offline-dim', !sdkLive);

        if (!sdkLive) {
            banner.textContent = telemetryClient.isConnected
                ? 'ETS2 not detected — waiting for game / SDK active'
                : 'Telemetry disconnected (:53537) — check PC companion';
            banner.classList.add('visible');
            if (ets2Mode && hudStatus) hudStatus.textContent = 'ETS2: OFFLINE';
        } else if (paused) {
            banner.textContent = 'ETS2 PAUSED';
            banner.classList.add('visible');
            if (ets2Mode && hudStatus) hudStatus.textContent = 'ETS2: PAUSED';
        } else {
            banner.classList.remove('visible');
            const dispSpd = speedUnit === 'mph' ? Math.round(t.speedMph) : Math.round(t.speedKmh);
            if (ets2Mode && hudStatus) hudStatus.textContent = `${dispSpd} ${speedUnit.toUpperCase()} • ${t.gearLabel}`;
        }

        // Cluster Speed & RPM arcs
        const speedVal = speedUnit === 'mph' ? t.speedMph : t.speedKmh;
        const maxSpeed = speedUnit === 'mph' ? 90 : 140;
        const speedRatio = sdkLive ? Math.min(1, Math.max(0, speedVal / maxSpeed)) : 0;
        document.getElementById('dial-speed-fill').style.strokeDashoffset = (DIAL_CIRCUMFERENCE - speedRatio * DIAL_ARC).toFixed(1);
        document.getElementById('cluster-speed-val').textContent = sdkLive ? String(Math.round(speedVal)) : '0';
        document.getElementById('cluster-speed-unit').textContent = speedUnit.toUpperCase();
        document.getElementById('cluster-speed-limit').textContent = sdkLive && t.speedLimitKmh > 0
            ? `LIMIT: ${Math.round(speedUnit === 'mph' ? t.speedLimitKmh * 0.621371 : t.speedLimitKmh)}`
            : 'LIMIT: --';
        document.getElementById('cluster-cruise-target').textContent = sdkLive && t.cruiseControlOn
            ? `CRUISE: ${Math.round(speedUnit === 'mph' ? t.cruiseControlKmh * 0.621371 : t.cruiseControlKmh)}`
            : 'CRUISE: OFF';

        const rpmMax = Math.max(1500, t.rpmMax || 2500);
        const rpmRatio = sdkLive ? Math.min(1, Math.max(0, t.rpm / rpmMax)) : 0;
        const rpmFill = document.getElementById('dial-rpm-fill');
        rpmFill.style.strokeDashoffset = (DIAL_CIRCUMFERENCE - rpmRatio * DIAL_ARC).toFixed(1);
        rpmFill.classList.toggle('redline', sdkLive && t.rpmRedline);
        document.getElementById('cluster-rpm-val').textContent = sdkLive ? String(Math.round(t.rpm)) : '0';

        document.getElementById('cluster-gear-val').textContent = sdkLive ? (t.gearLabel || 'N') : '--';
        document.getElementById('cluster-range-val').textContent = sdkLive ? (t.rangeText || '') : 'OFFLINE';
        document.getElementById('cluster-elec-state').textContent = `ELEC: ${sdkLive && t.electricOn ? 'ON' : 'OFF'}`;
        document.getElementById('cluster-eng-state').textContent = `ENG: ${sdkLive && t.engineOn ? 'RUN' : 'OFF'}`;

        // Telltales
        setTelltale('tt-left', sdkLive && t.blinkerLeftOn, 'on-green');
        setTelltale('tt-right', sdkLive && t.blinkerRightOn, 'on-green');
        setTelltale('tt-park', sdkLive && t.lightsParking, 'on-green');
        setTelltale('tt-low', sdkLive && t.lightsBeamLow, 'on-green');
        setTelltale('tt-high', sdkLive && t.lightsBeamHigh, 'on-cyan');
        setTelltale('tt-beacon', sdkLive && t.lightsBeacon, 'on-amber');
        setTelltale('tt-ebrk', sdkLive && t.parkingBrake, 'on-red');
        const retEl = document.getElementById('tt-retarder');
        if (retEl) retEl.textContent = `RET ${sdkLive ? (t.retarderLevel || 0) : 0}`;
        setTelltale('tt-retarder', sdkLive && (t.retarderLevel || 0) > 0, 'on-amber');
        setTelltale('tt-diff', sdkLive && t.differentialLock, 'on-amber');
        setTelltale('tt-axle', sdkLive && (t.liftAxle || t.trailerLiftAxle), 'on-amber');
        setTelltale('tt-wiper', sdkLive && t.wipersOn, 'on-cyan');
        setTelltale('tt-trailer', sdkLive && t.trailerAttached, 'on-green');

        // Vitals
        document.getElementById('vital-fuel').textContent = sdkLive ? `${Math.round(t.fuelLiters)}L (${Math.round(t.fuelPercent)}%) • ${Math.round(t.fuelRangeKm)}km` : '--';
        document.getElementById('tile-fuel').classList.toggle('warn', sdkLive && t.fuelWarning);
        document.getElementById('vital-air').textContent = sdkLive ? `${Math.round(t.airPressurePsi)} PSI` : '--';
        document.getElementById('tile-air').classList.toggle('warn', sdkLive && (t.airPressureWarning || t.airPressureEmergency));
        document.getElementById('vital-oil').textContent = sdkLive ? `${Math.round(t.oilPressurePsi)} / ${Math.round(t.oilTempC)}°` : '--';
        document.getElementById('tile-oil').classList.toggle('warn', sdkLive && t.oilPressureWarning);
        document.getElementById('vital-water').textContent = sdkLive ? `${Math.round(t.waterTempC)}°C` : '--';
        document.getElementById('tile-water').classList.toggle('warn', sdkLive && t.waterTempWarning);
        document.getElementById('vital-batt').textContent = sdkLive ? `${t.batteryVoltage.toFixed(1)} V` : '--';
        document.getElementById('tile-batt').classList.toggle('warn', sdkLive && t.batteryWarning);
        document.getElementById('vital-adblue').textContent = sdkLive ? `${Math.round(t.adBlueLiters)} L` : '--';
        document.getElementById('tile-adblue').classList.toggle('warn', sdkLive && t.adBlueWarning);

        // Job & Nav
        document.getElementById('job-cargo').textContent = sdkLive && t.jobActive ? t.cargoName : 'No Active Job';
        document.getElementById('job-route').textContent = sdkLive && t.jobActive
            ? `${t.sourceCity} (${t.sourceCompany}) → ${t.destCity} (${t.destCompany})`
            : '-- → --';
        document.getElementById('job-mass').textContent = sdkLive && t.jobActive ? `${(t.cargoMassKg / 1000).toFixed(1)} t` : '--';
        document.getElementById('job-dist').textContent = sdkLive && t.jobActive ? `${Math.round(t.navDistanceKm)} km` : '--';
        document.getElementById('job-eta').textContent = sdkLive && t.jobActive ? formatDurationMinutes(t.navEtaMinutes) : '--';
        document.getElementById('job-rest').textContent = sdkLive ? formatDurationMinutes(t.nextRestStopMinutes) : '--';
        document.getElementById('job-clock').textContent = sdkLive ? formatMinutesAsClock(t.gameTimeMinutes) : '--:--';
        document.getElementById('job-pause-state').textContent = sdkLive
            ? (paused ? 'Game Status: PAUSED' : `Game Status: LIVE (${t.gameName})`)
            : 'Telemetry Status: Disconnected / Waiting for SDK';

        updateWearBar('wear-truck-pct', 'wear-truck-bar', sdkLive ? t.truckWearMaxPct : 0);
        updateWearBar('wear-trailer-pct', 'wear-trailer-bar', sdkLive ? t.trailerWearPct : 0);

        // Button Box LEDs driven by telemetry truth
        const nowMs = Date.now();
        for (const [id, { btn, el }] of buttonElements) {
            const active = sdkLive && (btn.telemetryCheck ? btn.telemetryCheck(t) : (btn.telemetryKey ? Boolean(t[btn.telemetryKey]) : false));
            el.classList.remove('led-green', 'led-amber', 'led-red');
            if (active) {
                el.classList.add(btn.warnColor === 'red' ? 'led-red' : btn.warnColor === 'amber' ? 'led-amber' : 'led-green');
            }
            el.classList.toggle('pending', buttonBoxMgr.isPending(id, t, nowMs));
            el.classList.toggle('confirm-armed', buttonBoxMgr.isConfirmArmed(id, nowMs));
        }

        // Keep Driving view indicators/E-brake synced to telemetry truth if active
        if (ets2Mode && sdkLive) {
            turnLeftBtn.classList.toggle('active', t.blinkerLeftActive);
            turnRightBtn.classList.toggle('active', t.blinkerRightActive);
            hazardBtn.classList.toggle('active-amber', t.lightsHazard);
            eBrakeBtn.classList.toggle('active-red', t.parkingBrake);
            engineStartBtn.classList.toggle('running', t.engineOn);
        }
    }

    function setTelltale(id, active, cls) {
        const el = document.getElementById(id);
        if (!el) return;
        el.classList.remove('on-green', 'on-amber', 'on-red', 'on-cyan');
        if (active) el.classList.add(cls);
    }

    function updateWearBar(pctId, barId, pct) {
        const clamped = Math.min(100, Math.max(0, pct || 0));
        document.getElementById(pctId).textContent = `${clamped.toFixed(1)}%`;
        const bar = document.getElementById(barId);
        bar.style.width = `${clamped}%`;
        bar.classList.remove('amber', 'red');
        const sev = evaluateWearSeverity(clamped, amberWear, redWear);
        if (sev !== 'ok') bar.classList.add(sev);
    }

    // 7. View Switcher Tabs
    const chassis = document.querySelector('.cockpit-chassis');
    const viewTabs = document.querySelectorAll('.view-tab-btn');
    const panels = {
        dash: document.getElementById('panel-dash'),
        cluster: document.getElementById('panel-cluster'),
        job: document.getElementById('panel-job'),
        buttonbox: document.getElementById('panel-buttonbox')
    };

    // 7b. Modular Dashboard Editor, Hybrid Overlay & Share Modal
    const commandQueue = new CommandQueue(telemetryClient, haptics);
    const layoutStore = new LayoutStore(STARTER_TEMPLATES[0]);
    const hybridLayoutStore = new LayoutStore(HYBRID_DRIVING_OVERLAY_TEMPLATE, { useIndexedDb: false });
    const reservedZones = () => Array.from(document.querySelectorAll('[data-reserved-zone="true"]'));

    const canvasEditor = new CanvasEditor({
        rootEl: document.getElementById('dash-canvas-root'),
        layoutStore,
        telemetryStore,
        unitStore,
        commandQueue,
        registry: defaultWidgetRegistry,
        reservedZoneProvider: reservedZones
    });

    new CanvasEditor({
        rootEl: document.getElementById('hybrid-overlay-host'),
        layoutStore: hybridLayoutStore,
        telemetryStore,
        unitStore,
        commandQueue,
        registry: defaultWidgetRegistry,
        reservedZoneProvider: reservedZones
    });

    new StyleInspector(
        document.getElementById('dash-inspector'),
        layoutStore,
        defaultWidgetRegistry
    );

    const dashTemplateSelect = document.getElementById('dash-template-select');
    const dashPageTabs = document.getElementById('dash-page-tabs');
    const dashEditToggle = document.getElementById('dash-edit-toggle');
    const dashUndoBtn = document.getElementById('dash-undo');
    const dashRedoBtn = document.getElementById('dash-redo');

    layoutStore.subscribe((snap) => {
        dashEditToggle.textContent = snap.editMode ? 'EDITING (LOCK)' : 'RUN MODE';
        dashEditToggle.classList.toggle('active', snap.editMode);
        dashUndoBtn.disabled = !snap.canUndo;
        dashRedoBtn.disabled = !snap.canRedo;
        dashPageTabs.innerHTML = '';
        snap.profile.pages.forEach((p, idx) => {
            const tab = document.createElement('button');
            tab.className = `cal-pill ${idx === snap.activePageIndex ? 'active' : ''}`;
            tab.style.cssText = 'flex:0 0 auto;padding:5px 10px;';
            tab.textContent = p.name;
            tab.addEventListener('click', () => layoutStore.setActivePage(idx));
            dashPageTabs.appendChild(tab);
        });
    });

    dashTemplateSelect.addEventListener('change', () => {
        const tmpl = getStarterTemplateById(dashTemplateSelect.value);
        layoutStore.loadValidatedProfile(tmpl);
    });
    document.getElementById('dash-add-page').addEventListener('click', () => {
        layoutStore.addPage(`Page ${layoutStore.profile.pages.length + 1}`);
    });
    dashEditToggle.addEventListener('click', () => layoutStore.setEditMode(!layoutStore.editMode));
    dashUndoBtn.addEventListener('click', () => layoutStore.undo());
    dashRedoBtn.addEventListener('click', () => layoutStore.redo());
    document.getElementById('dash-reset-page').addEventListener('click', () => {
        const tmpl = getStarterTemplateById(layoutStore.profile.id);
        layoutStore.resetCurrentPage(tmpl);
    });

    // Restore persisted profile from IndexedDB or short-link ?dash=<id>
    const dashParam = new URLSearchParams(window.location.search).get('dash');
    if (dashParam) {
        fetchShortLink(`/api/dash/${encodeURIComponent(dashParam)}`, {
            allowedWidgetTypes: defaultWidgetRegistry.typesSet()
        }).then((res) => {
            if (res.ok && res.profile) layoutStore.loadValidatedProfile(res.profile);
        }).catch(() => {});
    } else {
        layoutStore.restoreActive();
    }

    // Share / Import Modal
    const shareModal = document.getElementById('share-modal');
    const sharePreview = document.getElementById('share-qr-preview');
    const shareStatus = document.getElementById('share-status');
    const qrAssembler = new QrChunkAssembler({ allowedWidgetTypes: defaultWidgetRegistry.typesSet() });

    document.getElementById('dash-share-btn').addEventListener('click', () => {
        sharePreview.innerHTML = '';
        shareStatus.textContent = '';
        shareModal.classList.add('open');
    });
    document.getElementById('btn-close-share').addEventListener('click', () => shareModal.classList.remove('open'));
    document.getElementById('share-export-file').addEventListener('click', () => {
        downloadApexDashFile(layoutStore.profile);
        shareStatus.textContent = `Exported ${layoutStore.profile.id}.apexdash`;
    });
    document.getElementById('share-import-file').addEventListener('change', async (e) => {
        const file = e.target.files?.[0];
        if (!file) return;
        const text = await file.text();
        const res = layoutStore.loadValidatedProfile(text, { allowedWidgetTypes: defaultWidgetRegistry.typesSet() });
        shareStatus.textContent = res.ok
            ? `Imported '${res.profile.name}' successfully.`
            : `Rejected unsafe/invalid layout: ${res.errors.join('; ')}`;
    });
    document.getElementById('share-gen-qr').addEventListener('click', async () => {
        sharePreview.innerHTML = '';
        const chunks = encodeQrChunks(layoutStore.profile);
        shareStatus.textContent = chunks.length === 1 ? 'Generated single QR.' : `Generated ${chunks.length} QR chunks.`;
        for (let i = 0; i < chunks.length; i++) {
            const url = await renderQrToDataUrl(chunks[i]);
            const img = document.createElement('img');
            img.src = url;
            img.style.cssText = 'width:180px;height:180px;border-radius:8px;';
            sharePreview.appendChild(img);
        }
    });
    document.getElementById('share-short-link').addEventListener('click', async () => {
        sharePreview.innerHTML = '';
        try {
            const host = hostInput.value.trim() || window.location.hostname || '127.0.0.1';
            const res = await publishShortLink(layoutStore.profile, `http://${host}:5173`);
            const shareUrl = `http://${host}:5173/?dash=${res.id}`;
            const qr = await renderQrToDataUrl(shareUrl);
            const img = document.createElement('img');
            img.src = qr;
            img.style.cssText = 'width:200px;height:200px;border-radius:8px;';
            sharePreview.appendChild(img);
            shareStatus.textContent = `Short link ready: ${shareUrl}`;
        } catch (err) {
            shareStatus.textContent = `Short-link error: ${err.message}`;
        }
    });
    document.getElementById('share-paste-btn').addEventListener('click', async () => {
        const raw = document.getElementById('share-paste-input').value;
        const out = await qrAssembler.ingestString(raw);
        if (!out.complete) {
            shareStatus.textContent = `Chunk ${out.received}/${out.total} received. Paste remaining chunks.`;
            return;
        }
        if (out.result?.ok && out.result.profile) {
            layoutStore.loadValidatedProfile(out.result.profile, { allowedWidgetTypes: defaultWidgetRegistry.typesSet() });
            shareStatus.textContent = `Imported '${out.result.profile.name}'.`;
        } else {
            shareStatus.textContent = `Import blocked: ${(out.result?.errors || ['Invalid']).join('; ')}`;
        }
    });

    viewTabs.forEach(tab => {
        tab.addEventListener('click', () => {
            currentView = tab.dataset.view;
            viewTabs.forEach(t => t.classList.toggle('active', t === tab));
            const isDriving = currentView === 'driving';
            chassis.classList.toggle('ets2-view-mode', !isDriving);
            Object.entries(panels).forEach(([k, p]) => p.classList.toggle('active', k === currentView));
            haptics.switchToggleClick(true);
        });
    });

    // 8. Emergency Release All Button
    document.getElementById('btn-release-all-top').addEventListener('click', () => {
        buttonBoxMgr.releaseAllActive();
        commandQueue.releaseAll();
        stateMachine.releaseHorn();
        telemetryClient.sendReleaseAll();
        haptics.mechanicalLatchClick();
    });

    // 9. Calibration & Settings Drawer
    const calDrawer = document.getElementById('calibration-drawer');
    document.getElementById('btn-open-cal').addEventListener('click', () => calDrawer.classList.add('open'));
    document.getElementById('btn-close-cal').addEventListener('click', () => calDrawer.classList.remove('open'));

    const lockPills = document.querySelectorAll('.cal-pill[data-lock]');
    lockPills.forEach(pill => {
        pill.addEventListener('click', () => {
            lockPills.forEach(p => p.classList.remove('active'));
            pill.classList.add('active');
            const deg = parseInt(pill.getAttribute('data-lock'), 10);
            steering.setLockLimit(deg);
            document.getElementById('lock-display-label').textContent = `±${deg}°`;
            haptics.switchToggleClick(true);
        });
    });

    document.getElementById('test-haptic-tick').addEventListener('click', () => haptics.steeringTick());
    document.getElementById('test-haptic-notch').addEventListener('click', () => haptics.steeringCenterNotch());
    document.getElementById('test-haptic-thud').addEventListener('click', () => haptics.steeringLockThud());
    document.getElementById('test-haptic-relay').addEventListener('click', () => haptics.relayTick(true));
    document.getElementById('test-haptic-latch').addEventListener('click', () => haptics.mechanicalLatchClick());
    document.getElementById('test-haptic-abs').addEventListener('click', () => haptics.absPulse());

    document.getElementById('btn-reconnect-host').addEventListener('click', () => {
        const host = hostInput.value.trim() || window.location.hostname || '127.0.0.1';
        localStorage.setItem('apex_pc_host', host);
        network.setHost(host, 53536);
        telemetryClient.setHost(host, 53537);
        haptics.switchToggleClick(true);
    });

    const unitKmhBtn = document.getElementById('unit-kmh');
    const unitMphBtn = document.getElementById('unit-mph');
    const unitTempBtn = document.getElementById('unit-temp-btn');
    const unitPressBtn = document.getElementById('unit-press-btn');
    const unitVolBtn = document.getElementById('unit-vol-btn');
    const unitMassBtn = document.getElementById('unit-mass-btn');

    unitStore.subscribe((u) => {
        speedUnit = u.speed;
        unitKmhBtn.classList.toggle('active', u.speed === 'kmh');
        unitMphBtn.classList.toggle('active', u.speed === 'mph');
        unitTempBtn.textContent = `Temp: ${u.temp === 'K' ? 'K' : '°' + u.temp}`;
        unitPressBtn.textContent = `Press: ${u.pressure}`;
        unitVolBtn.textContent = `Vol: ${u.volume}`;
        unitMassBtn.textContent = `Mass: ${u.mass}`;
        scheduleTelemetryRender();
    });

    unitKmhBtn.addEventListener('click', () => unitStore.setUnit('speed', 'kmh'));
    unitMphBtn.addEventListener('click', () => unitStore.setUnit('speed', 'mph'));
    unitTempBtn.addEventListener('click', () => unitStore.cycleUnit('temp'));
    unitPressBtn.addEventListener('click', () => unitStore.cycleUnit('pressure'));
    unitVolBtn.addEventListener('click', () => unitStore.cycleUnit('volume'));
    unitMassBtn.addEventListener('click', () => unitStore.cycleUnit('mass'));

    let hybridEnabled = localStorage.getItem('apex_hybrid_overlay') === 'true';
    const switchZone = document.getElementById('switch-zone');
    const hybridBtn = document.getElementById('btn-hybrid-toggle');
    const syncHybrid = () => {
        switchZone.classList.toggle('hybrid-active', hybridEnabled);
        hybridBtn.classList.toggle('active', hybridEnabled);
        hybridBtn.textContent = `Hybrid Center Overlay (in DRIVE view): ${hybridEnabled ? 'ON' : 'OFF'}`;
    };
    syncHybrid();
    hybridBtn.addEventListener('click', () => {
        hybridEnabled = !hybridEnabled;
        localStorage.setItem('apex_hybrid_overlay', String(hybridEnabled));
        syncHybrid();
    });

    const amberInput = document.getElementById('wear-amber-input');
    const redInput = document.getElementById('wear-red-input');
    amberInput.value = amberWear;
    redInput.value = redWear;
    amberInput.addEventListener('change', () => { amberWear = Number(amberInput.value) || 50; localStorage.setItem('apex_wear_amber', amberWear); scheduleTelemetryRender(); });
    redInput.addEventListener('change', () => { redWear = Number(redInput.value) || 80; localStorage.setItem('apex_wear_red', redWear); scheduleTelemetryRender(); });

    const ets2ModeBtn = document.getElementById('btn-ets2-mode-toggle');
    const syncEts2ModeBtn = () => {
        ets2ModeBtn.classList.toggle('active', ets2Mode);
        ets2ModeBtn.textContent = ets2Mode
            ? 'ETS2 Mode: Sync Telemetry & Hide Bonnet'
            : 'Standard Mode: Local LEDs & Bonnet Shown';
        syncBonnetVisibility();
    };
    syncEts2ModeBtn();
    ets2ModeBtn.addEventListener('click', () => {
        ets2Mode = !ets2Mode;
        localStorage.setItem('apex_ets2_mode', String(ets2Mode));
        syncEts2ModeBtn();
        scheduleTelemetryRender();
    });

    document.getElementById('btn-fullscreen').addEventListener('click', () => {
        if (!document.fullscreenElement) {
            document.documentElement.requestFullscreen().catch(() => {});
        } else {
            document.exitFullscreen().catch(() => {});
        }
    });
});
