// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.preferences.reviewer

import android.content.Context
import android.graphics.drawable.InsetDrawable
import android.view.ContextThemeWrapper
import android.view.Menu
import android.view.MenuItem
import androidx.appcompat.view.menu.MenuBuilder
import androidx.appcompat.view.menu.MenuItemImpl
import androidx.appcompat.widget.ActionMenuView
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.AbstractComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import androidx.core.view.children
import androidx.lifecycle.findViewTreeLifecycleOwner
import androidx.lifecycle.lifecycleScope
import com.ichi2.anki.CollectionManager.TR
import com.ichi2.anki.Flag
import com.ichi2.anki.R
import com.ichi2.anki.browser.flag
import com.ichi2.anki.common.preferences.sharedPrefs
import com.ichi2.anki.ui.internationalization.sentenceCase
import com.ichi2.anki.ui.toMenuGroups
import com.ichi2.anki.utils.ext.setIconRes
import com.ichi2.compose.theme.AnkiDroidTheme
import com.ichi2.compose.theme.DISABLED_CONTENT_ALPHA
import com.ichi2.compose.theme.foundation
import com.ichi2.compose.ui.HayakiMenu
import com.ichi2.compose.ui.MenuEntry
import com.ichi2.compose.ui.dialogs.PaperDialog
import com.ichi2.compose.ui.dialogs.createPaperDialog
import kotlinx.coroutines.launch
import androidx.appcompat.R as AppCompatR
import com.ichi2.anki.common.android.R as CommonR

