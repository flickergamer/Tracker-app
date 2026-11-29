package com.example.notifications

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.data.model.ReleaseReminder
import com.example.data.model.ReleaseReminderLogic
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException

private val Context.releaseRemindersDataStore by preferencesDataStore(name = "zenix_release_reminders")

object ReleaseReminderPreferences {
    private val KEY_REMINDERS_JSON = stringPreferencesKey("release_reminders_json")

    private fun safePrefsFlow(context: Context) = context.applicationContext.releaseRemindersDataStore.data
        .catch { err ->
            if (err is IOException || err is SecurityException || err is IllegalStateException) {
                emit(emptyPreferences())
            } else {
                emit(emptyPreferences())
            }
        }

    fun observeReminders(context: Context): Flow<List<ReleaseReminder>> =
        safePrefsFlow(context).map { prefs ->
            decodeReminders(prefs[KEY_REMINDERS_JSON].orEmpty())
        }

    suspend fun getReminders(context: Context): List<ReleaseReminder> =
        runCatching { observeReminders(context).first() }.getOrDefault(emptyList())

    suspend fun addOrUpdateReminder(context: Context, reminder: ReleaseReminder): Boolean {
        val appContext = context.applicationContext
        var saved = false
        var finalList: List<ReleaseReminder> = emptyList()
        runCatching {
            appContext.releaseRemindersDataStore.edit { prefs ->
                val current = decodeReminders(prefs[KEY_REMINDERS_JSON].orEmpty())
                val (updated, ok) = ReleaseReminderLogic.upsertReminderWithCap(current, reminder)
                saved = ok
                finalList = updated
                if (ok) {
                    prefs[KEY_REMINDERS_JSON] = encodeReminders(updated)
                }
            }
        }
        if (saved) {
            ReleaseReminderScheduler.syncSchedule(appContext, finalList.isNotEmpty())
        }
        return saved
    }

    suspend fun removeReminder(context: Context, tmdbId: Int, mediaType: String) {
        val appContext = context.applicationContext
        var finalList: List<ReleaseReminder> = emptyList()
        runCatching {
            appContext.releaseRemindersDataStore.edit { prefs ->
                val current = decodeReminders(prefs[KEY_REMINDERS_JSON].orEmpty())
                val updated = current.filterNot {
                    it.tmdbId == tmdbId && it.mediaType == mediaType
                }
                finalList = updated
                prefs[KEY_REMINDERS_JSON] = encodeReminders(updated)
            }
        }
        ReleaseReminderScheduler.syncSchedule(appContext, finalList.isNotEmpty())
    }

    suspend fun replaceReminders(context: Context, reminders: List<ReleaseReminder>) {
        val appContext = context.applicationContext
        runCatching {
            appContext.releaseRemindersDataStore.edit { prefs ->
                prefs[KEY_REMINDERS_JSON] = encodeReminders(reminders)
            }
        }
        ReleaseReminderScheduler.syncSchedule(appContext, reminders.isNotEmpty())
    }

    private fun decodeReminders(raw: String): List<ReleaseReminder> {
        if (raw.isBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val tmdbId = obj.optInt("tmdbId", 0)
                    val mediaType = obj.optString("mediaType", "").trim()
                    val title = obj.optString("title", "").trim()
                    val releaseDate = obj.optString("releaseDate", "").trim()
                    val notifiedMarker = obj.optString("notified", "").trim()
                    if (tmdbId > 0 && (mediaType == "movie" || mediaType == "tv") && title.isNotBlank()) {
                        add(
                            ReleaseReminder(
                                tmdbId = tmdbId,
                                mediaType = mediaType,
                                title = title,
                                releaseDate = releaseDate,
                                notifiedMarker = notifiedMarker
                            )
                        )
                    }
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun encodeReminders(reminders: List<ReleaseReminder>): String {
        val arr = JSONArray()
        reminders.forEach { r ->
            val obj = JSONObject().apply {
                put("tmdbId", r.tmdbId)
                put("mediaType", r.mediaType)
                put("title", r.title)
                put("releaseDate", r.releaseDate)
                if (r.notifiedMarker.isNotBlank()) {
                    put("notified", r.notifiedMarker)
                }
            }
            arr.put(obj)
        }
        return arr.toString()
    }
}
