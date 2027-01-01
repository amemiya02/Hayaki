// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.compose.ui.dialogs

import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher.Companion.expectValue
import androidx.compose.ui.test.SemanticsMatcher.Companion.keyNotDefined
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTouchHeightIsEqualTo
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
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
class DialogPatternsTest {
    @get:Rule
    val compose = createComposeRule()

    private val chosen = mutableListOf<Int>()

    private fun show(selectedIndex: Int?) =
        compose.setContent {
            AnkiDroidPreview {
                SingleChoiceDialog(
                    title = "Grade now",
                    choices = listOf(DialogChoice("Again"), DialogChoice("Hard", enabled = false), DialogChoice("Good")),
                    selectedIndex = selectedIndex,
                    onSelect = { chosen += it },
                    onDismissRequest = {},
                )
            }
        }

    @Test
    fun `without a selection the choices are buttons, not empty radio buttons`() {
        show(selectedIndex = null)

        for (label in listOf("Again", "Hard", "Good")) {
            compose
                .onNodeWithText(label)
                .assert(expectValue(SemanticsProperties.Role, Role.Button))
                .assert(keyNotDefined(SemanticsProperties.Selected))
        }
        compose.onNodeWithText("Hard").assertIsNotEnabled().performClick()
        compose.onNodeWithText("Good").performClick()
        assertEquals(listOf(2), chosen)
    }

    @Test
    fun `with a selection the choices are radio buttons`() {
        show(selectedIndex = 0)

        for (label in listOf("Again", "Hard", "Good")) {
            compose.onNodeWithText(label).assert(expectValue(SemanticsProperties.Role, Role.RadioButton))
        }
        compose.onNodeWithText("Again").assertIsSelected()
        compose.onNodeWithText("Good").assertIsNotSelected().performClick()
        assertEquals(listOf(2), chosen)
    }

    private fun confirmation(
        confirm: DialogAction,
        message: String = "Message",
        dismiss: String = "Cancel",
    ) = compose.setContent {
        AnkiDroidPreview {
            ConfirmationDialog(title = "Title", message = message, confirm = confirm, onDismissRequest = {}, dismissText = dismiss)
        }
    }

    /** The dialog itself, which the window leaves 24dp of room on each side */
    private val paper
        get() = compose.onNode(isDialog()).getUnclippedBoundsInRoot().let { it.copy(left = it.left + 24.dp, right = it.right - 24.dp) }

    private fun bounds(text: String) = compose.onNodeWithText(text).getUnclippedBoundsInRoot()

    @Test
    fun `actions stand at the end, 8dp apart, and are 48dp high to the touch`() {
        confirmation(DialogAction("Back up", {}))
        val (cancel, confirm) = bounds("Cancel") to bounds("Back up")

        assertEquals(8.dp, confirm.left - cancel.right)
        assertEquals(cancel.top, confirm.top)
        for (action in listOf("Cancel", "Back up")) {
            compose.onNodeWithText(action).assertTouchHeightIsEqualTo(48.dp).assertHeightIsEqualTo(40.dp)
        }
        // the text, the space, and the 4dp that the target takes above a button
        assertEquals(28.dp, confirm.top - bounds("Message").bottom)
    }

    @Test
    fun `actions that do not fit are stacked at full width, the main one on top`() {
        val (keep, replace) = "Keep everything that is on this phone" to "Replace it with the collection from AnkiWeb"
        confirmation(DialogAction(replace, {}), dismiss = keep)

        assertTrue(bounds(replace).bottom <= bounds(keep).top)
        assertEquals(bounds(replace).left, bounds(keep).left)
        assertEquals(bounds(replace).width, bounds(keep).width)
        assertEquals(paper.left + 24.dp, bounds(keep).left)
    }

    @Test
    fun `the safe action has the focus when the other cannot be undone`() {
        confirmation(DialogAction("Delete", {}, DialogActionStyle.Destructive))
        compose.onNodeWithText("Cancel").assertIsFocused()
    }

    @Test
    fun `the title and the actions stay while long content scrolls`() {
        confirmation(DialogAction("OK", {}), message = "One more line.\n".repeat(100))
        val (title, ok) = bounds("Title") to bounds("OK")
        compose.onNode(hasScrollAction()).performTouchInput { swipeUp() }

        compose.onNodeWithText("Title").assertIsDisplayed()
        compose.onNodeWithText("OK").assertIsDisplayed()
        assertEquals(title to ok, bounds("Title") to bounds("OK"))
    }

    @Test
    fun `choices run the full width of the dialog and touch each other`() {
        show(selectedIndex = 0)
        val (again, hard) = bounds("Again") to bounds("Hard")

        assertEquals(paper.left to paper.right, again.left to again.right)
        assertEquals(48.dp, again.height)
        assertEquals(again.bottom, hard.top)
    }
}
