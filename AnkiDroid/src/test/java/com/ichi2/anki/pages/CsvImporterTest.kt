// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.pages

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ichi2.anki.RobolectricTest
import com.ichi2.anki.SingleFragmentActivity
import com.ichi2.anki.withDeckPicker
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@RunWith(AndroidJUnit4::class)
class CsvImporterTest : RobolectricTest() {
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
                advanceRobolectricLooperUntil { deckPicker.currentScreenFragment is PageFragment }
                val page = deckPicker.currentScreenFragment as PageFragment

                val response = runBlocking { deckPicker.handleUiPostRequest("importDialogRequireClose", byteArrayOf(), page) }
                advanceRobolectricLooper()

                assertEquals(UiPostRequestResponse.Handled(byteArrayOf()), response)
                assertFalse(deckPicker.isFinishing, "${page::class.simpleName} closed the app")
                assertNull(deckPicker.currentScreenFragment, "${page::class.simpleName} is still open")
            }
        }
}
