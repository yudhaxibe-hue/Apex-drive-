import Foundation

// MARK: - Quaternion Implementation (Exact mirror of Core Motion Engine)

struct Quaternion: CustomStringConvertible {
    var w: Float
    var x: Float
    var y: Float
    var z: Float

    static let identity = Quaternion(w: 1.0, x: 0.0, y: 0.0, z: 0.0)

    static func fromAxisAngle(axisX: Float, axisY: Float, axisZ: Float, angleRadians: Float) -> Quaternion {
        let length = sqrt(axisX * axisX + axisY * axisY + axisZ * axisZ)
        if length < 1e-6 { return identity }
        let halfAngle = angleRadians * 0.5
        let s = sin(halfAngle) / length
        return Quaternion(
            w: cos(halfAngle),
            x: axisX * s,
            y: axisY * s,
            z: axisZ * s
        ).normalized()
    }

    func norm() -> Float {
        return sqrt(w * w + x * x + y * y + z * z)
    }

    func normalized() -> Quaternion {
        let n = norm()
        if n < 1e-7 { return Quaternion.identity }
        let inv = 1.0 / n
        return Quaternion(w: w * inv, x: x * inv, y: y * inv, z: z * inv)
    }

    func conjugate() -> Quaternion {
        return Quaternion(w: w, x: -x, y: -y, z: -z)
    }

    func inverse() -> Quaternion {
        let n2 = w * w + x * x + y * y + z * z
        if n2 < 1e-7 { return Quaternion.identity }
        let inv = 1.0 / n2
        return Quaternion(w: w * inv, x: -x * inv, y: -y * inv, z: -z * inv)
    }

    static func * (lhs: Quaternion, rhs: Quaternion) -> Quaternion {
        return Quaternion(
            w: lhs.w * rhs.w - lhs.x * rhs.x - lhs.y * rhs.y - lhs.z * rhs.z,
            x: lhs.w * rhs.x + lhs.x * rhs.w + lhs.y * rhs.z - lhs.z * rhs.y,
            y: lhs.w * rhs.y - lhs.x * rhs.z + lhs.y * rhs.w + lhs.z * rhs.x,
            z: lhs.w * rhs.z + lhs.x * rhs.y - lhs.y * rhs.x + lhs.z * rhs.w
        )
    }

    func decomposeSwingTwist(axisX: Float = 0.0, axisY: Float = 0.0, axisZ: Float = 1.0) -> (swing: Quaternion, twist: Quaternion) {
        let dot = x * axisX + y * axisY + z * axisZ
        let pX = axisX * dot
        let pY = axisY * dot
        let pZ = axisZ * dot

        let twistLenSq = pX * pX + pY * pY + pZ * pZ
        let qTwist: Quaternion
        if twistLenSq < 1e-7 {
            qTwist = Quaternion.identity
        } else {
            qTwist = Quaternion(w: w, x: pX, y: pY, z: pZ).normalized()
        }

        let qSwing = (self * qTwist.inverse()).normalized()
        return (qSwing, qTwist)
    }

    func extractTwistAngleRadians(axisX: Float = 0.0, axisY: Float = 0.0, axisZ: Float = 1.0) -> Float {
        let dot = x * axisX + y * axisY + z * axisZ
        let projectedLen = sqrt(dot * dot)
        let signedLen = dot >= 0.0 ? projectedLen : -projectedLen
        return 2.0 * atan2(signedLen, w)
    }

    var description: String {
        return String(format: "[w: %.4f, x: %.4f, y: %.4f, z: %.4f]", w, x, y, z)
    }
}

// MARK: - Steering Engine Core

enum ResponseCurveType {
    case linear
    case progressive
}

struct SteeringSettings {
    var maxAngleDegrees: Float = 40.0
    var deadZoneFraction: Float = 0.05
    var sensitivity: Float = 1.0
    var responseCurve: ResponseCurveType = .progressive
    var progressiveExponent: Float = 1.6
    var smoothingTimeConstantSeconds: Float = 0.035
    var invertDirection: Bool = false
}

