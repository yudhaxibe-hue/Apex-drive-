package com.apexdrive.feature.controller

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apexdrive.core.model.PedalSettings
import com.apexdrive.core.model.PedalState

enum class PedalType {
    BRAKE,
    ACCELERATOR
}

/**
 * High-fidelity, automotive brushed aluminum racing pedal matching the user reference image:
 * - Curved, CNC-milled aluminum pedal face with beveled highlights
 * - 4 horizontal rubber traction grip slots
 * - 4 corner hex screws
 * - Centered recessed name badge ("BRAKE" / "GAS")
 * - Lower textured black knurled heel pad
 * - Side LED travel gauge with live percentage readout
 * - Independent multi-touch pointer tracking ($0.0$ to $1.0$)
 */
@Composable
fun AnalogPedalView(
    pedalType: PedalType,
    pedalSettings: PedalSettings = PedalSettings(),
    onValueChanged: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    var rawTravel by remember { mutableFloatStateOf(0.0f) }
    var isTouching by remember { mutableStateOf(false) }
    var activePointerId by remember { mutableStateOf<PointerId?>(null) }

    val effectiveValue = remember(rawTravel, pedalSettings) {
        PedalState.calculateEffectiveValue(rawTravel, pedalSettings)
    }

    LaunchedEffect(effectiveValue) {
        onValueChanged(effectiveValue)
    }

    val animatedFill = animateFloatAsState(
        targetValue = effectiveValue,
        animationSpec = tween(durationMillis = if (isTouching) 0 else 80),
        label = "pedal_fill"
    )

    val isBrake = pedalType == PedalType.BRAKE
    val accentColor = if (isBrake) Color(0xFFFF3D00) else Color(0xFF00E676)
    val labelText = if (isBrake) "BRAKE" else "GAS"

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .width(112.dp)
            .fillMaxHeight(0.88f)
    ) {
        // Digital Live Percentage Readout Badge
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .padding(bottom = 6.dp)
                .background(Color(0xFF13161C), RoundedCornerShape(4.dp))
                .border(
                    1.dp,
                    if (effectiveValue > 0.01f) accentColor else Color(0xFF262C38),
                    RoundedCornerShape(4.dp)
                )
                .padding(horizontal = 12.dp, vertical = 2.dp)
        ) {
            Text(
                text = "${(effectiveValue * 100).toInt()}%",
                color = if (effectiveValue > 0.01f) accentColor else Color(0xFF8692A4),
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace
            )
        }

        // CNC Aluminum Racing Pedal Body
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .shadow(elevation = 10.dp, shape = RoundedCornerShape(16.dp))
                .clip(RoundedCornerShape(16.dp))
                .background(Color(0xFF15181F))
                .pointerInput(pedalSettings) {
                    awaitEachGesture {
                        val down: PointerInputChange = awaitFirstDown(requireUnconsumed = false)
                        activePointerId = down.id
                        isTouching = true

                        val height = size.height.toFloat()
                        val initialY = down.position.y.coerceIn(0f, height)
                        rawTravel = (1.0f - (initialY / height)).coerceIn(0.0f, 1.0f)

                        do {
                            val event = awaitPointerEvent()
                            val change = event.changes.find { it.id == activePointerId }

                            if (change != null) {
                                if (change.pressed) {
                                    val currentY = change.position.y.coerceIn(0f, height)
                                    rawTravel = (1.0f - (currentY / height)).coerceIn(0.0f, 1.0f)
                                    change.consume()
                                } else {
                                    isTouching = false
                                    activePointerId = null
                                    if (pedalSettings.returnToZeroOnRelease) {
                                        rawTravel = 0.0f
                                    }
                                    break
                                }
                            } else {
                                isTouching = false
                                activePointerId = null
                                rawTravel = 0.0f
                                break
                            }
                        } while (isTouching)
                    }
                }
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                drawPedalArt(
                    canvasWidth = size.width,
                    canvasHeight = size.height,
                    fillFrac = animatedFill.value,
                    isBrake = isBrake,
                    accentColor = accentColor
                )
            }
        }
    }
}

