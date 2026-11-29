package com.example.data.model

import kotlin.math.abs
import kotlin.math.roundToInt

enum class ExploreTab(val label: String) {
    MOVIES("Movies"),
    SERIES("Series"),
    ANIME("Anime"),
    K_DRAMA("K-Drama")
}

enum class ExploreMood(val label: String) {
    ALL("All"),
    CHILL("Chill"),
    THRILLING("Thrilling"),
    EMOTIONAL("Emotional"),
    ACTION("Action")
}

enum class ExploreSectionType {
    FOR_YOU,
    UPCOMING,
    TRENDING
}

data class ExploreDate(
    val year: Int,
    val month: Int,
    val day: Int
) : Comparable<ExploreDate> {
    override fun compareTo(other: ExploreDate): Int {
        if (year != other.year) return year.compareTo(other.year)
        if (month != other.month) return month.compareTo(other.month)
        return day.compareTo(other.day)
    }

    fun toIsoString(): String {
        val y = year.toString().padStart(4, '0')
        val m = month.toString().padStart(2, '0')
        val d = day.toString().padStart(2, '0')
        return "$y-$m-$d"
    }

    fun toEpochDays(): Long = daysFromCivil(year, month, day)

    fun plusDays(days: Int): ExploreDate = civilFromDays(toEpochDays() + days.toLong())

    companion object {
        fun parseIso(raw: String?): ExploreDate? {
            val trimmed = raw?.trim().orEmpty()
            if (trimmed.length < 10) return null
            val datePart = trimmed.take(10)
            val parts = datePart.split("-")
            if (parts.size != 3) return null
            val y = parts[0].toIntOrNull() ?: return null
            val m = parts[1].toIntOrNull() ?: return null
            val d = parts[2].toIntOrNull() ?: return null
            if (y < 1800 || y > 2200 || m !in 1..12) return null
            val maxDay = daysInMonth(y, m)
            if (d !in 1..maxDay) return null
            return ExploreDate(y, m, d)
        }

        fun daysBetween(start: ExploreDate, end: ExploreDate): Int =
            (end.toEpochDays() - start.toEpochDays()).toInt()

        private fun isLeapYear(y: Int): Boolean =
            (y % 4 == 0 && y % 100 != 0) || (y % 400 == 0)

        private fun daysInMonth(y: Int, m: Int): Int = when (m) {
            1, 3, 5, 7, 8, 10, 12 -> 31
            4, 6, 9, 11 -> 30
            2 -> if (isLeapYear(y)) 29 else 28
            else -> 0
        }

        // Proleptic Gregorian algorithm (Howard Hinnant) — pure Kotlin, zero android/java.time dependency
        private fun daysFromCivil(y: Int, m: Int, d: Int): Long {
            val adjY = if (m <= 2) y - 1 else y
            val era = (if (adjY >= 0) adjY else adjY - 399) / 400
            val yoe = adjY - era * 400
            val doy = (153 * (m + (if (m > 2) -3 else 9)) + 2) / 5 + d - 1
            val doe = yoe * 365 + yoe / 4 - yoe / 100 + doy
            return era * 146097L + doe - 719468L
        }

        private fun civilFromDays(z: Long): ExploreDate {
            val shifted = z + 719468L
            val era = (if (shifted >= 0L) shifted else shifted - 146096L) / 146097L
            val doe = shifted - era * 146097L
            val yoe = (doe - doe / 1460L + doe / 36524L - doe / 146096L) / 365L
            val yBase = yoe + era * 400L
            val doy = doe - (365L * yoe + yoe / 4L - yoe / 100L)
            val mp = (5L * doy + 2L) / 153L
            val d = (doy - (153L * mp + 2L) / 5L + 1L).toInt()
            val m = (mp + (if (mp < 10L) 3L else -9L)).toInt()
            val y = (yBase + (if (m <= 2) 1L else 0L)).toInt()
            return ExploreDate(y, m, d)
        }
    }
}

data class ExploreGenreDef(
    val id: Int,
    val name: String
)

data class ExploreItem(
    val tmdbId: Int,
    val mediaType: String, // "movie" or "tv"
    val tab: ExploreTab,
    val title: String,
    val posterPath: String,
    val backdropPath: String,
    val overview: String,
    val releaseDate: String,
    val releaseYear: Int,
    val genreIds: List<Int>,
    val genreNames: List<String>,
    val voteAverage: Double,
    val originalLanguage: String,
    val popularity: Double,
    val matchPercent: Int? = null,
    val matchScore: Double = 0.0,
    val countdownLabel: String? = null,
    val inLibrary: Boolean = false,
    val reasonLine: String? = null
)

