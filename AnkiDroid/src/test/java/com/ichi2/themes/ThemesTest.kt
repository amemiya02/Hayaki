// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.themes

import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import android.util.TypedValue
import android.view.ContextThemeWrapper
import androidx.compose.ui.graphics.toArgb
import androidx.core.content.edit
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.android.material.color.MaterialColors
import com.ichi2.anki.AnkiActivity
import com.ichi2.anki.RobolectricTest
import com.ichi2.anki.StudyOptionsActivity
import com.ichi2.anki.common.preferences.sharedPrefs
import com.ichi2.anki.settings.PrefsRepository
import com.ichi2.anki.settings.enums.AppTheme
import com.ichi2.anki.settings.enums.DayTheme
import com.ichi2.anki.settings.enums.NightTheme
import com.ichi2.compose.theme.toFoundation
import org.hamcrest.MatcherAssert.assertThat
import org.hamcrest.Matchers.containsString
import org.hamcrest.Matchers.equalTo
import org.hamcrest.Matchers.not
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RuntimeEnvironment
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import com.ichi2.testutils.Robolectric as RobolectricActivities

@RunWith(AndroidJUnit4::class)
class ThemesTest : RobolectricTest() {
    @Test
    fun `a relaunched screen resolves its saved Theme in Light Dark and Black`() {
        targetContext.sharedPrefs().edit { putString("hayaki.theme", "sakura") }
        val prefs = PrefsRepository(targetContext)
        for ((appearance, nightTheme, accent) in listOf(
            Triple(AppTheme.DAY, NightTheme.DARK, 0xFF80183C.toInt()),
            Triple(AppTheme.NIGHT, NightTheme.DARK, 0xFFFFE8ED.toInt()),
            Triple(AppTheme.NIGHT, NightTheme.BLACK, 0xFFFFE8ED.toInt()),
        )) {
            prefs.appTheme = appearance
            prefs.nightTheme = nightTheme
            val context = ContextThemeWrapper(targetContext, 0)
            Themes.setTheme(context)
            assertThat(
                context
                    .toFoundation()
                    .colors.primary
                    .toArgb(),
                equalTo(accent),
            )
            assertThat(MaterialColors.getColor(context, androidx.appcompat.R.attr.colorPrimary, 0), equalTo(accent))
            if (nightTheme == NightTheme.BLACK) {
                assertThat(
                    context
                        .toFoundation()
                        .colors.background
                        .toArgb(),
                    equalTo(0xFF000000.toInt()),
                )
            }
        }
    }

    /**
     * If the decor view is created before [Themes.setTheme] applies the user's theme, the theme's
     * windowBackground is not applied and night mode renders a white background (issue 21520).
     * Ensure this fails fast in debug builds rather than rendering incorrectly.
     */
    @Test
    fun `decor view access before setTheme fails fast`() {
        // create() throws before the controller leaves INITIAL, so ActivityController.close() would
        // no-op and leave the activity registered — register for tearDown's fallback cleanup.
        val controller = Robolectric.buildActivity(EarlyDecorViewInitActivity::class.java)
        saveControllerForCleanup(controller)
        val exception =
            assertFailsWith<IllegalStateException> {
                controller.create()
            }
        assertThat(exception.message, containsString("setTheme"))
    }

    @Test
    fun `window background follows the night theme - issue 21520`() {
        // Check for leftovers before applying the night theme, which can recreate retained
        // AppCompat activities.
        RobolectricActivities.assertNoLiveActivities("ThemesTest before setQualifiers(+night)")
        RuntimeEnvironment.setQualifiers("+night")
        PrefsRepository(targetContext).apply {
            appTheme = AppTheme.NIGHT
            nightTheme = NightTheme.DARK
        }
        Robolectric.buildActivity(StudyOptionsActivity::class.java).use { controller ->
            val activity = controller.create().get()
            val tv = TypedValue()
            activity.theme.resolveAttribute(android.R.attr.windowBackground, tv, true)
            assertThat(
                "the theme's windowBackground is expected to be a plain color",
                tv.type in TypedValue.TYPE_FIRST_COLOR_INT..TypedValue.TYPE_LAST_COLOR_INT,
                equalTo(true),
            )
            val decorBackground = activity.window.decorView.background
            assertThat((decorBackground as ColorDrawable).color, equalTo(tv.data))
        }
    }

