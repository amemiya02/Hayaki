// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.pages

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ichi2.anki.CollectionManager.TR
import com.ichi2.anki.R
import com.ichi2.anki.RobolectricTest
import com.ichi2.anki.SingleFragmentActivity
import com.ichi2.anki.common.destinations.CardInfoDestination
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.test.assertContains

@RunWith(AndroidJUnit4::class)
class CardInfoFragmentTest : RobolectricTest() {
    @get:Rule
    val composeRule = createEmptyComposeRule()

    @Test
    fun `card info uses its concise screen title`() =
        runTest {
            val cardId = addBasicNote().firstCard().id
            val intent = CardInfoDestination(cardId, CardInfoDestination.EntryPoint.CURRENT_CARD_STUDY).toIntent(targetContext)
            startActivityNormallyOpenCollectionWithIntent(SingleFragmentActivity::class.java, intent)

            composeRule.onNodeWithText(targetContext.getString(R.string.card_info_screen_title)).assertIsDisplayed()
        }

    @Test
    fun `rating label script maps numeric ratings to localized rating words`() {
        val script =
            CardInfoFragment.buildRatingLabelsScript(
                again = TR.studyingAgain(),
                hard = TR.studyingHard(),
                good = TR.studyingGood(),
                easy = TR.studyingEasy(),
            )
        assertContains(script, ".revlog-table .column:nth-child(3) .column-content > div")
        assertContains(script, "hayakiRating")
        assertContains(script, TR.studyingAgain())
        assertContains(script, TR.studyingHard())
        assertContains(script, TR.studyingGood())
        assertContains(script, TR.studyingEasy())
    }
}
