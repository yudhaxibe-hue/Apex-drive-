import Foundation
import Darwin

// MARK: - Direct Inclusion of Protocol Codec & Session Types for Standalone Execution

public struct ControllerPacket {
    public let magic: UInt32
    public let version: UInt8
    public let packetType: UInt8
    public let sessionId: UInt64
    public let sequence: UInt64
    public let timestampMs: UInt64
    public let steering: Float
    public let rawAngle: Float
    public let accelerator: Float
    public let brake: Float
    public let flags: UInt8
    public let gear: UInt8
    public let dPad: UInt8
    public let aux: UInt8
    public let checksum: UInt32

    public var isHandbrakeEngaged: Bool { (flags & 0x01) != 0 }
    public var isCalibrationValid: Bool { (flags & 0x02) != 0 }
    public var isSensorValid: Bool { (flags & 0x04) != 0 }
    public var isAppActive: Bool { (flags & 0x08) != 0 }
    public var isPaddleMinusActive: Bool { (flags & 0x10) != 0 }
    public var isPaddlePlusActive: Bool { (flags & 0x20) != 0 }
    public var turnLeft: Bool { (aux & 0x04) != 0 }
    public var turnRight: Bool { (aux & 0x08) != 0 }
}

public enum PacketCodecError: Error {
    case invalidLength(Int)
    case invalidMagic(UInt32)
    case unsupportedVersion(UInt8)
    case checksumMismatch(expected: UInt32, actual: UInt32)
}

public final class PacketCodec {
    public static let magic: UInt32 = 0x41504558 // "APEX"
    public static let currentVersion: UInt8 = 1
    public static let packetLength: Int = 56

    public static func encode(
        sessionId: UInt64,
        sequence: UInt64,
        timestampMs: UInt64,
        steering: Float,
        rawAngle: Float,
        accelerator: Float,
        brake: Float,
        flags: UInt8 = 0x0E,
        gear: UInt8 = 3,
        dPad: UInt8 = 0,
        aux: UInt8 = 0
    ) -> Data {
        var data = Data(count: packetLength)
        data.withUnsafeMutableBytes { (rawBuffer: UnsafeMutableRawBufferPointer) in
            guard let baseAddress = rawBuffer.baseAddress else { return }

            baseAddress.storeBytes(of: magic.bigEndian, toByteOffset: 0, as: UInt32.self)
            baseAddress.storeBytes(of: currentVersion, toByteOffset: 4, as: UInt8.self)
            baseAddress.storeBytes(of: UInt8(1), toByteOffset: 5, as: UInt8.self) // state type
            baseAddress.storeBytes(of: UInt16(0).bigEndian, toByteOffset: 6, as: UInt16.self) // reserved

            baseAddress.storeBytes(of: sessionId.bigEndian, toByteOffset: 8, as: UInt64.self)
            baseAddress.storeBytes(of: sequence.bigEndian, toByteOffset: 16, as: UInt64.self)
            baseAddress.storeBytes(of: timestampMs.bigEndian, toByteOffset: 24, as: UInt64.self)

            baseAddress.storeBytes(of: steering.bitPattern.bigEndian, toByteOffset: 32, as: UInt32.self)
            baseAddress.storeBytes(of: rawAngle.bitPattern.bigEndian, toByteOffset: 36, as: UInt32.self)
            baseAddress.storeBytes(of: accelerator.bitPattern.bigEndian, toByteOffset: 40, as: UInt32.self)
            baseAddress.storeBytes(of: brake.bitPattern.bigEndian, toByteOffset: 44, as: UInt32.self)

            baseAddress.storeBytes(of: flags, toByteOffset: 48, as: UInt8.self)
            baseAddress.storeBytes(of: gear, toByteOffset: 49, as: UInt8.self)
            baseAddress.storeBytes(of: dPad, toByteOffset: 50, as: UInt8.self)
            baseAddress.storeBytes(of: aux, toByteOffset: 51, as: UInt8.self)

            let computedCrc = crc32Checksum(Data(bytes: baseAddress, count: 52))
            baseAddress.storeBytes(of: computedCrc.bigEndian, toByteOffset: 52, as: UInt32.self)
        }
        return data
    }

