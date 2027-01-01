// SPDX-License-Identifier: GPL-3.0-or-later
// SPDX-FileCopyrightText: 2026 Shaan Narendran <shaannaren06@gmail.com>

package com.ichi2.anki

import android.content.Intent
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.webkit.WebView
import android.widget.ScrollView
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeUp
import androidx.coordinatorlayout.widget.CoordinatorLayout
import androidx.core.view.ViewCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.android.material.behavior.HideViewOnScrollBehavior
import com.ichi2.anki.BottomNavController.NavigationItem
import com.ichi2.anki.common.utils.dp
import com.ichi2.anki.pages.Statistics
import com.ichi2.anki.pages.scrolledUpToBottom
import com.ichi2.testutils.dispatchInsets
import org.hamcrest.MatcherAssert.assertThat
import org.hamcrest.Matchers.equalTo
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import kotlin.test.assertTrue

@RunWith(AndroidJUnit4::class)
class BottomNavigationScrollTest : RobolectricTest() {
    @get:Rule
    val composeRule = createEmptyComposeRule()

    @Test
    fun `scrolling down hides the bar and scrolling up restores it`() =
        withBottomNavigation { deckPicker ->
            val nav = deckPicker.bottomNav
            val behavior = HideViewOnScrollBehavior.from(nav)
            val deckList = deckPicker.deckPickerBinding.deckList

            assertThat(behavior.isScrolledIn, equalTo(true))
            deckPicker.scrollFrom(deckList, 40)
            assertThat(behavior.isScrolledOut, equalTo(true))
            deckPicker.scrollFrom(deckList, -40)
            assertThat(behavior.isScrolledIn, equalTo(true))
        }

    @Test
    fun `switching tabs restores a hidden bar`() =
        withBottomNavigation { deckPicker ->
            val nav = deckPicker.bottomNav
            val behavior = HideViewOnScrollBehavior.from(nav)

            deckPicker.scrollFrom(deckPicker.deckPickerBinding.deckList, 40)
            assertThat(behavior.isScrolledOut, equalTo(true))

            deckPicker.selectTab(NavigationItem.BROWSER)
            assertThat(behavior.isScrolledIn, equalTo(true))
        }

    @Test
    fun `scrolling up in the browser restores the hidden bar`() {
        repeat(40) { addBasicNote("Browser result ${it.toString().padStart(2, '0')}") }
        withBottomNavigation { deckPicker ->
            val nav = deckPicker.bottomNav
            deckPicker.selectTab(NavigationItem.BROWSER)
            val browserRows = hasScrollToIndexAction() and hasAnyDescendant(hasText("Browser result", substring = true))
            composeRule.waitUntil(10_000) { composeRule.onAllNodes(browserRows).fetchSemanticsNodes().isNotEmpty() }
            val rows = composeRule.onNode(browserRows)
            val behavior = HideViewOnScrollBehavior.from(nav)
            rows.performTouchInput { swipeUp() }
            assertThat(behavior.isScrolledOut, equalTo(true))

            rows.performTouchInput { swipeDown() }
            assertThat(behavior.isScrolledIn, equalTo(true))
        }
    }

    @Test
    fun `scrolling More content hides the bar and scrolling back restores it`() =
        withBottomNavigation { deckPicker ->
            val nav = deckPicker.bottomNav
            deckPicker.selectTab(NavigationItem.MORE)
            val scrollView = deckPicker.moreView
            val behavior = HideViewOnScrollBehavior.from(nav)

            deckPicker.scrollFrom(scrollView, 40)
            assertThat(behavior.isScrolledOut, equalTo(true))
            deckPicker.scrollFrom(scrollView, -40)
            assertThat(behavior.isScrolledIn, equalTo(true))
        }

    /** The hidden bar gives More extra height, which pulls a bottom scroll position back up */
    @Test
    fun `More stays at the bottom with the bar hidden after the content grows`() =
        withBottomNavigation { deckPicker ->
            val nav = deckPicker.bottomNav
            deckPicker.selectTab(NavigationItem.MORE)
            val scrollView = deckPicker.moreView
            val behavior = HideViewOnScrollBehavior.from(nav)
            scrollMoreBy(10_000f)

            deckPicker.scrollFrom(scrollView, 40)
            assertThat(behavior.isScrolledOut, equalTo(true))
            // the container grows into the bar's space
            deckPicker.binding.root.requestLayout()
            advanceRobolectricLooper()

            assertThat("the bar must not come back without an upward scroll", behavior.isScrolledOut, equalTo(true))
        }

