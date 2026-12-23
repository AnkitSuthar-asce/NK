package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ArrowDownward
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.domain.ComputedBill
import com.example.domain.ComputedRow
import com.example.domain.MeasureUnit
import com.example.domain.SizeCalculator
import com.example.ui.ActiveCell
import com.example.ui.SheetColumn
import com.example.ui.theme.LocalBillColors
import com.example.ui.theme.MonoCellBoldStyle
import com.example.ui.theme.MonoCellStyle

private data class SheetColWidths(
    val sNo: Dp,
    val description: Dp,
    val size: Dp,
    val qty: Dp,
    val area: Dp,
    val unit: Dp,
    val rate: Dp,
    val amount: Dp,
    val actions: Dp
) {
    val total: Dp get() = sNo + description + size + qty + area + unit + rate + amount + actions
}

@Composable
fun BillSheetTable(
    computed: ComputedBill,
    activeCell: ActiveCell?,
    highlightedRowId: String?,
    onSelectCell: (String, SheetColumn) -> Unit,
    onMoveFocusVertical: (String, SheetColumn, Int) -> Unit,
    onUpdateDescription: (String, String) -> Unit,
    onUpdateSize: (String, String) -> Unit,
    onUpdateQty: (String, String) -> Unit,
    onUpdateUnit: (String, MeasureUnit?) -> Unit,
    onUpdateRate: (String, String) -> Unit,
    onResetRateOverride: (String) -> Unit,
    onAddSubSize: (String) -> Unit,
    onMoveRowUp: (String) -> Unit,
    onMoveRowDown: (String) -> Unit,
    onDeleteRow: (String) -> Unit,
    onRowFlagTap: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val listState = rememberLazyListState()
    val hScroll = rememberScrollState()
    val billColors = LocalBillColors.current

    // Auto-scroll when a row is highlighted from Check Before Saving
    LaunchedEffect(highlightedRowId) {
        if (highlightedRowId != null) {
            val idx = computed.rows.indexOfFirst { it.row.id == highlightedRowId }
            if (idx >= 0) {
                listState.animateScrollToItem(idx)
            }
        }
    }

    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        val baseTotalWidth = 768.dp
        val stretch = if (maxWidth > baseTotalWidth) maxWidth / baseTotalWidth else 1f
        val cols = SheetColWidths(
            sNo = 46.dp * stretch,
            description = 190.dp * stretch,
            size = 118.dp * stretch,
            qty = 58.dp * stretch,
            area = 80.dp * stretch,
            unit = 62.dp * stretch,
            rate = 78.dp * stretch,
            amount = 90.dp * stretch,
            actions = 48.dp
        )

        val tableModifier = if (maxWidth > baseTotalWidth) {
            Modifier.fillMaxWidth()
        } else {
            Modifier.horizontalScroll(hScroll).width(cols.total)
        }

        Column(modifier = tableModifier) {
            // Sticky dark charcoal table header
            SheetHeaderRow(cols, billColors.tableHeaderBg, billColors.tableHeaderFg, billColors.gridLine)

            // Rows
            LazyColumn(
                state = listState,
                modifier = Modifier.weight(1f).fillMaxWidth()
            ) {
                itemsIndexed(
                    items = computed.rows,
                    key = { _, cr -> cr.row.id }
                ) { idx, cr ->
                    val isHighlighted = cr.row.id == highlightedRowId
                    if (cr.row.isHeading) {
                        RoomHeadingSheetRow(
                            cr = cr,
                            cols = cols,
                            canMoveUp = idx > 0,
                            canMoveDown = idx < computed.rows.lastIndex,
                            isEditing = activeCell?.rowId == cr.row.id && activeCell.column == SheetColumn.DESCRIPTION,
                            isHighlighted = isHighlighted,
                            onSelect = { onSelectCell(cr.row.id, SheetColumn.DESCRIPTION) },
                            onUpdateTitle = { onUpdateDescription(cr.row.id, it) },
                            onMoveVertical = { delta -> onMoveFocusVertical(cr.row.id, SheetColumn.DESCRIPTION, delta) },
                            onMoveUp = { onMoveRowUp(cr.row.id) },
                            onMoveDown = { onMoveRowDown(cr.row.id) },
                            onDelete = { onDeleteRow(cr.row.id) }
                        )
                    } else {
                        ItemSheetRow(
                            cr = cr,
                            cols = cols,
                            activeCell = activeCell,
                            isHighlighted = isHighlighted,
                            canMoveUp = idx > 0,
                            canMoveDown = idx < computed.rows.lastIndex,
                            onSelectCell = { col -> onSelectCell(cr.row.id, col) },
                            onMoveVertical = { col, delta -> onMoveFocusVertical(cr.row.id, col, delta) },
                            onUpdateDescription = { onUpdateDescription(cr.row.id, it) },
                            onUpdateSize = { onUpdateSize(cr.row.id, it) },
                            onUpdateQty = { onUpdateQty(cr.row.id, it) },
                            onUpdateUnit = { onUpdateUnit(cr.row.id, it) },
                            onUpdateRate = { onUpdateRate(cr.row.id, it) },
                            onResetRateOverride = { onResetRateOverride(cr.row.id) },
                            onAddSubSize = { onAddSubSize(cr.row.id) },
                            onMoveUp = { onMoveRowUp(cr.row.id) },
                            onMoveDown = { onMoveRowDown(cr.row.id) },
                            onDelete = { onDeleteRow(cr.row.id) },
                            onFlagTap = { onRowFlagTap(cr.row.id) }
                        )
                    }
                }

                // End-of-sheet TOTAL row matching PDF/Excel
                item(key = "sheet_total_row") {
                    SheetTotalRow(computed, cols, billColors.headingRowBg, billColors.gridLine)
                }
            }
        }
    }
}

