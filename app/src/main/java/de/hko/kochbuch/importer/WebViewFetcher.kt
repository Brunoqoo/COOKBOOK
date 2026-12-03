package de.hko.kochbuch.importer

import android.annotation.SuppressLint
import android.content.Context
import android.webkit.WebView
import android.webkit.WebViewClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlin.coroutines.resume

/**
 * Lädt eine Seite wie ein normaler Browser (unsichtbarer WebView) und liefert das HTML.
 * Wird genutzt, wenn eine Seite einfache Abrufe blockt.
 */
class WebViewFetcher(private val context: Context) {

    @SuppressLint("SetJavaScriptEnabled")
    suspend fun fetchHtml(url: String, timeoutMs: Long = 30_000): String = withContext(Dispatchers.Main) {
        val webView = WebView(context)
        try {
            webView.settings.javaScriptEnabled = true
            webView.settings.domStorageEnabled = true
            withTimeout(timeoutMs) {
                suspendCancellableCoroutine { cont ->
                    webView.webViewClient = object : WebViewClient() {
                        override fun onPageFinished(view: WebView, finishedUrl: String) {
                            if (cont.isActive) cont.resume(Unit)
                        }
                    }
                    webView.loadUrl(url)
                }
            }
            // Kurz warten, falls die Seite Inhalte nachlädt
            delay(1500)
            val raw = suspendCancellableCoroutine { cont ->
                webView.evaluateJavascript("document.documentElement.outerHTML") { value ->
                    if (cont.isActive) cont.resume(value)
                }
            }
            // Ergebnis kommt als JSON-String ("<html…")
            runCatching { Json.parseToJsonElement(raw).jsonPrimitive.contentOrNull }.getOrNull().orEmpty()
        } finally {
            webView.stopLoading()
            webView.destroy()
        }
    }
}