    /**
     * When an activity is relaunched (e.g. after a day/night theme change), the framework may
     * preserve the window: the decor view already exists before `super.onCreate`, and the
     * framework refreshes its `windowBackground` itself, so [Themes.setTheme] should not fail
     * (issue 21548).
     */
    @Test
    fun `recreated activity with an existing decor view does not fail - issue 21548`() {
        Robolectric.buildActivity(EarlyDecorViewInitActivity::class.java).use { controller ->
            controller.create(Bundle())
        }
    }

    @Test
    fun `the app follows the system's light or dark setting by default`() {
        Themes.updateCurrentTheme(targetContext)
        assertThat(Themes.currentTheme, equalTo(DayTheme.LIGHT))

        RuntimeEnvironment.setQualifiers("+night")
        Themes.updateCurrentTheme(targetContext)
        assertThat("Black is an explicit choice", Themes.currentTheme, equalTo(NightTheme.DARK))
    }

    @Test
    fun `the three themes are Light, Dark and Black`() {
        assertThat((DayTheme.entries + NightTheme.entries).map { it.name }, equalTo(listOf("LIGHT", "BLACK", "DARK")))
    }

    @Test
    fun `someone who had Plain or E-ink selected lands on Light`() {
        for (removedTheme in listOf("2", "3")) {
            targetContext.sharedPrefs().edit {
                putString("appTheme", "1")
                putString("dayTheme", removedTheme)
            }
            Themes.updateCurrentTheme(targetContext)
            assertThat("dayTheme = $removedTheme", Themes.currentTheme, equalTo(DayTheme.LIGHT))
        }
    }

    @Test
    fun `the first activity uses the installed appearance before Decks upgrades preferences`() {
        val prefs = targetContext.sharedPrefs()
        val appearances =
            listOf(
                Triple(25, "2", DayTheme.LIGHT),
                Triple(25, "3", NightTheme.BLACK),
                Triple(25, "4", NightTheme.DARK),
                Triple(26, "1", DayTheme.LIGHT),
                Triple(26, "2", NightTheme.BLACK),
            )
        for ((version, appTheme, expected) in appearances) {
            prefs.edit {
                putInt("preferenceUpgradeVersion", version)
                putString("appTheme", appTheme)
                putString("dayTheme", "3") // the retired E-ink setting
                putString("nightTheme", "3")
            }
            Robolectric.buildActivity(AnkiActivity::class.java).use { controller ->
                val activity = controller.create().get()
                assertEquals(expected, Themes.currentTheme, "appTheme = $appTheme at upgrade $version")
                assertEquals(HayakiTheme.HAYAKI.styleFor(expected), Themes.resolveStyle(activity))
            }
            assertEquals(appTheme, prefs.getString("appTheme", null))
            assertEquals(version, prefs.getInt("preferenceUpgradeVersion", 0))
        }
    }

    @Test
    fun `wallpaper colours are not applied, even if the old developer option was on`() {
        targetContext.sharedPrefs().edit { putBoolean("devMaterialYou", true) }
        assertThat(primaryColorResourceName(), not(containsString("dynamic")))
    }

    private fun primaryColorResourceName(): String =
        Robolectric.buildActivity(AnkiActivity::class.java).use { controller ->
            val activity = controller.create().get()
            val tv = TypedValue()
            activity.theme.resolveAttribute(androidx.appcompat.R.attr.colorPrimary, tv, false)
            activity.resources.getResourceEntryName(tv.data)
        }

    /** simulates e.g. an [androidx.activity.enableEdgeToEdge] call before `super.onCreate` */
    class EarlyDecorViewInitActivity : AnkiActivity() {
        override fun onCreate(savedInstanceState: Bundle?) {
            window.decorView
            super.onCreate(savedInstanceState)
        }
    }
}
