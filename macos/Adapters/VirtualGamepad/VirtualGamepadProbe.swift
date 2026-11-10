import Foundation
#if canImport(CoreHID)
import CoreHID
#endif
import GameController
import IOKit
import IOKit.hid
import Security

public enum HIDProbeBackendResult: Equatable, Sendable {
    case succeeded
    case blockedReturnedNil(reason: String)
    case unavailableOSVersion(minimum: String)

    public var isAvailable: Bool {
        if case .succeeded = self { return true }
        return false
    }

    public var summary: String {
        switch self {
        case .succeeded:
            return "Ready — OS permitted virtual HID device handle"
        case .blockedReturnedNil(let reason):
            return "BLOCKED — \(reason)"
        case .unavailableOSVersion(let minimum):
            return "Unavailable (requires \(minimum)+)"
        }
    }
}

public struct DetectedSystemController: Identifiable, Equatable, Sendable {
    public let id: String
    public let name: String
    public let source: String
    public let vendorId: Int?
    public let productId: Int?
    public let category: String

    public init(
        id: String,
        name: String,
        source: String,
        vendorId: Int? = nil,
        productId: Int? = nil,
        category: String
    ) {
        self.id = id
        self.name = name
        self.source = source
        self.vendorId = vendorId
        self.productId = productId
        self.category = category
    }
}

public struct VirtualGamepadFeasibilityReport: Equatable, Sendable {
    public let checkedAt: Date
    public let osVersion: String
    public let architecture: String
    public let hasVirtualHIDEntitlement: Bool
    public let hasDriverKitHIDEntitlement: Bool
    public let hasSystemExtensionInstallEntitlement: Bool
    public let coreHIDResult: HIDProbeBackendResult
    public let ioKitResult: HIDProbeBackendResult
    public let gameControllersCount: Int
    public let racingWheelsCount: Int
    public let detectedControllers: [DetectedSystemController]

    public var isSystemVirtualGamepadSupported: Bool {
        coreHIDResult.isAvailable || ioKitResult.isAvailable
    }

    public var blockerSummary: String {
        if isSystemVirtualGamepadSupported {
            return "Verified OS virtual HID capability available."
        }
        return "Blocked on macOS \(osVersion): missing Apple restricted entitlement 'com.apple.developer.hid.virtual.device' (requires Paid Apple Developer Program + Apple entitlement approval + DriverKit/CoreHID provisioning profile). Keyboard & Mouse fallback remains active."
    }
}

/// Standard USB HID Gamepad / Racing Controller Report Descriptor
/// (Generic Desktop 0x01 -> Game Pad 0x05: X steering Int16, Z accelerator UInt8, Rz brake UInt8, 8 buttons).
public enum HIDGamepadDescriptor {
    public static let standardGamepad: Data = Data([
        0x05, 0x01,       // Usage Page (Generic Desktop Ctrls)
        0x09, 0x05,       // Usage (Game Pad)
        0xA1, 0x01,       // Collection (Application)
        0xA1, 0x00,       //   Collection (Physical)
        0x05, 0x01,       //     Usage Page (Generic Desktop Ctrls)
        0x09, 0x30,       //     Usage (X - Steering)
        0x16, 0x01, 0x80, //     Logical Minimum (-32767)
        0x26, 0xFF, 0x7F, //     Logical Maximum (32767)
        0x75, 0x10,       //     Report Size (16)
        0x95, 0x01,       //     Report Count (1)
        0x81, 0x02,       //     Input (Data,Var,Abs)
        0x09, 0x32,       //     Usage (Z - Accelerator)
        0x09, 0x35,       //     Usage (Rz - Brake)
        0x15, 0x00,       //     Logical Minimum (0)
        0x26, 0xFF, 0x00, //     Logical Maximum (255)
        0x75, 0x08,       //     Report Size (8)
        0x95, 0x02,       //     Report Count (2)
        0x81, 0x02,       //     Input (Data,Var,Abs)
        0x05, 0x09,       //     Usage Page (Button)
        0x19, 0x01,       //     Usage Minimum (Button 1)
        0x29, 0x08,       //     Usage Maximum (Button 8)
        0x15, 0x00,       //     Logical Minimum (0)
        0x25, 0x01,       //     Logical Maximum (1)
        0x75, 0x01,       //     Report Size (1)
        0x95, 0x08,       //     Report Count (8)
        0x81, 0x02,       //     Input (Data,Var,Abs)
        0xC0,             //   End Collection
        0xC0              // End Collection
    ])
}

