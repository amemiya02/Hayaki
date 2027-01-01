// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.notifications

import android.app.Notification
import android.app.NotificationManager
import android.os.Build
import androidx.core.content.edit
import androidx.core.content.getSystemService
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import androidx.work.ListenableWorker.Result
import androidx.work.testing.TestListenableWorkerBuilder
import androidx.work.workDataOf
import anki.backend.backendError
import anki.sync.SyncAuth
import anki.sync.SyncCollectionResponse
import anki.sync.mediaSyncProgress
import anki.sync.mediaSyncStatusResponse
import anki.sync.syncAuth
import com.ichi2.anki.CollectionManager
import com.ichi2.anki.IntentHandler
import com.ichi2.anki.NotificationChannel
import com.ichi2.anki.R
import com.ichi2.anki.RobolectricTest
import com.ichi2.anki.common.time.MockTime
import com.ichi2.anki.common.time.TimeManager
import com.ichi2.anki.reviewreminders.ReviewReminder
import com.ichi2.anki.reviewreminders.ReviewReminderAlarmManager
import com.ichi2.anki.reviewreminders.ReviewReminderCardTriggerThreshold
import com.ichi2.anki.reviewreminders.ReviewReminderScope.DeckSpecific
import com.ichi2.anki.reviewreminders.ReviewReminderScope.Global
import com.ichi2.anki.reviewreminders.ReviewReminderTime
import com.ichi2.anki.reviewreminders.ReviewRemindersDatabase
import com.ichi2.anki.services.NotificationService
import com.ichi2.anki.worker.SyncMediaWorker
import com.ichi2.anki.worker.SyncWorker
import com.ichi2.anki.worker.toWorkData
import io.mockk.every
import io.mockk.mockkObject
import io.mockk.unmockkAll
import net.ankiweb.rsdroid.Backend
import net.ankiweb.rsdroid.BackendFactory
import net.ankiweb.rsdroid.exceptions.BackendSyncException
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import java.util.Calendar
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes

@RunWith(AndroidJUnit4::class)
@SdkSuppress(minSdkVersion = Build.VERSION_CODES.P)
class NotificationsPolishTest : RobolectricTest() {
    private val today =
        MockTime(
            MockTime(2025, Calendar.JANUARY, 2, 12, 0, 0, 0, 0)
                .calendar()
                .apply { set(Calendar.HOUR_OF_DAY, 12) }
                .timeInMillis,
        )
    private val yesterday = MockTime(today.intTimeMS() - 1.days.inWholeMilliseconds)

    @Before
    override fun setUp() {
        super.setUp()
        TimeManager.resetWith(yesterday)
        mockkObject(ReviewReminderAlarmManager)
        every { ReviewReminderAlarmManager.scheduleReviewReminderNotification(any(), any(), any()) } returns Unit
        ReviewRemindersDatabase.remindersSharedPrefs.edit { clear() }
        val scheduler = col.sched
        mockkObject(scheduler)
        every { scheduler.dayCutoff } returns today.intTime() + 16.hours.inWholeSeconds
    }

    @After
    override fun tearDown() {
        BackendFactory.setOverride(null)
        super.tearDown()
        unmockkAll()
        TimeManager.reset()
        ReviewRemindersDatabase.remindersSharedPrefs.edit { clear() }
    }

    @Test
    fun `reminder notification uses deck basename, due with eta, distinct snooze symbols, and group key`() =
        runTest {
            val deckId = addDeck("Languages::Japanese", setAsSelected = true).withNotes(count = 3)
            val reminder =
                ReviewReminder.createReviewReminder(
                    time = scheduledMinuteAgo(),
                    cardTriggerThreshold = ReviewReminderCardTriggerThreshold(1),
                    scope = DeckSpecific(deckId),
                )
            ReviewRemindersDatabase.insertReminder(reminder)
            every { col.sched.eta(any(), any()) } returns 14

            TimeManager.resetWith(today)
            NotificationService.handleReviewReminderNotification(targetContext, reminder.id, reminder.scope, isRecurringNotification = true)

            val nm = targetContext.getSystemService<NotificationManager>()!!
            val notification =
                assertNotNull(
                    shadowOf(nm).getNotification(NotificationService.REVIEW_REMINDER_NOTIFICATION_TAG, reminder.id.value),
                )
            assertEquals(NotificationChannel.REVIEW_REMINDERS.id, notification.channelId)
            assertEquals("\u2068Japanese\u2069", notification.extras.getString(Notification.EXTRA_TITLE))
            assertEquals("3 Cards to study · ~14 min", notification.extras.getString(Notification.EXTRA_TEXT))
            assertEquals(NotificationService.REVIEW_REMINDER_GROUP_KEY, notification.group)
            assertEquals(R.drawable.ic_hayaki_notification, notification.smallIcon.resId)
            assertNull(notification.getLargeIcon())

            val actions = assertNotNull(notification.actions)
            assertEquals(2, actions.size)
            val firstIcon = actions[0].getIcon()!!.resId
            val secondIcon = actions[1].getIcon()!!.resId
            assertNotEquals(firstIcon, secondIcon, "snooze actions should have distinct icons")
            assertNotEquals(R.drawable.symbol_fast_forward, firstIcon)
            assertNotEquals(R.drawable.symbol_fast_forward, secondIcon)
        }

