// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.pages

import android.graphics.Bitmap
import android.net.Uri
import android.webkit.ValueCallback
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import androidx.core.net.toUri
import androidx.core.view.isVisible
import com.google.android.material.color.MaterialColors
import com.ichi2.anki.OnPageFinishedCallback
import com.ichi2.anki.utils.openUrl
import com.ichi2.anki.workarounds.SafeWebViewClient
import com.ichi2.anki.workarounds.SafeWebViewLayout
import com.ichi2.utils.AssetHelper.guessMimeType
import com.ichi2.utils.toRGBHex
import timber.log.Timber
import java.io.ByteArrayInputStream
import java.io.IOException
import java.io.InputStream

/**
 * Base WebViewClient to be used on [PageFragment]
 */
open class PageWebViewClient : SafeWebViewClient() {
    val onPageFinishedCallbacks: MutableList<OnPageFinishedCallback> = mutableListOf()

    /** Called when the page is ready to be shown after a successful load */
    internal var onPageReadyCallback: (() -> Unit)? = null

    /** Called when a main-frame load fails with an error */
    internal var onPageErrorCallback: ((details: String) -> Unit)? = null

    private var mainFrameFailed = false

    /** Whether [url] is one of our pages, served from [PostRequestBridge.BASE_URL] */
    private fun isInternalUrl(url: Uri): Boolean = url.scheme == BASE_URI.scheme && url.encodedAuthority == BASE_URI.encodedAuthority

    /**
     * Keeps bundled routes in this WebView and opens external HTTP(S) main-frame links outside it.
     *
     * WebView skips this callback for POST navigations and app-initiated [WebView.loadUrl] calls.
     */
    override fun shouldOverrideUrlLoading(
        view: WebView?,
        request: WebResourceRequest?,
    ): Boolean {
        val url = request?.url ?: return true
        if (isInternalUrl(url)) {
            return SvelteKitPage.fromPath(url.path.orEmpty()) == null
        }
        if (request.isForMainFrame && url.scheme in listOf("http", "https")) {
            view?.context?.openUrl(url)
        }
        return true
    }

    override fun shouldInterceptRequest(
        view: WebView,
        request: WebResourceRequest,
    ): WebResourceResponse? {
        val path = request.url.path
        if (request.method != "GET" || path == null || !isInternalUrl(request.url)) return null
        if (path == "/favicon.png") {
            return WebResourceResponse("image/x-icon", null, ByteArrayInputStream(byteArrayOf()))
        }

        AnkiPageStyle.responseFor(view.context, path)?.let { return it }

        val page = SvelteKitPage.fromPath(path)
        val assetPath =
            if (path.startsWith("/_app/")) {
                "backend/sveltekit/app/${path.substring(6)}"
            } else if (page != null) {
                "backend/sveltekit/index.html"
            } else {
                return null
            }

        try {
            val mimeType = guessMimeType(assetPath)
            val inputStream =
                view.context.assets.open(assetPath).let { asset ->
                    when {
                        page?.disableCsp == true -> removeBundledCsp(asset)
                        page != null && page.harmonised -> {
                            val html = asset.bufferedReader().use { it.readText() }
                            AnkiPageStyle.attachTo(html, view.context, page).byteInputStream()
                        }
                        else -> asset
                    }
                }
            val response = WebResourceResponse(mimeType, null, inputStream)
            if ("immutable" in path) {
                response.responseHeaders = mapOf("Cache-Control" to "max-age=31536000")
            }
            return response
        } catch (_: IOException) {
            Timber.w("Not found %s", assetPath)
        }
        return null
    }

    override fun onPageStarted(
        view: WebView?,
        url: String?,
        favicon: Bitmap?,
    ) {
        mainFrameFailed = false
        super.onPageStarted(view, url, favicon)
        val page =
            url
                ?.toUri()
                ?.takeIf(::isInternalUrl)
                ?.path
                ?.let(SvelteKitPage::fromPath)
        if (page?.harmonised == true) return

        view?.let { webView ->
            val bgColor = MaterialColors.getColor(webView, android.R.attr.colorBackground).toRGBHex()
            webView.evaluateAfterDOMContentLoaded(
                """document.body.style.setProperty("background-color", "$bgColor", "important");
                    console.log("Background color set");""",
            )
        }
    }

    override fun onReceivedError(
        view: WebView?,
        request: WebResourceRequest?,
        error: WebResourceError?,
    ) {
        super.onReceivedError(view, request, error)
        if (request?.isForMainFrame != true) return
        mainFrameFailed = true
        val code = error?.errorCode
        val description = error?.description?.toString().orEmpty()
        onPageErrorCallback?.invoke("WebView error $code: $description (${request.url})")
    }

    override fun onReceivedHttpError(
        view: WebView?,
        request: WebResourceRequest?,
        errorResponse: WebResourceResponse?,
    ) {
        super.onReceivedHttpError(view, request, errorResponse)
        if (request?.isForMainFrame != true) return
        val status = errorResponse?.statusCode ?: return
        if (status < 400) return
        mainFrameFailed = true
        val reason = errorResponse.reasonPhrase.orEmpty()
        onPageErrorCallback?.invoke("HTTP $status $reason (${request.url})")
    }

    /**
     * Shows the WebView after the page is loaded
     *
     * This may be overridden if additional 'screen ready' logic is provided by the backend
     * @see DeckOptions
     */
    open fun onShowWebView(webView: WebView) {
        Timber.v("Displaying WebView")
        webView.isVisible = true
        (webView.parent as? SafeWebViewLayout)?.isVisible = true
        onPageReadyCallback?.invoke()
    }

    override fun onPageFinished(
        view: WebView?,
        url: String?,
    ) {
        super.onPageFinished(view, url)
        if (view == null || mainFrameFailed) return
        onPageFinishedCallbacks.map { callback -> callback.onPageFinished(view) }
        /* webView is invisible by default to avoid flashes while
         * the page is loaded, and can be made visible again after it finishes loading */
        onShowWebView(view)
    }
}

private val BASE_URI = PostRequestBridge.BASE_URL.toUri()

private val SVELTEKIT_CSP_META = Regex("""<meta http-equiv="content-security-policy" content="[^"]*">""")

/** Reads and closes [asset], returning the HTML without its bundled CSP meta tag. */
private fun removeBundledCsp(asset: InputStream): InputStream {
    val html = asset.bufferedReader().use { reader -> reader.readText() }
    val htmlWithoutCsp = html.replace(SVELTEKIT_CSP_META, "")
    return htmlWithoutCsp.byteInputStream()
}

fun WebView.evaluateAfterDOMContentLoaded(
    script: String,
    resultCallback: ValueCallback<String>? = null,
) {
    evaluateJavascript(
        """
        var codeToRun = function() { 
            $script
        }
        
        if (document.readyState === "loading") {
          document.addEventListener("DOMContentLoaded", codeToRun);
        } else {
          codeToRun();
        }
        """.trimIndent(),
        resultCallback,
    )
}
