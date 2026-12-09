import SwiftUI
import AppKit
import CoreImage.CIFilterBuiltins
import UniformTypeIdentifiers
import ApexDriveCore

final class ApexDriveAppDelegate: NSObject, NSApplicationDelegate {
    func applicationDidFinishLaunching(_ notification: Notification) {
        NSApp.setActivationPolicy(.regular)
        NSApp.activate(ignoringOtherApps: true)
    }

    func applicationShouldTerminateAfterLastWindowClosed(_ sender: NSApplication) -> Bool {
        true
    }
}

enum SidebarTab: String, CaseIterable, Identifiable {
    case home = "Home"
    case inputMonitor = "Input Monitor"
    case gameDetection = "Game Detection"
    case profiles = "Profiles"
    case keymapping = "Keymapping"
    case connection = "Connection"
    case settings = "Settings"

    var id: String { rawValue }

    var symbolName: String {
        switch self {
        case .home: return "gauge.with.needle"
        case .inputMonitor: return "steeringwheel"
        case .gameDetection: return "app.badge.checkmark"
        case .profiles: return "slider.horizontal.3"
        case .keymapping: return "keyboard"
        case .connection: return "wifi"
        case .settings: return "gearshape"
        }
    }
}

@main
struct ApexDriveApp: App {
    @NSApplicationDelegateAdaptor(ApexDriveAppDelegate.self) var appDelegate
    @StateObject private var coordinator = CompanionCoordinator()
    @State private var selectedTab: SidebarTab = .home

    var body: some Scene {
        WindowGroup("ApexDrive Companion") {
            MainCompanionView(coordinator: coordinator, selectedTab: $selectedTab)
                .frame(minWidth: 920, minHeight: 620)
                .preferredColorScheme(
                    coordinator.appearanceMode == .system
                        ? nil
                        : (coordinator.appearanceMode == .dark ? .dark : .light)
                )
        }
    }
}

struct MainCompanionView: View {
    @ObservedObject var coordinator: CompanionCoordinator
    @Binding var selectedTab: SidebarTab

    var body: some View {
        HStack(spacing: 0) {
            // Left Navigation Sidebar
            VStack(alignment: .leading, spacing: 8) {
                HStack(spacing: 10) {
                    Circle()
                        .fill(coordinator.isPhoneConnected ? Color.green : Color.orange)
                        .frame(width: 10, height: 10)
                    VStack(alignment: .leading, spacing: 2) {
                        Text("APEXDRIVE")
                            .font(.headline.monospaced())
                            .foregroundColor(.primary)
                        Text("macOS Companion")
                            .font(.caption)
                            .foregroundColor(.secondary)
                    }
                }
                .padding(.horizontal, 12)
                .padding(.top, 16)
                .padding(.bottom, 10)

                ForEach(SidebarTab.allCases) { tab in
                    Button {
                        selectedTab = tab
                    } label: {
                        HStack(spacing: 10) {
                            Image(systemName: tab.symbolName)
                                .frame(width: 18)
                            Text(tab.rawValue)
                                .font(.system(size: 13, weight: selectedTab == tab ? .semibold : .regular))
                            Spacer()
                        }
                        .padding(.horizontal, 12)
                        .padding(.vertical, 8)
                        .background(selectedTab == tab ? Color.accentColor.opacity(0.22) : Color.clear)
                        .cornerRadius(8)
                    }
                    .buttonStyle(.plain)
                    .padding(.horizontal, 8)
                }

                Spacer()

                // Prominent Emergency Disable Control (Spec 10 & 11)
                VStack(alignment: .leading, spacing: 8) {
                    Button {
                        coordinator.toggleEmergencyDisable()
                    } label: {
                        HStack {
                            Image(systemName: coordinator.isEmergencyDisabled ? "play.circle.fill" : "exclamationmark.octagon.fill")
                            Text(coordinator.isEmergencyDisabled ? "Resume Output" : "Disable Controller Output")
                                .font(.system(size: 12, weight: .bold))
                        }
                        .frame(maxWidth: .infinity)
                        .padding(.vertical, 10)
                        .background(coordinator.isEmergencyDisabled ? Color.green : Color.red)
                        .foregroundColor(.white)
                        .cornerRadius(8)
                    }
                    .buttonStyle(.plain)

                    Button {
                        if coordinator.isListening {
                            coordinator.stopReceiver()
                        } else {
                            coordinator.startReceiver()
                        }
                    } label: {
                        HStack {
                            Image(systemName: coordinator.isListening ? "stop.circle" : "antenna.radiowaves.left.and.right")
                            Text(coordinator.isListening ? "Stop Receiver" : "Start Receiver")
                                .font(.system(size: 12, weight: .medium))
                        }
                        .frame(maxWidth: .infinity)
                        .padding(.vertical, 7)
                        .background(Color.primary.opacity(0.08))
                        .cornerRadius(8)
                    }
                    .buttonStyle(.plain)
                }
                .padding(12)
            }
            .frame(width: 225)
            .background(Color(nsColor: .controlBackgroundColor))

            Divider()

            // Main Detail Content
            ScrollView {
                Group {
                    switch selectedTab {
                    case .home:
                        HomeDashboardView(coordinator: coordinator)
                    case .inputMonitor:
                        InputMonitorView(coordinator: coordinator)
                    case .gameDetection:
                        GameDetectionView(coordinator: coordinator)
                    case .profiles:
                        ProfilesView(coordinator: coordinator)
                    case .keymapping:
                        KeymappingView(coordinator: coordinator)
                    case .connection:
                        ConnectionView(coordinator: coordinator)
                    case .settings:
                        SettingsPermissionsView(coordinator: coordinator)
                    }
                }
                .padding(24)
                .frame(maxWidth: .infinity, alignment: .topLeading)
            }
            .background(Color(nsColor: .windowBackgroundColor))
        }
    }
}

// MARK: - 1. Home View
struct HomeDashboardView: View {
    @ObservedObject var coordinator: CompanionCoordinator

