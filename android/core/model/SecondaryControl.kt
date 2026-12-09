package com.apexdrive.core.model

enum class GearPosition {
    PARK,
    REVERSE,
    NEUTRAL,
    DRIVE;

    fun shiftUp(): GearPosition = when (this) {
        PARK -> REVERSE
        REVERSE -> NEUTRAL
        NEUTRAL -> DRIVE
        DRIVE -> DRIVE
    }

    fun shiftDown(): GearPosition = when (this) {
        DRIVE -> NEUTRAL
        NEUTRAL -> REVERSE
        REVERSE -> PARK
        PARK -> PARK
    }
}

enum class DPadDirection {
    NONE,
    UP,
    DOWN,
    LEFT,
    RIGHT
}

/**
 * Mutually exclusive turn indicator state machine.
 * Enforces invariant: Left and Right indicators can NEVER be active simultaneously.
 */
enum class TurnIndicatorState {
    OFF,
    LEFT,
    RIGHT
}

data class SecondaryControlsState(
    val gear: GearPosition = GearPosition.PARK,
    val eBrakeEngaged: Boolean = false, // Reference default: RELEASED (green LED)
    val dPadDirection: DPadDirection = DPadDirection.NONE,
    val headlightsOn: Boolean = false,
    val cameraViewToggle: Boolean = false,
    val frontDiffLock: Boolean = false,
    val rearDiffLock: Boolean = false,
    val turnIndicator: TurnIndicatorState = TurnIndicatorState.OFF,
    val hornActive: Boolean = false,
    val paddleMinusActive: Boolean = false,
    val paddlePlusActive: Boolean = false,
    val hazardActive: Boolean = false,
    val bonnetOpen: Boolean = false,
    val headlightMode: Int = 0,
    val engineRunning: Boolean = false,
    val autoCancelArmed: Boolean = false
) {
    val turnIndicatorLeft: Boolean
        get() = turnIndicator == TurnIndicatorState.LEFT

    val turnIndicatorRight: Boolean
        get() = turnIndicator == TurnIndicatorState.RIGHT

    init {
        require(!(turnIndicatorLeft && turnIndicatorRight)) {
            "Invariant violated: Left and Right indicators cannot both be active."
        }
    }
}

sealed interface ControllerAction {
    data object ToggleLeftIndicator : ControllerAction
    data object ToggleRightIndicator : ControllerAction
    data class SelectGear(val gear: GearPosition) : ControllerAction
    data object PressPaddleMinus : ControllerAction
    data object ReleasePaddleMinus : ControllerAction
    data object PressPaddlePlus : ControllerAction
    data object ReleasePaddlePlus : ControllerAction
    data object ToggleEBrake : ControllerAction
    data class PressDPad(val direction: DPadDirection) : ControllerAction
    data object ReleaseDPad : ControllerAction
    data object PressHorn : ControllerAction
    data object ReleaseHorn : ControllerAction
    data object ToggleHeadlights : ControllerAction
    data object CycleHeadlights : ControllerAction
    data object ToggleCamera : ControllerAction
    data object ToggleFrontDiffLock : ControllerAction
    data object ToggleRearDiffLock : ControllerAction
    data object ToggleHazard : ControllerAction
    data object ToggleBonnet : ControllerAction
    data object ToggleEngineStart : ControllerAction
    data class CheckAutoCancel(val angleDegrees: Float) : ControllerAction
    data object LifecyclePause : ControllerAction
    data object ResetSafe : ControllerAction
}

/**
 * Pure deterministic finite state machine reducer for all ApexDrive controller buttons.
 */
