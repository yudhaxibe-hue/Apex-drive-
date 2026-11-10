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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apexdrive.core.model.PedalSettings
import com.apexdrive.core.model.PedalState
import kotlin.math.roundToInt

enum class PedalType {
    BRAKE,
    ACCELERATOR
}

/**
 * Brushed-aluminum vertical analog pedal matching the reference image & Amendment 1.1:
 * - Molded dark outer pedal tray housing
 * - Brushed metallic faceplate with 4 corner screws, top status indicator bar,
 *   density-independent fractional traction slots with zero-overlap BRAKE/GAS engraving,
 *   and knurled heel pad
 * - Live proportional fill gauge & digital % badge reflecting exact transmitted output
 * - Independent PointerId multi-touch tracking with fail-safe zero return in try/finally
 */
@Composable
fun AnalogPedalView(
    pedalType: PedalType,
    pedalSettings: PedalSettings = PedalSettings(),
    resetToken: Int = 0,
    onValueChanged: (Float) -> Unit,
    onHapticSample: ((effectiveValue: Float, isTouching: Boolean) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    var rawTravel by remember { mutableFloatStateOf(0.0f) }
    var isTouching by remember { mutableStateOf(false) }
    var activePointerId by remember { mutableStateOf<PointerId?>(null) }

    LaunchedEffect(resetToken) {
        if (resetToken > 0) {
            rawTravel = 0.0f
            isTouching = false
            activePointerId = null
        }
    }

    val effectiveValue = remember(rawTravel, pedalSettings) {
        PedalState.calculateEffectiveValue(rawTravel, pedalSettings)
    }

    LaunchedEffect(effectiveValue) {
        onValueChanged(effectiveValue)
    }

    LaunchedEffect(effectiveValue, isTouching) {
        onHapticSample?.invoke(effectiveValue, isTouching)
    }

    val animatedFill = animateFloatAsState(
        targetValue = effectiveValue,
        animationSpec = tween(durationMillis = if (isTouching) 0 else 75),
        label = "pedal_fill"
    )

    val isBrake = pedalType == PedalType.BRAKE
    val accentColor = if (isBrake) Color(0xFFFF4D38) else Color(0xFF00E676)
    val labelText = if (isBrake) "BRAKE" else "GAS"
    val pct = (effectiveValue * 100f).roundToInt()
    val textMeasurer = rememberTextMeasurer()

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
    ) {
        // Compact telemetry % badge above pedal frame
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .padding(bottom = 3.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(Color(0xD9111317))
                .border(
                    width = 1.dp,
                    color = if (effectiveValue > 0.01f) accentColor else Color(0xFF282C34),
                    shape = RoundedCornerShape(4.dp)
                )
                .padding(horizontal = 8.dp, vertical = 1.dp)
        ) {
            Text(
                text = "$pct%",
                color = if (effectiveValue > 0.01f) accentColor else Color(0xFF7D8594),
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace
            )
        }

        // Outer Dark Molded Pedal Housing + Inner Brushed Metal Faceplate
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .shadow(elevation = 8.dp, shape = RoundedCornerShape(14.dp))
                .clip(RoundedCornerShape(14.dp))
                .background(Color(0xFF101215))
                .border(1.5.dp, Color(0xFF272B32), RoundedCornerShape(14.dp))
                .pointerInput(pedalSettings, pedalType) {
                    awaitEachGesture {
                        val down: PointerInputChange = awaitFirstDown(requireUnconsumed = false)
                        activePointerId = down.id
                        isTouching = true
                        down.consume()

                        val height = size.height.toFloat().coerceAtLeast(1f)
                        val initialY = down.position.y.coerceIn(0f, height)
                        rawTravel = (1.0f - (initialY / height)).coerceIn(0.0f, 1.0f)

                        try {
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.find { it.id == activePointerId }
                                if (change != null && change.pressed) {
                                    val currentY = change.position.y.coerceIn(0f, height)
                                    rawTravel = (1.0f - (currentY / height)).coerceIn(0.0f, 1.0f)
                                    change.consume()
                                } else {
                                    break
                                }
                            }
                        } finally {
                            isTouching = false
                            activePointerId = null
                            if (pedalSettings.returnToZeroOnRelease) {
                                rawTravel = 0.0f
                            }
                        }
                    }
                }
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                drawReferencePedal(
                    housingW = size.width,
                    housingH = size.height,
                    fillFrac = animatedFill.value,
                    isBrake = isBrake,
                    labelText = labelText,
                    accentColor = accentColor,
                    textMeasurer = textMeasurer
                )
            }
        }
    }
}