    public static func decode(_ data: Data) throws -> ControllerPacket {
        guard data.count == packetLength else {
            throw PacketCodecError.invalidLength(data.count)
        }

        return try data.withUnsafeBytes { rawBuffer -> ControllerPacket in
            guard let baseAddress = rawBuffer.baseAddress else {
                throw PacketCodecError.invalidLength(0)
            }

            let magic = baseAddress.load(fromByteOffset: 0, as: UInt32.self).bigEndian
            guard magic == PacketCodec.magic else {
                throw PacketCodecError.invalidMagic(magic)
            }

            let version = baseAddress.load(fromByteOffset: 4, as: UInt8.self)
            guard version == PacketCodec.currentVersion else {
                throw PacketCodecError.unsupportedVersion(version)
            }

            let receivedChecksum = baseAddress.load(fromByteOffset: 52, as: UInt32.self).bigEndian
            let computedChecksum = crc32Checksum(data.subdata(in: 0..<52))
            guard receivedChecksum == computedChecksum else {
                throw PacketCodecError.checksumMismatch(expected: receivedChecksum, actual: computedChecksum)
            }

            let packetType = baseAddress.load(fromByteOffset: 5, as: UInt8.self)
            let sessionId = baseAddress.load(fromByteOffset: 8, as: UInt64.self).bigEndian
            let sequence = baseAddress.load(fromByteOffset: 16, as: UInt64.self).bigEndian
            let timestampMs = baseAddress.load(fromByteOffset: 24, as: UInt64.self).bigEndian

            let steeringBits = baseAddress.load(fromByteOffset: 32, as: UInt32.self).bigEndian
            let rawAngleBits = baseAddress.load(fromByteOffset: 36, as: UInt32.self).bigEndian
            let accelBits = baseAddress.load(fromByteOffset: 40, as: UInt32.self).bigEndian
            let brakeBits = baseAddress.load(fromByteOffset: 44, as: UInt32.self).bigEndian

            let steering = Float(bitPattern: steeringBits)
            let rawAngle = Float(bitPattern: rawAngleBits)
            let accelerator = Float(bitPattern: accelBits)
            let brake = Float(bitPattern: brakeBits)

            let flags = baseAddress.load(fromByteOffset: 48, as: UInt8.self)
            let gear = baseAddress.load(fromByteOffset: 49, as: UInt8.self)
            let dPad = baseAddress.load(fromByteOffset: 50, as: UInt8.self)
            let aux = baseAddress.load(fromByteOffset: 51, as: UInt8.self)

            return ControllerPacket(
                magic: magic,
                version: version,
                packetType: packetType,
                sessionId: sessionId,
                sequence: sequence,
                timestampMs: timestampMs,
                steering: max(-1.0, min(steering, 1.0)),
                rawAngle: rawAngle,
                accelerator: max(0.0, min(accelerator, 1.0)),
                brake: max(0.0, min(brake, 1.0)),
                flags: flags,
                gear: gear,
                dPad: dPad,
                aux: aux,
                checksum: receivedChecksum
            )
        }
    }

    public static func crc32Checksum(_ data: Data) -> UInt32 {
        var crc: UInt32 = 0xFFFFFFFF
        for byte in data {
            let lookupIndex = Int((crc ^ UInt32(byte)) & 0xFF)
            crc = (crc >> 8) ^ crcTable[lookupIndex]
        }
        return ~crc
    }

    private static let crcTable: [UInt32] = {
        (0...255).map { i -> UInt32 in
            var c = UInt32(i)
            for _ in 0..<8 {
                c = (c & 1 != 0) ? (0xEDB88320 ^ (c >> 1)) : (c >> 1)
            }
            return c
        }
    }()
}

// MARK: - Automated Protocol Unit Tests

