/**
 * ApexDrive :53537 Telemetry & Button Box WebSocket Client
 * - Receives 30 Hz delta-compressed JSON telemetry + 1 Hz full snapshots
 * - Sends CRC32-authenticated button events (press | release | tap | toggle)
 * - Tracks pending ACKs and enforces idempotent seq + sessionId reuse
 */

const CRC32_TABLE = new Uint32Array(256);
for (let i = 0; i < 256; i++) {
    let c = i;
    for (let k = 0; k < 8; k++) {
        c = ((c & 1) ? (0xEDB88320 ^ (c >>> 1)) : (c >>> 1));
    }
    CRC32_TABLE[i] = c >>> 0;
}

const utf8Encoder = new TextEncoder();

export function computeStringCRC32(str) {
    const bytes = utf8Encoder.encode(str);
    let crc = 0xFFFFFFFF;
    for (let i = 0; i < bytes.length; i++) {
        crc = (crc >>> 8) ^ CRC32_TABLE[(crc ^ bytes[i]) & 0xFF];
    }
    return (crc ^ 0xFFFFFFFF) >>> 0;
}

export function createDefaultTelemetry() {
    return {
        sdkActive: false,
        paused: false,
        gameName: 'ETS2',
        gameTimeMinutes: 0,
        nextRestStopMinutes: 0,
        speedMps: 0,
        speedKmh: 0,
        speedMph: 0,
        speedLimitKmh: 0,
        rpm: 0,
        rpmMax: 2500,
        rpmRedline: false,
        gear: 0,
        gearRaw: 0,
        gearLabel: 'N',
        rangeText: 'NEUT',
        cruiseControlOn: false,
        cruiseControlKmh: 0,
        fuelLiters: 0,
        fuelCapacity: 600,
        fuelPercent: 0,
        fuelRangeKm: 0,
        fuelAvgConsumptionLPerKm: 0,
        fuelWarning: false,
        airPressurePsi: 0,
        airPressureWarning: false,
        airPressureEmergency: false,
        oilPressurePsi: 0,
        oilPressureWarning: false,
        oilTempC: 0,
        waterTempC: 0,
        waterTempWarning: false,
        batteryVoltage: 0,
        batteryWarning: false,
        adBlueLiters: 0,
        adBlueCapacity: 60,
        adBlueWarning: false,
        parkingBrake: false,
        motorBrake: false,
        retarderLevel: 0,
        electricOn: false,
        engineOn: false,
        blinkerLeftActive: false,
        blinkerRightActive: false,
        blinkerLeftOn: false,
        blinkerRightOn: false,
        lightsHazard: false,
        lightsParking: false,
        lightsBeamLow: false,
        lightsBeamHigh: false,
        lightsBeacon: false,
        differentialLock: false,
        liftAxle: false,
        trailerLiftAxle: false,
        wipersOn: false,
        windowsExposed: false,
        trailerAttached: false,
        jobActive: false,
        cargoName: '',
        cargoMassKg: 0,
        sourceCity: '',
        sourceCompany: '',
        destCity: '',
        destCompany: '',
        navDistanceKm: 0,
        navEtaMinutes: 0,
        truckWearMaxPct: 0,
        trailerWearPct: 0
    };
}

export class TelemetryClient {
    constructor(options = {}) {
        this.host = options.host || (typeof window !== 'undefined' ? window.location.hostname : '127.0.0.1') || '127.0.0.1';
        this.port = options.port || 53537;
        this.sessionId = options.sessionId ? String(options.sessionId) : String(Math.floor(Math.random() * 1000000) + 1);
        this.seq = 0;
        this.ws = null;
        this.isConnected = false;
        this.telemetry = createDefaultTelemetry();
        this.pendingSeqs = new Map();
        this.lastAck = null;

        this.onTelemetryUpdated = options.onTelemetryUpdated || (() => {});
        this.onStatusChanged = options.onStatusChanged || (() => {});
        this.onButtonAck = options.onButtonAck || (() => {});

        if (options.autoConnect !== false && typeof WebSocket !== 'undefined') {
            this.connect();
        }
    }

    setHost(newHost, newPort = 53537) {
        if (this.host !== newHost || this.port !== newPort) {
            this.host = newHost;
            this.port = newPort;
            this.reconnect();
        }
    }

    setSessionId(sessionId) {
        this.sessionId = String(sessionId);
    }

    connect() {
        const url = `ws://${this.host}:${this.port}`;
        try {
            this.ws = new WebSocket(url);
            this.ws.onopen = () => {
                this.isConnected = true;
                this.onStatusChanged({ connected: true, host: this.host, port: this.port });
            };
            this.ws.onmessage = (event) => {
                if (typeof event.data === 'string') {
                    this.handleMessage(event.data);
                }
            };
            this.ws.onerror = () => {
                this.isConnected = false;
                this.onStatusChanged({ connected: false, host: this.host, port: this.port });
            };
            this.ws.onclose = () => {
                this.isConnected = false;
                this.telemetry.sdkActive = false;
                this.onStatusChanged({ connected: false, host: this.host, port: this.port });
                this.onTelemetryUpdated(this.telemetry);
                setTimeout(() => {
                    if (!this.isConnected) this.connect();
                }, 2000);
            };
        } catch (e) {
            this.isConnected = false;
        }
    }

    reconnect() {
        if (this.ws) {
            try { this.ws.close(); } catch {}
        } else {
            this.connect();
        }
    }

    handleMessage(rawJson) {
        let msg;
        try {
            msg = JSON.parse(rawJson);
        } catch {
            return;
        }
        if (!msg || msg.v !== 1) return;

        if (msg.type === 'telemetry' && msg.data && typeof msg.data === 'object') {
            if (msg.mode === 'snapshot') {
                this.telemetry = { ...createDefaultTelemetry(), ...msg.data };
            } else {
                Object.assign(this.telemetry, msg.data);
            }
            this.onTelemetryUpdated(this.telemetry);
        } else if (msg.type === 'btn_ack') {
            this.pendingSeqs.delete(msg.seq);
            this.lastAck = msg;
            this.onButtonAck(msg);
        }
    }

    buildButtonFrame(buttonId, action) {
        this.seq += 1;
        const seq = this.seq;
        const canonical = `1|btn|${this.sessionId}|${seq}|${buttonId}|${action}`;
        return {
            v: 1,
            type: 'btn',
            sessionId: this.sessionId,
            seq,
            buttonId,
            action,
            ts: Date.now(),
            crc32: computeStringCRC32(canonical)
        };
    }

    buildReleaseAllFrame() {
        this.seq += 1;
        const seq = this.seq;
        const canonical = `1|release_all|${this.sessionId}|${seq}||`;
        return {
            v: 1,
            type: 'release_all',
            sessionId: this.sessionId,
            seq,
            ts: Date.now(),
            crc32: computeStringCRC32(canonical)
        };
    }

    sendButtonEvent(buttonId, action = 'tap') {
        const frame = this.buildButtonFrame(buttonId, action);
        if (!this.ws || this.ws.readyState !== WebSocket.OPEN) {
            return { sent: false, frame };
        }
        this.pendingSeqs.set(frame.seq, { buttonId, action, sentAt: Date.now() });
        this.ws.send(JSON.stringify(frame));
        return { sent: true, frame };
    }

    sendReleaseAll() {
        const frame = this.buildReleaseAllFrame();
        if (this.ws && this.ws.readyState === WebSocket.OPEN) {
            this.ws.send(JSON.stringify(frame));
            return { sent: true, frame };
        }
        return { sent: false, frame };
    }
}
