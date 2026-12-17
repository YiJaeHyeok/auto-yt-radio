package com.autoytradio.app.data

import android.content.Context
import android.content.SharedPreferences
import com.autoytradio.app.domain.PlayHistoryItem
import com.autoytradio.app.domain.SearchMode
import org.json.JSONArray
import org.json.JSONObject

class SettingsStore(context: Context) {

    private val prefs: SharedPreferences =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    var geminiApiKey: String
        get() = prefs.getString(KEY_GEMINI_API, "").orEmpty().trim()
        set(value) = prefs.edit().putString(KEY_GEMINI_API, value.trim()).apply()

    var youtubeApiKey: String
        get() = prefs.getString(KEY_YOUTUBE_API, "").orEmpty().trim()
        set(value) = prefs.edit().putString(KEY_YOUTUBE_API, value.trim()).apply()

    var preferLongForm: Boolean
        get() = prefs.getBoolean(KEY_PREFER_LONG_FORM, true)
        set(value) = prefs.edit().putBoolean(KEY_PREFER_LONG_FORM, value).apply()

    fun currentSearchMode(): SearchMode {
        val hasGemini = geminiApiKey.isNotBlank()
        val hasYt = youtubeApiKey.isNotBlank()
        return when {
            hasGemini && hasYt -> SearchMode.GEMINI_AND_YOUTUBE_API
            hasGemini -> SearchMode.GEMINI_AND_ZERO_KEY
            hasYt -> SearchMode.YOUTUBE_API_ONLY
            else -> SearchMode.ZERO_KEY_FREE
        }
    }

    fun getFavoriteChannels(): List<String> {
        val raw = prefs.getString(KEY_FAVORITE_CHANNELS, null) ?: return DEFAULT_CHANNELS
        return runCatching {
            val arr = JSONArray(raw)
            List(arr.length()) { arr.getString(it) }.filter { it.isNotBlank() }
        }.getOrDefault(DEFAULT_CHANNELS)
    }

    fun saveFavoriteChannels(channels: List<String>) {
        val arr = JSONArray()
        channels.map { it.trim() }.filter { it.isNotBlank() }.distinct().forEach { arr.put(it) }
        prefs.edit().putString(KEY_FAVORITE_CHANNELS, arr.toString()).apply()
    }

    fun addFavoriteChannel(channel: String): List<String> {
        val trimmed = channel.trim()
        if (trimmed.isBlank()) return getFavoriteChannels()
        val updated = (listOf(trimmed) + getFavoriteChannels()).distinctBy { it.lowercase() }
        saveFavoriteChannels(updated)
        return updated
    }

    fun removeFavoriteChannel(channel: String): List<String> {
        val updated = getFavoriteChannels().filterNot { it.equals(channel, ignoreCase = true) }
        saveFavoriteChannels(updated)
        return updated
    }

    fun getRecentHistory(): List<PlayHistoryItem> {
        val raw = prefs.getString(KEY_RECENT_HISTORY, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    add(
                        PlayHistoryItem(
                            videoId = obj.getString("videoId"),
                            title = obj.getString("title"),
                            channelName = obj.optString("channelName", ""),
                            query = obj.optString("query", ""),
                            playedAtMillis = obj.optLong("playedAtMillis", 0L)
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    fun recordPlay(item: PlayHistoryItem): List<PlayHistoryItem> {
        val current = getRecentHistory().filterNot { it.videoId == item.videoId }
        val updated = (listOf(item) + current).take(MAX_HISTORY)
        val arr = JSONArray()
        updated.forEach {
            arr.put(
                JSONObject().apply {
                    put("videoId", it.videoId)
                    put("title", it.title)
                    put("channelName", it.channelName)
                    put("query", it.query)
                    put("playedAtMillis", it.playedAtMillis)
                }
            )
        }
        prefs.edit().putString(KEY_RECENT_HISTORY, arr.toString()).apply()
        return updated
    }

    companion object {
        private const val PREFS_NAME = "auto_yt_radio_prefs"
        private const val KEY_GEMINI_API = "gemini_api_key"
        private const val KEY_YOUTUBE_API = "youtube_api_key"
        private const val KEY_PREFER_LONG_FORM = "prefer_long_form"
        private const val KEY_FAVORITE_CHANNELS = "favorite_channels"
        private const val KEY_RECENT_HISTORY = "recent_history"
        private const val MAX_HISTORY = 10

        val DEFAULT_CHANNELS = listOf(
            "안될과학",
            "슈카월드",
            "침착맨",
            "지식한입"
        )
    }
}
