// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.text.format.DateFormat
import android.text.format.DateUtils
import android.text.format.Formatter
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.fragment.app.Fragment
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.ichi2.anki.account.AccountActivity
import com.ichi2.anki.common.storage.CollectionHelper
import com.ichi2.anki.common.time.TimeManager
import com.ichi2.anki.preferences.SettingsSearchEntry
import com.ichi2.anki.preferences.buildSettingsSearchIndex
import com.ichi2.anki.reviewreminders.ReviewRemindersDatabase
import com.ichi2.anki.settings.Prefs
import com.ichi2.anki.worker.UniqueWorkNames
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Calendar
import java.util.Date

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
    var rowValues by mutableStateOf<Map<MoreRow, String>>(emptyMap())
        private set

    private var valuesJob: Job? = null
    private var syncStateJob: Job? = null

    private val accountKeys by lazy {
        listOf(R.string.last_successful_sync_time_key, R.string.username_key, R.string.hkey_key).map(Prefs::key)
    }

    // a field: SharedPreferences only holds its listeners weakly
    private val accountListener =
        SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key in accountKeys) account = readAccount(syncing = account.syncing)
        }

    init {
        fragment.lifecycle.addObserver(this)
    }

    override fun onResume(owner: LifecycleOwner) {
        account = readAccount(syncing = account.syncing)
        rows = MoreRow.visible(inDeckPicker = fragment.requireActivity() is DeckPicker)
        index = buildSettingsSearchIndex(fragment, rows)
        Prefs.sharedPrefs.registerOnSharedPreferenceChangeListener(accountListener)
        loadRowValues()
        observeSyncWork()
    }

    override fun onPause(owner: LifecycleOwner) {
        valuesJob?.cancel()
        syncStateJob?.cancel()
        Prefs.sharedPrefs.unregisterOnSharedPreferenceChangeListener(accountListener)
    }

    /** Reads the settings again, whose values the search also matches. */
    fun refreshIndex() {
        if (fragment.isResumed) index = buildSettingsSearchIndex(fragment, rows)
    }

    private fun readAccount(syncing: Boolean = false) =
        MoreAccount(
            profile =
                AnkiDroidApp.instance.profileManager
                    ?.let { it.getAllProfiles()[it.activeProfileContext.profileId]?.displayName?.value }
                    .orEmpty(),
            username = Prefs.username.orEmpty().takeIf { isLoggedIn() },
            server = if (usesAnkiWeb()) "AnkiWeb".takeIf { isLoggedIn() } else syncServerDisplayName(),
            lastSync = Prefs.lastSuccessfulSyncTime,
            syncing = syncing,
        )

    private fun observeSyncWork() {
        syncStateJob?.cancel()
        val context = fragment.context?.applicationContext ?: return
        val manager = runCatching { WorkManager.getInstance(context) }.getOrNull() ?: return
        syncStateJob =
            fragment.lifecycleScope.launch {
                try {
                    manager.getWorkInfosForUniqueWorkFlow(UniqueWorkNames.SYNC).collect { infos ->
                        val active = infos.any { it.state == WorkInfo.State.RUNNING }
                        if (account.syncing != active) account = account.copy(syncing = active)
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    // WorkManager may not be initialized in unit tests
                }
            }
    }

    private fun loadRowValues() {
        valuesJob?.cancel()
        val context = fragment.context?.applicationContext ?: return
        valuesJob =
            fragment.lifecycleScope.launch {
                val loaded =
                    withContext(ioDispatcher) {
                        buildMap {
                            readRemindersCount(context)?.let { put(MoreRow.REMINDERS, it) }
                            readLastBackupLabel(context)?.let { put(MoreRow.BACKUPS, it) }
                            readSpaceLabel(context)?.let { put(MoreRow.MANAGE_SPACE, it) }
                        }
                    }
                rowValues = loaded
            }
    }

    private suspend fun readRemindersCount(context: Context): String? =
        try {
            val count = ReviewRemindersDatabase.getAllReminders().getRemindersList().size
            if (count > 0) {
                context.resources.getQuantityString(R.plurals.polish_more_reminders_count, count, count)
            } else {
                null
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }

    private fun readLastBackupLabel(context: Context): String? =
        try {
            val colPath = CollectionHelper.getCollectionPath(context)
            val backups = BackupManager.getBackups(colPath)
            val latest =
                backups
                    .mapNotNull { file ->
                        BackupManager.getBackupDate(file.name)
                            ?: Date(file.lastModified()).takeIf { file.lastModified() > 0 }
                    }.maxByOrNull { it.time }
            latest?.let { formatShortBackupTime(context, it) }
        } catch (_: Exception) {
            null
        }

    private suspend fun readSpaceLabel(context: Context): String? =
        try {
            val dir = CollectionHelper.getCurrentAnkiDroidDirectory(context)
            if (!dir.isDirectory) return null
            val totalBytes = directorySizeBytes(dir)
            if (totalBytes > 0) Formatter.formatShortFileSize(context, totalBytes) else null
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
}

internal fun formatShortBackupTime(
    context: Context,
    date: Date,
): String {
    val now = TimeManager.time.calendar()
    val then = TimeManager.time.calendar().apply { time = date }
    val sameDay =
        now.get(Calendar.YEAR) == then.get(Calendar.YEAR) &&
            now.get(Calendar.DAY_OF_YEAR) == then.get(Calendar.DAY_OF_YEAR)
    return if (sameDay) {
        context.getString(R.string.polish_today_time, DateFormat.getTimeFormat(context).format(date))
    } else {
        DateUtils.formatDateTime(
            context,
            date.time,
            DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_ABBREV_MONTH or DateUtils.FORMAT_SHOW_TIME,
        )
    }
}

private suspend fun directorySizeBytes(dir: File): Long {
    var total = 0L
    for (file in dir.walkTopDown()) {
        currentCoroutineContext().ensureActive()
        if (file.isFile) total += file.length()
    }
    return total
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