/** Compose Card actions backed by the reviewer’s configurable Android menu model. */
class ReviewerMenuView(
    context: Context,
) : AbstractComposeView(context) {
    private var menuVersion by mutableIntStateOf(0)

    /** Resolves the menu's icons, so the monochrome ones take the text colour */
    private val iconContext = ContextThemeWrapper(context, R.style.ThemeOverlay_Hayaki_ReviewerMenu)
    private val frontMenu = newMenu()
    private val overflowMenu = newMenu()
    private var onMenuItemClickListener: ActionMenuView.OnMenuItemClickListener? = null
    private var openedMenu by mutableStateOf<Menu?>(null)

    /** Set it before the icon of the Flag command, which draws the menu again */
    internal var cardFlag = Flag.NONE

    private var flagDisplayNames by mutableStateOf<Map<Flag, String>>(emptyMap())

    init {
        setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
        val menuItems =
            ReviewerMenuRepository(
                context.sharedPrefs(),
            ).getActionsByMenuDisplayTypes(MenuDisplayType.ALWAYS, MenuDisplayType.MENU_ONLY)
        addActions(menuItems.getValue(MenuDisplayType.ALWAYS), menuItems.getValue(MenuDisplayType.MENU_ONLY))
    }

    private fun newMenu() =
        object : MenuBuilder(iconContext) {
            override fun onItemsChanged(structureChanged: Boolean) {
                super.onItemsChanged(structureChanged)
                menuVersion++
            }
        }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        findViewTreeLifecycleOwner()?.lifecycleScope?.launch { setFlagTitles() }
    }

    @Composable
    override fun Content() {
        AnkiDroidTheme {
            val version = menuVersion
            Row(Modifier.widthIn(max = 192.dp), verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.weight(1f, fill = false).horizontalScroll(rememberScrollState())) {
                    for (item in frontMenu.children.filter(MenuItem::isVisible)) {
                        IconButton(
                            onClick = { select(item) },
                            enabled = item.isEnabled,
                            modifier = Modifier.size(48.dp).semantics { contentDescription = item.title.toString() },
                        ) {
                            MenuIcon(item, version)
                        }
                    }
                }
                Box {
                    if (overflowMenu.hasVisibleItems()) {
                        IconButton(onClick = { openedMenu = overflowMenu }, modifier = Modifier.size(48.dp)) {
                            Icon(
                                painterResource(CommonR.drawable.symbol_more_vert),
                                stringResource(AppCompatR.string.abc_action_menu_overflow_description),
                                tint = MaterialTheme.foundation.colors.onBackground,
                            )
                        }
                    }
                    val opened = openedMenu
                    // Dispose the popup with its items so it cannot be remeasured during dismissal.
                    if (opened != null) {
                        val groups = remember(opened, version) { groups(opened) }
                        HayakiMenu(expanded = true, onDismiss = { openedMenu = null }, groups = groups)
                    }
                }
            }
        }
    }

    fun clear() {
        frontMenu.clear()
        overflowMenu.clear()
    }

    fun isEmpty() = frontMenu.size() == 0 && overflowMenu.size() == 0

    fun findItem(id: Int): MenuItemImpl? = (frontMenu.findItem(id) ?: overflowMenu.findItem(id)) as? MenuItemImpl

    fun setOnMenuItemClickListener(listener: ActionMenuView.OnMenuItemClickListener) {
        onMenuItemClickListener = listener
    }

    /** Also supports keyboard and gesture shortcuts when the Card Template hides the app bar. */
    fun showOptionsMenu(): Boolean {
        if (isShown && overflowMenu.hasVisibleItems()) {
            openedMenu = overflowMenu
            return true
        }
        val items = (frontMenu.children + overflowMenu.children).filter(MenuItem::isVisible).toList()
        if (items.isEmpty()) return false
        createPaperDialog(context) { dialog ->
            var available by remember { mutableStateOf(items) }
            PaperDialog(
                title = stringResource(AppCompatR.string.abc_action_menu_overflow_description),
                onDismissRequest = dialog::dismiss,
            ) {
                Column {
                    val flagMenuItem = available.find { it.itemId == R.id.action_flag }
                    if (flagMenuItem != null && flagMenuItem.subMenu != null) {
                        FlagSwatchRow(
                            currentFlag = cardFlag,
                            flagNames = flagDisplayNames,
                            onSelect = { flag ->
                                dialog.dismiss()
                                flagMenuItem.subMenu?.findItem(flag.id)?.let { onMenuItemClickListener?.onMenuItemClick(it) }
                            },
                        )
                    }
                    for (item in available) {
                        if (item === flagMenuItem && flagMenuItem.subMenu != null) continue
                        MenuRow(item, menuVersion) {
                            val submenu = item.subMenu
                            if (submenu == null) {
                                dialog.dismiss()
                                onMenuItemClickListener?.onMenuItemClick(item)
                            } else {
                                available = submenu.children.filter(MenuItem::isVisible).toList()
                            }
                        }
                    }
                }
            }
        }.show()
        return true
    }

    /** The Flag an item stands for: its own, or for the command that opens them the Card's */
    private fun MenuItem.flag(): Flag = if (itemId == R.id.action_flag) cardFlag else Flag.entries.find { it.id == itemId } ?: Flag.NONE

    private fun groups(menu: Menu): List<List<MenuEntry>> {
        val imageOf: (MenuItem) -> androidx.compose.ui.graphics.ImageBitmap? = { item ->
            val icon = item.icon
            val drawing = (icon as? InsetDrawable)?.drawable ?: icon
            drawing?.toBitmap()?.asImageBitmap()
        }
        val ownColours: (MenuItem) -> Boolean = { it.flag() != Flag.NONE }
        if (menu !== overflowMenu) {
            return menu.toMenuGroups(image = imageOf, ownColours = ownColours, onSelect = ::select)
        }
        val visible = menu.children.filter(MenuItem::isVisible).toList()
        val byAction = visible.associateBy { ViewerAction.fromId(it.itemId) }
        val groupedActions = groupReviewerActions(visible.map { ViewerAction.fromId(it.itemId) })
        return groupedActions
            .map { actionGroup ->
                actionGroup.mapNotNull { action ->
                    val item = byAction[action] ?: return@mapNotNull null
                    if (item.itemId == R.id.action_flag && item.subMenu != null) {
                        MenuEntry(
                            content = {
                                FlagSwatchRow(
                                    currentFlag = cardFlag,
                                    flagNames = flagDisplayNames,
                                    onSelect = { flag ->
                                        openedMenu = null
                                        item.subMenu?.findItem(flag.id)?.let { onMenuItemClickListener?.onMenuItemClick(it) }
                                    },
                                )
                            },
                        )
                    } else {
                        MenuEntry(
                            label = item.title.toString(),
                            image = imageOf(item),
                            iconTint = if (ownColours(item)) Color.Unspecified else null,
                            checked = if (item.isCheckable || item.isChecked) item.isChecked else null,
                            enabled = item.isEnabled,
                            destructive = item.itemId == R.id.action_delete,
                            submenu = item.subMenu?.toMenuGroups(image = imageOf, ownColours = ownColours, onSelect = ::select),
                            onClick = { select(item) },
                        )
                    }
                }
            }.filter { it.isNotEmpty() }
    }

    private fun select(item: MenuItem) {
        openedMenu = item.subMenu
        if (!item.hasSubMenu()) onMenuItemClickListener?.onMenuItemClick(item)
    }

    @Composable
    private fun MenuRow(
        item: MenuItem,
        version: Int,
        activate: () -> Unit,
    ) {
        DropdownMenuItem(
            text = { Text(item.title.toString()) },
            onClick = activate,
            enabled = item.isEnabled,
            leadingIcon = item.icon?.let { { MenuIcon(item, version) } },
        )
    }

    @Composable
    private fun MenuIcon(
        item: MenuItem,
        version: Int,
    ) {
        val icon = remember(item, version) { item.icon?.toBitmap()?.asImageBitmap() }
        val alpha = if (item.isEnabled) 1f else DISABLED_CONTENT_ALPHA
        icon?.let { Image(it, contentDescription = null, Modifier.size(24.dp).alpha(alpha)) }
    }

    fun addActions(
        alwaysShow: List<ViewerAction>,
        menuOnly: List<ViewerAction>,
    ) {
        addActionsToMenu(frontMenu, alwaysShow, MenuItem.SHOW_AS_ACTION_ALWAYS)
        addActionsToMenu(overflowMenu, menuOnly, MenuItem.SHOW_AS_ACTION_NEVER)

        for (action in ViewerAction.entries.filter { it.parentMenu != null }) {
            val subMenu = findItem(action.parentMenu!!.menuId)?.subMenu ?: continue
            subMenu.add(Menu.NONE, action.menuId, Menu.NONE, action.title(context)).apply {
                action.drawableRes?.let { setIconRes(iconContext, it) }
            }
        }
    }

    suspend fun setFlagTitles() {
        val names = Flag.queryDisplayNames(context)
        flagDisplayNames = names
        val submenu = findItem(R.id.action_flag)?.subMenu ?: return
        for ((flag, name) in names) {
            submenu.findItem(flag.id)?.title = name
        }
        menuVersion++
    }

    private fun addActionsToMenu(
        menu: Menu,
        actions: List<ViewerAction>,
        menuActionType: Int,
    ) {
        val subMenus = ViewerAction.getSubMenus()
        for (action in actions) {
            val title = action.title(context)
            val item =
                if (action in subMenus) {
                    menu.addSubMenu(Menu.NONE, action.menuId, Menu.NONE, title).item
                } else {
                    menu.add(Menu.NONE, action.menuId, Menu.NONE, title)
                }
            action.drawableRes?.let { item.setIconRes(iconContext, it) }
            item.setShowAsAction(menuActionType)
        }
    }
}

