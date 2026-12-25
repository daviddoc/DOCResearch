package com.example.extraction

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Log
import com.example.model.DownloadedAsset
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.util.Locale

private const val TAG = "PdfAssetExtractor"
private const val MAX_INLINE_PDF_BYTES = 18 * 1024 * 1024 // 18 MB safe limit (<20 MB Gemini cap)
private const val MAX_PDF_RENDERED_PAGES = 6

data class LocalFilePayload(
    val displayName: String,
    val mimeType: String,
    val bytes: ByteArray,
    val renderedPageAssets: List<DownloadedAsset> = emptyList(),
) {
    val isPdf: Boolean
        get() = mimeType.contains("pdf", ignoreCase = true) ||
            displayName.endsWith(".pdf", ignoreCase = true)

    val isHtml: Boolean
        get() = mimeType.contains("html", ignoreCase = true) ||
            displayName.endsWith(".html", ignoreCase = true) ||
            displayName.endsWith(".htm", ignoreCase = true)
}

class PdfAssetExtractor(private val context: Context) {

    fun getFileDisplayName(uri: Uri): String {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0) {
                    val name = cursor.getString(idx)
                    if (!name.isNullOrBlank()) return name
                }
            }
        }
        return uri.lastPathSegment?.substringAfterLast('/') ?: "documento"
    }

    suspend fun readLocalDocument(
        uri: Uri,
        renderPdfPagesAsAssets: Boolean,
    ): LocalFilePayload = withContext(Dispatchers.IO) {
        val displayName = getFileDisplayName(uri)
        val mimeType = context.contentResolver.getType(uri).orEmpty()

        val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            ?: throw IllegalStateException("No se pudo abrir el documento seleccionado.")

        require(bytes.isNotEmpty()) { "El documento seleccionado está vacío." }

        val isPdf = mimeType.contains("pdf", ignoreCase = true) ||
            displayName.endsWith(".pdf", ignoreCase = true)

        if (isPdf && bytes.size > MAX_INLINE_PDF_BYTES) {
            throw IllegalArgumentException(
                "El PDF supera el límite de 18 MB (${bytes.size / (1024 * 1024)} MB). " +
                    "Divide o comprime el PDF antes de extraerlo."
            )
        }

        val pageAssets = if (isPdf && renderPdfPagesAsAssets) {
            renderPdfPagesToPngs(uri)
        } else {
            emptyList()
        }

        LocalFilePayload(
            displayName = displayName,
            mimeType = mimeType.ifBlank { if (isPdf) "application/pdf" else "text/plain" },
            bytes = bytes,
            renderedPageAssets = pageAssets,
        )
    }

    private fun renderPdfPagesToPngs(uri: Uri): List<DownloadedAsset> {
        val assets = mutableListOf<DownloadedAsset>()
        try {
            val pfd = context.contentResolver.openFileDescriptor(uri, "r") ?: return emptyList()
            pfd.use { descriptor ->
                PdfRenderer(descriptor).use { renderer ->
                    val count = renderer.pageCount.coerceAtMost(MAX_PDF_RENDERED_PAGES)
                    for (pageIndex in 0 until count) {
                        renderer.openPage(pageIndex).use { page ->
                            val targetWidth = 1080
                            val scale = targetWidth.toFloat() / page.width.coerceAtLeast(1)
                            val targetHeight = (page.height * scale).toInt().coerceIn(400, 1800)

                            val bitmap = Bitmap.createBitmap(
                                targetWidth,
                                targetHeight,
                                Bitmap.Config.ARGB_8888
                            )
                            val canvas = Canvas(bitmap)
                            canvas.drawColor(Color.WHITE)
                            page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)

                            val out = ByteArrayOutputStream()
                            bitmap.compress(Bitmap.CompressFormat.PNG, 90, out)
                            bitmap.recycle()

                            val num = pageIndex + 1
                            assets += DownloadedAsset(
                                placeholderToken = "[[PDF_PAGE_$num]]",
                                suggestedName = "pagina_%02d.png".format(Locale.US, num),
                                altText = "Página $num del documento PDF",
                                extension = "png",
                                bytes = out.toByteArray(),
                            )
                        }
                    }
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed to render PDF pages to PNG assets", e)
        }
        return assets
    }
}
