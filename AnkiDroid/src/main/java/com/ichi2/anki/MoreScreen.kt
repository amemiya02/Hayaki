// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki

import android.text.format.DateUtils
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.rememberNestedScrollInteropConnection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.ichi2.anki.CollectionManager.TR
import com.ichi2.anki.common.time.TimeManager
import com.ichi2.anki.preferences.ScreenTitleBar
import com.ichi2.anki.preferences.SegmentedRow
import com.ichi2.anki.preferences.SettingsChevron
import com.ichi2.anki.preferences.SettingsSearchEntry
import com.ichi2.anki.preferences.highlightSearchMatch
import com.ichi2.anki.preferences.matchingSettings
import com.ichi2.anki.settings.Prefs
import com.ichi2.compose.theme.foundation
import com.ichi2.compose.ui.ButtonSize
import com.ichi2.compose.ui.GroupHeading
import com.ichi2.compose.ui.KeepFocusClear
import com.ichi2.compose.ui.PrimaryButton
import com.ichi2.compose.ui.SearchField
import com.ichi2.compose.ui.TonalButton
import com.ichi2.compose.ui.barOverContent
import com.ichi2.compose.ui.pageBottomInset
import com.ichi2.compose.ui.rememberScrolled
import com.ichi2.compose.ui.scrollingPageEdges
import com.ichi2.utils.VersionUtils.pkgVersionName
import kotlinx.coroutines.flow.drop
import com.ichi2.anki.common.android.R as CommonR

/** What the account card of More shows */
@Immutable
internal data class MoreAccount(
    val profile: String = "",
    /** The account, or null when no one is signed in */
    val username: String? = null,
    /** The user's own sync server, or null for AnkiWeb */
    val server: String? = null,
    /** When the collection last synced, in milliseconds since the epoch, or 0 */
    val lastSync: Long = 0,
    /** Whether a sync is running now */
    val syncing: Boolean = false,
) {
    val signedIn get() = username != null
}

internal interface MoreActions {
    fun onAccount()

    /** Syncs, or signs in first when there is no account */
    fun onSync()

    fun onRow(row: MoreRow)

    fun onResult(result: SettingsSearchEntry)
}

/**
 * More (docs/redesign/ink-and-signal.md §6.7), the bottom bar's last tab on phones and the first pane of Settings on
 * large screens: a search field, the account, then every page and tool under five headings.
 * Searching filters the rows and every setting on their pages.
 *
 * @param onBack null where More is a tab
 * @param selectedRow the row whose page is open beside this pane, see also [accountSelected]
 */
@Composable
internal fun MoreScreen(
    title: String,
    account: MoreAccount,
    rows: List<MoreRow>,
    index: List<SettingsSearchEntry>,
    actions: MoreActions,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
    selectedRow: MoreRow? = null,
    accountSelected: Boolean = false,
    rowValues: Map<MoreRow, String> = emptyMap(),
    onSearchStart: () -> Unit = {},
    listState: LazyListState = rememberLazyListState(),
    searchBackHandler: @Composable (searching: Boolean, clearSearch: () -> Unit) -> Unit = { searching, clearSearch ->
        BackHandler(enabled = searching, onBack = clearSearch)
    },
) {
    val foundation = MaterialTheme.foundation
    var query by rememberSaveable { mutableStateOf("") }
    val focus = LocalFocusManager.current
    val clearSearch = {
        query = ""
        focus.clearFocus()
    }
    searchBackHandler(query.isNotEmpty(), clearSearch)
    val results = remember(query, index) { index.matchingSettings(query) }
    // from the start with every other search, but where it was for who comes back from a page
    LaunchedEffect(listState) { snapshotFlow { query }.drop(1).collect { listState.scrollToItem(0) } }
    val searchField: @Composable () -> Unit = {
        SearchField(
            query = query,
            onQueryChange = {
                if (query.isBlank() && it.isNotBlank()) onSearchStart()
                query = it
            },
            prompt = stringResource(R.string.settings_search),
            modifier = Modifier.padding(horizontal = foundation.spacing.screenMargin),
        )
    }
    val listBody: LazyListScope.() -> Unit = {
        if (query.isBlank()) {
            item(key = "account") { AccountCard(account, actions, accountSelected) }
            MoreSection.entries.forEach { section ->
                section(section, rows.filter { it.section == section }, selectedRow, rowValues, actions)
            }
        } else {
            results(results, query) {
                clearSearch()
                actions.onResult(it)
            }
        }
    }
    val rootModifier =
        modifier
            .fillMaxSize()
            .background(foundation.colors.background)
            .then(
                if (onBack == null) {
                    // the bottom bar is laid out below the tab, and already stands clear of the system bar
                    Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(tabSides)).imePadding()
                } else {
                    Modifier.scrollingPageEdges()
                },
            )
    if (onBack == null) {
        val scrolled by rememberScrolled(listState)
        Column(rootModifier) {
            ScreenTitleBar(title, onBack = null, modifier = Modifier.zIndex(1f), scrolled = scrolled)
            LazyColumn(
                state = listState,
                modifier =
                    Modifier
                        .weight(1f)
                        .clipToBounds()
                        .testTag(MORE_LIST_TAG)
                        // hands scrolling to the bottom bar's HideViewOnScrollBehavior
                        .nestedScroll(rememberNestedScrollInteropConnection()),
                contentPadding = PaddingValues(top = 4.dp, bottom = 24.dp),
            ) {
                item(key = "search") { searchField() }
                listBody()
            }
        }
    } else {
        // In Settings (phone activity and tablet left pane), keep the title and search pinned
        // above the scrolling list so they align with the detail pane and stay reachable.
        Column(rootModifier) {
            val scrolled by rememberScrolled(listState)
            Column(Modifier.zIndex(1f).barOverContent(scrolled).padding(bottom = 8.dp)) {
                ScreenTitleBar(title, onBack)
                searchField()
            }
            KeepFocusClear {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.weight(1f).clipToBounds().testTag(MORE_LIST_TAG),
                    contentPadding = PaddingValues(bottom = pageBottomInset() + 24.dp),
                    content = listBody,
                )
            }
        }
    }
}

