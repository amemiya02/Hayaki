// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.widget

import android.content.ComponentName
import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.os.LocaleList
import android.view.ContextThemeWrapper
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.core.app.LocaleManagerCompat
import androidx.core.os.ConfigurationCompat
import androidx.glance.ColorFilter
import androidx.glance.GlanceComposable
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.ImageProvider
import androidx.glance.action.Action
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.PreviewSizeMode
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Box
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.padding
import androidx.glance.text.FontFamily
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.google.android.material.color.MaterialColors
import com.ichi2.anki.common.android.withAppLocale
import com.ichi2.anki.common.coroutines.applicationScope
import com.ichi2.anki.launchCatching
import com.ichi2.anki.settings.enums.DayTheme
import com.ichi2.anki.settings.enums.NightTheme
import com.ichi2.anki.settings.enums.Theme
import com.ichi2.anki.widgets.R
import com.ichi2.compose.theme.toFoundation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.text.NumberFormat
import java.util.Locale

/** Uses the same resolved theme as an app screen, including Black with an explicit outline. */
class WidgetAppearance internal constructor(
    context: Context,
) {
    private val theme = resolveTheme(context)
    val localizedContext = context.widgetLocaleContext()
    private val themedContext = ContextThemeWrapper(localizedContext, theme.styleResId)
    private val foundation = themedContext.toFoundation()
    val colors = foundation.colors
    val surface: Color =
        Color(
            MaterialColors.getColor(
                themedContext,
                com.google.android.material.R.attr.colorSurfaceContainerLow,
                colors.background.toArgb(),
            ),
        )
    val text12: TextUnit = foundation.type.caption.fontSize
    val text14: TextUnit = foundation.type.body.fontSize
    val text16: TextUnit = foundation.type.rowTitle.fontSize
    val text22: TextUnit = foundation.type.summary.fontSize
    val black = theme == NightTheme.BLACK
    private val locale = ConfigurationCompat.getLocales(localizedContext.resources.configuration)[0] ?: Locale.getDefault()
    val fontScale =
        localizedContext.resources.configuration.fontScale
            .coerceAtLeast(1f)

    fun number(value: Int): String = NumberFormat.getIntegerInstance(locale).format(value)

    fun lineHeightDp(font: TextUnit): Dp = (font.value * fontScale * 1.4f).dp

    companion object {
        private var resolveTheme: (Context) -> Theme = { DayTheme.LIGHT }

        fun registerThemeResolver(resolver: (Context) -> Theme) {
            resolveTheme = resolver
        }
    }
}

/** A widget may be the first component started after the app process has died. */
private fun Context.widgetLocaleContext(): Context {
    val liveLocale = withAppLocale()
    if (liveLocale !== this) return liveLocale
    val stored = LocaleManagerCompat.getApplicationLocales(this)
    if (stored.isEmpty) return this
    val configuration = Configuration(resources.configuration)
    configuration.setLocales(LocaleList.forLanguageTags(stored.toLanguageTags()))
    return createConfigurationContext(configuration)
}

