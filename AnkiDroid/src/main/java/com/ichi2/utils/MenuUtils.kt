// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.utils

import android.content.Context
import android.graphics.drawable.InsetDrawable
import android.view.Menu
import android.view.MenuItem
import androidx.annotation.DrawableRes
import androidx.core.view.forEach
import com.ichi2.anki.common.utils.dp

private const val DEFAULT_HORIZONTAL_PADDING = 4F

private fun Menu.itemsRecursive(): Sequence<MenuItem> =
    sequence {
        forEach { item ->
            yield(item)
            item.subMenu?.let { yieldAll(it.itemsRecursive()) }
        }
    }

private fun Context.increaseHorizontalPaddingOfMenuIcons(
    items: Sequence<MenuItem>,
    paddingDp: Float = DEFAULT_HORIZONTAL_PADDING,
) {
    val paddingPx = paddingDp.dp.toPx(this)

    items.forEach { item ->
        item.icon?.let { icon ->
            if (icon !is InsetDrawable) {
                item.icon = InsetDrawable(icon, paddingPx, 0, paddingPx, 0)
            }
        }
    }
}

/**
 * Sets [drawableResId] as the icon, with [horizontalPaddingDp] of padding on each side.
 */
fun MenuItem.setPaddedIcon(
    context: Context,
    @DrawableRes drawableResId: Int,
    horizontalPaddingDp: Float = DEFAULT_HORIZONTAL_PADDING,
) {
    val padding = horizontalPaddingDp.dp.toPx(context)
    // #21688 use the Menu's context to resolve the drawable
    setIcon(drawableResId)
    icon = InsetDrawable(icon, padding, 0, padding, 0)
}

/**
 * Recursively increase horizontal icon padding for the items of the given menu,
 * so that the icon visually appears at the same distance from the starting edge of the popup
 * as from the top and the bottom edges, as well as from the label.
 * Has no effect for items that have no icon, or for items this has processed before.
 */
fun Context.increaseHorizontalPaddingOfMenuIcons(
    menu: Menu,
    paddingDp: Float = DEFAULT_HORIZONTAL_PADDING,
) = increaseHorizontalPaddingOfMenuIcons(menu.itemsRecursive(), paddingDp)
