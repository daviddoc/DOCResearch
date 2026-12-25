package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.example.model.ResearchPaper
import com.example.model.SourceType

@Entity(tableName = "research_papers")
data class PaperEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val slug: String,
    val bibType: String,
    val citekey: String,
    val title: String,
    val authorsSerialized: String,
    val year: String,
    val journal: String,
    val publisher: String,
    val volume: String,
    val number: String,
    val pages: String,
    val doi: String,
    val url: String,
    val issnOrIsbn: String,
    val language: String,
    val summaryLanguage: String,
    val accessedDate: String,
    val summary: String,
    val keywordsSerialized: String,
    val bodyMarkdown: String,
    val apa7Citation: String,
    val sourceTypeCode: String,
    val assetsFolderName: String,
    val imageFileNamesSerialized: String,
    val syncedToSaf: Boolean,
    val createdAt: Long,
    val updatedAt: Long,
) {
    fun toDomain(): ResearchPaper = ResearchPaper(
        id = id,
        slug = slug,
        bibType = bibType,
        citekey = citekey,
        title = title,
        authors = deserializeList(authorsSerialized),
        year = year,
        journal = journal,
        publisher = publisher,
        volume = volume,
        number = number,
        pages = pages,
        doi = doi,
        url = url,
        issnOrIsbn = issnOrIsbn,
        language = language,
        summaryLanguage = summaryLanguage,
        accessedDate = accessedDate,
        summary = summary,
        keywords = deserializeList(keywordsSerialized),
        bodyMarkdown = bodyMarkdown,
        apa7Citation = apa7Citation,
        sourceType = SourceType.fromCode(sourceTypeCode),
        assetsFolderName = assetsFolderName,
        imageFileNames = deserializeList(imageFileNamesSerialized),
        syncedToSaf = syncedToSaf,
        createdAt = createdAt,
        updatedAt = updatedAt,
    )

    companion object {
        private const val DELIMITER = "\u001F"

        fun serializeList(items: List<String>): String =
            items.map { it.trim() }.filter { it.isNotBlank() }.joinToString(DELIMITER)

        fun deserializeList(raw: String): List<String> =
            if (raw.isBlank()) emptyList() else raw.split(DELIMITER).filter { it.isNotBlank() }

        fun fromDomain(paper: ResearchPaper): PaperEntity = PaperEntity(
            id = paper.id,
            slug = paper.slug,
            bibType = paper.bibType,
            citekey = paper.citekey,
            title = paper.title,
            authorsSerialized = serializeList(paper.authors),
            year = paper.year,
            journal = paper.journal,
            publisher = paper.publisher,
            volume = paper.volume,
            number = paper.number,
            pages = paper.pages,
            doi = paper.doi,
            url = paper.url,
            issnOrIsbn = paper.issnOrIsbn,
            language = paper.language,
            summaryLanguage = paper.summaryLanguage,
            accessedDate = paper.accessedDate,
            summary = paper.summary,
            keywordsSerialized = serializeList(paper.keywords),
            bodyMarkdown = paper.bodyMarkdown,
            apa7Citation = paper.apa7Citation,
            sourceTypeCode = paper.sourceType.code,
            assetsFolderName = paper.effectiveAssetsFolder,
            imageFileNamesSerialized = serializeList(paper.imageFileNames),
            syncedToSaf = paper.syncedToSaf,
            createdAt = paper.createdAt,
            updatedAt = paper.updatedAt,
        )
    }
}
