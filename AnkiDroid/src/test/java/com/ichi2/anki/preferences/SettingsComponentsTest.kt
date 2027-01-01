// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.preferences

import android.os.Build
import androidx.compose.foundation.interaction.FocusInteraction
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher.Companion.expectValue
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import com.ichi2.anki.EmptyApplicationCategory
import com.ichi2.compose.ui.preview.AnkiDroidPreview
import com.ichi2.compose.ui.segment
import com.ichi2.testutils.EmptyApplication
import com.ichi2.testutils.setSystemAnimationsEnabled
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
    private var softSlate = Color.Unspecified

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

    /** Shows a page where a search led to "Import" */
    private fun showSearchTarget() =
        compose.setContent {
            AnkiDroidPreview {
                surface = MaterialTheme.colorScheme.surfaceContainerLow
                softSlate = MaterialTheme.colorScheme.secondaryContainer
                SettingsPage("Settings", onBack = null) {
                    for (title in listOf("Sync", "Import")) {
                        SettingsSearchTarget(title == "Import") { modifier, highlighted ->
                            SegmentedRow(
                                AnnotatedString(title),
                                {},
                                isFirst = title == "Sync",
                                isLast = title == "Import",
                                modifier.testTag(title),
                                highlighted = highlighted,
                            )
                        }
                    }
                }
            }
        }

    /** The colour of a row, away from its text and its corners */
    private fun fillOf(title: String): Int {
        val row = compose.onNodeWithTag(title).captureToImage().toPixelMap()
        return row[row.width * 3 / 4, row.height / 2].toArgb()
    }

    @Test
    fun `the row a search led to is filled long enough to be found`() {
        compose.mainClock.autoAdvance = false
        showSearchTarget()

        compose.mainClock.advanceTimeBy(400)
        assertEquals(softSlate.toArgb(), fillOf("Import"))
        assertEquals(surface.toArgb(), fillOf("Sync"))
        compose.mainClock.advanceTimeBy(800)
        assertEquals(softSlate.toArgb(), fillOf("Import"), "still there after a second")
        compose.mainClock.advanceTimeBy(1_200)
        assertEquals(surface.toArgb(), fillOf("Import"), "gone after two and a half")
    }

    @Test
    fun `without animations the row a search led to stays filled until the first touch`() {
        setSystemAnimationsEnabled(false)
        showSearchTarget()

        compose.mainClock.advanceTimeBy(10_000)
        assertEquals(softSlate.toArgb(), fillOf("Import"))

        compose.onNodeWithText("Settings").performTouchInput { click() }
        assertEquals(surface.toArgb(), fillOf("Import"))
    }

    @Test
    fun `the keyboard's ring is inside the row's own corners`() {
        val interactions = MutableInteractionSource()
        var accent = Color.Unspecified
        compose.setContent {
            AnkiDroidPreview {
                accent = MaterialTheme.colorScheme.primary
                surface = MaterialTheme.colorScheme.surfaceContainerLow
                Box(
                    Modifier
                        .testTag("row")
                        .segment(isFirst = true, isLast = true, interactions = interactions)
                        .height(56.dp),
                )
            }
        }
        val pixels = {
            val row = compose.onNodeWithTag("row").captureToImage().toPixelMap()
            val middle = row.width / 2
            // the density is 2
            listOf(row[middle, 0], row[middle, 3], row[middle, 5], row[middle, row.height - 1]).map { it.toArgb() } to row[0, 0].toArgb()
        }
        val (edges, corner) = pixels()
        assertEquals(List(4) { surface.toArgb() }, edges)

        compose.runOnIdle { interactions.tryEmit(FocusInteraction.Focus()) }
        val (focusedEdges, focusedCorner) = pixels()
        assertEquals(listOf(accent, accent, surface, accent).map { it.toArgb() }, focusedEdges)
        assertEquals(corner, focusedCorner, "nothing is drawn outside the corner")
    }

    @Test
    fun `a short value stands at the end of its row and a long one under the title`() {
        val short = "Automatic"
        val long = "Every day at four in the morning, when nobody studies"
        showGroup({ listOf(short, long) }) { value, isFirst, isLast ->
            SegmentedRow("Start of the next day", {}, isFirst, isLast, value = value)
        }

        val titles = compose.onAllNodesWithText("Start of the next day", useUnmergedTree = true)
        val shortTitle = titles[0].getUnclippedBoundsInRoot()
        val shortValue = compose.onNodeWithText(short, useUnmergedTree = true).getUnclippedBoundsInRoot()
        assertTrue(shortValue.left > shortTitle.right, "$shortValue is beside $shortTitle")
        assertEquals(shortTitle.top + shortTitle.height / 2, shortValue.top + shortValue.height / 2)

        val longTitle = titles[1].getUnclippedBoundsInRoot()
        val longValue = compose.onNodeWithText(long, useUnmergedTree = true).getUnclippedBoundsInRoot()
        assertEquals(longTitle.bottom, longValue.top)
        assertEquals(shortTitle.height, longTitle.height, "the title keeps to its line")
    }

    @Test
    fun `at large text sizes every value stands under its title`() {
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(2f, fontScale = 2f)) {
                AnkiDroidPreview { SegmentedRow("Theme", {}, isFirst = true, isLast = true, value = "Dark") }
            }
        }

        val title = compose.onNodeWithText("Theme", useUnmergedTree = true).getUnclippedBoundsInRoot()
        val value = compose.onNodeWithText("Dark", useUnmergedTree = true).getUnclippedBoundsInRoot()
        assertEquals(title.bottom, value.top)
    }

    @Test
    fun `at large text sizes a value stands between its title and the explanation`() {
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(2f, fontScale = 2f)) {
                AnkiDroidPreview { SegmentedRow("Model", {}, isFirst = true, isLast = true, summary = "A 430 KB file", value = "Small") }
            }
        }

        val (title, value, summary) =
            listOf("Model", "Small", "A 430 KB file").map {
                compose.onNodeWithText(it, useUnmergedTree = true).getUnclippedBoundsInRoot()
            }
        assertEquals(title.bottom, value.top)
        assertEquals(value.bottom, summary.top)
    }

    @Test
    fun `a row that deletes something is in the error colour while it can`() {
        var error = Color.Unspecified
        compose.setContent {
            AnkiDroidPreview {
                error = MaterialTheme.colorScheme.error
                Column {
                    SegmentedRow("Delete collection", {}, isFirst = true, isLast = false, destructive = true)
                    SegmentedRow("Delete backups", {}, isFirst = false, isLast = true, destructive = true, enabled = false)
                    SegmentedRow("Off", {}, isFirst = false, isLast = true, enabled = false)
                }
            }
        }

        assertEquals(
            error,
            compose
                .onNodeWithText("Delete collection")
                .textLayout()
                .layoutInput.style.color,
        )
        assertEquals(
            compose
                .onNodeWithText("Off")
                .textLayout()
                .layoutInput.style.color,
            compose
                .onNodeWithText("Delete backups")
                .textLayout()
                .layoutInput.style.color,
        )
    }

    @Test
    fun `a long screen title ends after two lines and is still spoken in full`() {
        val title = "Manage the Note Types of this collection and everything else that has a very long name ".repeat(3).trim()
        compose.setContent { AnkiDroidPreview { ScreenTitleBar(title, onBack = {}) } }

        val heading = compose.onNodeWithText(title).assertIsDisplayed().assert(isHeading())
        val layout = heading.textLayout()
        assertEquals(2, layout.lineCount)
        assertTrue(layout.isLineEllipsized(1))
    }

    private fun SemanticsNodeInteraction.textLayout(): TextLayoutResult {
        val layouts = mutableListOf<TextLayoutResult>()
        fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action!!(layouts)
        return layouts.first()
    }
}
