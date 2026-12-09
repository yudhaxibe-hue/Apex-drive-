import Foundation
import Network

public protocol TelemetryButtonBoxDelegate: AnyObject {
    func telemetryServerDidReceiveButton(buttonId: String, action: String, sessionId: String, seq: UInt64) -> (status: String, reason: String)
    func telemetryServerDidRequestReleaseAll()
    func telemetryServerDidReceiveMouseMove(dx: Double, dy: Double, sessionId: String)
    func telemetryServerDidReceiveMouseClick(button: String, action: String, sessionId: String)
    func telemetryServerDidReceiveMouseScroll(dx: Double, dy: Double, sessionId: String)
    func telemetryServerDidSetTransmissionMode(_ mode: String)
    func telemetryServerGetKeymapEntries() -> [KeymapActionEntry]
    func telemetryServerSetKeymap(actionId: String?, key: String?, map: [String: String]?) -> [KeymapActionEntry]
    func telemetryServerResetKeymap() -> [KeymapActionEntry]
}

/// Native macOS RFC 6455 WebSocket server on port 53537:
/// - Accepts ETS2 Button Box `btn` & `release_all` commands with IEEE 802.3 CRC32 verification
/// - Streams 15 Hz live or Simulator ETS2 telemetry frames to connected phones
public final class TelemetryButtonBoxServer: @unchecked Sendable {
    public let port: UInt16
    public weak var delegate: TelemetryButtonBoxDelegate?
    public private(set) var isListening: Bool = false
    public private(set) var connectedClientCount: Int = 0
    public var useSimulatorTelemetry: Bool = false
    public var estimateTelemetryFromController: Bool = true
    public var hasActiveGameProfile: Bool = false
    public var activeGameName: String = "ETS2"
    public var transmissionMode: String = "simple_auto"

    private enum SimGearMode {
        case park
        case reverse
        case neutral
        case drive
    }

    private var listener: NWListener?
    private let queue = DispatchQueue(label: "com.apexdrive.telemetry53537", qos: .userInteractive)
    private var clients: [ObjectIdentifier: NWConnection] = [:]
    private var telemetryTimer: DispatchSourceTimer?
    private var simTick: Int = 0
    private var telemetrySeq: UInt64 = 1
    private var simEngineOn: Bool = true
    private var simParkingBrake: Bool = true
    private var simCruiseOn: Bool = false
    private var simCruiseKmh: Double = 80.0
    private var simSpeedKmh: Double = 0.0
    private var simRpm: Double = 650.0
    private var simThrottle: Double = 0.0
    private var simBrake: Double = 0.0
    private var simGearMode: SimGearMode = .park
    private var simGear: Int = 0
    private var simAutoShift: Bool = true
    private var lastUdpGear: UInt8?
    private var lastUdpHandbrake: Bool?
    private var simRetarder: Int = 0
    private var simEngineBrake: Bool = false
    private var simDiffLock: Bool = false
    private var simTruckAxle: Bool = false
    private var simTrailerAxle: Bool = false
    private var simLightsOn: Bool = false
    private var simHighBeamOn: Bool = false
    private var simBeaconOn: Bool = false
    private var simHazardOn: Bool = false
    private var simLeftBlinker: Bool = false
    private var simRightBlinker: Bool = false
    private var simWipersOn: Bool = false

    public init(port: UInt16 = 53537) {
        self.port = port
    }

    public func start() throws {
        stop()
        let tcpOpts = NWProtocolTCP.Options()
        tcpOpts.noDelay = true
        let wsOpts = NWProtocolWebSocket.Options()
        wsOpts.autoReplyPing = true
        let params = NWParameters(tls: nil, tcp: tcpOpts)
        params.defaultProtocolStack.applicationProtocols.insert(wsOpts, at: 0)
        params.allowLocalEndpointReuse = true

        guard let nwPort = NWEndpoint.Port(rawValue: port) else { return }
        let newListener = try NWListener(using: params, on: nwPort)
        newListener.newConnectionHandler = { [weak self] conn in
            self?.acceptClient(conn)
        }
        newListener.start(queue: queue)
        listener = newListener
        isListening = true

        let timer = DispatchSource.makeTimerSource(queue: queue)
        timer.schedule(deadline: .now() + .milliseconds(66), repeating: .milliseconds(66))
        timer.setEventHandler { [weak self] in
            self?.broadcastTelemetryFrame()
        }
        timer.resume()
        telemetryTimer = timer
    }

