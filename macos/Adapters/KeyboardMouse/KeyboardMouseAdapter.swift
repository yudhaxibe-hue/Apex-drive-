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
        "J": 38, "'": 39, "K": 40, ";": 41, ",": 43, "/": 44, "N": 45, "M": 46,
        ".": 47, "TAB": 48, "SPACE": 49, "RETURN": 36, "ENTER": 36,
        "ESC": 53, "SHIFT": 56, "LSHIFT": 56, "CTRL": 59, "LCTRL": 59, "OPTION": 58,
        "F2": 120, "F3": 99, "F4": 118, "F5": 96, "F6": 97, "F7": 98, "F8": 100,
        "PGUP": 116, "PAGEUP": 116, "PGDN": 121, "PAGEDOWN": 121,
        "HOME": 115, "END": 119, "INS": 114, "INSERT": 114, "DEL": 117, "DELETE": 117,
        "NUM0": 82, "NUMPAD0": 82, "NUM1": 83, "NUMPAD1": 83, "NUM2": 84, "NUMPAD2": 84,
        "NUM3": 85, "NUMPAD3": 85, "NUM4": 86, "NUMPAD4": 86, "NUM6": 88, "NUMPAD6": 88,
        "NUM7": 89, "NUMPAD7": 89, "NUM8": 91, "NUMPAD8": 91, "NUM9": 92, "NUMPAD9": 92,
        "NUM.": 65, "NUMPADDOT": 65, "NUM+": 69, "NUMPADPLUS": 69, "NUM-": 78, "NUMPADMINUS": 78,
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

    // PWM Proportional Duty-Cycle Engine (Smooth Analog Steering & Pedals for Keyboard Games)
    private var pwmTimer: DispatchSourceTimer?
    private var isPwmRunning = false
    private var currentPwmPeriodMs: Double = 40.0
    private var pwmSteerKey: UInt16?
    private var pwmSteerDuty: Double = 0.0
    private var pwmAccelKey: UInt16?
    private var pwmAccelDuty: Double = 0.0
    private var pwmBrakeKey: UInt16?
    private var pwmBrakeDuty: Double = 0.0
    private var pendingReleaseItems: [UInt16: DispatchWorkItem] = [:]

    public static let ets2ActionKeyMap: [String: String] = [
        "ignition_toggle": "E", "engine_crank": "E", "parking_brake": "SPACE",
        "engine_brake_toggle": "B", "engine_brake_up": "NUM+", "engine_brake_down": "NUM-",
        "retarder_up": ";", "retarder_down": "'", "diff_lock": "V",
        "truck_axle_lift": "U", "trailer_axle_lift": "Y", "gear_shift_up": "LSHIFT", "gear_shift_down": "LCTRL",
        "light_mode": "L", "high_beam": "K", "hazard": "F", "beacon": "O",
        "light_horn": "J", "air_horn": "N", "horn": "H", "wipers": "P",
        "blinker_left": "[", "blinker_right": "]", "cruise_toggle": "C",
        "cruise_speed_up": "PGUP", "cruise_speed_down": "PGDN", "cruise_resume": "HOME", "cruise_adaptive_dist": "END",
        "trailer_attach": "T", "window_left_up": "INS", "window_left_down": "DEL",
        "window_right_up": "NUM7", "window_right_down": "NUM1",
        "susp_front_up": "NUM8", "susp_front_down": "NUM2", "susp_rear_up": "NUM9", "susp_rear_down": "NUM3", "susp_reset": "NUM0",
        "dashboard_mode": "I", "dashboard_map_zoom": "NUM.", "interact": "ENTER",
        "mirrors_toggle": "F2", "advisor_mode": "F3", "light_mirror_adjust": "F4",
        "advisor_nav": "F5", "advisor_job": "F6", "advisor_diag": "F7", "advisor_info": "F8",
        "world_map": "M", "garage_manager": "G", "radio": "R",
        "cam_interior": "1", "cam_chase": "2", "cam_top": "3", "cam_wheel": "7", "cam_exterior_cycle": "8",
        "look_left": "NUM4", "look_right": "NUM6"
    ]

    public func triggerEts2Button(buttonId: String, action: String) -> (ok: Bool, reason: String) {
        guard let keyName = Self.ets2ActionKeyMap[buttonId],
              let code = KeyCodeCatalog.keyCode(for: keyName) else {
            return (false, "Unknown ETS2 button '\(buttonId)'")
        }
        var resultOk = true
        var resultMsg = "Tap \(keyName)"
        queue.sync {
            switch action.lowercased() {
            case "press":
                resultOk = sink.sendKey(keyCode: code, keyDown: true)
                if resultOk { heldKeyCodes.insert(code) }
                resultMsg = "KeyDown \(keyName)"
            case "release":
                heldKeyCodes.remove(code)
                resultOk = sink.sendKey(keyCode: code, keyDown: false)
                resultMsg = "KeyUp \(keyName)"
            default:
                let holdSec: Double = buttonId == "engine_crank" ? 0.65 : 0.070
                resultOk = sink.sendKey(keyCode: code, keyDown: true)
                if resultOk {
                    heldKeyCodes.insert(code)
                    let item = DispatchWorkItem { [weak self] in
                        guard let self = self else { return }
                        self.heldKeyCodes.remove(code)
                        _ = self.sink.sendKey(keyCode: code, keyDown: false)
                    }
                    pendingReleaseItems[code]?.cancel()
                    pendingReleaseItems[code] = item
                    queue.asyncAfter(deadline: .now() + holdSec, execute: item)
                }
                resultMsg = resultOk ? "Tap \(keyName) (\(Int(holdSec * 1000)) ms)" : "Accessibility permission required"
            }
        }
        return (resultOk, resultMsg)
    }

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

            let rawSteer = Double(packet.steering)
            let steer = profile.steering.invertSteering ? -rawSteer : rawSteer
            let steerLeftCode = KeyCodeCatalog.keyCode(for: mapping.steerLeftKey)
            let steerRightCode = KeyCodeCatalog.keyCode(for: mapping.steerRightKey)
            let accelCode = KeyCodeCatalog.keyCode(for: mapping.acceleratorKey)
            let brakeCode = KeyCodeCatalog.keyCode(for: mapping.brakeKey)

            if mapping.enablePWM {
                // Analog PWM Proportional Duty-Cycle for Steering
                if steer <= -mapping.steerThreshold, let k = steerLeftCode {
                    let range = max(0.01, 1.0 - mapping.steerThreshold)
                    let duty = min(1.0, max(0.0, (-steer - mapping.steerThreshold) / range))
                    updatePwmSteer(key: k, duty: duty, periodMs: mapping.pwmCyclePeriodMs)
                } else if steer >= mapping.steerThreshold, let k = steerRightCode {
                    let range = max(0.01, 1.0 - mapping.steerThreshold)
                    let duty = min(1.0, max(0.0, (steer - mapping.steerThreshold) / range))
                    updatePwmSteer(key: k, duty: duty, periodMs: mapping.pwmCyclePeriodMs)
                } else {
                    updatePwmSteer(key: nil, duty: 0.0, periodMs: mapping.pwmCyclePeriodMs)
                }

                // Analog PWM Proportional Duty-Cycle for Accelerator
                let rawAccel = Double(packet.accelerator)
                if rawAccel >= mapping.pedalThreshold, let k = accelCode {
                    let range = max(0.01, 1.0 - mapping.pedalThreshold)
                    let duty = min(1.0, max(0.0, (rawAccel - mapping.pedalThreshold) / range))
                    updatePwmAccel(key: k, duty: duty, periodMs: mapping.pwmCyclePeriodMs)
                } else {
                    updatePwmAccel(key: nil, duty: 0.0, periodMs: mapping.pwmCyclePeriodMs)
                }

                // Analog PWM Proportional Duty-Cycle for Brake
                let rawBrake = Double(packet.brake)
                if rawBrake >= mapping.pedalThreshold, let k = brakeCode {
                    let range = max(0.01, 1.0 - mapping.pedalThreshold)
                    let duty = min(1.0, max(0.0, (rawBrake - mapping.pedalThreshold) / range))
                    updatePwmBrake(key: k, duty: duty, periodMs: mapping.pwmCyclePeriodMs)
                } else {
                    updatePwmBrake(key: nil, duty: 0.0, periodMs: mapping.pwmCyclePeriodMs)
                }
            } else {
                // Legacy Binary Digital Threshold Mode
                if steer <= -mapping.steerThreshold, let k = steerLeftCode {
                    desiredKeys.insert(k)
                } else if steer >= mapping.steerThreshold, let k = steerRightCode {
                    desiredKeys.insert(k)
                }
                if Double(packet.accelerator) >= mapping.pedalThreshold, let k = accelCode {
                    desiredKeys.insert(k)
                }
                if Double(packet.brake) >= mapping.pedalThreshold, let k = brakeCode {
                    desiredKeys.insert(k)
                }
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

            // Diff keys: release unneeded keys before pressing new ones (excluding keys actively managed by PWM)
            let pwmManagedKeys: Set<UInt16> = mapping.enablePWM ? Set([pwmSteerKey, pwmAccelKey, pwmBrakeKey].compactMap { $0 }) : []
            let keysToRelease = heldKeyCodes.subtracting(desiredKeys).subtracting(pwmManagedKeys)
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
                func toLinear(_ g: UInt8) -> Int {
                    switch g {
                    case 1: return 0 // R
                    case 0: return 1 // P -> N
                    case 2: return 1 // N
                    case 3: return 2 // D
                    default: return 1
                    }
                }
                let diff = toLinear(packet.gear) - toLinear(prevGear)
                if diff != 0 {
                    let keyName = diff > 0 ? mapping.gearUpKey : mapping.gearDownKey
                    let steps = abs(diff)
                    for stepIdx in 0..<steps {
                        if stepIdx == 0 {
                            pulseKeyLocked(keyName)
                        } else {
                            let delaySec = 0.10 * Double(stepIdx)
                            queue.asyncAfter(deadline: .now() + delaySec) { [weak self] in
                                self?.pulseKeyLocked(keyName)
                            }
                        }
                    }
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
        stopPwmTimer()
        pwmSteerKey = nil
        pwmSteerDuty = 0.0
        pwmAccelKey = nil
        pwmAccelDuty = 0.0
        pwmBrakeKey = nil
        pwmBrakeDuty = 0.0
        for code in heldKeyCodes.sorted() {
            _ = sink.sendKey(keyCode: code, keyDown: false)
            totalKeyEventsPosted += 1
        }
        heldKeyCodes.removeAll()
        lastActionSummary = "Released all keys (\(reason))"
    }

    // MARK: - PWM Engine Implementation
    private func updatePwmSteer(key: UInt16?, duty: Double, periodMs: Double) {
        if pwmSteerKey != key, let oldKey = pwmSteerKey {
            if let existing = pendingReleaseItems.removeValue(forKey: oldKey) {
                existing.cancel()
            }
            if heldKeyCodes.contains(oldKey) {
                if sink.sendKey(keyCode: oldKey, keyDown: false) {
                    heldKeyCodes.remove(oldKey)
                    totalKeyEventsPosted += 1
                }
            }
        }
        pwmSteerKey = key
        pwmSteerDuty = duty
        processChannelPwm(key: key, duty: duty, periodMs: periodMs)
        ensurePwmTimerRunning(periodMs: periodMs)
    }

    private func updatePwmAccel(key: UInt16?, duty: Double, periodMs: Double) {
        if pwmAccelKey != key, let oldKey = pwmAccelKey {
            if let existing = pendingReleaseItems.removeValue(forKey: oldKey) {
                existing.cancel()
            }
            if heldKeyCodes.contains(oldKey) {
                if sink.sendKey(keyCode: oldKey, keyDown: false) {
                    heldKeyCodes.remove(oldKey)
                    totalKeyEventsPosted += 1
                }
            }
        }
        pwmAccelKey = key
        pwmAccelDuty = duty
        processChannelPwm(key: key, duty: duty, periodMs: periodMs)
        ensurePwmTimerRunning(periodMs: periodMs)
    }

    private func updatePwmBrake(key: UInt16?, duty: Double, periodMs: Double) {
        if pwmBrakeKey != key, let oldKey = pwmBrakeKey {
            if let existing = pendingReleaseItems.removeValue(forKey: oldKey) {
                existing.cancel()
            }
            if heldKeyCodes.contains(oldKey) {
                if sink.sendKey(keyCode: oldKey, keyDown: false) {
                    heldKeyCodes.remove(oldKey)
                    totalKeyEventsPosted += 1
                }
            }
        }
        pwmBrakeKey = key
        pwmBrakeDuty = duty
        processChannelPwm(key: key, duty: duty, periodMs: periodMs)
        ensurePwmTimerRunning(periodMs: periodMs)
    }

    private func ensurePwmTimerRunning(periodMs: Double) {
        currentPwmPeriodMs = periodMs
        let hasActivePwm = (pwmSteerDuty > 0.05 && pwmSteerKey != nil) ||
                           (pwmAccelDuty > 0.05 && pwmAccelKey != nil) ||
                           (pwmBrakeDuty > 0.05 && pwmBrakeKey != nil)

        if hasActivePwm && !isPwmRunning {
            let timer = DispatchSource.makeTimerSource(queue: queue)
            let interval = DispatchTimeInterval.milliseconds(Int(periodMs.rounded()))
            timer.schedule(deadline: .now() + interval, repeating: interval)
            timer.setEventHandler { [weak self] in
                self?.tickPwm()
            }
            timer.resume()
            pwmTimer = timer
            isPwmRunning = true
        } else if !hasActivePwm && isPwmRunning {
            stopPwmTimer()
        }
    }

    private func stopPwmTimer() {
        pwmTimer?.cancel()
        pwmTimer = nil
        isPwmRunning = false
        for (_, item) in pendingReleaseItems {
            item.cancel()
        }
        pendingReleaseItems.removeAll()
    }

    private func tickPwm() {
        let period = currentPwmPeriodMs
        processChannelPwm(key: pwmSteerKey, duty: pwmSteerDuty, periodMs: period)
        processChannelPwm(key: pwmAccelKey, duty: pwmAccelDuty, periodMs: period)
        processChannelPwm(key: pwmBrakeKey, duty: pwmBrakeDuty, periodMs: period)
    }

    private func processChannelPwm(key: UInt16?, duty: Double, periodMs: Double) {
        guard let key = key else { return }

        if let existing = pendingReleaseItems.removeValue(forKey: key) {
            existing.cancel()
        }

        if duty >= 0.95 {
            // Full lock: hold key continuously
            if !heldKeyCodes.contains(key) {
                if sink.sendKey(keyCode: key, keyDown: true) {
                    heldKeyCodes.insert(key)
                    totalKeyEventsPosted += 1
                }
            }
        } else if duty > 0.05 {
            // Pulse: press key down at start of cycle
            if !heldKeyCodes.contains(key) {
                if sink.sendKey(keyCode: key, keyDown: true) {
                    heldKeyCodes.insert(key)
                    totalKeyEventsPosted += 1
                }
            }
            // Schedule key release after (periodMs * duty)
            let activeMs = max(4.0, periodMs * duty)
            let workItem = DispatchWorkItem { [weak self] in
                guard let self = self else { return }
                if self.heldKeyCodes.contains(key) {
                    if self.sink.sendKey(keyCode: key, keyDown: false) {
                        self.heldKeyCodes.remove(key)
                        self.totalKeyEventsPosted += 1
                    }
                }
                self.pendingReleaseItems.removeValue(forKey: key)
            }
            pendingReleaseItems[key] = workItem
            queue.asyncAfter(deadline: .now() + .milliseconds(Int(activeMs.rounded())), execute: workItem)
        } else {
            // Off: release immediately
            if heldKeyCodes.contains(key) {
                if sink.sendKey(keyCode: key, keyDown: false) {
                    heldKeyCodes.remove(key)
                    totalKeyEventsPosted += 1
                }
            }
        }
    }
}