abstract class PaperWidget<T>(
    private val receiver: Class<out AnalyticsWidgetProvider>,
) : GlanceAppWidget() {
    private val revisions = MutableStateFlow(0L)

    final override val sizeMode = SizeMode.Exact
    final override val previewSizeMode: PreviewSizeMode get() = SizeMode.Responsive(setOf(previewSize))
    final override val stateDefinition = null

    protected abstract val previewSize: DpSize

    protected abstract fun previewData(context: Context): T

    override suspend fun providePreview(
        context: Context,
        widgetCategory: Int,
    ) {
        val appearance = WidgetAppearance(context)
        val data = previewData(appearance.localizedContext)
        provideContent {
            Content(appearance, data)
        }
    }

    /** Glance keeps a composition alive after the first render. Refresh the data in that session too. */
    internal fun invalidate() {
        revisions.update { it + 1 }
    }

    internal fun refresh(context: Context) {
        val appContext = context.applicationContext
        applicationScope.launchCatching(errorMessageHandler = {}) {
            val manager = getAppWidgetManager(appContext) ?: return@launchCatching
            val ids = manager.getAppWidgetIds(ComponentName(appContext, receiver))
            if (ids.isEmpty()) return@launchCatching
            invalidate()
            val glance = GlanceAppWidgetManager(appContext)
            ids.forEach { update(appContext, glance.getGlanceIdBy(it)) }
        }
    }

    final override suspend fun provideGlance(
        context: Context,
        id: GlanceId,
    ) {
        // All of the host's simultaneous sizes share one query and one update observer.
        val initialRevision = revisions.value
        val hostId = AppWidgetId(GlanceAppWidgetManager(context).getAppWidgetId(id))

        suspend fun read() = WidgetAppearance(context) to load(context, hostId)
        coroutineScope {
            val result = MutableStateFlow(read())
            launch {
                revisions.collectLatest { revision ->
                    if (revision != initialRevision) result.value = read()
                }
            }
            provideContent {
                val state by result.collectAsState()
                Content(state.first, state.second)
            }
        }
    }

    protected abstract suspend fun load(
        context: Context,
        id: AppWidgetId,
    ): T

    @Composable
    @GlanceComposable
    protected abstract fun Content(
        appearance: WidgetAppearance,
        data: T,
    )
}

@Suppress("ktlint:standard:annotation")
@Composable
@GlanceComposable
internal fun WidgetSheet(
    appearance: WidgetAppearance,
    action: Action? = null,
    modifier: GlanceModifier = GlanceModifier,
    horizontalPadding: Dp = 12.dp,
    verticalPadding: Dp = 12.dp,
    content: @Composable @GlanceComposable () -> Unit,
) {
    val click = if (action == null) GlanceModifier else GlanceModifier.clickable(action)
    val contentModifier = GlanceModifier.fillMaxSize().padding(horizontal = horizontalPadding, vertical = verticalPadding)
    if (appearance.black) {
        Box(
            GlanceModifier
                .fillMaxSize()
                .appWidgetBackground()
                .widgetSurfaceBackground(appearance.colors.outline)
                .then(click)
                .then(modifier)
                .padding(1.dp),
        ) {
            Box(
                GlanceModifier
                    .fillMaxSize()
                    .widgetSurfaceBackground(appearance.surface)
                    .padding(horizontal = horizontalPadding, vertical = verticalPadding),
            ) {
                content()
            }
        }
    } else {
        Box(
            GlanceModifier
                .fillMaxSize()
                .appWidgetBackground()
                .widgetSurfaceBackground(appearance.surface)
                .then(click)
                .then(modifier),
        ) {
            Box(contentModifier) {
                content()
            }
        }
    }
}

internal fun GlanceModifier.widgetSurfaceBackground(color: Color): GlanceModifier =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        background(ColorProvider(color)).cornerRadius(android.R.dimen.system_app_widget_background_radius)
    } else {
        paperBackground(R.drawable.widget_sheet, color)
    }

internal fun GlanceModifier.widgetInnerBackground(color: Color): GlanceModifier =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        background(ColorProvider(color)).cornerRadius(android.R.dimen.system_app_widget_inner_radius)
    } else {
        paperBackground(R.drawable.widget_action, color)
    }

internal fun GlanceModifier.paperBackground(
    shape: Int,
    color: Color,
): GlanceModifier =
    background(
        ImageProvider(shape),
        colorFilter = ColorFilter.tint(ColorProvider(color)),
    )

@Composable
@GlanceComposable
internal fun WidgetText(
    text: String,
    color: Color,
    size: TextUnit,
    modifier: GlanceModifier = GlanceModifier,
    weight: FontWeight = FontWeight.Normal,
    maxLines: Int = 1,
) {
    Text(
        text,
        modifier,
        style = TextStyle(color = ColorProvider(color), fontSize = size, fontWeight = weight, fontFamily = FontFamily.SansSerif),
        maxLines = maxLines,
    )
}
