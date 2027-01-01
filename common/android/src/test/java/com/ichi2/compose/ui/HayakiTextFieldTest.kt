// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.compose.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher.Companion.expectValue
import androidx.compose.ui.test.SemanticsMatcher.Companion.keyIsDefined
import androidx.compose.ui.test.SemanticsMatcher.Companion.keyNotDefined
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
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
@Config(sdk = [36], qualifiers = "w411dp-h800dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class HayakiTextFieldTest {
    @get:Rule
    val compose = createComposeRule()

    private val field get() = compose.onNode(hasSetTextAction())

    @Test
    fun `it can be emptied while it is in use`() {
        var text by mutableStateOf("History")
        compose.setContent { AnkiDroidPreview { HayakiTextField(text, { text = it }, "Name") } }
        // half of its name will stand above the outline
        field.assertHeightIsEqualTo((56 + 8).dp).assertTextContains("Name")
        compose.onNodeWithContentDescription("Clear").assertDoesNotExist()

        field.requestFocus()
        compose.onNodeWithContentDescription("Clear").assertIsDisplayed().performClick()
        assertEquals("", text)
        compose.onNodeWithContentDescription("Clear").assertDoesNotExist()
        field.performTextInput("Maths")
        assertEquals("Maths", text)
    }

    @Test
    fun `its unit shows before anything is typed`() {
        compose.setContent { AnkiDroidPreview { HayakiTextField("", {}, "From", suffix = "days") } }
        compose.onNodeWithText("days", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    fun `what is wrong is marked and read out`() {
        var error by mutableStateOf<String?>(null)
        compose.setContent { AnkiDroidPreview { HayakiTextField("x", {}, "Name", supportingText = "", error = error) } }
        val before = field.getUnclippedBoundsInRoot()
        field.assert(keyNotDefined(SemanticsProperties.Error))

        error = "Name already exists"
        field.assert(expectValue(SemanticsProperties.Error, "Name already exists"))
        compose.onNodeWithText("Name already exists").assertIsDisplayed().assert(keyIsDefined(SemanticsProperties.LiveRegion))
        assertEquals(before, field.getUnclippedBoundsInRoot())
    }

    @Test
    fun `a longer text makes the field higher, up to 40 percent of the window`() {
        var text by mutableStateOf("")
        compose.setContent {
            AnkiDroidPreview { Column { HayakiTextField(text, { text = it }, null, Modifier.fillMaxWidth(), singleLine = false) } }
        }
        field.assertHeightIsEqualTo(56.dp)
        text = "one\ntwo\nthree"
        assertTrue(field.getUnclippedBoundsInRoot().height > 90.dp)
        text = "line\n".repeat(60)
        field.assertHeightIsEqualTo(320.dp)
    }

    @Test
    fun `Enter belongs to the input method while it composes a word`() {
        var value by mutableStateOf(TextFieldValue("nihao", TextRange(5), composition = TextRange(0, 5)))
        var confirmed = 0
        compose.setContent {
            AnkiDroidPreview {
                HayakiTextField(
                    value,
                    { value = it },
                    "Name",
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { confirmed++ }),
                )
            }
        }
        field.requestFocus()
        value = value.copy(composition = TextRange(0, 5))
        field.performKeyInput { pressKey(Key.Enter) }
        assertEquals(0, confirmed)
        assertEquals(null, value.composition)

        field.performKeyInput { pressKey(Key.Enter) }
        assertEquals(1, confirmed)
        assertEquals("nihao", value.text)
    }

    @Test
    fun `a search field can lead back`() {
        var backs = 0
        compose.setContent { AnkiDroidPreview { SearchField("", {}, "Search Decks", onBack = { backs++ }) } }
        field.assertHeightIsEqualTo(56.dp)
        compose.onNodeWithContentDescription("Navigate up").performClick()
        assertEquals(1, backs)
    }

    @Test
    fun `only its text matters to a caller that keeps a string`() {
        val changes = mutableListOf<String>()
        compose.setContent { AnkiDroidPreview { HayakiTextField("fixed", { changes += it }, "Name") } }
        field.performTextReplacement("other")
        assertEquals(listOf("other"), changes)
        field.assert(expectValue(SemanticsProperties.EditableText, AnnotatedString("fixed")))
    }
}
