package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.SaveAlt
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.model.MarkdownFormatter
import com.example.model.ResearchPaper
import com.example.ui.theme.CodeMonoFamily
import com.example.ui.theme.EditorialSerifFamily
import java.io.File
import java.util.Locale

@Composable
fun PaperDetailScreen(
    paper: ResearchPaper,
    assetFiles: List<File>,
    hasSafFolder: Boolean,
    showBackButton: Boolean,
    onBack: () -> Unit,
    onSavePaper: (ResearchPaper) -> Unit,
    onSyncToSaf: () -> Unit,
    onShareZip: () -> Unit,
    onDelete: () -> Unit,
    onCopiedNotice: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (showBackButton) {
        BackHandler(onBack = onBack)
    }

    var selectedTab by remember(paper.id) { mutableIntStateOf(0) }
    var showDeleteDialog by remember { mutableStateOf(false) }
    val clipboard = LocalClipboardManager.current

    val fullMarkdown = remember(paper) { MarkdownFormatter.renderFullMarkdown(paper) }
    val bibTeXText = remember(paper) { MarkdownFormatter.renderBibTeX(paper) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        // Editorial top action bar
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            tonalElevation = 1.dp,
        ) {
            Column {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                ) {
                    if (showBackButton) {
                        IconButton(
                            onClick = onBack,
                            modifier = Modifier.testTag("detail_back_button"),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = stringResource(R.string.action_back),
                            )
                        }
                    } else {
                        Spacer(Modifier.width(10.dp))
                    }

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = paper.markdownFileName,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = paper.title,
                            style = MaterialTheme.typography.titleSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    IconButton(
                        onClick = onSyncToSaf,
                        modifier = Modifier.testTag("detail_sync_saf_button"),
                    ) {
                        Icon(
                            imageVector = if (paper.syncedToSaf) Icons.Filled.CheckCircle else Icons.Filled.SaveAlt,
                            contentDescription = stringResource(R.string.detail_sync_folder),
                            tint = if (paper.syncedToSaf) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary,
                        )
                    }

                    IconButton(
                        onClick = onShareZip,
                        modifier = Modifier.testTag("detail_share_zip_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.FolderZip,
                            contentDescription = stringResource(R.string.detail_share_zip),
                        )
                    }

                    IconButton(
                        onClick = { showDeleteDialog = true },
                        modifier = Modifier.testTag("detail_delete_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.DeleteOutline,
                            contentDescription = stringResource(R.string.detail_delete),
                            tint = MaterialTheme.colorScheme.error,
                        )
                    }
                }

                val tabs = listOf(
                    stringResource(R.string.detail_tab_reader),
                    stringResource(R.string.detail_tab_edit),
                    stringResource(R.string.detail_tab_markdown),
                    stringResource(R.string.detail_tab_assets),
                )
                PrimaryScrollableTabRow(
                    selectedTabIndex = selectedTab,
                    edgePadding = 12.dp,
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                ) {
                    tabs.forEachIndexed { index, title ->
                        Tab(
                            selected = selectedTab == index,
                            onClick = { selectedTab = index },
                            text = { Text(title) },
                            modifier = Modifier.testTag("detail_tab_$index"),
                        )
                    }
                }
            }
        }

        when (selectedTab) {
            0 -> PaperReaderTab(
                paper = paper,
                assetFiles = assetFiles,
                hasSafFolder = hasSafFolder,
                onCopyApa = {
                    clipboard.setText(AnnotatedString(paper.apa7Citation))
                    onCopiedNotice("Cita APA 7 copiada al portapapeles.")
                },
                onSyncToSaf = onSyncToSaf,
                onShareZip = onShareZip,
                modifier = Modifier.weight(1f),
            )

            1 -> PaperEditorTab(
                paper = paper,
                onSave = { updated ->
                    onSavePaper(updated)
                    selectedTab = 0
                },
                modifier = Modifier.weight(1f),
            )

            2 -> PaperRawMarkdownTab(
                paper = paper,
                fullMarkdown = fullMarkdown,
                onCopyMarkdown = {
                    clipboard.setText(AnnotatedString(fullMarkdown))
                    onCopiedNotice("Markdown completo copiado al portapapeles.")
                },
                onShareZip = onShareZip,
                modifier = Modifier.weight(1f),
            )

            3 -> PaperAssetsAndBibTeXTab(
                paper = paper,
                assetFiles = assetFiles,
                bibTeXText = bibTeXText,
                onCopyText = { text, label ->
                    clipboard.setText(AnnotatedString(text))
                    onCopiedNotice("$label copiado.")
                },
                modifier = Modifier.weight(1f),
            )
        }
    }

    if (showDeleteDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteDialog = false },
            title = { Text(stringResource(R.string.detail_delete_confirm_title)) },
            text = { Text(stringResource(R.string.detail_delete_confirm_body)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDeleteDialog = false
                        onDelete()
                    }
                ) {
                    Text(
                        text = stringResource(R.string.action_confirm_delete),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteDialog = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PaperReaderTab(
    paper: ResearchPaper,
    assetFiles: List<File>,
    hasSafFolder: Boolean,
    onCopyApa: () -> Unit,
    onSyncToSaf: () -> Unit,
    onShareZip: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val assetByName = remember(assetFiles) { assetFiles.associateBy { it.name } }

    LazyColumn(
        contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 16.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = modifier.fillMaxSize(),
    ) {
        // Title & Authors
        item {
            Text(
                text = paper.title,
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onBackground,
            )
            if (paper.authors.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = paper.authors.joinToString(" · "),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.height(8.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (paper.year.isNotBlank()) {
                    MetaPill(text = paper.year)
                }
                MetaPill(text = "@${paper.bibType}")
                if (paper.citekey.isNotBlank()) {
                    MetaPill(text = paper.citekey)
                }
                val langText = if (paper.language.equals(paper.summaryLanguage, ignoreCase = true)) {
                    paper.language.uppercase(Locale.US)
                } else {
                    "${paper.language.uppercase(Locale.US)} → ${paper.summaryLanguage.uppercase(Locale.US)}"
                }
                MetaPill(text = langText)
            }
        }

        // YAML / BibTeX Metadata Table Card
        item {
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = "Metadatos YAML / BibTeX",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Spacer(Modifier.height(8.dp))
                    MetaRow("Archivo", paper.markdownFileName)
                    MetaRow("Carpeta imágenes", "${paper.effectiveAssetsFolder}/ (${assetFiles.size})")
                    if (paper.journal.isNotBlank()) MetaRow("Revista / Sitio", paper.journal)
                    if (paper.volume.isNotBlank() || paper.number.isNotBlank()) {
                        MetaRow("Vol. / Núm.", listOfNotNull(
                            paper.volume.takeIf { it.isNotBlank() }?.let { "Vol. $it" },
                            paper.number.takeIf { it.isNotBlank() }?.let { "Núm. $it" },
                        ).joinToString(" · "))
                    }
                    if (paper.pages.isNotBlank()) MetaRow("Páginas", paper.pages)
                    if (paper.publisher.isNotBlank()) MetaRow("Editorial", paper.publisher)
                    if (paper.doi.isNotBlank()) MetaRow("DOI", paper.doi)
                    if (paper.url.isNotBlank()) MetaRow("URL", paper.url)
                    if (paper.accessedDate.isNotBlank()) MetaRow("Acceso", paper.accessedDate)
                }
            }
        }

        // Summary Card
        item {
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = if (paper.summaryLanguage.equals("en", ignoreCase = true)) "Abstract" else "Resumen",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Spacer(Modifier.height(8.dp))
                    SelectionContainer {
                        Text(
                            text = paper.summary.ifBlank { "Sin resumen generado." },
                            style = MaterialTheme.typography.bodyLarge,
                        )
                    }
                }
            }
        }

        // Keywords
        if (paper.keywords.isNotEmpty()) {
            item {
                Text(
                    text = if (paper.summaryLanguage.equals("en", ignoreCase = true)) "Keywords" else "Palabras clave",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
                Spacer(Modifier.height(8.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    paper.keywords.forEach { kw ->
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer,
                        ) {
                            Text(
                                text = kw,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            )
                        }
                    }
                }
            }
        }

        // Full Article Preview with inline local images
        item {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Spacer(Modifier.height(10.dp))
            Text(
                text = if (paper.language.equals("en", ignoreCase = true)) "Full Article" else "Artículo completo",
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.primary,
            )
            Spacer(Modifier.height(10.dp))
            ArticleBodyRenderer(
                bodyMarkdown = paper.bodyMarkdown,
                assetByName = assetByName,
            )
        }

        // APA 7 Reference Card at the bottom (matching the document structure)
        item {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Spacer(Modifier.height(10.dp))
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f),
                ),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.3f)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = "Referencia (APA 7)",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        TextButton(
                            onClick = onCopyApa,
                            modifier = Modifier.testTag("copy_apa7_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.ContentCopy,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.detail_copy_apa))
                        }
                    }
                    SelectionContainer {
                        Text(
                            text = parseInlineItalics(paper.apa7Citation),
                            fontFamily = EditorialSerifFamily,
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }
        }

        // Quick export buttons
        item {
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                if (hasSafFolder) {
                    Button(
                        onClick = onSyncToSaf,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(Icons.Filled.SaveAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Guardar en carpeta")
                    }
                }
                OutlinedButton(
                    onClick = onShareZip,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(Icons.Filled.FolderZip, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Compartir ZIP")
                }
            }
        }
    }
}

