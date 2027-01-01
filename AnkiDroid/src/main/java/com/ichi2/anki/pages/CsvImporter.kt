// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.pages

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.webkit.WebView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import anki.import_export.CsvMetadata
import com.ichi2.anki.CollectionManager.TR
import com.ichi2.anki.CommonString
import com.ichi2.anki.R
import com.ichi2.anki.SingleFragmentActivity
import com.ichi2.anki.common.destinations.CsvImporterDestination
import com.ichi2.anki.hideShowButtonCss
import com.ichi2.anki.navigation.finishScreen
import com.ichi2.anki.preferences.ScreenTitleBar
import com.ichi2.compose.theme.foundation
import com.ichi2.compose.ui.ButtonSize
import com.ichi2.compose.ui.PageHead
import com.ichi2.compose.ui.PrimaryButton
import com.ichi2.utils.TextEncoding
import net.ankiweb.rsdroid.exceptions.BackendInterruptedException
import com.ichi2.anki.common.android.R as CommonR

/**
 * Anki page used to import text/csv files
 */
class CsvImporter : PageFragment() {
    override val edgeToEdgeBottom = false
    private val filePath: String by lazy { requireArguments().getString(ARG_FILE_PATH).orEmpty() }
    private val fileName: String by lazy { filePath.substringAfterLast('/').substringAfterLast('\\') }
    override val pagePath: String by lazy { "import-csv$filePath" }

    /** The encoding the file was converted from. Shown with the preview, so only until the import starts */
    private var convertedFrom by mutableStateOf<TextEncoding?>(null)
    private var canImport by mutableStateOf(false)
    private var unreadableError by mutableStateOf<String?>(null)

    @Composable
    override fun PageHeader() {
        val foundation = MaterialTheme.foundation
        Column(Modifier.background(foundation.colors.background)) {
            ScreenTitleBar(
                title = pageTitle,
                subtitle = fileName.takeIf { it.isNotBlank() },
                onBack = backAction,
                scrolled = isPageScrolled,
            )
            convertedFrom?.let { encoding ->
                Text(
                    stringResource(R.string.import_encoding_used, stringResource(encoding.label)),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = foundation.spacing.screenMargin, vertical = 12.dp),
                    color = foundation.colors.onBackground,
                    style = foundation.type.body,
                )
                HorizontalDivider(thickness = foundation.shapes.hairline, color = foundation.colors.outline)
            }
        }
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
        super.onCreate(savedInstanceState)
        canImport = false
        updateUnreadableError(null)
        convertedFrom = requireArguments().getString(ARG_CONVERTED_FROM)?.let(TextEncoding::valueOf)
        return CsvImporterWebViewClient()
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
        if (method == "importCsv") {
            convertedFrom = null
            canImport = false
        }
        return try {
            val result = super.handlePostRequest(uri, bytes)
            if (method == "getCsvMetadata") {
                val metadata = runCatching { CsvMetadata.parseFrom(result) }.getOrNull()
                if (metadata != null && metadata.previewList.isEmpty()) {
                    canImport = false
                    updateUnreadableError("")
                } else {
                    canImport = true
                    updateUnreadableError(null)
                }
            }
            result
        } catch (e: Throwable) {
            if (e !is BackendInterruptedException && (method == "getCsvMetadata" || method == "importCsv")) {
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
        webViewLayout.evaluateJavascript(TRIGGER_IMPORT_JS)
    }

    inner class CsvImporterWebViewClient : PageWebViewClient() {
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
        private const val ARG_CONVERTED_FROM = "convertedFrom"
        internal const val TRIGGER_IMPORT_JS =
            "(function(){var b=document.querySelector('.pre-import-page .label-button.primary');if(b)b.click();})();"

        /**
         * @param filePath path of the csv file that will be imported, which should be accessible by AnkiDroid
         * @param convertedFrom the encoding the file had before it was converted to UTF-8
         * @return an intent to open the [CsvImporter] page on [SingleFragmentActivity]
         */
        fun getIntent(
            context: Context,
            filePath: String,
            convertedFrom: TextEncoding? = null,
        ): Intent {
            val arguments =
                Bundle().apply {
                    putString(ARG_FILE_PATH, filePath)
                    putString(ARG_CONVERTED_FROM, convertedFrom?.name)
                }
            return SingleFragmentActivity.getIntent(context, fragmentClass = CsvImporter::class, arguments)
        }
    }
}

/** Builds the [Intent] that opens the CSV importer for this destination. */
fun CsvImporterDestination.toIntent(
    context: Context,
    convertedFrom: TextEncoding? = null,
): Intent = CsvImporter.getIntent(context, filePath, convertedFrom)

/** Docked 56dp primary Import button shared by CSV and package importers. */
@Composable
internal fun ImportDockedFooter(
    visible: Boolean,
    onImport: () -> Unit,
) {
    if (!visible) return
    val foundation = MaterialTheme.foundation
    Box(
        Modifier
            .fillMaxWidth()
            .background(foundation.colors.background)
            .padding(
                start = foundation.spacing.screenMargin,
                top = 12.dp,
                end = foundation.spacing.screenMargin,
                bottom = 8.dp,
            ),
        contentAlignment = Alignment.Center,
    ) {
        PrimaryButton(
            label = TR.actionsImport(),
            onClick = onImport,
            modifier = Modifier.widthIn(max = 640.dp).fillMaxWidth(),
            size = ButtonSize.Large,
        )
    }
}

/** Empty/unreadable import file error presented using the shared 2.10 [PageHead] anatomy. */
@Composable
internal fun ImportUnreadableOverlay(
    details: String,
    onClose: () -> Unit,
) {
    val foundation = MaterialTheme.foundation
    Box(
        Modifier
            .fillMaxSize()
            .background(foundation.colors.background)
            .padding(horizontal = foundation.spacing.screenMargin),
    ) {
        PageHead(
            icon = CommonR.drawable.symbol_error,
            title = stringResource(R.string.import_unreadable_file_title),
            lines = listOfNotNull(details.takeIf { it.isNotBlank() }),
            actions = {
                PrimaryButton(
                    label = stringResource(CommonString.close),
                    onClick = onClose,
                    size = ButtonSize.Large,
                )
            },
        )
    }
}
