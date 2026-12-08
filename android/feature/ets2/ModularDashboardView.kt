package com.apexdrive.feature.ets2

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.apexdrive.R
import com.apexdrive.core.haptics.HapticFeedbackController
import com.apexdrive.core.model.*
import com.apexdrive.core.transport.Ets2TelemetryClient
import com.apexdrive.core.transport.Ets2TelemetryState
import com.apexdrive.core.ui.ApexPalette
import kotlinx.coroutines.launch

@Composable
fun ModularDashboardView(
    layoutStore: ApexDashLayoutStore,
    telemetry: Ets2TelemetryState,
    pendingButtons: Set<String>,
    units: UnitPreferences,
    telemetryClient: Ets2TelemetryClient,
    haptics: HapticFeedbackController,
    onBannerMessage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val scope = rememberCoroutineScope()
    val profile by layoutStore.profileFlow.collectAsState()
    var activePageIndex by remember { mutableIntStateOf(0) }
    var editMode by remember { mutableStateOf(false) }
    var selectedWidgetId by remember { mutableStateOf<String?>(null) }
    var showShareDialog by remember { mutableStateOf(false) }
    var showCatalogDialog by remember { mutableStateOf(false) }
    var catalogTemplates by remember { mutableStateOf(ApexDashTemplates.all) }
    var catalogLoading by remember { mutableStateOf(false) }
    val density = LocalDensity.current

    val currentPage = profile.pages.getOrElse(activePageIndex) {
        profile.pages.firstOrNull() ?: ApexDashPage(id = "p0", name = "Main", widgets = emptyList())
    }
    if (activePageIndex >= profile.pages.size && profile.pages.isNotEmpty()) {
        activePageIndex = 0
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(ApexPalette.MatteGridBg)
            .padding(horizontal = 8.dp, vertical = 6.dp)
    ) {
        // Top Modular Studio & Preset Toolbar (single horizontal scroll row, never wraps weirdly)
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(bottom = 6.dp)
        ) {
            ApexDashTemplates.all.forEach { tpl ->
                ToolbarChip(
                    text = tpl.name,
                    active = profile.id == tpl.id,
                    onClick = {
                        layoutStore.loadTemplate(tpl)
                        selectedWidgetId = null
                    }
                )
            }
            ToolbarChip("Cloud Presets", showCatalogDialog) {
                showCatalogDialog = true
                catalogLoading = true
                scope.launch {
                    catalogTemplates = CloudDashClient.fetchCatalog()
                    catalogLoading = false
                }
            }
            Spacer(Modifier.width(4.dp))
            profile.pages.forEachIndexed { idx, pg ->
                ToolbarChip(pg.name, idx == activePageIndex) {
                    activePageIndex = idx
                    selectedWidgetId = null
                }
            }
            ToolbarChip(if (editMode) "Done Edit" else "Edit Layout", editMode) {
                editMode = !editMode
                selectedWidgetId = null
            }
            if (editMode) {
                ToolbarChip("Undo", false) { layoutStore.undo() }
                ToolbarChip("Reset Page", false) { layoutStore.resetPage(activePageIndex) }
            }
            ToolbarChip(".apexdash / Share", showShareDialog) { showShareDialog = true }
        }

        // Responsive proportional canvas: automatically fits 820x369dp / 760x350dp with ZERO edge clipping
        BoxWithConstraints(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(ApexPalette.DeepCharcoal)
                .border(
                    width = 1.dp,
                    color = if (editMode) ApexPalette.CyanTelemetry else ApexPalette.BrushedBezel,
                    shape = RoundedCornerShape(10.dp)
                )
        ) {
            val maxX = currentPage.widgets.maxOfOrNull { it.x + it.w } ?: 944f
            val maxY = currentPage.widgets.maxOfOrNull { it.y + it.h } ?: 404f
            val canvasRefW = maxOf(740f, maxX + 16f).dp
            val canvasRefH = maxOf(420f, maxY + 16f).dp
            val s = minOf(maxWidth / canvasRefW, maxHeight / canvasRefH).coerceIn(0.35f, 1.5f)
            val scaledW = canvasRefW * s
            val scaledH = canvasRefH * s

            Box(
                modifier = Modifier
                    .size(width = scaledW, height = scaledH)
                    .clickable(enabled = editMode) { selectedWidgetId = null }
            ) {
                when (currentPage.backgroundTexture) {
                    "custom-image" -> Image(
                        painter = painterResource(id = R.drawable.cockpit_hero),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        alpha = 0.24f,
                        modifier = Modifier.fillMaxSize()
                    )
                    else -> Unit
                }

                if (editMode) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val gridStep = profile.gridSize.coerceAtLeast(8).dp.toPx() * s
                        var gx = 0f
                        while (gx <= size.width) {
                            drawLine(Color(0x18FFFFFF), Offset(gx, 0f), Offset(gx, size.height), strokeWidth = 0.8.dp.toPx())
                            gx += gridStep
                        }
                        var gy = 0f
                        while (gy <= size.height) {
                            drawLine(Color(0x18FFFFFF), Offset(0f, gy), Offset(size.width, gy), strokeWidth = 0.8.dp.toPx())
                            gy += gridStep
                        }
                    }
                }

                currentPage.widgets.sortedBy { it.z }.forEach { w ->
                    val isSelected = editMode && w.id == selectedWidgetId
                    Box(
                        modifier = Modifier
                            .offset(x = (w.x * s).dp, y = (w.y * s).dp)
                            .size(width = (w.w * s).dp, height = (w.h * s).dp)
                            .zIndex(w.z.toFloat())
                            .then(
                                if (editMode) {
                                    Modifier
                                        .border(
                                            width = if (isSelected) 2.dp else 1.dp,
                                            color = if (isSelected) ApexPalette.CyanTelemetry else ApexPalette.BrushedBezel,
                                            shape = RoundedCornerShape(8.dp)
                                        )
                                        .clickable { selectedWidgetId = w.id }
                                        .pointerInput(w.id, s) {
                                            detectDragGestures(
                                                onDragStart = { selectedWidgetId = w.id },
                                                onDrag = { change, dragAmount ->
                                                    change.consume()
                                                    val dxDp = with(density) { dragAmount.x.toDp().value / s }
                                                    val dyDp = with(density) { dragAmount.y.toDp().value / s }
                                                    val latest = layoutStore.profile.pages.getOrNull(activePageIndex)
                                                        ?.widgets?.find { it.id == w.id } ?: w
                                                    layoutStore.moveOrResizeWidget(
                                                        activePageIndex,
                                                        w.id,
                                                        latest.x + dxDp,
                                                        latest.y + dyDp
                                                    )
                                                }
                                            )
                                        }
                                } else {
                                    Modifier
                                }
                            )
                    ) {
                        RenderModularWidget(
                            w = w,
                            telemetry = telemetry,
                            pendingButtons = pendingButtons,
                            units = units,
                            telemetryClient = telemetryClient,
                            haptics = haptics,
                            onBannerMessage = onBannerMessage
                        )
                    }
                }
            }
        }

        // Inspector strip when a widget is selected in Edit Mode
        if (editMode && selectedWidgetId != null) {
            val selected = currentPage.widgets.find { it.id == selectedWidgetId }
            if (selected != null) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(top = 6.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(ApexPalette.SlateSurface)
                        .border(1.dp, ApexPalette.BrushedBezel, RoundedCornerShape(8.dp))
                        .padding(horizontal = 8.dp, vertical = 5.dp)
                ) {
                    Text("${selected.type}:", color = ApexPalette.CyanTelemetry, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    ToolbarChip("W+", false) { layoutStore.moveOrResizeWidget(activePageIndex, selected.id, selected.x, selected.y, selected.w + 24f, selected.h) }
                    ToolbarChip("W-", false) { layoutStore.moveOrResizeWidget(activePageIndex, selected.id, selected.x, selected.y, selected.w - 24f, selected.h) }
                    ToolbarChip("H+", false) { layoutStore.moveOrResizeWidget(activePageIndex, selected.id, selected.x, selected.y, selected.w, selected.h + 24f) }
                    ToolbarChip("H-", false) { layoutStore.moveOrResizeWidget(activePageIndex, selected.id, selected.x, selected.y, selected.w, selected.h - 24f) }
                    ToolbarChip("Front", false) { layoutStore.updateWidgetStyleAndConfig(activePageIndex, selected.id, zDelta = 1) }
                    ToolbarChip("Delete", false) {
                        layoutStore.removeWidget(activePageIndex, selected.id)
                        selectedWidgetId = null
                    }
                    if (selected.type == "button-switch") {
                        Text("Action:", color = ApexPalette.TextSecondary, fontSize = 9.sp)
                        Ets2KeymapCatalog.actions.forEach { act ->
                            ToolbarChip(act.label, selected.config["actionId"] == act.actionId) {
                                val nextCfg = selected.config.toMutableMap().apply {
                                    put("actionId", act.actionId)
                                    put("label", act.label)
                                    put("icon", act.actionId)
                                }
                                layoutStore.updateWidgetStyleAndConfig(activePageIndex, selected.id, config = nextCfg)
                            }
                        }
                    } else if (selected.type == "analog-dial" || selected.type == "digital-tile") {
                        Text("Channel:", color = ApexPalette.TextSecondary, fontSize = 9.sp)
                        listOf("speedMps", "rpm", "airPressureKpa", "waterTempK", "fuelLiters", "fuelAvgConsumptionLPerKm", "batteryVoltage", "turboBoost").forEach { key ->
                            ToolbarChip(key, selected.config["binding"] == key) {
                                val nextCfg = selected.config.toMutableMap().apply { put("binding", key) }
                                layoutStore.updateWidgetStyleAndConfig(activePageIndex, selected.id, config = nextCfg)
                            }
                        }
                    }
                }
            }
        }
    }

    // Cloud Catalog Modal
    if (showCatalogDialog) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.fillMaxSize().background(Color(0xCC06080C)).padding(16.dp)
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth(0.76f)
                    .clip(RoundedCornerShape(12.dp))
                    .background(ApexPalette.SlateSurface)
                    .border(1.dp, ApexPalette.BrushedBezel, RoundedCornerShape(12.dp))
                    .padding(14.dp)
            ) {
                Text("SIM Dash Preset Catalog", color = ApexPalette.CyanTelemetry, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                if (catalogLoading) {
                    Text("Syncing cloud templates...", color = ApexPalette.TextSecondary, fontSize = 11.sp)
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.horizontalScroll(rememberScrollState())
                ) {
                    catalogTemplates.forEach { tpl ->
                        Box(
                            modifier = Modifier
                                .width(176.dp)
                                .clip(RoundedCornerShape(9.dp))
                                .background(ApexPalette.MatteGridBg)
                                .border(
                                    width = 1.dp,
                                    color = if (profile.id == tpl.id) ApexPalette.AmberGlow else ApexPalette.BrushedBezel,
                                    shape = RoundedCornerShape(9.dp)
                                )
                                .clickable {
                                    layoutStore.loadTemplate(tpl)
                                    showCatalogDialog = false
                                    onBannerMessage("Applied preset: ${tpl.name}")
                                }
                                .padding(10.dp)
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(tpl.name, color = ApexPalette.TextPrimary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                Text(
                                    "${tpl.pages.size} pages • ${tpl.pages.sumOf { it.widgets.size }} widgets",
                                    color = ApexPalette.TextSecondary,
                                    fontSize = 9.sp
                                )
                            }
                        }
                    }
                }
                ToolbarChip("Close", false) { showShareDialog = false; showCatalogDialog = false }
            }
        }
    }

    if (showShareDialog) {
        val clipboard = LocalClipboardManager.current
        var jsonText by remember { mutableStateOf(ApexDashValidator.toJson(profile)) }
        var msg by remember { mutableStateOf("") }
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.fillMaxSize().background(Color(0xCC06080C)).padding(16.dp)
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth(0.84f)
                    .clip(RoundedCornerShape(12.dp))
                    .background(ApexPalette.SlateSurface)
                    .border(1.dp, ApexPalette.BrushedBezel, RoundedCornerShape(12.dp))
                    .padding(12.dp)
            ) {
                Text(".apexdash JSON Export / Cloud Share", color = ApexPalette.CyanTelemetry, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                OutlinedTextField(
                    value = jsonText,
                    onValueChange = { jsonText = it },
                    modifier = Modifier.fillMaxWidth().height(124.dp)
                )
                if (msg.isNotEmpty()) Text(msg, color = ApexPalette.AmberGlow, fontSize = 11.sp)
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.horizontalScroll(rememberScrollState())
                ) {
                    ToolbarChip("Copy JSON", true) {
                        clipboard.setText(AnnotatedString(ApexDashValidator.toJson(profile)))
                        msg = "Copied .apexdash JSON to clipboard"
                    }
                    ToolbarChip("Share Link", false) {
                        msg = "Uploading..."
                        scope.launch {
                            val shareUrl = CloudDashClient.shareProfile(profile)
                            if (shareUrl != null) {
                                clipboard.setText(AnnotatedString(shareUrl))
                                msg = "Copied share URL: $shareUrl"
                            } else {
                                msg = "Cloud upload unavailable offline — JSON copy works anytime"
                            }
                        }
                    }
                    ToolbarChip("Import JSON", true) {
                        val res = layoutStore.importJson(jsonText)
                        if (res.ok) {
                            msg = "Imported cleanly"
                            showShareDialog = false
                        } else {
                            msg = "Invalid: ${res.errors.joinToString("; ")}"
                        }
                    }
                    ToolbarChip("Close", false) { showShareDialog = false }
                }
            }
        }
    }
}

