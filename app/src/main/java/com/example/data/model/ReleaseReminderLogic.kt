package com.example.data.model

const val MAX_RELEASE_REMINDERS = 30

data class ReleaseReminder(
    val tmdbId: Int,
    val mediaType: String, // "movie" or "tv"
    val title: String,
    val releaseDate: String, // yyyy-MM-dd
    val notifiedMarker: String = ""
) {
    val key: Pair<Int, String>
        get() = tmdbId to mediaType
}

enum class ReleaseNotificationKind {
    TODAY,
    TOMORROW
}

data class ReleaseNotificationAction(
    val tmdbId: Int,
    val mediaType: String,
    val title: String,
    val kind: ReleaseNotificationKind,
    val message: String
)

data class ReleaseReminderEvaluation(
    val notifications: List<ReleaseNotificationAction>,
    val remainingReminders: List<ReleaseReminder>
)

object ReleaseReminderLogic {

    fun upsertReminderWithCap(
        existing: List<ReleaseReminder>,
        candidate: ReleaseReminder,
        maxCount: Int = MAX_RELEASE_REMINDERS
    ): Pair<List<ReleaseReminder>, Boolean> {
        val index = existing.indexOfFirst {
            it.tmdbId == candidate.tmdbId && it.mediaType == candidate.mediaType
        }
        if (index >= 0) {
            val mutable = existing.toMutableList()
            mutable[index] = candidate
            return mutable to true
        }
        if (existing.size >= maxCount) {
            return existing to false
        }
        return (existing + candidate) to true
    }

    fun evaluateReminder(
        reminder: ReleaseReminder,
        today: ExploreDate
    ): Pair<ReleaseNotificationAction?, ReleaseReminder?> {
        val parsed = ExploreDate.parseIso(reminder.releaseDate)
            ?: return null to reminder

        val todayIso = today.toIsoString()
        val diffDays = ExploreDate.daysBetween(today, parsed)

        return when {
            diffDays < 0 -> {
                // Past release date: remove without notifying
                null to null
            }
            diffDays == 0 -> {
                val marker = "today:$todayIso"
                val notification = if (reminder.notifiedMarker != marker) {
                    ReleaseNotificationAction(
                        tmdbId = reminder.tmdbId,
                        mediaType = reminder.mediaType,
                        title = reminder.title,
                        kind = ReleaseNotificationKind.TODAY,
                        message = "${reminder.title} is out today"
                    )
                } else {
                    null
                }
                // Remove after the "today" notification
                notification to null
            }
            diffDays == 1 -> {
                val marker = "tomorrow:$todayIso"
                val notification = if (reminder.notifiedMarker != marker) {
                    ReleaseNotificationAction(
                        tmdbId = reminder.tmdbId,
                        mediaType = reminder.mediaType,
                        title = reminder.title,
                        kind = ReleaseNotificationKind.TOMORROW,
                        message = "${reminder.title} releases tomorrow"
                    )
                } else {
                    null
                }
                notification to reminder.copy(notifiedMarker = marker)
            }
            else -> {
                // Future release >= 2 days away
                null to reminder
            }
        }
    }

    fun evaluateReminders(
        reminders: List<ReleaseReminder>,
        today: ExploreDate
    ): ReleaseReminderEvaluation {
        val notifications = mutableListOf<ReleaseNotificationAction>()
        val remaining = mutableListOf<ReleaseReminder>()

        reminders.forEach { reminder ->
            val (action, kept) = evaluateReminder(reminder, today)
            if (action != null) notifications.add(action)
            if (kept != null) remaining.add(kept)
        }

        return ReleaseReminderEvaluation(
            notifications = notifications,
            remainingReminders = remaining
        )
    }

    fun sortBySoonest(reminders: List<ReleaseReminder>): List<ReleaseReminder> =
        reminders.sortedWith(
            compareBy<ReleaseReminder> { reminder ->
                val parsed = ExploreDate.parseIso(reminder.releaseDate)
                if (parsed == null) Int.MAX_VALUE else parsed.year * 10000 + parsed.month * 100 + parsed.day
            }.thenBy { it.title.lowercase() }
        )

    fun formatCountdown(releaseDate: String, today: ExploreDate): String {
        val parsed = ExploreDate.parseIso(releaseDate) ?: return "TBA"
        val diffDays = ExploreDate.daysBetween(today, parsed)
        return when {
            diffDays < 0 -> "Released"
            diffDays == 0 -> "Today"
            diffDays == 1 -> "Tomorrow"
            diffDays < 30 -> "In ${diffDays}d"
            else -> releaseDate
        }
    }
}

data class ReleaseReminderDeepLink(
    val tmdbId: Int,
    val mediaType: String,
    val title: String
) {
    val targetTab: ExploreTab
        get() = if (mediaType == "movie") ExploreTab.MOVIES else ExploreTab.SERIES

    val key: Pair<Int, String>
        get() = tmdbId to mediaType
}