public protocol VirtualGamepadEnvironmentChecking: Sendable {
    func runProbe() -> VirtualGamepadFeasibilityReport
}

@_silgen_name("IOHIDUserDeviceCreateWithProperties")
private func ApexIOHIDUserDeviceCreateWithProperties(
    _ allocator: CFAllocator?,
    _ properties: CFDictionary,
    _ options: IOOptionBits
) -> Unmanaged<AnyObject>?

/// Non-destructive runtime probe executing genuine macOS API checks
/// (`Security.SecTask`, `CoreHID.HIDVirtualDevice`, `IOKit`, `GameController`, `IOHIDDevice` IORegistry scan)
/// without bypassing SIP, AMFI, TCC, or fabricating fake virtual controllers.
public final class SystemVirtualGamepadProbe: VirtualGamepadEnvironmentChecking, @unchecked Sendable {
    public init() {}

    public func runProbe() -> VirtualGamepadFeasibilityReport {
        let osVer = ProcessInfo.processInfo.operatingSystemVersionString
        #if arch(arm64)
        let arch = "arm64 (Apple Silicon)"
        #elseif arch(x86_64)
        let arch = "x86_64"
        #else
        let arch = "unknown"
        #endif

        let hasVirtualHID = hasBooleanEntitlement("com.apple.developer.hid.virtual.device")
        let hasDriverKitHID = hasBooleanEntitlement("com.apple.developer.driverkit.family.hid.device")
        let hasSysExt = hasBooleanEntitlement("com.apple.developer.system-extension.install")

        let coreHIDOutcome = probeCoreHID()
        let ioKitOutcome = probeIOKitUserDevice()

        // Scan OS-recognized controllers via GameController framework + read-only IORegistry metadata
        let gcControllers = GCController.controllers()
        let racingWheels = GCRacingWheel.connectedRacingWheels
        var detected: [DetectedSystemController] = []

        for (index, gc) in gcControllers.enumerated() {
            detected.append(
                DetectedSystemController(
                    id: "gc-\(index)-\(gc.vendorName ?? "unknown")",
                    name: gc.vendorName ?? "GCController #\(index)",
                    source: "GameController (GCController)",
                    category: gc.productCategory
                )
            )
        }

        for (index, wheel) in racingWheels.enumerated() {
            detected.append(
                DetectedSystemController(
                    id: "wheel-\(index)-\(wheel.vendorName ?? "unknown")",
                    name: wheel.vendorName ?? "RacingWheel #\(index)",
                    source: "GameController (GCRacingWheel)",
                    category: wheel.productCategory
                )
            )
        }

        let hidGamepads = scanIORegistryHIDControllers()
        detected.append(contentsOf: hidGamepads)

        return VirtualGamepadFeasibilityReport(
            checkedAt: Date(),
            osVersion: osVer,
            architecture: arch,
            hasVirtualHIDEntitlement: hasVirtualHID,
            hasDriverKitHIDEntitlement: hasDriverKitHID,
            hasSystemExtensionInstallEntitlement: hasSysExt,
            coreHIDResult: coreHIDOutcome,
            ioKitResult: ioKitOutcome,
            gameControllersCount: gcControllers.count,
            racingWheelsCount: racingWheels.count,
            detectedControllers: detected
        )
    }

    private func hasBooleanEntitlement(_ key: String) -> Bool {
        guard let task = SecTaskCreateFromSelf(nil) else { return false }
        var error: Unmanaged<CFError>?
        let value = SecTaskCopyValueForEntitlement(task, key as CFString, &error)
        return (value as? Bool) ?? false
    }

