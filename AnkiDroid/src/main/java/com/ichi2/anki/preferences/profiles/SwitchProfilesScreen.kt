// SPDX-License-Identifier: GPL-3.0-or-later
// SPDX-FileCopyrightText: 2026 Ashish Yadav <mailtoashish693@gmail.com>

package com.ichi2.anki.preferences.profiles

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ichi2.anki.CommonString
import com.ichi2.anki.R
import com.ichi2.anki.multiprofile.ProfileId
import com.ichi2.anki.multiprofile.ProfileName
import com.ichi2.anki.preferences.ScreenTitleAction
import com.ichi2.anki.preferences.SettingsPage
import com.ichi2.compose.theme.AnkiDroidTheme
import com.ichi2.compose.theme.foundation
import com.ichi2.compose.ui.dialogs.ErrorDialog
import com.ichi2.compose.ui.dialogs.MessageDialog
import com.ichi2.compose.ui.preview.ThemePreviews
import com.ichi2.compose.ui.segment
import com.ichi2.anki.common.android.R as CommonR

/**
 * Stateless screen listing the user's profiles, with an action in the app bar to add a new one.
 * State lives in [SwitchProfilesViewModel], this only renders and forwards events.
 */
@Composable
fun SwitchProfilesScreen(
    profiles: List<ProfileItem>,
    isAddProfileDialogVisible: Boolean,
    profileBeingRenamed: ProfileItem?,
    profileToSwitchTo: ProfileItem?,
    isSwitchBlocked: Boolean,
    profileSwitchFailed: ProfileItem?,
    onNavigateUp: () -> Unit,
    onProfileClick: (ProfileItem) -> Unit,
    onAddProfileClick: () -> Unit,
    onAddProfileConfirm: (ProfileName) -> Unit,
    onAddProfileDismiss: () -> Unit,
    onEditProfile: (ProfileItem) -> Unit,
    onRenameProfileConfirm: (ProfileName) -> Unit,
    onRenameProfileDismiss: () -> Unit,
    onSwitchProfileConfirm: () -> Unit,
    onSwitchProfileDismiss: () -> Unit,
    onSwitchBlockedDismiss: () -> Unit,
    onSwitchFailedDismiss: () -> Unit,
    onDeleteProfile: (ProfileItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    val list = rememberLazyListState()
    SettingsPage(
        stringResource(CommonString.switch_profile),
        onNavigateUp,
        modifier,
        scroll = list,
        actions = { ScreenTitleAction(CommonR.drawable.symbol_add, stringResource(CommonString.add_profile), onAddProfileClick) },
    ) { edges ->
        LazyColumn(state = list, contentPadding = edges) {
            itemsIndexed(profiles, key = { _, profile -> profile.id.value }) { index, profile ->
                ProfileRow(
                    profile = profile,
                    onClick = { onProfileClick(profile) },
                    onEditClick = { onEditProfile(profile) },
                    onDeleteClick = { onDeleteProfile(profile) },
                    isFirst = index == 0,
                    isLast = index == profiles.lastIndex,
                )
            }
        }
    }

    if (isAddProfileDialogVisible) {
        AddProfileDialog(
            existingNames = profiles.map { it.name },
            onDismissRequest = onAddProfileDismiss,
            onConfirm = onAddProfileConfirm,
        )
    }

    profileBeingRenamed?.let { profile ->
        RenameProfileDialog(
            currentName = profile.name,
            existingNames = profiles.filter { it.id != profile.id }.map { it.name },
            onDismissRequest = onRenameProfileDismiss,
            onConfirm = onRenameProfileConfirm,
        )
    }

    profileToSwitchTo?.let { profile ->
        MessageDialog(
            title = stringResource(CommonString.switch_profile_title, profile.name),
            message = stringResource(CommonString.switch_profile_message, stringResource(CommonString.app_name)),
            confirmText = stringResource(CommonString.switch_profile_confirm),
            onConfirm = onSwitchProfileConfirm,
            onDismissRequest = onSwitchProfileDismiss,
        )
    }

    if (isSwitchBlocked) {
        ErrorDialog(
            title = stringResource(CommonString.switch_profile),
            message = stringResource(CommonString.switch_profile_blocked, stringResource(CommonString.app_name)),
            onDismissRequest = onSwitchBlockedDismiss,
            dismissText = stringResource(CommonString.dialog_ok),
        )
    }

    profileSwitchFailed?.let { profile ->
        ErrorDialog(
            title = stringResource(CommonString.switch_profile),
            message = stringResource(CommonString.switch_profile_failed, profile.name),
            onDismissRequest = onSwitchFailedDismiss,
            dismissText = stringResource(CommonString.dialog_ok),
        )
    }
}

private val AvatarSize = 40.dp

@Composable
private fun ProfileRow(
    profile: ProfileItem,
    onClick: () -> Unit,
    onEditClick: () -> Unit,
    onDeleteClick: () -> Unit,
    isFirst: Boolean,
    isLast: Boolean,
    modifier: Modifier = Modifier,
) {
    val paper = MaterialTheme.foundation
    val interactions = remember { MutableInteractionSource() }
    Row(
        modifier =
            modifier
                .segment(isFirst, isLast, interactions = interactions)
                .clickable(interactionSource = interactions, onClick = onClick)
                .heightIn(min = paper.spacing.listRow)
                .padding(start = 16.dp, top = 8.dp, end = 4.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier =
                Modifier
                    .size(AvatarSize)
                    .clip(CircleShape)
                    .background(paper.colors.primary),
            contentAlignment = Alignment.Center,
        ) {
            Text(text = profile.initial, color = paper.colors.onPrimary, style = paper.type.studyTitle)
        }
        Text(
            text = profile.name,
            modifier = Modifier.weight(1f).padding(horizontal = 16.dp),
            style = paper.type.rowTitle,
            color = paper.colors.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        ScreenTitleAction(R.drawable.symbol_edit, stringResource(CommonString.edit_profile), onEditClick)
        ScreenTitleAction(CommonR.drawable.symbol_delete, stringResource(CommonString.delete_profile), onDeleteClick)
    }
}

@ThemePreviews
@Composable
private fun SwitchProfilesScreenPreview() {
    AnkiDroidTheme {
        SwitchProfilesScreen(
            profiles =
                listOf(
                    ProfileItem(id = ProfileId.DEFAULT, name = "Default"),
                    ProfileItem(id = ProfileId("p_work"), name = "Work"),
                ),
            isAddProfileDialogVisible = false,
            profileBeingRenamed = null,
            profileToSwitchTo = null,
            isSwitchBlocked = false,
            profileSwitchFailed = null,
            onNavigateUp = {},
            onProfileClick = {},
            onAddProfileClick = {},
            onAddProfileConfirm = {},
            onAddProfileDismiss = {},
            onEditProfile = {},
            onRenameProfileConfirm = {},
            onRenameProfileDismiss = {},
            onSwitchProfileConfirm = {},
            onSwitchProfileDismiss = {},
            onSwitchBlockedDismiss = {},
            onSwitchFailedDismiss = {},
            onDeleteProfile = {},
        )
    }
}