    var body: some View {
        VStack(alignment: .leading, spacing: 18) {
            HStack {
                VStack(alignment: .leading, spacing: 4) {
                    Text("Controller Home")
                        .font(.largeTitle.bold())
                    Text("Local Wi-Fi UDP Server • Port \(coordinator.port)")
                        .foregroundColor(.secondary)
                }
                Spacer()
                StatusPill(
                    title: coordinator.isPhoneConnected ? "Mobile Controller — Connected" : "Mobile Controller — Waiting",
                    color: coordinator.isPhoneConnected ? .green : .orange
                )
            }

            if let storeError = coordinator.profileStoreError {
                HStack(spacing: 12) {
                    Image(systemName: "exclamationmark.triangle.fill")
                        .foregroundColor(.red)
                        .font(.title2)
                    VStack(alignment: .leading, spacing: 2) {
                        Text("Corrupt or Incompatible Profiles Store (Fail-Closed)")
                            .font(.headline)
                        Text(storeError)
                            .font(.caption)
                            .foregroundColor(.secondary)
                    }
                    Spacer()
                    Button("Reset Default Profiles") {
                        coordinator.resetProfilesToDefaults()
                    }
                    .buttonStyle(.borderedProminent)
                    .tint(.red)
                }
                .padding()
                .background(Color.red.opacity(0.14))
                .overlay(RoundedRectangle(cornerRadius: 10).stroke(Color.red.opacity(0.5), lineWidth: 1))
                .cornerRadius(10)
            }

            if !coordinator.isAccessibilityGranted {
                HStack(spacing: 12) {
                    Image(systemName: "hand.raised.fill")
                        .foregroundColor(.yellow)
                        .font(.title2)
                    VStack(alignment: .leading, spacing: 2) {
                        Text("Accessibility Permission Required for Keyboard Output")
                            .font(.headline)
                        Text("macOS requires Accessibility approval to post mapped keyboard events into target apps/games. Telemetry monitoring works immediately without it.")
                            .font(.caption)
                            .foregroundColor(.secondary)
                    }
                    Spacer()
                    Button("Grant Access") {
                        coordinator.requestAccessibilityPermission()
                    }
                    .buttonStyle(.borderedProminent)
                }
                .padding()
                .background(Color.yellow.opacity(0.12))
                .overlay(RoundedRectangle(cornerRadius: 10).stroke(Color.yellow.opacity(0.45), lineWidth: 1))
                .cornerRadius(10)
            }

            ActiveGameProfileCard(coordinator: coordinator)

            // Quick Transmission & USB ADB Link Controls
            HStack(spacing: 14) {
                VStack(alignment: .leading, spacing: 8) {
                    Text("Transmission & Speedometer")
                        .font(.headline)
                    Picker("Transmission", selection: $coordinator.transmissionMode) {
                        Text("Simple Auto (GTA V)").tag(TransmissionMode.simpleAuto)
                        Text("Real Auto (ETS2)").tag(TransmissionMode.realAuto)
                    }
                    .pickerStyle(.segmented)
                    Toggle("Estimate Speedometer / RPM from Controller", isOn: $coordinator.estimateTelemetryFromController)
                        .font(.caption)
                }
                .padding()
                .frame(maxWidth: .infinity, alignment: .leading)
                .background(Color(nsColor: .controlBackgroundColor))
                .overlay(RoundedRectangle(cornerRadius: 12).stroke(Color.primary.opacity(0.08), lineWidth: 1))
                .cornerRadius(12)

                VStack(alignment: .leading, spacing: 8) {
                    HStack {
                        Text("USB ADB Link")
                            .font(.headline)
                        Spacer()
                        StatusPill(
                            title: coordinator.usbAdbConnected ? "USB LINKED" : "NOT LINKED",
                            color: coordinator.usbAdbConnected ? .green : .secondary
                        )
                    }
                    Text(coordinator.usbAdbStatus)
                        .font(.caption.monospaced())
                        .foregroundColor(.secondary)
                        .lineLimit(2)
                    Button("Enable USB ADB Link") {
                        coordinator.enableUsbAdbLink()
                    }
                    .buttonStyle(.borderedProminent)
                }
                .padding()
                .frame(maxWidth: .infinity, alignment: .leading)
                .background(Color(nsColor: .controlBackgroundColor))
                .overlay(RoundedRectangle(cornerRadius: 12).stroke(Color.primary.opacity(0.08), lineWidth: 1))
                .cornerRadius(12)
            }

            LazyVGrid(columns: [GridItem(.flexible()), GridItem(.flexible())], spacing: 14) {
                InfoCard(title: "Phone Status", value: coordinator.isPhoneConnected ? "Connected (\(coordinator.phoneIpAddress))" : "Waiting on UDP :\(coordinator.port)", subtitle: String(format: "%.1f Hz • %llu packets", coordinator.metrics.currentPacketRateHz, coordinator.metrics.totalPacketsReceived))

                InfoCard(title: "Input Output Status", value: coordinator.routingStatus.label, subtitle: coordinator.heldKeySummary)

                InfoCard(title: "Foreground App", value: coordinator.foregroundApp.displayName, subtitle: coordinator.foregroundApp.bundleIdentifier ?? "No bundle ID")

                InfoCard(
                    title: "Active Profile & Input Mode",
                    value: coordinator.activeProfile?.displayName ?? "Unconfigured (Safe Idle)",
                    subtitle: coordinator.activeProfile.map { profile in
                        profile.keyboardMapping.enablePWM
                            ? "Keyboard & Mouse (\(Int(profile.keyboardMapping.pwmCyclePeriodMs))ms PWM Smooth Steering & Pedals)"
                            : "Keyboard & Mouse (Digital Fallback)"
                    } ?? "Select Auto-Detect, ETS2, or GTA V above"
                )
            }

            // Honest Adapter Boundary Summary
            VStack(alignment: .leading, spacing: 8) {
                Text("Input Adapter Status")
                    .font(.headline)
                HStack(spacing: 16) {
                    AdapterRow(
                        title: "Keyboard & Mouse Adapter",
                        status: coordinator.adapterAvailability.statusDescription,
                        isReady: coordinator.adapterAvailability.isUsable,
                        note: "Digital key mapping active when Accessibility is approved & profile matches."
                    )
                    AdapterRow(
                        title: "Virtual Gamepad (M5 Gate)",
                        status: "BLOCKED — Missing Apple Restricted Entitlement",
                        isReady: false,
                        note: "Checked CoreHID & IOKit empirically: missing 'com.apple.developer.hid.virtual.device' (requires Paid Apple Developer Account & DriverKit approval). Keyboard & Mouse remains active."
                    )
                }
            }
            .padding()
            .background(Color.white.opacity(0.04))
            .cornerRadius(12)
        }
    }
}

// MARK: - 2. Input Monitor View (Spec 5.2 + Amendment 1.1 Telemetry Fidelity)
struct InputMonitorView: View {
    @ObservedObject var coordinator: CompanionCoordinator

    var body: some View {
        let s = coordinator.liveSnapshot
        VStack(alignment: .leading, spacing: 18) {
            HStack {
                Text("Live Input Monitor")
                    .font(.largeTitle.bold())
                Spacer()
                Text(String(format: "Rate: %.1f Hz | Dropped: %llu | Out-of-Order: %llu",
                            coordinator.metrics.currentPacketRateHz,
                            coordinator.metrics.droppedPackets,
                            coordinator.metrics.outOfOrderPackets))
                    .font(.caption.monospaced())
                    .foregroundColor(.secondary)
            }

            // Primary Analog Axes (Steering, Gas, Brake — displays normalized values from phone)
            VStack(alignment: .leading, spacing: 14) {
                HStack {
                    Text("Steering Axis")
                        .font(.headline)
                    Spacer()
                    Text(String(format: "%+.3f  (%+.1f°)", s.steering, s.rawAngle))
                        .font(.headline.monospaced())
                        .foregroundColor(.cyan)
                }
                SteeringBarGauge(value: Double(s.steering))

                HStack(spacing: 20) {
                    PedalTelemetryGauge(
                        label: "ACCELERATOR (GAS)",
                        value: Double(s.accelerator),
                        color: .green
                    )
                    PedalTelemetryGauge(
                        label: "BRAKE",
                        value: Double(s.brake),
                        color: .red
                    )
                }
            }
            .padding()
            .background(Color.white.opacity(0.04))
            .cornerRadius(12)

            // Secondary Controls & Mutually Exclusive Indicators
            VStack(alignment: .leading, spacing: 12) {
                Text("Vehicle Switches & Dashboard State")
                    .font(.headline)

                LazyVGrid(columns: [GridItem(.flexible()), GridItem(.flexible()), GridItem(.flexible()), GridItem(.flexible())], spacing: 10) {
                    TelemetryTile(label: "Turn Indicator", value: s.turnIndicator.rawValue, active: s.turnIndicator != .off, color: .green)
                    TelemetryTile(label: "Gear", value: s.gearLabel, active: true, color: .orange)
                    TelemetryTile(label: "E-Brake", value: s.handbrake ? "ENGAGED" : "RELEASED", active: s.handbrake, color: s.handbrake ? .red : .green)
                    TelemetryTile(label: "Calibration", value: s.calibrationValid ? "VALID" : "UNSET", active: s.calibrationValid, color: s.calibrationValid ? .green : .yellow)

                    TelemetryTile(label: "Paddles", value: s.paddleMinusActive ? "- DOWN" : (s.paddlePlusActive ? "+ UP" : "IDLE"), active: s.paddleMinusActive || s.paddlePlusActive, color: .cyan)
                    TelemetryTile(label: "D-Pad", value: s.dPadLabel, active: s.dPadLabel != "NONE", color: .cyan)
                    TelemetryTile(label: "Headlights", value: s.headlightsOn ? "ON" : "OFF", active: s.headlightsOn, color: .orange)
                    TelemetryTile(label: "Camera", value: s.cameraViewToggle ? "ALT" : "STD", active: s.cameraViewToggle, color: .orange)

                    TelemetryTile(label: "Horn", value: s.hornActive ? "ACTIVE" : "OFF", active: s.hornActive, color: .cyan)
                    TelemetryTile(label: "Front Diff", value: s.frontDiffLock ? "LOCKED" : "OPEN", active: s.frontDiffLock, color: .orange)
                    TelemetryTile(label: "Rear Diff", value: s.rearDiffLock ? "LOCKED" : "OPEN", active: s.rearDiffLock, color: .orange)
                    TelemetryTile(label: "Key Adapter", value: coordinator.heldKeySummary, active: !coordinator.heldKeySummary.contains("Idle"), color: .blue)
                }
            }
            .padding()
            .background(Color.white.opacity(0.04))
            .cornerRadius(12)
        }
    }
}

// MARK: - 3. Game Detection View
struct GameDetectionView: View {
    @ObservedObject var coordinator: CompanionCoordinator

