import Foundation
import Combine
import Darwin
#if canImport(AppKit)
import AppKit
#endif
import ApexDriveCore

public enum AppAppearanceMode: String, Codable, CaseIterable, Identifiable {
    case system = "System"
    case dark = "Dark"
    case light = "Light"

    public var id: String { rawValue }
}

public struct LiveControllerSnapshot: Equatable, Sendable {
    public var steering: Float = 0.0
    public var rawAngle: Float = 0.0
    public var accelerator: Float = 0.0
    public var brake: Float = 0.0
    public var handbrake: Bool = false
    public var calibrationValid: Bool = false
    public var gearLabel: String = "P"
    public var dPadLabel: String = "NONE"
    public var turnIndicator: TurnIndicatorState = .off
    public var headlightsOn: Bool = false
    public var cameraViewToggle: Bool = false
    public var hornActive: Bool = false
    public var frontDiffLock: Bool = false
    public var rearDiffLock: Bool = false
    public var paddleMinusActive: Bool = false
    public var paddlePlusActive: Bool = false

    public init() {}

    public init(packet: ControllerPacket) {
        self.steering = packet.steering
        self.rawAngle = packet.rawAngle
        self.accelerator = packet.accelerator
        self.brake = packet.brake
        self.handbrake = packet.isHandbrakeEngaged
        self.calibrationValid = packet.isCalibrationValid
        self.gearLabel = packet.gearLabel
        self.dPadLabel = packet.dPadLabel
        self.turnIndicator = packet.turnIndicatorState
        self.headlightsOn = packet.headlightsOn
        self.cameraViewToggle = packet.cameraViewToggle
        self.hornActive = packet.hornActive
        self.frontDiffLock = packet.frontDiffLock
        self.rearDiffLock = packet.rearDiffLock
        self.paddleMinusActive = packet.isPaddleMinusActive
        self.paddlePlusActive = packet.isPaddlePlusActive
    }
}

@MainActor
public final class CompanionCoordinator: ObservableObject, UdpReceiverDelegate, WebSocketReceiverDelegate, SessionManagerDelegate, TelemetryButtonBoxDelegate {
    @Published public private(set) var isListening: Bool = false
    @Published public private(set) var isPhoneConnected: Bool = false
    @Published public private(set) var phoneIpAddress: String = "Not connected"
    @Published public private(set) var liveSnapshot = LiveControllerSnapshot()
    @Published public private(set) var metrics = SessionMetrics()
    @Published public private(set) var foregroundApp: ForegroundAppInfo = .none
    @Published public private(set) var lastExternalApp: ForegroundAppInfo?
    @Published public private(set) var activeProfile: GameProfile?
    @Published public private(set) var routingStatus: RoutingStatus = .idle
    @Published public private(set) var adapterAvailability: AdapterAvailability = .ready
    @Published public private(set) var virtualGamepadAvailability: AdapterAvailability = .blocked(reason: "Evaluating M5 feasibility...")
    @Published public private(set) var virtualGamepadReport: VirtualGamepadFeasibilityReport
    @Published public private(set) var isAccessibilityGranted: Bool = false
    @Published public private(set) var isEmergencyDisabled: Bool = false
    @Published public private(set) var profiles: [GameProfile] = []
    @Published public private(set) var profileStoreError: String?
    @Published public private(set) var logs: [DiagnosticLogEntry] = []
    @Published public private(set) var localIpAddresses: [String] = []
    @Published public private(set) var heldKeySummary: String = "Idle"
    @Published public var useSimulatorTelemetry: Bool = false {
        didSet {
            telemetryServer.useSimulatorTelemetry = useSimulatorTelemetry
            if !useSimulatorTelemetry {
                telemetryServer.resetSimulatorInputs()
            }
        }
    }
    @Published public var estimateTelemetryFromController: Bool = true {
        didSet { telemetryServer.estimateTelemetryFromController = estimateTelemetryFromController }
    }
    @Published public var transmissionMode: TransmissionMode = .simpleAuto {
        didSet {
            keyboardAdapter.transmissionMode = transmissionMode
            telemetryServer.transmissionMode = transmissionMode.rawValue
        }
    }
    @Published public var appearanceMode: AppAppearanceMode = .system {
        didSet { UserDefaults.standard.set(appearanceMode.rawValue, forKey: "apexdrive.appearanceMode") }
    }
    @Published public private(set) var keymapEntries: [KeymapActionEntry] = []
    @Published public private(set) var usbAdbStatus: String = "Not linked"
    @Published public private(set) var usbAdbConnected: Bool = false
    @Published public var manualProfileOverrideId: String? {
        didSet {
            router.manualProfileOverrideId = manualProfileOverrideId
            refreshRoutingPreview()
        }
    }