/** Category used to separate consecutive runs in the study overflow menu without reordering user actions. */
internal enum class ReviewerActionGroup { CARD, NOTE, SCREEN }

internal fun ViewerAction.menuGroup(): ReviewerActionGroup =
    when (this) {
        ViewerAction.EDIT,
        ViewerAction.ADD_NOTE,
        ViewerAction.TAG,
        -> ReviewerActionGroup.NOTE

        ViewerAction.TOGGLE_WHITEBOARD,
        ViewerAction.TOGGLE_AUTO_ADVANCE,
        ViewerAction.RECORD_VOICE,
        ViewerAction.BROWSE,
        ViewerAction.STATISTICS,
        ViewerAction.DECK_OPTIONS,
        ViewerAction.USER_ACTION_1,
        ViewerAction.USER_ACTION_2,
        ViewerAction.USER_ACTION_3,
        ViewerAction.USER_ACTION_4,
        ViewerAction.USER_ACTION_5,
        ViewerAction.USER_ACTION_6,
        ViewerAction.USER_ACTION_7,
        ViewerAction.USER_ACTION_8,
        ViewerAction.USER_ACTION_9,
        -> ReviewerActionGroup.SCREEN

        else -> ReviewerActionGroup.CARD
    }

/**
 * Splits [actions] into consecutive runs by [ReviewerActionGroup] without changing the user's own
 * order, and puts [ViewerAction.DELETE] alone in the last group when present.
 */