    var body: some View {
        VStack(alignment: .leading, spacing: 18) {
            Text("Foreground App Detection & Browser Test Screen")
                .font(.largeTitle.bold())

            LazyVGrid(columns: [GridItem(.flexible()), GridItem(.flexible())], spacing: 14) {
                InfoCard(
                    title: "Current Frontmost Application",
                    value: coordinator.foregroundApp.displayName,
                    subtitle: "Bundle ID: \(coordinator.foregroundApp.bundleIdentifier ?? "unknown") • PID: \(coordinator.foregroundApp.processIdentifier)"
                )

                InfoCard(
                    title: "Last Target App (Outside ApexDrive)",
                    value: coordinator.lastExternalApp?.displayName ?? "None observed yet",
                    subtitle: coordinator.lastExternalApp?.bundleIdentifier ?? "Switch once to TextEdit, Safari, or a game"
                )
            }

            ActiveGameProfileCard(coordinator: coordinator)

            // Quick Transmission & USB ADB Link Controls
            HStack(spacing: 14) {
                VStack(alignment: .leading, spacing: 8) {
                    Text("Transmission & Speedometer")
                        .font(.headline)
                    Picker("Transmission", selection: $coordinator.transmissionMode) {
                        Text("Simple Auto (GTA V)").tag(TransmissionMode.simpleAuto)
                        Text("Real Auto (ETS2)").tag(TransmissionMode.realAuto)
                    }
                    .pickerStyle(.segmented)
                    Toggle("Estimate Speedometer / RPM from Controller", isOn: $coordinator.estimateTelemetryFromController)
                        .font(.caption)
                }
                .padding()
                .frame(maxWidth: .infinity, alignment: .leading)
                .background(Color(nsColor: .controlBackgroundColor))
                .overlay(RoundedRectangle(cornerRadius: 12).stroke(Color.primary.opacity(0.08), lineWidth: 1))
                .cornerRadius(12)

                VStack(alignment: .leading, spacing: 8) {
                    HStack {
                        Text("USB ADB Link")
                            .font(.headline)
                        Spacer()
                        StatusPill(
                            title: coordinator.usbAdbConnected ? "USB LINKED" : "NOT LINKED",
                            color: coordinator.usbAdbConnected ? .green : .secondary
                        )
                    }
                    Text(coordinator.usbAdbStatus)
                        .font(.caption.monospaced())
                        .foregroundColor(.secondary)
                        .lineLimit(2)
                    Button("Enable USB ADB Link") {
                        coordinator.enableUsbAdbLink()
                    }
                    .buttonStyle(.borderedProminent)
                }
                .padding()
                .frame(maxWidth: .infinity, alignment: .leading)
                .background(Color(nsColor: .controlBackgroundColor))
                .overlay(RoundedRectangle(cornerRadius: 12).stroke(Color.primary.opacity(0.08), lineWidth: 1))
                .cornerRadius(12)
            }

            VStack(alignment: .leading, spacing: 10) {
                Text("Profile Resolution")
                    .font(.headline)
                Text(coordinator.activeProfile?.displayName ?? "No matched profile — Safe Unconfigured State (no keystrokes sent)")
                    .foregroundColor(coordinator.activeProfile == nil ? .orange : .green)

                Divider()

                Text("Manual Profile Override (For Browser Games / Test Targets)")
                    .font(.subheadline.bold())
                Text("Unknown apps and web browsers stay safely unconfigured unless you explicitly pick a manual override profile here (Spec §5.3 & §7.4).")
                    .font(.caption)
                    .foregroundColor(.secondary)

                Picker("Override Profile", selection: Binding(
                    get: { coordinator.manualProfileOverrideId ?? "" },
                    set: { coordinator.manualProfileOverrideId = $0.isEmpty ? nil : $0 }
                )) {
                    Text("Automatic Bundle Match Only (Recommended)").tag("")
                    ForEach(coordinator.profiles) { profile in
                        Text("\(profile.displayName) [\(profile.evidence.status.badgeTitle)]").tag(profile.profileId)
                    }
                }
                .pickerStyle(.menu)
            }
            .padding()
            .background(Color.white.opacity(0.04))
            .cornerRadius(12)

            // Spec §7.4 Local Browser & TextEdit Verification Helpers
            ActiveGameProfileCard(coordinator: coordinator)

            // Quick Transmission & USB ADB Link Controls
            HStack(spacing: 14) {
                VStack(alignment: .leading, spacing: 8) {
                    Text("Transmission & Speedometer")
                        .font(.headline)
                    Picker("Transmission", selection: $coordinator.transmissionMode) {
                        Text("Simple Auto (GTA V)").tag(TransmissionMode.simpleAuto)
                        Text("Real Auto (ETS2)").tag(TransmissionMode.realAuto)
                    }
                    .pickerStyle(.segmented)
                    Toggle("Estimate Speedometer / RPM from Controller", isOn: $coordinator.estimateTelemetryFromController)
                        .font(.caption)
                }
                .padding()
                .frame(maxWidth: .infinity, alignment: .leading)
                .background(Color(nsColor: .controlBackgroundColor))
                .overlay(RoundedRectangle(cornerRadius: 12).stroke(Color.primary.opacity(0.08), lineWidth: 1))
                .cornerRadius(12)

                VStack(alignment: .leading, spacing: 8) {
                    HStack {
                        Text("USB ADB Link")
                            .font(.headline)
                        Spacer()
                        StatusPill(
                            title: coordinator.usbAdbConnected ? "USB LINKED" : "NOT LINKED",
                            color: coordinator.usbAdbConnected ? .green : .secondary
                        )
                    }
                    Text(coordinator.usbAdbStatus)
                        .font(.caption.monospaced())
                        .foregroundColor(.secondary)
                        .lineLimit(2)
                    Button("Enable USB ADB Link") {
                        coordinator.enableUsbAdbLink()
                    }
                    .buttonStyle(.borderedProminent)
                }
                .padding()
                .frame(maxWidth: .infinity, alignment: .leading)
                .background(Color(nsColor: .controlBackgroundColor))
                .overlay(RoundedRectangle(cornerRadius: 12).stroke(Color.primary.opacity(0.08), lineWidth: 1))
                .cornerRadius(12)
            }

            VStack(alignment: .leading, spacing: 10) {
                Text("Local Verification & Browser Focus Test Targets (Spec §7.4)")
                    .font(.headline)
                Text("Launch the offline HTML5 Browser Focus & Track Test Page in Safari/Chrome/Brave/Edge, then select 'Browser Racing — Arrow Keys' or 'WASD' above to verify real keyboard focus without script injection.")
                    .font(.caption)
                    .foregroundColor(.secondary)

                HStack(spacing: 12) {
                    Button("Open Browser Input Test Track (.html)") {
                        openLocalBrowserTestPage()
                    }
                    .buttonStyle(.borderedProminent)

                    Button("Launch TextEdit Test Target") {
                        if let url = NSWorkspace.shared.urlForApplication(withBundleIdentifier: "com.apple.TextEdit") {
                            NSWorkspace.shared.openApplication(at: url, configuration: NSWorkspace.OpenConfiguration())
                        }
                    }
                    .buttonStyle(.bordered)
                }
            }
            .padding()
            .background(Color.white.opacity(0.04))
            .cornerRadius(12)
        }
    }

    private func openLocalBrowserTestPage() {
        let candidates = [
            Bundle.main.bundleURL
                .deletingLastPathComponent()
                .deletingLastPathComponent()
                .deletingLastPathComponent()
                .appendingPathComponent("docs/testing/browser_input_test_page.html").path,
            URL(fileURLWithPath: FileManager.default.currentDirectoryPath)
                .appendingPathComponent("docs/testing/browser_input_test_page.html").path
        ]
        for path in candidates where FileManager.default.fileExists(atPath: path) {
            NSWorkspace.shared.open(URL(fileURLWithPath: path))
            return
        }
    }
}

// MARK: - 4. Profiles View & Editor (Milestone 6)
struct ProfilesView: View {
    @ObservedObject var coordinator: CompanionCoordinator
    @State private var filterStatus: CompatibilityStatus? = nil
    @State private var editingProfile: GameProfile? = nil
    @State private var statusMessage: String = ""
    @State private var statusIsError: Bool = false

