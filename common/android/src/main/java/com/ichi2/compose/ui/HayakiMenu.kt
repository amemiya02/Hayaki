// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.compose.ui

import androidx.annotation.DrawableRes
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.rememberTransition
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import com.ichi2.anki.common.android.R
import com.ichi2.compose.theme.DISABLED_CONTENT_ALPHA
import com.ichi2.compose.theme.Motion
import com.ichi2.compose.theme.enabledText
import com.ichi2.compose.theme.foundation

/**
 * One command of a [HayakiMenu].
 *
 * @param image an icon that is no resource, such as one of an Android menu item
 * @param iconTint null for the muted ink of every icon, [Color.Unspecified] for the icon's own colours
 * @param checked whether a setting of its own is on
 * @param selected whether it is the current one of several
 * @param destructive deletes something: drawn in Error Red. It belongs in a last group of its own.
 * @param submenu takes the menu's place instead of a command
 */
@Immutable
class MenuEntry(
    val label: String = "",
    @param:DrawableRes val icon: Int? = null,
    val image: ImageBitmap? = null,
    val iconTint: Color? = null,
    val checked: Boolean? = null,
    val selected: Boolean? = null,
    val enabled: Boolean = true,
    val destructive: Boolean = false,
    val submenu: List<List<MenuEntry>>? = null,
    val content: (@Composable () -> Unit)? = null,
    val onClick: () -> Unit = {},
) {
    internal val hasIcon get() = icon != null || image != null
}

/**
 * The commands of a screen, opened from a button: the only popup menu there is. The commands for one thing, such as a Deck,
 * open an action sheet instead.
 *
 * Put it in a `Box` with its button. It opens below the button's end corner, above it where there is no room, and stays 8dp
 * inside the window. Either all entries of a page have icons or none is drawn.
 *
 * It is a [Popup] of its own, not Material's `DropdownMenu`, which keeps 8dp of padding, a margin of 48dp and a scale
 * from 0.8 whatever it is given.
 *
 * @param groups related commands together, with a hairline between the groups. They may be empty while it is closed: what it
 * showed last stays while it fades.
 */
@Composable
fun HayakiMenu(
    expanded: Boolean,
    onDismiss: () -> Unit,
    groups: List<List<MenuEntry>>,
) {
    val state = remember { MutableTransitionState(false) }
    state.targetState = expanded
    val last = remember { LastShown() }
    if (expanded) last.groups = groups
    if (!state.currentState && !state.targetState) return

    val motion = MaterialTheme.foundation.motion
    val transition = rememberTransition(state, "menu")
    val progress by transition.animateFloat(
        transitionSpec = { if (targetState) motion.timed(OPEN, Motion.Decelerate) else motion.timed(CLOSE) },
        label = "menu",
    ) { if (it) 1f else 0f }
    val density = LocalDensity.current
    // as where its button is: a popup asks its window
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    var corner by remember { mutableStateOf(TransformOrigin(1f, 0f)) }
    Popup(
        popupPositionProvider = remember(density) { MenuPosition(density) { corner = it } },
        onDismissRequest = onDismiss,
        properties = PopupProperties(focusable = true),
    ) {
        MenuBox(
            last.groups,
            onDismiss,
            isRtl,
            Modifier.graphicsLayer {
                alpha = progress
                // it grows out of its button, and leaves without moving
                val scale = if (state.targetState) lerp(OPENING_SCALE, 1f, progress) else 1f
                scaleX = scale
                scaleY = scale
                transformOrigin = corner
            },
        )
    }
}

private class LastShown(
    var groups: List<List<MenuEntry>> = emptyList(),
)

