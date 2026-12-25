package com.example

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddCircle
import androidx.compose.material.icons.filled.FolderCopy
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.outlined.AddCircleOutline
import androidx.compose.material.icons.outlined.FolderCopy
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ai.configureAppCheck
import com.example.ui.BiblioViewModel
import com.example.ui.MainDestination
import com.example.ui.screens.CaptureScreen
import com.example.ui.screens.LibraryScreen
import com.example.ui.screens.PaperDetailScreen
import com.example.ui.screens.VaultSettingsScreen
import com.example.ui.theme.BiblioMDTheme

class MainActivity : ComponentActivity() {

    private lateinit var appContainer: AppContainer

    private val viewModel: BiblioViewModel by viewModels {
        BiblioViewModel.Factory(appContainer.repository)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // STEP 1: Configure Firebase App Check with launch intent before any UI, ViewModels, or Firebase calls
        configureAppCheck(this, intent)

        enableEdgeToEdge()
        appContainer = AppContainer(applicationContext)

        handleIncomingShareIntent(intent)

        setContent {
            val settings by viewModel.settings.collectAsStateWithLifecycle()

            BiblioMDTheme(themeMode = settings.themeMode) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background,
                ) {
                    BiblioAppShell(viewModel = viewModel)
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingShareIntent(intent)
    }

    private fun handleIncomingShareIntent(intent: Intent?) {
        if (intent?.action != Intent.ACTION_SEND) return
        val type = intent.type.orEmpty()
        when {
            type.startsWith("text/") -> {
                val sharedText = intent.getStringExtra(Intent.EXTRA_TEXT)
                if (!sharedText.isNullOrBlank()) {
                    viewModel.handleSharedText(sharedText)
                }
            }
            type.contains("pdf", ignoreCase = true) -> {
                val uri: Uri? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(Intent.EXTRA_STREAM)
                }
                if (uri != null) {
                    viewModel.handleSharedPdf(uri)
                }
            }
        }
    }
}

