// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.browser

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import com.ichi2.anki.CollectionManager.withCol
import com.ichi2.anki.Flag
import com.ichi2.anki.R
import com.ichi2.anki.browser.search.CardBrowserSearchViewModel
import com.ichi2.anki.browser.search.QuickFilter
import com.ichi2.anki.browser.search.SavedSearch
import com.ichi2.anki.browser.search.SearchFilters
import com.ichi2.anki.browser.search.SearchRequest
import com.ichi2.anki.browser.search.from
import com.ichi2.anki.browser.search.populateChips
import com.ichi2.anki.model.CardsOrNotes
import com.ichi2.compose.theme.foundation
import com.ichi2.compose.ui.GroupHeading
import com.ichi2.compose.ui.TextAction
import com.ichi2.compose.ui.bleed
import com.ichi2.compose.ui.pageBottomInset
import com.ichi2.compose.ui.segment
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
    onChip: (BrowserSheet) -> Unit,
    onQuickFilter: (QuickFilter) -> Unit,
    onSaved: (SavedSearch) -> Unit,
    onRecent: (SearchRequest) -> Unit,
    onManage: () -> Unit,
    onManual: () -> Unit,
) {
    val foundation = MaterialTheme.foundation
    val keyboard = LocalSoftwareKeyboardController.current
    val history by search.displayedSearchHistoryFlow.collectAsState()
    val savedSearches by search.savedSearchesFlow.collectAsState()
    val recentEntries = history.entryToSearchString.take(CardBrowserSearchViewModel.MAX_SEARCH_HISTORY_ENTRIES)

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
            if (recentEntries.isNotEmpty()) {
                item(key = "heading_recent") {
                    GroupHeading(
                        text = stringResource(R.string.browse_recent_searches),
                        above = 8.dp,
                    )
                }
                itemsIndexed(recentEntries, key = { index, (entry, _) -> "recent:$index:${entry.query}" }) { index, (entry, rendered) ->
                    val rawSyntax = rendered?.value ?: entry.query
                    val resolved by produceState<ResolvedSearch?>(null, entry, rawSyntax) {
                        val request = SearchFilters.from(entry)?.let { SearchRequest(entry.query, it) }
                        val chips = request?.let { withCol { it.populateChips() } }
                        value = ResolvedSearch(request = request, chips = chips)
                    }
                    val (title, syntax) = describeSearch(resolved?.chips, rawSyntax, flagNames)
                    BrowserSearchItem(
                        icon = R.drawable.symbol_history,
                        title = title,
                        summary = syntax,
                        isFirst = index == 0,
                        isLast = index == recentEntries.lastIndex,
                        onClick = { resolved?.request?.let(onRecent) },
                        accessory = {
                            BrowserIcon(
                                CommonR.drawable.symbol_close,
                                stringResource(R.string.browse_history_remove),
                            ) {
                                search.removeHistoryEntry(entry)
                            }
                        },
                    )
                }
            }
            if (savedSearches.isNotEmpty()) {
                item(key = "heading_saved") {
                    GroupHeading(
                        text = stringResource(R.string.browse_saved_searches),
                        above = if (recentEntries.isEmpty()) 8.dp else 24.dp,
                        trailing = {
                            TextAction(
                                stringResource(R.string.browse_manage_searches),
                                onClick = onManage,
                                modifier = Modifier.heightIn(min = foundation.spacing.touchTarget),
                            )
                        },
                    )
                }
                itemsIndexed(savedSearches, key = { _, saved -> "saved:${saved.name}" }) { index, saved ->
                    BrowserSearchItem(
                        icon = R.drawable.symbol_star,
                        title = saved.name,
                        summary = saved.query,
                        isFirst = index == 0,
                        isLast = index == savedSearches.lastIndex,
                        onClick = { onSaved(saved) },
                    )
                }
            }
            item(key = "manual") {
                Spacer(Modifier.height(if (recentEntries.isEmpty() && savedSearches.isEmpty()) 8.dp else 24.dp))
                BrowserSearchItem(
                    icon = CommonR.drawable.symbol_help,
                    title = stringResource(R.string.browse_search_manual),
                    summary = stringResource(R.string.browse_search_manual_description),
                    isFirst = true,
                    isLast = true,
                    onClick = onManual,
                )
            }
        }
    }
}

private data class ResolvedSearch(
    val request: SearchRequest?,
    val chips: SearchRequest?,
)

/** Describes a search in human-readable words via [populateChips], keeping raw syntax beneath it when different. */
private fun describeSearch(
    chips: SearchRequest?,
    rawSyntax: String,
    flagNames: Map<Flag, String>,
): Pair<String, String?> {
    if (chips == null) return rawSyntax to null
    val parts =
        buildList {
            chips.filters.decks.forEach { add(it.name.replace("::", " › ")) }
            chips.filters.cardStates.forEach { add(it.label) }
            chips.filters.flags.mapNotNullTo(this) { flagNames[it] }
            chips.filters.tags.forEach { add(it) }
            chips.filters.noteTypes.forEach { add(it.name) }
            if (chips.query.isNotBlank()) add(chips.query.trim())
        }
    if (parts.isEmpty()) return rawSyntax to null
    val inWords = parts.joinToString(" · ")
    val syntax = rawSyntax.trim().takeIf { it.isNotEmpty() && it != inWords }
    return inWords to syntax
}

@Composable
private fun BrowserSearchItem(
    icon: Int,
    title: String,
    isFirst: Boolean,
    isLast: Boolean,
    onClick: () -> Unit,
    summary: String? = null,
    accessory: @Composable (() -> Unit)? = null,
) {
    val foundation = MaterialTheme.foundation
    val colors = foundation.colors
    val interactions = remember { MutableInteractionSource() }
    Row(
        modifier =
            Modifier
                .segment(isFirst = isFirst, isLast = isLast, interactions = interactions)
                .fillMaxWidth()
                .heightIn(min = foundation.spacing.settingsRow),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier =
                Modifier
                    .weight(1f)
                    .heightIn(min = foundation.spacing.settingsRow)
                    .clickable(interactionSource = interactions, role = Role.Button, onClick = onClick)
                    .padding(start = 16.dp, end = if (accessory == null) 16.dp else 4.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Icon(painterResource(icon), contentDescription = null, tint = colors.onBackgroundMuted, modifier = Modifier.size(24.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    title,
                    style = foundation.type.rowTitle,
                    color = colors.onBackground,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (summary != null) {
                    Text(
                        summary,
                        style = foundation.type.caption,
                        color = colors.onBackgroundMuted,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        if (accessory != null) {
            Row(Modifier.padding(end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                accessory()
            }
        }
    }
}

/** Material 3's search bar height */
private val SEARCH_BAR_HEIGHT = 56.dp
