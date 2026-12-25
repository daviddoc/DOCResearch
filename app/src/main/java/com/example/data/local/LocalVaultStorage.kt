package com.example.data.local

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.core.content.FileProvider
import androidx.documentfile.provider.DocumentFile
import com.example.model.DownloadedAsset
import com.example.model.MarkdownFormatter
import com.example.model.ResearchPaper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

private const val TAG = "LocalVaultStorage"

class LocalVaultStorage(private val context: Context) {

    private val internalRoot: File
        get() = File(context.filesDir, "BiblioMD").apply { mkdirs() }

    private val exportsCacheDir: File
        get() = File(context.cacheDir, "exports").apply { mkdirs() }

    fun getInternalMarkdownFile(paper: ResearchPaper): File =
        File(internalRoot, paper.markdownFileName)

    fun getInternalAssetsDir(paper: ResearchPaper): File =
        File(internalRoot, paper.effectiveAssetsFolder)

    fun getInternalAssetFiles(paper: ResearchPaper): List<File> {
        val dir = getInternalAssetsDir(paper)
        if (!dir.exists() || !dir.isDirectory) return emptyList()
        return paper.imageFileNames
            .map { File(dir, it) }
            .filter { it.exists() && it.isFile }
    }

    /**
     * Writes `<slug>.md` and `<slug>_assets/` into the internal local vault.
     */
    suspend fun writePaperToInternalVault(
        paper: ResearchPaper,
        newAssets: List<DownloadedAsset> = emptyList(),
        previousSlug: String? = null,
        previousAssetsFolder: String? = null,
    ): List<String> = withContext(Dispatchers.IO) {
        val targetAssetsDir = getInternalAssetsDir(paper)
        val savedNames = mutableListOf<String>()

        // If renamed, move existing assets folder and delete old markdown file cleanly
        if (!previousSlug.isNullOrBlank() && previousSlug != paper.slug) {
            File(internalRoot, "$previousSlug.md").delete()
        }
        if (!previousAssetsFolder.isNullOrBlank() && previousAssetsFolder != paper.effectiveAssetsFolder) {
            val oldDir = File(internalRoot, previousAssetsFolder)
            if (oldDir.exists() && oldDir.isDirectory) {
                targetAssetsDir.mkdirs()
                oldDir.listFiles()?.forEach { file ->
                    val dest = File(targetAssetsDir, file.name)
                    file.copyTo(dest, overwrite = true)
                    savedNames += file.name
                }
                oldDir.deleteRecursively()
            }
        }

        if (newAssets.isNotEmpty()) {
            targetAssetsDir.mkdirs()
            for (asset in newAssets) {
                val outFile = File(targetAssetsDir, asset.suggestedName)
                outFile.writeBytes(asset.bytes)
                savedNames += asset.suggestedName
            }
        } else if (targetAssetsDir.exists()) {
            targetAssetsDir.listFiles()
                ?.filter { it.isFile }
                ?.sortedBy { it.name }
                ?.forEach { savedNames += it.name }
        }

        val fullMarkdown = MarkdownFormatter.renderFullMarkdown(paper)
        getInternalMarkdownFile(paper).writeText(fullMarkdown, Charsets.UTF_8)

        savedNames.distinct()
    }

