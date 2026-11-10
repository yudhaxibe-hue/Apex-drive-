package com.apexdrive.feature.controller

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apexdrive.core.model.DPadDirection
import com.apexdrive.core.model.GearPosition
import kotlin.math.abs
import kotlin.math.hypot

enum class AuxIconType {
    HEADLIGHTS,
    CAMERA,
    FRONT_DIFF_LOCK,
    REAR_DIFF_LOCK
}

/**
 * Circular sculpted D-Pad matching the top-left reference cluster.
 * Enforces strictly momentary press-and-release state (no sticky latching).
 */
@Composable
fun DPadControl(
    activeDirection: DPadDirection,
    onDirectionPress: (DPadDirection) -> Unit,
    onDirectionRelease: () -> Unit,
    sizeDp: Dp = 78.dp,
    modifier: Modifier = Modifier
) {
    fun resolveDirection(pos: Offset, boxSize: Float): DPadDirection {
        val half = boxSize / 2f
        val dx = pos.x - half
        val dy = pos.y - half
        val dist = hypot(dx, dy)
        if (dist < boxSize * 0.12f) return DPadDirection.NONE
        return if (abs(dx) >= abs(dy)) {
            if (dx < 0f) DPadDirection.LEFT else DPadDirection.RIGHT
        } else {
            if (dy < 0f) DPadDirection.UP else DPadDirection.DOWN
        }
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(sizeDp)
            .clip(CircleShape)
            .background(
                Brush.radialGradient(
                    colors = listOf(Color(0xFF23252C), Color(0xFF14161A))
                )
            )
            .border(1.5.dp, Color(0xFF2F333D), CircleShape)
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume()
                    val s = size.width.toFloat().coerceAtLeast(1f)
                    var lastDir = resolveDirection(down.position, s)
                    if (lastDir != DPadDirection.NONE) {
                        onDirectionPress(lastDir)
                    }
                    try {
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.find { it.id == down.id }
                            if (change == null || !change.pressed) {
                                break
                            }
                            change.consume()
                            val nextDir = resolveDirection(change.position, s)
                            if (nextDir != lastDir) {
                                lastDir = nextDir
                                if (nextDir == DPadDirection.NONE) {
                                    onDirectionRelease()
                                } else {
                                    onDirectionPress(nextDir)
                                }
                            }
                        }
                    } finally {
                        onDirectionRelease()
                    }
                }
            }
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val cx = w / 2f
            val cy = h / 2f

            // Subtle inner recessed dish
            drawCircle(
                color = Color(0xFF1A1C21),
                radius = w * 0.43f,
                center = Offset(cx, cy),
                style = Stroke(width = 1.5f)
            )

            // Center tactile dimple
            drawCircle(
                color = Color(0xFF121317),
                radius = w * 0.08f,
                center = Offset(cx, cy)
            )

            val triR = w * 0.085f
            val offset = w * 0.30f

            fun drawTri(angleDeg: Float, isSelected: Boolean) {
                rotate(degrees = angleDeg, pivot = Offset(cx, cy)) {
                    val apexY = cy - offset - triR * 0.55f
                    val baseY = cy - offset + triR * 0.65f
                    val path = Path().apply {
                        moveTo(cx, apexY)
                        lineTo(cx + triR, baseY)
                        lineTo(cx - triR, baseY)
                        close()
                    }
                    drawPath(
                        path = path,
                        color = if (isSelected) Color(0xFF00E5FF) else Color(0xFFE0E4EC)
                    )
                }
            }

            drawTri(0f, activeDirection == DPadDirection.UP)
            drawTri(90f, activeDirection == DPadDirection.RIGHT)
            drawTri(180f, activeDirection == DPadDirection.DOWN)
            drawTri(270f, activeDirection == DPadDirection.LEFT)
        }
    }
}