    public func stop() {
        isListening = false
        telemetryTimer?.cancel()
        telemetryTimer = nil
        listener?.cancel()
        listener = nil
        for (_, c) in clients { c.cancel() }
        clients.removeAll()
        connectedClientCount = 0
    }

    private func acceptClient(_ conn: NWConnection) {
        let id = ObjectIdentifier(conn)
        clients[id] = conn
        connectedClientCount = clients.count

        conn.stateUpdateHandler = { [weak self, weak conn] state in
            guard let self = self, let c = conn else { return }
            let cid = ObjectIdentifier(c)
            switch state {
            case .ready:
                self.receiveNext(on: c)
            case .failed, .cancelled:
                self.clients.removeValue(forKey: cid)
                self.connectedClientCount = self.clients.count
            default:
                break
            }
        }
        conn.start(queue: queue)
    }

    private func receiveNext(on conn: NWConnection) {
        conn.receiveMessage { [weak self, weak conn] data, context, _, error in
            guard let self = self, let c = conn else { return }
            if error != nil { return }
            if let wsMeta = context?.protocolMetadata(definition: NWProtocolWebSocket.definition) as? NWProtocolWebSocket.Metadata,
               wsMeta.opcode == .close {
                self.clients.removeValue(forKey: ObjectIdentifier(c))
                self.connectedClientCount = self.clients.count
                c.cancel()
                return
            }
            if let data = data, let text = String(data: data, encoding: .utf8) {
                self.handleIncomingText(text, replyTo: c)
            }
            self.receiveNext(on: c)
        }
    }

    private func handleIncomingText(_ raw: String, replyTo conn: NWConnection) {
        guard let jsonData = raw.data(using: .utf8),
              let obj = try? JSONSerialization.jsonObject(with: jsonData) as? [String: Any],
              let v = obj["v"] as? Int, v == 1,
              let type = obj["type"] as? String else { return }

        let sessionId = (obj["sessionId"] as? String) ?? "\(obj["sessionId"] as? UInt64 ?? 0)"
        let seq = (obj["seq"] as? NSNumber)?.uint64Value ?? 0
        let buttonId = (obj["buttonId"] as? String) ?? ""
        let action = (obj["action"] as? String) ?? ""
        let recvCrc = (obj["crc32"] as? NSNumber)?.uint32Value ?? 0

        if type == "release_all" {
            let canonical = "1|release_all|\(sessionId)|\(seq)||"
            let expected = PacketCodec.crc32Checksum(Data(canonical.utf8))
            if recvCrc != expected { return }
            delegate?.telemetryServerDidRequestReleaseAll()
            sendAck(conn: conn, sessionId: sessionId, seq: seq, buttonId: "", status: "ok", reason: "Released all keys")
            return
        }

        if type == "mouse_move" {
            let dx = (obj["dx"] as? NSNumber)?.doubleValue ?? 0.0
            let dy = (obj["dy"] as? NSNumber)?.doubleValue ?? 0.0
            delegate?.telemetryServerDidReceiveMouseMove(dx: dx, dy: dy, sessionId: sessionId)
            return
        }

        if type == "mouse_click" {
            let button = (obj["button"] as? String) ?? "left"
            let clickAction = (obj["action"] as? String) ?? "tap"
            delegate?.telemetryServerDidReceiveMouseClick(button: button, action: clickAction, sessionId: sessionId)
            return
        }

        if type == "mouse_scroll" {
            let dx = (obj["dx"] as? NSNumber)?.doubleValue ?? 0.0
            let dy = (obj["dy"] as? NSNumber)?.doubleValue ?? 0.0
            delegate?.telemetryServerDidReceiveMouseScroll(dx: dx, dy: dy, sessionId: sessionId)
            return
        }

        if type == "set_transmission" {
            let mode = (obj["mode"] as? String) ?? "simple_auto"
            transmissionMode = (mode == "real_auto") ? "real_auto" : "simple_auto"
            delegate?.telemetryServerDidSetTransmissionMode(transmissionMode)
            return
        }

        if type == "keymap_get" {
            if let entries = delegate?.telemetryServerGetKeymapEntries() {
                sendKeymapState(to: conn, entries: entries)
            }
            return
        }

        if type == "keymap_set" {
            let actionId = obj["actionId"] as? String
            let key = obj["key"] as? String
            let map = obj["map"] as? [String: String]
            if let entries = delegate?.telemetryServerSetKeymap(actionId: actionId, key: key, map: map) {
                broadcastKeymapState(entries: entries)
            }
            return
        }

        if type == "keymap_reset" {
            if let entries = delegate?.telemetryServerResetKeymap() {
                broadcastKeymapState(entries: entries)
            }
            return
        }

        guard type == "btn" else { return }
        let canonical = "1|btn|\(sessionId)|\(seq)|\(buttonId)|\(action)"
        let expected = PacketCodec.crc32Checksum(Data(canonical.utf8))
        guard recvCrc == expected else {
            sendAck(conn: conn, sessionId: sessionId, seq: seq, buttonId: buttonId, status: "invalid", reason: "CRC32 mismatch")
            return
        }

        let res = delegate?.telemetryServerDidReceiveButton(buttonId: buttonId, action: action, sessionId: sessionId, seq: seq)
            ?? (status: "blocked", reason: "No handler")
        var finalStatus = res.status
        var finalReason = res.reason
        if (useSimulatorTelemetry || (estimateTelemetryFromController && hasActiveGameProfile)) && (res.status == "ok" || res.status == "blocked") {
            let handled = applySimulatorButton(buttonId: buttonId)
            if handled && useSimulatorTelemetry {
                finalStatus = "ok"
                finalReason = "Simulator updated"
            }
        }
        sendAck(conn: conn, sessionId: sessionId, seq: seq, buttonId: buttonId, status: finalStatus, reason: finalReason)
    }

