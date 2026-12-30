// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.preferences

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.ichi2.compose.theme.foundation
import com.ichi2.compose.theme.segmentShape
import kotlinx.coroutines.delay
import com.ichi2.anki.common.android.R as CommonR

/**
 * The app bar of a screen: its title on up to two lines, then [actions]. [onBack] is null where the screen is a tab.
 */
@Composable
internal fun ScreenTitleBar(
    title: String,
    onBack: (() -> Unit)?,
    modifier: Modifier = Modifier,
    actions: @Composable () -> Unit = {},
) {
    val foundation = MaterialTheme.foundation
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .padding(start = if (onBack == null) foundation.spacing.screenMargin else 4.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (onBack != null) {
            IconButton(onClick = onBack) {
                SettingsDirectionalIcon(
                    CommonR.drawable.symbol_arrow_back,
                    stringResource(androidx.appcompat.R.string.abc_action_bar_up_description),
                )
            }
        }
        Text(
            text = title,
            style = foundation.type.summary,
            color = foundation.colors.onBackground,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).semantics { heading() },
        )
        actions()
    }
}

/** Shared settings toolbar, system insets and page margin. Content owns its scrolling. */
@Composable
internal fun SettingsPage(
    title: String,
    onBack: (() -> Unit)?,
    modifier: Modifier = Modifier,
    titleBelowNavigation: Boolean = false,
    actions: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val foundation = MaterialTheme.foundation
    Column(
        modifier
            .fillMaxSize()
            .background(foundation.colors.background)
            .windowInsetsPadding(WindowInsets.safeDrawing),
    ) {
        Row(
            Modifier
                // Keep the toolbar's touch targets above scrollable content.
                .zIndex(1f)
                .fillMaxWidth()
                .heightIn(min = if (titleBelowNavigation) 48.dp else 64.dp)
                .padding(start = if (onBack == null) foundation.spacing.screenMargin else 8.dp, end = foundation.spacing.screenMargin)
                .padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            if (onBack != null) {
                IconButton(onClick = onBack) {
                    SettingsDirectionalIcon(
                        CommonR.drawable.symbol_arrow_back,
                        stringResource(androidx.appcompat.R.string.abc_action_bar_up_description),
                    )
                }
            }
            if (!titleBelowNavigation) SettingsPageTitle(title, if (actions == null) Modifier else Modifier.weight(1f))
            actions?.invoke()
        }
        if (titleBelowNavigation) {
            SettingsPageTitle(title, Modifier.padding(horizontal = foundation.spacing.screenMargin))
        }
        Column(Modifier.weight(1f).padding(horizontal = foundation.spacing.screenMargin), content = content)
    }
}

@Composable
private fun SettingsPageTitle(
    title: String,
    modifier: Modifier = Modifier,
) {
    val foundation = MaterialTheme.foundation
    Text(
        text = title,
        style = foundation.type.pageTitle,
        color = foundation.colors.onBackground,
        modifier = modifier.semantics { heading() },
    )
}

@Composable
internal fun SettingsScrollPage(
    title: String,
    onBack: (() -> Unit)?,
    content: @Composable ColumnScope.() -> Unit,
) {
    SettingsPage(title, onBack) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 20.dp), content = content)
    }
}

@Composable
internal fun SettingsSectionTitle(
    title: String,
    modifier: Modifier = Modifier,
) {
    val foundation = MaterialTheme.foundation
    Text(
        title,
        modifier.padding(top = 22.dp, bottom = 6.dp).semantics { heading() },
        style = foundation.type.caption,
        color = foundation.colors.onBackgroundMuted,
    )
}

@Composable
internal fun SettingsDivider() {
    val foundation = MaterialTheme.foundation
    HorizontalDivider(thickness = foundation.shapes.hairline, color = foundation.colors.outline)
}

