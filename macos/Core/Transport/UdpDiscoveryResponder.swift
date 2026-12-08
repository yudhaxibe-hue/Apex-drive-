import Foundation
import Network

/// Responds on UDP :53538 to "APEX_DISCOVER_V1" probes and advertises _apexdrive._udp.
/// so Android / web clients automatically pair with this Mac without manual IP typing.
public final class UdpDiscoveryResponder: @unchecked Sendable {
    private let discoveryPort: UInt16
    private let ipsProvider: () -> [String]
    private var listener: NWListener?
    private var bonjourService: NetService?
    private let queue = DispatchQueue(label: "com.apexdrive.discovery", qos: .utility)

    public init(discoveryPort: UInt16 = 53538, ipsProvider: @escaping () -> [String]) {
        self.discoveryPort = discoveryPort
        self.ipsProvider = ipsProvider
    }

    public func start() {
        stop()
        do {
            let params = NWParameters.udp
            params.allowLocalEndpointReuse = true
            guard let nwPort = NWEndpoint.Port(rawValue: discoveryPort) else { return }
            let newListener = try NWListener(using: params, on: nwPort)
            newListener.newConnectionHandler = { [weak self] conn in
                self?.handleProbeConnection(conn)
            }
            newListener.start(queue: queue)
            self.listener = newListener
        } catch {
            print("[Discovery] UDP :\(discoveryPort) unavailable: \(error)")
        }

        let hostName = Host.current().localizedName ?? "Mac"
        let service = NetService(domain: "local.", type: "_apexdrive._udp.", name: hostName, port: 53535)
        service.publish()
        self.bonjourService = service
    }

    public func stop() {
        listener?.cancel()
        listener = nil
        bonjourService?.stop()
        bonjourService = nil
    }

    private func handleProbeConnection(_ connection: NWConnection) {
        connection.start(queue: queue)
        connection.receiveMessage { [weak self] data, _, _, _ in
            guard let self = self,
                  let data = data,
                  let text = String(data: data, encoding: .utf8)?.trimmingCharacters(in: .whitespacesAndNewlines),
                  text.hasPrefix("APEX_DISCOVER") else {
                connection.cancel()
                return
            }

            let ips = self.ipsProvider()
            let hostName = Host.current().localizedName ?? ProcessInfo.processInfo.hostName
            let payload: [String: Any] = [
                "v": 1,
                "magic": "APEX_HOST",
                "type": "apex_host",
                "hostId": "mac-\(hostName)",
                "hostName": hostName,
                "name": hostName,
                "platform": "macos",
                "ips": ips,
                "bestIp": ips.first ?? "127.0.0.1",
                "ports": [
                    "udp": 53535,
                    "wsDrive": 53536,
                    "wsTelemetry": 53537,
                    "http": 5173
                ],
                "appVersion": Bundle.main.infoDictionary?["CFBundleShortVersionString"] as? String ?? "2.0.0"
            ]
            if let outData = try? JSONSerialization.data(withJSONObject: payload) {
                connection.send(content: outData, completion: .contentProcessed { _ in
                    connection.cancel()
                })
            } else {
                connection.cancel()
            }
        }
    }
}
