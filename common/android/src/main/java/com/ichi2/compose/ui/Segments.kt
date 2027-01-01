// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.compose.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.ichi2.anki.common.android.R
import com.ichi2.compose.theme.DISABLED_CONTENT_ALPHA
import com.ichi2.compose.theme.enabledText
import com.ichi2.compose.theme.foundation
import com.ichi2.compose.ui.sheets.Choice
import com.ichi2.compose.ui.sheets.ChoiceSheet

/** @property compact as tall as the chips beside it */
enum class SegmentsSize(
    internal val height: Dp,
    internal val outerCorner: Dp,
    internal val inset: Dp,
) {
    Regular(40.dp, 20.dp, 16.dp),
    Compact(32.dp, 8.dp, 12.dp),
}

/**
 * The one control for a choice between two to four things that are all on the screen, such as Cards or Notes: the corners of
 * a segmented list, and the chosen one in Soft Slate with a check.
 *
 * All are equally wide and fill the width they are given, except in a row that scrolls, where each is as wide as its name.
 * No name is ever cut or broken: if one does not fit, the whole control becomes a field that opens a [ChoiceSheet].
 *
 * @param title what is chosen here, which that field and its sheet say
 * @param role [Role.Tab] where the choice decides what is shown below
 * @param container of those not chosen, where they do not lie on the page itself
 */
@Composable
fun Segments(
    title: String,
    options: List<String>,
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    size: SegmentsSize = SegmentsSize.Regular,
    role: Role = Role.RadioButton,
    enabled: Boolean = true,
    container: Color = MaterialTheme.colorScheme.surfaceContainerLow,
) = BoxWithConstraints(modifier) {
    val count = options.size
    val scrolls = !constraints.hasBoundedWidth
    // the name in the weight that it has without a check, which is the wider one
    val measurer = rememberTextMeasurer()
    val style = MaterialTheme.foundation.type.button
    val widest =
        remember(measurer, options, style) {
            options.maxOf { measurer.measure(it, style.copy(fontWeight = FontWeight.Bold), maxLines = 1).size.width }
        }
    val label = with(LocalDensity.current) { widest.toDp() } + 1.dp
    val room = (maxWidth - GAP * (count - 1)) / count
    val hasCheck = scrolls || label + size.inset * 2 + CHECK + CHECK_GAP <= room
    if (!scrolls && !hasCheck && label + TIGHT_INSET * 2 > room) {
        SegmentsField(title, options, selected, onSelect, size, enabled)
        return@BoxWithConstraints
    }
    val width =
        when {
            scrolls -> null
            hasCheck -> maxOf(label + size.inset * 2 + CHECK + CHECK_GAP, (minWidth - GAP * (count - 1)) / count)
            else -> room
        }
    Row(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(GAP)) {
        options.forEachIndexed { index, option ->
            Segment(
                label = option,
                chosen = index == selected,
                hasCheck = hasCheck,
                shape = segmentsShape(size.outerCorner, isFirst = index == 0, isLast = index == count - 1),
                size = size,
                width = width,
                role = role,
                enabled = enabled,
                container = container,
                onClick = { onSelect(index) },
            )
        }
    }
}

