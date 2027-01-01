// SPDX-FileCopyrightText: 2026 Shaan Narendran <shaannaren06@gmail.com>
// SPDX-License-Identifier: GPL-3.0-or-later
package com.ichi2.anki

import android.os.Bundle
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.fragment.app.Fragment
import com.ichi2.anki.CollectionManager.TR
import com.ichi2.anki.preferences.SettingsSearchEntry
import com.ichi2.anki.preferences.SyncSettingsFragment
import com.ichi2.compose.theme.AnkiDroidTheme

/**
 * More, the bottom bar's last tab on phones ([MoreScreen]). Its rows open the settings pages and the
 * collection's tools, in the same activity.
 */
class MoreFragment :
    Fragment(),
    ScrollsToTop {
    private val state = MoreState(this)
    private val topOfPage = TopOfList()

    override fun scrollToTop() = topOfPage.scroll()

    private val actions =
        object : MoreActions {
            override fun onAccount() = requireNavigationDrawerActivity().openSettings(SyncSettingsFragment::class)

            override fun onSync() = syncFromMore()

            override fun onRow(row: MoreRow) {
                if (row.group == null) {
                    requireActivity().performMoreAction(row)
                } else {
                    requireNavigationDrawerActivity().openSettings(row.group.destination)
                }
            }

            override fun onResult(result: SettingsSearchEntry) {
                if (result.row == null) {
                    requireNavigationDrawerActivity().openSettings(result.destination, searchTarget = result.key)
                } else {
                    requireActivity().performMoreAction(result.row)
                }
            }
        }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ) = ComposeView(inflater.context).apply {
        id = R.id.more_content
        setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
        setContent {
            AnkiDroidTheme {
                val list = rememberLazyListState()
                topOfPage.Follow(list)
                MoreScreen(
                    title = TR.studyingMore(),
                    account = state.account,
                    rows = state.rows,
                    index = state.index,
                    actions = actions,
                    rowValues = state.rowValues,
                    onSearchStart = state::refreshIndex,
                    listState = list,
                )
            }
        }
    }
}