    public let port: UInt16 = 53535
    public let wsPort: UInt16 = 53536
    private let receiver: UdpReceiver
    private let wsReceiver: WebSocketReceiver
    private let discoveryResponder: UdpDiscoveryResponder
    private let telemetryServer: TelemetryButtonBoxServer
    private let sessionManager: SessionManager
    private let foregroundDetector: WorkspaceForegroundAppDetector
    private let profileStore: ProfileStore
    private let keyboardAdapter: KeyboardMouseAdapter
    private let virtualGamepadAdapter: VirtualGamepadAdapter
    private let diagnostics: DiagnosticsRecorder
    private let router: InputRouter
    private var permissionTimer: Timer?
    private var lastUiRefreshTimestamp: TimeInterval = 0
    private final class ButtonBoxGate: @unchecked Sendable {
        private let lock = NSLock()
        private var emergencyDisabled = false
        private var selfFocused = false
        private var hasActiveProfile = false

        func update(emergencyDisabled: Bool, selfFocused: Bool, hasActiveProfile: Bool) {
            lock.lock()
            self.emergencyDisabled = emergencyDisabled
            self.selfFocused = selfFocused
            self.hasActiveProfile = hasActiveProfile
            lock.unlock()
        }

        func snapshot() -> (emergencyDisabled: Bool, selfFocused: Bool, hasActiveProfile: Bool) {
            lock.lock()
            defer { lock.unlock() }
            return (emergencyDisabled, selfFocused, hasActiveProfile)
        }
    }

    private var cachedForegroundBundleId: String?
    private var cachedResolvedProfile: GameProfile?
    private let buttonBoxGate = ButtonBoxGate()

    public init() {
        self.receiver = UdpReceiver(port: 53535)
        self.wsReceiver = WebSocketReceiver(port: 53536)
        self.telemetryServer = TelemetryButtonBoxServer(port: 53537)
        self.discoveryResponder = UdpDiscoveryResponder(discoveryPort: 53538) {
            Self.discoverLocalIPv4Addresses().compactMap { $0.components(separatedBy: ": ").last }
        }
        self.sessionManager = SessionManager(watchdogTimeoutSeconds: 0.200)
        self.foregroundDetector = WorkspaceForegroundAppDetector()
        self.profileStore = ProfileStore()
        self.keyboardAdapter = KeyboardMouseAdapter()
        let vPadAdapter = VirtualGamepadAdapter()
        self.virtualGamepadAdapter = vPadAdapter
        self.virtualGamepadReport = vPadAdapter.latestReport
        self.diagnostics = DiagnosticsRecorder()
        self.router = InputRouter(
            keyboardAdapter: keyboardAdapter,
            virtualGamepadAdapter: virtualGamepadAdapter,
            profileStore: profileStore,
            diagnostics: diagnostics
        )

        self.receiver.delegate = self
        self.wsReceiver.delegate = self
        self.telemetryServer.delegate = self
        self.sessionManager.delegate = self

        self.foregroundApp = foregroundDetector.currentApp
        if let bid = foregroundDetector.currentApp.bundleIdentifier, bid != Bundle.main.bundleIdentifier {
            self.lastExternalApp = foregroundDetector.currentApp
        }
        self.profiles = profileStore.profiles
        self.profileStoreError = profileStore.storeFailureReason
        self.localIpAddresses = Self.discoverLocalIPv4Addresses()
        self.keymapEntries = keyboardAdapter.keymapStore.allEntries()
        if let savedApp = UserDefaults.standard.string(forKey: "apexdrive.appearanceMode"),
           let mode = AppAppearanceMode(rawValue: savedApp) {
            self.appearanceMode = mode
        }
        self.telemetryServer.estimateTelemetryFromController = self.estimateTelemetryFromController
        self.telemetryServer.transmissionMode = self.transmissionMode.rawValue
        self.keyboardAdapter.transmissionMode = self.transmissionMode
        self.keyboardAdapter.keymapStore.onChange = { [weak self] in
            Task { @MainActor [weak self] in
                guard let self = self else { return }
                self.keymapEntries = self.keyboardAdapter.keymapStore.allEntries()
            }
        }

        foregroundDetector.onForegroundAppChanged = { [weak self] app in
            Task { @MainActor in
                self?.handleForegroundAppChanged(app)
            }
        }
        foregroundDetector.startObserving()

        refreshPermissions()
        refreshRoutingPreview()

        permissionTimer = Timer.scheduledTimer(withTimeInterval: 1.5, repeats: true) { [weak self] _ in
            Task { @MainActor in
                self?.refreshPermissions()
            }
        }

        startReceiver()
    }

