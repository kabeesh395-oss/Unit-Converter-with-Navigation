package com.example.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CloudDone
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material.icons.rounded.Scale
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Straighten
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.Thermostat
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.ConversionRepository
import com.example.data.local.ConversionRecordEntity
import com.example.data.local.SyncState
import com.example.domain.ConversionCategory
import com.example.domain.ConversionEngine
import com.example.ui.SyncBannerState
import com.example.ui.theme.JetBrainsMonoFontFamily

fun categoryIcon(category: ConversionCategory): ImageVector = when (category) {
    ConversionCategory.LENGTH -> Icons.Rounded.Straighten
    ConversionCategory.WEIGHT -> Icons.Rounded.Scale
    ConversionCategory.TEMPERATURE -> Icons.Rounded.Thermostat
}

@Composable
fun categoryAccentContainer(category: ConversionCategory): Pair<Color, Color> = when (category) {
    ConversionCategory.LENGTH ->
        MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.onPrimaryContainer
    ConversionCategory.WEIGHT ->
        MaterialTheme.colorScheme.tertiaryContainer to MaterialTheme.colorScheme.onTertiaryContainer
    ConversionCategory.TEMPERATURE ->
        MaterialTheme.colorScheme.secondaryContainer to MaterialTheme.colorScheme.onSecondaryContainer
}

@Composable
fun SyncStatusChip(
    syncState: SyncBannerState,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val label = when (syncState) {
        is SyncBannerState.Synced -> "Synced"
        is SyncBannerState.Syncing -> "Syncing"
        is SyncBannerState.Pending -> "${syncState.count} pending"
        is SyncBannerState.Offline ->
            if (syncState.pendingCount > 0) "Offline (${syncState.pendingCount})" else "Offline"
        is SyncBannerState.Error -> "Sync issue"
    }

    val containerColor = when (syncState) {
        is SyncBannerState.Synced -> MaterialTheme.colorScheme.tertiaryContainer
        is SyncBannerState.Syncing -> MaterialTheme.colorScheme.primaryContainer
        is SyncBannerState.Pending -> MaterialTheme.colorScheme.secondaryContainer
        is SyncBannerState.Offline -> MaterialTheme.colorScheme.surfaceVariant
        is SyncBannerState.Error -> MaterialTheme.colorScheme.errorContainer
    }

    val contentColor = when (syncState) {
        is SyncBannerState.Synced -> MaterialTheme.colorScheme.onTertiaryContainer
        is SyncBannerState.Syncing -> MaterialTheme.colorScheme.onPrimaryContainer
        is SyncBannerState.Pending -> MaterialTheme.colorScheme.onSecondaryContainer
        is SyncBannerState.Offline -> MaterialTheme.colorScheme.onSurfaceVariant
        is SyncBannerState.Error -> MaterialTheme.colorScheme.onErrorContainer
    }

    AssistChip(
        onClick = onClick,
        modifier = modifier
            .minimumInteractiveComponentSize()
            .testTag("sync_status_chip"),
        label = {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                maxLines = 1
            )
        },
        leadingIcon = {
            when (syncState) {
                is SyncBannerState.Syncing -> CircularProgressIndicator(
                    modifier = Modifier.size(16.dp),
                    strokeWidth = 2.dp,
                    color = contentColor
                )
                is SyncBannerState.Synced -> Icon(
                    imageVector = Icons.Outlined.CloudDone,
                    contentDescription = "Cloud synced",
                    modifier = Modifier.size(18.dp)
                )
                is SyncBannerState.Pending -> Icon(
                    imageVector = Icons.Outlined.CloudUpload,
                    contentDescription = "Pending cloud upload",
                    modifier = Modifier.size(18.dp)
                )
                is SyncBannerState.Offline -> Icon(
                    imageVector = Icons.Outlined.CloudOff,
                    contentDescription = "Offline local mode",
                    modifier = Modifier.size(18.dp)
                )
                is SyncBannerState.Error -> Icon(
                    imageVector = Icons.Outlined.ErrorOutline,
                    contentDescription = "Sync error",
                    modifier = Modifier.size(18.dp)
                )
            }
        },
        colors = AssistChipDefaults.assistChipColors(
            containerColor = containerColor,
            labelColor = contentColor,
            leadingIconContentColor = contentColor
        ),
        border = null
    )
}

