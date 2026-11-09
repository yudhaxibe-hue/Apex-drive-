import Foundation

public struct SessionMetrics {
    public var totalPacketsReceived: UInt64 = 0
    public var droppedPackets: UInt64 = 0
    public var outOfOrderPackets: UInt64 = 0
    public var currentPacketRateHz: Double = 0.0
    public var lastLatencyMs: Double = 0.0
}

public protocol SessionManagerDelegate: AnyObject {
    func sessionDidReceiveState(_ packet: ControllerPacket)
    func sessionDidNeutralizeInputs()
}

public final class SessionManager: WatchdogTimerDelegate {
    public private(set) var activeSessionId: UInt64?
    public private(set) var lastSequence: UInt64 = 0
    public private(set) var metrics = SessionMetrics()
    public weak var delegate: SessionManagerDelegate?

    private let watchdog: WatchdogTimer
    private var packetCountInInterval: UInt64 = 0
    private var lastRateCalcTime = Date()

    public init(watchdogTimeoutSeconds: TimeInterval = 0.200) {
        self.watchdog = WatchdogTimer(timeoutSeconds: watchdogTimeoutSeconds)
        self.watchdog.delegate = self
    }

    public func start() {
        watchdog.start()
    }

    public func stop() {
        watchdog.stop()
        activeSessionId = nil
        lastSequence = 0
    }

    public func processIncomingData(_ data: Data) {
        do {
            let packet = try PacketCodec.decode(data)

            // Session check
            if activeSessionId == nil {
                activeSessionId = packet.sessionId
            } else if activeSessionId != packet.sessionId {
                // Ignore packets from stale session
                return
            }

            // Sequence check
            if packet.sequence <= lastSequence && lastSequence > 0 {
                metrics.outOfOrderPackets += 1
                return
            }

            if lastSequence > 0 && packet.sequence > lastSequence + 1 {
                metrics.droppedPackets += (packet.sequence - lastSequence - 1)
            }

            lastSequence = packet.sequence
            metrics.totalPacketsReceived += 1
            packetCountInInterval += 1

            // Feed watchdog
            watchdog.feed()

            // Update Hz metrics periodically
            let now = Date()
            let elapsed = now.timeIntervalSince(lastRateCalcTime)
            if elapsed >= 1.0 {
                metrics.currentPacketRateHz = Double(packetCountInInterval) / elapsed
                packetCountInInterval = 0
                lastRateCalcTime = now
            }

            delegate?.sessionDidReceiveState(packet)
        } catch {
            // Malformed packet dropped
        }
    }

    // MARK: - WatchdogTimerDelegate
    public func watchdogDidExpire() {
        delegate?.sessionDidNeutralizeInputs()
    }

    public func watchdogDidRecover() {
        // Telemetry restored
    }
}
