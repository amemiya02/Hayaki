// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.widget.deckpicker

import android.content.Intent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import com.ichi2.anki.CheckAccessibility
import com.ichi2.anki.FontSizeConfig.PERCENT_200
import com.ichi2.anki.IncludeFontSizes
import com.ichi2.anki.IncludeLanguages
import com.ichi2.anki.LanguageConfig.ARABIC
import com.ichi2.anki.LanguageConfig.JAPANESE
import com.ichi2.anki.LanguageConfig.SIMPLIFIED_CHINESE
import com.ichi2.anki.ScreenshotTest
import com.ichi2.widget.AppWidgetId
import com.ichi2.widget.AppWidgetId.Companion.updateWidget
import com.ichi2.widget.deckpicker.DeckPickerWidgetConfig
import com.ichi2.widget.deckpicker.DeckPickerWidgetPreferences
import org.junit.Rule
import org.junit.Test

@CheckAccessibility
@IncludeLanguages(SIMPLIFIED_CHINESE, JAPANESE, ARABIC)
@IncludeFontSizes(PERCENT_200)
class DeckPickerWidgetSetupScreenshotTest : ScreenshotTest() {
    @get:Rule val compose = createEmptyComposeRule()

    @Test
    fun configuredDecks() {
        val first = addDeck("日本語").also { addNoteToDeck(it, count = 4) }
        val second = addDeck("中文").also { addNoteToDeck(it, count = 2) }
        val widget = AppWidgetId(47)
        DeckPickerWidgetPreferences(targetContext).saveSelectedDecks(widget, listOf(first.toString(), second.toString()))
        startActivityNormallyOpenCollectionWithIntent(
            DeckPickerWidgetConfig::class.java,
            Intent(targetContext, DeckPickerWidgetConfig::class.java).updateWidget(widget),
        )
        advanceRobolectricLooperUntil {
            runCatching { compose.onNodeWithText("日本語").assertIsDisplayed() }.isSuccess
        }
        captureScreen("selected_decks")
    }
}