/**
 * Circular Double-Ring Turn Indicator Button with Top Green LED Bar.
 * Connected directly to mutually exclusive TurnIndicatorState actions.
 */
@Composable
fun TurnIndicatorButton(
    isRightArrow: Boolean,
    isActive: Boolean,
    onToggle: () -> Unit,
    sizeDp: Dp = 56.dp,
    modifier: Modifier = Modifier
) {
    val activeGreen = Color(0xFF00E676)
    val dimGreen = Color(0xFF1F422D)

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(sizeDp)
            .clip(CircleShape)
            .background(Color(0xFF131519))
            .border(1.2.dp, Color(0xFF282C34), CircleShape)
            .clickable(onClick = onToggle)
            .padding(5.dp)
            .clip(CircleShape)
            .background(
                Brush.verticalGradient(
                    colors = if (isActive) {
                        listOf(Color(0xFF1B3325), Color(0xFF132219))
                    } else {
                        listOf(Color(0xFF22242A), Color(0xFF181A1E))
                    }
                )
            )
            .border(
                width = if (isActive) 1.5.dp else 1.dp,
                color = if (isActive) activeGreen else Color(0xFF323640),
                shape = CircleShape
            )
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height

            // Top LED indicator pill
            val ledW = w * 0.26f
            val ledH = 3.2f
            drawRoundRect(
                color = if (isActive) activeGreen else dimGreen,
                topLeft = Offset((w - ledW) / 2f, h * 0.14f),
                size = Size(ledW, ledH),
                cornerRadius = CornerRadius(2f, 2f)
            )

            // Crisp block directional arrow
            val dir = if (isRightArrow) 1f else -1f
            val cx = w / 2f
            val cy = h * 0.56f
            val tipX = cx + dir * w * 0.22f
            val tailX = cx - dir * w * 0.20f
            val wingX = cx + dir * w * 0.02f
            val shaftHalfH = h * 0.085f
            val headHalfH = h * 0.21f

            val arrow = Path().apply {
                moveTo(tipX, cy)
                lineTo(wingX, cy - headHalfH)
                lineTo(wingX, cy - shaftHalfH)
                lineTo(tailX, cy - shaftHalfH)
                lineTo(tailX, cy + shaftHalfH)
                lineTo(wingX, cy + shaftHalfH)
                lineTo(wingX, cy + headHalfH)
                close()
            }
            drawPath(
                path = arrow,
                color = if (isActive) activeGreen else Color(0xFFE6EAF0)
            )
        }
    }
}

/**
 * Auxiliary Vehicle Toggle Button (2x2 Matrix):
 * - Circular bezel for top row (Headlights, Camera)
 * - Rounded-square bezel for bottom row (Front Diff Lock, Rear Diff Lock)
 * - Top Amber LED dash matches reference image
 */
