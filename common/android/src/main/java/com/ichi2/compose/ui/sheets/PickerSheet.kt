// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.compose.ui.sheets

import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TriStateCheckbox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.ichi2.anki.CommonString
import com.ichi2.compose.theme.DISABLED_CONTENT_ALPHA
import com.ichi2.compose.theme.Motion
import com.ichi2.compose.theme.enabledText
import com.ichi2.compose.theme.foundation
import com.ichi2.compose.ui.DisclosureChevron
import com.ichi2.compose.ui.Placeholder
import com.ichi2.compose.ui.SearchField
import com.ichi2.compose.ui.rememberPlaceholderVisible
import com.ichi2.compose.ui.segment
import kotlinx.coroutines.flow.first

/**
 * One row of a [PickerSheet].
 *
 * @param key can be kept in a Bundle
 * @param level how far it is indented; 0 for the first level
 * @param path where a match was found, while searching
 * @param expanded null if there is nothing below it
 * @param checked null where only one can be chosen
 * @param apart stands in a group of its own, before the tree
 */
class PickerItem(
    val key: Any,
    val name: String,
    val level: Int = 0,
    val path: String? = null,
    val expanded: Boolean? = null,
    val checked: ToggleableState? = null,
    val enabled: Boolean = true,
    val apart: Boolean = false,
)

/**
 * A choice from a tree that can be long: Decks, tags. The search field is always there and takes the focus only when it is
 * touched. The caller keeps the tree and the [query], and gives the rows that show.
 *
 * @param items null while they are being read; [expected] rows hold their place
 * @param noMatch what the only row says when nothing was found
 * @param current the key of the row that is chosen now: it is marked, and in view when the sheet opens
 * @param onLongPress on a row of the tree
 */
@Composable
fun PickerSheet(
    title: String,
    onDismiss: () -> Unit,
    query: String,
    onQueryChange: (String) -> Unit,
    prompt: String,
    items: List<PickerItem>?,
    noMatch: String,
    onChoose: (PickerItem) -> Unit,
    subtitle: String? = null,
    current: Any? = null,
    expected: Int = 1,
    onExpand: (PickerItem) -> Unit = {},
    onLongPress: ((PickerItem) -> Unit)? = null,
    longPressLabel: String? = null,
    footer: (@Composable () -> Unit)? = null,
) {
    val list = rememberLazyListState()
    ShowCurrent(list, items, current)
    KeepMatchesInView(list, query)
    val waiting = rememberPlaceholderVisible(loading = items == null)
    val deepest = items.orEmpty().maxOfOrNull { it.level } ?: 0
    val indent = if (deepest == 0) 0.dp else (DEEPEST_INDENT / deepest).coerceIn(LEAST_INDENT, INDENT)
    val withChevrons = items.orEmpty().any { it.expanded != null }
    FoundationSheet(
        title = title,
        onDismiss = onDismiss,
        subtitle = subtitle,
        head = {
            SearchField(
                query,
                onQueryChange,
                prompt,
                Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
                container = MaterialTheme.colorScheme.surfaceContainerLow,
            )
        },
        footer = footer,
        list = list,
    ) {
        if (items == null) {
            items(expected) { row ->
                PickerFrame(Modifier.segment(isFirst = row == 0, isLast = row == expected - 1).padding(start = 16.dp)) {
                    if (waiting) Placeholder(if (row % 2 == 0) 144.dp else 104.dp, 12.dp)
                }
            }
        } else if (items.isEmpty()) {
            item {
                PickerFrame(Modifier.segment(isFirst = true, isLast = true).padding(horizontal = 16.dp)) {
                    Text(noMatch, style = MaterialTheme.foundation.type.lead, color = MaterialTheme.foundation.colors.onBackgroundMuted)
                }
            }
        } else {
            itemsIndexed(items, key = { _, item -> item.key }) { index, item ->
                val isFirst = index == 0 || items[index - 1].apart != item.apart
                PickerRow(
                    item = item,
                    isCurrent = item.key == current && item.checked == null,
                    indent = indent * item.level,
                    withChevrons = withChevrons,
                    // rows move when one opens, and not with every letter of a search
                    modifier =
                        (if (query.isEmpty()) moves() else Modifier)
                            .padding(top = if (isFirst && index > 0) SHEET_GROUP_GAP else 0.dp),
                    isFirst = isFirst,
                    isLast = index == items.lastIndex || items[index + 1].apart != item.apart,
                    onExpand = { onExpand(item) },
                    onLongPress = onLongPress?.takeIf { !item.apart }?.let { { it(item) } },
                    longPressLabel = longPressLabel,
                    onClick = { onChoose(item) },
                )
            }
        }
    }
}

