package com.apexdrive.feature.controller

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apexdrive.core.ui.ApexPalette
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/**
 * High-fidelity 3-spoke perforated leather wheel supporting mutually exclusive steering sources:
 * - When touchWheelEnabled == false (GYRO mode): only center horn hub is interactive; outer rim ignores finger drags.
 * - When touchWheelEnabled == true (TOUCH_WHEEL mode): dragging anywhere on the outer rim rotates the wheel 1:1 with continuous angle tracking, while tapping center hub still honks. Self-centers smoothly on release when touchSelfCenter == true.
 */
@Composable
fun SteeringWheelView(
    steeringAngleDegrees: Float,
    maxVisualLockDegrees: Float = 135.0f,
    isHornActive: Boolean,
    onHornPress: () -> Unit,
    onHornRelease: () -> Unit,
    touchWheelEnabled: Boolean = false,
    touchSelfCenter: Boolean = true,
    resetTick: Int = 0,
    onTouchWheelNormalized: ((Float) -> Unit)? = null,
    wheelSize: Dp = 232.dp,
    modeBadgeLabel: String = if (touchWheelEnabled) "WHEEL" else "GYRO",
    modifier: Modifier = Modifier
) {
    val lockedTarget = steeringAngleDegrees.coerceIn(-maxVisualLockDegrees, maxVisualLockDegrees)
    // Direct rotationZ driven by SteeringEngine's filtered output avoids 60Hz coroutine tween restarts

    var rimAngleDeg by remember(touchWheelEnabled) { mutableFloatStateOf(0f) }
    var isDraggingRim by remember { mutableStateOf(false) }

    LaunchedEffect(resetTick) {
        if (resetTick > 0) {
            rimAngleDeg = 0f
        }
    }

    // Smoothly return Touch Wheel to center when released
    LaunchedEffect(touchWheelEnabled, touchSelfCenter, isDraggingRim) {
        if (touchWheelEnabled && touchSelfCenter && !isDraggingRim && kotlin.math.abs(rimAngleDeg) > 0.2f) {
            while (isActive && !isDraggingRim && kotlin.math.abs(rimAngleDeg) > 0.2f) {
                rimAngleDeg *= 0.78f
                if (kotlin.math.abs(rimAngleDeg) < 0.8f) rimAngleDeg = 0f
                onTouchWheelNormalized?.invoke((rimAngleDeg / maxVisualLockDegrees).coerceIn(-1f, 1f))
                delay(16L)
            }
        }
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(wheelSize)
            .then(
                if (touchWheelEnabled) {
                    Modifier.pointerInput(maxVisualLockDegrees, touchSelfCenter) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            val cx = size.width / 2f
                            val cy = size.height / 2f
                            val hubRadius = minOf(size.width, size.height).toFloat() * 0.145f
                            val dist = hypot(down.position.x - cx, down.position.y - cy)
                            if (dist <= hubRadius) {
                                // Center horn hub owns this pointer
                                return@awaitEachGesture
                            }
                            isDraggingRim = true
                            down.consume()
                            var prevTheta = Math.toDegrees(atan2((down.position.y - cy).toDouble(), (down.position.x - cx).toDouble())).toFloat()
                            try {
                                while (true) {
                                    val event = awaitPointerEvent()
                                    val change = event.changes.find { it.id == down.id }
                                    if (change == null || !change.pressed) break
                                    change.consume()
                                    val curTheta = Math.toDegrees(atan2((change.position.y - cy).toDouble(), (change.position.x - cx).toDouble())).toFloat()
                                    var delta = curTheta - prevTheta
                                    if (delta > 180f) delta -= 360f
                                    if (delta < -180f) delta += 360f
                                    prevTheta = curTheta
                                    rimAngleDeg = (rimAngleDeg + delta).coerceIn(-maxVisualLockDegrees, maxVisualLockDegrees)
                                    onTouchWheelNormalized?.invoke((rimAngleDeg / maxVisualLockDegrees).coerceIn(-1f, 1f))
                                }
                            } finally {
                                isDraggingRim = false
                            }
                        }
                    }
                } else Modifier
            )
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    rotationZ = if (touchWheelEnabled) rimAngleDeg else lockedTarget
                }
        ) {
            drawReferenceSteeringWheel(
                canvasSize = size.minDimension,
                highlightRim = touchWheelEnabled && isDraggingRim
            )
        }

        val hubSize = wheelSize * 0.25f
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(hubSize)
                .clip(CircleShape)
                .background(
                    Brush.radialGradient(
                        colors = if (isHornActive) {
                            listOf(Color(0xFF333842), Color(0xFF1D2026))
                        } else {
                            listOf(Color(0xFF23252A), Color(0xFF151619))
                        }
                    )
                )
                .border(
                    width = if (isHornActive) 2.dp else 1.5.dp,
                    color = if (isHornActive) ApexPalette.AmberGlow else Color(0xFF363941),
                    shape = CircleShape
                )
                .semantics { contentDescription = "Horn" }
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        down.consume()
                        onHornPress()
                        try {
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.find { it.id == down.id }
                                if (change == null || !change.pressed) break
                            }
                        } finally {
                            onHornRelease()
                        }
                    }
                }
        ) {
            Canvas(modifier = Modifier.size(hubSize * 0.42f)) {
                val hornColor = if (isHornActive) ApexPalette.AmberGlow else Color(0xFFD5DAE3)
                val w = size.width
                val h = size.height
                drawCircle(
                    color = hornColor,
                    radius = h * 0.14f,
                    center = Offset(w * 0.24f, h * 0.56f),
                    style = Stroke(width = 1.6.dp.toPx())
                )
                drawLine(
                    color = hornColor,
                    start = Offset(w * 0.34f, h * 0.50f),
                    end = Offset(w * 0.62f, h * 0.50f),
                    strokeWidth = 1.8.dp.toPx(),
                    cap = StrokeCap.Round
                )
                val bell = Path().apply {
                    moveTo(w * 0.58f, h * 0.44f)
                    lineTo(w * 0.86f, h * 0.22f)
                    lineTo(w * 0.86f, h * 0.78f)
                    lineTo(w * 0.58f, h * 0.56f)
                    close()
                }
                drawPath(bell, color = hornColor)
            }
        }

        // Mode + live angle readout badge + subtle rim deflection arc
        Canvas(modifier = Modifier.size(wheelSize)) {
            val sweep = if (touchWheelEnabled) rimAngleDeg else lockedTarget
            if (kotlin.math.abs(sweep) > 0.5f) {
                val inset = size.minDimension * 0.045f
                drawArc(
                    color = ApexPalette.AmberGlow.copy(alpha = 0.72f),
                    startAngle = -90f,
                    sweepAngle = sweep,
                    useCenter = false,
                    topLeft = Offset(inset, inset),
                    size = androidx.compose.ui.geometry.Size(size.width - inset * 2f, size.height - inset * 2f),
                    style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round)
                )
            }
        }
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 6.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(Color(0xD912151C))
                .border(0.8.dp, ApexPalette.AmberGlow.copy(alpha = 0.6f), RoundedCornerShape(6.dp))
                .padding(horizontal = 6.dp, vertical = 1.dp)
        ) {
            androidx.compose.material3.Text(
                text = "$modeBadgeLabel • ${String.format("%+.1f°", steeringAngleDegrees)}",
                color = ApexPalette.AmberGlow,
                fontSize = 8.5.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace
            )
        }
    }
}

