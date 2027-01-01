// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.ui

import android.view.Menu
import android.view.MenuItem
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.core.view.children
import com.ichi2.anki.R
import com.ichi2.compose.ui.HayakiMenu
import com.ichi2.compose.ui.MenuEntry

/**
 * The visible items of an Android menu, in their order, for a [HayakiMenu]. What deletes something comes last, in a group of
 * its own. An item with a menu of its own opens that instead of calling [onSelect].
 *
 * @param image draws the icon of an item, where the menu shows icons
 * @param ownColours whether an icon keeps its colours, as a Flag does
 */
internal fun Iterable<MenuItem>.toMenuGroups(
    image: (MenuItem) -> ImageBitmap? = { null },
    ownColours: (MenuItem) -> Boolean = { false },
    onSelect: (MenuItem) -> Unit,
): List<List<MenuEntry>> {
    val (destructive, others) =
        filter(MenuItem::isVisible)
            .map { item ->
                MenuEntry(
                    label = item.title.toString(),
                    image = image(item),
                    iconTint = if (ownColours(item)) Color.Unspecified else null,
                    checked = if (item.isCheckable || item.isChecked) item.isChecked else null,
                    enabled = item.isEnabled,
                    destructive = item.itemId == R.id.action_delete,
                    submenu = item.subMenu?.toMenuGroups(image, ownColours, onSelect),
                    onClick = { onSelect(item) },
                )
            }.partition { it.destructive }
    return listOf(others, destructive).filter { it.isNotEmpty() }
}

internal fun Menu.toMenuGroups(
    image: (MenuItem) -> ImageBitmap? = { null },
    ownColours: (MenuItem) -> Boolean = { false },
    onSelect: (MenuItem) -> Unit,
) = children.asIterable().toMenuGroups(image, ownColours, onSelect)
