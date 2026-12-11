package com.grit.app.nativepreview.data

import android.annotation.SuppressLint
import android.content.Context
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import com.grit.app.nativepreview.data.db.ArchitectDao
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.io.File
import kotlin.coroutines.resume

/**
 * One-time import of the previous (Capacitor/WebView) Astra app's data when Astra 2.0 is installed
 * over it (same package, so the WebView data directory is still present). A headless WebView —
 * never shown, not used for UI — loads an intercepted page at the old origin https://localhost and
 * reads IndexedDB `the-architect` + localStorage with `webview-migration.js`; the result goes
 * through [LegacyImport] (validated, single Room transaction, idempotent). The WebView data is kept.
 */
object WebViewMigration {
    private const val ORIGIN = "https://localhost/"

    /** Runs at most until success (3 attempts on errors). No-op on fresh installs and the preview package. */
    suspend fun runIfNeeded(context: Context, dao: ArchitectDao, prefs: LocalPrefs) {
        if (prefs.webviewImportDone()) return
        if (!File(context.applicationInfo.dataDir, "app_webview").exists()) { prefs.setWebviewImportDone(); return }
        val raw = withContext(Dispatchers.Main) { withTimeoutOrNull(15_000) { dump(context) } }
        val ok = raw != null && runCatching { apply(raw, dao, prefs) }.isSuccess
        if (ok || prefs.webviewImportAttempt() >= 3) prefs.setWebviewImportDone()
    }

    internal suspend fun apply(raw: String, dao: ArchitectDao, prefs: LocalPrefs) {
        val o = JSONObject(raw)
        check(o.optString("status") == "ok") { o.optString("status") }
        o.optJSONObject("export")?.let { LegacyImport.import(it.toString(), dao, prefs) }
        o.optJSONObject("localStorage")?.let { ls -> prefs.importLocalStorage(ls.keys().asSequence().associateWith { ls.getString(it) }) }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private suspend fun dump(context: Context): String = suspendCancellableCoroutine { cont ->
        val script = context.assets.open("webview-migration.js").bufferedReader().use { it.readText() }
        val page = "<!doctype html><meta charset=utf-8><script>$script</script>".toByteArray()
        val web = WebView(context.applicationContext)
        web.settings.javaScriptEnabled = true
        web.settings.domStorageEnabled = true          // localStorage, as the Capacitor WebView had
        web.settings.allowFileAccess = false
        web.webViewClient = object : WebViewClient() {
            // Serve only the migration page; nothing else is loaded from anywhere.
            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse =
                if (request.url.toString() == ORIGIN) WebResourceResponse("text/html", "utf-8", page.inputStream())
                else WebResourceResponse("text/plain", "utf-8", 404, "Not Found", emptyMap(), ByteArray(0).inputStream())
        }
        web.addJavascriptInterface(object {
            @JavascriptInterface fun done(json: String) { web.post { web.destroy() }; if (cont.isActive) cont.resume(json) }
        }, "AstraMigration")
        cont.invokeOnCancellation { web.post { web.destroy() } }
        web.loadUrl(ORIGIN)
    }
}