    @Test
    fun `multiple active reminders post a group summary notification`() =
        runTest {
            val deck1 = addDeck("Japanese").withNotes(count = 2)
            val deck2 = addDeck("Chinese").withNotes(count = 2)
            val reminder1 =
                ReviewReminder.createReviewReminder(
                    time = scheduledMinuteAgo(),
                    cardTriggerThreshold = ReviewReminderCardTriggerThreshold(1),
                    scope = DeckSpecific(deck1),
                )
            val reminder2 =
                ReviewReminder.createReviewReminder(
                    time = scheduledMinuteAgo(),
                    cardTriggerThreshold = ReviewReminderCardTriggerThreshold(1),
                    scope = DeckSpecific(deck2),
                )
            ReviewRemindersDatabase.insertReminder(reminder1)
            ReviewRemindersDatabase.insertReminder(reminder2)

            TimeManager.resetWith(today)
            NotificationService.handleReviewReminderNotification(
                targetContext,
                reminder1.id,
                reminder1.scope,
                isRecurringNotification = true,
            )
            NotificationService.handleReviewReminderNotification(
                targetContext,
                reminder2.id,
                reminder2.scope,
                isRecurringNotification = true,
            )

            val nm = targetContext.getSystemService<NotificationManager>()!!
            val summary =
                assertNotNull(
                    shadowOf(nm).getNotification(
                        NotificationService.REVIEW_REMINDER_SUMMARY_TAG,
                        NotificationId.REVIEW_REMINDERS_SUMMARY,
                    ),
                    "group summary should be posted under dedicated summary tag when multiple reminders are active",
                )
            assertEquals(NotificationService.REVIEW_REMINDER_GROUP_KEY, summary.group)
            assertTrue(summary.flags and Notification.FLAG_GROUP_SUMMARY != 0)
            assertEquals(NotificationChannel.REVIEW_REMINDERS.id, summary.channelId)
            assertEquals("2 study reminders", summary.extras.getString(Notification.EXTRA_TEXT))
            assertNull(
                shadowOf(nm).getNotification(
                    NotificationService.REVIEW_REMINDER_NOTIFICATION_TAG,
                    NotificationId.REVIEW_REMINDERS_SUMMARY,
                ),
                "summary must not occupy the individual reminder tag namespace",
            )
        }

    @Test
    fun `global reminder uses Time to study title`() =
        runTest {
            addDeck("Japanese").withNotes(count = 1)
            val reminder =
                ReviewReminder.createReviewReminder(
                    time = scheduledMinuteAgo(),
                    cardTriggerThreshold = ReviewReminderCardTriggerThreshold(1),
                    scope = Global,
                )
            ReviewRemindersDatabase.insertReminder(reminder)
            every { col.sched.eta(any(), any()) } returns 0

            TimeManager.resetWith(today)
            NotificationService.handleReviewReminderNotification(targetContext, reminder.id, reminder.scope, isRecurringNotification = true)

            val nm = targetContext.getSystemService<NotificationManager>()!!
            val notification =
                assertNotNull(
                    shadowOf(nm).getNotification(NotificationService.REVIEW_REMINDER_NOTIFICATION_TAG, reminder.id.value),
                )
            assertEquals("Time to study", notification.extras.getString(Notification.EXTRA_TITLE))
            assertEquals("1 Card to study", notification.extras.getString(Notification.EXTRA_TEXT))
        }