/**
 * Tactile Left / Right on-screen Steering Pads when STEER_BUTTONS mode is selected (mutually exclusive with Gyro & Touch Wheel).
 */
@Composable
fun SteerButtonPad(
    isRight: Boolean,
    isPressed: Boolean,
    onPress: () -> Unit,
    onRelease: () -> Unit,
    modifier: Modifier = Modifier
) {
    val scaleAnim by animateFloatAsState(
        targetValue = if (isPressed) 0.95f else 1f,
        animationSpec = tween(durationMillis = 90),
        label = "steer_pad_scale"
    )
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .scale(scaleAnim)
            .clip(RoundedCornerShape(14.dp))
            .background(
                Brush.verticalGradient(
                    colors = if (isPressed) {
                        listOf(Color(0xFF2B2214), Color(0xFF1A150E))
                    } else {
                        listOf(Color(0xFF21242C), Color(0xFF15171D))
                    }
                )
            )
            .border(
                width = if (isPressed) 1.8.dp else 1.2.dp,
                color = if (isPressed) ApexPalette.AmberGlow else Color(0xFF343A46),
                shape = RoundedCornerShape(14.dp)
            )
            .pointerInput(isRight) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume()
                    onPress()
                    try {
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.find { it.id == down.id }
                            if (change == null || !change.pressed) break
                        }
                    } finally {
                        onRelease()
                    }
                }
            }
            .padding(horizontal = 12.dp, vertical = 14.dp)
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Canvas(modifier = Modifier.size(34.dp)) {
                val w = size.width
                val h = size.height
                val dir = if (isRight) 1f else -1f
                val cx = w / 2f
                val cy = h / 2f
                val tipX = cx + dir * w * 0.34f
                val tailX = cx - dir * w * 0.30f
                val wingX = cx + dir * w * 0.04f
                val path = Path().apply {
                    moveTo(tipX, cy)
                    lineTo(wingX, cy - h * 0.32f)
                    lineTo(wingX, cy - h * 0.14f)
                    lineTo(tailX, cy - h * 0.14f)
                    lineTo(tailX, cy + h * 0.14f)
                    lineTo(wingX, cy + h * 0.14f)
                    lineTo(wingX, cy + h * 0.32f)
                    close()
                }
                drawPath(path, color = if (isPressed) ApexPalette.AmberGlow else ApexPalette.TextPrimary)
            }
            Text(
                text = if (isRight) "RIGHT" else "LEFT",
                color = if (isPressed) ApexPalette.AmberGlow else ApexPalette.TextSecondary,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1
            )
        }
    }
}

