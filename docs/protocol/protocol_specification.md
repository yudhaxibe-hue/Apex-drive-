# ApexDrive Binary Wireless Protocol Specification (Version 1.0)

## 1. Transport Overview
- **Primary Data Channel**: UDP on port `53535` for ultra-low latency controller-state telemetry (~50 to 120 Hz).
- **Packet Size**: Exactly **56 bytes** per state packet (52-byte payload + 4-byte CRC32).
- **Reverse Telemetry Ack**: 12-byte `"ACK1"` (`0x41434B31`) + echoed `uint64 timestampMs` sent by macOS Companion on valid packet verification for live phone RTT measurement.
- **Byte Order**: Big-Endian (Network Byte Order).

## 2. Binary Packet Layout (56 Bytes)

| Offset | Field | Type | Description |
|---|---|---|---|
| `0..3` | `magic` | `uint32` | Constant `0x41504558` ("APEX") |
| `4` | `version` | `uint8` | Protocol version (current: `1`) |
| `5` | `packetType` | `uint8` | `0x01` = State, `0x02` = Heartbeat, `0x10` = PairRequest, `0x11` = PairResponse |
| `6..7` | `reserved` | `uint16` | Reserved for future expansion (0x0000) |
| `8..15` | `sessionId` | `uint64` | Unique 64-bit session token generated at pairing |
| `16..23` | `sequence` | `uint64` | Monotonically increasing sequence number |
| `24..31` | `timestampMs`| `uint64` | Monotonic clock timestamp in milliseconds |
| `32..35` | `steering` | `float32` | Normalized steering in `[-1.0, 1.0]` |
| `36..39` | `rawAngle` | `float32` | Physical rotation twist angle in degrees |
| `40..43` | `accelerator`| `float32` | Normalized analog gas pedal in `[0.0, 1.0]` |
| `44..47` | `brake` | `float32` | Normalized analog brake pedal in `[0.0, 1.0]` |
| `48` | `flags` | `uint8` | Bit 0: Handbrake, Bit 1: Calibrated, Bit 2: Sensor Valid, Bit 3: App Active, Bit 4: Paddle (-), Bit 5: Paddle (+) |
| `49` | `gear` | `uint8` | 0: Park, 1: Reverse, 2: Neutral, 3: Drive |
| `50` | `dPad` | `uint8` | 0: None, 1: Up, 2: Down, 3: Left, 4: Right |
| `51` | `aux` | `uint8` | Bit 0: Headlights, Bit 1: Camera, Bit 2: Left Turn*, Bit 3: Right Turn*, Bit 4: Horn, Bit 5: Front Diff Lock, Bit 6: Rear Diff Lock (*Mutually exclusive; both active simultaneously is invalid) |
| `52..55` | `checksum` | `uint32` | CRC32 checksum over bytes `0..51` |

Total Packet Length: **56 bytes** (including 4-byte CRC32).

## 3. Reliability & Watchdog Rules
- Duplicate & Stale Rejection: If incoming `sequence <= lastSequence` or `timestampMs < lastTimestampMs`, packet is rejected.
- Watchdog Timeout: If no valid packet arrives within **200 ms**, the Mac Companion immediately neutralizes all steering, pedal, and button outputs to 0.0.
