// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.introduction

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.activity.compose.BackHandler
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.core.content.edit
import androidx.core.view.ViewCompat
import androidx.fragment.app.Fragment
import com.ichi2.anki.AnkiActivity
import com.ichi2.anki.DeckPicker
import com.ichi2.anki.IntroductionActivity
import com.ichi2.anki.R
import com.ichi2.anki.common.preferences.sharedPrefs
import com.ichi2.anki.utils.bottomCornerClearance
import com.ichi2.compose.theme.AnkiDroidTheme
import com.ichi2.compose.theme.foundation

/** First-run destination shared by the application host and the existing welcome entry point. */
class WelcomeFragment :
    Fragment(),
    CollectionPermissionScreenLauncher {
    interface Host {
        fun onWelcomeCompleted(nextAction: String?)
    }

    override val permissionScreenLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
            if ((requireActivity() as AnkiActivity).hasCollectionStoragePermissions()) complete(DeckPicker.EXTRA_IMPORT)
        }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View =
        ComposeView(inflater.context).apply {
            id = R.id.welcome_content
            var cornerClearance by mutableIntStateOf(0)
            ViewCompat.setOnApplyWindowInsetsListener(this) { view, insets ->
                cornerClearance = insets.bottomCornerClearance(view)
                insets
            }
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                AnkiDroidTheme {
                    var showGuide by rememberSaveable { mutableStateOf(false) }
                    BackHandler(showGuide) { showGuide = false }
                    val cornerInsets = Modifier.windowInsetsPadding(WindowInsets(bottom = cornerClearance))
                    if (showGuide) {
                        MigrationGuide(onBack = { showGuide = false }, onImport = ::import, modifier = cornerInsets)
                    } else {
                        Welcome(
                            actions = remember { welcomeActions(openGuide = { showGuide = true }) },
                            modifier =
                                Modifier
                                    .background(MaterialTheme.foundation.colors.background)
                                    .then(cornerInsets)
                                    .windowInsetsPadding(WindowInsets.safeDrawing),
                        )
                    }
                }
            }
        }

    private fun welcomeActions(openGuide: () -> Unit) =
        object : WelcomeActions {
            override fun onSync() = complete(DeckPicker.EXTRA_SYNC_SETUP)

            override fun onImport() = import()

            override fun onGetSharedDecks() = complete(EXTRA_SHARED_DECKS)

            override fun onCreateDeck() = complete(EXTRA_CREATE_DECK)

            override fun onTransferGuide() = openGuide()

            override fun onSelfHostedServer() = complete(EXTRA_SYNC_SERVER_SETUP)
        }

    /** Reading a package may need the storage permission, which is asked for first. */
    private fun import() {
        if (!(requireActivity() as AnkiActivity).collectionPermissionScreenWasOpened()) complete(DeckPicker.EXTRA_IMPORT)
    }

    private fun complete(nextAction: String?) {
        val activity = requireActivity()
        if (activity.isFinishing) return
        activity.sharedPrefs().edit { putBoolean(IntroductionActivity.PREF_INTRODUCTION_SLIDES_SHOWN, true) }
        (activity as Host).onWelcomeCompleted(nextAction)
    }
}

/** Opens AnkiWeb's shared Decks once the deck list is ready */
internal const val EXTRA_SHARED_DECKS = "sharedDecksOnStart"

/** Asks for the name of a first Deck once the deck list is ready */
internal const val EXTRA_CREATE_DECK = "createDeckOnStart"

/** Opens the setup of a self-hosted sync server once the deck list is ready */
internal const val EXTRA_SYNC_SERVER_SETUP = "setupSyncServerOnStart"
