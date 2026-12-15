// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.introduction

import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.ichi2.anki.CommonString
import com.ichi2.anki.R
import com.ichi2.anki.account.SyncPrimaryButton
import com.ichi2.anki.preferences.SegmentedRow
import com.ichi2.anki.preferences.SettingsDivider
import com.ichi2.anki.preferences.SettingsPage
import com.ichi2.compose.theme.foundation

/** The ways to a first collection that [Welcome] offers */
interface WelcomeActions {
    /** Signs in to AnkiWeb, then downloads the collection */
    fun onSync()

    fun onImport()

    fun onGetSharedDecks()

    fun onCreateDeck()

    fun onTransferGuide()

    fun onSelfHostedServer()
}

/**
 * Welcome (docs/redesign/ink-and-signal.md §6.8): what a first run shows, and the Decks tab of a collection without
 * Decks. Syncing comes first; the other ways follow as rows.
 */
@Composable
internal fun Welcome(
    actions: WelcomeActions,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
) {
    val foundation = MaterialTheme.foundation
    val packageName = LocalContext.current.packageName
    BoxWithConstraints(modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            Modifier
                .verticalScroll(rememberScrollState())
                .heightIn(min = maxHeight)
                .padding(contentPadding)
                .widthIn(max = 560.dp)
                .padding(horizontal = foundation.spacing.screenMargin),
            // the last two ways stand at the foot of the screen, or below the rows when the text is large
            verticalArrangement = Arrangement.SpaceBetween,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(Modifier.padding(top = 48.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Image(painterResource(R.mipmap.hayaki_mark), contentDescription = null, modifier = Modifier.size(88.dp))
                Text(
                    stringResource(CommonString.paper_welcome_title),
                    modifier = Modifier.padding(top = 24.dp).semantics { heading() },
                    style = foundation.type.pageTitle,
                    color = foundation.colors.onBackground,
                    textAlign = TextAlign.Center,
                )
                Text(
                    stringResource(CommonString.paper_welcome_body),
                    modifier = Modifier.padding(top = 8.dp, bottom = 32.dp),
                    style = foundation.type.lead,
                    color = foundation.colors.onBackgroundMuted,
                    textAlign = TextAlign.Center,
                )
                SyncPrimaryButton(
                    stringResource(CommonString.paper_welcome_sync),
                    actions::onSync,
                    Modifier.heightIn(min = foundation.spacing.primaryButton),
                    icon = R.drawable.symbol_sync,
                )
                Column(Modifier.padding(top = 16.dp)) {
                    SegmentedRow(
                        title = AnnotatedString(stringResource(CommonString.paper_welcome_import)),
                        summary = AnnotatedString(stringResource(CommonString.paper_welcome_import_hint)),
                        icon = R.drawable.symbol_file_open,
                        onClick = actions::onImport,
                        isFirst = true,
                        isLast = false,
                    )
                    SegmentedRow(
                        title = AnnotatedString(stringResource(CommonString.paper_welcome_shared_decks)),
                        icon = R.drawable.symbol_download,
                        onClick = actions::onGetSharedDecks,
                        isFirst = false,
                        isLast = false,
                    )
                    SegmentedRow(
                        title = AnnotatedString(stringResource(CommonString.paper_welcome_create_deck)),
                        icon = R.drawable.symbol_create_new_folder,
                        onClick = actions::onCreateDeck,
                        isFirst = false,
                        isLast = true,
                        modifier =
                            Modifier
                                .semantics { testTagsAsResourceId = true }
                                .testTag("$packageName:id/$CREATE_DECK_TAG"),
                    )
                }
            }
            Column(Modifier.padding(vertical = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                WelcomeTextButton(stringResource(CommonString.paper_sync_from_ankiweb), actions::onTransferGuide)
                WelcomeTextButton(stringResource(CommonString.paper_welcome_sync_server), actions::onSelfHostedServer)
            }
        }
    }
}

@Composable
private fun WelcomeTextButton(
    label: String,
    onClick: () -> Unit,
) {
    val foundation = MaterialTheme.foundation
    TextButton(
        onClick = onClick,
        modifier = Modifier.heightIn(min = foundation.spacing.touchTarget),
        colors = ButtonDefaults.textButtonColors(contentColor = foundation.colors.emphasis),
    ) {
        Text(label, style = foundation.type.button, textAlign = TextAlign.Center)
    }
}

/** The resource id, for device tests, of the action that leaves Welcome without an account or a file */
private const val CREATE_DECK_TAG = "welcome_create_deck"

/** The three steps that bring a collection over with a file, then the button that picks it. */
@Composable
internal fun MigrationGuide(
    onBack: (() -> Unit)?,
    onImport: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val foundation = MaterialTheme.foundation
    SettingsPage(
        title = stringResource(CommonString.paper_welcome_migration_title),
        onBack = onBack,
        modifier = modifier,
        titleBelowNavigation = true,
    ) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(top = 8.dp)) {
            SettingsDivider()
            MigrationStep(
                number = 1,
                title = stringResource(CommonString.paper_welcome_migration_sync),
                detail = stringResource(CommonString.paper_welcome_migration_sync_hint),
            )
            MigrationStep(
                number = 2,
                title = stringResource(CommonString.paper_welcome_migration_export),
                detail = stringResource(CommonString.paper_welcome_migration_export_hint),
            )
            MigrationStep(
                number = 3,
                title = stringResource(CommonString.paper_welcome_migration_import),
                detail = stringResource(CommonString.paper_welcome_migration_import_hint),
            )
        }
        SyncPrimaryButton(
            stringResource(CommonString.paper_sync_choose_file),
            onClick = onImport,
            modifier = Modifier.padding(vertical = 12.dp).heightIn(min = foundation.spacing.primaryButton),
            icon = R.drawable.symbol_file_open,
        )
    }
}

@Composable
private fun MigrationStep(
    number: Int,
    title: String,
    detail: String,
) {
    val foundation = MaterialTheme.foundation
    Row(Modifier.padding(vertical = 14.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Box(
            Modifier.size(30.dp).border(foundation.shapes.hairline, foundation.colors.onBackgroundMuted, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            // a step's number is neither an action nor a selection, so it is not in the accent
            Text(
                stringResource(CommonString.paper_welcome_migration_step, number),
                style = foundation.type.caption,
                color = foundation.colors.onBackgroundMuted,
            )
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, style = foundation.type.rowTitle, color = foundation.colors.onBackground)
            Text(detail, style = foundation.type.body, color = foundation.colors.onBackgroundMuted)
        }
    }
    SettingsDivider()
}
