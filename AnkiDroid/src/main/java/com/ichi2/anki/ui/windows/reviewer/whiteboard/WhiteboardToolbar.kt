// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.ui.windows.reviewer.whiteboard

import android.content.Context
import android.graphics.Rect
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.animation.DecelerateInterpolator
import android.widget.LinearLayout
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.ComposeView
import androidx.core.view.ViewCompat
import androidx.core.view.marginLeft
import androidx.core.view.marginRight
import com.ichi2.anki.common.android.Animations
import com.ichi2.anki.common.utils.dp
import com.ichi2.anki.utils.ext.setDuration
import com.ichi2.compose.theme.AnkiDroidTheme
import kotlin.math.abs
import kotlin.time.Duration.Companion.milliseconds

/**
 * Floating tools configuration bar to be used along [WhiteboardView] (S-13).
 * Supports dragging perpendicular to hide/show and dragging toward the left, right, or bottom edge
 * of the Card to snap alignment cleanly while respecting [Animations.areAnimationsEnabled].
 */
class WhiteboardToolbar : LinearLayout {
    private val dragHandler = DragHandler()
    private var currentAlignment: ToolbarAlignment = ToolbarAlignment.BOTTOM
    private val controls = ComposeView(context)

    constructor(context: Context) : this(context, null)
    constructor(context: Context, attrs: AttributeSet?) : this(context, attrs, 0)
    constructor(context: Context, attrs: AttributeSet?, defStyleAttr: Int) : super(context, attrs, defStyleAttr) {
        addView(controls, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT))
    }

    fun setControls(content: @Composable () -> Unit) = controls.setContent { AnkiDroidTheme { content() } }

    var onToolbarVisibilityChanged: ((isShown: Boolean) -> Unit)? = null

    /** Called when dragging moves the floating bar to a different edge (BOTTOM, LEFT, or RIGHT). */
    var onAlignmentChanged: ((ToolbarAlignment) -> Unit)? = null

    /**
     * Disables gesture swipe of docked whiteboard toolbar on the side on layout change
     * While this code does attempt to set exclusion rect when ToolbarAlignment.BOTTOM,
     *  no effect occurs as bottom screen gestures cannot be opted out of
     * https://developer.android.com/develop/ui/views/touch-and-input/gestures/gesturenav#kotlin
     */
    private val boundingBox: Rect = Rect()
    private val exclusions = listOf(boundingBox)

    override fun onLayout(
        changed: Boolean,
        left: Int,
        top: Int,
        right: Int,
        bottom: Int,
    ) {
        super.onLayout(changed, left, top, right, bottom)
        if (!changed) return
        when (currentAlignment) {
            ToolbarAlignment.LEFT -> boundingBox.set(left - marginLeft, top, right, bottom)
            ToolbarAlignment.RIGHT -> boundingBox.set(left, top, right + marginRight, bottom)
            ToolbarAlignment.BOTTOM -> boundingBox.set(0, 0, 0, 0)
        }
        ViewCompat.setSystemGestureExclusionRects(this, exclusions)
    }

    fun setAlignment(alignment: ToolbarAlignment) {
        currentAlignment = alignment
        translationX = 0f
        translationY = 0f
        // Keep a transparent drag handle toward the canvas even when the controls are hidden.
        val handle = 32.dp.toPx(context)
        setPadding(
            if (alignment == ToolbarAlignment.RIGHT) handle else 0,
            if (alignment == ToolbarAlignment.BOTTOM) handle else 0,
            if (alignment == ToolbarAlignment.LEFT) handle else 0,
            0,
        )
    }

    /**
     * Animates the toolbar to its hidden (peeking) state.
     */
    fun hide() =
        post {
            if (!isAttachedToWindow) return@post
            dragHandler.hide()
        }

    /**
     * Animates the toolbar to its fully visible state.
     */
    fun show() =
        post {
            if (!isAttachedToWindow) return@post
            dragHandler.show()
        }

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        val intercepted = dragHandler.onInterceptTouchEvent(ev)
        return dragHandler.isHidden || intercepted || super.onInterceptTouchEvent(ev)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean = dragHandler.onTouchEvent(event) || super.onTouchEvent(event)

    private enum class DragMode { NONE, HIDE, REPOSITION }

    private inner class DragHandler {
        var isHidden = false
            private set

        private var dragStartX = 0f
        private var dragStartY = 0f
        private var initialTranslationX = 0f
        private var initialTranslationY = 0f
        private var downInHandle = false
        private var dragMode = DragMode.NONE
        private val peekSize = 6.dp.toPx(context)
        private val handleSize = 32.dp.toPx(context)
        private val handleHitZone = 40.dp.toPx(context)
        private val touchSlop by lazy { ViewConfiguration.get(context).scaledTouchSlop }

        private val maxTranslation: Float
            get() {
                val lp = layoutParams as? MarginLayoutParams
                return when (currentAlignment) {
                    ToolbarAlignment.BOTTOM -> height + (lp?.bottomMargin ?: 0) - (peekSize + handleSize)
                    ToolbarAlignment.LEFT -> width + (lp?.leftMargin ?: 0) - (peekSize + handleSize)
                    ToolbarAlignment.RIGHT -> width + (lp?.rightMargin ?: 0) - (peekSize + handleSize)
                }.coerceAtLeast(0).toFloat()
            }

        private fun isPointInHandle(ev: MotionEvent): Boolean {
            if (isHidden) return false
            return when (currentAlignment) {
                ToolbarAlignment.BOTTOM -> {
                    val rtl = layoutDirection == LAYOUT_DIRECTION_RTL
                    if (rtl) ev.x >= width - handleHitZone else ev.x <= handleHitZone
                }
                ToolbarAlignment.LEFT, ToolbarAlignment.RIGHT -> ev.y <= handleHitZone
            }
        }

        private fun isPerpendicularHideSwipe(
            dx: Float,
            dy: Float,
        ): Boolean =
            when (currentAlignment) {
                ToolbarAlignment.BOTTOM -> dy > 0f && abs(dy) > abs(dx)
                ToolbarAlignment.LEFT -> dx < 0f && abs(dx) > abs(dy)
                ToolbarAlignment.RIGHT -> dx > 0f && abs(dx) > abs(dy)
            }

        fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    dragStartX = ev.rawX
                    dragStartY = ev.rawY
                    initialTranslationX = translationX
                    initialTranslationY = translationY
                    downInHandle = isPointInHandle(ev)
                    dragMode = DragMode.NONE
                    // Let children handle the initial down event (e.g. clicks)
                    return false
                }
                MotionEvent.ACTION_MOVE -> {
                    if (dragMode != DragMode.NONE) return true
                    val dx = ev.rawX - dragStartX
                    val dy = ev.rawY - dragStartY

                    val perpendicular =
                        when (currentAlignment) {
                            ToolbarAlignment.BOTTOM -> abs(dy) > touchSlop && abs(dy) > abs(dx)
                            ToolbarAlignment.LEFT, ToolbarAlignment.RIGHT -> abs(dx) > touchSlop && abs(dx) > abs(dy)
                        }
                    if (!isHidden && downInHandle && (abs(dx) > touchSlop || abs(dy) > touchSlop)) {
                        dragMode = if (isPerpendicularHideSwipe(dx, dy)) DragMode.HIDE else DragMode.REPOSITION
                        return true
                    }
                    if (perpendicular) {
                        dragMode = DragMode.HIDE
                        return true
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    dragMode = DragMode.NONE
                    downInHandle = false
                }
            }
            return false
        }

        fun onTouchEvent(event: MotionEvent): Boolean {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    dragStartX = event.rawX
                    dragStartY = event.rawY
                    initialTranslationX = translationX
                    initialTranslationY = translationY
                    downInHandle = isPointInHandle(event)
                    dragMode = if (isHidden) DragMode.HIDE else DragMode.NONE
                    return true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - dragStartX
                    val dy = event.rawY - dragStartY
                    if (dragMode == DragMode.NONE && (abs(dx) > touchSlop || abs(dy) > touchSlop)) {
                        dragMode =
                            if (!isHidden && downInHandle && !isPerpendicularHideSwipe(dx, dy)) {
                                DragMode.REPOSITION
                            } else {
                                DragMode.HIDE
                            }
                    }
                    when (dragMode) {
                        DragMode.REPOSITION -> {
                            translationX = initialTranslationX + dx
                            translationY = initialTranslationY + dy
                        }
                        DragMode.HIDE -> updateTranslation(dx, dy)
                        DragMode.NONE -> Unit
                    }
                    return true
                }
                MotionEvent.ACTION_CANCEL -> {
                    dragMode = DragMode.NONE
                    downInHandle = false
                    // Interrupted gesture: restore the toolbar's previous state without teleporting or flipping visibility.
                    if (isHidden) hide() else show()
                    return true
                }
                MotionEvent.ACTION_UP -> {
                    val mode = dragMode
                    val dx = event.rawX - dragStartX
                    val dy = event.rawY - dragStartY
                    dragMode = DragMode.NONE
                    downInHandle = false
                    if (mode == DragMode.REPOSITION) {
                        val targetEdge = edgeDropTarget(event, dx, dy)
                        if (targetEdge != null && targetEdge != currentAlignment) {
                            isHidden = false
                            translationX = 0f
                            translationY = 0f
                            onAlignmentChanged?.invoke(targetEdge)
                            onToolbarVisibilityChanged?.invoke(true)
                        } else {
                            show()
                        }
                    } else {
                        snapToNearestState()
                    }
                    return true
                }
            }
            return false
        }

        /** Snaps to left/right/bottom only when a reposition drag moved the bar toward another edge. */
        private fun edgeDropTarget(
            event: MotionEvent,
            dx: Float,
            dy: Float,
        ): ToolbarAlignment? {
            if (isHidden) return null
            val container = parent as? View ?: return null
            if (container.width <= 0 || container.height <= 0) return null
            val loc = IntArray(2)
            container.getLocationOnScreen(loc)
            val localX = event.rawX - loc[0]
            val localY = event.rawY - loc[1]
            val edgeBandX = container.width * EDGE_SNAP_FRACTION
            val edgeBandY = container.height * (1f - EDGE_SNAP_FRACTION)
            return when {
                localY >= edgeBandY && dy > handleSize && currentAlignment != ToolbarAlignment.BOTTOM -> ToolbarAlignment.BOTTOM
                localX <= edgeBandX && dx < -handleSize && currentAlignment != ToolbarAlignment.LEFT -> ToolbarAlignment.LEFT
                localX >= container.width - edgeBandX && dx > handleSize && currentAlignment != ToolbarAlignment.RIGHT ->
                    ToolbarAlignment.RIGHT
                else -> null
            }
        }

        private fun updateTranslation(
            dx: Float,
            dy: Float,
        ) {
            val maxTrans = maxTranslation
            when (currentAlignment) {
                ToolbarAlignment.BOTTOM -> {
                    val newTrans = (initialTranslationY + dy).coerceIn(-maxTrans, maxTrans)
                    translationY = newTrans
                }
                ToolbarAlignment.LEFT -> {
                    val newTrans = (initialTranslationX + dx).coerceIn(-maxTrans, maxTrans)
                    translationX = newTrans
                }
                ToolbarAlignment.RIGHT -> {
                    val newTrans = (initialTranslationX + dx).coerceIn(-maxTrans, maxTrans)
                    translationX = newTrans
                }
            }
        }

        fun show() {
            isHidden = false
            animateTo(targetX = 0f, targetY = 0f)
            onToolbarVisibilityChanged?.invoke(true)
        }

        fun hide() {
            isHidden = true
            val maxTrans = maxTranslation
            when (currentAlignment) {
                ToolbarAlignment.BOTTOM -> animateTo(targetX = 0f, targetY = maxTrans)
                ToolbarAlignment.LEFT -> animateTo(targetX = -maxTrans, targetY = 0f)
                ToolbarAlignment.RIGHT -> animateTo(targetX = maxTrans, targetY = 0f)
            }
            onToolbarVisibilityChanged?.invoke(false)
        }

        private fun animateTo(
            targetX: Float,
            targetY: Float,
        ) {
            if (!Animations.areAnimationsEnabled(context)) {
                animate().cancel()
                translationX = targetX
                translationY = targetY
                return
            }
            animate()
                .setDuration(SETTLE_MILLIS.milliseconds)
                .setInterpolator(DecelerateInterpolator())
                .translationX(targetX)
                .translationY(targetY)
                .start()
        }

        /**
         * Hides the toolbar if nearer the edge of the layout than the toolbar original position,
         * which is determined by moving more than >50% of the total distance between the toolbar
         * farthest limit and the layout's edge.
         */
        private fun snapToNearestState() {
            val maxTrans = maxTranslation
            val shouldShow =
                when (currentAlignment) {
                    ToolbarAlignment.BOTTOM -> translationY <= maxTrans / 2
                    ToolbarAlignment.LEFT -> translationX >= -maxTrans / 2
                    ToolbarAlignment.RIGHT -> translationX <= maxTrans / 2
                }

            if (shouldShow) show() else hide()
        }
    }

    private companion object {
        const val SETTLE_MILLIS = 200
        const val EDGE_SNAP_FRACTION = 0.22f
    }
}
