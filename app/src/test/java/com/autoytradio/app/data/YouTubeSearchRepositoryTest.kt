package com.autoytradio.app.data

import com.autoytradio.app.domain.SearchMode
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class YouTubeSearchRepositoryTest {

    private lateinit var server: MockWebServer

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun `zero-key free mode searches public HTML, filters shorts, and selects best video`() = runTest {
        val html = """
            <script>var ytInitialData = {
              "items": [
                {
                  "videoRenderer": {
                    "videoId": "SHRT1234567",
                    "title": { "simpleText": "심해소설 30초 요약 #shorts" },
                    "ownerText": { "simpleText": "안될과학" },
                    "lengthText": { "simpleText": "0:32" }
                  }
                },
                {
                  "videoRenderer": {
                    "videoId": "LONG9876543",
                    "title": { "simpleText": "심해소설 속 공포 생물, 과학적으로 가능할까?" },
                    "ownerText": { "simpleText": "안될과학 Unrealscience" },
                    "lengthText": { "simpleText": "24:10" }
                  }
                }
              ]
            };</script>
        """.trimIndent()
        server.enqueue(MockResponse().setResponseCode(200).setBody(html))

        val base = server.url("").toString().trimEnd('/')
        val repo = YouTubeSearchRepository(
            httpClient = OkHttpClient(),
            geminiRefiner = GeminiIntentRefiner(OkHttpClient(), baseUrl = base),
            youtubeWebBaseUrl = base,
            youtubeApiBaseUrl = base
        )

        val result = repo.searchAndSelect(
            rawQuery = "유투브에서 안될과학에서 심해소설 관련 영상 틀어줘",
            favoriteChannels = listOf("안될과학"),
            preferLongForm = true,
            geminiApiKey = "",
            youtubeApiKey = ""
        )

        assertTrue(result.isSuccess)
        val outcome = result.getOrThrow()
        assertEquals("LONG9876543", outcome.selected.videoId)
        assertEquals(SearchMode.ZERO_KEY_FREE, outcome.modeUsed)
        assertFalse(outcome.usedGemini)
    }

    @Test
    fun `gemini refines intent and reranks candidates when API key is provided`() = runTest {
        val geminiIntentResp = """
            {"candidates":[{"content":{"parts":[{"text":"{\"channelHint\":\"안될과학\",\"topicQuery\":\"심해소설\",\"preferLatest\":false,\"preferLongForm\":true}"}]}}]}
        """.trimIndent()
        val ytHtml = """
            <script>var ytInitialData = {
              "items": [
                {
                  "videoRenderer": {
                    "videoId": "VID00000001",
                    "title": { "simpleText": "바다 과학 이야기" },
                    "ownerText": { "simpleText": "안될과학 Unrealscience" },
                    "lengthText": { "simpleText": "18:00" }
                  }
                },
                {
                  "videoRenderer": {
                    "videoId": "VID00000002",
                    "title": { "simpleText": "심해 공포 소설과 마리아나 해구" },
                    "ownerText": { "simpleText": "안될과학 Unrealscience" },
                    "lengthText": { "simpleText": "32:15" }
                  }
                }
              ]
            };</script>
        """.trimIndent()
        val geminiPickResp = """
            {"candidates":[{"content":{"parts":[{"text":"{\"bestIndex\":0}"}]}}]}
        """.trimIndent()

        server.enqueue(MockResponse().setResponseCode(200).setBody(geminiIntentResp))
        server.enqueue(MockResponse().setResponseCode(200).setBody(ytHtml))
        server.enqueue(MockResponse().setResponseCode(200).setBody(geminiPickResp))

        val base = server.url("").toString().trimEnd('/')
        val repo = YouTubeSearchRepository(
            httpClient = OkHttpClient(),
            geminiRefiner = GeminiIntentRefiner(OkHttpClient(), baseUrl = base),
            youtubeWebBaseUrl = base,
            youtubeApiBaseUrl = base
        )

        val result = repo.searchAndSelect(
            rawQuery = "안될과학 심해소설 틀어줘",
            favoriteChannels = listOf("안될과학"),
            preferLongForm = true,
            geminiApiKey = "fake-free-gemini-key",
            youtubeApiKey = ""
        )

        assertTrue(result.isSuccess)
        val outcome = result.getOrThrow()
        assertEquals("VID00000002", outcome.selected.videoId)
        assertEquals(SearchMode.GEMINI_AND_ZERO_KEY, outcome.modeUsed)
        assertTrue(outcome.usedGemini)
    }

    @Test
    fun `falls back seamlessly to local parser when Gemini returns 429 rate limit`() = runTest {
        server.enqueue(MockResponse().setResponseCode(429).setBody("{}"))
        server.enqueue(MockResponse().setResponseCode(429).setBody("{}"))
        val ytHtml = """
            <script>var ytInitialData = {
              "items": [
                {
                  "videoRenderer": {
                    "videoId": "FALLBACK123",
                    "title": { "simpleText": "심해소설 과학 해설" },
                    "ownerText": { "simpleText": "안될과학" },
                    "lengthText": { "simpleText": "22:00" }
                  }
                }
              ]
            };</script>
        """.trimIndent()
        server.enqueue(MockResponse().setResponseCode(200).setBody(ytHtml))

        val base = server.url("").toString().trimEnd('/')
        val repo = YouTubeSearchRepository(
            httpClient = OkHttpClient(),
            geminiRefiner = GeminiIntentRefiner(OkHttpClient(), baseUrl = base),
            youtubeWebBaseUrl = base,
            youtubeApiBaseUrl = base
        )

        val result = repo.searchAndSelect(
            rawQuery = "안될과학에서 심해소설 틀어줘",
            favoriteChannels = listOf("안될과학"),
            preferLongForm = true,
            geminiApiKey = "rate-limited-key",
            youtubeApiKey = ""
        )

        assertTrue(result.isSuccess)
        assertEquals("FALLBACK123", result.getOrThrow().selected.videoId)
        assertFalse(result.getOrThrow().usedGemini)
    }

    @Test
    fun `parses markdown-fenced JSON from Gemini safely`() {
        val refiner = GeminiIntentRefiner()
        val fenced = "```json\n{\"channelHint\":\"안될과학\",\"topicQuery\":\"심해소설\",\"preferLatest\":false,\"preferLongForm\":true}\n```"
        val parsed = refiner.parseIntentJson(fenced, "안될과학 심해소설")
        assertEquals("안될과학", parsed?.channelHint)
        assertEquals("심해소설", parsed?.topicQuery)
        assertEquals(1, refiner.parseBestIndex("```json\n{\"bestIndex\": 1}\n```"))
    }

    @Test
    fun `uses official YouTube Data API v3 with duration enrichment when key provided`() = runTest {
        val searchJson = """
            {
              "items": [
                {"id": {"videoId": "API_SHORT01"}, "snippet": {"title": "심해소설 쇼츠", "channelTitle": "안될과학"}},
                {"id": {"videoId": "API_LONG002"}, "snippet": {"title": "심해소설 과학 이야기 &amp; 탐험", "channelTitle": "안될과학 Unrealscience"}}
              ]
            }
        """.trimIndent()
        val videosJson = """
            {
              "items": [
                {"id": "API_SHORT01", "contentDetails": {"duration": "PT40S"}},
                {"id": "API_LONG002", "contentDetails": {"duration": "PT25M12S"}}
              ]
            }
        """.trimIndent()

        server.enqueue(MockResponse().setResponseCode(200).setBody(searchJson))
        server.enqueue(MockResponse().setResponseCode(200).setBody(videosJson))

        val base = server.url("").toString().trimEnd('/')
        val repo = YouTubeSearchRepository(
            httpClient = OkHttpClient(),
            geminiRefiner = GeminiIntentRefiner(OkHttpClient(), baseUrl = base),
            youtubeWebBaseUrl = base,
            youtubeApiBaseUrl = base
        )

        val result = repo.searchAndSelect(
            rawQuery = "안될과학 심해소설",
            favoriteChannels = listOf("안될과학"),
            preferLongForm = true,
            geminiApiKey = "",
            youtubeApiKey = "fake-yt-key"
        )

        assertTrue(result.isSuccess)
        val outcome = result.getOrThrow()
        assertEquals("API_LONG002", outcome.selected.videoId)
        assertEquals("25:12", outcome.selected.durationLabel)
        assertEquals(SearchMode.YOUTUBE_API_ONLY, outcome.modeUsed)
    }
}
