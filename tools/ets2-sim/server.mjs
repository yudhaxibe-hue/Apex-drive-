#!/usr/bin/env node
/**
 * Cross-platform Fake-ETS2 Simulator & WebSocket Test Server (:53536 APEX + :53537 Telemetry/ButtonBox)
 * Zero external dependencies — runs on macOS, Linux, or Windows with Node 20+.
 */
import http from 'node:http';
import crypto from 'node:crypto';
import { computeStringCRC32, createDefaultTelemetry } from '../../web/js/telemetry-client.js';

const WS_GUID = '258EAFA5-E914-47DA-95CA-C5AB0DC85B11';

function createWsServer(port, onMessage, onConnect) {
    const clients = new Set();
    const server = http.createServer((req, res) => {
        res.writeHead(400);
        res.end('WebSocket endpoint');
    });

    server.on('upgrade', (req, socket) => {
        const key = req.headers['sec-websocket-key'];
        if (!key) { socket.destroy(); return; }
        const accept = crypto.createHash('sha1').update(key + WS_GUID).digest('base64');
        socket.write(
            'HTTP/1.1 101 Switching Protocols\r\n' +
            'Upgrade: websocket\r\n' +
            'Connection: Upgrade\r\n' +
            `Sec-WebSocket-Accept: ${accept}\r\n\r\n`
        );
        clients.add(socket);
        onConnect?.(socket);

        let buf = Buffer.alloc(0);
        socket.on('data', (chunk) => {
            buf = Buffer.concat([buf, chunk]);
            while (buf.length >= 2) {
                const opcode = buf[0] & 0x0f;
                const masked = (buf[1] & 0x80) !== 0;
                let len = buf[1] & 0x7f;
                let offset = 2;
                if (len === 126) {
                    if (buf.length < 4) return;
                    len = buf.readUInt16BE(2);
                    offset = 4;
                } else if (len === 127) {
                    if (buf.length < 10) return;
                    len = Number(buf.readBigUInt64BE(2));
                    offset = 10;
                }
                const maskLen = masked ? 4 : 0;
                if (buf.length < offset + maskLen + len) return;

                let payload = buf.subarray(offset + maskLen, offset + maskLen + len);
                if (masked) {
                    const mask = buf.subarray(offset, offset + 4);
                    payload = Buffer.from(payload);
                    for (let i = 0; i < payload.length; i++) payload[i] ^= mask[i % 4];
                }
                buf = buf.subarray(offset + maskLen + len);

                if (opcode === 0x8) {
                    socket.end();
                    clients.delete(socket);
                    return;
                }
                if (opcode === 0x9) {
                    sendWsFrame(socket, payload, 0xA);
                    continue;
                }
                if (opcode === 0x1 || opcode === 0x2) {
                    onMessage(socket, opcode, payload);
                }
            }
        });
        socket.on('close', () => clients.delete(socket));
        socket.on('error', () => clients.delete(socket));
    });

    server.listen(port, '0.0.0.0');
    return { server, clients };
}

function sendWsFrame(socket, data, opcode = 0x1) {
    if (socket.destroyed) return;
    const payload = Buffer.isBuffer(data) ? data : Buffer.from(data, 'utf8');
    const header = payload.length < 126
        ? Buffer.from([0x80 | opcode, payload.length])
        : Buffer.from([0x80 | opcode, 126, (payload.length >> 8) & 0xff, payload.length & 0xff]);
    try { socket.write(Buffer.concat([header, payload])); } catch {}
}

// Simulator state
const simState = {
    ...createDefaultTelemetry(),
    sdkActive: true,
    electricOn: true,
    engineOn: true,
    lightsParking: true,
    lightsBeamLow: true,
    cruiseControlOn: true,
    cruiseControlKmh: 80,
    trailerAttached: true,
    jobActive: true,
    cargoName: 'Medical Vaccines',
    cargoMassKg: 14200,
    sourceCity: 'Rotterdam',
    sourceCompany: 'Tradeaux',
    destCity: 'Berlin',
    destCompany: 'EuroGoodies',
    navDistanceKm: 342,
    navEtaMinutes: 285,
    nextRestStopMinutes: 410,
    gameTimeMinutes: 865,
    fuelLiters: 520,
    fuelCapacity: 600,
    adBlueLiters: 46,
    adBlueCapacity: 60,
    airPressurePsi: 118.4,
    oilPressurePsi: 58.2,
    oilTempC: 88.5,
    waterTempC: 84,
    batteryVoltage: 28.2,
    truckWearMaxPct: 12.4,
    trailerWearPct: 3.2
};

let activeSessionId = null;
let lastButtonSeq = 0;
let telemetrySeq = 0;
let prevTelemetry = null;
let frameTick = 0;
let elapsed = 0;

