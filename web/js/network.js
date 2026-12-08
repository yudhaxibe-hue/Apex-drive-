/**
 * ApexDrive WebSocket Network Client
 * Encodes 56-byte binary APEX datagrams with IEEE 802.3 CRC32,
 * calculates round-trip ping latency, and auto-reconnects to the Mac companion.
 */

// Standard IEEE 802.3 CRC32 lookup table
const CRC32_TABLE = new Uint32Array(256);
for (let i = 0; i < 256; i++) {
    let c = i;
    for (let k = 0; k < 8; k++) {
        c = ((c & 1) ? (0xEDB88320 ^ (c >>> 1)) : (c >>> 1));
    }
    CRC32_TABLE[i] = c >>> 0;
}

function computeCRC32(bytes, length) {
    let crc = 0xFFFFFFFF;
    for (let i = 0; i < length; i++) {
        crc = (crc >>> 8) ^ CRC32_TABLE[(crc ^ bytes[i]) & 0xFF];
    }
    return (crc ^ 0xFFFFFFFF) >>> 0;
}

export class NetworkClient {
    constructor(options = {}) {
        this.host = options.host || window.location.hostname || '127.0.0.1';
        this.port = options.port || 53536;
        this.ws = null;
        this.isConnected = false;
        this.latencyMs = 0;
        this.sessionId = BigInt(Math.floor(Math.random() * 1000000) + 1);
        this.sequence = 0n;

        this.onStatusChanged = options.onStatusChanged || (() => {});
        this.onLatencyUpdated = options.onLatencyUpdated || (() => {});

        this.txRateHz = 50; // 50 Hz transmission loop (20ms interval)
        this.txTimer = null;

        // Current telemetry cache to transmit
        this.currentPacketData = {
            steering: 0.0,
            rawAngle: 0.0,
            accel: 0.0,
            brake: 0.0,
            handbrake: false,
            gear: 0,
            dPad: 0,
            headlights: 0,
            camera: false,
            turnLeft: false,
            turnRight: false,
            horn: false,
            bonnet: false,
            hazard: false,
            paddleMinus: false,
            paddlePlus: false
        };

        this.sentTimestamps = new Map();
        this.connect();
    }

    setHost(newHost, newPort = 53536) {
        if (this.host !== newHost || this.port !== newPort) {
            this.host = newHost;
            this.port = newPort;
            this.reconnect();
        }
    }

    connect() {
        const url = `ws://${this.host}:${this.port}`;
        try {
            this.ws = new WebSocket(url);
            this.ws.binaryType = 'arraybuffer';

            this.ws.onopen = () => {
                this.isConnected = true;
                this.onStatusChanged({ connected: true, host: this.host, port: this.port });
                this.startTxLoop();
            };

            this.ws.onmessage = (event) => {
                if (event.data instanceof ArrayBuffer && event.data.byteLength === 12) {
                    const view = new DataView(event.data);
                    const magic = view.getUint32(0, false);
                    if (magic === 0x41434B31) { // "ACK1"
                        const sentTs = Number(view.getBigUint64(4, false));
                        const now = Date.now();
                        this.latencyMs = Math.max(1, now - sentTs);
                        this.onLatencyUpdated(this.latencyMs);
                    }
                }
            };

            this.ws.onerror = (err) => {
                this.isConnected = false;
                this.onStatusChanged({ connected: false, error: 'Connection failed' });
            };

            this.ws.onclose = () => {
                this.isConnected = false;
                this.stopTxLoop();
                this.onStatusChanged({ connected: false, host: this.host });
                // Reconnect after 2 seconds
                setTimeout(() => {
                    if (!this.isConnected) this.connect();
                }, 2000);
            };
        } catch (e) {
            this.isConnected = false;
            this.onStatusChanged({ connected: false, error: e.message });
        }
    }

    reconnect() {
        if (this.ws) {
            this.ws.close();
        } else {
            this.connect();
        }
    }

    updateTelemetry(data) {
        Object.assign(this.currentPacketData, data);
    }

    startTxLoop() {
        this.stopTxLoop();
        this.txTimer = setInterval(() => {
            this.sendStatePacket();
        }, 1000 / this.txRateHz);
    }

    stopTxLoop() {
        if (this.txTimer) {
            clearInterval(this.txTimer);
            this.txTimer = null;
        }
    }

    sendStatePacket() {
        if (!this.ws || this.ws.readyState !== WebSocket.OPEN) return;

        const buffer = new ArrayBuffer(56);
        const view = new DataView(buffer);
        const bytes = new Uint8Array(buffer);

        // Header
        view.setUint32(0, 0x41504558, false); // "APEX"
        view.setUint8(4, 1);                  // Version 1
        view.setUint8(5, 1);                  // State Packet Type
        view.setUint16(6, 0, false);          // Reserved

        this.sequence += 1n;
        const nowMs = BigInt(Date.now());

        view.setBigUint64(8, this.sessionId, false);
        view.setBigUint64(16, this.sequence, false);
        view.setBigUint64(24, nowMs, false);

        // Analog Axes
        view.setFloat32(32, this.currentPacketData.steering, false);
        view.setFloat32(36, this.currentPacketData.rawAngle, false);
        view.setFloat32(40, this.currentPacketData.accel, false);
        view.setFloat32(44, this.currentPacketData.brake, false);

        // Bitmask Flags
        let flags = 0x0E; // calibrationValid (0x02) | sensorValid (0x04) | appActive (0x08)
        if (this.currentPacketData.handbrake) flags |= 0x01;
        if (this.currentPacketData.paddleMinus) flags |= 0x10;
        if (this.currentPacketData.paddlePlus) flags |= 0x20;
        view.setUint8(48, flags);

        // Gear (0: P, 1: R, 2: N, 3: D)
        view.setUint8(49, this.currentPacketData.gear);

        // D-Pad (0: None, 1: Up, 2: Down, 3: Left, 4: Right)
        view.setUint8(50, this.currentPacketData.dPad);

        // Aux Switches
        let aux = 0;
        if (this.currentPacketData.headlights > 0) aux |= 0x01;
        if (this.currentPacketData.camera) aux |= 0x02;
        if (this.currentPacketData.turnLeft) aux |= 0x04;
        if (this.currentPacketData.turnRight) aux |= 0x08;
        if (this.currentPacketData.horn) aux |= 0x10;
        if (this.currentPacketData.bonnet) aux |= 0x20;
        if (this.currentPacketData.hazard) aux |= 0x40;
        view.setUint8(51, aux);

        // CRC32 over the first 52 bytes
        const crc = computeCRC32(bytes, 52);
        view.setUint32(52, crc, false);

        try {
            this.ws.send(buffer);
        } catch (e) {}
    }
}
