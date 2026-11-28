package com.example.data.tmdb

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import android.os.SystemClock
import android.util.Base64
import android.util.Log
import coil.imageLoader
import coil.request.CachePolicy
import coil.request.ImageRequest
import com.example.BuildConfig
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

const val ZENIX_IMAGE_CACHE_VERSION = "zenix_images_v1"

enum class TmdbImageContext(val tmdbSize: String) {
    LIST_THUMB("w185"),
    GRID_CARD("w342"),
    DETAIL_POSTER("w500"),
    DETAIL_BACKDROP("w780")
}

object TmdbImageUrl {
    private val TMDB_FULL_URL_REGEX = Regex(
        """^https?://image\.tmdb\.org/t/p/[^/]+(/[^?#\s]+)(?:[?#].*)?$""",
        RegexOption.IGNORE_CASE
    )

    /**
     * Normalizes TMDB image references for compact storage (path-only like `/abc.jpg`).
     * Rewrites legacy full URLs (`w500`, `w780`, `original`, etc.) into bare paths while
     * leaving non-TMDB URLs (`https://...`, `file://...`, etc.) intact.
     */
    fun normalizeForStorage(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isBlank()) return ""
        val tmdbMatch = TMDB_FULL_URL_REGEX.matchEntire(trimmed)
        if (tmdbMatch != null) {
            return tmdbMatch.groupValues[1]
        }
        if (trimmed.startsWith("/") && !trimmed.startsWith("//")) {
            return trimmed
        }
        return trimmed
    }

    /**
     * Resolves a stored poster/backdrop reference to the context-appropriate URL.
     * Supports bare TMDB paths (`/abc.jpg`) and legacy full `image.tmdb.org/t/p/...` URLs
     * by dynamically rewriting to `w185`, `w342`, `w500`, or `w780` (never `original`).
     */
    fun buildUrl(raw: String, context: TmdbImageContext): String {
        val trimmed = raw.trim()
        if (trimmed.isBlank()) return ""
        val normalized = normalizeForStorage(trimmed)
        if (normalized.startsWith("/") && !normalized.startsWith("//")) {
            return "https://image.tmdb.org/t/p/${context.tmdbSize}$normalized"
        }
        if (normalized.startsWith("data:image/", ignoreCase = true)) {
            if (!isValidCompactDataUri(normalized)) return ""
        }
        return normalized
    }

    fun isTmdbPathOrUrl(raw: String): Boolean {
        val trimmed = raw.trim()
        if (trimmed.isBlank()) return false
        if (TMDB_FULL_URL_REGEX.matches(trimmed)) return true
        return trimmed.startsWith("/") && !trimmed.startsWith("//")
    }

    fun isValidCompactDataUri(raw: String): Boolean {
        val commaIdx = raw.indexOf(',')
        if (commaIdx <= 0 || commaIdx >= raw.length - 8) return false
        return raw.length <= 400_000
    }
}

object ZenixImageCompressor {
    private const val MAX_FIRESTORE_URL_CHARS = 980
    private const val MAX_DIM_PX = 300

    /**
     * If [raw] is a large `data:image/...` URI, decodes and downscales it to a `<= 300px` WebP
     * thumbnail. If the WebP data URI fits within Firestore's 1000-character URL limit it is
     * returned inline; otherwise the `<= 300px` WebP is persisted into app storage and its
     * `file://` URI is returned so Firestore writes remain fast and compliant.
     */
    fun optimizePosterInput(context: Context, raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isBlank()) return ""
        if (!trimmed.startsWith("data:image/", ignoreCase = true)) {
            return TmdbImageUrl.normalizeForStorage(trimmed)
        }
        val commaIdx = trimmed.indexOf(',')
        if (commaIdx <= 0) return ""
        val meta = trimmed.substring(0, commaIdx)
        val payload = trimmed.substring(commaIdx + 1)
        if (!meta.contains("base64", ignoreCase = true)) {
            return if (trimmed.length <= MAX_FIRESTORE_URL_CHARS) trimmed else ""
        }

        val decodedBytes = runCatching { Base64.decode(payload, Base64.DEFAULT) }.getOrNull() ?: return ""
        val sourceBitmap = runCatching { BitmapFactory.decodeByteArray(decodedBytes, 0, decodedBytes.size) }.getOrNull()
            ?: return ""

