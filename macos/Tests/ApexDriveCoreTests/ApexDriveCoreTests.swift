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

    func testRealHostVirtualGamepadProbeReportsBlockedWithoutAppleEntitlement() {
        let probe = SystemVirtualGamepadProbe()
        let report = probe.runProbe()
        XCTAssertFalse(
            report.hasVirtualHIDEntitlement,
            "Ad-hoc test runner on SIP-enabled macOS must honestly report missing com.apple.developer.hid.virtual.device entitlement"
        )
        XCTAssertFalse(report.isSystemVirtualGamepadSupported)

        if case .blockedReturnedNil = report.coreHIDResult {
            // Expected empiricalCoreHID nil return when unentitled
        } else {
            XCTFail("Expected CoreHID probe to report blockedReturnedNil, got \(report.coreHIDResult)")
        }

        if case .blockedReturnedNil = report.ioKitResult {
            // Expected IOKit NULL return when unentitled
        } else {
            XCTFail("Expected IOKit probe to report blockedReturnedNil, got \(report.ioKitResult)")
        }

        let adapter = VirtualGamepadAdapter(probe: probe)
        XCTAssertFalse(adapter.availability.isUsable)
        if case .blocked(let reason) = adapter.availability {
            XCTAssertTrue(reason.contains("com.apple.developer.hid.virtual.device"))
        } else {
            XCTFail("Expected .blocked availability, got \(adapter.availability)")
        }
    }

    func testVirtualGamepadProfileFailsClosedWithZeroKeyboardLeakage() throws {
        let sink = MockKeyEventSink(permissionGranted: true)
        let kbAdapter = KeyboardMouseAdapter(sink: sink)
        let vPadAdapter = VirtualGamepadAdapter()
        let store = ProfileStore(storageURL: nil, loadDefaultsIfMissing: true)

        let vPadProfile = GameProfile(
            profileId: "test-vpad-profile",
            displayName: "Racing Sim (Virtual Gamepad Mode)",
            match: ProfileMatchCriteria(bundleIdentifier: "com.example.simracer"),
            inputMode: .virtualGamepad,
            keyboardMapping: KeyboardMappingConfig(),
            evidence: ProfileEvidence(status: .untested, notes: "Requires M5 virtual controller")
        )
        try store.upsert(vPadProfile)

        let router = InputRouter(
            keyboardAdapter: kbAdapter,
            virtualGamepadAdapter: vPadAdapter,
            profileStore: store,
            selfBundleIdentifier: "com.apexdrive.Desktop"
        )

        let simApp = ForegroundAppInfo(
            displayName: "SimRacer",
            bundleIdentifier: "com.example.simracer",
            processIdentifier: 888
        )
        let pkt = try PacketCodec.decode(
            PacketCodec.encode(
                sessionId: 42,
                sequence: 1,
                timestampMs: 250,
                steering: -0.75,
                rawAngle: -30.0,
                accelerator: 0.90,
                brake: 0.0
            )
        )

        let status = router.routePacket(pkt, foregroundApp: simApp)
        guard case .adapterUnavailable(let reason) = status else {
            XCTFail("Expected .adapterUnavailable when virtualGamepad is blocked, got \(status)")
            return
        }
        XCTAssertTrue(reason.contains("Unavailable") || reason.contains("Blocked"))
        XCTAssertTrue(sink.events.isEmpty, "Virtual gamepad profile must NOT silently leak digital keystrokes")
    }

    func testHIDGamepadDescriptorHeaderIsValidUSBGamePadDescriptor() {
        let desc = HIDGamepadDescriptor.standardGamepad
        XCTAssertGreaterThan(desc.count, 30)
        // Generic Desktop (0x05, 0x01) + Game Pad (0x09, 0x05) + Application Collection (0xA1, 0x01)
        XCTAssertEqual(Array(desc.prefix(6)), [0x05, 0x01, 0x09, 0x05, 0xA1, 0x01])
        // Ends cleanly with physical + application End Collection (0xC0, 0xC0)
        XCTAssertEqual(Array(desc.suffix(2)), [0xC0, 0xC0])
    }

    func testCorruptProfileStoreFailsClosedUntilResetToBuiltInDefaults() throws {
        let tempDir = FileManager.default.temporaryDirectory
            .appendingPathComponent("apexdrive-corrupt-test-\(UUID().uuidString)", isDirectory: true)
        try FileManager.default.createDirectory(at: tempDir, withIntermediateDirectories: true)
        defer { try? FileManager.default.removeItem(at: tempDir) }

        let corruptURL = tempDir.appendingPathComponent("profiles.json")
        try "{ not valid json !!!".write(to: corruptURL, atomically: true, encoding: .utf8)

        let store = ProfileStore(storageURL: corruptURL, loadDefaultsIfMissing: true)
        XCTAssertNotNil(store.storeFailureReason)
        XCTAssertTrue(store.profiles.isEmpty)

        let sink = MockKeyEventSink(permissionGranted: true)
        let router = InputRouter(
            keyboardAdapter: KeyboardMouseAdapter(sink: sink),
            profileStore: store,
            selfBundleIdentifier: "com.apexdrive.Desktop"
        )
        let pkt = try PacketCodec.decode(
            PacketCodec.encode(sessionId: 7, sequence: 1, timestampMs: 100, steering: -0.9, rawAngle: -40, accelerator: 1.0, brake: 0)
        )
        let textEdit = ForegroundAppInfo(displayName: "TextEdit", bundleIdentifier: "com.apple.TextEdit", processIdentifier: 10)
        let status = router.routePacket(pkt, foregroundApp: textEdit)
        guard case .profileCorruptOrIncompatible = status else {
            XCTFail("Expected fail-closed .profileCorruptOrIncompatible, got \(status)")
            return
        }
        XCTAssertTrue(sink.events.isEmpty)

        // Recover via resetToBuiltInProfiles() -> routing resumes safely
        store.resetToBuiltInProfiles()
        XCTAssertNil(store.storeFailureReason)
        XCTAssertFalse(store.profiles.isEmpty)
        let recoveredStatus = router.routePacket(pkt, foregroundApp: textEdit)
        guard case .active = recoveredStatus else {
            XCTFail("Expected .active after profile store recovery, got \(recoveredStatus)")
            return
        }
        XCTAssertFalse(sink.events.isEmpty)
    }

    func testProfileValidationImportExportDuplicateAndDPadPaddleRouting() throws {
        let tempDir = FileManager.default.temporaryDirectory
            .appendingPathComponent("apexdrive-profile-rw-\(UUID().uuidString)", isDirectory: true)
        try FileManager.default.createDirectory(at: tempDir, withIntermediateDirectories: true)
        defer { try? FileManager.default.removeItem(at: tempDir) }
        let fileURL = tempDir.appendingPathComponent("profiles.json")

        let store = ProfileStore(storageURL: fileURL, loadDefaultsIfMissing: true)
        XCTAssertGreaterThanOrEqual(store.profiles.count, 7)

        // Browser bundles (Safari, Chrome, Brave) must NOT auto-match blindly without manual override (Spec §7.4)
        XCTAssertNil(store.matchProfile(forBundleIdentifier: "com.apple.Safari"))
        XCTAssertNil(store.matchProfile(forBundleIdentifier: "com.google.Chrome"))

        // Duplicate & modify profile + persist to disk + reload
        let copy = try store.duplicateProfile(profileId: "apex-browser-arrows")
        XCTAssertNotNil(copy)
        var edited = try XCTUnwrap(copy)
        edited.displayName = "Verified Custom Browser Car Test"
        edited.evidence.status = .inputVerified
        try store.upsert(edited)

        // Reject corrupt or schema-mismatched import without destroying existing store
        let badSchemaData = try JSONEncoder().encode([
            GameProfile(
                schemaVersion: 99,
                profileId: "bad-schema",
                displayName: "Future Schema",
                match: ProfileMatchCriteria(),
                evidence: ProfileEvidence(status: .untested, notes: "Invalid")
            )
        ])
        XCTAssertThrowsError(try store.importJSON(badSchemaData))

        let reloaded = ProfileStore(storageURL: fileURL, loadDefaultsIfMissing: false)
        XCTAssertNil(reloaded.storeFailureReason)
        XCTAssertEqual(reloaded.profile(withId: edited.profileId)?.displayName, "Verified Custom Browser Car Test")

        // Verify D-Pad & Paddle key events through KeyboardMouseAdapter
        let sink = MockKeyEventSink(permissionGranted: true)
        let adapter = KeyboardMouseAdapter(sink: sink)
        let dpadPaddlePkt = try PacketCodec.decode(
            PacketCodec.encode(
                sessionId: 10,
                sequence: 1,
                timestampMs: 500,
                steering: 0.0,
                rawAngle: 0.0,
                accelerator: 0.0,
                brake: 0.0,
                flags: 0x0E | 0x20, // appActive + calValid + sensorValid + paddlePlus ('E' = 14)
                gear: 3,
                dPad: 1 // UP -> Arrow Up (126) in apex-browser-arrows -> paddlePlus ('E'=14), dPadUp ('W'=13)
            )
        )
        let browserArrowProfile = try XCTUnwrap(store.profile(withId: "apex-browser-arrows"))
        adapter.apply(packet: dpadPaddlePkt, profile: browserArrowProfile)
        XCTAssertEqual(adapter.currentlyHeldKeyCodes, Set([13, 14]))
    }

    func testHighRateStressCorruptBurstsAndSessionHandoffAfterWatchdog() throws {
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
            processIdentifier: 101
        )

        final class StressDelegate: SessionManagerDelegate {
            let router: InputRouter
            let app: ForegroundAppInfo
            var delivered = 0
            var neutralizations = 0

            init(router: InputRouter, app: ForegroundAppInfo) {
                self.router = router
                self.app = app
            }

            func sessionDidReceiveState(_ packet: ControllerPacket, metrics: SessionMetrics, sourceAddress: String) {
                delivered += 1
                router.routePacket(packet, foregroundApp: app)
            }

            func sessionDidNeutralizeInputs(reason: String) {
                neutralizations += 1
                router.releaseAll(reason: reason)
            }
        }

        let manager = SessionManager(watchdogTimeoutSeconds: 0.200)
        let spy = StressDelegate(router: router, app: textEdit)
        manager.delegate = spy

        let validSession: UInt64 = 0x123456789ABCDEF0
        let intruderSession: UInt64 = 0xDEADBEEFCAFEBABE

        for i in 1...4000 {
            let seq = UInt64(i)
            let steer = Float(sin(Double(i) * 0.05))
            let pkt = PacketCodec.encode(
                sessionId: validSession,
                sequence: seq,
                timestampMs: seq * 20,
                steering: steer,
                rawAngle: steer * 45.0,
                accelerator: (i % 100 < 50) ? 0.8 : 0.0,
                brake: (i % 100 >= 50) ? 0.6 : 0.0
            )
            manager.processIncomingDataSync(pkt)

            if i % 8 == 0 {
                // Inject malformed / wrong-CRC / intruder session / duplicate frames
                manager.processIncomingDataSync(Data([0x41, 0x50, 0x45])) // truncated
                var badCrc = pkt
                badCrc[55] ^= 0xFF
                manager.processIncomingDataSync(badCrc) // CRC mismatch

                let intruderPkt = PacketCodec.encode(
                    sessionId: intruderSession,
                    sequence: seq,
                    timestampMs: seq * 20,
                    steering: 1.0,
                    rawAngle: 45.0,
                    accelerator: 1.0,
                    brake: 0.0
                )
                manager.processIncomingDataSync(intruderPkt) // foreign session while live
                manager.processIncomingDataSync(pkt) // duplicate sequence
            }
        }

        XCTAssertEqual(spy.delivered, 4000)
        XCTAssertEqual(manager.metrics.rejectedInvalidPackets, 1000) // 500 truncated + 500 bad CRC
        XCTAssertEqual(manager.metrics.wrongSessionPackets, 500)
        XCTAssertEqual(manager.metrics.outOfOrderPackets, 500)

        // Watchdog timeout must release all held keys
        let expired = manager.watchdog.evaluateTimeout(at: Date().addingTimeInterval(0.300))
        XCTAssertTrue(expired)
        XCTAssertTrue(adapter.currentlyHeldKeyCodes.isEmpty)

        // Fresh reconnect from a new phone session after timeout must cleanly resume control
        let newSessionPkt = PacketCodec.encode(
            sessionId: intruderSession,
            sequence: 1,
            timestampMs: 90_000,
            steering: 0.0,
            rawAngle: 0.0,
            accelerator: 0.9,
            brake: 0.0
        )
        manager.processIncomingDataSync(newSessionPkt)
        XCTAssertEqual(manager.activeSessionId, intruderSession)
        XCTAssertEqual(adapter.currentlyHeldKeyCodes, Set([13])) // 'W' pressed cleanly
    }

    func testRapidForegroundSwitchAndEmergencyToggleLeavesZeroStuckKeys() throws {
        let sink = MockKeyEventSink(permissionGranted: true)
        let adapter = KeyboardMouseAdapter(sink: sink)
        let store = ProfileStore(storageURL: nil, loadDefaultsIfMissing: true)
        let router = InputRouter(
            keyboardAdapter: adapter,
            profileStore: store,
            selfBundleIdentifier: "com.apexdrive.Desktop"
        )

        let textEdit = ForegroundAppInfo(displayName: "TextEdit", bundleIdentifier: "com.apple.TextEdit", processIdentifier: 10)
        let apexDriveSelf = ForegroundAppInfo(displayName: "ApexDrive", bundleIdentifier: "com.apexdrive.Desktop", processIdentifier: 11)
        let finderApp = ForegroundAppInfo(displayName: "Finder", bundleIdentifier: "com.apple.finder", processIdentifier: 12)

        let drivingPkt = try PacketCodec.decode(
            PacketCodec.encode(
                sessionId: 88,
                sequence: 1,
                timestampMs: 1000,
                steering: -0.9,
                rawAngle: -40.0,
                accelerator: 1.0,
                brake: 0.0,
                flags: 0x0F, // includes handbrake Space + A + W
                gear: 3,
                dPad: 1
            )
        )

        _ = router.routePacket(drivingPkt, foregroundApp: textEdit)
        XCTAssertFalse(adapter.currentlyHeldKeyCodes.isEmpty)

        // Switch focus to ApexDrive itself -> immediate releaseAll
        let selfStatus = router.routePacket(drivingPkt, foregroundApp: apexDriveSelf)
        XCTAssertEqual(selfStatus, .pausedSelfFocused)
        XCTAssertTrue(adapter.currentlyHeldKeyCodes.isEmpty)

        // Resume in TextEdit, then switch to Finder (unconfigured) -> immediate releaseAll
        _ = router.routePacket(drivingPkt, foregroundApp: textEdit)
        XCTAssertFalse(adapter.currentlyHeldKeyCodes.isEmpty)
        let finderStatus = router.routePacket(drivingPkt, foregroundApp: finderApp)
        XCTAssertEqual(finderStatus, .unconfiguredApp(bundleId: "com.apple.finder"))
        XCTAssertTrue(adapter.currentlyHeldKeyCodes.isEmpty)

        // Resume, then hit Emergency Disable -> immediate releaseAll
        _ = router.routePacket(drivingPkt, foregroundApp: textEdit)
        XCTAssertFalse(adapter.currentlyHeldKeyCodes.isEmpty)
        router.isEmergencyDisabled = true
        XCTAssertTrue(adapter.currentlyHeldKeyCodes.isEmpty)
    }

    func testWebSocketReceiverLifecycleAndBinaryCodec() throws {
        let ws = WebSocketReceiver(port: 53539) // Use test port to avoid conflict
        XCTAssertFalse(ws.isListening)
        try ws.start()
        XCTAssertTrue(ws.isListening)
        ws.stop()
        XCTAssertFalse(ws.isListening)

        // Verify JSON-to-PacketCodec binary conversion helper
        let sampleJson: [String: Any] = [
            "sessionId": UInt64(42),
            "sequence": UInt64(10),
            "timestampMs": UInt64(1700000000000),
            "steering": 0.75,
            "rawAngle": 33.75,
            "accelerator": 0.90,
            "brake": 0.0,
            "gear": 3,
            "eBrake": true,
            "turnRight": true,
            "headlights": true,
            "bonnet": true
        ]
        let encoded = try XCTUnwrap(PacketCodec.encodeJSON(sampleJson))
        XCTAssertEqual(encoded.count, PacketCodec.packetLength)

        let decoded = try PacketCodec.decode(encoded)
        XCTAssertEqual(decoded.sessionId, 42)
        XCTAssertEqual(decoded.sequence, 10)
        XCTAssertEqual(decoded.steering, 0.75, accuracy: 0.001)
        XCTAssertEqual(decoded.rawAngle, 33.75, accuracy: 0.001)
        XCTAssertEqual(decoded.accelerator, 0.90, accuracy: 0.001)
        XCTAssertEqual(decoded.brake, 0.0, accuracy: 0.001)
        XCTAssertEqual(decoded.gearLabel, "D")
        XCTAssertTrue(decoded.isHandbrakeEngaged)
        XCTAssertEqual(decoded.turnIndicatorState, TurnIndicatorState.right)
        XCTAssertTrue(decoded.headlightsOn)
        XCTAssertTrue(decoded.frontDiffLock) // bonnet maps to 0x20
    }

    func testPwmProportionalSteeringAndPedals() throws {
        let sink = MockKeyEventSink(permissionGranted: true)
        let adapter = KeyboardMouseAdapter(sink: sink)

        let pwmProfile = GameProfile(
            profileId: "apex-test-pwm",
            displayName: "PWM Test Profile",
            match: ProfileMatchCriteria(bundleIdentifier: "com.test.pwm"),
            inputMode: .keyboardMouse,
            keyboardMapping: KeyboardMappingConfig(
                steerThreshold: 0.10,
                pedalThreshold: 0.10,
                enablePWM: true,
                pwmCyclePeriodMs: 40.0
            ),
            evidence: ProfileEvidence(status: .inputVerified, notes: "PWM steering test")
        )

        // Steer left 50% (-0.55), gas 50% (0.55) -> duty = (0.55 - 0.10) / 0.90 = 0.50 (50% duty)
        let pkt = try PacketCodec.decode(
            PacketCodec.encode(
                sessionId: 1,
                sequence: 1,
                timestampMs: 100,
                steering: -0.55,
                rawAngle: -25.0,
                accelerator: 0.55,
                brake: 0.0
            )
        )

        adapter.apply(packet: pkt, profile: pwmProfile)

        // At t=0, 'A' (0) and 'W' (13) are pressed down immediately
        XCTAssertTrue(sink.events.contains(.init(keyCode: 0, keyDown: true)))
        XCTAssertTrue(sink.events.contains(.init(keyCode: 13, keyDown: true)))

        // Wait for duty cycle release (~20ms for 50% of 40ms)
        let exp = expectation(description: "PWM duty release")
        DispatchQueue.global().asyncAfter(deadline: .now() + .milliseconds(45)) {
            exp.fulfill()
        }
        wait(for: [exp], timeout: 0.5)

        // After 45ms, release events must have been posted
        XCTAssertTrue(sink.events.contains(.init(keyCode: 0, keyDown: false)))
        XCTAssertTrue(sink.events.contains(.init(keyCode: 13, keyDown: false)))

        // Full lock (100% left -1.0) holds down continuously without release
        let pktFullLock = try PacketCodec.decode(
            PacketCodec.encode(
                sessionId: 1,
                sequence: 2,
                timestampMs: 150,
                steering: -1.0,
                rawAngle: -45.0,
                accelerator: 0.0,
                brake: 0.0
            )
        )
        adapter.apply(packet: pktFullLock, profile: pwmProfile)
        XCTAssertTrue(adapter.currentlyHeldKeyCodes.contains(0))

        // Releasing inputs clears everything
        adapter.releaseAllInputs(reason: "Test complete")
        XCTAssertTrue(adapter.currentlyHeldKeyCodes.isEmpty)
    }

    func testKeymapStore58ActionsPersistenceAndReset() throws {
        let tempDir = FileManager.default.temporaryDirectory
            .appendingPathComponent("apexdrive-keymap-\(UUID().uuidString)", isDirectory: true)
        try FileManager.default.createDirectory(at: tempDir, withIntermediateDirectories: true)
        defer { try? FileManager.default.removeItem(at: tempDir) }
        let fileURL = tempDir.appendingPathComponent("custom-keymap.json")

        let store = KeymapStore(storageURL: fileURL)
        XCTAssertEqual(store.allEntries().count, 58)
        XCTAssertEqual(store.key(for: "horn"), "H")
        XCTAssertEqual(store.key(for: "dashboard_map_zoom"), "NumpadDot")

        XCTAssertTrue(store.setKey("K", for: "horn"))
        XCTAssertEqual(store.key(for: "horn"), "K")
        XCTAssertFalse(store.setKey("INVALID_KEY_999", for: "horn"))

        let reloaded = KeymapStore(storageURL: fileURL)
        XCTAssertEqual(reloaded.key(for: "horn"), "K")

        reloaded.resetToDefaults()
        XCTAssertEqual(reloaded.key(for: "horn"), "H")
    }

    func testSimpleAutoPRNDBlockingAndReverseMapsGasToBrakeKey() throws {
        let sink = MockKeyEventSink(permissionGranted: true)
        let adapter = KeyboardMouseAdapter(sink: sink)
        adapter.transmissionMode = .simpleAuto

        let store = ProfileStore(storageURL: nil, loadDefaultsIfMissing: true)
        let gta5 = try XCTUnwrap(store.profile(withId: ProfileStore.gta5ProfileId))
        XCTAssertEqual(gta5.keyboardMapping.pwmCyclePeriodMs, 25.0)

        // Park (gear=0): blocks W (13) even when Gas=1.0, engages Space (49)
        let parkPkt = try PacketCodec.decode(
            PacketCodec.encode(sessionId: 1, sequence: 1, timestampMs: 100, steering: 0.0, rawAngle: 0.0, accelerator: 1.0, brake: 0.0, gear: 0)
        )
        adapter.apply(packet: parkPkt, profile: gta5)
        XCTAssertFalse(adapter.currentlyHeldKeyCodes.contains(13), "Park must block W")
        XCTAssertTrue(adapter.currentlyHeldKeyCodes.contains(49), "Park must engage Space handbrake")

        // Neutral (gear=2): blocks W (13) and S (1)
        let neutralPkt = try PacketCodec.decode(
            PacketCodec.encode(sessionId: 1, sequence: 2, timestampMs: 120, steering: 0.0, rawAngle: 0.0, accelerator: 1.0, brake: 0.0, gear: 2)
        )
        adapter.apply(packet: neutralPkt, profile: gta5)
        XCTAssertFalse(adapter.currentlyHeldKeyCodes.contains(13))
        XCTAssertFalse(adapter.currentlyHeldKeyCodes.contains(1))

        // Reverse (gear=1): Gas=1.0 drives BACKWARD using S (1), not W (13)
        let revPkt = try PacketCodec.decode(
            PacketCodec.encode(sessionId: 1, sequence: 3, timestampMs: 140, steering: 0.0, rawAngle: 0.0, accelerator: 1.0, brake: 0.0, gear: 1)
        )
        adapter.apply(packet: revPkt, profile: gta5)
        XCTAssertTrue(adapter.currentlyHeldKeyCodes.contains(1), "Reverse + Gas must hold S")
        XCTAssertFalse(adapter.currentlyHeldKeyCodes.contains(13), "Reverse + Gas must not hold W")

        // Drive (gear=3): Gas=1.0 drives FORWARD using W (13)
        let drivePkt = try PacketCodec.decode(
            PacketCodec.encode(sessionId: 1, sequence: 4, timestampMs: 160, steering: 0.0, rawAngle: 0.0, accelerator: 1.0, brake: 0.0, gear: 3)
        )
        adapter.apply(packet: drivePkt, profile: gta5)
        XCTAssertTrue(adapter.currentlyHeldKeyCodes.contains(13), "Drive + Gas must hold W")
        XCTAssertFalse(adapter.currentlyHeldKeyCodes.contains(1))

        adapter.releaseAllInputs(reason: "Test complete")
    }

    func testMouseTrackpadSinkMoveClickScroll() {
        final class MockMouseSink: MouseEventSink {
            var moves: [(Double, Double)] = []
            var clicks: [(String, String)] = []
            var scrolls: [(Double, Double)] = []
            func moveRelative(dx: Double, dy: Double) -> Bool { moves.append((dx, dy)); return true }
            func mouseClick(button: String, action: String) -> Bool { clicks.append((button, action)); return true }
            func mouseScroll(dx: Double, dy: Double) -> Bool { scrolls.append((dx, dy)); return true }
        }

        let keySink = MockKeyEventSink(permissionGranted: true)
        let mouseSink = MockMouseSink()
        let adapter = KeyboardMouseAdapter(sink: keySink, mouseSink: mouseSink)

        XCTAssertTrue(adapter.performMouseMove(dx: 12.5, dy: -4.0))
        XCTAssertTrue(adapter.performMouseClick(button: "left", action: "tap"))
        XCTAssertTrue(adapter.performMouseScroll(dx: 0.0, dy: -24.0))
        XCTAssertEqual(mouseSink.moves.count, 1)
        XCTAssertEqual(mouseSink.clicks.first?.0, "left")
        XCTAssertEqual(mouseSink.scrolls.first?.1, -24.0)
    }

    func testGTAVAndETS2ForegroundDetectionAndProfileMatching() {
        let store = ProfileStore(storageURL: nil, loadDefaultsIfMissing: true)

        let crossoverGta = WorkspaceForegroundAppDetector.resolveDetectedApp(
            displayName: "wine64-preloader",
            bundleIdentifier: "com.codeweavers.CrossOver",
            processIdentifier: 501,
            windowTitles: ["Grand Theft Auto V"]
        )
        XCTAssertEqual(crossoverGta.bundleIdentifier, "com.rockstargames.gtav")
        XCTAssertEqual(store.matchProfile(forBundleIdentifier: crossoverGta.bundleIdentifier)?.profileId, ProfileStore.gta5ProfileId)

        let safariGta = WorkspaceForegroundAppDetector.resolveDetectedApp(
            displayName: "Safari",
            bundleIdentifier: "com.apple.Safari",
            processIdentifier: 502,
            windowTitles: ["Grand Theft Auto V"]
        )
        XCTAssertEqual(safariGta.bundleIdentifier, "com.apple.Safari")
        XCTAssertNil(store.matchProfile(forBundleIdentifier: safariGta.bundleIdentifier))

        XCTAssertFalse(WorkspaceForegroundAppDetector.matchesGTAV("GTA Vice City"))
        XCTAssertFalse(WorkspaceForegroundAppDetector.matchesGTAV("gtavc"))
        XCTAssertTrue(WorkspaceForegroundAppDetector.matchesETS2("Euro Truck Simulator 2"))
    }
}
