// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki

import android.content.Intent
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.fragment.app.Fragment
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import com.ichi2.anki.account.AccountActivity
import com.ichi2.anki.preferences.SettingsSearchEntry
import com.ichi2.anki.preferences.buildSettingsSearchIndex
import com.ichi2.anki.settings.Prefs

/** Keeps what [MoreScreen] shows up to date while [fragment] is on screen. */
internal class MoreState(
    private val fragment: Fragment,
) : DefaultLifecycleObserver {
    var account by mutableStateOf(MoreAccount())
        private set
    var rows by mutableStateOf(emptyList<MoreRow>())
        private set
    var index by mutableStateOf(emptyList<SettingsSearchEntry>())
        private set

    private val accountKeys by lazy {
        listOf(R.string.last_successful_sync_time_key, R.string.username_key, R.string.hkey_key).map(Prefs::key)
    }

    // a field: SharedPreferences only holds its listeners weakly
    private val accountListener =
        SharedPreferences.OnSharedPreferenceChangeListener { _, key -> if (key in accountKeys) account = readAccount() }

    init {
        fragment.lifecycle.addObserver(this)
    }

    override fun onResume(owner: LifecycleOwner) {
        account = readAccount()
        rows = MoreRow.visible(inDeckPicker = fragment.requireActivity() is DeckPicker)
        index = buildSettingsSearchIndex(fragment, rows)
        Prefs.sharedPrefs.registerOnSharedPreferenceChangeListener(accountListener)
    }

    override fun onPause(owner: LifecycleOwner) {
        Prefs.sharedPrefs.unregisterOnSharedPreferenceChangeListener(accountListener)
    }

    /** Reads the settings again, whose values the search also matches. */
    fun refreshIndex() {
        if (fragment.isResumed) index = buildSettingsSearchIndex(fragment, rows)
    }

    private fun readAccount() =
        MoreAccount(
            profile =
                AnkiDroidApp.instance.profileManager
                    ?.let { it.getAllProfiles()[it.activeProfileContext.profileId]?.displayName?.value }
                    .orEmpty(),
            username = Prefs.username.orEmpty().takeIf { isLoggedIn() },
            server = if (usesAnkiWeb()) "AnkiWeb".takeIf { isLoggedIn() } else syncServerDisplayName(),
            lastSync = Prefs.lastSuccessfulSyncTime,
        )
}

/** Syncs from More's account card, or signs in first when there is no account. */
internal fun Fragment.syncFromMore() {
    val activity = requireActivity()
    when {
        !isLoggedIn() && activity !is DeckPicker -> startActivity(AccountActivity.getIntent(activity))
        activity is DeckPicker -> activity.sync()
        else ->
            startActivity(
                DeckPicker
                    .getIntent(activity, autoSync = true)
                    .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            )
    }
}