    private var filteredProfiles: [GameProfile] {
        guard let filterStatus else { return coordinator.profiles }
        return coordinator.profiles.filter { $0.evidence.status == filterStatus }
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 16) {
            HStack(alignment: .center) {
                VStack(alignment: .leading, spacing: 2) {
                    Text("Game Profiles & Compatibility Catalogue")
                        .font(.largeTitle.bold())
                    Text("Keyboard & Mouse Digital Fallback Active • Virtual Gamepad (M5) Blocked Pending Apple Entitlements")
                        .font(.caption)
                        .foregroundColor(.secondary)
                }
                Spacer()
            }

            // Action Toolbar
            HStack(spacing: 10) {
                Button("+ New Profile") {
                    editingProfile = GameProfile(
                        profileId: "custom-\(UUID().uuidString.prefix(8).lowercased())",
                        displayName: "New Custom Game Profile",
                        match: ProfileMatchCriteria(bundleIdentifier: coordinator.lastExternalApp?.bundleIdentifier),
                        inputMode: .keyboardMouse,
                        keyboardMapping: KeyboardMappingConfig(),
                        evidence: ProfileEvidence(
                            status: .untested,
                            notes: "Created in Profile Editor. Mark Input Verified or Game Verified only after live testing.",
                            source: "Manual Profile"
                        )
                    )
                }
                .buttonStyle(.borderedProminent)

                Button("Export JSON File...") {
                    exportToFile()
                }
                .buttonStyle(.bordered)

                Button("Import JSON File...") {
                    importFromFile()
                }
                .buttonStyle(.bordered)

                Button("Copy JSON") {
                    let json = coordinator.exportProfilesJSON()
                    NSPasteboard.general.clearContents()
                    NSPasteboard.general.setString(json, forType: .string)
                    statusIsError = false
                    statusMessage = "Copied \(coordinator.profiles.count) profile(s) JSON to clipboard."
                }
                .buttonStyle(.bordered)

                Button("Import Clipboard") {
                    if let str = NSPasteboard.general.string(forType: .string) {
                        let msg = coordinator.importProfilesJSON(str)
                        statusIsError = msg.contains("rejected") || msg.contains("Invalid")
                        statusMessage = msg
                    } else {
                        statusIsError = true
                        statusMessage = "Clipboard does not contain profile JSON text."
                    }
                }
                .buttonStyle(.bordered)

                Spacer()

                Button("Reset Defaults") {
                    coordinator.resetProfilesToDefaults()
                    statusIsError = false
                    statusMessage = "Reset compatibility catalogue to built-in templates."
                }
                .buttonStyle(.bordered)
            }

            // Compatibility Filter Strip
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 8) {
                    FilterChip(title: "All (\(coordinator.profiles.count))", isSelected: filterStatus == nil) {
                        filterStatus = nil
                    }
                    ForEach(CompatibilityStatus.allCases, id: \.self) { st in
                        let count = coordinator.profiles.filter { $0.evidence.status == st }.count
                        FilterChip(title: "\(st.badgeTitle) (\(count))", isSelected: filterStatus == st) {
                            filterStatus = st
                        }
                    }
                }
            }

            if !statusMessage.isEmpty {
                Text(statusMessage)
                    .font(.caption.monospaced())
                    .foregroundColor(statusIsError ? .red : .green)
                    .padding(8)
                    .background((statusIsError ? Color.red : Color.green).opacity(0.12))
                    .cornerRadius(6)
            }

            ForEach(filteredProfiles) { profile in
                VStack(alignment: .leading, spacing: 8) {
                    HStack {
                        Text(profile.displayName)
                            .font(.headline)
                        if coordinator.manualProfileOverrideId == profile.profileId {
                            Text("MANUAL OVERRIDE ACTIVE")
                                .font(.caption2.bold())
                                .padding(.horizontal, 6)
                                .padding(.vertical, 2)
                                .background(Color.cyan.opacity(0.2))
                                .foregroundColor(.cyan)
                                .cornerRadius(4)
                        }
                        Spacer()
                        Text(profile.evidence.status.badgeTitle.uppercased())
                            .font(.caption2.bold())
                            .padding(.horizontal, 8)
                            .padding(.vertical, 3)
                            .background(badgeColor(for: profile.evidence.status).opacity(0.22))
                            .foregroundColor(badgeColor(for: profile.evidence.status))
                            .cornerRadius(4)
                    }

                    Text("Bundle Match: \(profile.match.bundleIdentifier ?? "Manual / Unassigned") • Browser Hint: \(profile.match.browser ?? "None") • Mode: \(profile.inputMode.rawValue)")
                        .font(.caption.monospaced())
                        .foregroundColor(.secondary)

                    Text("Drive Keys: Steer=\(profile.keyboardMapping.steerLeftKey)/\(profile.keyboardMapping.steerRightKey) • Gas=\(profile.keyboardMapping.acceleratorKey) • Brake=\(profile.keyboardMapping.brakeKey) • E-Brake=\(profile.keyboardMapping.handbrakeKey) • Turns=\(profile.keyboardMapping.turnLeftKey)/\(profile.keyboardMapping.turnRightKey) • Paddles=\(profile.keyboardMapping.paddleMinusKey)/\(profile.keyboardMapping.paddlePlusKey) • D-Pad=\(profile.keyboardMapping.dPadUpKey)/\(profile.keyboardMapping.dPadDownKey)/\(profile.keyboardMapping.dPadLeftKey)/\(profile.keyboardMapping.dPadRightKey)")
                        .font(.caption.monospaced())

                    if let ver = profile.evidence.gameVersion, let src = profile.evidence.source {
                        Text("Target Metadata: v\(ver) (\(src))" + (profile.evidence.lastTestedDate.map { " • Tested: \($0)" } ?? ""))
                            .font(.caption2.monospaced())
                            .foregroundColor(.secondary)
                    }

                    Text(profile.evidence.notes)
                        .font(.caption)
                        .foregroundColor(.secondary)

                    if let limit = profile.evidence.knownLimitations, !limit.isEmpty {
                        Text("Limitation: \(limit)")
                            .font(.caption2)
                            .foregroundColor(.orange)
                    }

                    HStack(spacing: 8) {
                        Button("Edit") {
                            editingProfile = profile
                        }
                        .buttonStyle(.bordered)

                        Button("Duplicate") {
                            if let copy = coordinator.duplicateProfile(profile.profileId) {
                                statusIsError = false
                                statusMessage = "Created duplicate '\(copy.displayName)'."
                            }
                        }
                        .buttonStyle(.bordered)

                        Button(coordinator.manualProfileOverrideId == profile.profileId ? "Clear Manual Override" : "Use Manual Override") {
                            coordinator.manualProfileOverrideId =
                                (coordinator.manualProfileOverrideId == profile.profileId) ? nil : profile.profileId
                        }
                        .buttonStyle(.bordered)

                        Spacer()

                        Button("Delete") {
                            coordinator.deleteProfile(profile.profileId)
                            statusIsError = false
                            statusMessage = "Deleted '\(profile.displayName)'."
                        }
                        .buttonStyle(.bordered)
                        .foregroundColor(.red)
                    }
                    .controlSize(.small)
                }
                .padding()
                .background(Color.white.opacity(0.04))
                .cornerRadius(10)
            }
        }
        .sheet(item: $editingProfile) { profile in
            ProfileEditorSheet(
                initialProfile: profile,
                lastExternalApp: coordinator.lastExternalApp
            ) { updated in
                let result = coordinator.saveProfile(updated)
                switch result {
                case .success:
                    statusIsError = false
                    statusMessage = "Saved profile '\(updated.displayName)'."
                    return nil
                case .failure(let err):
                    return err.localizedDescription
                }
            }
        }
    }

    private func badgeColor(for status: CompatibilityStatus) -> Color {
        switch status {
        case .gameVerified: return .green
        case .inputVerified: return .cyan
        case .limited: return .yellow
        case .untested: return .orange
        case .unsupported: return .red
        }
    }

    private func exportToFile() {
        let panel = NSSavePanel()
        panel.allowedContentTypes = [.json]
        panel.nameFieldStringValue = "apexdrive-profiles.json"
        if panel.runModal() == .OK, let url = panel.url {
            do {
                let data = try coordinator.exportProfilesJSONData()
                try data.write(to: url, options: .atomic)
                statusIsError = false
                statusMessage = "Exported \(coordinator.profiles.count) profile(s) to \(url.lastPathComponent)."
            } catch {
                statusIsError = true
                statusMessage = "Export failed: \(error.localizedDescription)"
            }
        }
    }

    private func importFromFile() {
        let panel = NSOpenPanel()
        panel.allowedContentTypes = [.json]
        panel.allowsMultipleSelection = false
        if panel.runModal() == .OK, let url = panel.url {
            do {
                let data = try Data(contentsOf: url)
                guard let str = String(data: data, encoding: .utf8) else {
                    statusIsError = true
                    statusMessage = "File is not valid UTF-8 JSON."
                    return
                }
                let msg = coordinator.importProfilesJSON(str)
                statusIsError = msg.contains("rejected") || msg.contains("Invalid")
                statusMessage = msg
            } catch {
                statusIsError = true
                statusMessage = "Read failed: \(error.localizedDescription)"
            }
        }
    }
}

struct FilterChip: View {
    let title: String
    let isSelected: Bool
    let onTap: () -> Void

    init(title: String, isSelected: Bool, onTap: @escaping () -> Void) {
        self.title = title
        self.isSelected = isSelected
        self.onTap = onTap
    }

    var body: some View {
        Button(title, action: onTap)
            .buttonStyle(.plain)
            .font(.caption.bold())
            .padding(.horizontal, 10)
            .padding(.vertical, 5)
            .background(isSelected ? Color.accentColor.opacity(0.28) : Color.white.opacity(0.06))
            .overlay(RoundedRectangle(cornerRadius: 6).stroke(isSelected ? Color.accentColor : Color.clear, lineWidth: 1))
            .cornerRadius(6)
    }
}

struct ProfileEditorSheet: View {
    @Environment(\.dismiss) private var dismiss
    @State private var draft: GameProfile
    @State private var validationError: String? = nil

    let lastExternalApp: ForegroundAppInfo?
    let onSave: (GameProfile) -> String?

