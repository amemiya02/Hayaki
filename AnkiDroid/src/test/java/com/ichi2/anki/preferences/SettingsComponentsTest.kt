// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.preferences

import android.os.Build
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher.Companion.expectValue
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import com.ichi2.anki.EmptyApplicationCategory
import com.ichi2.compose.theme.foundation
import com.ichi2.compose.ui.preview.AnkiDroidPreview
import com.ichi2.testutils.EmptyApplication
import org.junit.Rule
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@RunWith(AndroidJUnit4::class)
@Category(EmptyApplicationCategory::class)
@Config(application = EmptyApplication::class, sdk = [36], qualifiers = "w411dp-h914dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@SdkSuppress(minSdkVersion = Build.VERSION_CODES.O)
class SettingsComponentsTest {
    @get:Rule
    val compose = createComposeRule()

    private var surface = Color.Unspecified
    private var emphasis = Color.Unspecified

    /** Shows a group with a row for each of the [titles] */
    private fun showGroup(
        titles: () -> List<String>,
        row: @Composable (title: String, isFirst: Boolean, isLast: Boolean) -> Unit =
            { title, isFirst, isLast ->
                SegmentedRow(AnnotatedString(title), {}, isFirst, isLast, Modifier.testTag(title))
            },
    ) = compose.setContent {
        AnkiDroidPreview {
            surface = MaterialTheme.colorScheme.surfaceContainerLow
            emphasis = MaterialTheme.foundation.colors.emphasis
            SegmentedGroup(Modifier.width(300.dp)) {
                for (title in titles()) row(key = title) { isFirst, isLast -> row(title, isFirst, isLast) }
            }
        }
    }

    /** Whether the row [title] has the group's large corners at its top and at its bottom */
    private fun largeCorners(title: String): Pair<Boolean, Boolean> {
        val row = compose.onNodeWithTag(title).captureToImage().toPixelMap()
        // 3dp from both edges is inside a 4dp corner and outside a 20dp one
        val inset = 6
        val gap = if (row[row.width / 2, row.height - 1].toArgb() == surface.toArgb()) 0 else 4
        val cut = { y: Int ->
            val left = row[inset, y].toArgb() != surface.toArgb()
            assertEquals(left, row[row.width - 1 - inset, y].toArgb() != surface.toArgb(), "both sides of $title")
            left
        }
        return cut(inset) to cut(row.height - 1 - gap - inset)
    }

    @Test
    fun `a single row has the group's corners all round`() {
        showGroup({ listOf("Sync") })
        assertEquals(true to true, largeCorners("Sync"))
    }

    @Test
    fun `the first and the last row have the group's corners`() {
        showGroup({ listOf("Sync", "Import") })
        assertEquals(true to false, largeCorners("Sync"))
        assertEquals(false to true, largeCorners("Import"))
    }

    @Test
    fun `rows between others have small corners, also after the last one goes`() {
        var titles by mutableStateOf(listOf("Sync", "Import", "Export", "Backups"))
        showGroup({ titles })
        assertEquals(
            listOf(true to false, false to false, false to false, false to true),
            titles.map(::largeCorners),
        )

        titles = titles.dropLast(1)
        compose.waitForIdle()
        assertEquals(listOf(true to false, false to false, false to true), titles.map(::largeCorners))
    }

    @Test
    fun `a row keeps its state when the row above it goes`() {
        var titles by mutableStateOf(listOf("Sync", "Import"))
        showGroup({ titles }) { title, _, _ ->
            val created = remember { title }
            Text("$title, created as $created")
        }

        titles = listOf("Import")
        compose.waitForIdle()

        compose.onNodeWithText("Import, created as Import").assertIsDisplayed()
    }

    @Test
    fun `a row can be disabled, or only tell something`() {
        var clicks = 0
        compose.setContent {
            AnkiDroidPreview {
                Column {
                    SegmentedRow(AnnotatedString("Open"), { clicks++ }, isFirst = true, isLast = false)
                    SegmentedRow(AnnotatedString("Off"), { clicks++ }, isFirst = false, isLast = false, enabled = false)
                    SegmentedRow(AnnotatedString("Version"), null, isFirst = false, isLast = true)
                }
            }
        }

        compose.onNodeWithText("Open").assert(expectValue(SemanticsProperties.Role, Role.Button)).performClick()
        compose.onNodeWithText("Off").assertIsNotEnabled().performClick()
        compose.onNodeWithText("Version").assertHasNoClickAction()
        assertEquals(1, clicks)
    }

    @Test
    fun `a highlighted row has an outline in the accent`() {
        showGroup({ listOf("Sync", "Import") }) { title, isFirst, isLast ->
            SegmentedRow(AnnotatedString(title), {}, isFirst, isLast, Modifier.testTag(title), highlighted = title == "Import")
        }

        val outline =
            listOf("Sync", "Import").map { title ->
                val row = compose.onNodeWithTag(title).captureToImage().toPixelMap()
                row[row.width / 2, 0].toArgb()
            }
        assertEquals(listOf(surface.toArgb(), emphasis.toArgb()), outline)
    }

    @Test
    fun `a long screen title ends after two lines and is still spoken in full`() {
        val title = "Manage the Note Types of this collection and everything else that has a very long name ".repeat(3).trim()
        compose.setContent { AnkiDroidPreview { ScreenTitleBar(title, onBack = {}) } }

        val heading = compose.onNodeWithText(title).assertIsDisplayed().assert(isHeading())
        val getLayout = heading.fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult]
        val layouts = mutableListOf<TextLayoutResult>()
        getLayout.action!!(layouts)
        assertEquals(2, layouts.single().lineCount)
        assertTrue(layouts.single().isLineEllipsized(1))
    }
}