    public func startReceiver() {
        do {
            sessionManager.start()
            try receiver.start()
            try? wsReceiver.start()
            try? telemetryServer.start()
            discoveryResponder.start()
            isListening = true
            diagnostics.record(category: "Transport", message: "UDP :53535, Discovery :53538, WS :53536, Telemetry/Buttons :53537 listening")
            logs = diagnostics.snapshot()
        } catch {
            isListening = false
            diagnostics.record(category: "Error", message: "Failed to start listener: \(error.localizedDescription)")
            logs = diagnostics.snapshot()
        }
    }

    public func stopReceiver() {
        receiver.stop()
        wsReceiver.stop()
        telemetryServer.resetSimulatorInputs()
        telemetryServer.stop()
        discoveryResponder.stop()
        sessionManager.stop()
        router.releaseAll(reason: "Receiver stopped")
        isListening = false
        isPhoneConnected = false
        liveSnapshot = LiveControllerSnapshot()
        routingStatus = .idle
        heldKeySummary = keyboardAdapter.lastActionSummary
        logs = diagnostics.snapshot()
    }

    public func toggleEmergencyDisable() {
        isEmergencyDisabled.toggle()
        router.isEmergencyDisabled = isEmergencyDisabled
        if isEmergencyDisabled {
            routingStatus = .emergencyDisabled
            heldKeySummary = keyboardAdapter.lastActionSummary
            diagnostics.record(category: "Safety", message: "EMERGENCY DISABLE activated by user")
        } else {
            diagnostics.record(category: "Safety", message: "Controller output re-enabled by user")
            refreshRoutingPreview()
        }
        logs = diagnostics.snapshot()
    }

    public func resetSession() {
        sessionManager.resetSession()
        telemetryServer.resetSimulatorInputs()
        isPhoneConnected = false
        liveSnapshot = LiveControllerSnapshot()
        diagnostics.record(category: "Session", message: "Active session reset — ready for fresh phone handshake")
        logs = diagnostics.snapshot()
    }

    public func requestAccessibilityPermission() {
        keyboardAdapter.requestPermission()
        diagnostics.record(category: "Permissions", message: "Prompted macOS Accessibility permission dialog")
        logs = diagnostics.snapshot()
        refreshPermissions()
    }

    public func refreshPermissions() {
        let granted = keyboardAdapter.availability.isUsable
        isAccessibilityGranted = granted
        adapterAvailability = keyboardAdapter.availability
        virtualGamepadAvailability = virtualGamepadAdapter.availability
        virtualGamepadReport = virtualGamepadAdapter.latestReport
    }

    public func runVirtualGamepadFeasibilityProbe() {
        let report = virtualGamepadAdapter.refreshFeasibilityProbe()
        virtualGamepadReport = report
        virtualGamepadAvailability = virtualGamepadAdapter.availability
        diagnostics.record(
            category: "M5 Probe",
            message: "Entitlement=\(report.hasVirtualHIDEntitlement) CoreHID=\(report.coreHIDResult.summary) GCControllers=\(report.gameControllersCount)"
        )
        logs = diagnostics.snapshot()
        refreshRoutingPreview()
    }

