package com.streamcloud.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import com.streamcloud.app.ui.icons.AppIcons as Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalContext
import com.streamcloud.app.data.ServiceLocator
import com.streamcloud.app.data.buildStreamProviderPriorityEntries
import com.streamcloud.app.data.orderSelectedStreamProvidersFirst
import com.streamcloud.app.data.orderStreamProviderEntries
import com.streamcloud.app.data.StreamProviderPriorityEntry
import com.streamcloud.app.ui.theme.tvFocusBorder
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch

@Composable
fun ProviderPriorityContent() {
    val context = LocalContext.current
    val serviceLocator = remember { ServiceLocator.get(context) }
    val scope = rememberCoroutineScope()
    val addons by serviceLocator.stremio.addons.collectAsState(initial = emptyList())
    val nuvioProviders by serviceLocator.nuvio.installed.collectAsState(initial = emptyList())
    val plugins by serviceLocator.plugins.installed.collectAsState(initial = emptyList())
    val savedOrder by produceState<List<String>?>(
        initialValue = null,
        serviceLocator.settings.streamProviderPriorityOrder,
    ) {
        serviceLocator.settings.streamProviderPriorityOrder.collect { value = it }
    }
    val savedSelectedOrder by produceState<List<String>?>(
        initialValue = null,
        serviceLocator.settings.streamProviderPrioritySelectedOrder,
    ) {
        serviceLocator.settings.streamProviderPrioritySelectedOrder.collect { value = it }
    }
    val autoPlay by serviceLocator.settings.autoplayBestStream.collectAsState(initial = false)
    val fastestFirst by serviceLocator.settings.autoplayFastestFirst.collectAsState(initial = true)
    var showAddDialog by remember { mutableStateOf(false) }

    val entries = remember(addons, nuvioProviders, plugins) {
        buildStreamProviderPriorityEntries(addons, nuvioProviders, plugins)
    }
    var draftOrder by remember(entries, savedSelectedOrder) {
        mutableStateOf(savedSelectedOrder.orEmpty().filter { key -> entries.any { it.key == key } })
    }
    val canEditOrder = savedOrder != null && savedSelectedOrder != null
    val orderedEntries = remember(entries, draftOrder) {
        orderStreamProviderEntries(entries.filter { it.key in draftOrder }, draftOrder)
    }
    val availableEntries = remember(entries, draftOrder) {
        entries.filterNot { it.key in draftOrder }
    }

    fun saveSelectedOrder(nextOrder: List<String>) {
        if (!canEditOrder) return
        val normalizedOrder = nextOrder.distinct().filter { key -> entries.any { it.key == key } }
        val playbackOrder = orderSelectedStreamProvidersFirst(
            entries = entries,
            selectedOrder = normalizedOrder,
            fallbackOrder = savedOrder.orEmpty(),
        )
        draftOrder = normalizedOrder
        scope.launch {
            serviceLocator.settings.setStreamProviderPrioritySelection(normalizedOrder, playbackOrder)
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            "Add only the providers you want to prioritize. Other installed sources remain available as fallbacks.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        Surface(
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surface,
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        "Auto-play in this order",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Spacer(Modifier.size(3.dp))
                    Text(
                        if (fastestFirst) {
                            "Start from the first usable result, then keep searching for backups."
                        } else {
                            "Start from the first provider in your priority order that returns a stream."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(
                    checked = autoPlay,
                    onCheckedChange = { enabled ->
                        scope.launch { serviceLocator.settings.setAutoplayBestStream(enabled) }
                    },
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 4.dp, top = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                "PRIORITY ORDER",
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.primary,
            )
            TextButton(
                onClick = { showAddDialog = true },
                enabled = canEditOrder && availableEntries.isNotEmpty(),
            ) {
                Icon(Icons.Default.Add, contentDescription = null)
                Spacer(Modifier.size(4.dp))
                Text("Add")
            }
        }

        if (orderedEntries.isEmpty()) {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surface,
            ) {
                Text(
                    if (canEditOrder) {
                        if (entries.isEmpty()) {
                            "No installed providers yet. Install a Stremio add-on, Nuvio provider, or CloudStream plugin first."
                        } else {
                            "No providers added yet. Select Add to choose which installed sources to prioritize."
                        }
                    } else {
                        "Loading installed providers…"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(16.dp),
                )
            }
        } else {
            orderedEntries.forEachIndexed { index, entry ->
                StreamProviderPriorityRow(
                    entry = entry,
                    position = index + 1,
                    canMoveUp = canEditOrder && index > 0,
                    canMoveDown = canEditOrder && index < orderedEntries.lastIndex,
                    onMoveUp = {
                        val nextOrder = orderedEntries.map { it.key }.toMutableList()
                        if (index > 0) {
                            val moved = nextOrder.removeAt(index)
                            nextOrder.add(index - 1, moved)
                            saveSelectedOrder(nextOrder)
                        }
                    },
                    onMoveDown = {
                        val nextOrder = orderedEntries.map { it.key }.toMutableList()
                        if (index < nextOrder.lastIndex) {
                            val moved = nextOrder.removeAt(index)
                            nextOrder.add(index + 1, moved)
                            saveSelectedOrder(nextOrder)
                        }
                    },
                    onRemove = {
                        saveSelectedOrder(orderedEntries.map { it.key }.filterNot { it == entry.key })
                    },
                )
            }
        }
    }

    if (showAddDialog) {
        AlertDialog(
            onDismissRequest = { showAddDialog = false },
            title = { Text("Add stream providers") },
            text = {
                Column(
                    modifier = Modifier
                        .heightIn(max = 420.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        "Choose installed sources to add to your priority order.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (availableEntries.isEmpty()) {
                        Text(
                            "All installed providers have been added.",
                            modifier = Modifier.padding(vertical = 12.dp),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    } else {
                        availableEntries.forEach { entry ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { saveSelectedOrder(draftOrder + entry.key) }
                                    .tvFocusBorder(RoundedCornerShape(12.dp))
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        entry.name,
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                    )
                                    Text(
                                        entry.kindLabel,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Icon(
                                    Icons.Default.Add,
                                    contentDescription = "Add ${entry.name}",
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showAddDialog = false }) { Text("Done") }
            },
        )
    }
}

@Composable
private fun StreamProviderPriorityRow(
    entry: StreamProviderPriorityEntry,
    position: Int,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onRemove: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    position.toString(),
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
            Spacer(Modifier.size(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    entry.name,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    entry.kindLabel,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(
                onClick = onMoveUp,
                enabled = canMoveUp,
                modifier = Modifier.tvFocusBorder(CircleShape),
            ) {
                Icon(
                    Icons.Default.ArrowUpward,
                    contentDescription = "Move ${entry.name} up",
                    tint = if (canMoveUp) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(
                onClick = onMoveDown,
                enabled = canMoveDown,
                modifier = Modifier.tvFocusBorder(CircleShape),
            ) {
                Icon(
                    Icons.Default.ArrowDownward,
                    contentDescription = "Move ${entry.name} down",
                    tint = if (canMoveDown) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(
                onClick = onRemove,
                modifier = Modifier.tvFocusBorder(CircleShape),
            ) {
                Icon(
                    Icons.Default.Close,
                    contentDescription = "Remove ${entry.name} from priority order",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}