    init(
        initialProfile: GameProfile,
        lastExternalApp: ForegroundAppInfo?,
        onSave: @escaping (GameProfile) -> String?
    ) {
        _draft = State(initialValue: initialProfile)
        self.lastExternalApp = lastExternalApp
        self.onSave = onSave
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 14) {
            HStack {
                Text("Edit Game Profile (Schema v\(draft.schemaVersion))")
                    .font(.title2.bold())
                Spacer()
                Button("Cancel") { dismiss() }
            }

            if let validationError {
                Text(validationError)
                    .font(.caption.monospaced())
                    .foregroundColor(.red)
                    .padding(8)
                    .background(Color.red.opacity(0.14))
                    .cornerRadius(6)
            }

            ScrollView {
                VStack(alignment: .leading, spacing: 14) {
                    GroupBox("Identity & Bundle Matching") {
                        VStack(alignment: .leading, spacing: 8) {
                            TextField("Display Name", text: $draft.displayName)
                            HStack {
                                TextField("Bundle ID (e.g. com.apple.TextEdit or blank for manual)", text: Binding(
                                    get: { draft.match.bundleIdentifier ?? "" },
                                    set: { draft.match.bundleIdentifier = $0.trimmingCharacters(in: .whitespaces).isEmpty ? nil : $0 }
                                ))
                                if let app = lastExternalApp, let bid = app.bundleIdentifier {
                                    Button("Use Last App (\(app.displayName))") {
                                        draft.match.bundleIdentifier = bid
                                    }
                                    .controlSize(.small)
                                }
                            }
                            TextField("Browser Name (optional)", text: Binding(
                                get: { draft.match.browser ?? "" },
                                set: { draft.match.browser = $0.trimmingCharacters(in: .whitespaces).isEmpty ? nil : $0 }
                            ))
                            Picker("Input Adapter", selection: $draft.inputMode) {
                                Text("Keyboard & Mouse (Digital Active)").tag(ProfileInputMode.keyboardMouse)
                                Text("Virtual Gamepad (M5 BLOCKED)").tag(ProfileInputMode.virtualGamepad)
                            }
                            if draft.inputMode == .virtualGamepad {
                                Text("Warning: Virtual Gamepad is BLOCKED in M5 (missing restricted Apple entitlement). Selecting this mode fails closed until DriverKit/CoreHID approval.")
                                    .font(.caption2)
                                    .foregroundColor(.orange)
                            }
                        }
                        .padding(6)
                    }

                    GroupBox("Key Mappings (Supported: A-Z, 0-9, Left/Right/Up/Down, Space, Shift, [, ])") {
                        VStack(spacing: 8) {
                            HStack {
                                LabeledKeyField("Steer Left", text: $draft.keyboardMapping.steerLeftKey)
                                LabeledKeyField("Steer Right", text: $draft.keyboardMapping.steerRightKey)
                                LabeledKeyField("Accelerator", text: $draft.keyboardMapping.acceleratorKey)
                                LabeledKeyField("Brake", text: $draft.keyboardMapping.brakeKey)
                            }
                            HStack {
                                LabeledKeyField("E-Brake", text: $draft.keyboardMapping.handbrakeKey)
                                LabeledKeyField("Turn Left", text: $draft.keyboardMapping.turnLeftKey)
                                LabeledKeyField("Turn Right", text: $draft.keyboardMapping.turnRightKey)
                                LabeledKeyField("Horn", text: $draft.keyboardMapping.hornKey)
                            }
                            HStack {
                                LabeledKeyField("Lights", text: $draft.keyboardMapping.headlightsKey)
                                LabeledKeyField("Camera", text: $draft.keyboardMapping.cameraKey)
                                LabeledKeyField("Paddle -", text: $draft.keyboardMapping.paddleMinusKey)
                                LabeledKeyField("Paddle +", text: $draft.keyboardMapping.paddlePlusKey)
                            }
                            HStack {
                                LabeledKeyField("D-Pad Up", text: $draft.keyboardMapping.dPadUpKey)
                                LabeledKeyField("D-Pad Down", text: $draft.keyboardMapping.dPadDownKey)
                                LabeledKeyField("D-Pad Left", text: $draft.keyboardMapping.dPadLeftKey)
                                LabeledKeyField("D-Pad Right", text: $draft.keyboardMapping.dPadRightKey)
                            }
                            HStack {
                                Text(String(format: "Steer Threshold: %.2f", draft.keyboardMapping.steerThreshold))
                                    .font(.caption.monospaced())
                                Slider(value: $draft.keyboardMapping.steerThreshold, in: 0.05...0.75)
                                Text(String(format: "Pedal Threshold: %.2f", draft.keyboardMapping.pedalThreshold))
                                    .font(.caption.monospaced())
                                Slider(value: $draft.keyboardMapping.pedalThreshold, in: 0.05...0.75)
                            }
                            Toggle("Invert Steering in this Profile", isOn: $draft.steering.invertSteering)
                        }
                        .padding(6)
                    }

                    GroupBox("Compatibility Evidence & Test Matrix (Spec §7.2–§7.3)") {
                        VStack(alignment: .leading, spacing: 8) {
                            Picker("Verification Status", selection: $draft.evidence.status) {
                                ForEach(CompatibilityStatus.allCases, id: \.self) { st in
                                    Text(st.badgeTitle).tag(st)
                                }
                            }
                            HStack {
                                TextField("Game Source (e.g. Browser / Mac App Store)", text: Binding(
                                    get: { draft.evidence.source ?? "" },
                                    set: { draft.evidence.source = $0.isEmpty ? nil : $0 }
                                ))
                                TextField("Game Version", text: Binding(
                                    get: { draft.evidence.gameVersion ?? "" },
                                    set: { draft.evidence.gameVersion = $0.isEmpty ? nil : $0 }
                                ))
                            }
                            TextField("Known Limitations (Disclose binary keys if Keyboard fallback)", text: Binding(
                                get: { draft.evidence.knownLimitations ?? "" },
                                set: { draft.evidence.knownLimitations = $0.isEmpty ? nil : $0 }
                            ))
                            TextField("Evidence & Test Notes", text: $draft.evidence.notes)
                        }
                        .padding(6)
                    }
                }
            }

            HStack {
                Spacer()
                Button("Save Profile") {
                    if let err = onSave(draft) {
                        validationError = err
                    } else {
                        dismiss()
                    }
                }
                .buttonStyle(.borderedProminent)
            }
        }
        .padding(20)
        .frame(width: 680, height: 610)
    }
}

struct LabeledKeyField: View {
    let label: String
    @Binding var text: String

    init(_ label: String, text: Binding<String>) {
        self.label = label
        self._text = text
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 2) {
            Text(label).font(.caption2).foregroundColor(.secondary)
            TextField(label, text: $text)
                .textFieldStyle(.roundedBorder)
        }
    }
}

// MARK: - 4b. Keymapping Editor View (58 Actions)
struct KeymappingView: View {
    @ObservedObject var coordinator: CompanionCoordinator
    @State private var searchText: String = ""
    @State private var selectedGroup: String = "all"
    @State private var rebindingActionId: String? = nil
    @State private var keyMonitor: Any? = nil
    @State private var feedbackMessage: String = ""

    private let groups = ["all", "engine", "lights", "cruise", "cabin", "hud", "cameras"]

    private static let selectableKeys: [String] = [
        "A", "B", "C", "D", "E", "F", "G", "H", "I", "J", "K", "L", "M",
        "N", "O", "P", "Q", "R", "S", "T", "U", "V", "W", "X", "Y", "Z",
        "0", "1", "2", "3", "4", "5", "6", "7", "8", "9",
        "Space", "Enter", "LShift", "LCtrl", "Tab", "Esc",
        "[", "]", ";", "'", ",", ".", "/", "-", "=",
        "Up", "Down", "Left", "Right",
        "PageUp", "PageDown", "Home", "End", "Insert", "Delete",
        "F2", "F3", "F4", "F5", "F6", "F7", "F8",
        "Numpad0", "Numpad1", "Numpad2", "Numpad3", "Numpad4", "Numpad6",
        "Numpad7", "Numpad8", "Numpad9", "NumpadPlus", "NumpadMinus", "NumpadDot"
    ]

