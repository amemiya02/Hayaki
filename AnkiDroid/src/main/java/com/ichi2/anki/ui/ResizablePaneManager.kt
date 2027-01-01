// SPDX-License-Identifier: GPL-3.0-or-later
// SPDX-FileCopyrightText: Copyright (c) 2025 Hari Srinivasan <harisrini21@gmail.com>

package com.ichi2.anki.ui

import android.content.SharedPreferences
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.widget.LinearLayout
import androidx.core.content.edit
import androidx.core.view.doOnPreDraw
import com.ichi2.anki.common.utils.dp
import timber.log.Timber

/**
 * Helper class to manage resizable panes in a X-large layouts
 * Allows for dragging to resize panes and saves the pane states in SharedPreferences
 */
class ResizablePaneManager(
    private val parentLayout: LinearLayout,
    private val divider: ResizingDivider,
    private val startPane: View,
    private val endPane: View,
    private val sharedPrefs: SharedPreferences,
    private val startPaneWeightKey: String,
    private val endPaneWeightKey: String,
    private val onResizingChanged: (Boolean) -> Unit = {},
) {
    init {
        setupResizableDivider()
    }

    private fun setupResizableDivider() {
        // Load saved weights if available
        loadSavedWeights()
        parentLayout.doOnPreDraw { clampWeights() }
        parentLayout.addOnLayoutChangeListener { _, left, _, right, _, oldLeft, _, oldRight, _ ->
            if (right - left != oldRight - oldLeft) parentLayout.doOnPreDraw { clampWeights() }
        }

        var initialTouchX = 0f
        var initialStartWeight = 0f

        divider.setOnTouchListener { v, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    /*
                        Request parent to not intercept touch events so that the divider does not get intercepted by
                        the parent layout, when Full screen navigation drawer setting is enabled
                     */
                    v.parent.requestDisallowInterceptTouchEvent(true)

                    divider.isDragged = true
                    initialTouchX = event.rawX
                    initialStartWeight = startWeight
                    onResizingChanged(true)
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    v.parent.requestDisallowInterceptTouchEvent(true)
                    moveDivider(initialStartWeight, event.rawX - initialTouchX)
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    divider.isDragged = false
                    onResizingChanged(false)
                    saveWeights()
                    true
                }
                else -> false
            }
        }

        divider.setOnKeyListener { _, keyCode, event ->
            val direction =
                when (keyCode) {
                    KeyEvent.KEYCODE_DPAD_LEFT -> -1
                    KeyEvent.KEYCODE_DPAD_RIGHT -> 1
                    else -> return@setOnKeyListener false
                }
            if (event.action == KeyEvent.ACTION_DOWN) {
                moveDivider(startWeight, direction * KEY_STEP.toPx(parentLayout.context).toFloat())
                saveWeights()
            }
            true
        }
    }

    private val startWeight: Float get() = (startPane.layoutParams as LinearLayout.LayoutParams).weight

    /** Moves the divider [byX] to the right of where the start pane had the weight [from], as far as both panes allow */
    private fun moveDivider(
        from: Float,
        byX: Float,
    ) {
        val totalParentWidth = parentLayout.width.toFloat()
        if (totalParentWidth <= 0) return // Avoid division by zero
        val startParams = startPane.layoutParams as LinearLayout.LayoutParams
        val endParams = endPane.layoutParams as LinearLayout.LayoutParams
        val totalWeight = startParams.weight + endParams.weight

        // The start pane is on the right in RTL layouts, so it shrinks when dragging right.
        val weightDelta = (byX.invertIfRtl(parentLayout) / totalParentWidth) * totalWeight

        // Ensures it's not too small and not too large (leaving space for the other pane's minWeight)
        val minWeight = minWeight(totalWeight)
        startParams.weight = (from + weightDelta).coerceIn(minWeight, totalWeight - minWeight)
        endParams.weight = totalWeight - startParams.weight
        startPane.layoutParams = startParams
        endPane.layoutParams = endParams
        parentLayout.requestLayout()
    }

    private fun saveWeights() {
        sharedPrefs.edit {
            putFloat(startPaneWeightKey, startWeight)
            putFloat(endPaneWeightKey, (endPane.layoutParams as LinearLayout.LayoutParams).weight)
        }
    }

    private fun loadSavedWeights() {
        try {
            val startParams = startPane.layoutParams as LinearLayout.LayoutParams
            val endParams = endPane.layoutParams as LinearLayout.LayoutParams

            // Load saved weights from SharedPreferences
            val savedStartWeight = sharedPrefs.getFloat(startPaneWeightKey, startParams.weight)
            val savedEndWeight = sharedPrefs.getFloat(endPaneWeightKey, endParams.weight)

            // Apply the saved weights
            startParams.weight = savedStartWeight
            endParams.weight = savedEndWeight

            startPane.layoutParams = startParams
            endPane.layoutParams = endParams

            // Request layout update for the parent
            parentLayout.requestLayout()
        } catch (e: Exception) {
            Timber.w(e, "Failed to load saved pane weights")
        }
    }

    /** The weight that keeps a pane [MIN_PANE_WIDTH] wide, or half of [totalWeight] if two of those don't fit */
    private fun minWeight(totalWeight: Float): Float {
        val paneSpace = parentLayout.width - divider.width
        if (paneSpace <= 0) return 0f
        val minPaneWidth = MIN_PANE_WIDTH.toPx(parentLayout.context) * parentLayout.resources.configuration.fontScale
        return (totalWeight * minPaneWidth / paneSpace).coerceAtMost(totalWeight / 2)
    }

    /** Moves the divider back within the limits when a saved split or a narrower screen leaves a pane too small */
    private fun clampWeights() {
        val startParams = startPane.layoutParams as LinearLayout.LayoutParams
        val endParams = endPane.layoutParams as LinearLayout.LayoutParams
        val totalWeight = startParams.weight + endParams.weight
        val minWeight = minWeight(totalWeight)
        val clampedStartWeight = startParams.weight.coerceIn(minWeight, totalWeight - minWeight)
        if (clampedStartWeight == startParams.weight) return
        startParams.weight = clampedStartWeight
        endParams.weight = totalWeight - clampedStartWeight
        startPane.layoutParams = startParams
        endPane.layoutParams = endParams
    }

    companion object {
        /** Narrowest a pane can be, times the font scale: the panes hold text, which needs more room at a larger font size */
        private val MIN_PANE_WIDTH = 240.dp

        /** How far an arrow key moves the divider */
        private val KEY_STEP = 16.dp
    }
}

private fun Float.invertIfRtl(view: View): Float = if (view.layoutDirection == View.LAYOUT_DIRECTION_RTL) -this else this