@Composable
fun PaddleShifterView(
    isPlusSide: Boolean,
    isActive: Boolean,
    onPress: () -> Unit,
    onRelease: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .width(42.dp)
            .height(128.dp)
            .semantics { contentDescription = if (isPlusSide) "Shift Up Paddle" else "Shift Down Paddle" }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume()
                    onPress()
                    try {
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.find { it.id == down.id }
                            if (change == null || !change.pressed) break
                        }
                    } finally {
                        onRelease()
                    }
                }
            }
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            fun mx(frac: Float): Float = if (isPlusSide) w * (1f - frac) else w * frac

            val paddlePath = Path().apply {
                moveTo(mx(0.70f), h * 0.02f)
                quadraticBezierTo(mx(0.92f), h * 0.02f, mx(0.95f), h * 0.14f)
                lineTo(mx(0.92f), h * 0.88f)
                quadraticBezierTo(mx(0.90f), h * 0.98f, mx(0.65f), h * 0.98f)
                lineTo(mx(0.24f), h * 0.96f)
                quadraticBezierTo(mx(0.06f), h * 0.94f, mx(0.06f), h * 0.78f)
                lineTo(mx(0.08f), h * 0.58f)
                quadraticBezierTo(mx(0.10f), h * 0.44f, mx(0.32f), h * 0.30f)
                lineTo(mx(0.56f), h * 0.06f)
                quadraticBezierTo(mx(0.62f), h * 0.02f, mx(0.70f), h * 0.02f)
                close()
            }

            drawPath(
                path = paddlePath,
                brush = Brush.verticalGradient(
                    colors = if (isActive) {
                        listOf(Color(0xFF333944), Color(0xFF232830))
                    } else {
                        listOf(Color(0xFF212328), Color(0xFF15171B))
                    }
                )
            )
            drawPath(
                path = paddlePath,
                color = if (isActive) ApexPalette.CyanAccent else Color(0xFF33363F),
                style = Stroke(width = if (isActive) 1.5.dp.toPx() else 1.dp.toPx())
            )

            val cutoutPath = Path().apply {
                moveTo(mx(0.68f), h * 0.22f)
                lineTo(mx(0.70f), h * 0.44f)
                lineTo(mx(0.38f), h * 0.44f)
                close()
            }
            drawPath(path = cutoutPath, color = Color(0xFF121316))
            drawPath(path = cutoutPath, color = Color(0xFF30333B), style = Stroke(width = 0.8.dp.toPx()))

            val padPath = Path().apply {
                moveTo(mx(0.22f), h * 0.54f)
                lineTo(mx(0.78f), h * 0.54f)
                quadraticBezierTo(mx(0.84f), h * 0.54f, mx(0.84f), h * 0.62f)
                lineTo(mx(0.84f), h * 0.86f)
                quadraticBezierTo(mx(0.84f), h * 0.92f, mx(0.74f), h * 0.92f)
                lineTo(mx(0.26f), h * 0.92f)
                quadraticBezierTo(mx(0.16f), h * 0.92f, mx(0.16f), h * 0.84f)
                lineTo(mx(0.16f), h * 0.62f)
                quadraticBezierTo(mx(0.16f), h * 0.54f, mx(0.22f), h * 0.54f)
                close()
            }
            drawPath(path = padPath, color = Color(0xFF1C1E23))
            drawPath(
                path = padPath,
                color = if (isActive) ApexPalette.CyanAccent else Color(0xFF2D3038),
                style = Stroke(width = 0.8.dp.toPx())
            )

            val glyphColor = if (isActive) ApexPalette.CyanAccent else Color(0xFFB4BCC8)
            fun drawSymbol(cx: Float, cy: Float, radius: Float, strokeW: Float) {
                drawLine(glyphColor, Offset(cx - radius, cy), Offset(cx + radius, cy), strokeWidth = strokeW, cap = StrokeCap.Round)
                if (isPlusSide) {
                    drawLine(glyphColor, Offset(cx, cy - radius), Offset(cx, cy + radius), strokeWidth = strokeW, cap = StrokeCap.Round)
                }
            }
            drawSymbol(cx = mx(0.50f), cy = h * 0.70f, radius = w * 0.16f, strokeW = 1.6.dp.toPx())
        }
        androidx.compose.material3.Text(
            text = if (isPlusSide) "UP" else "DOWN",
            color = if (isActive) ApexPalette.CyanAccent else Color(0xFF8A93A2),
            fontSize = 7.sp,
            fontWeight = FontWeight.ExtraBold,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 3.dp)
        )
    }
}

