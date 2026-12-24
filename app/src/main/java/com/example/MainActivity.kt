package com.example

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.credentials.CredentialManager
import com.example.data.io.FileShareHelper
import com.example.ui.BillViewModel
import com.example.ui.ExportResult
import com.example.ui.auth.authStateFlow
import com.example.ui.auth.signOut
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.BillEditorScreen
import com.example.ui.screens.BillPreviewScreen
import com.example.ui.screens.CheckBeforeSaveDialog
import com.example.ui.screens.ExportFormatDialog
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.ImportSourceDialog
import com.example.ui.screens.OcrReviewScreen
import com.example.ui.screens.OpenBillsScreen
import com.example.ui.screens.RatesByTypeSheet
import com.example.ui.theme.NKWoodWorkTheme
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import kotlinx.coroutines.launch

private const val ROUTE_HOME = "home"
private const val ROUTE_OPEN_BILLS = "open_bills"
private const val ROUTE_EDITOR = "editor"
private const val ROUTE_OCR_REVIEW = "ocr_review"
private const val ROUTE_PREVIEW = "preview"

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Configure Firebase App Check with launch intent before UI, ViewModels, or Firebase calls
        configureAppCheck(this, intent)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(
                android.graphics.Color.TRANSPARENT,
                android.graphics.Color.TRANSPARENT
            ),
            navigationBarStyle = SystemBarStyle.light(
                android.graphics.Color.TRANSPARENT,
                android.graphics.Color.TRANSPARENT
            )
        )
        setContent {
            NKWoodWorkTheme {
                AppRoot()
            }
        }
    }
}

@Composable
private fun AppRoot() {
    val auth = remember { Firebase.auth }
    val currentUser by remember(auth) { auth.authStateFlow() }
        .collectAsStateWithLifecycle(initialValue = auth.currentUser)
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val user = currentUser
    if (user == null) {
        AuthScreen(onAuthSuccess = { /* AuthStateListener transitions automatically */ })
    } else {
        key(user.uid) {
            val vm: BillViewModel = viewModel(key = user.uid)
            NKWoodWorkApp(
                vm = vm,
                userDisplayName = user.displayName,
                userEmail = user.email,
                userPhotoUrl = user.photoUrl?.toString(),
                onSignOut = {
                    signOut(credentialManager = credentialManager, scope = scope)
                }
            )
        }
    }
}