    private func buildKeymapPayload(entries: [KeymapActionEntry]) -> Data? {
        var map: [String: String] = [:]
        var actionsList: [[String: Any]] = []
        for entry in entries {
            map[entry.id] = entry.key
            actionsList.append([
                "id": entry.id,
                "group": entry.group,
                "label": entry.label,
                "key": entry.key,
                "defaultKey": entry.defaultKey,
                "mode": entry.mode
            ])
        }
        let payload: [String: Any] = [
            "v": 1,
            "type": "keymap_state",
            "map": map,
            "actions": actionsList
        ]
        return try? JSONSerialization.data(withJSONObject: payload)
    }

    private func sendKeymapState(to conn: NWConnection, entries: [KeymapActionEntry]) {
        guard let data = buildKeymapPayload(entries: entries) else { return }
        let meta = NWProtocolWebSocket.Metadata(opcode: .text)
        let ctx = NWConnection.ContentContext(identifier: "keymap_state", metadata: [meta])
        conn.send(content: data, contentContext: ctx, isComplete: true, completion: .contentProcessed { _ in })
    }

    private func broadcastKeymapState(entries: [KeymapActionEntry]) {
        guard let data = buildKeymapPayload(entries: entries) else { return }
        let meta = NWProtocolWebSocket.Metadata(opcode: .text)
        let ctx = NWConnection.ContentContext(identifier: "keymap_state", metadata: [meta])
        for (_, c) in clients {
            c.send(content: data, contentContext: ctx, isComplete: true, completion: .contentProcessed { _ in })
        }
    }

