// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki

import android.content.Context
import android.content.Intent
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.fragment.app.FragmentActivity
import com.ichi2.anki.CollectionManager.TR
import com.ichi2.anki.dialogs.DatabaseErrorDialog.DatabaseErrorDialogType
import com.ichi2.anki.dialogs.EmptyCardsDialogFragment
import com.ichi2.anki.dialogs.help.HelpDialog
import com.ichi2.anki.notetype.ManageNoteTypesDestination
import com.ichi2.anki.preferences.SettingsGroup
import com.ichi2.anki.ui.internationalization.sentenceCase
import com.ichi2.anki.ui.windows.managespace.ManageSpaceActivity
import com.ichi2.anki.utils.ext.showDialogFragment
import timber.log.Timber
import com.ichi2.anki.common.android.R as CommonR

/** The headed groups of More, below its account card (docs/redesign/ink-and-signal.md §6.7) */
internal enum class MoreSection(
    @StringRes val title: Int,
) {
    STUDY(CommonR.string.study_action),
    COLLECTION(R.string.more_section_collection),
    MAINTENANCE(R.string.polish_more_section_maintenance),
    APP(R.string.more_section_app),
    HELP(CommonR.string.help),
}

/**
 * A row of More: either a settings page ([group]) or an action on the collection.
 *
 * @param needsDecks the action is carried out by [DeckPicker], so the row is only offered inside it
 * @param title the row's label, in Anki's own words where it has them
 */
internal enum class MoreRow(
    val section: MoreSection,
    @DrawableRes val icon: Int,
    val group: SettingsGroup? = null,
    private val needsDecks: Boolean = false,
    val title: Context.() -> String = { getString(requireNotNull(group).title) },
) {
    REVIEWER(MoreSection.STUDY, SettingsGroup.STUDYING),
    REMINDERS(MoreSection.STUDY, SettingsGroup.REVIEW_REMINDERS),
    NOTE_TYPES(MoreSection.STUDY, R.drawable.symbol_description, title = { TR.browsingSidebarNotetypes() }),
    CONTROLS(MoreSection.STUDY, SettingsGroup.CONTROLS),

    IMPORT(MoreSection.COLLECTION, R.drawable.symbol_file_open, needsDecks = true, title = { TR.actionsImport() }),
    EXPORT(MoreSection.COLLECTION, R.drawable.symbol_file_export, needsDecks = true, title = { TR.actionsExport() }),
    MANAGE_SPACE(
        MoreSection.COLLECTION,
        R.drawable.symbol_save,
        title = { getString(CommonR.string.pref__manage_space__screen_title) },
    ),
    TRANSFER_GUIDE(MoreSection.COLLECTION, SettingsGroup.TRANSFER_GUIDE),

    BACKUPS(MoreSection.MAINTENANCE, SettingsGroup.BACKUPS),
    CHECK_DATABASE(
        MoreSection.MAINTENANCE,
        R.drawable.symbol_build,
        needsDecks = true,
        title = { TR.sentenceCase.checkDatabase },
    ),
    CHECK_MEDIA(
        MoreSection.MAINTENANCE,
        R.drawable.symbol_photo_library,
        needsDecks = true,
        title = { TR.sentenceCase.checkMediaAction },
    ),
    EMPTY_CARDS(
        MoreSection.MAINTENANCE,
        R.drawable.symbol_delete_sweep,
        needsDecks = true,
        title = { TR.sentenceCase.emptyCards },
    ),

    APPEARANCE(MoreSection.APP, SettingsGroup.APPEARANCE),
    ACCESSIBILITY(MoreSection.APP, SettingsGroup.ACCESSIBILITY),
    GENERAL(MoreSection.APP, SettingsGroup.GENERAL),
    ADVANCED(MoreSection.APP, SettingsGroup.ADVANCED),

    HELP(MoreSection.HELP, CommonR.drawable.symbol_help, title = { getString(CommonR.string.help) }),
    ABOUT(MoreSection.HELP, SettingsGroup.ABOUT),
    DEVELOPER(MoreSection.HELP, SettingsGroup.DEVELOPER),
    ;

    constructor(section: MoreSection, group: SettingsGroup) : this(section, group.icon, group)

    /** Whether the row opens another screen, rather than a dialog over this one */
    val opensScreen get() = group != null || this == NOTE_TYPES || this == MANAGE_SPACE

    companion object {
        /**
         * The rows offered now: a settings page the device or the user has turned off is left out.
         *
         * @param inDeckPicker whether [DeckPicker] hosts the rows
         */
        fun visible(inDeckPicker: Boolean): List<MoreRow> {
            val groups = SettingsGroup.visibleGroups()
            return entries.filter { (it.group == null || it.group in groups) && (inDeckPicker || !it.needsDecks) }
        }
    }
}

/** Carries out a [row] of More that is not a settings page. */
internal fun FragmentActivity.performMoreAction(row: MoreRow) {
    Timber.i("More: %s", row)
    when (row) {
        MoreRow.NOTE_TYPES -> startActivity(ManageNoteTypesDestination().toIntent(this))
        MoreRow.MANAGE_SPACE -> startActivity(Intent(this, ManageSpaceActivity::class.java))
        MoreRow.HELP -> showDialogFragment(HelpDialog.newHelpInstance())
        else -> (this as DeckPicker).performCollectionAction(row)
    }
}

private fun DeckPicker.performCollectionAction(row: MoreRow) =
    when (row) {
        MoreRow.IMPORT -> showImportDialog()
        MoreRow.EXPORT -> exportCollection()
        MoreRow.CHECK_DATABASE -> showDatabaseErrorDialog(DatabaseErrorDialogType.DIALOG_CONFIRM_DATABASE_CHECK)
        MoreRow.CHECK_MEDIA -> mediaCheck()
        MoreRow.EMPTY_CARDS -> EmptyCardsDialogFragment().show(supportFragmentManager, EmptyCardsDialogFragment.TAG)
        else -> error("$row opens a settings page")
    }
