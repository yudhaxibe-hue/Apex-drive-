package com.apexdrive.feature.ets2

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Mouse
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apexdrive.core.haptics.HapticFeedbackController
import com.apexdrive.core.haptics.TactileControlType
import com.apexdrive.core.transport.Ets2TelemetryClient
import com.apexdrive.core.ui.ApexPalette
import kotlin.math.abs

@Composable
fun TrackpadScreen(
    ets2Client: Ets2TelemetryClient,
    haptics: HapticFeedbackController,
    isConnected: Boolean,
    modifier: Modifier = Modifier
) {
    var sensitivity by remember { mutableFloatStateOf(1.35f) }
    var dragLockActive by remember { mutableStateOf(false) }
    var lastActionText by remember { mutableStateOf("1-finger move/tap • 2-finger scroll/right-click") }

    val currentSens by rememberUpdatedState(sensitivity)

    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier
            .fillMaxSize()
            .background(ApexPalette.MatteGridBg)
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .testTag("trackpad_screen")
    ) {
        // Header + Sensitivity bar
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(ApexPalette.SlateSurface)
                .border(1.dp, ApexPalette.BrushedBezel, RoundedCornerShape(10.dp))
                .padding(horizontal = 12.dp, vertical = 6.dp)
        ) {
            Icon(Icons.Rounded.Mouse, contentDescription = null, tint = ApexPalette.CyanTelemetry, modifier = Modifier.size(18.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (isConnected) "PC Trackpad Active" else "Pair PC Host to Control Mouse",
                    color = if (isConnected) ApexPalette.GreenOk else ApexPalette.AmberGlow,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.ExtraBold
                )
                Text(
                    text = lastActionText,
                    color = ApexPalette.TextSecondary,
                    fontSize = 9.5.sp,
                    maxLines = 1
                )
            }
            Text(
                text = "SENS ${String.format("%.1fx", sensitivity)}",
                color = ApexPalette.CyanTelemetry,
                fontSize = 10.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold
            )
            Slider(
                value = sensitivity,
                onValueChange = { sensitivity = it },
                valueRange = 0.5f..3.0f,
                colors = SliderDefaults.colors(
                    thumbColor = ApexPalette.AmberGlow,
                    activeTrackColor = ApexPalette.AmberGlow
                ),
                modifier = Modifier.width(150.dp).height(24.dp)
            )
        }

        // Main Multi-Touch Gesture Surface
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(ApexPalette.DeepCharcoal)
                .border(1.5.dp, if (dragLockActive) ApexPalette.AmberGlow else ApexPalette.BrushedBezel, RoundedCornerShape(14.dp))
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val firstDown = awaitFirstDown(requireUnconsumed = false)
                        firstDown.consume()
                        val downTime = System.currentTimeMillis()
                        var maxPointers = 1
                        var totalMove = 0f
                        var scrollAccumY = 0f
                        val prevPos = mutableMapOf(firstDown.id to firstDown.position)

                        while (true) {
                            val event = awaitPointerEvent()
                            val activeChanges = event.changes.filter { it.pressed }
                            if (activeChanges.size > maxPointers) maxPointers = activeChanges.size
                            if (activeChanges.isEmpty()) break

                            if (activeChanges.size >= 2) {
                                // 2-finger vertical scroll
                                var sumDy = 0f
                                var count = 0
                                for (c in activeChanges) {
                                    val prev = prevPos[c.id]
                                    if (prev != null) {
                                        sumDy += (c.position.y - prev.y)
                                        count++
                                    }
                                    prevPos[c.id] = c.position
                                    c.consume()
                                }
                                if (count > 0) {
                                    val avgDy = sumDy / count
                                    totalMove += abs(avgDy)
                                    scrollAccumY += avgDy
                                    if (abs(scrollAccumY) >= 8f) {
                                        val scrollUnits = (-scrollAccumY / 14f).toDouble()
                                        ets2Client.sendMouseScroll(0.0, scrollUnits)
                                        scrollAccumY = 0f
                                        lastActionText = "2-finger scroll"
                                    }
                                }
                            } else {
                                // 1-finger move
                                val c = activeChanges.first()
                                val prev = prevPos[c.id]
                                if (prev != null) {
                                    val dx = c.position.x - prev.x
                                    val dy = c.position.y - prev.y
                                    val dist = abs(dx) + abs(dy)
                                    if (dist > 0.3f) {
                                        totalMove += dist
                                        ets2Client.sendMouseMove(
                                            (dx * currentSens).toDouble(),
                                            (dy * currentSens).toDouble()
                                        )
                                    }
                                }
                                prevPos[c.id] = c.position
                                c.consume()
                            }
                        }

                        val duration = System.currentTimeMillis() - downTime
                        if (totalMove < 14f && duration < 280L) {
                            if (maxPointers >= 2) {
                                ets2Client.sendMouseClick("right", "tap")
                                haptics.triggerTactileControl(TactileControlType.DPAD)
                                lastActionText = "2-finger tap -> Right Click"
                            } else {
                                ets2Client.sendMouseClick("left", "tap")
                                haptics.triggerTactileControl(TactileControlType.DPAD)
                                lastActionText = "1-finger tap -> Left Click"
                            }
                        }
                    }
                }
                .testTag("trackpad_surface")
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(
                    Icons.Rounded.TouchApp,
                    contentDescription = null,
                    tint = ApexPalette.CyanTelemetry.copy(alpha = 0.35f),
                    modifier = Modifier.size(36.dp)
                )
                Text(
                    text = if (dragLockActive) "DRAG LOCK ENGAGED — MOVE TO DRAG" else "TOUCH & DRAG TO MOVE CURSOR",
                    color = if (dragLockActive) ApexPalette.AmberGlow else ApexPalette.TextMuted,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        // Tactile Mouse Buttons Row
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth().height(48.dp)
        ) {
            TrackpadButton("LEFT CLICK", active = false, accent = ApexPalette.CyanTelemetry, modifier = Modifier.weight(1.3f)) {
                haptics.triggerTactileControl(TactileControlType.DPAD)
                ets2Client.sendMouseClick("left", "tap")
                lastActionText = "Left Click"
            }
            TrackpadButton(
                label = if (dragLockActive) "DRAG LOCK: ON" else "DRAG LOCK",
                active = dragLockActive,
                accent = ApexPalette.AmberGlow,
                modifier = Modifier.weight(1f)
            ) {
                haptics.triggerTactileControl(TactileControlType.DIFF_LOCK)
                dragLockActive = !dragLockActive
                ets2Client.sendMouseClick("left", if (dragLockActive) "press" else "release")
                lastActionText = if (dragLockActive) "Drag Lock ON" else "Drag Lock Released"
            }
            TrackpadButton("MIDDLE", active = false, accent = ApexPalette.TextSecondary, modifier = Modifier.weight(0.8f)) {
                haptics.triggerTactileControl(TactileControlType.DPAD)
                ets2Client.sendMouseClick("middle", "tap")
                lastActionText = "Middle Click"
            }
            TrackpadButton("RIGHT CLICK", active = false, accent = ApexPalette.CyanTelemetry, modifier = Modifier.weight(1.1f)) {
                haptics.triggerTactileControl(TactileControlType.DPAD)
                ets2Client.sendMouseClick("right", "tap")
                lastActionText = "Right Click"
            }
        }
    }
}

@Composable
private fun TrackpadButton(
    label: String,
    active: Boolean,
    accent: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .fillMaxHeight()
            .clip(RoundedCornerShape(10.dp))
            .background(if (active) accent.copy(alpha = 0.22f) else ApexPalette.SlateSurface)
            .border(1.2.dp, if (active) accent else ApexPalette.BrushedBezel, RoundedCornerShape(10.dp))
            .clickable { onClick() }
            .padding(horizontal = 6.dp)
    ) {
        Text(
            text = label,
            color = if (active) accent else ApexPalette.TextPrimary,
            fontSize = 10.sp,
            fontWeight = FontWeight.ExtraBold,
            maxLines = 1
        )
    }
}
