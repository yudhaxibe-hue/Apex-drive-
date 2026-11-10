import Foundation
import Darwin

public protocol UdpReceiverDelegate: AnyObject {
    func udpReceiverDidReceiveData(_ data: Data, from address: String, sourcePort: UInt16)
}

public final class UdpReceiver: @unchecked Sendable {
    public let port: UInt16
    public weak var delegate: UdpReceiverDelegate?
    public private(set) var isListening: Bool = false

    private var socketFd: Int32 = -1
    private var receiveSource: DispatchSourceRead?
    private let queue = DispatchQueue(label: "com.apexdrive.udpreceiver", qos: .userInteractive)
    private var receiveBuffer = [UInt8](repeating: 0, count: 2048)

    public init(port: UInt16 = 53535) {
        self.port = port
    }

    public func start() throws {
        stop()

        let fd = socket(AF_INET, SOCK_DGRAM, IPPROTO_UDP)
        guard fd >= 0 else {
            throw NSError(
                domain: "UdpReceiver",
                code: Int(errno),
                userInfo: [NSLocalizedDescriptionKey: "Failed to create UDP socket: \(errno)"]
            )
        }
        socketFd = fd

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
            let err = errno
            close(socketFd)
            socketFd = -1
            throw NSError(
                domain: "UdpReceiver",
                code: Int(err),
                userInfo: [NSLocalizedDescriptionKey: "Failed to bind UDP port \(port): \(err)"]
            )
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
        while true {
            var clientAddr = sockaddr_in()
            var addrLen = socklen_t(MemoryLayout<sockaddr_in>.size)

            let bytesRead = withUnsafeMutablePointer(to: &clientAddr) {
                $0.withMemoryRebound(to: sockaddr.self, capacity: 1) { addrPtr in
                    receiveBuffer.withUnsafeMutableBytes { bufPtr in
                        guard let base = bufPtr.baseAddress else { return -1 }
                        return recvfrom(socketFd, base, bufPtr.count, MSG_DONTWAIT, addrPtr, &addrLen)
                    }
                }
            }

            if bytesRead <= 0 {
                break
            }

            let data = Data(receiveBuffer[0..<bytesRead])
            let ipCStr = inet_ntoa(clientAddr.sin_addr)
            let ipString = ipCStr.map { String(cString: $0) } ?? "unknown"
            let srcPort = UInt16(bigEndian: clientAddr.sin_port)

            // If packet passes CRC32 & magic check, echo compact 12-byte ACK1 back for live phone RTT & link state
            if let packet = try? PacketCodec.decode(data) {
                let ackData = PacketCodec.encodeAck(timestampMs: packet.timestampMs)
                ackData.withUnsafeBytes { ackPtr in
                    if let base = ackPtr.baseAddress {
                        var replyAddr = clientAddr
                        _ = withUnsafePointer(to: &replyAddr) {
                            $0.withMemoryRebound(to: sockaddr.self, capacity: 1) {
                                sendto(socketFd, base, ackData.count, 0, $0, socklen_t(MemoryLayout<sockaddr_in>.size))
                            }
                        }
                    }
                }
            }

            delegate?.udpReceiverDidReceiveData(data, from: ipString, sourcePort: srcPort)
        }
    }
}