    @discardableResult
    public func saveProfile(_ profile: GameProfile) -> Result<Void, Error> {
        do {
            try profileStore.upsert(profile)
            profiles = profileStore.profiles
            profileStoreError = profileStore.storeFailureReason
            refreshRoutingPreview()
            diagnostics.record(category: "Profiles", message: "Saved profile '\(profile.displayName)'")
            logs = diagnostics.snapshot()
            return .success(())
        } catch {
            diagnostics.record(category: "Error", message: "Profile validation rejected: \(error.localizedDescription)")
            logs = diagnostics.snapshot()
            return .failure(error)
        }
    }

    public func duplicateProfile(_ profileId: String) -> GameProfile? {
        guard let copy = try? profileStore.duplicateProfile(profileId: profileId) else {
            return nil
        }
        profiles = profileStore.profiles
        profileStoreError = profileStore.storeFailureReason
        refreshRoutingPreview()
        diagnostics.record(category: "Profiles", message: "Duplicated profile -> '\(copy.displayName)'")
        logs = diagnostics.snapshot()
        return copy
    }

    public func deleteProfile(_ profileId: String) {
        if manualProfileOverrideId == profileId {
            manualProfileOverrideId = nil
        }
        profileStore.delete(profileId: profileId)
        profiles = profileStore.profiles
        refreshRoutingPreview()
        diagnostics.record(category: "Profiles", message: "Deleted profile ID '\(profileId)'")
        logs = diagnostics.snapshot()
    }

    public func resetProfilesToDefaults() {
        manualProfileOverrideId = nil
        profileStore.resetToBuiltInProfiles()
        profiles = profileStore.profiles
        profileStoreError = profileStore.storeFailureReason
        refreshRoutingPreview()
        diagnostics.record(category: "Profiles", message: "Recovered & reset profiles to built-in defaults")
        logs = diagnostics.snapshot()
    }

    public func exportProfilesJSON() -> String {
        guard let data = try? profileStore.exportJSON(),
              let str = String(data: data, encoding: .utf8) else {
            return "[]"
        }
        return str
    }

    public func exportProfilesJSONData() throws -> Data {
        try profileStore.exportJSON()
    }

    public func importProfilesJSON(_ jsonString: String) -> String {
        guard let data = jsonString.data(using: .utf8) else { return "Invalid UTF-8" }
        do {
            let count = try profileStore.importJSON(data)
            profiles = profileStore.profiles
            profileStoreError = profileStore.storeFailureReason
            refreshRoutingPreview()
            diagnostics.record(category: "Profiles", message: "Imported \(count) profile(s)")
            logs = diagnostics.snapshot()
            return "Imported \(count) profile(s)"
        } catch {
            return "Import rejected (fail-closed): \(error.localizedDescription)"
        }
    }

    public func clearLogs() {
        diagnostics.clear()
        logs = diagnostics.snapshot()
    }

    @discardableResult
    public func updateKeymapEntry(actionId: String, key: String) -> Bool {
        let ok = keyboardAdapter.keymapStore.setKey(key, for: actionId)
        if ok {
            keymapEntries = keyboardAdapter.keymapStore.allEntries()
            diagnostics.record(category: "Keymap", message: "Updated \(actionId) -> \(key)")
            logs = diagnostics.snapshot()
        }
        return ok
    }

    public func resetKeymapToDefaults() {
        keyboardAdapter.keymapStore.resetToDefaults()
        keymapEntries = keyboardAdapter.keymapStore.allEntries()
        diagnostics.record(category: "Keymap", message: "Reset all 58 keybindings to defaults")
        logs = diagnostics.snapshot()
    }

    public func testKeymapAction(_ actionId: String) -> (ok: Bool, reason: String) {
        let res = keyboardAdapter.triggerEts2Button(buttonId: actionId, action: "tap")
        diagnostics.record(category: "Keymap Test", message: "\(actionId): \(res.reason)")
        logs = diagnostics.snapshot()
        return res
    }

