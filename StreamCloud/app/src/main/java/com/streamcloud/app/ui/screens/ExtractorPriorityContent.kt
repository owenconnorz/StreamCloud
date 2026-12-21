package com.streamcloud.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import com.streamcloud.app.ui.icons.AppIcons as Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import com.streamcloud.app.data.plugins.InstalledPlugin
import com.streamcloud.app.data.plugins.PluginRuntime
import com.streamcloud.app.player.availableExtractorPriorityOptions
import com.streamcloud.app.player.normalizeExtractorPriorityName
import com.streamcloud.app.ui.theme.tvFocusBorder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch

@Composable
fun ExtractorPriorityContent() {
    val context = LocalContext.current
    val serviceLocator = remember { ServiceLocator.get(context) }
    val scope = rememberCoroutineScope()
    val savedOrder by produceState<List<String>?>(null, serviceLocator.settings.streamExtractorPriorityOrder) {
        serviceLocator.settings.streamExtractorPriorityOrder.collect { value = it }
    }
    val installedPlugins by produceState<List<InstalledPlugin>?>(null, serviceLocator.plugins.installed) {
        serviceLocator.plugins.installed.collect { value = it }
    }
    val observedLinkNames by produceState(
        initialValue = emptyList(),
        serviceLocator.settings.observedStreamLinkNames,
    ) {
        serviceLocator.settings.observedStreamLinkNames.collect { value = it }
    }
    var draftOrder by remember(savedOrder) { mutableStateOf(savedOrder.orEmpty()) }
    var availableNames by remember { mutableStateOf<List<String>?>(null) }
    var availableNamesLoading by remember { mutableStateOf(true) }
    var availableNamesError by remember { mutableStateOf<String?>(null) }
    var refreshGeneration by remember { mutableStateOf(0) }
    var scanGeneration by remember { mutableStateOf(0) }

    LaunchedEffect(installedPlugins, refreshGeneration) {
        val installed = installedPlugins ?: return@LaunchedEffect
        val currentScan = scanGeneration + 1
        scanGeneration = currentScan
        availableNamesLoading = true
        availableNamesError = null
        availableNames = null
        try {
            availableNames = PluginRuntime.availableExtractorNames(context, installed)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            availableNamesError =
                "Could not load link choices: ${failure.message ?: failure::class.simpleName}"
        } finally {
            if (scanGeneration == currentScan) availableNamesLoading = false
        }
    }

    val canEdit = savedOrder != null
    val availableOptions = availableExtractorPriorityOptions(
        availableNames.orEmpty() + observedLinkNames,
        draftOrder,
    )

    fun saveOrder(nextOrder: List<String>) {
        if (!canEdit) return
        val normalized = nextOrder
            .map(String::trim)
            .filter(String::isNotBlank)
            .distinctBy(::normalizeExtractorPriorityName)
        draftOrder = normalized
        scope.launch { serviceLocator.settings.setStreamExtractorPriorityOrder(normalized) }
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            "Prioritize link names returned by any provider. Matching links are tried in this order within that provider; other links remain as fallbacks.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 4.dp, top = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                "LINK ORDER",
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.primary,
            )
        }

        if (draftOrder.isEmpty()) {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surface,
            ) {
                Text(
                    if (canEdit) {
                        "No links prioritized yet. Select one from the available list below."
                    } else {
                        "Loading link order…"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(16.dp),
                )
            }
        } else {
            draftOrder.forEachIndexed { index, name ->
                ExtractorPriorityRow(
                    name = name,
                    position = index + 1,
                    canMoveUp = canEdit && index > 0,
                    canMoveDown = canEdit && index < draftOrder.lastIndex,
                    onMoveUp = {
                        val nextOrder = draftOrder.toMutableList()
                        val moved = nextOrder.removeAt(index)
                        nextOrder.add(index - 1, moved)
                        saveOrder(nextOrder)
                    },
                    onMoveDown = {
                        val nextOrder = draftOrder.toMutableList()
                        val moved = nextOrder.removeAt(index)
                        nextOrder.add(index + 1, moved)
                        saveOrder(nextOrder)
                    },
                    onRemove = { saveOrder(draftOrder.filterNot { it == name }) },
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 4.dp, top = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                "AVAILABLE LINKS",
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.primary,
            )
            TextButton(
                onClick = { refreshGeneration += 1 },
                enabled = installedPlugins != null && !availableNamesLoading,
                modifier = Modifier.tvFocusBorder(RoundedCornerShape(10.dp)),
            ) {
                Text("Refresh")
            }
        }

        when {
            availableNamesLoading && observedLinkNames.isEmpty() -> Row(
                modifier = Modifier.padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                Text(
                    "Loading available links…",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            availableNamesError != null && observedLinkNames.isEmpty() -> Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surface,
            ) {
                Column(Modifier.padding(12.dp)) {
                    Text(
                        availableNamesError.orEmpty(),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    TextButton(onClick = { refreshGeneration += 1 }) {
                        Text("Retry")
                    }
                }
            }
            availableNames.isNullOrEmpty() && observedLinkNames.isEmpty() -> Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surface,
            ) {
                Text(
                    "No link names found yet. Open the source picker to load links from your providers.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(16.dp),
                )
            }
            availableOptions.isEmpty() -> Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surface,
            ) {
                Text(
                    "All available links are already prioritized.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(16.dp),
                )
            }
            else -> LazyColumn(
                modifier = Modifier.heightIn(max = 420.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                items(availableOptions, key = { it }) { name ->
                    TextButton(
                        onClick = { saveOrder(draftOrder + name) },
                        enabled = canEdit,
                        modifier = Modifier
                            .fillMaxWidth()
                            .tvFocusBorder(RoundedCornerShape(12.dp)),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(name, modifier = Modifier.weight(1f))
                            Icon(Icons.Default.Add, contentDescription = "Prioritize $name")
                        }
                    }
                }
            }
        }
    }

}

@Composable
private fun ExtractorPriorityRow(
    name: String,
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
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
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
            Text(
                name,
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface,
            )
            IconButton(
                onClick = onMoveUp,
                enabled = canMoveUp,
                modifier = Modifier.tvFocusBorder(CircleShape),
            ) {
                Icon(
                    Icons.Default.ArrowUpward,
                    contentDescription = "Move $name up",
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
                    contentDescription = "Move $name down",
                    tint = if (canMoveDown) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(
                onClick = onRemove,
                modifier = Modifier.tvFocusBorder(CircleShape),
            ) {
                Icon(
                    Icons.Default.Close,
                    contentDescription = "Remove $name from link priority",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