@Composable
internal fun SettingsRow(
    title: String,
    modifier: Modifier = Modifier,
    summary: String? = null,
    value: String? = null,
    @DrawableRes icon: Int? = null,
    onClick: (() -> Unit)? = null,
    enabled: Boolean = true,
    highlighted: Boolean = false,
    selected: Boolean = false,
    trailing: @Composable (() -> Unit)? = null,
) {
    SettingsRow(
        title = AnnotatedString(title),
        modifier = modifier,
        summary = summary?.let(::AnnotatedString),
        value = value?.let(::AnnotatedString),
        icon = icon,
        onClick = onClick,
        enabled = enabled,
        highlighted = highlighted,
        selected = selected,
        trailing = trailing,
    )
}

@Composable
internal fun SettingsRow(
    title: AnnotatedString,
    modifier: Modifier = Modifier,
    summary: AnnotatedString? = null,
    value: AnnotatedString? = null,
    @DrawableRes icon: Int? = null,
    onClick: (() -> Unit)? = null,
    enabled: Boolean = true,
    highlighted: Boolean = false,
    selected: Boolean = false,
    trailing: @Composable (() -> Unit)? = null,
) {
    val foundation = MaterialTheme.foundation
    val color = if (enabled) foundation.colors.onBackground else foundation.colors.onBackgroundMuted
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .heightIn(min = if (summary != null || value != null) foundation.spacing.listRow else foundation.spacing.settingsRow)
                .then(
                    if (onClick == null) {
                        Modifier
                    } else {
                        Modifier.clickable(
                            role = Role.Button,
                            enabled = enabled,
                            onClick = onClick,
                        )
                    },
                ).then(if (selected) Modifier.semantics { this.selected = true } else Modifier)
                .then(
                    if (highlighted || selected) {
                        Modifier.border(foundation.shapes.hairline, foundation.colors.emphasis, foundation.shapes.button)
                    } else {
                        Modifier
                    },
                ).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        if (icon != null) {
            // monochrome, in muted ink (docs/redesign/ink-and-signal.md §4.8, §5.7)
            val muted = foundation.colors.onBackgroundMuted
            val iconTint = if (enabled) muted else muted.copy(alpha = DISABLED_ICON_ALPHA)
            Icon(painterResource(icon), contentDescription = null, tint = iconTint, modifier = Modifier.size(24.dp))
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(title, style = foundation.type.rowTitle, color = color)
            if (summary != null) {
                Text(summary, style = foundation.type.caption, color = foundation.colors.onBackgroundMuted)
            }
            if (value != null) {
                Text(value, style = foundation.type.body, color = foundation.colors.onBackgroundMuted)
            }
        }
        trailing?.invoke()
    }
    SettingsDivider()
}

/**
 * A group of [SegmentedRow]s, which get their places from it: the first and the last of the rows that are there have
 * the group's own corners.
 */
@Composable
internal fun SegmentedGroup(
    modifier: Modifier = Modifier,
    content: SegmentedGroupScope.() -> Unit,
) {
    val rows = SegmentedGroupScope().apply(content).rows
    Column(modifier) {
        rows.forEachIndexed { index, (rowKey, row) ->
            key(rowKey ?: index) { row(index == 0, index == rows.lastIndex) }
        }
    }
}

internal class SegmentedGroupScope {
    val rows = mutableListOf<Pair<Any?, @Composable (isFirst: Boolean, isLast: Boolean) -> Unit>>()

    /** Adds a row. A [key] keeps its state when a row above it comes or goes. */
    fun row(
        key: Any? = null,
        content: @Composable (isFirst: Boolean, isLast: Boolean) -> Unit,
    ) {
        rows += key to content
    }
}

/**
 * A row of a segmented list: rows on their own surface with a hairline gap between them, the
 * corners of the group's ends rounded (docs/redesign/ink-and-signal.md §5.7). [value] is what the row is set to.
 */