    public func enableUsbAdbLink() {
        usbAdbStatus = "Checking ADB..."
        DispatchQueue.global(qos: .userInitiated).async { [weak self] in
            let adbPath = Self.locateAdbExecutable()
            guard let adb = adbPath else {
                Task { @MainActor [weak self] in
                    self?.usbAdbConnected = false
                    self?.usbAdbStatus = "adb not found (install Android Platform Tools or Homebrew android-platform-tools)"
                }
                return
            }

            let devicesOut = Self.runProcess(executable: adb, arguments: ["devices"])
            let connectedLines = devicesOut
                .components(separatedBy: .newlines)
                .dropFirst()
                .filter { $0.contains("\tdevice") }

            guard !connectedLines.isEmpty else {
                Task { @MainActor [weak self] in
                    self?.usbAdbConnected = false
                    self?.usbAdbStatus = "No USB Android device detected (enable USB Debugging)"
                }
                return
            }

            let ports = ["tcp:53536", "tcp:53537", "tcp:5173"]
            var allOk = true
            for p in ports {
                let res = Self.runProcessExitCode(executable: adb, arguments: ["reverse", p, p])
                if res != 0 { allOk = false }
            }
            let serial = connectedLines[0].components(separatedBy: "\t").first ?? "Android"
            Task { @MainActor [weak self] in
                self?.usbAdbConnected = allOk
                self?.usbAdbStatus = allOk
                    ? "USB ADB Linked (\(serial)): 53536, 53537, 5173"
                    : "adb reverse failed on \(serial)"
                self?.diagnostics.record(category: "USB ADB", message: self?.usbAdbStatus ?? "")
                self?.logs = self?.diagnostics.snapshot() ?? []
            }
        }
    }

    private nonisolated static func locateAdbExecutable() -> String? {
        let home = FileManager.default.homeDirectoryForCurrentUser.path
        let candidates = [
            "/opt/homebrew/bin/adb",
            "/usr/local/bin/adb",
            "\(home)/Library/Android/sdk/platform-tools/adb"
        ]
        for path in candidates where FileManager.default.isExecutableFile(atPath: path) {
            return path
        }
        let which = runProcess(executable: "/usr/bin/which", arguments: ["adb"]).trimmingCharacters(in: .whitespacesAndNewlines)
        return which.isEmpty ? nil : which
    }

    private nonisolated static func runProcess(executable: String, arguments: [String]) -> String {
        let proc = Process()
        proc.executableURL = URL(fileURLWithPath: executable)
        proc.arguments = arguments
        let pipe = Pipe()
        proc.standardOutput = pipe
        proc.standardError = pipe
        do {
            try proc.run()
            proc.waitUntilExit()
            let data = pipe.fileHandleForReading.readDataToEndOfFile()
            return String(data: data, encoding: .utf8) ?? ""
        } catch {
            return ""
        }
    }

    private nonisolated static func runProcessExitCode(executable: String, arguments: [String]) -> Int32 {
        let proc = Process()
        proc.executableURL = URL(fileURLWithPath: executable)
        proc.arguments = arguments
        proc.standardOutput = Pipe()
        proc.standardError = Pipe()
        do {
            try proc.run()
            proc.waitUntilExit()
            return proc.terminationStatus
        } catch {
            return -1
        }
    }

    private func handleForegroundAppChanged(_ app: ForegroundAppInfo) {
        foregroundApp = app
        if let bid = app.bundleIdentifier, bid != Bundle.main.bundleIdentifier {
            lastExternalApp = app
        }
        let resolved = router.resolvedProfile(for: app)
        cachedForegroundBundleId = app.bundleIdentifier
        cachedResolvedProfile = resolved
        if activeProfile != resolved {
            activeProfile = resolved
        }
        if resolved == nil {
            router.releaseAll(reason: "Switched to unconfigured app \(app.displayName)")
        } else if app.bundleIdentifier == Bundle.main.bundleIdentifier {
            router.releaseAll(reason: "Switched focus to ApexDrive")
        }
        refreshRoutingPreview()
    }

