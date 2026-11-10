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
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.cos
import kotlin.math.sin

/**
 * High-fidelity 3-spoke perforated leather sports steering wheel matching the reference image:
 * - Smooth leather top & bottom rim with subtle inner stitch highlight
 * - Perforated dimpled leather side grips at 9 and 3 o'clock
 * - Tapered left/right horizontal spokes and hollowed trapezoidal bottom spoke
 * - Center horn hub with 6 bronze-accented countersunk Allen bolts
 * - Momentary press-and-release horn interaction
 */
@Composable
fun SteeringWheelView(
    steeringAngleDegrees: Float,
    maxVisualLockDegrees: Float = 135.0f,
    isHornActive: Boolean,
    onHornPress: () -> Unit,
    onHornRelease: () -> Unit,
    wheelSize: Dp = 246.dp,
    modifier: Modifier = Modifier
) {
    val lockedTarget = steeringAngleDegrees.coerceIn(-maxVisualLockDegrees, maxVisualLockDegrees)
    val animatedRotation = animateFloatAsState(
        targetValue = lockedTarget,
        animationSpec = tween(durationMillis = 24),
        label = "wheel_rotation"
    )

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(wheelSize)
            .rotate(animatedRotation.value)
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawReferenceSteeringWheel(canvasSize = size.minDimension)
        }

        // Momentary Central Horn Hub Button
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
                    color = if (isHornActive) Color(0xFF00E5FF) else Color(0xFF363941),
                    shape = CircleShape
                )
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        down.consume()
                        onHornPress()
                        try {
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.find { it.id == down.id }
                                if (change == null || !change.pressed) {
                                    break
                                }
                            }
                        } finally {
                            onHornRelease()
                        }
                    }
                }
        ) {
            Canvas(modifier = Modifier.size(hubSize * 0.42f)) {
                val hornColor = if (isHornActive) Color(0xFF00E5FF) else Color(0xFFD5DAE3)
                val w = size.width
                val h = size.height
                // Horn mouthpiece / loop
                drawCircle(
                    color = hornColor,
                    radius = h * 0.14f,
                    center = Offset(w * 0.24f, h * 0.56f),
                    style = Stroke(width = 2.2f)
                )
                // Barrel
                drawLine(
                    color = hornColor,
                    start = Offset(w * 0.34f, h * 0.50f),
                    end = Offset(w * 0.62f, h * 0.50f),
                    strokeWidth = 2.6f,
                    cap = StrokeCap.Round
                )
                // Flared bell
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
    }
}

/**
 * Ergonomic contoured paddle shifter (- on left, + on right) matching the reference silhouette:
 * - Tapered upper ear with cutout triangle window
 * - Lower thumb actuator pad
 * - Momentary press-and-release gesture with active highlight
 */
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
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume()
                    onPress()
                    try {
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.find { it.id == down.id }
                            if (change == null || !change.pressed) {
                                break
                            }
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
            // Mirror horizontally depending on left (-) vs right (+)
            fun mx(frac: Float): Float = if (isPlusSide) w * (1f - frac) else w * frac

            // Outer ergonomic paddle contour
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

            // Fill dark carbon/matte paddle body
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
                color = if (isActive) Color(0xFF00E5FF) else Color(0xFF33363F),
                style = Stroke(width = if (isActive) 2.2f else 1.5f)
            )

            // Triangular weight-reduction cutout in upper wing
            val cutoutPath = Path().apply {
                moveTo(mx(0.68f), h * 0.22f)
                lineTo(mx(0.70f), h * 0.44f)
                lineTo(mx(0.38f), h * 0.44f)
                close()
            }
            drawPath(path = cutoutPath, color = Color(0xFF121316))
            drawPath(path = cutoutPath, color = Color(0xFF30333B), style = Stroke(width = 1.2f))

            // Lower rounded thumb actuator pad outline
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
                color = if (isActive) Color(0xFF00E5FF) else Color(0xFF2D3038),
                style = Stroke(width = 1.2f)
            )

            // Draw crisp vector "-" or "+" on both top tab and lower thumb pad
            val glyphColor = if (isActive) Color(0xFF00E5FF) else Color(0xFFB4BCC8)
            fun drawSymbol(cx: Float, cy: Float, radius: Float, strokeW: Float) {
                drawLine(
                    color = glyphColor,
                    start = Offset(cx - radius, cy),
                    end = Offset(cx + radius, cy),
                    strokeWidth = strokeW,
                    cap = StrokeCap.Round
                )
                if (isPlusSide) {
                    drawLine(
                        color = glyphColor,
                        start = Offset(cx, cy - radius),
                        end = Offset(cx, cy + radius),
                        strokeWidth = strokeW,
                        cap = StrokeCap.Round
                    )
                }
            }

            // Small upper tip symbol
            drawSymbol(cx = mx(0.72f), cy = h * 0.11f, radius = 4.2f, strokeW = 1.6f)
            // Main thumb pad symbol
            drawSymbol(cx = mx(0.50f), cy = h * 0.73f, radius = 7.5f, strokeW = 2.2f)
        }
    }
}

