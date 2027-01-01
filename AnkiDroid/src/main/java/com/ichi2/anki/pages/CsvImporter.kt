// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.pages

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.webkit.WebView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.ichi2.anki.CollectionManager.TR
import com.ichi2.anki.R
import com.ichi2.anki.SingleFragmentActivity
import com.ichi2.anki.common.destinations.CsvImporterDestination
import com.ichi2.anki.hideShowButtonCss
import com.ichi2.compose.theme.foundation
import com.ichi2.utils.TextEncoding

/**
 * Anki page used to import text/csv files
 */
class CsvImporter : PageFragment() {
    override val edgeToEdgeBottom = false
    override val pagePath: String by lazy {
        val filePath = requireArguments().getString(ARG_FILE_PATH)
        "import-csv$filePath"
    }

    /** The encoding the file was converted from. Shown with the preview, so only until the import starts */
    private var convertedFrom by mutableStateOf<TextEncoding?>(null)

    @Composable
    override fun PageHeader() {
        val foundation = MaterialTheme.foundation
        Column(Modifier.background(foundation.colors.background)) {
            super.PageHeader()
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

    /** Replaced on each page load: a recreated WebView reloads the page, which may start another import */
    private var backCallback: ImportBackCallback? = null

    override fun onCreateWebViewClient(savedInstanceState: Bundle?): PageWebViewClient {
        backCallback?.remove()
        backCallback = ImportBackCallback().also { requireActivity().onBackPressedDispatcher.addCallback(viewLifecycleOwner, it) }
        super.onCreate(savedInstanceState)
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
        if (uri.backendMethodName == "importCsv") convertedFrom = null
        return super.handlePostRequest(uri, bytes)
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