@Composable
private fun SheetHeaderRow(
    cols: SheetColWidths,
    bg: Color,
    fg: Color,
    border: Color
) {
    val style = MaterialTheme.typography.labelMedium.copy(
        fontWeight = FontWeight.Bold,
        color = fg
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(40.dp)
            .background(bg)
            .border(0.5.dp, border),
        verticalAlignment = Alignment.CenterVertically
    ) {
        HeaderCell(stringResource(R.string.col_sno), cols.sNo, style, TextAlign.Center, border)
        HeaderCell(stringResource(R.string.col_description), cols.description, style, TextAlign.Left, border)
        HeaderCell(stringResource(R.string.col_size), cols.size, style, TextAlign.Center, border)
        HeaderCell(stringResource(R.string.col_qty), cols.qty, style, TextAlign.Center, border)
        HeaderCell(stringResource(R.string.col_area), cols.area, style, TextAlign.Right, border)
        HeaderCell(stringResource(R.string.col_unit), cols.unit, style, TextAlign.Center, border)
        HeaderCell(stringResource(R.string.col_rate), cols.rate, style, TextAlign.Right, border)
        HeaderCell(stringResource(R.string.col_amount), cols.amount, style, TextAlign.Right, border)
        Box(modifier = Modifier.width(cols.actions).fillMaxHeight())
    }
}

@Composable
private fun HeaderCell(text: String, width: Dp, style: TextStyle, align: TextAlign, border: Color) {
    Box(
        modifier = Modifier
            .width(width)
            .fillMaxHeight()
            .border(0.5.dp, border.copy(alpha = 0.35f))
            .padding(horizontal = 6.dp),
        contentAlignment = when (align) {
            TextAlign.Center -> Alignment.Center
            TextAlign.Right -> Alignment.CenterEnd
            else -> Alignment.CenterStart
        }
    ) {
        Text(text = text, style = style, maxLines = 1)
    }
}

