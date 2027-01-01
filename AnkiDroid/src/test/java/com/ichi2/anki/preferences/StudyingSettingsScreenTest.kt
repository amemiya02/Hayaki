// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.preferences

import androidx.annotation.StringRes
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import anki.collection.OpChanges
import anki.zz_hayaki.RwkvModel
import anki.zz_hayaki.RwkvStatusResponse
import anki.zz_hayaki.rwkvStatusResponse
import com.ichi2.anki.CommonPlurals
import com.ichi2.anki.CommonString
import com.ichi2.anki.R
import com.ichi2.anki.RobolectricTest
import com.ichi2.anki.observability.ChangeManager
import com.ichi2.anki.scheduling.RwkvScheduling
import com.ichi2.anki.settings.Prefs
import com.ichi2.anki.settings.enums.HideSystemBars
import com.ichi2.anki.utils.CollectionPreferences
import com.ichi2.anki.web.HttpFetcher
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockkObject
import kotlinx.coroutines.flow.MutableStateFlow
import okhttp3.OkHttpClient
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.shadows.ShadowDialog
import org.robolectric.shadows.ShadowLooper
import org.robolectric.shadows.ShadowToast
import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

@RunWith(AndroidJUnit4::class)
class StudyingSettingsScreenTest : RobolectricTest() {
    @get:Rule
    val compose = createEmptyComposeRule()

    @Test
    fun studyingOpensDirectlyToSchedulingAndStudyScreenSettings() {
        ActivityScenario.launch<PreferencesActivity>(PreferencesActivity.getIntent(targetContext)).use {
            compose.onNodeWithText(targetContext.getString(R.string.settings_studying)).performClick()
            advanceRobolectricLooper()

            compose.onNodeWithText(targetContext.getString(CommonString.time_limit)).performScrollTo().assertIsDisplayed()
            compose.onNodeWithText(targetContext.getString(CommonString.toolbar_actions)).performScrollTo().assertIsDisplayed()
        }
    }

    @Test
    fun changingStartOfDayWritesTheCollectionPreference() {
        val intent = PreferencesActivity.getIntent(targetContext, StudyingSettingsFragment::class)
        ActivityScenario.launch<PreferencesActivity>(intent).use {
            val rollover = compose.onNodeWithText(targetContext.getString(CommonString.day_offset_with_description))
            rollover.performClick()
            val newTime = targetContext.resources.getQuantityString(CommonPlurals.day_offset_summ, 2, 2)
            compose.onNodeWithText(newTime).performScrollTo().performClick()
            compose.waitUntil(5_000) { compose.onAllNodesWithText(newTime).fetchSemanticsNodes().isNotEmpty() }
            rollover.assertIsDisplayed()
            runTest { assertEquals(2, CollectionPreferences.getDayOffset()) }
        }
    }

    @Test
    fun systemBarSelectionControlsTheDisplayCutoutSetting() {
        val intent = PreferencesActivity.getIntent(targetContext, StudyingSettingsFragment::class)
        ActivityScenario.launch<PreferencesActivity>(intent).use {
            val cutout = compose.onNodeWithText(targetContext.getString(CommonString.ignore_display_cutout))
            cutout.performScrollTo().assertIsNotEnabled().assertIsOff()
            compose.onNodeWithText(targetContext.getString(CommonString.hide_system_bars)).performScrollTo().performClick()
            compose.onNodeWithText(targetContext.getString(CommonString.hide_system_bars_all_bars)).performScrollTo().performClick()
            cutout.assertIsEnabled().performClick()
            assertEquals(HideSystemBars.ALL, Prefs.hideSystemBars)
            assertEquals(true, Prefs.ignoreDisplayCutout)
        }
    }

    @Test
    fun `the RWKV switch is on and the page says so while the model downloads`() {
        val release = CountDownLatch(1)
        withDownload(attempt = { release.await(10, TimeUnit.SECONDS) }) {
            launchStudyingSettings().use {
                rwkvSwitch.performScrollTo().performClick()

                compose.waitUntil(5_000) { isShown(R.string.rwkv_status_downloading) }
                rwkvSwitch.assertIsOn()
                release.countDown()
            }
        }
    }

    @Test
    fun `a failed RWKV download offers another try and is not polled`() {
        val attempts = AtomicInteger()
        withDownload(attempt = { attempts.incrementAndGet() }) {
            launchStudyingSettings().use {
                rwkvSwitch.performScrollTo().performClick()
                compose.waitUntil(5_000) { attempts.get() == 1 && failureIsShown() }
                rwkvSwitch.assertIsOn()
                assertEquals(1, attempts.get())
                assertNull(ShadowToast.getLatestToast(), "the setting was changed")

                mockkObject(RwkvScheduling) {
                    ShadowLooper.idleMainLooper(5, TimeUnit.SECONDS)
                    coVerify(exactly = 0) { RwkvScheduling.status() }
                }

                compose.onNodeWithText(targetContext.getString(R.string.rwkv_status_download_failed)).performScrollTo().performClick()
                advanceRobolectricLooperUntil { attempts.get() == 2 }
            }
        }
    }

