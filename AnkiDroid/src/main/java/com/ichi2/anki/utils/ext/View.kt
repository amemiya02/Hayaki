// SPDX-License-Identifier: GPL-3.0-or-later
// SPDX-FileCopyrightText: Copyright (c) 2025 Danilo Mendes <danilodanicomendes@gmail.com>

package com.ichi2.anki.utils.ext

import android.view.View
import android.view.ViewTreeObserver.OnGlobalLayoutListener
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner

/**
 * Runs [action] on each global layout until [lifecycleOwner] is destroyed.
 * Use a fragment's `viewLifecycleOwner` when observing its views.
 */
fun View.onGlobalLayout(
    lifecycleOwner: LifecycleOwner,
    action: () -> Unit,
) {
    if (lifecycleOwner.lifecycle.currentState == Lifecycle.State.DESTROYED) return
    val listener = OnGlobalLayoutListener(action)
    val attachment =
        object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(view: View) {
                view.viewTreeObserver.addOnGlobalLayoutListener(listener)
            }

            override fun onViewDetachedFromWindow(view: View) {
                view.viewTreeObserver.removeOnGlobalLayoutListener(listener)
            }
        }
    addOnAttachStateChangeListener(attachment)
    if (isAttachedToWindow) attachment.onViewAttachedToWindow(this)
    lifecycleOwner.lifecycle.addObserver(
        object : DefaultLifecycleObserver {
            override fun onDestroy(owner: LifecycleOwner) {
                removeOnAttachStateChangeListener(attachment)
                if (isAttachedToWindow) attachment.onViewDetachedFromWindow(this@onGlobalLayout)
            }
        },
    )
}
