package com.example

import android.content.Context
import com.example.ai.AcademicAiService
import com.example.data.ResearchRepository
import com.example.data.local.AppDatabase
import com.example.data.local.LocalVaultStorage
import com.example.data.local.VaultPreferences
import com.example.extraction.CrossRefClient
import com.example.extraction.PdfAssetExtractor
import com.example.extraction.WebContentExtractor
import com.example.extraction.WebViewHtmlFetcher
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    private val database: AppDatabase by lazy {
        AppDatabase.getInstance(appContext)
    }

    private val crossRefClient by lazy { CrossRefClient(httpClient) }
    private val webViewFetcher by lazy { WebViewHtmlFetcher(appContext) }
    private val webExtractor by lazy { WebContentExtractor(httpClient, crossRefClient, webViewFetcher) }
    private val pdfExtractor by lazy { PdfAssetExtractor(appContext) }
    private val aiService by lazy { AcademicAiService() }
    private val vaultStorage by lazy { LocalVaultStorage(appContext) }
    private val vaultPreferences by lazy { VaultPreferences(appContext) }

    val repository: ResearchRepository by lazy {
        ResearchRepository(
            paperDao = database.paperDao(),
            vaultStorage = vaultStorage,
            vaultPreferences = vaultPreferences,
            webExtractor = webExtractor,
            crossRefClient = crossRefClient,
            pdfExtractor = pdfExtractor,
            aiService = aiService,
        )
    }
}