@Composable
private fun BiblioAppShell(viewModel: BiblioViewModel) {
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }

    val allPapers by viewModel.allPapers.collectAsStateWithLifecycle()
    val filteredPapers by viewModel.filteredPapers.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val activeDestination by viewModel.activeDestination.collectAsStateWithLifecycle()
    val selectedPaper by viewModel.selectedPaper.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val selectedFilter by viewModel.selectedFilter.collectAsStateWithLifecycle()
    val captureDraft by viewModel.captureDraft.collectAsStateWithLifecycle()
    val extractionState by viewModel.extractionState.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) {
        viewModel.snackbarMessages.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    // SAF folder picker (zero-permission persistent directory access for Obsidian/Syncthing)
    val safFolderLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree(),
    ) { treeUri ->
        if (treeUri != null) {
            val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            runCatching {
                context.contentResolver.takePersistableUriPermission(treeUri, flags)
            }
            viewModel.onSafFolderSelected(treeUri)
        }
    }

    // Zero-permission SAF document picker for PDF / HTML / Markdown / TXT
    val documentPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            viewModel.onLocalFilePicked(uri)
        }
    }

    fun launchShareUri(uri: Uri, mimeType: String, chooserTitle: String) {
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(shareIntent, chooserTitle))
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useNavRail = maxWidth >= 600.dp
        val useListDetail = maxWidth >= 840.dp
        val showingFullScreenDetail = !useListDetail &&
            activeDestination == MainDestination.LIBRARY &&
            selectedPaper != null

        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            bottomBar = {
                if (!useNavRail && !showingFullScreenDetail) {
                    NavigationBar {
                        MainDestination.entries.forEach { dest ->
                            val selected = activeDestination == dest
                            NavigationBarItem(
                                selected = selected,
                                onClick = { viewModel.selectDestination(dest) },
                                icon = { DestinationIcon(dest, selected) },
                                label = { Text(destinationLabel(dest)) },
                                modifier = Modifier.testTag("nav_${dest.name.lowercase()}"),
                            )
                        }
                    }
                }
            },
            floatingActionButton = {
                if (!useNavRail && activeDestination == MainDestination.LIBRARY && selectedPaper == null && allPapers.isNotEmpty()) {
                    FloatingActionButton(
                        onClick = { viewModel.selectDestination(MainDestination.CAPTURE) },
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.testTag("fab_new_capture"),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.AddCircle,
                            contentDescription = stringResource(R.string.capture_title),
                        )
                    }
                }
            },
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
            ) {
                if (useNavRail) {
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    ) {
                        MainDestination.entries.forEach { dest ->
                            val selected = activeDestination == dest
                            NavigationRailItem(
                                selected = selected,
                                onClick = { viewModel.selectDestination(dest) },
                                icon = { DestinationIcon(dest, selected) },
                                label = { Text(destinationLabel(dest)) },
                                modifier = Modifier.testTag("rail_${dest.name.lowercase()}"),
                            )
                        }
                    }
                    VerticalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                }

                Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    when (activeDestination) {
                        MainDestination.LIBRARY -> {
                            if (useListDetail) {
                                Row(modifier = Modifier.fillMaxSize()) {
                                    LibraryScreen(
                                        papers = filteredPapers,
                                        totalPaperCount = allPapers.size,
                                        selectedPaperId = selectedPaper?.id,
                                        searchQuery = searchQuery,
                                        selectedFilter = selectedFilter,
                                        settings = settings,
                                        onSearchChange = viewModel::updateSearchQuery,
                                        onFilterChange = viewModel::updateFilter,
                                        onPaperClick = { viewModel.selectPaper(it.id) },
                                        onNewCaptureClick = { viewModel.selectDestination(MainDestination.CAPTURE) },
                                        onPickSafFolderClick = { safFolderLauncher.launch(null) },
                                        modifier = Modifier.width(380.dp),
                                    )
                                    VerticalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                    val detailPaper = selectedPaper ?: filteredPapers.firstOrNull()
                                    if (detailPaper != null) {
                                        PaperDetailScreen(
                                            paper = detailPaper,
                                            assetFiles = viewModel.getAssetFiles(detailPaper),
                                            hasSafFolder = !settings.safFolderUri.isNullOrBlank(),
                                            showBackButton = false,
                                            onBack = { viewModel.selectPaper(null) },
                                            onSavePaper = { updated -> viewModel.updatePaper(updated, detailPaper) },
                                            onSyncToSaf = { viewModel.syncPaperToSaf(detailPaper) },
                                            onShareZip = {
                                                viewModel.exportPaperZip(detailPaper) { uri ->
                                                    launchShareUri(uri, "application/zip", "Compartir paquete Markdown (.zip)")
                                                }
                                            },
                                            onDelete = { viewModel.deletePaper(detailPaper) },
                                            onCopiedNotice = viewModel::notifyMessage,
                                            modifier = Modifier.weight(1f),
                                        )
                                    } else {
                                        Box(
                                            contentAlignment = Alignment.Center,
                                            modifier = Modifier.weight(1f).fillMaxHeight(),
                                        ) {
                                            Text(
                                                text = "Selecciona o captura un documento para leerlo aquí.",
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                    }
                                }
                            } else if (selectedPaper != null) {
                                val paper = selectedPaper!!
                                PaperDetailScreen(
                                    paper = paper,
                                    assetFiles = viewModel.getAssetFiles(paper),
                                    hasSafFolder = !settings.safFolderUri.isNullOrBlank(),
                                    showBackButton = true,
                                    onBack = { viewModel.selectPaper(null) },
                                    onSavePaper = { updated -> viewModel.updatePaper(updated, paper) },
                                    onSyncToSaf = { viewModel.syncPaperToSaf(paper) },
                                    onShareZip = {
                                        viewModel.exportPaperZip(paper) { uri ->
                                            launchShareUri(uri, "application/zip", "Compartir paquete Markdown (.zip)")
                                        }
                                    },
                                    onDelete = { viewModel.deletePaper(paper) },
                                    onCopiedNotice = viewModel::notifyMessage,
                                )
                            } else {
                                LibraryScreen(
                                    papers = filteredPapers,
                                    totalPaperCount = allPapers.size,
                                    selectedPaperId = null,
                                    searchQuery = searchQuery,
                                    selectedFilter = selectedFilter,
                                    settings = settings,
                                    onSearchChange = viewModel::updateSearchQuery,
                                    onFilterChange = viewModel::updateFilter,
                                    onPaperClick = { viewModel.selectPaper(it.id) },
                                    onNewCaptureClick = { viewModel.selectDestination(MainDestination.CAPTURE) },
                                    onPickSafFolderClick = { safFolderLauncher.launch(null) },
                                )
                            }
                        }

                        MainDestination.CAPTURE -> {
                            CaptureScreen(
                                draft = captureDraft,
                                extractionState = extractionState,
                                renderPdfPagesAsImages = settings.renderPdfPagesAsImages,
                                onModeChange = viewModel::updateCaptureMode,
                                onUrlChange = viewModel::updateUrlOrDoi,
                                onPastedTextChange = viewModel::updatePastedText,
                                onPastedSourceRefChange = viewModel::updatePastedSourceRef,
                                onPickFileClick = {
                                    documentPickerLauncher.launch(
                                        arrayOf(
                                            "application/pdf",
                                            "text/html",
                                            "text/plain",
                                            "text/markdown",
                                        )
                                    )
                                },
                                onToggleRenderPdfPages = viewModel::setRenderPdfPages,
                                onExtractClick = viewModel::startExtraction,
                                onDismissError = viewModel::clearExtractionError,
                            )
                        }

                        MainDestination.VAULT -> {
                            VaultSettingsScreen(
                                settings = settings,
                                paperCount = allPapers.size,
                                onPickSafFolder = { safFolderLauncher.launch(null) },
                                onClearSafFolder = viewModel::clearSafFolder,
                                onSyncAllToSaf = viewModel::syncAllToSaf,
                                onExportLibraryBibTeX = {
                                    viewModel.exportLibraryBibTeX { uri ->
                                        launchShareUri(uri, "application/x-bibtex", "Exportar biblioteca BibTeX (.bib)")
                                    }
                                },
                                onThemeModeChange = viewModel::setThemeMode,
                                onRenderPdfPagesChange = viewModel::setRenderPdfPages,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DestinationIcon(destination: MainDestination, selected: Boolean) {
    val icon = when (destination) {
        MainDestination.LIBRARY -> if (selected) Icons.Filled.MenuBook else Icons.Outlined.MenuBook
        MainDestination.CAPTURE -> if (selected) Icons.Filled.AddCircle else Icons.Outlined.AddCircleOutline
        MainDestination.VAULT -> if (selected) Icons.Filled.FolderCopy else Icons.Outlined.FolderCopy
    }
    Icon(imageVector = icon, contentDescription = destinationLabel(destination))
}

@Composable
private fun destinationLabel(destination: MainDestination): String = when (destination) {
    MainDestination.LIBRARY -> stringResource(R.string.nav_library)
    MainDestination.CAPTURE -> stringResource(R.string.nav_capture)
    MainDestination.VAULT -> stringResource(R.string.nav_vault)
}