@Composable
fun AuxSwitchButton(
    iconType: AuxIconType,
    isActive: Boolean,
    onToggle: () -> Unit,
    isCircular: Boolean,
    sizeDp: Dp = 48.dp,
    modifier: Modifier = Modifier
) {
    val activeAmber = Color(0xFFFF9E2C)
    val dimAmber = Color(0xFF52381A)
    val outerShape = if (isCircular) CircleShape else RoundedCornerShape(11.dp)
    val innerShape = if (isCircular) CircleShape else RoundedCornerShape(8.dp)

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(sizeDp)
            .clip(outerShape)
            .background(Color(0xFF131519))
            .border(1.dp, Color(0xFF272B33), outerShape)
            .clickable(onClick = onToggle)
            .padding(4.dp)
            .clip(innerShape)
            .background(
                Brush.verticalGradient(
                    colors = if (isActive) {
                        listOf(Color(0xFF2B2318), Color(0xFF1D1812))
                    } else {
                        listOf(Color(0xFF202227), Color(0xFF17191D))
                    }
                )
            )
            .border(
                width = if (isActive) 1.4.dp else 1.dp,
                color = if (isActive) activeAmber else Color(0xFF30343D),
                shape = innerShape
            )
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height

            // Top amber LED bar
            val ledW = w * 0.28f
            val ledH = 3f
            drawRoundRect(
                color = if (isActive) activeAmber else dimAmber,
                topLeft = Offset((w - ledW) / 2f, h * 0.14f),
                size = Size(ledW, ledH),
                cornerRadius = CornerRadius(2f, 2f)
            )

            val iconColor = if (isActive) activeAmber else Color(0xFF9EA6B3)
            val stroke = Stroke(width = 1.8f, cap = StrokeCap.Round, join = StrokeJoin.Round)
            val centerY = h * 0.58f

            when (iconType) {
                AuxIconType.HEADLIGHTS -> drawHeadlightIcon(w, centerY, iconColor, stroke)
                AuxIconType.CAMERA -> drawCameraIcon(w, centerY, iconColor, stroke)
                AuxIconType.FRONT_DIFF_LOCK -> drawDiffLockIcon(w, h, isFront = true, color = iconColor)
                AuxIconType.REAR_DIFF_LOCK -> drawDiffLockIcon(w, h, isFront = false, color = iconColor)
            }
        }
    }
}

private fun DrawScope.drawHeadlightIcon(w: Float, cy: Float, color: Color, stroke: Stroke) {
    // D-shaped lamp dome pointing left
    val domePath = Path().apply {
        moveTo(w * 0.50f, cy - w * 0.14f)
        lineTo(w * 0.54f, cy - w * 0.14f)
        quadraticBezierTo(w * 0.74f, cy, w * 0.54f, cy + w * 0.14f)
        lineTo(w * 0.50f, cy + w * 0.14f)
        close()
    }
    drawPath(domePath, color = color, style = stroke)
    // 3 slanted light beam rays on left
    for (i in -1..1) {
        val y = cy + i * (w * 0.085f)
        drawLine(
            color = color,
            start = Offset(w * 0.43f, y),
            end = Offset(w * 0.25f, y + w * 0.03f),
            strokeWidth = 1.7f,
            cap = StrokeCap.Round
        )
    }
}

private fun DrawScope.drawCameraIcon(w: Float, cy: Float, color: Color, stroke: Stroke) {
    val bodyW = w * 0.44f
    val bodyH = w * 0.26f
    val left = (w - bodyW) / 2f
    val top = cy - bodyH / 2f + 1.5f
    drawRoundRect(
        color = color,
        topLeft = Offset(left, top),
        size = Size(bodyW, bodyH),
        cornerRadius = CornerRadius(3f, 3f),
        style = stroke
    )
    // Top viewfinder bump
    val prism = Path().apply {
        moveTo(w * 0.41f, top)
        lineTo(w * 0.44f, top - w * 0.055f)
        lineTo(w * 0.56f, top - w * 0.055f)
        lineTo(w * 0.59f, top)
    }
    drawPath(prism, color = color, style = stroke)
    // Lens circle
    drawCircle(
        color = color,
        radius = w * 0.075f,
        center = Offset(w * 0.50f, top + bodyH * 0.50f),
        style = stroke
    )
}