@Composable
private fun RoomHeadingSheetRow(
    cr: ComputedRow,
    cols: SheetColWidths,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    isEditing: Boolean,
    isHighlighted: Boolean,
    onSelect: () -> Unit,
    onUpdateTitle: (String) -> Unit,
    onMoveVertical: (Int) -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onDelete: () -> Unit
) {
    val billColors = LocalBillColors.current
    var menuExpanded by remember { mutableStateOf(false) }
    val bg = if (isHighlighted) billColors.warningContainer else billColors.headingRowBg

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .background(bg)
            .border(0.5.dp, billColors.gridLine)
            .testTag("heading_row_${cr.row.id}"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Merged bold centered cell across all data columns
        Box(
            modifier = Modifier
                .width(cols.total - cols.actions)
                .fillMaxHeight()
                .clickable(onClick = onSelect)
                .padding(horizontal = 12.dp),
            contentAlignment = Alignment.Center
        ) {
            if (isEditing) {
                EditableCellField(
                    value = cr.row.description,
                    placeholder = "Room Heading (e.g. Pooja Room)",
                    onValueChange = onUpdateTitle,
                    textStyle = MaterialTheme.typography.titleSmall.copy(
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center,
                        color = MaterialTheme.colorScheme.onSurface
                    ),
                    keyboardType = KeyboardType.Text,
                    onMoveVertical = onMoveVertical,
                    modifier = Modifier.fillMaxWidth()
                )
            } else {
                Text(
                    text = cr.row.description.ifBlank { "Tap to name room…" },
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = if (cr.row.description.isBlank()) MaterialTheme.colorScheme.onSurfaceVariant
                    else MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center,
                    maxLines = 1
                )
            }
        }

        Box(modifier = Modifier.width(cols.actions), contentAlignment = Alignment.Center) {
            IconButton(
                onClick = { menuExpanded = true },
                modifier = Modifier.testTag("heading_menu_${cr.row.id}")
            ) {
                Icon(
                    imageVector = Icons.Outlined.MoreVert,
                    contentDescription = stringResource(R.string.cd_more_options),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }
            DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.action_move_up)) },
                    leadingIcon = { Icon(Icons.Outlined.ArrowUpward, null) },
                    enabled = canMoveUp,
                    onClick = { menuExpanded = false; onMoveUp() }
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.action_move_down)) },
                    leadingIcon = { Icon(Icons.Outlined.ArrowDownward, null) },
                    enabled = canMoveDown,
                    onClick = { menuExpanded = false; onMoveDown() }
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.action_delete), color = MaterialTheme.colorScheme.error) },
                    leadingIcon = { Icon(Icons.Outlined.DeleteOutline, null, tint = MaterialTheme.colorScheme.error) },
                    onClick = { menuExpanded = false; onDelete() }
                )
            }
        }
    }
}