@Composable
private fun RenderModularWidget(
    w: DashWidgetInstance,
    telemetry: Ets2TelemetryState,
    pendingButtons: Set<String>,
    units: UnitPreferences,
    telemetryClient: Ets2TelemetryClient,
    haptics: HapticFeedbackController,
    onBannerMessage: (String) -> Unit
) {
    val accent = parseHexColor(w.style.accentColor, ApexPalette.CyanTelemetry)
    val needle = parseHexColor(w.style.needleColor, ApexPalette.RedAlert)
    when (w.type) {
        "analog-dial" -> AnalogDialWidget(
            title = w.config["title"] ?: "DIAL",
            binding = w.config["binding"] ?: "speedMps",
            telemetry = telemetry,
            units = units,
            minVal = w.config["min"]?.toFloatOrNull() ?: 0f,
            maxVal = w.config["max"]?.toFloatOrNull() ?: 140f,
            needleColor = needle,
            accentColor = accent,
            warnThreshold = w.config["warnThreshold"]?.toFloatOrNull(),
            warnBelow = w.config["warnDirection"] == "below",
            modifier = Modifier.fillMaxSize()
        )
        "digital-tile" -> DigitalTileWidget(
            title = w.config["title"] ?: "VALUE",
            binding = w.config["binding"] ?: "speedMps",
            telemetry = telemetry,
            units = units,
            minMax = telemetryClient.getMinMax(w.config["binding"] ?: "speedMps"),
            accentColor = accent,
            warnThreshold = w.config["warnThreshold"]?.toFloatOrNull(),
            warnBelow = w.config["warnDirection"] == "below",
            modifier = Modifier.fillMaxSize()
        )
        "rpm-led-bar" -> RpmLedBarWidget(
            telemetry = telemetry,
            ledCount = w.config["ledCount"]?.toIntOrNull() ?: 16,
            direction = w.config["direction"] ?: "ltr",
            modifier = Modifier.fillMaxSize()
        )
        "gear-drivetrain" -> GearDrivetrainWidget(telemetry = telemetry, modifier = Modifier.fillMaxSize())
        "telltale-bar" -> TelltaleBarWidget(telemetry = telemetry, modifier = Modifier.fillMaxSize())
        "trip-job-nav" -> TripJobNavWidget(telemetry = telemetry, units = units, modifier = Modifier.fillMaxSize())
        "button-switch" -> {
            val actionId = w.config["actionId"] ?: ""
            val def = Ets2KeymapCatalog.byId[actionId]
            if (def != null) {
                Ets2ActionButton(
                    actionDef = def,
                    labelOverride = w.config["label"],
                    iconOverride = w.config["icon"],
                    telemetry = telemetry,
                    isPending = actionId in pendingButtons,
                    telemetryClient = telemetryClient,
                    haptics = haptics,
                    onBlockedFeedback = onBannerMessage,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
    }
}

@Composable
private fun ToolbarChip(text: String, active: Boolean, onClick: () -> Unit) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .height(30.dp)
            .clip(RoundedCornerShape(7.dp))
            .background(if (active) ApexPalette.AmberGlow.copy(alpha = 0.22f) else ApexPalette.SlateSurface)
            .border(1.dp, if (active) ApexPalette.AmberGlow else ApexPalette.BrushedBezel, RoundedCornerShape(7.dp))
            .clickable { onClick() }
            .padding(horizontal = 10.dp)
    ) {
        Text(
            text = text,
            color = if (active) ApexPalette.AmberGlow else ApexPalette.TextSecondary,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1
        )
    }
}
