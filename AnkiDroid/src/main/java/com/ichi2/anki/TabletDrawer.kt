// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki

import android.content.Context
import android.view.MenuItem
import androidx.appcompat.view.SupportMenuInflater
import androidx.appcompat.view.menu.MenuBuilder
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.AbstractComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import androidx.core.view.children
import com.ichi2.anki.CollectionManager.TR
import com.ichi2.compose.theme.AnkiDroidTheme
import com.ichi2.compose.theme.foundation

/**
 * The existing tablet DrawerLayout hosts its navigation controls in Compose (S-12):
 * 320dp drawer, 48dp brand mark, 56dp rows with 12dp side inset and round 28dp state shapes,
 * chosen destination in `navIndicator`, groups separated by 8dp spacing (no divider lines).
 */
internal class TabletDrawer(
    context: Context,
) : AbstractComposeView(context) {
    var onItemSelected: ((MenuItem) -> Boolean)? = null

    private val menu =
        MenuBuilder(context).apply {
            SupportMenuInflater(context).inflate(R.menu.navigation_drawer, this)
            findItem(R.id.nav_decks).title = TR.actionsDecks()
            findItem(R.id.nav_stats).title = TR.statisticsTitle()
        }
    private var selectedId by mutableIntStateOf(-1)

    init {
        id = R.id.navdrawer_items_container
        setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
    }

    fun select(itemId: Int) {
        selectedId = itemId
        menu.children.forEach { it.isChecked = it.itemId == itemId }
    }

    @Composable
    override fun Content() {
        AnkiDroidTheme {
            val foundation = MaterialTheme.foundation
            Column(
                Modifier
                    .fillMaxSize()
                    .background(foundation.colors.background)
                    .verticalScroll(rememberScrollState())
                    .padding(bottom = 16.dp),
            ) {
                Image(
                    painterResource(R.mipmap.hayaki_mark),
                    contentDescription = null,
                    modifier =
                        Modifier
                            .padding(start = 24.dp, top = 24.dp, bottom = 12.dp)
                            .size(48.dp)
                            .testTag("drawer-mark"),
                )
                var previousGroup = 0
                for (item in menu.children) {
                    if (previousGroup != 0 && previousGroup != item.groupId) {
                        Spacer(Modifier.height(8.dp))
                    }
                    previousGroup = item.groupId
                    val active = selectedId == item.itemId
                    val action =
                        if (item.isCheckable) {
                            Modifier.selectable(active, role = Role.Tab) { onItemSelected?.invoke(item) }
                        } else {
                            Modifier.clickable(role = Role.Button) { onItemSelected?.invoke(item) }
                        }
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp)
                            .heightIn(min = 56.dp)
                            .clip(CircleShape)
                            .background(if (active) foundation.colors.navIndicator else Color.Transparent)
                            .then(action)
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        item.icon?.let {
                            Icon(
                                it.toBitmap().asImageBitmap(),
                                contentDescription = null,
                                Modifier.size(24.dp),
                                tint = if (active) foundation.colors.onBackground else foundation.colors.onBackgroundMuted,
                            )
                        }
                        Text(
                            text = item.title.toString(),
                            style =
                                if (active) {
                                    foundation.type.rowTitle.copy(fontWeight = FontWeight.Medium)
                                } else {
                                    foundation.type.rowTitle
                                },
                            color = foundation.colors.onBackground,
                        )
                    }
                }
            }
        }
    }
}
