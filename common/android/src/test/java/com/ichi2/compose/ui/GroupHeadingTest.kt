// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.compose.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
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
class GroupHeadingTest {
    @get:Rule
    val compose = createComposeRule()

    private fun show(trailing: (@Composable () -> Unit)?) =
        compose.setContent {
            AnkiDroidPreview {
                Column {
                    Box(Modifier.testTag("before").fillMaxWidth().height(10.dp))
                    GroupHeading("Reviewing", trailing = trailing)
                    Box(Modifier.testTag("rows").fillMaxWidth().height(56.dp))
                }
            }
        }

    @Test
    fun `it is a heading on the line of the rows' text, nearer to them than to the group before`() {
        show(trailing = null)

        val text = compose.onNodeWithText("Reviewing").assert(isHeading()).getUnclippedBoundsInRoot()
        assertEquals(16.dp, text.left)
        assertEquals(24.dp, text.top - compose.onNodeWithTag("before").getUnclippedBoundsInRoot().bottom)
        assertEquals(8.dp, compose.onNodeWithTag("rows").getUnclippedBoundsInRoot().top - text.bottom)
    }

    @Test
    fun `a button at its end is as tall as a finger needs and moves nothing`() {
        show(trailing = { Box(Modifier.testTag("button").size(80.dp, 48.dp)) })

        val text = compose.onNodeWithText("Reviewing").getUnclippedBoundsInRoot()
        val button = compose.onNodeWithTag("button").getUnclippedBoundsInRoot()
        assertEquals(24.dp, text.top - compose.onNodeWithTag("before").getUnclippedBoundsInRoot().bottom)
        assertEquals(8.dp, compose.onNodeWithTag("rows").getUnclippedBoundsInRoot().top - text.bottom)
        assertEquals((text.top + text.bottom) / 2, (button.top + button.bottom) / 2)
        // a text button's own 12dp end on the line of the rows' text
        assertEquals(411.dp - 4.dp, button.right)
    }
}
