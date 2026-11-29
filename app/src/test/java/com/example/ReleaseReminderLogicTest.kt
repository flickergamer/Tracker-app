package com.example

import com.example.data.model.ExploreDate
import com.example.data.model.MAX_RELEASE_REMINDERS
import com.example.data.model.ReleaseNotificationKind
import com.example.data.model.ReleaseReminder
import com.example.data.model.ReleaseReminderLogic
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReleaseReminderLogicTest {

    private val today = ExploreDate(2026, 11, 29)

    @Test
    fun evaluateReminder_today_emitsTodayMessageAndRemovesReminder() {
        val reminder = ReleaseReminder(
            tmdbId = 101,
            mediaType = "movie",
            title = "Dune: Messiah",
            releaseDate = "2026-11-29"
        )

        val (notification, remaining) = ReleaseReminderLogic.evaluateReminder(reminder, today)

        assertEquals(ReleaseNotificationKind.TODAY, notification?.kind)
        assertEquals("Dune: Messiah is out today", notification?.message)
        assertNull(remaining)
    }

    @Test
    fun evaluateReminder_tomorrow_emitsTomorrowMessageAndMarksAsNotified() {
        val reminder = ReleaseReminder(
            tmdbId = 202,
            mediaType = "tv",
            title = "Severance",
            releaseDate = "2026-11-30"
        )

        val (notification, remaining) = ReleaseReminderLogic.evaluateReminder(reminder, today)

        assertEquals(ReleaseNotificationKind.TOMORROW, notification?.kind)
        assertEquals("Severance releases tomorrow", notification?.message)
        assertEquals("tomorrow:2026-11-29", remaining?.notifiedMarker)
    }

    @Test
    fun evaluateReminder_alreadyNotifiedTodayOrTomorrow_doesNotDuplicateNotification() {
        val alreadyNotifiedTomorrow = ReleaseReminder(
            tmdbId = 202,
            mediaType = "tv",
            title = "Severance",
            releaseDate = "2026-11-30",
            notifiedMarker = "tomorrow:2026-11-29"
        )
        val (dupTomorrow, keptTomorrow) = ReleaseReminderLogic.evaluateReminder(alreadyNotifiedTomorrow, today)
        assertNull(dupTomorrow)
        assertEquals(alreadyNotifiedTomorrow, keptTomorrow)

        // Next day (2026-11-30), the kept reminder should emit the "out today" notification and be removed
        val nextDay = ExploreDate(2026, 11, 30)
        val (todayNotification, remainingAfterToday) = ReleaseReminderLogic.evaluateReminder(
            keptTomorrow!!,
            nextDay
        )
        assertEquals(ReleaseNotificationKind.TODAY, todayNotification?.kind)
        assertEquals("Severance is out today", todayNotification?.message)
        assertNull(remainingAfterToday)

        // If a reminder somehow already carries today's marker, it should not notify twice
        val alreadyNotifiedToday = ReleaseReminder(
            tmdbId = 303,
            mediaType = "movie",
            title = "Test Film",
            releaseDate = "2026-11-29",
            notifiedMarker = "today:2026-11-29"
        )
        val (dupToday, remainingDupToday) = ReleaseReminderLogic.evaluateReminder(alreadyNotifiedToday, today)
        assertNull(dupToday)
        assertNull(remainingDupToday)
    }

    @Test
    fun evaluateReminder_pastDate_removesWithoutNotifying() {
        val pastReminder = ReleaseReminder(
            tmdbId = 404,
            mediaType = "movie",
            title = "Old Release",
            releaseDate = "2026-11-28"
        )

        val (notification, remaining) = ReleaseReminderLogic.evaluateReminder(pastReminder, today)

        assertNull(notification)
        assertNull(remaining)
    }

    @Test
    fun evaluateReminder_futureOrInvalidDate_keepsWithoutNotifying() {
        val futureReminder = ReleaseReminder(
            tmdbId = 505,
            mediaType = "tv",
            title = "Upcoming Show",
            releaseDate = "2026-12-10"
        )
        val (futureNotif, keptFuture) = ReleaseReminderLogic.evaluateReminder(futureReminder, today)
        assertNull(futureNotif)
        assertEquals(futureReminder, keptFuture)

        val invalidDateReminder = futureReminder.copy(tmdbId = 506, releaseDate = "TBA")
        val (invalidNotif, keptInvalid) = ReleaseReminderLogic.evaluateReminder(invalidDateReminder, today)
        assertNull(invalidNotif)
        assertEquals(invalidDateReminder, keptInvalid)
    }

    @Test
    fun evaluateReminders_handlesMixedBatchCorrectly() {
        val batch = listOf(
            ReleaseReminder(1, "movie", "Past", "2026-11-20"),
            ReleaseReminder(2, "movie", "Out Now", "2026-11-29"),
            ReleaseReminder(3, "tv", "Soon", "2026-11-30"),
            ReleaseReminder(4, "movie", "Next Month", "2026-12-25")
        )

        val evaluation = ReleaseReminderLogic.evaluateReminders(batch, today)

        assertEquals(2, evaluation.notifications.size)
        assertEquals("Out Now is out today", evaluation.notifications[0].message)
        assertEquals("Soon releases tomorrow", evaluation.notifications[1].message)

        assertEquals(2, evaluation.remainingReminders.size)
        assertEquals(listOf(3, 4), evaluation.remainingReminders.map { it.tmdbId })
        assertEquals("tomorrow:2026-11-29", evaluation.remainingReminders[0].notifiedMarker)
    }

    @Test
    fun upsertReminderWithCap_enforcesMaxThirtyAndAllowsUpdatesAtCap() {
        var list = emptyList<ReleaseReminder>()
        for (i in 1..MAX_RELEASE_REMINDERS) {
            val (updated, added) = ReleaseReminderLogic.upsertReminderWithCap(
                existing = list,
                candidate = ReleaseReminder(i, "movie", "Title $i", "2026-12-05")
            )
            assertTrue(added)
            list = updated
        }
        assertEquals(30, list.size)

        // 31st distinct item is rejected
        val (afterReject, added31) = ReleaseReminderLogic.upsertReminderWithCap(
            existing = list,
            candidate = ReleaseReminder(31, "movie", "Title 31", "2026-12-06")
        )
        assertFalse(added31)
        assertEquals(30, afterReject.size)

        // Same tmdbId with different mediaType is also distinct and rejected at cap
        val (afterDistinctMediaType, addedDistinctType) = ReleaseReminderLogic.upsertReminderWithCap(
            existing = list,
            candidate = ReleaseReminder(1, "tv", "Title 1 TV", "2026-12-06")
        )
        assertFalse(addedDistinctType)
        assertEquals(30, afterDistinctMediaType.size)

        // Updating an existing item when at cap succeeds
        val (afterUpdate, updatedExisting) = ReleaseReminderLogic.upsertReminderWithCap(
            existing = list,
            candidate = ReleaseReminder(10, "movie", "Title 10 Updated", "2026-12-12")
        )
        assertTrue(updatedExisting)
        assertEquals(30, afterUpdate.size)
        assertEquals("Title 10 Updated", afterUpdate.first { it.tmdbId == 10 }.title)
        assertEquals("2026-12-12", afterUpdate.first { it.tmdbId == 10 }.releaseDate)
    }
}
