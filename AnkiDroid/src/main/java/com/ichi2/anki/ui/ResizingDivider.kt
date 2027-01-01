// SPDX-License-Identifier: GPL-3.0-or-later
// SPDX-FileCopyrightText: Copyright (c) 2025 Hari Srinivasan <harisrini21@gmail.com>

package com.ichi2.anki.ui

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.os.Build
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.PointerIcon
import android.view.View
import androidx.annotation.ColorInt
import androidx.core.graphics.ColorUtils
import com.ichi2.anki.common.android.Animations
import com.ichi2.anki.common.android.R
import com.ichi2.anki.common.utils.android.getColorFromAttr
import com.ichi2.anki.common.utils.dp
import com.ichi2.compose.theme.Motion

/**
 * The space between two panes, in the page's own colour, with the handle that moves it. [ResizablePaneManager] does the
 * moving, by finger, mouse or arrow keys.
 */
class ResizingDivider
    @JvmOverloads
    constructor(
        context: Context,
        attrs: AttributeSet? = null,
        defStyleAttr: Int = 0,
    ) : View(context, attrs, defStyleAttr) {
        @ColorInt private val idle = getColorFromAttr(context, com.google.android.material.R.attr.colorOutline)

        @ColorInt private val hovered = getColorFromAttr(context, R.attr.foundationOnBackgroundMuted)

        @ColorInt private val accent = getColorFromAttr(context, R.attr.foundationEmphasis)

        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private var growth = 0f
        private var growing: ValueAnimator? = null

        /** The handle is larger, and in the accent, while the divider moves */
        var isDragged = false
            set(value) {
                if (field == value) return
                field = value
                growing?.cancel()
                val end = if (value) 1f else 0f
                if (!Animations.areAnimationsEnabled(context)) {
                    growth = end
                    invalidate()
                    return
                }
                growing =
                    ValueAnimator.ofFloat(growth, end).apply {
                        duration = Motion.STATE.toLong()
                        addUpdateListener {
                            growth = it.animatedValue as Float
                            invalidate()
                        }
                        start()
                    }
            }

        init {
            isFocusable = true
            // the ring below is the one that everything else has
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) defaultFocusHighlightEnabled = false
            contentDescription = context.getString(R.string.pane_divider)
            pointerIcon = PointerIcon.getSystemIcon(context, PointerIcon.TYPE_HORIZONTAL_DOUBLE_ARROW)
        }

        override fun onHoverEvent(event: MotionEvent): Boolean {
            if (!isEnabled) return super.onHoverEvent(event)
            when (event.actionMasked) {
                MotionEvent.ACTION_HOVER_ENTER -> isHovered = true
                MotionEvent.ACTION_HOVER_EXIT -> isHovered = false
            }
            return true
        }

        override fun onHoverChanged(hovered: Boolean) {
            super.onHoverChanged(hovered)
            invalidate()
        }

        override fun onFocusChanged(
            gainFocus: Boolean,
            direction: Int,
            previouslyFocusedRect: Rect?,
        ) {
            super.onFocusChanged(gainFocus, direction, previouslyFocusedRect)
            invalidate()
        }

        override fun onDraw(canvas: Canvas) {
            paint.style = Paint.Style.FILL
            paint.color = ColorUtils.blendARGB(if (isHovered) hovered else idle, accent, growth)
            canvas.drawHandle(4 + 2 * growth, 48 + 8 * growth)
            if (!isFocused) return
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 2 * resources.displayMetrics.density
            paint.color = accent
            canvas.drawHandle(14 + 2 * growth, 58 + 8 * growth)
        }

        /** A round bar in the middle, [widthDp] by [heightDp] */
        private fun Canvas.drawHandle(
            widthDp: Float,
            heightDp: Float,
        ) {
            val density = resources.displayMetrics.density
            val halfWidth = widthDp * density / 2
            val halfHeight = heightDp * density / 2
            val x = this@ResizingDivider.width / 2f
            val y = this@ResizingDivider.height / 2f
            drawRoundRect(x - halfWidth, y - halfHeight, x + halfWidth, y + halfHeight, halfWidth, halfWidth, paint)
        }

        companion object {
            /** How far apart the panes are */
            fun width(context: Context): Int = 24.dp.toPx(context)
        }
    }
