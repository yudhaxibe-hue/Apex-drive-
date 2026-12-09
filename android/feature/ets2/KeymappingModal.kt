package com.apexdrive.feature.ets2

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apexdrive.core.model.Ets2KeymapCatalog
import com.apexdrive.core.transport.Ets2TelemetryClient
import com.apexdrive.core.transport.KeymapEntry
import com.apexdrive.core.ui.ApexPalette

@Composable
fun KeymappingModal(
    ets2Client: Ets2TelemetryClient,
    onDismiss: () -> Unit
) {
    val remoteEntries by ets2Client.keymapEntries.collectAsState()
    var search by remember { mutableStateOf("") }
    var selectedGroup by remember { mutableStateOf("ALL") }
    var editingEntry by remember { mutableStateOf<KeymapEntry?>(null) }
    var keyDraft by remember { mutableStateOf("") }

    LaunchedEffect(Unit) {
        ets2Client.requestKeymap()
    }

    val allEntries = remember(remoteEntries) {
        if (remoteEntries.isNotEmpty()) {
            remoteEntries
        } else {
            Ets2KeymapCatalog.actions.map {
                KeymapEntry(it.actionId, it.label, it.group.name, it.hint)
            }
        }
    }

    val groups = remember(allEntries) {
        listOf("ALL") + allEntries.map { it.group.uppercase() }.distinct()
    }

    val filtered = remember(allEntries, search, selectedGroup) {
        allEntries.filter { entry ->
            val groupOk = selectedGroup == "ALL" || entry.group.equals(selectedGroup, ignoreCase = true)
            val searchOk = search.isBlank() ||
                entry.label.contains(search, ignoreCase = true) ||
                entry.actionId.contains(search, ignoreCase = true) ||
                entry.key.contains(search, ignoreCase = true)
            groupOk && searchOk
        }
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.72f))
            .clickable(onClick = onDismiss)
            .padding(20.dp)
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .fillMaxHeight(0.90f)
                .clip(RoundedCornerShape(14.dp))
                .background(ApexPalette.MatteGridBg)
                .border(1.dp, ApexPalette.BrushedBezel, RoundedCornerShape(14.dp))
                .clickable(enabled = false, onClick = {})
                .padding(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column {
                    Text("58-Key Companion Keymapping", color = ApexPalette.AmberGlow, fontSize = 14.sp, fontWeight = FontWeight.Black)
                    Text(
                        if (remoteEntries.isNotEmpty()) "Synced with PC Companion (:53537)" else "Offline Catalog (Pair PC to sync)",
                        color = ApexPalette.TextSecondary,
                        fontSize = 10.sp
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { ets2Client.resetKeymap() },
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.height(34.dp)
                    ) {
                        Text("Reset Defaults", color = ApexPalette.AmberGlow, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    }
                    Button(
                        onClick = onDismiss,
                        colors = ButtonDefaults.buttonColors(containerColor = ApexPalette.CyanTelemetry),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.height(34.dp)
                    ) {
                        Text("Done", color = ApexPalette.DeepCharcoal, fontSize = 10.sp, fontWeight = FontWeight.Black)
                    }
                }
            }

            OutlinedTextField(
                value = search,
                onValueChange = { search = it },
                placeholder = { Text("Search 58 actions or keys...", fontSize = 11.sp) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
            ) {
                groups.forEach { grp ->
                    val active = selectedGroup == grp
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .clip(RoundedCornerShape(7.dp))
                            .background(if (active) ApexPalette.CyanTelemetry.copy(alpha = 0.2f) else ApexPalette.SlateSurface)
                            .border(1.dp, if (active) ApexPalette.CyanTelemetry else ApexPalette.BrushedBezel, RoundedCornerShape(7.dp))
                            .clickable { selectedGroup = grp }
                            .padding(horizontal = 10.dp, vertical = 5.dp)
                    ) {
                        Text(grp, color = if (active) ApexPalette.CyanTelemetry else ApexPalette.TextSecondary, fontSize = 9.5.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }

            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(5.dp),
                modifier = Modifier.weight(1f).fillMaxWidth()
            ) {
                items(filtered, key = { it.actionId }) { entry ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(ApexPalette.SlateSurface)
                            .border(1.dp, ApexPalette.BrushedBezel, RoundedCornerShape(8.dp))
                            .clickable {
                                editingEntry = entry
                                keyDraft = entry.key
                            }
                            .padding(horizontal = 10.dp, vertical = 7.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(entry.label, color = ApexPalette.TextPrimary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            Text("${entry.group} • ${entry.actionId}", color = ApexPalette.TextMuted, fontSize = 9.sp, fontFamily = FontFamily.Monospace)
                        }
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(ApexPalette.DeepCharcoal)
                                .border(1.dp, ApexPalette.AmberGlow.copy(alpha = 0.6f), RoundedCornerShape(6.dp))
                                .padding(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Text(entry.key.ifBlank { "Unbound" }, color = ApexPalette.AmberGlow, fontSize = 10.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }

    editingEntry?.let { target ->
        AlertDialog(
            onDismissRequest = { editingEntry = null },
            title = { Text("Rebind ${target.label}", fontSize = 14.sp, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Enter key name (e.g. Key F, Space, LShift, Up, Numpad5):", fontSize = 11.sp, color = ApexPalette.TextSecondary)
                    OutlinedTextField(
                        value = keyDraft,
                        onValueChange = { keyDraft = it },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    if (keyDraft.isNotBlank()) {
                        ets2Client.setKeymapBinding(target.actionId, keyDraft.trim())
                    }
                    editingEntry = null
                }) {
                    Text("Save")
                }
            },
            dismissButton = {
                TextButton(onClick = { editingEntry = null }) {
                    Text("Cancel")
                }
            }
        )
    }
}