// :53536 Driving APEX WS
createWsServer(53536, (socket, _opcode, buf) => {
    if (buf.length !== 56 || buf.readUInt32BE(0) !== 0x41504558) return;
    activeSessionId = buf.readBigUInt64BE(8).toString();
    const ts = buf.readBigUInt64BE(24);
    const ack = Buffer.alloc(12);
    ack.writeUInt32BE(0x41434B31, 0);
    ack.writeBigUInt64BE(ts, 4);
    sendWsFrame(socket, ack, 0x2);
});

// :53537 Telemetry + Button Box WS
const telemetryServer = createWsServer(53537, (socket, _opcode, buf) => {
    let msg;
    try { msg = JSON.parse(buf.toString('utf8')); } catch { return; }
    if (!msg || msg.v !== 1) return;

    const canonical = `1|${msg.type}|${msg.sessionId}|${msg.seq}|${msg.buttonId || ''}|${msg.action || ''}`;
    if (computeStringCRC32(canonical) !== msg.crc32) {
        sendWsFrame(socket, JSON.stringify({ v: 1, type: 'btn_ack', sessionId: String(msg.sessionId), seq: msg.seq, buttonId: msg.buttonId || '', status: 'invalid', reason: 'Bad CRC32' }));
        return;
    }
    if (activeSessionId && String(msg.sessionId) !== activeSessionId) {
        sendWsFrame(socket, JSON.stringify({ v: 1, type: 'btn_ack', sessionId: String(msg.sessionId), seq: msg.seq, buttonId: msg.buttonId || '', status: 'ignored', reason: 'Wrong session' }));
        return;
    }
    if (msg.seq <= lastButtonSeq) {
        sendWsFrame(socket, JSON.stringify({ v: 1, type: 'btn_ack', sessionId: String(msg.sessionId), seq: msg.seq, buttonId: msg.buttonId || '', status: 'duplicate', reason: 'Duplicate seq' }));
        return;
    }
    lastButtonSeq = msg.seq;

    if (msg.type === 'release_all') {
        console.log('[SIM] RELEASE ALL');
        sendWsFrame(socket, JSON.stringify({ v: 1, type: 'btn_ack', sessionId: String(msg.sessionId), seq: msg.seq, buttonId: '', status: 'ok', reason: 'Released all' }));
        return;
    }

    if (msg.buttonId === 'trailer_attach' && Math.abs(simState.speedKmh) > 1) {
        sendWsFrame(socket, JSON.stringify({ v: 1, type: 'btn_ack', sessionId: String(msg.sessionId), seq: msg.seq, buttonId: msg.buttonId, status: 'blocked', reason: 'Truck moving' }));
        return;
    }

    // Mutate simulated truck state so toggle LEDs respond identically to real ETS2
    const id = msg.buttonId;
    if (id === 'parking_brake') simState.parkingBrake = !simState.parkingBrake;
    else if (id === 'engine_brake_toggle') simState.motorBrake = !simState.motorBrake;
    else if (id === 'retarder_up') simState.retarderLevel = Math.min(5, simState.retarderLevel + 1);
    else if (id === 'retarder_down') simState.retarderLevel = Math.max(0, simState.retarderLevel - 1);
    else if (id === 'diff_lock') simState.differentialLock = !simState.differentialLock;
    else if (id === 'truck_axle_lift') simState.liftAxle = !simState.liftAxle;
    else if (id === 'trailer_axle_lift') simState.trailerLiftAxle = !simState.trailerLiftAxle;
    else if (id === 'high_beam') simState.lightsBeamHigh = !simState.lightsBeamHigh;
    else if (id === 'hazard') simState.lightsHazard = !simState.lightsHazard;
    else if (id === 'beacon') simState.lightsBeacon = !simState.lightsBeacon;
    else if (id === 'wipers') simState.wipersOn = !simState.wipersOn;
    else if (id === 'cruise_toggle') simState.cruiseControlOn = !simState.cruiseControlOn;
    else if (id === 'ignition_toggle') simState.electricOn = !simState.electricOn;
    else if (id === 'engine_crank') simState.engineOn = !simState.engineOn;
    else if (id === 'trailer_attach') simState.trailerAttached = !simState.trailerAttached;

    console.log(`[SIM] BTN ${msg.buttonId} (${msg.action}) seq=${msg.seq}`);
    sendWsFrame(socket, JSON.stringify({ v: 1, type: 'btn_ack', sessionId: String(msg.sessionId), seq: msg.seq, buttonId: msg.buttonId, status: 'ok', reason: '' }));
}, (socket) => {
    prevTelemetry = null; // trigger snapshot on join
    sendWsFrame(socket, JSON.stringify({ v: 1, type: 'telemetry', mode: 'snapshot', seq: ++telemetrySeq, ts: Date.now(), data: simState }));
});

