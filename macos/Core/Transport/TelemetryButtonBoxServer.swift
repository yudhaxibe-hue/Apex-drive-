import Foundation
import Network

public protocol TelemetryButtonBoxDelegate: AnyObject {
    func telemetryServerDidReceiveButton(buttonId: String, action: String, sessionId: String, seq: UInt64) -> (status: String, reason: String)
    func telemetryServerDidRequestReleaseAll()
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

    private var listener: NWListener?
    private let queue = DispatchQueue(label: "com.apexdrive.telemetry53537", qos: .userInteractive)
    private var clients: [ObjectIdentifier: NWConnection] = [:]
    private var telemetryTimer: DispatchSourceTimer?
    private var simTick: Int = 0
    private var telemetrySeq: UInt64 = 1
    private var simCruiseOn: Bool = false
    private var simCruiseKmh: Double = 80.0
    private var simLightsOn: Bool = false
    private var simHazardOn: Bool = false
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

        guard type == "btn" else { return }
        let canonical = "1|btn|\(sessionId)|\(seq)|\(buttonId)|\(action)"
        let expected = PacketCodec.crc32Checksum(Data(canonical.utf8))
        guard recvCrc == expected else {
            sendAck(conn: conn, sessionId: sessionId, seq: seq, buttonId: buttonId, status: "invalid", reason: "CRC32 mismatch")
            return
        }

        let res = delegate?.telemetryServerDidReceiveButton(buttonId: buttonId, action: action, sessionId: sessionId, seq: seq)
            ?? (status: "blocked", reason: "No handler")
        if useSimulatorTelemetry && res.status == "ok" {
            switch buttonId {
            case "cruise_toggle": simCruiseOn.toggle()
            case "cruise_speed_up": simCruiseKmh = min(140.0, simCruiseKmh + 5.0)
            case "cruise_speed_down": simCruiseKmh = max(30.0, simCruiseKmh - 5.0)
            case "cruise_resume": simCruiseOn = true
            case "light_mode": simLightsOn.toggle()
            case "hazard": simHazardOn.toggle()
            case "wipers": simWipersOn.toggle()
            default: break
            }
        }
        sendAck(conn: conn, sessionId: sessionId, seq: seq, buttonId: buttonId, status: res.status, reason: res.reason)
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
        let active = useSimulatorTelemetry
        let speedMps: Double = active ? (18.0 + 4.0 * sin(Double(simTick) * 0.08)) : 0.0
        let rpm: Double = active ? (1250.0 + 280.0 * sin(Double(simTick) * 0.10)) : 0.0
        let dataDict: [String: Any] = [
            "sdkActive": active,
            "paused": false,
            "gameName": active ? "ETS2-Mac-Sim" : "ETS2",
            "speedMps": speedMps,
            "rpm": rpm,
            "rpmMax": 2500.0,
            "gear": active ? 10 : 0,
            "gearLabel": active ? "A10" : "N",
            "fuelLiters": active ? 420.0 : 0.0,
            "fuelCapacity": 600.0,
            "airPressurePsi": active ? 116.0 : 0.0,
            "waterTempC": active ? 84.0 : 20.0,
            "batteryVoltage": active ? 27.6 : 0.0,
            "lightsBeamLow": active && simLightsOn,
            "lightsHazard": active && simHazardOn,
            "wipersOn": active && simWipersOn,
            "cruiseControlOn": active && simCruiseOn,
            "cruiseControlKmh": (active && simCruiseOn) ? simCruiseKmh : 0.0,
            "retarderLevel": 0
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