struct ProcessedSteering {
    let normalizedSteering: Float
    let rawSteering: Float
    let rawAngleDegrees: Float
    let isDeadZoneActive: Bool
    let isCalibrationValid: Bool
}

class SteeringEngine {
    var settings: SteeringSettings
    private var referenceOrientation: Quaternion?
    private var smoothedSteering: Float = 0.0
    private var lastTimestampMs: Int64 = 0

    init(settings: SteeringSettings = SteeringSettings()) {
        self.settings = settings
    }

    var isCalibrated: Bool {
        return referenceOrientation != nil
    }

    func calibrate(_ orientation: Quaternion) {
        referenceOrientation = orientation.normalized()
        smoothedSteering = 0.0
        lastTimestampMs = 0
    }

    func resetCalibration() {
        referenceOrientation = nil
        smoothedSteering = 0.0
        lastTimestampMs = 0
    }

    func process(orientation: Quaternion, timestampMs: Int64, axisX: Float = 0.0, axisY: Float = 0.0, axisZ: Float = 1.0) -> ProcessedSteering {
        guard let q0 = referenceOrientation else {
            return ProcessedSteering(
                normalizedSteering: 0.0,
                rawSteering: 0.0,
                rawAngleDegrees: 0.0,
                isDeadZoneActive: false,
                isCalibrationValid: false
            )
        }

        // Relative orientation
        let qRel = (q0.inverse() * orientation).normalized()

        // Extract twist angle
        let twistRadians = qRel.extractTwistAngleRadians(axisX: axisX, axisY: axisY, axisZ: axisZ)
        var twistDegrees = twistRadians * (180.0 / Float.pi)

        if settings.invertDirection {
            twistDegrees = -twistDegrees
        }

        let absAngle = abs(twistDegrees)
        let maxAngle = max(settings.maxAngleDegrees, 1.0)
        let deadZoneAngle = maxAngle * max(0.0, min(settings.deadZoneFraction, 0.4))

        let rawNormalized: Float
        let isDeadZone: Bool

        if absAngle <= deadZoneAngle {
            rawNormalized = 0.0
            isDeadZone = true
        } else {
            isDeadZone = false
            let linearFrac = max(0.0, min((absAngle - deadZoneAngle) / (maxAngle - deadZoneAngle), 1.0))
            let curvedFrac: Float
            switch settings.responseCurve {
            case .linear:
                curvedFrac = linearFrac * settings.sensitivity
            case .progressive:
                curvedFrac = pow(linearFrac, settings.progressiveExponent) * settings.sensitivity
            }
            let sgn: Float = twistDegrees >= 0 ? 1.0 : -1.0
            rawNormalized = sgn * max(0.0, min(curvedFrac, 1.0))
        }

        // Smoothing filter
        if settings.smoothingTimeConstantSeconds <= 0.001 || lastTimestampMs == 0 || timestampMs <= lastTimestampMs {
            smoothedSteering = rawNormalized
        } else {
            let dt = max(0.001, min(Float(timestampMs - lastTimestampMs) / 1000.0, 0.5))
            let tau = max(settings.smoothingTimeConstantSeconds, 0.001)
            let alpha = max(0.05, min(1.0 - exp(-dt / tau), 1.0))
            smoothedSteering += alpha * (rawNormalized - smoothedSteering)
        }
        lastTimestampMs = timestampMs

        if isDeadZone && (settings.smoothingTimeConstantSeconds <= 0.001 || abs(smoothedSteering) < 0.005) {
            smoothedSteering = 0.0
        }

        let clamped = max(-1.0, min(smoothedSteering, 1.0))
        return ProcessedSteering(
            normalizedSteering: clamped,
            rawSteering: rawNormalized,
            rawAngleDegrees: twistDegrees,
            isDeadZoneActive: isDeadZone,
            isCalibrationValid: true
        )
    }
}