setInterval(() => {
    elapsed += 0.033;
    const spd = !simState.engineOn || simState.parkingBrake ? 0 : Math.round((74 + 10 * Math.sin(elapsed * 0.35)) * 10) / 10;
    simState.speedKmh = spd;
    simState.speedMps = Math.round((spd / 3.6) * 100) / 100;
    simState.speedMph = Math.round((spd * 0.621371) * 10) / 10;
    simState.speedLimitKmh = 80;
    simState.gear = spd < 1 ? 0 : Math.min(12, Math.floor(spd / 7.5) + 1);
    simState.gearLabel = simState.gear === 0 ? 'N' : `A${simState.gear}`;
    simState.rangeText = simState.gear > 6 ? 'HIGH' : (simState.gear > 0 ? 'LOW' : 'NEUT');
    simState.rpm = !simState.engineOn ? 0 : (spd < 1 ? 620 : Math.round(1150 + 550 * (0.5 + 0.5 * Math.sin(elapsed * 0.9))));
    simState.rpmRedline = simState.rpm >= 2200;
    simState.fuelPercent = Math.round((simState.fuelLiters / simState.fuelCapacity) * 1000) / 10;
    simState.fuelRangeKm = Math.round(simState.fuelLiters * 3.1);
    simState.fuelAvgConsumptionLPerKm = simState.engineOn ? (spd > 5 ? 0.31 : 0.05) : 0;
    const blinkPhase = Math.floor(elapsed * 2.5) % 2 === 0;
    simState.blinkerLeftOn = (simState.blinkerLeftActive || simState.lightsHazard) && blinkPhase;
    simState.blinkerRightOn = (simState.blinkerRightActive || simState.lightsHazard) && blinkPhase;

    if (telemetryServer.clients.size === 0) return;

    const isSnapshot = !prevTelemetry || frameTick >= 30;
    frameTick = isSnapshot ? 0 : frameTick + 1;
    let data = {};
    if (isSnapshot) {
        data = { ...simState };
    } else {
        for (const [k, v] of Object.entries(simState)) {
            if (prevTelemetry[k] !== v) data[k] = v;
        }
    }
    prevTelemetry = { ...simState };
    if (isSnapshot || Object.keys(data).length > 0) {
        const msg = JSON.stringify({ v: 1, type: 'telemetry', mode: isSnapshot ? 'snapshot' : 'delta', seq: ++telemetrySeq, ts: Date.now(), data });
        for (const c of telemetryServer.clients) sendWsFrame(c, msg);
    }
}, 33);

console.log('ApexDrive Fake-ETS2 Simulator running:');
console.log('  ws://0.0.0.0:53536 (56-byte APEX)');
console.log('  ws://0.0.0.0:53537 (30 Hz ETS2 telemetry + Button Box)');

// Optional short-link HTTP store (:5174) for testing QR layout sharing locally
const sharedDashStore = new Map();
const dashHttp = http.createServer((req, res) => {
    res.setHeader('Access-Control-Allow-Origin', '*');
    res.setHeader('Access-Control-Allow-Methods', 'GET, POST, OPTIONS');
    res.setHeader('Access-Control-Allow-Headers', 'Content-Type');
    if (req.method === 'OPTIONS') { res.writeHead(204); res.end(); return; }

    if (req.method === 'POST' && req.url === '/api/dash') {
        let body = '';
        req.on('data', chunk => {
            body += chunk;
            if (body.length > 1_500_000) req.destroy();
        });
        req.on('end', () => {
            if (sharedDashStore.size >= 32) {
                const firstKey = sharedDashStore.keys().next().value;
                sharedDashStore.delete(firstKey);
            }
            const id = crypto.randomBytes(5).toString('hex');
            sharedDashStore.set(id, body);
            res.writeHead(200, { 'Content-Type': 'application/json' });
            res.end(JSON.stringify({ id, url: `/api/dash/${id}` }));
        });
        return;
    }

    if (req.method === 'GET' && req.url?.startsWith('/api/dash/')) {
        const id = req.url.slice('/api/dash/'.length);
        const raw = sharedDashStore.get(id);
        if (!raw) { res.writeHead(404); res.end('Not found'); return; }
        res.writeHead(200, { 'Content-Type': 'application/json' });
        res.end(raw);
        return;
    }

    res.writeHead(404);
    res.end('Not found');
});
dashHttp.listen(5174, '0.0.0.0', () => {
    console.log('  http://0.0.0.0:5174/api/dash (short-link QR store)');
});