private fun DrawScope.drawDiffLockIcon(w: Float, h: Float, isFront: Boolean, color: Color) {
    val leftWheelX = w * 0.34f
    val rightWheelX = w * 0.66f
    val axleYTop = h * 0.44f
    val axleYMid = h * 0.57f
    val axleYBot = h * 0.72f
    val sw = 1.8f

    // Vertical axle shafts
    drawLine(color, Offset(leftWheelX, axleYTop - 3f), Offset(leftWheelX, axleYBot + 3f), strokeWidth = sw, cap = StrokeCap.Round)
    drawLine(color, Offset(rightWheelX, axleYTop - 3f), Offset(rightWheelX, axleYBot + 3f), strokeWidth = sw, cap = StrokeCap.Round)
    // Front & rear axle bars + driveshaft spine
    drawLine(color, Offset(leftWheelX, axleYTop + 2f), Offset(rightWheelX, axleYTop + 2f), strokeWidth = sw)
    drawLine(color, Offset(leftWheelX, axleYBot - 2f), Offset(rightWheelX, axleYBot - 2f), strokeWidth = sw)
    drawLine(color, Offset(w * 0.50f, axleYTop + 2f), Offset(w * 0.50f, axleYBot - 2f), strokeWidth = sw)

    // "X" lock indicator centered on front or rear diff
    val lockY = if (isFront) axleYTop + 2f else axleYBot - 2f
    val r = w * 0.075f
    drawCircle(color = Color(0xFF1C1E23), radius = r + 1.5f, center = Offset(w * 0.50f, lockY))
    drawLine(color, Offset(w * 0.50f - r, lockY - r), Offset(w * 0.50f + r, lockY + r), strokeWidth = 1.8f, cap = StrokeCap.Round)
    drawLine(color, Offset(w * 0.50f - r, lockY + r), Offset(w * 0.50f + r, lockY - r), strokeWidth = 1.8f, cap = StrokeCap.Round)
    // Tiny center axle dot on non-locked axle
    val freeY = if (isFront) axleYBot - 2f else axleYTop + 2f
    drawCircle(color = color, radius = 2.2f, center = Offset(w * 0.50f, freeY))
    // Keep axleYMid used cleanly for driveshaft collar
    drawCircle(color = color, radius = 1.6f, center = Offset(w * 0.50f, axleYMid))
}

/**
 * Horizontal P | R | N | D Gear Selector Pod matching reference aesthetic:
 * Amber glow border + top LED dash + highlighted character on selected gear.
 */
@Composable
fun GearSelector(
    activeGear: GearPosition,
    onGearSelected: (GearPosition) -> Unit,
    modifier: Modifier = Modifier
) {
    val gears = listOf(
        GearPosition.PARK to "P",
        GearPosition.REVERSE to "R",
        GearPosition.NEUTRAL to "N",
        GearPosition.DRIVE to "D"
    )
    val amberGlow = Color(0xFFFF9E2C)

    Row(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(Color(0xFF14161A))
            .border(1.2.dp, Color(0xFF282B33), RoundedCornerShape(10.dp))
            .padding(5.dp),
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        gears.forEach { (gear, label) ->
            val isSelected = activeGear == gear
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
                modifier = Modifier
                    .width(29.dp)
                    .height(34.dp)
                    .clip(RoundedCornerShape(7.dp))
                    .background(
                        if (isSelected) Color(0xFF241D14) else Color(0xFF1C1E23)
                    )
                    .border(
                        width = if (isSelected) 1.4.dp else 1.dp,
                        color = if (isSelected) amberGlow else Color(0xFF2D3039),
                        shape = RoundedCornerShape(7.dp)
                    )
                    .clickable { onGearSelected(gear) }
                    .padding(vertical = 3.dp)
            ) {
                Box(
                    modifier = Modifier
                        .width(10.dp)
                        .height(2.5.dp)
                        .clip(RoundedCornerShape(1.5.dp))
                        .background(if (isSelected) amberGlow else Color(0xFF563D22))
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = label,
                    color = if (isSelected) amberGlow else Color(0xFF5D6370),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace
                )
            }
        }
    }
}

/**
 * E-Brake Module matching reference card:
 * - Top row: Green (RELEASED) or Red (ENGAGED) LED + "E-BRAKE" + status micro-text
 * - Bottom half: Side-profile handbrake lever graphic with red stitching accents
 */