data class ExploreBecauseLovedRow(
    val sourceItemId: String,
    val sourceTitle: String,
    val reasonLine: String,
    val items: List<ExploreItem>
)

data class ExploreTasteProfile(
    val genreWeights: Map<String, Double>,
    val languageCounts: Map<String, Int>,
    val platformCounts: Map<String, Int>,
    val ratedTitlesCount: Int,
    val highRatedTitlesCount: Int
) {
    val topGenres: List<String>
        get() = genreWeights.entries
            .sortedWith(compareByDescending<Map.Entry<String, Double>> { it.value }.thenBy { it.key })
            .map { it.key }
}

data class ExploreCacheKey(
    val tab: ExploreTab,
    val section: ExploreSectionType,
    val mood: ExploreMood
)

class ExploreMemoryCache<T>(
    private val ttlMillis: Long = SIX_HOURS_MILLIS,
    private val nowMillis: () -> Long = { System.currentTimeMillis() }
) {
    private data class Entry<T>(
        val value: T,
        val storedAtMillis: Long
    )

    private val map = LinkedHashMap<ExploreCacheKey, Entry<T>>()

    @Synchronized
    fun get(key: ExploreCacheKey): T? {
        val entry = map[key] ?: return null
        val age = nowMillis() - entry.storedAtMillis
        if (age < 0L || age >= ttlMillis) {
            map.remove(key)
            return null
        }
        return entry.value
    }

    @Synchronized
    fun put(key: ExploreCacheKey, value: T) {
        map[key] = Entry(value = value, storedAtMillis = nowMillis())
    }

    @Synchronized
    fun invalidate(key: ExploreCacheKey) {
        map.remove(key)
    }

    @Synchronized
    fun invalidateTab(tab: ExploreTab) {
        val iterator = map.keys.iterator()
        while (iterator.hasNext()) {
            if (iterator.next().tab == tab) iterator.remove()
        }
    }

    @Synchronized
    fun clear() {
        map.clear()
    }

    companion object {
        const val SIX_HOURS_MILLIS: Long = 6L * 60L * 60L * 1000L
    }
}

object ExploreLogic {
    const val MIN_RATED_TITLES_FOR_FOR_YOU = 3

    fun moodGenreNames(mood: ExploreMood): List<String> = when (mood) {
        ExploreMood.ALL -> emptyList()
        ExploreMood.CHILL -> listOf("Comedy", "Romance", "Family", "Animation")
        ExploreMood.THRILLING -> listOf("Thriller", "Mystery", "Crime", "Horror")
        ExploreMood.EMOTIONAL -> listOf("Drama", "Romance")
        ExploreMood.ACTION -> listOf("Action", "Adventure", "Sci-Fi", "Action & Adventure", "Sci-Fi & Fantasy")
    }

    /**
     * Resolves mood genre names dynamically against a TMDB genre list (case-insensitive).
     * Never hardcodes mood genre IDs.
     */
    fun resolveMoodGenreIds(mood: ExploreMood, genres: List<ExploreGenreDef>): List<Int> {
        if (mood == ExploreMood.ALL || genres.isEmpty()) return emptyList()
        val byLowerName = genres.associateBy { it.name.trim().lowercase() }
        val resolved = LinkedHashSet<Int>()
        moodGenreNames(mood).forEach { target ->
            val key = target.trim().lowercase()
            val direct = byLowerName[key]
            if (direct != null) {
                resolved.add(direct.id)
            } else if (key == "sci-fi") {
                byLowerName["science fiction"]?.let { resolved.add(it.id) }
            }
        }
        return resolved.toList()
    }