    /// Feeds live pedal/gear/handbrake inputs from UDP/WS ControllerPacket (:53535/:53536) into Simulator/Estimated mode.
    public func updateSimulatorInputs(
        throttle: Double,
        brake: Double,
        handbrake: Bool,
        gear: UInt8,
        turnIndicator: UInt8 = 0,
        headlights: Bool = false
    ) {
        queue.async { [weak self] in
            guard let self = self else { return }
            self.simThrottle = max(0.0, min(1.0, throttle))
            self.simBrake = max(0.0, min(1.0, brake))
            if !self.useSimulatorTelemetry {
                self.simEngineOn = true
                self.simLeftBlinker = (turnIndicator == 1)
                self.simRightBlinker = (turnIndicator == 2)
                self.simLightsOn = headlights
            }

            if self.lastUdpGear != gear {
                self.lastUdpGear = gear
                switch gear {
                case 0: self.setSimGearMode(.park)
                case 1: self.setSimGearMode(.reverse)
                case 2: self.setSimGearMode(.neutral)
                case 3: self.setSimGearMode(.drive)
                default: break
                }
            }

            if self.lastUdpHandbrake != handbrake {
                self.lastUdpHandbrake = handbrake
                if self.simGearMode != .park {
                    self.simParkingBrake = handbrake
                    if handbrake {
                        self.simCruiseOn = false
                    }
                }
            }
        }
    }

    /// Resets transient pedal inputs when the controller session disconnects or simulator mode stops.
    public func resetSimulatorInputs() {
        queue.async { [weak self] in
            guard let self = self else { return }
            self.simThrottle = 0.0
            self.simBrake = 0.0
            self.lastUdpGear = nil
            self.lastUdpHandbrake = nil
        }
    }

    private func setSimGearMode(_ mode: SimGearMode) {
        simGearMode = mode
        switch mode {
        case .park:
            simGear = 0
            simParkingBrake = true
            simCruiseOn = false
            simSpeedKmh = 0.0
        case .reverse:
            simGear = -1
            simParkingBrake = false
        case .neutral:
            simGear = 0
            simParkingBrake = false
            simCruiseOn = false
            simSpeedKmh = 0.0
        case .drive:
            simGear = max(1, simGear)
            simAutoShift = true
            simParkingBrake = false
        }
    }

    private func applySimulatorButton(buttonId: String) -> Bool {
        switch buttonId {
        case "ignition_toggle", "engine_crank":
            simEngineOn.toggle()
        case "parking_brake":
            if simGearMode == .park {
                simParkingBrake = true
            } else {
                simParkingBrake.toggle()
                if simParkingBrake { simCruiseOn = false }
            }
        case "engine_brake_toggle":
            simEngineBrake.toggle()
        case "engine_brake_up":
            simEngineBrake = true
        case "engine_brake_down":
            simEngineBrake = false
        case "retarder_up":
            simRetarder = min(5, simRetarder + 1)
        case "retarder_down":
            simRetarder = max(0, simRetarder - 1)
        case "diff_lock":
            simDiffLock.toggle()
        case "truck_axle_lift":
            simTruckAxle.toggle()
        case "trailer_axle_lift":
            simTrailerAxle.toggle()
        case "gear_park":
            setSimGearMode(.park)
        case "gear_reverse":
            setSimGearMode(.reverse)
        case "gear_neutral":
            setSimGearMode(.neutral)
        case "gear_drive":
            setSimGearMode(.drive)
        case "gear_shift_up":
            switch simGearMode {
            case .park:
                setSimGearMode(.reverse)
            case .reverse:
                setSimGearMode(.neutral)
            case .neutral:
                setSimGearMode(.drive)
            case .drive:
                simAutoShift = false
                simGear = min(12, max(1, simGear + 1))
            }
        case "gear_shift_down":
            switch simGearMode {
            case .drive:
                if simGear > 1 {
                    simAutoShift = false
                    simGear -= 1
                } else {
                    setSimGearMode(.neutral)
                }
            case .neutral:
                setSimGearMode(.reverse)
            case .reverse:
                setSimGearMode(.park)
            case .park:
                setSimGearMode(.park)
            }
        case "cruise_toggle":
            if simGearMode == .drive || simGearMode == .reverse {
                simCruiseOn.toggle()
                if simCruiseOn && simCruiseKmh < 30.0 { simCruiseKmh = 80.0 }
            } else {
                simCruiseOn = false
            }
        case "cruise_speed_up":
            simCruiseKmh = min(140.0, simCruiseKmh + 5.0)
        case "cruise_speed_down":
            simCruiseKmh = max(30.0, simCruiseKmh - 5.0)
        case "cruise_resume":
            if simGearMode == .drive || simGearMode == .reverse {
                simCruiseOn = true
            }
        case "light_mode":
            simLightsOn.toggle()
        case "high_beam":
            simHighBeamOn.toggle()
        case "hazard":
            simHazardOn.toggle()
        case "beacon":
            simBeaconOn.toggle()
        case "wipers":
            simWipersOn.toggle()
        case "blinker_left":
            simLeftBlinker.toggle()
            if simLeftBlinker { simRightBlinker = false }
        case "blinker_right":
            simRightBlinker.toggle()
            if simRightBlinker { simLeftBlinker = false }
        default:
            return false
        }
        return true
    }