    private var filteredEntries: [KeymapActionEntry] {
        coordinator.keymapEntries.filter { entry in
            let matchesGroup = (selectedGroup == "all") || (entry.group == selectedGroup)
            let q = searchText.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
            let matchesSearch = q.isEmpty
                || entry.label.lowercased().contains(q)
                || entry.id.lowercased().contains(q)
                || entry.key.lowercased().contains(q)
            return matchesGroup && matchesSearch
        }
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 16) {
            HStack {
                VStack(alignment: .leading, spacing: 2) {
                    Text("58-Key Action Keymapping")
                        .font(.largeTitle.bold())
                    Text("Saved to ~/Library/Application Support/ApexDrive/custom-keymap.json • Syncs live to Android (:53537)")
                        .font(.caption)
                        .foregroundColor(.secondary)
                }
                Spacer()
                Button("Reset Defaults") {
                    stopKeyCapture()
                    coordinator.resetKeymapToDefaults()
                    feedbackMessage = "Reset all 58 keybindings to defaults."
                }
                .buttonStyle(.bordered)
            }

            HStack(spacing: 10) {
                TextField("Search action, ID, or key...", text: $searchText)
                    .textFieldStyle(.roundedBorder)
                    .frame(maxWidth: 320)

                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 6) {
                        ForEach(groups, id: \.self) { grp in
                            FilterChip(
                                title: grp == "all" ? "All (\(coordinator.keymapEntries.count))" : grp.capitalized,
                                isSelected: selectedGroup == grp
                            ) {
                                selectedGroup = grp
                            }
                        }
                    }
                }
            }

            if !feedbackMessage.isEmpty {
                Text(feedbackMessage)
                    .font(.caption.monospaced())
                    .foregroundColor(.cyan)
                    .padding(8)
                    .background(Color.cyan.opacity(0.12))
                    .cornerRadius(6)
            }

            VStack(spacing: 8) {
                ForEach(filteredEntries) { entry in
                    HStack(spacing: 12) {
                        VStack(alignment: .leading, spacing: 2) {
                            HStack(spacing: 6) {
                                Text(entry.label)
                                    .font(.headline)
                                Text(entry.group.uppercased())
                                    .font(.caption2.bold())
                                    .padding(.horizontal, 6)
                                    .padding(.vertical, 2)
                                    .background(Color.accentColor.opacity(0.16))
                                    .foregroundColor(.accentColor)
                                    .cornerRadius(4)
                            }
                            Text("\(entry.id) • mode: \(entry.mode) • default: \(entry.defaultKey)")
                                .font(.caption2.monospaced())
                                .foregroundColor(.secondary)
                        }

                        Spacer()

                        Button(rebindingActionId == entry.id ? "Press any key..." : "Bind: \(entry.key)") {
                            if rebindingActionId == entry.id {
                                stopKeyCapture()
                            } else {
                                startKeyCapture(for: entry.id)
                            }
                        }
                        .buttonStyle(.borderedProminent)
                        .tint(rebindingActionId == entry.id ? .orange : .accentColor)

                        Menu {
                            ForEach(Self.selectableKeys, id: \.self) { keyOpt in
                                Button(keyOpt) {
                                    stopKeyCapture()
                                    if coordinator.updateKeymapEntry(actionId: entry.id, key: keyOpt) {
                                        feedbackMessage = "Bound '\(entry.label)' -> \(keyOpt)"
                                    }
                                }
                            }
                        } label: {
                            Image(systemName: "chevron.down.circle")
                        }
                        .menuStyle(.borderlessButton)
                        .frame(width: 24)

                        Button("Test Key") {
                            let res = coordinator.testKeymapAction(entry.id)
                            feedbackMessage = "\(entry.label): \(res.reason)"
                        }
                        .buttonStyle(.bordered)
                    }
                    .padding(10)
                    .background(Color(nsColor: .controlBackgroundColor))
                    .overlay(RoundedRectangle(cornerRadius: 8).stroke(Color.primary.opacity(0.08), lineWidth: 1))
                    .cornerRadius(8)
                }
            }
        }
        .onDisappear {
            stopKeyCapture()
        }
    }

    private func startKeyCapture(for actionId: String) {
        stopKeyCapture()
        rebindingActionId = actionId
        keyMonitor = NSEvent.addLocalMonitorForEvents(matching: .keyDown) { event in
            if let mapped = Self.keyName(from: event) {
                if coordinator.updateKeymapEntry(actionId: actionId, key: mapped) {
                    feedbackMessage = "Bound '\(actionId)' -> \(mapped)"
                }
                stopKeyCapture()
                return nil
            }
            return event
        }
    }

    private func stopKeyCapture() {
        rebindingActionId = nil
        if let monitor = keyMonitor {
            NSEvent.removeMonitor(monitor)
            keyMonitor = nil
        }
    }

    private static func keyName(from event: NSEvent) -> String? {
        switch event.keyCode {
        case 49: return "Space"
        case 36: return "Enter"
        case 53: return "Esc"
        case 48: return "Tab"
        case 56: return "LShift"
        case 59: return "LCtrl"
        case 123: return "Left"
        case 124: return "Right"
        case 125: return "Down"
        case 126: return "Up"
        case 116: return "PageUp"
        case 121: return "PageDown"
        case 115: return "Home"
        case 119: return "End"
        case 114: return "Insert"
        case 117: return "Delete"
        case 120: return "F2"
        case 99: return "F3"
        case 118: return "F4"
        case 96: return "F5"
        case 97: return "F6"
        case 98: return "F7"
        case 100: return "F8"
        case 82: return "Numpad0"
        case 83: return "Numpad1"
        case 84: return "Numpad2"
        case 85: return "Numpad3"
        case 86: return "Numpad4"
        case 88: return "Numpad6"
        case 89: return "Numpad7"
        case 91: return "Numpad8"
        case 92: return "Numpad9"
        case 65: return "NumpadDot"
        case 69: return "NumpadPlus"
        case 78: return "NumpadMinus"
        default:
            guard let chars = event.charactersIgnoringModifiers?.uppercased(), !chars.isEmpty else {
                return nil
            }
            if KeyCodeCatalog.keyCode(for: chars) != nil {
                return chars
            }
            return nil
        }
    }
}

// MARK: - 5. Connection View
struct ConnectionView: View {
    @ObservedObject var coordinator: CompanionCoordinator

    var body: some View {
        VStack(alignment: .leading, spacing: 18) {
            Text("Wireless Connection & Diagnostics")
                .font(.largeTitle.bold())

            VStack(alignment: .leading, spacing: 8) {
                Text("Enter any active Wi-Fi IP below on Android or Web (or scan QR):")
                    .font(.headline)
                if coordinator.localIpAddresses.isEmpty {
                    Text("No active non-loopback IPv4 interfaces detected.")
                        .foregroundColor(.red)
                } else {
                    HStack(alignment: .top, spacing: 20) {
                        VStack(alignment: .leading, spacing: 4) {
                            ForEach(coordinator.localIpAddresses, id: \.self) { ip in
                                Text("\(ip)  (UDP \(coordinator.port) / ETS2 :53537)")
                                    .font(.title3.monospaced().bold())
                                    .foregroundColor(.cyan)
                            }
                            Toggle("Demo Mode: Stream Fake Test Telemetry (:53537) — OFF for real driving", isOn: Binding(
                                get: { coordinator.useSimulatorTelemetry },
                                set: { coordinator.useSimulatorTelemetry = $0 }
                            ))
                            .padding(.top, 6)
                            Toggle("Estimate Speedometer / RPM from Controller (Live HUD when SDK inactive)", isOn: $coordinator.estimateTelemetryFromController)
                            HStack(spacing: 10) {
                                Button("Enable USB ADB Link") {
                                    coordinator.enableUsbAdbLink()
                                }
                                .buttonStyle(.borderedProminent)
                                Text(coordinator.usbAdbStatus)
                                    .font(.caption.monospaced())
                                    .foregroundColor(coordinator.usbAdbConnected ? .green : .secondary)
                            }
                            .padding(.top, 4)
                        }
                        Spacer()
                        if !coordinator.localIpAddresses.isEmpty,
                           let qrImage = generatePairQrImage(ips: coordinator.localIpAddresses) {
                            Image(nsImage: qrImage)
                                .interpolation(.none)
                                .resizable()
                                .frame(width: 112, height: 112)
                                .padding(6)
                                .background(Color.white)
                                .cornerRadius(8)
                        }
                    }
                }
            }
            .padding()
            .background(Color.white.opacity(0.04))
            .cornerRadius(12)

            HStack(spacing: 12) {
                Button("Reset / Accept Fresh Session") {
                    coordinator.resetSession()
                }
                .buttonStyle(.borderedProminent)
                Button("Clear Diagnostics Log") {
                    coordinator.clearLogs()
                }
                .buttonStyle(.bordered)
                StatusPill(
                    title: coordinator.isListening ? "UDP Socket Listening (Local-Only)" : "Receiver Stopped",
                    color: coordinator.isListening ? .green : .red
                )
            }

            VStack(alignment: .leading, spacing: 8) {
                Text("Recent Safety & Session Event Log")
                    .font(.headline)
                ForEach(coordinator.logs.prefix(15)) { entry in
                    HStack(alignment: .top) {
                        Text("[\(entry.category)]")
                            .font(.caption.monospaced().bold())
                            .foregroundColor(.cyan)
                            .frame(width: 90, alignment: .leading)
                        Text(entry.message)
                            .font(.caption.monospaced())
                            .foregroundColor(.primary)
                    }
                }
            }
            .padding()
            .background(Color.white.opacity(0.04))
            .cornerRadius(12)
        }
    }
}

// MARK: - 6. Settings & Permissions View
struct SettingsPermissionsView: View {
    @ObservedObject var coordinator: CompanionCoordinator

