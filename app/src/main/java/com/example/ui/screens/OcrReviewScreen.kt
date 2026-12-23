package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.domain.OcrCandidateLine
import com.example.ui.OcrReviewState
import com.example.ui.components.StatusPill
import com.example.ui.theme.LocalBillColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OcrReviewScreen(
    state: OcrReviewState,
    onBack: () -> Unit,
    onUpdateLine: (String, (OcrCandidateLine) -> OcrCandidateLine) -> Unit,
    onRemoveLine: (String) -> Unit,
    onAddManualLine: () -> Unit,
    onCommitToBill: (replaceExisting: Boolean) -> Unit
) {
    val billColors = LocalBillColors.current
    var showFlaggedOnly by remember { mutableStateOf(false) }

    val flaggedCount = remember(state.lines) { state.lines.count { it.isFlagged } }
    val selectedCount = remember(state.lines) { state.lines.count { it.included } }
    val displayedLines = remember(state.lines, showFlaggedOnly) {
        if (showFlaggedOnly) state.lines.filter { it.isFlagged } else state.lines
    }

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
                        modifier = Modifier.testTag("ocr_review_back_btn")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.action_back)
                        )
                    }
                },
                title = {
                    Column {
                        Text(
                            text = stringResource(R.string.ocr_review_title),
                            style = MaterialTheme.typography.titleLarge
                        )
                        Text(
                            text = state.sourceDescription,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                actions = {
                    IconButton(
                        onClick = onAddManualLine,
                        modifier = Modifier.testTag("ocr_add_manual_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Add,
                            contentDescription = "Add manual line"
                        )
                    }
                }
            )
        },
        bottomBar = {
            if (!state.isLoading) {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    tonalElevation = 4.dp,
                    modifier = Modifier.fillMaxWidth().navigationBarsPadding()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedButton(
                            onClick = { onCommitToBill(true) },
                            enabled = selectedCount > 0,
                            modifier = Modifier.weight(1f).testTag("ocr_replace_bill_btn")
                        ) {
                            Text("Replace Sheet", maxLines = 1)
                        }
                        Button(
                            onClick = { onCommitToBill(false) },
                            enabled = selectedCount > 0,
                            modifier = Modifier.weight(1.3f).testTag("ocr_append_bill_btn")
                        ) {
                            Text("Add $selectedCount Line(s)", maxLines = 1)
                        }
                    }
                }
            }
        }
    ) { innerPadding ->
        if (state.isLoading) {
            Box(
                modifier = Modifier.fillMaxSize().padding(innerPadding),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    CircularProgressIndicator(color = MaterialTheme.colorScheme.secondary)
                    Text(
                        text = state.progressLabel.ifBlank { "Scanning images on device…" },
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text(
                        text = "Free offline OCR — no paid API keys used",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(innerPadding),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Warning banner explaining OCR caution
                item {
                    Surface(
                        color = billColors.warningContainer,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.WarningAmber,
                                contentDescription = null,
                                tint = billColors.warningAccent
                            )
                            Text(
                                text = stringResource(R.string.ocr_review_subtitle),
                                style = MaterialTheme.typography.bodySmall,
                                color = billColors.onWarningContainer
                            )
                        }
                    }
                }

                // Thumbnail strip of uploaded photos so user can visually cross-check handwriting
                if (state.photoUris.isNotEmpty()) {
                    item {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            state.photoUris.forEachIndexed { idx, uri ->
                                Box(
                                    modifier = Modifier
                                        .size(width = 86.dp, height = 110.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(10.dp))
                                ) {
                                    AsyncImage(
                                        model = uri,
                                        contentDescription = "Uploaded note page ${idx + 1}",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                    Text(
                                        text = "P${idx + 1}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onPrimary,
                                        modifier = Modifier
                                            .align(Alignment.BottomStart)
                                            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.78f))
                                            .padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                // Filter chips
                item {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        FilterChip(
                            selected = !showFlaggedOnly,
                            onClick = { showFlaggedOnly = false },
                            label = { Text("All (${state.lines.size})") }
                        )
                        FilterChip(
                            selected = showFlaggedOnly,
                            onClick = { showFlaggedOnly = true },
                            label = { Text("Flagged ($flaggedCount)") },
                            leadingIcon = if (flaggedCount > 0) {
                                { Icon(Icons.Outlined.WarningAmber, null, Modifier.size(16.dp)) }
                            } else null
                        )
                    }
                }

                if (displayedLines.isEmpty()) {
                    item {
                        Box(
                            modifier = Modifier.fillMaxWidth().padding(32.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = if (showFlaggedOnly) "No flagged lines remaining."
                                else "No lines detected. Tap + to add entries manually.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                } else {
                    items(displayedLines, key = { it.id }) { line ->
                        OcrCandidateCard(
                            line = line,
                            onUpdate = { transform -> onUpdateLine(line.id, transform) },
                            onRemove = { onRemoveLine(line.id) }
                        )
                    }
                }

                item { Spacer(Modifier.height(72.dp)) }
            }
        }
    }
}

@Composable
private fun OcrCandidateCard(
    line: OcrCandidateLine,
    onUpdate: ((OcrCandidateLine) -> OcrCandidateLine) -> Unit,
    onRemove: () -> Unit
) {
    val billColors = LocalBillColors.current
    val borderColor = if (line.isFlagged) billColors.warningAccent else MaterialTheme.colorScheme.outlineVariant

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .border(if (line.isFlagged) 1.5.dp else 1.dp, borderColor, RoundedCornerShape(14.dp)),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (line.isFlagged) billColors.warningContainer.copy(alpha = 0.25f)
            else MaterialTheme.colorScheme.surface
        )
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Checkbox(
                        checked = line.included,
                        onCheckedChange = { checked -> onUpdate { it.copy(included = checked) } }
                    )
                    // Quick row-type toggle pills
                    RowTypeChip("Item", !line.isHeading && !line.isSubSize) {
                        onUpdate { it.copy(isHeading = false, isSubSize = false) }
                    }
                    RowTypeChip("+Size", line.isSubSize) {
                        onUpdate { it.copy(isHeading = false, isSubSize = true) }
                    }
                    RowTypeChip("Room", line.isHeading) {
                        onUpdate { it.copy(isHeading = true, isSubSize = false) }
                    }
                }
                IconButton(onClick = onRemove) {
                    Icon(
                        imageVector = Icons.Outlined.DeleteOutline,
                        contentDescription = stringResource(R.string.action_delete),
                        tint = MaterialTheme.colorScheme.error
                    )
                }
            }

            if (line.isFlagged && !line.flagReason.isNullOrBlank()) {
                StatusPill(
                    label = line.flagReason,
                    containerColor = billColors.warningContainer,
                    contentColor = billColors.onWarningContainer,
                    icon = Icons.Outlined.WarningAmber
                )
            }

            if (line.isHeading) {
                OutlinedTextField(
                    value = line.description,
                    onValueChange = { txt -> onUpdate { it.copy(description = txt, isFlagged = false, flagReason = null) } },
                    label = { Text("Room Heading") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            } else {
                OutlinedTextField(
                    value = line.description,
                    onValueChange = { txt -> onUpdate { it.copy(description = txt, isFlagged = false, flagReason = null) } },
                    label = { Text(if (line.isSubSize) "Description (leave blank to group)" else "Description") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = line.sizeText,
                        onValueChange = { txt -> onUpdate { it.copy(sizeText = txt, isFlagged = false, flagReason = null) } },
                        label = { Text("Size") },
                        placeholder = { Text("12\" x 37\"") },
                        singleLine = true,
                        modifier = Modifier.weight(1.4f)
                    )
                    OutlinedTextField(
                        value = line.qtyText,
                        onValueChange = { txt -> onUpdate { it.copy(qtyText = txt, isFlagged = false, flagReason = null) } },
                        label = { Text("Qty") },
                        singleLine = true,
                        modifier = Modifier.weight(0.7f)
                    )
                }
            }

            if (line.rawText.isNotBlank()) {
                Text(
                    text = "Raw (${line.sourcePageLabel}): ${line.rawText}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun RowTypeChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
            color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
        )
    }
}
