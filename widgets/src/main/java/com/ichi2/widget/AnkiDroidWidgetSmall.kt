// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import androidx.glance.ColorFilter
import androidx.glance.GlanceComposable
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalSize
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.size
import androidx.glance.semantics.contentDescription
import androidx.glance.semantics.semantics
import androidx.glance.text.FontWeight
import androidx.glance.unit.ColorProvider
import com.ichi2.anki.CommonPlurals
import com.ichi2.anki.CommonString
import com.ichi2.anki.common.destinations.DeferredNavigation
import com.ichi2.anki.common.destinations.LauncherDestination
import com.ichi2.anki.common.destinations.toIntent
import com.ichi2.anki.common.preferences.sharedPrefs
import com.ichi2.anki.widgets.R
import com.ichi2.anki.common.android.R as CommonR

/** A home-screen shortcut with the due count. */
class AnkiDroidWidgetSmall : AnalyticsWidgetProvider() {
    override val glanceAppWidget: PaperWidget<*> get() = DueCount

    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        context.sharedPrefs().edit { putBoolean("widgetSmallEnabled", true) }
        DayRolloverAlarm.scheduleNext(context)
    }

    override fun onDisabled(context: Context) {
        super.onDisabled(context)
        context.sharedPrefs().edit { putBoolean("widgetSmallEnabled", false) }
    }

    override fun onReadyToUpdate(context: Context) = WidgetStatus.updateInBackground(context)

    companion object {
        fun refresh(context: Context) = DueCount.refresh(context)
    }
}

private object DueCount : PaperWidget<SmallWidgetStatus>(AnkiDroidWidgetSmall::class.java) {
    override val previewSize = DpSize(76.dp, 76.dp)

    override fun previewData(context: Context) = SmallWidgetStatus(dueCardsCount = 26, eta = 14)

    override suspend fun load(
        context: Context,
        id: AppWidgetId,
    ): SmallWidgetStatus = WidgetStatus.fetchSmall()

    @Composable
    @GlanceComposable
    override fun Content(
        appearance: WidgetAppearance,
        data: SmallWidgetStatus,
    ) {
        val strings = appearance.localizedContext.resources
        val colors = appearance.colors
        val size = LocalSize.current
        val padding = if (minOf(size.width, size.height) < 72.dp) 4.dp else 12.dp
        val availableHeight = size.height - padding * 2
        val intent = with(DeferredNavigation) { LauncherDestination.toIntent() }
        val accessibilityLabel =
            if (data.dueCardsCount == 0) {
                strings.getString(CommonString.finished_title_done)
            } else {
                strings.getQuantityString(CommonPlurals.widget_cards_due, data.dueCardsCount, data.dueCardsCount)
            }
        WidgetSheet(
            appearance,
            actionStartActivity(intent),
            modifier = GlanceModifier.semantics { contentDescription = accessibilityLabel },
            horizontalPadding = padding,
            verticalPadding = padding,
        ) {
            Column(
                GlanceModifier.fillMaxSize(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (data.dueCardsCount == 0) {
                    Image(
                        ImageProvider(CommonR.drawable.symbol_check),
                        contentDescription = null,
                        modifier = GlanceModifier.size(28.dp),
                        colorFilter = ColorFilter.tint(ColorProvider(colors.onBackgroundMuted)),
                    )
                } else {
                    val count = appearance.number(data.dueCardsCount)
                    val countSize =
                        if (count.length >= 4 && size.width < 90.dp) {
                            appearance.text16
                        } else {
                            appearance.text22
                        }
                    WidgetText(
                        count,
                        colors.onBackground,
                        countSize,
                        weight = FontWeight.Medium,
                    )
                    val labelHeight = appearance.lineHeightDp(appearance.text12)
                    val countHeight = appearance.lineHeightDp(countSize)
                    if (availableHeight >= countHeight + labelHeight) {
                        WidgetText(
                            strings.getString(R.string.widget_due_label),
                            colors.onBackgroundMuted,
                            appearance.text12,
                        )
                    }
                    if (data.eta > 0 && availableHeight >= countHeight + labelHeight * 2 + 4.dp) {
                        WidgetText(
                            strings.getString(R.string.widget_minutes, data.eta),
                            colors.onBackgroundMuted,
                            appearance.text12,
                            GlanceModifier.semantics {
                                contentDescription = strings.getQuantityString(CommonPlurals.widget_eta, data.eta, data.eta)
                            },
                        )
                    }
                }
            }
        }
    }
}
