package com.apexdrive.feature.controller

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apexdrive.core.model.DPadDirection
import com.apexdrive.core.model.GearPosition
import com.apexdrive.core.model.SecondaryControlsState

/**
 * Secondary cockpit controls matching the user's reference image:
 * - D-Pad (Up, Down, Left, Right)
 * - Gear Selector (P, R, N, D)
 * - E-Brake Lever / Toggle
 * - Headlights & Camera Toggles
 * - Turn Indicators
 */

@Composable
fun DPadControl(
    onDirectionChanged: (DPadDirection) -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(76.dp)
            .clip(CircleShape)
            .background(Color(0xFF1B1E24))
            .border(1.5.dp, Color(0xFF2E3440), CircleShape)
    ) {
        // Up
        Text(
            text = "▲",
            color = Color(0xFFADB5BD),
            fontSize = 14.sp,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 4.dp)
                .clickable { onDirectionChanged(DPadDirection.UP) }
        )
        // Down
        Text(
            text = "▼",
            color = Color(0xFFADB5BD),
            fontSize = 14.sp,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 4.dp)
                .clickable { onDirectionChanged(DPadDirection.DOWN) }
        )
        // Left
        Text(
            text = "◀",
            color = Color(0xFFADB5BD),
            fontSize = 14.sp,
            modifier = Modifier
                .align(Alignment.CenterStart)
                .padding(start = 6.dp)
                .clickable { onDirectionChanged(DPadDirection.LEFT) }
        )
        // Right
        Text(
            text = "▶",
            color = Color(0xFFADB5BD),
            fontSize = 14.sp,
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(end = 6.dp)
                .clickable { onDirectionChanged(DPadDirection.RIGHT) }
        )
        // Center dead dot
        Box(
            modifier = Modifier
                .size(14.dp)
                .clip(CircleShape)
                .background(Color(0xFF14161A))
        )
    }
}

@Composable
fun GearSelector(
    activeGear: GearPosition,
    onGearSelected: (GearPosition) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(Color(0xFF181B21))
            .border(1.dp, Color(0xFF2C313C), RoundedCornerShape(8.dp))
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        val gears = listOf(
            GearPosition.PARK to "P",
            GearPosition.REVERSE to "R",
            GearPosition.NEUTRAL to "N",
            GearPosition.DRIVE to "D"
        )

        gears.forEach { (gear, label) ->
            val isSelected = activeGear == gear
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(28.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(if (isSelected) Color(0xFFFF9100) else Color(0xFF22262E))
                    .border(
                        1.dp,
                        if (isSelected) Color(0xFFFFB74D) else Color(0xFF2E333D),
                        RoundedCornerShape(6.dp)
                    )
                    .clickable { onGearSelected(gear) }
            ) {
                Text(
                    text = label,
                    color = if (isSelected) Color(0xFF0F1115) else Color(0xFF90A4AE),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace
                )
            }
        }
    }
}

@Composable
fun EBrakeControl(
    isEngaged: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(Color(0xFF191C22))
            .border(1.dp, if (isEngaged) Color(0xFFE53935) else Color(0xFF2E3440), RoundedCornerShape(8.dp))
            .clickable { onToggle() }
            .padding(horizontal = 10.dp, vertical = 6.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Status LED
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(if (isEngaged) Color(0xFFE53935) else Color(0xFF00E676))
            )
            Column {
                Text(
                    text = "E-BRAKE",
                    color = Color.White,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = if (isEngaged) "LOCKED" else "RELEASED",
                    color = if (isEngaged) Color(0xFFEF5350) else Color(0xFF81C784),
                    fontSize = 9.sp,
                    fontFamily = FontFamily.Monospace
                )
            }
        }
    }
}

@Composable
fun RoundIconButton(
    iconSymbol: String,
    isActive: Boolean,
    onTapped: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(38.dp)
            .clip(CircleShape)
            .background(Color(0xFF1E222A))
            .border(
                1.dp,
                if (isActive) Color(0xFF00E5FF) else Color(0xFF2F3542),
                CircleShape
            )
            .clickable { onTapped() }
    ) {
        Text(
            text = iconSymbol,
            color = if (isActive) Color(0xFF00E5FF) else Color(0xFFA0AAB8),
            fontSize = 14.sp
        )
    }
}
