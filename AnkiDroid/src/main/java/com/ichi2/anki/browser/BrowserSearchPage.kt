// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.browser

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ichi2.anki.CommonString
import com.ichi2.anki.Flag
import com.ichi2.anki.R
import com.ichi2.anki.browser.search.CardBrowserSearchViewModel
import com.ichi2.anki.browser.search.QuickFilter
import com.ichi2.anki.browser.search.SavedSearch
import com.ichi2.anki.browser.search.SearchFilters
import com.ichi2.anki.browser.search.SearchRequest
import com.ichi2.anki.browser.search.from
import com.ichi2.anki.model.CardsOrNotes
import com.ichi2.compose.theme.foundation
import com.ichi2.compose.ui.bleed
import com.ichi2.compose.ui.pageBottomInset
import androidx.appcompat.R as AppCompatR
import com.ichi2.anki.common.android.R as CommonR

@Composable
internal fun searchHint(mode: CardsOrNotes): String =
    stringResource(if (mode == CardsOrNotes.CARDS) R.string.browse_search_cards else R.string.browse_search_notes)

/**
 * The pinned search field of Browse: a round pill that opens the search page.
 * When standalone, Back sits inside the pill in place of the search icon.
 *
 * @param search the whole search, which TalkBack reads out
 * @param text what the bar shows of it, blank while the chips below say the same
 */
