package com.example.extraction

import android.util.Log
import com.example.model.RawMetaHints
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.URLEncoder

private const val TAG = "CrossRefClient"

class CrossRefClient(private val httpClient: OkHttpClient) {

    companion object {
        private val DOI_REGEX = Regex(
            """10\.\d{4,9}/[-._;()/:A-Za-z0-9]+""",
            RegexOption.IGNORE_CASE
        )

        fun extractDoi(input: String): String? {
            val match = DOI_REGEX.find(input) ?: return null
            return match.value.trimEnd('.', ',', ';', ')', ']', '"', '\'')
        }
    }

    suspend fun fetchMetadataByDoi(doi: String): RawMetaHints? = withContext(Dispatchers.IO) {
        val cleanDoi = doi
            .trim()
            .removePrefix("https://doi.org/")
            .removePrefix("http://doi.org/")
            .removePrefix("http://dx.doi.org/")
            .removePrefix("https://dx.doi.org/")
            .removePrefix("doi:")
            .trim()

        if (cleanDoi.isBlank()) return@withContext null

        try {
            val encoded = URLEncoder.encode(cleanDoi, "UTF-8")
            val request = Request.Builder()
                .url("https://api.crossref.org/works/$encoded")
                .header("User-Agent", "DOCResearch/1.0 (Academic Research Markdown Extractor)")
                .header("Accept", "application/json")
                .build()

            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    Log.w(TAG, "CrossRef returned HTTP ${response.code} for DOI $cleanDoi")
                    return@withContext null
                }
                val body = response.body?.string() ?: return@withContext null
                val root = JSONObject(body)
                val msg = root.optJSONObject("message") ?: return@withContext null

                val title = msg.optJSONArray("title")?.optString(0).orEmpty()
                val journal = msg.optJSONArray("container-title")?.optString(0).orEmpty()
                val publisher = msg.optString("publisher", "")
                val volume = msg.optString("volume", "")
                val issue = msg.optString("issue", "")
                val pages = msg.optString("page", "")
                val url = msg.optString("URL", "https://doi.org/$cleanDoi")
                val language = msg.optString("language", "")
                val issn = msg.optJSONArray("ISSN")?.optString(0).orEmpty()
                    .ifBlank { msg.optJSONArray("ISBN")?.optString(0).orEmpty() }
                val abstractRaw = msg.optString("abstract", "")
                    .replace(Regex("<[^>]+>"), " ")
                    .replace(Regex("\\s+"), " ")
                    .trim()

                val authors = mutableListOf<String>()
                val authorArray = msg.optJSONArray("author")
                if (authorArray != null) {
                    for (i in 0 until authorArray.length()) {
                        val a = authorArray.optJSONObject(i) ?: continue
                        val family = a.optString("family", "").trim()
                        val given = a.optString("given", "").trim()
                        val literal = a.optString("name", "").trim()
                        when {
                            family.isNotBlank() && given.isNotBlank() -> authors += "$family, $given"
                            family.isNotBlank() -> authors += family
                            literal.isNotBlank() -> authors += literal
                        }
                    }
                }

                val year = extractCrossRefYear(msg)
                val crossRefType = msg.optString("type", "")
                val bibType = mapCrossRefType(crossRefType)

                val subjects = mutableListOf<String>()
                val subjectArr = msg.optJSONArray("subject")
                if (subjectArr != null) {
                    for (i in 0 until subjectArr.length()) {
                        val s = subjectArr.optString(i).trim()
                        if (s.isNotBlank()) subjects += s
                    }
                }

                RawMetaHints(
                    title = title,
                    authors = authors,
                    year = year,
                    journal = journal,
                    publisher = publisher,
                    volume = volume,
                    number = issue,
                    pages = pages,
                    doi = cleanDoi,
                    url = url,
                    issnOrIsbn = issn,
                    keywords = subjects.take(8),
                    description = abstractRaw,
                    language = language,
                    bibType = bibType,
                )
            }
        } catch (e: Exception) {
            Log.w(TAG, "CrossRef lookup failed for $cleanDoi", e)
            null
        }
    }

    private fun extractCrossRefYear(msg: JSONObject): String {
        val candidateKeys = listOf("published-print", "published-online", "issued", "created")
        for (key in candidateKeys) {
            val dateObj = msg.optJSONObject(key) ?: continue
            val parts = dateObj.optJSONArray("date-parts")?.optJSONArray(0) ?: continue
            val yearInt = parts.optInt(0, 0)
            if (yearInt in 1800..2100) return yearInt.toString()
        }
        return ""
    }

    private fun mapCrossRefType(type: String): String = when (type.lowercase()) {
        "journal-article" -> "article"
        "book", "monograph", "edited-book" -> "book"
        "book-chapter", "book-section" -> "incollection"
        "proceedings-article" -> "inproceedings"
        "report" -> "techreport"
        "dissertation" -> "phdthesis"
        else -> "article"
    }
}