@Composable
private fun ItemSheetRow(
    cr: ComputedRow,
    cols: SheetColWidths,
    activeCell: ActiveCell?,
    isHighlighted: Boolean,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onSelectCell: (SheetColumn) -> Unit,
    onMoveVertical: (SheetColumn, Int) -> Unit,
    onUpdateDescription: (String) -> Unit,
    onUpdateSize: (String) -> Unit,
    onUpdateQty: (String) -> Unit,
    onUpdateUnit: (MeasureUnit?) -> Unit,
    onUpdateRate: (String) -> Unit,
    onResetRateOverride: () -> Unit,
    onAddSubSize: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onDelete: () -> Unit,
    onFlagTap: () -> Unit
) {
    val billColors = LocalBillColors.current
    var rowMenuExpanded by remember { mutableStateOf(false) }
    var unitMenuExpanded by remember { mutableStateOf(false) }

    val rowBg = when {
        isHighlighted -> billColors.warningContainer
        cr.isSizeInvalid -> MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.35f)
        cr.row.isFlagged -> billColors.warningContainer.copy(alpha = 0.45f)
        cr.isDuplicateHint -> billColors.warningContainer.copy(alpha = 0.25f)
        cr.row.isSubSize -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.25f)
        else -> MaterialTheme.colorScheme.surface
    }

    val isActiveRow = activeCell?.rowId == cr.row.id

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
            .background(rowBg)
            .border(0.5.dp, billColors.gridLine)
            .testTag("item_row_${cr.row.id}"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // S.No (shown once per item)
        Box(
            modifier = Modifier
                .width(cols.sNo)
                .fillMaxHeight()
                .border(0.5.dp, billColors.gridLine.copy(alpha = 0.6f))
                .padding(horizontal = 4.dp, vertical = 12.dp),
            contentAlignment = Alignment.Center
        ) {
            if (cr.displaySNo != null) {
                Text(
                    text = cr.displaySNo.toString(),
                    style = MonoCellStyle.copy(fontWeight = FontWeight.Medium),
                    color = MaterialTheme.colorScheme.onSurface
                )
            } else {
                Text(
                    text = "└",
                    style = MonoCellStyle,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                )
            }
        }

        // Description (shown once per item; sub-size row stays visually blank unless edited)
        EditableCellBox(
            width = cols.description,
            isActive = isActiveRow && activeCell?.column == SheetColumn.DESCRIPTION,
            border = billColors.gridLine,
            alignment = Alignment.CenterStart,
            onClick = { onSelectCell(SheetColumn.DESCRIPTION) },
            modifier = Modifier.testTag("cell_desc_${cr.row.id}")
        ) {
            if (isActiveRow && activeCell?.column == SheetColumn.DESCRIPTION) {
                EditableCellField(
                    value = cr.row.description,
                    placeholder = if (cr.row.isSubSize) "Same as above" else "Item name",
                    onValueChange = onUpdateDescription,
                    textStyle = MaterialTheme.typography.bodySmall.copy(
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurface
                    ),
                    keyboardType = KeyboardType.Text,
                    onMoveVertical = { delta -> onMoveVertical(SheetColumn.DESCRIPTION, delta) },
                    modifier = Modifier.fillMaxWidth()
                )
            } else {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (cr.row.isFlagged || cr.isDuplicateHint) {
                        Icon(
                            imageVector = Icons.Outlined.WarningAmber,
                            contentDescription = stringResource(R.string.cd_flagged_warning),
                            tint = billColors.warningAccent,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .size(16.dp)
                                .clickable(onClick = onFlagTap)
                        )
                    }
                    Text(
                        text = when {
                            cr.row.isSubSize && cr.row.description.isBlank() -> ""
                            cr.displayDescription.isBlank() -> "Tap to edit"
                            else -> cr.displayDescription
                        },
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp),
                        color = if (cr.displayDescription.isBlank()) MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f)
                        else MaterialTheme.colorScheme.onSurface,
                        maxLines = 2
                    )
                }
            }
        }

        // Size
        EditableCellBox(
            width = cols.size,
            isActive = isActiveRow && activeCell?.column == SheetColumn.SIZE,
            border = if (cr.isSizeInvalid) MaterialTheme.colorScheme.error else billColors.gridLine,
            alignment = Alignment.Center,
            onClick = { onSelectCell(SheetColumn.SIZE) },
            modifier = Modifier.testTag("cell_size_${cr.row.id}")
        ) {
            if (isActiveRow && activeCell?.column == SheetColumn.SIZE) {
                EditableCellField(
                    value = cr.row.sizeText,
                    placeholder = "12\" x 37\"",
                    onValueChange = onUpdateSize,
                    textStyle = MonoCellStyle.copy(
                        textAlign = TextAlign.Center,
                        color = MaterialTheme.colorScheme.onSurface
                    ),
                    keyboardType = KeyboardType.Text,
                    onMoveVertical = { delta -> onMoveVertical(SheetColumn.SIZE, delta) },
                    modifier = Modifier.fillMaxWidth()
                )
            } else {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    if (cr.isSizeInvalid) {
                        Icon(
                            imageVector = Icons.Outlined.ErrorOutline,
                            contentDescription = cr.sizeError ?: "Invalid size",
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                    Text(
                        text = cr.row.sizeText.ifBlank { "— (Nos)" },
                        style = MonoCellStyle,
                        color = when {
                            cr.isSizeInvalid -> MaterialTheme.colorScheme.error
                            cr.row.sizeText.isBlank() -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                            else -> MaterialTheme.colorScheme.onSurface
                        },
                        maxLines = 1
                    )
                }
            }
        }

        // Qty
        EditableCellBox(
            width = cols.qty,
            isActive = isActiveRow && activeCell?.column == SheetColumn.QTY,
            border = billColors.gridLine,
            alignment = Alignment.Center,
            onClick = { onSelectCell(SheetColumn.QTY) },
            modifier = Modifier.testTag("cell_qty_${cr.row.id}")
        ) {
            val qtyStr = SizeCalculator.formatDecimal(cr.row.qty, alwaysTwoDecimals = false)
            if (isActiveRow && activeCell?.column == SheetColumn.QTY) {
                EditableCellField(
                    value = qtyStr,
                    placeholder = "1",
                    onValueChange = onUpdateQty,
                    textStyle = MonoCellStyle.copy(
                        textAlign = TextAlign.Center,
                        color = MaterialTheme.colorScheme.onSurface
                    ),
                    keyboardType = KeyboardType.Decimal,
                    onMoveVertical = { delta -> onMoveVertical(SheetColumn.QTY, delta) },
                    modifier = Modifier.fillMaxWidth()
                )
            } else {
                Text(
                    text = qtyStr,
                    style = MonoCellStyle,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1
                )
            }
        }

        // Area (computed HALF_EVEN)
        Box(
            modifier = Modifier
                .width(cols.area)
                .fillMaxHeight()
                .border(0.5.dp, billColors.gridLine.copy(alpha = 0.6f))
                .padding(horizontal = 6.dp, vertical = 12.dp),
            contentAlignment = Alignment.CenterEnd
        ) {
            Text(
                text = if (cr.isSizeInvalid) "ERR" else SizeCalculator.formatDecimal(cr.areaRounded, true),
                style = MonoCellStyle.copy(fontWeight = FontWeight.Medium),
                color = if (cr.isSizeInvalid) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                maxLines = 1
            )
        }

        // Unit (tap to pick Auto / Sft / Rft / Nos)
        Box(
            modifier = Modifier
                .width(cols.unit)
                .fillMaxHeight()
                .border(0.5.dp, billColors.gridLine.copy(alpha = 0.6f))
                .clickable { unitMenuExpanded = true }
                .padding(horizontal = 4.dp, vertical = 12.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = cr.unit.label,
                style = MaterialTheme.typography.labelMedium.copy(
                    fontWeight = if (cr.row.unitOverride != null) FontWeight.Bold else FontWeight.Medium
                ),
                color = if (cr.row.unitOverride != null) MaterialTheme.colorScheme.secondary
                else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
            DropdownMenu(expanded = unitMenuExpanded, onDismissRequest = { unitMenuExpanded = false }) {
                DropdownMenuItem(
                    text = { Text("Auto (${SizeCalculator.parseAndCalculate(cr.row.sizeText, cr.row.qty).unit.label})") },
                    onClick = { unitMenuExpanded = false; onUpdateUnit(null) }
                )
                MeasureUnit.entries.forEach { u ->
                    DropdownMenuItem(
                        text = { Text(u.label) },
                        onClick = { unitMenuExpanded = false; onUpdateUnit(u) }
                    )
                }
            }
        }

        // Rate (with subtle amber override dot)
        EditableCellBox(
            width = cols.rate,
            isActive = isActiveRow && activeCell?.column == SheetColumn.RATE,
            border = billColors.gridLine,
            alignment = Alignment.CenterEnd,
            onClick = { onSelectCell(SheetColumn.RATE) },
            modifier = Modifier.testTag("cell_rate_${cr.row.id}")
        ) {
            val rateStr = cr.effectiveRate?.let { SizeCalculator.formatDecimal(it, true) } ?: ""
            if (isActiveRow && activeCell?.column == SheetColumn.RATE) {
                EditableCellField(
                    value = cr.row.rate?.stripTrailingZeros()?.toPlainString() ?: "",
                    placeholder = "0",
                    onValueChange = onUpdateRate,
                    textStyle = MonoCellStyle.copy(
                        textAlign = TextAlign.Right,
                        color = MaterialTheme.colorScheme.onSurface
                    ),
                    keyboardType = KeyboardType.Decimal,
                    onMoveVertical = { delta -> onMoveVertical(SheetColumn.RATE, delta) },
                    modifier = Modifier.fillMaxWidth()
                )
            } else {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    if (cr.row.isRateOverridden) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.secondary)
                        )
                    }
                    Text(
                        text = if (rateStr.isBlank()) "Set" else rateStr,
                        style = MonoCellStyle,
                        color = if (rateStr.isBlank()) billColors.warningAccent
                        else MaterialTheme.colorScheme.onSurface,
                        maxLines = 1
                    )
                }
            }
        }

        // Amount (computed rounded area x rate)
        Box(
            modifier = Modifier
                .width(cols.amount)
                .fillMaxHeight()
                .border(0.5.dp, billColors.gridLine.copy(alpha = 0.6f))
                .padding(horizontal = 6.dp, vertical = 12.dp),
            contentAlignment = Alignment.CenterEnd
        ) {
            Text(
                text = SizeCalculator.formatDecimal(cr.amount, true),
                style = MonoCellStyle.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.primary,
                maxLines = 1
            )
        }

        // Row Actions menu (48.dp touch target)
        Box(
            modifier = Modifier.width(cols.actions).fillMaxHeight(),
            contentAlignment = Alignment.Center
        ) {
            IconButton(
                onClick = { rowMenuExpanded = true },
                modifier = Modifier.testTag("row_menu_${cr.row.id}")
            ) {
                Icon(
                    imageVector = Icons.Outlined.MoreVert,
                    contentDescription = stringResource(R.string.cd_more_options),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }
            DropdownMenu(expanded = rowMenuExpanded, onDismissRequest = { rowMenuExpanded = false }) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.cd_add_subsize)) },
                    leadingIcon = { Icon(Icons.Outlined.Add, null) },
                    onClick = { rowMenuExpanded = false; onAddSubSize() }
                )
                if (cr.row.isRateOverridden) {
                    DropdownMenuItem(
                        text = { Text("Use group rate") },
                        onClick = { rowMenuExpanded = false; onResetRateOverride() }
                    )
                }
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.action_move_up)) },
                    leadingIcon = { Icon(Icons.Outlined.ArrowUpward, null) },
                    enabled = canMoveUp,
                    onClick = { rowMenuExpanded = false; onMoveUp() }
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.action_move_down)) },
                    leadingIcon = { Icon(Icons.Outlined.ArrowDownward, null) },
                    enabled = canMoveDown,
                    onClick = { rowMenuExpanded = false; onMoveDown() }
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.action_delete), color = MaterialTheme.colorScheme.error) },
                    leadingIcon = { Icon(Icons.Outlined.DeleteOutline, null, tint = MaterialTheme.colorScheme.error) },
                    onClick = { rowMenuExpanded = false; onDelete() }
                )
            }
        }
    }
}