private fun DrawScope.drawReferencePedal(
    housingW: Float,
    housingH: Float,
    fillFrac: Float,
    isBrake: Boolean,
    labelText: String,
    accentColor: Color,
    textMeasurer: TextMeasurer
) {
    val insetPad = 14f
    val plateX = insetPad
    val plateY = insetPad
    val plateW = housingW - insetPad * 2f
    val plateH = housingH - insetPad * 2f
    val plateCorner = CornerRadius(18f, 18f)

    // 1. Brushed Silver-Aluminum Plate inside dark housing
    drawRoundRect(
        brush = Brush.verticalGradient(
            colors = listOf(
                Color(0xFF9EA5AF),
                Color(0xFFE7EBEE),
                Color(0xFFC5CCD4),
                Color(0xFF969EA9),
                Color(0xFFD9DEE4),
                Color(0xFF838A94)
            ),
            startY = plateY,
            endY = plateY + plateH * 0.78f
        ),
        topLeft = Offset(plateX, plateY),
        size = Size(plateW, plateH),
        cornerRadius = plateCorner
    )

    // Metallic rim highlight
    drawRoundRect(
        color = Color(0xFFEFF2F5),
        topLeft = Offset(plateX, plateY),
        size = Size(plateW, plateH),
        cornerRadius = plateCorner,
        style = Stroke(width = 2.4f)
    )

    // 2. Top Horizontal Status Bar Pill
    val topBarW = plateW * 0.44f
    val topBarH = 7.5f
    val topBarX = plateX + (plateW - topBarW) / 2f
    val topBarY = plateY + plateH * 0.055f
    drawRoundRect(
        color = Color(0xFF252930),
        topLeft = Offset(topBarX, topBarY),
        size = Size(topBarW, topBarH),
        cornerRadius = CornerRadius(4f, 4f)
    )
    if (fillFrac > 0.02f) {
        drawRoundRect(
            color = accentColor.copy(alpha = (0.40f + fillFrac * 0.60f).coerceIn(0f, 1f)),
            topLeft = Offset(topBarX, topBarY),
            size = Size(topBarW * fillFrac, topBarH),
            cornerRadius = CornerRadius(4f, 4f)
        )
    }

    // 3. Lower Dark Knurled Heel Pad
    val heelH = plateH * 0.23f
    val heelY = plateY + plateH - heelH
    drawRoundRect(
        brush = Brush.verticalGradient(
            colors = listOf(Color(0xFF1A1C21), Color(0xFF0F1013)),
            startY = heelY,
            endY = plateY + plateH
        ),
        topLeft = Offset(plateX, heelY),
        size = Size(plateW, heelH),
        cornerRadius = CornerRadius(0f, 18f)
    )
    drawLine(
        color = Color(0xFF3E4552),
        start = Offset(plateX, heelY),
        end = Offset(plateX + plateW, heelY),
        strokeWidth = 2.2f
    )

    // Fine knurled dots on heel pad
    val dotStepX = plateW * 0.09f
    val dotStepY = heelH * 0.14f
    var ry = heelY + dotStepY
    while (ry < plateY + plateH - 8f) {
        var rx = plateX + dotStepX
        while (rx < plateX + plateW - dotStepX * 0.7f) {
            drawCircle(color = Color(0xFF2B2E36), radius = 2.0f, center = Offset(rx, ry))
            rx += dotStepX
        }
        ry += dotStepY
    }

    // 4. Four Slotted Corner Screws (2 top, 2 above heel pad)
    val screwR = plateW * 0.036f
    val screwXOff = plateW * 0.11f
    val screwPositions = listOf(
        Offset(plateX + screwXOff, plateY + plateH * 0.085f),
        Offset(plateX + plateW - screwXOff, plateY + plateH * 0.085f),
        Offset(plateX + screwXOff, heelY - plateH * 0.045f),
        Offset(plateX + plateW - screwXOff, heelY - plateH * 0.045f)
    )
    screwPositions.forEach { pos ->
        drawCircle(color = Color(0xFF343942), radius = screwR + 1.8f, center = pos)
        drawCircle(color = Color(0xFF9EA6B2), radius = screwR, center = pos)
        drawLine(
            color = Color(0xFF23272F),
            start = Offset(pos.x - screwR * 0.65f, pos.y - screwR * 0.35f),
            end = Offset(pos.x + screwR * 0.65f, pos.y + screwR * 0.35f),
            strokeWidth = 2.0f
        )
    }

    // 5. Recessed Horizontal Traction Slots + Centered "BRAKE" / "GAS" Row (Fractional, Zero-Overlap)
    val slotW = plateW * 0.62f
    val slotH = 8.5f
    val slotX = plateX + (plateW - slotW) / 2f

    // Two upper full slots + one lower full slot
    val fullSlotFractions = listOf(0.22f, 0.33f, 0.56f)
    fullSlotFractions.forEach { frac ->
        val sy = plateY + plateH * frac
        drawRoundRect(
            color = Color(0xFF20232A),
            topLeft = Offset(slotX, sy),
            size = Size(slotW, slotH),
            cornerRadius = CornerRadius(4f, 4f)
        )
        drawLine(
            color = Color(0x88FFFFFF),
            start = Offset(slotX + 3f, sy + slotH + 1.2f),
            end = Offset(slotX + slotW - 3f, sy + slotH + 1.2f),
            strokeWidth = 1.4f
        )
    }

    // Middle row: short flanking dark slots around crisp centered BRAKE / GAS label at 0.445 * plateH
    val labelCenterY = plateY + plateH * 0.45f
    val textResult = textMeasurer.measure(
        text = labelText,
        style = TextStyle(
            color = Color(0xFF2E333D),
            fontSize = 10.sp,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = 0.8.sp
        )
    )
    val textW = textResult.size.width.toFloat()
    val textH = textResult.size.height.toFloat()
    val textLeft = plateX + (plateW - textW) / 2f
    val sideGap = 10f
    val dashLeftW = (textLeft - sideGap - slotX).coerceAtLeast(10f)
    val dashRightX = textLeft + textW + sideGap
    val dashRightW = (slotX + slotW - dashRightX).coerceAtLeast(10f)
    val dashY = labelCenterY - slotH / 2f

    drawRoundRect(
        color = Color(0xFF20232A),
        topLeft = Offset(slotX, dashY),
        size = Size(dashLeftW, slotH),
        cornerRadius = CornerRadius(4f, 4f)
    )
    drawRoundRect(
        color = Color(0xFF20232A),
        topLeft = Offset(dashRightX, dashY),
        size = Size(dashRightW, slotH),
        cornerRadius = CornerRadius(4f, 4f)
    )
    drawText(
        textLayoutResult = textResult,
        topLeft = Offset(textLeft, labelCenterY - textH / 2f)
    )

    // 6. Integrated Outer Housing Edge Travel Gauge (vertical proportional bar)
    val gaugeW = 6.5f
    val gaugeX = if (isBrake) 3f else housingW - gaugeW - 3f
    val gaugeTop = 16f
    val gaugeBottom = housingH - 16f
    val totalGaugeH = gaugeBottom - gaugeTop
    drawRoundRect(
        color = Color(0xFF23262E),
        topLeft = Offset(gaugeX, gaugeTop),
        size = Size(gaugeW, totalGaugeH),
        cornerRadius = CornerRadius(3.5f, 3.5f)
    )
    if (fillFrac > 0.005f) {
        val activeH = totalGaugeH * fillFrac
        drawRoundRect(
            color = accentColor,
            topLeft = Offset(gaugeX, gaugeBottom - activeH),
            size = Size(gaugeW, activeH),
            cornerRadius = CornerRadius(3.5f, 3.5f)
        )
    }
}
