// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.compose.ui.sheets

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isPopup
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import androidx.test.platform.app.InstrumentationRegistry
import com.ichi2.compose.ui.preview.AnkiDroidPreview
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h914dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SheetsTest {
    @get:Rule
    val compose = createComposeRule()

    private val events = mutableListOf<String>()

    private fun show(sheet: @Composable () -> Unit) {
        compose.setContent {
            AnkiDroidPreview {
                Box(Modifier.fillMaxSize())
                sheet()
            }
        }
        compose.waitForIdle()
    }

    private fun showRows(count: Int) =
        show {
            val rows = List(count) { Choice("Row $it", selected = it == 1) { events += "Row $it" } }
            ChoiceSheet("Title", listOf(rows), onDismiss = { events += "closed" })
        }

    private val title get() = compose.onNodeWithText("Title")
    private val list get() = compose.onNode(hasScrollToIndexAction())

    /** From the bottom of the window to the top of the sheet: its handle takes 28dp above the title */
    private val sheetHeight: Dp get() = 914.dp - title.getUnclippedBoundsInRoot().top + 28.dp

    private fun assertNear(
        expected: Dp,
        actual: Dp,
    ) = assertTrue((expected - actual).value in -3f..3f, "expected $expected, was $actual")

    @Test
    fun `a short sheet is as high as its content`() {
        showRows(3)
        for (row in 0..2) compose.onNodeWithText("Row $row").assertIsDisplayed()
        val last = compose.onNodeWithText("Row 2").getUnclippedBoundsInRoot()
        assertEquals(56.dp, last.height)
        assertNear(914.dp - 16.dp, last.bottom)
    }

    @Test
    fun `a long sheet opens at 60 percent, and grows under a finger before its list scrolls`() {
        showRows(40)
        assertNear(914.dp * 0.6f, sheetHeight)

        list.performTouchInput { swipe(center, center.copy(y = center.y - 80.dp.toPx()), durationMillis = 400) }
        assertNear(914.dp * 0.9f, sheetHeight)
        compose.onNodeWithText("Row 0").assertIsDisplayed()
        assertEquals(emptyList(), events)

        list.performScrollToIndex(39)
        compose.onNodeWithText("Row 39").assertIsDisplayed()
        title.assertIsDisplayed()
        assertNear(914.dp * 0.9f, sheetHeight)
    }

    @Test
    fun `a drag on the heading makes a long sheet larger`() {
        showRows(40)
        title.performTouchInput { swipeUp(startY = centerY, endY = centerY - 200.dp.toPx(), durationMillis = 300) }
        assertNear(914.dp * 0.9f, sheetHeight)
    }

    @Test
    fun `a tap on the handle closes it, and so does a screen reader on the heading`() {
        showRows(3)
        // in the middle of the 28dp above the title
        compose.onNode(isDialog()).performTouchInput { click(Offset(centerX, title.getUnclippedBoundsInRoot().top.toPx() - 14.dp.toPx())) }
        // it slides out first
        compose.waitForIdle()
        assertEquals(listOf("closed"), events)
        title.performSemanticsAction(SemanticsActions.Dismiss)
        compose.waitForIdle()
        assertEquals(listOf("closed", "closed"), events)
    }

    @Test
    fun `one that is taken away while it slides out does not ask to be closed`() {
        var shown by mutableStateOf(true)
        show { if (shown) ChoiceSheet("Title", listOf(listOf(Choice("Row", selected = false) {})), onDismiss = { events += "closed" }) }
        compose.mainClock.autoAdvance = false
        title.performSemanticsAction(SemanticsActions.Dismiss)
        compose.mainClock.advanceTimeBy(48)
        // as when the window is made anew: its host may no longer take a request by then
        shown = false
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        assertEquals(emptyList(), events)
    }

    // with native graphics nothing takes the focus here
    @GraphicsMode(GraphicsMode.Mode.LEGACY)
    @Test
    fun `no tooltip opens with it while a keyboard is in use`() {
        InstrumentationRegistry.getInstrumentation().setInTouchMode(false)
        showRows(3)
        compose.onNode(isPopup()).assertDoesNotExist()
        compose.onNodeWithText("Row 0").assertIsFocused()
    }

    @Test
    @Config(qualifiers = "w1280dp-h800dp-xhdpi")
    fun `it is a dialog in a wide window`() {
        showRows(40)
        assertEquals(560.dp, list.getUnclippedBoundsInRoot().width)
        val height = list.getUnclippedBoundsInRoot().bottom - title.getUnclippedBoundsInRoot().top + 24.dp
        assertNear(800.dp * 0.8f, height)
    }

    @Test
    fun `one choice closes the sheet, several stay open`() {
        var several by mutableStateOf(false)
        var checked by mutableStateOf(false)
        show {
            val rows = listOf(Choice("First", selected = true) { events += "First" }, Choice("Second", checked) { checked = !checked })
            ChoiceSheet("Title", listOf(rows), onDismiss = { events += "closed" }, several = several)
        }
        compose.onNodeWithText("First").assertIsSelected().performClick()
        assertEquals(listOf("closed", "First"), events)

        several = true
        events.clear()
        compose.onNodeWithText("First").assertIsOn()
        compose
            .onNodeWithText("Second")
            .assertIsOff()
            .performClick()
            .assertIsOn()
        assertEquals(emptyList(), events)
    }

    @Test
    fun `a picker shows the current row in the middle, and a search from its start`() {
        var query by mutableStateOf("")
        show {
            val rows = List(100) { PickerItem(it, "Deck $it") }.filter { query in it.name }
            PickerSheet(
                title = "Title",
                onDismiss = {},
                query = query,
                onQueryChange = { query = it },
                prompt = "Filter",
                items = rows,
                noMatch = "Nothing",
                onChoose = { events += it.name },
                current = 50,
            )
        }
        val row = compose.onNodeWithText("Deck 50").assertIsDisplayed().assertIsSelected()
        val current = row.getUnclippedBoundsInRoot()
        val room = list.getUnclippedBoundsInRoot()
        assertNear((room.top + room.bottom) / 2, (current.top + current.bottom) / 2)

        compose.onNode(hasSetTextAction()).performTextInput("Deck 7")
        compose.onNode(hasText("Deck 7") and !hasSetTextAction()).assertIsDisplayed().performClick()
        assertEquals(listOf("Deck 7"), events)
        compose.onNode(hasSetTextAction()).performTextInput("x")
        compose.onNodeWithText("Nothing").assertIsDisplayed()
    }

    @Test
    fun `a sheet keeps its height while a search makes its list shorter`() {
        var query by mutableStateOf("")
        show {
            val rows = List(12) { PickerItem(it, "Deck $it") }.filter { query in it.name }
            PickerSheet("Title", {}, query, { query = it }, "Filter", rows, "Nothing", { })
        }
        val before = sheetHeight
        query = "Deck 11"
        compose.onNodeWithText("Deck 3").assertDoesNotExist()
        assertEquals(before, sheetHeight)
    }

    @Test
    fun `an eyebrow sits above the sheet title`() {
        show {
            FoundationSheet(title = "Vocabulary", eyebrow = "Japanese › Core", onDismiss = {}) {
                item { Text("Row") }
            }
        }
        val eyebrowBounds = compose.onNodeWithText("Japanese › Core").assertIsDisplayed().getUnclippedBoundsInRoot()
        val titleBounds = compose.onNodeWithText("Vocabulary").assertIsDisplayed().getUnclippedBoundsInRoot()
        assertTrue(eyebrowBounds.bottom <= titleBounds.top, "eyebrow ($eyebrowBounds) must sit above title ($titleBounds)")
    }
}
