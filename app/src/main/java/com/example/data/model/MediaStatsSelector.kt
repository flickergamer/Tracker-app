package com.example.data.model

import com.google.firebase.Timestamp
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

fun pluralizeTitles(count: Int): String = if (count == 1) "title" else "titles"

fun pluralizeQuotes(count: Int): String = if (count == 1) "quote" else "quotes"

/**
 * Single shared selector computing all Home, Statistics, and Library counts consistently.
 */
object MediaStatsSelector {

    fun computeDashboardStats(items: List<MediaItem>): DashboardStats {
        if (items.isEmpty()) return DashboardStats()

        val currentYearStr = Calendar.getInstance().get(Calendar.YEAR).toString()

        val totalMovies = items.count { it.categoryEnum == MediaCategory.MOVIE }
        val totalWebSeries = items.count { it.categoryEnum == MediaCategory.WEB_SERIES }
        val totalAnime = items.count { it.categoryEnum == MediaCategory.ANIME }
        val totalKDrama = items.count { it.categoryEnum == MediaCategory.K_DRAMA }

        val completedMovies = items.count { it.categoryEnum == MediaCategory.MOVIE && it.statusEnum == WatchStatus.COMPLETED }
        val completedWebSeries = items.count { it.categoryEnum == MediaCategory.WEB_SERIES && it.statusEnum == WatchStatus.COMPLETED }
        val completedAnime = items.count { it.categoryEnum == MediaCategory.ANIME && it.statusEnum == WatchStatus.COMPLETED }
        val completedKDrama = items.count { it.categoryEnum == MediaCategory.K_DRAMA && it.statusEnum == WatchStatus.COMPLETED }

        val completed = items.count { it.statusEnum == WatchStatus.COMPLETED }
        val watching = items.count { it.statusEnum == WatchStatus.WATCHING }
        val planToWatch = items.count { it.statusEnum == WatchStatus.PLAN_TO_WATCH || it.watchlistItem }
        val onHold = items.count { it.statusEnum == WatchStatus.ON_HOLD }
        val dropped = items.count { it.statusEnum == WatchStatus.DROPPED }

        val rated = items.filter { it.personalRating > 0.0 }
        val avgRating = if (rated.isEmpty()) 0.0 else rated.sumOf { it.personalRating } / rated.size

        val moviesMins = items.filter { it.categoryEnum == MediaCategory.MOVIE }.sumOf { it.watchedTimeMinutes }
        val seriesMins = items.filter { it.categoryEnum == MediaCategory.WEB_SERIES }.sumOf { it.watchedTimeMinutes }
        val animeMins = items.filter { it.categoryEnum == MediaCategory.ANIME }.sumOf { it.watchedTimeMinutes }
        val kDramaMins = items.filter { it.categoryEnum == MediaCategory.K_DRAMA }.sumOf { it.watchedTimeMinutes }
        val totalMins = moviesMins + seriesMins + animeMins + kDramaMins
        val totalEps = items.filter { it.categoryEnum.isEpisodic }.sumOf { it.episodesWatched }

        val genreCounts = mutableMapOf<String, Int>()
        items.forEach { item ->
            item.genreList.forEach { g ->
                genreCounts[g] = (genreCounts[g] ?: 0) + 1
            }
        }
        val sortedGenres = genreCounts.entries.sortedByDescending { it.value }.map { it.key to it.value }

        val platformCounts = items
            .map { it.normalizedPlatform.ifBlank { "Unspecified" } }
            .groupingBy { it }
            .eachCount()
            .entries
            .sortedByDescending { it.value }
            .map { it.key to it.value }

        val statusDist = WatchStatus.entries.map { st ->
            st to items.count { it.statusEnum == st }
        }.filter { it.second > 0 }

        val monthCountsByKey = sortedMapOf<String, Int>()
        val yearCounts = sortedMapOf<String, Int>()
        val monthKeyFmt = SimpleDateFormat("yyyy-MM", Locale.US)
        val monthDisplayFmt = SimpleDateFormat("MMM yy", Locale.US)

        items.forEach { item ->
            val preferredDate = item.completionDate.ifBlank { item.dateAdded }
            val parsedDate = parseDate(preferredDate, item.createdAt)
            if (parsedDate != null) {
                val mKey = monthKeyFmt.format(parsedDate)
                monthCountsByKey[mKey] = (monthCountsByKey[mKey] ?: 0) + 1
            }
            if (item.statusEnum == WatchStatus.COMPLETED) {
                val yr = preferredDate.take(4).takeIf { it.length == 4 && it.all(Char::isDigit) }
                    ?: parsedDate?.let { SimpleDateFormat("yyyy", Locale.US).format(it) }
                if (!yr.isNullOrBlank()) {
                    yearCounts[yr] = (yearCounts[yr] ?: 0) + 1
                }
            }
        }

        val monthlyPoints = monthCountsByKey.entries
            .toList()
            .takeLast(12)
            .mapNotNull { (ym, count) ->
                val date = runCatching { monthKeyFmt.parse(ym) }.getOrNull()
                if (date != null) monthDisplayFmt.format(date) to count else ym to count
            }

        val yearlyPoints = yearCounts.entries
            .toList()
            .takeLast(8)
            .map { it.key to it.value }

        val top5 = items
            .filter { it.personalRating > 0.0 }
            .sortedWith(
                compareByDescending<MediaItem> { it.personalRating }
                    .thenByDescending { if (it.statusEnum == WatchStatus.COMPLETED) 1 else 0 }
                    .thenByDescending { it.completionDate }
                    .thenByDescending {
                        if (it.statusEnum == WatchStatus.COMPLETED && it.completionDate.isBlank()) {
                            (it.updatedAt ?: it.createdAt)?.seconds ?: 0L
                        } else 0L
                    }
                    .thenBy { it.title.lowercase(Locale.US) }
            )
            .take(5)

        val watchingNow = items
            .filter { it.statusEnum == WatchStatus.WATCHING }
            .sortedByDescending { (it.updatedAt ?: it.createdAt)?.seconds ?: 0L }
        val recentAdded = items.sortedByDescending { it.createdAt ?: Timestamp(0, 0) }.take(6)
        val recentCompleted = items
            .filter { it.statusEnum == WatchStatus.COMPLETED }
            .sortedWith(compareByDescending<MediaItem> { it.completionDate }.thenByDescending { it.updatedAt ?: Timestamp(0, 0) })
            .take(6)

        val nextUp = items
            .filter {
                it.statusEnum == WatchStatus.WATCHING ||
                    it.statusEnum == WatchStatus.ON_HOLD ||
                    it.statusEnum == WatchStatus.PLAN_TO_WATCH ||
                    it.watchlistItem
            }
            .sortedWith(
                compareBy<MediaItem> {
                    when (it.statusEnum) {
                        WatchStatus.WATCHING -> 0
                        WatchStatus.ON_HOLD -> 1
                        WatchStatus.PLAN_TO_WATCH -> 2
                        else -> if (it.watchlistItem) 2 else 3
                    }
                }
                    .thenByDescending {
                        if (it.statusEnum == WatchStatus.WATCHING || it.statusEnum == WatchStatus.ON_HOLD) {
                            (it.updatedAt ?: it.createdAt)?.seconds ?: 0L
                        } else 0L
                    }
                    .thenBy { it.priorityEnum.sortWeight }
                    .thenByDescending { it.dateAdded }
                    .thenByDescending { (it.createdAt ?: it.updatedAt)?.seconds ?: 0L }
            )
            .firstOrNull()
            ?: items.firstOrNull()

        val completedMoviesYr = items.count {
            it.categoryEnum == MediaCategory.MOVIE &&
                it.statusEnum == WatchStatus.COMPLETED &&
                (it.completionDate.ifBlank { it.dateAdded }.startsWith(currentYearStr) ||
                    (it.completionDate.isBlank() && it.dateAdded.isBlank()))
        }
        val completedWebSeriesYr = items.count {
            it.categoryEnum == MediaCategory.WEB_SERIES &&
                it.statusEnum == WatchStatus.COMPLETED &&
                (it.completionDate.ifBlank { it.dateAdded }.startsWith(currentYearStr) ||
                    (it.completionDate.isBlank() && it.dateAdded.isBlank()))
        }

        return DashboardStats(
            totalTitles = items.size,
            totalMovies = totalMovies,
            totalWebSeries = totalWebSeries,
            totalAnime = totalAnime,
            totalKDrama = totalKDrama,
            completedMovies = completedMovies,
            completedWebSeries = completedWebSeries,
            completedAnime = completedAnime,
            completedKDrama = completedKDrama,
            completedCount = completed,
            watchingCount = watching,
            planToWatchCount = planToWatch,
            onHoldCount = onHold,
            droppedCount = dropped,
            averagePersonalRating = avgRating,
            totalWatchTimeMinutes = totalMins,
            totalEpisodesWatched = totalEps,
            moviesWatchTimeMinutes = moviesMins,
            seriesWatchTimeMinutes = seriesMins,
            animeWatchTimeMinutes = animeMins,
            kDramaWatchTimeMinutes = kDramaMins,
            topGenre = sortedGenres.firstOrNull()?.first ?: "—",
            highestRatedTitle = top5.firstOrNull(),
            nextUpTitle = nextUp,
            genreDistribution = sortedGenres.take(8),
            platformDistribution = platformCounts.take(7),
            statusDistribution = statusDist,
            monthlyActivity = monthlyPoints,
            yearlyHistory = yearlyPoints,
            top5Rated = top5,
            currentlyWatching = watchingNow,
            recentlyAdded = recentAdded,
            recentlyCompleted = recentCompleted,
            completedMoviesThisYear = completedMoviesYr,
            completedSeriesThisYear = completedWebSeriesYr,
            episodesWatchedTotal = totalEps.toInt()
        )
    }

    private fun parseDate(dateStr: String, fallbackTs: Timestamp?): Date? {
        if (dateStr.length >= 10) {
            runCatching {
                SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(dateStr.take(10))
            }.getOrNull()?.let { return it }
        }
        if (dateStr.length >= 7) {
            runCatching {
                SimpleDateFormat("yyyy-MM", Locale.US).parse(dateStr.take(7))
            }.getOrNull()?.let { return it }
        }
        return fallbackTs?.toDate()
    }
}
