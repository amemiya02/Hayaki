// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.compose.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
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
class PlaceholderTest {
    @get:Rule
    val compose = createComposeRule()

    private var value by mutableStateOf<String?>(null)

    private fun show() {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            AnkiDroidPreview {
                Loaded(value, placeholder = { Placeholder(120.dp, 16.dp, Modifier.testTag("bar")) }, Modifier.testTag("room")) {
                    Box(Modifier.testTag("value").size(120.dp, 16.dp))
                }
            }
        }
        compose.mainClock.advanceTimeByFrame()
    }

    @Test
    fun `what is there quickly never shows a bar`() {
        show()
        compose.mainClock.advanceTimeBy(100)
        compose.onNodeWithTag("bar").assertDoesNotExist()

        value = "24"
        compose.mainClock.advanceTimeBy(300)
        compose.onNodeWithTag("bar").assertDoesNotExist()
        compose.onNodeWithTag("value").assertIsDisplayed()
    }

    @Test
    fun `what takes longer shows a bar, and comes in its place`() {
        show()
        compose.mainClock.advanceTimeBy(250)
        val bar = compose.onNodeWithTag("bar").assertIsDisplayed().getUnclippedBoundsInRoot()

        value = "24"
        compose.waitForIdle()
        compose.mainClock.advanceTimeByFrame()
        compose.mainClock.advanceTimeByFrame()
        compose.onNodeWithTag("bar").assertDoesNotExist()
        assertEquals(bar, compose.onNodeWithTag("value").getUnclippedBoundsInRoot())
    }
}
