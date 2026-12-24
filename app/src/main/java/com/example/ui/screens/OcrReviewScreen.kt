package com.example.ui.screens

import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.AutoFixHigh
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.MeetingRoom
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material.icons.outlined.ZoomIn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.example.R
import com.example.data.io.OcrEnhanceMode
import com.example.domain.MeasureUnit
import com.example.domain.OcrCandidateLine
import com.example.domain.OcrLineParser
import com.example.domain.SizeCalculator
import com.example.ui.OcrReviewState
import com.example.ui.theme.LocalBillColors
import com.example.ui.theme.MonoCellStyle
import java.math.BigDecimal

private enum class OcrExcelCol {
    DESCRIPTION,
    SIZE,
    QTY
}

private data class OcrActiveCell(
    val lineId: String,
    val col: OcrExcelCol
)

private data class OcrColWidths(
    val check: Dp,
    val sNo: Dp,
    val description: Dp,
    val size: Dp,
    val qty: Dp,
    val area: Dp,
    val delete: Dp
) {
    val total: Dp get() = check + sNo + description + size + qty + area + delete
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OcrReviewScreen(
    state: OcrReviewState,
    onBack: () -> Unit,
    onRescanAiVision: () -> Unit,
    onRescanMode: (OcrEnhanceMode) -> Unit,
    onRestoreNoiseLine: (String) -> Unit,
    onUpdateLine: (String, (OcrCandidateLine) -> OcrCandidateLine) -> Unit,
    onRemoveLine: (String) -> Unit,
    onAddManualLine: () -> Unit,
    onAddManualHeading: () -> Unit,
    onCommitToBill: (replaceExisting: Boolean) -> Unit
) {
    val billColors = LocalBillColors.current
    var showFlaggedOnly by remember { mutableStateOf(false) }
    var showNoiseDrawer by remember { mutableStateOf(false) }
    var showPhotos by remember { mutableStateOf(true) }
    var showOfflineModes by remember { mutableStateOf(false) }
    var zoomedPhotoIndex by remember { mutableStateOf<Int?>(null) }
    var activeCell by remember { mutableStateOf<OcrActiveCell?>(null) }
    var inspectingLineId by remember { mutableStateOf<String?>(null) }

    val flaggedCount = remember(state.lines) { state.lines.count { it.isFlagged } }
    val selectedCount = remember(state.lines) { state.lines.count { it.included } }
    val missingDescCount = remember(state.lines) {
        state.lines.count { it.included && !it.isHeading && it.description.isBlank() }
    }
    val displayedLines = remember(state.lines, showFlaggedOnly) {
        if (showFlaggedOnly) state.lines.filter { it.isFlagged } else state.lines
    }

    // Sequential S.No across all included item rows (matching final PDF numbering)
    val serialMap = remember(state.lines) {
        val map = mutableMapOf<String, Int>()
        var sNo = 0
        for (line in state.lines) {
            if (!line.isHeading && line.included) {
                sNo += 1
                map[line.id] = sNo
            }
        }
        map
    }

    fun moveFocusVertical(lineId: String, col: OcrExcelCol, delta: Int) {
        val startIdx = displayedLines.indexOfFirst { it.id == lineId }
        if (startIdx < 0) return
        var idx = startIdx + delta
        while (idx in displayedLines.indices) {
            val target = displayedLines[idx]
            if (col == OcrExcelCol.DESCRIPTION || !target.isHeading) {
                activeCell = OcrActiveCell(target.id, col)
                return
            }
            idx += delta
        }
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
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = state.sourceDescription,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                },
                actions = {
                    if (state.photoUris.isNotEmpty()) {
                        IconButton(
                            onClick = { showPhotos = !showPhotos },
                            modifier = Modifier.testTag("ocr_toggle_photos_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.PhotoLibrary,
                                contentDescription = if (showPhotos) "Hide photos" else "Show photos",
                                tint = if (showPhotos) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    IconButton(
                        onClick = onAddManualLine,
                        modifier = Modifier.testTag("ocr_add_manual_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Add,
                            contentDescription = "Add item row"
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
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        HorizontalDivider(color = billColors.gridLine)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedButton(
                                onClick = { onCommitToBill(true) },
                                enabled = selectedCount > 0,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("ocr_replace_bill_btn")
                            ) {
                                Text("Replace Sheet", maxLines = 1)
                            }
                            Button(
                                onClick = { onCommitToBill(false) },
                                enabled = selectedCount > 0,
                                modifier = Modifier
                                    .weight(1.3f)
                                    .testTag("ocr_append_bill_btn")
                            ) {
                                Text("Add $selectedCount Line(s)", maxLines = 1)
                            }
                        }
                    }
                }
            }
        }
    ) { innerPadding ->
        if (state.isLoading) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    modifier = Modifier.padding(24.dp)
                ) {
                    CircularProgressIndicator(color = MaterialTheme.colorScheme.secondary)
                    Text(
                        text = state.progressLabel.ifBlank { "Cleaning & scanning photos…" },
                        style = MaterialTheme.typography.titleMedium,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        text = if (state.usingAiVision)
                            "Reading handwriting, sizes (in inches) & room headings…"
                        else
                            "Removing ruled lines & ink bleed-through offline…",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                }
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                // Transparent error banner if AI Vision or Offline OCR failed
                if (!state.errorMessage.isNullOrBlank()) {
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("ocr_error_banner")
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.ErrorOutline,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = state.errorMessage,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            if (state.photoUris.isNotEmpty()) {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(onClick = onRescanAiVision) {
                                        Icon(Icons.Outlined.Refresh, null, Modifier.size(16.dp))
                                        Spacer(Modifier.size(4.dp))
                                        Text("Retry AI Vision")
                                    }
                                    OutlinedButton(onClick = { onRescanMode(OcrEnhanceMode.NOTEBOOK_CLEAN) }) {
                                        Text("Use Offline OCR")
                                    }
                                }
                            }
                        }
                    }
                }

                // Compact zoomable photo strip (toggleable for max spreadsheet room)
                if (state.photoUris.isNotEmpty() && showPhotos) {
                    Surface(color = MaterialTheme.colorScheme.surface) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            state.photoUris.forEachIndexed { idx, uri ->
                                Box(
                                    modifier = Modifier
                                        .size(width = 56.dp, height = 68.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(8.dp))
                                        .clickable { zoomedPhotoIndex = idx }
                                        .testTag("ocr_photo_thumb_$idx")
                                ) {
                                    val enhancedBmp = state.enhancedPreviews.getOrNull(idx)
                                    if (enhancedBmp != null && !enhancedBmp.isRecycled) {
                                        Image(
                                            bitmap = enhancedBmp.asImageBitmap(),
                                            contentDescription = "Cleaned note page ${idx + 1}",
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    } else {
                                        AsyncImage(
                                            model = uri,
                                            contentDescription = "Uploaded note page ${idx + 1}",
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    }
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .padding(2.dp)
                                            .background(Color.Black.copy(alpha = 0.55f), RoundedCornerShape(4.dp))
                                            .padding(2.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.ZoomIn,
                                            contentDescription = "Zoom photo",
                                            tint = Color.White,
                                            modifier = Modifier.size(11.dp)
                                        )
                                    }
                                    Text(
                                        text = "P${idx + 1}",
                                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                        color = MaterialTheme.colorScheme.onPrimary,
                                        textAlign = TextAlign.Center,
                                        modifier = Modifier
                                            .align(Alignment.BottomStart)
                                            .fillMaxWidth()
                                            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.82f))
                                            .padding(vertical = 1.dp)
                                    )
                                }
                            }
                        }
                    }
                    HorizontalDivider(color = billColors.gridLine)
                }

                // Compact single-row toolbar: filters, engines, + Row, + Room
                Surface(color = MaterialTheme.colorScheme.surface) {
                    Column {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                                .padding(horizontal = 12.dp, vertical = 4.dp),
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
                            if (state.photoUris.isNotEmpty()) {
                                FilterChip(
                                    selected = state.usingAiVision,
                                    onClick = onRescanAiVision,
                                    label = { Text("AI Vision") },
                                    leadingIcon = {
                                        Icon(Icons.Outlined.AutoAwesome, null, Modifier.size(16.dp))
                                    },
                                    modifier = Modifier.testTag("ocr_mode_AI_VISION")
                                )
                                FilterChip(
                                    selected = !state.usingAiVision || showOfflineModes,
                                    onClick = { showOfflineModes = !showOfflineModes },
                                    label = { Text("Offline") },
                                    leadingIcon = {
                                        Icon(Icons.Outlined.AutoFixHigh, null, Modifier.size(16.dp))
                                    }
                                )
                            }
                            if (state.filteredNoiseLines.isNotEmpty()) {
                                FilterChip(
                                    selected = showNoiseDrawer,
                                    onClick = { showNoiseDrawer = !showNoiseDrawer },
                                    label = { Text("Noise (${state.filteredNoiseLines.size})") }
                                )
                            }
                            OutlinedButton(
                                onClick = onAddManualLine,
                                modifier = Modifier.testTag("ocr_toolbar_add_row_btn")
                            ) {
                                Icon(Icons.Outlined.Add, null, Modifier.size(16.dp))
                                Spacer(Modifier.size(4.dp))
                                Text("Row")
                            }
                            OutlinedButton(
                                onClick = onAddManualHeading,
                                modifier = Modifier.testTag("ocr_add_room_btn")
                            ) {
                                Icon(Icons.Outlined.MeetingRoom, null, Modifier.size(16.dp))
                                Spacer(Modifier.size(4.dp))
                                Text("Room")
                            }
                        }

                        if (state.photoUris.isNotEmpty() && showOfflineModes) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState())
                                    .padding(horizontal = 12.dp, vertical = 2.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OcrEnhanceMode.entries.forEach { mode ->
                                    FilterChip(
                                        selected = !state.usingAiVision && state.enhanceMode == mode,
                                        onClick = { onRescanMode(mode) },
                                        label = { Text("${mode.label} (Offline)") },
                                        modifier = Modifier.testTag("ocr_mode_${mode.name}")
                                    )
                                }
                            }
                        }
                    }
                }

                // Optional gentle inline hint bar when missing description or flagged rows exist
                if (missingDescCount > 0 || (flaggedCount > 0 && !showFlaggedOnly)) {
                    Surface(
                        color = billColors.warningContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.WarningAmber,
                                contentDescription = null,
                                tint = billColors.warningAccent,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = when {
                                    missingDescCount > 0 ->
                                        "$missingDescCount row(s) missing description. Tap any cell to edit, or tap ⚠ for details."
                                    else ->
                                        "Tap any cell to edit like Excel. Tap ⚠ on highlighted rows to check or fix."
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = billColors.onWarningContainer,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }

                // Optional inspectable noise drawer
                if (showNoiseDrawer && state.filteredNoiseLines.isNotEmpty()) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 140.dp)
                    ) {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            item {
                                Text(
                                    text = "Auto-filtered ruled-line fragments (tap Restore to add):",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            itemsIndexed(state.filteredNoiseLines) { _, noiseText ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = noiseText,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.weight(1f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    TextButton(onClick = { onRestoreNoiseLine(noiseText) }) {
                                        Icon(Icons.Outlined.Restore, null, Modifier.size(15.dp))
                                        Spacer(Modifier.size(4.dp))
                                        Text("Restore")
                                    }
                                }
                            }
                        }
                    }
                }

                HorizontalDivider(color = billColors.gridLine)

                // Scrollable Excel-style spreadsheet table
                if (displayedLines.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .padding(32.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = when {
                                    showFlaggedOnly -> "No flagged lines remaining."
                                    state.usingAiVision && !state.errorMessage.isNullOrBlank() ->
                                        "AI Vision could not finish reading these photos. Use Retry AI Vision or Use Offline OCR above."
                                    state.usingAiVision -> "No readable lines found."
                                    else -> "No readable lines found with ${state.enhanceMode.label}."
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                            if (!showFlaggedOnly && !state.usingAiVision && state.photoUris.isNotEmpty()) {
                                OutlinedButton(onClick = { onRescanMode(OcrEnhanceMode.SOFT_CONTRAST) }) {
                                    Text("Try Soft Contrast")
                                }
                            }
                        }
                    }
                } else {
                    OcrExcelTable(
                        lines = displayedLines,
                        serialMap = serialMap,
                        activeCell = activeCell,
                        onSelectCell = { lineId, col -> activeCell = OcrActiveCell(lineId, col) },
                        onMoveFocusVertical = ::moveFocusVertical,
                        onUpdateLine = onUpdateLine,
                        onRemoveLine = onRemoveLine,
                        onInspectLine = { inspectingLineId = it },
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .testTag("ocr_excel_table")
                    )
                }
            }
        }
    }

    // Row inspector dialog for flagged lines / type switch / raw OCR source
    inspectingLineId?.let { lineId ->
        val line = state.lines.firstOrNull { it.id == lineId }
        if (line != null) {
            OcrRowInspectDialog(
                line = line,
                onDismiss = { inspectingLineId = null },
                onApplySuggestedSize = { suggested ->
                    onUpdateLine(line.id) {
                        it.copy(sizeText = suggested, isFlagged = false, flagReason = null)
                    }
                    inspectingLineId = null
                },
                onToggleHeading = { makeHeading ->
                    onUpdateLine(line.id) {
                        it.copy(
                            isHeading = makeHeading,
                            isSubSize = false,
                            isFlagged = false,
                            flagReason = null
                        )
                    }
                    inspectingLineId = null
                },
                onMarkOk = {
                    onUpdateLine(line.id) {
                        it.copy(isFlagged = false, flagReason = null)
                    }
                    inspectingLineId = null
                }
            )
        } else {
            inspectingLineId = null
        }
    }

    zoomedPhotoIndex?.let { idx ->
        val uri = state.photoUris.getOrNull(idx)
        val enhanced = state.enhancedPreviews.getOrNull(idx)
        if (uri != null) {
            ZoomablePhotoDialog(
                pageNumber = idx + 1,
                originalUri = uri,
                enhancedBitmap = enhanced,
                onDismiss = { zoomedPhotoIndex = null }
            )
        }
    }
}

