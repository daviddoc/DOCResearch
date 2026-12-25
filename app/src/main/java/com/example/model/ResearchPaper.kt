package com.example.model

enum class SourceType(val code: String, val displayLabel: String) {
    WEB("web", "Web"),
    DOI("doi", "DOI"),
    PDF("pdf", "PDF"),
    FILE("file", "Archivo"),
    TEXT("text", "Texto"),
    ;

    companion object {
        fun fromCode(code: String): SourceType =
            entries.firstOrNull { it.code.equals(code, ignoreCase = true) } ?: WEB
    }
}

enum class BibType(val bibKey: String, val displayLabel: String) {
    ARTICLE("article", "Artículo"),
    ONLINE("online", "Web"),
    BOOK("book", "Libro"),
    INPROCEEDINGS("inproceedings", "Congreso"),
    INCOLLECTION("incollection", "Capítulo"),
    TECHREPORT("techreport", "Informe"),
    PHDTHESIS("phdthesis", "Tesis"),
    MISC("misc", "Documento"),
    ;

    companion object {
        fun fromKey(key: String): BibType =
            entries.firstOrNull { it.bibKey.equals(key.trim(), ignoreCase = true) } ?: ARTICLE
    }
}

data class ResearchPaper(
    val id: Long = 0L,
    val slug: String,
    val bibType: String = "article",
    val citekey: String = "",
    val title: String,
    val authors: List<String> = emptyList(),
    val year: String = "",
    val journal: String = "",
    val publisher: String = "",
    val volume: String = "",
    val number: String = "",
    val pages: String = "",
    val doi: String = "",
    val url: String = "",
    val issnOrIsbn: String = "",
    val language: String = "es",
    val summaryLanguage: String = "es",
    val accessedDate: String = "",
    val summary: String = "",
    val keywords: List<String> = emptyList(),
    val bodyMarkdown: String = "",
    val apa7Citation: String = "",
    val sourceType: SourceType = SourceType.WEB,
    val assetsFolderName: String = "",
    val imageFileNames: List<String> = emptyList(),
    val syncedToSaf: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
) {
    val markdownFileName: String
        get() = "$slug.md"

    val effectiveAssetsFolder: String
        get() = assetsFolderName.ifBlank { "${slug}_assets" }
}

data class RawMetaHints(
    val title: String = "",
    val authors: List<String> = emptyList(),
    val year: String = "",
    val journal: String = "",
    val publisher: String = "",
    val volume: String = "",
    val number: String = "",
    val pages: String = "",
    val doi: String = "",
    val url: String = "",
    val issnOrIsbn: String = "",
    val keywords: List<String> = emptyList(),
    val description: String = "",
    val language: String = "",
    val bibType: String = "",
)

data class DownloadedAsset(
    val placeholderToken: String,
    val suggestedName: String,
    val altText: String,
    val extension: String,
    val bytes: ByteArray,
    val originalUrl: String = "",
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is DownloadedAsset) return false
        return placeholderToken == other.placeholderToken && suggestedName == other.suggestedName
    }

    override fun hashCode(): Int = 31 * placeholderToken.hashCode() + suggestedName.hashCode()
}

data class WebExtractionResult(
    val resolvedUrl: String,
    val metaHints: RawMetaHints,
    val markdownBodyWithTokens: String,
    val plainTextExcerpt: String,
    val assets: List<DownloadedAsset>,
    val sourceType: SourceType,
)

data class AiMetadataResult(
    val bibType: String,
    val citekey: String,
    val title: String,
    val authors: List<String>,
    val year: String,
    val journal: String,
    val publisher: String,
    val volume: String,
    val number: String,
    val pages: String,
    val doi: String,
    val url: String,
    val issnOrIsbn: String,
    val detectedLanguage: String,
    val summaryLanguage: String,
    val summary: String,
    val keywords: List<String>,
    val apa7Citation: String,
    val shortFileTitle: String,
)

sealed interface ExtractionState {
    data object Idle : ExtractionState
    data class Working(val stageTitle: String, val stageDetail: String, val progress: Float) : ExtractionState
    data class Success(val paperId: Long) : ExtractionState
    data class Error(val message: String) : ExtractionState
}