    private func refreshRoutingPreview() {
        let resolved = router.resolvedProfile(for: foregroundApp)
        cachedForegroundBundleId = foregroundApp.bundleIdentifier
        cachedResolvedProfile = resolved
        if activeProfile != resolved {
            activeProfile = resolved
        }

        let newStatus: RoutingStatus
        if isEmergencyDisabled {
            newStatus = .emergencyDisabled
        } else if let storeErr = profileStoreError {
            newStatus = .profileCorruptOrIncompatible(reason: storeErr)
        } else if foregroundApp.bundleIdentifier == Bundle.main.bundleIdentifier {
            newStatus = .pausedSelfFocused
        } else if let profile = resolved {
            if profile.inputMode == .virtualGamepad {
                newStatus = .adapterUnavailable(virtualGamepadAvailability.statusDescription)
            } else if !adapterAvailability.isUsable {
                newStatus = .adapterUnavailable(adapterAvailability.statusDescription)
            } else {
                newStatus = .active(profileName: profile.displayName, adapterName: keyboardAdapter.displayName)
            }
        } else {
            newStatus = .unconfiguredApp(bundleId: foregroundApp.bundleIdentifier)
        }

        if routingStatus != newStatus {
            routingStatus = newStatus
        }
        buttonBoxGate.update(
            emergencyDisabled: isEmergencyDisabled,
            selfFocused: foregroundApp.bundleIdentifier == Bundle.main.bundleIdentifier,
            hasActiveProfile: resolved != nil
        )
        telemetryServer.hasActiveGameProfile = (resolved != nil)
        telemetryServer.activeGameName = (resolved?.profileId.contains("gta5") == true) ? "GTA V" : "ETS2"

        let summary = keyboardAdapter.lastActionSummary
        if heldKeySummary != summary {
            heldKeySummary = summary
        }
    }

    // MARK: - UdpReceiverDelegate (called on UDP queue)
    nonisolated public func udpReceiverDidReceiveData(_ data: Data, from address: String, sourcePort: UInt16) {
        sessionManager.processIncomingData(data, from: address)
    }

    // MARK: - WebSocketReceiverDelegate (called on WebSocket queue)
    nonisolated public func webSocketReceiverDidReceive(data: Data, from address: String, replyHandler: @escaping (Data) -> Void) {
        if data.count == PacketCodec.packetLength {
            sessionManager.processIncomingData(data, from: address)
            if let ts = try? PacketCodec.decode(data).timestampMs {
                let ack = PacketCodec.encodeAck(timestampMs: ts)
                replyHandler(ack)
            }
        } else if let json = try? JSONSerialization.jsonObject(with: data) as? [String: Any] {
            if let encoded = PacketCodec.encodeJSON(json) {
                sessionManager.processIncomingData(encoded, from: address)
                let ts = (json["timestampMs"] as? UInt64) ?? UInt64(Date().timeIntervalSince1970 * 1000)
                let ack = PacketCodec.encodeAck(timestampMs: ts)
                replyHandler(ack)
            }
        }
    }

    nonisolated public func webSocketReceiverClientDidDisconnect(address: String) {
        sessionManager.resetSession()
    }

    // MARK: - TelemetryButtonBoxDelegate (called on telemetry53537 queue)
    nonisolated public func telemetryServerDidReceiveButton(buttonId: String, action: String, sessionId: String, seq: UInt64) -> (status: String, reason: String) {
        let gate = buttonBoxGate.snapshot()

        if gate.emergencyDisabled {
            return ("blocked", "Emergency Disable is active")
        }
        if gate.selfFocused {
            return ("blocked", "Paused while ApexDrive window is focused")
        }
        if !gate.hasActiveProfile {
            return ("blocked", "No active game profile for foreground app")
        }
        if let activeSession = sessionManager.currentActiveSessionId() {
            let trimmed = sessionId.trimmingCharacters(in: .whitespacesAndNewlines)
            let parsedId: UInt64? = trimmed.hasPrefix("0x")
                ? UInt64(trimmed.dropFirst(2), radix: 16)
                : UInt64(trimmed)
            if let parsed = parsedId, parsed != 0, parsed != activeSession {
                return ("blocked", "Session mismatch (reset session on Mac to switch controller)")
            }
        }

        let res = keyboardAdapter.triggerEts2Button(buttonId: buttonId, action: action)
        return res.ok ? ("ok", res.reason) : ("blocked", res.reason)
    }

