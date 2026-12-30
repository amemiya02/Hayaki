// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.pages

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.core.net.toUri
import androidx.lifecycle.lifecycleScope
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ichi2.anki.CollectionManager.TR
import com.ichi2.anki.RobolectricTest
import com.ichi2.anki.SingleFragmentActivity
import com.ichi2.anki.openImport
import com.ichi2.anki.withDeckPicker
import com.ichi2.utils.ImportResolution
import com.ichi2.utils.ImportResult
import com.ichi2.utils.TextEncoding
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@RunWith(AndroidJUnit4::class)
class CsvImporterTest : RobolectricTest() {
    @get:Rule
    val composeRule = createEmptyComposeRule()

    @Test
    fun `acknowledging an import error closes the importer`() =
        runTest {
            val activity =
                startActivityNormallyOpenCollectionWithIntent(
                    SingleFragmentActivity::class.java,
                    CsvImporter.getIntent(targetContext, "/missing.csv"),
                )
            val response = activity.handleUiPostRequest("importDialogRequireClose", byteArrayOf())

            assertEquals(UiPostRequestResponse.Handled(byteArrayOf()), response)
            assertTrue(activity.isFinishing)
        }

    @Test
    fun `acknowledging an import error returns to Decks`() =
        withDeckPicker(deckCount = 1) { deckPicker ->
            for (importer in listOf(
                CsvImporter.getIntent(deckPicker, "/empty.csv"),
                AnkiPackageImporterFragment.getIntent(deckPicker, "/damaged.apkg"),
            )) {
                deckPicker.startActivity(importer)
                composeRule.waitUntil(10_000) { deckPicker.currentScreenFragment is PageFragment }
                val page = deckPicker.currentScreenFragment as PageFragment

                val response = runBlocking { deckPicker.handleUiPostRequest("importDialogRequireClose", byteArrayOf(), page) }
                composeRule.waitForIdle()

                assertEquals(UiPostRequestResponse.Handled(byteArrayOf()), response)
                assertFalse(deckPicker.isFinishing, "${page::class.simpleName} closed the app")
                assertNull(deckPicker.currentScreenFragment, "${page::class.simpleName} is still open")
            }
        }

    @Test
    fun `the encoding of a converted file is named until the import starts`() =
        withDeckPicker(deckCount = 1) { deckPicker ->
            val file = ImportResolution.Text(ImportResolution.Source("content://import/notes.csv".toUri(), "notes.csv"))
            deckPicker.openImport(ImportResult.Success(file, "/notes.csv", convertedFrom = TextEncoding.SHIFT_JIS))
            val notice = composeRule.onNodeWithText("File encoding: Japanese (Shift_JIS).", substring = true)
            notice.assertIsDisplayed()

            val page = deckPicker.currentScreenFragment as CsvImporter
            deckPicker.lifecycleScope.launch { runCatching { page.handlePostRequest(PostRequestUri("/_anki/importCsv"), byteArrayOf()) } }
            notice.assertDoesNotExist()
        }

    @Test
    fun `a UTF-8 file is imported without a word about its encoding`() =
        withDeckPicker(deckCount = 1) { deckPicker ->
            deckPicker.startActivity(CsvImporter.getIntent(deckPicker, "/notes.csv"))

            composeRule.onNodeWithText(TR.actionsImport()).assertIsDisplayed()
            composeRule.onNodeWithText("File encoding", substring = true).assertDoesNotExist()
        }
}