@Composable
fun EBrakeControl(
    isEngaged: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier
) {
    val leverTiltDeg = animateFloatAsState(
        targetValue = if (isEngaged) -22f else -4f,
        animationSpec = tween(durationMillis = 160),
        label = "ebrake_lever"
    )
    val ledColor = if (isEngaged) Color(0xFFFF3B30) else Color(0xFF00E676)

    Column(
        modifier = modifier
            .width(126.dp)
            .height(58.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(
                Brush.verticalGradient(
                    colors = listOf(Color(0xFF1A1C21), Color(0xFF131418))
                )
            )
            .border(
                width = if (isEngaged) 1.5.dp else 1.dp,
                color = if (isEngaged) Color(0xFFE53935) else Color(0xFF2B2F37),
                shape = RoundedCornerShape(8.dp)
            )
            .clickable { onToggle() }
            .padding(horizontal = 9.dp, vertical = 5.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            // Glowing Status LED
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(ledColor)
                    .border(1.5.dp, ledColor.copy(alpha = 0.4f), CircleShape)
            )
            Column {
                Text(
                    text = "E-BRAKE",
                    color = Color(0xFFE5E9F0),
                    fontSize = 10.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 0.6.sp,
                    lineHeight = 11.sp
                )
                Text(
                    text = if (isEngaged) "ENGAGED" else "RELEASED",
                    color = if (isEngaged) Color(0xFFFF6B5E) else Color(0xFF7FA38D),
                    fontSize = 7.5.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace,
                    lineHeight = 9.sp
                )
            }
        }

        // Articulated Handbrake Lever Illustration matching reference
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(24.dp)
        ) {
            val w = size.width
            val h = size.height
            val pivot = Offset(w * 0.78f, h * 0.72f)

            // Base mounting bracket at right
            drawRoundRect(
                color = Color(0xFF101215),
                topLeft = Offset(w * 0.42f, h * 0.52f),
                size = Size(w * 0.54f, h * 0.44f),
                cornerRadius = CornerRadius(6f, 6f)
            )
            drawRoundRect(
                color = Color(0xFF333843),
                topLeft = Offset(w * 0.42f, h * 0.52f),
                size = Size(w * 0.54f, h * 0.44f),
                cornerRadius = CornerRadius(6f, 6f),
                style = Stroke(width = 1.6f)
            )

            // Red mechanical cable / linkage highlight
            drawLine(
                color = Color(0xFFE03A2F),
                start = Offset(w * 0.50f, h * 0.80f),
                end = Offset(w * 0.86f, h * 0.60f),
                strokeWidth = 2.4f
            )

            // Pivoting handbrake lever arm
            rotate(degrees = leverTiltDeg.value, pivot = pivot) {
                val gripLeft = w * 0.14f
                val gripRight = w * 0.86f
                val armTop = h * 0.36f
                val armH = 14f

                // Chrome release thumb button at left tip
                drawRoundRect(
                    color = Color(0xFFCFD6E0),
                    topLeft = Offset(gripLeft - 11f, armTop + 2.5f),
                    size = Size(13f, armH - 5f),
                    cornerRadius = CornerRadius(4f, 4f)
                )

                // Dark leather handle grip
                drawRoundRect(
                    color = Color(0xFF282C34),
                    topLeft = Offset(gripLeft, armTop),
                    size = Size(gripRight - gripLeft, armH),
                    cornerRadius = CornerRadius(6f, 6f)
                )
                drawRoundRect(
                    color = Color(0xFF4B5160),
                    topLeft = Offset(gripLeft, armTop),
                    size = Size(gripRight - gripLeft, armH),
                    cornerRadius = CornerRadius(6f, 6f),
                    style = Stroke(width = 1.5f)
                )

                // Red diagonal racing stitch details along handle
                for (i in 0..3) {
                    val sx = gripLeft + 22f + i * 20f
                    drawLine(
                        color = Color(0xFFE53935),
                        start = Offset(sx, armTop + 3f),
                        end = Offset(sx + 7f, armTop + armH - 3f),
                        strokeWidth = 2.2f,
                        cap = StrokeCap.Round
                    )
                }
            }

            // Pivot rivet on bracket
            drawCircle(color = Color(0xFF6B7382), radius = 3.8f, center = pivot)
        }
    }
}

