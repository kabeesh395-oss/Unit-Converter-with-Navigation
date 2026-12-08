package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CloudDone
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.ConversionRecordEntity
import com.example.domain.ConversionCategory
import com.example.ui.SyncBannerState
import com.example.ui.components.ConversionRecordCard
import com.example.ui.components.EditNoteDialog
import java.text.DateFormat
import java.util.Date

private enum class HistoryFilter(val label: String) {
    ALL("All"),
    STARRED("Starred"),
    LENGTH("Length"),
    WEIGHT("Weight"),
    TEMPERATURE("Temperature")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HistoryScreen(
    records: List<ConversionRecordEntity>,
    pendingSyncCount: Int,
    isOnline: Boolean,
    lastSyncAtMs: Long?,
    syncState: SyncBannerState,
    onOpenRecord: (ConversionRecordEntity) -> Unit,
    onToggleStar: (String) -> Unit,
    onUpdateNote: (String, String) -> Unit,
    onDeleteRecord: (String) -> Unit,
    onSyncNow: () -> Unit,
    modifier: Modifier = Modifier
) {
    var selectedFilterName by rememberSaveable { mutableStateOf(HistoryFilter.ALL.name) }
    val selectedFilter = remember(selectedFilterName) {
        HistoryFilter.entries.firstOrNull { it.name == selectedFilterName } ?: HistoryFilter.ALL
    }
    var editingRecord by remember { mutableStateOf<ConversionRecordEntity?>(null) }

    val filteredRecords = remember(records, selectedFilter) {
        when (selectedFilter) {
            HistoryFilter.ALL -> records
            HistoryFilter.STARRED -> records.filter { it.starred }
            HistoryFilter.LENGTH -> records.filter { it.category == ConversionCategory.LENGTH.name }
            HistoryFilter.WEIGHT -> records.filter { it.category == ConversionCategory.WEIGHT.name }
            HistoryFilter.TEMPERATURE -> records.filter { it.category == ConversionCategory.TEMPERATURE.name }
        }
    }

    val formattedLastSync = remember(lastSyncAtMs) {
        lastSyncAtMs?.let {
            DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(it))
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = "Saved History & Sync",
                        style = MaterialTheme.typography.titleLarge
                    )
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                )
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            LazyColumn(
                modifier = Modifier
                    .widthIn(max = 680.dp)
                    .fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item(key = "sync_overview_card") {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.large,
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                        )
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Icon(
                                        imageVector = if (isOnline) Icons.Outlined.CloudDone else Icons.Outlined.CloudOff,
                                        contentDescription = null,
                                        tint = if (isOnline) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Column {
                                        Text(
                                            text = if (isOnline) "Online • Cloud Sync Active" else "Offline • Local Room Storage",
                                            style = MaterialTheme.typography.titleSmall,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        Text(
                                            text = buildString {
                                                append("${records.size} saved • $pendingSyncCount pending upload")
                                                if (formattedLastSync != null) {
                                                    append(" • Last sync $formattedLastSync")
                                                }
                                            },
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }

                            FilledTonalButton(
                                onClick = onSyncNow,
                                enabled = isOnline && syncState !is SyncBannerState.Syncing,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("sync_now_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Sync,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = when {
                                        syncState is SyncBannerState.Syncing -> stringResource(R.string.sync_status_syncing)
                                        !isOnline -> "Waiting for network connection"
                                        pendingSyncCount > 0 -> "Sync $pendingSyncCount pending change(s) now"
                                        else -> stringResource(R.string.action_sync_now)
                                    }
                                )
                            }
                        }
                    }
                }

                item(key = "filter_chips") {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(HistoryFilter.entries) { filter ->
                            FilterChip(
                                selected = selectedFilter == filter,
                                onClick = { selectedFilterName = filter.name },
                                label = { Text(filter.label) },
                                leadingIcon = if (filter == HistoryFilter.STARRED) {
                                    {
                                        Icon(
                                            imageVector = Icons.Rounded.Star,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                } else null,
                                modifier = Modifier.testTag("history_filter_${filter.name.lowercase()}")
                            )
                        }
                    }
                }

                if (filteredRecords.isEmpty()) {
                    item(key = "empty_history") {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = MaterialTheme.shapes.large,
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainerLowest
                            )
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(28.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.History,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(36.dp)
                                )
                                Text(
                                    text = if (selectedFilter == HistoryFilter.ALL) {
                                        stringResource(R.string.empty_history_title)
                                    } else {
                                        "No ${selectedFilter.label.lowercase()} conversions"
                                    },
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = stringResource(R.string.empty_history_body),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                } else {
                    items(
                        items = filteredRecords,
                        key = { it.id }
                    ) { record ->
                        ConversionRecordCard(
                            record = record,
                            onOpen = { onOpenRecord(record) },
                            onToggleStar = { onToggleStar(record.id) },
                            onEditNote = { editingRecord = record },
                            onDelete = { onDeleteRecord(record.id) }
                        )
                    }
                }

                item(key = "history_bottom_spacer") {
                    Spacer(modifier = Modifier.height(16.dp))
                }
            }
        }
    }

    val recordBeingEdited = editingRecord
    if (recordBeingEdited != null) {
        EditNoteDialog(
            initialNote = recordBeingEdited.note.orEmpty(),
            onDismiss = { editingRecord = null },
            onConfirm = { newNote ->
                onUpdateNote(recordBeingEdited.id, newNote)
                editingRecord = null
            }
        )
    }
}
