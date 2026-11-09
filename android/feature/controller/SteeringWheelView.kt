package com.apexdrive.feature.controller

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Realistic dark racing steering wheel matching the user's reference image:
 * - 3-spoke sports steering wheel with perforated leather rim
 * - Central horn button with horn logo
 * - Live physical rotation tracking
 * - Top racing center marker
 * - Integrated paddle shifters
 */
@Composable
fun SteeringWheelView(
    steeringAngleDegrees: Float,
    normalizedSteering: Float,
    isCalibrated: Boolean,
    onHornTapped: () -> Unit,
    modifier: Modifier = Modifier
) {
    val animatedRotation = animateFloatAsState(
        targetValue = steeringAngleDegrees,
        animationSpec = tween(durationMillis = 35),
        label = "wheel_rotation"
    )

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(270.dp)
    ) {
        // Paddle Shifters behind the wheel
        Row(
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .padding(horizontal = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            PaddleShifter(isUpShift = false, label = "-")
            PaddleShifter(isUpShift = true, label = "+")
        }

        // Rotating Steering Wheel Body
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxSize()
                .rotate(animatedRotation.value)
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                drawSteeringWheelArt(
                    canvasSize = size.minDimension,
                    isCalibrated = isCalibrated
                )
            }

            // Interactive Central Horn Button
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(68.dp)
                    .clip(CircleShape)
                    .background(Color(0xFF16181D))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) { onHornTapped() }
            ) {
                Canvas(modifier = Modifier.size(24.dp)) {
                    // Draw clean minimalist trumpet / horn icon
                    val hornColor = Color(0xFFD4DAE4)
                    drawCircle(color = hornColor, radius = 4f, center = Offset(size.width * 0.25f, size.height * 0.5f))
                    drawRect(
                        color = hornColor,
                        topLeft = Offset(size.width * 0.25f, size.height * 0.45f),
                        size = Size(size.width * 0.35f, size.height * 0.1f)
                    )
                    val path = Path().apply {
                        moveTo(size.width * 0.6f, size.height * 0.45f)
                        lineTo(size.width * 0.85f, size.height * 0.25f)
                        lineTo(size.width * 0.85f, size.height * 0.75f)
                        lineTo(size.width * 0.6f, size.height * 0.55f)
                        close()
                    }
                    drawPath(path, color = hornColor)
                }
            }
        }

        // Live steering angle readout below hub
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .offset(y = 18.dp)
                .background(Color(0xCC111418), shape = CircleShape)
                .padding(horizontal = 10.dp, vertical = 2.dp)
        ) {
            val directionText = when {
                normalizedSteering < -0.02f -> "LEFT ${(-normalizedSteering * 100).toInt()}%"
                normalizedSteering > 0.02f -> "RIGHT ${(normalizedSteering * 100).toInt()}%"
                else -> "CENTER 0°"
            }
            Text(
                text = directionText,
                color = if (isCalibrated) Color(0xFF00E5FF) else Color(0xFFFFB300),
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace
            )
        }
    }
}

@Composable
private fun PaddleShifter(isUpShift: Boolean, label: String) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .width(22.dp)
            .height(78.dp)
            .clip(androidx.compose.foundation.shape.RoundedCornerShape(6.dp))
            .background(Color(0xFF22262E))
            .border(1.dp, Color(0xFF383F4C), androidx.compose.foundation.shape.RoundedCornerShape(6.dp))
    ) {
        Text(
            text = label,
            color = Color(0xFF90A4AE),
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold
        )
    }
}

/**
 * Draws the realistic leather sports steering wheel on canvas.
 */