    /** Content which fits once the bar is hidden cannot scroll, so only the gesture can restore the bar */
    @Test
    fun `dragging down restores the hidden bar when the content cannot scroll`() =
        withBottomNavigation { deckPicker ->
            val nav = deckPicker.bottomNav
            deckPicker.selectTab(NavigationItem.MORE)
            val behavior = HideViewOnScrollBehavior.from(nav)
            behavior.slideOut(nav)
            assertThat(behavior.isScrolledOut, equalTo(true))

            // More is at the top: dragging the finger down cannot scroll it any further
            deckPicker.dragFinger(fromY = 200f, toY = 400f)

            assertThat(behavior.isScrolledIn, equalTo(true))
        }

    @Test
    fun `upward reversal does not repeatedly restore the bar in More`() {
        RuntimeEnvironment.setQualifiers("w320dp-h220dp")
        withBottomNavigation { activity ->
            val nav = activity.bottomNav
            activity.selectTab(NavigationItem.MORE)
            val scroll = activity.moreView
            assertThat("More must be scrolled away from the top", scrollMoreBy(200f) > 70, equalTo(true))
            val behavior = HideViewOnScrollBehavior.from(nav)
            val states = mutableListOf<Int>()
            behavior.addOnScrollStateChangedListener { _, state -> states.add(state) }
            val origin = IntArray(2).also(scroll::getLocationInWindow)
            val start = SystemClock.uptimeMillis()

            fun touch(
                action: Int,
                offset: Float,
                delta: Long,
            ) {
                val event = MotionEvent.obtain(start, start + delta, action, 100f, origin[1] + offset, 0)
                activity.dispatchTouchEvent(event)
                event.recycle()
                // let Compose handle the drag before the bar is checked
                composeRule.waitForIdle()
                advanceRobolectricLooper()
            }
            // Keep the finger down throughout the reversal. Start inside the list below the pinned 64dp ScreenTitleBar.
            touch(MotionEvent.ACTION_DOWN, 72f, 0)
            touch(MotionEvent.ACTION_MOVE, 132f, 100)
            touch(MotionEvent.ACTION_MOVE, 112f, 200)
            assertThat("Reversing upwards must hide the bar", behavior.isScrolledOut, equalTo(true))
            // Continue upwards while still below the initial touch position.
            states.clear()
            touch(MotionEvent.ACTION_MOVE, 92f, 300)
            touch(MotionEvent.ACTION_UP, 92f, 400)
            assertThat(
                "Continuing upwards must not show the bar; observed states: $states",
                states.contains(HideViewOnScrollBehavior.STATE_SCROLLED_IN),
                equalTo(false),
            )
            assertThat(behavior.isScrolledOut, equalTo(true))
        }
    }

    @Test
    fun `Statistics tab heading clears the display cutout`() =
        withDeckPicker(deckCount = 1) { deckPicker ->
            deckPicker.selectTab(NavigationItem.STATS)
            val heading = composeRule.onNodeWithText(CollectionManager.TR.statisticsTitle())
            heading.assertExists()
            advanceRobolectricLooper()
            deckPicker.dispatchInsets(cutoutTop = 64.dp)
            advanceRobolectricLooper()
            val title = heading.fetchSemanticsNode()
            val expectedTop = 64 * deckPicker.resources.displayMetrics.density
            assertTrue(title.boundsInWindow.top >= expectedTop, "Title at ${title.boundsInWindow.top}, cutout ends at $expectedTop")
        }

    @Test
    fun `scrolling Statistics content hides the bar`() =
        withBottomNavigation { deckPicker ->
            val nav = deckPicker.bottomNav
            deckPicker.selectTab(NavigationItem.STATS)
            val webView = deckPicker.statisticsWebView

            val behavior = HideViewOnScrollBehavior.from(nav)
            webView.scrollTo(0, 100)
            assertThat(behavior.isScrolledOut, equalTo(true))
            webView.scrollTo(0, 0)
            assertThat(behavior.isScrolledIn, equalTo(true))
        }