    private func sendAck(conn: NWConnection, sessionId: String, seq: UInt64, buttonId: String, status: String, reason: String) {
        let payload: [String: Any] = [
            "v": 1,
            "type": "btn_ack",
            "sessionId": sessionId,
            "seq": seq,
            "buttonId": buttonId,
            "status": status,
            "reason": reason
        ]
        guard let data = try? JSONSerialization.data(withJSONObject: payload) else { return }
        let meta = NWProtocolWebSocket.Metadata(opcode: .text)
        let ctx = NWConnection.ContentContext(identifier: "btn_ack", metadata: [meta])
        conn.send(content: data, contentContext: ctx, isComplete: true, completion: .contentProcessed { _ in })
    }

    private func broadcastTelemetryFrame() {
        guard !clients.isEmpty else { return }
        simTick += 1
        let simActive = useSimulatorTelemetry
        let estActive = !simActive && estimateTelemetryFromController && hasActiveGameProfile
        let active = simActive || estActive
        let telemetrySource = simActive ? "sim" : (estActive ? "estimated" : "sdk")
        let reportedGameName = simActive
            ? (activeGameName == "GTA V" ? "GTA V-Mac-Sim" : "ETS2-Mac-Sim")
            : activeGameName

        var reportedGear: Int
        var reportedGearLabel: String
        switch simGearMode {
        case .park:
            reportedGear = 0
            reportedGearLabel = "P"
        case .reverse:
            reportedGear = -1
            reportedGearLabel = "R"
        case .neutral:
            reportedGear = 0
            reportedGearLabel = "N"
        case .drive:
            let driveGear = max(1, min(12, simGear))
            reportedGear = driveGear
            reportedGearLabel = "A\(driveGear)"
        }

        if !active || !simEngineOn {
            simSpeedKmh = 0.0
            simRpm += (0.0 - simRpm) * 0.25
            if simRpm < 1.0 { simRpm = 0.0 }
        } else {
            let targetRpm: Double
            switch simGearMode {
            case .park:
                simParkingBrake = true
                simSpeedKmh = 0.0
                targetRpm = 650.0
            case .neutral:
                simSpeedKmh = 0.0
                targetRpm = 650.0 + simThrottle * (2400.0 - 650.0)
            case .reverse:
                if simParkingBrake {
                    simSpeedKmh = max(0.0, simSpeedKmh - 3.5)
                    targetRpm = 650.0
                } else {
                    if simBrake > 0.05 {
                        simSpeedKmh = max(0.0, simSpeedKmh - simBrake * 4.5)
                        if simBrake > 0.15 { simCruiseOn = false }
                    } else if simThrottle > 0.02 {
                        let targetKmh = simThrottle * 35.0
                        if targetKmh > simSpeedKmh {
                            simSpeedKmh += (targetKmh - simSpeedKmh) * (0.08 + simThrottle * 0.10)
                        } else {
                            simSpeedKmh = max(targetKmh, simSpeedKmh - 0.25)
                        }
                    } else if simCruiseOn {
                        let targetKmh = min(35.0, simCruiseKmh)
                        simSpeedKmh += (targetKmh - simSpeedKmh) * 0.10
                    } else {
                        simSpeedKmh = max(0.0, simSpeedKmh - 0.35)
                    }
                    targetRpm = min(2400.0, max(650.0, 650.0 + simSpeedKmh * 35.0 + simThrottle * 650.0))
                }
            case .drive:
                if simParkingBrake {
                    simSpeedKmh = max(0.0, simSpeedKmh - 3.5)
                    targetRpm = 650.0
                } else {
                    if simBrake > 0.05 {
                        simSpeedKmh = max(0.0, simSpeedKmh - simBrake * 5.0)
                        if simBrake > 0.15 { simCruiseOn = false }
                    } else if simThrottle > 0.02 {
                        let targetKmh = simThrottle * 135.0
                        if targetKmh > simSpeedKmh {
                            simSpeedKmh += (targetKmh - simSpeedKmh) * (0.04 + simThrottle * 0.08)
                        } else {
                            simSpeedKmh = max(targetKmh, simSpeedKmh - 0.25)
                        }
                    } else if simCruiseOn {
                        simSpeedKmh += (simCruiseKmh - simSpeedKmh) * 0.10
                    } else {
                        simSpeedKmh = max(0.0, simSpeedKmh - 0.30)
                    }
                    if simAutoShift {
                        simGear = max(1, min(12, Int(simSpeedKmh / 10.0) + 1))
                    } else {
                        simGear = max(1, min(12, simGear))
                    }
                    reportedGear = simGear
                    reportedGearLabel = "A\(simGear)"
                    targetRpm = min(2400.0, max(650.0, 650.0 + (simSpeedKmh / Double(max(1, simGear))) * 120.0 + simThrottle * 550.0))
                }
            }
            if simSpeedKmh < 0.05 && simThrottle <= 0.02 && !simCruiseOn {
                simSpeedKmh = 0.0
            }
            simRpm += (targetRpm - simRpm) * 0.18
        }

        let speedMps: Double = active ? (simSpeedKmh / 3.6) : 0.0
        let rpm: Double = active ? simRpm : 0.0
        let dataDict: [String: Any] = [
            "sdkActive": active,
            "paused": false,
            "gameName": reportedGameName,
            "telemetrySource": telemetrySource,
            "transmissionMode": transmissionMode,
            "speedMps": speedMps,
            "rpm": rpm,
            "rpmMax": 2500.0,
            "gear": active ? reportedGear : 0,
            "gearLabel": active ? reportedGearLabel : "N",
            "fuelLiters": active ? 420.0 : 0.0,
            "fuelCapacity": 600.0,
            "airPressurePsi": active ? 116.0 : 0.0,
            "waterTempC": active ? 84.0 : 20.0,
            "batteryVoltage": active ? 27.6 : 0.0,
            "parkingBrake": active && simParkingBrake,
            "motorBrake": active && simEngineBrake,
            "retarderLevel": active ? simRetarder : 0,
            "differentialLock": active && simDiffLock,
            "liftAxle": active && simTruckAxle,
            "trailerLiftAxle": active && simTrailerAxle,
            "lightsBeamLow": active && simLightsOn,
            "lightsBeamHigh": active && simHighBeamOn,
            "lightsBeacon": active && simBeaconOn,
            "lightsHazard": active && simHazardOn,
            "blinkerLeftOn": active && simLeftBlinker,
            "blinkerRightOn": active && simRightBlinker,
            "wipersOn": active && simWipersOn,
            "cruiseControlOn": active && simCruiseOn,
            "cruiseControlKmh": (active && simCruiseOn) ? simCruiseKmh : 0.0
        ]
        let frame: [String: Any] = [
            "v": 1,
            "type": "telemetry",
            "mode": "snapshot",
            "seq": telemetrySeq,
            "ts": Int64(Date().timeIntervalSince1970 * 1000),
            "data": dataDict
        ]
        telemetrySeq += 1
        guard let jsonData = try? JSONSerialization.data(withJSONObject: frame) else { return }
        let meta = NWProtocolWebSocket.Metadata(opcode: .text)
        let ctx = NWConnection.ContentContext(identifier: "telemetry", metadata: [meta])
        for (_, c) in clients {
            c.send(content: jsonData, contentContext: ctx, isComplete: true, completion: .contentProcessed { _ in })
        }
    }
}