@Composable
private fun MenuBox(
    groups: List<List<MenuEntry>>,
    onDismiss: () -> Unit,
    isRtl: Boolean,
    modifier: Modifier,
) {
    val foundation = MaterialTheme.foundation
    val scheme = MaterialTheme.colorScheme
    val (backKey, forwardKey) = if (isRtl) Key.DirectionRight to Key.DirectionLeft else Key.DirectionLeft to Key.DirectionRight
    val shape = foundation.shapes.large
    // by place, as the entries are new objects whenever what they say changes
    var opened by remember { mutableStateOf<Int?>(null) }
    var left by remember { mutableStateOf<Int?>(null) }
    val parent = opened?.let { groups.flatten().getOrNull(it) }?.takeIf { it.submenu != null }
    val page = (parent?.submenu ?: groups).filter { it.isNotEmpty() }
    val entries = page.flatten()
    val hasCustomRow = entries.any { it.content != null }
    val standardEntries = entries.filter { it.content == null }
    val withIcons = standardEntries.isNotEmpty() && standardEntries.all { it.hasIcon }
    val back = {
        left = opened
        opened = null
    }
    Column(
        modifier
            .background(scheme.surfaceContainer, shape)
            .border(foundation.shapes.hairline, foundation.colors.outline, shape)
            .clip(shape)
            .onKeyEvent {
                if (it.type != KeyEventType.KeyDown || it.key != backKey) return@onKeyEvent false
                if (parent == null) onDismiss() else back()
                true
            }.animateContentSize(foundation.motion.expand(), Alignment.TopEnd)
            .widthIn(MIN_WIDTH, if (hasCustomRow) MAX_CUSTOM_WIDTH else MAX_WIDTH)
            .width(IntrinsicSize.Max)
            .heightIn(max = menuMaxHeight()),
    ) {
        key(opened) {
            val focus = remember { FocusRequester() }
            val focused =
                if (parent == null) {
                    left?.takeIf { idx -> entries.getOrNull(idx)?.let { it.enabled && it.content == null } == true }
                } else {
                    null
                }
            val first = focused ?: entries.indexOfFirst { it.enabled && it.content == null }
            // takes the focus only while a keyboard is in use
            LaunchedEffect(Unit) { if (first >= 0) focus.requestFocus() }
            Column(Modifier.verticalScroll(rememberScrollState()).padding(MENU_PADDING)) {
                if (parent != null) SubmenuTitle(parent.label, back)
                var index = 0
                page.forEachIndexed { groupIndex, group ->
                    if (groupIndex > 0) {
                        HorizontalDivider(
                            Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                            thickness = foundation.shapes.hairline,
                            color = foundation.colors.outline,
                        )
                    }
                    for (entry in group) {
                        val place = index++
                        val custom = entry.content
                        if (custom != null) {
                            custom()
                        } else {
                            val choose = {
                                if (entry.submenu != null) {
                                    opened = place
                                } else {
                                    onDismiss()
                                    entry.onClick()
                                }
                            }
                            MenuRow(
                                entry,
                                withIcons,
                                Modifier
                                    .then(if (place == first) Modifier.focusRequester(focus) else Modifier)
                                    .onKeyEvent {
                                        val opens = entry.submenu != null && it.type == KeyEventType.KeyDown && it.key == forwardKey
                                        if (opens) choose()
                                        opens
                                    },
                                choose,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MenuRow(
    entry: MenuEntry,
    withIcon: Boolean,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    val foundation = MaterialTheme.foundation
    val muted = foundation.colors.onBackgroundMuted
    val ink = if (entry.destructive) MaterialTheme.colorScheme.error else foundation.colors.onBackground
    val alpha = if (entry.enabled) 1f else DISABLED_CONTENT_ALPHA
    val state =
        Modifier.semantics {
            role = if (entry.checked != null) Role.Checkbox else Role.Button
            entry.checked?.let { toggleableState = ToggleableState(it) }
            entry.selected?.let { selected = it }
        }
    MenuRowFrame(onClick, modifier.then(state), entry.enabled) {
        if (withIcon) {
            val tint = entry.iconTint ?: if (entry.destructive) ink else muted
            val size = Modifier.size(24.dp).alpha(alpha)
            if (entry.icon != null) {
                Icon(painterResource(entry.icon), null, size, tint)
            } else if (entry.image != null) {
                Icon(entry.image, null, size, tint)
            }
        }
        Text(
            entry.label,
            Modifier.weight(1f).enabledText(entry.enabled),
            style = foundation.type.lead,
            color = ink.copy(alpha = alpha),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        when {
            entry.checked == true || entry.selected == true ->
                Icon(painterResource(R.drawable.symbol_check), null, Modifier.size(18.dp), ink.copy(alpha = alpha))
            entry.submenu != null ->
                Icon(painterResource(R.drawable.symbol_chevron_right), null, Modifier.size(20.dp), muted.copy(alpha = alpha))
        }
    }
}

/** Names the submenu, and leads back to the menu */
@Composable
private fun SubmenuTitle(
    label: String,
    onBack: () -> Unit,
) {
    val foundation = MaterialTheme.foundation
    MenuRowFrame(onBack, Modifier.semantics { role = Role.Button }) {
        // a chevron to the start; the symbol itself mirrors
        Icon(
            painterResource(R.drawable.symbol_chevron_right),
            null,
            Modifier.size(24.dp).rotate(180f),
            foundation.colors.onBackgroundMuted,
        )
        Text(
            label,
            Modifier.weight(1f),
            style = foundation.type.lead,
            color = foundation.colors.onBackgroundMuted,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun MenuRowFrame(
    onClick: () -> Unit,
    modifier: Modifier,
    enabled: Boolean = true,
    content: @Composable RowScope.() -> Unit,
) {
    val foundation = MaterialTheme.foundation
    val interactions = remember { MutableInteractionSource() }
    // the box's corners less its padding
    val shape = foundation.shapes.medium
    Row(
        modifier
            .fillMaxWidth()
            .clip(shape)
            .focusRing(interactions, shape)
            .clickable(enabled = enabled, interactionSource = interactions, onClick = onClick)
            .heightIn(min = foundation.spacing.touchTarget)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

/** What the window shows, less the margin above and below. Longer menus scroll. */
@Composable
private fun menuMaxHeight() =
    with(LocalDensity.current) {
        val insets = WindowInsets.safeDrawing
        val height = LocalWindowInfo.current.containerSize.height - insets.getTop(this) - insets.getBottom(this)
        (height.toDp() - WINDOW_MARGIN * 2).coerceAtLeast(MIN_HEIGHT)
    }

/** @param onPlaced says out of which corner of the menu, the one next to its button, it grows */
internal class MenuPosition(
    density: Density,
    private val onPlaced: (TransformOrigin) -> Unit,
) : PopupPositionProvider {
    private val margin = with(density) { WINDOW_MARGIN.roundToPx() }
    private val gap = with(density) { BUTTON_GAP.roundToPx() }

    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize,
    ): IntOffset {
        val width = popupContentSize.width
        val height = popupContentSize.height
        val toLeft = anchorBounds.right - width
        val toRight = anchorBounds.left
        val fitsLeft = toLeft >= margin
        val fitsRight = toRight + width <= windowSize.width - margin
        // the end edges on one line, unless that side has no room and the other has
        val growsLeft = if (layoutDirection == LayoutDirection.Ltr) fitsLeft || !fitsRight else fitsLeft && !fitsRight
        val x = (if (growsLeft) toLeft else toRight).inWindow(width, windowSize.width)

        val below = anchorBounds.bottom + gap
        val above = anchorBounds.top - gap - height
        val opensBelow = below + height <= windowSize.height - margin || above < margin
        val y = (if (opensBelow) below else above).inWindow(height, windowSize.height)
        onPlaced(TransformOrigin(if (growsLeft) 1f else 0f, if (opensBelow) 0f else 1f))
        return IntOffset(x, y)
    }

    private fun Int.inWindow(
        size: Int,
        window: Int,
    ) = coerceIn(margin, maxOf(margin, window - margin - size))
}

private val MIN_WIDTH = 200.dp
private val MAX_WIDTH = 280.dp
private val MAX_CUSTOM_WIDTH = 340.dp
private val MIN_HEIGHT = 96.dp
private val MENU_PADDING = 4.dp
private val WINDOW_MARGIN = 8.dp
private val BUTTON_GAP = 4.dp

private const val OPEN = 120
private const val CLOSE = 80
private const val OPENING_SCALE = 0.92f