@Composable
private fun NKWoodWorkApp(
    vm: BillViewModel,
    userDisplayName: String?,
    userEmail: String?,
    userPhotoUrl: String?,
    onSignOut: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val navController = rememberNavController()
    val snackbarHostState = remember { SnackbarHostState() }

    val savedBills by vm.savedBills.collectAsStateWithLifecycle()
    val computedBill by vm.computedBill.collectAsStateWithLifecycle()
    val rateGroups by vm.rateGroups.collectAsStateWithLifecycle()
    val saveStatus by vm.saveStatus.collectAsStateWithLifecycle()
    val activeCell by vm.activeCell.collectAsStateWithLifecycle()
    val highlightedRowId by vm.highlightedRowId.collectAsStateWithLifecycle()
    val ocrReviewState by vm.ocrReviewState.collectAsStateWithLifecycle()
    val checkIssues by vm.checkIssues.collectAsStateWithLifecycle()
    val uiMessage by vm.uiMessage.collectAsStateWithLifecycle()
    val isBusy by vm.isBusy.collectAsStateWithLifecycle()

    var showRatesSheet by remember { mutableStateOf(false) }
    var showImportDialog by remember { mutableStateOf(false) }
    var showExportDialog by remember { mutableStateOf(false) }

    var pendingCameraUri by remember { mutableStateOf<Uri?>(null) }
    var pendingSaveBytes by remember { mutableStateOf<ByteArray?>(null) }

    LaunchedEffect(uiMessage) {
        uiMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            vm.clearMessage()
        }
    }

    fun navigateToEditor() {
        val current = navController.currentDestination?.route
        if (current != ROUTE_EDITOR) {
            navController.navigate(ROUTE_EDITOR) {
                launchSingleTop = true
            }
        }
    }

    fun navigateToOcrReview() {
        navController.navigate(ROUTE_OCR_REVIEW) {
            launchSingleTop = true
        }
    }

    fun navigateToPreview() {
        navController.navigate(ROUTE_PREVIEW) {
            launchSingleTop = true
        }
    }

    // --- Launchers ---

    val cameraCaptureLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { success ->
        val uri = pendingCameraUri
        pendingCameraUri = null
        if (success && uri != null) {
            vm.processPhotosWithOcr(listOf(uri), onOpenReview = ::navigateToOcrReview)
        }
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            val uri = FileShareHelper.createCameraCaptureUri(context)
            pendingCameraUri = uri
            cameraCaptureLauncher.launch(uri)
        } else {
            vm.showMessage("Camera permission denied. You can upload photos instead.")
        }
    }

    val launchCamera: () -> Unit = {
        val hasPerm = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED
        if (hasPerm) {
            val uri = FileShareHelper.createCameraCaptureUri(context)
            pendingCameraUri = uri
            cameraCaptureLauncher.launch(uri)
        } else {
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    // Zero-permission Photo Picker for multiple photos
    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 20)
    ) { uris ->
        if (uris.isNotEmpty()) {
            vm.processPhotosWithOcr(uris, onOpenReview = ::navigateToOcrReview)
        }
    }

    val pdfPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            vm.importPdf(
                uri = uri,
                onExactRestored = ::navigateToEditor,
                onOpenReview = ::navigateToOcrReview
            )
        }
    }

    val excelPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            vm.importExcel(uri = uri, onRestored = ::navigateToEditor)
        }
    }

    val savePdfDocLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/pdf")
    ) { uri ->
        val bytes = pendingSaveBytes
        pendingSaveBytes = null
        if (uri != null && bytes != null) {
            runCatching {
                context.contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
                vm.showMessage("PDF saved successfully.")
            }.onFailure {
                vm.showMessage("Could not save PDF: ${it.message}")
            }
        }
    }

    val saveExcelDocLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument(
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
        )
    ) { uri ->
        val bytes = pendingSaveBytes
        pendingSaveBytes = null
        if (uri != null && bytes != null) {
            runCatching {
                context.contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
                vm.showMessage("Excel file (.xlsx) saved successfully.")
            }.onFailure {
                vm.showMessage("Could not save Excel: ${it.message}")
            }
        }
    }

    val triggerLaunchPhotos = {
        photoPickerLauncher.launch(
            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
        )
    }

    val triggerLaunchPdf = {
        pdfPickerLauncher.launch(arrayOf("application/pdf"))
    }

    val triggerLaunchExcel = {
        excelPickerLauncher.launch(
            arrayOf(
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                "application/vnd.ms-excel",
                "text/csv",
                "text/comma-separated-values"
            )
        )
    }

    Box(modifier = Modifier.fillMaxSize()) {
        NavHost(
            navController = navController,
            startDestination = ROUTE_HOME
        ) {
            composable(ROUTE_HOME) {
                HomeScreen(
                    savedBillCount = savedBills.size,
                    userDisplayName = userDisplayName,
                    userEmail = userEmail,
                    userPhotoUrl = userPhotoUrl,
                    onSignOut = onSignOut,
                    onCreateNewBill = {
                        vm.startNewBill(withStarterRow = true)
                        navigateToEditor()
                    },
                    onOpenBills = {
                        navController.navigate(ROUTE_OPEN_BILLS) {
                            launchSingleTop = true
                        }
                    },
                    onTakePhotoImport = {
                        vm.startNewBill(withStarterRow = false)
                        launchCamera()
                    },
                    onUploadPhotosImport = {
                        vm.startNewBill(withStarterRow = false)
                        triggerLaunchPhotos()
                    },
                    onImportPdf = {
                        vm.startNewBill(withStarterRow = false)
                        triggerLaunchPdf()
                    },
                    onImportExcel = {
                        vm.startNewBill(withStarterRow = false)
                        triggerLaunchExcel()
                    }
                )
            }

            composable(ROUTE_OPEN_BILLS) {
                OpenBillsScreen(
                    bills = savedBills,
                    onBack = { navController.popBackStack() },
                    onCreateNew = {
                        vm.startNewBill(withStarterRow = true)
                        navigateToEditor()
                    },
                    onOpenBill = { billId ->
                        vm.openBill(billId) {
                            navigateToEditor()
                        }
                    },
                    onDeleteBill = { billId ->
                        vm.deleteBill(billId)
                    }
                )
            }

            composable(ROUTE_EDITOR) {
                BillEditorScreen(
                    computed = computedBill,
                    saveStatus = saveStatus,
                    activeCell = activeCell,
                    highlightedRowId = highlightedRowId,
                    onBack = {
                        vm.clearActiveCell()
                        navController.popBackStack()
                    },
                    onUpdateHeader = vm::updateHeader,
                    onSelectCell = vm::selectCell,
                    onMoveFocusVertical = vm::moveFocusVertical,
                    onUpdateDescription = vm::updateRowDescription,
                    onUpdateSize = vm::updateRowSize,
                    onUpdateQty = vm::updateRowQty,
                    onUpdateUnit = vm::updateRowUnit,
                    onUpdateRate = { id, text -> vm.updateRowRate(id, text, markOverridden = true) },
                    onResetRateOverride = vm::resetRowRateOverride,
                    onAddItemRow = { vm.addItemRow(afterRowId = activeCell?.rowId) },
                    onAddSubSizeRow = vm::addSubSizeRow,
                    onAddHeadingRow = { title -> vm.addHeadingRow(title = title, afterRowId = activeCell?.rowId) },
                    onMoveRowUp = { id -> vm.moveRow(id, -1) },
                    onMoveRowDown = { id -> vm.moveRow(id, 1) },
                    onDeleteRow = vm::deleteRow,
                    onConvertToFeetInches = vm::convertAllSizesToFeetInches,
                    onOpenRates = { showRatesSheet = true },
                    onOpenImport = { showImportDialog = true },
                    onOpenPreview = ::navigateToPreview,
                    onOpenExport = { showExportDialog = true },
                    onRunCheckBeforeSaving = vm::runCheckBeforeSaving,
                    onShowMessage = vm::showMessage
                )
            }

            composable(ROUTE_OCR_REVIEW) {
                val state = ocrReviewState
                if (state == null) {
                    LaunchedEffect(Unit) { navController.popBackStack() }
                } else {
                    OcrReviewScreen(
                        state = state,
                        onBack = {
                            vm.dismissOcrReview()
                            navController.popBackStack()
                        },
                        onRescanAiVision = vm::rescanWithAiVision,
                        onRescanMode = vm::rescanOcrWithMode,
                        onRestoreNoiseLine = vm::restoreNoiseLine,
                        onUpdateLine = vm::updateOcrCandidate,
                        onRemoveLine = vm::removeOcrCandidate,
                        onAddManualLine = vm::addManualOcrCandidate,
                        onAddManualHeading = vm::addManualOcrHeading,
                        onCommitToBill = { replace ->
                            vm.commitOcrReviewLines(replaceExisting = replace)
                            navController.popBackStack(ROUTE_OCR_REVIEW, inclusive = true)
                            navigateToEditor()
                        }
                    )
                }
            }

            composable(ROUTE_PREVIEW) {
                BillPreviewScreen(
                    bill = computedBill.bill,
                    onBack = { navController.popBackStack() },
                    onSavePdf = {
                        scope.launch {
                            when (val res = vm.buildPdfExport()) {
                                is ExportResult.Ready -> {
                                    pendingSaveBytes = res.bytes
                                    savePdfDocLauncher.launch(res.file.name)
                                }
                                is ExportResult.Error -> vm.showMessage(res.message)
                            }
                        }
                    },
                    onSharePdf = {
                        scope.launch {
                            when (val res = vm.buildPdfExport()) {
                                is ExportResult.Ready -> FileShareHelper.shareFile(
                                    context, res.file, res.mimeType, "Share NK Wood Work PDF"
                                )
                                is ExportResult.Error -> vm.showMessage(res.message)
                            }
                        }
                    },
                    onExportExcel = {
                        scope.launch {
                            when (val res = vm.buildExcelExport()) {
                                is ExportResult.Ready -> FileShareHelper.shareFile(
                                    context, res.file, res.mimeType, "Share NK Wood Work Excel"
                                )
                                is ExportResult.Error -> vm.showMessage(res.message)
                            }
                        }
                    }
                )
            }
        }

        // Modals
        if (showRatesSheet) {
            RatesByTypeSheet(
                groups = rateGroups,
                onDismiss = { showRatesSheet = false },
                onApplyRates = vm::applyGroupRates
            )
        }

        if (showImportDialog) {
            ImportSourceDialog(
                onDismiss = { showImportDialog = false },
                onTakePhoto = launchCamera,
                onUploadPhotos = triggerLaunchPhotos,
                onImportPdf = triggerLaunchPdf,
                onImportExcel = triggerLaunchExcel
            )
        }

        if (showExportDialog) {
            ExportFormatDialog(
                onDismiss = { showExportDialog = false },
                onPreviewPdf = ::navigateToPreview,
                onSharePdf = {
                    scope.launch {
                        when (val res = vm.buildPdfExport()) {
                            is ExportResult.Ready -> FileShareHelper.shareFile(
                                context, res.file, res.mimeType, "Share NK Wood Work PDF"
                            )
                            is ExportResult.Error -> vm.showMessage(res.message)
                        }
                    }
                },
                onSavePdfToDevice = {
                    scope.launch {
                        when (val res = vm.buildPdfExport()) {
                            is ExportResult.Ready -> {
                                pendingSaveBytes = res.bytes
                                savePdfDocLauncher.launch(res.file.name)
                            }
                            is ExportResult.Error -> vm.showMessage(res.message)
                        }
                    }
                },
                onShareExcel = {
                    scope.launch {
                        when (val res = vm.buildExcelExport()) {
                            is ExportResult.Ready -> FileShareHelper.shareFile(
                                context, res.file, res.mimeType, "Share NK Wood Work Excel"
                            )
                            is ExportResult.Error -> vm.showMessage(res.message)
                        }
                    }
                },
                onSaveExcelToDevice = {
                    scope.launch {
                        when (val res = vm.buildExcelExport()) {
                            is ExportResult.Ready -> {
                                pendingSaveBytes = res.bytes
                                saveExcelDocLauncher.launch(res.file.name)
                            }
                            is ExportResult.Error -> vm.showMessage(res.message)
                        }
                    }
                }
            )
        }

        checkIssues?.let { issues ->
            CheckBeforeSaveDialog(
                issues = issues,
                onDismiss = vm::dismissCheckDialog,
                onJumpToRow = vm::highlightRow,
                onSaveAnyway = vm::saveNow
            )
        }

        // Loading overlay for PDF/Excel import
        if (isBusy) {
            Surface(
                color = MaterialTheme.colorScheme.scrim.copy(alpha = 0.35f),
                modifier = Modifier.fillMaxSize()
            ) {
                Box(contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = MaterialTheme.colorScheme.secondary)
                }
            }
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 16.dp)
        )
    }
}