    var body: some View {
        VStack(alignment: .leading, spacing: 18) {
            Text("Permissions, Appearance & Adapter Limits")
                .font(.largeTitle.bold())

            VStack(alignment: .leading, spacing: 10) {
                Text("Appearance & Driving Mode")
                    .font(.headline)
                HStack(spacing: 16) {
                    Picker("Appearance", selection: $coordinator.appearanceMode) {
                        ForEach(AppAppearanceMode.allCases) { mode in
                            Text(mode.rawValue).tag(mode)
                        }
                    }
                    .pickerStyle(.segmented)
                    Picker("Transmission", selection: $coordinator.transmissionMode) {
                        Text("Simple Auto (GTA V)").tag(TransmissionMode.simpleAuto)
                        Text("Real Auto (ETS2)").tag(TransmissionMode.realAuto)
                    }
                    .pickerStyle(.segmented)
                }
            }
            .padding()
            .background(Color(nsColor: .controlBackgroundColor))
            .overlay(RoundedRectangle(cornerRadius: 12).stroke(Color.primary.opacity(0.08), lineWidth: 1))
            .cornerRadius(12)

            ActiveGameProfileCard(coordinator: coordinator)

            // Quick Transmission & USB ADB Link Controls
            HStack(spacing: 14) {
                VStack(alignment: .leading, spacing: 8) {
                    Text("Transmission & Speedometer")
                        .font(.headline)
                    Picker("Transmission", selection: $coordinator.transmissionMode) {
                        Text("Simple Auto (GTA V)").tag(TransmissionMode.simpleAuto)
                        Text("Real Auto (ETS2)").tag(TransmissionMode.realAuto)
                    }
                    .pickerStyle(.segmented)
                    Toggle("Estimate Speedometer / RPM from Controller", isOn: $coordinator.estimateTelemetryFromController)
                        .font(.caption)
                }
                .padding()
                .frame(maxWidth: .infinity, alignment: .leading)
                .background(Color(nsColor: .controlBackgroundColor))
                .overlay(RoundedRectangle(cornerRadius: 12).stroke(Color.primary.opacity(0.08), lineWidth: 1))
                .cornerRadius(12)

                VStack(alignment: .leading, spacing: 8) {
                    HStack {
                        Text("USB ADB Link")
                            .font(.headline)
                        Spacer()
                        StatusPill(
                            title: coordinator.usbAdbConnected ? "USB LINKED" : "NOT LINKED",
                            color: coordinator.usbAdbConnected ? .green : .secondary
                        )
                    }
                    Text(coordinator.usbAdbStatus)
                        .font(.caption.monospaced())
                        .foregroundColor(.secondary)
                        .lineLimit(2)
                    Button("Enable USB ADB Link") {
                        coordinator.enableUsbAdbLink()
                    }
                    .buttonStyle(.borderedProminent)
                }
                .padding()
                .frame(maxWidth: .infinity, alignment: .leading)
                .background(Color(nsColor: .controlBackgroundColor))
                .overlay(RoundedRectangle(cornerRadius: 12).stroke(Color.primary.opacity(0.08), lineWidth: 1))
                .cornerRadius(12)
            }

            VStack(alignment: .leading, spacing: 10) {
                HStack {
                    VStack(alignment: .leading, spacing: 4) {
                        Text("macOS Accessibility Permission (CGEvent Keyboard Output)")
                            .font(.headline)
                        Text(coordinator.isAccessibilityGranted
                             ? "Granted — ApexDrive can post key events to target macOS apps/games."
                             : "Not yet granted — Click Request Permission and enable ApexDrive in System Settings > Privacy & Security > Accessibility.")
                            .font(.caption)
                            .foregroundColor(.secondary)
                    }
                    Spacer()
                    StatusPill(
                        title: coordinator.isAccessibilityGranted ? "GRANTED" : "DENIED / NEEDED",
                        color: coordinator.isAccessibilityGranted ? .green : .red
                    )
                }

                HStack {
                    Button("Request / Open Accessibility Prompt") {
                        coordinator.requestAccessibilityPermission()
                    }
                    .buttonStyle(.borderedProminent)

                    Button("Refresh Status") {
                        coordinator.refreshPermissions()
                    }
                }
            }
            .padding()
            .background(Color.white.opacity(0.04))
            .cornerRadius(12)

            // Milestone 5 Live Virtual Gamepad Probe & OS Controller Scanner
            ActiveGameProfileCard(coordinator: coordinator)

            // Quick Transmission & USB ADB Link Controls
            HStack(spacing: 14) {
                VStack(alignment: .leading, spacing: 8) {
                    Text("Transmission & Speedometer")
                        .font(.headline)
                    Picker("Transmission", selection: $coordinator.transmissionMode) {
                        Text("Simple Auto (GTA V)").tag(TransmissionMode.simpleAuto)
                        Text("Real Auto (ETS2)").tag(TransmissionMode.realAuto)
                    }
                    .pickerStyle(.segmented)
                    Toggle("Estimate Speedometer / RPM from Controller", isOn: $coordinator.estimateTelemetryFromController)
                        .font(.caption)
                }
                .padding()
                .frame(maxWidth: .infinity, alignment: .leading)
                .background(Color(nsColor: .controlBackgroundColor))
                .overlay(RoundedRectangle(cornerRadius: 12).stroke(Color.primary.opacity(0.08), lineWidth: 1))
                .cornerRadius(12)

                VStack(alignment: .leading, spacing: 8) {
                    HStack {
                        Text("USB ADB Link")
                            .font(.headline)
                        Spacer()
                        StatusPill(
                            title: coordinator.usbAdbConnected ? "USB LINKED" : "NOT LINKED",
                            color: coordinator.usbAdbConnected ? .green : .secondary
                        )
                    }
                    Text(coordinator.usbAdbStatus)
                        .font(.caption.monospaced())
                        .foregroundColor(.secondary)
                        .lineLimit(2)
                    Button("Enable USB ADB Link") {
                        coordinator.enableUsbAdbLink()
                    }
                    .buttonStyle(.borderedProminent)
                }
                .padding()
                .frame(maxWidth: .infinity, alignment: .leading)
                .background(Color(nsColor: .controlBackgroundColor))
                .overlay(RoundedRectangle(cornerRadius: 12).stroke(Color.primary.opacity(0.08), lineWidth: 1))
                .cornerRadius(12)
            }

            VStack(alignment: .leading, spacing: 10) {
                let report = coordinator.virtualGamepadReport
                HStack {
                    VStack(alignment: .leading, spacing: 4) {
                        Text("Virtual Gamepad Gate (Milestone 5 — Empirical OS Probe)")
                            .font(.headline)
                        Text("Live checks via Apple CoreHID, IOKit, Security SecTask, and GameController.framework")
                            .font(.caption)
                            .foregroundColor(.secondary)
                    }
                    Spacer()
                    StatusPill(
                        title: report.isSystemVirtualGamepadSupported ? "OS READY" : "BLOCKED",
                        color: report.isSystemVirtualGamepadSupported ? .green : .orange
                    )
                }

                VStack(alignment: .leading, spacing: 5) {
                    Text("• Host: \(report.osVersion) • \(report.architecture)")
                    Text("• com.apple.developer.hid.virtual.device entitlement: \(report.hasVirtualHIDEntitlement ? "PRESENT" : "MISSING (Paid Apple Developer Program + Apple approval required)")")
                    Text("• CoreHID.HIDVirtualDevice probe: \(report.coreHIDResult.summary)")
                    Text("• IOKit IOHIDUserDeviceCreateWithProperties probe: \(report.ioKitResult.summary)")
                    Text("• System Controllers (GCController=\(report.gameControllersCount), GCRacingWheel=\(report.racingWheelsCount), HID GamePads=\(report.detectedControllers.count))")
                }
                .font(.caption.monospaced())

                if !report.detectedControllers.isEmpty {
                    ForEach(report.detectedControllers) { ctrl in
                        Text("  ↳ [\(ctrl.source)] \(ctrl.name) (\(ctrl.category))")
                            .font(.caption2.monospaced())
                            .foregroundColor(.cyan)
                    }
                }

                HStack {
                    Button("Re-Run OS Probe & Scan Controllers") {
                        coordinator.runVirtualGamepadFeasibilityProbe()
                    }
                    .buttonStyle(.borderedProminent)
                }
            }
            .padding()
            .background(Color.white.opacity(0.04))
            .cornerRadius(12)

            VStack(alignment: .leading, spacing: 8) {
                Text("Honest Engineering Disclosures (Spec Appendix B)")
                    .font(.headline)
                Text("• Keyboard & Mouse fallback emits digital keys only; it cannot simulate continuous analog steering or proportional pedal percentage (10%/50%/100%) inside keyboard-only games.")
                Text("• Watchdog Safety: if Wi-Fi telemetry pauses > 200 ms, all currently held keys immediately receive KeyUp events.")
                Text("• Virtual Gamepad Adapter (M5) is BLOCKED without a paid Apple Developer Program certificate + Apple restricted HID/DriverKit entitlement approval. Never fakes virtual gamepads.")
            }
            .font(.caption)
            .foregroundColor(.secondary)
            .padding()
            .background(Color.white.opacity(0.04))
            .cornerRadius(12)
        }
    }
}