/**
 * Steering Center Trim & Recalibration Capsule directly beneath the steering wheel:
 * - Left: Green/Amber circular reset/recalibrate button ("Calibrate Centre")
 * - Right: Sleek horizontal track showing real-time normalized steering needle dot
 */
@Composable
fun SteeringTrimBar(
    normalizedSteering: Float,
    isCalibrated: Boolean,
    onRecalibrate: () -> Unit,
    modifier: Modifier = Modifier
) {
    val dotFrac = ((normalizedSteering.coerceIn(-1f, 1f) + 1f) / 2f)
    val iconTint = if (isCalibrated) Color(0xFF00E676) else Color(0xFFFFB300)
    val interactionSource = remember { MutableInteractionSource() }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .width(190.dp)
            .height(26.dp)
            .clip(RoundedCornerShape(13.dp))
            .background(Color(0xFF121418))
            .border(1.dp, Color(0xFF282B33), RoundedCornerShape(13.dp))
            .padding(horizontal = 4.dp)
    ) {
        // Green circular recalibrate icon with enlarged tap zone
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .width(34.dp)
                .fillMaxHeight()
                .clickable(
                    interactionSource = interactionSource,
                    indication = null,
                    onClick = onRecalibrate
                )
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(22.dp)
                    .clip(CircleShape)
                    .background(if (isCalibrated) Color(0xFF172D20) else Color(0xFF332610))
                    .border(1.dp, iconTint, CircleShape)
            ) {
                Canvas(modifier = Modifier.size(12.dp)) {
                    val c = Offset(size.width / 2f, size.height / 2f)
                    val r = size.minDimension * 0.36f
                    drawArc(
                        color = iconTint,
                        startAngle = -55f,
                        sweepAngle = 280f,
                        useCenter = false,
                        topLeft = Offset(c.x - r, c.y - r),
                        size = Size(r * 2f, r * 2f),
                        style = Stroke(width = 1.8f, cap = StrokeCap.Round)
                    )
                    // Arrowhead on reset arc
                    val tip = Path().apply {
                        moveTo(c.x - r * 0.2f, c.y - r - 2.4f)
                        lineTo(c.x + r * 0.45f, c.y - r - 0.5f)
                        lineTo(c.x - r * 0.1f, c.y - r + 2.5f)
                        close()
                    }
                    drawPath(tip, color = iconTint)
                }
            }
        }

        Spacer(modifier = Modifier.width(2.dp))

        // Steering Center Indicator Track + Spherical White Dot
        Canvas(
            modifier = Modifier
                .weight(1f)
                .height(14.dp)
                .padding(end = 6.dp)
        ) {
            val w = size.width
            val cy = size.height / 2f
            // Recessed groove
            drawRoundRect(
                color = Color(0xFF0A0B0D),
                topLeft = Offset(0f, cy - 2.5f),
                size = Size(w, 5f),
                cornerRadius = CornerRadius(2.5f, 2.5f)
            )
            drawRoundRect(
                color = Color(0xFF282C35),
                topLeft = Offset(0f, cy - 2.5f),
                size = Size(w, 5f),
                cornerRadius = CornerRadius(2.5f, 2.5f),
                style = Stroke(width = 1f)
            )
            // Subtle center tick
            drawLine(
                color = Color(0xFF3E4452),
                start = Offset(w / 2f, cy - 4.5f),
                end = Offset(w / 2f, cy + 4.5f),
                strokeWidth = 1f
            )
            // Live white spherical indicator dot
            val dotX = (4f + (w - 8f) * dotFrac).coerceIn(4f, w - 4f)
            drawCircle(
                color = Color.White,
                radius = 4.2f,
                center = Offset(dotX, cy)
            )
        }
    }
}