    @Test
    fun `the RWKV Model row says what the chosen model costs`() {
        val attempts = AtomicInteger()
        withDownload(attempt = { attempts.incrementAndGet() }) {
            launchStudyingSettings().use {
                rwkvSwitch.performScrollTo().performClick()
                compose.waitUntil(5_000) { attempts.get() == 1 && failureIsShown() }

                compose.onNodeWithText(targetContext.getString(R.string.rwkv_model_title)).performScrollTo().performClick()
                compose.onNodeWithText(targetContext.getString(R.string.rwkv_model_big)).performClick()
                compose.waitUntil(5_000) { attempts.get() == 2 && failureIsShown() }

                compose
                    .onNodeWithText(targetContext.getString(R.string.rwkv_model_title))
                    .assertTextContains(targetContext.getString(R.string.rwkv_model_big))
                    .assertTextContains(targetContext.getString(R.string.rwkv_model_big_summary))
            }
        }
    }

    @Test
    fun `leaving the page while the RWKV model downloads shows no error`() {
        val started = CountDownLatch(1)
        val release = CountDownLatch(1)
        withDownload(
            attempt = {
                started.countDown()
                release.await(10, TimeUnit.SECONDS)
            },
        ) {
            ActivityScenario.launch<PreferencesActivity>(PreferencesActivity.getIntent(targetContext)).use { scenario ->
                compose.onNodeWithText(targetContext.getString(R.string.settings_studying)).performClick()
                advanceRobolectricLooper()
                rwkvSwitch.performScrollTo().performClick()
                advanceRobolectricLooperUntil { started.count == 0L }

                scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
                compose.waitUntil(5_000) { compose.onAllNodesWithText(rwkvTitle).fetchSemanticsNodes().isEmpty() }
                release.countDown()

                // an error is thrown here: see throwOnShowError
                val failed = TimeSource.Monotonic.markNow()
                advanceRobolectricLooperUntil { failed.elapsedNow() > 1.seconds }
                assertNull(ShadowDialog.getLatestDialog())
            }
        }
    }

    @Test
    fun `retrying RWKV preparation notifies study queue subscribers when ready`() {
        val notified = mutableListOf<OpChanges>()
        val subscriber =
            object : ChangeManager.Subscriber {
                override fun opExecuted(
                    changes: OpChanges,
                    handler: Any?,
                ) {
                    notified += changes
                }
            }
        ChangeManager.subscribe(subscriber)
        val downloadFlow = MutableStateFlow(RwkvScheduling.Download.FAILED)
        var ready = false
        val readyResponse =
            rwkvStatusResponse {
                enabled = true
                model = RwkvModel.RWKV_MODEL_SMALL
                state = RwkvStatusResponse.State.READY
            }
        val notPreparedResponse =
            rwkvStatusResponse {
                enabled = true
                model = RwkvModel.RWKV_MODEL_SMALL
                state = RwkvStatusResponse.State.NOT_PREPARED
            }
        try {
            mockkObject(RwkvScheduling) {
                every { RwkvScheduling.download } returns downloadFlow
                coEvery { RwkvScheduling.dailyList() } returns false
                coEvery { RwkvScheduling.status() } answers {
                    if (ready) readyResponse else notPreparedResponse
                }
                coEvery { RwkvScheduling.prepare(any()) } answers {
                    downloadFlow.value = RwkvScheduling.Download.NONE
                    ready = true
                    readyResponse
                }
                launchStudyingSettings().use {
                    compose.waitUntil(5_000) { isShown(R.string.rwkv_status_download_failed) }
                    compose
                        .onNodeWithText(targetContext.getString(R.string.rwkv_status_download_failed))
                        .performScrollTo()
                        .performClick()
                    compose.waitUntil(5_000) { isShown(R.string.rwkv_status_ready) }
                }
            }
            kotlin.test.assertTrue(
                notified.any { it.studyQueues },
                "Expected RWKV retry success to notify studyQueues refresh, got: $notified",
            )
        } finally {
            ChangeManager.unsubscribe(subscriber)
        }
    }

    private val rwkvTitle get() = targetContext.getString(R.string.rwkv_scheduling_title)

    private val rwkvSwitch get() = compose.onNodeWithText(rwkvTitle)

    private fun isShown(
        @StringRes text: Int,
    ) = compose.onAllNodesWithText(targetContext.getString(text)).fetchSemanticsNodes().isNotEmpty()

    /** Asked after the attempt has started: the failure of an earlier test's download is still shown until then. */
    private fun failureIsShown() =
        RwkvScheduling.download.value == RwkvScheduling.Download.FAILED && isShown(R.string.rwkv_status_download_failed)

    private fun launchStudyingSettings() =
        ActivityScenario.launch<PreferencesActivity>(PreferencesActivity.getIntent(targetContext, StudyingSettingsFragment::class))

    /** Runs [block] without a network: each download of the RWKV model calls [attempt] and then fails. */
    private fun withDownload(
        attempt: () -> Unit,
        block: () -> Unit,
    ) = mockkObject(HttpFetcher) {
        every { HttpFetcher.getOkHttpBuilder(any()) } answers {
            OkHttpClient.Builder().addInterceptor {
                attempt()
                throw IOException("offline")
            }
        }
        block()
    }
}
