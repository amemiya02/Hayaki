// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.preferences

import androidx.annotation.DrawableRes
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.ichi2.anki.R
import com.ichi2.compose.theme.Motion
import com.ichi2.compose.theme.foundation
import com.ichi2.compose.ui.ButtonSize
import com.ichi2.compose.ui.GroupHeading
import com.ichi2.compose.ui.KeepFocusClear
import com.ichi2.compose.ui.PrimaryButton
import com.ichi2.compose.ui.barOverContent
import com.ichi2.compose.ui.pageBottomInset
import com.ichi2.compose.ui.rememberScrolled
import com.ichi2.compose.ui.scrollingPageEdges
import com.ichi2.compose.ui.segment
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import com.ichi2.anki.common.android.R as CommonR

/** The one thing that ends a page, such as Save, in its [ScreenTitleBar] */
internal class PrimaryAction(
    val label: String,
    @DrawableRes val icon: Int? = null,
    val enabled: Boolean = true,
    val busy: Boolean = false,
    val onClick: () -> Unit,
)

/**
 * The app bar of a screen: its title on up to two lines, then [actions]. [onBack] is null where the screen is a tab.
 *
 * @param onTitleClick changes what the title names, such as the Deck of an Image Occlusion Note
 * @param subtitle on one line, cut in its middle, such as the path of a Deck
 * @param primaryAction a filled button at the end. The title then has one line, and always enough of it to be recognised.
 * @param scrolled content is under the bar: see [barOverContent]
 */
@Composable
internal fun ScreenTitleBar(
    title: String,
    onBack: (() -> Unit)?,
    modifier: Modifier = Modifier,
    onTitleClick: (() -> Unit)? = null,
    subtitle: String? = null,
    primaryAction: PrimaryAction? = null,
    scrolled: Boolean = false,
    actions: (@Composable () -> Unit)? = null,
) {
    val foundation = MaterialTheme.foundation
    val end =
        when {
            primaryAction != null -> 8.dp
            actions != null -> 4.dp
            else -> foundation.spacing.screenMargin
        }
    Row(
        modifier
            .barOverContent(scrolled)
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .padding(start = if (onBack == null) foundation.spacing.screenMargin else 4.dp, end = end),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (onBack != null) BackButton(onBack)
        val press =
            if (onTitleClick == null) {
                Modifier
            } else {
                Modifier
                    .clip(foundation.shapes.small)
                    .clickable(role = Role.Button, onClick = onTitleClick)
                    .heightIn(min = foundation.spacing.touchTarget)
            }
        Row(Modifier.weight(1f).then(press), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f, fill = false)) {
                Text(
                    text = title,
                    style = foundation.type.summary,
                    color = foundation.colors.onBackground,
                    maxLines = if (primaryAction == null) 2 else 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.semantics { heading() },
                )
                if (subtitle != null) {
                    Text(
                        text = subtitle,
                        style = foundation.type.caption,
                        color = foundation.colors.onBackgroundMuted,
                        maxLines = 1,
                        overflow = TextOverflow.MiddleEllipsis,
                    )
                }
            }
            if (onTitleClick != null) {
                Icon(painterResource(R.drawable.symbol_arrow_drop_down), null, tint = foundation.colors.onBackgroundMuted)
            }
        }
        if (actions != null) {
            CompositionLocalProvider(LocalContentColor provides foundation.colors.onBackgroundMuted) {
                Row(verticalAlignment = Alignment.CenterVertically) { actions() }
            }
        }
        if (primaryAction != null) {
            PrimaryButton(
                label = primaryAction.label,
                onClick = primaryAction.onClick,
                modifier = Modifier.leaving(SHORTEST_TITLE),
                icon = primaryAction.icon,
                size = ButtonSize.Small,
                enabled = primaryAction.enabled,
                busy = primaryAction.busy,
                lines = 1,
            )
        }
    }
}

/** At most so wide that [room] stays free of the width that is left */
private fun Modifier.leaving(room: Dp): Modifier =
    layout { measurable, constraints ->
        val widest = (constraints.maxWidth - room.roundToPx()).coerceAtLeast(0)
        val placeable = measurable.measure(constraints.copy(minWidth = 0, maxWidth = widest))
        layout(placeable.width, placeable.height) { placeable.place(0, 0) }
    }

/** An action of the [ScreenTitleBar] */
@Composable
internal fun ScreenTitleAction(
    @DrawableRes icon: Int,
    label: String,
    onClick: () -> Unit,
) {
    IconButton(onClick = onClick) {
        Icon(painterResource(icon), contentDescription = label, tint = MaterialTheme.foundation.colors.onBackgroundMuted)
    }
}