// MARK: - Test Suite Runner

func runTests() {
    print("================================================================================")
    print("APEXDRIVE M1 MOTION ENGINE — COMPREHENSIVE MATHEMATICAL TEST HARNESS")
    print("================================================================================")

    var testsPassed = 0
    var testsFailed = 0

    func assertClose(_ actual: Float, _ expected: Float, tolerance: Float = 0.015, name: String) {
        if abs(actual - expected) <= tolerance {
            print("  [PASS] \(name): got \(String(format: "%.4f", actual)), expected \(String(format: "%.4f", expected))")
            testsPassed += 1
        } else {
            print("  [FAIL] \(name): got \(String(format: "%.4f", actual)), expected \(String(format: "%.4f", expected))")
            testsFailed += 1
        }
    }

    func assertTrue(_ condition: Bool, name: String) {
        if condition {
            print("  [PASS] \(name)")
            testsPassed += 1
        } else {
            print("  [FAIL] \(name)")
            testsFailed += 1
        }
    }

    // TEST 1: Quaternion Math Foundation
    print("\n--- Test Suite 1: Quaternion Algebra Foundation ---")
    let qId = Quaternion.identity
    assertClose(qId.norm(), 1.0, name: "Identity norm is 1.0")
    let qInv = qId.inverse()
    assertClose(qInv.w, 1.0, name: "Identity inverse w is 1.0")

    // 90 deg rotation around Z
    let qZ90 = Quaternion.fromAxisAngle(axisX: 0, axisY: 0, axisZ: 1, angleRadians: Float.pi / 2.0)
    assertClose(qZ90.w, cos(Float.pi / 4.0), name: "Z-90 deg quaternion w component")
    assertClose(qZ90.z, sin(Float.pi / 4.0), name: "Z-90 deg quaternion z component")

    // Conjugate & inverse multiplication
    let qProd = qZ90 * qZ90.inverse()
    assertClose(qProd.w, 1.0, name: "q * q^-1 yields identity w")
    assertClose(qProd.z, 0.0, name: "q * q^-1 yields identity z")

    // TEST 2: Swing-Twist Decomposition
    print("\n--- Test Suite 2: Swing-Twist Decomposition & Cross-Axis Isolation ---")
    let qPitch30 = Quaternion.fromAxisAngle(axisX: 1, axisY: 0, axisZ: 0, angleRadians: 30.0 * Float.pi / 180.0)
    let qTwist20 = Quaternion.fromAxisAngle(axisX: 0, axisY: 0, axisZ: 1, angleRadians: 20.0 * Float.pi / 180.0)
    let qCombined = qPitch30 * qTwist20

    let (swing, twist) = qCombined.decomposeSwingTwist(axisX: 0, axisY: 0, axisZ: 1)
    let extractedTwistDeg = twist.extractTwistAngleRadians(axisX: 0, axisY: 0, axisZ: 1) * (180.0 / Float.pi)
    assertClose(extractedTwistDeg, 20.0, tolerance: 0.5, name: "Extract 20 deg steering twist from pitch-contaminated pose")
    let extractedSwingTwistDeg = swing.extractTwistAngleRadians(axisX: 0, axisY: 0, axisZ: 1) * (180.0 / Float.pi)
    assertClose(extractedSwingTwistDeg, 0.0, tolerance: 0.1, name: "Swing component has zero steering twist")

    // TEST 3: Relative Calibration at Arbitrary Pose
    print("\n--- Test Suite 3: Relative Calibration from Arbitrary Angle ---")
    let engine = SteeringEngine()
    var settings = SteeringSettings()
    settings.maxAngleDegrees = 40.0
    settings.deadZoneFraction = 0.05
    settings.responseCurve = .linear
    settings.smoothingTimeConstantSeconds = 0.0 // Raw test vector evaluation
    engine.settings = settings

    // Calibrate at 45 deg tilt
    let arbitraryPose = Quaternion.fromAxisAngle(axisX: 0.7071, axisY: 0.7071, axisZ: 0, angleRadians: Float.pi / 4.0)
    engine.calibrate(arbitraryPose)
    assertTrue(engine.isCalibrated, name: "Engine reports calibrated")

    let centerResult = engine.process(orientation: arbitraryPose, timestampMs: 1000)
    assertClose(centerResult.rawSteering, 0.0, name: "Center output at arbitrary calibrated pose is exactly 0.0")
    assertTrue(centerResult.isDeadZoneActive, name: "Center pose is within dead zone")

    // TEST 4: Deterministic Static Test Vectors (Linear & Clamping)
    print("\n--- Test Suite 4: Progressive Left / Right Steering Response Vectors ---")
    // Slight Left (-10 deg relative rotation around Z)
    let qLeft10 = arbitraryPose * Quaternion.fromAxisAngle(axisX: 0, axisY: 0, axisZ: 1, angleRadians: -10.0 * Float.pi / 180.0)
    let resLeft10 = engine.process(orientation: qLeft10, timestampMs: 1020)
    assertClose(resLeft10.rawAngleDegrees, -10.0, tolerance: 0.1, name: "Slight Left angle matches -10 deg")
    assertClose(resLeft10.rawSteering, -0.2105, tolerance: 0.015, name: "Slight Left steering output ~ -0.2105")

    // Moderate Left (-25 deg)
    let qLeft25 = arbitraryPose * Quaternion.fromAxisAngle(axisX: 0, axisY: 0, axisZ: 1, angleRadians: -25.0 * Float.pi / 180.0)
    let resLeft25 = engine.process(orientation: qLeft25, timestampMs: 1040)
    assertClose(resLeft25.rawSteering, -0.6053, tolerance: 0.015, name: "Moderate Left steering output ~ -0.6053")

    // Full Lock Left (-40 deg)
    let qLeft40 = arbitraryPose * Quaternion.fromAxisAngle(axisX: 0, axisY: 0, axisZ: 1, angleRadians: -40.0 * Float.pi / 180.0)
    let resLeft40 = engine.process(orientation: qLeft40, timestampMs: 1060)
    assertClose(resLeft40.rawSteering, -1.0, tolerance: 0.005, name: "Full Lock Left reaches exact -1.0")

    // Over-rotation Left (-55 deg) -> Clamped strictly to -1.0
    let qLeft55 = arbitraryPose * Quaternion.fromAxisAngle(axisX: 0, axisY: 0, axisZ: 1, angleRadians: -55.0 * Float.pi / 180.0)
    let resLeft55 = engine.process(orientation: qLeft55, timestampMs: 1080)
    assertClose(resLeft55.rawSteering, -1.0, tolerance: 0.001, name: "Over-rotation clamps strictly to -1.0")

    // Slight Right (+10 deg)
    let qRight10 = arbitraryPose * Quaternion.fromAxisAngle(axisX: 0, axisY: 0, axisZ: 1, angleRadians: 10.0 * Float.pi / 180.0)
    let resRight10 = engine.process(orientation: qRight10, timestampMs: 1100)
    assertClose(resRight10.rawSteering, 0.2105, tolerance: 0.015, name: "Slight Right steering output ~ +0.2105")

    // Return to Center
    let resReturn = engine.process(orientation: arbitraryPose, timestampMs: 1200)
    assertClose(resReturn.rawSteering, 0.0, tolerance: 0.001, name: "Return to center returns safely to 0.0")

    // TEST 5: Progressive vs Linear Curve Verification
    print("\n--- Test Suite 5: Progressive vs Linear Curve Verification ---")
    engine.settings.responseCurve = .progressive
    engine.settings.progressiveExponent = 2.0 // quadratic
    // (0.6053)^2 = 0.3664
    let resProg25 = engine.process(orientation: qLeft25, timestampMs: 1300)
    assertClose(resProg25.rawSteering, -0.3664, tolerance: 0.02, name: "Progressive curve gives fine control near center (-0.37 vs -0.61)")

    // TEST 6: Deadband Rejection
    print("\n--- Test Suite 6: Micro-Tremor Deadband Suppression ---")
    // 1.0 deg tremor (< 2.0 deg deadband)
    let qTremor = arbitraryPose * Quaternion.fromAxisAngle(axisX: 0, axisY: 0, axisZ: 1, angleRadians: 1.0 * Float.pi / 180.0)
    let resTremor = engine.process(orientation: qTremor, timestampMs: 1400)
    assertClose(resTremor.rawSteering, 0.0, tolerance: 0.001, name: "1.0 degree tremor is suppressed to exact 0.0")
    assertTrue(resTremor.isDeadZoneActive, name: "Tremor flagged as deadzone active")

    // TEST 7: Time-Aware Exponential Smoothing Filter Dynamic Test
    print("\n--- Test Suite 7: Time-Aware Exponential Smoothing Filter Dynamic Verification ---")
    let smoothEngine = SteeringEngine()
    var smoothSettings = SteeringSettings()
    smoothSettings.maxAngleDegrees = 40.0
    smoothSettings.deadZoneFraction = 0.05
    smoothSettings.responseCurve = .linear
    smoothSettings.smoothingTimeConstantSeconds = 0.035 // 35ms tau
    smoothEngine.settings = smoothSettings
    smoothEngine.calibrate(arbitraryPose)

    // Apply step from 0 deg to 40 deg (full lock, raw = 1.0) sampled at 60 Hz (16.6ms intervals)
    let qStepRight = arbitraryPose * Quaternion.fromAxisAngle(axisX: 0, axisY: 0, axisZ: 1, angleRadians: 40.0 * Float.pi / 180.0)
    var curTime: Int64 = 2000

    // Frame 0: Step begins (dt=0 or initial step)
    let stepRes = smoothEngine.process(orientation: qStepRight, timestampMs: curTime)
    assertClose(stepRes.rawSteering, 1.0, name: "Raw input immediately reaches 1.0 on step")
    assertClose(stepRes.normalizedSteering, 1.0, name: "Frame 0 initial lock")

    // Frame 1: 16.6ms step towards 0
    curTime += 16
    let stepBackToCenter = smoothEngine.process(orientation: arbitraryPose, timestampMs: curTime)
    assertTrue(stepBackToCenter.normalizedSteering < 1.0 && stepBackToCenter.normalizedSteering > 0.0, name: "Smoothing smoothly transitions from 1.0 toward 0.0 without instantaneous jump")

    // Multiple 60 Hz frames: after 5 * tau (~175ms), must settle to 0.0
    for _ in 1...15 {
        curTime += 16
        _ = smoothEngine.process(orientation: arbitraryPose, timestampMs: curTime)
    }
    let settledRes = smoothEngine.process(orientation: arbitraryPose, timestampMs: curTime + 16)
    assertClose(settledRes.normalizedSteering, 0.0, tolerance: 0.001, name: "Settles smoothly and completely to 0.0 after 250ms")

    // TEST 8: Safety Neutralization on Uncalibrated
    print("\n--- Test Suite 8: Safety Neutralization ---")
    smoothEngine.resetCalibration()
    let resUncalibrated = smoothEngine.process(orientation: qLeft40, timestampMs: 3000)
    assertClose(resUncalibrated.normalizedSteering, 0.0, name: "Uncalibrated engine outputs safe 0.0 regardless of angle")
    assertTrue(!smoothEngine.isCalibrated, name: "Engine is correctly marked uncalibrated")

    print("\n================================================================================")
    print("M1 TEST RESULTS: \(testsPassed) PASSED, \(testsFailed) FAILED")
    print("================================================================================")

    if testsFailed > 0 {
        exit(1)
    }
}

runTests()
