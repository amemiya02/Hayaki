// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.notifications

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.view.ContextThemeWrapper
import androidx.core.app.NotificationCompat
import androidx.core.content.withStyledAttributes
import com.ichi2.anki.IntentHandler
import com.ichi2.anki.NotificationChannel
import com.ichi2.anki.R
import com.ichi2.anki.settings.PrefsRepository
import com.ichi2.anki.settings.enums.DayTheme
import com.ichi2.anki.common.android.R as CommonR

private val PROGRESS_FRACTION = Regex("""(\d+)\s*/\s*(\d+)""")

/** Android supplies the notification's app name from the manifest. */
fun Context.hayakiNotification(channel: NotificationChannel): NotificationCompat.Builder {
    val fallback = getColor(CommonR.color.foundation_light_primary)
    var accent = fallback
    runCatching {
        val styleRes = PrefsRepository(this).hayakiTheme.styleFor(DayTheme.LIGHT)
        ContextThemeWrapper(this, styleRes).withStyledAttributes(attrs = CommonR.styleable.ComposeTheme) {
            accent = getColor(CommonR.styleable.ComposeTheme_colorPrimary, fallback)
        }
    }
    return NotificationCompat
        .Builder(this, channel.id)
        .setSmallIcon(R.drawable.ic_hayaki_notification)
        .setColor(accent)
}

/** Formats progress status fragments onto one quiet line separated by a middle dot. */
fun formatNotificationLine(vararg parts: String): String =
    parts
        .asSequence()
        .map { it.replace('\n', ' ').trim() }
        .filter { it.isNotEmpty() }
        .joinToString(" · ")

/** Extracts determinate (done, total) counts from a progress text such as "120/480", if present. */
fun parseDeterminateProgress(text: CharSequence): Pair<Int, Int>? {
    val match = PROGRESS_FRACTION.find(text) ?: return null
    val done = match.groupValues[1].toIntOrNull() ?: return null
    val total = match.groupValues[2].toIntOrNull() ?: return null
    if (total <= 0 || done < 0 || done > total) return null
    return done to total
}

/** Applies determinate progress when counts are known, or indeterminate progress otherwise. */
fun NotificationCompat.Builder.setSmartProgress(text: CharSequence): NotificationCompat.Builder {
    val determinate = parseDeterminateProgress(text)
    return if (determinate != null) {
        setProgress(determinate.second, determinate.first, false)
    } else {
        setProgress(0, 0, true)
    }
}

/** Intent action handled by [IntentHandler] to start a sync. */
internal const val ACTION_DO_SYNC = "com.ichi2.anki.DO_SYNC"

/** Opens the app's sync intent so the user can retry a failed background sync from the notification. */
fun syncRetryPendingIntent(context: Context): PendingIntent {
    val intent =
        Intent(context, IntentHandler::class.java)
            .setAction(ACTION_DO_SYNC)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    return PendingIntent.getActivity(
        context,
        NotificationId.SYNC_RETRY_REQUEST,
        intent,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
}