@Composable
private fun SheetTotalRow(
    computed: ComputedBill,
    cols: SheetColWidths,
    bg: Color,
    border: Color
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(44.dp)
            .background(bg)
            .border(1.dp, border),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .width(cols.sNo + cols.description + cols.size + cols.qty + cols.area + cols.unit + cols.rate)
                .fillMaxHeight()
                .padding(horizontal = 10.dp),
            contentAlignment = Alignment.CenterEnd
        ) {
            Text(
                text = stringResource(R.string.label_total),
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onSurface
            )
        }
        Box(
            modifier = Modifier
                .width(cols.amount)
                .fillMaxHeight()
                .border(0.5.dp, border)
                .padding(horizontal = 6.dp),
            contentAlignment = Alignment.CenterEnd
        ) {
            Text(
                text = formatIndianAmount(computed.totalAmount),
                style = MonoCellBoldStyle,
                color = MaterialTheme.colorScheme.primary,
                maxLines = 1
            )
        }
        Box(modifier = Modifier.width(cols.actions))
    }
    HorizontalDivider(color = Color.Transparent, thickness = 72.dp)
}

@Composable
private fun EditableCellBox(
    width: Dp,
    isActive: Boolean,
    border: Color,
    alignment: Alignment,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val activeBorder = MaterialTheme.colorScheme.secondary
    Box(
        modifier = modifier
            .width(width)
            .fillMaxHeight()
            .clickable(onClick = onClick)
            .border(
                width = if (isActive) 1.8.dp else 0.5.dp,
                color = if (isActive) activeBorder else border.copy(alpha = 0.6f)
            )
            .background(if (isActive) MaterialTheme.colorScheme.surface else Color.Transparent)
            .padding(horizontal = 6.dp, vertical = 12.dp),
        contentAlignment = alignment
    ) {
        content()
    }
}

