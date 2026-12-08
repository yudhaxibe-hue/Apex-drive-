using ApexDrive.Core.Protocol;
using Xunit;

namespace ApexDrive.Core.Tests;

public sealed class ApexPacketCodecTests
{
    [Fact]
    public void EncodeAndDecode_RoundTrips56BytePacket()
    {
        byte[] raw = ApexPacketCodec.Encode(
            sessionId: 849201,
            sequence: 42,
            timestampMs: 1733660000123,
            steering: -0.45f,
            rawAngle: -202.5f,
            accelerator: 0.72f,
            brake: 0.0f,
            flags: 0x0F,
            gear: 3,
            dPad: 2,
            aux: 0x05
        );

        Assert.Equal(56, raw.Length);
        var decoded = ApexPacketCodec.Decode(raw);
        Assert.Equal(849201UL, decoded.SessionId);
        Assert.Equal(42UL, decoded.Sequence);
        Assert.Equal(-0.45f, decoded.Steering, 3);
        Assert.Equal(0.72f, decoded.Accelerator, 3);
        Assert.True(decoded.IsHandbrakeEngaged);
        Assert.Equal("D", decoded.GearLabel);
        Assert.Equal(TurnIndicatorState.Left, decoded.TurnIndicatorState);
    }

    [Fact]
    public void Decode_RejectsCorruptedCrc()
    {
        byte[] raw = ApexPacketCodec.Encode(1, 1, 1000, 0f, 0f, 0f, 0f);
        raw[35] ^= 0xFF;
        Assert.Throws<PacketDecodeException>(() => ApexPacketCodec.Decode(raw));
    }
}