        val maxSide = maxOf(sourceBitmap.width, sourceBitmap.height).coerceAtLeast(1)
        val scale = if (maxSide > MAX_DIM_PX) MAX_DIM_PX.toFloat() / maxSide.toFloat() else 1f
        val targetW = (sourceBitmap.width * scale).toInt().coerceAtLeast(1)
        val targetH = (sourceBitmap.height * scale).toInt().coerceAtLeast(1)
        val scaledBitmap = if (scale < 1f) {
            Bitmap.createScaledBitmap(sourceBitmap, targetW, targetH, true)
        } else {
            sourceBitmap
        }

        val webpFormat = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Bitmap.CompressFormat.WEBP_LOSSY
        } else {
            @Suppress("DEPRECATION")
            Bitmap.CompressFormat.WEBP
        }

        val webpBytes = ByteArrayOutputStream().use { out ->
            scaledBitmap.compress(webpFormat, 72, out)
            out.toByteArray()
        }

        if (scaledBitmap !== sourceBitmap) scaledBitmap.recycle()
        sourceBitmap.recycle()

        if (webpBytes.isEmpty()) return ""

        val inlineCandidate = "data:image/webp;base64," + Base64.encodeToString(webpBytes, Base64.NO_WRAP)
        if (inlineCandidate.length <= MAX_FIRESTORE_URL_CHARS) {
            return inlineCandidate
        }

        return runCatching {
            val dir = File(context.applicationContext.filesDir, "zenix_custom_posters").apply { mkdirs() }
            val digest = MessageDigest.getInstance("SHA-256").digest(webpBytes)
            val hash = digest.take(12).joinToString("") { "%02x".format(it) }
            val outFile = File(dir, "poster_$hash.webp")
            if (!outFile.exists()) {
                outFile.writeBytes(webpBytes)
            }
            "file://${outFile.absolutePath}"
        }.getOrDefault("")
    }
}

fun preloadDetailImages(
    context: Context,
    posterUrl: String,
    backdropUrl: String
) {
    val loader = context.imageLoader
    val resolvedPoster = TmdbImageUrl.buildUrl(posterUrl, TmdbImageContext.DETAIL_POSTER)
    if (resolvedPoster.isNotBlank()) {
        val req = ImageRequest.Builder(context.applicationContext)
            .data(resolvedPoster)
            .memoryCachePolicy(CachePolicy.ENABLED)
            .diskCachePolicy(CachePolicy.ENABLED)
            .build()
        loader.enqueue(req)
        ZenixPerfLogger.recordImageRequest("preload_detail", resolvedPoster, highPriority = true)
    }
    val resolvedBackdrop = TmdbImageUrl.buildUrl(backdropUrl, TmdbImageContext.DETAIL_BACKDROP)
    if (resolvedBackdrop.isNotBlank()) {
        val req = ImageRequest.Builder(context.applicationContext)
            .data(resolvedBackdrop)
            .memoryCachePolicy(CachePolicy.ENABLED)
            .diskCachePolicy(CachePolicy.ENABLED)
            .build()
        loader.enqueue(req)
        ZenixPerfLogger.recordImageRequest("preload_detail", resolvedBackdrop, highPriority = true)
    }
}

object ZenixPerfLogger {
    private const val TAG = "ZenixPerf"
    private val detailStartMs = ConcurrentHashMap<String, Long>()
    private val screenImageCounts = ConcurrentHashMap<String, AtomicInteger>()
    private val totalImageRequests = AtomicInteger(0)

    fun startDetailOpen(itemId: String) {
        if (!BuildConfig.DEBUG || itemId.isBlank()) return
        detailStartMs[itemId] = SystemClock.elapsedRealtime()
    }

    fun markDetailRendered(itemId: String, title: String) {
        if (!BuildConfig.DEBUG || itemId.isBlank()) return
        val started = detailStartMs.remove(itemId)
        val elapsed = if (started != null) (SystemClock.elapsedRealtime() - started).coerceAtLeast(0L) else 0L
        Log.d(TAG, "Details opened for \"$title\" in ${elapsed}ms (total image requests=${totalImageRequests.get()})")
    }

    fun recordImageRequest(screenTag: String, url: String, highPriority: Boolean) {
        if (!BuildConfig.DEBUG) return
        val screenCount = screenImageCounts.getOrPut(screenTag) { AtomicInteger(0) }.incrementAndGet()
        val total = totalImageRequests.incrementAndGet()
        if (screenCount <= 6 || screenCount % 20 == 0) {
            Log.d(
                TAG,
                "ImageRequest[$screenTag] #$screenCount (session=$total, priority=${if (highPriority) "HIGH" else "NORMAL"}): ${url.take(72)}"
            )
        }
    }
}