    private func probeCoreHID() -> HIDProbeBackendResult {
        #if canImport(CoreHID)
        if #available(macOS 15.0, *) {
            let props = HIDVirtualDevice.Properties(
                descriptor: HIDGamepadDescriptor.standardGamepad,
                vendorID: 0x045E,
                productID: 0x02EA,
                product: "ApexDrive M5 Probe",
                manufacturer: "ApexDrive"
            )
            if HIDVirtualDevice(properties: props) != nil {
                return .succeeded
            }
            return .blockedReturnedNil(
                reason: "HIDVirtualDevice(properties:) returned nil (missing 'com.apple.developer.hid.virtual.device' entitlement)"
            )
        } else {
            return .unavailableOSVersion(minimum: "macOS 15.0")
        }
        #else
        return .unavailableOSVersion(minimum: "CoreHID SDK")
        #endif
    }

    private func probeIOKitUserDevice() -> HIDProbeBackendResult {
        let cfProps: [String: Any] = [
            kIOHIDReportDescriptorKey as String: HIDGamepadDescriptor.standardGamepad,
            kIOHIDVendorIDKey as String: 0x045E,
            kIOHIDProductIDKey as String: 0x02EA,
            kIOHIDProductKey as String: "ApexDrive M5 Legacy Probe"
        ]
        if let dev = ApexIOHIDUserDeviceCreateWithProperties(kCFAllocatorDefault, cfProps as CFDictionary, 0) {
            _ = dev.takeRetainedValue()
            return .succeeded
        }
        return .blockedReturnedNil(
            reason: "IOHIDUserDeviceCreateWithProperties returned NULL (missing restricted entitlement)"
        )
    }

    /// Read-only IORegistry inspection of IOHIDDevice entries matching GamePad / Joystick / MultiAxis usages.
    /// Does NOT open IOHIDManager taps or keyboard monitors, avoiding any Input Monitoring TCC prompt.
    private func scanIORegistryHIDControllers() -> [DetectedSystemController] {
        var results: [DetectedSystemController] = []
        guard let matching = IOServiceMatching("IOHIDDevice") else { return results }
        var iterator: io_iterator_t = 0
        guard IOServiceGetMatchingServices(kIOMainPortDefault, matching, &iterator) == KERN_SUCCESS else {
            return results
        }
        defer { IOObjectRelease(iterator) }

        var service = IOIteratorNext(iterator)
        var index = 0
        while service != 0 {
            defer {
                IOObjectRelease(service)
                service = IOIteratorNext(iterator)
            }
            var propsRef: Unmanaged<CFMutableDictionary>?
            guard IORegistryEntryCreateCFProperties(service, &propsRef, kCFAllocatorDefault, 0) == KERN_SUCCESS,
                  let props = propsRef?.takeRetainedValue() as? [String: Any] else {
                continue
            }

            let usagePage = props[kIOHIDPrimaryUsagePageKey as String] as? Int ?? 0
            let usage = props[kIOHIDPrimaryUsageKey as String] as? Int ?? 0
            // Generic Desktop (0x01): Joystick (0x04), Game Pad (0x05), Multi-axis Controller (0x08)
            let isGameHID = (usagePage == 0x01) && (usage == 0x04 || usage == 0x05 || usage == 0x08)
            guard isGameHID else { continue }

            let name = props[kIOHIDProductKey as String] as? String ?? "HID Game Controller"
            let vid = props[kIOHIDVendorIDKey as String] as? Int
            let pid = props[kIOHIDProductIDKey as String] as? Int
            let transport = props[kIOHIDTransportKey as String] as? String ?? "HID"
            results.append(
                DetectedSystemController(
                    id: "iohid-\(index)-\(name)",
                    name: name,
                    source: "IOKit IOHIDDevice (\(transport))",
                    vendorId: vid,
                    productId: pid,
                    category: "UsagePage=\(usagePage) Usage=\(usage)"
                )
            )
            index += 1
        }
        return results
    }
}
