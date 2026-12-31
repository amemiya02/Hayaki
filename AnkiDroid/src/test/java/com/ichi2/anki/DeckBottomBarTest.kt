// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.google.testing.junit.testparameterinjector.TestParameter
import com.ichi2.anki.BottomNavController.NavigationItem
import com.ichi2.testutils.ext.reopenWithLanguage
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestParameterInjector
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.GraphicsMode
import kotlin.test.assertEquals

@RunWith(RobolectricTestParameterInjector::class)
class DeckBottomBarTest : RobolectricTest() {
    @get:Rule
    val composeRule = createComposeRule()

    /** The languages of [LanguageConfig], and two in which a label is wider than its tab from 130% text on */
    private val languages = LanguageConfig.entries.map { it.option } + listOf("es-ES", "da")

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `on a phone each label is whole, on one line and as large as the others`(
        @TestParameter(
            "w320dp-h640dp-xhdpi",
            "w320dp-h640dp-420dpi",
            "w320dp-h640dp-440dpi",
            "w320dp-h640dp-xxhdpi",
            "w320dp-h640dp-560dpi",
            "w360dp-h800dp-xxhdpi",
            "w393dp-h852dp-440dpi",
            "w411dp-h914dp-420dpi",
        ) screen: String,
        @TestParameter("1.0", "1.15", "1.3", "1.5", "1.75", "1.8", "2.0") fontScale: Float,
    ) {
        RuntimeEnvironment.setQualifiers(screen)
        RuntimeEnvironment.setFontScale(fontScale)
        val density = Density(targetContext)
        val fullSize = with(density) { LABEL_SIZE.toPx() }
        val smallest = with(density) { 10.dp.toPx() }
        var language by mutableStateOf("")
        lateinit var bar: DeckBottomBar
        composeRule.setContent {
            key(language) {
                AndroidView(factory = { DeckBottomBar(it).also { view -> bar = view } }, Modifier.fillMaxWidth().testTag("bar"))
            }
        }

        val problems =
            languages.flatMap { tag ->
                runBlocking { col.reopenWithLanguage(tag) }
                composeRule.runOnIdle { language = tag }
                composeRule.waitForIdle()
                // the marks above and below Arabic letters make its line a little taller
                if (fontScale == 1f && tag != LanguageConfig.ARABIC.option) composeRule.onNodeWithTag("bar").assertHeightIsEqualTo(80.dp)

                // the label of the current tab is bold
                val shown =
                    NavigationItem.entries.flatMap { current ->
                        composeRule.runOnIdle { bar.selectedTab = current }
                        composeRule.waitForIdle()
                        NavigationItem.entries.map { layoutOf(it.title(targetContext)) }
                    }
                val cut = shown.filter { it.lineCount > 1 || it.multiParagraph.maxIntrinsicWidth > it.size.width }
                val sizes = shown.map { it.layoutInput.style.fontSize }.distinct().map { with(density) { it.toPx() } }
                val filled = shown.maxOf { it.multiParagraph.maxIntrinsicWidth / it.layoutInput.constraints.maxWidth }
                cut.map { "$tag: ${it.layoutInput.text} is cut" }.distinct() +
                    listOfNotNull(
                        "$tag: several sizes $sizes".takeIf { sizes.size > 1 },
                        "$tag: unreadable at ${sizes.min()} pixels".takeIf { sizes.min() < smallest - 0.1f },
                        "$tag: smaller than it has to be, fills $filled".takeIf { sizes.max() < fullSize - 0.1f && filled < 0.95f },
                    )
            }
        assertEquals(emptyList(), problems)
    }

    private fun layoutOf(label: String): TextLayoutResult {
        val results = mutableListOf<TextLayoutResult>()
        composeRule
            .onNodeWithText(label, useUnmergedTree = true)
            .fetchSemanticsNode()
            .config[SemanticsActions.GetTextLayoutResult]
            .action
            ?.invoke(results)
        return results.single()
    }

    private companion object {
        /** The size of the labels at 100% text, in the Foundation */
        val LABEL_SIZE = 12.sp
    }
}
