// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.compose.ui.dialogs

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher.Companion.expectValue
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.test.espresso.Espresso.pressBack
import com.ichi2.anki.common.android.R
import com.ichi2.compose.theme.foundation
import com.ichi2.compose.ui.preview.AnkiDroidPreview
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.test.assertEquals

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h914dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ActionSheetTest {
    @get:Rule
    val compose = createComposeRule()

    /** What happened, in order */
    private val events = mutableListOf<String>()

    private var error = Color.Unspecified
    private var ink = Color.Unspecified

    private fun action(
        label: String,
        enabled: Boolean = true,
        destructive: Boolean = false,
        detail: String? = null,
    ) = SheetAction(label, R.drawable.symbol_info, detail, enabled, destructive) { events += label }

    private fun show(vararg groups: List<SheetAction>) {
        var open by mutableStateOf(true)
        compose.setContent {
            AnkiDroidPreview {
                error = MaterialTheme.colorScheme.error
                ink = MaterialTheme.foundation.colors.onBackground
                Box(Modifier.fillMaxSize())
                if (open) {
                    ActionSheet("日本語::N3 語彙", groups.toList()) {
                        events += "closed"
                        open = false
                    }
                }
            }
        }
        compose.waitForIdle()
    }

    private val SemanticsNodeInteraction.textColor: Color
        get() {
            val layouts = mutableListOf<TextLayoutResult>()
            fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action!!(layouts)
            val style = layouts.single().layoutInput.style
            return style.color
        }

    private fun label(text: String) = compose.onNodeWithText(text, useUnmergedTree = true)

    @Test
    fun `the title is a heading above buttons`() {
        show(listOf(action("Rename"), action("Export", detail = "As a file")))

        compose.onNodeWithText("日本語::N3 語彙").assertIsDisplayed().assert(isHeading())
        for (label in listOf("Rename", "Export")) {
            compose
                .onNodeWithText(label)
                .assertIsDisplayed()
                .assertIsEnabled()
                .assert(expectValue(SemanticsProperties.Role, Role.Button))
        }
        compose.onNodeWithText("As a file").assertIsDisplayed()
    }

    @Test
    fun `a wider gap sets the groups apart than the rows of one group`() {
        show(listOf(action("Add"), action("Browse")), listOf(action("Delete")))

        val (add, browse, delete) = listOf("Add", "Browse", "Delete").map { compose.onNodeWithText(it).getUnclippedBoundsInRoot() }
        assertEquals(56.dp, add.height)
        assertEquals(2.dp, browse.top - add.bottom)
        assertEquals(8.dp, delete.top - browse.bottom)
    }

    @Test
    fun `choosing a command closes the sheet once, then runs it`() {
        show(listOf(action("Rename")))

        compose.onNodeWithText("Rename").performClick()
        compose.waitForIdle()

        assertEquals(listOf("closed", "Rename"), events)
        compose.onNodeWithText("Rename").assertDoesNotExist()
    }

    @Test
    fun `a disabled command is muted and does nothing`() {
        show(listOf(action("Edit", enabled = false), action("Rename")), listOf(action("Delete", enabled = false, destructive = true)))

        compose.onNodeWithText("Edit").assertIsNotEnabled().performClick()
        compose.onNodeWithText("Delete").assertIsNotEnabled().performClick()

        assertEquals(emptyList(), events)
        assertEquals(ink.copy(alpha = 0.38f), label("Edit").textColor)
        assertEquals(ink, label("Rename").textColor)
        assertEquals(ink.copy(alpha = 0.38f), label("Delete").textColor)
    }

    @Test
    fun `a destructive command is in the error colour`() {
        show(listOf(action("Rename")), listOf(action("Delete", destructive = true)))

        assertEquals(error, label("Delete").textColor)
    }

    @Test
    fun `Back closes the sheet once`() {
        show(listOf(action("Rename")))

        pressBack()
        compose.waitForIdle()

        assertEquals(listOf("closed"), events)
        compose.onNodeWithText("Rename").assertDoesNotExist()
    }

    @Test
    fun `a tap beside the sheet closes it once`() {
        show(listOf(action("Rename")))

        compose.onNode(isRoot() and hasAnyDescendant(hasText("Rename"))).performTouchInput { click(Offset(centerX, 20f)) }
        compose.waitForIdle()

        assertEquals(listOf("closed"), events)
        compose.onNodeWithText("Rename").assertDoesNotExist()
    }
}