    /**
     * Exports `<slug>.md` and its sibling `<slug>_assets/` directory directly into the
     * user's chosen SAF folder (e.g., Obsidian vault, Documents, Syncthing folder).
     */
    suspend fun syncPaperToSafFolder(
        paper: ResearchPaper,
        treeUriString: String,
    ): Result<String> = withContext(Dispatchers.IO) {
        try {
            val treeUri = Uri.parse(treeUriString)
            val rootDoc = DocumentFile.fromTreeUri(context, treeUri)
                ?: return@withContext Result.failure(
                    IllegalStateException("No se pudo acceder a la carpeta seleccionada. Vuelve a vincularla en Bóveda.")
                )

            if (!rootDoc.canWrite()) {
                return@withContext Result.failure(
                    IllegalStateException("Sin permisos de escritura en la carpeta local. Selecciónala nuevamente en Bóveda.")
                )
            }

            // 1. Write or overwrite `<slug>.md`
            val mdFileName = paper.markdownFileName
            val existingMd = rootDoc.findFile(mdFileName)
            val mdDoc = existingMd ?: rootDoc.createFile("text/markdown", mdFileName)
                ?: return@withContext Result.failure(
                    IllegalStateException("No se pudo crear el archivo $mdFileName en la carpeta.")
                )

            val fullMarkdown = MarkdownFormatter.renderFullMarkdown(paper)
            context.contentResolver.openOutputStream(mdDoc.uri, "wt")?.use { out ->
                out.write(fullMarkdown.toByteArray(Charsets.UTF_8))
                out.flush()
            } ?: return@withContext Result.failure(
                IllegalStateException("Error abriendo flujo de salida para $mdFileName.")
            )

            // 2. Write sibling `<slug>_assets/` folder if the paper has local images
            val localAssetFiles = getInternalAssetFiles(paper)
            if (localAssetFiles.isNotEmpty()) {
                val folderName = paper.effectiveAssetsFolder
                val assetsDocDir = rootDoc.findFile(folderName)?.takeIf { it.isDirectory }
                    ?: rootDoc.createDirectory(folderName)

                if (assetsDocDir != null) {
                    for (localImg in localAssetFiles) {
                        val mime = guessImageMime(localImg.extension)
                        val existingImg = assetsDocDir.findFile(localImg.name)
                        val targetImg = existingImg ?: assetsDocDir.createFile(mime, localImg.name)
                        if (targetImg != null) {
                            context.contentResolver.openOutputStream(targetImg.uri, "w")?.use { out ->
                                localImg.inputStream().use { input -> input.copyTo(out) }
                                out.flush()
                            }
                        }
                    }
                }
            }

            Result.success(mdFileName)
        } catch (e: Exception) {
            Log.e(TAG, "Failed syncing ${paper.markdownFileName} to SAF folder", e)
            Result.failure(e)
        }
    }

    /**
     * Packages `<slug>.md` + `<slug>_assets/` into a clean portable `.zip` for sharing to desktop.
     */
    suspend fun createShareableZipUri(paper: ResearchPaper): Uri = withContext(Dispatchers.IO) {
        val zipFile = File(exportsCacheDir, "${paper.slug}.zip")
        val fullMarkdown = MarkdownFormatter.renderFullMarkdown(paper)
        val assets = getInternalAssetFiles(paper)

        ZipOutputStream(BufferedOutputStream(FileOutputStream(zipFile))).use { zos ->
            zos.putNextEntry(ZipEntry(paper.markdownFileName))
            zos.write(fullMarkdown.toByteArray(Charsets.UTF_8))
            zos.closeEntry()

            for (asset in assets) {
                zos.putNextEntry(ZipEntry("${paper.effectiveAssetsFolder}/${asset.name}"))
                asset.inputStream().use { it.copyTo(zos) }
                zos.closeEntry()
            }
        }

        FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            zipFile,
        )
    }

    /**
     * Creates a combined `.bib` BibTeX bibliography file for all papers in the library.
     */
    suspend fun createShareableBibTeXUri(papers: List<ResearchPaper>): Uri = withContext(Dispatchers.IO) {
        val bibFile = File(exportsCacheDir, "docresearch_biblioteca.bib")
        val combined = papers.joinToString("\n\n") { MarkdownFormatter.renderBibTeX(it) }
        bibFile.writeText(combined, Charsets.UTF_8)
        FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            bibFile,
        )
    }

    suspend fun deleteInternalPaperFiles(paper: ResearchPaper) = withContext(Dispatchers.IO) {
        getInternalMarkdownFile(paper).delete()
        getInternalAssetsDir(paper).deleteRecursively()
    }

    fun resolveFolderDisplayName(treeUri: Uri): String {
        return runCatching {
            DocumentFile.fromTreeUri(context, treeUri)?.name
        }.getOrNull()?.takeIf { it.isNotBlank() }
            ?: treeUri.lastPathSegment?.substringAfterLast(':')?.substringAfterLast('/')
            ?: "Carpeta local"
    }

    private fun guessImageMime(ext: String): String = when (ext.lowercase()) {
        "png" -> "image/png"
        "webp" -> "image/webp"
        "gif" -> "image/gif"
        else -> "image/jpeg"
    }
}
