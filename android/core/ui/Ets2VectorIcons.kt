package com.apexdrive.core.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.ui.graphics.vector.ImageVector

/**
 * Clean Material vector icon mapping for all 58 ETS2 actions — zero emojis anywhere in the cabin UI.
 */
object Ets2VectorIcons {
    fun iconFor(actionId: String): ImageVector = when (actionId) {
        "ignition_toggle" -> Icons.Rounded.ElectricBolt
        "engine_crank" -> Icons.Rounded.PowerSettingsNew
        "parking_brake" -> Icons.Rounded.LocalParking
        "engine_brake_toggle" -> Icons.Rounded.DoNotDisturbOn
        "engine_brake_up" -> Icons.Rounded.AddCircleOutline
        "engine_brake_down" -> Icons.Rounded.RemoveCircleOutline
        "retarder_up" -> Icons.Rounded.KeyboardDoubleArrowUp
        "retarder_down" -> Icons.Rounded.KeyboardDoubleArrowDown
        "diff_lock" -> Icons.Rounded.Settings
        "truck_axle_lift" -> Icons.Rounded.LocalShipping
        "trailer_axle_lift" -> Icons.Rounded.RvHookup
        "gear_shift_up" -> Icons.Rounded.ArrowUpward
        "gear_shift_down" -> Icons.Rounded.ArrowDownward
        "light_mode" -> Icons.Rounded.Lightbulb
        "high_beam" -> Icons.Rounded.Highlight
        "hazard" -> Icons.Rounded.WarningAmber
        "beacon" -> Icons.Rounded.EmergencyShare
        "light_horn" -> Icons.Rounded.Flare
        "air_horn" -> Icons.Rounded.Campaign
        "horn" -> Icons.Rounded.VolumeUp
        "wipers" -> Icons.Rounded.WaterDrop
        "blinker_left" -> Icons.Rounded.ChevronLeft
        "blinker_right" -> Icons.Rounded.ChevronRight
        "cruise_toggle" -> Icons.Rounded.Speed
        "cruise_speed_up" -> Icons.Rounded.AddCircleOutline
        "cruise_speed_down" -> Icons.Rounded.RemoveCircleOutline
        "cruise_resume" -> Icons.Rounded.Replay
        "cruise_adaptive_dist" -> Icons.Rounded.Straighten
        "trailer_attach" -> Icons.Rounded.Link
        "window_left_up", "window_right_up" -> Icons.Rounded.ArrowCircleUp
        "window_left_down", "window_right_down" -> Icons.Rounded.ArrowCircleDown
        "susp_front_up", "susp_rear_up" -> Icons.Rounded.VerticalAlignTop
        "susp_front_down", "susp_rear_down" -> Icons.Rounded.VerticalAlignBottom
        "susp_reset" -> Icons.Rounded.Balance
        "dashboard_mode" -> Icons.Rounded.Dashboard
        "dashboard_map_zoom" -> Icons.Rounded.ZoomIn
        "interact" -> Icons.Rounded.KeyboardReturn
        "mirrors_toggle" -> Icons.Rounded.Compare
        "advisor_mode" -> Icons.Rounded.Navigation
        "light_mirror_adjust" -> Icons.Rounded.Tune
        "advisor_nav" -> Icons.Rounded.Explore
        "advisor_job" -> Icons.Rounded.Inventory2
        "advisor_diag" -> Icons.Rounded.Build
        "advisor_info" -> Icons.Rounded.Info
        "world_map" -> Icons.Rounded.Public
        "garage_manager" -> Icons.Rounded.Home
        "radio" -> Icons.Rounded.Radio
        "cam_interior" -> Icons.Rounded.AirlineSeatReclineNormal
        "cam_chase" -> Icons.Rounded.DirectionsCar
        "cam_top" -> Icons.Rounded.CameraAlt
        "cam_wheel" -> Icons.Rounded.TireRepair
        "cam_exterior_cycle" -> Icons.Rounded.PhotoCamera
        "look_left" -> Icons.Rounded.TurnLeft
        "look_right" -> Icons.Rounded.TurnRight
        else -> Icons.Rounded.ToggleOn
    }
}
