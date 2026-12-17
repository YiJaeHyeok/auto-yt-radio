package com.autoytradio.app.data

import com.autoytradio.app.domain.ParsedSearchIntent
import com.autoytradio.app.domain.VideoCandidate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

class GeminiIntentRefiner(
    private val httpClient: OkHttpClient = defaultClient(),
    private val baseUrl: String = "https://generativelanguage.googleapis.com/v1beta"
) {

    suspend fun refineIntent(
        rawQuery: String,
        favoriteChannels: List<String>,
        apiKey: String
    ): ParsedSearchIntent? = withContext(Dispatchers.IO) {
        if (apiKey.isBlank() || rawQuery.isBlank()) return@withContext null

        val prompt = """
            You parse Korean/English voice commands for a car YouTube radio player.
            User's favorite channels: ${favoriteChannels.joinToString(", ")}
            User said: "$rawQuery"

            Return ONLY valid JSON with keys:
            - "channelHint": string or null (exact YouTube channel name if mentioned or implied)
            - "topicQuery": string (concise keywords to find the video; empty string if only asking for latest video of a channel)
            - "preferLatest": boolean
            - "preferLongForm": boolean (true for radio/talk/science/podcast/story; false for short songs/MV)
        """.trimIndent()

        val text = callGemini(prompt, apiKey) ?: return@withContext null
        parseIntentJson(text, rawQuery)
    }

    suspend fun pickBestCandidate(
        rawQuery: String,
        intent: ParsedSearchIntent,
        candidates: List<VideoCandidate>,
        apiKey: String
    ): VideoCandidate? = withContext(Dispatchers.IO) {
        if (apiKey.isBlank() || candidates.size <= 1) return@withContext candidates.firstOrNull()

        val topSlice = candidates.take(6)
        val listText = topSlice.mapIndexed { idx, v ->
            "$idx. [${v.channelName}] ${v.title} (${v.durationLabel ?: "unknown"})"
        }.joinToString("\n")

        val prompt = """
            Pick the single best YouTube video for a driver listening like radio.
            User asked: "$rawQuery"
            Parsed channel: "${intent.channelHint ?: "any"}", topic: "${intent.topicQuery}", preferLongForm: ${intent.preferLongForm}

            Candidates:
            $listText

            Return ONLY valid JSON: {"bestIndex": <integer 0..${topSlice.lastIndex}>}
        """.trimIndent()

        val text = callGemini(prompt, apiKey) ?: return@withContext null
        val index = parseBestIndex(text) ?: return@withContext null
        topSlice.getOrNull(index)
    }

    suspend fun testConnection(apiKey: String): Result<String> = withContext(Dispatchers.IO) {
        if (apiKey.isBlank()) return@withContext Result.failure(IllegalArgumentException("Gemini API 키가 비어 있습니다."))
        val reply = callGemini("Reply with ONLY JSON: {\"status\":\"ok\"}", apiKey)
        if (reply != null) {
            Result.success("Gemini API 연결 성공!")
        } else {
            Result.failure(IllegalStateException("Gemini API 호출 실패 — 키가 올바른지 확인해 주세요."))
        }
    }

    private fun callGemini(prompt: String, apiKey: String): String? {
        for (model in listOf("gemini-2.5-flash", "gemini-2.0-flash")) {
            val result = callGeminiModel(model, prompt, apiKey)
            if (result != null) return result
        }
        return null
    }

    private fun callGeminiModel(model: String, prompt: String, apiKey: String): String? {
        val url = "$baseUrl/models/$model:generateContent?key=$apiKey"
        val bodyJson = JSONObject().apply {
            put(
                "contents",
                JSONArray().put(
                    JSONObject().put(
                        "parts",
                        JSONArray().put(JSONObject().put("text", prompt))
                    )
                )
            )
            put(
                "generationConfig",
                JSONObject().apply {
                    put("temperature", 0.1)
                    put("responseMimeType", "application/json")
                }
            )
        }

        val request = Request.Builder()
            .url(url)
            .post(bodyJson.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
            .build()

        return runCatching {
            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@use null
                val raw = response.body?.string() ?: return@use null
                val root = JSONObject(raw)
                root.optJSONArray("candidates")
                    ?.optJSONObject(0)
                    ?.optJSONObject("content")
                    ?.optJSONArray("parts")
                    ?.optJSONObject(0)
                    ?.optString("text")
            }
        }.getOrNull()
    }

    internal fun parseIntentJson(text: String, rawQuery: String): ParsedSearchIntent? {
        return runCatching {
            val cleaned = stripMarkdownFences(text)
            val obj = JSONObject(cleaned)
            val channel = if (obj.isNull("channelHint")) null else obj.optString("channelHint").trim().ifBlank { null }
            val topic = obj.optString("topicQuery", "").trim()
            val preferLatest = obj.optBoolean("preferLatest", false)
            val preferLongForm = obj.optBoolean("preferLongForm", true)
            ParsedSearchIntent(
                channelHint = channel,
                topicQuery = topic,
                preferLatest = preferLatest,
                preferLongForm = preferLongForm,
                rawQuery = rawQuery
            )
        }.getOrNull()
    }

    internal fun parseBestIndex(text: String): Int? {
        return runCatching {
            val cleaned = stripMarkdownFences(text)
            val obj = JSONObject(cleaned)
            if (obj.has("bestIndex")) obj.getInt("bestIndex") else null
        }.getOrNull()
    }

    private fun stripMarkdownFences(raw: String): String {
        return raw.trim()
            .removePrefix("```json")
            .removePrefix("```")
            .removeSuffix("```")
            .trim()
    }

    companion object {
        private fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(7, TimeUnit.SECONDS)
            .build()
    }
}
