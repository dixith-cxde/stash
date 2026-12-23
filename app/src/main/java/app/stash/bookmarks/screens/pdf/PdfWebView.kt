package app.stash.bookmarks.screens.pdf

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Rect
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.view.ActionMode
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.webkit.WebViewAssetLoader
import org.json.JSONArray
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileInputStream

/** Origin the viewer runs on: https, so pdf.js can XHR the document and spawn its blob worker. */
internal const val PDF_ORIGIN = "https://${WebViewAssetLoader.DEFAULT_DOMAIN}"
internal const val PDF_VIEWER_URL = "$PDF_ORIGIN/viewer/viewer.html"
internal const val PDF_DOC_URL = "$PDF_ORIGIN/doc/document.pdf"

/** Keys of the text-selection menu (port of `MENU` in `src/app/pdf/[id].tsx`). */
internal enum class PdfMenuKey(val label: String) { COPY("Copy"), HIGHLIGHT("Highlight"), SHARE("Share") }

/**
 * Serves the bundled viewer (`assets/pdf/viewer.html`) with `window.STASH = …` set before
 * any of its scripts run (react-native-webview's `injectedJavaScriptBeforeContentLoaded`).
 */
private class ViewerHandler(private val context: Context, private val boot: String) : WebViewAssetLoader.PathHandler {
    override fun handle(path: String): WebResourceResponse? {
        if (path != "viewer.html") return null
        val html = context.assets.open("pdf/viewer.html").bufferedReader().use { it.readText() }
        val script = "<script>$boot</script>"
        val at = html.indexOf("<head>")
        val out = if (at >= 0) {
            html.substring(0, at + 6) + script + html.substring(at + 6)
        } else {
            script + html
        }
        return WebResourceResponse("text/html", "utf-8", ByteArrayInputStream(out.toByteArray(Charsets.UTF_8)))
    }
}

/** Serves the PDF itself (a file:// or content:// path in Stash's storage) at [PDF_DOC_URL]. */
private class DocHandler(private val context: Context, private val source: String) : WebViewAssetLoader.PathHandler {
    override fun handle(path: String): WebResourceResponse? {
        val stream = try {
            when {
                source.startsWith("content://") -> context.contentResolver.openInputStream(Uri.parse(source))
                source.startsWith("file://") -> FileInputStream(File(Uri.parse(source).path ?: return null))
                else -> FileInputStream(File(source))
            }
        } catch (_: Exception) {
            null
        } ?: return WebResourceResponse("application/pdf", null, 404, "Not Found", emptyMap(), null)
        return WebResourceResponse("application/pdf", null, stream)
    }
}

/**
 * The WebView behind the PDF reader. Bridges the viewer's `ReactNativeWebView.postMessage`
 * (kept so the bundled viewer works unchanged) and swaps the text-selection menu for
 * Copy / Highlight / Share (react-native-webview's `menuItems` + `onCustomMenuSelection`).
 */
@SuppressLint("SetJavaScriptEnabled", "ViewConstructor")
internal class PdfWebView(
    context: Context,
    source: String,
    boot: String,
    background: Int,
) : WebView(context) {
    /** A viewer message (JSON), delivered on the main thread. */
    var onMessage: (String) -> Unit = {}

    /**
     * A selection-menu pick with the selected text (trimmed; may be empty). Highlight has
     * already called `window.stashHighlight()` in the page by then.
     */
    var onMenu: (PdfMenuKey, String) -> Unit = { _, _ -> }

    private val main = Handler(Looper.getMainLooper())

    init {
        setBackgroundColor(background)
        overScrollMode = View.OVER_SCROLL_NEVER
        settings.javaScriptEnabled = true
        settings.allowFileAccess = false
        settings.allowContentAccess = false
        settings.builtInZoomControls = true
        settings.displayZoomControls = false
        settings.textZoom = 100
        // pdf.js's text layer is invisible text sized to sit exactly over the canvas. The
        // WebView's 8px floor would enlarge small text and draw the selection off the words.
        settings.minimumFontSize = 1
        settings.minimumLogicalFontSize = 1
        settings.domStorageEnabled = true
        val loader = WebViewAssetLoader.Builder()
            .addPathHandler("/viewer/", ViewerHandler(context, boot))
            .addPathHandler("/doc/", DocHandler(context, source))
            .build()
        webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? =
                loader.shouldInterceptRequest(request.url)

            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                val url = request.url.toString()
                return !(url.startsWith(PDF_ORIGIN) || url.startsWith("about:") || url.startsWith("blob:"))
            }
        }
        addJavascriptInterface(Bridge(), "ReactNativeWebView")
        loadUrl(PDF_VIEWER_URL)
    }

    private inner class Bridge {
        @JavascriptInterface
        fun postMessage(data: String) {
            main.post { onMessage(data) }
        }
    }

    /** Runs a statement in the page (react-native-webview's `injectJavaScript`). */
    fun inject(script: String) {
        evaluateJavascript(script, null)
    }

    override fun startActionMode(callback: ActionMode.Callback?): ActionMode? =
        super.startActionMode(wrap(callback))

    override fun startActionMode(callback: ActionMode.Callback?, type: Int): ActionMode? =
        super.startActionMode(wrap(callback), type)

    private fun wrap(original: ActionMode.Callback?): ActionMode.Callback? {
        if (original == null) return null
        return object : ActionMode.Callback2() {
            private fun fill(menu: Menu) {
                menu.clear()
                PdfMenuKey.entries.forEachIndexed { i, k -> menu.add(Menu.NONE, MENU_BASE + i, i, k.label) }
            }

            override fun onCreateActionMode(mode: ActionMode, menu: Menu): Boolean {
                original.onCreateActionMode(mode, menu)
                fill(menu)
                return true
            }

            override fun onPrepareActionMode(mode: ActionMode, menu: Menu): Boolean {
                original.onPrepareActionMode(mode, menu)
                fill(menu)
                return true
            }

            override fun onActionItemClicked(mode: ActionMode, item: MenuItem): Boolean {
                val key = PdfMenuKey.entries.getOrNull(item.itemId - MENU_BASE)
                    ?: return original.onActionItemClicked(mode, item)
                // Read the selection (and highlight it) before the menu closes: finishing clears it.
                val script = if (key == PdfMenuKey.HIGHLIGHT) {
                    "(function(){var t=window.getSelection().toString();" +
                        "if(window.stashHighlight)window.stashHighlight();return t;})()"
                } else {
                    "(function(){return window.getSelection().toString();})()"
                }
                evaluateJavascript(script) { json ->
                    val text = runCatching { JSONArray("[$json]").optString(0) }.getOrNull().orEmpty().trim()
                    onMenu(key, text)
                    mode.finish()
                }
                return true
            }

            override fun onDestroyActionMode(mode: ActionMode) {
                original.onDestroyActionMode(mode)
            }

            override fun onGetContentRect(mode: ActionMode, view: View, outRect: Rect) {
                if (original is ActionMode.Callback2) original.onGetContentRect(mode, view, outRect)
                else super.onGetContentRect(mode, view, outRect)
            }
        }
    }

    private companion object {
        const val MENU_BASE = 0x5A00
    }
}