/**
 * A page with its app bar, system insets and page margin. Content owns its scrolling.
 *
 * @param titleBelowNavigation shows the title as a heading under the app bar: for Welcome and the sync setup
 * @param scroll of a page that scrolls as a whole. Its content then runs behind the navigation bar, and the app bar shows
 * while something is under it. Null where a button is docked at the end of the page, which stays above the navigation bar.
 * @param content gets the space to leave at its start and its end, as its `contentPadding`
 */
@Composable
internal fun SettingsPage(
    title: String,
    onBack: (() -> Unit)?,
    modifier: Modifier = Modifier,
    titleBelowNavigation: Boolean = false,
    scroll: ScrollableState? = null,
    actions: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.(PaddingValues) -> Unit,
) {
    val foundation = MaterialTheme.foundation
    val input = remember { PageInput() }
    Column(
        modifier
            .fillMaxSize()
            .countInput(input)
            .background(foundation.colors.background)
            .then(if (scroll == null) Modifier.windowInsetsPadding(WindowInsets.safeDrawing) else Modifier.scrollingPageEdges()),
    ) {
        // Keep the toolbar's touch targets above scrollable content.
        val toolbar = Modifier.zIndex(1f)
        if (titleBelowNavigation) {
            Box(toolbar.heightIn(min = 48.dp).padding(4.dp)) { if (onBack != null) BackButton(onBack) }
            Text(
                text = title,
                style = foundation.type.pageTitle,
                color = foundation.colors.onBackground,
                modifier = Modifier.padding(horizontal = foundation.spacing.screenMargin).semantics { heading() },
            )
        } else {
            ScreenTitleBar(title, onBack, toolbar, scrolled = scroll != null && rememberScrolled(scroll).value, actions = actions)
        }
        val edges = PaddingValues(top = 8.dp, bottom = (if (scroll == null) 0.dp else pageBottomInset()) + 24.dp)
        CompositionLocalProvider(LocalPageInput provides input) {
            Column(Modifier.weight(1f).padding(horizontal = foundation.spacing.screenMargin)) {
                if (scroll == null) content(edges) else KeepFocusClear { content(edges) }
            }
        }
    }
}

@Composable
private fun BackButton(onBack: () -> Unit) {
    IconButton(onClick = onBack) {
        Icon(
            painterResource(CommonR.drawable.symbol_arrow_back),
            stringResource(androidx.appcompat.R.string.abc_action_bar_up_description),
            tint = MaterialTheme.foundation.colors.onBackground,
        )
    }
}

/** Counts the touches and the keys on a page */
private class PageInput {
    var count by mutableIntStateOf(0)
}

private val LocalPageInput = compositionLocalOf<PageInput?> { null }

private fun Modifier.countInput(input: PageInput): Modifier =
    onPreviewKeyEvent {
        if (it.type == KeyEventType.KeyDown) input.count++
        false
    }.pointerInput(input) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            input.count++
        }
    }

/** A page of [SettingsSection]s */
@Composable
internal fun SettingsScrollPage(
    title: String,
    onBack: (() -> Unit)?,
    content: @Composable ColumnScope.() -> Unit,
) {
    val scroll = rememberScrollState()
    SettingsPage(title, onBack, scroll = scroll) { edges ->
        Column(
            Modifier.verticalScroll(scroll).padding(edges),
            verticalArrangement = Arrangement.spacedBy(24.dp),
            content = content,
        )
    }
}

/** A [SegmentedGroup] under its [title]. The [caption] below explains the rows, which themselves stay short. */
@Composable
internal fun SettingsSection(
    title: String? = null,
    caption: AnnotatedString? = null,
    rows: SegmentedGroupScope.() -> Unit,
) {
    Column {
        if (title != null) GroupHeading(title, above = 0.dp)
        SegmentedGroup(content = rows)
        if (caption != null) SegmentedGroupCaption(caption)
    }
}

/** Explains the rows of the group above it, on the same line as their text */
@Composable
internal fun SegmentedGroupCaption(caption: AnnotatedString) {
    val foundation = MaterialTheme.foundation
    Text(
        caption,
        Modifier.padding(start = 16.dp, top = 8.dp, end = 16.dp),
        style = foundation.type.caption,
        color = foundation.colors.onBackgroundMuted,
    )
}

@Composable
internal fun SettingsDivider() {
    val foundation = MaterialTheme.foundation
    HorizontalDivider(thickness = foundation.shapes.hairline, color = foundation.colors.outline)
}

