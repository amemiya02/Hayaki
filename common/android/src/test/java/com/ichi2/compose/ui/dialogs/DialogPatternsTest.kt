// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.compose.ui.dialogs

import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher.Companion.expectValue
import androidx.compose.ui.test.SemanticsMatcher.Companion.keyNotDefined
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.ichi2.compose.ui.preview.AnkiDroidPreview
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.assertEquals

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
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
}
