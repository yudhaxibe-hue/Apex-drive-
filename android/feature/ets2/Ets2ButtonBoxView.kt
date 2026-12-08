package com.apexdrive.feature.ets2

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apexdrive.core.haptics.HapticFeedbackController
import com.apexdrive.core.model.Ets2ButtonGroup
import com.apexdrive.core.model.Ets2KeymapCatalog
import com.apexdrive.core.transport.Ets2TelemetryClient
import com.apexdrive.core.transport.Ets2TelemetryState

@Composable
fun Ets2ButtonBoxView(
    telemetry: Ets2TelemetryState,
    pendingButtons: Set<String>,
    telemetryClient: Ets2TelemetryClient,
    haptics: HapticFeedbackController,
    onBannerMessage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val scroll = rememberScrollState()
    Column(
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFF0D1016))
            .verticalScroll(scroll)
            .padding(10.dp)
    ) {
        Ets2ButtonGroup.entries.forEach { group ->
            val groupActions = remember(group) { Ets2KeymapCatalog.actions.filter { it.group == group } }
            Text(
                text = group.title.uppercase(),
                color = Color(0xFF7E8B9B),
                fontSize = 10.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = 0.8.sp
            )
            // Responsive 6-column landscape rows of >=64dp tactile switches
            groupActions.chunked(6).forEach { rowItems ->
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    rowItems.forEach { def ->
                        Ets2ActionButton(
                            actionDef = def,
                            telemetry = telemetry,
                            isPending = def.actionId in pendingButtons,
                            telemetryClient = telemetryClient,
                            haptics = haptics,
                            onBlockedFeedback = onBannerMessage,
                            modifier = Modifier.weight(1f).height(70.dp)
                        )
                    }
                    repeat(6 - rowItems.size) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    }
}
