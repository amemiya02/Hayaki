// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.pages

import android.view.View
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.core.net.toUri
import androidx.lifecycle.lifecycleScope
import androidx.test.ext.junit.runners.AndroidJUnit4
import anki.import_export.csvMetadataRequest
import com.ichi2.anki.CollectionManager.TR
import com.ichi2.anki.CommonString
import com.ichi2.anki.R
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
import java.io.File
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
            composeRule.onNodeWithText("notes.csv").assertIsDisplayed()
            composeRule.onNodeWithText("File encoding", substring = true).assertDoesNotExist()
        }

    @Test
    fun `a valid CSV shows the docked Import button and hides it when import starts`() =
        runTest {
            val csvFile =
                File.createTempFile("sample", ".csv", targetContext.cacheDir).apply {
                    writeText("Front,Back\nHello,World\n")
                    deleteOnExit()
                }
            val activity =
                startActivityNormallyOpenCollectionWithIntent(
                    SingleFragmentActivity::class.java,
                    CsvImporter.getIntent(targetContext, csvFile.absolutePath),
                )
            val page = activity.fragment as CsvImporter
            val request = csvMetadataRequest { path = csvFile.absolutePath }.toByteArray()

            page.handlePostRequest(PostRequestUri("/_anki/getCsvMetadata"), request)
            composeRule.waitForIdle()
            composeRule.onAllNodesWithText(TR.actionsImport()).assertCountEquals(2)

            runCatching { page.handlePostRequest(PostRequestUri("/_anki/importCsv"), byteArrayOf()) }
            composeRule.waitForIdle()
            composeRule.onAllNodesWithText(TR.actionsImport()).assertCountEquals(1)
        }

    @Test
    fun `an unreadable CSV shows the PageHead error and Close finishes`() =
        runTest {
            val missing = File(targetContext.cacheDir, "missing-unreadable.csv").apply { delete() }
            val activity =
                startActivityNormallyOpenCollectionWithIntent(
                    SingleFragmentActivity::class.java,
                    CsvImporter.getIntent(targetContext, missing.absolutePath),
                )
            val page = activity.fragment as CsvImporter
            val request = csvMetadataRequest { path = missing.absolutePath }.toByteArray()

            runCatching { page.handlePostRequest(PostRequestUri("/_anki/getCsvMetadata"), request) }
            composeRule.waitForIdle()

            assertEquals(View.INVISIBLE, page.webViewLayout.visibility, "WebView must stay hidden behind ImportUnreadableOverlay")
            // Even if onPageFinished arrives after the metadata error, WebView must remain hidden.
            page.markPageReady()
            assertEquals(View.INVISIBLE, page.webViewLayout.visibility)

            composeRule.onNodeWithText(targetContext.getString(R.string.import_unreadable_file_title)).assertIsDisplayed()
            composeRule.onAllNodesWithText(TR.actionsImport()).assertCountEquals(1)
            composeRule.onNodeWithText(targetContext.getString(CommonString.close)).performClick()
            composeRule.waitForIdle()

            assertTrue(activity.isFinishing)
        }

    @Test
    fun `a package importer shows the docked Import button after presets load and shows PageHead on error`() =
        runTest {
            val activity =
                startActivityNormallyOpenCollectionWithIntent(
                    SingleFragmentActivity::class.java,
                    AnkiPackageImporterFragment.getIntent(targetContext, "/damaged.apkg"),
                )
            val page = activity.fragment as AnkiPackageImporterFragment
            page.markPageReady()
            assertEquals(View.VISIBLE, page.webViewLayout.visibility)

            page.handlePostRequest(PostRequestUri("/_anki/getImportAnkiPackagePresets"), byteArrayOf())
            composeRule.waitForIdle()
            composeRule.onAllNodesWithText(TR.actionsImport()).assertCountEquals(2)

            runCatching { page.handlePostRequest(PostRequestUri("/_anki/importAnkiPackage"), byteArrayOf()) }
            composeRule.waitForIdle()
            assertEquals(View.INVISIBLE, page.webViewLayout.visibility, "WebView must be hidden once ImportUnreadableOverlay is active")
            composeRule.onNodeWithText(targetContext.getString(R.string.import_unreadable_file_title)).assertIsDisplayed()
            composeRule.onAllNodesWithText(TR.actionsImport()).assertCountEquals(1)
        }
}
