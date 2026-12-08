package com.apexdrive.feature.onboarding

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apexdrive.BuildConfig
import com.apexdrive.R
import com.apexdrive.core.steering.ResponseCurveType
import com.apexdrive.core.steering.SteeringInputMode
import com.apexdrive.core.steering.SteeringSettings
import com.apexdrive.core.transport.DiscoveredHost
import com.apexdrive.core.ui.ApexPalette

/**
 * Compact landscape Onboarding Wizard shown on first launch or via Settings -> Replay Setup.
 * Uses European Truck Cab artwork + auto Wi-Fi discovery + QR scan + 180° ETS2 Adapt curve setup.
 */
@Composable
fun OnboardingOverlay(
    initialHost: String,
    discoveredHosts: List<DiscoveredHost>,
    isScanning: Boolean,
    steeringSettings: SteeringSettings,
    onScanNetwork: () -> Unit,
    onLaunchQrScanner: () -> Unit,
    onSelectHostAndSave: (host: String, udpPort: Int, settings: SteeringSettings) -> Unit,
    onCalibrateCenter: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    var step by remember { mutableIntStateOf(0) }
    var hostInput by remember(initialHost) { mutableStateOf(initialHost) }
    var portInput by remember { mutableStateOf("53535") }
    var draftSettings by remember(steeringSettings) { mutableStateOf(steeringSettings) }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xE80A0C10))
            .padding(14.dp)
            .imePadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .fillMaxHeight(0.92f)
                .clip(RoundedCornerShape(16.dp))
                .background(ApexPalette.SlateSurface)
                .border(1.5.dp, ApexPalette.BrushedBezel, RoundedCornerShape(16.dp))
        ) {
            // Left Hero Cab Visual Pane
            Box(
                modifier = Modifier
                    .weight(0.40f)
                    .fillMaxHeight()
            ) {
                Image(
                    painter = painterResource(id = R.drawable.cockpit_hero),
                    contentDescription = "European Truck Cockpit",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                listOf(Color(0x55000000), Color(0xBB0F1116), Color(0xF0121419))
                            )
                        )
                        .padding(14.dp)
                ) {
                    Column(
                        verticalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxSize()
                    ) {
                        Text(
                            "APEXDRIVE v${BuildConfig.VERSION_NAME}",
                            color = ApexPalette.AmberGlow,
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Black
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                "Pro Truck Cockpit",
                                color = Color.White,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Black
                            )
                            Text(
                                "Pair your Windows PC or Mac host, pick Gyro / Touch Wheel / Steer Keys, and enable the 180° ETS2 Adaptive Curve.",
                                color = ApexPalette.TextSecondary,
                                fontSize = 11.sp,
                                lineHeight = 15.sp
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 6.dp)) {
                                repeat(3) { idx ->
                                    Box(
                                        modifier = Modifier
                                            .height(5.dp)
                                            .width(if (idx == step) 22.dp else 10.dp)
                                            .clip(CircleShape)
                                            .background(if (idx <= step) ApexPalette.AmberGlow else ApexPalette.BrushedBezel)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Right Interactive Setup Step Pane
            Column(
                verticalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .weight(0.60f)
                    .fillMaxHeight()
                    .padding(16.dp)
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                ) {
                    when (step) {
                        0 -> {
                            Text("1. Connect Windows or Mac Companion", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                            Text(
                                "Open ApexDrive on your PC or Mac on the same Wi-Fi/hotspot, scan automatically, or scan its QR code.",
                                color = ApexPalette.TextSecondary,
                                fontSize = 11.sp
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    onClick = onScanNetwork,
                                    colors = ButtonDefaults.buttonColors(containerColor = ApexPalette.CyanTelemetry.copy(alpha = 0.22f)),
                                    shape = RoundedCornerShape(8.dp),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                    modifier = Modifier.height(34.dp)
                                ) {
                                    Icon(Icons.Rounded.WifiFind, null, tint = ApexPalette.CyanTelemetry, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(if (isScanning) "Scanning..." else "Scan Hosts", color = ApexPalette.CyanTelemetry, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                }
                                Button(
                                    onClick = onLaunchQrScanner,
                                    colors = ButtonDefaults.buttonColors(containerColor = ApexPalette.AmberGlow.copy(alpha = 0.22f)),
                                    shape = RoundedCornerShape(8.dp),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                    modifier = Modifier.height(34.dp)
                                ) {
                                    Icon(Icons.Rounded.QrCodeScanner, null, tint = ApexPalette.AmberGlow, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Scan QR", color = ApexPalette.AmberGlow, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                }
                            }

                            if (discoveredHosts.isNotEmpty()) {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier.horizontalScroll(rememberScrollState())
                                ) {
                                    discoveredHosts.forEach { host ->
                                        val selected = hostInput == host.bestIp
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(8.dp))
                                                .background(if (selected) ApexPalette.GreenOk.copy(alpha = 0.22f) else ApexPalette.MatteGridBg)
                                                .border(1.dp, if (selected) ApexPalette.GreenOk else ApexPalette.BrushedBezel, RoundedCornerShape(8.dp))
                                                .clickable {
                                                    hostInput = host.bestIp
                                                    portInput = host.udpPort.toString()
                                                }
                                                .padding(horizontal = 10.dp, vertical = 6.dp)
                                        ) {
                                            Text(host.platform.uppercase(), color = ApexPalette.AmberGlow, fontSize = 9.sp, fontWeight = FontWeight.Black)
                                            Text("${host.name} (${host.bestIp})", color = Color.White, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                    }
                                }
                            }

                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedTextField(
                                    value = hostInput,
                                    onValueChange = { hostInput = it },
                                    label = { Text("Companion IPv4", fontSize = 10.sp) },
                                    placeholder = { Text("e.g. 192.168.1.42", fontSize = 10.sp) },
                                    singleLine = true,
                                    modifier = Modifier.weight(2f)
                                )
                                OutlinedTextField(
                                    value = portInput,
                                    onValueChange = { portInput = it.filter { ch -> ch.isDigit() } },
                                    label = { Text("UDP Port", fontSize = 10.sp) },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }

                        1 -> {
                            Text("2. Steering Mode & 180° ETS2 Curve", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                            Text(
                                "Pick ONE mutually exclusive steering source. ETS2 180° Adapt locks phone travel to ±90° and maps 20% turn -> 40% ETS2 angle.",
                                color = ApexPalette.TextSecondary,
                                fontSize = 11.sp
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                listOf(
                                    Triple(SteeringInputMode.GYRO, "Gyro Tilt", "Tilt phone"),
                                    Triple(SteeringInputMode.TOUCH_WHEEL, "Touch Wheel", "Drag rim"),
                                    Triple(SteeringInputMode.STEER_BUTTONS, "Steer Keys", "Left / Right")
                                ).forEach { (mode, title, sub) ->
                                    val selected = draftSettings.inputMode == mode
                                    Column(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(if (selected) ApexPalette.AmberGlow.copy(alpha = 0.2f) else ApexPalette.MatteGridBg)
                                            .border(1.5.dp, if (selected) ApexPalette.AmberGlow else ApexPalette.BrushedBezel, RoundedCornerShape(10.dp))
                                            .clickable { draftSettings = draftSettings.copy(inputMode = mode) }
                                            .padding(10.dp)
                                    ) {
                                        Text(title, color = if (selected) ApexPalette.AmberGlow else Color.White, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold)
                                        Text(sub, color = ApexPalette.TextSecondary, fontSize = 9.sp)
                                    }
                                }
                            }

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(ApexPalette.MatteGridBg)
                                    .border(1.dp, ApexPalette.BrushedBezel, RoundedCornerShape(10.dp))
                                    .padding(10.dp)
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("ETS2 180° Handheld Adapt (±90°, 20% -> 40%)", color = ApexPalette.TextPrimary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                    Text("Boosts early turn response so locked 180° steering feels natural", color = ApexPalette.TextSecondary, fontSize = 9.sp)
                                }
                                Switch(
                                    checked = draftSettings.responseCurve == ResponseCurveType.ETS2_ADAPT,
                                    onCheckedChange = { enabled ->
                                        draftSettings = draftSettings.copy(
                                            responseCurve = if (enabled) ResponseCurveType.ETS2_ADAPT else ResponseCurveType.LINEAR,
                                            maxAngleDegrees = if (enabled) 90f else draftSettings.maxAngleDegrees,
                                            adaptRatioAt20Percent = 0.40f
                                        )
                                    }
                                )
                            }
                        }

                        else -> {
                            Text("3. Calibrate Neutral Angle & Drive", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                            Text(
                                "Hold your phone in a relaxed landscape driving grip and tap Center Wheel. You can switch modes or fine-tune curves anytime in the Menu.",
                                color = ApexPalette.TextSecondary,
                                fontSize = 11.sp
                            )
                            Button(
                                onClick = onCalibrateCenter,
                                colors = ButtonDefaults.buttonColors(containerColor = ApexPalette.GreenOk.copy(alpha = 0.24f)),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.fillMaxWidth().height(42.dp)
                            ) {
                                Icon(Icons.Rounded.MyLocation, null, tint = ApexPalette.GreenOk, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Center Neutral Position Now", color = ApexPalette.GreenOk, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }

                // Bottom Footer Navigation
                Row(
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
                ) {
                    TextButton(onClick = onDismiss) {
                        Text("Skip for Now", color = ApexPalette.TextSecondary, fontSize = 11.sp)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (step > 0) {
                            OutlinedButton(onClick = { step-- }, shape = RoundedCornerShape(8.dp), modifier = Modifier.height(34.dp)) {
                                Text("Back", color = Color.White, fontSize = 11.sp)
                            }
                        }
                        Button(
                            onClick = {
                                if (step < 2) {
                                    step++
                                } else {
                                    onSelectHostAndSave(hostInput.trim(), portInput.toIntOrNull()?.coerceIn(1024, 65535) ?: 53535, draftSettings)
                                    onDismiss()
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = ApexPalette.AmberGlow),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.height(34.dp)
                        ) {
                            Text(if (step < 2) "Next" else "Start Driving", color = ApexPalette.DeepCharcoal, fontSize = 11.sp, fontWeight = FontWeight.Black)
                        }
                    }
                }
            }
        }
    }
}