internal fun groupReviewerActions(actions: List<ViewerAction>): List<List<ViewerAction>> {
    val (destructive, nonDestructive) = actions.partition { it == ViewerAction.DELETE }
    val groups = mutableListOf<MutableList<ViewerAction>>()
    var currentKind: ReviewerActionGroup? = null
    for (action in nonDestructive) {
        val kind = action.menuGroup()
        if (groups.isEmpty() || kind != currentKind) {
            groups += mutableListOf(action)
            currentKind = kind
        } else {
            groups.last() += action
        }
    }
    if (destructive.isNotEmpty()) groups += destructive.toMutableList()
    return groups
}

/**
 * Eight Flag swatches (none, then the seven colours): 32dp circles on a 40dp pitch, wrapping to
 * two rows of four from 130% text or when narrower than 320dp. The active Flag wears a 2dp Ink
 * ring and a check.
 */
@Composable
internal fun FlagSwatchRow(
    currentFlag: Flag,
    flagNames: Map<Flag, String>,
    onSelect: (Flag) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val windowWidth = LocalWindowInfo.current.containerDpSize.width
    val allFlags = Flag.entries
    val twoRows = density.fontScale >= FLAG_TWO_ROWS_SCALE || windowWidth < FLAG_ONE_ROW_MIN_WINDOW
    val rows = if (twoRows) allFlags.chunked(4) else listOf(allFlags)
    Column(
        modifier = modifier.padding(horizontal = 4.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        for (rowFlags in rows) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(0.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                for (flag in rowFlags) {
                    FlagSwatch(
                        flag = flag,
                        name = flagNames[flag]?.takeIf { it.isNotBlank() } ?: flag.localizedFallbackName(context),
                        isCurrent = flag == currentFlag,
                        onClick = { onSelect(flag) },
                    )
                }
            }
        }
    }
}

private fun Flag.localizedFallbackName(context: Context): String =
    when (this) {
        Flag.NONE -> with(context) { TR.sentenceCase.noFlag }
        Flag.RED -> TR.actionsFlagRed()
        Flag.ORANGE -> TR.actionsFlagOrange()
        Flag.GREEN -> TR.actionsFlagGreen()
        Flag.BLUE -> TR.actionsFlagBlue()
        Flag.PINK -> TR.actionsFlagPink()
        Flag.TURQUOISE -> TR.actionsFlagTurquoise()
        Flag.PURPLE -> TR.actionsFlagPurple()
    }

@Composable
private fun FlagSwatch(
    flag: Flag,
    name: String,
    isCurrent: Boolean,
    onClick: () -> Unit,
) {
    val foundation = MaterialTheme.foundation
    val ink = foundation.colors.onBackground
    val fill =
        if (flag == Flag.NONE) {
            MaterialTheme.colorScheme.surfaceContainerHigh
        } else {
            foundation.colors.flag(flag)
        }
    val checkTint = if (fill.luminance() > 0.5f) ink else foundation.colors.onPrimary
    Box(
        modifier =
            Modifier
                .size(FLAG_PITCH)
                .clip(CircleShape)
                .clickable(role = Role.RadioButton, onClick = onClick)
                .semantics {
                    contentDescription = name
                    selected = isCurrent
                },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier =
                Modifier
                    .size(FLAG_CIRCLE)
                    .clip(CircleShape)
                    .background(fill)
                    .then(
                        when {
                            isCurrent -> Modifier.border(2.dp, ink, CircleShape)
                            flag == Flag.NONE -> Modifier.border(foundation.shapes.hairline, foundation.colors.outline, CircleShape)
                            else -> Modifier
                        },
                    ),
            contentAlignment = Alignment.Center,
        ) {
            if (isCurrent) {
                Icon(
                    painter = painterResource(CommonR.drawable.symbol_check),
                    contentDescription = null,
                    tint = checkTint,
                    modifier = Modifier.size(16.dp),
                )
            } else if (flag == Flag.NONE) {
                Icon(
                    painter = painterResource(CommonR.drawable.symbol_close),
                    contentDescription = null,
                    tint = foundation.colors.onBackgroundMuted,
                    modifier = Modifier.size(14.dp),
                )
            }
        }
    }
}

private val FLAG_CIRCLE = 32.dp
private val FLAG_PITCH = 40.dp
private val FLAG_ONE_ROW_MIN_WINDOW = 360.dp
private const val FLAG_TWO_ROWS_SCALE = 1.3f
