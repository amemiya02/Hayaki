// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.preferences

import androidx.annotation.StringRes
import androidx.appcompat.view.ContextThemeWrapper
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CollectionInfo
import androidx.compose.ui.semantics.CollectionItemInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.collectionInfo
import androidx.compose.ui.semantics.collectionItemInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.google.android.material.color.MaterialColors
import com.ichi2.anki.CommonString
import com.ichi2.anki.R
import com.ichi2.anki.settings.enums.DayTheme
import com.ichi2.anki.settings.enums.NightTheme
import com.ichi2.anki.settings.enums.Theme
import com.ichi2.compose.theme.DISABLED_CONTENT_ALPHA
import com.ichi2.compose.theme.enabledText
import com.ichi2.compose.theme.foundation
import com.ichi2.compose.theme.toFoundation
import com.ichi2.compose.ui.GroupHeading
import com.ichi2.compose.ui.Segments
import com.ichi2.compose.ui.focusRing
import com.ichi2.themes.HayakiTheme
import com.google.android.material.R as MaterialR

internal enum class AppearanceMode(
    @StringRes val label: Int,
) {
    SYSTEM(R.string.settings_theme_system),
    LIGHT(R.string.settings_theme_light),
    DARK(R.string.settings_theme_dark),
    BLACK(R.string.settings_theme_black),
}

internal data class AppearanceSettingsState(
    val appearance: AppearanceMode,
    val nightTheme: NightTheme,
    val theme: HayakiTheme,
    val hasBackground: Boolean,
    /** Percentage opacity of the background image. */
    val backgroundImageOpacity: Int = 8,
    /** Percentage opacity of the deck rows over the background image. */
    val deckRowOpacity: Int = 100,
)

@Composable
internal fun AppearanceSettingsScreen(
    state: AppearanceSettingsState,
    searchTarget: String?,
    onBack: (() -> Unit)?,
    onAppearanceChange: (AppearanceMode) -> Unit,
    onThemeChange: (HayakiTheme) -> Unit,
    onNightThemeChange: (NightTheme) -> Unit,
    onChooseBackground: () -> Unit,
    onRemoveBackground: () -> Unit,
    onBackgroundImageOpacityChange: (Int) -> Int = { it },
    onDeckRowOpacityChange: (Int) -> Int = { it },
    restoreFocusKey: String? = null,
    onFocusRestored: () -> Unit = {},
) {
    val systemDark = isSystemInDarkTheme()
    val currentMode: Theme =
        when (state.appearance) {
            AppearanceMode.LIGHT -> DayTheme.LIGHT
            AppearanceMode.DARK -> NightTheme.DARK
            AppearanceMode.BLACK -> NightTheme.BLACK
            AppearanceMode.SYSTEM -> if (systemDark) state.nightTheme else DayTheme.LIGHT
        }

    SettingsScrollPage(stringResource(R.string.settings_appearance), onBack) {
        SettingsSearchTarget(searchTarget == stringResource(R.string.hayaki_theme_key)) { modifier, highlighted ->
            Column(modifier) {
                GroupHeading(stringResource(CommonString.app_theme), above = 0.dp)
                ThemeGridCard(
                    selected = state.theme,
                    mode = currentMode,
                    highlighted = highlighted,
                    onSelect = onThemeChange,
                    restoreFocusKey = restoreFocusKey,
                    onFocusRestored = onFocusRestored,
                )
            }
        }
        Column {
            SettingsSearchTarget(searchTarget == stringResource(R.string.app_theme_key)) { modifier, highlighted ->
                Column(modifier) {
                    GroupHeading(stringResource(R.string.settings_appearance_mode), above = 0.dp)
                    AppearanceTilesCard(
                        state = state,
                        highlighted = highlighted,
                        onAppearanceChange = onAppearanceChange,
                        restoreFocusKey = restoreFocusKey,
                        onFocusRestored = onFocusRestored,
                    )
                }
            }
            SegmentedGroupCaption(AnnotatedString(stringResource(R.string.settings_theme_note)))
        }
        SettingsSearchTarget(searchTarget == stringResource(R.string.night_theme_key)) { modifier, highlighted ->
            NightThemeRow(state, highlighted, onNightThemeChange, modifier)
        }
        SettingsSection(stringResource(R.string.settings_deck_list_background)) {
            row { isFirst, isLast ->
                SettingsSearchTarget(searchTarget == stringResource(R.string.pref_deck_picker_background_key)) { modifier, highlighted ->
                    SegmentedRow(
                        title = stringResource(R.string.settings_choose_image),
                        summary = stringResource(R.string.settings_choose_image_summary),
                        icon = R.drawable.symbol_image,
                        onClick = onChooseBackground,
                        isFirst = isFirst,
                        isLast = isLast,
                        modifier = modifier,
                        highlighted = highlighted,
                    )
                }
            }
            row { isFirst, isLast ->
                SettingsSearchTarget(searchTarget == stringResource(R.string.pref_remove_wallpaper_key)) { modifier, highlighted ->
                    SegmentedRow(
                        title = stringResource(R.string.settings_remove_background),
                        icon = R.drawable.symbol_hide_image,
                        onClick = onRemoveBackground,
                        isFirst = isFirst,
                        isLast = isLast,
                        modifier = modifier,
                        enabled = state.hasBackground,
                        highlighted = highlighted,
                    )
                }
            }
            if (state.hasBackground) {
                row { isFirst, isLast ->
                    val key = stringResource(R.string.pref_background_image_opacity_key)
                    SettingsSearchTarget(searchTarget == key) { modifier, highlighted ->
                        SettingsSlider(
                            title = stringResource(R.string.settings_background_image_opacity),
                            value = state.backgroundImageOpacity,
                            valueRange = 0..100,
                            stepSize = 1f,
                            label = { "$it%" },
                            onValueChangeFinished = onBackgroundImageOpacityChange,
                            isFirst = isFirst,
                            isLast = isLast,
                            highlighted = highlighted,
                            modifier = modifier,
                        )
                    }
                }
                row { isFirst, isLast ->
                    SettingsSearchTarget(searchTarget == stringResource(R.string.pref_deck_row_opacity_key)) { modifier, highlighted ->
                        SettingsSlider(
                            title = stringResource(R.string.settings_deck_row_opacity),
                            value = state.deckRowOpacity,
                            valueRange = 0..100,
                            stepSize = 1f,
                            label = { "$it%" },
                            onValueChangeFinished = onDeckRowOpacityChange,
                            isFirst = isFirst,
                            isLast = isLast,
                            highlighted = highlighted,
                            modifier = modifier,
                        )
                    }
                }
            }
        }
    }
}

