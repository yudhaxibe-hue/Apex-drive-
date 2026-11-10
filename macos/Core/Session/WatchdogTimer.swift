import Foundation

public protocol WatchdogTimerDelegate: AnyObject {
    func watchdogDidExpire()
    func watchdogDidRecover()
}

/// Deterministic serial-queue watchdog timer using DispatchSourceTimer so it functions reliably
/// both inside GUI SwiftUI RunLoops and headless test suites.
public final class WatchdogTimer: @unchecked Sendable {
    public let timeoutSeconds: TimeInterval
    public private(set) var isStale: Bool = false
    public weak var delegate: WatchdogTimerDelegate?

    private var timer: DispatchSourceTimer?
    private let queue = DispatchQueue(label: "com.apexdrive.watchdog", qos: .userInteractive)
    private var lastFeedTime: Date?
    private var hasReceivedAnyPacket: Bool = false

    public init(timeoutSeconds: TimeInterval = 0.200) {
        self.timeoutSeconds = timeoutSeconds
    }

    public func feed() {
        queue.async {
            self.lastFeedTime = Date()
            self.hasReceivedAnyPacket = true
            if self.isStale {
                self.isStale = false
                self.delegate?.watchdogDidRecover()
            }
        }
    }

    public func start() {
        queue.async { [weak self] in
            guard let self else { return }
            self.stopLocked()
            let intervalNs = UInt64((self.timeoutSeconds / 2.0) * 1_000_000_000.0)
            let source = DispatchSource.makeTimerSource(queue: self.queue)
            source.schedule(deadline: .now() + .nanoseconds(Int(intervalNs)), repeating: .nanoseconds(Int(intervalNs)))
            source.setEventHandler { [weak self] in
                self?.checkTimeoutLocked()
            }
            self.timer = source
            source.resume()
        }
    }

    public func stop() {
        queue.async {
            self.stopLocked()
            self.hasReceivedAnyPacket = false
            self.lastFeedTime = nil
            self.isStale = false
        }
    }

    /// Synchronous evaluation helper for deterministic tests
    public func evaluateTimeout(at now: Date) -> Bool {
        queue.sync {
            guard hasReceivedAnyPacket, let last = lastFeedTime else {
                return false
            }
            let elapsed = now.timeIntervalSince(last)
            if elapsed >= timeoutSeconds && !isStale {
                isStale = true
                delegate?.watchdogDidExpire()
                return true
            }
            return isStale
        }
    }

    private func stopLocked() {
        timer?.setEventHandler {}
        timer?.cancel()
        timer = nil
    }

    private func checkTimeoutLocked() {
        guard hasReceivedAnyPacket, let last = lastFeedTime else { return }
        let elapsed = Date().timeIntervalSince(last)
        if elapsed >= timeoutSeconds && !isStale {
            isStale = true
            delegate?.watchdogDidExpire()
        }
    }
}