// MARK: - Reusable UI Components
struct ActiveGameProfileCard: View {
    @ObservedObject var coordinator: CompanionCoordinator

    private var activeId: String? { coordinator.activeProfile?.profileId }
    private var overrideId: String? { coordinator.manualProfileOverrideId }

    private var statusTitle: String {
        if let overrideId {
            if overrideId == ProfileStore.ets2ProfileId {
                return "ETS2 Active (Manual)"
            } else if overrideId == ProfileStore.gta5ProfileId || overrideId == "apex-profile-gta5-browser" {
                return "GTA V Active (Manual)"
            }
            return "Manual: \(coordinator.activeProfile?.displayName ?? overrideId)"
        }
        if activeId == ProfileStore.ets2ProfileId {
            return "ETS2 Recognized (Auto-Detect)"
        } else if activeId == ProfileStore.gta5ProfileId {
            return "GTA V Recognized (Auto-Detect)"
        } else if let name = coordinator.activeProfile?.displayName {
            return "\(name) (Auto-Detect)"
        }
        return "Auto-Detect (Waiting for ETS2 or GTA V)"
    }

    private var statusColor: Color {
        if activeId == ProfileStore.gta5ProfileId || overrideId == ProfileStore.gta5ProfileId {
            return .cyan
        }
        if activeId == ProfileStore.ets2ProfileId || overrideId == ProfileStore.ets2ProfileId {
            return .green
        }
        return coordinator.activeProfile != nil ? .green : .orange
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            HStack {
                VStack(alignment: .leading, spacing: 2) {
                    Text("Active Game Profile")
                        .font(.headline)
                    Text("1-click switch between Auto-Detect, ETS2, and GTA V (35ms PWM WASD + Space/H/V/E)")
                        .font(.caption)
                        .foregroundColor(.secondary)
                }
                Spacer()
                StatusPill(title: statusTitle, color: statusColor)
            }

            HStack(spacing: 10) {
                profileButton(
                    title: "Auto-Detect",
                    icon: "sparkles",
                    isSelected: overrideId == nil,
                    accent: .orange
                ) {
                    coordinator.manualProfileOverrideId = nil
                }

                profileButton(
                    title: "ETS2",
                    icon: "truck.box.fill",
                    isSelected: overrideId == ProfileStore.ets2ProfileId,
                    accent: .green
                ) {
                    coordinator.manualProfileOverrideId = ProfileStore.ets2ProfileId
                }

                profileButton(
                    title: "GTA V",
                    icon: "car.fill",
                    isSelected: overrideId == ProfileStore.gta5ProfileId,
                    accent: .cyan
                ) {
                    coordinator.manualProfileOverrideId = ProfileStore.gta5ProfileId
                }
            }
        }
        .padding()
        .background(Color(nsColor: .controlBackgroundColor))
        .overlay(RoundedRectangle(cornerRadius: 12).stroke(statusColor.opacity(0.35), lineWidth: 1))
        .cornerRadius(12)
    }

    private func profileButton(
        title: String,
        icon: String,
        isSelected: Bool,
        accent: Color,
        action: @escaping () -> Void
    ) -> some View {
        Button(action: action) {
            HStack(spacing: 6) {
                Image(systemName: icon)
                Text(title)
                    .font(.system(size: 13, weight: isSelected ? .bold : .medium))
            }
            .frame(maxWidth: .infinity)
            .padding(.vertical, 8)
            .background(isSelected ? accent.opacity(0.24) : Color.primary.opacity(0.06))
            .foregroundColor(isSelected ? .primary : .secondary)
            .overlay(RoundedRectangle(cornerRadius: 8).stroke(isSelected ? accent : Color.clear, lineWidth: 1.5))
            .cornerRadius(8)
        }
        .buttonStyle(.plain)
    }
}

struct StatusPill: View {
    let title: String
    let color: Color

    var body: some View {
        HStack(spacing: 6) {
            Circle().fill(color).frame(width: 8, height: 8)
            Text(title).font(.caption.bold())
        }
        .padding(.horizontal, 10)
        .padding(.vertical, 5)
        .background(color.opacity(0.16))
        .cornerRadius(20)
    }
}

struct InfoCard: View {
    let title: String
    let value: String
    let subtitle: String

    var body: some View {
        VStack(alignment: .leading, spacing: 6) {
            Text(title)
                .font(.caption)
                .foregroundColor(.secondary)
            Text(value)
                .font(.headline)
                .foregroundColor(.primary)
                .lineLimit(2)
            Text(subtitle)
                .font(.caption2.monospaced())
                .foregroundColor(.secondary)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding()
        .background(Color(nsColor: .controlBackgroundColor))
        .overlay(RoundedRectangle(cornerRadius: 10).stroke(Color.primary.opacity(0.08), lineWidth: 1))
        .cornerRadius(10)
    }
}

struct AdapterRow: View {
    let title: String
    let status: String
    let isReady: Bool
    let note: String

    var body: some View {
        VStack(alignment: .leading, spacing: 4) {
            HStack {
                Text(title).font(.subheadline.bold())
                Spacer()
                Text(isReady ? "READY" : "UNAVAILABLE")
                    .font(.caption2.bold())
                    .foregroundColor(isReady ? .green : .orange)
            }
            Text(status).font(.caption.monospaced()).foregroundColor(isReady ? .green : .orange)
            Text(note).font(.caption2).foregroundColor(.secondary)
        }
        .padding()
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(Color.black.opacity(0.22))
        .cornerRadius(8)
    }
}

struct SteeringBarGauge: View {
    let value: Double // -1 .. +1

    var body: some View {
        GeometryReader { geo in
            let w = geo.size.width
            let center = w / 2.0
            let clamped = max(-1.0, min(value, 1.0))
            let indicatorX = center + clamped * (center - 8)
            ZStack(alignment: .leading) {
                RoundedRectangle(cornerRadius: 6)
                    .fill(Color.black.opacity(0.4))
                Rectangle()
                    .fill(Color.white.opacity(0.25))
                    .frame(width: 2, height: 18)
                    .offset(x: center - 1)
                Circle()
                    .fill(Color.cyan)
                    .frame(width: 14, height: 14)
                    .offset(x: indicatorX - 7)
            }
        }
        .frame(height: 22)
    }
}

struct PedalTelemetryGauge: View {
    let label: String
    let value: Double // 0..1
    let color: Color

    var body: some View {
        VStack(alignment: .leading, spacing: 6) {
            HStack {
                Text(label).font(.caption.bold())
                Spacer()
                Text("\(Int((value * 100.0).rounded()))%")
                    .font(.headline.monospaced().bold())
                    .foregroundColor(color)
            }
            GeometryReader { geo in
                ZStack(alignment: .leading) {
                    RoundedRectangle(cornerRadius: 5)
                        .fill(Color.black.opacity(0.4))
                    RoundedRectangle(cornerRadius: 5)
                        .fill(color)
                        .frame(width: max(0, geo.size.width * max(0.0, min(value, 1.0))))
                }
            }
            .frame(height: 14)
        }
        .frame(maxWidth: .infinity)
    }
}

struct TelemetryTile: View {
    let label: String
    let value: String
    let active: Bool
    let color: Color

    var body: some View {
        VStack(alignment: .leading, spacing: 4) {
            Text(label).font(.caption2).foregroundColor(.secondary)
            Text(value)
                .font(.caption.monospaced().bold())
                .foregroundColor(active ? color : .secondary)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(10)
        .background(Color.black.opacity(0.22))
        .cornerRadius(8)
    }
}

private func generatePairQrImage(ips rawEntries: [String]) -> NSImage? {
    let cleanIps = rawEntries.map { $0.components(separatedBy: ": ").last ?? $0 }.filter { !$0.isEmpty }
    guard !cleanIps.isEmpty else { return nil }
    let ipsCsv = cleanIps.joined(separator: ",").addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? cleanIps[0]
    let hostName = (Host.current().localizedName ?? "Mac").addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? "Mac"
    let pairUrl = "apexdrive://pair?ips=\(ipsCsv)&udp=53535&ws=53536&tel=53537&http=5173&plat=macos&name=\(hostName)"
    let context = CIContext()
    let filter = CIFilter.qrCodeGenerator()
    filter.message = Data(pairUrl.utf8)
    filter.correctionLevel = "M"
    guard let output = filter.outputImage else { return nil }
    let scaled = output.transformed(by: CGAffineTransform(scaleX: 8, y: 8))
    guard let cgImage = context.createCGImage(scaled, from: scaled.extent) else { return nil }
    return NSImage(cgImage: cgImage, size: NSSize(width: scaled.extent.width, height: scaled.extent.height))
}
