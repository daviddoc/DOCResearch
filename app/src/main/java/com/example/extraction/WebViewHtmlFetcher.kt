package com.example.extraction

import android.annotation.SuppressLint
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONTokener
import kotlin.coroutines.resume

private const val TAG = "WebViewHtmlFetcher"

/**
 * Uses Android's real Chromium WebView offscreen to render pages behind JS/bot challenges
 * (WordPress.com, Cloudflare, SPAs) when a direct OkHttp fetch is blocked or incomplete.
 */
class WebViewHtmlFetcher(private val context: Context) {

    @SuppressLint("SetJavaScriptEnabled")
    suspend fun fetchRenderedHtml(
        url: String,
        timeoutMs: Long = 18_000L,
    ): Pair<String, String>? = withTimeoutOrNull(timeoutMs) {
        withContext(Dispatchers.Main.immediate) {
            suspendCancellableCoroutine { continuation ->
                val handler = Handler(Looper.getMainLooper())
                var settled = false
                var webView: WebView? = null

                fun finish(result: Pair<String, String>?) {
                    if (settled) return
                    settled = true
                    handler.removeCallbacksAndMessages(null)
                    try {
                        webView?.stopLoading()
                        webView?.webViewClient = WebViewClient()
                        webView?.destroy()
                    } catch (e: Exception) {
                        Log.w(TAG, "Error destroying offscreen WebView", e)
                    }
                    webView = null
                    if (continuation.isActive) {
                        continuation.resume(result)
                    }
                }

                try {
                    val wv = WebView(context.applicationContext)
                    webView = wv
                    wv.settings.apply {
                        javaScriptEnabled = true
                        domStorageEnabled = true
                        loadsImagesAutomatically = false
                        blockNetworkImage = true
                        cacheMode = WebSettings.LOAD_NO_CACHE
                        useWideViewPort = true
                        loadWithOverviewMode = true
                    }

                    var pollAttempts = 0
                    fun extractDomAndCheck() {
                        if (settled) return
                        val currentWv = webView ?: return
                        currentWv.evaluateJavascript(
                            "(function(){ return document.documentElement ? document.documentElement.outerHTML : ''; })();"
                        ) { rawResult ->
                            if (settled) return@evaluateJavascript
                            val decodedHtml = decodeJsString(rawResult)
                            val currentUrl = currentWv.url?.takeIf { it.startsWith("http") } ?: url
                            val looksChallenged = isChallengeOrEmpty(decodedHtml)

                            if (!looksChallenged && decodedHtml.length > 600) {
                                finish(currentUrl to decodedHtml)
                            } else if (pollAttempts < 6) {
                                pollAttempts++
                                handler.postDelayed({ extractDomAndCheck() }, 900L)
                            } else if (decodedHtml.length > 200) {
                                finish(currentUrl to decodedHtml)
                            } else {
                                finish(null)
                            }
                        }
                    }

                    wv.webViewClient = object : WebViewClient() {
                        override fun onPageFinished(view: WebView?, finishedUrl: String?) {
                            super.onPageFinished(view, finishedUrl)
                            if (settled) return
                            // Give dynamic JS frameworks / bot challenges a brief moment to settle
                            handler.removeCallbacksAndMessages(null)
                            handler.postDelayed({ extractDomAndCheck() }, 900L)
                        }

                        override fun onReceivedError(
                            view: WebView?,
                            request: WebResourceRequest?,
                            error: WebResourceError?,
                        ) {
                            super.onReceivedError(view, request, error)
                            if (request?.isForMainFrame == true) {
                                Log.w(TAG, "WebView main frame error: ${error?.description}")
                            }
                        }
                    }

                    continuation.invokeOnCancellation {
                        handler.post { finish(null) }
                    }

                    wv.loadUrl(url)
                } catch (e: Exception) {
                    Log.e(TAG, "Offscreen WebView failed to initialize", e)
                    finish(null)
                }
            }
        }
    }

    private fun decodeJsString(raw: String?): String {
        if (raw.isNullOrBlank() || raw == "null") return ""
        return runCatching {
            val parsed = JSONTokener(raw).nextValue()
            parsed as? String ?: ""
        }.getOrDefault("")
    }

    private fun isChallengeOrEmpty(html: String): Boolean {
        if (html.length < 400) return true
        val lower = html.lowercase()
        val challengeMarkers = listOf(
            "just a moment...",
            "checking your browser",
            "cf-browser-verification",
            "enable javascript and cookies",
            "attention required! | cloudflare",
            "verifying you are human",
        )
        return challengeMarkers.any { it in lower } && html.length < 15_000
    }
}
