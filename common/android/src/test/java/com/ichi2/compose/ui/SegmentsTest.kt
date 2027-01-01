// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.compose.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher.Companion.expectValue
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.width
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
class SegmentsTest {
    @get:Rule
    val compose = createComposeRule()

    private var chosen by mutableIntStateOf(0)

    private fun segment(name: String) = compose.onNode(hasText(name) and hasClickAction())

    @Test
    fun `a screen reader hears which one is chosen`() {
        compose.setContent { AnkiDroidPreview { Segments("Show", listOf("Cards", "Notes"), chosen, { chosen = it }) } }
        segment("Cards").assertIsSelected().assert(expectValue(SemanticsProperties.Role, Role.RadioButton)).assertHeightIsEqualTo(48.dp)
        segment("Notes").assertIsNotSelected().performClick()
        assertEquals(1, chosen)
        segment("Notes").assertIsSelected()
        segment("Cards").assertIsNotSelected()
    }

    // with native graphics nothing takes the focus here
    @GraphicsMode(GraphicsMode.Mode.LEGACY)
    @Test
    fun `the arrow keys go from one to the next`() {
        compose.setContent { AnkiDroidPreview { Segments("Show", listOf("Cards", "Notes"), chosen, { chosen = it }) } }
        segment("Cards").requestFocus()
        segment("Cards").performKeyInput { pressKey(Key.DirectionRight) }
        segment("Notes").assertIsFocused().performKeyInput { pressKey(Key.Enter) }
        assertEquals(1, chosen)
    }

    @Test
    fun `all are equally wide and fill the width they are given`() {
        compose.setContent {
            AnkiDroidPreview {
                Box(Modifier.width(302.dp)) {
                    Segments("Side", listOf("Front", "Back", "A"), chosen, { chosen = it }, Modifier.fillMaxWidth(), role = Role.Tab)
                }
            }
        }
        for (name in listOf("Front", "Back", "A")) segment(name).assertWidthIsEqualTo((298f / 3).dp)
        segment("Front").assert(expectValue(SemanticsProperties.Role, Role.Tab))
    }

    @Test
    fun `in a row that scrolls each is as wide as its name`() {
        compose.setContent {
            AnkiDroidPreview {
                Row(Modifier.horizontalScroll(rememberScrollState())) {
                    Segments("Show", listOf("Cards", "A"), 0, {}, size = SegmentsSize.Compact)
                }
            }
        }
        val cards = segment("Cards").getUnclippedBoundsInRoot().width
        assert(segment("A").getUnclippedBoundsInRoot().width < cards)
    }

    @Test
    fun `names that do not fit are chosen in a sheet`() {
        val names = listOf("Everything since the beginning", "The last twelve months")
        compose.setContent {
            AnkiDroidPreview { Column(Modifier.width(300.dp)) { Segments("Period", names, chosen, { chosen = it }) } }
        }
        compose
            .onNodeWithContentDescription("Period")
            .assertHeightIsEqualTo(56.dp)
            .assert(expectValue(SemanticsProperties.StateDescription, names[0]))
            .performClick()
        compose.onNodeWithText(names[1]).performClick()
        assertEquals(1, chosen)
        compose.onNodeWithContentDescription("Period").assert(expectValue(SemanticsProperties.StateDescription, names[1]))
    }

    @Test
    fun `a choice that does not apply now cannot be made`() {
        var enabled by mutableStateOf(false)
        compose.setContent { AnkiDroidPreview { Segments("Show", listOf("Cards", "Notes"), 0, {}, enabled = enabled) } }
        segment("Notes").assertIsNotEnabled()
    }
}
