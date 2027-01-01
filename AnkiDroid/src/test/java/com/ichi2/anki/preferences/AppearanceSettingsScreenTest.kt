// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.preferences

import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ichi2.anki.R
import com.ichi2.anki.RobolectricTest
import com.ichi2.anki.settings.enums.NightTheme
import com.ichi2.compose.theme.AnkiDroidTheme
import com.ichi2.themes.HayakiTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.test.assertEquals

@RunWith(AndroidJUnit4::class)
class AppearanceSettingsScreenTest : RobolectricTest() {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `theme grid shows all ten themes inline with radio semantics and item index`() {
        var chosen: HayakiTheme? = null
        compose.setContent {
            AnkiDroidTheme {
                AppearanceSettingsScreen(
                    state = AppearanceSettingsState(AppearanceMode.SYSTEM, NightTheme.DARK, HayakiTheme.SAKURA, hasBackground = false),
                    searchTarget = null,
                    onBack = {},
                    onAppearanceChange = {},
                    onThemeChange = { chosen = it },
                    onNightThemeChange = {},
                    onChooseBackground = {},
                    onRemoveBackground = {},
                )
            }
        }

        HayakiTheme.entries.forEachIndexed { index, theme ->
            val label = targetContext.getString(theme.label)
            val node = compose.onNode(hasText(label) and isSelectable())
            node.assertIsDisplayed()
            node.assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton))
            node.assert(
                SemanticsMatcher("collection item index $index of ${HayakiTheme.entries.size}") { semantics ->
                    semantics.config.getOrElseNullable(SemanticsProperties.CollectionItemInfo) { null }?.rowIndex == index
                },
            )
        }

        val sakura = compose.onNode(hasText(targetContext.getString(HayakiTheme.SAKURA.label)) and isSelectable())
        sakura.assertIsSelected()

        compose.onNode(hasText(targetContext.getString(HayakiTheme.MATCHA.label)) and isSelectable()).performClick()
        assertEquals(HayakiTheme.MATCHA, chosen)
    }

    @Test
    fun `night theme segments are disabled when appearance is not Follow system`() {
        compose.setContent {
            AnkiDroidTheme {
                AppearanceSettingsScreen(
                    state = AppearanceSettingsState(AppearanceMode.LIGHT, NightTheme.DARK, HayakiTheme.HAYAKI, hasBackground = false),
                    searchTarget = null,
                    onBack = {},
                    onAppearanceChange = {},
                    onThemeChange = {},
                    onNightThemeChange = {},
                    onChooseBackground = {},
                    onRemoveBackground = {},
                )
            }
        }

        compose.onNode(hasText(targetContext.getString(R.string.settings_theme_light)) and isSelectable()).assertIsSelected()
        // Second "Dark" and "Black" selectable nodes belong to the NightTheme Segments row.
        compose.onAllNodesWithText(targetContext.getString(R.string.settings_theme_dark))[1].performScrollTo().assertIsNotEnabled()
        compose.onAllNodesWithText(targetContext.getString(R.string.settings_theme_black))[1].performScrollTo().assertIsNotEnabled()
    }

    @Test
    fun `night theme segments are enabled when appearance follows system`() {
        var chosenNight: NightTheme? = null
        compose.setContent {
            AnkiDroidTheme {
                AppearanceSettingsScreen(
                    state = AppearanceSettingsState(AppearanceMode.SYSTEM, NightTheme.DARK, HayakiTheme.HAYAKI, hasBackground = false),
                    searchTarget = null,
                    onBack = {},
                    onAppearanceChange = {},
                    onThemeChange = {},
                    onNightThemeChange = { chosenNight = it },
                    onChooseBackground = {},
                    onRemoveBackground = {},
                )
            }
        }

        val blackSegment = compose.onAllNodesWithText(targetContext.getString(R.string.settings_theme_black))[1]
        blackSegment.performScrollTo().assertIsEnabled().performClick()
        assertEquals(NightTheme.BLACK, chosenNight)
    }
}