@Composable
private fun OcrExcelTable(
    lines: List<OcrCandidateLine>,
    serialMap: Map<String, Int>,
    activeCell: OcrActiveCell?,
    onSelectCell: (String, OcrExcelCol) -> Unit,
    onMoveFocusVertical: (String, OcrExcelCol, Int) -> Unit,
    onUpdateLine: (String, (OcrCandidateLine) -> OcrCandidateLine) -> Unit,
    onRemoveLine: (String) -> Unit,
    onInspectLine: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val billColors = LocalBillColors.current
    val listState = rememberLazyListState()
    val hScroll = rememberScrollState()

    BoxWithConstraints(modifier = modifier) {
        val baseTotalWidth = 580.dp
        val stretch = if (maxWidth > baseTotalWidth) maxWidth / baseTotalWidth else 1f
        val cols = OcrColWidths(
            check = 48.dp,
            sNo = 42.dp * stretch,
            description = 190.dp * stretch,
            size = 110.dp * stretch,
            qty = 56.dp * stretch,
            area = 86.dp * stretch,
            delete = 48.dp
        )

        val tableModifier = if (maxWidth > baseTotalWidth) {
            Modifier.fillMaxSize()
        } else {
            Modifier
                .fillMaxHeight()
                .horizontalScroll(hScroll)
                .width(cols.total)
        }

        Column(modifier = tableModifier) {
            // Sticky Excel header row
            val headerStyle = MaterialTheme.typography.labelMedium.copy(
                fontWeight = FontWeight.Bold,
                color = billColors.tableHeaderFg
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(40.dp)
                    .background(billColors.tableHeaderBg)
                    .border(0.5.dp, billColors.gridLine),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OcrHeaderCell("✓", cols.check, headerStyle, TextAlign.Center, billColors.gridLine)
                OcrHeaderCell("S.No", cols.sNo, headerStyle, TextAlign.Center, billColors.gridLine)
                OcrHeaderCell("Description", cols.description, headerStyle, TextAlign.Left, billColors.gridLine)
                OcrHeaderCell("Size (in)", cols.size, headerStyle, TextAlign.Center, billColors.gridLine)
                OcrHeaderCell("Qty", cols.qty, headerStyle, TextAlign.Center, billColors.gridLine)
                OcrHeaderCell("Sft/Rft", cols.area, headerStyle, TextAlign.Center, billColors.gridLine)
                OcrHeaderCell("Del", cols.delete, headerStyle, TextAlign.Center, billColors.gridLine)
            }

            // Vertically scrollable editable rows
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                itemsIndexed(
                    items = lines,
                    key = { _, line -> line.id }
                ) { idx, line ->
                    if (line.isHeading) {
                        OcrHeadingExcelRow(
                            line = line,
                            cols = cols,
                            isEditing = activeCell?.lineId == line.id && activeCell.col == OcrExcelCol.DESCRIPTION,
                            onSelect = { onSelectCell(line.id, OcrExcelCol.DESCRIPTION) },
                            onUpdate = { transform -> onUpdateLine(line.id, transform) },
                            onMoveVertical = { delta -> onMoveFocusVertical(line.id, OcrExcelCol.DESCRIPTION, delta) },
                            onInspect = { onInspectLine(line.id) },
                            onRemove = { onRemoveLine(line.id) }
                        )
                    } else {
                        OcrItemExcelRow(
                            line = line,
                            sNo = serialMap[line.id],
                            isEven = idx % 2 == 1,
                            cols = cols,
                            activeCell = activeCell,
                            onSelectCell = { col -> onSelectCell(line.id, col) },
                            onMoveVertical = { col, delta -> onMoveFocusVertical(line.id, col, delta) },
                            onUpdate = { transform -> onUpdateLine(line.id, transform) },
                            onInspect = { onInspectLine(line.id) },
                            onRemove = { onRemoveLine(line.id) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun OcrHeaderCell(
    text: String,
    width: Dp,
    style: TextStyle,
    align: TextAlign,
    border: Color
) {
    Box(
        modifier = Modifier
            .width(width)
            .fillMaxHeight()
            .border(0.5.dp, border.copy(alpha = 0.35f))
            .padding(horizontal = 4.dp),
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
private fun OcrHeadingExcelRow(
    line: OcrCandidateLine,
    cols: OcrColWidths,
    isEditing: Boolean,
    onSelect: () -> Unit,
    onUpdate: ((OcrCandidateLine) -> OcrCandidateLine) -> Unit,
    onMoveVertical: (Int) -> Unit,
    onInspect: () -> Unit,
    onRemove: () -> Unit
) {
    val billColors = LocalBillColors.current
    val mergedWidth = cols.sNo + cols.description + cols.size + cols.qty + cols.area
    val focusRequester = remember { FocusRequester() }

    LaunchedEffect(isEditing) {
        if (isEditing) runCatching { focusRequester.requestFocus() }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
            .heightIn(min = 48.dp)
            .background(billColors.headingRowBg)
            .border(0.5.dp, billColors.gridLine),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .width(cols.check)
                .fillMaxHeight()
                .border(0.5.dp, billColors.gridLine),
            contentAlignment = Alignment.Center
        ) {
            Checkbox(
                checked = line.included,
                onCheckedChange = { checked -> onUpdate { it.copy(included = checked) } }
            )
        }

        Box(
            modifier = Modifier
                .width(mergedWidth)
                .fillMaxHeight()
                .border(
                    width = if (isEditing) 1.5.dp else 0.5.dp,
                    color = if (isEditing) MaterialTheme.colorScheme.secondary else billColors.gridLine
                )
                .clickable(onClick = onSelect)
                .padding(horizontal = 8.dp, vertical = 6.dp),
            contentAlignment = Alignment.Center
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
                modifier = Modifier.fillMaxWidth()
            ) {
                Box(
                    modifier = Modifier.weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    BasicTextField(
                        value = line.description,
                        onValueChange = { txt ->
                            onUpdate { it.copy(description = txt, isFlagged = false, flagReason = null) }
                        },
                        singleLine = true,
                        textStyle = MaterialTheme.typography.titleSmall.copy(
                            fontWeight = FontWeight.Bold,
                            color = if (line.included) MaterialTheme.colorScheme.onSurface
                            else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
                            textAlign = TextAlign.Center
                        ),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.secondary),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                        keyboardActions = KeyboardActions(onNext = { onMoveVertical(1) }),
                        decorationBox = { inner ->
                            if (line.description.isBlank()) {
                                Text(
                                    text = "Room / Section heading",
                                    style = MaterialTheme.typography.titleSmall.copy(
                                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                                        textAlign = TextAlign.Center
                                    ),
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                            inner()
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(focusRequester)
                            .onPreviewKeyEvent { evt ->
                                if (evt.type == KeyEventType.KeyDown) {
                                    when (evt.key) {
                                        Key.Enter, Key.DirectionDown -> {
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
                            }
                    )
                }
                TextButton(
                    onClick = onInspect,
                    modifier = Modifier.padding(start = 4.dp)
                ) {
                    Text(
                        text = "Room",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold)
                    )
                }
            }
        }

        Box(
            modifier = Modifier
                .width(cols.delete)
                .fillMaxHeight()
                .border(0.5.dp, billColors.gridLine),
            contentAlignment = Alignment.Center
        ) {
            IconButton(onClick = onRemove) {
                Icon(
                    imageVector = Icons.Outlined.DeleteOutline,
                    contentDescription = stringResource(R.string.action_delete),
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
private fun OcrItemExcelRow(
    line: OcrCandidateLine,
    sNo: Int?,
    isEven: Boolean,
    cols: OcrColWidths,
    activeCell: OcrActiveCell?,
    onSelectCell: (OcrExcelCol) -> Unit,
    onMoveVertical: (OcrExcelCol, Int) -> Unit,
    onUpdate: ((OcrCandidateLine) -> OcrCandidateLine) -> Unit,
    onInspect: () -> Unit,
    onRemove: () -> Unit
) {
    val billColors = LocalBillColors.current
    val qtyVal = remember(line.qtyText) {
        line.qtyText.trim().toBigDecimalOrNull() ?: BigDecimal.ONE
    }
    val parsed = remember(line.sizeText, qtyVal, line.unit) {
        SizeCalculator.parseAndCalculate(line.sizeText, qtyVal, line.unit)
    }
    val isMissingDesc = line.description.isBlank()
    val hasIssue = line.isFlagged || !parsed.isValid || isMissingDesc

    val rowBg = when {
        !line.included -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
        line.isFlagged || isMissingDesc -> billColors.warningContainer.copy(alpha = 0.42f)
        !parsed.isValid -> MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.35f)
        isEven -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.18f)
        else -> MaterialTheme.colorScheme.surface
    }
    val textAlpha = if (line.included) 1f else 0.45f

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
            .heightIn(min = 48.dp)
            .background(rowBg)
            .border(0.5.dp, billColors.gridLine),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // ✓ Include checkbox
        Box(
            modifier = Modifier
                .width(cols.check)
                .fillMaxHeight()
                .border(0.5.dp, billColors.gridLine),
            contentAlignment = Alignment.Center
        ) {
            Checkbox(
                checked = line.included,
                onCheckedChange = { checked -> onUpdate { it.copy(included = checked) } }
            )
        }

        // S.No (with warning icon if flagged/error — tap to inspect)
        Box(
            modifier = Modifier
                .width(cols.sNo)
                .fillMaxHeight()
                .border(0.5.dp, billColors.gridLine)
                .clickable(onClick = onInspect)
                .padding(horizontal = 2.dp),
            contentAlignment = Alignment.Center
        ) {
            if (hasIssue) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        imageVector = Icons.Outlined.WarningAmber,
                        contentDescription = "Inspect row issue",
                        tint = if (!parsed.isValid) MaterialTheme.colorScheme.error else billColors.warningAccent,
                        modifier = Modifier.size(16.dp)
                    )
                    if (sNo != null) {
                        Text(
                            text = sNo.toString(),
                            style = MonoCellStyle.copy(
                                fontSize = 10.sp,
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = textAlpha)
                            )
                        )
                    }
                }
            } else {
                Text(
                    text = sNo?.toString() ?: "–",
                    style = MonoCellStyle.copy(
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = textAlpha)
                    ),
                    textAlign = TextAlign.Center
                )
            }
        }

        // Description (inline editable, highlights if blank)
        EditableOcrCell(
            value = line.description,
            placeholder = if (isMissingDesc) "Enter name" else "",
            width = cols.description,
            isEditing = activeCell?.lineId == line.id && activeCell.col == OcrExcelCol.DESCRIPTION,
            textStyle = MaterialTheme.typography.bodySmall.copy(
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = textAlpha),
                fontWeight = if (isMissingDesc) FontWeight.SemiBold else FontWeight.Normal
            ),
            keyboardType = KeyboardType.Text,
            highlightWarning = isMissingDesc && line.included,
            onSelect = { onSelectCell(OcrExcelCol.DESCRIPTION) },
            onValueChange = { txt ->
                onUpdate {
                    it.copy(
                        description = txt,
                        isFlagged = if (txt.isNotBlank() && it.flagReason?.contains("description", ignoreCase = true) == true) false else it.isFlagged,
                        flagReason = if (txt.isNotBlank() && it.flagReason?.contains("description", ignoreCase = true) == true) null else it.flagReason
                    )
                }
            },
            onMoveVertical = { delta -> onMoveVertical(OcrExcelCol.DESCRIPTION, delta) }
        )

        // Size (in)
        EditableOcrCell(
            value = line.sizeText,
            placeholder = "60\"x90\"",
            width = cols.size,
            isEditing = activeCell?.lineId == line.id && activeCell.col == OcrExcelCol.SIZE,
            textStyle = MonoCellStyle.copy(
                color = if (!parsed.isValid) MaterialTheme.colorScheme.error
                else MaterialTheme.colorScheme.onSurface.copy(alpha = textAlpha),
                textAlign = TextAlign.Center
            ),
            keyboardType = KeyboardType.Text,
            highlightWarning = !parsed.isValid && line.included,
            centerText = true,
            onSelect = { onSelectCell(OcrExcelCol.SIZE) },
            onValueChange = { txt ->
                onUpdate {
                    it.copy(
                        sizeText = txt,
                        unit = if (txt.isBlank()) MeasureUnit.NOS else null,
                        isFlagged = false,
                        flagReason = null
                    )
                }
            },
            onMoveVertical = { delta -> onMoveVertical(OcrExcelCol.SIZE, delta) }
        )

        // Qty
        EditableOcrCell(
            value = line.qtyText,
            placeholder = "1",
            width = cols.qty,
            isEditing = activeCell?.lineId == line.id && activeCell.col == OcrExcelCol.QTY,
            textStyle = MonoCellStyle.copy(
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = textAlpha),
                textAlign = TextAlign.Center
            ),
            keyboardType = KeyboardType.Decimal,
            centerText = true,
            onSelect = { onSelectCell(OcrExcelCol.QTY) },
            onValueChange = { txt ->
                onUpdate { it.copy(qtyText = txt, isFlagged = false, flagReason = null) }
            },
            onMoveVertical = { delta -> onMoveVertical(OcrExcelCol.QTY, delta) }
        )

        // Calculated Sft/Rft/Nos (read-only live Excel formula column)
        Box(
            modifier = Modifier
                .width(cols.area)
                .fillMaxHeight()
                .border(0.5.dp, billColors.gridLine)
                .clickable(onClick = onInspect)
                .padding(horizontal = 4.dp),
            contentAlignment = Alignment.Center
        ) {
            if (!parsed.isValid) {
                Text(
                    text = "ERR",
                    style = MonoCellStyle.copy(
                        color = MaterialTheme.colorScheme.error,
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.sp
                    )
                )
            } else {
                Text(
                    text = "${SizeCalculator.formatPdfDecimal(parsed.totalAreaRounded)} ${parsed.unit.label}",
                    style = MonoCellStyle.copy(
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = textAlpha)
                    ),
                    maxLines = 1,
                    textAlign = TextAlign.Center
                )
            }
        }

        // Delete row button
        Box(
            modifier = Modifier
                .width(cols.delete)
                .fillMaxHeight()
                .border(0.5.dp, billColors.gridLine),
            contentAlignment = Alignment.Center
        ) {
            IconButton(onClick = onRemove) {
                Icon(
                    imageVector = Icons.Outlined.DeleteOutline,
                    contentDescription = stringResource(R.string.action_delete),
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
private fun EditableOcrCell(
    value: String,
    placeholder: String,
    width: Dp,
    isEditing: Boolean,
    textStyle: TextStyle,
    keyboardType: KeyboardType,
    highlightWarning: Boolean = false,
    centerText: Boolean = false,
    onSelect: () -> Unit,
    onValueChange: (String) -> Unit,
    onMoveVertical: (Int) -> Unit
) {
    val billColors = LocalBillColors.current
    val focusRequester = remember { FocusRequester() }

    LaunchedEffect(isEditing) {
        if (isEditing) runCatching { focusRequester.requestFocus() }
    }

    val cellBg = when {
        highlightWarning -> billColors.warningContainer.copy(alpha = 0.7f)
        else -> Color.Transparent
    }
    val borderWidth = if (isEditing) 1.5.dp else 0.5.dp
    val borderColor = if (isEditing) MaterialTheme.colorScheme.secondary else billColors.gridLine

    Box(
        modifier = Modifier
            .width(width)
            .fillMaxHeight()
            .background(cellBg)
            .border(borderWidth, borderColor)
            .clickable(onClick = onSelect)
            .padding(horizontal = 6.dp, vertical = 6.dp),
        contentAlignment = if (centerText) Alignment.Center else Alignment.CenterStart
    ) {
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            textStyle = textStyle,
            cursorBrush = SolidColor(MaterialTheme.colorScheme.secondary),
            keyboardOptions = KeyboardOptions(
                keyboardType = keyboardType,
                imeAction = ImeAction.Next
            ),
            keyboardActions = KeyboardActions(onNext = { onMoveVertical(1) }),
            decorationBox = { inner ->
                if (value.isBlank() && placeholder.isNotEmpty()) {
                    Text(
                        text = placeholder,
                        style = textStyle.copy(
                            color = if (highlightWarning) billColors.onWarningContainer.copy(alpha = 0.75f)
                            else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
                        ),
                        maxLines = 1,
                        textAlign = if (centerText) TextAlign.Center else TextAlign.Start,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                inner()
            },
            modifier = Modifier
                .fillMaxWidth()
                .focusRequester(focusRequester)
                .onPreviewKeyEvent { evt ->
                    if (evt.type == KeyEventType.KeyDown) {
                        when (evt.key) {
                            Key.Enter, Key.DirectionDown -> {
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
                }
        )
    }
}

@Composable
private fun OcrRowInspectDialog(
    line: OcrCandidateLine,
    onDismiss: () -> Unit,
    onApplySuggestedSize: (String) -> Unit,
    onToggleHeading: (Boolean) -> Unit,
    onMarkOk: () -> Unit
) {
    val billColors = LocalBillColors.current
    val suggestedSize = remember(line.sizeText) {
        if (line.sizeText.isNotBlank()) OcrLineParser.suggestQuotedInches(line.sizeText) else null
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = if (line.isHeading) "Room Heading Options" else "Row Details",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (!line.flagReason.isNullOrBlank()) {
                    Surface(
                        color = billColors.warningContainer,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.WarningAmber,
                                contentDescription = null,
                                tint = billColors.warningAccent,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = line.flagReason,
                                style = MaterialTheme.typography.bodySmall,
                                color = billColors.onWarningContainer
                            )
                        }
                    }
                }
                if (line.rawText.isNotBlank()) {
                    Text(
                        text = "Original OCR (${line.sourcePageLabel.ifBlank { "Scan" }}):",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = line.rawText,
                        style = MonoCellStyle
                    )
                }
                if (suggestedSize != null && suggestedSize != line.sizeText) {
                    Button(
                        onClick = { onApplySuggestedSize(suggestedSize) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Use $suggestedSize")
                    }
                }
                OutlinedButton(
                    onClick = { onToggleHeading(!line.isHeading) },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(if (line.isHeading) "Change to Item Row" else "Change to Room Heading")
                }
            }
        },
        confirmButton = {
            if (line.isFlagged) {
                Button(onClick = onMarkOk) {
                    Icon(Icons.Outlined.CheckCircle, null, Modifier.size(16.dp))
                    Spacer(Modifier.size(4.dp))
                    Text("Mark OK")
                }
            } else {
                TextButton(onClick = onDismiss) {
                    Text("Close")
                }
            }
        },
        dismissButton = {
            if (line.isFlagged) {
                TextButton(onClick = onDismiss) {
                    Text("Close")
                }
            }
        }
    )
}

@Composable
private fun ZoomablePhotoDialog(
    pageNumber: Int,
    originalUri: Uri,
    enhancedBitmap: Bitmap?,
    onDismiss: () -> Unit
) {
    var showEnhanced by remember { mutableStateOf(enhancedBitmap != null && !enhancedBitmap.isRecycled) }
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    val transformState = rememberTransformableState { zoomChange, panChange, _ ->
        val newScale = (scale * zoomChange).coerceIn(1f, 5f)
        scale = newScale
        offset = if (newScale > 1f) offset + panChange else Offset.Zero
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(color = Color.Black, modifier = Modifier.fillMaxSize()) {
            Box(modifier = Modifier.fillMaxSize()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .transformable(state = transformState)
                        .graphicsLayer(
                            scaleX = scale,
                            scaleY = scale,
                            translationX = offset.x,
                            translationY = offset.y
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    if (showEnhanced && enhancedBitmap != null && !enhancedBitmap.isRecycled) {
                        Image(
                            bitmap = enhancedBitmap.asImageBitmap(),
                            contentDescription = "Enhanced photo page $pageNumber",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        AsyncImage(
                            model = originalUri,
                            contentDescription = "Original photo page $pageNumber",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }

                Row(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .background(Color.Black.copy(alpha = 0.65f))
                        .padding(horizontal = 12.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = !showEnhanced,
                            onClick = { showEnhanced = false; scale = 1f; offset = Offset.Zero },
                            label = { Text("Original") }
                        )
                        if (enhancedBitmap != null && !enhancedBitmap.isRecycled) {
                            FilterChip(
                                selected = showEnhanced,
                                onClick = { showEnhanced = true; scale = 1f; offset = Offset.Zero },
                                label = { Text("Cleaned") }
                            )
                        }
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(
                            imageVector = Icons.Outlined.Close,
                            contentDescription = stringResource(R.string.cd_close),
                            tint = Color.White
                        )
                    }
                }
            }
        }
    }
}