private fun DrawScope.drawSteeringWheelArt(
    canvasSize: Float,
    isCalibrated: Boolean
) {
    val center = Offset(canvasSize / 2f, canvasSize / 2f)
    val outerRadius = (canvasSize / 2f) - 6f
    val rimThickness = 32f
    val innerRadius = outerRadius - rimThickness

    // 1. Steering Wheel Outer Leather Rim
    val rimGradient = Brush.radialGradient(
        colors = listOf(Color(0xFF363B44), Color(0xFF1B1D22), Color(0xFF101216)),
        center = center,
        radius = outerRadius
    )

    drawCircle(
        brush = rimGradient,
        radius = outerRadius - (rimThickness / 2f),
        center = center,
        style = Stroke(width = rimThickness)
    )

    // Inner rim edge highlight
    drawCircle(
        color = Color(0xFF454B57),
        radius = outerRadius,
        center = center,
        style = Stroke(width = 2.5f)
    )
    drawCircle(
        color = Color(0xFF0A0C0E),
        radius = innerRadius,
        center = center,
        style = Stroke(width = 2f)
    )

    // 2. Racing 12 o'clock Center Alignment Stripe
    drawArc(
        color = if (isCalibrated) Color(0xFF00E5FF) else Color(0xFFFFB300),
        startAngle = 265f,
        sweepAngle = 10f,
        useCenter = false,
        topLeft = Offset(center.x - outerRadius + (rimThickness / 2f), center.y - outerRadius + (rimThickness / 2f)),
        size = Size((outerRadius - rimThickness / 2f) * 2f, (outerRadius - rimThickness / 2f) * 2f),
        style = Stroke(width = rimThickness + 1f)
    )

    // 3. Central Hub & 3 Metal Spokes
    val hubRadius = 52f
    drawCircle(
        color = Color(0xFF242830),
        radius = hubRadius,
        center = center
    )
    drawCircle(
        color = Color(0xFF3B414E),
        radius = hubRadius,
        center = center,
        style = Stroke(width = 3f)
    )

    // 6 Hub Hex Screws around horn
    for (i in 0 until 6) {
        val angleRad = (i * 60.0) * (Math.PI / 180.0)
        val boltRadius = 40f
        val boltX = center.x + (boltRadius * kotlin.math.cos(angleRad)).toFloat()
        val boltY = center.y + (boltRadius * kotlin.math.sin(angleRad)).toFloat()

        drawCircle(color = Color(0xFF5A6272), radius = 3.5f, center = Offset(boltX, boltY))
        drawCircle(color = Color(0xFF1D2026), radius = 2f, center = Offset(boltX, boltY))
    }

    // 3 Black Metal Spokes (Left: 180°, Right: 0°, Bottom: 90°)
    val spokeWidth = 24f
    val spokeColor = Color(0xFF1E2128)
    val spokeStrokeColor = Color(0xFF383D48)

    // Left Spoke
    drawLine(
        color = spokeColor,
        start = Offset(center.x - hubRadius, center.y),
        end = Offset(center.x - innerRadius + 4f, center.y),
        strokeWidth = spokeWidth,
        cap = StrokeCap.Round
    )
    drawLine(
        color = spokeStrokeColor,
        start = Offset(center.x - hubRadius, center.y),
        end = Offset(center.x - innerRadius + 4f, center.y),
        strokeWidth = 2f
    )

    // Right Spoke
    drawLine(
        color = spokeColor,
        start = Offset(center.x + hubRadius, center.y),
        end = Offset(center.x + innerRadius - 4f, center.y),
        strokeWidth = spokeWidth,
        cap = StrokeCap.Round
    )
    drawLine(
        color = spokeStrokeColor,
        start = Offset(center.x + hubRadius, center.y),
        end = Offset(center.x + innerRadius - 4f, center.y),
        strokeWidth = 2f
    )

    // Bottom Spoke
    drawLine(
        color = spokeColor,
        start = Offset(center.x, center.y + hubRadius),
        end = Offset(center.x, center.y + innerRadius - 4f),
        strokeWidth = spokeWidth * 1.2f,
        cap = StrokeCap.Round
    )
    drawLine(
        color = spokeStrokeColor,
        start = Offset(center.x, center.y + hubRadius),
        end = Offset(center.x, center.y + innerRadius - 4f),
        strokeWidth = 2f
    )
}
