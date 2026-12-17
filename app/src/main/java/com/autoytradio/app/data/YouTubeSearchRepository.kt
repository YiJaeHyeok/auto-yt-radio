package com.autoytradio.app.data

import com.autoytradio.app.domain.SearchMode
import com.autoytradio.app.domain.SearchOutcome
import com.autoytradio.app.domain.VideoCandidate
import com.autoytradio.app.domain.VideoRanker
import com.autoytradio.app.domain.VoiceIntentParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

class YouTubeSearchRepository(
    private val httpClient: OkHttpClient = defaultClient(),
    private val geminiRefiner: GeminiIntentRefiner = GeminiIntentRefiner(httpClient),
    private val youtubeWebBaseUrl: String = "https://www.youtube.com",
    private val youtubeApiBaseUrl: String = "https://www.googleapis.com/youtube/v3"
) {

    suspend fun searchAndSelect(
        rawQuery: String,
        favoriteChannels: List<String>,
        preferLongForm: Boolean,
        geminiApiKey: String,
        youtubeApiKey: String
    ): Result<SearchOutcome> = withContext(Dispatchers.IO) {
        if (rawQuery.isBlank()) {
            return@withContext Result.failure(IllegalArgumentException("검색어가 비어 있습니다."))
        }

        var usedGemini = false
        val localIntent = VoiceIntentParser.parse(rawQuery, favoriteChannels, preferLongForm)
        val refinedIntent = if (geminiApiKey.isNotBlank()) {
            geminiRefiner.refineIntent(rawQuery, favoriteChannels, geminiApiKey)?.also {
                usedGemini = true
            } ?: localIntent
        } else {
            localIntent
        }

        val searchQuery = refinedIntent.buildYouTubeQuery()

        val rawCandidates = if (youtubeApiKey.isNotBlank()) {
            val apiResults = searchViaYouTubeApi(searchQuery, refinedIntent.preferLatest, youtubeApiKey)
            if (apiResults.isNotEmpty()) apiResults else searchViaPublicWeb(searchQuery, refinedIntent.preferLatest)
        } else {
            searchViaPublicWeb(searchQuery, refinedIntent.preferLatest)
        }

        if (rawCandidates.isEmpty()) {
            return@withContext Result.failure(
                IllegalStateException("'$searchQuery'에 맞는 유튜브 영상을 찾지 못했습니다.")
            )
        }

        val ranked = VideoRanker.rank(rawCandidates, refinedIntent)

        val selected = if (geminiApiKey.isNotBlank() && ranked.size > 1) {
            geminiRefiner.pickBestCandidate(rawQuery, refinedIntent, ranked, geminiApiKey)?.also {
                usedGemini = true
            } ?: ranked.first()
        } else {
            ranked.first()
        }

        val modeUsed = when {
            usedGemini && youtubeApiKey.isNotBlank() -> SearchMode.GEMINI_AND_YOUTUBE_API
            usedGemini -> SearchMode.GEMINI_AND_ZERO_KEY
            youtubeApiKey.isNotBlank() -> SearchMode.YOUTUBE_API_ONLY
            else -> SearchMode.ZERO_KEY_FREE
        }

        Result.success(
            SearchOutcome(
                selected = selected,
                candidates = ranked.take(6),
                intent = refinedIntent,
                modeUsed = modeUsed,
                usedGemini = usedGemini
            )
        )
    }

    suspend fun searchChannelLatest(
        channelName: String,
        preferLongForm: Boolean,
        geminiApiKey: String,
        youtubeApiKey: String
    ): Result<SearchOutcome> {
        return searchAndSelect(
            rawQuery = "$channelName 최신 영상 틀어줘",
            favoriteChannels = listOf(channelName),
            preferLongForm = preferLongForm,
            geminiApiKey = geminiApiKey,
            youtubeApiKey = youtubeApiKey
        )
    }

    internal fun searchViaPublicWeb(query: String, preferLatest: Boolean): List<VideoCandidate> {
        val encoded = URLEncoder.encode(query, "UTF-8")
        val sortParam = if (preferLatest) "&sp=CAI%253D" else ""
        val url = "$youtubeWebBaseUrl/results?search_query=$encoded$sortParam&hl=ko&gl=KR"

        val request = Request.Builder()
            .url(url)
            .header(
                "User-Agent",
                "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
            )
            .header("Accept-Language", "ko-KR,ko;q=0.9,en-US;q=0.8")
            .build()

        return runCatching {
            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@use emptyList()
                val html = response.body?.string().orEmpty()
                YouTubeHtmlParser.extractCandidatesFromHtml(html, maxResults = 12)
            }
        }.getOrDefault(emptyList())
    }

    internal fun searchViaYouTubeApi(
        query: String,
        preferLatest: Boolean,
        apiKey: String
    ): List<VideoCandidate> {
        val encoded = URLEncoder.encode(query, "UTF-8")
        val order = if (preferLatest) "date" else "relevance"
        val searchUrl =
            "$youtubeApiBaseUrl/search?part=snippet&type=video&maxResults=10&order=$order&q=$encoded&key=$apiKey"

        val basicItems = runCatching {
            httpClient.newCall(Request.Builder().url(searchUrl).build()).execute().use { resp ->
                if (!resp.isSuccessful) return@use emptyList()
                val root = JSONObject(resp.body?.string().orEmpty())
                val items = root.optJSONArray("items") ?: return@use emptyList()
                buildList {
                    for (i in 0 until items.length()) {
                        val item = items.optJSONObject(i) ?: continue
                        val id = item.optJSONObject("id")?.optString("videoId").orEmpty()
                        val snippet = item.optJSONObject("snippet") ?: continue
                        if (id.isNotBlank()) {
                            add(
                                VideoCandidate(
                                    videoId = id,
                                    title = decodeHtmlEntities(snippet.optString("title")),
                                    channelName = decodeHtmlEntities(snippet.optString("channelTitle"))
                                )
                            )
                        }
                    }
                }
            }
        }.getOrDefault(emptyList())

        if (basicItems.isEmpty()) return emptyList()

        val ids = basicItems.joinToString(",") { it.videoId }
        val detailsUrl = "$youtubeApiBaseUrl/videos?part=contentDetails&id=$ids&key=$apiKey"
        val durationsById = runCatching {
            httpClient.newCall(Request.Builder().url(detailsUrl).build()).execute().use { resp ->
                if (!resp.isSuccessful) return@use emptyMap()
                val root = JSONObject(resp.body?.string().orEmpty())
                val items = root.optJSONArray("items") ?: return@use emptyMap()
                buildMap {
                    for (i in 0 until items.length()) {
                        val item = items.optJSONObject(i) ?: continue
                        val id = item.optString("id")
                        val iso = item.optJSONObject("contentDetails")?.optString("duration")
                        val secs = YouTubeHtmlParser.parseIso8601Duration(iso)
                        if (id.isNotBlank() && secs != null) put(id, secs)
                    }
                }
            }
        }.getOrDefault(emptyMap())

        return basicItems.map { item ->
            val secs = durationsById[item.videoId]
            item.copy(
                durationSeconds = secs,
                durationLabel = YouTubeHtmlParser.formatDurationSeconds(secs),
                isShort = secs != null && secs in 1 until 90
            )
        }
    }

    private fun decodeHtmlEntities(text: String): String {
        return text
            .replace("&amp;", "&")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
    }

    companion object {
        private fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .build()
    }
}
