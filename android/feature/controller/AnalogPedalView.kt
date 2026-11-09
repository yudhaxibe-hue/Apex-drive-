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
 * Continuous analog racing pedal matching the user's reference image:
 * - Brushed metallic pedal body with rounded edges and corner screws
 * - Horizontal rubber grip slots
 * - Vertical travel slot indicator showing continuous fill
 * - Live percentage readout
 * - Drag and tap-at-position analog control with multi-touch independent pointer tracking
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
        animationSpec = tween(durationMillis = if (isTouching) 0 else 90),
        label = "pedal_fill"
    )

    val labelText = if (pedalType == PedalType.BRAKE) "BRAKE" else "GAS"
    val accentColor = if (pedalType == PedalType.BRAKE) Color(0xFFE53935) else Color(0xFF00E676)

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .width(108.dp)
            .fillMaxHeight(0.85f)
    ) {
        // Live percentage readout badge
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .padding(bottom = 6.dp)
                .background(Color(0xFF161A20), RoundedCornerShape(4.dp))
                .border(1.dp, if (effectiveValue > 0.01f) accentColor else Color(0xFF2C323D), RoundedCornerShape(4.dp))
                .padding(horizontal = 10.dp, vertical = 2.dp)
        ) {
            Text(
                text = "${(effectiveValue * 100).toInt()}%",
                color = if (effectiveValue > 0.01f) accentColor else Color(0xFF8E9BAE),
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace
            )
        }

        // Realistic metallic pedal with pointer tracking
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .shadow(elevation = 8.dp, shape = RoundedCornerShape(14.dp))
                .clip(RoundedCornerShape(14.dp))
                .background(Color(0xFF1E2229))
                .pointerInput(pedalSettings) {
                    awaitEachGesture {
                        val down: PointerInputChange = awaitFirstDown(requireUnconsumed = false)
                        activePointerId = down.id
                        isTouching = true

                        // Upward drag: y=height is 0% travel, y=0 is 100% travel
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
                                    // Finger lifted safely
                                    isTouching = false
                                    activePointerId = null
                                    if (pedalSettings.returnToZeroOnRelease) {
                                        rawTravel = 0.0f
                                    }
                                    break
                                }
                            } else {
                                // Touch cancelled by system / another gesture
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
                    labelText = labelText,
                    accentColor = accentColor
                )
            }
        }
    }
}

/**
 * Draws the automotive brushed metallic pedal matching the reference image.
 */
private fun DrawScope.drawPedalArt(
    canvasWidth: Float,
    canvasHeight: Float,
    fillFrac: Float,
    labelText: String,
    accentColor: Color
) {
    // 1. Pedal Face Metallic Bevel
    val cornerRadius = CornerRadius(16f, 16f)
    val metallicGradient = Brush.verticalGradient(
        colors = listOf(
            Color(0xFFE4E7EB),
            Color(0xFFC7CBD1),
            Color(0xFFADB3BC),
            Color(0xFF9096A0)
        )
    )

    drawRoundRect(
        brush = metallicGradient,
        topLeft = Offset.Zero,
        size = Size(canvasWidth, canvasHeight),
        cornerRadius = cornerRadius
    )

    // Outer dark bevel stroke
    drawRoundRect(
        color = Color(0xFF282C35),
        topLeft = Offset.Zero,
        size = Size(canvasWidth, canvasHeight),
        cornerRadius = cornerRadius,
        style = Stroke(width = 3f)
    )

    // 2. Corner Hex Screws
    val screwRadius = 5.5f
    val screwInsetX = 14f
    val screwInsetY = 16f
    val screwColor = Color(0xFF4A4F58)
    val screwHighlight = Color(0xFFD6DBE2)

    val screwPositions = listOf(
        Offset(screwInsetX, screwInsetY),
        Offset(canvasWidth - screwInsetX, screwInsetY),
        Offset(screwInsetX, canvasHeight - 56f),
        Offset(canvasWidth - screwInsetX, canvasHeight - 56f)
    )

    for (pos in screwPositions) {
        drawCircle(color = screwHighlight, radius = screwRadius + 1f, center = pos)
        drawCircle(color = screwColor, radius = screwRadius, center = pos)
        drawLine(
            color = Color(0xFF1E2126),
            start = Offset(pos.x - 3f, pos.y),
            end = Offset(pos.x + 3f, pos.y),
            strokeWidth = 1.5f
        )
    }

    // 3. Horizontal Rubber Traction Grip Slots
    val slotCount = 5
    val slotWidth = canvasWidth * 0.65f
    val slotHeight = 7f
    val slotStartX = (canvasWidth - slotWidth) / 2f
    val startY = 38f
    val slotSpacing = (canvasHeight - 120f) / (slotCount + 1)

    for (i in 0 until slotCount) {
        val y = startY + (i + 1) * slotSpacing
        // Groove shadow
        drawRoundRect(
            color = Color(0xFF1B1E24),
            topLeft = Offset(slotStartX, y),
            size = Size(slotWidth, slotHeight),
            cornerRadius = CornerRadius(4f, 4f)
        )
    }

    // 4. Centered Name Badge ("BRAKE" / "GAS")
    val badgeWidth = canvasWidth * 0.52f
    val badgeHeight = 22f
    val badgeY = (canvasHeight / 2f) - (badgeHeight / 2f)
    val badgeX = (canvasWidth - badgeWidth) / 2f

    drawRoundRect(
        color = Color(0xFF1C2027),
        topLeft = Offset(badgeX, badgeY),
        size = Size(badgeWidth, badgeHeight),
        cornerRadius = CornerRadius(4f, 4f)
    )

    // 5. Lower Footrest Rubber Grip Plate
    val footrestHeight = 44f
    val footrestY = canvasHeight - footrestHeight
    drawRoundRect(
        color = Color(0xFF1A1C22),
        topLeft = Offset(0f, footrestY),
        size = Size(canvasWidth, footrestHeight),
        cornerRadius = CornerRadius(0f, 16f)
    )

    // Subtle perforated texture on footrest
    for (row in 0..2) {
        for (col in 0..4) {
            val dotX = 16f + col * 18f
            val dotY = footrestY + 10f + row * 12f
            if (dotX < canvasWidth - 14f) {
                drawCircle(
                    color = Color(0xFF2C3038),
                    radius = 2.5f,
                    center = Offset(dotX, dotY)
                )
            }
        }
    }

    // 6. Live Analog Fill Neon Gauge Indicator (Running along the outer edge)
    if (fillFrac > 0.001f) {
        val gaugeWidth = 5f
        val gaugeX = canvasWidth - gaugeWidth - 3f
        val totalGaugeHeight = canvasHeight - 24f
        val currentFillHeight = totalGaugeHeight * fillFrac
        val gaugeY = (canvasHeight - 12f) - currentFillHeight

        // Background gauge slot
        drawRoundRect(
            color = Color(0xFF2E333C),
            topLeft = Offset(gaugeX, 12f),
            size = Size(gaugeWidth, totalGaugeHeight),
            cornerRadius = CornerRadius(2.5f, 2.5f)
        )

        // Active glowing fill
        drawRoundRect(
            color = accentColor,
            topLeft = Offset(gaugeX, gaugeY),
            size = Size(gaugeWidth, currentFillHeight),
            cornerRadius = CornerRadius(2.5f, 2.5f)
        )
    }
}