@Composable
private fun EditableCellField(
    value: String,
    placeholder: String,
    onValueChange: (String) -> Unit,
    textStyle: TextStyle,
    keyboardType: KeyboardType,
    onMoveVertical: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        focusRequester.requestFocus()
    }

    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        textStyle = textStyle,
        singleLine = true,
        cursorBrush = SolidColor(MaterialTheme.colorScheme.secondary),
        keyboardOptions = KeyboardOptions(
            keyboardType = keyboardType,
            imeAction = ImeAction.Next
        ),
        keyboardActions = KeyboardActions(
            onNext = { onMoveVertical(1) },
            onDone = { onMoveVertical(1) }
        ),
        modifier = modifier
            .focusRequester(focusRequester)
            .clip(RoundedCornerShape(4.dp))
            .onPreviewKeyEvent { keyEvent ->
                if (keyEvent.type == KeyEventType.KeyDown) {
                    when (keyEvent.key) {
                        Key.Enter, Key.NumPadEnter, Key.DirectionDown -> {
                            onMoveVertical(1)
                            true
                        }
                        Key.DirectionUp -> {
                            onMoveVertical(-1)
                            true
                        }
                        else -> false
                    }
                } else false
            },
        decorationBox = { innerTextField ->
            Box(contentAlignment = Alignment.CenterStart) {
                if (value.isEmpty()) {
                    Text(
                        text = placeholder,
                        style = textStyle.copy(color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)),
                        maxLines = 1
                    )
                }
                innerTextField()
            }
        }
    )
}