func runAutomatedProtocolTests() -> Bool {
    print("================================================================================")
    print("APEXDRIVE M3 WIRELESS PROTOCOL & WATCHDOG VERIFICATION SUITE")
    print("================================================================================")

    var passed = 0
    var failed = 0

    func assertClose(_ a: Float, _ b: Float, tol: Float = 0.001, name: String) {
        if abs(a - b) <= tol {
            print("  [PASS] \(name): got \(a), expected \(b)")
            passed += 1
        } else {
            print("  [FAIL] \(name): got \(a), expected \(b)")
            failed += 1
        }
    }

    func assertTrue(_ cond: Bool, name: String) {
        if cond {
            print("  [PASS] \(name)")
            passed += 1
        } else {
            print("  [FAIL] \(name)")
            failed += 1
        }
    }

    // 1. Serialization & Deserialization Integrity
    print("\n--- Test Suite 1: Binary Packet Serialization & CRC32 ---")
    let testSessionId: UInt64 = 0x4150455800010001
    let encoded = PacketCodec.encode(
        sessionId: testSessionId,
        sequence: 42,
        timestampMs: 1731170000000,
        steering: -0.6053,
        rawAngle: -25.0,
        accelerator: 0.28,
        brake: 0.0,
        flags: 0x0E,
        gear: 3
    )
    assertTrue(encoded.count == 56, name: "Packet length is exactly 56 bytes")

    do {
        let decoded = try PacketCodec.decode(encoded)
        assertTrue(decoded.sessionId == testSessionId, name: "Session ID matches")
        assertTrue(decoded.sequence == 42, name: "Sequence number matches (42)")
        assertClose(decoded.steering, -0.6053, name: "Steering value decoded accurately")
        assertClose(decoded.rawAngle, -25.0, name: "Raw angle decoded accurately (-25°)")
        assertClose(decoded.accelerator, 0.28, name: "Analog accelerator matches 28% (Amendment 1.1)")
        assertClose(decoded.brake, 0.0, name: "Brake is 0.0")
        assertTrue(decoded.gear == 3, name: "Gear position is Drive (3)")
        assertTrue(decoded.isCalibrationValid, name: "Calibration flag is true")
    } catch {
        print("  [FAIL] Failed to decode valid packet: \(error)")
        failed += 1
    }

    // 2. Corrupt Checksum Rejection
    print("\n--- Test Suite 2: Corrupt Packet & Checksum Rejection ---")
    var corrupted = encoded
    corrupted[10] ^= 0xFF // Flip bit in session ID
    do {
        _ = try PacketCodec.decode(corrupted)
        print("  [FAIL] Corrupted packet was unexpectedly accepted!")
        failed += 1
    } catch PacketCodecError.checksumMismatch {
        assertTrue(true, name: "Corrupted packet correctly rejected by CRC32 check")
    } catch {
        print("  [FAIL] Unexpected error: \(error)")
        failed += 1
    }

    // 3. Watchdog Neutralization Logic
    print("\n--- Test Suite 3: Watchdog Timeout & Safety Neutralization ---")
    var isNeutralized = false
    let timeoutMs: Double = 200.0 // 200 ms timeout
    let lastFeedTime = Date()

    func checkWatchdog(simulatedNow: Date) {
        if simulatedNow.timeIntervalSince(lastFeedTime) * 1000.0 > timeoutMs {
            isNeutralized = true
        }
    }

    // Feed within interval (50ms)
    checkWatchdog(simulatedNow: lastFeedTime.addingTimeInterval(0.050))
    assertTrue(!isNeutralized, name: "Watchdog active when packets arrive within 50 ms")

    // Expire beyond 200ms
    checkWatchdog(simulatedNow: lastFeedTime.addingTimeInterval(0.250))
    assertTrue(isNeutralized, name: "Watchdog immediately triggers safety neutralization after 250 ms timeout")

    print("\n================================================================================")
    print("M3 PROTOCOL UNIT TEST RESULTS: \(passed) PASSED, \(failed) FAILED")
    print("================================================================================")
    return failed == 0
}

// MARK: - Live UDP Receiver Harness

