// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.preferences

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.ichi2.anki.CollectionManager
import com.ichi2.anki.CommonString
import com.ichi2.anki.DeckPicker
import com.ichi2.anki.R
import com.ichi2.anki.dialogs.DatabaseErrorDialog.DatabaseErrorDialogType
import com.ichi2.anki.ui.preferences.screens.BackupLimitsPresenter

/**
 * The Backups page: making and restoring a backup, then how often to make them and how many to keep.
 */
class BackupLimitsSettingsFragment : RemainingSettingsFragment(R.id.settings_backups) {
    init {
        BackupLimitsPresenter(this).also { it.observeLifecycle() }
    }

    override val preferenceResource: Int
        get() = R.xml.preferences_backup_limits

    override val analyticsScreenNameConstant: String
        get() = "prefs.backup_limits"

    override fun initSubscreen() {
        // initialization handled by BackupLimitsPresenter
    }

    override val settingsPageTitle: String
        get() = CollectionManager.TR.preferencesBackups()

    @Composable
    override fun SettingsHeader() {
        // both replace or read the open collection, which DeckPicker looks after
        val deckPicker = activity as? DeckPicker ?: return
        SettingsSection {
            row { isFirst, isLast ->
                SettingsSearchTarget(settingsSearchTarget == CREATE_BACKUP) { modifier, highlighted ->
                    SegmentedRow(
                        title = stringResource(CommonString.menu_create_backup),
                        icon = R.drawable.symbol_save,
                        onClick = { deckPicker.createBackup() },
                        isFirst = isFirst,
                        isLast = isLast,
                        modifier = modifier,
                        highlighted = highlighted,
                    )
                }
            }
            row { isFirst, isLast ->
                SettingsSearchTarget(settingsSearchTarget == RESTORE_BACKUP) { modifier, highlighted ->
                    SegmentedRow(
                        title = stringResource(CommonString.backup_restore),
                        icon = R.drawable.symbol_settings_backup_restore,
                        onClick = { deckPicker.showDatabaseErrorDialog(DatabaseErrorDialogType.DIALOG_CONFIRM_RESTORE_BACKUP) },
                        isFirst = isFirst,
                        isLast = isLast,
                        modifier = modifier,
                        highlighted = highlighted,
                    )
                }
            }
        }
    }

    internal companion object {
        const val CREATE_BACKUP = "create_backup"
        const val RESTORE_BACKUP = "restore_backup"
    }
}
