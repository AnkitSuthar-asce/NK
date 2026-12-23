package com.example.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.io.ExcelExporter
import com.example.data.io.ExcelImporter
import com.example.data.io.FileShareHelper
import com.example.data.io.OcrEngine
import com.example.data.io.PdfExporter
import com.example.data.io.PdfImportResult
import com.example.data.io.PdfImporter
import com.example.data.local.AppDatabase
import com.example.data.local.BillRepository
import com.example.domain.Bill
import com.example.domain.BillRow
import com.example.domain.BillSummary
import com.example.domain.BillValidator
import com.example.domain.CheckIssue
import com.example.domain.ComputedBill
import com.example.domain.ItemClassifier
import com.example.domain.MeasureUnit
import com.example.domain.OcrCandidateLine
import com.example.domain.RateGroup
import com.example.domain.SizeCalculator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.math.BigDecimal
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class SaveStatus { IDLE, SAVING, SAVED }

enum class SheetColumn { DESCRIPTION, SIZE, QTY, UNIT, RATE }

data class ActiveCell(
    val rowId: String,
    val column: SheetColumn
)

data class OcrReviewState(
    val isLoading: Boolean = false,
    val progressLabel: String = "",
    val photoUris: List<Uri> = emptyList(),
    val lines: List<OcrCandidateLine> = emptyList(),
    val sourceDescription: String = "",
    val headerHintClient: String = "",
    val headerHintDate: String = "",
    val headerHintLocation: String = ""
)

sealed class ExportResult {
    data class Ready(val file: File, val mimeType: String, val bytes: ByteArray) : ExportResult()
    data class Error(val message: String) : ExportResult()
}

class BillViewModel(application: Application) : AndroidViewModel(application) {

    private val repository: BillRepository by lazy {
        val dao = AppDatabase.getInstance(application).billDao()
        BillRepository(dao)
    }

    val savedBills: StateFlow<List<BillSummary>> = repository.allBillSummaries
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _activeBill = MutableStateFlow(createEmptyBill())
    val activeBill: StateFlow<Bill> = _activeBill.asStateFlow()

