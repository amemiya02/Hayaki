// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki

import android.content.Context
import android.graphics.Color
import android.view.MenuItem
import android.view.ViewGroup
import androidx.appcompat.view.menu.MenuBuilder
import androidx.appcompat.view.menu.MenuItemImpl
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.graphics.drawable.toBitmap
import androidx.core.view.children
import com.ichi2.anki.deckpicker.SyncIconState
import com.ichi2.anki.ui.toMenuGroups
import com.ichi2.compose.theme.foundation
import com.ichi2.compose.ui.HayakiMenu
import com.ichi2.compose.ui.MenuEntry
import com.ichi2.ui.AccessibleSearchView
import androidx.appcompat.R as AppCompatR
import com.ichi2.anki.common.android.R as CommonR

/** Retains MenuProvider and keyboard behavior while the visible app bar and overflow use Compose. */
internal class DeckPickerToolbarMenu(
    context: Context,
) : MenuBuilder(context) {
    var version by mutableIntStateOf(0)
        private set
    var search by mutableStateOf<AccessibleSearchView?>(null)
        private set

    override fun onItemsChanged(structureChanged: Boolean) {
        super.onItemsChanged(structureChanged)
        version++
    }

    override fun expandItemActionView(item: MenuItemImpl): Boolean {
        val view = item.actionView as? AccessibleSearchView ?: return false
        search = view
        item.isActionViewExpanded = true
        view.onActionViewExpanded()
        return true
    }

    override fun collapseItemActionView(item: MenuItemImpl): Boolean {
        item.isActionViewExpanded = false
        search?.onActionViewCollapsed()
        search = null
        return true
    }
}

/**
 * The small top app bar of the deck list. Items shown as an action (Sync, Add note) are icon
 * buttons; every other item is in the overflow. Searching takes the title's place.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DeckPickerToolbar(
    menu: DeckPickerToolbarMenu?,
    syncState: SyncIconState?,
    syncingMedia: Boolean,
    onNavigate: (() -> Unit)?,
    onAction: (MenuItem) -> Unit,
    title: String,
) {
    val foundation = MaterialTheme.foundation
    val version = menu?.version ?: 0
    val items = menu?.children?.filter { it.isVisible }.orEmpty()
    val search = menu?.search
    val select: (MenuItem) -> Unit = { item ->
        if (item.itemId == R.id.deck_picker_action_filter) item.expandActionView() else onAction(item)
    }
    val direct =
        items.filter { item ->
            item.itemId == R.id.action_sync ||
                (search == null && (item as? MenuItemImpl)?.requiresActionButton() == true)
        }
    TopAppBar(
        title = {
            if (search != null) {
                key(search) {
                    AndroidView(
                        factory = {
                            (search.parent as? ViewGroup)?.removeView(search)
                            search
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            } else {
                Text(
                    text = title,
                    style = foundation.type.summary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.semantics { heading() },
                )
            }
        },
        navigationIcon = {
            if (search != null) {
                IconButton(onClick = { menu.findItem(R.id.deck_picker_action_filter)?.collapseActionView() }) {
                    Icon(
                        painterResource(CommonR.drawable.symbol_arrow_back),
                        stringResource(AppCompatR.string.abc_action_bar_up_description),
                    )
                }
            } else if (onNavigate != null) {
                IconButton(onClick = onNavigate) {
                    Icon(painterResource(R.drawable.symbol_menu), stringResource(CommonString.drawer_open))
                }
            }
        },
        actions = {
            for (item in direct) {
                IconButton(onClick = { select(item) }, enabled = item.isEnabled) {
                    if (item.itemId == R.id.action_sync) {
                        SyncIcon(syncState, syncingMedia)
                    } else {
                        val icon =
                            remember(item, version) {
                                // drop the drawable's own translucent tint: Icon gives it the bar's colour
                                item.icon
                                    ?.mutate()
                                    ?.apply { setTint(Color.BLACK) }
                                    ?.toBitmap()
                                    ?.asImageBitmap()
                            }
                        if (icon != null) Icon(icon, item.title.toString(), Modifier.size(24.dp))
                    }
                }
            }
            if (search == null) ToolbarOverflow(menu, items.filterNot { it in direct }.toList(), select)
        },
        // the bar's container already clears the status bar and the sides (DeckPicker.setupEdgeToEdge)
        windowInsets = WindowInsets(0),
        colors =
            TopAppBarDefaults.topAppBarColors(
                containerColor = foundation.colors.background,
                scrolledContainerColor = foundation.colors.background,
                navigationIconContentColor = foundation.colors.onBackground,
                titleContentColor = foundation.colors.onBackground,
                actionIconContentColor = foundation.colors.onBackground,
            ),
    )
}

/** Sync, with a dot while there are unsynced changes and a ring while media is transferred */
@Composable
private fun SyncIcon(
    syncState: SyncIconState?,
    syncingMedia: Boolean,
) {
    val label = if (syncState == SyncIconState.OneWay) CommonString.sync_menu_title_one_way_sync else CommonString.button_sync
    BadgedBox(badge = {
        when (syncState) {
            // statuses, so neutral: never a signal hue, nor one behind light text (docs/redesign/ink-and-signal.md §4.1 rule 1)
            SyncIconState.OneWay ->
                Badge(
                    containerColor = MaterialTheme.colorScheme.onSurface,
                    contentColor = MaterialTheme.colorScheme.surface,
                ) { Text("!") }
            SyncIconState.PendingChanges -> Badge(containerColor = MaterialTheme.colorScheme.onSurfaceVariant)
            else -> Unit
        }
    }) {
        Icon(painterResource(R.drawable.symbol_sync), stringResource(label))
        if (syncingMedia) CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
    }
}

