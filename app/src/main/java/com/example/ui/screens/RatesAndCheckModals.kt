package com.example.ui.screens

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.TableChart
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.domain.CheckIssue
import com.example.domain.IssueSeverity
import com.example.domain.RateGroup
import com.example.ui.components.StatusPill
import com.example.ui.theme.LocalBillColors
import java.math.BigDecimal

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RatesByTypeSheet(
    groups: List<RateGroup>,
    onDismiss: () -> Unit,
    onApplyRates: (Map<String, BigDecimal?>, keepOverridden: Boolean) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val edits = remember(groups) {
        mutableStateMapOf<String, String>().apply {
            groups.forEach { g ->
                put(g.key, g.currentRate?.stripTrailingZeros()?.toPlainString() ?: "")
            }
        }
    }
    var keepOverridden by remember { mutableStateOf(true) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = stringResource(R.string.rates_title),
                style = MaterialTheme.typography.headlineSmall
            )
            Text(
                text = stringResource(R.string.rates_subtitle),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Keep individually overridden lines",
                    style = MaterialTheme.typography.bodyMedium
                )
                Switch(
                    checked = keepOverridden,
                    onCheckedChange = { keepOverridden = it }
                )
            }

            if (groups.isEmpty()) {
                Text(
                    text = "Add items to your bill sheet first to group rates by type.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 20.dp)
                )
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxWidth().heightIn(max = 380.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(groups, key = { it.key }) { g ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = g.itemType,
                                        style = MaterialTheme.typography.titleSmall
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Text(
                                            text = "${g.lineCount} line(s) • ${g.unit.label}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        if (g.overriddenCount > 0) {
                                            Text(
                                                text = "(${g.overriddenCount} custom)",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.secondary
                                            )
                                        }
                                    }
                                    if (g.sampleDescriptions.isNotEmpty()) {
                                        Text(
                                            text = g.sampleDescriptions.joinToString(", "),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
                                            maxLines = 1
                                        )
                                    }
                                }

                                OutlinedTextField(
                                    value = edits[g.key].orEmpty(),
                                    onValueChange = { edits[g.key] = it },
                                    label = { Text("Rate/${g.unit.label}") },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    modifier = Modifier.width(116.dp).testTag("rate_input_${g.key}")
                                )
                            }
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f)
                ) {
                    Text(stringResource(R.string.action_cancel))
                }
                Button(
                    onClick = {
                        val parsed = edits.mapValues { (_, v) ->
                            v.trim().takeIf { it.isNotEmpty() }?.toBigDecimalOrNull()
                        }
                        onApplyRates(parsed, keepOverridden)
                        onDismiss()
                    },
                    enabled = groups.isNotEmpty(),
                    modifier = Modifier.weight(1.3f).testTag("apply_rates_btn")
                ) {
                    Text(stringResource(R.string.action_apply_rates))
                }
            }
        }
    }
}

