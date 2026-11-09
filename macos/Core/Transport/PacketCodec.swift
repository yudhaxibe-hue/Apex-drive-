import Foundation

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

    public static func decode(_ data: Data) throws -> ControllerPacket {
        guard data.count == packetLength else {
            throw PacketCodecError.invalidLength(data.count)
        }

        return try data.withUnsafeBytes { rawBuffer -> ControllerPacket in
            guard let baseAddress = rawBuffer.baseAddress else {
                throw PacketCodecError.invalidLength(0)
            }

            // 1. Verify Magic
            let magic = baseAddress.load(fromByteOffset: 0, as: UInt32.self).bigEndian
            guard magic == PacketCodec.magic else {
                throw PacketCodecError.invalidMagic(magic)
            }

            // 2. Verify Version
            let version = baseAddress.load(fromByteOffset: 4, as: UInt8.self)
            guard version == PacketCodec.currentVersion else {
                throw PacketCodecError.unsupportedVersion(version)
            }

            // 3. Verify CRC32 Checksum over first 52 bytes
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