@Composable
internal fun SegmentedRow(
    title: AnnotatedString,
    onClick: (() -> Unit)?,
    isFirst: Boolean,
    isLast: Boolean,
    modifier: Modifier = Modifier,
    summary: AnnotatedString? = null,
    value: String? = null,
    @DrawableRes icon: Int? = null,
    enabled: Boolean = true,
    highlighted: Boolean = false,
    selected: Boolean = false,
    trailing: @Composable (() -> Unit)? = null,
) {
    val foundation = MaterialTheme.foundation
    val scheme = MaterialTheme.colorScheme
    val muted = if (selected) scheme.onSecondaryContainer else foundation.colors.onBackgroundMuted
    val ink =
        when {
            !enabled -> muted
            selected -> scheme.onSecondaryContainer
            else -> foundation.colors.onBackground
        }
    val shape = segmentShape(isFirst, isLast)
    // at large text sizes the value moves under the title, which needs the width
    val valueBelow = LocalDensity.current.fontScale > VALUE_BELOW_SCALE
    Row(
        modifier =
            modifier
                .padding(bottom = if (isLast) 0.dp else SEGMENT_GAP)
                .fillMaxWidth()
                .clip(shape)
                .background(if (selected) scheme.secondaryContainer else scheme.surfaceContainerLow)
                .then(if (onClick == null) Modifier else Modifier.clickable(enabled = enabled, role = Role.Button, onClick = onClick))
                .then(if (selected) Modifier.semantics { this.selected = true } else Modifier)
                .then(if (highlighted) Modifier.border(foundation.shapes.hairline, foundation.colors.emphasis, shape) else Modifier)
                .heightIn(min = if (summary == null) foundation.spacing.listRow else 72.dp)
                .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        if (icon != null) {
            val tint = if (enabled) muted else muted.copy(alpha = DISABLED_ICON_ALPHA)
            Icon(painterResource(icon), contentDescription = null, tint = tint, modifier = Modifier.size(24.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(title, style = foundation.type.rowTitle, color = ink)
            if (summary != null) Text(summary, style = foundation.type.body, color = muted)
            if (value != null && valueBelow) Text(value, style = foundation.type.body, color = muted)
        }
        if (value != null && !valueBelow) Text(value, style = foundation.type.body, color = muted)
        trailing?.invoke()
    }
}

@Composable
internal fun SettingsChevron() {
    SettingsDirectionalIcon(CommonR.drawable.symbol_chevron_right, size = 20)
}

@Composable
private fun SettingsDirectionalIcon(
    @DrawableRes icon: Int,
    description: String? = null,
    size: Int = 24,
) {
    Icon(
        painterResource(icon),
        contentDescription = description,
        tint = MaterialTheme.foundation.colors.onBackgroundMuted,
        modifier = Modifier.size(size.dp),
    )
}

/** Scrolls a search target into view, then clears its visible mark. */
@Composable
internal fun SettingsSearchTarget(
    isTarget: Boolean,
    content: @Composable (modifier: Modifier, highlighted: Boolean) -> Unit,
) {
    val requester = remember { BringIntoViewRequester() }
    var highlighted by remember(isTarget) { mutableStateOf(isTarget) }
    LaunchedEffect(isTarget) {
        if (isTarget) {
            withFrameNanos { }
            requester.bringIntoView()
            delay(2_000)
            highlighted = false
        }
    }
    content(Modifier.bringIntoViewRequester(requester), highlighted)
}

@Composable
internal fun SettingsSwitchRow(
    title: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    summary: String? = null,
    enabled: Boolean = true,
    highlighted: Boolean = false,
    @DrawableRes icon: Int? = null,
) {
    val colors = MaterialTheme.foundation.colors
    SettingsRow(
        title = title,
        icon = icon,
        summary = summary,
        enabled = enabled,
        highlighted = highlighted,
        modifier = modifier.toggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = onChange),
        trailing = {
            Switch(
                checked = checked,
                onCheckedChange = null,
                enabled = enabled,
                colors =
                    SwitchDefaults.colors(
                        checkedThumbColor = colors.onPrimary,
                        checkedTrackColor = colors.primary,
                        uncheckedThumbColor = colors.onBackgroundMuted,
                        uncheckedTrackColor = Color.Transparent,
                        uncheckedBorderColor = colors.onBackgroundMuted,
                    ),
            )
        },
    )
}

/** A disabled row's icon: its muted ink, fainter, beside its muted title */
private const val DISABLED_ICON_ALPHA = 0.6f

/** The gap between the rows of a [SegmentedRow] list */
private val SEGMENT_GAP = 2.dp

private const val VALUE_BELOW_SCALE = 1.3f
