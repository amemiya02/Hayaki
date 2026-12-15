// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.preferences

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import com.ichi2.anki.DeckPicker
import com.ichi2.anki.R
import com.ichi2.anki.common.analytics.Analytics
import com.ichi2.anki.dialogs.ImportFileSelectionFragment
import com.ichi2.anki.dialogs.ImportFileSelectionFragment.ImportFileType
import com.ichi2.anki.introduction.MigrationGuide

/** How to bring a collection over with a file, the guide Welcome also offers, then the file picker. */
class TransferGuideFragment : Fragment() {
    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        Analytics.sendAnalyticsScreenView("prefs.transferGuide")
        return settingsComposeView(R.id.settings_transfer_guide) {
            MigrationGuide(onBack = settingsBackAction, onImport = ::chooseFile)
        }
    }

    private fun chooseFile() {
        val activity = requireActivity()
        if (activity is DeckPicker) {
            // the selected file determines the importer
            ImportFileSelectionFragment.openImportFilePicker(activity, ImportFileType.APKG)
        } else {
            startActivity(
                DeckPicker
                    .getIntent(activity)
                    .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                    .putExtra(DeckPicker.EXTRA_IMPORT, true),
            )
        }
    }
}
