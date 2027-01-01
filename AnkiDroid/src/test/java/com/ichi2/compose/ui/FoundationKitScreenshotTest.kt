// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.compose.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.FocusInteraction
import androidx.compose.foundation.interaction.Interaction
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import com.ichi2.anki.CheckAccessibility
import com.ichi2.anki.ComposeScreenshotTest
import com.ichi2.anki.FontSizeConfig.PERCENT_200
import com.ichi2.anki.IncludeFontSizes
import com.ichi2.anki.IncludeLanguages
import com.ichi2.anki.LanguageConfig.JAPANESE
import com.ichi2.anki.LanguageConfig.SIMPLIFIED_CHINESE
import com.ichi2.anki.R
import com.ichi2.anki.preferences.SegmentedGroup
import com.ichi2.anki.preferences.SegmentedRow
import com.ichi2.anki.preferences.SegmentedSwitchRow
import com.ichi2.anki.preferences.SettingsChevron
import com.ichi2.anki.preferences.segment
import com.ichi2.compose.theme.foundation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import org.junit.Test
import com.ichi2.anki.common.android.R as CommonR

/**
 * The kit: every shared part of the interface in each of its states. The place to look first for a part that exists, and
 * to add one that is missing.
 *
 * ```sh
 * ./gradlew :AnkiDroid:recordRoborazziPlayDebug -Pscreenshot -Ptheme=light,dark,black --tests '*FoundationKitScreenshotTest'
 * ```
 */
@CheckAccessibility
@IncludeLanguages(SIMPLIFIED_CHINESE, JAPANESE)
@IncludeFontSizes(PERCENT_200)
class FoundationKitScreenshotTest : ComposeScreenshotTest() {
    private fun kit(
        name: String,
        content: @Composable ColumnScope.() -> Unit,
    ) = capture("kit_$name") {
        Column(
            Modifier.background(MaterialTheme.foundation.colors.background).fillMaxWidth().padding(16.dp),
            content = content,
        )
    }

    @Test
    fun rows() =
        kit("rows") {
            GroupHeading(stringResource(R.string.settings_studying), above = 0.dp)
            SegmentedGroup {
                row { isFirst, isLast ->
                    Row(isFirst, isLast, trailing = { SettingsChevron() })
                }
                row { isFirst, isLast ->
                    Row(isFirst, isLast, selected = true)
                }
                row { isFirst, isLast ->
                    Row(isFirst, isLast, highlighted = true)
                }
                row { isFirst, isLast ->
                    Row(isFirst, isLast, enabled = false)
                }
                row { isFirst, isLast ->
                    Row(isFirst, isLast, destructive = true)
                }
                row { isFirst, isLast ->
                    SegmentedSwitchRow(stringResource(R.string.settings_appearance), true, {}, isFirst, isLast)
                }
                row { isFirst, isLast ->
                    Text(
                        stringResource(R.string.settings_appearance),
                        Modifier.segment(isFirst, isLast, interactions = Focused).padding(16.dp),
                        style = MaterialTheme.foundation.type.rowTitle,
                        color = MaterialTheme.foundation.colors.onBackground,
                    )
                }
            }
        }

    @Test
    fun page_head() =
        kit("page_head") {
            PageHead(
                CommonR.drawable.symbol_search,
                stringResource(R.string.settings_appearance),
                lines = listOf(stringResource(R.string.settings_theme_note)),
            )
            Column(Modifier.padding(top = 32.dp)) {
                Placeholder(160.dp, 16.dp)
                Placeholder(96.dp, 12.dp, Modifier.padding(top = 8.dp))
            }
        }

    @Composable
    private fun Row(
        isFirst: Boolean,
        isLast: Boolean,
        enabled: Boolean = true,
        highlighted: Boolean = false,
        selected: Boolean = false,
        destructive: Boolean = false,
        trailing: @Composable (() -> Unit)? = null,
    ) = SegmentedRow(
        AnnotatedString(stringResource(R.string.settings_appearance)),
        {},
        isFirst,
        isLast,
        icon = R.drawable.symbol_palette,
        enabled = enabled,
        highlighted = highlighted,
        selected = selected,
        destructive = destructive,
        trailing = trailing,
    )

    /** Where the keyboard is */
    private object Focused : InteractionSource {
        override val interactions: Flow<Interaction> = flowOf(FocusInteraction.Focus())
    }
}
