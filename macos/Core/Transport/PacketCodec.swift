import Foundation

public enum TurnIndicatorState: String, Sendable, Equatable {
    case off = "OFF"
    case left = "LEFT"
    case right = "RIGHT"
}

public struct ControllerPacket: Sendable {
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

    public var gearLabel: String {
        switch gear {
        case 0: return "P"
        case 1: return "R"
        case 2: return "N"
        case 3: return "D"
        default: return "?"
        }
    }

    public var dPadLabel: String {
        switch dPad {
        case 1: return "UP"
        case 2: return "DOWN"
        case 3: return "LEFT"
        case 4: return "RIGHT"
        default: return "NONE"
        }
    }

    public var headlightsOn: Bool { (aux & 0x01) != 0 }
    public var cameraViewToggle: Bool { (aux & 0x02) != 0 }
    public var rawTurnIndicatorLeft: Bool { (aux & 0x04) != 0 }
    public var rawTurnIndicatorRight: Bool { (aux & 0x08) != 0 }
    public var hornActive: Bool { (aux & 0x10) != 0 }
    public var frontDiffLock: Bool { (aux & 0x20) != 0 }
    public var rearDiffLock: Bool { (aux & 0x40) != 0 }

    /// Fail-closed mutual exclusion defense on receiver: if a buggy client sends both bits, treat as OFF.
    public var turnIndicatorState: TurnIndicatorState {
        if rawTurnIndicatorLeft && rawTurnIndicatorRight {
            return .off
        } else if rawTurnIndicatorLeft {
            return .left
        } else if rawTurnIndicatorRight {
            return .right
        } else {
            return .off
        }
    }
}

public enum PacketCodecError: Error, Equatable {
    case invalidLength(Int)
    case invalidMagic(UInt32)
    case unsupportedVersion(UInt8)
    case checksumMismatch(expected: UInt32, actual: UInt32)
}

public final class PacketCodec {
    public static let magic: UInt32 = 0x41504558 // "APEX"
    public static let ackMagic: UInt32 = 0x41434B31 // "ACK1"
    public static let currentVersion: UInt8 = 1
    public static let packetLength: Int = 56
    public static let ackPacketLength: Int = 12

    public static func encode(
        sessionId: UInt64,
        sequence: UInt64,
        timestampMs: UInt64,
        steering: Float,
        rawAngle: Float,
        accelerator: Float,
        brake: Float,
        flags: UInt8 = 0x0E,
        gear: UInt8 = 0,
        dPad: UInt8 = 0,
        aux: UInt8 = 0
    ) -> Data {
        var data = Data(count: packetLength)
        data.withUnsafeMutableBytes { (rawBuffer: UnsafeMutableRawBufferPointer) in
            guard let baseAddress = rawBuffer.baseAddress else { return }

            baseAddress.storeBytes(of: magic.bigEndian, toByteOffset: 0, as: UInt32.self)
            baseAddress.storeBytes(of: currentVersion, toByteOffset: 4, as: UInt8.self)
            baseAddress.storeBytes(of: UInt8(1), toByteOffset: 5, as: UInt8.self)
            baseAddress.storeBytes(of: UInt16(0).bigEndian, toByteOffset: 6, as: UInt16.self)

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

            // Separate Data copy of first 52 bytes prevents Swift 6 overlapping-access violation
            let computedCrc = crc32Checksum(Data(bytes: baseAddress, count: 52))
            baseAddress.storeBytes(of: computedCrc.bigEndian, toByteOffset: 52, as: UInt32.self)
        }
        return data
    }

    public static func encodeAck(timestampMs: UInt64) -> Data {
        var data = Data(count: ackPacketLength)
        data.withUnsafeMutableBytes { (rawBuffer: UnsafeMutableRawBufferPointer) in
            guard let baseAddress = rawBuffer.baseAddress else { return }
            baseAddress.storeBytes(of: ackMagic.bigEndian, toByteOffset: 0, as: UInt32.self)
            baseAddress.storeBytes(of: timestampMs.bigEndian, toByteOffset: 4, as: UInt64.self)
        }
        return data
    }

    public static func encodeJSON(_ json: [String: Any]) -> Data? {
        let sessionId = (json["sessionId"] as? UInt64) ?? (json["session_id"] as? UInt64) ?? 1
        let sequence = (json["sequence"] as? UInt64) ?? (json["seq"] as? UInt64) ?? 1
        let timestampMs = (json["timestampMs"] as? UInt64) ?? (json["ts"] as? UInt64) ?? UInt64(Date().timeIntervalSince1970 * 1000)
        let steering = Float((json["steering"] as? Double) ?? (json["steer"] as? Double) ?? 0.0)
        let rawAngle = Float((json["rawAngle"] as? Double) ?? (json["angle"] as? Double) ?? 0.0)
        let accelerator = Float((json["accelerator"] as? Double) ?? (json["accel"] as? Double) ?? 0.0)
        let brake = Float((json["brake"] as? Double) ?? 0.0)

        var flags: UInt8 = 0x0E // calibrationValid, sensorValid, appActive
        if (json["handbrake"] as? Bool) == true || (json["eBrake"] as? Bool) == true {
            flags |= 0x01
        }
        if (json["paddleMinus"] as? Bool) == true {
            flags |= 0x10
        }
        if (json["paddlePlus"] as? Bool) == true {
            flags |= 0x20
        }

        let gear = UInt8((json["gear"] as? Int) ?? 0)
        let dPad = UInt8((json["dPad"] as? Int) ?? 0)

        var aux: UInt8 = 0
        if (json["headlights"] as? Bool) == true || ((json["headlights"] as? Int) ?? 0) > 0 {
            aux |= 0x01
        }
        if (json["camera"] as? Bool) == true {
            aux |= 0x02
        }
        if (json["turnLeft"] as? Bool) == true {
            aux |= 0x04
        }
        if (json["turnRight"] as? Bool) == true {
            aux |= 0x08
        }
        if (json["horn"] as? Bool) == true {
            aux |= 0x10
        }
        if (json["bonnet"] as? Bool) == true || (json["frontDiff"] as? Bool) == true {
            aux |= 0x20
        }
        if (json["hazard"] as? Bool) == true || (json["rearDiff"] as? Bool) == true {
            aux |= 0x40
        }

        return encode(
            sessionId: sessionId,
            sequence: sequence,
            timestampMs: timestampMs,
            steering: steering,
            rawAngle: rawAngle,
            accelerator: accelerator,
            brake: brake,
            flags: flags,
            gear: gear,
            dPad: dPad,
            aux: aux
        )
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
            let computedChecksum = crc32Checksum(Data(bytes: baseAddress, count: 52))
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
                steering: max(-1.0, min(steering.isFinite ? steering : 0.0, 1.0)),
                rawAngle: rawAngle.isFinite ? rawAngle : 0.0,
                accelerator: max(0.0, min(accelerator.isFinite ? accelerator : 0.0, 1.0)),
                brake: max(0.0, min(brake.isFinite ? brake : 0.0, 1.0)),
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
