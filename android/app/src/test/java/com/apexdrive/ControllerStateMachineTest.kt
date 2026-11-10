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

        // Direct gear selection
        state = ControllerStateMachine.reduce(state, ControllerAction.SelectGear(GearPosition.DRIVE))
        assertEquals(GearPosition.DRIVE, state.gear)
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
}