    @Test
    fun `failed sync notification shows Sync failed title, reason, and Retry action`() =
        runTest {
            CollectionManager.discardBackend()
            BackendFactory.setOverride {
                object : Backend() {
                    override fun syncCollection(
                        auth: SyncAuth,
                        syncMedia: Boolean,
                    ): SyncCollectionResponse = throw IllegalStateException("Server unreachable")
                }
            }
            val worker = TestListenableWorkerBuilder<SyncWorker>(targetContext, workDataOf("hkey" to "test")).build()
            assertEquals(Result.failure(), worker.doWork())

            val nm = targetContext.getSystemService<NotificationManager>()!!
            val notification = assertNotNull(shadowOf(nm).getNotification(NotificationId.SYNC))
            assertEquals(NotificationChannel.SYNC.id, notification.channelId)
            assertEquals(
                targetContext.getString(R.string.notification_sync_failed_title),
                notification.extras.getString(Notification.EXTRA_TITLE),
            )
            assertEquals("Server unreachable", notification.extras.getString(Notification.EXTRA_TEXT))
            assertEquals(R.drawable.ic_hayaki_notification, notification.smallIcon.resId)
            assertNull(notification.getLargeIcon())

            val retryAction =
                assertNotNull(
                    notification.actions?.firstOrNull {
                        it.title.toString() == targetContext.getString(R.string.notification_sync_retry_action)
                    },
                    "failed sync notification must include a Retry action",
                )
            val intent = shadowOf(retryAction.actionIntent).savedIntent
            assertEquals(IntentHandler.LaunchType.SYNC, IntentHandler.getLaunchType(intent))
        }

    @Test
    fun `media sync notification formats one line, sets determinate progress when counts are present, and offers Retry on failure`() =
        runTest {
            assertEquals(120 to 480, parseDeterminateProgress("Downloading media · 120/480"))
            assertEquals("Added 120 · Checked 480", formatNotificationLine("Added 120", "", "Checked 480"))

            val auth =
                com.ichi2.anki.sync
                    .SyncAuth(syncAuth { hkey = "test" })
            val worker = TestListenableWorkerBuilder<SyncMediaWorker>(targetContext, auth.toWorkData()).build()
            val backend = CollectionManager.getColUnsafe().backend
            mockkObject(backend) {
                every { backend.syncMedia(auth.toProto()) } returns Unit
                every { backend.mediaSyncStatus() } throws
                    BackendSyncException(backendError { message = "Media server error" })

                val result = worker.doWork()
                assertTrue(result is Result.Failure)
            }

            val nm = targetContext.getSystemService<NotificationManager>()!!
            val notification = assertNotNull(shadowOf(nm).getNotification(NotificationId.SYNC_MEDIA))
            assertEquals(NotificationChannel.SYNC.id, notification.channelId)
            assertEquals(
                targetContext.getString(R.string.notification_sync_failed_title),
                notification.extras.getString(Notification.EXTRA_TITLE),
            )
            assertEquals("Media server error", notification.extras.getString(Notification.EXTRA_TEXT))
            assertNotNull(
                notification.actions?.firstOrNull {
                    it.title.toString() == targetContext.getString(R.string.notification_sync_retry_action)
                },
                "failed media sync notification must include a Retry action",
            )

            // Verify progress formatting in live worker update does not leave a notification after success.
            val successWorker = TestListenableWorkerBuilder<SyncMediaWorker>(targetContext, auth.toWorkData()).build()
            mockkObject(backend) {
                every { backend.syncMedia(auth.toProto()) } returns Unit
                every { backend.mediaSyncStatus() } returnsMany
                    listOf(
                        mediaSyncStatusResponse {
                            active = true
                            progress =
                                mediaSyncProgress {
                                    added = "Downloading 120/480"
                                    removed = ""
                                    checked = ""
                                }
                        },
                        mediaSyncStatusResponse { active = false },
                    )
                assertEquals(Result.success(), successWorker.doWork())
            }
            assertNull(shadowOf(nm).getNotification(NotificationId.SYNC_MEDIA), "no second completion notification")
        }

    private fun scheduledMinuteAgo(): ReviewReminderTime {
        val scheduled = TimeManager.time.calendar().clone() as Calendar
        scheduled.add(Calendar.MINUTE, (-1).minutes.inWholeMinutes.toInt())
        return ReviewReminderTime(scheduled.get(Calendar.HOUR_OF_DAY), scheduled.get(Calendar.MINUTE))
    }
}
