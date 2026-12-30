// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.ui.windows.managespace

import android.content.Intent
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.core.view.RoundedCornerCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsCompat.Type.displayCutout
import androidx.core.view.WindowInsetsCompat.Type.navigationBars
import androidx.core.view.WindowInsetsCompat.Type.statusBars
import androidx.lifecycle.ViewModelProvider
import com.ichi2.anki.CheckAccessibility
import com.ichi2.anki.FontSizeConfig.PERCENT_200
import com.ichi2.anki.IncludeFontSizes
import com.ichi2.anki.IncludeLanguages
import com.ichi2.anki.LanguageConfig.ARABIC
import com.ichi2.anki.LanguageConfig.JAPANESE
import com.ichi2.anki.LanguageConfig.SIMPLIFIED_CHINESE
import com.ichi2.anki.ScreenshotTest
import com.ichi2.anki.common.utils.dp
import com.ichi2.testutils.insetsOf
import org.junit.Test
import org.robolectric.RuntimeEnvironment
import java.io.File

/**
 * Screenshot tests for [ManageSpaceActivity]
 *
 * `./gradlew :AnkiDroid:verifyRoborazziPlayDebug -Pscreenshot --tests "com.ichi2.anki.ui.windows.managespace.ManageSpaceScreenshotTest"`
 */
@CheckAccessibility
@IncludeLanguages(SIMPLIFIED_CHINESE, JAPANESE, ARABIC)
@IncludeFontSizes(PERCENT_200)
class ManageSpaceScreenshotTest : ScreenshotTest() {
    /** 3-button navigation: a tall bottom inset which the last row rests above */
    @Test
    fun manageSpacePortrait() =
        withManageSpace { activity ->
            activity.simulateNavigationBar()
            captureScreen("portrait")
        }

    /** Every row can delete something: the last two are in the error colour */
    @Test
    fun manageSpaceWithFiles() =
        withManageSpace { activity ->
            ViewModelProvider(activity.fragment!!)[ManageSpaceViewModel::class].apply {
                flowOfDeleteUnusedMediaSize.value = Size.FilesAndBytes(List(12) { File("$it.jpg") }, 3_400_000)
                flowOfDeleteBackupsSize.value = Size.FilesAndBytes(List(40) { File("$it.colpkg") }, 182_000_000)
                flowOfDeleteCollectionSize.value = Size.Bytes(1_240_000_000)
                flowOfDeleteEverythingSize.value = Size.Bytes(1_260_000_000)
            }
            activity.simulateNavigationBar()
            captureScreen("with_files")
        }

    /** Gesture navigation: a short inset, but larger rounded corners to clear */
    @Test
    fun manageSpaceGestureNavigation() =
        withManageSpace { activity ->
            activity.simulateGestureNavigationBar()
            captureScreen("gesture_navigation")
        }

    /** As [manageSpacePortrait], but landscape: a side navigation bar and an opposite cutout */
    @Test
    fun manageSpaceLandscape() {
        RuntimeEnvironment.setQualifiers("+land")
        withManageSpace { activity ->
            activity.simulateSideNavigationBar()
            captureScreen("landscape")
        }
    }

    private fun withManageSpace(block: (ManageSpaceActivity) -> Unit) {
        val activity =
            startActivityNormallyOpenCollectionWithIntent(
                ManageSpaceActivity::class.java,
                Intent(targetContext, ManageSpaceActivity::class.java),
            )
        advanceRobolectricLooper()
        block(activity)
    }

    private fun ManageSpaceActivity.simulateNavigationBar() {
        val navBarHeight = 48.dp
        val insets =
            with(targetContext) {
                WindowInsetsCompat
                    .Builder()
                    .setInsets(statusBars(), insetsOf(top = 24.dp))
                    .setInsets(navigationBars(), insetsOf(bottom = navBarHeight))
                    .build()
            }
        ViewCompat.dispatchApplyWindowInsets(window.decorView, insets)
        addNavBarOverlay(FrameLayout.LayoutParams.MATCH_PARENT, navBarHeight.toPx(targetContext), Gravity.BOTTOM)
    }

    /** As [simulateNavigationBar], but gesture navigation: a short inset, larger rounded corners */
    private fun ManageSpaceActivity.simulateGestureNavigationBar() {
        val navBarHeight = 24.dp
        val insets =
            with(targetContext) {
                WindowInsetsCompat
                    .Builder()
                    .setInsets(statusBars(), insetsOf(top = 24.dp))
                    .setInsets(navigationBars(), insetsOf(bottom = navBarHeight))
                    .apply {
                        val radius = 34.dp.toPx(targetContext)
                        setRoundedCorner(
                            RoundedCornerCompat.POSITION_BOTTOM_LEFT,
                            RoundedCornerCompat(RoundedCornerCompat.POSITION_BOTTOM_LEFT, radius, radius, radius),
                        )
                    }.build()
            }
        ViewCompat.dispatchApplyWindowInsets(window.decorView, insets)
        addNavBarOverlay(FrameLayout.LayoutParams.MATCH_PARENT, navBarHeight.toPx(targetContext), Gravity.BOTTOM)
    }

    /** As [simulateNavigationBar], but landscape: a side navigation bar and an opposite cutout */
    private fun ManageSpaceActivity.simulateSideNavigationBar() {
        val navBarWidth = 48.dp
        val insets =
            with(targetContext) {
                WindowInsetsCompat
                    .Builder()
                    .setInsets(statusBars(), insetsOf(top = 24.dp))
                    .setInsets(navigationBars(), insetsOf(right = navBarWidth))
                    .setInsets(displayCutout(), insetsOf(left = 32.dp))
                    .build()
            }
        ViewCompat.dispatchApplyWindowInsets(window.decorView, insets)
        addNavBarOverlay(navBarWidth.toPx(targetContext), FrameLayout.LayoutParams.MATCH_PARENT, Gravity.END)
    }

    private fun ManageSpaceActivity.addNavBarOverlay(
        width: Int,
        height: Int,
        gravity: Int,
    ) {
        val decor = window.decorView as ViewGroup
        val overlay = View(this).apply { setBackgroundColor(0x80000000.toInt()) }
        decor.addView(overlay, FrameLayout.LayoutParams(width, height, gravity))
    }
}
