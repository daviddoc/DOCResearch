package com.example.ai

import android.util.Log
import com.example.model.AiMetadataResult
import com.example.model.RawMetaHints
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import org.json.JSONObject

private const val TAG = "AcademicAiService"
private const val PRIMARY_MODEL_NAME = "gemini-4-hydrogen"
private const val FALLBACK_MODEL_NAME = "gemini-3.5-flash-lite"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
)

class AcademicAiService {

    private val metadataSchema = Schema.obj(
        properties = mapOf(
            "bibType" to Schema.enumeration(
                values = listOf(
                    "article",
                    "online",
                    "book",
                    "inproceedings",
                    "incollection",
                    "techreport",
                    "phdthesis",
                    "misc",
                ),
                description = "Standard BibTeX entry type",
            ),
            "citekey" to Schema.string(description = "Clean BibTeX citation key, e.g. garcia2024aprendizaje"),
            "title" to Schema.string(description = "Exact full title of the work"),
            "authors" to Schema.array(
                items = Schema.string(),
                description = "Authors formatted as 'Surname, Given Name'",
            ),
            "year" to Schema.string(description = "4-digit publication year or 's. f.' if unknown"),
            "journal" to Schema.string(description = "Journal, website, or conference name if applicable"),
            "publisher" to Schema.string(description = "Publisher or institution name if applicable"),
            "volume" to Schema.string(description = "Journal volume number if applicable"),
            "number" to Schema.string(description = "Journal issue number if applicable"),
            "pages" to Schema.string(description = "Page range e.g. 115-134 if applicable"),
            "doi" to Schema.string(description = "Clean DOI string starting with 10. if present, else empty"),
            "url" to Schema.string(description = "Canonical URL if available"),
            "issnOrIsbn" to Schema.string(description = "ISSN or ISBN if available"),
            "detectedLanguage" to Schema.string(description = "ISO 639-1 language code of the original source, e.g. es, en, fr, de, pt"),
            "summaryLanguage" to Schema.enumeration(
                values = listOf("es", "en"),
                description = "Output language of summary and keywords: 'en' if original is English, 'es' if original is Spanish or any other language",
            ),
            "summary" to Schema.string(description = "Concise, rigorous academic summary (120-200 words) covering objective, methodology, and main findings"),
            "keywords" to Schema.array(
                items = Schema.string(),
                description = "5 to 8 concise academic keywords",
            ),
            "apa7Citation" to Schema.string(description = "Complete, accurate APA 7th edition reference with Markdown *italics* for journal/book titles and volume"),
            "shortFileTitle" to Schema.string(description = "3 to 5 concise words from the title for a safe filename"),
        ),
        optionalProperties = listOf(
            "journal",
            "publisher",
            "volume",
            "number",
            "pages",
            "doi",
            "url",
            "issnOrIsbn",
        ),
    )

