// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.compose.ui

import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher.Companion.expectValue
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEqualTo
import androidx.compose.ui.test.assertRangeInfoEquals
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.unit.dp
import com.ichi2.compose.ui.preview.AnkiDroidPreview
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.roundToInt
import kotlin.test.assertEquals

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h914dp-xhdpi")
class HayakiSliderTest {
    @get:Rule
    val compose = createComposeRule()

    private var value by mutableFloatStateOf(50f)
    private val stored = mutableListOf<Int>()
    private val slider get() = compose.onNodeWithContentDescription("Opacity")

    private fun show() =
        compose.setContent {
            AnkiDroidPreview {
                LabelledSlider(
                    label = "Opacity",
                    value = value,
                    valueLabel = "${value.roundToInt()}%",
                    onValueChange = { value = it },
                    modifier = Modifier.width(300.dp),
                    valueRange = 0f..100f,
                    steps = 9,
                    onValueChangeFinished = { stored += value.roundToInt() },
                )
            }
        }

    @Test
    fun `its value is written beside what it sets, and read out`() {
        show()
        slider.assertRangeInfoEquals(ProgressBarRangeInfo(50f, 0f..100f, steps = 9))
        // in the middle of its 48dp
        val handle = slider.getUnclippedBoundsInRoot()
        val title = compose.onNodeWithText("Opacity").getUnclippedBoundsInRoot()
        ((handle.top + handle.bottom) / 2 - title.bottom).assertIsEqualTo(24.dp, "below the title", tolerance = 1.dp)
        compose.onNodeWithText("50%").assertIsDisplayed()

        slider.performSemanticsAction(SemanticsActions.SetProgress) { set -> set(70f) }
        compose.onNodeWithText("70%").assertIsDisplayed()
        slider.assert(expectValue(SemanticsProperties.StateDescription, "70%"))
    }

    @Test
    fun `the arrow keys change it by one step`() {
        show()
        slider.requestFocus()
        slider.performKeyInput { pressKey(Key.DirectionRight) }
        assertEquals(60, value.roundToInt())
        slider.performKeyInput { pressKey(Key.DirectionLeft) }
        assertEquals(50, value.roundToInt())
    }

    @Test
    fun `it is stored when the finger leaves, not before`() {
        show()
        slider.performTouchInput {
            down(center)
            moveBy(Offset(width * 0.2f, 0f))
        }
        compose.onNodeWithText("70%").assertIsDisplayed()
        assertEquals(emptyList(), stored)
        slider.performTouchInput { up() }
        compose.waitForIdle()
        assertEquals(listOf(70), stored)
    }
}
