// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki

import android.content.Context
import android.view.MotionEvent
import android.view.View
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.AbstractComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.util.lerp
import androidx.core.view.isGone
import com.ichi2.anki.BottomNavController.NavigationItem
import com.ichi2.anki.common.android.Animations
import com.ichi2.anki.navigation.steadily
import com.ichi2.compose.theme.AnkiDroidTheme
import com.ichi2.compose.theme.foundation
import com.ichi2.compose.ui.focusRing
import kotlin.math.ceil

/**
 * Material 3's navigation bar, as a Compose view placed by the existing nested-scroll behavior and
 * system-inset adapter.
 */
internal class DeckBottomBar(
    context: Context,
) : AbstractComposeView(context) {
    var selectedTab by mutableStateOf(NavigationItem.HOME)
    var onTabClick: (NavigationItem) -> Unit = {}

    val selectedItemId: Int get() = selectedTab.id

    /** Whether a screen of its own stands in front of the tabs. Their pages keep the bar's place free, so it is not [View.GONE]. */
    var isCovered = false
        private set

    init {
        setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
    }

    fun setCovered(covered: Boolean) {
        isCovered = covered
        alpha = if (covered) 0f else 1f
        if (!isGone) visibility = if (covered) INVISIBLE else VISIBLE
    }

    /** The bar fades with the page behind it, and never slides. It fades from where it is, if that was interrupted. */
    suspend fun fadeCovered(covered: Boolean) {
        isCovered = covered
        if (!covered && !isGone) visibility = VISIBLE
        val (from, to) = alpha to if (covered) 0f else 1f
        if (from != to && isShown && Animations.areAnimationsEnabled(context)) {
            val length = if (covered) FADE_OUT_MILLIS else FADE_IN_MILLIS
            steadily(length) { alpha = lerp(from, to, it / length) }
        }
        setCovered(covered)
    }

    /** Whether something on the tab's own page, such as its search, has taken the bar's place */
    fun setGone(gone: Boolean) {
        visibility =
            when {
                gone -> GONE
                isCovered -> INVISIBLE
                else -> VISIBLE
            }
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean = !isCovered && super.dispatchTouchEvent(event)

    @Composable
    override fun Content() {
        AnkiDroidTheme {
            val scheme = MaterialTheme.colorScheme
            val motion = MaterialTheme.foundation.motion
            val tabs = NavigationItem.entries
            val labels = tabs.map { it.title(context) }
            BoxWithConstraints(Modifier.fillMaxWidth().background(scheme.surfaceContainer)) {
                val margins = with(LocalDensity.current) { LABEL_MARGIN.roundToPx() } * 2
                val labelStyle = labelStyle(labels, constraints.maxWidth / tabs.size - margins)
                Row(Modifier.fillMaxWidth().selectableGroup()) {
                    tabs.forEachIndexed { index, tab ->
                        val selected = selectedTab == tab
                        // the pill grows out from the icon as the destination becomes current
                        val shown by animateFloatAsState(if (selected) 1f else 0f, motion.expand(), label = "navigation indicator")
                        val content by animateColorAsState(
                            if (selected) scheme.onSurface else scheme.onSurfaceVariant,
                            motion.timed(ICON_MILLIS),
                            label = "navigation item",
                        )
                        // as in Material 3's bar, a press, the mouse or focus shows on the pill, never across the label
                        val interactions = remember { MutableInteractionSource() }
                        Box(
                            Modifier
                                .weight(1f)
                                .heightIn(min = dimensionResource(R.dimen.bottom_bar_height))
                                .testTag("tab-${tab.tag}")
                                .selectable(selected, interactionSource = interactions, indication = null, role = Role.Tab) {
                                    onTabClick(tab)
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Column(
                                Modifier.padding(horizontal = LABEL_MARGIN, vertical = 12.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Box(
                                    Modifier
                                        .size(
                                            width = dimensionResource(R.dimen.bottom_bar_indicator_width),
                                            height = dimensionResource(R.dimen.bottom_bar_indicator_height),
                                        ).clip(CircleShape)
                                        .indication(interactions, ripple())
                                        .focusRing(interactions, CircleShape),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Box(
                                        Modifier
                                            .fillMaxHeight()
                                            .width(
                                                lerp(
                                                    dimensionResource(R.dimen.bottom_bar_indicator_height),
                                                    dimensionResource(R.dimen.bottom_bar_indicator_width),
                                                    shown,
                                                ),
                                            ).alpha(shown)
                                            .clip(CircleShape)
                                            .background(MaterialTheme.foundation.colors.navIndicator),
                                    )
                                    Crossfade(
                                        if (selected) tab.currentIcon else tab.icon,
                                        animationSpec = motion.timed(ICON_MILLIS),
                                        label = "navigation icon",
                                    ) { icon ->
                                        Icon(painterResource(icon), contentDescription = null, Modifier.size(24.dp), tint = content)
                                    }
                                }
                                Text(
                                    text = labels[index],
                                    style = labelStyle,
                                    color = content,
                                    fontWeight = if (selected) FontWeight.Bold else labelStyle.fontWeight,
                                    textAlign = TextAlign.Center,
                                    overflow = TextOverflow.Ellipsis,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/** How long an icon takes to fill, and to change its colour together with its label */
private const val ICON_MILLIS = 100

private const val FADE_OUT_MILLIS = 100
private const val FADE_IN_MILLIS = 150

/** Between a label and the edge of its tab */
private val LABEL_MARGIN = 3.dp

/** A label still wider than its tab at this size ends in an ellipsis */
private val SMALLEST_LABEL = 10.dp

/** The steps in pixels between the sizes that are tried for a label too wide for its tab */
private const val LABEL_STEP = 0.5f

/**
 * The style of the [labels], each at most [width] pixels wide: they grow with the text size until the widest fills its tab,
 * so none breaks inside a word. All have one size, so none looks less important than the others.
 */
@Composable
private fun labelStyle(
    labels: List<String>,
    width: Int,
): TextStyle {
    val style = MaterialTheme.foundation.type.label
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    return remember(labels, width, style, measurer, density) {
        with(density) {
            // in the weight of the current tab's label as well, so that a tap changes no size: either can be the wider one
            fun fits(sized: TextStyle) =
                listOf(sized, sized.copy(fontWeight = FontWeight.Bold)).all { weighted ->
                    labels.all { measurer.measure(it, weighted, softWrap = false, maxLines = 1).size.width <= width }
                }

            val fullSize = style.fontSize.toPx()
            val smallest = SMALLEST_LABEL.toPx()

            fun smaller(steps: Int): TextStyle {
                val size = smallest + steps * LABEL_STEP
                return style.copy(fontSize = size.toSp(), lineHeight = (style.lineHeight.toPx() * size / fullSize).toSp())
            }

            if (fullSize <= smallest || fits(style)) return@with style
            // each size is measured: a letter is a whole number of pixels wide, so a label does not shrink in proportion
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