private fun DrawScope.drawReferenceSteeringWheel(canvasSize: Float) {
    val center = Offset(canvasSize / 2f, canvasSize / 2f)
    val outerRadius = (canvasSize / 2f) - 6f
    val rimThickness = canvasSize * 0.125f
    val midRimRadius = outerRadius - (rimThickness / 2f)
    val innerRadius = outerRadius - rimThickness
    val hubOuterRadius = canvasSize * 0.185f

    // 1. Spokes (drawn behind rim edge and hub for clean layering)
    // Left horizontal tapered spoke
    val leftSpoke = Path().apply {
        moveTo(center.x - innerRadius - 4f, center.y - canvasSize * 0.085f)
        lineTo(center.x - hubOuterRadius + 6f, center.y - canvasSize * 0.055f)
        lineTo(center.x - hubOuterRadius + 6f, center.y + canvasSize * 0.055f)
        lineTo(center.x - innerRadius - 4f, center.y + canvasSize * 0.085f)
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
    drawPath(path = leftSpoke, color = Color(0xFF3A3E48), style = Stroke(width = 1.4f))

    // Right horizontal tapered spoke
    val rightSpoke = Path().apply {
        moveTo(center.x + hubOuterRadius - 6f, center.y - canvasSize * 0.055f)
        lineTo(center.x + innerRadius + 4f, center.y - canvasSize * 0.085f)
        lineTo(center.x + innerRadius + 4f, center.y + canvasSize * 0.085f)
        lineTo(center.x + hubOuterRadius - 6f, center.y + canvasSize * 0.055f)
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
    drawPath(path = rightSpoke, color = Color(0xFF3A3E48), style = Stroke(width = 1.4f))

    // Bottom trapezoidal open spoke (matching the hollowed sport wheel spoke in reference)
    val bottomSpokeOuter = Path().apply {
        moveTo(center.x - canvasSize * 0.068f, center.y + hubOuterRadius - 6f)
        lineTo(center.x + canvasSize * 0.068f, center.y + hubOuterRadius - 6f)
        lineTo(center.x + canvasSize * 0.092f, center.y + innerRadius + 4f)
        lineTo(center.x - canvasSize * 0.092f, center.y + innerRadius + 4f)
        close()
    }
    drawPath(
        path = bottomSpokeOuter,
        brush = Brush.horizontalGradient(
            colors = listOf(Color(0xFF282B32), Color(0xFF1B1D22), Color(0xFF282B32))
        )
    )
    drawPath(path = bottomSpokeOuter, color = Color(0xFF3A3E48), style = Stroke(width = 1.4f))

    // Hollow trapezoidal cutout inside bottom spoke
    val bottomCutout = Path().apply {
        moveTo(center.x - canvasSize * 0.030f, center.y + hubOuterRadius + canvasSize * 0.045f)
        lineTo(center.x + canvasSize * 0.030f, center.y + hubOuterRadius + canvasSize * 0.045f)
        lineTo(center.x + canvasSize * 0.046f, center.y + innerRadius - canvasSize * 0.035f)
        lineTo(center.x - canvasSize * 0.046f, center.y + innerRadius - canvasSize * 0.035f)
        close()
    }
    drawPath(path = bottomCutout, color = Color(0xFF16171A))
    drawPath(path = bottomCutout, color = Color(0xFF32353E), style = Stroke(width = 1.3f))

    // 2. Outer Drop Shadow + Sculpted 3D Contoured Leather Rim
    drawCircle(
        color = Color(0xBB000000),
        radius = outerRadius + 3f,
        center = Offset(center.x, center.y + 4f),
        style = Stroke(width = 8f)
    )

    // Base dark leather rim body
    drawCircle(
        color = Color(0xFF1D1F24),
        radius = midRimRadius,
        center = center,
        style = Stroke(width = rimThickness)
    )

    // Sculpted 3D tubular leather crown along rim center-line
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

    // Inner bright tubular highlight & inner rim dark recess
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

    // Outer & inner rim bevel stitch rings
    drawCircle(color = Color(0xFF454A56), radius = outerRadius, center = center, style = Stroke(width = 1.6f))
    drawCircle(color = Color(0xFF111216), radius = outerRadius - 2f, center = center, style = Stroke(width = 1.4f))
    drawCircle(color = Color(0xFF2B2E36), radius = innerRadius + 2f, center = center, style = Stroke(width = 1.4f))
    drawCircle(color = Color(0xFF0E0F13), radius = innerRadius, center = center, style = Stroke(width = 2.0f))

    // 3. Perforated Leather Grip Dimples on Left (138°..222°) and Right (-42°..42°)
    val perfDotColor = Color(0xFF0C0D10)
    val perfHighlightColor = Color(0x555F6778)
    for (deg in -40..40 step 5) {
        val rad = deg * (Math.PI / 180.0)
        val rowOffsets = if ((deg / 5) % 2 == 0) {
            listOf(-rimThickness * 0.28f, 0f, rimThickness * 0.28f)
        } else {
            listOf(-rimThickness * 0.14f, rimThickness * 0.14f)
        }
        for (rOffset in rowOffsets) {
            val r = midRimRadius + rOffset
            // Right grip
            val rx = center.x + (r * cos(rad)).toFloat()
            val ry = center.y + (r * sin(rad)).toFloat()
            drawCircle(color = perfHighlightColor, radius = 2.0f, center = Offset(rx, ry + 1.2f))
            drawCircle(color = perfDotColor, radius = 1.9f, center = Offset(rx, ry))
            // Left grip
            val lx = center.x - (r * cos(rad)).toFloat()
            val ly = center.y + (r * sin(rad)).toFloat()
            drawCircle(color = perfHighlightColor, radius = 2.0f, center = Offset(lx, ly + 1.2f))
            drawCircle(color = perfDotColor, radius = 1.9f, center = Offset(lx, ly))
        }
    }

    // 4. Center Hub Mounting Ring + 6 Bronze-Tinted Allen Bolts
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(Color(0xFF2B2D34), Color(0xFF191B1F)),
            center = center,
            radius = hubOuterRadius
        ),
        radius = hubOuterRadius,
        center = center
    )
    drawCircle(color = Color(0xFF424652), radius = hubOuterRadius, center = center, style = Stroke(width = 1.8f))

    val boltRingRadius = hubOuterRadius * 0.80f
    for (i in 0 until 6) {
        val angleRad = (i * 60.0 + 30.0) * (Math.PI / 180.0)
        val bx = center.x + (boltRingRadius * cos(angleRad)).toFloat()
        val by = center.y + (boltRingRadius * sin(angleRad)).toFloat()
        drawCircle(color = Color(0xFF7D543B), radius = 3.2f, center = Offset(bx, by))
        drawCircle(color = Color(0xFF111216), radius = 1.8f, center = Offset(bx, by))
    }
}
