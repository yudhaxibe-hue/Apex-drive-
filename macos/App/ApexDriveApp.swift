import SwiftUI
import AppKit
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
    case connection = "Connection"
    case settings = "Settings"

    var id: String { rawValue }

    var symbolName: String {
        switch self {
        case .home: return "gauge.with.needle"
        case .inputMonitor: return "steeringwheel"
        case .gameDetection: return "app.badge.checkmark"
        case .profiles: return "slider.horizontal.3"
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
                .preferredColorScheme(.dark)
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
                            .foregroundColor(.white)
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
                        .background(Color.white.opacity(0.08))
                        .cornerRadius(8)
                    }
                    .buttonStyle(.plain)
                }
                .padding(12)
            }
            .frame(width: 225)
            .background(Color(red: 0.08, green: 0.09, blue: 0.11))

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
                    case .connection:
                        ConnectionView(coordinator: coordinator)
                    case .settings:
                        SettingsPermissionsView(coordinator: coordinator)
                    }
                }
                .padding(24)
                .frame(maxWidth: .infinity, alignment: .topLeading)
            }
            .background(Color(red: 0.10, green: 0.11, blue: 0.13))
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
                    title: coordinator.isPhoneConnected ? "Honor 200 — Connected" : "Honor 200 — Waiting",
                    color: coordinator.isPhoneConnected ? .green : .orange
                )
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

            LazyVGrid(columns: [GridItem(.flexible()), GridItem(.flexible())], spacing: 14) {
                InfoCard(title: "Phone Status", value: coordinator.isPhoneConnected ? "Connected (\(coordinator.phoneIpAddress))" : "Waiting on UDP :\(coordinator.port)", subtitle: String(format: "%.1f Hz • %llu packets", coordinator.metrics.currentPacketRateHz, coordinator.metrics.totalPacketsReceived))

                InfoCard(title: "Input Output Status", value: coordinator.routingStatus.label, subtitle: coordinator.heldKeySummary)

                InfoCard(title: "Foreground App", value: coordinator.foregroundApp.displayName, subtitle: coordinator.foregroundApp.bundleIdentifier ?? "No bundle ID")

                InfoCard(
                    title: "Active Profile & Input Mode",
                    value: coordinator.activeProfile?.displayName ?? "Unconfigured (Safe Idle)",
                    subtitle: coordinator.activeProfile != nil
                        ? "Keyboard & Mouse (Digital Fallback — Analog Unavailable)"
                        : "Select or override a profile under Game Detection"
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
            Text("Foreground App Detection & Manual Override")
                .font(.largeTitle.bold())

            InfoCard(
                title: "Current Frontmost Application",
                value: coordinator.foregroundApp.displayName,
                subtitle: "Bundle ID: \(coordinator.foregroundApp.bundleIdentifier ?? "unknown") • PID: \(coordinator.foregroundApp.processIdentifier)"
            )

            VStack(alignment: .leading, spacing: 10) {
                Text("Profile Resolution")
                    .font(.headline)
                Text(coordinator.activeProfile?.displayName ?? "No matched profile — Safe Unconfigured State (no keystrokes sent)")
                    .foregroundColor(coordinator.activeProfile == nil ? .orange : .green)

                Divider()

                Text("Manual Profile Override (For Browser Games / Test Targets)")
                    .font(.subheadline.bold())
                Text("Unknown apps stay safely unconfigured unless you explicitly pick a manual override profile here.")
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
        }
    }
}

// MARK: - 4. Profiles View
struct ProfilesView: View {
    @ObservedObject var coordinator: CompanionCoordinator
    @State private var selectedProfileId: String?
    @State private var jsonStatusMessage: String = ""

    var body: some View {
        VStack(alignment: .leading, spacing: 16) {
            HStack {
                Text("Game Profiles & Compatibility Catalogue")
                    .font(.largeTitle.bold())
                Spacer()
                Button("Copy JSON Export") {
                    let json = coordinator.exportProfilesJSON()
                    NSPasteboard.general.clearContents()
                    NSPasteboard.general.setString(json, forType: .string)
                    jsonStatusMessage = "Copied \(coordinator.profiles.count) profiles JSON to clipboard."
                }
            }

            if !jsonStatusMessage.isEmpty {
                Text(jsonStatusMessage)
                    .font(.caption)
                    .foregroundColor(.green)
            }

            ForEach(coordinator.profiles) { profile in
                VStack(alignment: .leading, spacing: 6) {
                    HStack {
                        Text(profile.displayName)
                            .font(.headline)
                        Spacer()
                        Text(profile.evidence.status.badgeTitle.uppercased())
                            .font(.caption2.bold())
                            .padding(.horizontal, 8)
                            .padding(.vertical, 3)
                            .background(Color.orange.opacity(0.2))
                            .foregroundColor(.orange)
                            .cornerRadius(4)
                    }
                    Text("Bundle Match: \(profile.match.bundleIdentifier ?? "Manual / Any") • Mode: \(profile.inputMode.rawValue)")
                        .font(.caption.monospaced())
                        .foregroundColor(.secondary)
                    Text("Keys: Steer=\(profile.keyboardMapping.steerLeftKey)/\(profile.keyboardMapping.steerRightKey) • Gas=\(profile.keyboardMapping.acceleratorKey) • Brake=\(profile.keyboardMapping.brakeKey) • E-Brake=\(profile.keyboardMapping.handbrakeKey) • Turns=\(profile.keyboardMapping.turnLeftKey)/\(profile.keyboardMapping.turnRightKey)")
                        .font(.caption.monospaced())
                    Text(profile.evidence.notes)
                        .font(.caption)
                        .foregroundColor(.secondary)
                }
                .padding()
                .background(Color.white.opacity(0.04))
                .cornerRadius(10)
            }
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
                Text("Enter any active Wi-Fi IP below on Honor 200 (Config -> Mac IPv4):")
                    .font(.headline)
                if coordinator.localIpAddresses.isEmpty {
                    Text("No active non-loopback IPv4 interfaces detected.")
                        .foregroundColor(.red)
                } else {
                    ForEach(coordinator.localIpAddresses, id: \.self) { ip in
                        Text("\(ip)  (UDP Port \(coordinator.port))")
                            .font(.title3.monospaced().bold())
                            .foregroundColor(.cyan)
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
                StatusPill(
                    title: coordinator.isListening ? "UDP Socket Listening" : "Receiver Stopped",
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
            Text("Permissions, Safety & Adapter Limits")
                .font(.largeTitle.bold())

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
                .foregroundColor(.white)
                .lineLimit(2)
            Text(subtitle)
                .font(.caption2.monospaced())
                .foregroundColor(.secondary)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding()
        .background(Color.white.opacity(0.04))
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