private fun LazyListScope.section(
    section: MoreSection,
    rows: List<MoreRow>,
    selectedRow: MoreRow?,
    rowValues: Map<MoreRow, String>,
    actions: MoreActions,
) {
    if (rows.isEmpty()) return
    item(key = section) {
        GroupHeading(stringResource(section.title), Modifier.padding(horizontal = MaterialTheme.foundation.spacing.screenMargin))
    }
    itemsIndexed(rows, key = { _, row -> row }) { index, row ->
        val context = LocalContext.current
        val currentValue = row.currentValue(rowValues)
        val stackValue = LocalDensity.current.fontScale > VALUE_INLINE_MAX_SCALE
        val isSelected = row == selectedRow
        SegmentedRow(
            title = AnnotatedString(row.title(context)),
            icon = row.icon,
            value = if (stackValue) currentValue else null,
            onClick = { actions.onRow(row) },
            isFirst = index == 0,
            isLast = index == rows.lastIndex,
            selected = isSelected,
            trailing =
                if (!stackValue || row.opensScreen) {
                    {
                        MoreRowTrailing(
                            value = if (stackValue) null else currentValue,
                            selected = isSelected,
                            opensScreen = row.opensScreen,
                        )
                    }
                } else {
                    null
                },
            modifier = Modifier.padding(horizontal = MaterialTheme.foundation.spacing.screenMargin),
        )
    }
}

@Composable
private fun MoreRowTrailing(
    value: String?,
    selected: Boolean,
    opensScreen: Boolean,
) {
    val foundation = MaterialTheme.foundation
    val alpha by animateFloatAsState(
        targetValue = if (value != null) 1f else 0f,
        animationSpec = foundation.motion.state(),
        label = "more row value",
    )
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (value != null) {
            Text(
                text = value,
                style = foundation.type.body,
                color = if (selected) MaterialTheme.colorScheme.onSecondaryContainer else foundation.colors.onBackgroundMuted,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 132.dp).graphicsLayer { this.alpha = alpha },
            )
        }
        if (opensScreen) SettingsChevron()
    }
}

/** What the page behind this row is set to, where one value says it */
@Composable
private fun MoreRow.currentValue(asyncValues: Map<MoreRow, String>): String? =
    when (this) {
        MoreRow.APPEARANCE -> stringResource(Prefs.hayakiTheme.label)
        MoreRow.ABOUT -> pkgVersionName
        else -> asyncValues[this]
    }

