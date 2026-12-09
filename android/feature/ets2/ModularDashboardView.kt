package com.apexdrive.feature.ets2

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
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
    var showAddWidgetPicker by remember { mutableStateOf(false) }
    var catalogTemplates by remember { mutableStateOf(ApexDashTemplates.all) }
    var catalogLoading by remember { mutableStateOf(false) }
    var catalogError by remember { mutableStateOf(false) }
    var snapGuidesX by remember { mutableStateOf<List<Float>>(emptyList()) }
    var snapGuidesY by remember { mutableStateOf<List<Float>>(emptyList()) }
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
        // Top Modular Studio & Preset Toolbar: scrollable presets with right fade + pinned Share/Edit
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp)
        ) {
            Box(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(end = 18.dp)
                ) {
                    ApexDashTemplates.all.forEach { tpl ->
                        val chipLabel = when (tpl.id) {
                            "modern-digital-cockpit" -> "Digital Cockpit"
                            "classic-dual-dial" -> "Dual Analog"
                            "full-cab-button-box" -> "24 Quick Keys"
                            else -> tpl.name
                        }
                        ToolbarChip(
                            text = chipLabel,
                            active = profile.id == tpl.id,
                            onClick = {
                                layoutStore.loadTemplate(tpl)
                                selectedWidgetId = null
                            }
                        )
                    }
                    ToolbarChip("Cloud", showCatalogDialog) {
                        showCatalogDialog = true
                        catalogLoading = true
                        catalogError = false
                        scope.launch {
                            val fetched = runCatching { CloudDashClient.fetchCatalog() }.getOrNull()
                            if (fetched == null) {
                                catalogError = true
                                catalogTemplates = ApexDashTemplates.all
                            } else {
                                catalogError = fetched.isEmpty()
                                catalogTemplates = if (fetched.isNotEmpty()) fetched else ApexDashTemplates.all
                            }
                            catalogLoading = false
                        }
                    }
                    profile.pages.forEachIndexed { idx, pg ->
                        ToolbarChip(pg.name, idx == activePageIndex) {
                            activePageIndex = idx
                            selectedWidgetId = null
                        }
                    }
                }
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .width(24.dp)
                        .height(30.dp)
                        .background(
                            Brush.horizontalGradient(
                                listOf(Color.Transparent, ApexPalette.MatteGridBg)
                            )
                        )
                )
            }
            ToolbarChip(if (editMode) "Done" else "Edit", editMode) {
                editMode = !editMode
                selectedWidgetId = null
                showAddWidgetPicker = false
            }
            ToolbarChip("Share", showShareDialog) { showShareDialog = true }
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
            val maxX = currentPage.widgets.maxOfOrNull { it.x + it.w } ?: 740f
            val maxY = currentPage.widgets.maxOfOrNull { it.y + it.h } ?: 380f
            val canvasRefW = maxOf(680f, maxX + 12f).dp
            val canvasRefH = maxOf(360f, maxY + 12f).dp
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
                        // Reserved pedal/steering edge guard zones
                        val reservedW = 44f * s
                        drawRect(
                            color = Color(0x1AFF9E2C),
                            topLeft = Offset(0f, 0f),
                            size = androidx.compose.ui.geometry.Size(reservedW, size.height)
                        )
                        drawRect(
                            color = Color(0x1AFF9E2C),
                            topLeft = Offset(size.width - reservedW, 0f),
                            size = androidx.compose.ui.geometry.Size(reservedW, size.height)
                        )
                        // Active sibling alignment snap guides
                        snapGuidesX.forEach { gxRef ->
                            val px = gxRef.dp.toPx() * s
                            drawLine(ApexPalette.CyanTelemetry.copy(alpha = 0.85f), Offset(px, 0f), Offset(px, size.height), strokeWidth = 1.4.dp.toPx())
                        }
                        snapGuidesY.forEach { gyRef ->
                            val py = gyRef.dp.toPx() * s
                            drawLine(ApexPalette.CyanTelemetry.copy(alpha = 0.85f), Offset(0f, py), Offset(size.width, py), strokeWidth = 1.4.dp.toPx())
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
                                                onDragEnd = {
                                                    snapGuidesX = emptyList()
                                                    snapGuidesY = emptyList()
                                                },
                                                onDragCancel = {
                                                    snapGuidesX = emptyList()
                                                    snapGuidesY = emptyList()
                                                },
                                                onDrag = { change, dragAmount ->
                                                    change.consume()
                                                    val dxDp = with(density) { dragAmount.x.toDp().value / s }
                                                    val dyDp = with(density) { dragAmount.y.toDp().value / s }
                                                    val pageNow = layoutStore.profile.pages.getOrNull(activePageIndex)
                                                    val latest = pageNow?.widgets?.find { it.id == w.id } ?: w
                                                    val grid = profile.gridSize.coerceAtLeast(8).toFloat()
                                                    var targetX = kotlin.math.round((latest.x + dxDp) / grid) * grid
                                                    var targetY = kotlin.math.round((latest.y + dyDp) / grid) * grid
                                                    val guidesX = mutableListOf<Float>()
                                                    val guidesY = mutableListOf<Float>()
                                                    pageNow?.widgets?.filter { it.id != w.id }?.forEach { sib ->
                                                        if (kotlin.math.abs(targetX - sib.x) <= 10f) {
                                                            targetX = sib.x
                                                            guidesX += sib.x
                                                        }
                                                        if (kotlin.math.abs(targetY - sib.y) <= 10f) {
                                                            targetY = sib.y
                                                            guidesY += sib.y
                                                        }
                                                    }
                                                    snapGuidesX = guidesX
                                                    snapGuidesY = guidesY
                                                    layoutStore.moveOrResizeWidget(
                                                        activePageIndex,
                                                        w.id,
                                                        targetX.coerceAtLeast(0f),
                                                        targetY.coerceAtLeast(0f)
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
                        if (isSelected) {
                            // Corner drag/resize handle
                            Box(
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .size(16.dp)
                                    .clip(RoundedCornerShape(topStart = 4.dp, bottomEnd = 6.dp))
                                    .background(ApexPalette.CyanTelemetry)
                                    .pointerInput(w.id, s) {
                                        detectDragGestures { change, dragAmount ->
                                            change.consume()
                                            val dxDp = with(density) { dragAmount.x.toDp().value / s }
                                            val dyDp = with(density) { dragAmount.y.toDp().value / s }
                                            val latest = layoutStore.profile.pages.getOrNull(activePageIndex)
                                                ?.widgets?.find { it.id == w.id } ?: w
                                            layoutStore.moveOrResizeWidget(
                                                activePageIndex,
                                                w.id,
                                                latest.x,
                                                latest.y,
                                                (latest.w + dxDp).coerceAtLeast(48f),
                                                (latest.h + dyDp).coerceAtLeast(36f)
                                            )
                                        }
                                    }
                            )
                        }
                    }
                }
            }
        }

        // Docked compact Edit Mode action bar (Add Widget, Delete, Undo, Reset, Share, Done Edit)
        if (editMode) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxWidth().padding(top = 6.dp)) {
                if (showAddWidgetPicker) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
                    ) {
                        Text("Add:", color = ApexPalette.CyanTelemetry, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                        listOf(
                            "digital-tile" to "Digital Tile",
                            "analog-dial" to "Analog Dial",
                            "telltale-bar" to "Telltales",
                            "trip-job-nav" to "Job / Route",
                            "gear-drivetrain" to "Gear",
                            "rpm-led-bar" to "RPM LEDs",
                            "button-switch" to "Cab Button",
                            "fuel-range" to "Fuel Range",
                            "adblue" to "AdBlue",
                            "truck-wear" to "Truck Wear"
                        ).forEach { (typeId, label) ->
                            ToolbarChip(label, false) {
                                val newId = "w_${System.currentTimeMillis()}"
                                val resolvedType = when (typeId) {
                                    "fuel-range", "adblue", "truck-wear" -> "digital-tile"
                                    else -> typeId
                                }
                                val defaultCfg = when (typeId) {
                                    "analog-dial" -> mapOf("title" to "SPEED", "binding" to "speedMps", "max" to "140")
                                    "digital-tile" -> mapOf("title" to "FUEL", "binding" to "fuelLiters")
                                    "fuel-range" -> mapOf("title" to "RANGE", "binding" to "fuelRangeM")
                                    "adblue" -> mapOf("title" to "ADBLUE", "binding" to "adBlueLiters")
                                    "truck-wear" -> mapOf("title" to "TRUCK WEAR", "binding" to "truckWearMaxPct")
                                    "button-switch" -> mapOf("actionId" to "light_mode", "label" to "LIGHTS", "icon" to "light_mode")
                                    else -> emptyMap()
                                }
                                layoutStore.addWidget(
                                    activePageIndex,
                                    DashWidgetInstance(
                                        id = newId,
                                        type = resolvedType,
                                        x = 48f,
                                        y = 32f,
                                        w = if (resolvedType == "telltale-bar" || resolvedType == "rpm-led-bar") 320f else 144f,
                                        h = if (resolvedType == "telltale-bar" || resolvedType == "rpm-led-bar") 48f else 96f,
                                        z = (currentPage.widgets.maxOfOrNull { it.z } ?: 0) + 1,
                                        config = defaultCfg
                                    )
                                )
                                selectedWidgetId = newId
                                showAddWidgetPicker = false
                            }
                        }
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
                ) {
                    ToolbarChip("+ Add Widget", showAddWidgetPicker) { showAddWidgetPicker = !showAddWidgetPicker }
                    ToolbarChip("Delete", false) {
                        selectedWidgetId?.let { id ->
                            layoutStore.removeWidget(activePageIndex, id)
                            selectedWidgetId = null
                        }
                    }
                    ToolbarChip("Undo", false) { layoutStore.undo() }
                    ToolbarChip("Reset", false) { layoutStore.resetPage(activePageIndex) }
                    ToolbarChip("Share", showShareDialog) { showShareDialog = true }
                    ToolbarChip("Done Edit", true) {
                        editMode = false
                        selectedWidgetId = null
                        showAddWidgetPicker = false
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
                        listOf(
                            "speedMps", "rpm", "airPressureKpa", "waterTempK", "fuelLiters",
                            "fuelRangeM", "adBlueLiters", "fuelAvgConsumptionLPerKm",
                            "batteryVoltage", "truckWearMaxPct", "trailerWearPct", "turboBoost"
                        ).forEach { key ->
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
                    .fillMaxWidth(0.84f)
                    .clip(RoundedCornerShape(12.dp))
                    .background(ApexPalette.SlateSurface)
                    .border(1.dp, ApexPalette.BrushedBezel, RoundedCornerShape(12.dp))
                    .padding(14.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("SIM Dash Preset Catalog", color = ApexPalette.CyanTelemetry, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    IconButton(onClick = { showCatalogDialog = false }, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close Catalog", tint = ApexPalette.TextSecondary, modifier = Modifier.size(18.dp))
                    }
                }
                if (catalogLoading) {
                    Text("Syncing cloud templates...", color = ApexPalette.TextSecondary, fontSize = 11.sp)
                } else if (catalogError) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Cloud sync unavailable — showing local presets.", color = ApexPalette.AmberGlow, fontSize = 10.sp)
                        ToolbarChip("Retry", false) {
                            catalogLoading = true
                            catalogError = false
                            scope.launch {
                                val fetched = runCatching { CloudDashClient.fetchCatalog() }.getOrNull()
                                catalogError = fetched.isNullOrEmpty()
                                if (!fetched.isNullOrEmpty()) catalogTemplates = fetched
                                catalogLoading = false
                            }
                        }
                    }
                }
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    items(catalogTemplates, key = { it.id }) { tpl ->
                        val pCount = tpl.pages.size
                        val pageLabel = if (pCount == 1) "1 page" else "$pCount pages"
                        val wCount = tpl.pages.sumOf { it.widgets.size }
                        Box(
                            modifier = Modifier
                                .width(188.dp)
                                .height(116.dp)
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
                                .padding(12.dp)
                        ) {
                            Column(verticalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxSize()) {
                                Text(tpl.name, color = ApexPalette.TextPrimary, fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 2)
                                Text(
                                    "$pageLabel • $wCount widgets",
                                    color = ApexPalette.TextSecondary,
                                    fontSize = 9.sp
                                )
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
