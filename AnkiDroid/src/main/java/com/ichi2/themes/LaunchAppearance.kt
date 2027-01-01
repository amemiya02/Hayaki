// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.themes

import android.app.Activity
import android.app.UiModeManager
import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Resources
import android.os.Build
import android.os.SystemClock
import android.view.View
import android.view.ViewTreeObserver
import androidx.annotation.RequiresApi
import androidx.core.content.edit
import androidx.core.content.getSystemService
import com.ichi2.anki.R
import com.ichi2.anki.common.android.Animations
import com.ichi2.anki.servicelayer.PreferenceUpgradeService.PreferenceUpgrade.UpgradeThemes
import com.ichi2.anki.settings.PrefsRepository
import com.ichi2.anki.settings.enums.AppTheme
import com.ichi2.anki.settings.enums.NightTheme
import timber.log.Timber

/**
 * The first frames of a cold start, which the system draws before any code of the app runs: the icon on the canvas of the mode in
 * use (`Theme_Hayaki.Launcher`). By itself it follows the system, so from Android 12 on it is told when the person has fixed a mode
 * or chosen Black.
 */
object LaunchAppearance {
    /** What the system was last told. It concerns the whole app, so it is not kept with the preferences of a profile. */
    private const val FILE = "launch_appearance"
    private const val PREF_TOLD = "told"

    /** As long as the icon waits for the Decks */
    private const val LONGEST_HOLD = 700L

    private const val ICON_OUT = 120L
    private const val ICON_SCALE = 0.92f
    private const val GROUND_OUT = 180L

    /**
     * Tells the system about the Appearance in use, if it has changed. Most changes restart the activity, so a fixed mode waits
     * until [activity] is out of sight. To follow the system again cannot wait: until then, the app itself is told the old mode.
     */
    fun update(
        activity: Activity,
        isVisible: Boolean,
    ) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        val prefs = PrefsRepository(activity)
        // an Appearance of an older version is converted soon after the start
        if (UpgradeThemes.pendingLegacyAppearance(prefs.sharedPrefs) != null) return
        val mode =
            when (prefs.appTheme) {
                AppTheme.FOLLOW_SYSTEM -> UiModeManager.MODE_NIGHT_AUTO
                AppTheme.DAY -> UiModeManager.MODE_NIGHT_NO
                AppTheme.NIGHT -> UiModeManager.MODE_NIGHT_YES
            }
        if (isVisible && mode != UiModeManager.MODE_NIGHT_AUTO) return
        tell(activity, mode, isBlack = prefs.nightTheme == NightTheme.BLACK)
    }

    @RequiresApi(Build.VERSION_CODES.S)
    private fun tell(
        activity: Activity,
        mode: Int,
        isBlack: Boolean,
    ) {
        val store = activity.application.baseContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)
        val installedAt =
            try {
                activity.packageManager.getPackageInfo(activity.packageName, 0).firstInstallTime
            } catch (_: PackageManager.NameNotFoundException) {
                0L
            }
        val appearance = "$installedAt $mode ${if (isBlack) "black" else "dark"}"
        if (store.getString(PREF_TOLD, "$installedAt ${UiModeManager.MODE_NIGHT_AUTO} dark") == appearance) return
        Timber.i("The app will open in mode %s", appearance)
        store.edit { putString(PREF_TOLD, appearance) }
        activity.splashScreen.setSplashScreenTheme(if (isBlack) R.style.Theme_Hayaki_Launcher_Black else Resources.ID_NULL)
        activity.getSystemService<UiModeManager>()?.setApplicationNightMode(mode)
    }

    /** Keeps the icon until [isReady], so that no empty page comes between it and the first one, and then lets it fade. */
    fun holdIcon(
        activity: Activity,
        isReady: () -> Boolean,
    ) {
        val content = activity.findViewById<View>(android.R.id.content)
        val latest = SystemClock.uptimeMillis() + LONGEST_HOLD
        content.viewTreeObserver.addOnPreDrawListener(
            object : ViewTreeObserver.OnPreDrawListener {
                private var wasReady = false

                override fun onPreDraw(): Boolean {
                    // what has just arrived is laid out in the next frame
                    val draw = wasReady || SystemClock.uptimeMillis() >= latest
                    wasReady = isReady()
                    if (draw) content.viewTreeObserver.removeOnPreDrawListener(this)
                    return draw
                }
            },
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) fadeIcon(activity)
    }

    @RequiresApi(Build.VERSION_CODES.S)
    private fun fadeIcon(activity: Activity) {
        activity.splashScreen.setOnExitAnimationListener { splash ->
            if (!Animations.areAnimationsEnabled(activity)) {
                splash.remove()
                return@setOnExitAnimationListener
            }
            splash.iconView
                ?.animate()
                ?.alpha(0f)
                ?.scaleX(ICON_SCALE)
                ?.scaleY(ICON_SCALE)
                ?.setDuration(ICON_OUT)
            splash
                .animate()
                .alpha(0f)
                .setDuration(GROUND_OUT)
                .withEndAction(splash::remove)
        }
    }
}