private fun LazyListScope.results(
    results: List<SettingsSearchEntry>,
    query: String,
    onResult: (SettingsSearchEntry) -> Unit,
) {
    item(key = "count") {
        val foundation = MaterialTheme.foundation
        Text(
            if (results.isEmpty()) {
                stringResource(R.string.settings_search_empty)
            } else {
                pluralStringResource(R.plurals.settings_search_results, results.size, results.size)
            },
            style = foundation.type.label,
            color = foundation.colors.onBackgroundMuted,
            modifier =
                Modifier
                    .padding(horizontal = foundation.spacing.screenMargin + 16.dp)
                    .padding(top = 24.dp, bottom = 8.dp),
        )
    }
    itemsIndexed(results, key = { _, entry -> entry.id }) { index, entry ->
        val path = entry.matchedDetails(query)?.let { "${entry.path} · $it" } ?: entry.path
        SegmentedRow(
            title = highlightSearchMatch(entry.title, query),
            summary = highlightSearchMatch(path, query),
            onClick = { onResult(entry) },
            isFirst = index == 0,
            isLast = index == results.lastIndex,
            trailing = if (entry.row?.opensScreen == false) null else ({ SettingsChevron() }),
            modifier = Modifier.padding(horizontal = MaterialTheme.foundation.spacing.screenMargin),
        )
    }
}

/** Who syncs, and when they last did. The card opens the sync settings, which also switch profiles. */
@Composable
private fun AccountCard(
    account: MoreAccount,
    actions: MoreActions,
    selected: Boolean,
) {
    val foundation = MaterialTheme.foundation
    val scheme = MaterialTheme.colorScheme
    val ink = if (selected) scheme.onSecondaryContainer else foundation.colors.onBackground
    val muted = if (selected) scheme.onSecondaryContainer else foundation.colors.onBackgroundMuted
    val buttonBelow = LocalDensity.current.fontScale > ACCOUNT_BUTTON_BELOW_SCALE
    Column(
        modifier =
            Modifier
                .padding(start = foundation.spacing.screenMargin, end = foundation.spacing.screenMargin, top = 16.dp)
                .fillMaxWidth()
                .heightIn(min = 72.dp)
                .clip(foundation.shapes.group)
                .background(if (selected) scheme.secondaryContainer else scheme.surfaceContainerLow)
                .clickable(role = Role.Button, onClick = actions::onAccount)
                .then(if (selected) Modifier.semantics { this.selected = true } else Modifier)
                .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            // who is signed in is a status, so the mark is neutral (docs/redesign/ink-and-signal.md §4.1 rule 2)
            Box(
                Modifier.size(40.dp).background(scheme.surfaceContainerHigh, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painterResource(if (account.signedIn) R.drawable.symbol_cloud_done else R.drawable.symbol_cloud_off),
                    contentDescription = null,
                    modifier = Modifier.size(24.dp),
                    tint = scheme.onSurfaceVariant,
                )
            }
            Column(Modifier.weight(1f)) {
                if (account.profile.isNotBlank()) {
                    Text(account.profile, style = foundation.type.studyTitle, color = ink)
                }
                if (account.signedIn) {
                    val who = listOfNotNull(account.username, account.server).joinToString(" · ")
                    Text(who, style = foundation.type.body, color = muted)
                    if (account.lastSync > 0) {
                        Text(
                            stringResource(R.string.polish_more_synced_ago, account.lastSync.relativeToNow()),
                            style = foundation.type.body,
                            color = muted,
                        )
                    }
                } else {
                    Text(stringResource(R.string.polish_more_signed_out_summary), style = foundation.type.body, color = muted)
                }
            }
            if (!buttonBelow) AccountSyncButton(account.signedIn, account.syncing, actions::onSync)
        }
        if (buttonBelow) AccountSyncButton(account.signedIn, account.syncing, actions::onSync, Modifier.fillMaxWidth())
    }
}

@Composable
private fun AccountSyncButton(
    signedIn: Boolean,
    syncing: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (signedIn) {
        TonalButton(
            label = stringResource(CommonR.string.button_sync),
            onClick = onClick,
            modifier = modifier,
            size = ButtonSize.Small,
            busy = syncing,
        )
    } else {
        PrimaryButton(
            label = TR.syncSignIn(),
            onClick = onClick,
            modifier = modifier,
            size = ButtonSize.Small,
        )
    }
}

private fun Long.relativeToNow(): String =
    DateUtils.getRelativeTimeSpanString(this, TimeManager.time.intTimeMS(), DateUtils.MINUTE_IN_MILLIS).toString()

private val tabSides = WindowInsetsSides.Top + WindowInsetsSides.Horizontal

/** Beyond this text size the account's Sync button takes its own line */
private const val ACCOUNT_BUTTON_BELOW_SCALE = 1.3f

private const val VALUE_INLINE_MAX_SCALE = 1.3f

internal const val MORE_LIST_TAG = "more-list"
