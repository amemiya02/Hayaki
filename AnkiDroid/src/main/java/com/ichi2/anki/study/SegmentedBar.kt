// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.study

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.ichi2.compose.theme.Motion
import com.ichi2.compose.theme.foundation

/** One proportional slice of a [SegmentedBar]. */
internal data class BarSegment(
    val count: Int,
    val color: Color,
)

/** One entry in a [QueueLegend] beside a [SegmentedBar]. */
internal data class LegendItem(
    val label: AnnotatedString,
    val dotColor: Color,
    val isZero: Boolean = false,
)

/**
 * The shared 6dp segmented bar used on Finished, the Today strip, and a Deck's page:
 * 2dp gaps between non-empty segments, round outer ends, widths by share with a 4dp floor.
 *
 * @param animateFillOnce sweeps from 0 to full width once over 400ms (Finished session card)
 * @param animateShares smoothly transitions segment weights over 300ms when counts change
 */
@Composable
internal fun SegmentedBar(
    segments: List<BarSegment>,
    modifier: Modifier = Modifier,
    animateFillOnce: Boolean = false,
    animateShares: Boolean = false,
) {
    val motion = MaterialTheme.foundation.motion
    val total = segments.sumOf { it.count.coerceAtLeast(0) }.coerceAtLeast(1)
    val shares =
        segments.mapIndexed { index, segment ->
            val target = segment.count.coerceAtLeast(0).toFloat() / total
            if (animateShares && motion.enabled) {
                val animated by animateFloatAsState(
                    targetValue = target,
                    animationSpec = motion.timed(SHARE_TRANSITION_MILLIS),
                    label = "bar segment $index",
                )
                animated
            } else {
                target
            }
        }
    val reveal = remember { Animatable(if (animateFillOnce && motion.enabled) 0f else 1f) }
    LaunchedEffect(animateFillOnce, motion.enabled) {
        if (animateFillOnce && motion.enabled) {
            reveal.animateTo(1f, motion.timed(FILL_ONCE_MILLIS, Motion.Decelerate))
        } else {
            reveal.snapTo(1f)
        }
    }
    val trackColor = MaterialTheme.foundation.colors.outline
    Canvas(
        modifier
            .fillMaxWidth()
            .height(BAR_HEIGHT)
            .clip(CircleShape),
    ) {
        val active =
            segments
                .zip(shares)
                .filter { (segment, share) -> segment.count > 0 || (animateShares && share > MIN_VISIBLE_SHARE) }
        if (active.isEmpty()) {
            drawRect(color = trackColor)
            return@Canvas
        }
        val gapPx = SEGMENT_GAP.toPx()
        val minWidthPx = MIN_SEGMENT_WIDTH.toPx()
        val totalGap = gapPx * (active.size - 1)
        val available = (size.width - totalGap).coerceAtLeast(0f)
        val shareSum = active.sumOf { it.second.toDouble() }.toFloat().coerceAtLeast(MIN_VISIBLE_SHARE)
        val rawWidths = active.map { (_, share) -> (available * (share / shareSum)).coerceAtLeast(minWidthPx) }
        val widthSum = rawWidths.sum()
        val scale = if (widthSum > available && widthSum > 0f) available / widthSum else 1f
        val widths = rawWidths.map { it * scale }

        val isRtl = layoutDirection == LayoutDirection.Rtl
        val progress = reveal.value.coerceIn(0f, 1f)
        val clipLeft = if (isRtl) size.width * (1f - progress) else 0f
        val clipRight = if (isRtl) size.width else size.width * progress
        clipRect(left = clipLeft, top = 0f, right = clipRight, bottom = size.height) {
            var x = if (isRtl) size.width else 0f
            active.forEachIndexed { index, (segment, _) ->
                val w = widths[index]
                val left = if (isRtl) x - w else x
                drawRect(
                    color = segment.color,
                    topLeft = Offset(left, 0f),
                    size = Size(w, size.height),
                )
                x = if (isRtl) left - gapPx else left + w + gapPx
            }
        }
    }
}

/**
 * The shared legend beneath a [SegmentedBar]: 8dp dot, 6dp gap, 14/20 text.
 * Non-zero entries use Ink at 500 weight (or styled spans); zero entries use Muted at 400 weight
 * with their dot at 40% alpha.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun QueueLegend(
    items: List<LegendItem>,
    modifier: Modifier = Modifier,
    leading: (@Composable () -> Unit)? = null,
) {
    val foundation = MaterialTheme.foundation
    val baseStyle = foundation.type.body.copy(fontFeatureSettings = "tnum")
    val ink = foundation.colors.onBackground
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    FlowRow(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (leading != null) leading()
        for (item in items) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier
                        .size(8.dp)
                        .background(
                            color = if (item.isZero) item.dotColor.copy(alpha = ZERO_DOT_ALPHA) else item.dotColor,
                            shape = CircleShape,
                        ),
                )
                val hasExplicitSpans = item.label.spanStyles.isNotEmpty()
                Text(
                    text = item.label,
                    style =
                        if (hasExplicitSpans || item.isZero) {
                            baseStyle
                        } else {
                            baseStyle.copy(fontWeight = FontWeight.Medium)
                        },
                    color = if (hasExplicitSpans || item.isZero) muted else ink,
                )
            }
        }
    }
}

private val BAR_HEIGHT = 6.dp
private val SEGMENT_GAP = 2.dp
private val MIN_SEGMENT_WIDTH = 4.dp
private const val ZERO_DOT_ALPHA = 0.4f
private const val FILL_ONCE_MILLIS = 400
private const val SHARE_TRANSITION_MILLIS = 300
private const val MIN_VISIBLE_SHARE = 0.001f
