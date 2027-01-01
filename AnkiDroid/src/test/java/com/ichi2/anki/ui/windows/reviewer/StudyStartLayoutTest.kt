// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.ui.windows.reviewer

import android.graphics.Rect
import android.view.View
import androidx.appcompat.widget.ThemeUtils
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ichi2.anki.RobolectricTest
import com.ichi2.anki.common.destinations.StudyStart
import com.ichi2.anki.common.utils.dp
import com.ichi2.anki.previewer.CardViewerActivity
import com.ichi2.anki.settings.Prefs
import com.ichi2.testutils.ext.clear
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.abs
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w411dp-h914dp-420dpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class StudyStartLayoutTest : RobolectricTest() {
    @get:Rule
    val composeRule = createEmptyComposeRule()

    override fun getCollectionStorageMode() = CollectionStorageMode.IN_MEMORY_WITH_MEDIA

    @After
    override fun tearDown() {
        super.tearDown()
        Prefs.clear()
    }

    @Test
    fun `empty and full study bar keep Back, menu, Card frame and Show answer at identical pixel bounds`() {
        val did = addDeck("中文::HSK 4", setAsSelected = true)
        repeat(3) {
            val card = addBasicNote("front $it", "back $it").firstCard()
            col.setDeck(listOf(card.id), did)
        }
        Robolectric.buildActivity(CardViewerActivity::class.java, ReviewerFragment.getIntent(targetContext)).use { controller ->
            controller.setup()
            composeRule.waitForIdle()
            advanceRobolectricLooper()

            val fragment = controller.get().fragment as ReviewerFragment
            val layout = fragment.binding

            val emptyBack = layout.backButton.boundsInRoot(layout)
            val emptyMenu = layout.reviewerMenuView.boundsInRoot(layout)
            val emptyCard = layout.webViewContainer.boundsInRoot(layout)
            val emptyAnswer = layout.answerArea.boundsInRoot(layout)

            fragment.viewModel.onPageFinished(false)
            composeRule.waitUntil(timeoutMillis = 10_000) {
                advanceRobolectricLooper()
                fragment.viewModel.studyBarFlow.value.deckPath
                    .isNotEmpty()
            }
            composeRule.waitForIdle()
            advanceRobolectricLooper()

            assertEquals(emptyBack, layout.backButton.boundsInRoot(layout), "Back button moved")
            assertEquals(emptyMenu, layout.reviewerMenuView.boundsInRoot(layout), "Menu moved")
            assertEquals(emptyCard, layout.webViewContainer.boundsInRoot(layout), "Card frame moved")
            assertEquals(emptyAnswer, layout.answerArea.boundsInRoot(layout), "Show answer area moved")

            // S-03: 64dp bar + 4dp progress + 8dp gap = 76dp from top of study layout
            val expectedCardTop = 76.dp.toPx(controller.get())
            assertTrue(
                abs(emptyCard.top - expectedCardTop) <= 1,
                "Expected Card top around $expectedCardTop px (76dp), got ${emptyCard.top} px",
            )

            // S-03: text block centred vertically in the 64dp bar within 1px
            val barBounds = layout.toolsLayout.boundsInRoot(layout)
            val titlesBounds = layout.studyBarTitles.boundsInRoot(layout)
            val topGap = titlesBounds.top - barBounds.top
            val bottomGap = barBounds.bottom - titlesBounds.bottom
            assertTrue(
                abs(topGap - bottomGap) <= 1,
                "Study bar titles not centred: topGap=$topGap, bottomGap=$bottomGap",
            )

            // S-01: in Light theme, Card frame and WebView use cardSheet (#FFFFFF) before painting
            val cardSheet = ThemeUtils.getThemeAttrColor(controller.get(), com.google.android.material.R.attr.colorSurfaceContainerLowest)
            assertEquals(cardSheet, layout.webViewContainer.cardBackgroundColor.defaultColor, "Card frame background in Light")
            val webView = layout.webViewLayout.getChildAt(0)
            assertEquals(cardSheet, shadowOf(webView as android.webkit.WebView).backgroundColor, "WebView background in Light")
        }
    }

    @Test
    fun `seeded StudyStart populates the study bar before the WebView finishes loading`() {
        val did = addDeck("中文::HSK 4", setAsSelected = true)
        addBasicNote("front", "back").firstCard().also { col.setDeck(listOf(it.id), did) }
        val start =
            StudyStart(
                deckId = did,
                deckPath = listOf("中文", "HSK 4"),
                new = 8,
                learning = 1,
                due = 12,
                minutes = 5,
            )

        Robolectric.buildActivity(CardViewerActivity::class.java, ReviewerFragment.getIntent(targetContext, start)).use { controller ->
            controller.setup()
            composeRule.waitForIdle()
            advanceRobolectricLooper()

            val fragment = controller.get().fragment as ReviewerFragment
            val bar = fragment.viewModel.studyBarFlow.value
            assertTrue(bar.isLoaded)
            assertEquals(listOf("中文", "HSK 4"), bar.deckPath)
            assertEquals(8, bar.counts?.newCount)
            assertEquals(1, bar.counts?.learnCount)
            assertEquals(12, bar.counts?.reviewCount)
            assertEquals(5, bar.minutesLeft)
        }
    }

    private fun View.boundsInRoot(root: View): Rect {
        val loc = IntArray(2)
        val rootLoc = IntArray(2)
        getLocationInWindow(loc)
        root.getLocationInWindow(rootLoc)
        val x = loc[0] - rootLoc[0]
        val y = loc[1] - rootLoc[1]
        return Rect(x, y, x + width, y + height)
    }
}