@Composable
private fun Segment(
    label: String,
    chosen: Boolean,
    hasCheck: Boolean,
    shape: Shape,
    size: SegmentsSize,
    width: Dp?,
    role: Role,
    enabled: Boolean,
    container: Color,
    onClick: () -> Unit,
) {
    val foundation = MaterialTheme.foundation
    val scheme = MaterialTheme.colorScheme
    val motion = foundation.motion
    val isChip = size == SegmentsSize.Compact
    val background by animateColorAsState(
        if (chosen) {
            scheme.secondaryContainer
        } else if (isChip) {
            Color.Transparent
        } else {
            container
        },
        motion.state(),
        label = "segment",
    )
    val ink =
        if (chosen) {
            scheme.onSecondaryContainer
        } else if (isChip) {
            scheme.onSurfaceVariant
        } else {
            foundation.colors.onBackground
        }
    val strength = if (enabled) 1f else DISABLED_CONTENT_ALPHA
    val content by animateColorAsState(ink.copy(alpha = strength), motion.state(), label = "segment text")
    val line = if (isChip && !chosen) scheme.outlineVariant else Color.Transparent
    val outline by animateColorAsState(line, motion.state(), label = "segment outline")
    val interactions = remember { MutableInteractionSource() }
    Box(
        Modifier
            .selectable(chosen, interactions, indication = null, enabled, role, onClick)
            .heightIn(min = foundation.spacing.touchTarget),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            (if (width == null) Modifier else Modifier.width(width))
                .heightIn(min = size.height)
                .clip(shape)
                .background(background)
                .border(foundation.shapes.hairline, outline, shape)
                .indication(interactions, ripple())
                .focusRing(interactions, shape)
                .padding(horizontal = if (width == null) size.inset else TIGHT_INSET),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AnimatedVisibility(
                chosen && hasCheck,
                enter = fadeIn(motion.state()) + expandHorizontally(motion.state()),
                exit = fadeOut(motion.state()) + shrinkHorizontally(motion.state()),
            ) {
                Icon(painterResource(R.drawable.symbol_check), null, Modifier.padding(end = CHECK_GAP).size(CHECK), content)
            }
            Text(
                label,
                Modifier.enabledText(enabled),
                color = content,
                fontWeight = if (chosen && !hasCheck) FontWeight.Bold else null,
                textAlign = TextAlign.Center,
                softWrap = false,
                maxLines = 1,
                style = foundation.type.button,
            )
        }
    }
}

/** The same choice where the names do not fit beside each other */
@Composable
private fun SegmentsField(
    title: String,
    options: List<String>,
    selected: Int,
    onSelect: (Int) -> Unit,
    size: SegmentsSize,
    enabled: Boolean,
) {
    val foundation = MaterialTheme.foundation
    val scheme = MaterialTheme.colorScheme
    val interactions = remember { MutableInteractionSource() }
    val shape = if (size == SegmentsSize.Compact) foundation.shapes.small else foundation.shapes.medium
    val ink = foundation.colors.onBackground.copy(alpha = if (enabled) 1f else DISABLED_CONTENT_ALPHA)
    var choosing by rememberSaveable { mutableStateOf(false) }
    Row(
        Modifier
            .heightIn(min = if (size == SegmentsSize.Compact) foundation.spacing.touchTarget else foundation.spacing.settingsRow)
            .clip(shape)
            .border(foundation.shapes.hairline, scheme.outline, shape)
            .focusRing(interactions, shape)
            .clickable(interactions, ripple(), enabled, role = Role.DropdownList) { choosing = true }
            .semantics(mergeDescendants = true) {
                contentDescription = title
                stateDescription = options.getOrNull(selected).orEmpty()
            }.padding(start = 16.dp, top = 8.dp, end = 12.dp, bottom = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(options.getOrNull(selected).orEmpty(), Modifier.weight(1f).enabledText(enabled), ink, style = foundation.type.lead)
        Icon(painterResource(R.drawable.symbol_expand_more), null, Modifier.size(24.dp), foundation.colors.onBackgroundMuted)
    }
    if (choosing) {
        ChoiceSheet(
            title = title,
            groups = listOf(options.mapIndexed { index, option -> Choice(option, index == selected) { onSelect(index) } }),
            onDismiss = { choosing = false },
        )
    }
}

private fun segmentsShape(
    outer: Dp,
    isFirst: Boolean,
    isLast: Boolean,
): Shape {
    val start = if (isFirst) outer else INNER_CORNER
    val end = if (isLast) outer else INNER_CORNER
    return RoundedCornerShape(topStart = start, topEnd = end, bottomEnd = end, bottomStart = start)
}

private val GAP = 2.dp
private val INNER_CORNER = 4.dp
private val CHECK = 18.dp
private val CHECK_GAP = 8.dp

/** Between a name and the edge of its segment, where no more is free */
private val TIGHT_INSET = 8.dp
