// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.themes

import android.app.Activity
import android.app.UiModeManager
import android.content.Context
import android.os.Build
import android.view.ContextThemeWrapper
import androidx.annotation.StyleRes
import androidx.core.content.edit
import androidx.core.content.getSystemService
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import com.ichi2.anki.R
import com.ichi2.anki.RobolectricTest
import com.ichi2.anki.settings.PrefsRepository
import com.ichi2.anki.settings.enums.AppTheme
import com.ichi2.anki.settings.enums.NightTheme
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import kotlin.test.assertEquals
import com.ichi2.anki.common.android.R as CommonR

@RunWith(AndroidJUnit4::class)
@SdkSuppress(minSdkVersion = Build.VERSION_CODES.S)
@Config(sdk = [36])
class LaunchAppearanceTest : RobolectricTest() {
    private val prefs by lazy { PrefsRepository(targetContext) }

    private fun blankActivity(): Activity {
        val controller = Robolectric.buildActivity(Activity::class.java).create()
        saveControllerForCleanup(controller)
        return controller.get()
    }

    private val told: Int
        get() = shadowOf(requireNotNull(targetContext.getSystemService<UiModeManager>())).applicationNightMode

    @Test
    fun `the app opens on the canvas of the mode in use`() {
        assertEquals(CommonR.color.foundation_light_background to true, launchWindow(R.style.Theme_Hayaki_Launcher))
        assertEquals(CommonR.color.foundation_light_background to true, launchWindow(R.style.Theme_Hayaki_Launcher_Black))

        RuntimeEnvironment.setQualifiers("+night")
        assertEquals(CommonR.color.foundation_dark_background to false, launchWindow(R.style.Theme_Hayaki_Launcher))
        assertEquals(CommonR.color.foundation_black_background to false, launchWindow(R.style.Theme_Hayaki_Launcher_Black))
    }

    /** The background of the launch window, and whether the system's icons on it are dark */
    private fun launchWindow(
        @StyleRes style: Int,
    ): Pair<Int?, Boolean> {
        val attributes = intArrayOf(android.R.attr.windowSplashScreenBackground, android.R.attr.windowLightStatusBar)
        val values = ContextThemeWrapper(targetContext, style).obtainStyledAttributes(attributes.sortedArray())
        try {
            val background = values.getColor(attributes.sortedArray().indexOf(android.R.attr.windowSplashScreenBackground), 0)
            val canvases =
                listOf(
                    CommonR.color.foundation_light_background,
                    CommonR.color.foundation_dark_background,
                    CommonR.color.foundation_black_background,
                )
            return canvases.find { targetContext.getColor(it) == background } to
                values.getBoolean(attributes.sortedArray().indexOf(android.R.attr.windowLightStatusBar), false)
        } finally {
            values.recycle()
        }
    }

    @Test
    fun `the system is told of a fixed mode once, when that restarts nothing in sight`() {
        val activity = blankActivity()
        val before = told

        prefs.appTheme = AppTheme.NIGHT
        LaunchAppearance.update(activity, isVisible = true)
        assertEquals(before, told, "the activity would restart before the person's eyes")

        LaunchAppearance.update(activity, isVisible = false)
        assertEquals(UiModeManager.MODE_NIGHT_YES, told)

        // nothing has changed since: not told again
        requireNotNull(targetContext.getSystemService<UiModeManager>()).setApplicationNightMode(UiModeManager.MODE_NIGHT_CUSTOM)
        LaunchAppearance.update(activity, isVisible = false)
        assertEquals(UiModeManager.MODE_NIGHT_CUSTOM, told)
    }

    @Test
    fun `to follow the system again is told at once`() {
        val activity = blankActivity()
        prefs.appTheme = AppTheme.DAY
        prefs.nightTheme = NightTheme.BLACK
        LaunchAppearance.update(activity, isVisible = false)
        assertEquals(UiModeManager.MODE_NIGHT_NO, told)

        prefs.appTheme = AppTheme.FOLLOW_SYSTEM
        LaunchAppearance.update(activity, isVisible = true)
        assertEquals(UiModeManager.MODE_NIGHT_AUTO, told)
    }

    @Test
    fun `a restored backup on a new install still tells the system its fixed mode`() {
        val activity = blankActivity()
        prefs.appTheme = AppTheme.NIGHT
        // Simulate a restored launch_appearance file from an earlier install or old format
        activity.application.baseContext
            .getSharedPreferences("launch_appearance", Context.MODE_PRIVATE)
            .edit { putString("told", "${UiModeManager.MODE_NIGHT_YES} dark") }

        LaunchAppearance.update(activity, isVisible = false)
        assertEquals(
            UiModeManager.MODE_NIGHT_YES,
            told,
            "Restored launch_appearance from another install must not suppress telling this device's UiModeManager",
        )
    }
}