    fun resolveGenreIdsByNames(names: List<String>, genres: List<ExploreGenreDef>): List<Int> {
        if (names.isEmpty() || genres.isEmpty()) return emptyList()
        val byLowerName = genres.associateBy { it.name.trim().lowercase() }
        val resolved = LinkedHashSet<Int>()
        names.forEach { raw ->
            val normalized = normalizeGenreToken(raw)
            val candidates = listOf(raw.trim().lowercase(), normalized.lowercase())
            var matchedId: Int? = null
            for (cand in candidates) {
                val exact = byLowerName[cand]
                if (exact != null) {
                    matchedId = exact.id
                    break
                }
                when (cand) {
                    "sci-fi" -> {
                        matchedId = byLowerName["sci-fi & fantasy"]?.id
                            ?: byLowerName["science fiction"]?.id
                    }
                    "action" -> {
                        matchedId = byLowerName["action & adventure"]?.id
                    }
                }
                if (matchedId != null) break
            }
            if (matchedId != null) {
                resolved.add(matchedId)
            }
        }
        return resolved.toList()
    }

    fun joinWithOr(genreIds: List<Int>): String? =
        genreIds.distinct().takeIf { it.isNotEmpty() }?.joinToString("|")

    fun formatCountdownBadge(releaseDateIso: String?, today: ExploreDate): String {
        val parsed = ExploreDate.parseIso(releaseDateIso) ?: return "TBA"
        val diff = ExploreDate.daysBetween(today, parsed)
        return when {
            diff < 0 -> "TBA"
            diff == 0 -> "Today"
            diff == 1 -> "Tomorrow"
            diff < 14 -> "in $diff days"
            else -> "in ${diff / 7} weeks"
        }
    }

    fun normalizeTitle(title: String): String =
        title.lowercase().filter { it.isLetterOrDigit() }

    fun isKoreanMediaItem(item: MediaItem): Boolean =
        item.language.trim().equals("Korean", ignoreCase = true) ||
            item.country.contains("Korea", ignoreCase = true)

    fun extractReleaseYear(dateIso: String?): Int =
        dateIso?.trim()?.take(4)?.toIntOrNull()?.takeIf { it in 1800..2200 } ?: 0

    fun isSameTitleAndYear(
        candidateTitle: String,
        candidateYear: Int,
        libraryItem: MediaItem
    ): Boolean {
        val normCand = normalizeTitle(candidateTitle)
        val normLib = normalizeTitle(libraryItem.title)
        if (normCand.isBlank() || normCand != normLib) return false
        val libYear = libraryItem.releaseYear.toInt()
        if (candidateYear > 0 && libYear > 0) {
            return abs(candidateYear - libYear) <= 1
        }
        return true
    }

    fun isInLibrary(
        candidateTitle: String,
        candidateYear: Int,
        libraryItems: List<MediaItem>
    ): Boolean = libraryItems.any { isSameTitleAndYear(candidateTitle, candidateYear, it) }

    fun applyLibraryStatus(
        items: List<ExploreItem>,
        libraryItems: List<MediaItem>,
        section: ExploreSectionType
    ): List<ExploreItem> = when (section) {
        ExploreSectionType.UPCOMING -> items.map { cand ->
            cand.copy(inLibrary = isInLibrary(cand.title, cand.releaseYear, libraryItems))
        }
        ExploreSectionType.FOR_YOU, ExploreSectionType.TRENDING -> items.filterNot { cand ->
            isInLibrary(cand.title, cand.releaseYear, libraryItems)
        }.map { it.copy(inLibrary = false) }
    }

    fun hasEnoughRatedTitles(items: List<MediaItem>): Boolean =
        items.count { it.personalRating > 0.0 } >= MIN_RATED_TITLES_FOR_FOR_YOU

    fun buildTasteProfile(items: List<MediaItem>): ExploreTasteProfile {
        val genreWeights = LinkedHashMap<String, Double>()
        val languageCounts = LinkedHashMap<String, Int>()
        val platformCounts = LinkedHashMap<String, Int>()

        val ratedCount = items.count { it.personalRating > 0.0 }
        val highRated = items.filter { it.personalRating >= 8.0 }

        highRated.forEach { item ->
            val weight = item.personalRating
            item.genreList.forEach { genre ->
                val norm = normalizeGenreToken(genre)
                if (norm.isNotBlank()) {
                    genreWeights[norm] = (genreWeights[norm] ?: 0.0) + weight
                }
            }
            val lang = normalizeLanguageLabel(item.language)
            if (lang.isNotBlank()) {
                languageCounts[lang] = (languageCounts[lang] ?: 0) + 1
            }
            val platform = item.normalizedPlatform
            if (platform.isNotBlank()) {
                platformCounts[platform] = (platformCounts[platform] ?: 0) + 1
            }
        }

        return ExploreTasteProfile(
            genreWeights = genreWeights,
            languageCounts = languageCounts,
            platformCounts = platformCounts,
            ratedTitlesCount = ratedCount,
            highRatedTitlesCount = highRated.size
        )
    }

