package com.example.data.local

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.ui.theme.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.vaultDataStore by preferencesDataStore(name = "bibliomd_vault_prefs")

data class VaultSettings(
    val safFolderUri: String? = null,
    val safFolderLabel: String = "",
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val renderPdfPagesAsImages: Boolean = true,
)

class VaultPreferences(private val context: Context) {

    private object Keys {
        val SAF_FOLDER_URI = stringPreferencesKey("saf_folder_uri")
        val SAF_FOLDER_LABEL = stringPreferencesKey("saf_folder_label")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val RENDER_PDF_PAGES = booleanPreferencesKey("render_pdf_pages")
    }

    val settingsFlow: Flow<VaultSettings> = context.vaultDataStore.data.map { prefs ->
        val themeStr = prefs[Keys.THEME_MODE] ?: ThemeMode.SYSTEM.name
        val themeMode = runCatching { ThemeMode.valueOf(themeStr) }.getOrDefault(ThemeMode.SYSTEM)
        VaultSettings(
            safFolderUri = prefs[Keys.SAF_FOLDER_URI],
            safFolderLabel = prefs[Keys.SAF_FOLDER_LABEL].orEmpty(),
            themeMode = themeMode,
            renderPdfPagesAsImages = prefs[Keys.RENDER_PDF_PAGES] ?: true,
        )
    }

    suspend fun setSafFolder(uriString: String?, displayLabel: String) {
        context.vaultDataStore.edit { prefs ->
            if (uriString.isNullOrBlank()) {
                prefs.remove(Keys.SAF_FOLDER_URI)
                prefs.remove(Keys.SAF_FOLDER_LABEL)
            } else {
                prefs[Keys.SAF_FOLDER_URI] = uriString
                prefs[Keys.SAF_FOLDER_LABEL] = displayLabel
            }
        }
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.vaultDataStore.edit { prefs ->
            prefs[Keys.THEME_MODE] = mode.name
        }
    }

    suspend fun setRenderPdfPages(enabled: Boolean) {
        context.vaultDataStore.edit { prefs ->
            prefs[Keys.RENDER_PDF_PAGES] = enabled
        }
    }
}
