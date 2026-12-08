using System.Buffers.Binary;

namespace ApexDrive.Core.Protocol;

public enum TurnIndicatorState
{
    Off,
    Left,
    Right
}

public sealed record ControllerPacket(
    uint Magic,
    byte Version,
    byte PacketType,
    ulong SessionId,
    ulong Sequence,
    ulong TimestampMs,
    float Steering,
    float RawAngle,
    float Accelerator,
    float Brake,
    byte Flags,
    byte Gear,
    byte DPad,
    byte Aux,
    uint Checksum
)
{
    public bool IsHandbrakeEngaged => (Flags & 0x01) != 0;
    public bool IsCalibrationValid => (Flags & 0x02) != 0;
    public bool IsSensorValid => (Flags & 0x04) != 0;
    public bool IsAppActive => (Flags & 0x08) != 0;
    public bool IsPaddleMinusActive => (Flags & 0x10) != 0;
    public bool IsPaddlePlusActive => (Flags & 0x20) != 0;

    public string GearLabel => Gear switch
    {
        0 => "P",
        1 => "R",
        2 => "N",
        3 => "D",
        _ => "?"
    };

    public string DPadLabel => DPad switch
    {
        1 => "UP",
        2 => "DOWN",
        3 => "LEFT",
        4 => "RIGHT",
        _ => "NONE"
    };

    public bool HeadlightsOn => (Aux & 0x01) != 0;
    public bool CameraViewToggle => (Aux & 0x02) != 0;
    public bool RawTurnIndicatorLeft => (Aux & 0x04) != 0;
    public bool RawTurnIndicatorRight => (Aux & 0x08) != 0;
    public bool HornActive => (Aux & 0x10) != 0;
    public bool FrontDiffLock => (Aux & 0x20) != 0;
    public bool RearDiffLock => (Aux & 0x40) != 0;

    /// <summary>
    /// Fail-closed mutual exclusion defense on receiver: if both bits are set, treat as Off.
    /// </summary>
    public TurnIndicatorState TurnIndicatorState =>
        (RawTurnIndicatorLeft, RawTurnIndicatorRight) switch
        {
            (true, true) => TurnIndicatorState.Off,
            (true, false) => TurnIndicatorState.Left,
            (false, true) => TurnIndicatorState.Right,
            _ => TurnIndicatorState.Off
        };
}

public sealed class PacketDecodeException : Exception
{
    public PacketDecodeException(string message) : base(message) { }
}

/// <summary>
/// Big-endian 56-byte APEX v1 and 12-byte ACK1 binary codec.
/// </summary>
public static class ApexPacketCodec
{
    public const uint Magic = 0x41504558u;     // "APEX"
    public const uint AckMagic = 0x41434B31u;  // "ACK1"
    public const byte CurrentVersion = 1;
    public const int PacketLength = 56;
    public const int AckPacketLength = 12;

    public static ControllerPacket Decode(ReadOnlySpan<byte> data)
    {
        if (data.Length != PacketLength)
        {
            throw new PacketDecodeException($"Invalid length {data.Length}; expected {PacketLength}.");
        }

        uint magic = BinaryPrimitives.ReadUInt32BigEndian(data.Slice(0, 4));
        if (magic != Magic)
        {
            throw new PacketDecodeException($"Invalid magic 0x{magic:X8}.");
        }

        byte version = data[4];
        if (version != CurrentVersion)
        {
            throw new PacketDecodeException($"Unsupported version {version}.");
        }

        uint expectedCrc = BinaryPrimitives.ReadUInt32BigEndian(data.Slice(52, 4));
        uint actualCrc = Crc32.Compute(data.Slice(0, 52));
        if (expectedCrc != actualCrc)
        {
            throw new PacketDecodeException($"CRC32 mismatch: expected 0x{expectedCrc:X8}, got 0x{actualCrc:X8}.");
        }

        byte packetType = data[5];
        ulong sessionId = BinaryPrimitives.ReadUInt64BigEndian(data.Slice(8, 8));
        ulong sequence = BinaryPrimitives.ReadUInt64BigEndian(data.Slice(16, 8));
        ulong timestampMs = BinaryPrimitives.ReadUInt64BigEndian(data.Slice(24, 8));

        float steering = SanitizeRange(BinaryPrimitives.ReadSingleBigEndian(data.Slice(32, 4)), -1.0f, 1.0f);
        float rawAngle = SanitizeFinite(BinaryPrimitives.ReadSingleBigEndian(data.Slice(36, 4)));
        float accelerator = SanitizeRange(BinaryPrimitives.ReadSingleBigEndian(data.Slice(40, 4)), 0.0f, 1.0f);
        float brake = SanitizeRange(BinaryPrimitives.ReadSingleBigEndian(data.Slice(44, 4)), 0.0f, 1.0f);

        byte flags = data[48];
        byte gear = data[49];
        byte dPad = data[50];
        byte aux = data[51];

        return new ControllerPacket(
            magic, version, packetType, sessionId, sequence, timestampMs,
            steering, rawAngle, accelerator, brake, flags, gear, dPad, aux, expectedCrc
        );
    }

    public static byte[] Encode(
        ulong sessionId,
        ulong sequence,
        ulong timestampMs,
        float steering,
        float rawAngle,
        float accelerator,
        float brake,
        byte flags = 0x0E,
        byte gear = 0,
        byte dPad = 0,
        byte aux = 0)
    {
        var buffer = new byte[PacketLength];
        Span<byte> span = buffer;
        BinaryPrimitives.WriteUInt32BigEndian(span.Slice(0, 4), Magic);
        span[4] = CurrentVersion;
        span[5] = 1;
        BinaryPrimitives.WriteUInt16BigEndian(span.Slice(6, 2), 0);
        BinaryPrimitives.WriteUInt64BigEndian(span.Slice(8, 8), sessionId);
        BinaryPrimitives.WriteUInt64BigEndian(span.Slice(16, 8), sequence);
        BinaryPrimitives.WriteUInt64BigEndian(span.Slice(24, 8), timestampMs);
        BinaryPrimitives.WriteSingleBigEndian(span.Slice(32, 4), steering);
        BinaryPrimitives.WriteSingleBigEndian(span.Slice(36, 4), rawAngle);
        BinaryPrimitives.WriteSingleBigEndian(span.Slice(40, 4), accelerator);
        BinaryPrimitives.WriteSingleBigEndian(span.Slice(44, 4), brake);
        span[48] = flags;
        span[49] = gear;
        span[50] = dPad;
        span[51] = aux;
        uint crc = Crc32.Compute(span.Slice(0, 52));
        BinaryPrimitives.WriteUInt32BigEndian(span.Slice(52, 4), crc);
        return buffer;
    }

    public static byte[] EncodeAck(ulong timestampMs)
    {
        var buffer = new byte[AckPacketLength];
        Span<byte> span = buffer;
        BinaryPrimitives.WriteUInt32BigEndian(span.Slice(0, 4), AckMagic);
        BinaryPrimitives.WriteUInt64BigEndian(span.Slice(4, 8), timestampMs);
        return buffer;
    }

    private static float SanitizeFinite(float v) => float.IsFinite(v) ? v : 0.0f;

    private static float SanitizeRange(float v, float min, float max) =>
        float.IsFinite(v) ? Math.Clamp(v, min, max) : 0.0f;
}