    fun computeMatchScoreAndPercent(
        candidateGenres: List<String>,
        candidateLanguage: String,
        voteAverage: Double,
        profile: ExploreTasteProfile
    ): Pair<Double, Int> {
        val normalizedCandGenres = candidateGenres
            .map { normalizeGenreToken(it) }
            .filter { it.isNotBlank() }
            .distinct()

        val genreOverlap = if (profile.genreWeights.isEmpty() || normalizedCandGenres.isEmpty()) {
            0.0
        } else {
            val matchedWeight = normalizedCandGenres.sumOf { profile.genreWeights[it] ?: 0.0 }
            val maxPossibleWeight = profile.genreWeights.values
                .sortedDescending()
                .take(normalizedCandGenres.size.coerceAtLeast(1))
                .sum()
                .coerceAtLeast(1.0)
            (matchedWeight / maxPossibleWeight).coerceIn(0.0, 1.0)
        }

        val normalizedLang = normalizeLanguageLabel(candidateLanguage)
        val languageMatch = if (profile.languageCounts.isEmpty() || normalizedLang.isBlank()) {
            0.0
        } else {
            val maxLangCount = profile.languageCounts.values.maxOrNull()?.coerceAtLeast(1) ?: 1
            val langCount = profile.languageCounts[normalizedLang] ?: 0
            (langCount.toDouble() / maxLangCount.toDouble()).coerceIn(0.0, 1.0)
        }

        val ratingPart = (voteAverage.coerceIn(0.0, 10.0) / 10.0)
        val score = (0.6 * genreOverlap + 0.25 * languageMatch + 0.15 * ratingPart)
            .coerceIn(0.0, 1.0)
        val percent = (score * 100.0).roundToInt().coerceIn(60, 98)
        return score to percent
    }

    fun scoreAndSortForYou(
        candidates: List<ExploreItem>,
        profile: ExploreTasteProfile
    ): List<ExploreItem> = candidates
        .map { item ->
            val (score, pct) = computeMatchScoreAndPercent(
                candidateGenres = item.genreNames,
                candidateLanguage = item.originalLanguage,
                voteAverage = item.voteAverage,
                profile = profile
            )
            item.copy(matchScore = score, matchPercent = pct)
        }
        .sortedWith(
            compareByDescending<ExploreItem> { it.matchScore }
                .thenByDescending { it.voteAverage }
                .thenByDescending { it.popularity }
        )

    fun pickTopLovedSeedsForTab(
        tab: ExploreTab,
        libraryItems: List<MediaItem>,
        limit: Int = 3
    ): List<MediaItem> {
        val matching = libraryItems.filter { item ->
            if (item.personalRating < 8.0) return@filter false
            when (tab) {
                ExploreTab.MOVIES -> item.categoryEnum == MediaCategory.MOVIE
                ExploreTab.SERIES -> item.categoryEnum == MediaCategory.WEB_SERIES && !isKoreanMediaItem(item)
                ExploreTab.ANIME -> item.categoryEnum == MediaCategory.ANIME
                ExploreTab.K_DRAMA -> item.categoryEnum == MediaCategory.WEB_SERIES && isKoreanMediaItem(item)
            }
        }
        return matching
            .sortedWith(
                compareByDescending<MediaItem> { it.personalRating }
                    .thenByDescending { it.allTimeFavourite }
                    .thenByDescending { it.favourite }
                    .thenByDescending { it.releaseYear }
            )
            .take(limit)
    }

    fun normalizeLanguageLabel(raw: String): String = when (raw.trim().lowercase()) {
        "en", "english" -> "English"
        "ko", "korean" -> "Korean"
        "ja", "japanese" -> "Japanese"
        "es", "spanish" -> "Spanish"
        "fr", "french" -> "French"
        "de", "german" -> "German"
        "hi", "hindi" -> "Hindi"
        "ta", "tamil" -> "Tamil"
        "te", "telugu" -> "Telugu"
        "zh", "chinese" -> "Chinese"
        "it", "italian" -> "Italian"
        else -> raw.trim().replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }
    }
}