@Composable
internal fun BrowserSearchLauncher(
    search: String,
    text: String,
    mode: CardsOrNotes,
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerHigh,
    onBack: (() -> Unit)? = null,
    open: () -> Unit,
) {
    val foundation = MaterialTheme.foundation
    val colors = foundation.colors
    val hint = searchHint(mode)
    Row(
        modifier =
            modifier
                .heightIn(min = SEARCH_BAR_HEIGHT)
                .clip(CircleShape)
                .background(containerColor),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onBack != null) {
            IconButton(onClick = onBack) {
                Icon(
                    painterResource(CommonR.drawable.symbol_arrow_back),
                    contentDescription = stringResource(AppCompatR.string.abc_action_bar_up_description),
                    tint = colors.onBackground,
                )
            }
        }
        Row(
            modifier =
                Modifier
                    .weight(1f)
                    .heightIn(min = SEARCH_BAR_HEIGHT)
                    .semantics {
                        contentDescription = hint
                        if (search.isNotBlank()) stateDescription = search
                    }.clickable(role = Role.Button, onClick = open)
                    .padding(start = if (onBack == null) 16.dp else 4.dp, end = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            if (onBack == null) {
                Icon(painterResource(CommonR.drawable.symbol_search), contentDescription = null, tint = colors.onBackgroundMuted)
            }
            Text(
                text.ifBlank { hint },
                style = foundation.type.lead,
                color = if (text.isBlank()) colors.onBackgroundMuted else colors.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
internal fun BrowserSearchBody(
    filters: SearchFilters,
    quickFilters: Set<QuickFilter>,
    flagNames: Map<Flag, String>,
    search: CardBrowserSearchViewModel,
    focus: FocusRequester,
    onChip: (BrowserSheet) -> Unit,
    onQuickFilter: (QuickFilter) -> Unit,
    onSaved: (SavedSearch) -> Unit,
    onRecent: (SearchRequest) -> Unit,
    onManage: () -> Unit,
    onManual: () -> Unit,
) {
    val foundation = MaterialTheme.foundation
    val colors = foundation.colors
    val keyboard = LocalSoftwareKeyboardController.current
    val history by search.displayedSearchHistoryFlow.collectAsState()
    val canExpandHistory by search.showHistoryToggleFlow.collectAsState(initial = false)
    val historyExpanded by search.isHistoryExpandedFlow.collectAsState()
    val savedSearches by search.savedSearchesFlow.collectAsState()
    Column(Modifier.fillMaxSize().padding(horizontal = foundation.spacing.screenMargin)) {
        // the chips scroll edge to edge, past the page's margins
        BrowserChips(
            filters = filters,
            quickFilters = quickFilters,
            flagNames = flagNames,
            onClick = {
                keyboard?.hide()
                onChip(it)
            },
            onQuickFilter = onQuickFilter,
            contentPadding = PaddingValues(horizontal = foundation.spacing.screenMargin),
            modifier = Modifier.bleed(foundation.spacing.screenMargin),
        )
        LazyColumn(
            Modifier.fillMaxWidth().weight(1f),
            contentPadding = PaddingValues(bottom = pageBottomInset() + 24.dp),
        ) {
            if (history.isNotEmpty()) {
                item {
                    BrowserSearchSection(
                        label = stringResource(R.string.browse_recent_searches),
                        action =
                            if (canExpandHistory) {
                                stringResource(
                                    if (historyExpanded) CommonString.card_browser_see_less else CommonString.card_browser_see_more,
                                )
                            } else {
                                null
                            },
                        onAction = search::toggleHistoryExpanded,
                    )
                }
                items(history.entryToSearchString) { (entry, rendered) ->
                    val query = rendered?.value ?: entry.query
                    val request by androidx.compose.runtime.produceState<SearchRequest?>(null, entry) {
                        value = SearchFilters.from(entry)?.let { SearchRequest(entry.query, it) }
                    }
                    BrowserSearchItem(
                        icon = R.drawable.symbol_history,
                        title = query,
                        onClick = { request?.let(onRecent) },
                        accessory = {
                            BrowserIcon(R.drawable.symbol_arrow_insert, stringResource(R.string.browse_history_edit)) {
                                search.updateBrowserDraft(query)
                                focus.requestFocus()
                                keyboard?.show()
                            }
                        },
                    )
                }
            }
            if (savedSearches.isNotEmpty()) {
                item {
                    BrowserSearchSection(
                        stringResource(R.string.browse_saved_searches),
                        stringResource(R.string.browse_manage_searches),
                        onManage,
                    )
                }
                items(savedSearches, key = { it.name }) { saved ->
                    BrowserSearchItem(
                        icon = R.drawable.symbol_star,
                        title = saved.name,
                        summary = saved.query,
                        onClick = { onSaved(saved) },
                    )
                }
            }
            item {
                Column(Modifier.padding(top = 20.dp, bottom = 16.dp)) {
                    HorizontalDivider(color = colors.outline)
                    BrowserSearchItem(
                        icon = CommonR.drawable.symbol_help,
                        title = stringResource(R.string.browse_search_manual),
                        summary = stringResource(R.string.browse_search_manual_description),
                        onClick = onManual,
                    )
                }
            }
        }
    }
}

@Composable
private fun BrowserSearchSection(
    label: String,
    action: String?,
    onAction: () -> Unit,
) {
    val foundation = MaterialTheme.foundation
    Column(Modifier.padding(top = 8.dp)) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(label, Modifier.weight(1f), color = foundation.colors.onBackgroundMuted, style = foundation.type.caption)
            if (action != null) {
                TextButton(onAction) { Text(action, style = foundation.type.label, color = foundation.colors.emphasis) }
            }
        }
        HorizontalDivider(color = foundation.colors.outline)
    }
}

@Composable
private fun BrowserSearchItem(
    icon: Int,
    title: String,
    onClick: () -> Unit,
    summary: String? = null,
    accessory: @Composable (() -> Unit)? = null,
) {
    val foundation = MaterialTheme.foundation
    val colors = foundation.colors
    Row(verticalAlignment = Alignment.CenterVertically) {
        Row(
            modifier =
                Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .clickable(onClick = onClick)
                    .padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Icon(painterResource(icon), contentDescription = null, tint = colors.onBackgroundMuted, modifier = Modifier.size(22.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = foundation.type.rowTitle, color = colors.onBackground)
                if (summary != null) {
                    Text(summary, style = foundation.type.caption, color = colors.onBackgroundMuted)
                }
            }
        }
        accessory?.invoke()
    }
    HorizontalDivider(color = colors.outline)
}

/** Material 3's search bar height */
private val SEARCH_BAR_HEIGHT = 56.dp
