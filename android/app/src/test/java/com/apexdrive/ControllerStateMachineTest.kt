package com.apexdrive

import com.apexdrive.core.model.*
import org.junit.Assert.*
import org.junit.Test

class ControllerStateMachineTest {

    @Test
    fun testTurnIndicatorsAreStrictlyMutuallyExclusive() {
        var state = SecondaryControlsState()
        assertEquals(TurnIndicatorState.OFF, state.turnIndicator)
        assertFalse(state.turnIndicatorLeft)
        assertFalse(state.turnIndicatorRight)

        // Toggle Left ON
        state = ControllerStateMachine.reduce(state, ControllerAction.ToggleLeftIndicator)
        assertEquals(TurnIndicatorState.LEFT, state.turnIndicator)
        assertTrue(state.turnIndicatorLeft)
        assertFalse(state.turnIndicatorRight)

        // Toggle Right ON directly while Left is active -> Left MUST automatically turn OFF
        state = ControllerStateMachine.reduce(state, ControllerAction.ToggleRightIndicator)
        assertEquals(TurnIndicatorState.RIGHT, state.turnIndicator)
        assertFalse(state.turnIndicatorLeft)
        assertTrue(state.turnIndicatorRight)

        // Toggle Left ON directly while Right is active -> Right MUST automatically turn OFF
        state = ControllerStateMachine.reduce(state, ControllerAction.ToggleLeftIndicator)
        assertEquals(TurnIndicatorState.LEFT, state.turnIndicator)
        assertTrue(state.turnIndicatorLeft)
        assertFalse(state.turnIndicatorRight)

        // Toggle Left again -> turns OFF cleanly
        state = ControllerStateMachine.reduce(state, ControllerAction.ToggleLeftIndicator)
        assertEquals(TurnIndicatorState.OFF, state.turnIndicator)
        assertFalse(state.turnIndicatorLeft)
        assertFalse(state.turnIndicatorRight)
    }

    @Test
    fun testExhaustiveSequenceNeverActivatesBothIndicators() {
        val actions = listOf(
            ControllerAction.ToggleLeftIndicator,
            ControllerAction.ToggleRightIndicator,
            ControllerAction.ToggleRightIndicator,
            ControllerAction.ToggleRightIndicator,
            ControllerAction.ToggleLeftIndicator,
            ControllerAction.ToggleLeftIndicator,
            ControllerAction.ToggleRightIndicator,
            ControllerAction.LifecyclePause,
            ControllerAction.ToggleLeftIndicator
        )
        var state = SecondaryControlsState()
        for (action in actions) {
            state = ControllerStateMachine.reduce(state, action)
            assertFalse(
                "Both turn indicators must never be active simultaneously after $action",
                state.turnIndicatorLeft && state.turnIndicatorRight
            )
        }
    }

    @Test
    fun testGearSelectorAndPaddleShifters() {
        var state = SecondaryControlsState()
        assertEquals(GearPosition.PARK, state.gear)

        // Paddle + upshifts P -> R -> N -> D and clamps at D
        state = ControllerStateMachine.reduce(state, ControllerAction.PressPaddlePlus)
        assertEquals(GearPosition.REVERSE, state.gear)
        assertTrue(state.paddlePlusActive)
        state = ControllerStateMachine.reduce(state, ControllerAction.ReleasePaddlePlus)
        assertFalse(state.paddlePlusActive)

        state = ControllerStateMachine.reduce(state, ControllerAction.PressPaddlePlus)
        assertEquals(GearPosition.NEUTRAL, state.gear)
        state = ControllerStateMachine.reduce(state, ControllerAction.PressPaddlePlus)
        assertEquals(GearPosition.DRIVE, state.gear)
        state = ControllerStateMachine.reduce(state, ControllerAction.PressPaddlePlus)
        assertEquals(GearPosition.DRIVE, state.gear)

        // Paddle - downshifts D -> N -> R -> P and clamps at P
        state = ControllerStateMachine.reduce(state, ControllerAction.PressPaddleMinus)
        assertEquals(GearPosition.NEUTRAL, state.gear)
        assertTrue(state.paddleMinusActive)
        state = ControllerStateMachine.reduce(state, ControllerAction.ReleasePaddleMinus)
        assertFalse(state.paddleMinusActive)

        // Direct gear selection synchronizes PARK eBrake state
        state = ControllerStateMachine.reduce(state, ControllerAction.SelectGear(GearPosition.DRIVE))
        assertEquals(GearPosition.DRIVE, state.gear)
        assertFalse(state.eBrakeEngaged)
        state = ControllerStateMachine.reduce(state, ControllerAction.SelectGear(GearPosition.PARK))
        assertEquals(GearPosition.PARK, state.gear)
        assertTrue(state.eBrakeEngaged)
    }