private fun DrawScope.drawReferenceSteeringWheel(canvasSize: Float, highlightRim: Boolean) {
    val center = Offset(canvasSize / 2f, canvasSize / 2f)
    val outerRadius = (canvasSize / 2f) - canvasSize * 0.018f
    val rimThickness = canvasSize * 0.125f
    val midRimRadius = outerRadius - (rimThickness / 2f)
    val innerRadius = outerRadius - rimThickness
    val hubOuterRadius = canvasSize * 0.185f

    val leftSpoke = Path().apply {
        moveTo(center.x - innerRadius - 2f, center.y - canvasSize * 0.085f)
        lineTo(center.x - hubOuterRadius + 4f, center.y - canvasSize * 0.055f)
        lineTo(center.x - hubOuterRadius + 4f, center.y + canvasSize * 0.055f)
        lineTo(center.x - innerRadius - 2f, center.y + canvasSize * 0.085f)
        close()
    }
    drawPath(
        path = leftSpoke,
        brush = Brush.verticalGradient(
            colors = listOf(Color(0xFF2B2E35), Color(0xFF1A1C20), Color(0xFF131418)),
            startY = center.y - canvasSize * 0.09f,
            endY = center.y + canvasSize * 0.09f
        )
    )
    drawPath(path = leftSpoke, color = Color(0xFF3A3E48), style = Stroke(width = 1.dp.toPx()))

    val rightSpoke = Path().apply {
        moveTo(center.x + hubOuterRadius - 4f, center.y - canvasSize * 0.055f)
        lineTo(center.x + innerRadius + 2f, center.y - canvasSize * 0.085f)
        lineTo(center.x + innerRadius + 2f, center.y + canvasSize * 0.085f)
        lineTo(center.x + hubOuterRadius - 4f, center.y + canvasSize * 0.055f)
        close()
    }
    drawPath(
        path = rightSpoke,
        brush = Brush.verticalGradient(
            colors = listOf(Color(0xFF2B2E35), Color(0xFF1A1C20), Color(0xFF131418)),
            startY = center.y - canvasSize * 0.09f,
            endY = center.y + canvasSize * 0.09f
        )
    )
    drawPath(path = rightSpoke, color = Color(0xFF3A3E48), style = Stroke(width = 1.dp.toPx()))

    val bottomSpokeOuter = Path().apply {
        moveTo(center.x - canvasSize * 0.068f, center.y + hubOuterRadius - 4f)
        lineTo(center.x + canvasSize * 0.068f, center.y + hubOuterRadius - 4f)
        lineTo(center.x + canvasSize * 0.092f, center.y + innerRadius + 2f)
        lineTo(center.x - canvasSize * 0.092f, center.y + innerRadius + 2f)
        close()
    }
    drawPath(
        path = bottomSpokeOuter,
        brush = Brush.horizontalGradient(listOf(Color(0xFF282B32), Color(0xFF1B1D22), Color(0xFF282B32)))
    )
    drawPath(path = bottomSpokeOuter, color = Color(0xFF3A3E48), style = Stroke(width = 1.dp.toPx()))

    val bottomCutout = Path().apply {
        moveTo(center.x - canvasSize * 0.030f, center.y + hubOuterRadius + canvasSize * 0.045f)
        lineTo(center.x + canvasSize * 0.030f, center.y + hubOuterRadius + canvasSize * 0.045f)
        lineTo(center.x + canvasSize * 0.046f, center.y + innerRadius - canvasSize * 0.035f)
        lineTo(center.x - canvasSize * 0.046f, center.y + innerRadius - canvasSize * 0.035f)
        close()
    }
    drawPath(path = bottomCutout, color = Color(0xFF16171A))
    drawPath(path = bottomCutout, color = Color(0xFF32353E), style = Stroke(width = 0.9.dp.toPx()))

    drawCircle(
        color = Color(0xBB000000),
        radius = outerRadius + 1.5.dp.toPx(),
        center = Offset(center.x, center.y + 2.dp.toPx()),
        style = Stroke(width = 4.dp.toPx())
    )
    drawCircle(
        color = Color(0xFF1D1F24),
        radius = midRimRadius,
        center = center,
        style = Stroke(width = rimThickness)
    )
    drawCircle(
        brush = Brush.verticalGradient(
            colors = listOf(Color(0xFF393D47), Color(0xFF282B32), Color(0xFF1A1C21)),
            startY = center.y - outerRadius,
            endY = center.y + outerRadius
        ),
        radius = midRimRadius,
        center = center,
        style = Stroke(width = rimThickness * 0.62f)
    )
    drawCircle(
        brush = Brush.verticalGradient(
            colors = listOf(Color(0x38FFFFFF), Color(0x14FFFFFF), Color.Transparent),
            startY = center.y - outerRadius,
            endY = center.y
        ),
        radius = midRimRadius - rimThickness * 0.14f,
        center = center,
        style = Stroke(width = rimThickness * 0.18f)
    )

    // Brighter, thicker top 12-o'clock center marker + 3/9-o'clock spoke pointers on wheel rim
    val markerColor = if (highlightRim) ApexPalette.CyanAccent else Color(0xFFFF981A)
    drawArc(
        color = markerColor,
        startAngle = -98f,
        sweepAngle = 16f,
        useCenter = false,
        topLeft = Offset(center.x - midRimRadius, center.y - midRimRadius),
        size = Size(midRimRadius * 2f, midRimRadius * 2f),
        style = Stroke(width = rimThickness * 0.72f, cap = StrokeCap.Butt)
    )
    listOf(-180f, 0f).forEach { spokeAngle ->
        drawArc(
            color = markerColor.copy(alpha = 0.65f),
            startAngle = spokeAngle - 3f,
            sweepAngle = 6f,
            useCenter = false,
            topLeft = Offset(center.x - midRimRadius, center.y - midRimRadius),
            size = Size(midRimRadius * 2f, midRimRadius * 2f),
            style = Stroke(width = rimThickness * 0.48f, cap = StrokeCap.Butt)
        )
    }

    drawCircle(
        color = if (highlightRim) ApexPalette.CyanAccent else Color(0xFF454A56),
        radius = outerRadius,
        center = center,
        style = Stroke(width = 1.dp.toPx())
    )
    drawCircle(color = Color(0xFF111216), radius = outerRadius - 1.5.dp.toPx(), center = center, style = Stroke(width = 0.8.dp.toPx()))
    drawCircle(color = Color(0xFF2B2E36), radius = innerRadius + 1.5.dp.toPx(), center = center, style = Stroke(width = 0.8.dp.toPx()))
    drawCircle(color = Color(0xFF0E0F13), radius = innerRadius, center = center, style = Stroke(width = 1.2.dp.toPx()))

    val perfDotColor = Color(0xFF0C0D10)
    val perfHighlightColor = Color(0x555F6778)
    val perfRadius = (canvasSize * 0.0055f).coerceAtLeast(1.2f)
    for (deg in -40..40 step 6) {
        val rad = deg * (Math.PI / 180.0)
        val rowOffsets = if ((deg / 6) % 2 == 0) listOf(-rimThickness * 0.25f, 0f, rimThickness * 0.25f) else listOf(-rimThickness * 0.12f, rimThickness * 0.12f)
        for (rOffset in rowOffsets) {
            val r = midRimRadius + rOffset
            val rx = center.x + (r * cos(rad)).toFloat()
            val ry = center.y + (r * sin(rad)).toFloat()
            drawCircle(color = perfHighlightColor, radius = perfRadius, center = Offset(rx, ry + 0.8f))
            drawCircle(color = perfDotColor, radius = perfRadius, center = Offset(rx, ry))
            val lx = center.x - (r * cos(rad)).toFloat()
            val ly = center.y + (r * sin(rad)).toFloat()
            drawCircle(color = perfHighlightColor, radius = perfRadius, center = Offset(lx, ly + 0.8f))
            drawCircle(color = perfDotColor, radius = perfRadius, center = Offset(lx, ly))
        }
    }

    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(Color(0xFF2B2D34), Color(0xFF191B1F)),
            center = center,
            radius = hubOuterRadius
        ),
        radius = hubOuterRadius,
        center = center
    )
    drawCircle(color = Color(0xFF424652), radius = hubOuterRadius, center = center, style = Stroke(width = 1.dp.toPx()))

    val boltRingRadius = hubOuterRadius * 0.80f
    val boltR = (canvasSize * 0.011f).coerceAtLeast(2f)
    for (i in 0 until 6) {
        val angleRad = (i * 60.0 + 30.0) * (Math.PI / 180.0)
        val bx = center.x + (boltRingRadius * cos(angleRad)).toFloat()
        val by = center.y + (boltRingRadius * sin(angleRad)).toFloat()
        drawCircle(color = Color(0xFF7D543B), radius = boltR, center = Offset(bx, by))
        drawCircle(color = Color(0xFF111216), radius = boltR * 0.55f, center = Offset(bx, by))
    }
}
