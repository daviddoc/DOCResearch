package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.BibType
import com.example.model.ResearchPaper

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PaperEditorTab(
    paper: ResearchPaper,
    onSave: (ResearchPaper) -> Unit,
    modifier: Modifier = Modifier,
) {
    var slug by remember(paper.id, paper.updatedAt) { mutableStateOf(paper.slug) }
    var bibType by remember(paper.id, paper.updatedAt) { mutableStateOf(paper.bibType) }
    var citekey by remember(paper.id, paper.updatedAt) { mutableStateOf(paper.citekey) }
    var title by remember(paper.id, paper.updatedAt) { mutableStateOf(paper.title) }
    var authorsText by remember(paper.id, paper.updatedAt) {
        mutableStateOf(paper.authors.joinToString("\n"))
    }
    var year by remember(paper.id, paper.updatedAt) { mutableStateOf(paper.year) }
    var journal by remember(paper.id, paper.updatedAt) { mutableStateOf(paper.journal) }
    var volume by remember(paper.id, paper.updatedAt) { mutableStateOf(paper.volume) }
    var number by remember(paper.id, paper.updatedAt) { mutableStateOf(paper.number) }
    var pages by remember(paper.id, paper.updatedAt) { mutableStateOf(paper.pages) }
    var publisher by remember(paper.id, paper.updatedAt) { mutableStateOf(paper.publisher) }
    var doi by remember(paper.id, paper.updatedAt) { mutableStateOf(paper.doi) }
    var url by remember(paper.id, paper.updatedAt) { mutableStateOf(paper.url) }
    var summary by remember(paper.id, paper.updatedAt) { mutableStateOf(paper.summary) }
    var keywordsText by remember(paper.id, paper.updatedAt) {
        mutableStateOf(paper.keywords.joinToString(", "))
    }
    var apa7 by remember(paper.id, paper.updatedAt) { mutableStateOf(paper.apa7Citation) }

    LazyColumn(
        contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 16.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = modifier.fillMaxSize(),
    ) {
        item {
            Text(
                text = "Nombre de archivo y tipo BibTeX",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary,
            )
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = slug,
                onValueChange = { slug = it },
                label = { Text("Nombre base del archivo (.md y _assets)") },
                supportingText = { Text("Se guardará como ${slug.trim()}.md y ${slug.trim()}_assets/") },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("edit_slug_input"),
            )
        }

        item {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                BibType.entries.forEach { type ->
                    FilterChip(
                        selected = bibType.equals(type.bibKey, ignoreCase = true),
                        onClick = { bibType = type.bibKey },
                        label = { Text(type.displayLabel) },
                    )
                }
            }
        }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = citekey,
                    onValueChange = { citekey = it },
                    label = { Text("Citekey BibTeX") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1.4f),
                )
                OutlinedTextField(
                    value = year,
                    onValueChange = { year = it },
                    label = { Text("Año") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(0.9f),
                )
            }
        }

        item {
            OutlinedTextField(
                value = title,
                onValueChange = { title = it },
                label = { Text("Título completo") },
                minLines = 2,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("edit_title_input"),
            )
        }

        item {
            OutlinedTextField(
                value = authorsText,
                onValueChange = { authorsText = it },
                label = { Text("Autores (uno por línea: Apellido, Nombre)") },
                minLines = 2,
                maxLines = 5,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth(),
            )
        }

        item {
            OutlinedTextField(
                value = journal,
                onValueChange = { journal = it },
                label = { Text("Revista / Sitio / Congreso") },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth(),
            )
        }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = volume,
                    onValueChange = { volume = it },
                    label = { Text("Vol.") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f),
                )
                OutlinedTextField(
                    value = number,
                    onValueChange = { number = it },
                    label = { Text("Núm.") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f),
                )
                OutlinedTextField(
                    value = pages,
                    onValueChange = { pages = it },
                    label = { Text("Páginas") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1.2f),
                )
            }
        }

        item {
            OutlinedTextField(
                value = publisher,
                onValueChange = { publisher = it },
                label = { Text("Editorial / Institución") },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth(),
            )
        }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = doi,
                    onValueChange = { doi = it },
                    label = { Text("DOI") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    label = { Text("URL") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }

        item {
            Spacer(Modifier.height(4.dp))
            Text(
                text = "Resumen, palabras clave y cita APA 7",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary,
            )
        }

        item {
            OutlinedTextField(
                value = summary,
                onValueChange = { summary = it },
                label = { Text("Resumen") },
                minLines = 4,
                maxLines = 9,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth(),
            )
        }

        item {
            OutlinedTextField(
                value = keywordsText,
                onValueChange = { keywordsText = it },
                label = { Text("Palabras clave (separadas por comas)") },
                minLines = 2,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth(),
            )
        }

        item {
            OutlinedTextField(
                value = apa7,
                onValueChange = { apa7 = it },
                label = { Text("Cita completa APA 7") },
                minLines = 3,
                maxLines = 6,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("edit_apa7_input"),
            )
        }

        item {
            Spacer(Modifier.height(4.dp))
            Button(
                onClick = {
                    val parsedAuthors = authorsText
                        .lines()
                        .map { it.trim() }
                        .filter { it.isNotBlank() }
                    val parsedKeywords = keywordsText
                        .split(",", ";")
                        .map { it.trim() }
                        .filter { it.isNotBlank() }
                    onSave(
                        paper.copy(
                            slug = slug.trim().ifBlank { paper.slug },
                            bibType = bibType.trim().ifBlank { "article" },
                            citekey = citekey.trim(),
                            title = title.trim().ifBlank { paper.title },
                            authors = parsedAuthors,
                            year = year.trim(),
                            journal = journal.trim(),
                            volume = volume.trim(),
                            number = number.trim(),
                            pages = pages.trim(),
                            publisher = publisher.trim(),
                            doi = doi.trim(),
                            url = url.trim(),
                            summary = summary.trim(),
                            keywords = parsedKeywords,
                            apa7Citation = apa7.trim(),
                        )
                    )
                },
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("save_paper_changes_button"),
            ) {
                Icon(
                    imageVector = Icons.Filled.Save,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.detail_save_changes))
            }
        }
    }
}