@Composable
fun CheckBeforeSaveDialog(
    issues: List<CheckIssue>,
    onDismiss: () -> Unit,
    onJumpToRow: (String) -> Unit,
    onSaveAnyway: () -> Unit
) {
    val billColors = LocalBillColors.current
    val grouped = remember(issues) { issues.groupBy { it.category } }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = if (issues.isEmpty()) Icons.Outlined.CheckCircle else Icons.Outlined.WarningAmber,
                    contentDescription = null,
                    tint = if (issues.isEmpty()) billColors.verifiedAccent else billColors.warningAccent
                )
                Text(stringResource(R.string.check_before_saving_title))
            }
        },
        text = {
            if (issues.isEmpty()) {
                Text(
                    text = stringResource(R.string.check_all_clear),
                    style = MaterialTheme.typography.bodyMedium
                )
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxWidth().heightIn(max = 360.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    grouped.forEach { (category, list) ->
                        item {
                            Text(
                                text = "${category.title} (${list.size})",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        items(list, key = { it.id }) { issue ->
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = if (issue.severity == IssueSeverity.ERROR)
                                    MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.45f)
                                else billColors.warningContainer.copy(alpha = 0.55f),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable(enabled = issue.rowId != null) {
                                        issue.rowId?.let {
                                            onDismiss()
                                            onJumpToRow(it)
                                        }
                                    }
                            ) {
                                Row(
                                    modifier = Modifier.padding(10.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = if (issue.severity == IssueSeverity.ERROR)
                                            Icons.Outlined.ErrorOutline else Icons.Outlined.WarningAmber,
                                        contentDescription = null,
                                        tint = if (issue.severity == IssueSeverity.ERROR)
                                            MaterialTheme.colorScheme.error else billColors.warningAccent,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(
                                        text = issue.message,
                                        style = MaterialTheme.typography.bodySmall,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSaveAnyway()
                    onDismiss()
                },
                modifier = Modifier.testTag("check_save_confirm_btn")
            ) {
                Text(if (issues.isEmpty()) stringResource(R.string.action_save) else stringResource(R.string.action_save_anyway))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_close_or_fix))
            }
        }
    )
}

@Composable
fun ImportSourceDialog(
    onDismiss: () -> Unit,
    onTakePhoto: () -> Unit,
    onUploadPhotos: () -> Unit,
    onImportPdf: () -> Unit,
    onImportExcel: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Import Measurements") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Free AI Vision reads handwritten photos (with offline OCR backup). Typed PDFs and Excel files load directly.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(4.dp))
                OptionRow("Take a Photo", "Capture handwritten notebook page", Icons.Outlined.CameraAlt) {
                    onDismiss(); onTakePhoto()
                }
                OptionRow("Upload Several Photos", "Batch-scan multiple notebook pages", Icons.Outlined.PhotoLibrary) {
                    onDismiss(); onUploadPhotos()
                }
                OptionRow("Import PDF", "Reads typed PDF, scanned PDF, or exported bill", Icons.Outlined.Description) {
                    onDismiss(); onImportPdf()
                }
                OptionRow("Import Excel (.xlsx / .csv)", "Restores exported Excel bill with exact data", Icons.Outlined.TableChart) {
                    onDismiss(); onImportExcel()
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    )
}

@Composable
fun ExportFormatDialog(
    onDismiss: () -> Unit,
    onPreviewPdf: () -> Unit,
    onSharePdf: () -> Unit,
    onSavePdfToDevice: () -> Unit,
    onShareExcel: () -> Unit,
    onSaveExcelToDevice: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Export NK Wood Work Bill") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                StatusPill(
                    label = "Clean A4 format, merged headings & re-import support",
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                )

                OutlinedButton(
                    onClick = { onDismiss(); onPreviewPdf() },
                    modifier = Modifier.fillMaxWidth().testTag("export_preview_pdf_btn")
                ) {
                    Icon(Icons.Outlined.Visibility, null, Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Preview Bill (A4)")
                }

                Text("PDF Invoice (A4)", style = MaterialTheme.typography.titleSmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { onDismiss(); onSavePdfToDevice() },
                        modifier = Modifier.weight(1f).testTag("export_save_pdf_btn")
                    ) {
                        Text("Save PDF")
                    }
                    Button(
                        onClick = { onDismiss(); onSharePdf() },
                        modifier = Modifier.weight(1f).testTag("export_share_pdf_btn")
                    ) {
                        Icon(Icons.Outlined.Share, null, Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Share")
                    }
                }

                HorizontalDivider()

                Text("Excel Workbook (.xlsx with live formulas)", style = MaterialTheme.typography.titleSmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { onDismiss(); onSaveExcelToDevice() },
                        modifier = Modifier.weight(1f).testTag("export_save_excel_btn")
                    ) {
                        Text("Save .xlsx")
                    }
                    Button(
                        onClick = { onDismiss(); onShareExcel() },
                        modifier = Modifier.weight(1f).testTag("export_share_excel_btn")
                    ) {
                        Icon(Icons.Outlined.Share, null, Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Share")
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    )
}

@Composable
private fun OptionRow(
    title: String,
    subtitle: String,
    icon: ImageVector,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(12.dp))
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.secondary,
                modifier = Modifier.size(22.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold))
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
