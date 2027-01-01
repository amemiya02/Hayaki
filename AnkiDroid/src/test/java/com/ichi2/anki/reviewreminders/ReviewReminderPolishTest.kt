// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.reviewreminders

import android.app.AlarmManager
import android.app.NotificationManager
import android.provider.Settings
import androidx.activity.ComponentDialog
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.core.content.edit
import androidx.core.content.getSystemService
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ichi2.anki.CollectionManager.TR
import com.ichi2.anki.CommonString
import com.ichi2.anki.R
import com.ichi2.anki.RobolectricTest
import com.ichi2.anki.common.time.MockTime
import com.ichi2.anki.common.time.TimeManager
import com.ichi2.anki.services.NotificationService
import com.ichi2.anki.utils.ext.getParcelableCompat
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import java.util.Calendar
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import com.ichi2.anki.common.android.R as CommonR

@RunWith(AndroidJUnit4::class)
class ReviewReminderPolishTest : RobolectricTest() {
    @get:Rule
    val compose = createEmptyComposeRule()

    @Before
    @After
    fun clearFixtures() {
        ReviewRemindersDatabase.remindersSharedPrefs.edit { clear() }
        TimeManager.reset()
    }

    @Test
    fun `delete acts at once and snackbar Undo restores exact id, days, and threshold`() {
        Settings.System.putString(targetContext.contentResolver, Settings.System.TIME_12_24, "24")
        shadowOf(targetContext.getSystemService<NotificationManager>()!!).setNotificationsEnabled(true)
        val chosenDays = ReviewReminderDays.of(Calendar.MONDAY, Calendar.WEDNESDAY, Calendar.FRIDAY)
        val original =
            ReviewReminder.createReviewReminder(
                time = ReviewReminderTime(9, 15),
                cardTriggerThreshold = ReviewReminderCardTriggerThreshold(12),
                scope = ReviewReminderScope.Global,
                enabled = true,
                days = chosenDays,
            )
        runBlocking { ReviewRemindersDatabase.insertReminder(original) }

        withScheduleRemindersFragment { reminders ->
            compose.onNodeWithText(original.time.toFormattedString(reminders.requireContext())).performClick()
            advanceRobolectricLooper()

            // Delete acts immediately (no confirmation dialog)
            compose.onNodeWithText(reminders.getString(CommonString.dialog_positive_delete)).performScrollTo().performClick()
            advanceRobolectricLooperUntil { storedReminder() == null }
            assertNull(storedReminder())

            // Snackbar offers Undo which restores exact id, days, and threshold
            compose.onNodeWithText(reminders.getString(CommonString.undo)).assertIsDisplayed().performClick()
            advanceRobolectricLooperUntil { storedReminder() != null }
            val restored = checkNotNull(storedReminder())
            assertEquals(original.id, restored.id)
            assertEquals(chosenDays, restored.days)
            assertEquals(original.cardTriggerThreshold, restored.cardTriggerThreshold)
            assertEquals(original.time, restored.time)
            assertTrue(hasAlarm(original.id))
        }
    }

    @Test
    fun `focusing threshold input does not inject a clear button`() {
        withScheduleRemindersFragment { reminders ->
            compose.onNodeWithContentDescription(reminders.getString(CommonString.add_reminder)).performClick()
            advanceRobolectricLooper()

            val field = compose.onNode(hasSetTextAction())
            field.performScrollTo().performClick()
            compose.waitForIdle()

            compose.onNodeWithContentDescription(reminders.getString(CommonR.string.text_field_clear)).assertDoesNotExist()
        }
    }

    @Test
    fun `closing editor asks confirmation only when changes were made`() {
        withScheduleRemindersFragment { reminders ->
            compose.onNodeWithContentDescription(reminders.getString(CommonString.add_reminder)).performClick()
            advanceRobolectricLooper()

            // Unmodified editor closes immediately without discard prompt
            val editor1 =
                reminders.childFragmentManager.fragments
                    .filterIsInstance<AddEditReminderDialog>()
                    .single()
            (editor1.requireDialog() as ComponentDialog).onBackPressedDispatcher.onBackPressed()
            advanceRobolectricLooper()
            compose.onNodeWithText(TR.cardTemplatesDiscardChanges()).assertDoesNotExist()
            assertTrue(
                reminders.childFragmentManager.fragments
                    .filterIsInstance<AddEditReminderDialog>()
                    .isEmpty(),
            )

            // Modified editor prompts before discarding
            compose.onNodeWithContentDescription(reminders.getString(CommonString.add_reminder)).performClick()
            advanceRobolectricLooper()
            compose.onNodeWithContentDescription(reminders.getString(R.string.review_reminder_increase)).performScrollTo().performClick()
            val editor2 =
                reminders.childFragmentManager.fragments
                    .filterIsInstance<AddEditReminderDialog>()
                    .single()
            (editor2.requireDialog() as ComponentDialog).onBackPressedDispatcher.onBackPressed()
            advanceRobolectricLooper()
            compose.onNodeWithText(TR.cardTemplatesDiscardChanges()).assertIsDisplayed()
            compose.onNodeWithText(reminders.getString(CommonString.discard)).performClick()
            advanceRobolectricLooper()
            assertTrue(
                reminders.childFragmentManager.fragments
                    .filterIsInstance<AddEditReminderDialog>()
                    .isEmpty(),
            )
            assertNull(storedReminder())
        }
    }

    @Test
    fun `alarm schedules on the next selected day of the week`() {
        // 2024-01-01 is a Monday at 12:00 local time
        val mondayNoon =
            MockTime(2024, 0, 1, 0, 0, 0, 0, 0)
                .calendar()
                .apply {
                    set(Calendar.HOUR_OF_DAY, 12)
                    set(Calendar.MINUTE, 0)
                    set(Calendar.SECOND, 0)
                }
        TimeManager.resetWith(MockTime(mondayNoon.timeInMillis, step = 0))

        val wednesdayOnly =
            ReviewReminder.createReviewReminder(
                time = ReviewReminderTime(20, 0),
                days = ReviewReminderDays.of(Calendar.WEDNESDAY),
            )
        ReviewReminderAlarmManager.scheduleReviewReminderNotification(
            targetContext,
            wednesdayOnly,
            attemptImmediateNotification = false,
        )

        val scheduled = shadowOf(targetContext.getSystemService<AlarmManager>()!!).scheduledAlarms.last()
        val scheduledCal = Calendar.getInstance().apply { timeInMillis = scheduled.triggerAtMs }
        assertEquals(Calendar.WEDNESDAY, scheduledCal.get(Calendar.DAY_OF_WEEK))
        assertEquals(20, scheduledCal.get(Calendar.HOUR_OF_DAY))
        assertFalse(Calendar.MONDAY in wednesdayOnly.days)
    }

    private fun storedReminder(): ReviewReminder? =
        runBlocking { ReviewRemindersDatabase.getAllReminders().getRemindersList().singleOrNull() }

    @Suppress("DEPRECATION")
    private fun hasAlarm(id: ReviewReminderId): Boolean =
        shadowOf(targetContext.getSystemService<AlarmManager>()!!).scheduledAlarms.any { alarm ->
            val intent = shadowOf(alarm.operation).savedIntent
            intent.action == NotificationService.NotificationServiceAction.ScheduleRecurringNotifications.actionString &&
                intent.extras?.getParcelableCompat<ReviewReminderId>(NotificationService.EXTRA_REVIEW_REMINDER_ID) == id
        }
}