private data class ThemeSwatchColors(
    val canvas: Color,
    val accent: Color,
    val soft: Color,
    val outline: Color,
)

@Composable
private fun ThemeGridCard(
    selected: HayakiTheme,
    mode: Theme,
    highlighted: Boolean,
    onSelect: (HayakiTheme) -> Unit,
    restoreFocusKey: String?,
    onFocusRestored: () -> Unit,
) {
    val themes = HayakiTheme.entries
    val windowWidth = LocalWindowInfo.current.containerDpSize.width
    val threeColumns = LocalDensity.current.fontScale >= LARGE_TEXT_SCALE || windowWidth < NARROW_WINDOW
    val columnCount = if (threeColumns) 3 else 5

    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .settingsSegment(isFirst = true, isLast = true, highlighted = highlighted)
                .padding(16.dp)
                .selectableGroup()
                .semantics { collectionInfo = CollectionInfo(rowCount = themes.size, columnCount = 1) },
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        themes.chunked(columnCount).forEachIndexed { rowIdx, rowThemes ->
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                rowThemes.forEachIndexed { colIdx, theme ->
                    val index = rowIdx * columnCount + colIdx
                    val focusKey = "theme:${theme.name}"
                    ThemeTile(
                        theme = theme,
                        index = index,
                        mode = mode,
                        selected = theme == selected,
                        allowTwoLines = threeColumns,
                        shouldRestoreFocus = restoreFocusKey == focusKey,
                        onFocusRestored = onFocusRestored,
                        onClick = { onSelect(theme) },
                        modifier = Modifier.weight(1f),
                    )
                }
                repeat(columnCount - rowThemes.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun ThemeTile(
    theme: HayakiTheme,
    index: Int,
    mode: Theme,
    selected: Boolean,
    allowTwoLines: Boolean,
    shouldRestoreFocus: Boolean,
    onFocusRestored: () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val foundation = MaterialTheme.foundation
    val interactions = remember { MutableInteractionSource() }
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(shouldRestoreFocus) {
        if (shouldRestoreFocus) {
            focusRequester.requestFocus()
            onFocusRestored()
        }
    }
    val preview =
        remember(context, theme, mode) {
            val wrapped = ContextThemeWrapper(context, theme.styleFor(mode))
            val themeFoundation = wrapped.toFoundation()
            val soft =
                Color(
                    MaterialColors.getColor(
                        wrapped,
                        MaterialR.attr.colorSecondaryContainer,
                        "Hayaki Theme",
                    ),
                )
            ThemeSwatchColors(
                canvas = themeFoundation.colors.background,
                accent = themeFoundation.colors.primary,
                soft = soft,
                outline = themeFoundation.colors.outline,
            )
        }
    val ring = if (selected) Modifier.border(2.dp, foundation.colors.primary, foundation.shapes.large) else Modifier
    Column(
        modifier =
            modifier
                .focusRequester(focusRequester)
                .clip(foundation.shapes.medium)
                .focusRing(interactions, foundation.shapes.medium)
                .selectable(
                    selected = selected,
                    interactionSource = interactions,
                    indication = ripple(),
                    role = Role.RadioButton,
                    onClick = onClick,
                ).semantics {
                    collectionItemInfo = CollectionItemInfo(rowIndex = index, rowSpan = 1, columnIndex = 0, columnSpan = 1)
                }.padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Box(ring.padding(4.dp), contentAlignment = Alignment.Center) {
            Column(
                modifier =
                    Modifier
                        .widthIn(max = 56.dp)
                        .fillMaxWidth()
                        .height(48.dp)
                        .clip(foundation.shapes.medium)
                        .background(preview.canvas)
                        .border(foundation.shapes.hairline, preview.outline, foundation.shapes.medium),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically),
            ) {
                Box(Modifier.size(20.dp).background(preview.accent, CircleShape))
                Box(Modifier.size(width = 28.dp, height = 6.dp).background(preview.soft, CircleShape))
            }
        }
        Text(
            text = stringResource(theme.label),
            style = foundation.type.caption,
            color = if (selected) foundation.colors.onBackground else foundation.colors.onBackgroundMuted,
            fontWeight = if (selected) FontWeight.Medium else null,
            maxLines = if (allowTwoLines) 2 else 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun AppearanceTilesCard(
    state: AppearanceSettingsState,
    highlighted: Boolean,
    onAppearanceChange: (AppearanceMode) -> Unit,
    restoreFocusKey: String?,
    onFocusRestored: () -> Unit,
) {
    val appearances = AppearanceMode.entries
    BoxWithConstraints(
        Modifier
            .fillMaxWidth()
            .settingsSegment(isFirst = true, isLast = true, highlighted = highlighted)
            .padding(16.dp),
    ) {
        val columnCount = if (maxWidth / LocalDensity.current.fontScale >= 260.dp) appearances.size else 2
        Column(
            Modifier
                .fillMaxWidth()
                .selectableGroup()
                .semantics { collectionInfo = CollectionInfo(rowCount = appearances.size, columnCount = 1) },
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            appearances.chunked(columnCount).forEachIndexed { rowIdx, row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEachIndexed { colIdx, appearance ->
                        val index = rowIdx * columnCount + colIdx
                        val focusKey = "appearance:${appearance.name}"
                        AppearanceTile(
                            appearance = appearance,
                            index = index,
                            theme = state.theme,
                            nightTheme = state.nightTheme,
                            selected = state.appearance == appearance,
                            shouldRestoreFocus = restoreFocusKey == focusKey,
                            onFocusRestored = onFocusRestored,
                            onClick = { onAppearanceChange(appearance) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                    repeat(columnCount - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

@Composable
private fun AppearanceTile(
    appearance: AppearanceMode,
    index: Int,
    theme: HayakiTheme,
    nightTheme: NightTheme,
    selected: Boolean,
    shouldRestoreFocus: Boolean,
    onFocusRestored: () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier,
) {
    val foundation = MaterialTheme.foundation
    val interactions = remember { MutableInteractionSource() }
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(shouldRestoreFocus) {
        if (shouldRestoreFocus) {
            focusRequester.requestFocus()
            onFocusRestored()
        }
    }
    val ring = if (selected) Modifier.border(2.dp, foundation.colors.primary, foundation.shapes.medium) else Modifier
    Column(
        modifier =
            modifier
                .focusRequester(focusRequester)
                .clip(foundation.shapes.medium)
                .focusRing(interactions, foundation.shapes.medium)
                .selectable(
                    selected = selected,
                    interactionSource = interactions,
                    indication = ripple(),
                    role = Role.RadioButton,
                    onClick = onClick,
                ).semantics {
                    collectionItemInfo = CollectionItemInfo(rowIndex = index, rowSpan = 1, columnIndex = 0, columnSpan = 1)
                }.padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(ring.padding(4.dp), contentAlignment = Alignment.Center) {
            AppearanceThumbnail(appearance, theme, nightTheme)
        }
        Text(
            stringResource(appearance.label),
            color = if (selected) foundation.colors.onBackground else foundation.colors.onBackgroundMuted,
            style = foundation.type.caption,
            fontWeight = if (selected) FontWeight.Medium else null,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun AppearanceThumbnail(
    appearance: AppearanceMode,
    theme: HayakiTheme,
    nightTheme: NightTheme,
) {
    val context = LocalContext.current
    val colors =
        remember(context, appearance, theme, nightTheme) {
            val variants: List<Theme> =
                when (appearance) {
                    AppearanceMode.SYSTEM -> listOf(DayTheme.LIGHT, nightTheme)
                    AppearanceMode.LIGHT -> listOf(DayTheme.LIGHT)
                    AppearanceMode.DARK -> listOf(NightTheme.DARK)
                    AppearanceMode.BLACK -> listOf(NightTheme.BLACK)
                }
            variants.map { ContextThemeWrapper(context, theme.styleFor(it)).toFoundation().colors }
        }
    val lightSide = colors.first()
    val darkSide = colors.last()
    val outline =
        if (appearance == AppearanceMode.DARK || appearance == AppearanceMode.BLACK) {
            darkSide.outline
        } else {
            lightSide.outline
        }
    Canvas(Modifier.widthIn(max = 56.dp).fillMaxWidth().height(72.dp)) {
        val corner = CornerRadius(8.dp.toPx())
        val background =
            if (appearance == AppearanceMode.SYSTEM) {
                Brush.linearGradient(0.5f to lightSide.background, 0.5f to darkSide.background)
            } else {
                Brush.linearGradient(listOf(lightSide.background, lightSide.background))
            }
        drawRoundRect(background, cornerRadius = corner)
        drawRoundRect(outline, cornerRadius = corner, style = Stroke(1.dp.toPx()))

        val detail = Brush.linearGradient(0.5f to lightSide.onBackgroundMuted, 0.5f to darkSide.onBackgroundMuted)
        val inset = 8.dp.toPx()
        val innerWidth = (size.width - inset * 2).coerceAtLeast(0f)
        val lineCorner = CornerRadius(2.dp.toPx())
        drawRoundRect(detail, Offset(inset, 10.dp.toPx()), Size(innerWidth * 0.7f, 5.dp.toPx()), lineCorner)
        listOf(22, 29, 36).forEachIndexed { index, top ->
            val share = if (index == 2) 0.6f else 1f
            drawRoundRect(detail, Offset(inset, top.dp.toPx()), Size(innerWidth * share, 3.dp.toPx()), lineCorner)
        }
        drawRoundRect(
            Brush.linearGradient(0.5f to lightSide.primary, 0.5f to darkSide.primary),
            Offset(inset, size.height - 16.dp.toPx()),
            Size(innerWidth, 8.dp.toPx()),
            lineCorner,
        )
    }
}

@Composable
private fun NightThemeRow(
    state: AppearanceSettingsState,
    highlighted: Boolean,
    onChange: (NightTheme) -> Unit,
    modifier: Modifier,
) {
    val foundation = MaterialTheme.foundation
    val enabled = state.appearance == AppearanceMode.SYSTEM
    BoxWithConstraints(
        modifier
            .settingsSegment(isFirst = true, isLast = true, highlighted)
            .heightIn(min = foundation.spacing.listRow)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        val titleColor =
            if (enabled) {
                foundation.colors.onBackground
            } else {
                foundation.colors.onBackground.copy(alpha = DISABLED_CONTENT_ALPHA)
            }
        val title: @Composable () -> Unit = {
            Text(
                stringResource(R.string.settings_night_theme),
                Modifier.enabledText(enabled),
                style = foundation.type.rowTitle,
                color = titleColor,
            )
        }
        if (maxWidth / LocalDensity.current.fontScale >= 280.dp) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Box(Modifier.weight(1f)) { title() }
                NightThemeOptions(state.nightTheme, enabled, onChange)
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                title()
                NightThemeOptions(state.nightTheme, enabled, onChange, Modifier.fillMaxWidth())
            }
        }
    }
}

@Composable
private fun NightThemeOptions(
    selected: NightTheme,
    enabled: Boolean,
    onChange: (NightTheme) -> Unit,
    modifier: Modifier = Modifier,
) {
    val themes = listOf(NightTheme.DARK, NightTheme.BLACK)
    Segments(
        title = stringResource(R.string.settings_night_theme),
        options = listOf(stringResource(R.string.settings_theme_dark), stringResource(R.string.settings_theme_black)),
        selected = themes.indexOf(selected),
        onSelect = { onChange(themes[it]) },
        modifier = modifier,
        enabled = enabled,
        // the row itself is a Surface card
        container = MaterialTheme.colorScheme.surface,
    )
}

private const val LARGE_TEXT_SCALE = 1.3f
private val NARROW_WINDOW = 340.dp