    val computedBill: StateFlow<ComputedBill> = _activeBill
        .map { SizeCalculator.computeBill(it) }
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5000),
            SizeCalculator.computeBill(_activeBill.value)
        )

    val rateGroups: StateFlow<List<RateGroup>> = computedBill
        .map { ItemClassifier.buildRateGroups(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _saveStatus = MutableStateFlow(SaveStatus.IDLE)
    val saveStatus: StateFlow<SaveStatus> = _saveStatus.asStateFlow()

    private val _activeCell = MutableStateFlow<ActiveCell?>(null)
    val activeCell: StateFlow<ActiveCell?> = _activeCell.asStateFlow()

    private val _highlightedRowId = MutableStateFlow<String?>(null)
    val highlightedRowId: StateFlow<String?> = _highlightedRowId.asStateFlow()

    private val _ocrReviewState = MutableStateFlow<OcrReviewState?>(null)
    val ocrReviewState: StateFlow<OcrReviewState?> = _ocrReviewState.asStateFlow()

    private val _checkIssues = MutableStateFlow<List<CheckIssue>?>(null)
    val checkIssues: StateFlow<List<CheckIssue>?> = _checkIssues.asStateFlow()

    private val _uiMessage = MutableStateFlow<String?>(null)
    val uiMessage: StateFlow<String?> = _uiMessage.asStateFlow()

    private val _isBusy = MutableStateFlow(false)
    val isBusy: StateFlow<Boolean> = _isBusy.asStateFlow()

    private var autoSaveJob: Job? = null

    private fun createEmptyBill(): Bill {
        val today = SimpleDateFormat("dd-MM-yyyy", Locale.getDefault()).format(Date())
        return Bill(
            clientName = "",
            date = today,
            location = "",
            rows = listOf(
                BillRow(isHeading = true, description = "Ground Floor"),
                BillRow(description = "", sizeText = "", qty = BigDecimal.ONE)
            )
        )
    }

    fun startNewBill(withStarterRow: Boolean = true): String {
        val today = SimpleDateFormat("dd-MM-yyyy", Locale.getDefault()).format(Date())
        val bill = Bill(
            clientName = "",
            date = today,
            location = "",
            rows = if (withStarterRow) {
                listOf(
                    BillRow(isHeading = true, description = "Ground Floor"),
                    BillRow(description = "", sizeText = "", qty = BigDecimal.ONE)
                )
            } else emptyList()
        )
        _activeBill.value = bill
        _activeCell.value = null
        _saveStatus.value = SaveStatus.IDLE
        scheduleAutoSave()
        return bill.id
    }

    fun openBill(id: String, onLoaded: () -> Unit) {
        viewModelScope.launch {
            val loaded = withContext(Dispatchers.IO) { repository.getBill(id) }
            if (loaded != null) {
                _activeBill.value = loaded
                _activeCell.value = null
                _saveStatus.value = SaveStatus.SAVED
                onLoaded()
            } else {
                showMessage("Could not find that saved bill.")
            }
        }
    }

    fun deleteBill(id: String) {
        viewModelScope.launch(Dispatchers.IO) {
            repository.deleteBill(id)
            showMessage("Bill deleted.")
        }
    }

    private fun mutateBill(transform: (Bill) -> Bill) {
        _activeBill.update { current -> transform(current) }
        scheduleAutoSave()
    }

    private fun scheduleAutoSave() {
        _saveStatus.value = SaveStatus.SAVING
        autoSaveJob?.cancel()
        autoSaveJob = viewModelScope.launch {
            delay(350L)
            val snapshot = _activeBill.value
            withContext(Dispatchers.IO) {
                repository.saveBill(snapshot)
            }
            _saveStatus.value = SaveStatus.SAVED
        }
    }

    fun saveNow() {
        autoSaveJob?.cancel()
        viewModelScope.launch {
            _saveStatus.value = SaveStatus.SAVING
            val snapshot = _activeBill.value
            withContext(Dispatchers.IO) {
                repository.saveBill(snapshot)
            }
            _saveStatus.value = SaveStatus.SAVED
            showMessage("Bill saved automatically on device.")
        }
    }

    fun updateHeader(clientName: String? = null, date: String? = null, location: String? = null) {
        mutateBill { b ->
            b.copy(
                clientName = clientName ?: b.clientName,
                date = date ?: b.date,
                location = location ?: b.location
            )
        }
    }

    fun selectCell(rowId: String, column: SheetColumn) {
        _activeCell.value = ActiveCell(rowId, column)
    }

    fun clearActiveCell() {
        _activeCell.value = null
    }

    fun clearHighlight() {
        _highlightedRowId.value = null
    }

    fun highlightRow(rowId: String) {
        _highlightedRowId.value = rowId
        viewModelScope.launch {
            delay(2500L)
            if (_highlightedRowId.value == rowId) _highlightedRowId.value = null
        }
    }

    fun moveFocusVertical(currentRowId: String, column: SheetColumn, delta: Int) {
        val rows = _activeBill.value.rows
        val idx = rows.indexOfFirst { it.id == currentRowId }
        if (idx < 0) return
        var target = idx + delta
        while (target in rows.indices) {
            val row = rows[target]
            if (!row.isHeading || column == SheetColumn.DESCRIPTION) {
                _activeCell.value = ActiveCell(row.id, column)
                return
            }
            target += delta
        }
        // Moving down past the last row adds a quick row if Enter/Down pressed on Description/Size
        if (delta > 0 && idx == rows.lastIndex) {
            val newRow = BillRow(description = "", sizeText = "", qty = BigDecimal.ONE)
            mutateBill { b -> b.copy(rows = b.rows + newRow) }
            _activeCell.value = ActiveCell(newRow.id, column)
        }
    }

    fun updateRowDescription(rowId: String, text: String) {
        mutateBill { b ->
            b.copy(rows = b.rows.map { r ->
                if (r.id == rowId) r.copy(description = text, isFlagged = false, flagReason = null) else r
            })
        }
    }

    fun updateRowSize(rowId: String, text: String) {
        mutateBill { b ->
            b.copy(rows = b.rows.map { r ->
                if (r.id == rowId) r.copy(sizeText = text, isFlagged = false, flagReason = null) else r
            })
        }
    }

    fun updateRowQty(rowId: String, qtyStr: String) {
        val trimmed = qtyStr.trim()
        val parsed = if (trimmed.isEmpty()) BigDecimal.ZERO else trimmed.toBigDecimalOrNull() ?: return
        mutateBill { b ->
            b.copy(rows = b.rows.map { r ->
                if (r.id == rowId) r.copy(qty = parsed, isFlagged = false, flagReason = null) else r
            })
        }
    }

    fun updateRowUnit(rowId: String, unit: MeasureUnit?) {
        mutateBill { b ->
            b.copy(rows = b.rows.map { r ->
                if (r.id == rowId) r.copy(unitOverride = unit) else r
            })
        }
    }

    fun updateRowRate(rowId: String, rateStr: String, markOverridden: Boolean = true) {
        val trimmed = rateStr.trim()
        val parsed: BigDecimal? = if (trimmed.isEmpty()) null else trimmed.toBigDecimalOrNull() ?: return
        mutateBill { b ->
            b.copy(rows = b.rows.map { r ->
                if (r.id == rowId) r.copy(rate = parsed, isRateOverridden = markOverridden && parsed != null) else r
            })
        }
    }

    fun resetRowRateOverride(rowId: String) {
        mutateBill { b ->
            b.copy(rows = b.rows.map { r ->
                if (r.id == rowId) r.copy(isRateOverridden = false) else r
            })
        }
    }

    fun addItemRow(afterRowId: String? = null) {
        val newRow = BillRow(description = "", sizeText = "", qty = BigDecimal.ONE)
        insertRow(newRow, afterRowId)
        _activeCell.value = ActiveCell(newRow.id, SheetColumn.DESCRIPTION)
    }

    fun addSubSizeRow(parentRowId: String) {
        val sub = BillRow(description = "", sizeText = "", qty = BigDecimal.ONE, isSubSize = true)
        insertRow(sub, parentRowId)
        _activeCell.value = ActiveCell(sub.id, SheetColumn.SIZE)
    }

    fun addHeadingRow(title: String = "New Room", afterRowId: String? = null) {
        val heading = BillRow(isHeading = true, description = title)
        insertRow(heading, afterRowId)
        _activeCell.value = ActiveCell(heading.id, SheetColumn.DESCRIPTION)
    }

    private fun insertRow(newRow: BillRow, afterRowId: String?) {
        mutateBill { b ->
            val list = b.rows.toMutableList()
            val idx = afterRowId?.let { id -> list.indexOfFirst { it.id == id } } ?: -1
            if (idx in list.indices) {
                list.add(idx + 1, newRow)
            } else {
                list.add(newRow)
            }
            b.copy(rows = list)
        }
    }

    fun deleteRow(rowId: String) {
        mutateBill { b ->
            b.copy(rows = b.rows.filterNot { it.id == rowId })
        }
        if (_activeCell.value?.rowId == rowId) _activeCell.value = null
    }

    fun moveRow(rowId: String, direction: Int) {
        mutateBill { b ->
            val list = b.rows.toMutableList()
            val idx = list.indexOfFirst { it.id == rowId }
            val target = idx + direction
            if (idx !in list.indices || target !in list.indices) return@mutateBill b
            val item = list.removeAt(idx)
            list.add(target, item)
            b.copy(rows = list)
        }
    }

    fun convertAllSizesToFeetInches() {
        var count = 0
        mutateBill { b ->
            b.copy(rows = b.rows.map { r ->
                if (r.isHeading) r else {
                    val converted = SizeCalculator.convertSizeToFeetInches(r.sizeText)
                    if (converted != r.sizeText) count += 1
                    r.copy(sizeText = converted)
                }
            })
        }
        showMessage(if (count > 0) "Converted $count size(s) to feet'inch\" format." else "All sizes already formatted.")
    }

    fun applyGroupRates(rateEdits: Map<String, BigDecimal?>, keepOverridden: Boolean) {
        val computed = SizeCalculator.computeBill(_activeBill.value)
        val rowIdToKey = computed.rows
            .filter { !it.row.isHeading }
            .associate { it.row.id to "${it.itemType.lowercase()}|${it.unit.name}" }

        mutateBill { b ->
            b.copy(rows = b.rows.map { r ->
                if (r.isHeading) return@map r
                val key = rowIdToKey[r.id] ?: return@map r
                if (!rateEdits.containsKey(key)) return@map r
                if (keepOverridden && r.isRateOverridden) return@map r
                val newRate = rateEdits[key]
                r.copy(rate = newRate, isRateOverridden = false)
            })
        }
        showMessage("Rates applied across matching item groups.")
    }

    // --- Validation Check Before Saving ---

    fun runCheckBeforeSaving() {
        val computed = SizeCalculator.computeBill(_activeBill.value)
        _checkIssues.value = BillValidator.validate(computed)
    }

    fun dismissCheckDialog() {
        _checkIssues.value = null
    }

    // --- OCR / Photos / PDF / Excel Import ---

    fun processPhotosWithOcr(uris: List<Uri>, onOpenReview: () -> Unit) {
        if (uris.isEmpty()) return
        _ocrReviewState.value = OcrReviewState(
            isLoading = true,
            progressLabel = "Reading ${uris.size} photo(s) offline…",
            photoUris = uris,
            sourceDescription = "Handwritten / Photo OCR (on-device ML Kit)"
        )
        onOpenReview()
        viewModelScope.launch {
            try {
                val lines = withContext(Dispatchers.Default) {
                    OcrEngine.recognizeImages(getApplication(), uris) { cur, total ->
                        _ocrReviewState.update { it?.copy(progressLabel = "Scanning photo $cur of $total…") }
                    }
                }
                _ocrReviewState.update {
                    it?.copy(
                        isLoading = false,
                        progressLabel = "",
                        lines = lines
                    )
                }
            } catch (e: Exception) {
                _ocrReviewState.update {
                    it?.copy(isLoading = false, progressLabel = "")
                }
                showMessage("OCR failed: ${e.message ?: "Unable to read image"}")
            }
        }
    }

    fun importPdf(uri: Uri, onExactRestored: () -> Unit, onOpenReview: () -> Unit) {
        _isBusy.value = true
        viewModelScope.launch {
            try {
                val res = withContext(Dispatchers.IO) {
                    PdfImporter.importFromUri(getApplication(), uri)
                }
                _isBusy.value = false
                when (res) {
                    is PdfImportResult.ExactBill -> {
                        _activeBill.value = res.bill
                        scheduleAutoSave()
                        showMessage("Restored exact bill from NK Wood Work PDF.")
                        onExactRestored()
                    }
                    is PdfImportResult.ReviewLines -> {
                        _ocrReviewState.value = OcrReviewState(
                            isLoading = false,
                            lines = res.lines,
                            sourceDescription = if (res.extractedFromText) "Typed PDF Text" else "Scanned PDF OCR (on-device)",
                            headerHintClient = res.headerHintClient,
                            headerHintDate = res.headerHintDate,
                            headerHintLocation = res.headerHintLocation
                        )
                        onOpenReview()
                    }
                }
            } catch (e: Exception) {
                _isBusy.value = false
                showMessage("PDF import failed: ${e.message ?: "Unsupported PDF"}")
            }
        }
    }

    fun importExcel(uri: Uri, onRestored: () -> Unit) {
        _isBusy.value = true
        viewModelScope.launch {
            try {
                val bill = withContext(Dispatchers.IO) {
                    ExcelImporter.importFromUri(getApplication(), uri)
                }
                _isBusy.value = false
                _activeBill.value = bill
                scheduleAutoSave()
                showMessage("Imported Excel bill (${bill.rows.count { !it.isHeading }} lines).")
                onRestored()
            } catch (e: Exception) {
                _isBusy.value = false
                showMessage("Excel import failed: ${e.message ?: "Invalid spreadsheet"}")
            }
        }
    }

    fun updateOcrCandidate(lineId: String, transform: (OcrCandidateLine) -> OcrCandidateLine) {
        _ocrReviewState.update { state ->
            state?.copy(lines = state.lines.map { if (it.id == lineId) transform(it) else it })
        }
    }

    fun removeOcrCandidate(lineId: String) {
        _ocrReviewState.update { state ->
            state?.copy(lines = state.lines.filterNot { it.id == lineId })
        }
    }

    fun addManualOcrCandidate() {
        _ocrReviewState.update { state ->
            state?.copy(lines = state.lines + OcrCandidateLine(description = "", qtyText = "1", isFlagged = false))
        }
    }

    fun dismissOcrReview() {
        _ocrReviewState.value = null
    }

    fun commitOcrReviewLines(replaceExisting: Boolean) {
        val state = _ocrReviewState.value ?: return
        val newRows = state.lines
            .filter { it.included }
            .map { c ->
                val qty = c.qtyText.trim().toBigDecimalOrNull() ?: BigDecimal.ONE
                val rate = c.rateText.trim().toBigDecimalOrNull()
                BillRow(
                    isHeading = c.isHeading,
                    isSubSize = c.isSubSize,
                    description = c.description.trim(),
                    sizeText = if (c.isHeading) "" else c.sizeText.trim(),
                    qty = qty,
                    unitOverride = if (c.isHeading) null else c.unit,
                    rate = if (c.isHeading) null else rate,
                    rawSourceLine = c.rawText.ifBlank { null },
                    isFlagged = c.isFlagged,
                    flagReason = c.flagReason
                )
            }

        mutateBill { b ->
            val updatedClient = if (b.clientName.isBlank() && state.headerHintClient.isNotBlank()) state.headerHintClient else b.clientName
            val updatedDate = if (b.date.isBlank() && state.headerHintDate.isNotBlank()) state.headerHintDate else b.date
            val updatedLoc = if (b.location.isBlank() && state.headerHintLocation.isNotBlank()) state.headerHintLocation else b.location
            val mergedRows = if (replaceExisting) {
                newRows
            } else {
                // Drop blank starter row if user hasn't typed anything yet
                val base = if (b.rows.size == 2 && b.rows[0].isHeading && b.rows[1].description.isBlank() && b.rows[1].sizeText.isBlank()) {
                    emptyList()
                } else {
                    b.rows
                }
                base + newRows
            }
            b.copy(
                clientName = updatedClient,
                date = updatedDate,
                location = updatedLoc,
                rows = mergedRows
            )
        }
        _ocrReviewState.value = null
        showMessage("Added ${newRows.size} reviewed line(s) to bill.")
    }

    // --- Export PDF / Excel ---

    suspend fun buildPdfExport(): ExportResult = withContext(Dispatchers.IO) {
        runCatching {
            val bill = _activeBill.value
            val bytes = PdfExporter.exportToBytes(getApplication(), bill)
            val base = FileShareHelper.buildSafeFileBaseName(bill.clientName, bill.date)
            val file = FileShareHelper.writeExportFile(getApplication(), "$base.pdf", bytes)
            ExportResult.Ready(file, "application/pdf", bytes)
        }.getOrElse {
            ExportResult.Error(it.message ?: "Failed to generate PDF")
        }
    }

    suspend fun buildExcelExport(): ExportResult = withContext(Dispatchers.IO) {
        runCatching {
            val bill = _activeBill.value
            val bytes = ExcelExporter.exportToBytes(getApplication(), bill)
            val base = FileShareHelper.buildSafeFileBaseName(bill.clientName, bill.date)
            val file = FileShareHelper.writeExportFile(getApplication(), "$base.xlsx", bytes)
            ExportResult.Ready(
                file,
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                bytes
            )
        }.getOrElse {
            ExportResult.Error(it.message ?: "Failed to generate Excel workbook")
        }
    }

    fun showMessage(msg: String) {
        _uiMessage.value = msg
    }

    fun clearMessage() {
        _uiMessage.value = null
    }
}
