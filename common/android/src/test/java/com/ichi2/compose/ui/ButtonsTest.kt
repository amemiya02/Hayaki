// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.compose.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTouchHeightIsEqualTo
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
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
@Config(sdk = [36], qualifiers = "w1280dp-h800dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ButtonsTest {
    @get:Rule
    val compose = createComposeRule()

    private var clicks = 0

    @Test
    fun `a small button is 40dp high in a target of 48dp`() {
        compose.setContent {
            AnkiDroidPreview {
                Column {
                    PrimaryButton("Primary", {})
                    TonalButton("Tonal", {})
                    DestructiveButton("Destructive", {})
                    TextAction("Text", {})
                    PrimaryButton("Large", {}, size = ButtonSize.Large)
                }
            }
        }
        for (label in listOf("Primary", "Tonal", "Destructive", "Text")) {
            compose.onNodeWithText(label).assertHeightIsEqualTo(40.dp).assertTouchHeightIsEqualTo(48.dp)
        }
        compose.onNodeWithText("Large").assertHeightIsEqualTo(56.dp)
    }

    @Test
    fun `while its work runs a button keeps its width and its name, and does not start it again`() {
        var busy by mutableStateOf(false)
        compose.setContent { AnkiDroidPreview { PrimaryButton("Save", { clicks++ }, busy = busy) } }
        val before = compose.onNodeWithText("Save").getUnclippedBoundsInRoot()

        busy = true
        compose.onNodeWithText("Save").performClick()
        assertEquals(before, compose.onNodeWithText("Save").getUnclippedBoundsInRoot())
        assertEquals(0, clicks)
    }

    @Test
    fun `a docked action is 64dp high, and no wider than 640dp`() {
        compose.setContent { AnkiDroidPreview { DockedAction("Study", { clicks++ }, insets = WindowInsets(0, 0, 0, 0)) } }
        val bounds = compose.onNodeWithText("Study").assertHeightIsEqualTo(64.dp).getUnclippedBoundsInRoot()

        assertEquals(640.dp, bounds.width)
        assertEquals(12.dp, bounds.top)
        compose.onNodeWithText("Study").performClick()
        assertEquals(1, clicks)
    }

    @Test
    fun `a disabled button does nothing`() {
        compose.setContent { AnkiDroidPreview { PrimaryButton("Save", { clicks++ }, enabled = false) } }
        compose.onNodeWithText("Save").assertIsNotEnabled().performClick()
        assertEquals(0, clicks)
    }
}
