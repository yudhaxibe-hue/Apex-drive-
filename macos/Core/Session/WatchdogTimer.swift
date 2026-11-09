import Foundation

public protocol WatchdogTimerDelegate: AnyObject {
    func watchdogDidExpire()
    func watchdogDidRecover()
}

public final class WatchdogTimer {
    public let timeoutSeconds: TimeInterval
    public private(set) var isStale: Bool = false
    public weak var delegate: WatchdogTimerDelegate?

    private var timer: Timer?
    private let queue = DispatchQueue(label: "com.apexdrive.watchdog", qos: .userInteractive)
    private var lastFeedTime: Date = Date()

    public init(timeoutSeconds: TimeInterval = 0.200) { // 200 ms
        self.timeoutSeconds = timeoutSeconds
    }

    public func feed() {
        queue.async {
            self.lastFeedTime = Date()
            if self.isStale {
                self.isStale = false
                DispatchQueue.main.async {
                    self.delegate?.watchdogDidRecover()
                }
            }
        }
    }

    public func start() {
        stop()
        DispatchQueue.main.async {
            self.timer = Timer.scheduledTimer(withTimeInterval: self.timeoutSeconds / 2.0, repeats: true) { [weak self] _ in
                self?.checkTimeout()
            }
        }
    }

    public func stop() {
        DispatchQueue.main.async {
            self.timer?.invalidate()
            self.timer = nil
        }
    }

    private func checkTimeout() {
        queue.async {
            let elapsed = Date().timeIntervalSince(self.lastFeedTime)
            if elapsed >= self.timeoutSeconds && !self.isStale {
                self.isStale = true
                DispatchQueue.main.async {
                    self.delegate?.watchdogDidExpire()
                }
            }
        }
    }
}
