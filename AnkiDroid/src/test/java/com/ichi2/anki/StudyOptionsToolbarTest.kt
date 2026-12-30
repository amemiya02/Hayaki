// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki

import android.content.Intent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ichi2.anki.CollectionManager.TR
import com.ichi2.anki.libanki.DeckId
import com.ichi2.anki.ui.internationalization.sentenceCase
import com.ichi2.testutils.ext.triggerDeckNotFoundInLimitsMap
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.shadows.ShadowDialog
import kotlin.test.assertIs

/** The app bar of Study options on a phone */
@RunWith(AndroidJUnit4::class)
class StudyOptionsToolbarTest : RobolectricTest() {
    @get:Rule
    val compose = createEmptyComposeRule()

    /** TalkBack said "null": the bar was drawn while the Deck was loading, and not again when its options had a name. */
    @Test
    fun `the options of a Deck have a spoken name`() {
        openBeforeItLoads(addDeck("Deck"))
        assertOptionsAreCalled(with(targetContext) { TR.sentenceCase.deckOptions })
    }

    @Test
    fun `the options of a Filtered Deck have a spoken name`() {
        openBeforeItLoads(addDynamicDeck("Filtered"))
        assertOptionsAreCalled(targetContext.getString(CommonString.menu__study_options))
    }

    /** Shows the page without a Deck, as while the collection opens, and then loads [deck] */
    private fun openBeforeItLoads(deck: DeckId) {
        triggerDeckNotFoundInLimitsMap()
        throwOnShowError = false
        ensureCollectionLoadIsSynchronous()
        val activity = startActivityNormallyOpenCollectionWithIntent(StudyOptionsActivity::class.java, Intent())
        advanceRobolectricLooper()
        compose.waitForIdle()
        val pane = assertIs<StudyOptionsFragment>(activity.fragment!!.childFragmentManager.findFragmentById(R.id.studyoptions_frame))
        assertIs<StudyOptionsState.Loading>(pane.viewModel.state)

        ShadowDialog.getLatestDialog().dismiss()
        col.fixIntegrity()
        col.decks.select(deck)
        pane.refreshInterface()
        advanceRobolectricLooperUntil { pane.shownDeckId == deck }
        compose.waitForIdle()
    }

    private fun assertOptionsAreCalled(name: String) {
        compose.onNodeWithContentDescription("null").assertDoesNotExist()
        compose.onNodeWithContentDescription(name).assertIsDisplayed()
    }
}