@Composable
private fun ArticleBodyRenderer(
    bodyMarkdown: String,
    assetByName: Map<String, File>,
) {
    val imageRegex = remember { Regex("""!\[([^\]]*)\]\(\./[^/]+/([^)]+)\)""") }
    val blocks = remember(bodyMarkdown) {
        bodyMarkdown.split(Regex("\n{2,}")).map { it.trim() }.filter { it.isNotBlank() }
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        for (block in blocks) {
            val imgMatch = imageRegex.find(block)
            if (imgMatch != null && block.lines().size <= 2) {
                val alt = imgMatch.groupValues[1]
                val fileName = imgMatch.groupValues[2]
                val localFile = assetByName[fileName]
                if (localFile != null && localFile.exists()) {
                    Card(
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column {
                            AsyncImage(
                                model = localFile,
                                contentDescription = alt.ifBlank { fileName },
                                contentScale = ContentScale.Fit,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(16f / 10f)
                                    .background(MaterialTheme.colorScheme.surfaceContainerLow),
                            )
                            Text(
                                text = alt.ifBlank { fileName },
                                style = MaterialTheme.typography.bodySmall,
                                fontStyle = FontStyle.Italic,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(10.dp),
                            )
                        }
                    }
                    continue
                }
            }

            when {
                block.startsWith("### ") || block.startsWith("## ") || block.startsWith("# ") -> {
                    val headingText = block.trimStart('#').trim()
                    Text(
                        text = headingText,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                }
                block.startsWith("> ") -> {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = block.lines().joinToString("\n") { it.removePrefix("> ").trim() },
                            style = MaterialTheme.typography.bodyMedium,
                            fontStyle = FontStyle.Italic,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(12.dp),
                        )
                    }
                }
                else -> {
                    SelectionContainer {
                        Text(
                            text = parseInlineItalics(block),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PaperRawMarkdownTab(
    paper: ResearchPaper,
    fullMarkdown: String,
    onCopyMarkdown: () -> Unit,
    onShareZip: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxSize()) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
        ) {
            Button(
                onClick = onCopyMarkdown,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .weight(1f)
                    .testTag("copy_markdown_button"),
            ) {
                Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(17.dp))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.detail_copy_md))
            }
            OutlinedButton(
                onClick = onShareZip,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.weight(1f),
            ) {
                Icon(Icons.Filled.FolderZip, contentDescription = null, modifier = Modifier.size(17.dp))
                Spacer(Modifier.width(6.dp))
                Text("ZIP")
            }
        }

        LazyColumn(
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 96.dp),
            modifier = Modifier.weight(1f),
        ) {
            item {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text(
                            text = paper.markdownFileName,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.secondary,
                        )
                        Spacer(Modifier.height(8.dp))
                        SelectionContainer {
                            Text(
                                text = fullMarkdown,
                                fontFamily = CodeMonoFamily,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PaperAssetsAndBibTeXTab(
    paper: ResearchPaper,
    assetFiles: List<File>,
    bibTeXText: String,
    onCopyText: (String, String) -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyColumn(
        contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 16.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier = modifier.fillMaxSize(),
    ) {
        item {
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = "Entrada BibTeX (.bib)",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        TextButton(
                            onClick = { onCopyText(bibTeXText, "Bloque BibTeX") },
                            modifier = Modifier.testTag("copy_bibtex_button"),
                        ) {
                            Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.detail_copy_bibtex))
                        }
                    }
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        SelectionContainer {
                            Text(
                                text = bibTeXText,
                                fontFamily = CodeMonoFamily,
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier
                                    .horizontalScroll(rememberScrollState())
                                    .padding(12.dp),
                            )
                        }
                    }
                }
            }
        }

        item {
            Text(
                text = "Carpeta de imágenes: ${paper.effectiveAssetsFolder}/",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = if (assetFiles.isEmpty()) {
                    "Esta ficha no contiene imágenes descargadas."
                } else {
                    "${assetFiles.size} imágenes guardadas localmente con enlaces relativos en el Markdown."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        if (assetFiles.isEmpty()) {
            item {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.padding(28.dp),
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(
                                imageVector = Icons.Filled.Image,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(32.dp),
                            )
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = "Sin imágenes adjuntas",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        } else {
            items(assetFiles.size) { idx ->
                val file = assetFiles[idx]
                val relativeRef = "![](./${paper.effectiveAssetsFolder}/${file.name})"
                Card(
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column {
                        AsyncImage(
                            model = file,
                            contentDescription = file.name,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(16f / 9f)
                                .clip(RoundedCornerShape(topStart = 14.dp, topEnd = 14.dp)),
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = file.name,
                                    style = MaterialTheme.typography.titleSmall,
                                )
                                Text(
                                    text = relativeRef,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            IconButton(
                                onClick = { onCopyText(relativeRef, "Enlace Markdown") },
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.ContentCopy,
                                    contentDescription = "Copiar enlace Markdown",
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MetaPill(text: String) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
        )
    }
}

@Composable
private fun MetaRow(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp),
    ) {
        Text(
            text = "$label:",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(126.dp),
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
    }
}

private fun parseInlineItalics(text: String): AnnotatedString = buildAnnotatedString {
    val tokenRegex = Regex("""(\*\*[^*]+\*\*|\*[^*]+\*)""")
    var cursor = 0
    for (match in tokenRegex.findAll(text)) {
        if (match.range.first > cursor) {
            append(text.substring(cursor, match.range.first))
        }
        val token = match.value
        if (token.startsWith("**") && token.endsWith("**")) {
            withStyle(SpanStyle(fontWeight = FontWeight.Bold)) {
                append(token.removeSurrounding("**"))
            }
        } else if (token.startsWith("*") && token.endsWith("*")) {
            withStyle(SpanStyle(fontStyle = FontStyle.Italic)) {
                append(token.removeSurrounding("*"))
            }
        } else {
            append(token)
        }
        cursor = match.range.last + 1
    }
    if (cursor < text.length) {
        append(text.substring(cursor))
    }
}
