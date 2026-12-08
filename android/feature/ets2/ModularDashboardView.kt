package com.apexdrive.feature.ets2

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.apexdrive.core.haptics.HapticFeedbackController
import com.apexdrive.core.model.*
import com.apexdrive.core.transport.Ets2TelemetryClient
import com.apexdrive.core.transport.Ets2TelemetryState
import kotlin.math.roundToInt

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
    var layoutRev by remember { mutableIntStateOf(0) }
    var activePageIndex by remember { mutableIntStateOf(0) }
    var editMode by remember { mutableStateOf(false) }
    var selectedWidgetId by remember { mutableStateOf<String?>(null) }
    var showShareDialog by remember { mutableStateOf(false) }

    val profile = remember(layoutRev) { layoutStore.profile }
    val page = profile.pages.getOrNull(activePageIndex) ?: profile.pages.first()
    val density = LocalDensity.current

    Column(modifier = modifier.fillMaxSize().background(Color(0xFF0B0E14))) {
        // Top Modular Toolbar
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .background(Color(0xFF121620))
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 8.dp, vertical = 5.dp)
        ) {
            ApexDashTemplates.all.forEach { tmpl ->
                ToolbarChip(
                    text = tmpl.name.substringBefore(" ("),
                    active = profile.id == tmpl.id
                ) {
                    layoutStore.loadTemplate(tmpl)
                    activePageIndex = 0
                    selectedWidgetId = null
                    layoutRev++
                }
            }
            Spacer(modifier = Modifier.width(6.dp))
            ToolbarChip(if (editMode) "EDITING" else "RUN MODE", active = editMode) {
                editMode = !editMode
                if (!editMode) selectedWidgetId = null
            }
            if (editMode) {
                ToolbarChip("+ Dial", false) {
                    layoutStore.addWidget(activePageIndex, DashWidgetInstance("w-${System.currentTimeMillis()}", "analog-dial", 32f, 32f, 160f, 160f, config = mapOf("title" to "SPEED", "binding" to "speedMps")))
                    layoutRev++
                }
                ToolbarChip("+ Tile", false) {
                    layoutStore.addWidget(activePageIndex, DashWidgetInstance("w-${System.currentTimeMillis()}", "digital-tile", 32f, 32f, 150f, 90f, config = mapOf("title" to "BATTERY", "binding" to "batteryVoltage")))
                    layoutRev++
                }
                ToolbarChip("+ Switch", false) {
                    layoutStore.addWidget(activePageIndex, DashWidgetInstance("w-${System.currentTimeMillis()}", "button-switch", 32f, 32f, 108f, 70f, config = mapOf("actionId" to "beacon", "label" to "BEACON")))
                    layoutRev++
                }
                ToolbarChip("Undo", layoutStore.canUndo()) {
                    if (layoutStore.undo()) layoutRev++
                }
                ToolbarChip("Redo", layoutStore.canRedo()) {
                    if (layoutStore.redo()) layoutRev++
                }
                ToolbarChip("Reset", false) {
                    layoutStore.resetPage(activePageIndex)
                    selectedWidgetId = null
                    layoutRev++
                }
            }
            ToolbarChip("Import/Export", false) { showShareDialog = true }
        }

        // Main Freeform Canvas + Edit Inspector
        Row(modifier = Modifier.weight(1f).fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .background(if (page.backgroundTexture == "brushed-metal") Color(0xFF181C24) else Color(0xFF0B0E14))
                    .pointerInput(editMode) {
                        detectTapGestures(
                            onLongPress = { editMode = true },
                            onTap = { selectedWidgetId = null }
                        )
                    }
                    .verticalScroll(rememberScrollState())
                    .horizontalScroll(rememberScrollState())
            ) {
                Box(modifier = Modifier.size(width = 760.dp, height = 430.dp)) {
                    page.widgets.sortedBy { it.z }.forEach { w ->
                        var dragX by remember(w.id, layoutRev) { mutableFloatStateOf(w.x) }
                        var dragY by remember(w.id, layoutRev) { mutableFloatStateOf(w.y) }
                        val isSelected = editMode && selectedWidgetId == w.id

                        Box(
                            modifier = Modifier
                                .offset {
                                    with(density) { IntOffset(dragX.dp.roundToPx(), dragY.dp.roundToPx()) }
                                }
                                .size(w.w.dp, w.h.dp)
                                .zIndex(w.z.toFloat())
                                .alpha(w.style.opacity)
                                .then(
                                    if (isSelected) Modifier.border(2.dp, Color(0xFF00E5FF), RoundedCornerShape(10.dp))
                                    else if (editMode) Modifier.border(1.dp, Color(0x4400E5FF), RoundedCornerShape(10.dp))
                                    else Modifier
                                )
                                .then(
                                    if (editMode) {
                                        Modifier.pointerInput(w.id, layoutRev) {
                                            detectDragGestures(
                                                onDragStart = { selectedWidgetId = w.id },
                                                onDragEnd = {
                                                    layoutStore.moveOrResizeWidget(activePageIndex, w.id, dragX, dragY)
                                                    layoutRev++
                                                }
                                            ) { change, dragAmount ->
                                                change.consume()
                                                with(density) {
                                                    dragX = (dragX + dragAmount.x.toDp().value).coerceAtLeast(0f)
                                                    dragY = (dragY + dragAmount.y.toDp().value).coerceAtLeast(0f)
                                                }
                                            }
                                        }
                                    } else Modifier
                                )
                        ) {
                            RenderModularWidget(w, telemetry, pendingButtons, units, telemetryClient, haptics, onBannerMessage)
                        }
                    }
                }
            }

            // Inspector Sidebar when Editing a Widget
            val selected = page.widgets.find { it.id == selectedWidgetId }
            if (editMode && selected != null) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .width(190.dp)
                        .fillMaxHeight()
                        .background(Color(0xFF131720))
                        .border(1.dp, Color(0xFF283040))
                        .verticalScroll(rememberScrollState())
                        .padding(8.dp)
                ) {
                    Text(selected.type.uppercase(), color = Color(0xFF00E5FF), fontSize = 11.sp, fontWeight = FontWeight.Black)
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        ToolbarChip("Front", false) { layoutStore.updateWidgetStyleAndConfig(activePageIndex, selected.id, zDelta = 10); layoutRev++ }
                        ToolbarChip("Back", false) { layoutStore.updateWidgetStyleAndConfig(activePageIndex, selected.id, zDelta = -10); layoutRev++ }
                        ToolbarChip("Del", false) { layoutStore.removeWidget(activePageIndex, selected.id); selectedWidgetId = null; layoutRev++ }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        ToolbarChip("W+", false) { layoutStore.moveOrResizeWidget(activePageIndex, selected.id, selected.x, selected.y, w = selected.w + 24f); layoutRev++ }
                        ToolbarChip("W-", false) { layoutStore.moveOrResizeWidget(activePageIndex, selected.id, selected.x, selected.y, w = selected.w - 24f); layoutRev++ }
                        ToolbarChip("H+", false) { layoutStore.moveOrResizeWidget(activePageIndex, selected.id, selected.x, selected.y, h = selected.h + 16f); layoutRev++ }
                        ToolbarChip("H-", false) { layoutStore.moveOrResizeWidget(activePageIndex, selected.id, selected.x, selected.y, h = selected.h - 16f); layoutRev++ }
                    }
                    if (selected.type == "button-switch") {
                        Text("Action ID:", color = Color(0xFF8A96A8), fontSize = 9.sp)
                        Ets2KeymapCatalog.actions.take(18).forEach { act ->
                            ToolbarChip(act.label, selected.config["actionId"] == act.actionId) {
                                val nextCfg = selected.config.toMutableMap().apply {
                                    put("actionId", act.actionId)
                                    put("label", act.label)
                                    put("icon", act.icon)
                                }
                                layoutStore.updateWidgetStyleAndConfig(activePageIndex, selected.id, config = nextCfg)
                                layoutRev++
                            }
                        }
                    } else if (selected.type == "analog-dial" || selected.type == "digital-tile") {
                        Text("Binding:", color = Color(0xFF8A96A8), fontSize = 9.sp)
                        listOf("speedMps", "rpm", "airPressureKpa", "waterTempK", "fuelLiters", "fuelAvgConsumptionLPerKm", "batteryVoltage", "turboBoost").forEach { key ->
                            ToolbarChip(key, selected.config["binding"] == key) {
                                val nextCfg = selected.config.toMutableMap().apply { put("binding", key) }
                                layoutStore.updateWidgetStyleAndConfig(activePageIndex, selected.id, config = nextCfg)
                                layoutRev++
                            }
                        }
                    }
                }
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
                    .fillMaxWidth(0.85f)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0xFF141822))
                    .border(1.dp, Color(0xFF2D3648), RoundedCornerShape(12.dp))
                    .padding(12.dp)
            ) {
                Text(".apexdash JSON Export / Strict Import", color = Color(0xFF00E5FF), fontSize = 13.sp, fontWeight = FontWeight.Bold)
                OutlinedTextField(
                    value = jsonText,
                    onValueChange = { jsonText = it },
                    modifier = Modifier.fillMaxWidth().height(140.dp)
                )
                if (msg.isNotEmpty()) Text(msg, color = Color(0xFFFFB300), fontSize = 11.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ToolbarChip("Copy Export", true) {
                        clipboard.setText(AnnotatedString(ApexDashValidator.toJson(profile)))
                        msg = "Copied .apexdash JSON to clipboard"
                    }
                    ToolbarChip("Validate & Import", true) {
                        val res = layoutStore.importJson(jsonText)
                        if (res.ok) {
                            layoutRev++
                            msg = "Imported cleanly!"
                            showShareDialog = false
                        } else {
                            msg = "Blocked: ${res.errors.joinToString("; ")}"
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
    val accent = parseHexColor(w.style.accentColor, Color(0xFF00E5FF))
    val needle = parseHexColor(w.style.needleColor, Color(0xFFFF334B))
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
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(if (active) Color(0xFF00E5FF) else Color(0xFF1A202C))
            .border(1.dp, if (active) Color(0xFF33EBFF) else Color(0xFF2E3748), RoundedCornerShape(6.dp))
            .clickable { onClick() }
            .padding(horizontal = 8.dp, vertical = 4.dp)
    ) {
        Text(text, color = if (active) Color(0xFF0A0E14) else Color(0xFFD0D8E5), fontSize = 10.sp, fontWeight = FontWeight.Bold)
    }
}
