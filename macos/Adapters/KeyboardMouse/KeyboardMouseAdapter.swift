import Foundation
#if canImport(ApplicationServices)
import ApplicationServices
#endif
#if canImport(CoreGraphics)
import CoreGraphics
#endif

public protocol KeyEventSink: AnyObject {
    var isPermissionGranted: Bool { get }
    func promptForPermission()
    func sendKey(keyCode: UInt16, keyDown: Bool) -> Bool
}

public enum KeyCodeCatalog {
    private static let map: [String: UInt16] = [
        "A": 0, "S": 1, "D": 2, "F": 3, "H": 4, "G": 5, "Z": 6, "X": 7,
        "C": 8, "V": 9, "B": 11, "Q": 12, "W": 13, "E": 14, "R": 15,
        "Y": 16, "T": 17, "1": 18, "2": 19, "3": 20, "4": 21, "6": 22,
        "5": 23, "=": 24, "9": 25, "7": 26, "-": 27, "8": 28, "0": 29,
        "]": 30, "O": 31, "U": 32, "[": 33, "I": 34, "P": 35, "L": 37,
        "J": 38, "K": 40, ";": 41, ",": 43, "/": 44, "N": 45, "M": 46,
        ".": 47, "TAB": 48, "SPACE": 49, "RETURN": 36, "ENTER": 36,
        "ESC": 53, "SHIFT": 56, "CTRL": 59, "OPTION": 58,
        "LEFT": 123, "RIGHT": 124, "DOWN": 125, "UP": 126
    ]

    public static func keyCode(for name: String) -> UInt16? {
        let normalized = name.trimmingCharacters(in: .whitespacesAndNewlines).uppercased()
        return map[normalized]
    }
}

public final class SystemCGEventSink: KeyEventSink, @unchecked Sendable {
    public init() {}

    public var isPermissionGranted: Bool {
        #if canImport(ApplicationServices)
        return AXIsProcessTrusted()
        #else
        return false
        #endif
    }

    public func promptForPermission() {
        #if canImport(ApplicationServices)
        // Use string literal "AXTrustedCheckOptionPrompt" directly so Swift 6 concurrency
        // does not touch C global CFStringRef kAXTrustedCheckOptionPrompt across actor boundaries.
        let options = ["AXTrustedCheckOptionPrompt": true] as CFDictionary
        _ = AXIsProcessTrustedWithOptions(options)
        #endif
    }

    public func sendKey(keyCode: UInt16, keyDown: Bool) -> Bool {
        #if canImport(ApplicationServices) && canImport(CoreGraphics)
        guard AXIsProcessTrusted() else {
            return false
        }
        guard let event = CGEvent(
            keyboardEventSource: nil,
            virtualKey: CGKeyCode(keyCode),
            keyDown: keyDown
        ) else {
            return false
        }
        event.post(tap: .cghidEventTap)
        return true
        #else
        return false
        #endif
    }
}

public final class KeyboardMouseAdapter: InputAdapter, @unchecked Sendable {
    public let displayName = "Keyboard & Mouse Fallback"
    public let kind: ProfileInputMode = .keyboardMouse
    public let supportsTrueAnalogSteering = false
    public let supportsTrueAnalogPedals = false
    public let limitationDisclosure = "Keyboard keys are digital/binary only. Analog steering fidelity and proportional pedal pressure (10%/50%/100%) require a verified virtual gamepad in Milestone 5."

    private let sink: KeyEventSink
    private let queue = DispatchQueue(label: "com.apexdrive.kbmouse.adapter", qos: .userInteractive)
    private var heldKeyCodes: Set<UInt16> = []
    private var lastHeadlights: Bool?
    private var lastCamera: Bool?
    private var lastTurnState: TurnIndicatorState?
    private var lastGear: UInt8?

    public private(set) var totalKeyEventsPosted: UInt64 = 0
    public private(set) var lastActionSummary: String = "Idle"

    public var currentlyHeldKeyCodes: Set<UInt16> {
        queue.sync { heldKeyCodes }
    }

    public var availability: AdapterAvailability {
        if sink.isPermissionGranted {
            return .ready
        } else {
            return .permissionRequired(
                reason: "Accessibility permission denied or not yet granted in System Settings > Privacy & Security > Accessibility."
            )
        }
    }

    public init(sink: KeyEventSink = SystemCGEventSink()) {
        self.sink = sink
    }

    public func requestPermission() {
        sink.promptForPermission()
    }

