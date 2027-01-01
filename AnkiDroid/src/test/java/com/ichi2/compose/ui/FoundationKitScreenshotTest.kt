// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.compose.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.FocusInteraction
import androidx.compose.foundation.interaction.Interaction
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isPopup
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import com.ichi2.anki.CheckAccessibility
import com.ichi2.anki.CommonPlurals
import com.ichi2.anki.CommonString
import com.ichi2.anki.ComposeScreenshotTest
import com.ichi2.anki.Flag
import com.ichi2.anki.FontSizeConfig.PERCENT_200
import com.ichi2.anki.IncludeFontSizes
import com.ichi2.anki.IncludeLanguages
import com.ichi2.anki.LanguageConfig.JAPANESE
import com.ichi2.anki.LanguageConfig.SIMPLIFIED_CHINESE
import com.ichi2.anki.R
import com.ichi2.anki.browser.flag
import com.ichi2.anki.preferences.PrimaryAction
import com.ichi2.anki.preferences.ScreenTitleAction
import com.ichi2.anki.preferences.ScreenTitleBar
import com.ichi2.anki.preferences.SegmentedGroup
import com.ichi2.anki.preferences.SegmentedRow
import com.ichi2.anki.preferences.SegmentedSwitchRow
import com.ichi2.anki.preferences.SettingsChevron
import com.ichi2.compose.theme.foundation
import com.ichi2.compose.ui.dialogs.DialogAction
import com.ichi2.compose.ui.dialogs.DialogActionStyle
import com.ichi2.compose.ui.dialogs.DialogActions
import com.ichi2.compose.ui.sheets.Choice
import com.ichi2.compose.ui.sheets.ChoiceSheet
import com.ichi2.compose.ui.sheets.PickerItem
import com.ichi2.compose.ui.sheets.PickerSheet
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
    fun buttons() =
        kit("buttons") {
            val gap = Arrangement.spacedBy(8.dp)
            for (enabled in listOf(true, false)) {
                FlowRow(horizontalArrangement = gap) {
                    PrimaryButton(stringResource(CommonString.save), {}, enabled = enabled)
                    TonalButton(stringResource(CommonString.open_settings), {}, enabled = enabled)
                    TextAction(stringResource(CommonString.dialog_cancel), {}, enabled = enabled)
                    DestructiveButton(stringResource(CommonString.dialog_positive_delete), {}, enabled = enabled)
                    PrimaryButton(stringResource(CommonString.try_again), {}, icon = CommonR.drawable.symbol_add, enabled = enabled)
                    TonalButton(stringResource(CommonString.help), {}, icon = CommonR.drawable.symbol_help, enabled = enabled)
                }
            }
            FlowRow(horizontalArrangement = gap) {
                PrimaryButton(stringResource(CommonString.save), {}, busy = true)
                TonalButton(stringResource(CommonString.open_settings), {}, busy = true)
            }
            PrimaryButton(stringResource(CommonString.button_sync), {}, Modifier.fillMaxWidth(), size = ButtonSize.Large)
            DockedAction(stringResource(CommonString.show_answer), {})
        }

    @Test
    fun text_fields() =
        kit("text_fields") {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                val label = stringResource(CommonString.paper_dialog_deck_name)
                val text = stringResource(R.string.settings_appearance)
                val wide = Modifier.fillMaxWidth()
                val hint = stringResource(CommonString.paper_sync_address_hint)
                HayakiTextField("", {}, label, wide)
                HayakiTextField(text, {}, label, wide, supportingText = hint, counter = "3/50")
                HayakiTextField(text, {}, label, wide, error = stringResource(CommonString.error_name_exists))
                HayakiTextField(text, {}, label, wide, enabled = false)
                HayakiTextField("20", {}, label, wide, suffix = pluralStringResource(CommonPlurals.set_due_date_label_suffix, 20))
                HayakiTextField("$text\n$text", {}, label, wide, singleLine = false)
            }
        }

    @Test
    fun search_fields() =
        kit("search_fields") {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                SearchField("", {}, stringResource(R.string.settings_search))
                SearchField(stringResource(R.string.settings_appearance), {}, stringResource(R.string.settings_search), onBack = {})
            }
        }

    @Test
    fun segments_and_sliders() =
        kit("segments_and_sliders") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val title = stringResource(R.string.settings_appearance)
                val modes = listOf(stringResource(R.string.browse_mode_cards), stringResource(R.string.browse_mode_notes))
                Segments(title, modes, 0, {})
                Segments(title, modes, 1, {}, Modifier.fillMaxWidth())
                Segments(title, modes, 0, {}, size = SegmentsSize.Compact)
                Segments(title, modes, 1, {}, enabled = false)
                Segments(title, List(3) { stringResource(CommonString.paper_sync_address_hint) }, 1, {})
                val opacity = stringResource(CommonString.paper_picker_opacity)
                LabelledSlider(opacity, 0.4f, "40%", {})
                LabelledSlider(opacity, 30f, "30%", {}, valueRange = 0f..100f, steps = 9)
                LabelledSlider(opacity, 0.7f, "70%", {}, enabled = false)
            }
        }

    @Test
    fun top_bars() =
        kit("top_bars") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val title = stringResource(R.string.settings_appearance)
                val save = PrimaryAction(stringResource(CommonString.save)) {}
                val help: @Composable () -> Unit = { ScreenTitleAction(CommonR.drawable.symbol_help, stringResource(CommonString.help)) {} }
                ScreenTitleBar(title, onBack = null, actions = help)
                ScreenTitleBar(title, onBack = {}, actions = help)
                ScreenTitleBar(title, onBack = {}, subtitle = "$title::$title::$title::$title", onTitleClick = {}, actions = help)
                ScreenTitleBar(title, onBack = {}, primaryAction = save, scrolled = true, actions = help)
            }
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

    private var opensSubmenu = ""

    private fun menu(
        name: String,
        beforeCapture: () -> Unit = {},
    ) = capture("kit_$name", node = isPopup(), beforeCapture = beforeCapture) {
        val colors = MaterialTheme.foundation.colors
        val label = stringResource(R.string.settings_appearance)
        val delete = stringResource(CommonString.dialog_positive_delete)
        opensSubmenu = stringResource(R.string.settings_studying)
        val flags =
            listOf(Flag.NONE, Flag.RED, Flag.BLUE).map {
                MenuEntry(label, it.drawableRes, iconTint = colors.flag(it), selected = it == Flag.RED)
            }
        Box(Modifier.background(colors.background).fillMaxSize(), contentAlignment = Alignment.TopEnd) {
            Box(Modifier.size(48.dp)) {
                HayakiMenu(
                    expanded = true,
                    onDismiss = {},
                    groups =
                        listOf(
                            listOf(
                                MenuEntry(label, R.drawable.symbol_undo, enabled = false),
                                MenuEntry(stringResource(R.string.settings_choose_image_summary), R.drawable.symbol_image),
                                MenuEntry(label, R.drawable.symbol_palette, checked = true),
                                MenuEntry(opensSubmenu, R.drawable.symbol_flag, submenu = listOf(flags)),
                            ),
                            listOf(MenuEntry(delete, CommonR.drawable.symbol_delete, destructive = true)),
                        ),
                )
            }
        }
    }

    @Test
    fun menu() = menu("menu")

    @Test
    fun submenu() =
        menu("submenu") {
            composeRule.onNodeWithText(opensSubmenu).performClick()
        }

    private fun sheet(
        name: String,
        content: @Composable () -> Unit,
    ) = capture("kit_$name", node = isDialog()) {
        // the sheet is a window of its own; this is the page under its scrim
        Box(Modifier.background(MaterialTheme.foundation.colors.background).fillMaxSize())
        content()
    }

    @Test
    fun choice_sheet() =
        sheet("choice_sheet") {
            val colors = MaterialTheme.foundation.colors
            val label = stringResource(R.string.settings_appearance)
            val rows =
                listOf(Flag.NONE, Flag.RED, Flag.BLUE).map { flag ->
                    Choice(
                        label,
                        selected = flag == Flag.RED,
                        mark = { Icon(painterResource(flag.drawableRes), null, Modifier.size(24.dp), colors.flag(flag)) },
                        end = { Text("12") },
                    ) {}
                }
            val last = Choice(stringResource(R.string.settings_studying), selected = false, detail = label) {}
            ChoiceSheet(stringResource(R.string.settings_choose_image_summary), listOf(rows, listOf(last)), {}, subtitle = label)
        }

    @Test
    fun several_choices_sheet() =
        sheet("several_choices_sheet") {
            val rows = List(4) { Choice(stringResource(R.string.settings_appearance), selected = it % 2 == 0) {} }
            ChoiceSheet(stringResource(R.string.settings_studying), listOf(rows), {}, several = true)
        }

    private fun picker(
        name: String,
        several: Boolean,
    ) = sheet(name) {
        val deck = stringResource(R.string.settings_studying)
        val child = stringResource(R.string.settings_theme_note)

        fun checked(on: Boolean) = if (several) ToggleableState(on) else null
        PickerSheet(
            title = stringResource(CommonString.select_deck_title),
            onDismiss = {},
            query = "",
            onQueryChange = {},
            prompt = stringResource(CommonString.deck_picker_dialog_filter_decks),
            items =
                listOf(
                    PickerItem(0, stringResource(R.string.settings_appearance), checked = checked(false), apart = true),
                    PickerItem(1, deck, expanded = true, checked = checked(true)),
                    PickerItem(2, child, level = 1, checked = checked(true)),
                    PickerItem(3, deck, level = 1, expanded = false, checked = checked(false)),
                    PickerItem(4, deck, checked = checked(false), enabled = !several),
                ),
            noMatch = "",
            onChoose = {},
            current = 2,
            footer = {
                DialogActions(
                    listOf(
                        DialogAction(stringResource(CommonString.dialog_cancel), {}),
                        DialogAction(stringResource(CommonString.dialog_confirm), {}, DialogActionStyle.Filled),
                    ),
                )
            },
        )
    }

    @Test
    fun picker_sheet() = picker("picker_sheet", several = false)

    @Test
    fun several_picker_sheet() = picker("several_picker_sheet", several = true)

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