/** The bar's overflow; an item with items of its own opens them in its place. */
@Composable
private fun ToolbarOverflow(
    menu: DeckPickerToolbarMenu?,
    items: List<MenuItem>,
    onSelect: (MenuItem) -> Unit,
) {
    if (items.isEmpty()) return
    var open by remember(menu) { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) {
            Icon(
                painterResource(CommonR.drawable.symbol_more_vert),
                stringResource(AppCompatR.string.abc_action_menu_overflow_description),
            )
        }
        HayakiMenu(
            open,
            onDismiss = { open = false },
            groups = buildDeckPickerOverflowGroups(items, onSelect),
        )
    }
}

/**
 * S-09 grouped overflow menu for Decks, with icons:
 * 1. Undo (when available)
 * 2. Create deck, Create filtered deck, Search decks
 * 3. Get shared decks, Import, Export
 * 4. Note types, Checks (with submenu)
 */
internal fun buildDeckPickerOverflowGroups(
    items: List<MenuItem>,
    onSelect: (MenuItem) -> Unit,
): List<List<MenuEntry>> {
    val visible = items.filter { it.isVisible }
    val byId = visible.associateBy { it.itemId }

    fun entryFor(item: MenuItem): MenuEntry {
        val submenu =
            item.subMenu?.let { sub ->
                sub.toMenuGroups(onSelect = onSelect)
            }
        return MenuEntry(
            label = item.title.toString(),
            icon = deckPickerOverflowIcon(item.itemId),
            checked = if (item.isCheckable || item.isChecked) item.isChecked else null,
            enabled = item.isEnabled,
            submenu = submenu,
            onClick = { onSelect(item) },
        )
    }

    val groupedIds =
        listOf(
            listOf(R.id.action_undo),
            listOf(R.id.action_create_deck, R.id.action_create_filtered_deck, R.id.deck_picker_action_filter),
            listOf(R.id.action_get_shared_decks, R.id.action_import, R.id.action_export_collection),
            listOf(R.id.action_model_browser_open, R.id.checks),
        )
    val usedIds = mutableSetOf<Int>()
    val groups =
        groupedIds
            .map { ids ->
                ids.mapNotNull { id ->
                    byId[id]?.also { usedIds += id }?.let(::entryFor)
                }
            }.filter { it.isNotEmpty() }
    val extras = visible.filter { it.itemId !in usedIds }.map(::entryFor)
    return if (extras.isEmpty()) groups else groups + listOf(extras)
}

private fun deckPickerOverflowIcon(itemId: Int): Int? =
    when (itemId) {
        R.id.action_undo -> R.drawable.symbol_undo
        R.id.action_create_deck -> R.drawable.symbol_create_new_folder
        R.id.action_create_filtered_deck -> R.drawable.symbol_filter_alt
        R.id.deck_picker_action_filter -> CommonR.drawable.symbol_search
        R.id.action_get_shared_decks -> R.drawable.symbol_download
        R.id.action_import -> R.drawable.symbol_file_open
        R.id.action_export_collection -> R.drawable.symbol_file_export
        R.id.action_model_browser_open -> R.drawable.symbol_description
        R.id.checks -> R.drawable.symbol_health_and_safety
        else -> null
    }
