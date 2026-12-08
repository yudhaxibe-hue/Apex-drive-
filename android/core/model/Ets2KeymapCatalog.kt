package com.apexdrive.core.model

import com.apexdrive.core.transport.Ets2TelemetryState

enum class Ets2ButtonMode { TAP, TOGGLE, MOMENTARY, LONG_PRESS, CONFIRM_REQUIRED }

enum class Ets2ButtonGroup(val title: String) {
    ENGINE("Engine & Drivetrain"),
    LIGHTS("Lights, Signals & Wipers"),
    CRUISE("Cruise Control"),
    CABIN("Cabin, Trailer & Suspension"),
    HUD("Route Advisor, Map & Cameras")
}

data class Ets2ActionDef(
    val actionId: String,
    val group: Ets2ButtonGroup,
    val label: String,
    val hint: String = "",
    val mode: Ets2ButtonMode,
    val holdMs: Long = 65L,
    val isAlertColor: Boolean = false,
    val telemetryActive: (Ets2TelemetryState) -> Boolean = { false }
)

/**
 * Exact 1:1 mirror of shared/ets2-keymap.json actionIds.
 * Uses crisp vector symbols (Ets2VectorIcons) with zero emojis and reliable >=65ms tap holds.
 */
object Ets2KeymapCatalog {
    val actions: List<Ets2ActionDef> = listOf(
        // Engine & Drivetrain
        Ets2ActionDef("ignition_toggle", Ets2ButtonGroup.ENGINE, "ELECTRICS", "Key E", Ets2ButtonMode.TAP) { it.electricOn },
        Ets2ActionDef("engine_crank", Ets2ButtonGroup.ENGINE, "CRANK", "Hold E", Ets2ButtonMode.LONG_PRESS, 650L) { it.engineOn },
        Ets2ActionDef("parking_brake", Ets2ButtonGroup.ENGINE, "PARK BRK", "Space", Ets2ButtonMode.TOGGLE, isAlertColor = true) { it.parkingBrake },
        Ets2ActionDef("engine_brake_toggle", Ets2ButtonGroup.ENGINE, "ENG BRK", "Key B", Ets2ButtonMode.TOGGLE) { it.motorBrake },
        Ets2ActionDef("engine_brake_up", Ets2ButtonGroup.ENGINE, "ENG BRK +", "Num+", Ets2ButtonMode.TAP),
        Ets2ActionDef("engine_brake_down", Ets2ButtonGroup.ENGINE, "ENG BRK -", "Num-", Ets2ButtonMode.TAP),
        Ets2ActionDef("retarder_up", Ets2ButtonGroup.ENGINE, "RETARD +", "Key ;", Ets2ButtonMode.TAP) { it.retarderLevel > 0 },
        Ets2ActionDef("retarder_down", Ets2ButtonGroup.ENGINE, "RETARD -", "Key '", Ets2ButtonMode.TAP),
        Ets2ActionDef("diff_lock", Ets2ButtonGroup.ENGINE, "DIFF LOCK", "Key V", Ets2ButtonMode.TOGGLE) { it.differentialLock },
        Ets2ActionDef("truck_axle_lift", Ets2ButtonGroup.ENGINE, "TRK AXLE", "Key U", Ets2ButtonMode.TOGGLE) { it.liftAxle },
        Ets2ActionDef("trailer_axle_lift", Ets2ButtonGroup.ENGINE, "TRL AXLE", "Key Y", Ets2ButtonMode.TOGGLE) { it.trailerLiftAxle },
        Ets2ActionDef("gear_shift_up", Ets2ButtonGroup.ENGINE, "SHIFT +", "LShift", Ets2ButtonMode.TAP),
        Ets2ActionDef("gear_shift_down", Ets2ButtonGroup.ENGINE, "SHIFT -", "LCtrl", Ets2ButtonMode.TAP),

        // Lights, Signals & Wipers
        Ets2ActionDef("light_mode", Ets2ButtonGroup.LIGHTS, "LIGHTS", "Markers / Low", Ets2ButtonMode.TAP) { it.lightsParking || it.lightsBeamLow },
        Ets2ActionDef("high_beam", Ets2ButtonGroup.LIGHTS, "HIGH BEAM", "Key K", Ets2ButtonMode.TOGGLE) { it.lightsBeamHigh },
        Ets2ActionDef("hazard", Ets2ButtonGroup.LIGHTS, "HAZARD", "Key F", Ets2ButtonMode.TOGGLE, isAlertColor = true) { it.lightsHazard },
        Ets2ActionDef("beacon", Ets2ButtonGroup.LIGHTS, "BEACON", "Key O", Ets2ButtonMode.TOGGLE) { it.lightsBeacon },
        Ets2ActionDef("light_horn", Ets2ButtonGroup.LIGHTS, "FLASH", "Key J", Ets2ButtonMode.MOMENTARY),
        Ets2ActionDef("air_horn", Ets2ButtonGroup.LIGHTS, "AIR HORN", "Key N", Ets2ButtonMode.MOMENTARY),
        Ets2ActionDef("horn", Ets2ButtonGroup.LIGHTS, "HORN", "Key H", Ets2ButtonMode.MOMENTARY),
        Ets2ActionDef("wipers", Ets2ButtonGroup.LIGHTS, "WIPERS", "Key P", Ets2ButtonMode.TAP) { it.wipersOn },
        Ets2ActionDef("blinker_left", Ets2ButtonGroup.LIGHTS, "BLINK L", "Key [", Ets2ButtonMode.TOGGLE) { it.blinkerLeftActive },
        Ets2ActionDef("blinker_right", Ets2ButtonGroup.LIGHTS, "BLINK R", "Key ]", Ets2ButtonMode.TOGGLE) { it.blinkerRightActive },

        // Cruise
        Ets2ActionDef("cruise_toggle", Ets2ButtonGroup.CRUISE, "CRUISE", "Key C", Ets2ButtonMode.TOGGLE) { it.cruiseControlOn },
        Ets2ActionDef("cruise_speed_up", Ets2ButtonGroup.CRUISE, "CC +", "PgUp", Ets2ButtonMode.TAP),
        Ets2ActionDef("cruise_speed_down", Ets2ButtonGroup.CRUISE, "CC -", "PgDn", Ets2ButtonMode.TAP),
        Ets2ActionDef("cruise_resume", Ets2ButtonGroup.CRUISE, "RESUME", "Home", Ets2ButtonMode.TAP),
        Ets2ActionDef("cruise_adaptive_dist", Ets2ButtonGroup.CRUISE, "ACC DIST", "End", Ets2ButtonMode.TAP),

        // Cabin, Trailer & Suspension
        Ets2ActionDef("trailer_attach", Ets2ButtonGroup.CABIN, "DETACH", "Stopped only", Ets2ButtonMode.CONFIRM_REQUIRED, isAlertColor = true) { it.trailerAttached },
        Ets2ActionDef("window_left_up", Ets2ButtonGroup.CABIN, "L WIN +", "Ins", Ets2ButtonMode.MOMENTARY),
        Ets2ActionDef("window_left_down", Ets2ButtonGroup.CABIN, "L WIN -", "Del", Ets2ButtonMode.MOMENTARY),
        Ets2ActionDef("window_right_up", Ets2ButtonGroup.CABIN, "R WIN +", "Num7", Ets2ButtonMode.MOMENTARY),
        Ets2ActionDef("window_right_down", Ets2ButtonGroup.CABIN, "R WIN -", "Num1", Ets2ButtonMode.MOMENTARY),
        Ets2ActionDef("susp_front_up", Ets2ButtonGroup.CABIN, "F SUSP +", "Num8", Ets2ButtonMode.MOMENTARY),
        Ets2ActionDef("susp_front_down", Ets2ButtonGroup.CABIN, "F SUSP -", "Num2", Ets2ButtonMode.MOMENTARY),
        Ets2ActionDef("susp_rear_up", Ets2ButtonGroup.CABIN, "R SUSP +", "Num9", Ets2ButtonMode.MOMENTARY),
        Ets2ActionDef("susp_rear_down", Ets2ButtonGroup.CABIN, "R SUSP -", "Num3", Ets2ButtonMode.MOMENTARY),
        Ets2ActionDef("susp_reset", Ets2ButtonGroup.CABIN, "SUSP RST", "Num0", Ets2ButtonMode.TAP),
        Ets2ActionDef("dashboard_mode", Ets2ButtonGroup.CABIN, "DASH MODE", "Key I", Ets2ButtonMode.TAP),
        Ets2ActionDef("dashboard_map_zoom", Ets2ButtonGroup.CABIN, "MAP ZOOM", "Num.", Ets2ButtonMode.TAP),
        Ets2ActionDef("interact", Ets2ButtonGroup.CABIN, "ENTER", "Activate", Ets2ButtonMode.TAP),

        // Route Advisor, Map & Cameras
        Ets2ActionDef("mirrors_toggle", Ets2ButtonGroup.HUD, "MIRRORS", "Key F2", Ets2ButtonMode.TAP),
        Ets2ActionDef("advisor_mode", Ets2ButtonGroup.HUD, "ADVISOR", "Key F3", Ets2ButtonMode.TAP),
        Ets2ActionDef("light_mirror_adjust", Ets2ButtonGroup.HUD, "F4 AUX LTS", "Roof/Bumper", Ets2ButtonMode.TAP),
        Ets2ActionDef("advisor_nav", Ets2ButtonGroup.HUD, "F5 NAV", "Route", Ets2ButtonMode.TAP),
        Ets2ActionDef("advisor_job", Ets2ButtonGroup.HUD, "F6 JOB", "Cargo", Ets2ButtonMode.TAP),
        Ets2ActionDef("advisor_diag", Ets2ButtonGroup.HUD, "F7 DIAG", "Assist", Ets2ButtonMode.TAP),
        Ets2ActionDef("advisor_info", Ets2ButtonGroup.HUD, "F8 INFO", "Notices", Ets2ButtonMode.TAP),
        Ets2ActionDef("world_map", Ets2ButtonGroup.HUD, "WORLD MAP", "Key M", Ets2ButtonMode.TAP),
        Ets2ActionDef("garage_manager", Ets2ButtonGroup.HUD, "GARAGE", "Key G", Ets2ButtonMode.TAP),
        Ets2ActionDef("radio", Ets2ButtonGroup.HUD, "RADIO", "Key R", Ets2ButtonMode.TAP),
        Ets2ActionDef("cam_interior", Ets2ButtonGroup.HUD, "1 CAB", "Interior", Ets2ButtonMode.TAP),
        Ets2ActionDef("cam_chase", Ets2ButtonGroup.HUD, "2 CHASE", "Chase", Ets2ButtonMode.TAP),
        Ets2ActionDef("cam_top", Ets2ButtonGroup.HUD, "3 TOP", "Overhead", Ets2ButtonMode.TAP),
        Ets2ActionDef("cam_wheel", Ets2ButtonGroup.HUD, "7 WHEEL", "Axle cam", Ets2ButtonMode.TAP),
        Ets2ActionDef("cam_exterior_cycle", Ets2ButtonGroup.HUD, "CAM NEXT", "Key 8", Ets2ButtonMode.TAP),
        Ets2ActionDef("look_left", Ets2ButtonGroup.HUD, "LOOK L", "Num4", Ets2ButtonMode.MOMENTARY),
        Ets2ActionDef("look_right", Ets2ButtonGroup.HUD, "LOOK R", "Num6", Ets2ButtonMode.MOMENTARY)
    )

    val byId: Map<String, Ets2ActionDef> = actions.associateBy { it.actionId }
    val allowedIds: Set<String> = byId.keys
}