/** A flat row, for dialogs and for pages without groups */
@Composable
internal fun SettingsRow(
    title: String,
    modifier: Modifier = Modifier,
    summary: String? = null,
    value: String? = null,
    @DrawableRes icon: Int? = null,
    onClick: (() -> Unit)? = null,
    enabled: Boolean = true,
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
 * The surface of a row in a [SegmentedGroup].
 *
 * @param highlighted a search led to this row: see [searchHighlight]
 */
@Composable
internal fun Modifier.settingsSegment(
    isFirst: Boolean,
    isLast: Boolean,
    highlighted: Boolean,
    selected: Boolean = false,
    interactions: InteractionSource? = null,
): Modifier = segment(isFirst, isLast, selected, interactions).searchHighlight(highlighted)

/** Fills what a search led to with Soft Slate, and lets it go again once it was seen: [SettingsSearchTarget] says when */
@Composable
internal fun Modifier.searchHighlight(
    highlighted: Boolean,
    shape: Shape = RectangleShape,
): Modifier {
    val motion = MaterialTheme.foundation.motion
    val color = MaterialTheme.colorScheme.secondaryContainer
    val shown by animateFloatAsState(
        if (highlighted) 1f else 0f,
        if (highlighted) motion.state() else motion.timed(HIGHLIGHT_FADE),
        label = "search highlight",
    )
    return drawBehind {
        if (shown > 0f) drawOutline(shape.createOutline(size, layoutDirection, this), color, alpha = shown)
    }
}

@Composable
internal fun SegmentedRow(
    title: String,
    onClick: (() -> Unit)?,
    isFirst: Boolean,
    isLast: Boolean,
    modifier: Modifier = Modifier,
    summary: String? = null,
    value: String? = null,
    @DrawableRes icon: Int? = null,
    enabled: Boolean = true,
    highlighted: Boolean = false,
    destructive: Boolean = false,
    trailing: @Composable (() -> Unit)? = null,
) = SegmentedRow(
    title = AnnotatedString(title),
    onClick = onClick,
    isFirst = isFirst,
    isLast = isLast,
    modifier = modifier,
    summary = summary?.let(::AnnotatedString),
    value = value,
    icon = icon,
    enabled = enabled,
    highlighted = highlighted,
    destructive = destructive,
    trailing = trailing,
)

/**
 * A row of a segmented list: rows on their own surface with a hairline gap between them, the
 * corners of the group's ends rounded (docs/redesign/ink-and-signal.md §5.7). [value] is what the row is set to.
 *
 * @param destructive the row deletes something, so its title and icon are in the error colour while it can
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
    destructive: Boolean = false,
    trailing: @Composable (() -> Unit)? = null,
) {
    val interactions = remember { MutableInteractionSource() }
    val press =
        if (onClick == null) {
            Modifier
        } else {
            Modifier.clickable(enabled = enabled, role = Role.Button, interactionSource = interactions, onClick = onClick)
        }
    SegmentedRowContent(
        modifier = modifier.settingsSegment(isFirst, isLast, highlighted, selected, interactions).then(press),
        title = title,
        summary = summary,
        value = value,
        icon = icon,
        enabled = enabled,
        selected = selected,
        destructive = destructive,
        trailing = trailing,
    )
}

@Composable
internal fun SegmentedSwitchRow(
    title: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
    isFirst: Boolean,
    isLast: Boolean,
    modifier: Modifier = Modifier,
    summary: String? = null,
    enabled: Boolean = true,
    highlighted: Boolean = false,
    @DrawableRes icon: Int? = null,
) {
    val interactions = remember { MutableInteractionSource() }
    SegmentedRowContent(
        modifier =
            modifier
                .settingsSegment(isFirst, isLast, highlighted, interactions = interactions)
                .toggleable(
                    value = checked,
                    enabled = enabled,
                    role = Role.Switch,
                    interactionSource = interactions,
                    onValueChange = onChange,
                ),
        title = AnnotatedString(title),
        summary = summary?.let(::AnnotatedString),
        icon = icon,
        enabled = enabled,
        trailing = { SettingsSwitch(checked, enabled) },
    )
}

@Composable
private fun SegmentedRowContent(
    title: AnnotatedString,
    summary: AnnotatedString?,
    enabled: Boolean,
    trailing: @Composable (() -> Unit)?,
    modifier: Modifier = Modifier,
    value: String? = null,
    @DrawableRes icon: Int? = null,
    selected: Boolean = false,
    destructive: Boolean = false,
) {
    val foundation = MaterialTheme.foundation
    val scheme = MaterialTheme.colorScheme
    val muted = if (selected) scheme.onSecondaryContainer else foundation.colors.onBackgroundMuted
    val ink =
        when {
            !enabled -> muted
            destructive -> scheme.error
            selected -> scheme.onSecondaryContainer
            else -> foundation.colors.onBackground
        }
    Row(
        modifier =
            modifier
                .then(if (selected) Modifier.semantics { this.selected = true } else Modifier)
                .heightIn(min = if (summary == null) foundation.spacing.listRow else 72.dp)
                .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        if (icon != null) {
            val tint =
                when {
                    !enabled -> muted.copy(alpha = DISABLED_ICON_ALPHA)
                    destructive -> scheme.error
                    else -> muted
                }
            Icon(painterResource(icon), contentDescription = null, tint = tint, modifier = Modifier.size(24.dp))
        }
        // at large text sizes the title needs the width
        val valueBelow = LocalDensity.current.fontScale > VALUE_BELOW_SCALE
        TitleAndValue(
            valueBelow = valueBelow,
            modifier = Modifier.weight(1f),
            title = { Text(title, style = foundation.type.rowTitle, color = ink) },
            summary = { if (summary != null) Text(summary, style = foundation.type.body, color = muted) },
            value = {
                // a value may come as two short lines
                val align = if (!valueBelow && value?.contains('\n') == true) TextAlign.End else null
                if (value != null) Text(value, style = foundation.type.body, color = muted, textAlign = align)
            },
        )
        trailing?.invoke()
    }
}

/** Puts [value] at the end of the row while it takes up to [VALUE_SHARE] of the width there, and else under [title], above [summary]. */
@Composable
private fun TitleAndValue(
    valueBelow: Boolean,
    title: @Composable () -> Unit,
    summary: @Composable () -> Unit,
    value: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) = Layout(contents = listOf(title, value, summary), modifier = modifier) { (titles, values, summaries), constraints ->
    val width = constraints.maxWidth
    val texts = constraints.copy(minWidth = 0, minHeight = 0)
    val valueWidth = values.firstOrNull()?.maxIntrinsicWidth(constraints.maxHeight) ?: 0
    val below = valueBelow || valueWidth > width * VALUE_SHARE
    val taken = if (below || valueWidth == 0) 0 else valueWidth + 16.dp.roundToPx()
    val titleText = titles.single().measure(texts.copy(maxWidth = width - taken))
    val summaryText = summaries.firstOrNull()?.measure(texts.copy(maxWidth = width - taken))
    val valueText = values.firstOrNull()?.measure(texts)
    val valueHeight = valueText?.height ?: 0
    val textHeight = titleText.height + (summaryText?.height ?: 0)
    val height = if (below) textHeight + valueHeight else maxOf(textHeight, valueHeight)
    layout(width, height) {
        val top = if (below) 0 else (height - textHeight) / 2
        titleText.placeRelative(0, top)
        summaryText?.placeRelative(0, top + titleText.height + if (below) valueHeight else 0)
        valueText?.placeRelative(
            x = if (below) 0 else width - valueText.width,
            y = if (below) titleText.height else (height - valueHeight) / 2,
        )
    }
}

@Composable
internal fun SettingsChevron() {
    Icon(
        painterResource(CommonR.drawable.symbol_chevron_right),
        contentDescription = null,
        Modifier.size(20.dp),
        MaterialTheme.foundation.colors.onBackgroundMuted,
    )
}

/**
 * Scrolls a search target into view and marks it long enough to be found. Where nothing moves the mark would vanish in a
 * blink, so it waits there for the first touch or key.
 */
@Composable
internal fun SettingsSearchTarget(
    isTarget: Boolean,
    content: @Composable (modifier: Modifier, highlighted: Boolean) -> Unit,
) {
    val requester = remember { BringIntoViewRequester() }
    val motion = MaterialTheme.foundation.motion
    val page = LocalPageInput.current
    var highlighted by remember(isTarget) { mutableStateOf(false) }
    LaunchedEffect(isTarget) {
        if (isTarget) {
            withFrameNanos { }
            requester.bringIntoView()
            highlighted = true
            if (motion.enabled || page == null) {
                delay(Motion.STATE + HIGHLIGHT_HOLD)
            } else {
                val before = page.count
                snapshotFlow { page.count }.first { it != before }
            }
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
    @DrawableRes icon: Int? = null,
) {
    SettingsRow(
        title = title,
        icon = icon,
        summary = summary,
        enabled = enabled,
        modifier = modifier.toggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = onChange),
        trailing = { SettingsSwitch(checked, enabled) },
    )
}

/** The switch at the end of a row. [onChange] is null where the whole row takes the taps. */
@Composable
internal fun SettingsSwitch(
    checked: Boolean,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    onChange: ((Boolean) -> Unit)? = null,
) {
    val colors = MaterialTheme.foundation.colors
    Switch(
        checked = checked,
        onCheckedChange = onChange,
        modifier = modifier,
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
}

/** Of the title beside a primary action */
private val SHORTEST_TITLE = 96.dp

/** A disabled row's icon: its muted ink, fainter, beside its muted title */
private const val DISABLED_ICON_ALPHA = 0.6f

/** How long the row a search led to stays filled, and how long it takes to let go, in milliseconds */
private const val HIGHLIGHT_HOLD = 1_200L
private const val HIGHLIGHT_FADE = 500

private const val VALUE_BELOW_SCALE = 1.3f

/** The part of a row that its value may take beside the title */
private const val VALUE_SHARE = 0.4f