    private fun metadataConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = metadataSchema
        maxOutputTokens = 4096
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private fun markdownConfig(level: ThinkingLevel) = generationConfig {
        maxOutputTokens = 8192
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private val primaryMetadataModel by lazy {
        Firebase.ai.generativeModel(
            modelName = PRIMARY_MODEL_NAME,
            generationConfig = metadataConfig(ThinkingLevel.LOW),
        )
    }

    private val fallbackMetadataModel by lazy {
        Firebase.ai.generativeModel(
            modelName = FALLBACK_MODEL_NAME,
            generationConfig = metadataConfig(ThinkingLevel.MINIMAL),
        )
    }

    private val primaryMarkdownModel by lazy {
        Firebase.ai.generativeModel(
            modelName = PRIMARY_MODEL_NAME,
            generationConfig = markdownConfig(ThinkingLevel.LOW),
        )
    }

    private val fallbackMarkdownModel by lazy {
        Firebase.ai.generativeModel(
            modelName = FALLBACK_MODEL_NAME,
            generationConfig = markdownConfig(ThinkingLevel.MINIMAL),
        )
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        block: suspend (GenerativeModel) -> T,
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primary) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary model hit transient error; falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback) }
    }

    /**
     * Generates normalized BibTeX metadata, academic summary (honoring EN/ES -> original,
     * other languages -> Spanish), keywords, APA 7 citation, and short filename title from text.
     */
    suspend fun extractMetadataFromText(
        contentText: String,
        hints: RawMetaHints,
    ): AiMetadataResult {
        val promptText = buildMetadataPrompt(hints = hints, excerpt = contentText.take(18_000))
        val jsonString = runWithFallback(primaryMetadataModel, fallbackMetadataModel) { model ->
            val buffer = StringBuilder()
            model.generateContentStream(promptText).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    buffer.append(delta)
                }
            }
            buffer.toString()
        }
        return parseMetadataJson(jsonString, hints)
    }

    /**
     * Extracts BibTeX metadata, summary, keywords, and APA 7 directly from PDF bytes via Gemini multimodal.
     */
    suspend fun extractMetadataFromPdf(
        pdfBytes: ByteArray,
        fileName: String,
        hints: RawMetaHints,
    ): AiMetadataResult {
        val promptContent: Content = content {
            inlineData(pdfBytes, "application/pdf")
            text(
                buildMetadataPrompt(
                    hints = hints.copy(title = hints.title.ifBlank { fileName.removeSuffix(".pdf") }),
                    excerpt = "Analiza directamente el archivo PDF adjunto ($fileName).",
                )
            )
        }
        val jsonString = runWithFallback(primaryMetadataModel, fallbackMetadataModel) { model ->
            val buffer = StringBuilder()
            model.generateContentStream(promptContent).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    buffer.append(delta)
                }
            }
            buffer.toString()
        }
        return parseMetadataJson(jsonString, hints)
    }

    /**
     * Extracts clean, structured full-article Markdown from a PDF document using streaming.
     */
    suspend fun extractMarkdownBodyFromPdf(
        pdfBytes: ByteArray,
        fileName: String,
        onChunkProgress: (Int) -> Unit = {},
    ): String {
        val promptContent: Content = content {
            inlineData(pdfBytes, "application/pdf")
            text(
                """
                Convierte el cuerpo completo de este documento PDF académico ("$fileName") a Markdown limpio y bien estructurado.
                Reglas estrictas:
                - Mantén el texto en el idioma ORIGINAL del documento (no traduzcas el cuerpo del artículo).
                - Respeta el orden correcto de lectura incluso si el PDF tiene dos columnas.
                - Usa encabezados Markdown comenzando en ### (para encajar bajo '## Artículo completo').
                - Conserva tablas en formato Markdown, listas, citas textuales y ecuaciones en LaTeX (${'$'}...${'$'} o ${'$'}${'$'}...${'$'}${'$'}).
                - Omite números de página repetidos, encabezados/pies repetitivos de revista y artefactos de maquetación.
                - NO incluyas frontmatter YAML, NO añadas introducción ni explicación previa, devuelve únicamente el Markdown del artículo.
                """.trimIndent()
            )
        }
        val body = runWithFallback(primaryMarkdownModel, fallbackMarkdownModel) { model ->
            val buffer = StringBuilder()
            model.generateContentStream(promptContent).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    buffer.append(delta)
                    onChunkProgress(buffer.length)
                }
            }
            buffer.toString()
        }
        return body.trim()
    }

    /**
     * Cleans pasted unstructured plain text into readable Markdown headings and paragraphs.
     */
    suspend fun structurePastedTextToMarkdown(rawText: String): String {
        if (rawText.length > 22_000) {
            // Preserve very long pasted articles verbatim without risking truncation
            return rawText.trim()
        }
        val prompt = """
            Formatea el siguiente texto académico en Markdown limpio y bien estructurado, conservando TODO el contenido original sin resumirlo ni traducirlo.
            - Usa encabezados comenzando en ### para secciones.
            - Preserva citas, listas, tablas y énfasis.
            - No incluyas frontmatter YAML ni comentarios tuyos; devuelve solo el Markdown limpio.

            TEXTO:
            $rawText
        """.trimIndent()

        val body = runWithFallback(primaryMarkdownModel, fallbackMarkdownModel) { model ->
            val buffer = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    buffer.append(delta)
                }
            }
            buffer.toString()
        }
        return body.trim().ifBlank { rawText.trim() }
    }

    private fun buildMetadataPrompt(hints: RawMetaHints, excerpt: String): String {
        val hintsBlock = buildString {
            if (hints.title.isNotBlank()) appendLine("- title_hint: ${hints.title}")
            if (hints.authors.isNotEmpty()) appendLine("- authors_hint: ${hints.authors.joinToString("; ")}")
            if (hints.year.isNotBlank()) appendLine("- year_hint: ${hints.year}")
            if (hints.journal.isNotBlank()) appendLine("- journal_hint: ${hints.journal}")
            if (hints.publisher.isNotBlank()) appendLine("- publisher_hint: ${hints.publisher}")
            if (hints.volume.isNotBlank()) appendLine("- volume_hint: ${hints.volume}")
            if (hints.number.isNotBlank()) appendLine("- issue_hint: ${hints.number}")
            if (hints.pages.isNotBlank()) appendLine("- pages_hint: ${hints.pages}")
            if (hints.doi.isNotBlank()) appendLine("- doi_hint: ${hints.doi}")
            if (hints.url.isNotBlank()) appendLine("- url_hint: ${hints.url}")
            if (hints.issnOrIsbn.isNotBlank()) appendLine("- issn_isbn_hint: ${hints.issnOrIsbn}")
            if (hints.language.isNotBlank()) appendLine("- language_hint: ${hints.language}")
            if (hints.bibType.isNotBlank()) appendLine("- bibType_hint: ${hints.bibType}")
        }

        return """
            Eres un bibliotecario académico experto en catalogación BibTeX y normativa APA 7.ª edición.
            Analiza el documento proporcionado y extrae sus metadatos bibliográficos exactos, un resumen académico riguroso, palabras clave y la referencia APA 7 completa.

            REGLA CRÍTICA DE IDIOMA (OBLIGATORIA):
            1. Detecta el idioma principal del documento original (`detectedLanguage`, código ISO 639-1 como "es", "en", "fr", "de", "pt", "it").
            2. Si el documento original está en ESPAÑOL ("es") o INGLÉS ("en"):
               - Redacta `summary` y `keywords` en ese MISMO idioma original (`summaryLanguage` = "es" o "en").
            3. Si el documento original está en CUALQUIER OTRO IDIOMA (francés, alemán, portugués, italiano, chino, etc.):
               - Traduce y redacta `summary` y `keywords` al ESPAÑOL (`summaryLanguage` = "es").

            REGLAS BIBLIOGRÁFICAS:
            - Prioriza los datos verificados de CrossRef/HTML en los indicios si están completos; no inventes volumen, número, páginas ni DOI si no existen.
            - Formatea cada autor como "Apellido, Nombre" (o "Apellido, N." si solo hay iniciales).
            - Redacta `apa7Citation` siguiendo estrictamente APA 7.ª edición, usando *cursivas* en Markdown para títulos de revista/libro y número de volumen, e incluyendo https://doi.org/... o la URL al final si corresponde.
            - `shortFileTitle`: 3 a 5 palabras clave del título para formar el nombre de archivo `Apellido_Año_TituloCorto`.

            INDICIOS PREVIOS (CrossRef / HTML):
            ${hintsBlock.ifBlank { "(sin indicios previos)" }}

            CONTENIDO DEL DOCUMENTO:
            $excerpt
        """.trimIndent()
    }

    private fun parseMetadataJson(jsonString: String, hints: RawMetaHints): AiMetadataResult {
        if (jsonString.isBlank()) {
            throw IllegalStateException("Gemini devolvió una respuesta vacía al analizar los metadatos.")
        }
        val json = JSONObject(jsonString)

        val authorsArr = json.optJSONArray("authors")
        val authors = mutableListOf<String>()
        if (authorsArr != null) {
            for (i in 0 until authorsArr.length()) {
                val item = authorsArr.optString(i).trim()
                if (item.isNotBlank()) authors += item
            }
        }

        val keywordsArr = json.optJSONArray("keywords")
        val keywords = mutableListOf<String>()
        if (keywordsArr != null) {
            for (i in 0 until keywordsArr.length()) {
                val item = keywordsArr.optString(i).trim()
                if (item.isNotBlank()) keywords += item
            }
        }

        val detectedLang = json.optString("detectedLanguage", hints.language.ifBlank { "es" })
            .lowercase()
            .substringBefore("-")
            .ifBlank { "es" }

        // Enforce the user's exact language rule defensively
        val enforcedSummaryLang = if (detectedLang == "en") "en" else "es"

        return AiMetadataResult(
            bibType = json.optString("bibType", hints.bibType.ifBlank { "article" }).ifBlank { "article" },
            citekey = json.optString("citekey", "").trim(),
            title = json.optString("title", hints.title).trim().ifBlank { hints.title.ifBlank { "Documento sin título" } },
            authors = authors.ifEmpty { hints.authors },
            year = json.optString("year", hints.year).trim().ifBlank { hints.year.ifBlank { "s. f." } },
            journal = json.optString("journal", hints.journal).trim().ifBlank { hints.journal },
            publisher = json.optString("publisher", hints.publisher).trim().ifBlank { hints.publisher },
            volume = json.optString("volume", hints.volume).trim().ifBlank { hints.volume },
            number = json.optString("number", hints.number).trim().ifBlank { hints.number },
            pages = json.optString("pages", hints.pages).trim().ifBlank { hints.pages },
            doi = json.optString("doi", hints.doi).trim().ifBlank { hints.doi },
            url = json.optString("url", hints.url).trim().ifBlank { hints.url },
            issnOrIsbn = json.optString("issnOrIsbn", hints.issnOrIsbn).trim().ifBlank { hints.issnOrIsbn },
            detectedLanguage = detectedLang,
            summaryLanguage = enforcedSummaryLang,
            summary = json.optString("summary", hints.description).trim(),
            keywords = keywords.ifEmpty { hints.keywords },
            apa7Citation = json.optString("apa7Citation", "").trim(),
            shortFileTitle = json.optString("shortFileTitle", "").trim(),
        )
    }
}