    nonisolated public func telemetryServerDidRequestReleaseAll() {
        Task { @MainActor [weak self] in
            self?.router.releaseAll(reason: "Mobile client requested release_all")
        }
    }

    nonisolated public func telemetryServerDidReceiveMouseMove(dx: Double, dy: Double, sessionId: String) {
        let gate = buttonBoxGate.snapshot()
        guard !gate.emergencyDisabled else { return }
        _ = keyboardAdapter.performMouseMove(dx: dx, dy: dy)
    }

    nonisolated public func telemetryServerDidReceiveMouseClick(button: String, action: String, sessionId: String) {
        let gate = buttonBoxGate.snapshot()
        guard !gate.emergencyDisabled else { return }
        _ = keyboardAdapter.performMouseClick(button: button, action: action)
    }

    nonisolated public func telemetryServerDidReceiveMouseScroll(dx: Double, dy: Double, sessionId: String) {
        let gate = buttonBoxGate.snapshot()
        guard !gate.emergencyDisabled else { return }
        _ = keyboardAdapter.performMouseScroll(dx: dx, dy: dy)
    }

    nonisolated public func telemetryServerDidSetTransmissionMode(_ mode: String) {
        let parsed: TransmissionMode = (mode == "real_auto") ? .realAuto : .simpleAuto
        Task { @MainActor [weak self] in
            self?.transmissionMode = parsed
        }
    }

    nonisolated public func telemetryServerGetKeymapEntries() -> [KeymapActionEntry] {
        keyboardAdapter.keymapStore.allEntries()
    }

    nonisolated public func telemetryServerSetKeymap(actionId: String?, key: String?, map: [String: String]?) -> [KeymapActionEntry] {
        if let map = map {
            _ = keyboardAdapter.keymapStore.applyMap(map)
        }
        if let actionId = actionId, let key = key {
            _ = keyboardAdapter.keymapStore.setKey(key, for: actionId)
        }
        let updated = keyboardAdapter.keymapStore.allEntries()
        Task { @MainActor [weak self] in
            self?.keymapEntries = updated
        }
        return updated
    }

    nonisolated public func telemetryServerResetKeymap() -> [KeymapActionEntry] {
        keyboardAdapter.keymapStore.resetToDefaults()
        let updated = keyboardAdapter.keymapStore.allEntries()
        Task { @MainActor [weak self] in
            self?.keymapEntries = updated
        }
        return updated
    }

