// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.pages

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.webkit.WebView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.ichi2.anki.CollectionManager.TR
import com.ichi2.anki.SingleFragmentActivity
import com.ichi2.anki.hideShowButtonCss
import com.ichi2.anki.navigation.finishScreen
import com.ichi2.anki.preferences.ScreenTitleBar
import net.ankiweb.rsdroid.exceptions.BackendInterruptedException

class AnkiPackageImporterFragment : PageFragment() {
    override val edgeToEdgeBottom = false
    private val filePath: String by lazy { requireArguments().getString(ARG_FILE_PATH).orEmpty() }
    private val fileName: String by lazy { filePath.substringAfterLast('/').substringAfterLast('\\') }
    override val pagePath: String by lazy { "import-anki-package$filePath" }

    private var canImport by mutableStateOf(false)
    private var unreadableError by mutableStateOf<String?>(null)

    @Composable
    override fun PageHeader() {
        ScreenTitleBar(
            title = pageTitle,
            subtitle = fileName.takeIf { it.isNotBlank() },
            onBack = backAction,
            scrolled = isPageScrolled,
        )
    }

    @Composable
    override fun PageFooter() {
        ImportDockedFooter(
            visible = canImport && unreadableError == null,
            onImport = ::triggerImport,
        )
    }

    @Composable
    override fun PageOverlay() {
        unreadableError?.let { details ->
            ImportUnreadableOverlay(details = details, onClose = ::finishScreen)
        }
    }

    /** Replaced on each page load: a recreated WebView reloads the page, which may start another import */
    private var backCallback: ImportBackCallback? = null

    override fun onCreateWebViewClient(savedInstanceState: Bundle?): PageWebViewClient {
        backCallback?.remove()
        backCallback = ImportBackCallback().also { requireActivity().onBackPressedDispatcher.addCallback(viewLifecycleOwner, it) }
        canImport = false
        updateUnreadableError(null)
        return AnkiPackageImporterWebViewClient()
    }

    override fun onViewCreated(
        view: View,
        savedInstanceState: Bundle?,
    ) {
        super.onViewCreated(view, savedInstanceState)
        pageTitle = TR.actionsImport()
    }

    override suspend fun handlePostRequest(
        uri: PostRequestUri,
        bytes: ByteArray,
    ): ByteArray {
        backCallback?.onPostRequest(uri)
        val method = uri.backendMethodName
        if (method == "importAnkiPackage") {
            canImport = false
        }
        return try {
            val result = super.handlePostRequest(uri, bytes)
            if (method == "getImportAnkiPackagePresets") {
                canImport = true
                updateUnreadableError(null)
            }
            result
        } catch (e: Throwable) {
            if (e !is BackendInterruptedException && (method == "getImportAnkiPackagePresets" || method == "importAnkiPackage")) {
                canImport = false
                updateUnreadableError(e.localizedMessage ?: e.message.orEmpty())
            }
            throw e
        }
    }

    private fun updateUnreadableError(error: String?) {
        unreadableError = error
        setOverlayHidesWebView(error != null)
    }

    private fun triggerImport() {
        if (view == null) return
        webViewLayout.evaluateJavascript(CsvImporter.TRIGGER_IMPORT_JS)
    }

    class AnkiPackageImporterWebViewClient : PageWebViewClient() {
        override fun onPageFinished(
            view: WebView?,
            url: String?,
        ) {
            view!!.evaluateJavascript(hideShowButtonCss) {
                super.onPageFinished(view, url)
            }
        }
    }

    companion object {
        private const val ARG_FILE_PATH = "filePath"

        fun getIntent(
            context: Context,
            filePath: String,
        ): Intent {
            val arguments = Bundle().apply { putString(ARG_FILE_PATH, filePath) }
            return SingleFragmentActivity.getIntent(context, AnkiPackageImporterFragment::class, arguments)
        }
    }
}
