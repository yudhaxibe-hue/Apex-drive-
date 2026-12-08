/**
 * ApexDrive Browser Gamepad Bridge
 * Connects directly to ApexDrive macOS Companion on ws://localhost:53536
 * and injects a virtual analog Gamepad into the active browser tab.
 *
 * Perfect for browser ports of GTA 5, Cloud Gaming, or WebGL simulators:
 * Games read genuine floating-point analog steering (axes[0]) and analog triggers
 * instead of binary keyboard snaps!
 */

(function initApexDriveGamepadBridge() {
    if (window.__ApexDriveBridgeInitialized) {
        console.log('[ApexDrive] Bridge already active in this tab.');
        return;
    }
    window.__ApexDriveBridgeInitialized = true;

    let ws = null;
    let isConnected = false;

    // Real-time analog controller state from phone
    const controllerState = {
        steering: 0.0, // -1.0 .. +1.0 (Left Stick X)
        accel: 0.0,    // 0.0 .. 1.0 (Right Trigger / RT)
        brake: 0.0,    // 0.0 .. 1.0 (Left Trigger / LT)
        handbrake: false,
        gear: 0,
        dPad: 0,
        headlights: false,
        camera: false,
        horn: false
    };

    const makeBtn = (val = 0, pressed = false) => ({
        pressed: pressed || val > 0.1,
        touched: val > 0,
        value: typeof val === 'number' ? val : (val ? 1.0 : 0.0)
    });

    function getVirtualGamepad() {
        const dpadUp = controllerState.dPad === 1;
        const dpadDown = controllerState.dPad === 2;
        const dpadLeft = controllerState.dPad === 3;
        const dpadRight = controllerState.dPad === 4;

        return {
            id: "ApexDrive Virtual DualSense Controller (STANDARD GAMEPAD Vendor: 054c Product: 0ce6)",
            index: 0,
            connected: isConnected,
            timestamp: performance.now(),
            mapping: "standard",
            // axes[0] = Left Stick X (Analog Steering!)
            axes: [
                controllerState.steering, // Smooth float between -1.0 and +1.0
                0.0,
                0.0,
                0.0
            ],
            buttons: [
                makeBtn(0), // 0: Cross / A
                makeBtn(controllerState.handbrake ? 1 : 0), // 1: Circle / B (E-Brake)
                makeBtn(0), // 2: Square / X
                makeBtn(0), // 3: Triangle / Y
                makeBtn(0), // 4: L1 / LB
                makeBtn(0), // 5: R1 / RB
                makeBtn(controllerState.brake), // 6: L2 / LT (Analog Brake)
                makeBtn(controllerState.accel), // 7: R2 / RT (Analog Throttle)
                makeBtn(controllerState.camera ? 1 : 0), // 8: Share / Back
                makeBtn(0), // 9: Options / Start
                makeBtn(controllerState.horn ? 1 : 0), // 10: L3 (Horn)
                makeBtn(0), // 11: R3
                makeBtn(dpadUp ? 1 : 0),    // 12: D-Pad Up
                makeBtn(dpadDown ? 1 : 0),  // 13: D-Pad Down
                makeBtn(dpadLeft ? 1 : 0),  // 14: D-Pad Left
                makeBtn(dpadRight ? 1 : 0), // 15: D-Pad Right
                makeBtn(0)  // 16: PS / Guide Button
            ]
        };
    }

    function dispatchGamepadEvent(type) {
        const pad = getVirtualGamepad();
        try {
            const ev = new GamepadEvent(type, { gamepad: pad });
            window.dispatchEvent(ev);
        } catch (_) {
            const ev = new Event(type);
            ev.gamepad = pad;
            window.dispatchEvent(ev);
        }
    }

    function connectWebSocket() {
        try {
            ws = new WebSocket('ws://localhost:53536');
            ws.binaryType = 'arraybuffer';

            ws.onopen = () => {
                isConnected = true;
                console.log('%c[ApexDrive] Connected to Mac Companion (:53536). Analog DualSense Gamepad active!', 'color: #00e676; font-weight: bold;');
                dispatchGamepadEvent('gamepadconnected');
            };

            ws.onmessage = (event) => {
                if (event.data instanceof ArrayBuffer && event.data.byteLength === 56) {
                    const view = new DataView(event.data);
                    const magic = view.getUint32(0, false);
                    if (magic === 0x41504558) { // "APEX"
                        controllerState.steering = view.getFloat32(32, false);
                        controllerState.accel = view.getFloat32(40, false);
                        controllerState.brake = view.getFloat32(44, false);

                        const flags = view.getUint8(48);
                        controllerState.handbrake = (flags & 0x01) !== 0;

                        controllerState.gear = view.getUint8(49);
                        controllerState.dPad = view.getUint8(50);

                        const aux = view.getUint8(51);
                        controllerState.headlights = (aux & 0x01) !== 0;
                        controllerState.camera = (aux & 0x02) !== 0;
                        controllerState.horn = (aux & 0x10) !== 0;
                    }
                }
            };

            ws.onclose = () => {
                isConnected = false;
                setTimeout(connectWebSocket, 2000);
            };

            ws.onerror = () => {
                isConnected = false;
            };
        } catch (e) {
            setTimeout(connectWebSocket, 2000);
        }
    }

    connectWebSocket();

    // Hook navigator.getGamepads
    const originalGetGamepads = navigator.getGamepads ? navigator.getGamepads.bind(navigator) : () => [];

    navigator.getGamepads = function() {
        const realGamepads = originalGetGamepads();
        if (realGamepads && realGamepads[0] && !realGamepads[0].id.includes("ApexDrive")) {
            return realGamepads;
        }
        return [getVirtualGamepad(), null, null, null];
    };

    console.log('[ApexDrive] Gamepad Bridge injected. Waiting for connection on ws://localhost:53536...');
})();
