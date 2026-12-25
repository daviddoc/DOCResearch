package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.ExtractionState
import com.example.ui.CaptureDraft
import com.example.ui.CaptureSourceMode

@Composable
fun CaptureScreen(
    draft: CaptureDraft,
    extractionState: ExtractionState,
    renderPdfPagesAsImages: Boolean,
    onModeChange: (CaptureSourceMode) -> Unit,
    onUrlChange: (String) -> Unit,
    onPastedTextChange: (String) -> Unit,
    onPastedSourceRefChange: (String) -> Unit,
    onPickFileClick: () -> Unit,
    onToggleRenderPdfPages: (Boolean) -> Unit,
    onExtractClick: () -> Unit,
    onDismissError: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val clipboard = LocalClipboardManager.current
    val isWorking = extractionState is ExtractionState.Working

    LazyColumn(
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 100.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 620.dp),
            ) {
                Text(
                    text = stringResource(R.string.capture_title),
                    style = MaterialTheme.typography.headlineLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = stringResource(R.string.capture_subtitle),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                Spacer(Modifier.height(18.dp))

                SingleChoiceSegmentedButtonRow(
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    val modes = listOf(
                        CaptureSourceMode.URL_OR_DOI to Pair(stringResource(R.string.capture_tab_url), Icons.Filled.Language),
                        CaptureSourceMode.LOCAL_FILE to Pair(stringResource(R.string.capture_tab_file), Icons.Filled.PictureAsPdf),
                        CaptureSourceMode.PASTED_TEXT to Pair(stringResource(R.string.capture_tab_text), Icons.Filled.Description),
                    )
                    modes.forEachIndexed { index, (mode, meta) ->
                        SegmentedButton(
                            selected = draft.mode == mode,
                            onClick = { if (!isWorking) onModeChange(mode) },
                            shape = SegmentedButtonDefaults.itemShape(index = index, count = modes.size),
                            enabled = !isWorking,
                            icon = {
                                Icon(
                                    imageVector = meta.second,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                            },
                            modifier = Modifier.testTag("capture_mode_${mode.name.lowercase()}"),
                        ) {
                            Text(
                                text = meta.first,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                style = MaterialTheme.typography.labelMedium,
                            )
                        }
                    }
                }

                Spacer(Modifier.height(18.dp))

                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                    ),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(18.dp)) {
                        when (draft.mode) {
                            CaptureSourceMode.URL_OR_DOI -> {
                                Text(
                                    text = stringResource(R.string.capture_url_label),
                                    style = MaterialTheme.typography.titleSmall,
                                )
                                Spacer(Modifier.height(8.dp))
                                OutlinedTextField(
                                    value = draft.urlOrDoi,
                                    onValueChange = onUrlChange,
                                    enabled = !isWorking,
                                    placeholder = { Text(stringResource(R.string.capture_url_placeholder)) },
                                    singleLine = true,
                                    shape = RoundedCornerShape(12.dp),
                                    trailingIcon = {
                                        IconButton(
                                            enabled = !isWorking,
                                            onClick = {
                                                clipboard.getText()?.text?.let { onUrlChange(it.trim()) }
                                            },
                                            modifier = Modifier.testTag("paste_url_button"),
                                        ) {
                                            Icon(
                                                imageVector = Icons.Filled.ContentPaste,
                                                contentDescription = stringResource(R.string.capture_paste),
                                            )
                                        }
                                    },
                                    colors = OutlinedTextFieldDefaults.colors(
                                        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                                        focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("capture_url_input"),
                                )
                                Spacer(Modifier.height(10.dp))
                                Text(
                                    text = "Si la web contiene un DOI, DOCResearch consultará automáticamente CrossRef para obtener volumen, número, páginas y autores verificados, y descargará las figuras en _assets/.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }

                            CaptureSourceMode.LOCAL_FILE -> {
                                Text(
                                    text = "Documento académico local",
                                    style = MaterialTheme.typography.titleSmall,
                                )
                                Spacer(Modifier.height(10.dp))
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        modifier = Modifier.padding(18.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.UploadFile,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(34.dp),
                                        )
                                        Spacer(Modifier.height(8.dp))
                                        Text(
                                            text = draft.selectedFileName.ifBlank {
                                                "Admite artículos PDF (hasta 18 MB), HTML, Markdown y TXT"
                                            },
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = if (draft.selectedFileName.isNotBlank()) {
                                                MaterialTheme.colorScheme.primary
                                            } else {
                                                MaterialTheme.colorScheme.onSurfaceVariant
                                            },
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Spacer(Modifier.height(12.dp))
                                        OutlinedButton(
                                            onClick = onPickFileClick,
                                            enabled = !isWorking,
                                            shape = RoundedCornerShape(12.dp),
                                            modifier = Modifier.testTag("pick_document_button"),
                                        ) {
                                            Text(
                                                if (draft.selectedFileName.isBlank()) {
                                                    stringResource(R.string.capture_pick_file)
                                                } else {
                                                    stringResource(R.string.capture_change_file)
                                                }
                                            )
                                        }
                                    }
                                }
                                Spacer(Modifier.height(14.dp))
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Text(
                                        text = stringResource(R.string.capture_pdf_render_images),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.weight(1f),
                                    )
                                    Spacer(Modifier.width(12.dp))
                                    Switch(
                                        checked = renderPdfPagesAsImages,
                                        onCheckedChange = onToggleRenderPdfPages,
                                        enabled = !isWorking,
                                        modifier = Modifier.testTag("pdf_render_assets_switch"),
                                    )
                                }
                            }

                            CaptureSourceMode.PASTED_TEXT -> {
                                Text(
                                    text = stringResource(R.string.capture_text_label),
                                    style = MaterialTheme.typography.titleSmall,
                                )
                                Spacer(Modifier.height(8.dp))
                                OutlinedTextField(
                                    value = draft.pastedText,
                                    onValueChange = onPastedTextChange,
                                    enabled = !isWorking,
                                    placeholder = { Text(stringResource(R.string.capture_text_placeholder)) },
                                    minLines = 6,
                                    maxLines = 12,
                                    shape = RoundedCornerShape(12.dp),
                                    colors = OutlinedTextFieldDefaults.colors(
                                        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                                        focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("capture_pasted_text_input"),
                                )
                                Spacer(Modifier.height(10.dp))
                                OutlinedTextField(
                                    value = draft.pastedSourceRef,
                                    onValueChange = onPastedSourceRefChange,
                                    enabled = !isWorking,
                                    label = { Text(stringResource(R.string.capture_source_url_optional)) },
                                    singleLine = true,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("capture_pasted_ref_input"),
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.height(12.dp))

                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        verticalAlignment = Alignment.Top,
                        modifier = Modifier.padding(14.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Translate,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.tertiary,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = stringResource(R.string.capture_language_rule),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                Spacer(Modifier.height(16.dp))

                AnimatedVisibility(visible = extractionState is ExtractionState.Working) {
                    val working = extractionState as? ExtractionState.Working
                    if (working != null) {
                        Card(
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 16.dp),
                        ) {
                            Column(modifier = Modifier.padding(16.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    CircularProgressIndicator(
                                        strokeWidth = 2.5.dp,
                                        modifier = Modifier.size(20.dp),
                                    )
                                    Spacer(Modifier.width(12.dp))
                                    Text(
                                        text = working.stageTitle,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    )
                                }
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    text = working.stageDetail,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f),
                                )
                                Spacer(Modifier.height(10.dp))
                                LinearProgressIndicator(
                                    progress = { working.progress },
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        }
                    }
                }

                AnimatedVisibility(visible = extractionState is ExtractionState.Error) {
                    val err = extractionState as? ExtractionState.Error
                    if (err != null) {
                        Card(
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.errorContainer,
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 16.dp),
                        ) {
                            Column(modifier = Modifier.padding(16.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = Icons.Filled.ErrorOutline,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.error,
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        text = "No se pudo completar la extracción",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.onErrorContainer,
                                    )
                                }
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    text = err.message,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.End,
                                ) {
                                    TextButton(onClick = onDismissError) {
                                        Text("Cerrar")
                                    }
                                }
                            }
                        }
                    }
                }

                val canStart = !isWorking && when (draft.mode) {
                    CaptureSourceMode.URL_OR_DOI -> draft.urlOrDoi.isNotBlank()
                    CaptureSourceMode.LOCAL_FILE -> draft.selectedFileUri != null
                    CaptureSourceMode.PASTED_TEXT -> draft.pastedText.trim().length >= 30
                }

                Button(
                    onClick = onExtractClick,
                    enabled = canStart,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                        .testTag("start_extraction_button"),
                ) {
                    Icon(
                        imageVector = Icons.Filled.AutoAwesome,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = if (isWorking) "Extrayendo documento…" else stringResource(R.string.capture_extract_button),
                        style = MaterialTheme.typography.labelLarge,
                    )
                }

                Spacer(Modifier.height(14.dp))
                Text(
                    text = "Consejo: También puedes compartir cualquier web o PDF desde Chrome, Firefox o Google Drive directamente a DOCResearch usando el menú Compartir de Android.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