private fun DrawScope.drawPedalArt(
    canvasWidth: Float,
    canvasHeight: Float,
    fillFrac: Float,
    isBrake: Boolean,
    accentColor: Color
) {
    val cornerRadius = CornerRadius(16f, 16f)

    // 1. Brushed Aluminum Faceplate Gradient
    val brushedAluminum = Brush.linearGradient(
        colors = listOf(
            Color(0xFFECEFF1),
            Color(0xFFCFD8DC),
            Color(0xFFB0BEC5),
            Color(0xFF90A4AE),
            Color(0xFFB0BEC5),
            Color(0xFFECEFF1)
        ),
        start = Offset(0f, 0f),
        end = Offset(canvasWidth, canvasHeight)
    )

    drawRoundRect(
        brush = brushedAluminum,
        topLeft = Offset.Zero,
        size = Size(canvasWidth, canvasHeight),
        cornerRadius = cornerRadius
    )

    // Outer Dark Bevel Stroke
    drawRoundRect(
        color = Color(0xFF262C36),
        topLeft = Offset.Zero,
        size = Size(canvasWidth, canvasHeight),
        cornerRadius = cornerRadius,
        style = Stroke(width = 3.5f)
    )

    // 2. Stainless Steel Corner Screws
    val screwRadius = 5f
    val insetX = 14f
    val insetY = 16f
    val screwPositions = listOf(
        Offset(insetX, insetY),
        Offset(canvasWidth - insetX, insetY),
        Offset(insetX, canvasHeight - 56f),
        Offset(canvasWidth - insetX, canvasHeight - 56f)
    )

    for (pos in screwPositions) {
        // Screw bevel highlight
        drawCircle(color = Color(0xFFFFFFFF), radius = screwRadius + 1f, center = pos)
        drawCircle(color = Color(0xFF37474F), radius = screwRadius, center = pos)
        drawCircle(color = Color(0xFF263238), radius = screwRadius * 0.6f, center = pos)
        // Allen hex slot
        drawLine(
            color = Color(0xFFECEFF1),
            start = Offset(pos.x - 2.5f, pos.y),
            end = Offset(pos.x + 2.5f, pos.y),
            strokeWidth = 1.2f
        )
    }

    // 3. Four Horizontal Recessed Rubber Traction Grip Slots
    val slotCount = 4
    val slotWidth = canvasWidth * 0.62f
    val slotHeight = 6.5f
    val slotStartX = (canvasWidth - slotWidth) / 2f
    val slotStartY = 38f
    val slotSpacing = (canvasHeight - 126f) / (slotCount + 1)

    for (i in 0 until slotCount) {
        val y = slotStartY + (i + 1) * slotSpacing
        // Groove shadow
        drawRoundRect(
            color = Color(0xFF181B22),
            topLeft = Offset(slotStartX, y),
            size = Size(slotWidth, slotHeight),
            cornerRadius = CornerRadius(3.5f, 3.5f)
        )
        // Groove bottom highlight
        drawLine(
            color = Color(0x66FFFFFF),
            start = Offset(slotStartX + 2f, y + slotHeight),
            end = Offset(slotStartX + slotWidth - 2f, y + slotHeight),
            strokeWidth = 1f
        )
    }

    // 4. Centered Nameplate
    val badgeWidth = canvasWidth * 0.54f
    val badgeHeight = 22f
    val badgeY = (canvasHeight / 2f) - (badgeHeight / 2f)
    val badgeX = (canvasWidth - badgeWidth) / 2f

    drawRoundRect(
        color = Color(0xFF14171E),
        topLeft = Offset(badgeX, badgeY),
        size = Size(badgeWidth, badgeHeight),
        cornerRadius = CornerRadius(5f, 5f)
    )
    drawRoundRect(
        color = Color(0xFF374151),
        topLeft = Offset(badgeX, badgeY),
        size = Size(badgeWidth, badgeHeight),
        cornerRadius = CornerRadius(5f, 5f),
        style = Stroke(width = 1.5f)
    )

    // 5. Lower Textured Black Footrest
    val footrestHeight = 44f
    val footrestY = canvasHeight - footrestHeight

    drawRoundRect(
        brush = Brush.verticalGradient(
            colors = listOf(Color(0xFF1E222A), Color(0xFF111317))
        ),
        topLeft = Offset(0f, footrestY),
        size = Size(canvasWidth, footrestHeight),
        cornerRadius = CornerRadius(0f, 16f)
    )
    // Separation line above footrest
    drawLine(
        color = Color(0xFF2E3542),
        start = Offset(0f, footrestY),
        end = Offset(canvasWidth, footrestY),
        strokeWidth = 2f
    )

    // Diamond Grip Dots on Footrest
    for (row in 0..2) {
        for (col in 0..5) {
            val dotX = 14f + col * 16.5f
            val dotY = footrestY + 11f + row * 11f
            if (dotX < canvasWidth - 12f) {
                drawCircle(color = Color(0xFF2A303C), radius = 2f, center = Offset(dotX, dotY))
                drawCircle(color = Color(0xFF0C0E11), radius = 1.2f, center = Offset(dotX, dotY))
            }
        }
    }

    // 6. Side Glowing LED Travel Gauge
    val gaugeWidth = 6f
    val gaugeX = if (isBrake) 4f else (canvasWidth - gaugeWidth - 4f)
    val totalGaugeHeight = canvasHeight - 24f
    val currentFillHeight = totalGaugeHeight * fillFrac
    val gaugeY = (canvasHeight - 12f) - currentFillHeight

    // Background track groove
    drawRoundRect(
        color = Color(0xFF262C38),
        topLeft = Offset(gaugeX, 12f),
        size = Size(gaugeWidth, totalGaugeHeight),
        cornerRadius = CornerRadius(3f, 3f)
    )

    // Active glowing neon fill
    if (fillFrac > 0.005f) {
        drawRoundRect(
            color = accentColor,
            topLeft = Offset(gaugeX, gaugeY),
            size = Size(gaugeWidth, currentFillHeight),
            cornerRadius = CornerRadius(3f, 3f)
        )
    }
}
