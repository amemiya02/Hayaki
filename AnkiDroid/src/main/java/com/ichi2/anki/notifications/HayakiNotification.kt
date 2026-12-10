// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.notifications

import android.content.Context
import android.view.ContextThemeWrapper
import androidx.core.app.NotificationCompat
import androidx.core.content.withStyledAttributes
import com.ichi2.anki.NotificationChannel
import com.ichi2.anki.R
import com.ichi2.anki.settings.PrefsRepository
import com.ichi2.anki.settings.enums.DayTheme
import com.ichi2.anki.common.android.R as CommonR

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
