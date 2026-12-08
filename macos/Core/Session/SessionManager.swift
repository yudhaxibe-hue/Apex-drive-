import Foundation

public struct SessionMetrics: Equatable, Sendable {
    public var totalPacketsReceived: UInt64 = 0
    public var droppedPackets: UInt64 = 0
    public var outOfOrderPackets: UInt64 = 0
    public var rejectedInvalidPackets: UInt64 = 0
    public var wrongSessionPackets: UInt64 = 0
    public var currentPacketRateHz: Double = 0.0
    public var lastLatencyMs: Double = 0.0
    public var sourceAddress: String = ""

    public init() {}
}

public protocol SessionManagerDelegate: AnyObject {
    func sessionDidReceiveState(_ packet: ControllerPacket, metrics: SessionMetrics, sourceAddress: String)
    func sessionDidNeutralizeInputs(reason: String)
}

public final class SessionManager: WatchdogTimerDelegate, @unchecked Sendable {
    public private(set) var activeSessionId: UInt64?
    public private(set) var lastSequence: UInt64 = 0
    public private(set) var metrics = SessionMetrics()
    public private(set) var isWatchdogStale: Bool = false
    public weak var delegate: SessionManagerDelegate?

    public let watchdog: WatchdogTimer
    private let queue = DispatchQueue(label: "com.apexdrive.sessionmanager", qos: .userInteractive)
    private var packetCountInInterval: UInt64 = 0
    private var lastRateCalcTime = Date()
    private var lastPacketArrivalTime: Date?

    public init(watchdogTimeoutSeconds: TimeInterval = 0.200) {
        self.watchdog = WatchdogTimer(timeoutSeconds: watchdogTimeoutSeconds)
        self.watchdog.delegate = self
    }

    public func start() {
        watchdog.start()
    }

    public func stop() {
        watchdog.stop()
        queue.sync {
            activeSessionId = nil
            lastSequence = 0
            isWatchdogStale = false
            metrics = SessionMetrics()
            packetCountInInterval = 0
            lastPacketArrivalTime = nil
        }
    }

    public func currentActiveSessionId() -> UInt64? {
        queue.sync { activeSessionId }
    }

    /// Explicitly allows pairing/reconnecting from a fresh Android session (Section 6.3).
    public func resetSession() {
        queue.sync {
            activeSessionId = nil
            lastSequence = 0
            isWatchdogStale = false
            packetCountInInterval = 0
            lastPacketArrivalTime = nil
        }
        delegate?.sessionDidNeutralizeInputs(reason: "Session reset requested")
    }

    public func processIncomingData(_ data: Data, from sourceAddress: String = "unknown") {
        queue.async {
            self.processIncomingLocked(data, from: sourceAddress)
        }
    }

    /// Synchronous entry point useful for deterministic unit testing.
    public func processIncomingDataSync(_ data: Data, from sourceAddress: String = "127.0.0.1") {
        queue.sync {
            self.processIncomingLocked(data, from: sourceAddress)
        }
    }

    private func processIncomingLocked(_ data: Data, from sourceAddress: String) {
        do {
            let packet = try PacketCodec.decode(data)

            // Reject another sender's active session while current stream is live & fresh;
            // allow clean handoff if watchdog already timed out and neutralized previous session.
            if activeSessionId == nil || isWatchdogStale {
                if activeSessionId != packet.sessionId {
                    activeSessionId = packet.sessionId
                    lastSequence = 0
                }
            } else if activeSessionId != packet.sessionId {
                metrics.wrongSessionPackets += 1
                return
            }

            // Sequence check (allow sequence==1 reset only across new session)
            if lastSequence > 0 && packet.sequence <= lastSequence {
                metrics.outOfOrderPackets += 1
                return
            }

            if lastSequence > 0 && packet.sequence > lastSequence + 1 {
                metrics.droppedPackets += (packet.sequence - lastSequence - 1)
            }

            let now = Date()
            if let prev = lastPacketArrivalTime {
                let interArrivalMs = now.timeIntervalSince(prev) * 1000.0
                metrics.lastLatencyMs = interArrivalMs
            }
            lastPacketArrivalTime = now

            lastSequence = packet.sequence
            metrics.totalPacketsReceived += 1
            metrics.sourceAddress = sourceAddress
            isWatchdogStale = false
            packetCountInInterval += 1

            watchdog.feed()

            let elapsed = now.timeIntervalSince(lastRateCalcTime)
            if elapsed >= 0.5 {
                metrics.currentPacketRateHz = Double(packetCountInInterval) / elapsed
                packetCountInInterval = 0
                lastRateCalcTime = now
            }

            let snapshot = metrics
            delegate?.sessionDidReceiveState(packet, metrics: snapshot, sourceAddress: sourceAddress)
        } catch {
            metrics.rejectedInvalidPackets += 1
        }
    }

    // MARK: - WatchdogTimerDelegate
    public func watchdogDidExpire() {
        queue.sync {
            self.isWatchdogStale = true
            self.metrics.currentPacketRateHz = 0.0
        }
        delegate?.sessionDidNeutralizeInputs(reason: "Watchdog timeout (> \(Int(watchdog.timeoutSeconds * 1000)) ms)")
    }

    public func watchdogDidRecover() {
        queue.async {
            self.isWatchdogStale = false
        }
    }
}
