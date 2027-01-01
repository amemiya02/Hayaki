// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.widget

import android.content.Context
import android.os.Build
import androidx.glance.appwidget.GlanceAppWidgetManager
import com.ichi2.anki.common.coroutines.applicationScope
import com.ichi2.anki.launchCatching
import com.ichi2.widget.AddNoteWidget
import com.ichi2.widget.AnalyticsWidgetProvider
import com.ichi2.widget.AnkiDroidWidgetSmall
import com.ichi2.widget.cardanalysis.CardAnalysisWidget
import com.ichi2.widget.deckpicker.DeckPickerWidget
import timber.log.Timber

val RECURRING_WIDGETS: List<Class<out AnalyticsWidgetProvider>> =
    listOf(
        DeckPickerWidget::class.java,
        CardAnalysisWidget::class.java,
    )

val NON_RECURRING_WIDGETS: List<Class<out AnalyticsWidgetProvider>> =
    listOf(
        AddNoteWidget::class.java,
        AnkiDroidWidgetSmall::class.java,
    )

/** Reapply the app locale and appearance to widgets already on the home screen and their picker previews. */
fun refreshHomeScreenWidgets(context: Context) {
    AddNoteWidget.refresh(context)
    AnkiDroidWidgetSmall.refresh(context)
    CardAnalysisWidget.updateCardAnalysisWidgets(context)
    DeckPickerWidget.updateDeckPickerWidgets(context)
    updateWidgetPreviews(context)
}

/** Updates Android 15+ launcher picker previews to reflect the current Theme and app language. */
fun updateWidgetPreviews(context: Context) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM || Build.FINGERPRINT == "robolectric") return
    val appContext = context.applicationContext
    applicationScope.launchCatching(errorMessageHandler = {}) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM) return@launchCatching
        val manager = GlanceAppWidgetManager(appContext)
        listOf(
            DeckPickerWidget::class,
            AnkiDroidWidgetSmall::class,
            AddNoteWidget::class,
            CardAnalysisWidget::class,
        ).forEach { receiver ->
            runCatching { manager.setWidgetPreviews(receiver) }
                .onFailure { Timber.w(it, "Could not update widget preview for %s", receiver.simpleName) }
        }
    }
}