    // MARK: - SessionManagerDelegate (called on SessionManager queue)
    nonisolated public func sessionDidReceiveState(_ packet: ControllerPacket, metrics: SessionMetrics, sourceAddress: String) {
        Task { @MainActor [weak self] in
            guard let self = self else { return }

            // 1. Always execute input routing at zero UI-throttle delay!
            let newRoutingStatus = self.router.routePacket(packet, foregroundApp: self.foregroundApp)
            let newHeldSummary = self.keyboardAdapter.lastActionSummary

            if self.useSimulatorTelemetry || (self.estimateTelemetryFromController && self.activeProfile != nil) {
                let turnCode: UInt8 = packet.turnIndicatorState == .left ? 1 : (packet.turnIndicatorState == .right ? 2 : 0)
                self.telemetryServer.updateSimulatorInputs(
                    throttle: Double(packet.accelerator),
                    brake: Double(packet.brake),
                    handbrake: packet.isHandbrakeEngaged,
                    gear: packet.gear,
                    turnIndicator: turnCode,
                    headlights: packet.headlightsOn
                )
            }

            // 2. Immediately publish discrete state transitions ONLY when changed (eliminates ~500 redundant SwiftUI invalidations/s)
            if !self.isPhoneConnected {
                self.isPhoneConnected = true
            }
            if self.phoneIpAddress != sourceAddress {
                self.phoneIpAddress = sourceAddress
            }
            if self.routingStatus != newRoutingStatus {
                self.routingStatus = newRoutingStatus
            }
            if self.heldKeySummary != newHeldSummary {
                self.heldKeySummary = newHeldSummary
            }
            if self.cachedForegroundBundleId != self.foregroundApp.bundleIdentifier {
                let resolved = self.router.resolvedProfile(for: self.foregroundApp)
                self.cachedForegroundBundleId = self.foregroundApp.bundleIdentifier
                self.cachedResolvedProfile = resolved
                if self.activeProfile != resolved {
                    self.activeProfile = resolved
                }
            }

            // 3. Publish continuous UI telemetry gauges cleanly:
            //    - ~20 Hz (50ms) while ApexDrive window is active (smooth Input Monitor)
            //    - ~2 Hz (500ms) while user is actively driving inside a background/external game (minimal CPU impact)
            //    Note: discrete button/gear/indicator edges always update immediately, and router.routePacket ran above at 0ms delay.
            let nextSnapshot = LiveControllerSnapshot(packet: packet)
            let discreteEdge = nextSnapshot.turnIndicator != self.liveSnapshot.turnIndicator
                || nextSnapshot.gearLabel != self.liveSnapshot.gearLabel
                || nextSnapshot.handbrake != self.liveSnapshot.handbrake
                || nextSnapshot.hornActive != self.liveSnapshot.hornActive
                || nextSnapshot.dPadLabel != self.liveSnapshot.dPadLabel
                || nextSnapshot.headlightsOn != self.liveSnapshot.headlightsOn
                || nextSnapshot.cameraViewToggle != self.liveSnapshot.cameraViewToggle
                || nextSnapshot.paddleMinusActive != self.liveSnapshot.paddleMinusActive
                || nextSnapshot.paddlePlusActive != self.liveSnapshot.paddlePlusActive

            #if canImport(AppKit)
            let isUiVisibleActive = NSApp.isActive
            #else
            let isUiVisibleActive = true
            #endif
            let uiInterval = isUiVisibleActive ? 0.050 : 0.500

            let now = ProcessInfo.processInfo.systemUptime
            if discreteEdge || (now - self.lastUiRefreshTimestamp) >= uiInterval {
                self.lastUiRefreshTimestamp = now
                if self.liveSnapshot != nextSnapshot {
                    self.liveSnapshot = nextSnapshot
                }
                if self.metrics != metrics {
                    self.metrics = metrics
                }
            }
        }
    }

    nonisolated public func sessionDidNeutralizeInputs(reason: String) {
        Task { @MainActor [weak self] in
            guard let self = self else { return }
            self.router.releaseAll(reason: reason)
            self.telemetryServer.resetSimulatorInputs()
            self.isPhoneConnected = false
            self.liveSnapshot = LiveControllerSnapshot()
            self.heldKeySummary = self.keyboardAdapter.lastActionSummary
            self.refreshRoutingPreview()
            self.logs = self.diagnostics.snapshot()
        }
    }

    private static func discoverLocalIPv4Addresses() -> [String] {
        var result: [String] = []
        var ifaddr: UnsafeMutablePointer<ifaddrs>?
        guard getifaddrs(&ifaddr) == 0, let firstAddr = ifaddr else { return result }
        defer { freeifaddrs(ifaddr) }

        var ptr: UnsafeMutablePointer<ifaddrs>? = firstAddr
        while let current = ptr {
            let interface = current.pointee
            let addrFamily = interface.ifa_addr.pointee.sa_family
            if addrFamily == UInt8(AF_INET) {
                let name = String(cString: interface.ifa_name)
                if name != "lo0" {
                    var hostname = [CChar](repeating: 0, count: Int(NI_MAXHOST))
                    if getnameinfo(interface.ifa_addr, socklen_t(interface.ifa_addr.pointee.sa_len),
                                   &hostname, socklen_t(hostname.count), nil, 0, NI_NUMERICHOST) == 0 {
                        let ip = String(cString: hostname)
                        if !ip.hasPrefix("169.254.") {
                            result.append("\(name): \(ip)")
                        }
                    }
                }
            }
            ptr = interface.ifa_next
        }
        return result
    }
}