    public func apply(packet: ControllerPacket, profile: GameProfile) {
        queue.sync {
            guard sink.isPermissionGranted else {
                releaseAllLocked(reason: "Accessibility permission not granted")
                return
            }

            let mapping = profile.keyboardMapping
            var desiredKeys: Set<UInt16> = []

            // Steering mapped cleanly to mutually exclusive left/right digital keys
            let rawSteer = Double(packet.steering)
            let steer = profile.steering.invertSteering ? -rawSteer : rawSteer
            if steer <= -mapping.steerThreshold, let k = KeyCodeCatalog.keyCode(for: mapping.steerLeftKey) {
                desiredKeys.insert(k)
            } else if steer >= mapping.steerThreshold, let k = KeyCodeCatalog.keyCode(for: mapping.steerRightKey) {
                desiredKeys.insert(k)
            }

            // Pedals (binary threshold in keyboard fallback mode, never misrepresented as true analog)
            if Double(packet.accelerator) >= mapping.pedalThreshold,
               let k = KeyCodeCatalog.keyCode(for: mapping.acceleratorKey) {
                desiredKeys.insert(k)
            }
            if Double(packet.brake) >= mapping.pedalThreshold,
               let k = KeyCodeCatalog.keyCode(for: mapping.brakeKey) {
                desiredKeys.insert(k)
            }

            // Hold-while-active controls
            if packet.isHandbrakeEngaged, let k = KeyCodeCatalog.keyCode(for: mapping.handbrakeKey) {
                desiredKeys.insert(k)
            }
            if packet.hornActive, let k = KeyCodeCatalog.keyCode(for: mapping.hornKey) {
                desiredKeys.insert(k)
            }
            if packet.isPaddleMinusActive, let k = KeyCodeCatalog.keyCode(for: mapping.paddleMinusKey) {
                desiredKeys.insert(k)
            }
            if packet.isPaddlePlusActive, let k = KeyCodeCatalog.keyCode(for: mapping.paddlePlusKey) {
                desiredKeys.insert(k)
            }
            switch packet.dPad {
            case 1:
                if let k = KeyCodeCatalog.keyCode(for: mapping.dPadUpKey) { desiredKeys.insert(k) }
            case 2:
                if let k = KeyCodeCatalog.keyCode(for: mapping.dPadDownKey) { desiredKeys.insert(k) }
            case 3:
                if let k = KeyCodeCatalog.keyCode(for: mapping.dPadLeftKey) { desiredKeys.insert(k) }
            case 4:
                if let k = KeyCodeCatalog.keyCode(for: mapping.dPadRightKey) { desiredKeys.insert(k) }
            default:
                break
            }

            // Diff keys: release unneeded keys before pressing new ones
            let keysToRelease = heldKeyCodes.subtracting(desiredKeys)
            let keysToPress = desiredKeys.subtracting(heldKeyCodes)

            for code in keysToRelease.sorted() {
                if sink.sendKey(keyCode: code, keyDown: false) {
                    heldKeyCodes.remove(code)
                    totalKeyEventsPosted += 1
                }
            }

            for code in keysToPress.sorted() {
                if sink.sendKey(keyCode: code, keyDown: true) {
                    heldKeyCodes.insert(code)
                    totalKeyEventsPosted += 1
                }
            }

            // Edge-triggered momentary pulses for dashboard vehicle switches
            if let prevTurn = lastTurnState, prevTurn != packet.turnIndicatorState {
                switch packet.turnIndicatorState {
                case .left:
                    pulseKeyLocked(mapping.turnLeftKey)
                case .right:
                    pulseKeyLocked(mapping.turnRightKey)
                case .off:
                    if prevTurn == .left { pulseKeyLocked(mapping.turnLeftKey) }
                    if prevTurn == .right { pulseKeyLocked(mapping.turnRightKey) }
                }
            }
            lastTurnState = packet.turnIndicatorState

            if let prevLights = lastHeadlights, prevLights != packet.headlightsOn {
                pulseKeyLocked(mapping.headlightsKey)
            }
            lastHeadlights = packet.headlightsOn

            if let prevCam = lastCamera, prevCam != packet.cameraViewToggle {
                pulseKeyLocked(mapping.cameraKey)
            }
            lastCamera = packet.cameraViewToggle

            if let prevGear = lastGear, prevGear != packet.gear {
                if packet.gear > prevGear {
                    pulseKeyLocked(mapping.gearUpKey)
                } else {
                    pulseKeyLocked(mapping.gearDownKey)
                }
            }
            lastGear = packet.gear

            lastActionSummary = heldKeyCodes.isEmpty ? "Neutral (no keys held)" : "Holding \(heldKeyCodes.count) key(s)"
        }
    }

    public func releaseAllInputs(reason: String) {
        queue.sync {
            releaseAllLocked(reason: reason)
        }
    }

    private func pulseKeyLocked(_ keyName: String) {
        guard let code = KeyCodeCatalog.keyCode(for: keyName) else { return }
        if sink.sendKey(keyCode: code, keyDown: true) {
            totalKeyEventsPosted += 1
        }
        if sink.sendKey(keyCode: code, keyDown: false) {
            totalKeyEventsPosted += 1
        }
    }

    private func releaseAllLocked(reason: String) {
        for code in heldKeyCodes.sorted() {
            _ = sink.sendKey(keyCode: code, keyDown: false)
            totalKeyEventsPosted += 1
        }
        heldKeyCodes.removeAll()
        lastActionSummary = "Released all keys (\(reason))"
    }
}
