// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.preferences

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.stringResource
import androidx.fragment.app.Fragment
import com.ichi2.anki.CommonString
import com.ichi2.anki.MoreActions
import com.ichi2.anki.MoreRow
import com.ichi2.anki.MoreScreen
import com.ichi2.anki.MoreState
import com.ichi2.anki.R
import com.ichi2.anki.common.analytics.Analytics
import com.ichi2.anki.performMoreAction
import com.ichi2.anki.syncFromMore
import com.ichi2.compose.theme.AnkiDroidTheme

/**
 * The first level of Settings: [MoreScreen] again, so that every row is in one place. It stands
 * beside the open page on large screens, and alone where an intent opens Settings on a phone.
 */
class HeaderFragment : Fragment() {
    private val state = MoreState(this)
    private var selectedGroup by mutableStateOf<SettingsGroup?>(null)

    private val settings get() = requireParentFragment() as PreferencesFragment

    private val actions =
        object : MoreActions {
            override fun onAccount() = settings.openGroup(SettingsGroup.SYNC)

            override fun onSync() = syncFromMore()

            override fun onRow(row: MoreRow) {
                if (row.group == null) requireActivity().performMoreAction(row) else settings.openGroup(row.group)
            }

            override fun onResult(result: SettingsSearchEntry) {
                if (result.row == null) settings.openSearchResult(result) else requireActivity().performMoreAction(result.row)
            }
        }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        Analytics.sendAnalyticsScreenView("prefs.initialPage")
        return ComposeView(requireContext()).apply {
            id = R.id.settings_home
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                AnkiDroidTheme {
                    MoreScreen(
                        title = stringResource(CommonString.settings),
                        account = state.account,
                        rows = state.rows,
                        index = state.index,
                        actions = actions,
                        onBack = { requireActivity().onBackPressedDispatcher.onBackPressed() },
                        selectedRow = state.rows.firstOrNull { it.group != null && it.group == selectedGroup },
                        accountSelected = selectedGroup == SettingsGroup.SYNC || selectedGroup == SettingsGroup.SWITCH_PROFILE,
                        rowValues = state.rowValues,
                        onSearchStart = state::refreshIndex,
                        searchBackHandler = { searching, clearSearch ->
                            val currentClearSearch by rememberUpdatedState(clearSearch)
                            DisposableEffect(searching) {
                                if (searching) settings.onBackFromSearch = { currentClearSearch() }
                                onDispose { if (searching) settings.onBackFromSearch = null }
                            }
                        },
                    )
                }
            }
        }
    }

    // Refresh on a tablet when the adjacent settings pane edits a searchable value.
    internal fun refreshSearchIndex() = state.refreshIndex()

    internal fun select(group: SettingsGroup?) {
        selectedGroup = group
    }
}
