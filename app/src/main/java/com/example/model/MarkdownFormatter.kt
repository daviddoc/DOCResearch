package com.example.model

import java.text.Normalizer
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object MarkdownFormatter {

    private val NON_ALNUM_REGEX = Regex("[^A-Za-z0-9]+")
    private val COMBINING_MARKS_REGEX = Regex("\\p{InCombiningDiacriticalMarks}+")

    fun todayIsoDate(): String =
        SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

    /**
     * Generates a safe APA-style short filename slug: `Apellido_Año_TituloCorto`
     * suitable for Android, Windows, macOS, Linux, Obsidian, and Syncthing.
     */
    fun buildSafeApaSlug(
        authors: List<String>,
        year: String,
        shortTitle: String,
        fallbackTitle: String,
    ): String {
        val rawAuthor = authors.firstOrNull().orEmpty().trim()
        val surname = extractPrimarySurname(rawAuthor).ifBlank { "Anonimo" }
        val cleanYear = Regex("(19|20)\\d{2}").find(year)?.value ?: "sf"
        val titleSource = shortTitle.ifBlank { fallbackTitle }.trim()
        val cleanWords = normalizeAscii(titleSource)
            .split("_")
            .filter { it.isNotBlank() }
            .take(6)
            .joinToString("_")
            .ifBlank { "Documento" }

        val combined = "${normalizeAscii(surname)}_${cleanYear}_${cleanWords}"
            .replace(Regex("_+"), "_")
            .trim('_')

        return combined.take(88).trimEnd('_').ifBlank { "Documento_${System.currentTimeMillis()}" }
    }

    private fun extractPrimarySurname(author: String): String {
        if (author.isBlank()) return ""
        return if (author.contains(",")) {
            author.substringBefore(",").trim()
        } else {
            val parts = author.split(Regex("\\s+")).filter { it.isNotBlank() }
            parts.lastOrNull().orEmpty()
        }
    }

    fun normalizeAscii(input: String): String {
        val decomposed = Normalizer.normalize(input, Normalizer.Form.NFD)
        val stripped = COMBINING_MARKS_REGEX.replace(decomposed, "")
        return NON_ALNUM_REGEX.replace(stripped, "_").trim('_')
    }

    fun buildCitekey(authors: List<String>, year: String, title: String): String {
        val surname = normalizeAscii(extractPrimarySurname(authors.firstOrNull().orEmpty()))
            .lowercase(Locale.US)
            .replace("_", "")
            .ifBlank { "ref" }
        val cleanYear = Regex("(19|20)\\d{2}").find(year)?.value ?: "nd"
        val firstWord = normalizeAscii(title)
            .split("_")
            .firstOrNull { it.length >= 3 }
            ?.lowercase(Locale.US)
            .orEmpty()
        return "$surname$cleanYear$firstWord"
    }

    /**
     * Renders the complete standalone Markdown document:
     * 1. YAML Frontmatter with BibTeX fields
     * 2. Summary
     * 3. Keywords
     * 4. Full Article with relative local asset paths
     * 5. APA 7 Reference at the bottom
     */
    fun renderFullMarkdown(paper: ResearchPaper): String {
        val isEnglishOutput = paper.summaryLanguage.equals("en", ignoreCase = true)
        val summaryHeading = if (isEnglishOutput) "Abstract" else "Resumen"
        val keywordsHeading = if (isEnglishOutput) "Keywords" else "Palabras clave"
        val bodyHeading = if (paper.language.equals("en", ignoreCase = true)) {
            "Full Article"
        } else {
            "Artículo completo"
        }
        val citationHeading = if (isEnglishOutput) "Reference (APA 7)" else "Referencia (APA 7)"

        val sb = StringBuilder()
        sb.appendLine("---")
        sb.appendLine("type: ${yamlScalar(paper.bibType.ifBlank { "article" })}")
        sb.appendLine("citekey: ${yamlScalar(paper.citekey.ifBlank { buildCitekey(paper.authors, paper.year, paper.title) })}")
        sb.appendLine("title: ${yamlQuoted(paper.title)}")
        if (paper.authors.isNotEmpty()) {
            sb.appendLine("author:")
            paper.authors.forEach { author ->
                sb.appendLine("  - ${yamlQuoted(author)}")
            }
        } else {
            sb.appendLine("author: []")
        }
        sb.appendLine("year: ${yamlQuoted(paper.year.ifBlank { "s. f." })}")
        if (paper.journal.isNotBlank()) sb.appendLine("journal: ${yamlQuoted(paper.journal)}")
        if (paper.volume.isNotBlank()) sb.appendLine("volume: ${yamlQuoted(paper.volume)}")
        if (paper.number.isNotBlank()) sb.appendLine("number: ${yamlQuoted(paper.number)}")
        if (paper.pages.isNotBlank()) sb.appendLine("pages: ${yamlQuoted(paper.pages)}")
        if (paper.publisher.isNotBlank()) sb.appendLine("publisher: ${yamlQuoted(paper.publisher)}")
        if (paper.doi.isNotBlank()) sb.appendLine("doi: ${yamlQuoted(paper.doi)}")
        if (paper.issnOrIsbn.isNotBlank()) sb.appendLine("issn_isbn: ${yamlQuoted(paper.issnOrIsbn)}")
        if (paper.url.isNotBlank()) sb.appendLine("url: ${yamlQuoted(paper.url)}")
        sb.appendLine("language: ${yamlQuoted(paper.language.ifBlank { "es" })}")
        sb.appendLine("accessed: ${yamlQuoted(paper.accessedDate.ifBlank { todayIsoDate() })}")
        sb.appendLine("source_type: ${yamlQuoted(paper.sourceType.code)}")
        sb.appendLine("assets_dir: ${yamlQuoted(paper.effectiveAssetsFolder)}")
        if (paper.keywords.isNotEmpty()) {
            sb.appendLine("keywords:")
            paper.keywords.forEach { kw ->
                sb.appendLine("  - ${yamlQuoted(kw)}")
            }
        } else {
            sb.appendLine("keywords: []")
        }
        sb.appendLine("---")
        sb.appendLine()
        sb.appendLine("# ${paper.title.trim()}")
        sb.appendLine()
        sb.appendLine("## $summaryHeading")
        sb.appendLine()
        sb.appendLine(paper.summary.trim().ifBlank { "—" })
        sb.appendLine()
        sb.appendLine("## $keywordsHeading")
        sb.appendLine()
        if (paper.keywords.isNotEmpty()) {
            sb.appendLine(paper.keywords.joinToString(" · ") { "`${it.trim()}`" })
        } else {
            sb.appendLine("—")
        }
        sb.appendLine()
        sb.appendLine("---")
        sb.appendLine()
        sb.appendLine("## $bodyHeading")
        sb.appendLine()
        sb.appendLine(paper.bodyMarkdown.trim().ifBlank { "_Sin contenido textual extraído._" })
        sb.appendLine()
        sb.appendLine("---")
        sb.appendLine()
        sb.appendLine("## $citationHeading")
        sb.appendLine()
        sb.appendLine(paper.apa7Citation.trim().ifBlank { buildFallbackApa7(paper) })
        return sb.toString()
    }

    /**
     * Generates a clean standard BibTeX entry for Zotero, JabRef, or LaTeX.
     */
    fun renderBibTeX(paper: ResearchPaper): String {
        val type = paper.bibType.lowercase(Locale.US).ifBlank { "article" }
        val key = paper.citekey.ifBlank { buildCitekey(paper.authors, paper.year, paper.title) }
        val fields = mutableListOf<Pair<String, String>>()
        if (paper.title.isNotBlank()) fields += "title" to "{${escapeBib(paper.title)}}"
        if (paper.authors.isNotEmpty()) {
            fields += "author" to "{${paper.authors.joinToString(" and ") { escapeBib(it) }}}"
        }
        if (paper.year.isNotBlank()) fields += "year" to "{${escapeBib(paper.year)}}"
        if (paper.journal.isNotBlank()) fields += "journal" to "{${escapeBib(paper.journal)}}"
        if (paper.volume.isNotBlank()) fields += "volume" to "{${escapeBib(paper.volume)}}"
        if (paper.number.isNotBlank()) fields += "number" to "{${escapeBib(paper.number)}}"
        if (paper.pages.isNotBlank()) fields += "pages" to "{${escapeBib(paper.pages)}}"
        if (paper.publisher.isNotBlank()) fields += "publisher" to "{${escapeBib(paper.publisher)}}"
        if (paper.doi.isNotBlank()) fields += "doi" to "{${escapeBib(paper.doi)}}"
        if (paper.issnOrIsbn.isNotBlank()) fields += "issn" to "{${escapeBib(paper.issnOrIsbn)}}"
        if (paper.url.isNotBlank()) fields += "url" to "{${escapeBib(paper.url)}}"
        if (paper.keywords.isNotEmpty()) {
            fields += "keywords" to "{${paper.keywords.joinToString(", ") { escapeBib(it) }}}"
        }
        if (paper.language.isNotBlank()) fields += "language" to "{${escapeBib(paper.language)}}"

        return buildString {
            appendLine("@$type{$key,")
            fields.forEachIndexed { index, (k, v) ->
                val trailingComma = if (index < fields.lastIndex) "," else ""
                appendLine("  $k = $v$trailingComma")
            }
            append("}")
        }
    }

    fun buildFallbackApa7(paper: ResearchPaper): String {
        val authorsText = if (paper.authors.isEmpty()) {
            "Autor desconocido"
        } else {
            paper.authors.joinToString(", ")
        }
        val yearPart = paper.year.ifBlank { "s. f." }
        val container = buildString {
            if (paper.journal.isNotBlank()) {
                append("*${paper.journal}*")
                if (paper.volume.isNotBlank()) {
                    append(", *${paper.volume}*")
                    if (paper.number.isNotBlank()) append("(${paper.number})")
                }
                if (paper.pages.isNotBlank()) append(", ${paper.pages}")
                append(".")
            } else if (paper.publisher.isNotBlank()) {
                append("${paper.publisher}.")
            }
        }
        val locator = when {
            paper.doi.isNotBlank() -> {
                val cleanDoi = paper.doi.removePrefix("https://doi.org/").removePrefix("http://dx.doi.org/")
                " https://doi.org/$cleanDoi"
            }
            paper.url.isNotBlank() -> " ${paper.url}"
            else -> ""
        }
        return "$authorsText ($yearPart). ${paper.title.trim()}. $container$locator"
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    private fun yamlScalar(value: String): String =
        value.trim().replace("\n", " ")

    private fun yamlQuoted(value: String): String {
        val escaped = value
            .replace("\\", "\\\\")
            .replace("\"", "\\\"")
            .replace("\n", " ")
            .trim()
        return "\"$escaped\""
    }

    private fun escapeBib(value: String): String =
        value.replace("\n", " ").replace("{", "\\{").replace("}", "\\}").trim()
}
