import Foundation

public struct DiagnosticLogEntry: Identifiable, Sendable {
    public let id = UUID()
    public let timestamp: Date
    public let category: String
    public let message: String
}

public final class DiagnosticsRecorder: @unchecked Sendable {
    private let queue = DispatchQueue(label: "com.apexdrive.diagnostics")
    private var entries: [DiagnosticLogEntry] = []
    private let maxEntries = 200

    public init() {}

    public func record(category: String, message: String) {
        let entry = DiagnosticLogEntry(timestamp: Date(), category: category, message: message)
        queue.sync {
            entries.insert(entry, at: 0)
            if entries.count > maxEntries {
                entries.removeLast(entries.count - maxEntries)
            }
        }
    }

    public func snapshot() -> [DiagnosticLogEntry] {
        queue.sync { entries }
    }

    public func clear() {
        queue.sync { entries.removeAll() }
    }
}
