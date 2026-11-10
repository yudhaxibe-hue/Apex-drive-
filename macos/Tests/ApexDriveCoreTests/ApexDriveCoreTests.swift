import XCTest
@testable import ApexDriveCore

final class MockKeyEventSink: KeyEventSink {
    struct RecordedEvent: Equatable {
        let keyCode: UInt16
        let keyDown: Bool
    }

    var isPermissionGranted: Bool
    var promptCallCount: Int = 0
    var events: [RecordedEvent] = []

    init(permissionGranted: Bool = true) {
        self.isPermissionGranted = permissionGranted
    }

    func promptForPermission() {
        promptCallCount += 1
    }

    func sendKey(keyCode: UInt16, keyDown: Bool) -> Bool {
        guard isPermissionGranted else { return false }
        events.append(RecordedEvent(keyCode: keyCode, keyDown: keyDown))
        return true
    }
}

final class ApexDriveCoreTests: XCTestCase {

    func testPacketDecodePaddlesDiffLocksAndExclusiveTurnIndicatorSafeguard() throws {
        // Construct packet with Left + Right turn bits both accidentally set -> fail-closed to .off
        let invalidIndicators = PacketCodec.encode(
            sessionId: 0x11223344,
            sequence: 1,
            timestampMs: 100,
            steering: -0.5,
            rawAngle: -20.0,
            accelerator: 0.42,
            brake: 0.0,
            flags: 0x0E | 0x20, // paddlePlusActive
            gear: 3,
            dPad: 1,
            aux: 0x04 | 0x08 | 0x20 // both turn bits + frontDiffLock
        )
        let decodedInvalid = try PacketCodec.decode(invalidIndicators)
        XCTAssertEqual(decodedInvalid.turnIndicatorState, .off)
        XCTAssertTrue(decodedInvalid.isPaddlePlusActive)
        XCTAssertTrue(decodedInvalid.frontDiffLock)
        XCTAssertFalse(decodedInvalid.rearDiffLock)
        XCTAssertEqual(decodedInvalid.gearLabel, "D")
        XCTAssertEqual(decodedInvalid.accelerator, 0.42, accuracy: 0.001)

        // Valid exclusive Right Turn Indicator
        let rightPacket = PacketCodec.encode(
            sessionId: 0x11223344,
            sequence: 2,
            timestampMs: 120,
            steering: 0.0,
            rawAngle: 0.0,
            accelerator: 0.0,
            brake: 0.75,
            flags: 0x0F,
            gear: 0,
            dPad: 0,
            aux: 0x08 | 0x40 // Right indicator + rearDiffLock
        )
        let decodedRight = try PacketCodec.decode(rightPacket)
        XCTAssertEqual(decodedRight.turnIndicatorState, .right)
        XCTAssertTrue(decodedRight.isHandbrakeEngaged)
        XCTAssertTrue(decodedRight.rearDiffLock)
        XCTAssertEqual(decodedRight.brake, 0.75, accuracy: 0.001)
    }

    func testTextEditReceivesMappedKeysAndReversesCleanly() throws {
        let sink = MockKeyEventSink(permissionGranted: true)
        let adapter = KeyboardMouseAdapter(sink: sink)
        let store = ProfileStore(storageURL: nil, loadDefaultsIfMissing: true)
        let router = InputRouter(
            keyboardAdapter: adapter,
            virtualGamepadAdapter: VirtualGamepadAdapter(),
            profileStore: store,
            selfBundleIdentifier: "com.apexdrive.Desktop"
        )

        let textEdit = ForegroundAppInfo(
            displayName: "TextEdit",
            bundleIdentifier: "com.apple.TextEdit",
            processIdentifier: 999
        )

        // 1. Steer Left (-0.6) + Gas (0.8) -> expects 'A' (0) down and 'W' (13) down
        let pktLeftGas = try PacketCodec.decode(
            PacketCodec.encode(
                sessionId: 1,
                sequence: 1,
                timestampMs: 100,
                steering: -0.60,
                rawAngle: -27.0,
                accelerator: 0.80,
                brake: 0.0
            )
        )
        let status1 = router.routePacket(pktLeftGas, foregroundApp: textEdit)
        guard case .active = status1 else {
            XCTFail("Expected active TextEdit routing, got \(status1)")
            return
        }
        XCTAssertEqual(adapter.currentlyHeldKeyCodes, Set([0, 13]))

        // 2. Steer Right (+0.6) + Brake (0.5) -> expects 'A' (0) UP, 'W' (13) UP, 'D' (2) DOWN, 'S' (1) DOWN
        let pktRightBrake = try PacketCodec.decode(
            PacketCodec.encode(
                sessionId: 1,
                sequence: 2,
                timestampMs: 116,
                steering: 0.60,
                rawAngle: 27.0,
                accelerator: 0.0,
                brake: 0.50
            )
        )
        _ = router.routePacket(pktRightBrake, foregroundApp: textEdit)
        XCTAssertEqual(adapter.currentlyHeldKeyCodes, Set([2, 1]))
        XCTAssertTrue(sink.events.contains(.init(keyCode: 0, keyDown: false)))
        XCTAssertTrue(sink.events.contains(.init(keyCode: 13, keyDown: false)))

        // 3. Neutral packet releases everything
        let pktNeutral = try PacketCodec.decode(
            PacketCodec.encode(
                sessionId: 1,
                sequence: 3,
                timestampMs: 132,
                steering: 0.0,
                rawAngle: 0.0,
                accelerator: 0.0,
                brake: 0.0
            )
        )
        _ = router.routePacket(pktNeutral, foregroundApp: textEdit)
        XCTAssertTrue(adapter.currentlyHeldKeyCodes.isEmpty)
    }

