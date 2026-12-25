package com.example.extraction

import android.graphics.BitmapFactory
import android.util.Log
import com.example.model.DownloadedAsset
import com.example.model.RawMetaHints
import com.example.model.SourceType
import com.example.model.WebExtractionResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import org.jsoup.nodes.Node
import org.jsoup.nodes.TextNode
import java.net.URI
import java.util.Locale

private const val TAG = "WebContentExtractor"
private const val MAX_IMAGES_PER_ARTICLE = 16
private const val MAX_IMAGE_BYTES = 6 * 1024 * 1024 // 6 MB per image
private const val MIN_IMAGE_DIMENSION = 110

class WebContentExtractor(
    private val httpClient: OkHttpClient,
    private val crossRefClient: CrossRefClient,
) {

    suspend fun extractFromUrlOrDoi(
        rawInput: String,
        onStatus: (String) -> Unit = {},
    ): WebExtractionResult = withContext(Dispatchers.IO) {
        val trimmed = rawInput.trim()
        require(trimmed.isNotBlank()) { "Introduce una URL o un DOI válido." }

        val detectedDoiFromInput = CrossRefClient.extractDoi(trimmed)
        val isPureDoi = !trimmed.startsWith("http://", ignoreCase = true) &&
            !trimmed.startsWith("https://", ignoreCase = true) &&
            detectedDoiFromInput != null

        val targetUrl = when {
            isPureDoi -> "https://doi.org/$detectedDoiFromInput"
            trimmed.startsWith("http://", ignoreCase = true) ||
                trimmed.startsWith("https://", ignoreCase = true) -> trimmed
            else -> "https://$trimmed"
        }

        // Security check: only allow http/https URLs
        val parsedUri = runCatching { URI(targetUrl) }.getOrNull()
        require(parsedUri != null && (parsedUri.scheme == "http" || parsedUri.scheme == "https")) {
            "Solo se admiten direcciones HTTP o HTTPS válidas."
        }

        var crossRefHints: RawMetaHints? = null
        if (detectedDoiFromInput != null) {
            onStatus("Consultando metadatos bibliográficos en CrossRef…")
            crossRefHints = crossRefClient.fetchMetadataByDoi(detectedDoiFromInput)
        }

        onStatus("Descargando página web…")
        val fetchResult = fetchHtml(targetUrl)

        if (fetchResult == null) {
            // If direct web fetch failed (e.g., publisher paywall / 403), but CrossRef succeeded,
            // return structured metadata + abstract so the researcher still gets a valid ficha!
            if (crossRefHints != null) {
                val fallbackBody = buildString {
                    appendLine("> *Nota: La editorial bloqueó la descarga directa del HTML completo (posible acceso institucional o muro de pago). Se recuperaron los metadatos oficiales vía CrossRef.*")
                    if (crossRefHints.description.isNotBlank()) {
                        appendLine()
                        appendLine(crossRefHints.description)
                    }
                }
                return@withContext WebExtractionResult(
                    resolvedUrl = crossRefHints.url.ifBlank { targetUrl },
                    metaHints = crossRefHints,
                    markdownBodyWithTokens = fallbackBody,
                    plainTextExcerpt = crossRefHints.description.ifBlank { crossRefHints.title },
                    assets = emptyList(),
                    sourceType = SourceType.DOI,
                )
            }
            throw IllegalStateException(
                "No se pudo descargar la página (posible bloqueo o muro de pago). " +
                    "Puedes guardar la página como PDF o pegar el texto en la pestaña 'Pegar texto'."
            )
        }

        val (finalUrl, html) = fetchResult
        val document = Jsoup.parse(html, finalUrl)

        val htmlMeta = extractMetaHints(document, finalUrl)
        val embeddedDoi = htmlMeta.doi.ifBlank {
            CrossRefClient.extractDoi(finalUrl)
                ?: CrossRefClient.extractDoi(document.text().take(6000))
                .orEmpty()
        }

        if (crossRefHints == null && embeddedDoi.isNotBlank()) {
            onStatus("DOI detectado ($embeddedDoi). Enriqueciendo desde CrossRef…")
            crossRefHints = crossRefClient.fetchMetadataByDoi(embeddedDoi)
        }

        val mergedMeta = mergeMetaHints(primary = crossRefHints, secondary = htmlMeta, finalUrl = finalUrl)

        onStatus("Convirtiendo estructura del artículo a Markdown…")
        val articleRoot = selectArticleRoot(document)
        cleanNoiseElements(articleRoot)

        val imageCandidates = mutableListOf<ImageCandidate>()
        val markdownWithTokens = htmlElementToMarkdown(articleRoot, imageCandidates)
            .replace(Regex("\n{3,}"), "\n\n")
            .trim()

        onStatus("Descargando imágenes locales del artículo (${imageCandidates.size} detectadas)…")
        val downloadedAssets = downloadValidImages(
            candidates = imageCandidates,
            refererUrl = finalUrl,
        )

        // Replace un-downloaded image tokens cleanly so no dangling tokens remain
        val downloadedTokens = downloadedAssets.map { it.placeholderToken }.toSet()
        var cleanedMarkdown = markdownWithTokens
        for (candidate in imageCandidates) {
            if (candidate.token !in downloadedTokens) {
                cleanedMarkdown = cleanedMarkdown.replace(candidate.token, "")
            }
        }
        cleanedMarkdown = cleanedMarkdown.replace(Regex("\n{3,}"), "\n\n").trim()

        val plainTextExcerpt = articleRoot.text().take(18_000)

        WebExtractionResult(
            resolvedUrl = finalUrl,
            metaHints = mergedMeta,
            markdownBodyWithTokens = cleanedMarkdown,
            plainTextExcerpt = plainTextExcerpt,
            assets = downloadedAssets,
            sourceType = if (isPureDoi) SourceType.DOI else SourceType.WEB,
        )
    }

    fun parseLocalHtml(html: String, baseUrl: String = ""): WebExtractionResult {
        val document = Jsoup.parse(html, baseUrl)
        val htmlMeta = extractMetaHints(document, baseUrl)
        val articleRoot = selectArticleRoot(document)
        cleanNoiseElements(articleRoot)
        val imageCandidates = mutableListOf<ImageCandidate>()
        var markdown = htmlElementToMarkdown(articleRoot, imageCandidates)
        for (candidate in imageCandidates) {
            markdown = markdown.replace(candidate.token, "")
        }
        return WebExtractionResult(
            resolvedUrl = baseUrl,
            metaHints = htmlMeta,
            markdownBodyWithTokens = markdown.replace(Regex("\n{3,}"), "\n\n").trim(),
            plainTextExcerpt = articleRoot.text().take(18_000),
            assets = emptyList(),
            sourceType = SourceType.FILE,
        )
    }

    private fun fetchHtml(url: String): Pair<String, String>? {
        return try {
            val request = Request.Builder()
                .url(url)
                .header(
                    "User-Agent",
                    "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"
                )
                .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
                .header("Accept-Language", "es-ES,es;q=0.9,en-US;q=0.8,en;q=0.7")
                .build()

            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    Log.w(TAG, "Web fetch failed with HTTP ${response.code} for $url")
                    return null
                }
                val contentType = response.header("Content-Type").orEmpty()
                if (contentType.contains("application/pdf", ignoreCase = true)) {
                    Log.w(TAG, "URL points directly to a PDF: $url")
                    return null
                }
                val html = response.body?.string().orEmpty()
                if (html.isBlank()) return null
                response.request.url.toString() to html
            }
        } catch (e: Exception) {
            Log.w(TAG, "Error fetching URL $url", e)
            null
        }
    }

    private fun extractMetaHints(doc: Document, url: String): RawMetaHints {
        fun meta(vararg names: String): String {
            for (name in names) {
                val el = doc.selectFirst("meta[name=$name], meta[property=$name]")
                val content = el?.attr("content")?.trim().orEmpty()
                if (content.isNotBlank()) return content
            }
            return ""
        }

        val authors = doc.select(
            "meta[name=citation_author], meta[name=DC.Creator], meta[name=dc.creator], meta[name=author], meta[property=article:author]"
        ).map { it.attr("content").trim() }
            .filter { it.isNotBlank() && !it.startsWith("http") }
            .distinct()
            .toMutableList()

        val title = meta("citation_title", "DC.Title", "dc.title", "og:title", "twitter:title")
            .ifBlank { doc.selectFirst("h1")?.text()?.trim().orEmpty() }
            .ifBlank { doc.title().trim() }

        val dateRaw = meta(
            "citation_publication_date",
            "citation_date",
            "citation_online_date",
            "DC.Date",
            "article:published_time",
            "datePublished",
        )
        val year = Regex("(19|20)\\d{2}").find(dateRaw)?.value.orEmpty()

        val journal = meta(
            "citation_journal_title",
            "citation_conference_title",
            "citation_book_title",
            "og:site_name",
        )
        val publisher = meta("citation_publisher", "DC.Publisher", "dc.publisher")
        val volume = meta("citation_volume")
        val number = meta("citation_issue")
        val firstPage = meta("citation_firstpage")
        val lastPage = meta("citation_lastpage")
        val pages = when {
            firstPage.isNotBlank() && lastPage.isNotBlank() -> "$firstPage-$lastPage"
            firstPage.isNotBlank() -> firstPage
            else -> ""
        }
        val doi = meta("citation_doi", "DC.Identifier.DOI", "prism.doi")
            .removePrefix("doi:")
            .removePrefix("https://doi.org/")
            .trim()
        val issn = meta("citation_issn", "citation_isbn")
        val description = meta("citation_abstract", "description", "og:description")
        val language = meta("citation_language", "DC.Language")
            .ifBlank { doc.selectFirst("html")?.attr("lang")?.substringBefore("-").orEmpty() }

        val keywords = meta("citation_keywords", "keywords", "news_keywords")
            .split(",", ";")
            .map { it.trim() }
            .filter { it.length in 2..60 }
            .distinct()
            .take(8)

        // Check JSON-LD for missing author/date info
        val ldScripts = doc.select("script[type=application/ld+json]")
        var ldYear = year
        for (script in ldScripts) {
            runCatching {
                val rawJson = script.data().trim()
                val obj = if (rawJson.startsWith("[")) {
                    JSONArray(rawJson).optJSONObject(0)
                } else {
                    JSONObject(rawJson)
                } ?: return@runCatching
                if (ldYear.isBlank()) {
                    val dp = obj.optString("datePublished", "")
                    ldYear = Regex("(19|20)\\d{2}").find(dp)?.value.orEmpty()
                }
                if (authors.isEmpty()) {
                    when (val a = obj.opt("author")) {
                        is JSONObject -> a.optString("name").takeIf { it.isNotBlank() }?.let { authors += it }
                        is JSONArray -> {
                            for (i in 0 until a.length()) {
                                val item = a.opt(i)
                                if (item is JSONObject) {
                                    item.optString("name").takeIf { it.isNotBlank() }?.let { authors += it }
                                } else if (item is String && item.isNotBlank()) {
                                    authors += item
                                }
                            }
                        }
                    }
                }
            }
        }

        val guessedType = if (journal.isNotBlank() && (doi.isNotBlank() || volume.isNotBlank())) {
            "article"
        } else {
            "online"
        }

        return RawMetaHints(
            title = title,
            authors = authors.distinct(),
            year = ldYear,
            journal = journal,
            publisher = publisher,
            volume = volume,
            number = number,
            pages = pages,
            doi = doi,
            url = url,
            issnOrIsbn = issn,
            keywords = keywords,
            description = description,
            language = language.lowercase(Locale.US),
            bibType = guessedType,
        )
    }

    private fun mergeMetaHints(
        primary: RawMetaHints?,
        secondary: RawMetaHints,
        finalUrl: String,
    ): RawMetaHints {
        if (primary == null) return secondary.copy(url = secondary.url.ifBlank { finalUrl })
        return RawMetaHints(
            title = primary.title.ifBlank { secondary.title },
            authors = primary.authors.ifEmpty { secondary.authors },
            year = primary.year.ifBlank { secondary.year },
            journal = primary.journal.ifBlank { secondary.journal },
            publisher = primary.publisher.ifBlank { secondary.publisher },
            volume = primary.volume.ifBlank { secondary.volume },
            number = primary.number.ifBlank { secondary.number },
            pages = primary.pages.ifBlank { secondary.pages },
            doi = primary.doi.ifBlank { secondary.doi },
            url = finalUrl.ifBlank { primary.url.ifBlank { secondary.url } },
            issnOrIsbn = primary.issnOrIsbn.ifBlank { secondary.issnOrIsbn },
            keywords = (primary.keywords + secondary.keywords).distinct().take(8),
            description = primary.description.ifBlank { secondary.description },
            language = primary.language.ifBlank { secondary.language },
            bibType = primary.bibType.ifBlank { secondary.bibType },
        )
    }

    private fun selectArticleRoot(doc: Document): Element {
        val selectors = listOf(
            "article",
            "main article",
            "main",
            "[role=main]",
            ".article-content",
            ".article-body",
            ".entry-content",
            ".post-content",
            "#content",
            "#main-content",
            ".mw-parser-output",
        )
        for (selector in selectors) {
            val candidate = doc.selectFirst(selector)
            if (candidate != null && candidate.text().length > 250) {
                return candidate.clone()
            }
        }
        return doc.body().clone()
    }

    private fun cleanNoiseElements(root: Element) {
        root.select(
            "script, style, noscript, iframe, nav, footer, aside, form, button, svg, " +
                ".sidebar, .advertisement, .ads, .cookie-banner, .share-buttons, .social-share, " +
                ".related-posts, .comments, #comments, .breadcrumb, .toc-toggle"
        ).remove()
    }

    private data class ImageCandidate(
        val token: String,
        val url: String,
        val alt: String,
    )

    private fun htmlElementToMarkdown(
        root: Element,
        imageCandidates: MutableList<ImageCandidate>,
    ): String {
        val sb = StringBuilder()

        fun renderInline(node: Node): String {
            return when (node) {
                is TextNode -> node.text().replace(Regex("\\s+"), " ")
                is Element -> when (node.tagName().lowercase(Locale.US)) {
                    "br" -> "\n"
                    "strong", "b" -> {
                        val inner = node.childNodes().joinToString("") { renderInline(it) }.trim()
                        if (inner.isNotBlank()) "**$inner**" else ""
                    }
                    "em", "i" -> {
                        val inner = node.childNodes().joinToString("") { renderInline(it) }.trim()
                        if (inner.isNotBlank()) "*$inner*" else ""
                    }
                    "code" -> {
                        val inner = node.text().trim()
                        if (inner.isNotBlank()) "`$inner`" else ""
                    }
                    "a" -> {
                        val href = node.absUrl("href").trim()
                        val label = node.childNodes().joinToString("") { renderInline(it) }.trim()
                        when {
                            label.isBlank() -> ""
                            href.startsWith("http") -> "[$label]($href)"
                            else -> label
                        }
                    }
                    "sup" -> "^${node.text().trim()}"
                    "sub" -> "_${node.text().trim()}"
                    "img" -> registerImage(node, imageCandidates)
                    else -> node.childNodes().joinToString("") { renderInline(it) }
                }
                else -> ""
            }
        }

        fun walkBlock(node: Node) {
            when (node) {
                is TextNode -> {
                    val t = node.text().trim()
                    if (t.length > 2) {
                        sb.append(t).append("\n\n")
                    }
                }
                is Element -> {
                    when (val tag = node.tagName().lowercase(Locale.US)) {
                        "h1", "h2", "h3", "h4", "h5", "h6" -> {
                            val level = tag.removePrefix("h").toIntOrNull()?.coerceIn(2, 6) ?: 2
                            // Offset by +1 so headings sit cleanly beneath `## Artículo completo`
                            val hashes = "#".repeat((level + 1).coerceAtMost(6))
                            val text = node.text().trim()
                            if (text.isNotBlank()) {
                                sb.append("\n$hashes $text\n\n")
                            }
                        }
                        "p" -> {
                            val text = node.childNodes().joinToString("") { renderInline(it) }.trim()
                            if (text.isNotBlank()) {
                                sb.append(text).append("\n\n")
                            }
                        }
                        "blockquote" -> {
                            val text = node.text().trim()
                            if (text.isNotBlank()) {
                                text.lines().forEach { line ->
                                    sb.append("> ").append(line.trim()).append("\n")
                                }
                                sb.append("\n")
                            }
                        }
                        "pre" -> {
                            val code = node.text().trimEnd()
                            if (code.isNotBlank()) {
                                sb.append("```\n").append(code).append("\n```\n\n")
                            }
                        }
                        "ul" -> {
                            node.select("> li").forEach { li ->
                                val itemText = li.childNodes().joinToString("") { renderInline(it) }.trim()
                                if (itemText.isNotBlank()) {
                                    sb.append("- ").append(itemText).append("\n")
                                }
                            }
                            sb.append("\n")
                        }
                        "ol" -> {
                            node.select("> li").forEachIndexed { idx, li ->
                                val itemText = li.childNodes().joinToString("") { renderInline(it) }.trim()
                                if (itemText.isNotBlank()) {
                                    sb.append("${idx + 1}. ").append(itemText).append("\n")
                                }
                            }
                            sb.append("\n")
                        }
                        "figure" -> {
                            val img = node.selectFirst("img")
                            val caption = node.selectFirst("figcaption")?.text()?.trim().orEmpty()
                            if (img != null) {
                                val token = registerImage(img, imageCandidates, captionOverride = caption)
                                if (token.isNotBlank()) {
                                    sb.append("\n").append(token).append("\n")
                                    if (caption.isNotBlank()) {
                                        sb.append("*").append(caption).append("*\n")
                                    }
                                    sb.append("\n")
                                }
                            } else if (caption.isNotBlank()) {
                                sb.append("*$caption*\n\n")
                            }
                        }
                        "img" -> {
                            val token = registerImage(node, imageCandidates)
                            if (token.isNotBlank()) {
                                sb.append("\n").append(token).append("\n\n")
                            }
                        }
                        "table" -> {
                            val rows = node.select("tr")
                            if (rows.isNotEmpty()) {
                                rows.forEachIndexed { rowIndex, tr ->
                                    val cells = tr.select("th, td").map {
                                        it.text().replace("|", "\\|").trim()
                                    }
                                    if (cells.isNotEmpty()) {
                                        sb.append("| ").append(cells.joinToString(" | ")).append(" |\n")
                                        if (rowIndex == 0) {
                                            sb.append("| ").append(cells.joinToString(" | ") { "---" }).append(" |\n")
                                        }
                                    }
                                }
                                sb.append("\n")
                            }
                        }
                        else -> {
                            node.childNodes().forEach { child -> walkBlock(child) }
                        }
                    }
                }
            }
        }

        walkBlock(root)
        return sb.toString()
    }

    private fun registerImage(
        img: Element,
        candidates: MutableList<ImageCandidate>,
        captionOverride: String = "",
    ): String {
        if (candidates.size >= MAX_IMAGES_PER_ARTICLE) return ""
        val rawUrl = resolveBestImageUrl(img) ?: return ""
        val lower = rawUrl.lowercase(Locale.US)
        if (lower.startsWith("data:") || lower.endsWith(".svg") || lower.endsWith(".ico") ||
            lower.contains("pixel") || lower.contains("tracker") || lower.contains("sprite") ||
            lower.contains("logo") || lower.contains("avatar")
        ) {
            return ""
        }
        val existing = candidates.firstOrNull { it.url == rawUrl }
        if (existing != null) return existing.token

        val index = candidates.size + 1
        val token = "[[BIBLIOMD_IMG_$index]]"
        val alt = captionOverride
            .ifBlank { img.attr("alt").trim() }
            .ifBlank { img.attr("title").trim() }
            .ifBlank { "Figura $index" }
            .replace("[", "(")
            .replace("]", ")")
            .take(140)
        candidates += ImageCandidate(token = token, url = rawUrl, alt = alt)
        return token
    }

    private fun resolveBestImageUrl(img: Element): String? {
        val candidates = listOf(
            img.absUrl("data-original"),
            img.absUrl("data-src"),
            img.absUrl("data-lazy-src"),
            img.absUrl("src"),
        ).filter { it.startsWith("http://") || it.startsWith("https://") }
        if (candidates.isNotEmpty()) return candidates.first()

        val srcset = img.attr("srcset").trim()
        if (srcset.isNotBlank()) {
            val firstEntry = srcset.split(",").lastOrNull()?.trim()?.split(" ")?.firstOrNull()
            if (!firstEntry.isNullOrBlank()) {
                return runCatching { URI(img.baseUri()).resolve(firstEntry).toString() }.getOrNull()
            }
        }
        return null
    }

    private fun downloadValidImages(
        candidates: List<ImageCandidate>,
        refererUrl: String,
    ): List<DownloadedAsset> {
        val result = mutableListOf<DownloadedAsset>()
        var savedCounter = 1
        for (candidate in candidates) {
            try {
                val request = Request.Builder()
                    .url(candidate.url)
                    .header("Referer", refererUrl)
                    .header(
                        "User-Agent",
                        "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"
                    )
                    .build()

                httpClient.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) return@use
                    val contentType = response.header("Content-Type").orEmpty().lowercase(Locale.US)
                    if (!contentType.startsWith("image/") || contentType.contains("svg")) return@use

                    val bytes = response.body?.bytes() ?: return@use
                    if (bytes.size < 2048 || bytes.size > MAX_IMAGE_BYTES) return@use

                    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                    if (bounds.outWidth < MIN_IMAGE_DIMENSION || bounds.outHeight < MIN_IMAGE_DIMENSION) {
                        return@use
                    }

                    val ext = when {
                        contentType.contains("png") -> "png"
                        contentType.contains("webp") -> "webp"
                        contentType.contains("gif") -> "gif"
                        else -> "jpg"
                    }
                    val fileName = "img_%02d.%s".format(Locale.US, savedCounter++, ext)
                    result += DownloadedAsset(
                        placeholderToken = candidate.token,
                        suggestedName = fileName,
                        altText = candidate.alt,
                        extension = ext,
                        bytes = bytes,
                        originalUrl = candidate.url,
                    )
                }
            } catch (e: Exception) {
                Log.w(TAG, "Skipping image ${candidate.url}: ${e.message}")
            }
        }
        return result
    }
}
