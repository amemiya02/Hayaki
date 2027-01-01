// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.compose.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import com.ichi2.anki.common.android.R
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
class PageHeadTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `a page that speaks begins at the start, with its parts in one rhythm`() {
        compose.setContent {
            AnkiDroidPreview {
                PageHead(
                    R.drawable.symbol_search,
                    "No cards",
                    lines = listOf("Nothing matches this search.", "Change it, or show every card."),
                ) { Box(Modifier.testTag("button").size(120.dp, 40.dp)) }
            }
        }

        val title = compose.onNodeWithText("No cards").assert(isHeading()).getUnclippedBoundsInRoot()
        val first = compose.onNodeWithText("Nothing matches this search.").getUnclippedBoundsInRoot()
        val second = compose.onNodeWithText("Change it, or show every card.").getUnclippedBoundsInRoot()
        val button = compose.onNodeWithTag("button").getUnclippedBoundsInRoot()
        assertEquals(List(4) { 0.dp }, listOf(title, first, second, button).map { it.left })
        // 24 above the disc of 48, and 16 below it
        assertEquals(88.dp, title.top)
        assertEquals(listOf(8.dp, 0.dp, 24.dp), listOf(first.top - title.bottom, second.top - first.bottom, button.top - second.bottom))
    }
}
