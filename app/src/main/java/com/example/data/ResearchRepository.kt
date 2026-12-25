package com.example.data

import android.net.Uri
import com.example.ai.AcademicAiService
import com.example.data.local.LocalVaultStorage
import com.example.data.local.PaperDao
import com.example.data.local.PaperEntity
import com.example.data.local.VaultPreferences
import com.example.data.local.VaultSettings
import com.example.extraction.CrossRefClient
import com.example.extraction.PdfAssetExtractor
import com.example.extraction.WebContentExtractor
import com.example.model.AiMetadataResult
import com.example.model.DownloadedAsset
import com.example.model.MarkdownFormatter
import com.example.model.RawMetaHints
import com.example.model.ResearchPaper
import com.example.model.SourceType
import com.example.ui.theme.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.io.File

class ResearchRepository(
    private val paperDao: PaperDao,
    private val vaultStorage: LocalVaultStorage,
    private val vaultPreferences: VaultPreferences,
    private val webExtractor: WebContentExtractor,
    private val crossRefClient: CrossRefClient,
    private val pdfExtractor: PdfAssetExtractor,
    private val aiService: AcademicAiService,
) {

    val papersFlow: Flow<List<ResearchPaper>> =
        paperDao.observeAllPapers().map { list -> list.map { it.toDomain() } }

    val settingsFlow: Flow<VaultSettings> = vaultPreferences.settingsFlow

    fun observePaper(id: Long): Flow<ResearchPaper?> =
        paperDao.observePaperById(id).map { it?.toDomain() }

    fun getAssetFiles(paper: ResearchPaper): List<File> =
        vaultStorage.getInternalAssetFiles(paper)

    fun getFileDisplayName(uri: Uri): String =
        pdfExtractor.getFileDisplayName(uri)

    fun resolveSafFolderName(uri: Uri): String =
        vaultStorage.resolveFolderDisplayName(uri)

    suspend fun setSafFolder(uriString: String?, label: String) =
        vaultPreferences.setSafFolder(uriString, label)

    suspend fun setThemeMode(mode: ThemeMode) =
        vaultPreferences.setThemeMode(mode)

    suspend fun setRenderPdfPages(enabled: Boolean) =
        vaultPreferences.setRenderPdfPages(enabled)

    /**
     * End-to-end extraction from a Web URL or DOI.
     */
    suspend fun extractFromUrlOrDoi(
        rawInput: String,
        onProgress: (title: String, detail: String, fraction: Float) -> Unit,
    ): ResearchPaper {
        onProgress("Obteniendo fuente", "Conectando con la web / CrossRef…", 0.15f)
        val extracted = webExtractor.extractFromUrlOrDoi(rawInput) { status ->
            onProgress("Analizando página", status, 0.35f)
        }

        onProgress(
            "Analizando con Gemini",
            "Generando YAML BibTeX, resumen (regla EN/ES), palabras clave y cita APA 7…",
            0.62f,
        )
        val aiMeta = aiService.extractMetadataFromText(
            contentText = extracted.plainTextExcerpt.ifBlank { extracted.markdownBodyWithTokens },
            hints = extracted.metaHints,
        )

        onProgress("Guardando Markdown local", "Escribiendo archivo .md y carpeta de imágenes _assets/…", 0.88f)
        return finalizeAndPersistPaper(
            aiMeta = aiMeta,
            rawBodyWithTokens = extracted.markdownBodyWithTokens,
            assets = extracted.assets,
            sourceType = extracted.sourceType,
        )
    }

    /**
     * End-to-end extraction from a local PDF, HTML, MD, or TXT document.
     */
    suspend fun extractFromLocalFile(
        uri: Uri,
        renderPdfPagesAsAssets: Boolean,
        onProgress: (title: String, detail: String, fraction: Float) -> Unit,
    ): ResearchPaper {
        onProgress("Leyendo documento local", "Preparando archivo seleccionado…", 0.14f)
        val payload = pdfExtractor.readLocalDocument(uri, renderPdfPagesAsAssets)

        if (payload.isPdf) {
            onProgress(
                "Analizando PDF con Gemini",
                "Extrayendo YAML BibTeX, resumen, palabras clave y cita APA 7…",
                0.38f,
            )
            var aiMeta = aiService.extractMetadataFromPdf(
                pdfBytes = payload.bytes,
                fileName = payload.displayName,
                hints = RawMetaHints(title = payload.displayName.removeSuffix(".pdf")),
            )

            // If Gemini spotted a DOI inside the PDF, cross-verify bibliographic fields via CrossRef!
            if (aiMeta.doi.isNotBlank()) {
                onProgress("Verificando DOI en CrossRef", "Contrastando volumen, páginas y autores (${aiMeta.doi})…", 0.54f)
                val crossRef = crossRefClient.fetchMetadataByDoi(aiMeta.doi)
                if (crossRef != null) {
                    aiMeta = aiMeta.copy(
                        authors = crossRef.authors.ifEmpty { aiMeta.authors },
                        year = crossRef.year.ifBlank { aiMeta.year },
                        journal = crossRef.journal.ifBlank { aiMeta.journal },
                        publisher = crossRef.publisher.ifBlank { aiMeta.publisher },
                        volume = crossRef.volume.ifBlank { aiMeta.volume },
                        number = crossRef.number.ifBlank { aiMeta.number },
                        pages = crossRef.pages.ifBlank { aiMeta.pages },
                        issnOrIsbn = crossRef.issnOrIsbn.ifBlank { aiMeta.issnOrIsbn },
                    )
                }
            }

            onProgress(
                "Transcribiendo artículo a Markdown",
                "Reconstruyendo columnas, tablas y secciones del PDF…",
                0.70f,
            )
            val extractedBody = aiService.extractMarkdownBodyFromPdf(
                pdfBytes = payload.bytes,
                fileName = payload.displayName,
            ) { charCount ->
                onProgress(
                    "Transcribiendo artículo a Markdown",
                    "Markdown recibido: $charCount caracteres…",
                    0.78f,
                )
            }

            val bodyWithOptionalPages = buildString {
                append(extractedBody)
                if (payload.renderedPageAssets.isNotEmpty()) {
                    appendLine()
                    appendLine()
                    appendLine("### Capturas visuales del documento PDF")
                    appendLine()
                    payload.renderedPageAssets.forEach { asset ->
                        appendLine(asset.placeholderToken)
                        appendLine()
                    }
                }
            }

            onProgress("Guardando Markdown local", "Escribiendo .md e imágenes en _assets/…", 0.92f)
            return finalizeAndPersistPaper(
                aiMeta = aiMeta,
                rawBodyWithTokens = bodyWithOptionalPages,
                assets = payload.renderedPageAssets,
                sourceType = SourceType.PDF,
            )
        }

        // Local HTML / Markdown / Plain text file
        val rawString = payload.bytes.toString(Charsets.UTF_8)
        if (payload.isHtml) {
            onProgress("Analizando HTML local", "Extrayendo estructura y metadatos…", 0.30f)
            val parsed = webExtractor.parseLocalHtml(rawString)
            onProgress("Analizando con Gemini", "Generando YAML BibTeX, resumen y cita APA 7…", 0.65f)
            val aiMeta = aiService.extractMetadataFromText(
                contentText = parsed.plainTextExcerpt.ifBlank { parsed.markdownBodyWithTokens },
                hints = parsed.metaHints.copy(title = parsed.metaHints.title.ifBlank { payload.displayName }),
            )
            onProgress("Guardando Markdown local", "Escribiendo ficha local…", 0.90f)
            return finalizeAndPersistPaper(
                aiMeta = aiMeta,
                rawBodyWithTokens = parsed.markdownBodyWithTokens,
                assets = emptyList(),
                sourceType = SourceType.FILE,
            )
        }

        return extractFromPastedText(
            rawText = rawString,
            optionalUrlOrDoi = "",
            fallbackTitle = payload.displayName.substringBeforeLast('.'),
            sourceType = SourceType.FILE,
            onProgress = onProgress,
        )
    }

    /**
     * End-to-end extraction from pasted text (ideal for paywalled university journal articles).
     */
    suspend fun extractFromPastedText(
        rawText: String,
        optionalUrlOrDoi: String,
        fallbackTitle: String = "",
        sourceType: SourceType = SourceType.TEXT,
        onProgress: (title: String, detail: String, fraction: Float) -> Unit,
    ): ResearchPaper {
        require(rawText.trim().length >= 30) {
            "Pega al menos un párrafo de texto para generar la ficha académica."
        }

        var hints = RawMetaHints(
            title = fallbackTitle,
            url = if (optionalUrlOrDoi.startsWith("http", ignoreCase = true)) optionalUrlOrDoi.trim() else "",
        )

        val doi = CrossRefClient.extractDoi(optionalUrlOrDoi)
            ?: CrossRefClient.extractDoi(rawText.take(4000))
        if (doi != null) {
            onProgress("Consultando DOI en CrossRef", "Obteniendo datos bibliográficos de $doi…", 0.25f)
            crossRefClient.fetchMetadataByDoi(doi)?.let { cr ->
                hints = cr.copy(url = hints.url.ifBlank { cr.url })
            }
        }

        onProgress(
            "Analizando con Gemini",
            "Generando YAML BibTeX, resumen (regla EN/ES), palabras clave y cita APA 7…",
            0.55f,
        )
        val aiMeta = aiService.extractMetadataFromText(contentText = rawText, hints = hints)

        onProgress("Estructurando Markdown", "Limpiando formato y encabezados del texto…", 0.78f)
        val cleanBody = aiService.structurePastedTextToMarkdown(rawText)

        onProgress("Guardando ficha local", "Escribiendo archivo Markdown…", 0.92f)
        return finalizeAndPersistPaper(
            aiMeta = aiMeta,
            rawBodyWithTokens = cleanBody,
            assets = emptyList(),
            sourceType = sourceType,
        )
    }

    private suspend fun finalizeAndPersistPaper(
        aiMeta: AiMetadataResult,
        rawBodyWithTokens: String,
        assets: List<DownloadedAsset>,
        sourceType: SourceType,
    ): ResearchPaper {
        val baseSlug = MarkdownFormatter.buildSafeApaSlug(
            authors = aiMeta.authors,
            year = aiMeta.year,
            shortTitle = aiMeta.shortFileTitle,
            fallbackTitle = aiMeta.title,
        )
        val uniqueSlug = ensureUniqueSlug(baseSlug)
        val assetsFolder = "${uniqueSlug}_assets"

        // Rewrite every [[IMG_X]] token to clean relative Markdown links: `![alt](./<slug>_assets/img_01.jpg)`
        var finalBody = rawBodyWithTokens
        for (asset in assets) {
            val mdLink = "![${asset.altText}](./$assetsFolder/${asset.suggestedName})"
            finalBody = finalBody.replace(asset.placeholderToken, mdLink)
        }

        val citekey = aiMeta.citekey.ifBlank {
            MarkdownFormatter.buildCitekey(aiMeta.authors, aiMeta.year, aiMeta.title)
        }

        var paper = ResearchPaper(
            slug = uniqueSlug,
            bibType = aiMeta.bibType,
            citekey = citekey,
            title = aiMeta.title,
            authors = aiMeta.authors,
            year = aiMeta.year,
            journal = aiMeta.journal,
            publisher = aiMeta.publisher,
            volume = aiMeta.volume,
            number = aiMeta.number,
            pages = aiMeta.pages,
            doi = aiMeta.doi,
            url = aiMeta.url,
            issnOrIsbn = aiMeta.issnOrIsbn,
            language = aiMeta.detectedLanguage,
            summaryLanguage = aiMeta.summaryLanguage,
            accessedDate = MarkdownFormatter.todayIsoDate(),
            summary = aiMeta.summary,
            keywords = aiMeta.keywords,
            bodyMarkdown = finalBody,
            apa7Citation = aiMeta.apa7Citation,
            sourceType = sourceType,
            assetsFolderName = assetsFolder,
            imageFileNames = assets.map { it.suggestedName },
            syncedToSaf = false,
        )
        if (paper.apa7Citation.isBlank()) {
            paper = paper.copy(apa7Citation = MarkdownFormatter.buildFallbackApa7(paper))
        }

        val savedFileNames = vaultStorage.writePaperToInternalVault(
            paper = paper,
            newAssets = assets,
        )
        paper = paper.copy(imageFileNames = savedFileNames)

        // Automatically sync to user's linked SAF folder if configured
        val safUri = vaultPreferences.settingsFlow.first().safFolderUri
        if (!safUri.isNullOrBlank()) {
            val syncResult = vaultStorage.syncPaperToSafFolder(paper, safUri)
            if (syncResult.isSuccess) {
                paper = paper.copy(syncedToSaf = true)
            }
        }

        val insertedId = paperDao.insertPaper(PaperEntity.fromDomain(paper))
        return paper.copy(id = insertedId)
    }

    private suspend fun ensureUniqueSlug(baseSlug: String): String {
        val existingSlugs = paperDao.getAllPapersSnapshot().map { it.slug }.toSet()
        if (baseSlug !in existingSlugs) return baseSlug
        var counter = 2
        while ("${baseSlug}_$counter" in existingSlugs) {
            counter++
        }
        return "${baseSlug}_$counter"
    }

    suspend fun updatePaper(updated: ResearchPaper, previous: ResearchPaper): ResearchPaper {
        val safeSlug = MarkdownFormatter.normalizeAscii(updated.slug)
            .take(88)
            .ifBlank { previous.slug }
        val newAssetsFolder = "${safeSlug}_assets"

        // Rewrite relative image paths in body if slug changed
        val updatedBody = if (previous.effectiveAssetsFolder != newAssetsFolder) {
            updated.bodyMarkdown.replace(
                "./${previous.effectiveAssetsFolder}/",
                "./$newAssetsFolder/",
            )
        } else {
            updated.bodyMarkdown
        }

        var normalized = updated.copy(
            slug = safeSlug,
            assetsFolderName = newAssetsFolder,
            bodyMarkdown = updatedBody,
            updatedAt = System.currentTimeMillis(),
        )

        val savedNames = vaultStorage.writePaperToInternalVault(
            paper = normalized,
            previousSlug = previous.slug,
            previousAssetsFolder = previous.effectiveAssetsFolder,
        )
        normalized = normalized.copy(imageFileNames = savedNames)

        val safUri = vaultPreferences.settingsFlow.first().safFolderUri
        if (!safUri.isNullOrBlank()) {
            val syncResult = vaultStorage.syncPaperToSafFolder(normalized, safUri)
            normalized = normalized.copy(syncedToSaf = syncResult.isSuccess)
        }

        paperDao.updatePaper(PaperEntity.fromDomain(normalized))
        return normalized
    }

    suspend fun syncPaperToSaf(paper: ResearchPaper): Result<String> {
        val safUri = vaultPreferences.settingsFlow.first().safFolderUri
            ?: return Result.failure(IllegalStateException("Primero selecciona una carpeta local en la pestaña Bóveda."))
        val result = vaultStorage.syncPaperToSafFolder(paper, safUri)
        if (result.isSuccess) {
            val updated = paper.copy(syncedToSaf = true, updatedAt = System.currentTimeMillis())
            paperDao.updatePaper(PaperEntity.fromDomain(updated))
        }
        return result
    }

    suspend fun syncAllPapersToSaf(): Result<Int> {
        val safUri = vaultPreferences.settingsFlow.first().safFolderUri
            ?: return Result.failure(IllegalStateException("Primero selecciona una carpeta local."))
        val papers = paperDao.getAllPapersSnapshot().map { it.toDomain() }
        var exportedCount = 0
        for (paper in papers) {
            val res = vaultStorage.syncPaperToSafFolder(paper, safUri)
            if (res.isSuccess) {
                exportedCount++
                if (!paper.syncedToSaf) {
                    paperDao.updatePaper(PaperEntity.fromDomain(paper.copy(syncedToSaf = true)))
                }
            }
        }
        return Result.success(exportedCount)
    }

    suspend fun createZipShareUri(paper: ResearchPaper): Uri =
        vaultStorage.createShareableZipUri(paper)

    suspend fun createLibraryBibTeXUri(): Uri {
        val papers = paperDao.getAllPapersSnapshot().map { it.toDomain() }
        require(papers.isNotEmpty()) { "Tu biblioteca aún no contiene fichas para exportar." }
        return vaultStorage.createShareableBibTeXUri(papers)
    }

    suspend fun deletePaper(paper: ResearchPaper) {
        paperDao.deletePaperById(paper.id)
        vaultStorage.deleteInternalPaperFiles(paper)
    }
}