    @Test
    fun `first upward Statistics scroll after layout restores the bar`() =
        withBottomNavigation { deckPicker ->
            val nav = deckPicker.bottomNav
            deckPicker.selectTab(NavigationItem.STATS)
            val webView = deckPicker.statisticsWebView
            val behavior = HideViewOnScrollBehavior.from(nav)

            webView.scrollTo(0, 1000)
            assertThat(behavior.isScrolledOut, equalTo(true))
            advanceRobolectricLooper()

            // Away from the bottom, resizing need not scroll the page. The next scroll is user input.
            webView.scrollTo(0, 950)
            assertThat("an upward non-touch scroll must restore the bar", behavior.isScrolledIn, equalTo(true))
        }

    /**
     * The hidden bar makes Statistics taller, so a page at the bottom scrolls itself up to stay in
     * range. Robolectric's WebView has no scroll range, so the rule is checked on a [ScrollView].
     */
    @Test
    fun `an upward scroll which ends at the bottom is not user input`() {
        val scrollView =
            ScrollView(targetContext).apply {
                addView(View(targetContext).apply { minimumHeight = 1000 })
                measure(
                    View.MeasureSpec.makeMeasureSpec(100, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(100, View.MeasureSpec.EXACTLY),
                )
                layout(0, 0, 100, 100)
            }

        scrollView.scrollTo(0, 900)
        assertThat("pulled back to the bottom by a resize", scrollView.scrolledUpToBottom(dy = -50), equalTo(true))
        assertThat("scrolling down is always user input", scrollView.scrolledUpToBottom(dy = 50), equalTo(false))

        scrollView.scrollTo(0, 500)
        assertThat("the user scrolled up, away from the bottom", scrollView.scrolledUpToBottom(dy = -50), equalTo(false))
    }

    @Test
    fun `hidden bar releases space for fragment content`() =
        withBottomNavigation { deckPicker ->
            val nav = deckPicker.bottomNav
            deckPicker.scrollFrom(deckPicker.deckPickerBinding.deckList, 40)

            assertThat(HideViewOnScrollBehavior.from(nav).isScrolledOut, equalTo(true))
            assertThat(deckPicker.bottomNavContentClearance.intValue < nav.height, equalTo(true))
        }

    /** Taps the open [tab] again, with its page scrolled down and the bar hidden */
    private fun DeckPicker.tapAgain(tab: NavigationItem) {
        val behavior = HideViewOnScrollBehavior.from(bottomNav)
        behavior.slideOut(bottomNav)
        bottomNav.onTabClick(tab)
        composeRule.waitForIdle()
        advanceRobolectricLooper()
        assertThat("$tab: the bar is back", behavior.isScrolledIn, equalTo(true))
    }

    /** @return how far down the list is */
    private fun SemanticsNodeInteraction.scrollDown(): () -> Float {
        performSemanticsAction(SemanticsActions.ScrollBy) { scrollBy -> scrollBy(0f, 2_000f) }
        composeRule.waitForIdle()
        val position = { fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange].value() }
        assertThat("scrolled down", position() > 0f, equalTo(true))
        return position
    }

    @Test
    fun `a second tap leads to the top of Decks and of More`() {
        repeat(40) { addDeck("Deck ${it.toString().padStart(2, '0')}") }
        withBottomNavigation { deckPicker ->
            composeRule.waitUntil(10_000) { composeRule.onAllNodes(hasText("Deck 01")).fetchSemanticsNodes().isNotEmpty() }
            val decks = composeRule.onNode(hasScrollToIndexAction() and hasAnyDescendant(hasText("Deck", substring = true))).scrollDown()
            deckPicker.tapAgain(NavigationItem.HOME)
            assertThat(decks(), equalTo(0f))

            deckPicker.selectTab(NavigationItem.MORE)
            val more = composeRule.onNodeWithTag(MORE_LIST_TAG).scrollDown()
            deckPicker.tapAgain(NavigationItem.MORE)
            assertThat(more(), equalTo(0f))
        }
    }

