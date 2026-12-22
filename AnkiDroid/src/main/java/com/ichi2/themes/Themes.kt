// SPDX-License-Identifier: GPL-3.0-or-later
// SPDX-FileCopyrightText: Copyright (c) 2011 Norbert Nagold <norbert.nagold@gmail.com>
// SPDX-FileCopyrightText: Copyright (c) 2015 Timothy Rae <perceptualchaos2@gmail.com>
// SPDX-FileCopyrightText: Copyright (c) 2021 Akshay Jadhav <jadhavakshay0701@gmail.com>

package com.ichi2.themes

import android.app.Activity
import android.content.Context
import android.os.Bundle
import android.util.TypedValue
import androidx.annotation.StyleRes
import androidx.appcompat.app.AppCompatDelegate
import androidx.appcompat.content.res.AppCompatResources
import androidx.core.graphics.drawable.toDrawable
import com.ichi2.anki.BuildConfig
import com.ichi2.anki.R
import com.ichi2.anki.common.utils.android.systemIsInNightMode
import com.ichi2.anki.servicelayer.PreferenceUpgradeService.PreferenceUpgrade.UpgradeThemes
import com.ichi2.anki.settings.PrefsRepository
import com.ichi2.anki.settings.enums.AppTheme
import com.ichi2.anki.settings.enums.DayTheme
import com.ichi2.anki.settings.enums.NightTheme
import com.ichi2.anki.settings.enums.Theme
import com.ichi2.themes.Themes.currentTheme
import timber.log.Timber

/**
 * Helper methods to configure things related to AnkiDroid's themes
 */
object Themes {
    var currentTheme: Theme = DayTheme.LIGHT
    val isNightTheme: Boolean get() = currentTheme is NightTheme

    @StyleRes
    fun setTheme(context: Context): Int {
        val prefs = PrefsRepository(context)
        updateCurrentTheme(context, prefs)
        val style = prefs.hayakiTheme.styleFor(currentTheme)
        context.setTheme(style)
        return style
    }

    /**
     * @param savedInstanceState the bundle provided to [Activity.onCreate]
     */
    @StyleRes
    fun setTheme(
        activity: Activity,
        savedInstanceState: Bundle?,
    ): Int {
        val tv = TypedValue()
        activity.theme.resolveAttribute(android.R.attr.windowBackground, tv, true)
        val hadLauncherSplash = tv.resourceId == R.drawable.launch_screen

        // If the decor view already exists, `windowBackground` can no longer be updated by setTheme
        // `hadLauncherSplash` is exempt: its window background is replaced below.
        // Exclude recreation: the decor view can exist before `onCreate`, but the framework
        // refreshes `windowBackground`.
        val isRecreation = savedInstanceState != null
        if (!isRecreation && !hadLauncherSplash && activity.window.peekDecorView() != null) {
            val message =
                "Decor view was initialized before setTheme(): windowBackground is stale. " +
                    "Move window access (e.g. enableEdgeToEdge()) after super.onCreate()"
            if (BuildConfig.DEBUG) throw IllegalStateException(message) else Timber.w(message)
        }

        val style = setTheme(activity as Context)

        if (hadLauncherSplash) {
            activity.theme.resolveAttribute(android.R.attr.windowBackground, tv, true)
            val replacement =
                if (tv.type in TypedValue.TYPE_FIRST_COLOR_INT..TypedValue.TYPE_LAST_COLOR_INT) {
                    tv.data.toDrawable()
                } else {
                    AppCompatResources.getDrawable(activity, tv.resourceId)
                }
            activity.window.setBackgroundDrawable(replacement)
        }
        return style
    }

    /**
     * Updates [currentTheme] value based on preferences.
     * The day side is always Light. The night side (Dark or Black) is used when `Night` is selected,
     * or when `Follow system` (the default) is selected and the system is in dark mode.
     */
    fun updateCurrentTheme(context: Context) = updateCurrentTheme(context, PrefsRepository(context))

    private fun updateCurrentTheme(
        context: Context,
        prefs: PrefsRepository,
    ) {
        val (appTheme, theme) = resolveAppearance(context, prefs)
        currentTheme = theme
        val defaultNightMode =
            when (appTheme) {
                AppTheme.FOLLOW_SYSTEM -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
                AppTheme.DAY -> AppCompatDelegate.MODE_NIGHT_NO
                AppTheme.NIGHT -> AppCompatDelegate.MODE_NIGHT_YES
            }
        AppCompatDelegate.setDefaultNightMode(defaultNightMode)
    }

    /** Reads the appearance without changing AppCompat's default mode or any active Activity. */
    fun resolveTheme(context: Context): Theme = resolveAppearance(context, PrefsRepository(context)).second

    /** Which complete style a new Activity would receive, without changing the active Activity. */
    @StyleRes
    fun resolveStyle(context: Context): Int {
        val prefs = PrefsRepository(context)
        return prefs.hayakiTheme.styleFor(resolveAppearance(context, prefs).second)
    }

    private fun resolveAppearance(
        context: Context,
        prefs: PrefsRepository,
    ): Pair<AppTheme, Theme> {
        val legacy = UpgradeThemes.pendingLegacyAppearance(prefs.sharedPrefs)
        val mode = legacy?.appTheme ?: prefs.appTheme
        val dark = mode == AppTheme.NIGHT || (mode == AppTheme.FOLLOW_SYSTEM && systemIsInNightMode(context.applicationContext))
        val theme = if (dark) legacy?.nightTheme ?: prefs.nightTheme else DayTheme.LIGHT
        return mode to theme
    }
}
