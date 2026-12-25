package com.example.ui

import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.ResearchRepository
import com.example.data.local.VaultSettings
import com.example.model.ExtractionState
import com.example.model.ResearchPaper
import com.example.model.SourceType
import com.example.ui.theme.ThemeMode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File

private const val TAG = "BiblioViewModel"

enum class MainDestination {
    LIBRARY,
    CAPTURE,
    VAULT,
}

enum class LibraryFilter(val code: String) {
    ALL("all"),
    ARTICLE("article"),
    WEB("online"),
    PDF("pdf"),
    BOOK("book"),
}

enum class CaptureSourceMode {
    URL_OR_DOI,
    LOCAL_FILE,
    PASTED_TEXT,
}

data class CaptureDraft(
    val mode: CaptureSourceMode = CaptureSourceMode.URL_OR_DOI,
    val urlOrDoi: String = "",
    val selectedFileUri: Uri? = null,
    val selectedFileName: String = "",
    val pastedText: String = "",
    val pastedSourceRef: String = "",
)

class BiblioViewModel(
    private val repository: ResearchRepository,
) : ViewModel() {

    val allPapers: StateFlow<List<ResearchPaper>> = repository.papersFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = emptyList(),
        )

    val settings: StateFlow<VaultSettings> = repository.settingsFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = VaultSettings(),
        )

    private val _activeDestination = MutableStateFlow(MainDestination.LIBRARY)
    val activeDestination: StateFlow<MainDestination> = _activeDestination.asStateFlow()

    private val _selectedPaperId = MutableStateFlow<Long?>(null)
    val selectedPaperId: StateFlow<Long?> = _selectedPaperId.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _selectedFilter = MutableStateFlow(LibraryFilter.ALL)
    val selectedFilter: StateFlow<LibraryFilter> = _selectedFilter.asStateFlow()

    private val _captureDraft = MutableStateFlow(CaptureDraft())
    val captureDraft: StateFlow<CaptureDraft> = _captureDraft.asStateFlow()

    private val _extractionState = MutableStateFlow<ExtractionState>(ExtractionState.Idle)
    val extractionState: StateFlow<ExtractionState> = _extractionState.asStateFlow()

    private val _snackbarMessages = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val snackbarMessages: SharedFlow<String> = _snackbarMessages.asSharedFlow()

    val filteredPapers: StateFlow<List<ResearchPaper>> = combine(
        allPapers,
        _searchQuery,
        _selectedFilter,
    ) { papers, query, filter ->
        val q = query.trim().lowercase()
        papers.filter { paper ->
            val matchesFilter = when (filter) {
                LibraryFilter.ALL -> true
                LibraryFilter.ARTICLE -> paper.bibType.equals("article", ignoreCase = true)
                LibraryFilter.WEB -> paper.bibType.equals("online", ignoreCase = true) ||
                    paper.sourceType == SourceType.WEB
                LibraryFilter.PDF -> paper.sourceType == SourceType.PDF
                LibraryFilter.BOOK -> paper.bibType.equals("book", ignoreCase = true) ||
                    paper.bibType.equals("incollection", ignoreCase = true)
            }
            val matchesQuery = q.isBlank() ||
                paper.title.lowercase().contains(q) ||
                paper.authors.any { it.lowercase().contains(q) } ||
                paper.keywords.any { it.lowercase().contains(q) } ||
                paper.journal.lowercase().contains(q) ||
                paper.doi.lowercase().contains(q) ||
                paper.year.contains(q) ||
                paper.summary.lowercase().contains(q)
            matchesFilter && matchesQuery
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = emptyList(),
    )

    val selectedPaper: StateFlow<ResearchPaper?> = combine(
        allPapers,
        _selectedPaperId,
    ) { papers, id ->
        if (id == null) null else papers.firstOrNull { it.id == id }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = null,
    )

    fun selectDestination(destination: MainDestination) {
        _activeDestination.value = destination
        if (destination != MainDestination.LIBRARY) {
            _selectedPaperId.value = null
        }
    }

    fun selectPaper(id: Long?) {
        _selectedPaperId.value = id
    }

    fun updateSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun updateFilter(filter: LibraryFilter) {
        _selectedFilter.value = filter
    }

    fun updateCaptureMode(mode: CaptureSourceMode) {
        _captureDraft.value = _captureDraft.value.copy(mode = mode)
        if (_extractionState.value is ExtractionState.Error) {
            _extractionState.value = ExtractionState.Idle
        }
    }

    fun updateUrlOrDoi(value: String) {
        _captureDraft.value = _captureDraft.value.copy(urlOrDoi = value)
    }

    fun updatePastedText(value: String) {
        _captureDraft.value = _captureDraft.value.copy(pastedText = value)
    }

    fun updatePastedSourceRef(value: String) {
        _captureDraft.value = _captureDraft.value.copy(pastedSourceRef = value)
    }

    fun onLocalFilePicked(uri: Uri) {
        val displayName = repository.getFileDisplayName(uri)
        _captureDraft.value = _captureDraft.value.copy(
            mode = CaptureSourceMode.LOCAL_FILE,
            selectedFileUri = uri,
            selectedFileName = displayName,
        )
        if (_extractionState.value is ExtractionState.Error) {
            _extractionState.value = ExtractionState.Idle
        }
    }

    fun handleSharedText(sharedText: String) {
        val trimmed = sharedText.trim()
        val urlRegex = Regex("https?://\\S+")
        val doiRegex = Regex("10\\.\\d{4,9}/\\S+")
        val foundUrl = urlRegex.find(trimmed)?.value
        val foundDoi = doiRegex.find(trimmed)?.value

        if (foundUrl != null && trimmed.length < 300) {
            _captureDraft.value = _captureDraft.value.copy(
                mode = CaptureSourceMode.URL_OR_DOI,
                urlOrDoi = foundUrl,
            )
        } else if (foundDoi != null && trimmed.length < 180) {
            _captureDraft.value = _captureDraft.value.copy(
                mode = CaptureSourceMode.URL_OR_DOI,
                urlOrDoi = foundDoi,
            )
        } else {
            _captureDraft.value = _captureDraft.value.copy(
                mode = CaptureSourceMode.PASTED_TEXT,
                pastedText = trimmed,
                pastedSourceRef = foundUrl ?: foundDoi.orEmpty(),
            )
        }
        _selectedPaperId.value = null
        _activeDestination.value = MainDestination.CAPTURE
        _snackbarMessages.tryEmit("Contenido recibido desde Compartir. Pulsa Extraer a Markdown.")
    }

    fun handleSharedPdf(uri: Uri) {
        onLocalFilePicked(uri)
        _selectedPaperId.value = null
        _activeDestination.value = MainDestination.CAPTURE
        _snackbarMessages.tryEmit("PDF recibido desde Compartir. Pulsa Extraer a Markdown.")
    }

    fun clearExtractionError() {
        if (_extractionState.value is ExtractionState.Error) {
            _extractionState.value = ExtractionState.Idle
        }
    }

    fun startExtraction() {
        val draft = _captureDraft.value
        val renderPdfPages = settings.value.renderPdfPagesAsImages

        viewModelScope.launch {
            _extractionState.value = ExtractionState.Working(
                stageTitle = "Iniciando extracción",
                stageDetail = "Preparando fuente académica…",
                progress = 0.08f,
            )
            try {
                val paper = when (draft.mode) {
                    CaptureSourceMode.URL_OR_DOI -> {
                        repository.extractFromUrlOrDoi(draft.urlOrDoi) { title, detail, fraction ->
                            _extractionState.value = ExtractionState.Working(title, detail, fraction)
                        }
                    }
                    CaptureSourceMode.LOCAL_FILE -> {
                        val fileUri = draft.selectedFileUri
                            ?: throw IllegalArgumentException("Selecciona un documento PDF, HTML o TXT primero.")
                        repository.extractFromLocalFile(
                            uri = fileUri,
                            renderPdfPagesAsAssets = renderPdfPages,
                        ) { title, detail, fraction ->
                            _extractionState.value = ExtractionState.Working(title, detail, fraction)
                        }
                    }
                    CaptureSourceMode.PASTED_TEXT -> {
                        repository.extractFromPastedText(
                            rawText = draft.pastedText,
                            optionalUrlOrDoi = draft.pastedSourceRef,
                        ) { title, detail, fraction ->
                            _extractionState.value = ExtractionState.Working(title, detail, fraction)
                        }
                    }
                }

                _extractionState.value = ExtractionState.Idle
                _captureDraft.value = CaptureDraft(mode = draft.mode)
                _activeDestination.value = MainDestination.LIBRARY
                _selectedPaperId.value = paper.id

                val syncNote = if (paper.syncedToSaf) {
                    "Ficha guardada y sincronizada como ${paper.markdownFileName}"
                } else {
                    "Ficha creada: ${paper.markdownFileName}"
                }
                _snackbarMessages.tryEmit(syncNote)
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Extraction timed out after fallback attempt", e)
                _extractionState.value = ExtractionState.Error(
                    "La extracción agotó el tiempo de espera. Comprueba tu conexión o intenta de nuevo."
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Extraction failed", e)
                _extractionState.value = ExtractionState.Error(
                    e.localizedMessage ?: "No se pudo completar la extracción."
                )
            }
        }
    }

    fun updatePaper(updated: ResearchPaper, previous: ResearchPaper) {
        viewModelScope.launch {
            try {
                val saved = repository.updatePaper(updated, previous)
                val msg = if (saved.syncedToSaf) {
                    "Cambios guardados y sincronizados en ${saved.markdownFileName}"
                } else {
                    "Cambios guardados en ${saved.markdownFileName}"
                }
                _snackbarMessages.tryEmit(msg)
            } catch (e: Exception) {
                Log.e(TAG, "Failed updating paper", e)
                _snackbarMessages.tryEmit("Error al guardar: ${e.localizedMessage ?: "desconocido"}")
            }
        }
    }

    fun syncPaperToSaf(paper: ResearchPaper) {
        viewModelScope.launch {
            val result = repository.syncPaperToSaf(paper)
            result.onSuccess { fileName ->
                _snackbarMessages.tryEmit("Exportado a carpeta local: $fileName")
            }.onFailure { err ->
                _snackbarMessages.tryEmit(err.localizedMessage ?: "No se pudo exportar a la carpeta local.")
            }
        }
    }

    fun syncAllToSaf() {
        viewModelScope.launch {
            val result = repository.syncAllPapersToSaf()
            result.onSuccess { count ->
                _snackbarMessages.tryEmit("Sincronizadas $count fichas (.md + imágenes) en tu carpeta local.")
            }.onFailure { err ->
                _snackbarMessages.tryEmit(err.localizedMessage ?: "No se pudo sincronizar la biblioteca.")
            }
        }
    }

    fun deletePaper(paper: ResearchPaper) {
        viewModelScope.launch {
            if (_selectedPaperId.value == paper.id) {
                _selectedPaperId.value = null
            }
            repository.deletePaper(paper)
            _snackbarMessages.tryEmit("Ficha eliminada del catálogo interno.")
        }
    }

    fun onSafFolderSelected(treeUri: Uri) {
        viewModelScope.launch {
            val label = repository.resolveSafFolderName(treeUri)
            repository.setSafFolder(treeUri.toString(), label)
            _snackbarMessages.tryEmit("Carpeta local vinculada: $label")
        }
    }

    fun clearSafFolder() {
        viewModelScope.launch {
            repository.setSafFolder(null, "")
            _snackbarMessages.tryEmit("Carpeta externa desvinculada.")
        }
    }

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch {
            repository.setThemeMode(mode)
        }
    }

    fun setRenderPdfPages(enabled: Boolean) {
        viewModelScope.launch {
            repository.setRenderPdfPages(enabled)
        }
    }

    fun getAssetFiles(paper: ResearchPaper): List<File> =
        repository.getAssetFiles(paper)

    fun exportPaperZip(paper: ResearchPaper, onReady: (Uri) -> Unit) {
        viewModelScope.launch {
            try {
                val uri = repository.createZipShareUri(paper)
                onReady(uri)
            } catch (e: Exception) {
                Log.e(TAG, "Failed creating ZIP bundle", e)
                _snackbarMessages.tryEmit("No se pudo crear el paquete ZIP.")
            }
        }
    }

    fun exportLibraryBibTeX(onReady: (Uri) -> Unit) {
        viewModelScope.launch {
            try {
                val uri = repository.createLibraryBibTeXUri()
                onReady(uri)
            } catch (e: Exception) {
                Log.e(TAG, "Failed exporting .bib", e)
                _snackbarMessages.tryEmit(e.localizedMessage ?: "No se pudo exportar el archivo .bib.")
            }
        }
    }

    fun notifyMessage(message: String) {
        _snackbarMessages.tryEmit(message)
    }

    class Factory(private val repository: ResearchRepository) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return BiblioViewModel(repository) as T
        }
    }
}