    @Test
    fun testMomentaryControlsAndLifecycleSafety() {
        var state = SecondaryControlsState()
        state = ControllerStateMachine.reduce(state, ControllerAction.PressDPad(DPadDirection.UP))
        state = ControllerStateMachine.reduce(state, ControllerAction.PressHorn)
        state = ControllerStateMachine.reduce(state, ControllerAction.ToggleLeftIndicator)
        state = ControllerStateMachine.reduce(state, ControllerAction.PressPaddlePlus)

        assertEquals(DPadDirection.UP, state.dPadDirection)
        assertTrue(state.hornActive)
        assertTrue(state.turnIndicatorLeft)
        assertTrue(state.paddlePlusActive)

        // LifecyclePause must release all momentary controls and indicators
        state = ControllerStateMachine.reduce(state, ControllerAction.LifecyclePause)
        assertEquals(DPadDirection.NONE, state.dPadDirection)
        assertFalse(state.hornActive)
        assertFalse(state.paddlePlusActive)
        assertFalse(state.paddleMinusActive)
        assertEquals(TurnIndicatorState.OFF, state.turnIndicator)
    }

    @Test
    fun testAuxSwitchesAndEBrake() {
        var state = SecondaryControlsState()
        assertFalse(state.eBrakeEngaged) // Default RELEASED
        assertFalse(state.headlightsOn)
        assertFalse(state.cameraViewToggle)
        assertFalse(state.frontDiffLock)
        assertFalse(state.rearDiffLock)

        state = ControllerStateMachine.reduce(state, ControllerAction.ToggleEBrake)
        state = ControllerStateMachine.reduce(state, ControllerAction.ToggleHeadlights)
        state = ControllerStateMachine.reduce(state, ControllerAction.ToggleCamera)
        state = ControllerStateMachine.reduce(state, ControllerAction.ToggleFrontDiffLock)
        state = ControllerStateMachine.reduce(state, ControllerAction.ToggleRearDiffLock)

        assertTrue(state.eBrakeEngaged)
        assertTrue(state.headlightsOn)
        assertTrue(state.cameraViewToggle)
        assertTrue(state.frontDiffLock)
        assertTrue(state.rearDiffLock)
    }

    @Test
    fun testHazardBonnetHeadlightCycleAndAutoCancelStalk() {
        var state = SecondaryControlsState()
        assertFalse(state.hazardActive)
        assertFalse(state.bonnetOpen)
        assertEquals(0, state.headlightMode)

        // Hazard toggle
        state = ControllerStateMachine.reduce(state, ControllerAction.ToggleHazard)
        assertTrue(state.hazardActive)

        // Bonnet latch toggle
        state = ControllerStateMachine.reduce(state, ControllerAction.ToggleBonnet)
        assertTrue(state.bonnetOpen)

        // Headlights 4-stage rotary (OFF -> PARKING -> LOW -> HIGH -> OFF)
        state = ControllerStateMachine.reduce(state, ControllerAction.CycleHeadlights)
        assertEquals(1, state.headlightMode)
        assertTrue(state.headlightsOn)

        state = ControllerStateMachine.reduce(state, ControllerAction.CycleHeadlights)
        assertEquals(2, state.headlightMode)

        state = ControllerStateMachine.reduce(state, ControllerAction.CycleHeadlights)
        assertEquals(3, state.headlightMode)

        state = ControllerStateMachine.reduce(state, ControllerAction.CycleHeadlights)
        assertEquals(0, state.headlightMode)
        assertFalse(state.headlightsOn)

        // Auto-cancel: Arm past 60° and cancel returning past 15°
        state = ControllerStateMachine.reduce(state, ControllerAction.ToggleHazard) // disable hazard first
        state = ControllerStateMachine.reduce(state, ControllerAction.ToggleLeftIndicator)
        assertEquals(TurnIndicatorState.LEFT, state.turnIndicator)

        // Turn wheel left to -40° (not yet armed)
        state = ControllerStateMachine.reduce(state, ControllerAction.CheckAutoCancel(-40f))
        assertFalse(state.autoCancelArmed)
        assertEquals(TurnIndicatorState.LEFT, state.turnIndicator)

        // Turn wheel left to -75° (armed!)
        state = ControllerStateMachine.reduce(state, ControllerAction.CheckAutoCancel(-75f))
        assertTrue(state.autoCancelArmed)
        assertEquals(TurnIndicatorState.LEFT, state.turnIndicator)

        // Returning wheel to -20° (still armed)
        state = ControllerStateMachine.reduce(state, ControllerAction.CheckAutoCancel(-20f))
        assertEquals(TurnIndicatorState.LEFT, state.turnIndicator)

        // Returning past -15° to -10° -> auto-canceled!
        state = ControllerStateMachine.reduce(state, ControllerAction.CheckAutoCancel(-10f))
        assertEquals(TurnIndicatorState.OFF, state.turnIndicator)
        assertFalse(state.autoCancelArmed)
    }
}
