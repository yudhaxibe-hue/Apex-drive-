import Foundation
import Darwin

public protocol UdpReceiverDelegate: AnyObject {
    func udpReceiverDidReceiveData(_ data: Data, from address: String)
}

public final class UdpReceiver {
    public let port: UInt16
    public weak var delegate: UdpReceiverDelegate?
    public private(set) var isListening: Bool = false

    private var socketFd: Int32 = -1
    private var receiveSource: DispatchSourceRead?
    private let queue = DispatchQueue(label: "com.apexdrive.udpreceiver", qos: .userInteractive)

    public init(port: UInt16 = 53535) {
        self.port = port
    }

    public func start() throws {
        stop()

        socketFd = socket(AF_INET, SOCK_DGRAM, IPPROTO_UDP)
        guard socketFd >= 0 else {
            throw NSError(domain: "UdpReceiver", code: Int(errno), userInfo: [NSLocalizedDescriptionKey: "Failed to create UDP socket: \(errno)"])
        }

        // Allow port reuse
        var reuse: Int32 = 1
        setsockopt(socketFd, SOL_SOCKET, SO_REUSEADDR, &reuse, socklen_t(MemoryLayout<Int32>.size))
        setsockopt(socketFd, SOL_SOCKET, SO_REUSEPORT, &reuse, socklen_t(MemoryLayout<Int32>.size))

        var addr = sockaddr_in()
        addr.sin_len = UInt8(MemoryLayout<sockaddr_in>.size)
        addr.sin_family = sa_family_t(AF_INET)
        addr.sin_port = port.bigEndian
        addr.sin_addr.s_addr = INADDR_ANY.bigEndian

        let bindResult = withUnsafePointer(to: &addr) {
            $0.withMemoryRebound(to: sockaddr.self, capacity: 1) {
                bind(socketFd, $0, socklen_t(MemoryLayout<sockaddr_in>.size))
            }
        }

        guard bindResult == 0 else {
            close(socketFd)
            socketFd = -1
            throw NSError(domain: "UdpReceiver", code: Int(errno), userInfo: [NSLocalizedDescriptionKey: "Failed to bind UDP port \(port): \(errno)"])
        }

        let source = DispatchSource.makeReadSource(fileDescriptor: socketFd, queue: queue)
        source.setEventHandler { [weak self] in
            self?.readPendingPackets()
        }
        source.setCancelHandler { [weak self] in
            if let fd = self?.socketFd, fd >= 0 {
                close(fd)
                self?.socketFd = -1
            }
        }

        receiveSource = source
        source.resume()
        isListening = true
    }

    public func stop() {
        isListening = false
        receiveSource?.cancel()
        receiveSource = nil
    }

    private func readPendingPackets() {
        var buffer = [UInt8](repeating: 0, count: 2048)
        var clientAddr = sockaddr_in()
        var addrLen = socklen_t(MemoryLayout<sockaddr_in>.size)

        while true {
            let bytesRead = withUnsafeMutablePointer(to: &clientAddr) {
                $0.withMemoryRebound(to: sockaddr.self, capacity: 1) {
                    recvfrom(socketFd, &buffer, buffer.count, MSG_DONTWAIT, $0, &addrLen)
                }
            }

            if bytesRead <= 0 {
                break
            }

            let data = Data(buffer[0..<bytesRead])
            let ipCStr = inet_ntoa(clientAddr.sin_addr)
            let ipString = String(cString: ipCStr!)

            delegate?.udpReceiverDidReceiveData(data, from: ipString)
        }
    }
}
