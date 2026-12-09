package com.apexdrive.feature.ets2

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apexdrive.core.haptics.HapticFeedbackController
import com.apexdrive.core.model.Ets2ButtonGroup
import com.apexdrive.core.model.Ets2KeymapCatalog
import com.apexdrive.core.transport.Ets2TelemetryClient
import com.apexdrive.core.transport.Ets2TelemetryState
import com.apexdrive.core.ui.ApexPalette

@Composable
fun Ets2ButtonBoxView(
    telemetry: Ets2TelemetryState,
    pendingButtons: Set<String>,
    telemetryClient: Ets2TelemetryClient,
    haptics: HapticFeedbackController,
    onBlockedFeedback: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var selectedGroup by remember { mutableStateOf<Ets2ButtonGroup?>(null) }
    var searchQuery by remember { mutableStateOf("") }

    val filteredActions = remember(selectedGroup, searchQuery) {
        val q = searchQuery.trim().lowercase()
        Ets2KeymapCatalog.actions.filter { def ->
            val groupMatch = selectedGroup == null || def.group == selectedGroup
            val queryMatch = q.isEmpty() ||
                def.label.lowercase().contains(q) ||
                def.actionId.lowercase().contains(q) ||
                def.hint.lowercase().contains(q)
            groupMatch && queryMatch
        }
    }

    Column(
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = modifier
            .fillMaxSize()
            .background(ApexPalette.MatteGridBg)
            .padding(horizontal = 10.dp, vertical = 6.dp)
    ) {
        // Compact Category Filter + Search Bar Row (single-row scrollable tabs + compact search input)
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                modifier = Modifier
                    .weight(1f)
                    .horizontalScroll(rememberScrollState())
            ) {
                CabFilterChip(label = "All (${Ets2KeymapCatalog.actions.size})", selected = selectedGroup == null) {
                    selectedGroup = null
                }
                Ets2ButtonGroup.entries.forEach { grp ->
                    val shortTitle = when (grp) {
                        Ets2ButtonGroup.ENGINE -> "Engine"
                        Ets2ButtonGroup.LIGHTS -> "Lights"
                        Ets2ButtonGroup.CRUISE -> "Cruise"
                        Ets2ButtonGroup.CABIN -> "Cabin"
                        Ets2ButtonGroup.HUD -> "Advisor & Cam"
                    }
                    CabFilterChip(label = shortTitle, selected = selectedGroup == grp) {
                        selectedGroup = if (selectedGroup == grp) null else grp
                    }
                }
            }

            // Compact Search Field
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .width(154.dp)
                    .height(30.dp)
                    .clip(RoundedCornerShape(7.dp))
                    .background(ApexPalette.SlateSurface)
                    .border(1.dp, ApexPalette.BrushedBezel, RoundedCornerShape(7.dp))
                    .padding(horizontal = 8.dp)
            ) {
                Icon(Icons.Rounded.Search, contentDescription = null, tint = ApexPalette.TextSecondary, modifier = Modifier.size(14.dp))
                Spacer(Modifier.width(5.dp))
                Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                    if (searchQuery.isEmpty()) {
                        Text("Filter 58 keys...", color = ApexPalette.TextMuted, fontSize = 10.sp, maxLines = 1)
                    }
                    BasicTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        singleLine = true,
                        textStyle = TextStyle(color = ApexPalette.TextPrimary, fontSize = 10.sp),
                        cursorBrush = SolidColor(ApexPalette.AmberGlow),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                if (searchQuery.isNotEmpty()) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Clear",
                        tint = ApexPalette.TextSecondary,
                        modifier = Modifier
                            .size(14.dp)
                            .clickable { searchQuery = "" }
                    )
                }
            }
        }

        // Switchboard Grid: >= 68dp tall tactile switches with bottom padding & scroll fade
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 86.dp),
                contentPadding = PaddingValues(bottom = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(7.dp),
                verticalArrangement = Arrangement.spacedBy(7.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(filteredActions, key = { it.actionId }) { def ->
                    Ets2ActionButton(
                        actionDef = def,
                        telemetry = telemetry,
                        isPending = def.actionId in pendingButtons,
                        telemetryClient = telemetryClient,
                        haptics = haptics,
                        onBlockedFeedback = onBlockedFeedback,
                        modifier = Modifier.fillMaxWidth().height(72.dp)
                    )
                }
            }
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(18.dp)
                    .background(Brush.verticalGradient(listOf(Color.Transparent, ApexPalette.MatteGridBg)))
            )
        }
    }
}

@Composable
private fun CabFilterChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .height(30.dp)
            .clip(RoundedCornerShape(7.dp))
            .background(if (selected) ApexPalette.AmberGlow.copy(alpha = 0.22f) else ApexPalette.SlateSurface)
            .border(
                width = 1.dp,
                color = if (selected) ApexPalette.AmberGlow else ApexPalette.BrushedBezel,
                shape = RoundedCornerShape(7.dp)
            )
            .clickable { onClick() }
            .padding(horizontal = 10.dp)
    ) {
        Text(
            text = label,
            color = if (selected) ApexPalette.AmberGlow else ApexPalette.TextSecondary,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
