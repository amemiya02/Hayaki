// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.preferences

import android.text.style.URLSpan
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.core.text.parseAsHtml
import com.ichi2.anki.CommonString
import com.ichi2.anki.R
import com.ichi2.anki.ui.internationalization.trCase
import com.ichi2.compose.theme.foundation
import com.ichi2.compose.ui.GroupHeading
import com.ichi2.compose.ui.dialogs.ConfirmationDialog
import com.ichi2.compose.ui.dialogs.DialogAction

internal data class AboutScreenState(
    val version: String,
    val buildDate: String,
    val backendVersion: String,
    val fsrsVersion: String?,
    val copyDebugInfoLabel: String,
    val updateCheckEnabled: Boolean,
)

@Composable
internal fun AboutScreen(
    state: AboutScreenState,
    searchTarget: String?,
    onBack: (() -> Unit)?,
    onLogo: () -> Unit,
    onLink: (String) -> Unit,
    onSupportUpstream: () -> Unit,
    onCopyDebugInfo: () -> Unit,
    onCheckForUpdates: () -> Unit,
    onUpdateCheckEnabledChange: (Boolean) -> Unit,
) {
    val foundation = MaterialTheme.foundation
    val name = stringResource(CommonString.fork_name)
    SettingsScrollPage(stringResource(CommonString.pref_cat_about_title), onBack) {
        Column(
            Modifier.fillMaxWidth().padding(top = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Image(
                painterResource(R.mipmap.hayaki_mark),
                contentDescription = name,
                modifier = Modifier.size(88.dp).clip(foundation.shapes.dialog).clickable(role = Role.Button, onClick = onLogo),
            )
            Text(name, style = foundation.type.pageTitle, color = foundation.colors.onBackground)
            AboutValue(state.version, searchTarget == "version")
            AboutValue(state.buildDate, searchTarget == "build_date")
            AboutValue(state.backendVersion, searchTarget == "backend_version")
            state.fsrsVersion?.let { AboutValue(it, searchTarget == "fsrs_version") }
        }
        val forkLinks =
            linksIn(
                stringResource(
                    CommonString.about_fork_description,
                    stringResource(R.string.link_source),
                    stringResource(R.string.link_contributors),
                ),
            )
        Column {
            AboutGroupTitle(stringResource(CommonString.about_fork_title), searchTarget == "about_contributors_title")
            SegmentedGroup { for (link in forkLinks) linkRow(link, onLink) }
        }
        val licenseLinks =
            linksIn(
                stringResource(
                    CommonString.license_description,
                    stringResource(R.string.licence_wiki),
                    stringResource(R.string.link_agpl_wiki),
                    stringResource(R.string.link_fork_source),
                ),
            )
        val otherLicenses = linksIn(stringResource(CommonString.other_licenses, stringResource(R.string.dependency_license_wiki)))
        Column {
            AboutGroupTitle(stringResource(CommonString.license), searchTarget == "about_license_title")
            SegmentedGroup {
                for (link in licenseLinks) linkRow(link, onLink, isSearchTarget = searchTarget == "license_description")
                for (link in otherLicenses) linkRow(link, onLink)
            }
        }
        SettingsSection {
            row { isFirst, isLast ->
                SegmentedRow(
                    stringResource(CommonString.help_title_support_ankidroid),
                    icon = R.drawable.symbol_volunteer_activism,
                    onClick = onSupportUpstream,
                    isFirst = isFirst,
                    isLast = isLast,
                )
            }
            row { isFirst, isLast ->
                SettingsSearchTarget(searchTarget == "check_for_updates") { modifier, highlighted ->
                    SegmentedRow(
                        trCase().checkForUpdates(),
                        icon = R.drawable.symbol_download,
                        onClick = onCheckForUpdates,
                        isFirst = isFirst,
                        isLast = isLast,
                        modifier = modifier,
                        highlighted = highlighted,
                    )
                }
            }
            row { isFirst, isLast ->
                SettingsSearchTarget(searchTarget == "auto_check_for_updates") { modifier, highlighted ->
                    SegmentedSwitchRow(
                        stringResource(CommonString.update_check_auto),
                        checked = state.updateCheckEnabled,
                        onChange = onUpdateCheckEnabledChange,
                        isFirst = isFirst,
                        isLast = isLast,
                        modifier = modifier,
                        highlighted = highlighted,
                        icon = R.drawable.symbol_sync,
                    )
                }
            }
            row { isFirst, isLast ->
                SettingsSearchTarget(searchTarget == "copy_debug_info") { modifier, highlighted ->
                    SegmentedRow(
                        state.copyDebugInfoLabel,
                        icon = R.drawable.symbol_content_copy,
                        onClick = onCopyDebugInfo,
                        isFirst = isFirst,
                        isLast = isLast,
                        modifier = modifier,
                        highlighted = highlighted,
                    )
                }
            }
        }
    }
}

private class AboutLink(
    val label: String,
    val url: String,
)

/** The links of a translated text */
@Composable
private fun linksIn(html: String): List<AboutLink> =
    remember(html) {
        val text = html.parseAsHtml()
        text.getSpans(0, text.length, URLSpan::class.java).map { link ->
            AboutLink(text.subSequence(text.getSpanStart(link), text.getSpanEnd(link)).toString(), link.url)
        }
    }

private fun SegmentedGroupScope.linkRow(
    link: AboutLink,
    onLink: (String) -> Unit,
    isSearchTarget: Boolean = false,
) = row { isFirst, isLast ->
    SettingsSearchTarget(isSearchTarget) { modifier, highlighted ->
        SegmentedRow(
            link.label,
            onClick = { onLink(link.url) },
            isFirst = isFirst,
            isLast = isLast,
            modifier = modifier,
            highlighted = highlighted,
            trailing = {
                Icon(painterResource(R.drawable.symbol_open_in_new), null, tint = MaterialTheme.foundation.colors.onBackgroundMuted)
            },
        )
    }
}

@Composable
private fun AboutValue(
    value: String,
    isSearchTarget: Boolean,
) {
    val foundation = MaterialTheme.foundation
    SettingsSearchTarget(isSearchTarget) { modifier, highlighted ->
        Text(
            value,
            modifier.aboutHighlight(highlighted).padding(horizontal = 4.dp),
            style = foundation.type.body,
            textAlign = TextAlign.Center,
            color = foundation.colors.onBackgroundMuted,
        )
    }
}

@Composable
private fun AboutGroupTitle(
    title: String,
    isSearchTarget: Boolean,
) {
    SettingsSearchTarget(isSearchTarget) { modifier, highlighted ->
        GroupHeading(title, modifier.aboutHighlight(highlighted), above = 0.dp)
    }
}

@Composable
private fun Modifier.aboutHighlight(highlighted: Boolean): Modifier {
    val foundation = MaterialTheme.foundation
    return if (highlighted) border(foundation.shapes.hairline, foundation.colors.emphasis, foundation.shapes.button) else this
}

@Composable
internal fun EnableDeveloperOptionsDialog(
    onCancel: () -> Unit,
    onEnable: () -> Unit,
) {
    ConfirmationDialog(
        title = stringResource(CommonString.dev_options_enabled_pref),
        message = stringResource(CommonString.dev_options_warning),
        markIcon = R.drawable.symbol_warning,
        confirm = DialogAction(stringResource(CommonString.dialog_ok), onEnable),
        dismissText = stringResource(CommonString.dialog_cancel),
        onDismissRequest = onCancel,
        properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false, usePlatformDefaultWidth = false),
    )
}