func runLiveReceiverHarness(port: UInt16 = 53535, durationSeconds: Int = 10) {
    print("\n================================================================================")
    print("APEXDRIVE LIVE RECEIVER HARNESS — LISTENING ON UDP PORT \(port)")
    print("Binding interface... Waiting for Honor 200 telemetry packets...")
    print("================================================================================")

    let fd = socket(AF_INET, SOCK_DGRAM, IPPROTO_UDP)
    guard fd >= 0 else {
        print("ERROR: Could not create socket: \(errno)")
        return
    }
    defer { close(fd) }

    var reuse: Int32 = 1
    setsockopt(fd, SOL_SOCKET, SO_REUSEADDR, &reuse, socklen_t(MemoryLayout<Int32>.size))
    setsockopt(fd, SOL_SOCKET, SO_REUSEPORT, &reuse, socklen_t(MemoryLayout<Int32>.size))

    var addr = sockaddr_in()
    addr.sin_len = UInt8(MemoryLayout<sockaddr_in>.size)
    addr.sin_family = sa_family_t(AF_INET)
    addr.sin_port = port.bigEndian
    addr.sin_addr.s_addr = INADDR_ANY.bigEndian

    let bindRes = withUnsafePointer(to: &addr) {
        $0.withMemoryRebound(to: sockaddr.self, capacity: 1) {
            bind(fd, $0, socklen_t(MemoryLayout<sockaddr_in>.size))
        }
    }

    guard bindRes == 0 else {
        print("ERROR: Could not bind port \(port): \(errno)")
        return
    }

    // Set 500ms receive timeout
    var tv = timeval(tv_sec: 0, tv_usec: 500000)
    setsockopt(fd, SOL_SOCKET, SO_RCVTIMEO, &tv, socklen_t(MemoryLayout<timeval>.size))

    var buffer = [UInt8](repeating: 0, count: 512)
    var clientAddr = sockaddr_in()
    var clientLen = socklen_t(MemoryLayout<sockaddr_in>.size)
    var packetsReceived = 0
    var lastSeq: UInt64 = 0
    let startTime = Date()

    print("Listening for \(durationSeconds) seconds. Move Honor 200 or press pedals to observe live telemetry...")

    while Date().timeIntervalSince(startTime) < Double(durationSeconds) {
        let bytes = withUnsafeMutablePointer(to: &clientAddr) {
            $0.withMemoryRebound(to: sockaddr.self, capacity: 1) {
                recvfrom(fd, &buffer, buffer.count, 0, $0, &clientLen)
            }
        }

        if bytes > 0 {
            let data = Data(buffer[0..<bytes])
            if let packet = try? PacketCodec.decode(data) {
                packetsReceived += 1
                lastSeq = packet.sequence

                // Echo 12-byte ACK1 ("ACK1" + timestampMs) so Honor 200 measures RTT & shows MAC READY
                var ack = Data(count: 12)
                ack.withUnsafeMutableBytes { buf in
                    if let base = buf.baseAddress {
                        base.storeBytes(of: UInt32(0x41434B31).bigEndian, toByteOffset: 0, as: UInt32.self)
                        base.storeBytes(of: packet.timestampMs.bigEndian, toByteOffset: 4, as: UInt64.self)
                    }
                }
                ack.withUnsafeBytes { ackPtr in
                    if let base = ackPtr.baseAddress {
                        _ = withUnsafePointer(to: &clientAddr) {
                            $0.withMemoryRebound(to: sockaddr.self, capacity: 1) {
                                sendto(fd, base, ack.count, 0, $0, clientLen)
                            }
                        }
                    }
                }

                let clientIp = String(cString: inet_ntoa(clientAddr.sin_addr))

                // Build Visual ASCII Steering Wheel Bar
                let steerFrac = packet.steering // [-1.0, 1.0]
                let barWidth = 20
                let centerIdx = barWidth / 2
                var barChars = [Character](repeating: "-", count: barWidth + 1)
                barChars[centerIdx] = "|"
                let needleIdx = max(0, min(Int(Double(centerIdx) + Double(steerFrac) * Double(centerIdx)), barWidth))
                barChars[needleIdx] = "▲"
                let steerBar = String(barChars)

                let gearStr = ["P", "R", "N", "D"][Int(packet.gear % 4)]
                let turnStr: String = (packet.turnLeft && packet.turnRight) ? "INVALID_BOTH" : (packet.turnLeft ? "LEFT" : (packet.turnRight ? "RIGHT" : "OFF"))

                print(String(format: "[PKT #%5llu | %@] Angle:%+6.1f° [%@] Steer:%+5.2f | GAS:%3.0f%% | BRK:%3.0f%% | GEAR:%@ | E-BRK:%@ | TURN:%@",
                             packet.sequence,
                             clientIp,
                             packet.rawAngle,
                             steerBar,
                             packet.steering,
                             packet.accelerator * 100.0,
                             packet.brake * 100.0,
                             gearStr,
                             packet.isHandbrakeEngaged ? "LOCKED" : "OFF",
                             turnStr))
            }
        }
    }

    print("\nLive harness completed. Received \(packetsReceived) packets successfully (latest sequence: \(lastSeq)).")
}

// Run unit tests first
let testsOk = runAutomatedProtocolTests()
if !testsOk {
    exit(1)
}

// If argument "--live" is passed, run live receiver
if CommandLine.arguments.contains("--live") {
    let dur = CommandLine.arguments.contains("--duration") ? 15 : 6
    runLiveReceiverHarness(port: 53535, durationSeconds: dur)
}