    @Test
    fun `a second tap leads to the top of Browse, and a third to its search`() {
        repeat(40) { addBasicNote("Browser result ${it.toString().padStart(2, '0')}") }
        withBottomNavigation { deckPicker ->
            deckPicker.selectTab(NavigationItem.BROWSER)
            val rows = hasScrollToIndexAction() and hasAnyDescendant(hasText("Browser result", substring = true))
            composeRule.waitUntil(10_000) { composeRule.onAllNodes(rows).fetchSemanticsNodes().isNotEmpty() }
            val results = composeRule.onNode(rows).scrollDown()

            deckPicker.tapAgain(NavigationItem.BROWSER)
            assertThat(results(), equalTo(0f))
            composeRule.onNode(hasSetTextAction()).assertDoesNotExist()

            deckPicker.bottomNav.onTabClick(NavigationItem.BROWSER)
            composeRule.waitUntil(10_000) { composeRule.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().isNotEmpty() }
        }
    }

    @Test
    fun `a second tap leads to the top of Statistics`() =
        withBottomNavigation { deckPicker ->
            deckPicker.selectTab(NavigationItem.STATS)
            val webView = deckPicker.statisticsWebView
            webView.scrollTo(0, 1000)

            deckPicker.tapAgain(NavigationItem.STATS)
            assertThat(shadowOf(webView).lastEvaluatedJavascript.startsWith("window.scrollTo({ top: 0"), equalTo(true))
        }

    private fun withBottomNavigation(test: (DeckPicker) -> Unit) =
        run {
            setIntroductionSlidesShown(true)
            val deckPicker = startActivityControllerNormallyOpenCollectionWithIntent(DeckPicker::class.java, Intent()).get()
            composeRule.waitUntil(10_000) {
                deckPicker.deckPickerBinding.deckList.isShown && deckPicker.bottomNav.isShown && deckPicker.bottomNav.height > 0
            }
            test(deckPicker)
        }

    private fun DeckPicker.selectTab(tab: NavigationItem) {
        composeRule.onNodeWithTag("tab-${tab.tag}").performClick()
        composeRule.waitUntil(10_000) { currentScreenFragment?.isVisible == true }
    }

    private fun DeckPicker.scrollFrom(
        source: View,
        dy: Int,
    ) {
        val root = bottomNav.parent as CoordinatorLayout
        if (root.onStartNestedScroll(source, source, ViewCompat.SCROLL_AXIS_VERTICAL, ViewCompat.TYPE_TOUCH)) {
            root.onNestedScroll(source, 0, dy, 0, 0, ViewCompat.TYPE_TOUCH)
            root.onStopNestedScroll(source, ViewCompat.TYPE_TOUCH)
        }
    }

    private fun DeckPicker.dragFinger(
        fromY: Float,
        toY: Float,
    ) {
        val time = SystemClock.uptimeMillis()
        val steps = listOf(MotionEvent.ACTION_DOWN to fromY, MotionEvent.ACTION_MOVE to toY, MotionEvent.ACTION_UP to toY)
        for ((action, y) in steps) {
            val event = MotionEvent.obtain(time, time, action, 100f, y, 0)
            dispatchTouchEvent(event)
            event.recycle()
        }
        advanceRobolectricLooper()
    }

    /** More, drawn by Compose ([MoreScreen]) */
    private val DeckPicker.moreView: View
        get() = currentScreenFragment!!.requireView()

    /** Scrolls More's content as a screen reader would; returns the distance scrolled in pixels */
    private fun scrollMoreBy(pixels: Float): Float {
        val more = composeRule.onNodeWithTag(MORE_LIST_TAG)
        more.performSemanticsAction(SemanticsActions.ScrollBy) { scrollBy -> scrollBy(0f, pixels) }
        composeRule.waitForIdle()
        advanceRobolectricLooper()
        val range = more.fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange]
        return range.value()
    }

    /** The [WebView] wrapped by the Statistics page's [com.ichi2.anki.workarounds.SafeWebViewLayout] */
    private val DeckPicker.statisticsWebView: WebView
        get() = (currentScreenFragment as Statistics).webViewLayout.getChildAt(0) as WebView

    private val DeckPicker.bottomNav: DeckBottomBar
        get() = binding.bottomNavigation!!
}
