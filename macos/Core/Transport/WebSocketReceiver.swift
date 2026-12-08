import Foundation
import Network

public protocol WebSocketReceiverDelegate: AnyObject {
    func webSocketReceiverDidReceive(data: Data, from address: String, replyHandler: @escaping (Data) -> Void)
    func webSocketReceiverClientDidDisconnect(address: String)
}

public final class WebSocketReceiver: @unchecked Sendable {
    public let port: UInt16
    public weak var delegate: WebSocketReceiverDelegate?
    public private(set) var isListening: Bool = false
    public private(set) var connectedClientsCount: Int = 0

    private var listener: NWListener?
    private let queue = DispatchQueue(label: "com.apexdrive.websocketreceiver", qos: .userInteractive)
    private var activeConnections: [ObjectIdentifier: NWConnection] = [:]
    private var clientAddresses: [ObjectIdentifier: String] = [:]

    public init(port: UInt16 = 53536) {
        self.port = port
    }

    public func start() throws {
        stop()

        let tcpOptions = NWProtocolTCP.Options()
        tcpOptions.noDelay = true

        let wsOptions = NWProtocolWebSocket.Options()
        wsOptions.autoReplyPing = true

        let parameters = NWParameters(tls: nil, tcp: tcpOptions)
        parameters.defaultProtocolStack.applicationProtocols.insert(wsOptions, at: 0)
        parameters.allowLocalEndpointReuse = true

        guard let nwPort = NWEndpoint.Port(rawValue: port) else {
            throw NSError(domain: "WebSocketReceiver", code: -1, userInfo: [NSLocalizedDescriptionKey: "Invalid port \(port)"])
        }

        let newListener = try NWListener(using: parameters, on: nwPort)

        newListener.stateUpdateHandler = { [weak self] state in
            guard let self = self else { return }
            switch state {
            case .ready:
                self.isListening = true
            case .failed(let error):
                self.isListening = false
                print("[WebSocketReceiver] Listener failed: \(error)")
            case .cancelled:
                self.isListening = false
            default:
                break
            }
        }

        newListener.newConnectionHandler = { [weak self] connection in
            self?.handleNewConnection(connection)
        }

        newListener.start(queue: queue)
        self.listener = newListener
        self.isListening = true
    }

    public func stop() {
        isListening = false
        listener?.cancel()
        listener = nil

        for (_, conn) in activeConnections {
            conn.cancel()
        }
        activeConnections.removeAll()
        clientAddresses.removeAll()
        connectedClientsCount = 0
    }

    private func handleNewConnection(_ connection: NWConnection) {
        let connId = ObjectIdentifier(connection)
        activeConnections[connId] = connection

        var remoteAddr = "127.0.0.1"
        if case .hostPort(let host, _) = connection.endpoint {
            remoteAddr = "\(host)"
        }
        clientAddresses[connId] = remoteAddr
        connectedClientsCount = activeConnections.count

        connection.stateUpdateHandler = { [weak self, weak connection] state in
            guard let self = self, let conn = connection else { return }
            let id = ObjectIdentifier(conn)
            switch state {
            case .ready:
                self.receiveNextMessage(on: conn)
            case .failed, .cancelled:
                let addr = self.clientAddresses[id] ?? "unknown"
                self.activeConnections.removeValue(forKey: id)
                self.clientAddresses.removeValue(forKey: id)
                self.connectedClientsCount = self.activeConnections.count
                self.delegate?.webSocketReceiverClientDidDisconnect(address: addr)
            default:
                break
            }
        }

        connection.start(queue: queue)
    }

    private func receiveNextMessage(on connection: NWConnection) {
        connection.receiveMessage { [weak self, weak connection] (content, context, isComplete, error) in
            guard let self = self, let conn = connection else { return }
            let id = ObjectIdentifier(conn)

            if let error = error {
                print("[WebSocketReceiver] Receive error: \(error)")
                let addr = self.clientAddresses[id] ?? "unknown"
                self.activeConnections.removeValue(forKey: id)
                self.clientAddresses.removeValue(forKey: id)
                self.connectedClientsCount = self.activeConnections.count
                self.delegate?.webSocketReceiverClientDidDisconnect(address: addr)
                return
            }

            if let data = content, !data.isEmpty {
                let address = self.clientAddresses[id] ?? "127.0.0.1"
                self.delegate?.webSocketReceiverDidReceive(data: data, from: address) { [weak conn] replyData in
                    guard let c = conn else { return }
                    let meta = NWProtocolWebSocket.Metadata(opcode: .binary)
                    let ctx = NWConnection.ContentContext(identifier: "reply", metadata: [meta])
                    c.send(content: replyData, contentContext: ctx, isComplete: true, completion: .idempotent)
                }
            }

            if conn.state == .ready {
                self.receiveNextMessage(on: conn)
            }
        }
    }
}
