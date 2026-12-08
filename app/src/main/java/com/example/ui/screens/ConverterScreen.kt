package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.BookmarkAdd
import androidx.compose.material.icons.outlined.Clear
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.ConversionRepository
import com.example.data.local.ConversionRecordEntity
import com.example.domain.ConversionCategory
import com.example.domain.ConversionEngine
import com.example.domain.InputParseResult
import com.example.domain.UnitDefinition
import com.example.ui.SyncBannerState
import com.example.ui.components.ConversionRecordCard
import com.example.ui.components.EditNoteDialog
import com.example.ui.components.SyncStatusChip
import com.example.ui.components.categoryAccentContainer
import com.example.ui.components.categoryIcon
import com.example.ui.theme.JetBrainsMonoFontFamily
import kotlinx.coroutines.launch

/**
 * Single reusable, data-driven converter screen used for Length, Weight, and Temperature.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConverterScreen(
    category: ConversionCategory,
    initialValue: String?,
    initialFromUnit: String?,
    initialToUnit: String?,
    categoryRecords: List<ConversionRecordEntity>,
    syncState: SyncBannerState,
    onNavigateBack: () -> Unit,
    onSaveConversion: (
        category: ConversionCategory,
        inputValue: Double,
        fromUnit: String,
        toUnit: String,
        resultValue: Double,
        note: String?,
        onSaved: (Boolean) -> Unit
    ) -> Unit,
    onToggleStar: (String) -> Unit,
    onUpdateNote: (String, String) -> Unit,
    onDeleteRecord: (String) -> Unit,
    onSyncNow: () -> Unit,
    modifier: Modifier = Modifier
) {
    val units = remember(category) { ConversionEngine.unitsFor(category) }
    val validCodes = remember(units) { units.map { it.code }.toSet() }

    var inputText by rememberSaveable(category.routeId, initialValue) {
        mutableStateOf(initialValue ?: "1")
    }
    var fromUnitCode by rememberSaveable(category.routeId, initialFromUnit) {
        mutableStateOf(
            initialFromUnit?.takeIf { it in validCodes } ?: category.defaultFromUnit
        )
    }
    var toUnitCode by rememberSaveable(category.routeId, initialToUnit) {
        mutableStateOf(
            initialToUnit?.takeIf { it in validCodes } ?: category.defaultToUnit
        )
    }
    var noteText by rememberSaveable(category.routeId) { mutableStateOf("") }
    var swapRotationTarget by remember { mutableFloatStateOf(0f) }
    val swapRotation by animateFloatAsState(
        targetValue = swapRotationTarget,
        animationSpec = spring(stiffness = 380f),
        label = "swap_icon_rotation"
    )
    var editingRecord by remember { mutableStateOf<ConversionRecordEntity?>(null) }

    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    val parseResult = remember(inputText) { ConversionEngine.parseNumericInput(inputText) }
    val computedValue: Double? = remember(parseResult, category, fromUnitCode, toUnitCode) {
        when (parseResult) {
            is InputParseResult.Valid ->
                ConversionEngine.convert(parseResult.value, category, fromUnitCode, toUnitCode)
            else -> null
        }
    }
    val formattedResult = remember(computedValue) {
        computedValue?.let { ConversionEngine.formatConvertedValue(it, 4) } ?: "—"
    }
    val formulaCaption = remember(category, fromUnitCode, toUnitCode) {
        ConversionEngine.formulaDescription(category, fromUnitCode, toUnitCode)
    }
    val fromDef = remember(category, fromUnitCode) { ConversionEngine.unitByCode(category, fromUnitCode) }
    val toDef = remember(category, toUnitCode) { ConversionEngine.unitByCode(category, toUnitCode) }
    val quickSamples = remember(category) {
        when (category) {
            ConversionCategory.LENGTH -> listOf("1", "5", "10", "100")
            ConversionCategory.WEIGHT -> listOf("1", "5", "50", "100")
            ConversionCategory.TEMPERATURE -> listOf("0", "25", "37", "100")
        }
    }
    val (accentBg, accentFg) = categoryAccentContainer(category)

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Surface(
                            color = accentBg,
                            shape = MaterialTheme.shapes.extraSmall,
                            modifier = Modifier.size(32.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = categoryIcon(category),
                                    contentDescription = null,
                                    tint = accentFg,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                        Text(
                            text = "${category.title} Converter",
                            style = MaterialTheme.typography.titleLarge
                        )
                    }
                },
                navigationIcon = {
                    IconButton(
                        onClick = onNavigateBack,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.action_back)
                        )
                    }
                },
                actions = {
                    SyncStatusChip(
                        syncState = syncState,
                        onClick = onSyncNow
                    )
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                )
            )
        },
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) }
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
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                item(key = "input_and_units_card") {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.large,
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLowest
                        ),
                        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            OutlinedTextField(
                                value = inputText,
                                onValueChange = { inputText = it },
                                label = { Text("Enter value (${fromDef.name})") },
                                placeholder = { Text("0") },
                                singleLine = true,
                                isError = parseResult is InputParseResult.Invalid,
                                supportingText = {
                                    when (parseResult) {
                                        is InputParseResult.Invalid -> Text(
                                            text = parseResult.message,
                                            modifier = Modifier.testTag("input_error_message")
                                        )
                                        is InputParseResult.Empty -> Text("Type any numeric value to convert")
                                        is InputParseResult.Valid -> Text("Live conversion updates automatically")
                                    }
                                },
                                trailingIcon = {
                                    if (inputText.isNotEmpty()) {
                                        IconButton(
                                            onClick = { inputText = "" },
                                            modifier = Modifier
                                                .minimumInteractiveComponentSize()
                                                .testTag("clear_input_button")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Outlined.Clear,
                                                contentDescription = "Clear value"
                                            )
                                        }
                                    }
                                },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                textStyle = MaterialTheme.typography.headlineSmall.copy(
                                    fontFamily = JetBrainsMonoFontFamily
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("converter_value_input")
                            )

                            LazyRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                items(quickSamples) { sample ->
                                    FilterChip(
                                        selected = inputText.trim() == sample,
                                        onClick = { inputText = sample },
                                        label = {
                                            Text(
                                                text = "$sample ${fromDef.symbol}",
                                                style = MaterialTheme.typography.labelMedium
                                            )
                                        },
                                        modifier = Modifier.testTag("quick_sample_$sample")
                                    )
                                }
                            }

                            UnitDropdownField(
                                label = "From unit",
                                selectedUnit = fromDef,
                                units = units,
                                onUnitSelected = { fromUnitCode = it.code },
                                fieldTestTag = "from_unit_dropdown"
                            )

                            Box(
                                modifier = Modifier.fillMaxWidth(),
                                contentAlignment = Alignment.Center
                            ) {
                                FilledTonalIconButton(
                                    onClick = {
                                        val previousFrom = fromUnitCode
                                        fromUnitCode = toUnitCode
                                        toUnitCode = previousFrom
                                        swapRotationTarget += 180f
                                    },
                                    modifier = Modifier
                                        .size(48.dp)
                                        .testTag("swap_units_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.SwapVert,
                                        contentDescription = stringResource(R.string.action_swap_units),
                                        modifier = Modifier.rotate(swapRotation)
                                    )
                                }
                            }

                            UnitDropdownField(
                                label = "To unit",
                                selectedUnit = toDef,
                                units = units,
                                onUnitSelected = { toUnitCode = it.code },
                                fieldTestTag = "to_unit_dropdown"
                            )
                        }
                    }
                }

                item(key = "result_card") {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.large,
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.primaryContainer
                        )
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(20.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = "Converted Result",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                            )

                            Row(
                                verticalAlignment = Alignment.Bottom,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = formattedResult,
                                    style = MaterialTheme.typography.displaySmall.copy(
                                        fontFamily = JetBrainsMonoFontFamily,
                                        fontWeight = FontWeight.Bold
                                    ),
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.testTag("converter_result_text")
                                )
                                Text(
                                    text = toDef.symbol,
                                    style = MaterialTheme.typography.headlineSmall.copy(
                                        fontFamily = JetBrainsMonoFontFamily
                                    ),
                                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
                                )
                            }

                            Surface(
                                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.6f),
                                shape = MaterialTheme.shapes.small
                            ) {
                                Text(
                                    text = formulaCaption,
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontFamily = JetBrainsMonoFontFamily
                                    ),
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                )
                            }

                            AnimatedVisibility(visible = parseResult is InputParseResult.Valid && computedValue != null) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 6.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    OutlinedTextField(
                                        value = noteText,
                                        onValueChange = { updated ->
                                            if (updated.length <= ConversionRepository.MAX_NOTE_LENGTH) {
                                                noteText = updated
                                            }
                                        },
                                        label = { Text("Optional note (for history)") },
                                        placeholder = { Text("e.g., Marathon distance") },
                                        singleLine = true,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("conversion_note_input")
                                    )

                                    Button(
                                        onClick = {
                                            val validInput = (parseResult as? InputParseResult.Valid)?.value
                                            val resultVal = computedValue
                                            if (validInput != null && resultVal != null) {
                                                onSaveConversion(
                                                    category,
                                                    validInput,
                                                    fromUnitCode,
                                                    toUnitCode,
                                                    resultVal,
                                                    noteText.takeIf { it.isNotBlank() }
                                                ) { syncedImmediately ->
                                                    scope.launch {
                                                        snackbarHostState.showSnackbar(
                                                            if (syncedImmediately) {
                                                                "Saved to history & synced to cloud"
                                                            } else {
                                                                "Saved offline • will sync automatically"
                                                            }
                                                        )
                                                    }
                                                }
                                                noteText = ""
                                            }
                                        },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(50.dp)
                                            .testTag("save_conversion_button"),
                                        shape = MaterialTheme.shapes.medium
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.BookmarkAdd,
                                            contentDescription = null,
                                            modifier = Modifier.size(20.dp)
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(stringResource(R.string.action_save_conversion))
                                    }
                                }
                            }
                        }
                    }
                }

                if (categoryRecords.isNotEmpty()) {
                    item(key = "category_history_header") {
                        Text(
                            text = "Saved ${category.title} Conversions",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                    }

                    items(
                        items = categoryRecords,
                        key = { it.id }
                    ) { record ->
                        ConversionRecordCard(
                            record = record,
                            onOpen = {
                                inputText = ConversionEngine.formatConvertedValue(record.inputValue, 4)
                                if (record.fromUnit in validCodes) fromUnitCode = record.fromUnit
                                if (record.toUnit in validCodes) toUnitCode = record.toUnit
                            },
                            onToggleStar = { onToggleStar(record.id) },
                            onEditNote = { editingRecord = record },
                            onDelete = { onDeleteRecord(record.id) }
                        )
                    }
                }

                item(key = "converter_bottom_spacer") {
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun UnitDropdownField(
    label: String,
    selectedUnit: UnitDefinition,
    units: List<UnitDefinition>,
    onUnitSelected: (UnitDefinition) -> Unit,
    fieldTestTag: String
) {
    var expanded by remember { mutableStateOf(false) }

    ExposedDropdownMenuBox(
        expanded = expanded,
        onExpandedChange = { expanded = !expanded },
        modifier = Modifier.fillMaxWidth()
    ) {
        OutlinedTextField(
            value = "${selectedUnit.name} (${selectedUnit.symbol})",
            onValueChange = {},
            readOnly = true,
            label = { Text(label) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            colors = ExposedDropdownMenuDefaults.outlinedTextFieldColors(),
            modifier = Modifier
                .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                .fillMaxWidth()
                .testTag(fieldTestTag)
        )

        ExposedDropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false }
        ) {
            units.forEach { unit ->
                DropdownMenuItem(
                    text = {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = unit.name,
                                style = MaterialTheme.typography.bodyLarge
                            )
                            Text(
                                text = unit.symbol,
                                style = MaterialTheme.typography.labelLarge.copy(
                                    fontFamily = JetBrainsMonoFontFamily
                                ),
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    },
                    onClick = {
                        onUnitSelected(unit)
                        expanded = false
                    },
                    contentPadding = ExposedDropdownMenuDefaults.ItemContentPadding,
                    modifier = Modifier.testTag("${fieldTestTag}_option_${unit.code}")
                )
            }
        }
    }
}