object ControllerStateMachine {
    fun reduce(
        state: SecondaryControlsState,
        action: ControllerAction
    ): SecondaryControlsState = when (action) {
        ControllerAction.ToggleLeftIndicator -> {
            val next = when (state.turnIndicator) {
                TurnIndicatorState.LEFT -> TurnIndicatorState.OFF
                TurnIndicatorState.OFF, TurnIndicatorState.RIGHT -> TurnIndicatorState.LEFT
            }
            state.copy(turnIndicator = next)
        }

        ControllerAction.ToggleRightIndicator -> {
            val next = when (state.turnIndicator) {
                TurnIndicatorState.RIGHT -> TurnIndicatorState.OFF
                TurnIndicatorState.OFF, TurnIndicatorState.LEFT -> TurnIndicatorState.RIGHT
            }
            state.copy(turnIndicator = next)
        }

        is ControllerAction.SelectGear -> {
            state.copy(
                gear = action.gear,
                eBrakeEngaged = action.gear == GearPosition.PARK
            )
        }

        ControllerAction.PressPaddleMinus -> {
            state.copy(
                gear = state.gear.shiftDown(),
                paddleMinusActive = true
            )
        }

        ControllerAction.ReleasePaddleMinus -> {
            state.copy(paddleMinusActive = false)
        }

        ControllerAction.PressPaddlePlus -> {
            state.copy(
                gear = state.gear.shiftUp(),
                paddlePlusActive = true
            )
        }

        ControllerAction.ReleasePaddlePlus -> {
            state.copy(paddlePlusActive = false)
        }

        ControllerAction.ToggleEBrake -> {
            state.copy(eBrakeEngaged = !state.eBrakeEngaged)
        }

        is ControllerAction.PressDPad -> {
            state.copy(dPadDirection = action.direction)
        }

        ControllerAction.ReleaseDPad -> {
            state.copy(dPadDirection = DPadDirection.NONE)
        }

        ControllerAction.PressHorn -> {
            state.copy(hornActive = true)
        }

        ControllerAction.ReleaseHorn -> {
            state.copy(hornActive = false)
        }

        ControllerAction.ToggleHeadlights -> {
            val next = !state.headlightsOn
            state.copy(
                headlightsOn = next,
                headlightMode = if (next) 2 else 0
            )
        }

        ControllerAction.CycleHeadlights -> {
            val nextMode = (state.headlightMode + 1) % 4
            state.copy(
                headlightMode = nextMode,
                headlightsOn = nextMode > 0
            )
        }

        ControllerAction.ToggleCamera -> {
            state.copy(cameraViewToggle = !state.cameraViewToggle)
        }

        ControllerAction.ToggleFrontDiffLock -> {
            state.copy(frontDiffLock = !state.frontDiffLock)
        }

        ControllerAction.ToggleRearDiffLock -> {
            state.copy(rearDiffLock = !state.rearDiffLock)
        }

        ControllerAction.ToggleHazard -> {
            state.copy(hazardActive = !state.hazardActive)
        }

        ControllerAction.ToggleBonnet -> {
            state.copy(bonnetOpen = !state.bonnetOpen)
        }

        ControllerAction.ToggleEngineStart -> {
            state.copy(engineRunning = !state.engineRunning)
        }

        is ControllerAction.CheckAutoCancel -> {
            if (state.turnIndicator == TurnIndicatorState.OFF || state.hazardActive) {
                state
            } else if (state.turnIndicator == TurnIndicatorState.LEFT) {
                if (action.angleDegrees <= -60f) {
                    state.copy(autoCancelArmed = true)
                } else if (state.autoCancelArmed && action.angleDegrees >= -15f) {
                    state.copy(turnIndicator = TurnIndicatorState.OFF, autoCancelArmed = false)
                } else {
                    state
                }
            } else if (state.turnIndicator == TurnIndicatorState.RIGHT) {
                if (action.angleDegrees >= 60f) {
                    state.copy(autoCancelArmed = true)
                } else if (state.autoCancelArmed && action.angleDegrees <= 15f) {
                    state.copy(turnIndicator = TurnIndicatorState.OFF, autoCancelArmed = false)
                } else {
                    state
                }
            } else {
                state
            }
        }

        ControllerAction.LifecyclePause -> {
            // Immediately release all momentary inputs and cancel active blinkers safely
            state.copy(
                dPadDirection = DPadDirection.NONE,
                hornActive = false,
                paddleMinusActive = false,
                paddlePlusActive = false,
                turnIndicator = TurnIndicatorState.OFF
            )
        }

        ControllerAction.ResetSafe -> {
            SecondaryControlsState()
        }
    }
}
