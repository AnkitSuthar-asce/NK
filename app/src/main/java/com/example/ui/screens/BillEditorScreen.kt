package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.CloudDone
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.FactCheck
import androidx.compose.material.icons.outlined.PriceChange
import androidx.compose.material.icons.outlined.Straighten
import androidx.compose.material.icons.outlined.Title
import androidx.compose.material.icons.outlined.UploadFile
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.domain.ComputedBill
import com.example.domain.ItemClassifier
import com.example.domain.MeasureUnit
import com.example.domain.SizeCalculator
import com.example.ui.ActiveCell
import com.example.ui.SaveStatus
import com.example.ui.SheetColumn
import com.example.ui.components.BillSheetTable
import com.example.ui.components.NkLogoBadge
import com.example.ui.components.StatusPill
import com.example.ui.components.formatIndianAmount
import com.example.ui.theme.LocalBillColors
import com.example.ui.theme.MonoCellBoldStyle

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BillEditorScreen(
    computed: ComputedBill,
    saveStatus: SaveStatus,
    activeCell: ActiveCell?,
    highlightedRowId: String?,
    onBack: () -> Unit,
    onUpdateHeader: (String?, String?, String?) -> Unit,
    onSelectCell: (String, SheetColumn) -> Unit,
    onMoveFocusVertical: (String, SheetColumn, Int) -> Unit,
    onUpdateDescription: (String, String) -> Unit,
    onUpdateSize: (String, String) -> Unit,
    onUpdateQty: (String, String) -> Unit,
    onUpdateUnit: (String, MeasureUnit?) -> Unit,
    onUpdateRate: (String, String) -> Unit,
    onResetRateOverride: (String) -> Unit,
    onAddItemRow: () -> Unit,
    onAddSubSizeRow: (String) -> Unit,
    onAddHeadingRow: (String) -> Unit,
    onMoveRowUp: (String) -> Unit,
    onMoveRowDown: (String) -> Unit,
    onDeleteRow: (String) -> Unit,
    onConvertToFeetInches: () -> Unit,
    onOpenRates: () -> Unit,
    onOpenImport: () -> Unit,
    onOpenPreview: () -> Unit,
    onOpenExport: () -> Unit,
    onRunCheckBeforeSaving: () -> Unit,
    onShowMessage: (String) -> Unit
) {
    val billColors = LocalBillColors.current
    var headerExpanded by remember { mutableStateOf(true) }
    var showAddHeadingDialog by remember { mutableStateOf(false) }
    var newHeadingText by remember { mutableStateOf("") }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                ),
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("editor_back_btn")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.action_back)
                        )
                    }
                },
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        NkLogoBadge(size = 30.dp, cornerRadius = 8.dp)
                        Column {
                            Text(
                                text = computed.bill.clientName.ifBlank { stringResource(R.string.brand_title) },
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            val statusText = when (saveStatus) {
                                SaveStatus.SAVING -> stringResource(R.string.label_saving)
                                SaveStatus.SAVED -> stringResource(R.string.label_auto_saved)
                                SaveStatus.IDLE -> "Ready"
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.CloudDone,
                                    contentDescription = null,
                                    tint = if (saveStatus == SaveStatus.SAVED) billColors.verifiedAccent
                                    else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(12.dp)
                                )
                                Text(
                                    text = statusText,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (saveStatus == SaveStatus.SAVED) billColors.verifiedAccent
                                    else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                },
                actions = {
                    TextButton(
                        onClick = onOpenPreview,
                        modifier = Modifier.testTag("editor_preview_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Visibility,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text("Preview")
                    }
                    Button(
                        onClick = onOpenExport,
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier.padding(end = 8.dp).testTag("editor_export_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Download,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(stringResource(R.string.action_export))
                    }
                }
            )
        },
        bottomBar = {
            // Sticky pinned Total + quick add toolbar kept visible on screen
            Surface(
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 4.dp,
                shadowElevation = 6.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                    // Simple labeled toolbar for new & experienced users
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        AssistChip(
                            onClick = onAddItemRow,
                            label = { Text(stringResource(R.string.action_add_item)) },
                            leadingIcon = { Icon(Icons.Outlined.Add, null, Modifier.size(16.dp)) },
                            modifier = Modifier.testTag("sheet_add_item_btn")
                        )
                        AssistChip(
                            onClick = {
                                newHeadingText = ""
                                showAddHeadingDialog = true
                            },
                            label = { Text(stringResource(R.string.action_add_heading)) },
                            leadingIcon = { Icon(Icons.Outlined.Title, null, Modifier.size(16.dp)) },
                            modifier = Modifier.testTag("sheet_add_heading_btn")
                        )
                        AssistChip(
                            onClick = onOpenRates,
                            label = {
                                Text(
                                    if (computed.missingRateCount > 0) "Set Rates (${computed.missingRateCount})"
                                    else stringResource(R.string.action_rates)
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    Icons.Outlined.PriceChange,
                                    null,
                                    Modifier.size(16.dp),
                                    tint = if (computed.missingRateCount > 0) billColors.warningAccent else MaterialTheme.colorScheme.onSurface
                                )
                            },
                            modifier = Modifier.testTag("editor_rates_btn")
                        )
                        AssistChip(
                            onClick = onRunCheckBeforeSaving,
                            label = {
                                Text(
                                    if (computed.flaggedCount > 0) "Check (${computed.flaggedCount})"
                                    else stringResource(R.string.action_check_save)
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    Icons.Outlined.FactCheck,
                                    null,
                                    Modifier.size(16.dp),
                                    tint = if (computed.flaggedCount > 0) billColors.warningAccent else MaterialTheme.colorScheme.onSurface
                                )
                            },
                            modifier = Modifier.testTag("editor_check_save_btn")
                        )
                        AssistChip(
                            onClick = onOpenImport,
                            label = { Text(stringResource(R.string.action_import)) },
                            leadingIcon = { Icon(Icons.Outlined.UploadFile, null, Modifier.size(16.dp)) },
                            modifier = Modifier.testTag("editor_import_btn")
                        )
                        AssistChip(
                            onClick = {
                                val targetId = activeCell?.rowId
                                    ?: computed.rows.lastOrNull { !it.row.isHeading }?.row?.id
                                if (targetId != null) {
                                    onAddSubSizeRow(targetId)
                                } else {
                                    onAddItemRow()
                                }
                            },
                            label = { Text(stringResource(R.string.action_add_size)) },
                            leadingIcon = { Icon(Icons.Outlined.Add, null, Modifier.size(16.dp)) },
                            modifier = Modifier.testTag("sheet_add_subsize_btn")
                        )
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))

                    // Persistent Grand Total Footer
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(MaterialTheme.colorScheme.primary)
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (computed.totalSft.signum() > 0) {
                                    Text(
                                        text = "${SizeCalculator.formatDecimal(computed.totalSft, false)} Sft",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.8f)
                                    )
                                }
                                if (computed.totalRft.signum() > 0) {
                                    Text(
                                        text = "${SizeCalculator.formatDecimal(computed.totalRft, false)} Rft",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.8f)
                                    )
                                }
                                if (computed.totalNos.signum() > 0) {
                                    Text(
                                        text = "${SizeCalculator.formatDecimal(computed.totalNos, false)} Nos",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.8f)
                                    )
                                }
                            }
                            Text(
                                text = "${computed.itemCount} item line(s)",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.65f)
                            )
                        }

                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                text = stringResource(R.string.label_total),
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = FontWeight.SemiBold,
                                    letterSpacing = MaterialTheme.typography.labelSmall.letterSpacing
                                ),
                                color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.78f)
                            )
                            Text(
                                text = formatIndianAmount(computed.totalAmount),
                                style = MonoCellBoldStyle.copy(
                                    fontSize = MaterialTheme.typography.titleLarge.fontSize
                                ),
                                color = MaterialTheme.colorScheme.secondaryContainer,
                                modifier = Modifier.testTag("sticky_total_amount")
                            )
                        }
                    }
                }
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            // Collapsible Bill Header (Client Name, Date, Location + warning summary chips)
            Surface(
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { headerExpanded = !headerExpanded }
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            val headerSummary = listOf(
                                computed.bill.clientName.trim(),
                                computed.bill.date.trim(),
                                computed.bill.location.trim()
                            ).filter { it.isNotEmpty() }.joinToString(" • ")
                            Text(
                                text = if (!headerExpanded && headerSummary.isNotEmpty()) headerSummary else "Client Details",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (computed.flaggedCount > 0) {
                                StatusPill(
                                    label = "${computed.flaggedCount} check",
                                    containerColor = billColors.warningContainer,
                                    contentColor = billColors.onWarningContainer,
                                    icon = Icons.Outlined.WarningAmber
                                )
                            } else if (computed.missingRateCount > 0) {
                                StatusPill(
                                    label = "${computed.missingRateCount} no rate",
                                    containerColor = billColors.warningContainer,
                                    contentColor = billColors.onWarningContainer,
                                    icon = Icons.Outlined.PriceChange
                                )
                            } else if (computed.itemCount > 0) {
                                StatusPill(
                                    label = "Ready",
                                    containerColor = billColors.verifiedContainer,
                                    contentColor = billColors.verifiedAccent,
                                    icon = Icons.Outlined.CheckCircle
                                )
                            }
                        }

                        Icon(
                            imageVector = if (headerExpanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    AnimatedVisibility(visible = headerExpanded) {
                        BoxWithConstraints(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 16.dp, end = 16.dp, bottom = 12.dp)
                        ) {
                            val isWide = maxWidth >= 600.dp
                            if (isWide) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    OutlinedTextField(
                                        value = computed.bill.clientName,
                                        onValueChange = { onUpdateHeader(it, null, null) },
                                        label = { Text(stringResource(R.string.label_client_name)) },
                                        singleLine = true,
                                        modifier = Modifier.weight(1.4f).testTag("header_client_input")
                                    )
                                    OutlinedTextField(
                                        value = computed.bill.date,
                                        onValueChange = { onUpdateHeader(null, it, null) },
                                        label = { Text(stringResource(R.string.label_date)) },
                                        placeholder = { Text("DD-MM-YYYY") },
                                        singleLine = true,
                                        modifier = Modifier.weight(0.9f).testTag("header_date_input")
                                    )
                                    OutlinedTextField(
                                        value = computed.bill.location,
                                        onValueChange = { onUpdateHeader(null, null, it) },
                                        label = { Text(stringResource(R.string.label_location)) },
                                        singleLine = true,
                                        modifier = Modifier.weight(1.2f).testTag("header_location_input")
                                    )
                                }
                            } else {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedTextField(
                                        value = computed.bill.clientName,
                                        onValueChange = { onUpdateHeader(it, null, null) },
                                        label = { Text(stringResource(R.string.label_client_name)) },
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth().testTag("header_client_input")
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        OutlinedTextField(
                                            value = computed.bill.date,
                                            onValueChange = { onUpdateHeader(null, it, null) },
                                            label = { Text(stringResource(R.string.label_date)) },
                                            placeholder = { Text("DD-MM-YYYY") },
                                            singleLine = true,
                                            modifier = Modifier.weight(1f).testTag("header_date_input")
                                        )
                                        OutlinedTextField(
                                            value = computed.bill.location,
                                            onValueChange = { onUpdateHeader(null, null, it) },
                                            label = { Text(stringResource(R.string.label_location)) },
                                            singleLine = true,
                                            modifier = Modifier.weight(1.2f).testTag("header_location_input")
                                        )
                                    }
                                }
                            }
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    // Clear 1-line guide so new users never get confused about units
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                            .padding(horizontal = 16.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Straighten,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = "All sizes are in inches (e.g. 96 x 12) • Leave blank for Nos",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                }
            }

            // Excel-like editable sheet
            if (computed.rows.isEmpty()) {
                Box(
                    modifier = Modifier.weight(1f).fillMaxWidth().padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Description,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.secondary.copy(alpha = 0.6f),
                            modifier = Modifier.size(48.dp)
                        )
                        Text(
                            text = "Your bill sheet is empty",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Button(onClick = onAddItemRow) {
                                Text("Add Item")
                            }
                            TextButton(onClick = onOpenImport) {
                                Text("Import Photo / PDF / Excel")
                            }
                        }
                    }
                }
            } else {
                BillSheetTable(
                    computed = computed,
                    activeCell = activeCell,
                    highlightedRowId = highlightedRowId,
                    onSelectCell = onSelectCell,
                    onMoveFocusVertical = onMoveFocusVertical,
                    onUpdateDescription = onUpdateDescription,
                    onUpdateSize = onUpdateSize,
                    onUpdateQty = onUpdateQty,
                    onUpdateUnit = onUpdateUnit,
                    onUpdateRate = onUpdateRate,
                    onResetRateOverride = onResetRateOverride,
                    onAddSubSize = onAddSubSizeRow,
                    onMoveRowUp = onMoveRowUp,
                    onMoveRowDown = onMoveRowDown,
                    onDeleteRow = onDeleteRow,
                    onRowFlagTap = { rowId ->
                        val cr = computed.rows.find { it.row.id == rowId }
                        val msg = when {
                            cr?.isSizeInvalid == true -> cr.sizeError ?: "Unreadable size."
                            cr?.row?.isFlagged == true -> cr.row.flagReason ?: "Flagged by OCR for review."
                            cr?.isDuplicateHint == true -> "Possible duplicate line (same description, size & qty)."
                            else -> "Check this row."
                        }
                        onShowMessage(msg)
                    },
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }

    if (showAddHeadingDialog) {
        AlertDialog(
            onDismissRequest = { showAddHeadingDialog = false },
            title = { Text("Add Room Heading") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = newHeadingText,
                        onValueChange = { newHeadingText = it },
                        label = { Text("Heading Name") },
                        placeholder = { Text("e.g. Pooja Room, Kitchen, Outdoor") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("new_heading_input")
                    )
                    Text(
                        text = "Quick picks:",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        ItemClassifier.COMMON_HEADINGS.forEach { preset ->
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .clickable { newHeadingText = preset }
                                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(999.dp))
                            ) {
                                Text(
                                    text = preset,
                                    style = MaterialTheme.typography.labelSmall,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onAddHeadingRow(newHeadingText.trim().ifBlank { "New Room" })
                        showAddHeadingDialog = false
                    },
                    modifier = Modifier.testTag("confirm_add_heading_btn")
                ) {
                    Text(stringResource(R.string.action_add_heading))
                }
            },
            dismissButton = {
                TextButton(onClick = { showAddHeadingDialog = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }
}
