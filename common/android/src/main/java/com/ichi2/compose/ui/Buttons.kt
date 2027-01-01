// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.compose.ui

import androidx.annotation.DrawableRes
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.ichi2.anki.common.android.R
import com.ichi2.compose.theme.DISABLED_CONTAINER_ALPHA
import com.ichi2.compose.theme.DISABLED_CONTENT_ALPHA
import com.ichi2.compose.theme.Haptic
import com.ichi2.compose.theme.Motion
import com.ichi2.compose.theme.enabledText
import com.ichi2.compose.theme.foundation
import com.ichi2.compose.theme.perform

/** [Small] in bars, cards, sheets and dialogs: 40dp, in a target of 48dp. [Large] for what a page is for. */
enum class ButtonSize { Small, Large }

/**
 * The main action, in the accent: one per screen.
 *
 * @param busy its own work runs: a ring takes the label's place, and the width stays
 * @param lines more than one only where the button has the whole width and its label may be long
 */
@Composable
fun PrimaryButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    @DrawableRes icon: Int? = null,
    size: ButtonSize = ButtonSize.Small,
    enabled: Boolean = true,
    busy: Boolean = false,
    lines: Int = 1,
) {
    val scheme = MaterialTheme.colorScheme
    LabelledButton(label, onClick, modifier, icon, size, enabled, busy, lines, container = scheme.primary, content = scheme.onPrimary)
}

/** Another action beside the main one, on Soft Slate */
@Composable
fun TonalButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    @DrawableRes icon: Int? = null,
    size: ButtonSize = ButtonSize.Small,
    enabled: Boolean = true,
    busy: Boolean = false,
    lines: Int = 1,
) {
    val scheme = MaterialTheme.colorScheme
    LabelledButton(
        label,
        onClick,
        modifier,
        icon,
        size,
        enabled,
        busy,
        lines,
        container = scheme.secondaryContainer,
        content = scheme.onSecondaryContainer,
    )
}

/** What cannot be taken back, in Error Red and with a warning before its name, so that it is never mistaken for the safe choice */
@Composable
fun DestructiveButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    busy: Boolean = false,
    lines: Int = 1,
) {
    val scheme = MaterialTheme.colorScheme
    LabelledButton(
        label,
        onClick,
        modifier,
        R.drawable.symbol_warning,
        ButtonSize.Small,
        enabled,
        busy,
        lines,
        container = scheme.error,
        content = scheme.onError,
    )
}

/** A quiet action: its name in the accent */
@Composable
fun TextAction(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    @DrawableRes icon: Int? = null,
    enabled: Boolean = true,
    busy: Boolean = false,
    lines: Int = 1,
) = LabelledButton(
    label,
    onClick,
    modifier,
    icon,
    ButtonSize.Small,
    enabled,
    busy,
    lines,
    container = Color.Transparent,
    content = MaterialTheme.colorScheme.primary,
)

/**
 * The main action of a page, docked at its lower edge where the answer area is while studying.
 *
 * @param insets what the system takes from that edge, if the page has not left room for it
 */
@Composable
fun DockedAction(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    @DrawableRes icon: Int? = null,
    enabled: Boolean = true,
    busy: Boolean = false,
    insets: WindowInsets = WindowInsets.navigationBars,
) {
    val view = LocalView.current
    val spacing = MaterialTheme.foundation.spacing
    Box(
        modifier
            .fillMaxWidth()
            .windowInsetsPadding(insets.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))
            .padding(start = spacing.screenMargin, top = 12.dp, end = spacing.screenMargin, bottom = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        PrimaryButton(
            label,
            onClick = {
                view.perform(Haptic.MAIN_ACTION)
                onClick()
            },
            Modifier.widthIn(max = DOCKED_WIDTH).fillMaxWidth().heightIn(min = spacing.answerButton),
            icon,
            ButtonSize.Large,
            enabled,
            busy,
        )
    }
}

@Composable
private fun LabelledButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier,
    @DrawableRes icon: Int?,
    size: ButtonSize,
    enabled: Boolean,
    busy: Boolean,
    lines: Int,
    container: Color,
    content: Color,
) {
    val foundation = MaterialTheme.foundation
    val isLarge = size == ButtonSize.Large
    val isFilled = container != Color.Transparent
    val interactions = remember { MutableInteractionSource() }
    val focused by interactions.collectIsFocusedAsState()
    val pressed by interactions.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed && isLarge) Motion.PRESSED_BUTTON else 1f, foundation.motion.press(), label = "press")
    val side: Dp = if (isFilled) 24.dp else 12.dp
    Button(
        // the button keeps its colours while it works, but does not start its work again
        onClick = { if (!busy) onClick() },
        modifier =
            modifier
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                }.heightIn(min = if (isLarge) foundation.spacing.primaryButton else foundation.spacing.secondaryButton),
        enabled = enabled,
        shape = if (isLarge) foundation.shapes.large else foundation.shapes.button,
        colors =
            ButtonDefaults.buttonColors(
                containerColor = container,
                contentColor = content,
                disabledContainerColor =
                    if (isFilled) foundation.colors.onBackground.copy(alpha = DISABLED_CONTAINER_ALPHA) else Color.Transparent,
                disabledContentColor = foundation.colors.onBackground.copy(alpha = DISABLED_CONTENT_ALPHA),
            ),
        elevation = null,
        // the accent's ring is not seen on the accent
        border = if (focused) BorderStroke(FOCUS_RING, if (isFilled) content else MaterialTheme.colorScheme.primary) else null,
        contentPadding = PaddingValues(start = if (icon == null) side else ICON_SIDE, top = 4.dp, end = side, bottom = 4.dp),
        interactionSource = interactions,
    ) {
        Box(contentAlignment = Alignment.Center) {
            Row(
                Modifier.alpha(if (busy) 0f else 1f),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (icon != null) Icon(painterResource(icon), contentDescription = null, Modifier.size(20.dp))
                Text(
                    label,
                    Modifier.enabledText(enabled),
                    style = if (isLarge) foundation.type.answer else foundation.type.button,
                    textAlign = TextAlign.Center,
                    maxLines = lines,
                    softWrap = lines > 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (busy) {
                // as large as the name, however short that is
                Box(Modifier.matchParentSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(Modifier.requiredSize(20.dp), color = content, strokeWidth = 2.dp)
                }
            }
        }
    }
}

/** At the side of a button's icon */
private val ICON_SIDE = 16.dp

/** A wider button would be a bar */
private val DOCKED_WIDTH = 640.dp