    func testPermissionDenialBlocksKeyInjectionAndReportsRequired() throws {
        let sink = MockKeyEventSink(permissionGranted: false)
        let adapter = KeyboardMouseAdapter(sink: sink)
        let store = ProfileStore(storageURL: nil, loadDefaultsIfMissing: true)
        let router = InputRouter(
            keyboardAdapter: adapter,
            profileStore: store,
            selfBundleIdentifier: "com.apexdrive.Desktop"
        )
        let textEdit = ForegroundAppInfo(
            displayName: "TextEdit",
            bundleIdentifier: "com.apple.TextEdit",
            processIdentifier: 999
        )

        let pkt = try PacketCodec.decode(
            PacketCodec.encode(sessionId: 1, sequence: 1, timestampMs: 100, steering: -1.0, rawAngle: -45, accelerator: 1.0, brake: 0.0)
        )
        let status = router.routePacket(pkt, foregroundApp: textEdit)

        guard case .adapterUnavailable = status else {
            XCTFail("Expected .adapterUnavailable when permission denied, got \(status)")
            return
        }
        XCTAssertTrue(sink.events.isEmpty, "No CGEvent should be emitted when Accessibility is denied")
    }

    func testWatchdogTimeoutReleasesAllHeldKeysAndEmergencyDisableBlocksOutput() throws {
        let sink = MockKeyEventSink(permissionGranted: true)
        let adapter = KeyboardMouseAdapter(sink: sink)
        let store = ProfileStore(storageURL: nil, loadDefaultsIfMissing: true)
        let router = InputRouter(
            keyboardAdapter: adapter,
            profileStore: store,
            selfBundleIdentifier: "com.apexdrive.Desktop"
        )
        let textEdit = ForegroundAppInfo(
            displayName: "TextEdit",
            bundleIdentifier: "com.apple.TextEdit",
            processIdentifier: 999
        )

        final class SpySessionDelegate: SessionManagerDelegate {
            let router: InputRouter
            let targetApp: ForegroundAppInfo
            var neutralizedCount = 0

            init(router: InputRouter, targetApp: ForegroundAppInfo) {
                self.router = router
                self.targetApp = targetApp
            }

            func sessionDidReceiveState(_ packet: ControllerPacket, metrics: SessionMetrics, sourceAddress: String) {
                router.routePacket(packet, foregroundApp: targetApp)
            }

            func sessionDidNeutralizeInputs(reason: String) {
                neutralizedCount += 1
                router.releaseAll(reason: reason)
            }
        }

        let sessionManager = SessionManager(watchdogTimeoutSeconds: 0.200)
        let spy = SpySessionDelegate(router: router, targetApp: textEdit)
        sessionManager.delegate = spy

        let packetData = PacketCodec.encode(
            sessionId: 99,
            sequence: 1,
            timestampMs: 500,
            steering: 0.0,
            rawAngle: 0.0,
            accelerator: 1.0,
            brake: 0.0
        )
        sessionManager.processIncomingDataSync(packetData)
        XCTAssertEqual(adapter.currentlyHeldKeyCodes, Set([13])) // 'W' held

        // evaluateTimeout uses queue.sync, strictly ordered FIFO after feed()'s queue.async
        let expired = sessionManager.watchdog.evaluateTimeout(at: Date().addingTimeInterval(0.300))
        XCTAssertTrue(expired)
        XCTAssertTrue(adapter.currentlyHeldKeyCodes.isEmpty, "Watchdog expiration MUST release held keys")
        XCTAssertTrue(sink.events.contains(.init(keyCode: 13, keyDown: false)))

        // Now test Emergency Disable blocks subsequent packet
        _ = router.routePacket(try PacketCodec.decode(packetData), foregroundApp: textEdit)
        XCTAssertEqual(adapter.currentlyHeldKeyCodes, Set([13]))
        router.isEmergencyDisabled = true
        XCTAssertTrue(adapter.currentlyHeldKeyCodes.isEmpty, "Emergency Disable MUST release held keys immediately")
        let disabledStatus = router.routePacket(try PacketCodec.decode(packetData), foregroundApp: textEdit)
        XCTAssertEqual(disabledStatus, .emergencyDisabled)
    }

    func testUnknownAppRemainsSafelyUnconfiguredAndVirtualGamepadRemainsBlocked() throws {
        let sink = MockKeyEventSink(permissionGranted: true)
        let adapter = KeyboardMouseAdapter(sink: sink)
        let virtualGamepad = VirtualGamepadAdapter()
        let store = ProfileStore(storageURL: nil, loadDefaultsIfMissing: true)
        let router = InputRouter(
            keyboardAdapter: adapter,
            virtualGamepadAdapter: virtualGamepad,
            profileStore: store,
            selfBundleIdentifier: "com.apexdrive.Desktop"
        )

        let unknownApp = ForegroundAppInfo(
            displayName: "Unknown Game",
            bundleIdentifier: "com.unknown.racinggame",
            processIdentifier: 777
        )
        let pkt = try PacketCodec.decode(
            PacketCodec.encode(sessionId: 1, sequence: 1, timestampMs: 100, steering: -1.0, rawAngle: -45, accelerator: 1.0, brake: 0.0)
        )

        let status = router.routePacket(pkt, foregroundApp: unknownApp)
        XCTAssertEqual(status, .unconfiguredApp(bundleId: "com.unknown.racinggame"))
        XCTAssertTrue(sink.events.isEmpty, "Unconfigured foreground app must not receive blind keystrokes")
        XCTAssertFalse(virtualGamepad.availability.isUsable)
    }
}