/** Scrolls the current row to the middle once, when the rows are there */
@Composable
private fun ShowCurrent(
    list: LazyListState,
    items: List<PickerItem>?,
    current: Any?,
) {
    var shown by rememberSaveable { mutableStateOf(false) }
    val row = with(LocalDensity.current) { ROW_HEIGHT.roundToPx() }
    LaunchedEffect(items != null) {
        if (items == null || shown) return@LaunchedEffect
        shown = true
        val index = items.indexOfFirst { it.key == current }
        if (index <= 0) return@LaunchedEffect
        // a long sheet has its height only in its second frame
        repeat(2) { withFrameNanos {} }
        val room = snapshotFlow { list.layoutInfo.viewportSize.height }.first { it > 0 }
        list.scrollToItem(index, -(room - row) / 2)
    }
}

/** The best match is the first, so another search starts at the top */
@Composable
private fun KeepMatchesInView(
    list: LazyListState,
    query: String,
) {
    var searched by remember { mutableStateOf(query) }
    LaunchedEffect(query) {
        if (query != searched) {
            searched = query
            list.scrollToItem(0)
        }
    }
}

@Composable
private fun LazyItemScope.moves(): Modifier {
    val motion = MaterialTheme.foundation.motion
    return Modifier.animateItem(motion.expand(Motion.Decelerate), motion.expand(), motion.quick(Motion.Accelerate))
}

@Composable
private fun PickerRow(
    item: PickerItem,
    isCurrent: Boolean,
    indent: Dp,
    withChevrons: Boolean,
    modifier: Modifier,
    isFirst: Boolean,
    isLast: Boolean,
    onExpand: () -> Unit,
    onLongPress: (() -> Unit)?,
    longPressLabel: String?,
    onClick: () -> Unit,
) {
    val foundation = MaterialTheme.foundation
    val ink = if (isCurrent) MaterialTheme.colorScheme.onSecondaryContainer else foundation.colors.onBackground
    val muted = if (isCurrent) ink else foundation.colors.onBackgroundMuted
    val interactions = remember { MutableInteractionSource() }
    PickerFrame(
        modifier
            .segment(isFirst, isLast, selected = isCurrent, interactions = interactions)
            .combinedClickable(
                interactionSource = interactions,
                enabled = item.enabled,
                role = if (item.checked == null) Role.RadioButton else Role.Checkbox,
                onLongClick = onLongPress,
                onLongClickLabel = longPressLabel,
                onClick = onClick,
            ).semantics { if (item.checked == null) selected = isCurrent else toggleableState = item.checked }
            .padding(start = indent + if (withChevrons) 4.dp else 16.dp, end = 16.dp),
    ) {
        if (withChevrons) {
            if (item.expanded == null) Spacer(Modifier.width(CHEVRON_SLOT)) else Chevron(item.expanded, onExpand)
            Spacer(Modifier.width(4.dp))
        }
        Row(
            Modifier.weight(1f).alpha(if (item.enabled) 1f else DISABLED_CONTENT_ALPHA),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (item.checked != null) TriStateCheckbox(item.checked, onClick = null)
            Column(Modifier.weight(1f).padding(vertical = 6.dp)) {
                Text(item.name, Modifier.enabledText(item.enabled), style = foundation.type.lead, color = ink)
                if (item.path != null) {
                    Text(item.path, Modifier.enabledText(item.enabled), style = foundation.type.caption, color = muted)
                }
            }
            if (isCurrent) CurrentMark()
        }
    }
}

/** A target of its own beside the row, which keeps its place when it has nothing to open */
@Composable
private fun Chevron(
    expanded: Boolean,
    onExpand: () -> Unit,
) {
    val interactions = remember { MutableInteractionSource() }
    val label = stringResource(if (expanded) CommonString.collapse else CommonString.expand)
    Box(
        Modifier
            .size(CHEVRON_SLOT, ROW_HEIGHT)
            .clickable(interactionSource = interactions, role = Role.Button, onClick = onExpand)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) { DisclosureChevron(expanded) }
}

@Composable
private fun PickerFrame(
    modifier: Modifier,
    content: @Composable RowScope.() -> Unit,
) = Row(modifier.heightIn(min = ROW_HEIGHT), verticalAlignment = Alignment.CenterVertically, content = content)

private val ROW_HEIGHT = 48.dp
private val CHEVRON_SLOT = 40.dp

/** How far a level is indented. All levels together take no more than [DEEPEST_INDENT], until [LEAST_INDENT] is reached. */
private val INDENT = 16.dp
private val LEAST_INDENT = 8.dp
private val DEEPEST_INDENT = 64.dp