@Composable
fun ConversionRecordCard(
    record: ConversionRecordEntity,
    onOpen: () -> Unit,
    onToggleStar: () -> Unit,
    onEditNote: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier
) {
    val category = ConversionCategory.fromStorageName(record.category)
    val fromDef = ConversionEngine.unitByCode(category, record.fromUnit)
    val toDef = ConversionEngine.unitByCode(category, record.toUnit)
    val inputText = ConversionEngine.formatConvertedValue(record.inputValue, 4)
    val outputText = ConversionEngine.formatConvertedValue(record.resultValue, 4)
    val (badgeBg, badgeFg) = categoryAccentContainer(category)
    val isPending = record.syncState != SyncState.SYNCED

    Card(
        onClick = onOpen,
        modifier = modifier
            .fillMaxWidth()
            .testTag("conversion_record_card_${record.id}"),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLowest
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        color = badgeBg,
                        shape = MaterialTheme.shapes.extraSmall
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = categoryIcon(category),
                                contentDescription = null,
                                tint = badgeFg,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = category.title,
                                style = MaterialTheme.typography.labelMedium,
                                color = badgeFg
                            )
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = if (isPending) Icons.Outlined.CloudUpload else Icons.Outlined.CloudDone,
                            contentDescription = if (isPending) "Pending cloud sync" else "Synced to cloud",
                            tint = if (isPending) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.tertiary,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = if (isPending) "Pending sync" else "Synced",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = onToggleStar,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("star_record_${record.id}")
                    ) {
                        Icon(
                            imageVector = if (record.starred) Icons.Rounded.Star else Icons.Outlined.StarBorder,
                            contentDescription = if (record.starred) "Remove star" else "Star conversion",
                            tint = if (record.starred) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(
                        onClick = onEditNote,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("edit_note_${record.id}")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.EditNote,
                            contentDescription = "Edit note",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(
                        onClick = onDelete,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("delete_record_${record.id}")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.DeleteOutline,
                            contentDescription = "Delete conversion",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Bottom
            ) {
                Text(
                    text = "$inputText ${fromDef.symbol}",
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontFamily = JetBrainsMonoFontFamily,
                        fontWeight = FontWeight.Medium
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "=",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "$outputText ${toDef.symbol}",
                    style = MaterialTheme.typography.titleLarge.copy(
                        fontFamily = JetBrainsMonoFontFamily,
                        fontWeight = FontWeight.Bold
                    ),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (!record.note.isNullOrBlank()) {
                Text(
                    text = record.note,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
fun EditNoteDialog(
    initialNote: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var noteText by remember(initialNote) { mutableStateOf(initialNote) }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = Icons.Rounded.Sync,
                contentDescription = null
            )
        },
        title = {
            Text(
                text = "Conversion Note",
                style = MaterialTheme.typography.titleLarge
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Add a short label to remember this conversion. Changes save locally and sync automatically.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = noteText,
                    onValueChange = { updated ->
                        if (updated.length <= ConversionRepository.MAX_NOTE_LENGTH) {
                            noteText = updated
                        }
                    },
                    label = { Text("Note (optional)") },
                    singleLine = false,
                    maxLines = 3,
                    supportingText = {
                        Text("${noteText.length}/${ConversionRepository.MAX_NOTE_LENGTH}")
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("edit_note_input")
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(noteText) },
                modifier = Modifier.testTag("save_note_button")
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("cancel_note_button")
            ) {
                Text("Cancel")
            }
        }
    )
}
