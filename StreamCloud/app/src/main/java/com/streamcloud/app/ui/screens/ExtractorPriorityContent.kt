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
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import com.streamcloud.app.player.normalizeExtractorPriorityName
import com.streamcloud.app.ui.theme.tvFocusBorder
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
    var showAddDialog by remember { mutableStateOf(false) }
    var extractorName by remember { mutableStateOf("") }
    var draftOrder by remember(savedOrder) { mutableStateOf(savedOrder.orEmpty()) }

    val canEdit = savedOrder != null
    val normalizedInput = normalizeExtractorPriorityName(extractorName)
    val isDuplicate = normalizedInput.isNotBlank() &&
        draftOrder.any { normalizeExtractorPriorityName(it) == normalizedInput }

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
            "Add extractor names one at a time, such as VidLink. Within each provider, matching links are tried in this order; other links remain as fallbacks.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 4.dp, top = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                "EXTRACTOR ORDER",
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.primary,
            )
            TextButton(
                onClick = {
                    extractorName = ""
                    showAddDialog = true
                },
                enabled = canEdit,
                modifier = Modifier.tvFocusBorder(RoundedCornerShape(10.dp)),
            ) {
                Icon(Icons.Default.Add, contentDescription = null)
                Spacer(Modifier.size(4.dp))
                Text("Add extractor")
            }
        }

        if (draftOrder.isEmpty()) {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surface,
            ) {
                Text(
                    if (canEdit) {
                        "No extractors prioritized yet. Add a name shown on a source card."
                    } else {
                        "Loading extractor priorities…"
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
    }

    if (showAddDialog) {
        AlertDialog(
            onDismissRequest = { showAddDialog = false },
            title = { Text("Add extractor") },
            text = {
                Column(
                    modifier = Modifier
                        .heightIn(max = 420.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        "Enter the extractor name shown on a source card.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedTextField(
                        value = extractorName,
                        onValueChange = { extractorName = it },
                        label = { Text("Extractor name") },
                        placeholder = { Text("VidLink") },
                        singleLine = true,
                        isError = isDuplicate,
                        supportingText = if (isDuplicate) {
                            { Text("This extractor is already in the list.") }
                        } else {
                            null
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = canEdit && normalizedInput.isNotBlank() && !isDuplicate,
                    onClick = {
                        saveOrder(draftOrder + extractorName.trim())
                        showAddDialog = false
                    },
                ) { Text("Add") }
            },
            dismissButton = {
                TextButton(onClick = { showAddDialog = false }) { Text("Cancel") }
            },
        )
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
                    contentDescription = "Remove $name from extractor priority",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
