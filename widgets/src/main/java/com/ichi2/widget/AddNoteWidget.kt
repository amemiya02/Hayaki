// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.widget

import android.content.Context
import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.glance.ColorFilter
import androidx.glance.GlanceComposable
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalSize
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.semantics.contentDescription
import androidx.glance.semantics.semantics
import androidx.glance.text.FontWeight
import androidx.glance.unit.ColorProvider
import com.ichi2.anki.CommonString
import com.ichi2.anki.common.destinations.DeferredNavigation
import com.ichi2.anki.common.destinations.NoteEditorDestination
import com.ichi2.anki.common.destinations.toIntent
import com.ichi2.anki.widgets.R
import com.ichi2.anki.common.android.R as CommonR

class AddNoteWidget : AnalyticsWidgetProvider() {
    override val requiresCollection = false
    override val glanceAppWidget: PaperWidget<*> get() = AddNote

    companion object {
        fun refresh(context: Context) = AddNote.refresh(context)
    }
}

private object AddNote : PaperWidget<Unit>(AddNoteWidget::class.java) {
    override val previewSize = DpSize(76.dp, 76.dp)

    override fun previewData(context: Context) = Unit

    override suspend fun load(
        context: Context,
        id: AppWidgetId,
    ) = Unit

    @Composable
    @GlanceComposable
    override fun Content(
        appearance: WidgetAppearance,
        data: Unit,
    ) {
        val colors = appearance.colors
        val size = LocalSize.current
        val showLabel = size.width >= 110.dp
        val padding = if (minOf(size.width, size.height) < 72.dp) 0.dp else 12.dp
        val strings = appearance.localizedContext.resources
        val label = strings.getString(CommonString.menu_add_note)
        val intent = with(DeferredNavigation) { NoteEditorDestination.AddNoteFromWidget.toIntent() }
        val accentBoxModifier =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                GlanceModifier.background(ColorProvider(colors.primary)).cornerRadius(16.dp)
            } else {
                GlanceModifier.paperBackground(R.drawable.widget_action, colors.primary)
            }
        WidgetSheet(
            appearance,
            actionStartActivity(intent),
            modifier = GlanceModifier.semantics { contentDescription = label },
            horizontalPadding = padding,
            verticalPadding = padding,
        ) {
            if (showLabel) {
                Row(
                    GlanceModifier.fillMaxSize(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(
                        GlanceModifier.size(40.dp).then(accentBoxModifier),
                        contentAlignment = Alignment.Center,
                    ) {
                        Image(
                            ImageProvider(CommonR.drawable.symbol_add),
                            contentDescription = null,
                            modifier = GlanceModifier.size(24.dp),
                            colorFilter = ColorFilter.tint(ColorProvider(colors.onPrimary)),
                        )
                    }
                    Spacer(GlanceModifier.width(12.dp))
                    WidgetText(
                        label,
                        colors.onBackground,
                        appearance.text14,
                        weight = FontWeight.Medium,
                    )
                }
            } else {
                val boxSize = if (minOf(size.width, size.height) < 56.dp) minOf(size.width, size.height) else 48.dp
                Box(
                    GlanceModifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        GlanceModifier.size(boxSize).then(accentBoxModifier),
                        contentAlignment = Alignment.Center,
                    ) {
                        Image(
                            ImageProvider(CommonR.drawable.symbol_add),
                            contentDescription = null,
                            modifier = GlanceModifier.size(24.dp),
                            colorFilter = ColorFilter.tint(ColorProvider(colors.onPrimary)),
                        )
                    }
                }
            }
        }
    }
}
