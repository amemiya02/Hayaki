// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.browser

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ichi2.anki.R
import com.ichi2.compose.theme.DISABLED_CONTENT_ALPHA
import com.ichi2.compose.theme.foundation
import kotlin.math.ceil

/**
 * Replaces the navigation bar while rows are selected: Bar colour, the same 80dp height plus
 * the system inset, 24dp icons, and labels sized together so none breaks inside a word.
 */
@Composable
internal fun BrowserSelectionBar(
    enabled: Boolean,
    actions: List<BrowserSelectionShortcut>,
    modifier: Modifier = Modifier,
) {
    val foundation = MaterialTheme.foundation
    val colors = foundation.colors
    val labels = remember(actions) { actions.map(BrowserSelectionShortcut::label) }
    BoxWithConstraints(
        modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .windowInsetsPadding(WindowInsets.navigationBars.only(WindowInsetsSides.Bottom)),
    ) {
        val margins = with(LocalDensity.current) { LABEL_MARGIN.roundToPx() } * 2
        val itemWidth = (constraints.maxWidth / actions.size.coerceAtLeast(1) - margins).coerceAtLeast(0)
        val labelStyle = selectionLabelStyle(labels, itemWidth)
        Row(Modifier.fillMaxWidth()) {
            for (item in actions) {
                Box(
                    modifier =
                        Modifier
                            .weight(1f)
                            .heightIn(min = dimensionResource(R.dimen.bottom_bar_height))
                            .clickable(enabled = enabled, role = Role.Button, onClick = item.action)
                            .semantics { contentDescription = item.description },
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        Modifier.padding(horizontal = LABEL_MARGIN, vertical = 12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        val iconTint =
                            if (enabled) {
                                colors.onBackgroundMuted
                            } else {
                                colors.onBackgroundMuted.copy(alpha = DISABLED_CONTENT_ALPHA)
                            }
                        val textColor =
                            if (enabled) {
                                colors.onBackground
                            } else {
                                colors.onBackground.copy(alpha = DISABLED_CONTENT_ALPHA)
                            }
                        Icon(painterResource(item.icon), null, Modifier.size(24.dp), tint = iconTint)
                        Text(
                            text = item.label,
                            style = labelStyle,
                            color = textColor,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.clearAndSetSemantics {},
                        )
                    }
                }
            }
        }
    }
}

private val LABEL_MARGIN = 3.dp
private val SMALLEST_LABEL = 10.dp
private const val LABEL_STEP = 0.5f

/** Sizes [labels] together to fit [width], matching [com.ichi2.anki.DeckBottomBar]. */
@Composable
private fun selectionLabelStyle(
    labels: List<String>,
    width: Int,
): TextStyle {
    val style = MaterialTheme.foundation.type.label
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    return remember(labels, width, style, measurer, density) {
        with(density) {
            fun fits(sized: TextStyle) = labels.all { measurer.measure(it, sized, softWrap = false, maxLines = 1).size.width <= width }

            val fullSize = style.fontSize.toPx()
            val smallest = SMALLEST_LABEL.toPx()

            fun smaller(steps: Int): TextStyle {
                val size = smallest + steps * LABEL_STEP
                return style.copy(fontSize = size.toSp(), lineHeight = (style.lineHeight.toPx() * size / fullSize).toSp())
            }

            if (fullSize <= smallest || width <= 0 || fits(style)) return@with style
            var fitting = 0
            var tooLarge = ceil((fullSize - smallest) / LABEL_STEP).toInt()
            while (tooLarge - fitting > 1) {
                val steps = (fitting + tooLarge) / 2
                if (fits(smaller(steps))) fitting = steps else tooLarge = steps
            }
            smaller(fitting)
        }
    }
}

internal data class BrowserSelectionShortcut(
    val label: String,
    val description: String,
    val icon: Int,
    val action: () -> Unit,
)
